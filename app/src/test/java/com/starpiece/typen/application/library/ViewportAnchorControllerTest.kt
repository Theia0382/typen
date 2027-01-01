package com.starpiece.typen.application.library

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.PageId
import com.starpiece.typen.viewport.ViewportAnchor
import com.starpiece.typen.domain.library.repository.ViewportAnchorStore
import com.starpiece.typen.platform.logging.api.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

private val ANCHOR_A = ViewportAnchor(PageId("page-a"), 0, PointEMU(Emu(100L), Emu(200L)))
private val ANCHOR_B = ViewportAnchor(PageId("page-b"), 1, PointEMU(Emu(300L), Emu(400L)))
private val ANCHOR_C = ViewportAnchor(PageId("page-c"), 2, PointEMU(Emu(500L), Emu(600L)))
private const val ITEM_ID = "item-1"

/**
 * [ViewportAnchorController] 의 영속 대기 맵 선반영·mutex 직렬화·시도 종료 후 제거·예외 흡수
 * 계약을 검사한다.
 *
 * `runTest` 가 여는 [kotlinx.coroutines.test.TestScope] 를 그대로 `applicationScope` 로
 * 넘긴다 — 기본 디스패처가 [kotlinx.coroutines.test.StandardTestDispatcher] 라 [record] 가
 * 여는 `launch` 는 [runCurrent] / [advanceUntilIdle] 을 부르기 전까지 진행하지 않는다. 이
 * 성질로 "호출 직후, 디스패처가 아직 그 기록을 반영하지 않은 시점" 을 결정론적으로 재현한다.
 */
class ViewportAnchorControllerTest {

    /**
     * [ViewportAnchorStore] 의 제어 가능한 테스트 대역 — 실패 주입([throwOnNextWrite] /
     * [throwOnNextRead])과 [write] 진입 지연([writeGate])을 지원한다. [state] 는 실제로
     * 완료된 쓰기·삭제만 반영한다(진행 중인 [ViewportAnchorController] 의 영속 대기 맵과는
     * 별개 — 이 대역은 디스크 저장소 자체를 흉내낸다).
     */
    private class GatedViewportAnchorStore : ViewportAnchorStore {
        val state = ConcurrentHashMap<String, ViewportAnchor>()
        val writeCalls = mutableListOf<ViewportAnchor>()
        var throwOnNextWrite: Throwable? = null
        var throwOnNextRead: Throwable? = null

        /** 다음 [write] 호출이 이 값을 쥐면, 이 [CompletableDeferred] 가 완료될 때까지 대기한다. */
        var writeGate: CompletableDeferred<Unit>? = null

        override suspend fun read(itemId: String): ViewportAnchor? {
            throwOnNextRead?.let {
                throwOnNextRead = null
                throw it
            }
            return state[itemId]
        }

        override suspend fun write(itemId: String, anchor: ViewportAnchor) {
            writeGate?.let { gate ->
                writeGate = null
                gate.await()
            }
            writeCalls += anchor
            throwOnNextWrite?.let {
                throwOnNextWrite = null
                throw it
            }
            state[itemId] = anchor
        }

        override suspend fun clear(itemId: String) {
            state.remove(itemId)
        }

        override suspend fun purgeOrphans(liveItemIds: Set<String>) {
            state.keys.retainAll(liveItemIds)
        }
    }

    private class RecordingLogger : Logger {
        var errorCount = 0
            private set
        val errorMessages = mutableListOf<String>()

        override fun verbose(tag: String, message: String) {}
        override fun debug(tag: String, message: String, throwable: Throwable?) {}
        override fun info(tag: String, message: String) {}
        override fun warning(tag: String, message: String, throwable: Throwable?) {}
        override fun error(tag: String, message: String, throwable: Throwable?) {
            errorCount++
            errorMessages += message
        }
    }

    // record 직후(디스패처 미진행) read 가 맵 값을 그대로 돌려주고, 저장소는 아직 빈 상태다.
    @Test
    fun readBeforeDispatcherProgressesSeesPendingValueWhileStoreStaysEmpty() = runTest {
        val store = GatedViewportAnchorStore()
        val controller = ViewportAnchorController(store, this, RecordingLogger())

        controller.record(ITEM_ID, ANCHOR_A)

        assertThat(controller.read(ITEM_ID)).isEqualTo(ANCHOR_A)
        assertThat(store.state).isEmpty()
    }

