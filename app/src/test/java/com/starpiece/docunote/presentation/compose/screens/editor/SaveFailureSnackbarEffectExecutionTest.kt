package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.test.junit4.createComposeRule
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.autosave.AutoSaveController
import com.starpiece.docunote.application.autosave.SavingState
import com.starpiece.docunote.domain.common.logging.NoOpLogger
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.domain.library.repository.NoOpRecoverySnapshotStore
import com.starpiece.docunote.domain.library.repository.NoOpSaveFailureStore
import com.starpiece.docunote.domain.library.repository.SaveDocumentOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

/**
 * [SaveFailureSnackbarEffect] 실행 하네스 — 실 composition 위에서 D12(applicationScope
 * 위임)·D14(seam 표출)·D15(투영 접기) 가 합류하는 자기취소 폐쇄·재표출·비간섭을 실측한다.
 *
 * `SnackbarHost` UI 는 composition 하지 않는다 — [SnackbarHostState] 는 순수 상태 객체라
 * `showSnackbar` 가 그 자체로 성립하고, 탭은 `currentSnackbarData?.performAction()` 으로
 * 합성한다.
 *
 * # 이 하네스가 재는 축과 재지 않는 축
 *
 * 이 하네스가 재는 축은 D12(`applicationScope` 위임 저장)·D15(투영 접기)·표출 세션 루프의
 * 취소 면역·재표출·비간섭이다. seam 의 `LaunchedEffect(Unit)` **key 축**(자기취소 금지
 * 불변식 그 자체)은 이 하네스가 재지 않는다 — 여기 `onManualSave` 는 프로덕션과 동형으로
 * `applicationScope` 위임형이라, seam 의 key 를 `savingState` 로 되돌려도 아래 6건은 전부
 * GREEN 이다. key 축의 유일한 회귀 가드는 소스 게이트
 * ([EditorLoadWiringSourceGateTest.seamKeyIsFixedToUnitAndNotReboundToSavingState])다.
 *
 * # 진입/완주 계수 분리 (배리어 결정론)
 *
 * [ScriptedGateRepository] 는 `saveDocument` 호출마다 **진입**(behavior 시작 전)과 **완주**
 * (behavior 가 [CancellationException] 없이 반환 또는 실패로 끝난 뒤)를 별도로 센다 —
 * 취소로 중단된 호출은 진입만 되고 완주되지 않는다. 각 테스트는 탭 직전 계수를 기준선으로
 * 잡고, 그 이후의 델타로 판정한다(사전 seed 호출과 섞이지 않도록).
 *
 * # pre-fix RED (guard-first)
 *
 * Stage 14 가 남긴 보존형 seam(`LaunchedEffect(savingState)` + `onManualSave` suspend
 * 직호출)에서 이 클래스와 동형의 시나리오(seed 실패 → Snackbar 표출 → 탭 → 배리어(Saving
 * 도달 + 재구성 반영) → gate 해제)를 재현하면 `entryDelta=1 / completionDelta=0` 으로 RED 다 —
 * Saving 대입이 `LaunchedEffect(savingState)` 의 key 를 바꿔 gate 에 매달린 `flushNow` 코루틴
 * 자체가 취소되기 때문이다(F-B). 본 클래스의 실측 결과는 Stage 15 Worklog 에 기록했다 — 현재
 * 파일은 수정 후(seam key = `Unit` + `onManualSave: () -> Job`) 형태만 담는다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class SaveFailureSnackbarEffectExecutionTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After
    fun tearDownScope() {
        applicationScope.cancel()
    }

    /**
     * T-R1a — 자기취소 폐쇄: seed 실패로 Error 확정 조성 → Snackbar 표출 → 탭 → 배리어
     * (Saving 도달 + 재구성 반영) 통과 후 gate 해제 → 대역 `saveDocument` 진입 1 + 완주 1
     * (성공 시나리오, `savingState == Idle`).
     */
    @Test
    fun t_r1a_selfCancellationClosed_tapCompletesDespiteSavingTransition() {
        val h = harness()
        h.repo.enqueue { throw IOException("disk full") } // seed
        seedInitialFailure(h)

        val gate = CompletableDeferred<Unit>()
        h.repo.enqueue { gate.await(); SaveDocumentOutcome.SAVED }

        composeContent(h)
        awaitSnackbar(h, expectActionable = true)
        val baseline = h.repo.snapshot()

        tapAction(h)
        awaitSavingBarrier(h)
        gate.complete(Unit)

        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            h.controller.savingState.value == SavingState.Idle
        }

        val delta = h.repo.deltaFrom(baseline)
        assertThat(delta.entry).isEqualTo(1)
        assertThat(delta.completion).isEqualTo(1)
        assertThat(h.controller.savingState.value).isEqualTo(SavingState.Idle)
    }

    /**
     * T-R1b — composition 폐기 면역: 탭으로 저장이 gate 에 매달린 상태에서 seam 을 detach
     * 해도(composition 폐기) 대역 `saveDocument` 는 진입 1 + 완주 1 로 완주한다(④-b).
     */
    @Test
    fun t_r1b_compositionDisposalImmune_saveCompletesAfterDetach() {
        val h = harness()
        h.repo.enqueue { throw IOException("disk full") }
        seedInitialFailure(h)

        val gate = CompletableDeferred<Unit>()
        h.repo.enqueue { gate.await(); SaveDocumentOutcome.SAVED }

        val attached = androidx.compose.runtime.mutableStateOf(true)
        h.composeTestRule.setContent {
            if (attached.value) {
                composeSeamBody(h)
            }
        }
        awaitSnackbar(h, expectActionable = true)
        val baseline = h.repo.snapshot()

        tapAction(h)
        awaitSavingBarrier(h)

        h.composeTestRule.runOnUiThread { attached.value = false } // composition 폐기 — effect 취소
        h.composeTestRule.waitForIdle()

        gate.complete(Unit)
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            h.repo.deltaFrom(baseline).completion >= 1
        }

        val delta = h.repo.deltaFrom(baseline)
        assertThat(delta.entry).isEqualTo(1)
        assertThat(delta.completion).isEqualTo(1)
    }

    /**
     * T-R1c — 재탭 재공급: 실패 고정(같은 원인 문면) 상태에서 탭 → 실패가 되풀이돼도 action
     * 있는 Snackbar 가 다시 표출된다 → 재탭 → 이번엔 성공. 완주 계수 2(탭 유발 2회 — 실패
     * 1 + 성공 1), Snackbar 는 두 번 다 표출된다(재공급).
     */
    @Test
    fun t_r1c_retapAfterFailure_reSuppliesActionUntilSuccess() {
        val h = harness()
        h.repo.enqueue { throw IOException("disk full") } // seed
        seedInitialFailure(h)

        h.repo.enqueue { throw IOException("disk full") } // 탭#1 — 재실패(동일 원인)
        h.repo.enqueue { SaveDocumentOutcome.SAVED } // 탭#2 — 성공

        composeContent(h)
        awaitSnackbar(h, expectActionable = true)
        val baseline = h.repo.snapshot()
        val firstMessage = h.snackbarHostState.currentSnackbarData?.visuals?.message
        val beforeTap1 = h.snackbarHostState.currentSnackbarData

        tapAction(h) // 탭#1 — 재실패, 동일 확정값이라 무방출이지만 루프가 재표출한다
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            h.repo.deltaFrom(baseline).completion >= 1
        }
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            // 인스턴스 동일성까지 배제한다(T-R1j/T-R1i 시나리오 2 관용구 승계) — 직전
            // deltaFrom(baseline).completion >= 1 배리어가 이미 재실패 완주까지 대기하므로
            // 판정력은 이 배제 없이도 유지되나, 문면·actionLabel 이 탭 이전과 동일한 경우
            // "재표출됨"과 "탭 이전 데이터가 아직 안 비워짐"을 구별하는 관용구를 통일한다.
            val current = h.snackbarHostState.currentSnackbarData
            current != null && current !== beforeTap1 &&
                current.visuals.message == firstMessage &&
                current.visuals.actionLabel == "지금 저장"
        }

        tapAction(h) // 탭#2 — 성공
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            h.controller.savingState.value == SavingState.Idle
        }

        val delta = h.repo.deltaFrom(baseline)
        assertThat(delta.completion).isEqualTo(2)
        assertThat(h.controller.savingState.value).isEqualTo(SavingState.Idle)
    }

    /**
     * T-R1d — 성공 소거 + 과도 재표출 부재: 탭 → 성공 → `currentSnackbarData == null`(K2) +
     * 완주 1 + 성공 이후 새 문면의 Snackbar 가 다시 표출되지 않는다(과도 재표출 0).
     *
     * 이 오라클은 [SaveFailureSnackbarEffect] 의 `withFrameNanos` 프레임 배리어가 실제로
     * 필요함을 보증한다 — 그 배리어 없이(= `join()` 직후 곧장 재평가) 실행하면 이 테스트가
     * 결정론적으로 RED 다: `observedMessages` 가 `[null, msg, null, msg, null]` 로 관측되어
     * `count{it!=null}==2` 가 된다(동일 문면 Snackbar 가 1회 더 표출됐다가 사라지는 깜빡임).
     * `join()` 의 재개 경로가 `collectAsState` 재구성 경로보다 짧아 재표출 가드가 stale 값을
     * 읽기 때문이다 — 자세한 근거는 seam KDoc "표출 세션 루프" 참조.
     */
    @Test
    fun t_r1d_successClears_noSpuriousRedisplay() {
        val h = harness()
        h.repo.enqueue { throw IOException("disk full") }
        seedInitialFailure(h)

        val gate = CompletableDeferred<Unit>()
        h.repo.enqueue { gate.await(); SaveDocumentOutcome.SAVED }

        composeContent(h)
        awaitSnackbar(h, expectActionable = true)
        val baseline = h.repo.snapshot()

        tapAction(h)
        awaitSavingBarrier(h)
        gate.complete(Unit)

        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            h.controller.savingState.value == SavingState.Idle
        }
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            h.snackbarHostState.currentSnackbarData == null
        }

        // 성공 후 idle 시간 동안 관측된 실패 문면 표출 횟수가 늘지 않아야 한다(재호출 0회).
        Thread.sleep(200)
        h.composeTestRule.waitForIdle()

        assertThat(h.repo.deltaFrom(baseline).completion).isEqualTo(1)
        assertThat(h.snackbarHostState.currentSnackbarData).isNull()
        assertThat(h.observedMessages.count { it != null }).isEqualTo(1) // seed 시 표출된 원 문면 1회뿐
    }

    /**
     * T-R1e — 공유 host state 비간섭: 타 채널(9-3 마커 모사) Snackbar 가 먼저 host state 를
     * 점유한 상태에서 저장이 성공(Idle 방출)해도 그 타 채널 Snackbar 는 소거되지 않는다 —
     * 명시 `dismiss()` 를 두지 않은 결정의 실행 고정.
     *
     * 긍정 앵커(vacuous-green 차단) — `composeContent(h)` 직후 대기 없이 곧장 성공을 구동하면,
     * seam 의 `LaunchedEffect` 가 첫 collect 에 진입하기도 전에(= `showSnackbar` 를 한 번도
     * 부르지 않은 채) Idle 로 취소돼도 "마커가 유지된다" 단언은 성립해버린다(seam 이 아예
     * 동작하지 않아도 GREEN). 그래서 마커를 잠시 dismiss 해 seam 의 Show 가 실제로 host 대기열에
     * 진입했음을(= 마커 뒤를 이어 실제로 떠오르는 것으로) 직접 관측한 뒤, 마커를 재표출해 원
     * 시나리오를 이어간다.
     */
    @Test
    fun t_r1e_sharedHostStateNonInterference_otherChannelSurvivesHideEmission() {
        val h = harness()
        h.repo.enqueue { throw IOException("disk full") } // seed — Show 를 만들되 아직 host 를 점유하지 않은 채 대기
        seedInitialFailure(h)

        // 성공 대역 — 두 번째 saveDocument 호출(직접 flushNow 구동)에서 사용.
        h.repo.enqueue { SaveDocumentOutcome.SAVED }

        // 마커 채널이 먼저 host state 를 점유(인디파이니트, 절대 dismiss 되지 않음 — 단 아래
        // 긍정 앵커 구간에서만 프로그램적으로 잠시 dismiss 해 큐잉을 직접 관측한다).
        val markerMessage = "이전 세션에서 마지막 저장이 실패했습니다"
        val firstMarkerJob = applicationScope.launch {
            h.snackbarHostState.showSnackbar(message = markerMessage, duration = androidx.compose.material3.SnackbarDuration.Indefinite)
        }
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            h.snackbarHostState.currentSnackbarData?.visuals?.message == markerMessage
        }

        composeContent(h) // seam 구동 — Error(settled=true) 를 즉시 관측하지만 host 는 마커가 점유 중이라 대기(큐잉)
        h.composeTestRule.waitForIdle()

        // 긍정 앵커 — 마커를 dismiss 해 큐잉된 seam 의 Show 가 실제로 떠오르는 것을 관측한다.
        h.composeTestRule.runOnUiThread { h.snackbarHostState.currentSnackbarData?.dismiss() }
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            h.snackbarHostState.currentSnackbarData?.visuals?.message != null &&
                h.snackbarHostState.currentSnackbarData?.visuals?.message != markerMessage
        }
        assertThat(h.snackbarHostState.currentSnackbarData?.visuals?.actionLabel).isEqualTo("지금 저장")

        // seam 의 Show 를 dismiss(= 재무장 대기에 정박, collectLatest 자체는 유지)한 뒤 마커를
        // 재표출해, "host 가 마커에 점유된 상태에서 저장 성공" 이라는 원 시나리오를 이어간다.
        h.composeTestRule.runOnUiThread { h.snackbarHostState.currentSnackbarData?.dismiss() }
        val secondMarkerJob = applicationScope.launch {
            h.snackbarHostState.showSnackbar(message = markerMessage, duration = androidx.compose.material3.SnackbarDuration.Indefinite)
        }
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            h.snackbarHostState.currentSnackbarData?.visuals?.message == markerMessage
        }

        // 저장 성공 유도 — seam 이 아니라 컨트롤러를 직접 구동해 Idle 방출을 만든다(seam 의
        // 표출 대상 상태 전이만 검증 대상이며, 탭 경로는 T-R1a/b/c/d 가 이미 담당한다).
        runBlocking { h.controller.flushNow() }
        h.composeTestRule.waitForIdle()
        Thread.sleep(200)

        assertThat(h.snackbarHostState.currentSnackbarData?.visuals?.message).isEqualTo(markerMessage)
        firstMarkerJob.cancel()
        secondMarkerJob.cancel()
    }

    /**
     * T-R1f — #7 승격(실 composition): 실패 확정 표출 → 저장 성공(Idle) → 편집(새 version) →
     * 재실패(동일 확정값) → 실패 Snackbar 가 다시 표출된다. `collectAsStateWithLifecycle` →
     * recomposition → `snapshotFlow` 경로가 conflate 하더라도(§4.2 적용 경계), Hide 개재로
     * distinct 가 통과함을 실 결선으로 확인한다.
     */
    @Test
    fun t_r1f_hideInterposedBeforeSameFailure_redisplays() {
        val h = harness()
        h.repo.enqueue { throw IOException("disk full") } // 1차 실패
        seedInitialFailure(h)

        h.repo.enqueue { SaveDocumentOutcome.SAVED } // 성공
        h.repo.enqueue { throw IOException("disk full") } // 재실패(동일 문면)

        composeContent(h)
        awaitSnackbar(h, expectActionable = true)

        runBlocking { h.controller.flushNow() } // 성공 — Idle 방출
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            h.snackbarHostState.currentSnackbarData == null
        }

        h.documentVersion.value = 2L // 편집(새 version)
        runBlocking { h.controller.flushNow() } // 재실패(동일 원인) — Hide 개재 후 재실패

        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            h.snackbarHostState.currentSnackbarData?.visuals?.message?.contains("disk full") == true
        }
        assertThat(h.snackbarHostState.currentSnackbarData?.visuals?.actionLabel).isEqualTo("지금 저장")
    }

    /**
     * T-R1g — P18(사용자 dismiss 후 동일 확정값 무재표출): 실패 확정 표출 → action 없이
     * dismiss(X) → 같은 편집분(같은 `failedVersion`)의 실패가 유지되는 동안 재표출되지
     * 않는다(관측된 비-null 문면 표출 횟수가 늘지 않는다). 이 시나리오에는 편집분 전진이
     * 없으므로, 재무장 대기가 새 확정 판별자를 기다리는 동안 `.first { }` 가 계속 미해결로
     * 남는 것이 이 계약의 근거다 — 새 편집분의 실패에서 재무장·재표출하는 축은
     * [t_r1h_dismissThenNewEditionFailure_reArmsAndRedisplays] 가 담당한다.
     */
    @Test
    fun t_r1g_dismissWithoutAction_noRedisplayForSameSettledValue() {
        val h = harness()
        h.repo.enqueue { throw IOException("disk full") } // seed
        seedInitialFailure(h)

        composeContent(h)
        awaitSnackbar(h, expectActionable = true)
        val nonNullBeforeDismiss = h.observedMessages.count { it != null }

        h.composeTestRule.runOnUiThread { h.snackbarHostState.currentSnackbarData?.dismiss() }
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            h.snackbarHostState.currentSnackbarData == null
        }

        Thread.sleep(200)
        h.composeTestRule.waitForIdle()

        assertThat(h.snackbarHostState.currentSnackbarData).isNull()
        assertThat(h.observedMessages.count { it != null }).isEqualTo(nonNullBeforeDismiss)
    }

    /**
     * T-R1h — dismiss 재무장 회귀 가드 본체: 실패 확정 표출 → action 없이 dismiss(X) → 새
     * 편집분(`documentVersion` 전진)의 확정 실패가 착지하면 Snackbar 가 다시 표출된다 —
     * dismiss 이후 재시도 수단이 세션 내내 영구 소실되지 않는다.
     *
     * # pre-fix RED (guard-first, 결정론)
     *
     * dismiss 재무장 도입 전 seam 은 dismiss 시 while 루프를 `break` 로 이탈한다 — 이후
     * `collectLatest` 는 새 upstream 방출을 기다리는데, [NoOpRecoverySnapshotStore] /
     * [NoOpSaveFailureStore] 는 절대 던지지 않으므로 편집분이 바뀌어도(`documentVersion =
     * 2L`) 확정 실패의 `Show` 값(message·actionable)은 v1 과 완전히 동일하다 —
     * `distinctUntilChanged` 가 재방출 자체를 삼켜 seam 이 이를 관측조차 하지 못하고
     * `waitUntil` 이 타임아웃으로 RED 가 된다. 판별자 필드 유무와 무관하게 RED 다(`Show` 는
     * `failedVersion` 을 포함하지 않는다).
     */
    @Test
    fun t_r1h_dismissThenNewEditionFailure_reArmsAndRedisplays() {
        val h = harness()
        h.repo.enqueue { throw IOException("disk full") } // seed v1
        seedInitialFailure(h)

        h.repo.enqueue { throw IOException("disk full") } // v2 편집분의 확정 실패(동일 사유)

        composeContent(h)
        awaitSnackbar(h, expectActionable = true)

        h.composeTestRule.runOnUiThread { h.snackbarHostState.currentSnackbarData?.dismiss() }
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            h.snackbarHostState.currentSnackbarData == null
        }

        h.documentVersion.value = 2L // 새 편집분
        runBlocking { h.controller.flushNow() } // 새 편집분의 확정 실패 착지

        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            h.snackbarHostState.currentSnackbarData?.visuals?.message?.contains("disk full") == true
        }
        assertThat(h.snackbarHostState.currentSnackbarData?.visuals?.actionLabel).isEqualTo("지금 저장")
    }

    /**
     * T-R1j — 캡처 시점 상보 가드: T-R1h 만으로는 "캡처 시점 = 표출 개시" 라는 재무장의
     * 핵심을 재지 못한다 — T-R1h 는 dismiss 가 새 실패보다 먼저 일어나는 순서만 재므로,
     * 캡처를 dismiss 분기 안으로 옮긴 회귀(재독 방식)에서도 그대로 GREEN 이다(분기 안에서
     * 재독해도 identity=1 → v2 착지 시 predicate 충족 → 재표출). 순서를 뒤집어 표출 중
     * 새 실패가 먼저 착지하고 그 다음에 dismiss 하는 상보 케이스를 둔다 — 캡처가 dismiss
     * 분기 안으로 옮겨지면 identity=2 를 억제 기준선으로 잡아 대기가 풀리지 않고 타임아웃
     * RED 가 된다.
     *
     * guard-first 형태 — 계약 탄생 가드: 사전에는 dismiss 가 `break` 이므로 재표출 자체가
     * 없어 RED(기능 부재형)다. 사후 GREEN.
     */
    @Test
    fun t_r1j_inSessionFailureThenDismiss_redisplaysImmediately() {
        val h = harness()
        h.repo.enqueue { throw IOException("disk full") } // seed v1
        seedInitialFailure(h)

        h.repo.enqueue { throw IOException("disk full") } // 표출 중 v2 재실패(동일 사유)

        composeContent(h)
        awaitSnackbar(h, expectActionable = true)

        h.documentVersion.value = 2L
        runBlocking { h.controller.flushNow() } // 표출 중 새 실패 착지 — 상류 무방출(Show 동등)

        h.composeTestRule.waitForIdle()
        assertThat(h.snackbarHostState.currentSnackbarData).isNotNull() // 유지 확인 — 교체 없음

        val beforeDismiss = h.snackbarHostState.currentSnackbarData
        h.composeTestRule.runOnUiThread { h.snackbarHostState.currentSnackbarData?.dismiss() }

        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            val current = h.snackbarHostState.currentSnackbarData
            // 인스턴스 동일성까지 배제한다 — dismiss 이전 데이터도 문면·actionLabel 이 이미
            // 동일해 "== "지금 저장"" 만으로는 즉시 재표출과 dismiss 미전파 경합을 구별하지
            // 못한다(material3 는 showSnackbar 코루틴 재개 후에야 currentSnackbarData 를 비운다).
            current != null && current !== beforeDismiss && current.visuals.actionLabel == "지금 저장"
        }
    }

    /**
     * T-R1i (시나리오 1) — D18=A 음성 절반: dismiss 후 **같은 version** 재실패(편집 없는
     * `flushNow` 재구동)에서는 재표출되지 않는다. `savedVersion` 기준 dirty 가드
     * (`AutoSaveController.saveOnce`)는 이전 시도가 실패했으므로 통과한다.
     *
     * T-R1g 관용구(`Thread.sleep(200)` + `waitForIdle` + null 단언)를 승계한다 — 벽시계 부정
     * 단언의 한계가 있어 이 축의 1차 판정은 실기기 확인이다. guard-first 형태 —
     * 사전(break)·사후 모두 GREEN 인 음성 상보 가드이며, 판정 대상은 회귀가 아니라 재무장의
     * 과발화다(`saveFailureSuppressionIdentity` 의 확정 한정 절 삭제, predicate 오작성 등).
     */
    @Test
    fun t_r1i_dismissThenSameVersionRefailure_noRedisplay() {
        val h = harness()
        h.repo.enqueue { throw IOException("disk full") } // seed v1
        seedInitialFailure(h)

        h.repo.enqueue { throw IOException("disk full") } // 같은 v1 재실패(편집 없음)

        composeContent(h)
        awaitSnackbar(h, expectActionable = true)

        h.composeTestRule.runOnUiThread { h.snackbarHostState.currentSnackbarData?.dismiss() }
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            h.snackbarHostState.currentSnackbarData == null
        }

        runBlocking { h.controller.flushNow() } // version 무전진 재실패

        Thread.sleep(200)
        h.composeTestRule.waitForIdle()

        assertThat(h.snackbarHostState.currentSnackbarData).isNull()
    }

    /**
     * T-R1i (시나리오 2) — 재공급 경로를 거친 뒤의 억제 유지: action 탭으로 촉발된 같은
     * version 재시도가 실패해 표출 세션 루프가 재공급(재표출)한 뒤 dismiss 하면, 그 뒤 같은
     * v1 의 확정 재전이가 (재)착지해도 재표출되지 않는다 — T-R1i 시나리오 1(탭 없이 곧장
     * dismiss)의 변형이며, 판정 축은 동일(같은 편집분 dismiss 억제 유지)하다.
     *
     * 이 가드는 sticky 기준선(직전 확정 판별자를 유지하는 `?: shownIdentity` — §2.3 KDoc)
     * 축을 재지 않는다 — 이 시나리오는 탭 재시도가 같은 v1 로 재실패할 뿐이라, 재공급
     * 캡처가 읽는 값은 sticky 유무와 무관하게 항상 v1 로 귀결된다(sticky 를 제거해도 이
     * 테스트는 GREEN 을 유지한다). sticky 축의 자동 실행 근거는 없고,
     * [EditorLoadWiringSourceGateTest] 의 구조 pin 만 그 절의 삭제를 막는다.
     */
    @Test
    fun t_r1i_tapRetrySameVersionRedisplay_dismissThenSameVersionSettles_noRedisplay() {
        val h = harness()
        h.repo.enqueue { throw IOException("disk full") } // seed v1
        seedInitialFailure(h)

        h.repo.enqueue { throw IOException("disk full") } // 탭 재시도 — 같은 v1 재실패(재표출 유발)

        composeContent(h)
        awaitSnackbar(h, expectActionable = true)

        val beforeTap = h.snackbarHostState.currentSnackbarData
        tapAction(h) // 탭 — 같은 v1 재실패. 재표출 가드가 break 하지 않는 경로(latest == null
        // 또는 latest == presentation) 어느 쪽이든 루프가 이터레이션 상단에서 다시 캡처하고
        // 같은 문면을 재표출한다.
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            val current = h.snackbarHostState.currentSnackbarData
            // 인스턴스 동일성까지 배제한다 — 탭 이전 데이터도 actionLabel 이 이미 "지금 저장"
            // 이라 그 값만으로는 재표출(새 Snackbar 인스턴스) 여부를 판별하지 못한다.
            current != null && current !== beforeTap && current.visuals.actionLabel == "지금 저장"
        }

        h.composeTestRule.runOnUiThread { h.snackbarHostState.currentSnackbarData?.dismiss() }
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            h.snackbarHostState.currentSnackbarData == null
        }

        Thread.sleep(200)
        h.composeTestRule.waitForIdle()

        assertThat(h.snackbarHostState.currentSnackbarData).isNull()
    }

    // ========================================
    // 하네스 조립
    // ========================================

    private fun harness(): Harness {
        val itemId = "item-execution-harness"
        val documentVersion = MutableStateFlow(0L)
        val repo = ScriptedGateRepository()
        val controller = AutoSaveController(
            itemId = itemId,
            documentVersion = documentVersion,
            currentDocument = { Document.createEmpty() },
            libraryRepository = repo,
            saveFailureStore = NoOpSaveFailureStore,
            recoverySnapshotStore = NoOpRecoverySnapshotStore,
            logger = NoOpLogger,
        )
        val snackbarHostState = SnackbarHostState()
        return Harness(
            composeTestRule = composeTestRule,
            repo = repo,
            controller = controller,
            documentVersion = documentVersion,
            snackbarHostState = snackbarHostState,
            applicationScope = applicationScope,
        )
    }

    /** seed 호출 — documentVersion 을 1 로 올려 즉시 [AutoSaveController.flushNow] 로 구동한다. */
    private fun seedInitialFailure(h: Harness) {
        h.documentVersion.value = 1L
        runBlocking { h.controller.flushNow() }
        assertThat(h.controller.savingState.value).isInstanceOf(SavingState.Error::class.java)
    }

    private fun composeContent(h: Harness) {
        h.composeTestRule.setContent { composeSeamBody(h) }
    }

    @androidx.compose.runtime.Composable
    private fun composeSeamBody(h: Harness) {
        val state by h.controller.savingState.collectAsState()
        LaunchedEffect(Unit) {
            snapshotFlow { h.snackbarHostState.currentSnackbarData?.visuals?.message }
                .collect { h.observedMessages += it }
        }
        SaveFailureSnackbarEffect(
            savingState = state,
            snackbarHostState = h.snackbarHostState,
            onManualSave = {
                h.applicationScope.launch { runCatching { h.controller.flushNow() } }
            },
        )
    }

    private fun awaitSnackbar(h: Harness, expectActionable: Boolean) {
        h.composeTestRule.waitForIdle()
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            h.snackbarHostState.currentSnackbarData != null
        }
        if (expectActionable) {
            assertThat(h.snackbarHostState.currentSnackbarData?.visuals?.actionLabel).isEqualTo("지금 저장")
        }
    }

    private fun tapAction(h: Harness) {
        h.composeTestRule.runOnUiThread {
            h.snackbarHostState.currentSnackbarData?.performAction()
        }
    }

    /**
     * 배리어 2단 (§9.2 필수 명세) — (a) [AutoSaveController.savingState] 가 [SavingState.Saving]
     * 에 도달함을 확인하고, (b) 그 상태가 composition 에 실제로 반영됨을 `waitForIdle` 로
     * 확인한 뒤에만 반환한다. 이 순서를 지키지 않으면(= gate 를 먼저 열면) 저장이 완주해버려
     * pre-fix RED 자체가 vacuous 해진다(§9.2 "RED 의 결정론").
     */
    private fun awaitSavingBarrier(h: Harness) {
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            h.controller.savingState.value is SavingState.Saving
        }
        h.composeTestRule.waitForIdle()
    }

    private data class Harness(
        val composeTestRule: androidx.compose.ui.test.junit4.ComposeContentTestRule,
        val repo: ScriptedGateRepository,
        val controller: AutoSaveController,
        val documentVersion: MutableStateFlow<Long>,
        val snackbarHostState: SnackbarHostState,
        val applicationScope: CoroutineScope,
        val observedMessages: MutableList<String?> = Collections.synchronizedList(mutableListOf()),
    )
}

