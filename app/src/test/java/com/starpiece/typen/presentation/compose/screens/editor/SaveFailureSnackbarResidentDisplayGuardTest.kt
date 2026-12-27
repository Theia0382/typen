package com.starpiece.typen.presentation.compose.screens.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.application.autosave.AutoSaveController
import com.starpiece.typen.application.autosave.SavingState
import com.starpiece.typen.core.testing.BaseTest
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
import java.util.concurrent.atomic.AtomicInteger

/**
 * 상주 표출 회귀 창 가드 — 지속 실패 국면에서 정착 action 좌표를 반복 탭해도 Snackbar 가
 * 소거·재생성되지 않아야 한다는 계약(AC-R3)을 실 [SaveFailureSnackbarHost] + 실
 * [SaveFailureSnackbarEffect] + 실 [AutoSaveController] 위에서 잰다 — 재표출은 테스트 코드가
 * 아니라 프로덕션 seam 이 일으킨다([SnackbarHostState.showSnackbar] 를 테스트가 직접
 * 재호출하지 않는다).
 *
 * # RED→GREEN 대조의 통제
 *
 * 이 파일은 상주 표출 계약 도입 이전엔 material3 기본 content(`SnackbarHost(hostState)`) +
 * [SaveFailureSnackbarEffect] 의 구 시그니처(`onManualSave: () -> Job`)로 구성돼 프레임
 * 스윕에서 pre-fix RED 를 실측했다 — 이 클래스는 그 RED 프레임 k·`mainClock.currentTime` 실측값을
 * 리터럴로 담지 않는다. 상주 표출 도입 뒤 프레임 스윕
 * 메서드가 적응한 범위는 두 곳 한정이었다 — ① composition 대상 1 줄([composeGuardBody] 의
 * [SaveFailureSnackbarHost] 결선), ② seam 호출 인자([SaveFailureSnackbarEffect] 에서
 * `onManualSave` 인자 삭제). 재시도 계수 오라클·X 결선 앵커 2 건은 적응분이 아니라 상주
 * 표출과 함께 새로 둔 가드다.
 *
 * 스윕 절차(프레임 전진 → 정착 좌표 탭 → 매 프레임 non-null 단언)는 RED 실측 당시와 같다.
 * 다만 Fix-up 에서 **종료 단언이 한 번 강화**됐다 — 스윕 델타(`manualSaveCount - tapsBeforeSweep`)
 * 축을 분리해 vacuous GREEN 을 닫았고, 프레임 실패 메시지에 진단값을 병기했다. 강화는 통과
 * 조건을 좁히는 방향이므로 pre-fix RED 의 유효성을 훼손하지 않는다(강화 전 단언으로 RED 였던
 * 상태는 강화 후에도 RED 다). 이 대조는 그 사실을 명시한 상태로만 인용한다.
 *
 * # Q-1 채널 전제
 *
 * 채널 = unit(Robolectric). 근거는 [SnackbarScaleHitRoutingProbeTest] 가 확정한 채널 판정
 * (unit Robolectric 히트테스트가 `graphicsLayer` scale 역행렬을 반영함 — Q-1 GREEN, 재표출
 * 항목 B 의 SnackbarResult = Dismissed)이며, 이 전제가 반증되면 이 클래스는 androidTest
 * 채널로 옮겨 앵커한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h1280dp-land")
class SaveFailureSnackbarResidentDisplayGuardTest : BaseTest() {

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
     * 프레임 스윕 본체 — 정착 action 좌표를 매 프레임 반복 탭해도 Snackbar 가 매 프레임
     * non-null(소거되지 않음)이어야 한다. 스윕 진입 전 클릭 도달 계수([Harness.manualSaveCount])를
     * 채록해 스윕 안에서의 증가분(델타)을 종료 단언에서 별도로 관측함으로써, "탭이 게이팅
     * 구간에 떨어져 스윕 20 회가 전부 무음 소진되는" vacuous GREEN 을 차단한다.
     */
    @Test
    fun resident_display_survives_repeated_action_taps_across_the_reentry_window() {
        val h = harness()
        h.repo.enqueue { throw IOException(FAILURE_MESSAGE) } // 항상 실패 — 소진 후 마지막 behavior 반복

        h.documentVersion.value = 1L
        runBlocking { h.controller.flushNow() } // seed v1 실패 확정
        assertThat(h.controller.savingState.value).isInstanceOf(SavingState.Error::class.java)

        h.composeTestRule.mainClock.autoAdvance = false
        h.composeTestRule.setContent { composeGuardBody(h) }
        h.composeTestRule.mainClock.advanceTimeBy(600L)
        h.composeTestRule.waitForIdle()

        val before = h.snackbarHostState.currentSnackbarData
        assertThat(before).isNotNull()
        val actionCenter = h.composeTestRule.onNodeWithText(ACTION_LABEL)
            .fetchSemanticsNode().boundsInRoot.center

        // 탭 #1 — 저장 실패 재시도 촉발(대역 saveDocument 완주 대기, 실시간).
        val baseline = h.repo.snapshot()
        h.composeTestRule.onRoot().performTouchInput { click(actionCenter) }
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            h.repo.deltaFrom(baseline).completion >= 1
        }
        val tapsBeforeSweep = h.manualSaveCount.get()

        for (k in 1..20) {
            h.composeTestRule.mainClock.advanceTimeByFrame()
            h.composeTestRule.waitForIdle()
            h.composeTestRule.onRoot().performTouchInput { click(actionCenter) }
            h.composeTestRule.waitForIdle()

            assertWithMessage(
                "프레임 스윕 k=$k(mainClock=${h.composeTestRule.mainClock.currentTime}ms) 에서 " +
                    "Snackbar 가 소거됐다(manualSaveCount=${h.manualSaveCount.get()}, " +
                    "completionΔ=${h.repo.deltaFrom(baseline).completion}) — Q-1 프로브 교차로 " +
                    "정착 action 좌표를 겨냥한 탭이 X 로 라우팅됐다는 기전 A 로 해석한다."
            ).that(h.snackbarHostState.currentSnackbarData).isNotNull()
        }

        // 종료 단언 — post-fix 전용(pre-fix 는 위 루프 안에서 이미 RED 로 끝난다).
        assertThat(h.snackbarHostState.currentSnackbarData).isSameInstanceAs(before)
        assertThat(h.manualSaveCount.get() - tapsBeforeSweep).isGreaterThan(0)
        assertThat(h.manualSaveCount.get()).isAtLeast(1)
        assertThat(h.observedMessages.count { it != null }).isEqualTo(1)
    }

    /**
     * 재시도 계수 오라클 — AC-R3 "재생성 0": 활성 배리어 → 탭 → 완주 델타 대기 → 정착
     * 배리어(프레임 전진 + `waitForIdle`)를 3 회 반복해도 Snackbar 는 재생성되지 않는다.
     * 매 반복 뒤 카운터·완주 델타·인스턴스 동일성을 함께 재확인해, 어느 한 회차에서만
     * 재생성이 일어나고 이후 회차가 그 사실을 덮어써 가리는 경로를 차단한다.
     */
    @Test
    fun resident_display_repeated_action_taps_do_not_recreate_the_instance() {
        val h = harness()
        h.repo.enqueue { throw IOException(FAILURE_MESSAGE) } // 항상 실패

        h.documentVersion.value = 1L
        runBlocking { h.controller.flushNow() } // seed v1 실패 확정
        assertThat(h.controller.savingState.value).isInstanceOf(SavingState.Error::class.java)

        h.composeTestRule.mainClock.autoAdvance = false
        h.composeTestRule.setContent { composeGuardBody(h) }
        h.composeTestRule.mainClock.advanceTimeBy(600L)
        h.composeTestRule.waitForIdle()

        val before = h.snackbarHostState.currentSnackbarData
        assertThat(before).isNotNull()
        val actionCenter = h.composeTestRule.onNodeWithText(ACTION_LABEL)
            .fetchSemanticsNode().boundsInRoot.center

        repeat(3) { attempt ->
            val baseline = h.repo.snapshot()
            awaitActionEnabled(h)
            h.composeTestRule.onRoot().performTouchInput { click(actionCenter) }
            h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
                h.repo.deltaFrom(baseline).completion >= 1
            }
            h.composeTestRule.mainClock.advanceTimeByFrame()
            h.composeTestRule.waitForIdle()

            assertWithMessage("반복 #${attempt + 1} 뒤 Snackbar 인스턴스가 바뀌었다 — 재생성됐다")
                .that(h.snackbarHostState.currentSnackbarData).isSameInstanceAs(before)
        }

        assertThat(h.manualSaveCount.get()).isEqualTo(3)
        assertThat(h.repo.snapshot().completion).isEqualTo(4) // seed 1 + 재시도 3
        assertThat(h.snackbarHostState.currentSnackbarData).isSameInstanceAs(before)
        assertThat(h.observedMessages.count { it != null }).isEqualTo(1)
    }

    /**
     * X 결선 실행 앵커 — dismissAction 의 `onClick = data::dismiss` 결선, X 노드에
     * [SAVE_FAILURE_SNACKBAR_DISMISS_CD] 가 실제로 부착됐는지, ADR-0053 dismiss 재무장
     * 축을 실행으로 앵커한다. 같은 편집분의 재착지 억제 축은
     * [SaveFailureSnackbarEffectExecutionTest] 의 T-R1i 가 소유하고, 상주 중 억제 기준선
     * 전진 축은 같은 클래스의 T-R1j 반전·T-R1k 가 소유한다 — 이 메서드는 새 편집분의 확정 실패가
     * 재무장하는지만 관측한다. [SaveFailureSnackbarEffectExecutionTest] 의 `dismiss()` 는 host
     * state API 직호출이라 X 노드 결선의 자동 커버리지가 없었다(이 메서드가 유일하게 노드
     * 경로를 탄다).
     */
    @Test
    fun resident_display_dismiss_node_wiring_suppresses_then_rearms_on_new_edition() {
        val h = harness()
        h.repo.enqueue { throw IOException(FAILURE_MESSAGE) } // seed v1

        h.documentVersion.value = 1L
        runBlocking { h.controller.flushNow() }
        assertThat(h.controller.savingState.value).isInstanceOf(SavingState.Error::class.java)

        h.composeTestRule.mainClock.autoAdvance = false
        h.composeTestRule.setContent { composeGuardBody(h) }
        h.composeTestRule.mainClock.advanceTimeBy(600L)
        h.composeTestRule.waitForIdle()

        assertThat(h.snackbarHostState.currentSnackbarData).isNotNull()

        h.composeTestRule.onNodeWithContentDescription(SAVE_FAILURE_SNACKBAR_DISMISS_CD).performClick()
        h.composeTestRule.mainClock.advanceTimeByFrame()
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            h.snackbarHostState.currentSnackbarData == null
        }
        assertThat(h.snackbarHostState.currentSnackbarData).isNull() // 같은 편집분 — 재표출 없음(억제 지속은 T-R1i·T-R1j 소유)

        h.repo.enqueue { throw IOException(FAILURE_MESSAGE) } // 새 편집분의 확정 실패
        h.documentVersion.value = 2L
        runBlocking { h.controller.flushNow() }

        h.composeTestRule.mainClock.advanceTimeBy(600L)
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            h.snackbarHostState.currentSnackbarData != null
        }
        assertThat(h.snackbarHostState.currentSnackbarData?.visuals?.actionLabel).isEqualTo(ACTION_LABEL)
    }

    /**
     * action 활성 배리어 — `enabled = manualSaveEnabled` 게이팅 구간을 지난 뒤에만 반환한다.
     * 비활성 구간의 클릭은 클릭 시맨틱이 없어 예외 없이 무음 소진되므로, 이 배리어 없이 곧장
     * 반복 탭하면 어느 한 회차가 통째로 삼켜져도 겉으로 드러나지 않는다.
     */
    private fun awaitActionEnabled(h: Harness) {
        h.composeTestRule.waitUntil(timeoutMillis = 5_000) {
            isManualSaveEnabled(h.controller.savingState.value)
        }
        h.composeTestRule.mainClock.advanceTimeByFrame()
        h.composeTestRule.waitForIdle()
        h.composeTestRule.onNodeWithText(ACTION_LABEL).assertIsEnabled()
    }

    @Composable
    private fun composeGuardBody(h: Harness) {
        val state by h.controller.savingState.collectAsState()
        LaunchedEffect(Unit) {
            snapshotFlow { h.snackbarHostState.currentSnackbarData?.visuals?.message }
                .collect { h.observedMessages += it }
        }
        SaveFailureSnackbarEffect(
            savingState = state,
            snackbarHostState = h.snackbarHostState,
        )
        Box(modifier = Modifier.fillMaxSize()) {
            SaveFailureSnackbarHost(
                hostState = h.snackbarHostState,
                manualSaveEnabled = isManualSaveEnabled(state),
                onManualSave = {
                    h.manualSaveCount.incrementAndGet()
                    h.applicationScope.launch { runCatching { h.controller.flushNow() } }
                },
            )
        }
    }

    private fun harness(): Harness {
        val itemId = "item-resident-display-guard"
        val documentVersion = MutableStateFlow(0L)
        val repo = ScriptedGateRepository()
        val controller = buildScriptedAutoSaveController(repo, documentVersion, itemId)
        return Harness(
            composeTestRule = composeTestRule,
            repo = repo,
            controller = controller,
            documentVersion = documentVersion,
            snackbarHostState = SnackbarHostState(),
            applicationScope = applicationScope,
        )
    }

    private data class Harness(
        val composeTestRule: ComposeContentTestRule,
        val repo: ScriptedGateRepository,
        val controller: AutoSaveController,
        val documentVersion: MutableStateFlow<Long>,
        val snackbarHostState: SnackbarHostState,
        val applicationScope: CoroutineScope,
        val manualSaveCount: AtomicInteger = AtomicInteger(0),
        val observedMessages: MutableList<String?> = Collections.synchronizedList(mutableListOf()),
    )

    private companion object {
        const val ACTION_LABEL = "지금 저장"
        const val FAILURE_MESSAGE = "disk full"
    }
}
