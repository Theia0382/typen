package com.starpiece.typen.presentation.compose.screens.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.core.testing.BaseTest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicReference

/**
 * Q-1 선행 전제 프로브 — Robolectric(전역 SDK) 히트테스트가 material3 재표출 항목의
 * `graphicsLayer` scale(중심 pivot, 0.8→1.0) 역행렬을 실제로 반영해, "정착 action 위치를
 * 겨냥한 고정 좌표 탭이 축소된 신규 항목의 X(dismiss) 로 라우팅되는지" 를 확정한다.
 *
 * [SaveFailureSnackbarResidentDisplayGuardTest] 의 구동 채널(unit vs androidTest) 이 이
 * 판정에 종속된다 — Robolectric 레이어 역행렬이 히트테스트까지 scale 을 반영하지 않으면 unit
 * 창 가드는 pre-fix 에서도 vacuous GREEN(탭이 항상 action 으로 라우팅돼 회귀를 볼 수 없음)이
 * 된다.
 *
 * # 판정 근거 (재표출 물리 — material3 1.3.0 바이트코드 실측)
 *
 * 정착(s=1) 상태의 action 중심 좌표 x 를 Box 중심 cx 대비로 두면, 축소 s 에서 신규 항목
 * 기준으로 같은 화면 좌표는 Box-local `cx + (x − cx)/s` 로 사상된다 — 축소된 신규 항목
 * 관점에서는 정착 위치를 겨냥한 탭이 바깥(X 방향)으로 밀린 것과 같다. 히트 좌표는 실 노드
 * 측정(`boundsInRoot`)에서 도출한다 — 타이밍 상한만 material3 기본 지연 상수를 근거로 잡는다.
 *
 * §2.12-(1) 의 단일 프레임 절차 대신 30 프레임 스윕을, X 노드 구조 선택 대신
 * [SnackbarResult] 판정을 쓴다 — 이탈 2건. 정착 후 탭은 [SnackbarResult.ActionPerformed] 로
 * 갈라지므로 [SnackbarResult.Dismissed] 관측은 scale 역행렬 반영의 충분조건이며 판정력은
 * 보존된다.
 *
 * # `mainClock.autoAdvance` 운용 — 정착은 표준 관용구로, 재표출 창만 프레임 정밀 제어로
 *
 * `autoAdvance=false` 를 [SnackbarHostState.showSnackbar] 최초 표출 전부터 걸면 그 코루틴이
 * `Dispatchers.IO` 위임이라(클래스 전역 [scope]), `advanceTimeBy` 가 이 [SnackbarHost] 의
 * 최초 재구성 자체를 태우지 못하는 사례를 실측했다(semantics 트리가 끝내 비어있음 — 원인은
 * 이 파일이 규명하지 않는다). [settleShow] 는 그 구간만 `autoAdvance=true`(표준 관용구)로
 * 임시 전환해 우회한다 — 재표출 창(스케일 애니메이션 자체)의 프레임 정밀 제어는 A 정착 **후**
 * `autoAdvance=false` 로 전환해서만 수행한다.
 *
 * # 결과 판정
 *
 * 재표출 항목(B)의 [SnackbarResult] 가 [SnackbarResult.Dismissed] 면 탭이 X 로 라우팅됐다는
 * 뜻이다 — 프로브 성립, unit(Robolectric) 채널이 창 가드를 구동할 수 있다.
 * [SnackbarResult.ActionPerformed] 면 히트테스트가 scale 역행렬을 반영하지 않는다는 뜻 —
 * androidTest(실 RenderNode) 채널로 창 가드를 앵커해야 한다. 어느 쪽이든 결과와
 * `mainClock.currentTime` 은 Stage Worklog 에 실측대로 채록한다(추측 금지).
 *
 * 두 번째 메서드(Q-2, 부수 관측)는 지연 개시 후 0~15 프레임을 스윕해 "action 도 X 도 아닌"
 * 무히트(관통) 구간이 나타나는지 기록한다. 채널 판정에는 관여하지 않는다 — 원인은 이 파일이
 * 규명하지 않는다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h1280dp-land")
class SnackbarScaleHitRoutingProbeTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After
    fun tearDown() {
        // 끝날 때까지 기다린다 — 취소만 하면 백그라운드 스레드가 정리 뒤에 Compose 상태를 써서, 같은 JVM 의 이후 Compose
        // 테스트가 idle 에 도달하지 못한다
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
    }

    private suspend fun SnackbarHostState.showFailureVisuals(): SnackbarResult = showSnackbar(
        message = FAILURE_MESSAGE,
        actionLabel = ACTION_LABEL,
        withDismissAction = true,
        duration = SnackbarDuration.Indefinite,
    )

    /** [androidx.compose.ui.test.junit4.ComposeContentTestRule.waitUntil] 의 무예외 변형. */
    private fun waitUntilOrTimeout(timeoutMillis: Long, condition: () -> Boolean): Boolean = try {
        composeTestRule.waitUntil(timeoutMillis = timeoutMillis, condition = condition)
        true
    } catch (e: ComposeTimeoutException) {
        false
    }

    /**
     * 표출을 정착시킨다 — `autoAdvance` 를 이 호출 동안만 켠다(클래스 KDoc "autoAdvance 운용"
     * 참조). 호출 전 `autoAdvance` 값을 복원하고 반환한다.
     */
    private fun settleShow(hostState: SnackbarHostState) {
        val before = composeTestRule.mainClock.autoAdvance
        composeTestRule.mainClock.autoAdvance = true
        scope.launch { hostState.showFailureVisuals() }
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            hostState.currentSnackbarData?.visuals?.actionLabel == ACTION_LABEL
        }
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.autoAdvance = before
    }

    @Test
    fun reentry_item_scale_window_probe_records_hit_routing_channel() {
        val hostState = SnackbarHostState()
        composeTestRule.setContent {
            Box(modifier = Modifier.fillMaxSize()) {
                SnackbarHost(hostState = hostState) // material3 기본 content — 프로덕션과 동형
            }
        }

        settleShow(hostState)
        val actionCenter = composeTestRule.onNodeWithText(ACTION_LABEL)
            .fetchSemanticsNode().boundsInRoot.center

        // 이 지점부터 재표출 창을 프레임 단위로 정밀 제어한다.
        composeTestRule.mainClock.autoAdvance = false

        // A dismiss 직후 B 표출(같은 visuals) — 구 항목이 fade-out(75ms) 중이라 지연 조건 성립.
        composeTestRule.runOnUiThread { hostState.currentSnackbarData?.dismiss() }
        val resultB = AtomicReference<SnackbarResult?>()
        scope.launch { resultB.set(hostState.showFailureVisuals()) }
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            hostState.currentSnackbarData?.visuals?.actionLabel == ACTION_LABEL
        }

        // 재표출 창을 프레임 단위로 스윕하며 매 프레임 같은(정착 s=1 기준) 좌표를 탭한다 —
        // 어느 프레임에서든 Dismissed 로 라우팅되면 창 안 오탭이 재현된 것이다(channel=unit).
        // 정착(150+75=225ms ≈ 15 프레임)까지 여유를 두고 30 프레임(480ms)을 상한으로 스윕한다.
        var resolvedAtFrame: Int? = null
        for (k in 1..30) {
            composeTestRule.mainClock.advanceTimeByFrame()
            composeTestRule.onRoot().performTouchInput { click(actionCenter) }
            composeTestRule.waitForIdle()
            if (resultB.get() != null) {
                resolvedAtFrame = k
                break
            }
        }

        assertWithMessage(
            "30 프레임(480ms) 스윕에서도 B 의 SnackbarResult 가 결정되지 않았다 — 정착 action " +
                "좌표를 겨냥한 탭이 action 에도 X 에도 라우팅되지 않는다는 뜻(무히트)이다."
        ).that(resultB.get()).isNotNull()

        val channel = if (resultB.get() == SnackbarResult.Dismissed) "unit(Robolectric)" else "androidTest"
        // 실측 결과 채록 — 판정은 이 로그 + assertion 아래를 Stage Worklog 에 그대로 옮긴다.
        println(
            "[Q-1] resultB=${resultB.get()} resolvedAtFrame=$resolvedAtFrame " +
                "mainClock.currentTime=${composeTestRule.mainClock.currentTime}ms channel=$channel"
        )
        assertThat(resultB.get()).isEqualTo(SnackbarResult.Dismissed)
    }

    /**
     * Q-2 부수 관측 — 0~15 프레임 스윕에서 "action 도 X 도 아닌" 무히트(관통) 구간이 실제로
     * 나타나는지 기록한다. 전 프레임 NO_HIT 는 이 하네스의 관측 한계이며 프로덕션 결함의
     * 증거가 아니다 — 이 메서드는 채널 판정에 관여하지 않는 부수 관측이다(채널 판정은 Q-1
     * 단독 소유).
     */
    @Test
    fun reentry_item_frame_sweep_observes_hit_routing_across_the_window() {
        val hostState = SnackbarHostState()
        composeTestRule.setContent {
            Box(modifier = Modifier.fillMaxSize()) {
                SnackbarHost(hostState = hostState)
            }
        }

        // 기준 좌표 채록 — 1 회만 정착시킨다(레이아웃이 프레임 간 불변이므로 이후 이터레이션이
        // 전부 같은 좌표를 재사용한다).
        settleShow(hostState)
        val actionCenter = composeTestRule.onNodeWithText(ACTION_LABEL)
            .fetchSemanticsNode().boundsInRoot.center
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.runOnUiThread { hostState.currentSnackbarData?.dismiss() }
        composeTestRule.waitUntil(timeoutMillis = 5_000) { hostState.currentSnackbarData == null }

        val observations = mutableListOf<Triple<Int, String, Long>>()
        for (k in 0..15) {
            // A 표출 + 정착(구 항목 역할) — settleShow 가 autoAdvance 를 잠시 켰다 되돌린다.
            settleShow(hostState)
            composeTestRule.mainClock.autoAdvance = false

            // A dismiss → B 표출(신규 항목 — 재표출 애니메이션 트리거)
            composeTestRule.runOnUiThread { hostState.currentSnackbarData?.dismiss() }
            val resultB = AtomicReference<SnackbarResult?>()
            scope.launch { resultB.set(hostState.showFailureVisuals()) }
            composeTestRule.waitUntil(timeoutMillis = 5_000) {
                hostState.currentSnackbarData?.visuals?.actionLabel == ACTION_LABEL
            }

            repeat(k) { composeTestRule.mainClock.advanceTimeByFrame() }
            composeTestRule.onRoot().performTouchInput { click(actionCenter) }
            composeTestRule.waitForIdle()

            val settled = waitUntilOrTimeout(timeoutMillis = 300) { resultB.get() != null }
            val outcome = when {
                !settled -> "NO_HIT"
                resultB.get() == SnackbarResult.Dismissed -> "DISMISSED(X)"
                else -> "ACTION_PERFORMED"
            }
            observations += Triple(k, outcome, composeTestRule.mainClock.currentTime)

            if (!settled) {
                // 무히트 — continuation 이 아직 미해결이다. 다음 이터레이션 전에 정리한다.
                composeTestRule.runOnUiThread { hostState.currentSnackbarData?.dismiss() }
            }
            composeTestRule.waitUntil(timeoutMillis = 5_000) { hostState.currentSnackbarData == null }
        }

        println("[Q-2] frame sweep(0..15): $observations")
        val noHitFrames = observations.filter { it.second == "NO_HIT" }
        if (noHitFrames.isNotEmpty()) {
            println("[Q-2] NO_HIT(미해결) 프레임: $noHitFrames")
        }
    }

    private companion object {
        const val ACTION_LABEL = "지금 저장"
        const val FAILURE_MESSAGE = "disk full"
    }
}
