package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.autosave.AutoSaveController
import com.starpiece.docunote.application.autosave.SavingState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

/**
 * 상주 표출 회귀 창 가드 — 지속 실패 국면에서 정착 action 좌표를 반복 탭해도 Snackbar 가
 * 소거·재생성되지 않아야 한다는 계약(AC-R3)을 실 [SnackbarHost] + 실 [SaveFailureSnackbarEffect]
 * + 실 [AutoSaveController] 위에서 잰다 — 재표출은 테스트 코드가 아니라 프로덕션 seam 이
 * 일으킨다([SnackbarHostState.showSnackbar] 를 테스트가 직접 재호출하지 않는다).
 *
 * # pre-fix 형태 (guard-first)
 *
 * 이 파일은 상주 표출 계약 도입 **이전** 형태를 담는다 — composition 대상은 커스텀 content 가
 * 아니라 material3 기본 content(`SnackbarHost(hostState)`)이고, [SaveFailureSnackbarEffect] 는
 * 현행 시그니처(`onManualSave: () -> Job`)를 그대로 받는다. 단언은 이미 최종 계약(상주 —
 * 프레임 스윕 전 구간에서 non-null)을 기술한다 — 상주 표출 도입 뒤에는 composition 대상 1 줄과
 * seam 호출 인자 1 곳만 바뀌고 절차·단언은 문자 단위로 무변경이다.
 *
 * pre-fix 실측 RED(회귀 프레임 k·`mainClock.currentTime`)는 Stage Worklog 에 기록한다 — 이
 * 클래스 자신은 그 실측값을 리터럴로 담지 않는다(실행할 때마다 재현되는 사실이 곧 증거이지,
 * 하드코딩된 상수가 증거가 아니다).
 *
 * # Q-1 채널 전제
 *
 * 이 가드가 pre-fix 에서 실제로 RED 가 되려면 [SnackbarScaleHitRoutingProbeTest] 가 확정한
 * 채널(unit Robolectric 히트테스트가 `graphicsLayer` scale 역행렬을 반영함) 이 성립해야 한다 —
 * 그 프로브가 반증되면 이 클래스는 androidTest 채널로 옮겨 앵커한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h1280dp-land")
class SaveFailureSnackbarResidentDisplayGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After
    fun tearDownScope() {
        applicationScope.cancel()
    }

    /**
     * 프레임 스윕 본체 — 정착 action 좌표를 매 프레임 반복 탭해도 Snackbar 가 매 프레임
     * non-null(소거되지 않음)이어야 한다. 스윕 안에서 클릭 도달 계수([Harness.manualSaveCount])를
     * 별도로 관측해 "탭이 게이팅 구간에 떨어져 전부 무음 소진되는" vacuous GREEN 을 차단한다.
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

        var clickReachCount = 0
        for (k in 1..20) {
            h.composeTestRule.mainClock.advanceTimeByFrame()
            h.composeTestRule.waitForIdle()
            h.composeTestRule.onRoot().performTouchInput { click(actionCenter) }
            h.composeTestRule.waitForIdle()
            if (h.manualSaveCount.get() > clickReachCount) clickReachCount = h.manualSaveCount.get()

            assertWithMessage(
                "프레임 스윕 k=$k(mainClock=${h.composeTestRule.mainClock.currentTime}ms) 에서 " +
                    "Snackbar 가 소거됐다 — 정착 action 좌표를 겨냥한 탭이 X 로 라우팅됐다는 " +
                    "뜻이다(재표출 애니메이션 창 오탭, 기전 A)."
            ).that(h.snackbarHostState.currentSnackbarData).isNotNull()
        }

        // 종료 단언 — post-fix 전용(pre-fix 는 위 루프 안에서 이미 RED 로 끝난다).
        assertThat(h.snackbarHostState.currentSnackbarData).isSameInstanceAs(before)
        assertThat(clickReachCount).isGreaterThan(0)
        assertThat(h.observedMessages.count { it != null }).isEqualTo(1)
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
            onManualSave = {
                h.manualSaveCount.incrementAndGet()
                h.applicationScope.launch { runCatching { h.controller.flushNow() } }
            },
        )
        Box(modifier = Modifier.fillMaxSize()) {
            SnackbarHost(hostState = h.snackbarHostState) // pre-fix — material3 기본 content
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
