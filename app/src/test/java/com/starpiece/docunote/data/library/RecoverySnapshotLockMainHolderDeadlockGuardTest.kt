package com.starpiece.docunote.data.library

import android.os.Looper
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.library.model.SaveFailureKind
import com.starpiece.docunote.domain.library.model.SaveFailureReason
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import com.starpiece.docunote.record

/**
 * 화면 이탈 flush 와 복구 스냅샷 저장소 잠금 보유자의 교착 가드 — 실제 Android Main looper 위에서 잰다.
 *
 * # 재는 성질
 *
 * Editor 화면이 사라질 때 onDispose 는 Main 을 `runBlocking` 으로 막은 채 저장하고, 저장이 실패하면 그 사슬이
 * 복구 스냅샷 기록([SidecarRecoverySnapshotStore.record])을 지난다. 이 저장소는 모든 연산을 자기 잠금으로
 * 직렬화하고, 이름 변경의 재기록([SidecarRecoverySnapshotStore.rewriteMainPreservingLineage])은 그 잠금을 쥔 채
 * 본 파일을 쓴다. 잠금이 IO 전환 바깥(호출자 디스패처)에서 열리면, Main 코루틴에서 시작한 재기록이 쓰기를 마치고
 * 잠금을 놓으려 할 때 Main 을 필요로 한다 — Main 이 기록으로 막혀 있으면 기록은 그 잠금을 영원히 기다린다. 이
 * 클래스는 그 상황을 만들고 기록이 예산 안에 반환하는지와 기록이 반영되는지를 단언한다.
 *
 * # 다리
 *
 * - `h` — Main 코루틴의 재기록이 잠금을 쥔 채 IO 에서 쓰는 중에 Main 을 막고 기록
 * - `i` — 인접 안전 대조: 재기록이 IO 코루틴에서 돌면 같은 기록이 반환한다
 *
 * # 순서 고정
 *
 * 재기록의 쓰기는 진입 래치를 내린 뒤 hold 래치가 풀릴 때까지 IO 에 붙잡힌다. 래치는 Main 이 아닌 스레드가
 * [HOLDER_RELEASE_DELAY_MS] 뒤에 푼다(Main 은 기록으로 막혀 있다).
 */
@RunWith(RobolectricTestRunner::class)
class RecoverySnapshotLockMainHolderDeadlockGuardTest : BaseTest() {

    private companion object {
        /** 무한 대기를 끊는 관측 상한. 기대값이 아니다. */
        const val OBSERVE_CAP_MS = 5_000L

        /** 기록 반환 예산. */
        const val RECORD_RETURN_BUDGET_MS = 2_000L

        /** 붙잡아 둔 재기록의 쓰기를 다른 스레드가 놓기까지의 지연. */
        const val HOLDER_RELEASE_DELAY_MS = 200L

        /** 진입 래치 대기 상한 — 넘으면 다리 구성 실패. 기대값이 아니다. */
        const val ENTRY_AWAIT_MS = 2_000L

        const val ITEM_ID = "lock-main-holder-item"
        const val BASELINE_MTIME = 1_000_000_000_000L
        const val REWRITTEN_MTIME = 2_000_000_000_000L
        const val FIRST_FAILED_AT = 1_000L
        const val SECOND_FAILED_AT = 2_000L
    }

    private lateinit var fixture: RecoverySidecarTestFixture
    private val writeEntered = CountDownLatch(1)
    private val holdLatch = CountDownLatch(1)
    private val reason = SaveFailureReason(SaveFailureKind.INTERNAL, "simulated")

    private val mainLooper get() = shadowOf(Looper.getMainLooper())

    @Before
    fun setUp() {
        fixture = RecoverySidecarTestFixture()
        val main = fixture.mainFile(ITEM_ID)
        main.parentFile?.mkdirs()
        main.writeText("main-file-content")
        main.setLastModified(BASELINE_MTIME)
        runBlocking { fixture.store.record(ITEM_ID, Document.createEmpty(), FIRST_FAILED_AT, reason) }
    }

    @After
    fun tearDown() {
        holdLatch.countDown()
        drainMain(300L)
        fixture.cleanup()
    }