    // record(A) 뒤 record(B) → 진행 후 저장소 = B (순서 무관 최신값 기록).
    @Test
    fun laterRecordOverridesEarlierOneAfterDispatcherAdvances() = runTest {
        val store = GatedViewportAnchorStore()
        val controller = ViewportAnchorController(store, this, RecordingLogger())

        controller.record(ITEM_ID, ANCHOR_A)
        controller.record(ITEM_ID, ANCHOR_B)
        advanceUntilIdle()

        assertThat(store.state[ITEM_ID]).isEqualTo(ANCHOR_B)
        assertThat(controller.read(ITEM_ID)).isEqualTo(ANCHOR_B)
    }

    // record(A) 뒤 record(null) → 진행 후 저장소는 비워진다.
    @Test
    fun recordNullAfterRecordClearsStoreAfterDispatcherAdvances() = runTest {
        val store = GatedViewportAnchorStore()
        val controller = ViewportAnchorController(store, this, RecordingLogger())

        controller.record(ITEM_ID, ANCHOR_A)
        controller.record(ITEM_ID, null)
        advanceUntilIdle()

        assertThat(store.state.containsKey(ITEM_ID)).isFalse()
        assertThat(controller.read(ITEM_ID)).isNull()
    }

    // write 가 IOException 을 던지면 흡수 + logger.error 1 회, 다음 기록은 정상 반영된다.
    @Test
    fun writeFailureIsAbsorbedAndLoggedThenNextRecordStillReaches() = runTest {
        val store = GatedViewportAnchorStore()
        store.throwOnNextWrite = IOException("뷰포트 앵커 기록 실패 시뮬레이션")
        val logger = RecordingLogger()
        val controller = ViewportAnchorController(store, this, logger)

        controller.record(ITEM_ID, ANCHOR_A)
        advanceUntilIdle()

        assertThat(logger.errorCount).isEqualTo(1)
        assertThat(store.state.containsKey(ITEM_ID)).isFalse()

        controller.record(ITEM_ID, ANCHOR_B)
        advanceUntilIdle()

        assertThat(store.state[ITEM_ID]).isEqualTo(ANCHOR_B)
        assertThat(logger.errorCount).isEqualTo(1)
    }

    // 맵 미적중이면 저장소를 읽는다. 저장소가 던지면 null 로 강등하고 로그를 남긴다.
    @Test
    fun readOnPendingMissFallsBackToStoreAndAbsorbsReadFailure() = runTest {
        val store = GatedViewportAnchorStore()
        store.state[ITEM_ID] = ANCHOR_A
        val logger = RecordingLogger()
        val controller = ViewportAnchorController(store, this, logger)

        assertThat(controller.read(ITEM_ID)).isEqualTo(ANCHOR_A)
        assertThat(logger.errorCount).isEqualTo(0)

        store.throwOnNextRead = IOException("뷰포트 앵커 조회 실패 시뮬레이션")
        assertThat(controller.read(ITEM_ID)).isNull()
        assertThat(logger.errorCount).isEqualTo(1)
    }

    // CancellationException 은 흡수하지 않는다(logger.error 0 회 — 협조적 취소는 예외 처리 대상이 아니다).
    @Test
    fun cancellationDuringWriteIsNotAbsorbedOrLogged() = runTest {
        val store = GatedViewportAnchorStore()
        store.throwOnNextWrite = CancellationException("취소 시뮬레이션")
        val logger = RecordingLogger()
        val controller = ViewportAnchorController(store, this, logger)

        controller.record(ITEM_ID, ANCHOR_A)
        advanceUntilIdle()

        assertThat(logger.errorCount).isEqualTo(0)
    }

