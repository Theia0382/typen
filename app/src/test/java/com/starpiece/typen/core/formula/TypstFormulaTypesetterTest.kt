package com.starpiece.typen.core.formula

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.formula.FormulaDisplay
import com.starpiece.typen.core.document.formula.FormulaFailureKind
import com.starpiece.typen.core.document.formula.FormulaRequest
import com.starpiece.typen.core.document.formula.FormulaTypesetResult
import com.starpiece.typen.core.formula.engine.FormulaEngineBinding
import com.starpiece.typen.core.formula.engine.FormulaRecordBytes
import com.starpiece.typen.platform.logging.api.Logger
import io.mockk.mockk
import org.junit.After
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import com.starpiece.typen.core.formula.engine.FormulaRecordDecoder

/**
 * 작업자 수명 — 시간 초과 · 교체 · 막힘 · 인터럽트 · 패닉 뒤 World 교체 · 동시 계산 상한 · 적재 실패.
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

    /**
     * 소스별 래치에서 기다리는 가짜 엔진. create 는 1, 2, 3 … 의 핸들을 돌려준다. 조판마다 쓴 핸들 · 작업자 스레드 · 호출이
     * 끝났는지와 동시에 조판 중인 호출 수의 최댓값을, World 생성마다 그 스레드 이름을 기록한다. [throws] 에 든 소스는 기록 뒤 그 값을
     * 던진다.
     */
    private inner class FakeEngine(
        private val loadResult: Result<Unit> = Result.success(Unit),
        private val replies: Map<String, ByteArray> = emptyMap(),
        private val failCreateOnce: Boolean = false,
        private val throws: Map<String, Throwable> = emptyMap(),
    ) : FormulaEngineBinding {
        val loads = AtomicInteger()
        val creates = AtomicInteger()
        val typesets = AtomicInteger()
        val destroyed = CopyOnWriteArrayList<Long>()
        val lastCall = AtomicReference<Triple<String, FormulaDisplay, Double>>()
        val handleOf = ConcurrentHashMap<String, Long>()
        val threadOf = ConcurrentHashMap<String, Thread>()
        val returned: MutableSet<String> = ConcurrentHashMap.newKeySet()
        val createThreads = CopyOnWriteArrayList<String>()
        val running = AtomicInteger()
        val maxRunning = AtomicInteger()

        override fun load(): Result<Unit> = loadResult.also { loads.incrementAndGet() }
        override fun create(mathFont: ByteArray, textFont: ByteArray): Long {
            createThreads += Thread.currentThread().name
            val n = creates.incrementAndGet()
            return if (failCreateOnce && n == 1) 0L else n.toLong()
        }
        override fun typeset(handle: Long, source: String, display: FormulaDisplay, sizePt: Double): ByteArray {
            maxRunning.accumulateAndGet(running.incrementAndGet(), ::maxOf)
            try {
                typesets.incrementAndGet()
                lastCall.set(Triple(source, display, sizePt))
                handleOf[source] = handle
                threadOf[source] = Thread.currentThread()
                throws[source]?.let { throw it }
                gates[source]?.await()
                return replies[source] ?: FormulaRecordBytes.emptySuccess()
            } finally {
                running.decrementAndGet()
                returned += source
            }
        }
        override fun destroy(handle: Long) {
            destroyed += handle
        }
        override fun engineVersion() = "fake 1"
    }

    private fun gate(source: String) = CountDownLatch(1).also { gates[source] = it }

    private fun typesetter(engine: FakeEngine, timeoutMillis: Long = 5_000) =
        TypstFormulaTypesetter(fonts, mockk<Logger>(relaxed = true), timeoutMillis, engine, FormulaRecordDecoder())

    private fun request(source: String, display: FormulaDisplay = FormulaDisplay.INLINE) = FormulaRequest(source, display, 22)

    private fun TypstFormulaTypesetter.kind(source: String) = when (val r = typeset(request(source))) {
        is FormulaTypesetResult.Success -> null
        is FormulaTypesetResult.Failure -> r.kind
    }

    /** [source] 를 따로 띄운 호출 스레드에서 조판한다 — 결과(또는 던짐)는 [outcome]. */
    private fun TypstFormulaTypesetter.typesetOn(source: String, outcome: AtomicReference<Any?>) = Thread {
        outcome.set(runCatching { typeset(request(source)) }.fold({ it }, { it }))
    }.apply { start() }

    private fun Thread.awaitWaitingOnResult() = awaitTrue("$name waiting on its request") { state == Thread.State.TIMED_WAITING }

    /**
     * [source] 를 조판한 작업자가 그 계산의 Future 까지 완료하고 다음 요청을 기다릴 때까지 기다린다. 엔진 호출이 끝난 것만으로는 Future 가
     * 아직 완료되지 않았을 수 있다. 래치에서 기다리는 작업자도 WAITING 이므로 호출이 끝났는지를 먼저 본다.
     */
    private fun FakeEngine.awaitWorkerIdle(source: String) = awaitTrue("the worker of $source to be idle") {
        source in returned && threadOf.getValue(source).state == Thread.State.WAITING
    }

    /**
     * [source] 를 조판한 버린 작업자의 스레드가 끝날 때까지 기다린다. World 해제 기록은 해제 작업의 Future 가 완료되기 전에 남으므로, 그
     * 기록만 보고 보낸 요청은 아직 막힘일 수 있다.
     */
    private fun FakeEngine.awaitWorkerEnded(source: String) = awaitTrue("the worker of $source to end") {
        threadOf[source]?.state == Thread.State.TERMINATED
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
        val t = typesetter(engine, timeoutMillis = 1_000)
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
        assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)).isLessThan(1_000L)
        assertThat(engine.typesets.get()).isEqualTo(typesetsBefore)
        // ⑤ A 가 끝나면 그 World(핸들 1)를 해제한다
        a.countDown()
        engine.awaitWorkerEnded("slowA")
        assertThat(engine.destroyed).containsExactly(1L)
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
        val t = typesetter(engine, timeoutMillis = 1_000)
        val a = gate("slowA")
        val b = gate("slowB")

        assertThat(t.kind("slowA")).isEqualTo(FormulaFailureKind.TIMEOUT)
        assertThat(t.kind("slowB")).isEqualTo(FormulaFailureKind.TIMEOUT) // 막힘 — 작업자는 World 2
        b.countDown() // 막힌 계산이 먼저 끝난다
        engine.awaitWorkerIdle("slowB")
        a.countDown()
        engine.awaitWorkerEnded("slowA")

        assertThat(t.kind("x")).isNull()
        assertThat(engine.creates.get()).isEqualTo(2) // 새 World 없이 막혔던 작업자를 그대로 쓴다
    }

    @Test
    fun `an interrupted caller rethrows and the worker is handled like a timeout`() {
        val engine = FakeEngine()
        val t = typesetter(engine)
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
    fun `a panic record discards the world and the next request gets a new one on the same worker`() {
        val engine = FakeEngine(replies = mapOf("boom" to FormulaRecordBytes.panicRecord("formula engine panicked: boom")))
        val t = typesetter(engine)

        assertThat(t.kind("boom")).isEqualTo(FormulaFailureKind.ENGINE_PANIC)
        awaitTrue("World 1 destroyed") { 1L in engine.destroyed }
        assertThat(t.kind("x")).isNull()
        assertThat(engine.creates.get()).isEqualTo(2)
        // World 만 바뀌고 작업자 스레드는 그대로다
        assertThat(engine.threadOf["x"]).isEqualTo(engine.threadOf["boom"])
    }

    @Test
    fun `a malformed record is an engine panic and the next request gets a new world on the same worker`() {
        val engine = FakeEngine(replies = mapOf("bad" to FormulaRecordBytes.emptySuccess().copyOf(10)))
        val t = typesetter(engine)

        val failure = t.typeset(request("bad")) as FormulaTypesetResult.Failure
        assertThat(failure.kind).isEqualTo(FormulaFailureKind.ENGINE_PANIC)
        assertThat(failure.diagnostics.single().message).startsWith("malformed record: ")
        assertThat(t.kind("x")).isNull()
        assertThat(engine.handleOf["x"]).isEqualTo(2L)
        assertThat(engine.destroyed).containsExactly(1L)
        assertThat(engine.threadOf["x"]).isEqualTo(engine.threadOf["bad"])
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
        // 다시 만드는 것은 같은 작업자 스레드다
        assertThat(engine.createThreads).hasSize(2)
        assertThat(engine.createThreads.toSet()).hasSize(1)
    }

    @Test
    fun `an engine Error is a panic result and keeps the worker`() {
        val engine = FakeEngine(throws = mapOf("oops" to AssertionError("boom")))
        val t = typesetter(engine)

        val failure = t.typeset(request("oops")) as FormulaTypesetResult.Failure
        assertThat(failure.kind).isEqualTo(FormulaFailureKind.ENGINE_PANIC)
        assertThat(failure.diagnostics.single().message).contains("boom")
        awaitTrue("World 1 destroyed") { 1L in engine.destroyed }

        assertThat(t.kind("x")).isNull()
        assertThat(engine.threadOf["x"]).isEqualTo(engine.threadOf["oops"])
        assertThat(engine.handleOf["x"]).isEqualTo(2L)
    }

    @Test
    fun `a world that returned a normal record is reused`() {
        val engine = FakeEngine()
        val t = typesetter(engine)

        assertThat(t.kind("x")).isNull()
        assertThat(t.kind("y")).isNull()
        assertThat(engine.handleOf["x"]).isEqualTo(1L)
        assertThat(engine.handleOf["y"]).isEqualTo(1L)
        assertThat(engine.creates.get()).isEqualTo(1)
        assertThat(engine.threadOf["y"]).isEqualTo(engine.threadOf["x"])
    }

    @Test
    fun `a request queued behind a panic is typeset in a fresh world`() {
        val engine = FakeEngine(replies = mapOf("boom" to FormulaRecordBytes.panicRecord("formula engine panicked: boom")))
        val t = typesetter(engine)
        val boom = gate("boom")
        gate("slowC").countDown() // 줄 선 요청은 기다리지 않고 끝난다

        val b = AtomicReference<Any?>()
        val c = AtomicReference<Any?>()
        val callerB = t.typesetOn("boom", b)
        awaitTrue("boom reached the engine") { engine.typesets.get() == 1 }
        val callerC = t.typesetOn("slowC", c)
        callerC.awaitWaitingOnResult() // 작업자 1 의 큐에서 boom 뒤
        boom.countDown()
        callerB.join(5_000)
        callerC.join(5_000)

        assertThat((b.get() as FormulaTypesetResult.Failure).kind).isEqualTo(FormulaFailureKind.ENGINE_PANIC)
        assertThat(c.get()).isInstanceOf(FormulaTypesetResult.Success::class.java)
        assertThat(engine.handleOf["slowC"]).isEqualTo(2L) // 패닉 World(1)가 아니라 새 World
        assertThat(1L in engine.destroyed).isTrue()
        assertThat(engine.threadOf["slowC"]).isEqualTo(engine.threadOf["boom"])
    }

    @Test
    fun `concurrent engine computations never exceed two even when a queued request outlives a panic`() {
        val engine = FakeEngine(replies = mapOf("boom" to FormulaRecordBytes.panicRecord("formula engine panicked: boom")))
        val t = typesetter(engine)
        gate("slowA")
        val boom = gate("boom")
        val slowC = gate("slowC")
        gate("slowD")

        // ① 긴 요청 A — 호출자를 인터럽트해 작업자 1 을 버린 작업자로(계산은 계속)
        val a = AtomicReference<Any?>()
        val callerA = t.typesetOn("slowA", a)
        awaitTrue("slowA reached the engine") { engine.typesets.get() == 1 }
        callerA.interrupt()
        callerA.join(5_000)
        assertThat(a.get()).isInstanceOf(InterruptedException::class.java)
        // ② 패닉 레코드를 돌려줄 요청 B — 작업자 2 · World 2
        val b = AtomicReference<Any?>()
        val callerB = t.typesetOn("boom", b)
        awaitTrue("boom reached the engine") { engine.typesets.get() == 2 }
        // ③ 긴 요청 C — 작업자 2 의 큐에서 B 뒤
        val c = AtomicReference<Any?>()
        val callerC = t.typesetOn("slowC", c)
        callerC.awaitWaitingOnResult()
        // ④ B 가 패닉으로 끝나고 C 가 엔진에 든다
        boom.countDown()
        callerB.join(5_000)
        assertThat((b.get() as FormulaTypesetResult.Failure).kind).isEqualTo(FormulaFailureKind.ENGINE_PANIC)
        awaitTrue("slowC reached the engine") { engine.typesets.get() == 3 }
        // ⑤ 긴 요청 D
        val d = AtomicReference<Any?>()
        val callerD = t.typesetOn("slowD", d)
        callerD.awaitWaitingOnResult()
        // ⑥ C 를 끝내 D 가 어느 작업자에서 도는지 본다
        slowC.countDown()
        awaitTrue("slowD reached the engine") { engine.threadOf.containsKey("slowD") }

        assertThat(engine.threadOf["slowD"]).isEqualTo(engine.threadOf["slowC"])
        assertThat(engine.threadOf.values.toSet()).hasSize(2)
        assertThat(engine.maxRunning.get()).isEqualTo(2)
        assertThat(engine.handleOf["slowC"]).isEqualTo(3L) // 패닉 뒤 새 World

        releaseAll()
        callerC.join(5_000)
        callerD.join(5_000)
    }

    @Test
    fun `a blocked request that panics after its caller left does not leave its world in use`() {
        val engine = FakeEngine(replies = mapOf("slowP" to FormulaRecordBytes.panicRecord("formula engine panicked: late")))
        val t = typesetter(engine, timeoutMillis = 1_000)
        val a = gate("slowA")
        val p = gate("slowP")

        assertThat(t.kind("slowA")).isEqualTo(FormulaFailureKind.TIMEOUT) // 작업자 1 버림
        assertThat(t.kind("slowP")).isEqualTo(FormulaFailureKind.TIMEOUT) // 막힘 — 작업자 2 · World 2
        p.countDown() // 아무도 읽지 않는 패닉 레코드
        awaitTrue("World 2 destroyed") { 2L in engine.destroyed }
        engine.awaitWorkerIdle("slowP")
        a.countDown()
        engine.awaitWorkerEnded("slowA")

        assertThat(t.kind("x")).isNull()
        assertThat(engine.threadOf["x"]).isEqualTo(engine.threadOf["slowP"]) // 막혔던 작업자를 그대로 쓴다
        assertThat(engine.handleOf["x"]).isEqualTo(3L)
    }

    @Test
    fun `an engine that cannot be loaded makes every request unavailable`() {
        val engine = FakeEngine(loadResult = Result.failure(UnsatisfiedLinkError("dlopen failed: library \"libtypen_formula.so\" not found")))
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
    fun `success carries the request key and the engine gets the display and point size`() {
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
        assertThat(engine.lastCall.get()).isEqualTo(Triple("x", FormulaDisplay.BLOCK, 11.5))
    }
}
