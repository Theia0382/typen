package com.starpiece.typen.application.autosave

import com.starpiece.typen.core.document.body.BodyOrigins
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.testing.saveDocument
import com.starpiece.typen.domain.library.model.SaveFailureKind
import com.starpiece.typen.domain.library.model.SaveFailureReason
import com.starpiece.typen.domain.library.repository.LibraryRepository
import com.starpiece.typen.domain.library.repository.RecoverySnapshotMeta
import com.starpiece.typen.domain.library.repository.RecoverySnapshotStore
import com.starpiece.typen.domain.library.repository.SaveDocumentOutcome
import com.starpiece.typen.domain.library.repository.SaveFailureRecord
import com.starpiece.typen.domain.library.repository.SaveFailureStore
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.core.document.testing.TestBodies
import com.starpiece.typen.platform.logging.api.testing.RecordingLogger
import com.starpiece.typen.record
import com.starpiece.typen.saveDocument
import com.starpiece.typen.core.document.body.BodyLookup
import com.starpiece.typen.core.document.repository.OpenedDocument

/**
 * [AutoSaveController] 단위 테스트 — T5(저장 실패 주입) / F1(실패 처리 순서) / T6(배선·무음화) /
 * T7(취소 rethrow) / D-1(취소 시 상태 복원) / C-2(noOp 계약) / T8(가상시간 루프 거동) /
 * T-AC1(복구 스냅샷 기록·TARGET_ABSENT latch, D1/D9).
 *
 * 모든 시간 판정은 [runTest] 의 가상시간(`kotlinx-coroutines-test`)으로 결정론 검증한다 —
 * 벽시계를 참조하지 않는다.
 *
 * [AutoSaveController.start] 로 시작한 루프는 `while(isActive)` 무한 루프라 `runTest` 가
 * "테스트 종료 시 미완료 코루틴 없음" 을 검사할 때 걸린다 — 각 테스트는 [AutoSaveController.start]
 * 가 반환하는 [kotlinx.coroutines.Job] 을 캡처해 마지막에 `cancelAndJoin()` 으로 명시 종료한다.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class AutoSaveControllerTest {

    private val itemId = "item-1"
    private lateinit var documentVersion: MutableStateFlow<Long>
    private var currentDocumentValue: Document = Document.createEmpty()
    private lateinit var libraryRepository: LibraryRepository
    private lateinit var saveFailureStore: FakeSaveFailureStore
    private lateinit var recoverySnapshotStore: FakeRecoverySnapshotStore
    private lateinit var recordingLogger: RecordingLogger
    private lateinit var controller: AutoSaveController

    /** 컨트롤러의 잠금 디스패처와 `runTest` 가 공유하는 디스패처 — 잠금 구간까지 가상 시간에 둔다. */
    private lateinit var testDispatcher: TestDispatcher

    @Before
    fun setUp() {
        documentVersion = MutableStateFlow(0L)
        libraryRepository = mockk(relaxed = true)
        saveFailureStore = FakeSaveFailureStore()
        recoverySnapshotStore = FakeRecoverySnapshotStore()
        recordingLogger = RecordingLogger()
        testDispatcher = StandardTestDispatcher()
        controller = AutoSaveController(
            itemId = itemId,
            documentVersion = documentVersion,
            currentDocument = { currentDocumentValue },
            libraryRepository = libraryRepository,
            saveFailureStore = saveFailureStore,
            recoverySnapshotStore = recoverySnapshotStore,
            logger = recordingLogger,
            lockDispatcher = testDispatcher,
            bodyStore = { TestBodies.store },
        )
    }

    // ========================================
    // T5 — 저장 실패 주입 가드
    // ========================================

    @Test
    fun t5_failedSave_doesNotPropagate_transitionsToError_recordsFailureOnce() = runTest(testDispatcher) {
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } throws RuntimeException("disk full")
        val loopJob = controller.start(this)

        documentVersion.value = 1L
        advanceUntilIdle()

        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any(), any()) }
        assertTrue(controller.savingState.value is SavingState.Error)
        assertEquals(1, saveFailureStore.recordCalls.size)
        assertEquals(itemId, saveFailureStore.recordCalls[0].first)
        loopJob.cancelAndJoin()
    }

    @Test
    fun t5_persistentFailure_doesNotStormSaveOrRecord_across60sVirtualTime() = runTest(testDispatcher) {
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } throws RuntimeException("disk full")
        val loopJob = controller.start(this)

        documentVersion.value = 1L
        advanceUntilIdle()
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any(), any()) }
        assertEquals(1, saveFailureStore.recordCalls.size)
        assertEquals(1, recoverySnapshotStore.recordCalls.size)

        // version 무증가 상태에서 60초 가상시간 경과 — lastFailedVersion 재진입 경계가
        // 루프의 재진입 자체를 막으므로 saveDocument/record 추가 호출이 없어야 한다.
        advanceTimeBy(60_000L)
        advanceUntilIdle()

        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any(), any()) }
        assertEquals(1, saveFailureStore.recordCalls.size)
        assertEquals(
            "T-AC1-3 — 지속 실패 중에도 스냅샷 write 는 마커와 동일 상한을 공유한다 (R5)",
            1,
            recoverySnapshotStore.recordCalls.size,
        )
        loopJob.cancelAndJoin()
    }

    @Test
    fun t5_versionIncreaseAfterFailure_naturallyRetries_andSucceeds() = runTest(testDispatcher) {
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } throws RuntimeException("disk full")
        val loopJob = controller.start(this)
        documentVersion.value = 1L
        advanceUntilIdle()
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any(), any()) }

        coEvery { libraryRepository.saveDocument(any(), any(), any()) } returns SaveDocumentOutcome.SAVED
        documentVersion.value = 2L
        advanceUntilIdle()

        coVerify(exactly = 2) { libraryRepository.saveDocument(itemId, any(), any()) }
        assertEquals(SavingState.Idle, controller.savingState.value)
        assertEquals(listOf(itemId), saveFailureStore.clearCalls)
        assertEquals("성공 소거는 마커와 나란히 복구 스냅샷도 해소한다 (P9(i))", listOf(itemId), recoverySnapshotStore.clearCalls)
        loopJob.cancelAndJoin()
    }

    @Test
    fun t5_flushNow_bypassesFailureBackoff_lastChanceRetry() = runTest(testDispatcher) {
        var attempt = 0
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } coAnswers {
            attempt += 1
            if (attempt == 1) throw RuntimeException("disk full")
            SaveDocumentOutcome.SAVED
        }
        val loopJob = controller.start(this)
        documentVersion.value = 1L
        advanceUntilIdle()
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any(), any()) }
        assertTrue(controller.savingState.value is SavingState.Error)

        // 재시도 미도입 방침의 잔존 창 재현 — 새 mutation 없이 명시 flushNow (onDispose 의 마지막 기회)
        controller.flushNow()

        coVerify(exactly = 2) { libraryRepository.saveDocument(itemId, any(), any()) }
        assertEquals(SavingState.Idle, controller.savingState.value)
        loopJob.cancelAndJoin()
    }

    // ========================================
    // F1 — 실패 처리 순서 (Audit 표면화 흡수)
    // ========================================

    /**
     * F1(a): 마커 기록이 실패한 version 은 "기록됨" 으로 기억되지 않아, 같은 version 의 후속
     * [AutoSaveController.flushNow](dispose 마지막 기회)가 재기록을 시도한다.
     *
     * 정정 전에는 `lastFailedVersion` 대입이 `recordFailure` 보다 **앞** 이라, 기록이 실패해도
     * 그 version 이 "처리됨" 으로 소진되어 후속 flush 가 재기록을 건너뛰었다 — 세션 밖 표출이
     * 영구히 사라지는 경로다.
     */
    @Test
    fun f1a_failedRecord_isRetried_onNextFlushOfSameVersion() = runTest(testDispatcher) {
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } throws RuntimeException("disk full")
        saveFailureStore.recordFailuresRemaining = 1
        documentVersion.value = 1L

        controller.flushNow() // 1차 — 저장 실패 + 마커 기록도 실패(흡수)
        assertEquals(1, saveFailureStore.recordCalls.size)
        assertNull("기록이 실패했으므로 마커는 남지 않아야 한다", saveFailureStore.get(itemId))

        controller.flushNow() // 2차 — 같은 version 의 마지막 기회 flush
        assertEquals("같은 version 이어도 미기록 상태면 재기록을 시도해야 한다", 2, saveFailureStore.recordCalls.size)
        assertNotNull("2차 시도는 성공해 마커가 남아야 한다", saveFailureStore.get(itemId))
        assertTrue(controller.savingState.value is SavingState.Error)
    }

    /**
     * F1(a) 이면: 기록이 **성공한** version 은 재기록하지 않는다 — 재기록 허용이 "동일 실패
     * 재write 금지"(마커 폭주 차단) 성질을 무너뜨리지 않음을 고정한다.
     */
    @Test
    fun f1a_successfullyRecordedVersion_isNotRewritten_onRepeatedFlush() = runTest(testDispatcher) {
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } throws RuntimeException("disk full")
        documentVersion.value = 1L

        controller.flushNow()
        controller.flushNow()
        controller.flushNow()

        coVerify(exactly = 3) { libraryRepository.saveDocument(itemId, any(), any()) }
        assertEquals("기록에 성공한 version 은 재기록 대상이 아니다", 1, saveFailureStore.recordCalls.size)
    }

    /**
     * F1(b): 저장 성공 후의 마커 해소([SaveFailureStore.clear]) 실패는 저장 성공 판정을
     * 뒤집지 않는다 — [SavingState.Idle] 유지 + 실패 기록 미발생.
     *
     * 정정 전에는 `clear` 가 저장 try 블록 안에 있어, 해소 I/O 실패가 저장 실패로 오인되어
     * (i) 성공한 저장이 Error 로 표시되고 (ii) 방금 성공한 저장에 대해 실패 마커가 기록됐다.
     */
    @Test
    fun f1b_clearFailureAfterSuccessfulSave_keepsIdle_andRecordsNoFailure() = runTest(testDispatcher) {
        saveFailureStore.clearThrows = true
        documentVersion.value = 1L

        controller.flushNow()

        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any(), any()) }
        assertEquals(listOf(itemId), saveFailureStore.clearCalls)
        assertEquals(
            "T-I3a — 마커 clear 가 던져도 복구 스냅샷 clear 는 개별 흡수라 도달한다 (I-3)",
            listOf(itemId),
            recoverySnapshotStore.clearCalls,
        )
        assertEquals(
            "저장은 성공했다 — 해소 실패가 상태를 Error 로 되돌리면 안 된다",
            SavingState.Idle,
            controller.savingState.value,
        )
        assertEquals("성공한 저장에 대해 실패 마커를 기록하면 안 된다", 0, saveFailureStore.recordCalls.size)

        // 성공 확정(savedVersion 갱신)도 뒤집히지 않았다 — 같은 version 재flush 는 no-op.
        controller.flushNow()
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any(), any()) }
    }

    // ========================================
    // T6 — 배선 · 무음화 계약
    // ========================================

    @Test
    fun t6_wiring_savesViaSaveDocumentWithExactItemIdAndDocument() = runTest(testDispatcher) {
        val loopJob = controller.start(this)
        documentVersion.value = 1L
        advanceUntilIdle()

        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, currentDocumentValue, any()) }
        loopJob.cancelAndJoin()
    }

    @Test
    fun t6_silentFailure_nonPropagating_butObservableViaStateAndRecord() = runTest(testDispatcher) {
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } throws RuntimeException("boom")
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
    fun t7_cancellationException_rethrown_noAbsorptionSideEffects() = runTest(testDispatcher) {
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } throws CancellationException("cancelled")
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
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } returns SaveDocumentOutcome.SAVED
        controller.flushNow()
        coVerify(exactly = 2) { libraryRepository.saveDocument(itemId, any(), any()) }
    }

    /**
     * D-1: 취소된 저장 시도는 [SavingState.Saving] 을 고착시키지 않는다 — rethrow 직전
     * 시도 **직전 상태**로 복원한다.
     *
     * 고착되면 AppBar 가 영구 "저장 중" 을 표시한다 (실제 저장은 일어나지 않은 채).
     */
    @Test
    fun d1_cancellationDuringSave_restoresPreSaveState_notStuckInSaving() = runTest(testDispatcher) {
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } throws CancellationException("cancelled")
        documentVersion.value = 1L

        val job = launch { controller.flushNow() }
        job.join()

        assertTrue(job.isCancelled)
        assertEquals(
            "취소된 시도가 Saving 을 고착시키면 AppBar 가 영구 '저장 중' 을 표시한다",
            SavingState.Idle,
            controller.savingState.value,
        )
    }

    /**
     * D-1 이면: 복원 대상은 "직전 상태" 이므로, 직전이 [SavingState.Error] 였다면 그 실패
     * 표면화가 취소로 지워지지 않는다.
     */
    @Test
    fun d1_cancellationDuringSave_preservesPriorErrorSurface() = runTest(testDispatcher) {
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } throws RuntimeException("disk full")
        documentVersion.value = 1L
        controller.flushNow()
        assertEquals(
            SavingState.Error(DISK_FULL_REASON, snapshotPreserved = true, settled = true, failedVersion = 1L),
            controller.savingState.value,
        )

        coEvery { libraryRepository.saveDocument(any(), any(), any()) } throws CancellationException("cancelled")
        documentVersion.value = 2L
        val job = launch { controller.flushNow() }
        job.join()

        assertTrue(job.isCancelled)
        assertEquals(
            "취소는 직전 실패 표면화를 지우지 않는다",
            SavingState.Error(DISK_FULL_REASON, snapshotPreserved = true, settled = true, failedVersion = 1L),
            controller.savingState.value,
        )
    }

    // ========================================
    // C-2 — noOp() 계약 (구성 불변식)
    // ========================================

    /**
     * C-2: [AutoSaveController.noOp] 는 저장 호출 0 / 상태 항상 [SavingState.Idle] /
     * [AutoSaveController.flushNow] 무예외를 **구성으로** 보장한다.
     *
     * 고정 `documentVersion` 이라 dirty 가 될 수 없으므로 `UnreachableLibraryRepository` 는
     * 도달 불가다. 만약 도달하면 그 `error(...)` 가 `saveLocked` 의 흡수 분기로 잡혀
     * [SavingState.Error] 로 나타나므로, 아래 Idle 단언이 그 구성 붕괴의 탐지기가 된다
     * (A-2 LSP 지적의 상쇄 지점 — 도달 불가성을 행동으로 고정한다).
     */
    @Test
    fun c2_noOpController_neverSaves_staysIdle_across60sVirtualTime() = runTest(testDispatcher) {
        val noOp = AutoSaveController.noOp()
        val loopJob = noOp.start(this)

        noOp.markInstalled()
        noOp.flushNow() // 무예외
        assertEquals(SavingState.Idle, noOp.savingState.value)

        advanceTimeBy(60_000L)
        advanceUntilIdle()
        assertEquals("60초 가상시간 경과 후에도 무사고 Idle", SavingState.Idle, noOp.savingState.value)

        noOp.flushNow()
        assertEquals(SavingState.Idle, noOp.savingState.value)
        loopJob.cancelAndJoin()
    }

    // ========================================
    // T-V1 — failedVersion 판별자 생산 계약 (D18=A)
    // ========================================

    /**
     * T-V1a: 통상 실패의 1차 전이·확정 재전이 모두 `failedVersion` 이 시도한 `documentVersion`
     * 과 같아야 한다 — 확정 재전이가 `documentVersion` 을 재독하지 않고 1차 전이에서 캡처한
     * 값을 유지함을 고정한다.
     */
    @Test
    fun tv1a_ordinaryFailure_bothTransitions_failedVersionEqualsAttemptVersion() = runTest(testDispatcher) {
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } throws RuntimeException("disk full")
        val recordGate = CompletableDeferred<Unit>()
        saveFailureStore.recordGate = recordGate
        documentVersion.value = 5L

        val job = launch { controller.flushNow() }
        runCurrent() // 1차 전이 완료 → 마커 record 진입 → recordGate 대기

        val unsettled = controller.savingState.value as SavingState.Error
        assertEquals("1차 전이의 failedVersion 은 시도 version 과 같아야 한다", 5L, unsettled.failedVersion)
        assertFalse(unsettled.settled)

        recordGate.complete(Unit)
        job.join()

        val settled = controller.savingState.value as SavingState.Error
        assertEquals("확정 재전이도 같은 failedVersion 을 유지해야 한다", 5L, settled.failedVersion)
        assertTrue(settled.settled)
    }

    /**
     * T-V1b: `TARGET_ABSENT` 는 1차 전이가 곧 확정(확정 재전이를 건너뜀)이므로, 그 1차 전이의
     * `failedVersion` 도 시도 version 과 같아야 한다.
     */
    @Test
    fun tv1b_targetAbsent_settledFirstTransition_failedVersionEqualsAttemptVersion() = runTest(testDispatcher) {
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } returns SaveDocumentOutcome.TARGET_ABSENT
        documentVersion.value = 7L

        controller.flushNow()

        val state = controller.savingState.value as SavingState.Error
        assertEquals(7L, state.failedVersion)
        assertTrue(state.settled)
    }

    /**
     * T-V1c: `lastFailedVersion` 재진입 경계와의 항등 — `failedVersion` 이 `lastFailedVersion`
     * 과 같은 값이어야 같은 version 에서 루프 재진입이 막힌다. 60초 가상시간 경과 후에도 추가
     * 저장 호출이 없다는 사실이 두 값의 항등을 행동으로 증거한다.
     */
    @Test
    fun tv1c_lastFailedVersionIdentity_reentrantBoundaryMatchesFailedVersion() = runTest(testDispatcher) {
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } throws RuntimeException("disk full")
        val loopJob = controller.start(this)
        documentVersion.value = 4L
        advanceUntilIdle()

        val state = controller.savingState.value as SavingState.Error
        assertEquals(4L, state.failedVersion)

        advanceTimeBy(60_000L)
        advanceUntilIdle()
        // failedVersion == lastFailedVersion 이 아니면 재진입 경계가 열려 추가 저장이 발생한다.
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any(), any()) }
        loopJob.cancelAndJoin()
    }

    /**
     * T-V1d (편집 개입 시나리오): 확정 재전이가 처리되는 동안(마커 [SaveFailureStore.record]
     * 호출 중) `documentVersion` 이 전진해도, 확정 재전이의 `failedVersion` 은 시도 시점에
     * 캡처한 값을 유지해야 한다 — 확정 재전이가 `documentVersion.value` 를 재독하면 이 시도의
     * 판별자가 후속 편집분의 version 으로 조용히 바꿔치기된다(재무장 identity 오염).
     */
    @Test
    fun tv1d_editInterventionDuringRecord_settledTransition_retainsCapturedAttemptVersion() = runTest(testDispatcher) {
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } throws RuntimeException("disk full")
        saveFailureStore.onRecord = { documentVersion.value = 2L }
        documentVersion.value = 1L

        controller.flushNow()

        val state = controller.savingState.value as SavingState.Error
        assertEquals(
            "확정 재전이는 record 중 진행된 편집(documentVersion 전진)과 무관하게 시도 시점의 " +
                "version 을 유지해야 한다",
            1L,
            state.failedVersion,
        )
        assertTrue("확정 재전이에 도달해야 한다", state.settled)
    }

    // ========================================
    // T8 — 가상시간 루프 거동
    // ========================================

    @Test
    fun t8_debounceSettles_afterTwoSecondsOfNoChange_savesOnce() = runTest(testDispatcher) {
        val loopJob = controller.start(this)
        documentVersion.value = 1L

        advanceTimeBy(AutoSaveController.DEBOUNCE_MS - 100)
        runCurrent()
        coVerify(exactly = 0) { libraryRepository.saveDocument(any(), any(), any()) }

        advanceTimeBy(200)
        runCurrent()
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any(), any()) }
        loopJob.cancelAndJoin()
    }

    /**
     * R-3: MAX_WAIT 상한 **값** 을 고정한다 — 상한 직전에는 저장이 없고(exactly=0), 상한을
     * 지나면 정확히 1회다.
     *
     * "저장이 언젠가 1회 일어난다" 만 보면 상한이 5s 든 30s 든 통과한다. 상한 직전 0 선단언이
     * 하한을, 상한 통과 후 1 단언이 상한을 각각 못박는다. 통과 후 관측창에 [AutoSaveController.DEBOUNCE_MS]
     * 여유를 두는 것은 상한 판정이 debounce 이터레이션 경계에서 재확인되는 설계상 오차
     * (KDoc "# 시간 산출") 때문이다.
     */
    @Test
    fun t8_continuousSubDebounceMutation_forcesSaveAtMaxWait_exactlyOnce() = runTest(testDispatcher) {
        val loopJob = controller.start(this)

        val stepMs = 500L
        var v = 0L
        // 매 stepMs 마다 mutation → debounce(2s) 는 계속 리셋된다.
        fun mutateAndAdvance() {
            v += 1
            documentVersion.value = v
            advanceTimeBy(stepMs)
            runCurrent()
        }

        // (i) 상한 직전 — 아직 저장이 없어야 한다 (상한 하한 고정).
        while (currentTime < AutoSaveController.MAX_WAIT_MS - stepMs) {
            mutateAndAdvance()
        }
        coVerify(exactly = 0) { libraryRepository.saveDocument(any(), any(), any()) }

        // (ii) 상한 통과 — 연속 입력 중에도 상한이 저장을 강제한다. 정확히 1회.
        while (currentTime < AutoSaveController.MAX_WAIT_MS + AutoSaveController.DEBOUNCE_MS + stepMs) {
            mutateAndAdvance()
        }
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any(), any()) }
        loopJob.cancelAndJoin()
    }

    /**
     * C-3: 호출 **횟수** 뿐 아니라 **내용**(어느 문서 인스턴스가 실렸는가)까지 고정한다.
     *
     * 저장 도중 문서 인스턴스가 교체돼도 진행 중인 저장은 진입 시점에 캡처한 구 인스턴스를
     * 그대로 써야 한다 (`saveOnce` 의 스냅샷 캡처 규율). [Document] 는 data class 가 아니라
     * equals 가 identity 이므로 mockk 인자 매칭이 두 인스턴스를 정확히 구분한다.
     */
    @Test
    fun t8_mutationDuringSave_staysDirty_triggersFollowupSave_withSnapshotIdentity() = runTest(testDispatcher) {
        val documentAtV1 = currentDocumentValue
        val documentAtV2 = Document.createEmpty()
        assertTrue("두 스냅샷은 서로 다른 인스턴스여야 한다", documentAtV1 !== documentAtV2)

        coEvery { libraryRepository.saveDocument(any(), any(), any()) } coAnswers { delay(500); SaveDocumentOutcome.SAVED }
        val loopJob = controller.start(this)

        documentVersion.value = 1L
        advanceTimeBy(AutoSaveController.DEBOUNCE_MS)
        runCurrent() // saveOnce 진입 — saveDocument 의 delay(500) 진행 중

        documentVersion.value = 2L // 저장 도중 발생한 mutation
        currentDocumentValue = documentAtV2 // 저장 도중 문서 인스턴스 교체
        advanceTimeBy(500)
        runCurrent() // 첫 저장 완료 (version=1 스냅샷)
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any(), any()) }
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, documentAtV1, any()) }
        coVerify(exactly = 0) { libraryRepository.saveDocument(itemId, documentAtV2, any()) }

        // 저장 도중 mutation 은 dirty 로 남아 후속 debounce 사이클이 재저장한다 — 이때는 신 인스턴스.
        advanceTimeBy(AutoSaveController.DEBOUNCE_MS)
        runCurrent()
        coVerify(exactly = 2) { libraryRepository.saveDocument(itemId, any(), any()) }
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, documentAtV2, any()) }
        loopJob.cancelAndJoin()
    }

    @Test
    fun t8_flushNow_noOpWhenNotDirty() = runTest(testDispatcher) {
        controller.flushNow()
        coVerify(exactly = 0) { libraryRepository.saveDocument(any(), any(), any()) }
    }

    @Test
    fun t8_concurrentEntryPoints_serializeViaMutex_noConcurrentSaveDocument() = runTest(testDispatcher) {
        var concurrent = 0
        var maxConcurrent = 0
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } coAnswers {
            concurrent += 1
            maxConcurrent = maxOf(maxConcurrent, concurrent)
            delay(200)
            concurrent -= 1
            SaveDocumentOutcome.SAVED
        }

        documentVersion.value = 1L
        val flushA = launch { controller.flushNow() }
        val flushB = launch { controller.flushNow() }
        val loopJob = controller.start(this)
        advanceUntilIdle()
        flushA.join()
        flushB.join()

        assertEquals("mutex 직렬화 위반 — 동시 saveDocument 실행 관측", 1, maxConcurrent)
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any(), any()) }
        loopJob.cancelAndJoin()
    }

    // 가상 시간 단일 스레드라 Main 교착은 이 테스트가 아니라 AutoSaveDisposeFlushDeadlockGuardTest 가 잰다.
    @Test
    fun t8_flushDuringLoopSave_waitsForLock_thenNoOps_noDuplicateWrite() = runTest(testDispatcher) {
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } coAnswers { delay(1_500); SaveDocumentOutcome.SAVED }
        val loopJob = controller.start(this)

        documentVersion.value = 1L
        advanceTimeBy(AutoSaveController.DEBOUNCE_MS)
        runCurrent() // 루프가 saveOnce 진입 — mutex 보유, delay(1500) 진행 중

        val waitStartedAt = currentTime
        val flushJob = launch { controller.flushNow() } // lock 대기
        advanceTimeBy(1_500)
        runCurrent()
        flushJob.join()

        // lock 획득 후 dirty 가 이미 무효(루프의 저장이 savedVersion 을 이미 갱신)라 no-op.
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any(), any()) }

        // R-2: 대기 예산 — flush 는 진행 중 저장의 완료를 넘어 지연되지 않는다. 이 단언이 없으면
        // "언젠가 끝난다" 만 보게 되어, lock 이 무기한 붙잡히는 회귀(ON_PAUSE flush 가 화면
        // 전환을 붙드는 ANR 경로)를 통과시킨다.
        val elapsed = currentTime - waitStartedAt
        assertTrue("lock 대기 예산 초과 — ${elapsed}ms", elapsed <= 5_000L)
        loopJob.cancelAndJoin()
    }

    @Test
    fun t8_persistentFailure_loopPerspective_noSaveStorm() = runTest(testDispatcher) {
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } throws RuntimeException("disk full")
        val loopJob = controller.start(this)

        documentVersion.value = 1L
        advanceUntilIdle()
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any(), any()) }
        assertEquals(
            "루프 관점에서도 스냅샷 write 는 마커와 동일 상한을 공유한다 (T-AC1-3)",
            1,
            recoverySnapshotStore.recordCalls.size,
        )

        advanceTimeBy(30_000L)
        advanceUntilIdle()

        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any(), any()) }
        assertEquals(
            "30초 경과 후에도 스냅샷 write 가 폭주하지 않아야 한다",
            1,
            recoverySnapshotStore.recordCalls.size,
        )
        loopJob.cancelAndJoin()
    }

    // ========================================
    // T-AC1 — 복구 스냅샷 기록 (D1/D9, §2.5)
    // ========================================

    /**
     * T-AC1-1(전반부): 저장 실패 시 [RecoverySnapshotStore.record] 가 호출되고, 기록이
     * 성공하면 [SavingState.Error.snapshotPreserved] 가 `true` 로 3치 확정 재전이한다.
     */
    @Test
    fun tac1_1_failedSave_recordsSnapshot_transitionsToError_withSnapshotPreservedTrue() = runTest(testDispatcher) {
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } throws RuntimeException("disk full")
        val documentAtFailure = currentDocumentValue
        documentVersion.value = 1L

        controller.flushNow()

        assertEquals(1, recoverySnapshotStore.recordCalls.size)
        assertEquals(1, saveFailureStore.recordCalls.size)
        assertEquals(itemId, recoverySnapshotStore.recordCalls[0].itemId)
        assertTrue(
            "복구 스냅샷은 실패 시점에 캡처한 문서 인스턴스 그 자체(reference 동일)를 실어야 한다",
            documentAtFailure === recoverySnapshotStore.recordCalls[0].document,
        )
        assertEquals(DISK_FULL_REASON, recoverySnapshotStore.recordCalls[0].reason)
        assertEquals(DISK_FULL_REASON, saveFailureStore.recordCalls[0].second.reason)
        assertEquals(
            "실패 시각은 handleSaveFailure 안에서 1회만 산출돼 마커·스냅샷 양쪽에 동일하게 전달된다 (SSoT)",
            saveFailureStore.recordCalls[0].second.failedAt,
            recoverySnapshotStore.recordCalls[0].failedAt,
        )
        assertEquals(
            SavingState.Error(DISK_FULL_REASON, snapshotPreserved = true, settled = true, failedVersion = 1L),
            controller.savingState.value,
        )
    }

    /**
     * T-AC1-1(후반부): 스냅샷 기록 자체가 실패하면 `snapshotPreserved = false` 로 정직하게
     * 표출된다(R8/R11 — 흡수하되 무음이 아니다).
     */
    @Test
    fun tac1_1_snapshotRecordFailure_transitionsToError_withSnapshotPreservedFalse() = runTest(testDispatcher) {
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } throws RuntimeException("disk full")
        recoverySnapshotStore.recordThrows = java.io.IOException("snapshot write failed")
        documentVersion.value = 1L

        controller.flushNow()

        assertEquals(1, recoverySnapshotStore.recordCalls.size)
        assertEquals(
            SavingState.Error(DISK_FULL_REASON, snapshotPreserved = false, settled = true, failedVersion = 1L),
            controller.savingState.value,
        )
    }

    /**
     * T-AC1-2: 같은 version 의 재실패([flushNow] 재시도)는 스냅샷을 재직렬화하지 않는다
     * ([recordedSnapshotVersion] memo — C-1 예산). 새 version 의 실패는 다시 기록한다.
     */
    @Test
    fun tac1_2_sameVersionRetry_doesNotReserializeSnapshot_newVersionRerecords() = runTest(testDispatcher) {
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } throws RuntimeException("disk full")
        documentVersion.value = 1L

        controller.flushNow()
        controller.flushNow() // 같은 version 의 마지막 기회 재시도(flushNow 는 lastFailedVersion 우회)
        assertEquals("같은 version 재실패는 스냅샷을 재기록하지 않는다", 1, recoverySnapshotStore.recordCalls.size)

        documentVersion.value = 2L
        controller.flushNow()
        assertEquals("새 version 의 실패는 다시 기록한다", 2, recoverySnapshotStore.recordCalls.size)
    }

    /**
     * T-AC1-5 (D9=A): `TARGET_ABSENT` 는 [savedVersion] 을 전진시키지 않고
     * `Error(snapshotPreserved = null, settled = true)` 로 전이하며(1차 전이가 곧 확정이다 —
     * TARGET_ABSENT 는 확정 재전이를 건너뛴다), 마커·스냅샷 어느 쪽도 기록하지 않는다.
     * [targetAbsent] latch 오라클 — 이후 [documentVersion] 을 전진시켜도(후속 편집 시뮬레이션)
     * [LibraryRepository.saveDocument] 추가 호출이 없다(R15).
     */
    @Test
    fun tac1_5_targetAbsent_noAdvance_noMarkerOrSnapshotRecord_latchStopsFurtherSaveAttempts() = runTest(testDispatcher) {
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } returns SaveDocumentOutcome.TARGET_ABSENT
        documentVersion.value = 1L

        controller.flushNow()

        assertEquals(
            SavingState.Error(TARGET_ABSENT_REASON, snapshotPreserved = null, settled = true, failedVersion = 1L),
            controller.savingState.value,
        )
        assertEquals("TARGET_ABSENT 는 마커를 기록하지 않는다", 0, saveFailureStore.recordCalls.size)
        assertEquals("TARGET_ABSENT 는 스냅샷을 기록하지 않는다", 0, recoverySnapshotStore.recordCalls.size)
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any(), any()) }

        // latch — 후속 편집(documentVersion 전진)에도 saveDocument 추가 호출이 없어야 한다
        // (latch 가 세워진 뒤에는 saveOnce 가 saveDocument 호출 자체를 생략한다).
        documentVersion.value = 2L
        controller.flushNow()
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any(), any()) }
    }

    /**
     * T-AC1-6 (I-3): [RecoverySnapshotStore] 가 기록·소거 어느 쪽에서 던져도 `saveOnce` 는
     * 전파하지 않고, 저장 성패 판정(Error/Idle)은 흡수와 무관하게 그대로 성립한다.
     *
     * T-I3a(§3.4): `saveFailureStore.clearCalls` 선행 도달 단언 — 마커 clear(첫 clear)가
     * 복구 스냅샷 clear(둘째)의 예외 발생 여부와 무관하게 먼저 도달함을 고정한다.
     *
     * T-P10b: `clearThrows` 를 [CancellationException] 으로 주입해 [clearRecoverySnapshot]
     * 의 CE 착지 로그(`landing=clearRecoverySnapshot`)의 문면 배선을 고정한다 — 없으면 로그 #3
     * 이 잘못 배선돼도 조용히 통과한다.
     */
    @Test
    fun tac1_6_recoverySnapshotStoreExceptions_areAbsorbed_doNotFlipSaveOutcome() = runTest(testDispatcher) {
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } throws RuntimeException("disk full")
        recoverySnapshotStore.recordThrows = RuntimeException("snapshot io failure")
        documentVersion.value = 1L
        controller.flushNow() // 예외가 여기서 전파되면 테스트가 실패한다.
        assertTrue(controller.savingState.value is SavingState.Error)

        recoverySnapshotStore.recordThrows = null
        recoverySnapshotStore.clearThrows = java.io.IOException("recovery snapshot clear failed")
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } returns SaveDocumentOutcome.SAVED
        documentVersion.value = 2L
        controller.flushNow() // clear 실패도 전파되면 안 된다.
        assertEquals(
            "소거 실패가 성공 확정을 뒤집으면 안 된다",
            SavingState.Idle,
            controller.savingState.value,
        )
        assertEquals(
            "T-I3a — 복구 스냅샷 clear 가 던져도 마커 clear(첫 clear)는 이미 도달해 있다",
            listOf(itemId),
            saveFailureStore.clearCalls,
        )

        // T-P10b — clearRecoverySnapshot 의 CE 착지 로그 문면 배선 고정.
        recoverySnapshotStore.clearThrows = CancellationException("cancelled")
        documentVersion.value = 3L
        val ceJob = launch { controller.flushNow() }
        ceJob.join()
        assertTrue(
            "clearRecoverySnapshot 의 CE 착지가 landing=clearRecoverySnapshot 로 채록돼야 한다",
            recordingLogger.warnings.any { it.message.contains("landing=clearRecoverySnapshot") },
        )
    }

    /**
     * T-AC1-8 (R14): 스냅샷 기록이 [CancellationException] 을 던져도(협조적 취소 관례상
     * rethrow) 그 전에 이미 확정된 1단 전이(`(reason, null, settled = false)`)가 유지된다 —
     * 관측 즉시성이 취소로 지워지지 않는다.
     *
     * T-P10b: 기존 케이스가 이미 [recordSnapshot] 의 CE 착지를 조성하므로, 로그 채록
     * (`landing=recordSnapshot`) 단언만 추가한다.
     */
    @Test
    fun tac1_8_snapshotRecordCancellation_doesNotSuppressErrorSurfacing() = runTest(testDispatcher) {
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } throws RuntimeException("disk full")
        recoverySnapshotStore.recordThrows = CancellationException("cancelled")
        documentVersion.value = 1L

        val job = launch { controller.flushNow() }
        job.join()

        assertTrue("기록 취소가 rethrow 되어 job 이 취소 상태로 완료돼야 한다", job.isCancelled)
        assertEquals(
            "1단 전이가 스냅샷 기록보다 먼저 확정되므로 기록 중 취소돼도 Error 표면화가 유지된다",
            SavingState.Error(DISK_FULL_REASON, snapshotPreserved = null, settled = false, failedVersion = 1L),
            controller.savingState.value,
        )
        assertTrue(
            "T-P10b — recordSnapshot 의 CE 착지가 landing=recordSnapshot 로 채록돼야 한다",
            recordingLogger.warnings.any { it.message.contains("landing=recordSnapshot") },
        )
    }

    // ========================================
    // T-R2 — saveOnce 취소 내성 (D13=A) + P10 로그
    // ========================================

    /**
     * T-R2a (D13=A(i), AC-R2, clear-gate): 저장 성공 확정 뒤의 정리(마커+복구 스냅샷 clear)가
     * 취소 요청 중에도 완주한다. `saveDocument` 는 정지 없이 즉시 `SAVED` 를 반환하고, 첫
     * clear(마커)의 협조적 취소 지점([FakeSaveFailureStore.clearGate])에 취소를 주입한다.
     *
     * # pre-fix RED
     *
     * `withContext(NonCancellable)` 로 감싸기 전에는 첫 clear 안의 취소 착지가 두 번째
     * clear(복구 스냅샷)를 건너뛰게 만든다 — `recoverySnapshotStore.clearCalls` 가 0 으로
     * 남는다(L4 재현). 재현 절차: `saveLocked` 의 `SAVED` 분기에서 `withContext(NonCancellable)`
     * 감싸기를 제거하고(`clearFailureRecord()` / `clearRecoverySnapshot()` 를 감싸지 않은
     * 평문 순차 호출로 되돌리고) 본 테스트만 단독 실행하면 두 번째 clear 도달 단언이
     * 실패한다 — 감싸기를 복원한 현재 상태는 GREEN 이다.
     */
    @Test
    fun t_r2a_successCleanupCancellation_bothClearsCompleteImmuneToCancellation() = runTest(testDispatcher) {
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } returns SaveDocumentOutcome.SAVED
        val clearGate = CompletableDeferred<Unit>()
        saveFailureStore.clearGate = clearGate
        documentVersion.value = 1L

        val job = launch { controller.flushNow() }
        runCurrent() // saveOnce 진입 → SAVED → 첫 clear(마커) 진입 → clearGate 대기

        assertEquals("첫 clear(마커) 진입까지 진행되어야 한다", listOf(itemId), saveFailureStore.clearCalls)
        job.cancel()
        runCurrent()
        clearGate.complete(Unit)
        job.join()
        assertTrue("취소 요청이 유효했다 — job 이 취소 상태로 완료돼야 한다", job.isCancelled)

        assertEquals(
            "성공 소거 사슬은 취소에 면역이다 — 두 번째 clear(복구 스냅샷)도 도달해야 한다",
            listOf(itemId),
            recoverySnapshotStore.clearCalls,
        )
        assertEquals(SavingState.Idle, controller.savingState.value)

        // savedVersion 전진 — 같은 version 재flush 는 no-op.
        controller.flushNow()
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any(), any()) }
    }

    /**
     * T-R2b (D13=A(ii), I-8, record-gate): 실패 기록 → 확정 재전이 구간이 취소 요청 중에도
     * 완주한다. `saveDocument` 는 즉시 예외를 던져 실패 경로를 조성하고, 마커 기록
     * ([recordFailure])의 협조적 취소 지점([FakeSaveFailureStore.recordGate])에 취소를
     * 주입한다(마커 기록 지점의 gate 이므로 record-gate 다 — save-gate(`saveDocument` 자체의
     * 정지)로는 취소가 `saveLocked` 의 CE 분기에 착지해 [handleSaveFailure] 에 도달하지 못한다).
     *
     * # pre-fix RED
     *
     * `withContext(NonCancellable)` 로 감싸기 전에는 마커 기록 안의 취소 착지가 확정
     * 재전이를 건너뛰게 만든다 — 1차 전이(`settled=false`)에 고착된다(L2 재현). 재현 절차:
     * `handleSaveFailure` 의 `TargetAbsent` 가 아닌 분기에서 `withContext(NonCancellable)`
     * 감싸기를 제거한 채 본 테스트만 단독 실행하면 최종 `savingState` 단언이
     * `settled=false` 고착으로 실패한다 — 감싸기를 복원한 현재 상태는 GREEN 이다.
     */
    @Test
    fun t_r2b_failureRecordCancellation_settledTransitionCompletesImmuneToCancellation() = runTest(testDispatcher) {
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } throws RuntimeException("disk full")
        val recordGate = CompletableDeferred<Unit>()
        saveFailureStore.recordGate = recordGate
        documentVersion.value = 1L

        val job = launch { controller.flushNow() }
        runCurrent() // saveOnce 진입 → 1차 전이 → 마커 record 진입 → recordGate 대기

        assertEquals(
            "1차 전이는 무-suspend 로 즉시 확정된다 (R14 즉시성)",
            SavingState.Error(DISK_FULL_REASON, snapshotPreserved = null, settled = false, failedVersion = 1L),
            controller.savingState.value,
        )
        job.cancel()
        runCurrent()
        recordGate.complete(Unit)
        job.join()
        assertTrue("취소 요청이 유효했다 — job 이 취소 상태로 완료돼야 한다", job.isCancelled)

        assertEquals(
            "기록 구간은 취소에 면역이다 — 확정 재전이(settled=true)에 도달해야 한다",
            SavingState.Error(DISK_FULL_REASON, snapshotPreserved = true, settled = true, failedVersion = 1L),
            controller.savingState.value,
        )
        assertNotNull("마커 기록이 완주해야 한다", saveFailureStore.get(itemId))
        assertEquals("복구 스냅샷 기록도 이어서 완주해야 한다", 1, recoverySnapshotStore.recordCalls.size)
    }

    /**
     * T-R2c (§3.5, save-gate, 회귀 가드): ①축(viewModelScope 취소) 착지로 L1 을 조성한 뒤
     * onDispose flush(모사)를 후속 호출하면 dirty 재판정이 재저장을 회수한다 — 회수 동작
     * 자체는 현행도 성립하므로 pre-fix RED 는 없다.
     */
    @Test
    fun t_r2c_cancellationLandingDuringSave_recoveredByFollowupFlush() = runTest(testDispatcher) {
        val saveGate = CompletableDeferred<Unit>()
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } coAnswers {
            saveGate.await()
            SaveDocumentOutcome.SAVED
        }
        documentVersion.value = 1L

        val job = launch { controller.flushNow() }
        runCurrent() // saveOnce 진입 → saveDocument 진입(gate 대기) — L1 착지점 조성

        job.cancel()
        runCurrent()
        saveGate.complete(Unit)
        job.join()

        assertTrue(job.isCancelled)
        assertEquals(
            "취소된 시도는 Saving 을 고착시키지 않는다 — 저장 시도 직전 상태(Idle)로 복원",
            SavingState.Idle,
            controller.savingState.value,
        )

        // onDispose 의 마지막 기회 flush 모사 — dirty(savedVersion 미갱신)가 재저장을 회수한다.
        controller.flushNow()
        coVerify(exactly = 2) { libraryRepository.saveDocument(itemId, any(), any()) }
        assertEquals(SavingState.Idle, controller.savingState.value)
        assertEquals(listOf(itemId), saveFailureStore.clearCalls)
        assertEquals(listOf(itemId), recoverySnapshotStore.clearCalls)
    }

    /**
     * T-R2d (Investigation §9.2-4, 계약 고정 — RED 개념 비적용): 취소 요청은 **협조적**이라
     * 코루틴 본문이 정지점(suspension point) 없는 순수 연산(예: 블로킹 `Thread.sleep`)을
     * 실행하는 동안에는 착지할 곳이 없어 본문이 완주한다 — 그러나 본문 완주 후
     * `withContext` 가 원 디스패처로 복귀(redispatch)하는 재개는 그 자체가 취소 검사
     * 지점이라 `CancellationException` 으로 이뤄진다. "본문(디스크 write)이 성공했지만
     * 호출자는 실패로 관측한다"는 L1-b 류 착지의 근본 원인이 되는 kotlinx 계약을 저장소
     * 안에 고정한다. [Dispatchers.Default] 로의 실 스레드 전환이 필요해 가상시간이 아닌
     * [kotlinx.coroutines.runBlocking] 으로 실행한다.
     */
    @Test
    fun t_r2d_withContextCompletesBody_thenResumesWithCancellationException() = kotlinx.coroutines.runBlocking {
        val bodyStarted = CompletableDeferred<Unit>()
        var bodyCompleted = false
        var caughtCancellation = false
        var resumedNormally = false

        val job = launch {
            try {
                withContext(Dispatchers.Default) {
                    bodyStarted.complete(Unit)
                    Thread.sleep(50) // 정지점이 없는 블로킹 연산 — 취소 요청이 착지할 곳이 없다.
                    bodyCompleted = true
                }
                resumedNormally = true
            } catch (e: CancellationException) {
                caughtCancellation = true
                throw e
            }
        }

        bodyStarted.await() // Dispatchers.Default 진입 확인 — 본문이 실제로 실행되기 시작했다.
        job.cancel() // sleep 도중 취소 요청 — 협조 지점이 없어 즉시 착지하지 못한다.
        job.join()

        assertTrue("취소 요청과 무관하게 본문은 완주한다", bodyCompleted)
        assertTrue("본문 완주 후 원 컨텍스트로 복귀할 때는 CE 로 재개된다", caughtCancellation)
        assertFalse("정상 재개가 아니라 CE 로 재개돼야 한다", resumedNormally)
    }

    /**
     * T-P10 (log #1, 주 관측 지점): `saveLocked` 의 CE 복원 분기가 착지 식별자
     * (`landing=saveDocument`)를 포함한 warning 로그를 남긴다 — ①축에서 계속 발동 가능한
     * 유일한 로그라 실기기 관측 귀속의 1차 근거다.
     */
    @Test
    fun t_p10_saveCancelledMidSave_logsWarningWithLandingIdentifier() = runTest(testDispatcher) {
        val saveGate = CompletableDeferred<Unit>()
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } coAnswers {
            saveGate.await()
            SaveDocumentOutcome.SAVED
        }
        documentVersion.value = 1L

        val job = launch { controller.flushNow() }
        runCurrent()
        job.cancel()
        runCurrent()
        saveGate.complete(Unit)
        job.join()

        assertTrue(
            "취소 착지 로그가 landing=saveDocument 식별자를 포함해야 한다",
            recordingLogger.warnings.any { it.message.contains("landing=saveDocument") && it.message.contains(itemId) },
        )
    }

    /**
     * T-P10 (log #2, 방어 관측): [clearFailureRecord] 안에서 스토어가 스스로
     * [CancellationException] 을 던지면(협조 취소가 아니라 스토어 이상 신호) 착지 식별자
     * (`landing=clearFailureRecord`)를 포함한 warning 로그를 남긴다. 이 블록은
     * `withContext(NonCancellable)` 로 감싸여 있어 **협조 취소로는** 도달할 수 없다(T-R2a 가
     * 그 사실 자체를 고정한다) — 이 로그가 관측 가능한 유일한 경로는 스토어가 명시적으로
     * 던지는 CE 뿐이다.
     */
    @Test
    fun t_p10_clearFailureRecordSelfCancellation_logsWarningWithLandingIdentifier() = runTest(testDispatcher) {
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } returns SaveDocumentOutcome.SAVED
        saveFailureStore.clearThrowsCancellation = true
        documentVersion.value = 1L

        val job = launch { controller.flushNow() }
        job.join()

        assertTrue("스토어 자체 CE 는 rethrow 되어 job 이 취소 상태로 완료돼야 한다", job.isCancelled)
        assertTrue(
            "clearFailureRecord 의 CE 착지가 landing=clearFailureRecord 로 채록돼야 한다",
            recordingLogger.warnings.any { it.message.contains("landing=clearFailureRecord") },
        )
    }

    /**
     * T-P10 (log #4, 방어 관측): [recordFailure] 안에서 스토어가 스스로
     * [CancellationException] 을 던지면 착지 식별자(`landing=recordFailure`)를 포함한
     * warning 로그를 남긴다 — [t_p10_clearFailureRecordSelfCancellation_logsWarningWithLandingIdentifier]
     * 와 동형이다.
     */
    @Test
    fun t_p10_recordFailureSelfCancellation_logsWarningWithLandingIdentifier() = runTest(testDispatcher) {
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } throws RuntimeException("disk full")
        saveFailureStore.recordThrowsCancellation = true
        documentVersion.value = 1L

        val job = launch { controller.flushNow() }
        job.join()

        assertTrue("스토어 자체 CE 는 rethrow 되어 job 이 취소 상태로 완료돼야 한다", job.isCancelled)
        assertTrue(
            "recordFailure 의 CE 착지가 landing=recordFailure 로 채록돼야 한다",
            recordingLogger.warnings.any { it.message.contains("landing=recordFailure") },
        )
    }
}

