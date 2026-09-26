package com.starpiece.docunote.presentation.compose.screens.components

import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.screens.model.SelectedElementMenuAction
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowWindowManagerImpl

/**
 * [SelectedElementContextMenu] 가 채택하는 popup window 의 `WindowManager.LayoutParams.flags` 중
 * `FLAG_NOT_FOCUSABLE` 을 봉인하는 가드.
 *
 * [AnchoredContextMenuPopup] 골격은 non-focusable 을 텍스트·element 양쪽에 전역 적용한다(D13=A,
 * editor Spec §18.7) — 이 가드는 element 호출 경로에서도 그 전역성이 실제로 성립하는지를
 * [TextContextMenuPopupFlagsGuardTest] 와 같은 관측 경로([ShadowWindowManagerImpl.getViews] →
 * `PopupLayout` view → `layoutParams` 직독, [SelectedElementContextMenuPopupPlumbingProbeTest]
 * 경로 B 와 동형)로 관측한다. 골격이 element 호출부에서만 `focusable = true` 로 되돌아가는 회귀는
 * 텍스트 쪽 가드([TextContextMenuPopupFlagsGuardTest])가 잡지 못한다 — 두 호출부가 같은 골격
 * 함수를 공유하므로 이론상 한쪽만 퇴행할 여지는 없지만, 골격 시그니처가 호출부별 `focusable`
 * 파라미터를 재도입하는 회귀(D13=A 가 금지하는 knob 부활)는 이 가드가 있어야 element 축에서도
 * 즉시 드러난다.
 *
 * `FLAG_NOT_TOUCH_MODAL` · `FLAG_WATCH_OUTSIDE_TOUCH` 문서화 단언은 텍스트 가드가 이미 전역
 * 골격 값으로 봉인했으므로 중복하지 않는다 — 이 가드는 `FLAG_NOT_FOCUSABLE` 단언 1개다.
 *
 * @see AnchoredContextMenuPopup PopupProperties 설정 지점
 * @see TextContextMenuPopupFlagsGuardTest 텍스트 호출 경로의 동형 가드 (문서화 단언 포함)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class SelectedElementContextMenuPopupFlagsGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `선택 element 컨텍스트 메뉴 popup 은 not-focusable 설정 flags 를 채택한다`() {
        val anchor = Offset(40f, 60f)

        composeTestRule.setContent {
            DocunoteTheme {
                SelectedElementContextMenu(
                    anchorScreenPx = anchor,
                    actions = listOf(SelectedElementMenuAction.Delete),
                    onAction = {},
                    onDismiss = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(FRAME_ADVANCE_MS)
        composeTestRule.waitForIdle()

        val windowManager = composeTestRule.activity.windowManager
        val shadowWm = Shadows.shadowOf(windowManager)
        assertWithMessage(
            "전제 실패 — $windowManager 의 shadow 가 ShadowWindowManagerImpl 이 아니다" +
                " (${shadowWm.javaClass})"
        ).that(shadowWm).isInstanceOf(ShadowWindowManagerImpl::class.java)

        val views = (shadowWm as ShadowWindowManagerImpl).views
        val popupView = views.firstOrNull { it.javaClass.simpleName == POPUP_LAYOUT_VIEW_SIMPLE_NAME }
        assertWithMessage(
            "${POPUP_LAYOUT_VIEW_SIMPLE_NAME} view 를 windowManager.views 에서 찾지 못했다" +
                " (등록된 view = ${views.map { it.javaClass.simpleName }})"
        ).that(popupView).isNotNull()

        val layoutParams = popupView!!.layoutParams
        assertWithMessage(
            "${POPUP_LAYOUT_VIEW_SIMPLE_NAME}.layoutParams 가 WindowManager.LayoutParams 로" +
                " 캐스팅되지 않는다 (실 타입 = ${layoutParams.javaClass})"
        ).that(layoutParams).isInstanceOf(WindowManager.LayoutParams::class.java)

        val flags = (layoutParams as WindowManager.LayoutParams).flags

        assertWithMessage(
            "FLAG_NOT_FOCUSABLE 이 서 있지 않다 — element 컨텍스트 메뉴 popup 이 window focus·IME" +
                " 타깃을 탈취할 수 있다(D13=A 골격 전역 적용, editor Spec §18.7 위반)" +
                " (flags=${flags.toString(2)})"
        ).that(flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE).isNotEqualTo(0)
    }

    /**
     * [TextContextMenuPopupFlagsGuardTest] 의 동형 leg — 골격(`AnchoredContextMenuPopup`)이
     * 항목을 focus 탐색에서 빼는 조치가 텍스트 호출부에만 고쳐지는 회귀(한 메뉴에만 적용)를
     * element 호출부에서도 잡는다.
     */
    @Test
    fun `선택 element 컨텍스트 메뉴 항목은 popup 창의 전역 터치 모드 이탈로도 focus 를 얻지 않는다`() {
        val anchor = Offset(40f, 60f)

        composeTestRule.setContent {
            DocunoteTheme {
                SelectedElementContextMenu(
                    anchorScreenPx = anchor,
                    actions = listOf(SelectedElementMenuAction.Delete),
                    onAction = {},
                    onDismiss = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(FRAME_ADVANCE_MS)
        composeTestRule.waitForIdle()

        val windowManager = composeTestRule.activity.windowManager
        val shadowWm = Shadows.shadowOf(windowManager)
        assertWithMessage(
            "전제 실패 — $windowManager 의 shadow 가 ShadowWindowManagerImpl 이 아니다" +
                " (${shadowWm.javaClass})"
        ).that(shadowWm).isInstanceOf(ShadowWindowManagerImpl::class.java)

        val views = (shadowWm as ShadowWindowManagerImpl).views
        val popupView = views.firstOrNull { it.javaClass.simpleName == POPUP_LAYOUT_VIEW_SIMPLE_NAME }
        assertWithMessage(
            "${POPUP_LAYOUT_VIEW_SIMPLE_NAME} view 를 windowManager.views 에서 찾지 못했다" +
                " (등록된 view = ${views.map { it.javaClass.simpleName }})"
        ).that(popupView).isNotNull()

        composeTestRule.runOnUiThread {
            popupView!!.requestFocus(View.FOCUS_DOWN)
        }
        composeTestRule.waitForIdle()

        val focusedNodes = composeTestRule.onAllNodes(isFocused()).fetchSemanticsNodes()
        assertWithMessage(
            "popup 창(Robolectric 기본 비터치 모드)의 전역 focus 진입 시도" +
                "(requestFocus(FOCUS_DOWN))가 메뉴 항목을 focus 하면 안 된다 — 카드가 focus 탐색" +
                " 대상 자체에서 빠져야 한다(실측 focus 노드 ${focusedNodes.size}개)"
        ).that(focusedNodes).isEmpty()
    }

    private companion object {
        private const val FRAME_ADVANCE_MS = 32L
    }
}
