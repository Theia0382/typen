package com.starpiece.docunote.application.autosave

import com.starpiece.docunote.domain.common.logging.NoOpLogger
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.domain.library.repository.SaveFailureRecord
import com.starpiece.docunote.domain.library.repository.SaveFailureStore
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * [AutoSaveController] 단위 테스트 — T5(저장 실패 주입) / T6(배선·무음화) / T7(취소 rethrow) /
 * T8(가상시간 루프 거동).
 *
 * 모든 시간 판정은 [runTest] 의 가상시간(`kotlinx-coroutines-test`)으로 결정론 검증한다 —
 * 벽시계를 참조하지 않는다.
 *
 * [AutoSaveController.start] 로 시작한 루프는 `while(isActive)` 무한 루프라 `runTest` 가
 * "테스트 종료 시 미완료 코루틴 없음" 을 검사할 때 걸린다 — 각 테스트는 [AutoSaveController.start]
 * 가 반환하는 [kotlinx.coroutines.Job] 을 캡처해 마지막에 `cancelAndJoin()` 으로 명시 종료한다.
 */
class AutoSaveControllerTest {

    private val itemId = "item-1"
    private lateinit var documentVersion: MutableStateFlow<Long>
    private var currentDocumentValue: Document = Document.createEmpty()
    private lateinit var libraryRepository: LibraryRepository
    private lateinit var saveFailureStore: FakeSaveFailureStore
    private lateinit var controller: AutoSaveController

    @Before
    fun setUp() {
        documentVersion = MutableStateFlow(0L)
        libraryRepository = mockk(relaxed = true)
        saveFailureStore = FakeSaveFailureStore()
        controller = AutoSaveController(
            itemId = itemId,
            documentVersion = documentVersion,
            currentDocument = { currentDocumentValue },
            libraryRepository = libraryRepository,
            saveFailureStore = saveFailureStore,
            logger = NoOpLogger,
        )
    }

    // ========================================
    // T5 — 저장 실패 주입 가드
    // ========================================

