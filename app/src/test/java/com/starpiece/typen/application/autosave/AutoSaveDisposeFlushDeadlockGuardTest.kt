package com.starpiece.typen.application.autosave

import com.starpiece.typen.core.document.body.BodyOrigins
import android.os.Looper
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.testing.saveDocument
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.library.model.SaveFailureReason
import com.starpiece.typen.domain.library.repository.LibraryRepository
import com.starpiece.typen.domain.library.repository.RecoverySnapshotMeta
import com.starpiece.typen.domain.library.repository.RecoverySnapshotStore
import com.starpiece.typen.domain.library.repository.SaveDocumentOutcome
import com.starpiece.typen.domain.library.repository.SaveFailureRecord
import com.starpiece.typen.domain.library.repository.SaveFailureStore
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import com.starpiece.typen.core.document.testing.TestBodies
import com.starpiece.typen.platform.logging.api.NoOpLogger
import com.starpiece.typen.record
import com.starpiece.typen.saveDocument
import com.starpiece.typen.core.document.body.BodyLookup
import com.starpiece.typen.core.document.repository.OpenedDocument

/**
 * 화면 이탈 flush 와 자동 저장 잠금 보유자의 교착 가드 — 실제 Android Main looper 위에서 잰다.
 *
 * # 재는 성질
 *
 * Editor 화면이 사라질 때 `AutoSaveEffect` 의 onDispose 는 Main 스레드를 `runBlocking` 으로 막은 채
 * [AutoSaveController.flushNow] 를 부른다. 그 flush 는 저장 잠금을 기다린다. 이 대기가 끝나려면 잠금을
 * 먼저 쥔 쪽(또는 해제 때 소유권을 넘겨받는 대기자)이 Main 없이 끝까지 실행될 수 있어야 한다. 자동
 * 저장 루프는 `viewModelScope`(Main.immediate)에서 돌므로, 잠금 구간이 호출자 디스패처에서 열리면 루프는
 * IO 에서 돌아와 잠금을 놓으려 할 때 Main 을 필요로 하고, Main 은 flush 가 막고 있어 영원히 끝나지 않는다.
 * 이 클래스는 그 상황을 실제 looper 메시지 의미 위에서 만들고, flush 가 예산 안에 반환하며 최신 편집이
 * 저장되는지를 단언한다.
 *
 * # 다리
 *
 * - `a` — 루프가 Main 에서 잠금을 쥔 채 저장 IO 중일 때 flush. 수정 전 RED(반환하지 않음)
 * - `a2` — 루프가 저장 실패 뒤 실패 마커 기록 IO 중일 때 flush. 실패 기록 구간의 Main 복귀를 덮는다
 * - `d` — ON_PAUSE flush(IO)가 잠금을 쥔 동안 루프가 대기열 선순위에 섬 → flush. 잠금 해제 때 소유권이
 *   루프에게 넘어가는 경로다. 수정 전 RED
 * - `b` · `c` · `e` — 인접 안전 대조(루프가 Main 이 아님 / ON_PAUSE 단독 보유 / 루프가 아직 debounce 중).
 *   수정 전에도 GREEN 이어야 한다 — RED 다리의 실패가 측정 장치 고장이 아니라 "보유자가 Main 을 요구"
 *   때문임을 보인다
 *
 * # 순서 고정
 *
 * 잠금 구간이 Main 밖으로 옮겨지면 "Main looper 를 비웠다" 가 "보유자가 잠금을 쥐었다" 를 뜻하지 않는다.
 * 그래서 보유자의 진입은 저장소·스토어 대역이 내리는 진입 래치로 확인한 뒤 Main 을 막는다. 루프가 대기열에
 * 먼저 서야 하는 `d` 는 그 진입을 직접 볼 수 없으므로 [QUEUE_SETTLE_MS] 만큼 기다리고, 다음 보유자가
 * 루프였는지를 저장 기록의 호출자 이름(`CoroutineName`)으로 단언해 순서가 뒤집힌 회차가 조용히 통과하지
 * 않게 한다. `withContext` 는 디스패처만 바꾸고 이름을 이어 가므로 수정 전·후 같은 이름이 기록된다.
 *
 * # 전제
 *
 * Robolectric 의 기본 PAUSED looper 에서 테스트 스레드가 Main looper 스레드다 — 테스트 본문의
 * `runBlocking` 이 곧 onDispose 의 `runBlocking` 과 같은 자리다. 컨트롤러에는 잠금 디스패처를 넘기지
 * 않는다(프로덕션 기본값을 잰다). Navigation fade · Activity 재생성 · ANR 판정은 이 계층 밖이다.
 */
