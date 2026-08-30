package com.starpiece.docunote.application.autosave

import com.starpiece.docunote.domain.common.logging.NoOpLogger
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.domain.library.repository.SaveDocumentOutcome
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
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * [AutoSaveController] 단위 테스트 — T5(저장 실패 주입) / F1(실패 처리 순서) / T6(배선·무음화) /
 * T7(취소 rethrow) / D-1(취소 시 상태 복원) / C-2(noOp 계약) / T8(가상시간 루프 거동).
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

        coEvery { libraryRepository.saveDocument(any(), any()) } returns SaveDocumentOutcome.SAVED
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
            SaveDocumentOutcome.SAVED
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
    fun f1a_failedRecord_isRetried_onNextFlushOfSameVersion() = runTest {
        coEvery { libraryRepository.saveDocument(any(), any()) } throws RuntimeException("disk full")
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
    fun f1a_successfullyRecordedVersion_isNotRewritten_onRepeatedFlush() = runTest {
        coEvery { libraryRepository.saveDocument(any(), any()) } throws RuntimeException("disk full")
        documentVersion.value = 1L

        controller.flushNow()
        controller.flushNow()
        controller.flushNow()

        coVerify(exactly = 3) { libraryRepository.saveDocument(itemId, any()) }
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
    fun f1b_clearFailureAfterSuccessfulSave_keepsIdle_andRecordsNoFailure() = runTest {
        saveFailureStore.clearThrows = true
        documentVersion.value = 1L

        controller.flushNow()

        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any()) }
        assertEquals(listOf(itemId), saveFailureStore.clearCalls)
        assertEquals(
            "저장은 성공했다 — 해소 실패가 상태를 Error 로 되돌리면 안 된다",
            SavingState.Idle,
            controller.savingState.value,
        )
        assertEquals("성공한 저장에 대해 실패 마커를 기록하면 안 된다", 0, saveFailureStore.recordCalls.size)

        // 성공 확정(savedVersion 갱신)도 뒤집히지 않았다 — 같은 version 재flush 는 no-op.
        controller.flushNow()
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any()) }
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
        coEvery { libraryRepository.saveDocument(any(), any()) } returns SaveDocumentOutcome.SAVED
        controller.flushNow()
        coVerify(exactly = 2) { libraryRepository.saveDocument(itemId, any()) }
    }

    /**
     * D-1: 취소된 저장 시도는 [SavingState.Saving] 을 고착시키지 않는다 — rethrow 직전
     * 시도 **직전 상태**로 복원한다.
     *
     * 고착되면 AppBar 가 영구 "저장 중" 을 표시한다 (실제 저장은 일어나지 않은 채).
     */
    @Test
    fun d1_cancellationDuringSave_restoresPreSaveState_notStuckInSaving() = runTest {
        coEvery { libraryRepository.saveDocument(any(), any()) } throws CancellationException("cancelled")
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
    fun d1_cancellationDuringSave_preservesPriorErrorSurface() = runTest {
        coEvery { libraryRepository.saveDocument(any(), any()) } throws RuntimeException("disk full")
        documentVersion.value = 1L
        controller.flushNow()
        assertEquals(SavingState.Error("disk full"), controller.savingState.value)

        coEvery { libraryRepository.saveDocument(any(), any()) } throws CancellationException("cancelled")
        documentVersion.value = 2L
        val job = launch { controller.flushNow() }
        job.join()

        assertTrue(job.isCancelled)
        assertEquals(
            "취소는 직전 실패 표면화를 지우지 않는다",
            SavingState.Error("disk full"),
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
     * 도달 불가다. 만약 도달하면 그 `error(...)` 가 `saveOnce` 의 흡수 분기로 잡혀
     * [SavingState.Error] 로 나타나므로, 아래 Idle 단언이 그 구성 붕괴의 탐지기가 된다
     * (A-2 LSP 지적의 상쇄 지점 — 도달 불가성을 행동으로 고정한다).
     */
    @Test
    fun c2_noOpController_neverSaves_staysIdle_across60sVirtualTime() = runTest {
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
    fun t8_continuousSubDebounceMutation_forcesSaveAtMaxWait_exactlyOnce() = runTest {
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
        coVerify(exactly = 0) { libraryRepository.saveDocument(any(), any()) }

        // (ii) 상한 통과 — 연속 입력 중에도 상한이 저장을 강제한다. 정확히 1회.
        while (currentTime < AutoSaveController.MAX_WAIT_MS + AutoSaveController.DEBOUNCE_MS + stepMs) {
            mutateAndAdvance()
        }
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any()) }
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
    fun t8_mutationDuringSave_staysDirty_triggersFollowupSave_withSnapshotIdentity() = runTest {
        val documentAtV1 = currentDocumentValue
        val documentAtV2 = Document.createEmpty()
        assertTrue("두 스냅샷은 서로 다른 인스턴스여야 한다", documentAtV1 !== documentAtV2)

        coEvery { libraryRepository.saveDocument(any(), any()) } coAnswers { delay(500); SaveDocumentOutcome.SAVED }
        val loopJob = controller.start(this)

        documentVersion.value = 1L
        advanceTimeBy(AutoSaveController.DEBOUNCE_MS)
        runCurrent() // saveOnce 진입 — saveDocument 의 delay(500) 진행 중

        documentVersion.value = 2L // 저장 도중 발생한 mutation
        currentDocumentValue = documentAtV2 // 저장 도중 문서 인스턴스 교체
        advanceTimeBy(500)
        runCurrent() // 첫 저장 완료 (version=1 스냅샷)
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any()) }
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, documentAtV1) }
        coVerify(exactly = 0) { libraryRepository.saveDocument(itemId, documentAtV2) }

        // 저장 도중 mutation 은 dirty 로 남아 후속 debounce 사이클이 재저장한다 — 이때는 신 인스턴스.
        advanceTimeBy(AutoSaveController.DEBOUNCE_MS)
        runCurrent()
        coVerify(exactly = 2) { libraryRepository.saveDocument(itemId, any()) }
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, documentAtV2) }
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
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any()) }
        loopJob.cancelAndJoin()
    }

    @Test
    fun t8_flushDuringLoopSave_waitsForLock_thenNoOps_noDuplicateWrite() = runTest {
        coEvery { libraryRepository.saveDocument(any(), any()) } coAnswers { delay(1_500); SaveDocumentOutcome.SAVED }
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
        coVerify(exactly = 1) { libraryRepository.saveDocument(itemId, any()) }

        // R-2: 대기 예산 — flush 는 진행 중 저장의 완료를 넘어 지연되지 않는다. 이 단언이 없으면
        // "언젠가 끝난다" 만 보게 되어, lock 이 무기한 붙잡히는 회귀(ON_PAUSE flush 가 화면
        // 전환을 붙드는 ANR 경로)를 통과시킨다.
        val elapsed = currentTime - waitStartedAt
        assertTrue("lock 대기 예산 초과 — ${elapsed}ms", elapsed <= 5_000L)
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

/**
 * [SaveFailureStore] 의 호출 기록 fake — T5/T6/T7 의 관측 지점.
 *
 * [recordFailuresRemaining] / [clearThrows] 로 포트 자체의 I/O 실패를 주입한다 — 실 마커 구현이
 * 던질 수 있는 경로([SaveFailureStore.record] / [SaveFailureStore.clear] 의 예외 계약)를
 * 컨트롤러가 어떻게 흡수하는지가 F1 가드의 대상이다.
 *
 * [recordCalls] 는 **시도** 를 센다(던진 호출 포함) — "재기록을 시도했는가" 가 관측 대상이라
 * 성공한 기록만 세면 그 축이 사라진다. 성공 여부는 [get] 으로 따로 관측한다.
 */
private class FakeSaveFailureStore : SaveFailureStore {
    val recordCalls = mutableListOf<Pair<String, SaveFailureRecord>>()
    val clearCalls = mutableListOf<String>()
    private val records = mutableMapOf<String, SaveFailureRecord>()

    /** 앞으로 [record] 가 던질 횟수 — 소진되면 정상 기록으로 돌아간다. */
    var recordFailuresRemaining: Int = 0

    /** `true` 면 [clear] 가 항상 던진다. */
    var clearThrows: Boolean = false

    override suspend fun record(itemId: String, record: SaveFailureRecord) {
        recordCalls += itemId to record
        if (recordFailuresRemaining > 0) {
            recordFailuresRemaining -= 1
            throw java.io.IOException("marker write failed")
        }
        records[itemId] = record
    }

    override suspend fun clear(itemId: String) {
        clearCalls += itemId
        if (clearThrows) throw java.io.IOException("marker clear failed")
        records.remove(itemId)
    }

    override suspend fun get(itemId: String): SaveFailureRecord? = records[itemId]
}