    @Test
    fun t5_failedSave_doesNotPropagate_transitionsToError_recordsFailureOnce() = runTest {
        coEvery { libraryRepository.saveDocument(any(), any()) } throws RuntimeException("disk full")
        val loopJob = controller.start(this)

        documentVersion.value = 1L
        advanceUntilIdle()

        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any()) }
        assertTrue(controller.savingState.value is SavingState.Error)
        assertEquals(1, saveFailureStore.recordCalls.size)
        assertEquals(itemId, saveFailureStore.recordCalls[0].first)
        loopJob.cancelAndJoin()
    }

    @Test
    fun t5_persistentFailure_doesNotStormSaveOrRecord_across60sVirtualTime() = runTest {
        coEvery { libraryRepository.saveDocument(any(), any()) } throws RuntimeException("disk full")
        val loopJob = controller.start(this)

        documentVersion.value = 1L
        advanceUntilIdle()
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any()) }
        assertEquals(1, saveFailureStore.recordCalls.size)

        // version 무증가 상태에서 60초 가상시간 경과 — lastFailedVersion 재진입 경계가
        // 루프의 재진입 자체를 막으므로 saveDocument/record 추가 호출이 없어야 한다.
        advanceTimeBy(60_000L)
        advanceUntilIdle()

        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any()) }
        assertEquals(1, saveFailureStore.recordCalls.size)
        loopJob.cancelAndJoin()
    }

    @Test
    fun t5_versionIncreaseAfterFailure_naturallyRetries_andSucceeds() = runTest {
        coEvery { libraryRepository.saveDocument(any(), any()) } throws RuntimeException("disk full")
        val loopJob = controller.start(this)
        documentVersion.value = 1L
        advanceUntilIdle()
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any()) }

        coEvery { libraryRepository.saveDocument(any(), any()) } returns Unit
        documentVersion.value = 2L
        advanceUntilIdle()

        coVerify(exactly = 2) { libraryRepository.saveDocument(itemId, any()) }
        assertEquals(SavingState.Idle, controller.savingState.value)
        assertEquals(listOf(itemId), saveFailureStore.clearCalls)
        loopJob.cancelAndJoin()
    }

    @Test
    fun t5_flushNow_bypassesFailureBackoff_lastChanceRetry() = runTest {
        var attempt = 0
        coEvery { libraryRepository.saveDocument(any(), any()) } coAnswers {
            attempt += 1
            if (attempt == 1) throw RuntimeException("disk full")
        }
        val loopJob = controller.start(this)
        documentVersion.value = 1L
        advanceUntilIdle()
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any()) }
        assertTrue(controller.savingState.value is SavingState.Error)

        // 재시도 미도입 방침의 잔존 창 재현 — 새 mutation 없이 명시 flushNow (onDispose 의 마지막 기회)
        controller.flushNow()

        coVerify(exactly = 2) { libraryRepository.saveDocument(itemId, any()) }
        assertEquals(SavingState.Idle, controller.savingState.value)
        loopJob.cancelAndJoin()
    }

    // ========================================
    // T6 — 배선 · 무음화 계약
    // ========================================

    @Test
    fun t6_wiring_savesViaSaveDocumentWithExactItemIdAndDocument() = runTest {
        val loopJob = controller.start(this)
        documentVersion.value = 1L
        advanceUntilIdle()

        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, currentDocumentValue) }
        loopJob.cancelAndJoin()
    }

    @Test
    fun t6_silentFailure_nonPropagating_butObservableViaStateAndRecord() = runTest {
        coEvery { libraryRepository.saveDocument(any(), any()) } throws RuntimeException("boom")
        val loopJob = controller.start(this)

        documentVersion.value = 1L
        // 예외가 테스트 코루틴으로 전파되지 않는다 — advanceUntilIdle 이 예외 없이 반환.
        advanceUntilIdle()

        assertTrue(controller.savingState.value is SavingState.Error)
        assertEquals(1, saveFailureStore.recordCalls.size)
        loopJob.cancelAndJoin()
    }

    // ========================================
    // T7 — CancellationException rethrow
    // ========================================

    @Test
    fun t7_cancellationException_rethrown_noAbsorptionSideEffects() = runTest {
        coEvery { libraryRepository.saveDocument(any(), any()) } throws CancellationException("cancelled")
        documentVersion.value = 1L

        // runTest 본체에서 직접 던지면 테스트 코루틴 자체의 취소로 흡수되어 단언이 무의미해지므로,
        // 별도 job 으로 격리해 그 job 이 취소 상태로 완료되는지로 rethrow 를 관측한다.
        val job = launch {
            controller.flushNow()
        }
        job.join()

        assertTrue("rethrow 된 CancellationException 이 격리된 job 을 취소 상태로 완료시켜야 한다", job.isCancelled)
        // 흡수 분기(catch Throwable) 미실행의 부작용 부재
        assertFalse(controller.savingState.value is SavingState.Error)
        assertEquals(0, saveFailureStore.recordCalls.size)

        // savedVersion 무변 검증 — 간접(행동) 확인: 이후 정상 저장이 실제로 재시도되어야 한다.
        // savedVersion 이 취소된 시도에도 잘못 갱신됐다면 이 후속 flushNow 는 no-op 이 되어
        // saveDocument 총 호출 수가 1(취소된 시도)에 머문다.
        coEvery { libraryRepository.saveDocument(any(), any()) } returns Unit
        controller.flushNow()
        coVerify(exactly = 2) { libraryRepository.saveDocument(itemId, any()) }
    }

    // ========================================
    // T8 — 가상시간 루프 거동
    // ========================================

    @Test
    fun t8_debounceSettles_afterTwoSecondsOfNoChange_savesOnce() = runTest {
        val loopJob = controller.start(this)
        documentVersion.value = 1L

        advanceTimeBy(AutoSaveController.DEBOUNCE_MS - 100)
        runCurrent()
        coVerify(exactly = 0) { libraryRepository.saveDocument(any(), any()) }

        advanceTimeBy(200)
        runCurrent()
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any()) }
        loopJob.cancelAndJoin()
    }

    @Test
    fun t8_continuousSubDebounceMutation_forcesSaveAtMaxWait_exactlyOnce() = runTest {
        val loopJob = controller.start(this)

        val stepMs = 500L
        val steps = (AutoSaveController.MAX_WAIT_MS / stepMs).toInt() + 4
        var v = 0L
        repeat(steps) {
            v += 1
            documentVersion.value = v
            advanceTimeBy(stepMs)
            runCurrent()
        }

        // 매 500ms 마다 mutation 이 발생해 debounce(2s) 는 계속 리셋되지만, MAX_WAIT(10s) 상한이
        // 연속 입력 중에도 저장을 강제한다 — 이 구간 안에서 정확히 1회.
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any()) }
        loopJob.cancelAndJoin()
    }

    @Test
    fun t8_mutationDuringSave_staysDirty_triggersFollowupSave() = runTest {
        coEvery { libraryRepository.saveDocument(any(), any()) } coAnswers { delay(500) }
        val loopJob = controller.start(this)

        documentVersion.value = 1L
        advanceTimeBy(AutoSaveController.DEBOUNCE_MS)
        runCurrent() // saveOnce 진입 — saveDocument 의 delay(500) 진행 중

        documentVersion.value = 2L // 저장 도중 발생한 mutation
        advanceTimeBy(500)
        runCurrent() // 첫 저장 완료 (version=1 스냅샷)
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any()) }

        // 저장 도중 mutation 은 dirty 로 남아 후속 debounce 사이클이 재저장한다.
        advanceTimeBy(AutoSaveController.DEBOUNCE_MS)
        runCurrent()
        coVerify(exactly = 2) { libraryRepository.saveDocument(itemId, any()) }
        loopJob.cancelAndJoin()
    }

    @Test
    fun t8_flushNow_noOpWhenNotDirty() = runTest {
        controller.flushNow()
        coVerify(exactly = 0) { libraryRepository.saveDocument(any(), any()) }
    }

    @Test
    fun t8_concurrentEntryPoints_serializeViaMutex_noConcurrentSaveDocument() = runTest {
        var concurrent = 0
        var maxConcurrent = 0
        coEvery { libraryRepository.saveDocument(any(), any()) } coAnswers {
            concurrent += 1
            maxConcurrent = maxOf(maxConcurrent, concurrent)
            delay(200)
            concurrent -= 1
        }

        documentVersion.value = 1L
        val flushA = launch { controller.flushNow() }
        val flushB = launch { controller.flushNow() }
        val loopJob = controller.start(this)
        advanceUntilIdle()
        flushA.join()
        flushB.join()

        assertEquals("mutex 직렬화 위반 — 동시 saveDocument 실행 관측", 1, maxConcurrent)
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any()) }
        loopJob.cancelAndJoin()
    }

    @Test
    fun t8_flushDuringLoopSave_waitsForLock_thenNoOps_noDuplicateWrite() = runTest {
        coEvery { libraryRepository.saveDocument(any(), any()) } coAnswers { delay(1_500) }
        val loopJob = controller.start(this)

        documentVersion.value = 1L
        advanceTimeBy(AutoSaveController.DEBOUNCE_MS)
        runCurrent() // 루프가 saveOnce 진입 — mutex 보유, delay(1500) 진행 중

        val flushJob = launch { controller.flushNow() } // lock 대기
        advanceTimeBy(1_500)
        runCurrent()
        flushJob.join()

        // lock 획득 후 dirty 가 이미 무효(루프의 저장이 savedVersion 을 이미 갱신)라 no-op.
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any()) }
        loopJob.cancelAndJoin()
    }

    @Test
    fun t8_persistentFailure_loopPerspective_noSaveStorm() = runTest {
        coEvery { libraryRepository.saveDocument(any(), any()) } throws RuntimeException("disk full")
        val loopJob = controller.start(this)

        documentVersion.value = 1L
        advanceUntilIdle()
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any()) }

        advanceTimeBy(30_000L)
        advanceUntilIdle()

        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any()) }
        loopJob.cancelAndJoin()
    }
}

/** [SaveFailureStore] 의 호출 기록 fake — T5/T6/T7 의 관측 지점. */
private class FakeSaveFailureStore : SaveFailureStore {
    val recordCalls = mutableListOf<Pair<String, SaveFailureRecord>>()
    val clearCalls = mutableListOf<String>()
    private val records = mutableMapOf<String, SaveFailureRecord>()

    override suspend fun record(itemId: String, record: SaveFailureRecord) {
        recordCalls += itemId to record
        records[itemId] = record
    }

    override suspend fun clear(itemId: String) {
        clearCalls += itemId
        records.remove(itemId)
    }

    override suspend fun get(itemId: String): SaveFailureRecord? = records[itemId]
}