    /** 재기록을 [dispatcher] 의 코루틴에서 시작하고, 그 쓰기가 IO 에 붙잡힐 때까지 기다린다. */
    private fun startRewriteHeld(dispatcher: CoroutineDispatcher): Pair<CoroutineScope, Deferred<Unit>> {
        val scope = CoroutineScope(SupervisorJob() + dispatcher + CoroutineName("library"))
        val rewrite = scope.async {
            fixture.store.rewriteMainPreservingLineage(ITEM_ID) {
                writeEntered.countDown()
                withContext(Dispatchers.IO) { holdLatch.await() }
                val main = fixture.mainFile(ITEM_ID)
                main.writeText("rewritten-main-content")
                main.setLastModified(REWRITTEN_MTIME)
                Unit
            }
        }
        assertTrue(
            "다리 구성 실패 — 재기록이 ${ENTRY_AWAIT_MS}ms 안에 쓰기에 진입하지 않음",
            writeEntered.await(ENTRY_AWAIT_MS, TimeUnit.MILLISECONDS),
        )
        Thread {
            Thread.sleep(HOLDER_RELEASE_DELAY_MS)
            holdLatch.countDown()
        }.start()
        return scope to rewrite
    }

    /** onDispose 와 같은 자리 — Main(테스트 스레드)을 막고 기록을 기다린다. 반환 여부와 대기 시간. */
    private fun recordOnMainBlocking(): Pair<Boolean, Long> {
        val startedAt = System.nanoTime()
        val returned = runBlocking(NonCancellable + CoroutineName("dispose")) {
            withTimeoutOrNull(OBSERVE_CAP_MS) {
                fixture.store.record(ITEM_ID, Document.createEmpty(), SECOND_FAILED_AT, reason)
                true
            } ?: false
        }
        return returned to (System.nanoTime() - startedAt) / 1_000_000
    }

    private fun drainMain(durationMs: Long = 1_500L) {
        val until = System.currentTimeMillis() + durationMs
        while (System.currentTimeMillis() < until) {
            mainLooper.idle()
            Thread.sleep(10)
        }
    }

    @Test
    fun `h Main 코루틴의 재기록이 잠금을 쥔 채 IO 중 — Main 의 기록이 반환한다`() {
        val (scope, rewrite) = startRewriteHeld(Dispatchers.Main.immediate)
        try {
            val (returned, waitedMs) = recordOnMainBlocking()
            drainMain()

            assertTrue(
                "[h] Main 의 기록이 예산 ${RECORD_RETURN_BUDGET_MS}ms 안에 반환하지 않음 — returned=$returned waitedMs=$waitedMs",
                returned && waitedMs <= RECORD_RETURN_BUDGET_MS,
            )
            assertTrue("[h] 재기록이 끝나지 않음", rewrite.isCompleted)
            assertEquals(
                "[h] 기록이 재기록 뒤에 반영됨",
                SECOND_FAILED_AT,
                runBlocking { fixture.store.findProposable(ITEM_ID) }?.failedAt,
            )
        } finally {
            holdLatch.countDown()
            drainMain(300L)
            scope.cancel()
        }
    }

    @Test
    fun `i 대조 — 재기록이 IO 코루틴에서 돌면 Main 의 기록이 반환한다`() {
        val (scope, rewrite) = startRewriteHeld(Dispatchers.IO)
        try {
            val (returned, waitedMs) = recordOnMainBlocking()
            drainMain()

            assertTrue(
                "[i] Main 의 기록이 예산 ${RECORD_RETURN_BUDGET_MS}ms 안에 반환하지 않음 — returned=$returned waitedMs=$waitedMs",
                returned && waitedMs <= RECORD_RETURN_BUDGET_MS,
            )
            assertTrue("[i] 재기록이 끝나지 않음", rewrite.isCompleted)
            assertEquals(
                "[i] 기록이 재기록 뒤에 반영됨",
                SECOND_FAILED_AT,
                runBlocking { fixture.store.findProposable(ITEM_ID) }?.failedAt,
            )
        } finally {
            holdLatch.countDown()
            drainMain(300L)
            scope.cancel()
        }
    }
}
