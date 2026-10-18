package com.starpiece.docunote.presentation.formula

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.formula.FormulaDisplay
import com.starpiece.docunote.domain.formula.FormulaFailureKind
import com.starpiece.docunote.domain.formula.FormulaRequest
import com.starpiece.docunote.domain.formula.FormulaTypesetResult
import com.starpiece.docunote.presentation.formula.engine.FormulaEngineBinding
import com.starpiece.docunote.presentation.formula.engine.FormulaRecordBytes
import io.mockk.mockk
import org.junit.After
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * 작업자 수명 — 시간 초과 · 교체 · 막힘 · 인터럽트 · 패닉 뒤 교체 · 적재 실패.
 *
 * 계산 길이를 시간에 맡기지 않도록 가짜 엔진의 조판이 소스별 래치에서 기다리게 하고, 테스트가 래치를 풀어 끝나는 시점을 정한다.
 */
class TypstFormulaTypesetterTest {

    private val fonts = object : FormulaFontSource {
        override val mathFontBytes = byteArrayOf(1)
        override val textFontBytes = byteArrayOf(2)
        override val fontDigest = FormulaFontSource.digestOf(mathFontBytes, textFontBytes)
    }

    private val gates = ConcurrentHashMap<String, CountDownLatch>()

    @After
    fun releaseAll() = gates.values.forEach { it.countDown() }

    /** 소스별 래치에서 기다리는 가짜 엔진. create 는 1, 2, 3 … 의 핸들을 돌려준다. */
    private inner class FakeEngine(
        private val loadResult: Result<Unit> = Result.success(Unit),
        private val replies: Map<String, ByteArray> = emptyMap(),
        private val failCreateOnce: Boolean = false,
    ) : FormulaEngineBinding {
        val loads = AtomicInteger()
        val creates = AtomicInteger()
        val typesets = AtomicInteger()
        val destroyed = CopyOnWriteArrayList<Long>()
        val lastCall = AtomicReference<Triple<String, Int, Double>>()

        override fun load(): Result<Unit> = loadResult.also { loads.incrementAndGet() }
        override fun create(mathFont: ByteArray, textFont: ByteArray): Long {
            val n = creates.incrementAndGet()
            return if (failCreateOnce && n == 1) 0L else n.toLong()
        }
        override fun typeset(handle: Long, source: String, display: Int, sizePt: Double): ByteArray {
            typesets.incrementAndGet()
            lastCall.set(Triple(source, display, sizePt))
            gates[source]?.await()
            return replies[source] ?: FormulaRecordBytes.emptySuccess()
        }
        override fun destroy(handle: Long) {
            destroyed += handle
        }
        override fun engineVersion() = "fake 1"
    }

    private fun gate(source: String) = CountDownLatch(1).also { gates[source] = it }

    private fun typesetter(engine: FakeEngine, timeoutMillis: Long = 200) =
        TypstFormulaTypesetter(fonts, mockk<Logger>(relaxed = true), timeoutMillis, engine)

    private fun request(source: String, display: FormulaDisplay = FormulaDisplay.INLINE) = FormulaRequest(source, display, 22)

    private fun TypstFormulaTypesetter.kind(source: String) = when (val r = typeset(request(source))) {
        is FormulaTypesetResult.Success -> null
        is FormulaTypesetResult.Failure -> r.kind
    }