@RunWith(RobolectricTestRunner::class)
class AutoSaveDisposeFlushDeadlockGuardTest : BaseTest() {

    private companion object {
        /** 무한 대기를 끊는 관측 상한. 기대값이 아니다. */
        const val OBSERVE_CAP_MS = 5_000L

        /** flush 반환 예산 — 대조군 실측 0.30~0.61 초(IO 지연 300 ms)의 3배 이상 여유. */
        const val FLUSH_RETURN_BUDGET_MS = 2_000L

        /** 저장소·스토어 대역의 IO 지연. */
        const val IO_HOLD_MS = 300L

        /** 붙잡아 둔 보유자를 다른 스레드가 놓기까지의 지연. */
        const val HOLDER_RELEASE_DELAY_MS = 200L

        /** 진입 래치 대기 상한 — 넘으면 다리 구성 실패. 기대값이 아니다. */
        const val ENTRY_AWAIT_MS = 2_000L

        /** `d` 에서 루프의 대기열 진입까지 두는 실시간 여유. */
        const val QUEUE_SETTLE_MS = 100L

        const val ITEM_ID = "item-302"
    }

    private data class SaveCall(val caller: String?, val document: Document)

    /**
     * 실 [AutoSaveController] 와 대역 묶음.
     *
     * @param saveThrows 저장소 `saveDocument` 가 IO 없이 바로 던진다(`a2`)
     * @param holdFirstSave 첫 저장을 [holdLatch] 가 풀릴 때까지 IO 에 붙잡는다(`d` · `e`)
     */
    private class Rig(saveThrows: Boolean = false, holdFirstSave: Boolean = false) {
        val documentVersion = MutableStateFlow(0L)

        @Volatile
        var current: Document = Document.createEmpty()
        val saveCalls = CopyOnWriteArrayList<SaveCall>()
        val saveEntered = CountDownLatch(1)
        val recordEntered = CountDownLatch(1)
        val holdLatch = CountDownLatch(if (holdFirstSave) 1 else 0)
        private val repo: LibraryRepository = mockk(relaxed = true)

        private val failureStore = object : SaveFailureStore {
            override suspend fun record(itemId: String, record: SaveFailureRecord) {
                recordEntered.countDown()
                withContext(Dispatchers.IO) { Thread.sleep(IO_HOLD_MS) }
            }

            override suspend fun clear(itemId: String) {
                withContext(Dispatchers.IO) { }
            }

            override suspend fun get(itemId: String): SaveFailureRecord? = null
        }

        private val snapshotStore = object : RecoverySnapshotStore {
            override suspend fun record(itemId: String, document: Document, origins: BodyOrigins, failedAt: Long, reason: SaveFailureReason) = Unit
            override suspend fun findProposable(itemId: String): RecoverySnapshotMeta? = null
            override suspend fun readDocument(itemId: String): OpenedDocument? = null
            override suspend fun clear(itemId: String) {
                withContext(Dispatchers.IO) { }
            }

            override suspend fun <T> rewriteMainPreservingLineage(itemId: String, write: suspend () -> T): T = write()
            override suspend fun purgeOrphans(liveItemIds: Set<String>) = Unit
        }

        val controller = AutoSaveController(
            itemId = ITEM_ID,
            documentVersion = documentVersion,
            currentDocument = { current },
            libraryRepository = repo,
            saveFailureStore = failureStore,
            recoverySnapshotStore = snapshotStore,
            logger = NoOpLogger,
            bodyStore = { TestBodies.store },
        )

        init {
            coEvery { repo.saveDocument(any(), any(), any()) } coAnswers {
                val first = saveCalls.isEmpty()
                saveCalls.add(SaveCall(currentCoroutineContext()[CoroutineName]?.name, secondArg()))
                saveEntered.countDown()
                if (saveThrows) throw IllegalStateException("probe save failure")
                withContext(Dispatchers.IO) {
                    if (first) holdLatch.await()
                    Thread.sleep(IO_HOLD_MS)
                }
                SaveDocumentOutcome.SAVED
            }
        }