/**
 * [SaveFailureStore] 의 호출 기록 fake — T5/T6/T7/T-R2 의 관측 지점.
 *
 * [recordFailuresRemaining] / [clearThrows] 로 포트 자체의 I/O 실패를 주입한다 — 실 마커 구현이
 * 던질 수 있는 경로([SaveFailureStore.record] / [SaveFailureStore.clear] 의 예외 계약)를
 * 컨트롤러가 어떻게 흡수하는지가 F1 가드의 대상이다.
 *
 * [recordCalls] 는 **시도** 를 센다(던진 호출 포함) — "재기록을 시도했는가" 가 관측 대상이라
 * 성공한 기록만 세면 그 축이 사라진다. 성공 여부는 [get] 으로 따로 관측한다.
 *
 * # 취소 협조화 (P12)
 *
 * [record] / [clear] 첫 줄에서 [coroutineContext] 의 협조적 취소 검사([ensureActive])를
 * 수행한다 — 실 구현(`MarkerFileSaveFailureStore`)의 `withContext(Dispatchers.IO)` 진입
 * 검사와 동형이다. 이것 없이는 진행 중인 job 을 취소해도 이 fake 안에 착지 지점이 없어
 * 취소 내성 가드가 vacuous green 이 된다. [recordGate] / [clearGate] 는 그 검사 **직후**
 * 시험 코드가 정확한 시점에 취소를 주입할 수 있게 매다는 gate 다 — `null` 이면 정지 없이
 * 즉시 진행한다(기존 케이스는 무영향).
 */