    private fun awaitTrue(what: String, condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!condition()) {
            check(System.nanoTime() < deadline) { "timed out waiting for $what" }
            Thread.sleep(5)
        }
    }

    @Test
    fun `timeouts replace the worker and block while an abandoned computation still runs`() {
        val engine = FakeEngine()
        val t = typesetter(engine)
        val a = gate("slowA")
        val b = gate("slowB")

        // ① 긴 요청 A — 시간 초과, 작업자는 버린 작업자가 된다
        assertThat(t.kind("slowA")).isEqualTo(FormulaFailureKind.TIMEOUT)
        // ② 정상 요청 — 새 작업자 · 새 World 로 성공 (대조: 버린 작업자가 없던 시간 초과 뒤)
        assertThat(t.kind("x")).isNull()
        assertThat(engine.creates.get()).isEqualTo(2)
        // ③ 긴 요청 B — A 가 아직 돌아 새 작업자를 만들지 않고 막힘
        assertThat(t.kind("slowB")).isEqualTo(FormulaFailureKind.TIMEOUT)
        // ④ 막힌 동안의 정상 요청 — 기다리지 않고 곧바로 시간 초과, 엔진을 부르지 않는다
        val typesetsBefore = engine.typesets.get()
        val started = System.nanoTime()
        assertThat(t.kind("x")).isEqualTo(FormulaFailureKind.TIMEOUT)
        assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)).isLessThan(200L)
        assertThat(engine.typesets.get()).isEqualTo(typesetsBefore)
        // ⑤ A 가 끝나면 그 World(핸들 1)를 해제한다
        a.countDown()
        awaitTrue("World 1 destroyed") { 1L in engine.destroyed }
        // ⑥ 다음 요청 — 아직 도는 B 의 작업자가 버린 작업자로 옮겨지고 새 작업자(World 3)로 성공
        assertThat(t.kind("x")).isNull()
        assertThat(engine.creates.get()).isEqualTo(3)
        // ⑦ B 가 끝나면 그 World(핸들 2)를 해제한다
        assertThat(engine.destroyed).doesNotContain(2L)
        b.countDown()
        awaitTrue("World 2 destroyed") { 2L in engine.destroyed }
    }

    @Test
    fun `a blocked worker whose computation already finished is reused`() {
        val engine = FakeEngine()
        val t = typesetter(engine)
        val a = gate("slowA")
        val b = gate("slowB")

        assertThat(t.kind("slowA")).isEqualTo(FormulaFailureKind.TIMEOUT)
        assertThat(t.kind("slowB")).isEqualTo(FormulaFailureKind.TIMEOUT) // 막힘 — 작업자는 World 2
        b.countDown() // 막힌 계산이 먼저 끝난다
        a.countDown()
        awaitTrue("World 1 destroyed") { 1L in engine.destroyed }

        assertThat(t.kind("x")).isNull()
        assertThat(engine.creates.get()).isEqualTo(2) // 새 World 없이 막혔던 작업자를 그대로 쓴다
    }

    @Test
    fun `an interrupted caller rethrows and the worker is handled like a timeout`() {
        val engine = FakeEngine()
        val t = typesetter(engine, timeoutMillis = 5_000)
        gate("slow")
        val thrown = AtomicReference<Throwable>()
        val caller = Thread {
            try {
                t.typeset(request("slow"))
            } catch (e: Throwable) {
                thrown.set(e)
            }
        }
        caller.start()
        awaitTrue("slow request reached the engine") { engine.typesets.get() == 1 }
        caller.interrupt()
        caller.join(5_000)

        assertThat(thrown.get()).isInstanceOf(InterruptedException::class.java)
        assertThat(t.kind("x")).isNull()
        assertThat(engine.creates.get()).isEqualTo(2)
    }

    @Test
    fun `a panic record retires the world and the next request gets a new one`() {
        val engine = FakeEngine(replies = mapOf("boom" to FormulaRecordBytes.panicRecord("formula engine panicked: boom")))
        val t = typesetter(engine)

        assertThat(t.kind("boom")).isEqualTo(FormulaFailureKind.ENGINE_PANIC)
        awaitTrue("World 1 destroyed") { 1L in engine.destroyed }
        assertThat(t.kind("x")).isNull()
        assertThat(engine.creates.get()).isEqualTo(2)
    }

    @Test
    fun `a world that cannot be created is an engine panic and the next request retries`() {
        val engine = FakeEngine(failCreateOnce = true)
        val t = typesetter(engine)

        val first = t.typeset(request("x")) as FormulaTypesetResult.Failure
        assertThat(first.kind).isEqualTo(FormulaFailureKind.ENGINE_PANIC)
        assertThat(first.diagnostics.single().message).contains("could not read the fonts")
        assertThat(t.kind("x")).isNull()
        assertThat(engine.creates.get()).isEqualTo(2)
    }

    @Test
    fun `an engine that cannot be loaded makes every request unavailable`() {
        val engine = FakeEngine(loadResult = Result.failure(UnsatisfiedLinkError("dlopen failed: library \"libdocunote_formula.so\" not found")))
        val t = typesetter(engine)

        repeat(2) {
            val result = t.typeset(request("x")) as FormulaTypesetResult.Failure
            assertThat(result.kind).isEqualTo(FormulaFailureKind.ENGINE_UNAVAILABLE)
            assertThat(result.diagnostics.single().message).contains("dlopen failed")
        }
        assertThat(engine.loads.get()).isEqualTo(1)
        assertThat(engine.creates.get()).isEqualTo(0)
    }

    @Test
    fun `success carries the request key and the engine gets display code and point size`() {
        val engine = FakeEngine()
        val t = typesetter(engine)

        val layout = (t.typeset(FormulaRequest("x", FormulaDisplay.BLOCK, 23)) as FormulaTypesetResult.Success).layout

        // sha256("x") — 표준 테스트 벡터
        assertThat(layout.key.sourceDigest).isEqualTo("2d711642b726b04401627ca9fbac32f5c8530fb1903cc4db02258717921a4881")
        assertThat(layout.key.display).isEqualTo(FormulaDisplay.BLOCK)
        assertThat(layout.key.fontSizeHalfPoints).isEqualTo(23)
        assertThat(layout.key.fontDigest).isEqualTo(fonts.fontDigest)
        // 폰트 digest 정의 — 수식 · 본문 바이트를 등록 순서대로 이은 것(0x01 0x02)의 SHA-256
        assertThat(fonts.fontDigest).isEqualTo("a12871fee210fb8619291eaea194581cbd2531e4b23759d225f6806923f63222")
        assertThat(layout.key.engineVersion).isEqualTo("fake 1")
        assertThat(engine.lastCall.get()).isEqualTo(Triple("x", 1, 11.5))
    }
}