    // 첫 write 가 게이트에서 멈춘 동안 record(B) → 게이트 해제 후 mutex 직렬화로 저장소
    // 최종값 = B (첫 write 가 실제로는 이미 갱신된 최신값을 읽어 쓰므로, 경합에서 자유롭다).
    @Test
    fun mutexSerializesConcurrentPersistAttemptsSoLatestValueSurvives() = runTest {
        val store = GatedViewportAnchorStore()
        val gate = CompletableDeferred<Unit>()
        store.writeGate = gate
        val controller = ViewportAnchorController(store, this, RecordingLogger())

        controller.record(ITEM_ID, ANCHOR_A)
        runCurrent() // 첫 시도가 mutex 진입 → store.write(A) 진입 → gate 대기

        controller.record(ITEM_ID, ANCHOR_B)
        runCurrent() // 두 번째 시도는 mutex 대기(첫 시도가 아직 lock 을 쥐고 있다)

        gate.complete(Unit) // 첫 write(A) 완료 허용
        advanceUntilIdle()

        assertThat(store.state[ITEM_ID]).isEqualTo(ANCHOR_B)
        assertThat(controller.read(ITEM_ID)).isEqualTo(ANCHOR_B)
    }

    // 첫 시도가 B 를 쓰는 동안 앞서 기록했던 A 와 같은 값이 다시 기록되면, 그 A 는 첫 시도가
    // 읽어 쓴 값(B)이 아니므로 첫 시도의 종료가 맵에서 빼지 않는다 — 뒤 시도가 A 를 반영한다.
    // 시도 종료 시 "이 호출이 적었던 값" 으로 지우면 같은 값의 재기록이 쓰이지 못한 채 맵에서
    // 사라져 저장소에 B 가 남는다.
    @Test
    fun reRecordingEqualValueDuringInFlightWriteOfAnotherValueStillReachesStore() = runTest {
        val store = GatedViewportAnchorStore()
        val gate = CompletableDeferred<Unit>()
        store.writeGate = gate
        val controller = ViewportAnchorController(store, this, RecordingLogger())

        controller.record(ITEM_ID, ANCHOR_A)
        controller.record(ITEM_ID, ANCHOR_B)
        runCurrent() // 첫 시도가 맵 최신값 B 를 읽어 store.write(B) 진입 → gate 대기, 둘째 시도는 mutex 대기

        controller.record(ITEM_ID, ANCHOR_A)
        runCurrent() // 셋째 시도도 mutex 대기

        gate.complete(Unit)
        advanceUntilIdle()

        assertThat(store.writeCalls).containsExactly(ANCHOR_B, ANCHOR_A).inOrder()
        assertThat(store.state[ITEM_ID]).isEqualTo(ANCHOR_A)
        assertThat(controller.read(ITEM_ID)).isEqualTo(ANCHOR_A)
    }

    // 시도가 끝난 항목은 맵에서 빠진다: 저장소를 우회로 바꾸면 read 가 그 값을 그대로
    // 본다. write 실패 뒤에도 맵에서 빠져, read 는 저장소의 (변경되지 않은) 기존 값을 본다.
    @Test
    fun afterAttemptFinishesReadFallsThroughToStoreEvenAfterFailure() = runTest {
        val store = GatedViewportAnchorStore()
        val logger = RecordingLogger()
        val controller = ViewportAnchorController(store, this, logger)

        controller.record(ITEM_ID, ANCHOR_A)
        advanceUntilIdle()
        assertThat(controller.read(ITEM_ID)).isEqualTo(ANCHOR_A)

        // 저장소를 우회로 바꿔 둔다 — 맵에는 더 이상 이 항목이 없으므로 read 는 그대로 본다.
        store.state[ITEM_ID] = ANCHOR_C
        assertThat(controller.read(ITEM_ID)).isEqualTo(ANCHOR_C)

        // write 실패 뒤에도 맵에서 빠져, read 는 저장소의 기존 값(C, 실패한 기록으로 갱신되지
        // 않은 값)을 그대로 본다.
        store.throwOnNextWrite = IOException("뷰포트 앵커 기록 실패 시뮬레이션")
        controller.record(ITEM_ID, ANCHOR_B)
        advanceUntilIdle()

        assertThat(logger.errorCount).isEqualTo(1)
        assertThat(controller.read(ITEM_ID)).isEqualTo(ANCHOR_C)
    }
}