private class FakeSaveFailureStore : SaveFailureStore {
    val recordCalls = mutableListOf<Pair<String, SaveFailureRecord>>()
    val clearCalls = mutableListOf<String>()
    private val records = mutableMapOf<String, SaveFailureRecord>()

    /** 앞으로 [record] 가 던질 횟수 — 소진되면 정상 기록으로 돌아간다. */
    var recordFailuresRemaining: Int = 0

    /** `true` 면 [clear] 가 항상 던진다. */
    var clearThrows: Boolean = false

    /** [record] 의 취소 재현 gate (T-R2b) — record-gate. */
    var recordGate: CompletableDeferred<Unit>? = null

    /** [clear] 의 취소 재현 gate (T-R2a) — clear-gate. */
    var clearGate: CompletableDeferred<Unit>? = null

    /** `true` 면 [record] 가 스스로 [CancellationException] 을 던진다 (T-P10 log #4 배선). */
    var recordThrowsCancellation: Boolean = false

    /** `true` 면 [clear] 가 스스로 [CancellationException] 을 던진다 (T-P10 log #2 배선). */
    var clearThrowsCancellation: Boolean = false

    /** [record] 호출 중 실행할 부작용 (T-V1 편집 개입 시나리오 — 기록 도중의 편집 모사). */
    var onRecord: (() -> Unit)? = null

