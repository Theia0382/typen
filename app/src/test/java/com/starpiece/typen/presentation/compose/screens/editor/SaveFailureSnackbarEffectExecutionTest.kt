package com.starpiece.typen.presentation.compose.screens.editor

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.application.autosave.AutoSaveController
import com.starpiece.typen.application.autosave.SavingState
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.library.repository.SaveDocumentOutcome
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.Collections

/**
 * [SaveFailureSnackbarEffect] 실행 하네스 — 실 composition 위에서 D12(applicationScope
 * 위임)·D14(seam 표출)·D15(투영 접기) 가 합류하는 자기취소 폐쇄·상주 표출·비간섭을 실측한다.
 *
 * 실 [SaveFailureSnackbarHost] 를 composition 한다(action 이 host content 를
 * 거쳐 hoist 위임을 직접 호출하므로, `SnackbarData` 의 액션 실행 메서드로는 그 경로를 재현할
 * 수 없다). 탭은 실 노드 [androidx.compose.ui.test.performClick] 으로 합성한다 —
 * [awaitActionEnabled] 배리어로 `enabled = manualSaveEnabled` 게이팅 구간을 지난 뒤에만
 * 클릭한다(비활성 구간의 클릭은 클릭 시맨틱이 없어 예외 없이 무음 소진된다).
 *
 * # 이 하네스가 재는 축과 재지 않는 축
 *
 * 이 하네스가 재는 축은 D12(`applicationScope` 위임 저장)·D15(투영 접기)·상주 표출의 취소
 * 면역·재무장·비간섭이다. seam 의 `LaunchedEffect(Unit)` **key 축**(자기취소 금지 불변식 그
 * 자체)은 이 하네스가 재지 않는다 — 여기 hoist 위임은 프로덕션과 동형으로
 * `applicationScope` 위임형이라, seam 의 key 를 `savingState` 로 되돌려도 아래 12건은 전부
 * GREEN 이다. key 축의 유일한 회귀 가드는 소스 게이트
 * ([EditorLoadWiringSourceGateTest.seamKeyIsFixedToUnitAndNotReboundToSavingState])다.
 *
 * # 진입/완주 계수 분리 (배리어 결정론)
 *
 * [ScriptedGateRepository] 는 `saveDocument` 호출마다 **진입**(behavior 시작 전)과 **완주**
 * (behavior 가 [CancellationException] 없이 반환 또는 실패로 끝난 뒤)를 별도로 센다 —
 * 취소로 중단된 호출은 진입만 되고 완주되지 않는다. 각 테스트는 탭 직전 계수를 기준선으로
 * 잡고, 그 이후의 델타로 판정한다(사전 seed 호출과 섞이지 않도록).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class SaveFailureSnackbarEffectExecutionTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After
    fun tearDownScope() {
        // 끝날 때까지 기다린다 — 취소만 하면 백그라운드 스레드가 정리 뒤에 Compose 상태를 써서, 같은 JVM 의 이후 Compose
        // 테스트가 idle 에 도달하지 못한다
        runBlocking { applicationScope.coroutineContext.job.cancelAndJoin() }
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
     * T-R1c — 상주 재시도: 실패 고정(같은 원인 문면) 상태에서 탭 → 재실패해도 Snackbar 는
     * 소거·재생성되지 않고 같은 인스턴스로 상주한다 → 재탭 → 이번엔 성공, 그때 비로소
     * 소거된다. 완주 계수 2(탭 유발 2회 — 실패 1 + 성공 1), 표출은 세션 전체에서 1 회뿐이다
     * (AC-R3 — 재생성 0).
     *
     * 인스턴스 동일성 오라클 재설계 — 계약이 "재생성 0" 이라는 부정형이므로 단언을
     * 단순 반전(`!==` → `===`)만 하면 배리어 진입 즉시 참이 되어 관측 창이 사라진다. 정착
     * 배리어(완주 배리어 뒤 확정 Error 도달 + 프레임 전진 + `waitForIdle`) → `isSameInstanceAs`
     * 직접 단언 → 시간 무관 오라클(`observedMessages.count { it != null } == 1` — 소거·재표출이
     * 있었다면 `null → message` 추가 관측으로 계수가 늘어난다)로 재설계한다.
     */
    @Test
    fun t_r1c_retapAfterFailure_residentActionRetriesUntilSuccess() {
        val h = harness()
        h.repo.enqueue { throw IOException("disk full") } // seed
        seedInitialFailure(h)

        h.repo.enqueue { throw IOException("disk full") } // 탭#1 — 재실패(동일 원인)
        h.repo.enqueue { SaveDocumentOutcome.SAVED } // 탭#2 — 성공

        composeContent(h)
        awaitSnackbar(h, expectActionable = true)
        val baseline = h.repo.snapshot()
        val before = h.snackbarHostState.currentSnackbarData

        tapAction(h) // 탭#1 — 재실패, 같은 확정값이라 상주 표출은 그대로 유지된다
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            h.repo.deltaFrom(baseline).completion >= 1
        }
        // 정착 배리어 — 확정 Error 도달 뒤 프레임을 전진시켜 pending 애니메이션·재구성을 모두
        // 흘려보낸 상태에서 인스턴스 동일성을 잰다.
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            (h.controller.savingState.value as? SavingState.Error)?.settled == true
        }
        repeat(3) { h.composeTestRule.mainClock.advanceTimeByFrame() }
        h.composeTestRule.waitForIdle()

        assertThat(h.snackbarHostState.currentSnackbarData).isSameInstanceAs(before)
        assertThat(h.snackbarHostState.currentSnackbarData?.visuals?.actionLabel).isEqualTo("지금 저장")
        assertThat(h.observedMessages.count { it != null }).isEqualTo(1)

        tapAction(h) // 탭#2 — 성공, 이번에 비로소 소거된다
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            h.controller.savingState.value == SavingState.Idle
        }
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            h.snackbarHostState.currentSnackbarData == null
        }

        val delta = h.repo.deltaFrom(baseline)
        assertThat(delta.completion).isEqualTo(2)
        assertThat(h.controller.savingState.value).isEqualTo(SavingState.Idle)
        assertThat(h.observedMessages.count { it != null }).isEqualTo(1)
    }

    /**
     * T-R1d — 성공 소거 + 과도 재표출 부재: 탭 → 성공 → `currentSnackbarData == null`(K2) +
     * 완주 1 + 성공 이후 새 문면의 Snackbar 가 다시 표출되지 않는다(과도 재표출 0).
     *
     * 이 오라클(`observedMessages.count { it != null } == 1`·성공 후 `currentSnackbarData ==
     * null`)은 상주 표출 계약에서도 그대로 유지된다 — 성공은 `Hide` 로 접혀 [collectLatest]
     * 취소가 진행 중이던 `showSnackbar` 를 취소·소거하며, 그 뒤 재구독으로 인한 과도한
     * 재표출은 없다(재표출은 이 effect 가 새 `Show` 를 받을 때만 일어난다 — seam KDoc "상주
     * 표출" 참조).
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
            val message = h.snackbarHostState.currentSnackbarData?.visuals?.message
            message != null && message != markerMessage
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
            h.snackbarHostState.currentSnackbarData?.visuals?.message?.contains(INTERNAL_FAILURE_TEXT) == true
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
            h.snackbarHostState.currentSnackbarData?.visuals?.message?.contains(INTERNAL_FAILURE_TEXT) == true
        }
        assertThat(h.snackbarHostState.currentSnackbarData?.visuals?.actionLabel).isEqualTo("지금 저장")
    }

    /**
     * T-R1j — D22 가드 본체(억제 기준선의 표출 기간 추적): 표출 중 새 편집분(v2)의 확정
     * 실패가 착지해도(동일 문면 — 상류 무방출) 표출은 재표출 없이 그대로 유지되고, 그 뒤
     * dismiss 하면 그 시점까지 통지된 v1·v2 편집분 전부가 함께 억제된다 — dismiss 직후
     * 즉시 재표출되지 않는다. 그 뒤 새 편집분(v3)의 확정 실패가 착지해야 비로소 재무장해
     * 재표출한다.
     *
     * # guard-first — 계약 반전(pre-fix RED)
     *
     * D22 tracker 도입 전(Stage 25)에는 `shownIdentity` 가 표출 개시 시점 캡처(v1)에서
     * 전진하지 않는다 — 표출 중 착지한 v2 는 관측되지 않고 dismiss 뒤 baseline 은 여전히
     * v1 이다. 그 결과 `.first { it != null && it != v1 }` 이 이미 확정돼 있던 v2 로 즉시
     * 충족돼 재표출된다(구 이름 `t_r1j_inSessionFailureThenDismiss_redisplaysImmediately`,
     * 이 테스트의 반대 방향 단언). tracker 도입 뒤에는 baseline 이 v2 로 전진하므로 dismiss
     * 직후 재표출이 없고 v3 착지에서만 재무장한다 — 이 테스트는 그 반전을 단언한다. 사전
     * (Stage 25 산출 위, 단언만 반전)은 RED, tracker 삽입 뒤(Stage 26)는 GREEN.
     */
    @Test
    fun t_r1j_inSessionFailureThenDismiss_suppressesUntilNextEdition() {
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

        h.composeTestRule.runOnUiThread { h.snackbarHostState.currentSnackbarData?.dismiss() }
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            h.snackbarHostState.currentSnackbarData == null
        }

        // 즉시 재표출 없음 — v2 까지 통지된 편집분은 dismiss 로 함께 억제된다.
        Thread.sleep(200)
        h.composeTestRule.waitForIdle()
        assertThat(h.snackbarHostState.currentSnackbarData).isNull()

        h.repo.enqueue { throw IOException("disk full") } // v3 편집분의 확정 실패(동일 사유)
        h.documentVersion.value = 3L
        runBlocking { h.controller.flushNow() } // 새 편집분 착지 — 재무장

        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            h.snackbarHostState.currentSnackbarData?.visuals?.message?.contains(INTERNAL_FAILURE_TEXT) == true
        }
        assertThat(h.snackbarHostState.currentSnackbarData?.visuals?.actionLabel).isEqualTo("지금 저장")
    }

    /**
     * T-R1k — D22 tracker 의 null 무시(sticky) 판정: 표출 중 v2 착지(기준선 v2 로 전진) →
     * v3 저장을 gate 로 [SavingState.Saving] 에 매단 채 dismiss(그 순간 확정 판별자는
     * `null`) → tracker 가 그 `null` 로 기준선을 덮어쓰지 않았다면 baseline 은 여전히 v2 →
     * gate 해제(v3 확정 실패 착지, v3 != v2) → 재표출.
     *
     * `if (identity != null) shownIdentity = identity` 절이 삭제되면(= tracker 가 `null` 도
     * 그대로 대입) dismiss 순간 `shownIdentity` 가 `null` 로 덮여 baseline 산출이
     * `suppressionIdentities.first { it != null }` 로 새로 시작되고, 그 첫 non-null 값이
     * 바로 gate 해제로 착지하는 v3 자신이 된다 — baseline 이 v3 로 서버려
     * `.first { it != null && it != baseline }` 가 v3 자신을 다시 걸러내 재표출이 뒤
     * 편집분(v4)까지 미뤄진다. 이 테스트는 v3 착지에서 즉시 재표출됨을 확인해 그 회귀를
     * 잡는다 — sticky 절을 실행으로 재는 유일한 오라클(구조 pin ⑤(a1-iv)는 위치만 잰다).
     */
    @Test
    fun t_r1k_trackerIgnoresUnsettledNullAndPreservesInSessionBaseline() {
        val h = harness()
        h.repo.enqueue { throw IOException("disk full") } // seed v1
        seedInitialFailure(h)

        h.repo.enqueue { throw IOException("disk full") } // 표출 중 v2 재실패(동일 사유) — 기준선 v2 로 전진

        composeContent(h)
        awaitSnackbar(h, expectActionable = true)

        h.documentVersion.value = 2L
        runBlocking { h.controller.flushNow() }
        h.composeTestRule.waitForIdle()
        assertThat(h.snackbarHostState.currentSnackbarData).isNotNull() // 유지 확인 — 교체 없음

        val gate = CompletableDeferred<Unit>()
        h.repo.enqueue { gate.await(); throw IOException("disk full") } // v3 — Saving 에 매단다

        h.documentVersion.value = 3L
        val flushJob = h.applicationScope.launch { h.controller.flushNow() }
        awaitSavingBarrier(h) // v3 진행 중(확정 판별자 null) — 이 상태에서 dismiss

        h.composeTestRule.runOnUiThread { h.snackbarHostState.currentSnackbarData?.dismiss() }
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            h.snackbarHostState.currentSnackbarData == null
        }

        gate.complete(Unit) // v3 확정 실패 착지 — baseline(v2) 과 달라 즉시 재무장해야 한다
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            h.snackbarHostState.currentSnackbarData?.visuals?.message?.contains(INTERNAL_FAILURE_TEXT) == true
        }
        assertThat(h.snackbarHostState.currentSnackbarData?.visuals?.actionLabel).isEqualTo("지금 저장")
        flushJob.cancel()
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
     * T-R1i (시나리오 2) — 상주 재시도 뒤의 억제 유지: action 탭으로 촉발된 같은 version
     * 재시도가 실패해도 Snackbar 는 같은 인스턴스로 상주한다(재생성 0) → dismiss → 그 뒤 같은
     * v1 의 확정 재전이가 (재)착지해도 재표출되지 않는다 — T-R1i 시나리오 1(탭 없이 곧장
     * dismiss)의 변형이며, 판정 축은 동일(같은 편집분 dismiss 억제 유지)하다.
     *
     * 상주 배리어 앞부분은 T-R1c 와 같은 오라클 재설계(정착 배리어 + `isSameInstanceAs` +
     * 문면 관측 계수)를 쓴다 — 계약이 "재생성 0" 이라는 부정형이라 단순 반전 단언은 관측
     * 창이 없다.
     */
    @Test
    fun t_r1i_tapRetrySameVersionResidentThenDismiss_sameVersionSettles_noRedisplay() {
        val h = harness()
        h.repo.enqueue { throw IOException("disk full") } // seed v1
        seedInitialFailure(h)

        h.repo.enqueue { throw IOException("disk full") } // 탭 재시도 — 같은 v1 재실패

        composeContent(h)
        awaitSnackbar(h, expectActionable = true)
        val baseline = h.repo.snapshot()

        val beforeTap = h.snackbarHostState.currentSnackbarData
        tapAction(h) // 탭 — 같은 v1 재실패. 상주 표출은 소거·재생성되지 않는다.
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            h.repo.deltaFrom(baseline).completion >= 1
        }
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            (h.controller.savingState.value as? SavingState.Error)?.settled == true
        }
        repeat(3) { h.composeTestRule.mainClock.advanceTimeByFrame() }
        h.composeTestRule.waitForIdle()

        assertThat(h.snackbarHostState.currentSnackbarData).isSameInstanceAs(beforeTap)
        assertThat(h.observedMessages.count { it != null }).isEqualTo(1)

        h.composeTestRule.runOnUiThread { h.snackbarHostState.currentSnackbarData?.dismiss() }
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            h.snackbarHostState.currentSnackbarData == null
        }

        runBlocking { h.controller.flushNow() } // version 무전진 재실패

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
        val controller = buildScriptedAutoSaveController(repo, documentVersion, itemId)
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
        )
        SaveFailureSnackbarHost(
            hostState = h.snackbarHostState,
            manualSaveEnabled = isManualSaveEnabled(state),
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

    /**
     * action 활성 배리어 — `enabled = manualSaveEnabled` 게이팅 구간(Saving·미확정) 을 지난
     * 뒤에만 반환한다. `TextButton` 이 비활성인 동안의 클릭은 클릭 시맨틱이 없어 예외 없이
     * 무음 소진되므로, 이 배리어 없이 곧장 클릭하면 탭이 통째로 삼켜진다(원인 불명 타임아웃 —
     * 클래스 KDoc 참조). 모든 모의 탭 앞에 필수.
     */
    private fun awaitActionEnabled(h: Harness) {
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            isManualSaveEnabled(h.controller.savingState.value)
        }
        h.composeTestRule.waitForIdle()
        h.composeTestRule.onNodeWithText("지금 저장").assertIsEnabled()
    }

    private fun tapAction(h: Harness) {
        awaitActionEnabled(h)
        h.composeTestRule.onNodeWithText("지금 저장").performClick()
    }

    /**
     * 배리어 2단 (§9.2 필수 명세) — (a) [AutoSaveController.savingState] 가 [SavingState.Saving]
     * 에 도달함을 확인하고, (b) 그 상태가 composition 에 실제로 반영됨을 `waitForIdle` 로
     * 확인한 뒤에만 반환한다. 이 순서를 지키지 않으면(= gate 를 먼저 열면) 저장이 완주해버려
     * 이 배리어를 딛고 서는 시나리오가 vacuous 해진다.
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

/**
 * 하네스 저장소가 `java.io.IOException("disk full")` 로 일으킨 저장 실패의 Snackbar 사유 문구 — 문서 예외가
 * 아닌 예외라 분류는 앱 내부 오류다(실 문서 저장소는 표준 입출력 예외를 도메인 예외로 분류해 내보내므로 이
 * 분류는 하네스 고유다). Snackbar 는 분류 문면만 싣고 예외 메시지("disk full")는 싣지 않는다(ADR-0189).
 * 수기 리터럴 오라클.
 */
private const val INTERNAL_FAILURE_TEXT = "앱 내부 오류가 발생했습니다"