        /** 새 문서 인스턴스를 현재 문서로 두고 version 을 올린다 — 반환값이 그 version 의 문서다. */
        fun edit(version: Long): Document {
            val document = Document.createEmpty()
            current = document
            documentVersion.value = version
            return document
        }

        fun callers(): List<String?> = saveCalls.map { it.caller }

        fun releaseAll() {
            holdLatch.countDown()
        }
    }

    private val mainLooper get() = shadowOf(Looper.getMainLooper())

    private fun loopScope(dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate) =
        CoroutineScope(SupervisorJob() + dispatcher + CoroutineName("loop"))

    private fun onPauseScope() = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineName("onPause"))

    /** onDispose 와 같은 자리 — Main(테스트 스레드)을 막고 flush 한다. 반환 여부와 대기 시간. */
    private fun disposeFlushOnMain(controller: AutoSaveController): Pair<Boolean, Long> {
        val startedAt = System.nanoTime()
        val returned = runBlocking(NonCancellable + CoroutineName("dispose")) {
            withTimeoutOrNull(OBSERVE_CAP_MS) {
                controller.flushNow()
                true
            }
        } == true
        return returned to (System.nanoTime() - startedAt) / 1_000_000
    }

    /** Main 을 풀어 남은 작업(갇혀 있던 보유자의 재개 등)을 끝낸다. */
    private fun drainMain(durationMs: Long = 1_500L) {
        val until = System.currentTimeMillis() + durationMs
        while (System.currentTimeMillis() < until) {
            mainLooper.idle()
            Thread.sleep(10)
        }
    }

    private fun releaseLater(rig: Rig) {
        Thread {
            Thread.sleep(HOLDER_RELEASE_DELAY_MS)
            rig.releaseAll()
        }.start()
    }

    private fun assertReturnedInBudget(leg: String, result: Pair<Boolean, Long>, rig: Rig) {
        val (returned, waitedMs) = result
        assertTrue(
            "[$leg] onDispose flush 가 예산 ${FLUSH_RETURN_BUDGET_MS}ms 안에 반환하지 않음 — " +
                "returned=$returned waitedMs=$waitedMs callers=${rig.callers()}",
            returned && waitedMs <= FLUSH_RETURN_BUDGET_MS,
        )
    }

    private fun awaitEntry(leg: String, latch: CountDownLatch, timeoutMs: Long = ENTRY_AWAIT_MS) {
        assertTrue("[$leg] 다리 구성 실패 — 보유자가 ${timeoutMs}ms 안에 진입하지 않음", latch.await(timeoutMs, TimeUnit.MILLISECONDS))
    }

    @Test
    fun `a 루프가 Main 에서 잠금을 쥔 채 저장 중 — onDispose flush 가 반환하고 최신 편집을 저장한다`() {
        val rig = Rig()
        val loop = loopScope()
        try {
            rig.controller.start(loop)
            rig.edit(1L)
            mainLooper.idleFor(Duration.ofMillis(AutoSaveController.DEBOUNCE_MS + 50))
            awaitEntry("a", rig.saveEntered)
            val latest = rig.edit(2L)

            val result = disposeFlushOnMain(rig.controller)
            drainMain()

            assertReturnedInBudget("a", result, rig)
            assertEquals("[a] 저장 순서", listOf("loop", "dispose"), rig.callers())
            assertSame("[a] 마지막 저장이 최신 편집이 아님", latest, rig.saveCalls.last().document)
        } finally {
            rig.releaseAll()
            loop.cancel()
            mainLooper.idle()
        }
    }

    @Test
    fun `a2 루프가 Main 에서 잠금을 쥔 채 실패 기록 중 — onDispose flush 가 반환하고 재시도한다`() {
        val rig = Rig(saveThrows = true)
        val loop = loopScope()
        try {
            rig.controller.start(loop)
            rig.edit(1L)
            mainLooper.idleFor(Duration.ofMillis(AutoSaveController.DEBOUNCE_MS + 50))
            awaitEntry("a2", rig.recordEntered)
            rig.edit(2L)

            val result = disposeFlushOnMain(rig.controller)
            drainMain()

            assertReturnedInBudget("a2", result, rig)
            assertEquals("[a2] 저장 시도 순서", listOf("loop", "dispose"), rig.callers())
        } finally {
            rig.releaseAll()
            loop.cancel()
            mainLooper.idle()
        }
    }

    @Test
    fun `d ON_PAUSE flush 뒤 대기열에 선 루프에게 소유권이 넘어감 — onDispose flush 가 반환한다`() {
        val rig = Rig(holdFirstSave = true)
        val loop = loopScope()
        val onPause = onPauseScope()
        try {
            rig.controller.start(loop)
            val first = rig.edit(1L)
            onPause.launch(NonCancellable) { rig.controller.flushNow() }
            awaitEntry("d", rig.saveEntered)
            mainLooper.idleFor(Duration.ofMillis(AutoSaveController.DEBOUNCE_MS + 50))
            Thread.sleep(QUEUE_SETTLE_MS)
            val latest = rig.edit(2L)
            releaseLater(rig)

            val result = disposeFlushOnMain(rig.controller)
            drainMain()

            assertReturnedInBudget("d", result, rig)
            assertEquals("[d] ON_PAUSE 다음 보유자가 루프여야 한다(이양 경로)", listOf("onPause", "loop"), rig.callers())
            assertSame("[d] ON_PAUSE 저장 문서", first, rig.saveCalls[0].document)
            assertSame("[d] 루프 저장 문서가 최신 편집이 아님", latest, rig.saveCalls[1].document)
        } finally {
            rig.releaseAll()
            onPause.cancel()
            loop.cancel()
            mainLooper.idle()
        }
    }

    @Test
    fun `b 대조 — 루프가 Main 이 아니면 저장 중에도 onDispose flush 가 반환한다`() {
        val rig = Rig()
        val loop = loopScope(Dispatchers.Default)
        try {
            rig.controller.start(loop)
            rig.edit(1L)
            // Default 위의 debounce 는 실시간이다 — 진입 대기에 debounce 를 더한다.
            awaitEntry("b", rig.saveEntered, AutoSaveController.DEBOUNCE_MS + ENTRY_AWAIT_MS)
            val latest = rig.edit(2L)

            val result = disposeFlushOnMain(rig.controller)
            drainMain()

            assertReturnedInBudget("b", result, rig)
            assertEquals("[b] 저장 순서", listOf("loop", "dispose"), rig.callers())
            assertSame("[b] 마지막 저장이 최신 편집이 아님", latest, rig.saveCalls.last().document)
        } finally {
            rig.releaseAll()
            loop.cancel()
            mainLooper.idle()
        }
    }

    @Test
    fun `c 대조 — ON_PAUSE flush 가 IO 에서 단독 보유하면 onDispose flush 가 반환한다`() {
        val rig = Rig()
        val onPause = onPauseScope()
        try {
            rig.edit(1L)
            onPause.launch(NonCancellable) { rig.controller.flushNow() }
            awaitEntry("c", rig.saveEntered)
            val latest = rig.edit(2L)

            val result = disposeFlushOnMain(rig.controller)
            drainMain()

            assertReturnedInBudget("c", result, rig)
            assertEquals("[c] 저장 순서", listOf("onPause", "dispose"), rig.callers())
            assertSame("[c] 마지막 저장이 최신 편집이 아님", latest, rig.saveCalls.last().document)
        } finally {
            rig.releaseAll()
            onPause.cancel()
            mainLooper.idle()
        }
    }

    @Test
    fun `e 대조 — 루프가 아직 debounce 중이면 ON_PAUSE 보유 뒤 onDispose flush 가 반환한다`() {
        val rig = Rig(holdFirstSave = true)
        val loop = loopScope()
        val onPause = onPauseScope()
        try {
            rig.controller.start(loop)
            rig.edit(1L)
            onPause.launch(NonCancellable) { rig.controller.flushNow() }
            awaitEntry("e", rig.saveEntered)
            val latest = rig.edit(2L)
            releaseLater(rig)

            val result = disposeFlushOnMain(rig.controller)
            drainMain()

            assertReturnedInBudget("e", result, rig)
            assertEquals("[e] 저장 순서", listOf("onPause", "dispose"), rig.callers())
            assertSame("[e] 마지막 저장이 최신 편집이 아님", latest, rig.saveCalls.last().document)
        } finally {
            rig.releaseAll()
            onPause.cancel()
            loop.cancel()
            mainLooper.idle()
        }
    }
}