    override suspend fun record(itemId: String, record: SaveFailureRecord) {
        coroutineContext.ensureActive()
        recordCalls += itemId to record
        onRecord?.invoke()
        recordGate?.await()
        if (recordThrowsCancellation) throw CancellationException("marker record store self-cancel")
        if (recordFailuresRemaining > 0) {
            recordFailuresRemaining -= 1
            throw java.io.IOException("marker write failed")
        }
        records[itemId] = record
    }

    override suspend fun clear(itemId: String) {
        coroutineContext.ensureActive()
        clearCalls += itemId
        clearGate?.await()
        if (clearThrowsCancellation) throw CancellationException("marker clear store self-cancel")
        if (clearThrows) throw java.io.IOException("marker clear failed")
        records.remove(itemId)
    }

    override suspend fun get(itemId: String): SaveFailureRecord? = records[itemId]
}

/**
 * [RecoverySnapshotStore] 의 호출 기록 fake — T-AC1/T-R2 계열의 관측 지점.
 *
 * [recordThrows] / [clearThrows] 로 포트 자체의 I/O 실패(또는 협조적 취소)를 주입한다 —
 * [FakeSaveFailureStore] 와 동형의 개별 흡수 대역이다. `findProposable` / `readDocument` /
 * `purgeOrphans` 는 [AutoSaveController] 의 소비 표면 밖(record/clear 만 쓴다)이라 무의미
 * 반환으로 둔다.
 *
 * [recordCalls] 는 **시도** 를 센다(던진 호출 포함) — 성공 여부와 무관하게 "기록을 시도했는가"
 * 자체가 memo(recordedSnapshotVersion)·no-storm 오라클의 관측 대상이다.
 *
 * # 취소 협조화 (P12)
 *
 * [FakeSaveFailureStore] 와 동형 — [record] / [clear] 첫 줄에서 협조적 취소 검사를 수행한다.
 */
