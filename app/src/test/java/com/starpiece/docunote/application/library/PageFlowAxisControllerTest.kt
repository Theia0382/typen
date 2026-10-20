package com.starpiece.docunote.application.library

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.library.repository.PageFlowAxisStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

private const val ITEM_ID = "item-1"

/**
 * [PageFlowAxisController] — 영속 대기 맵 선반영 · 순서 무관 최신값 기록 · 시도 종료 후 제거 · 예외 흡수.
 *
 * `runTest` 의 [kotlinx.coroutines.test.TestScope] 를 `applicationScope` 로 넘긴다 — [PageFlowAxisController.record]
 * 의 `launch` 는 [runCurrent] / [advanceUntilIdle] 전까지 진행하지 않아 "호출 직후, 아직 디스크에 닿지 않은 창" 을
 * 결정론적으로 재현한다.
 */
class PageFlowAxisControllerTest {

    /** 실제로 완료된 쓰기만 [state] 에 반영하는 대역 — 실패 주입과 쓰기 진입 지연을 지원한다. */
    private class GatedStore : PageFlowAxisStore {
        val state = ConcurrentHashMap<String, PageFlowAxis>()
        val writeCalls = mutableListOf<PageFlowAxis>()
        var throwOnNextWrite: Throwable? = null
        var throwOnNextRead: Throwable? = null
        var writeGate: CompletableDeferred<Unit>? = null

        override suspend fun read(itemId: String): PageFlowAxis? {
            throwOnNextRead?.let { throwOnNextRead = null; throw it }
            return state[itemId]
        }

        override suspend fun write(itemId: String, axis: PageFlowAxis) {
            writeGate?.let { gate -> writeGate = null; gate.await() }
            writeCalls += axis
            throwOnNextWrite?.let { throwOnNextWrite = null; throw it }
            state[itemId] = axis
        }

        override suspend fun clear(itemId: String) {
            state.remove(itemId)
        }

        override suspend fun purgeOrphans(liveItemIds: Set<String>) {
            state.keys.retainAll(liveItemIds)
        }
    }

    private class CountingLogger : Logger {
        var errorCount = 0
            private set

        override fun verbose(tag: String, message: String) {}
        override fun debug(tag: String, message: String, throwable: Throwable?) {}
        override fun info(tag: String, message: String) {}
        override fun warning(tag: String, message: String, throwable: Throwable?) {}
        override fun error(tag: String, message: String, throwable: Throwable?) {
            errorCount++
        }
    }

    /** 기록 직후(디스패처 미진행) 조회는 맵 값을 돌려주고 저장소는 아직 비어 있다. */
    @Test
    fun readBeforePersistSeesPendingValue() = runTest {
        val store = GatedStore()
        val controller = PageFlowAxisController(store, this, CountingLogger())

        controller.record(ITEM_ID, PageFlowAxis.HORIZONTAL)

        assertThat(controller.read(ITEM_ID)).isEqualTo(PageFlowAxis.HORIZONTAL)
        assertThat(store.state).isEmpty()
        advanceUntilIdle()
        assertThat(store.state[ITEM_ID]).isEqualTo(PageFlowAxis.HORIZONTAL)
    }

    /** 첫 쓰기가 저장소에 걸린 사이 두 번째 기록이 오면 최종 저장 값은 마지막 기록이다. */
    @Test
    fun laterRecordWinsWhileEarlierWriteIsBlocked() = runTest {
        val store = GatedStore()
        val gate = CompletableDeferred<Unit>()
        store.writeGate = gate
        val controller = PageFlowAxisController(store, this, CountingLogger())

        controller.record(ITEM_ID, PageFlowAxis.HORIZONTAL)
        runCurrent()
        controller.record(ITEM_ID, PageFlowAxis.VERTICAL)
        assertThat(controller.read(ITEM_ID)).isEqualTo(PageFlowAxis.VERTICAL)
        gate.complete(Unit)
        advanceUntilIdle()

        assertThat(store.state[ITEM_ID]).isEqualTo(PageFlowAxis.VERTICAL)
    }

    /** 쓰기 실패는 흡수되고 로그가 남으며, 시도가 끝나 맵에서 빠지면 조회는 저장소(기록 없음 → null)를 본다. */
    @Test
    fun writeFailureIsAbsorbedAndPendingEntryIsDropped() = runTest {
        val store = GatedStore()
        store.throwOnNextWrite = IOException("디스크 가득")
        val logger = CountingLogger()
        val controller = PageFlowAxisController(store, this, logger)

        controller.record(ITEM_ID, PageFlowAxis.HORIZONTAL)
        advanceUntilIdle()

        assertThat(logger.errorCount).isEqualTo(1)
        assertThat(controller.read(ITEM_ID)).isNull()
    }

    /** 저장소 조회 실패는 흡수되고 null(앱 기본 축으로 연다)로 강등된다. */
    @Test
    fun readFailureIsAbsorbedAsNull() = runTest {
        val store = GatedStore()
        store.state[ITEM_ID] = PageFlowAxis.HORIZONTAL
        store.throwOnNextRead = IOException("읽기 실패")
        val logger = CountingLogger()
        val controller = PageFlowAxisController(store, this, logger)

        assertThat(controller.read(ITEM_ID)).isNull()
        assertThat(logger.errorCount).isEqualTo(1)
        // 대조 — 다음 조회는 저장소 값을 읽는다.
        assertThat(controller.read(ITEM_ID)).isEqualTo(PageFlowAxis.HORIZONTAL)
    }
}