/** [ScriptedGateRepository] 호출 계수 스냅샷 — 델타 계산용. */
private data class RepoCounts(val entry: Int, val completion: Int)

/**
 * 진입/완주 계수를 분리해 세는 [LibraryRepository] 대역 — 클래스 KDoc "진입/완주 계수 분리"
 * 참조. `saveDocument` 호출마다 순서대로 등록된 behavior 를 소비하고(소진되면 마지막 behavior
 * 를 반복), [CancellationException] 으로 중단된 호출은 완주로 세지 않는다.
 */
private class ScriptedGateRepository : LibraryRepository {
    val entryCount = AtomicInteger(0)
    val completionCount = AtomicInteger(0)
    private val behaviors = Collections.synchronizedList(mutableListOf<suspend () -> SaveDocumentOutcome>())

    fun enqueue(behavior: suspend () -> SaveDocumentOutcome) {
        behaviors += behavior
    }

    fun snapshot(): RepoCounts = RepoCounts(entryCount.get(), completionCount.get())

    fun deltaFrom(baseline: RepoCounts): RepoCounts =
        RepoCounts(entryCount.get() - baseline.entry, completionCount.get() - baseline.completion)

    override suspend fun saveDocument(itemId: String, document: Document): SaveDocumentOutcome {
        val callIndex = entryCount.getAndIncrement()
        val behavior = synchronized(behaviors) { behaviors.getOrNull(callIndex) ?: behaviors.last() }
        try {
            val outcome = behavior()
            completionCount.incrementAndGet()
            return outcome
        } catch (e: CancellationException) {
            throw e // 취소로 중단 — 완주로 세지 않는다(진입만 남는다)
        } catch (e: Throwable) {
            completionCount.incrementAndGet() // 취소가 아닌 실패는 "완주"다(정상 반환 대신 던짐)
            throw e
        }
    }

    private fun unused(): Nothing = error("SaveFailureSnackbarEffect 실행 하네스 영역 밖 호출")
    override fun observeAll(): Flow<List<LibraryItem>> = unused()
    override suspend fun get(itemId: String): LibraryItem? = unused()
    override suspend fun createDocument(displayName: String?): LibraryItem = unused()
    override suspend fun delete(itemId: String): Boolean = unused()
    override suspend fun rename(itemId: String, newName: String): Boolean = unused()
    override suspend fun importFromStream(input: InputStream, displayName: String?): LibraryItem = unused()
    override suspend fun exportToStream(itemId: String, output: OutputStream): Boolean = unused()
    override suspend fun exportToPdfStream(itemId: String, output: OutputStream): Boolean = unused()
    override suspend fun ensureThumbnail(itemId: String): String? = unused()
}