private class FakeRecoverySnapshotStore : RecoverySnapshotStore {
    data class RecordCall(val itemId: String, val document: Document, val failedAt: Long, val reason: SaveFailureReason)

    val recordCalls = mutableListOf<RecordCall>()
    val clearCalls = mutableListOf<String>()

    /** 설정되면 [record] 가 이 [Throwable] 을 던진다(호출 기록 후). */
    var recordThrows: Throwable? = null

    /** 설정되면 [clear] 가 이 [Throwable] 을 던진다(호출 기록 후) — [recordThrows] 와 동형. */
    var clearThrows: Throwable? = null

    override suspend fun record(itemId: String, document: Document, origins: BodyOrigins, failedAt: Long, reason: SaveFailureReason) {
        coroutineContext.ensureActive()
        recordCalls += RecordCall(itemId, document, failedAt, reason)
        recordThrows?.let { throw it }
    }

    override suspend fun findProposable(itemId: String): RecoverySnapshotMeta? = null
    override suspend fun readDocument(itemId: String): OpenedDocument? = null

    override suspend fun clear(itemId: String) {
        coroutineContext.ensureActive()
        clearCalls += itemId
        clearThrows?.let { throw it }
    }

    override suspend fun <T> rewriteMainPreservingLineage(itemId: String, write: suspend () -> T): T = write()
    override suspend fun purgeOrphans(liveItemIds: Set<String>) {}
}

/**
 * `RuntimeException("disk full")` 저장 실패의 기대 원인 — 분류는 앱 내부 오류, 진단 코드는 예외 클래스 이름만
 * (예외 메시지 "disk full" 은 싣지 않는다). 수기 리터럴 오라클.
 */
private val DISK_FULL_REASON = SaveFailureReason(SaveFailureKind.INTERNAL, "RuntimeException")

/** 대상 부재 실패의 기대 원인 — 예외가 없어 진단 코드가 없다. 수기 리터럴 오라클. */
private val TARGET_ABSENT_REASON = SaveFailureReason(SaveFailureKind.TARGET_ABSENT, null)
