package com.starpiece.docunote.presentation.compose.screens.components

import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.screens.model.TextContextMenuAction
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowWindowManagerImpl

/**
 * [TextContextMenu] 가 채택하는 popup window 의 `WindowManager.LayoutParams.flags` 를 봉인하는
 * 가드.
 *
 * [AnchoredContextMenuPopup] 의 `PopupProperties(focusable = false, …)` 가 프레임워크에 실제로
 * 반영하는 flags 조합 — `FLAG_NOT_TOUCH_MODAL` 미설정, `FLAG_WATCH_OUTSIDE_TOUCH` 설정(밖 터치 시
 * dismiss 트리거 수신), `FLAG_NOT_FOCUSABLE` 설정(popup 이 window focus·IME 타깃을 갖지 않는다) —
 * 을 [SelectedElementContextMenuPopupPlumbingProbeTest] 의 경로 B(
 * [ShadowWindowManagerImpl.getViews] → `PopupLayout` view → `layoutParams` 직독)와 동형으로
 * 관측한다.
 *
 * 이 가드가 봉인하는 것은 "Compose 가 채택한 LayoutParams" 뿐이다 — 밖 터치가 실제로 캔버스에
 * 전달되는지는 실기기 판정면의 몫이다.
 *
 * **세 단언의 판별력은 균일하지 않다.** 측정 범위는 `PopupProperties` 의 **편의 생성자**가 노출하는
 * boolean/enum 파라미터 7 개 — boolean 6 개(`focusable` · `dismissOnBackPress` ·
 * `dismissOnClickOutside` · `excludeFromSystemGesture` · `clippingEnabled` ·
 * `usePlatformDefaultWidth`) + enum 1 개(`securePolicy`) — 다. raw `flags: Int` 를 직접 받는
 * 생성자는 채택 flags 를 그대로 대입하므로 이 측정의 봉인 대상이 아니라 **봉인 우회** 경로다(별도
 * 성격). 편의 생성자 표면 7 개를 하나씩 뒤집어 채택된 `flags` 를 관측한 결과는 아래와 같다. 기준값은
 * `0b1000001000000000000001000`(`FLAG_HARDWARE_ACCELERATED` + `FLAG_WATCH_OUTSIDE_TOUCH` +
 * `FLAG_NOT_FOCUSABLE`, 10진 17039368) — 골격이 `focusable = false` 를 채택한 현재 프로덕션 값이다.
 *
 * | 변이 | flags 델타 |
 * |------|-----------|
 * | `focusable = true` | `FLAG_NOT_FOCUSABLE`(bit 3) 제거 |
 * | `clippingEnabled = false` | `FLAG_LAYOUT_NO_LIMITS`(bit 9) 추가 |
 * | `securePolicy = SecureOn` | `FLAG_SECURE`(bit 13) 추가 |
 * | `dismissOnBackPress = false` | 없음 |
 * | `dismissOnClickOutside = true` | 없음 |
 * | `excludeFromSystemGesture = false` | 없음 |
 * | `usePlatformDefaultWidth = true` | 없음 |
 *
 * 즉 `FLAG_NOT_FOCUSABLE` 단언만 `focusable` 변이로 판별력이 실증됐고, `FLAG_NOT_TOUCH_MODAL`
 * (어느 변이에서도 미설정) · `FLAG_WATCH_OUTSIDE_TOUCH`(어느 변이에서도 설정) 두 단언은 **측정한 7
 * 파라미터 범위**에서 뒤집을 변이가 없는 **문서화 단언**(Compose Popup 프레임워크가 고정 산출하는
 * 값에 대한 회귀 기록)이다. `FLAG_NOT_TOUCH_MODAL` 은 수정 후에도 flag 값 자체는 0 이며,
 * `FLAG_NOT_FOCUSABLE` 이 플랫폼 계약상 비-touch-modal 동작을 함의해 **동작만** 바뀐다 — flag 값
 * 만으로는 모달성을 판정할 수 없고 항구 판정면은 실기기다.
 *
 * @see AnchoredContextMenuPopup PopupProperties 설정 지점
 * @see SelectedElementContextMenuPopupPlumbingProbeTest 경로 B 관측 규약의 출처
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class TextContextMenuPopupFlagsGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `텍스트 컨텍스트 메뉴 popup 은 not-touch-modal 미설정 · watch-outside-touch 설정 · not-focusable 설정 flags 를 채택한다`() {
        val anchor = Offset(40f, 60f)

        composeTestRule.setContent {
            DocunoteTheme {
                TextContextMenu(
                    anchorScreenPx = anchor,
                    actions = listOf(TextContextMenuAction.Copy, TextContextMenuAction.Paste),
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
            "[문서화 단언] FLAG_NOT_TOUCH_MODAL 이 서 있다 — 수정 후에도 이 flag 자체는 0 이며," +
                " FLAG_NOT_FOCUSABLE 이 비-touch-modal 동작을 함의해 동작만 바뀐다. flag 값만으로는" +
                " 모달성을 판정할 수 없고 항구 판정면은 실기기다. 측정한 편의 생성자 표면 7 파라미터" +
                " (boolean 6 개 + securePolicy) 중 이 flag 를 뒤집는 knob 은 없다 — 값이 바뀌면" +
                " Compose Popup 프레임워크의 flags 산출 자체가 바뀐 것이다" +
                " (flags=${flags.toString(2)})"
        ).that(flags and WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL).isEqualTo(0)

        assertWithMessage(
            "[문서화 단언] FLAG_WATCH_OUTSIDE_TOUCH 가 서 있지 않다 — 밖 터치 dismiss 트리거를" +
                " 수신하지 못한다. 측정한 편의 생성자 표면 7 파라미터(boolean 6 개 + securePolicy)" +
                " 중 이 flag 를 뒤집는 knob 은 없다 — 값이 바뀌면 Compose Popup 프레임워크의" +
                " flags 산출 자체가 바뀐 것이다 (flags=${flags.toString(2)})"
        ).that(flags and WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH).isNotEqualTo(0)

        assertWithMessage(
            "FLAG_NOT_FOCUSABLE 이 서 있지 않다 — popup 이 window focus·IME 타깃을 탈취해" +
                " editor Spec §18.7 를 위반한다 (flags=${flags.toString(2)})"
        ).that(flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE).isNotEqualTo(0)
    }

    /**
     * popup 창 자체는 non-focusable([FLAG_NOT_FOCUSABLE])이지만, 창 **안**의 Compose 노드는
     * 전역 터치 모드 이탈(하드웨어 키 입력 뒤 `restoreDefaultFocus()`)이 다음 focus 대상을 찾을 때
     * 그 카드로 자동 진입할 수 있다 — 이 leg 는 그 자동 진입을 [View.requestFocus] 호출로
     * 재현해서 메뉴 항목이 focus 를 얻지 않는지를 본다 — 창이 focus 를 갖지 않는다는 규칙을 창
     * 안 항목의 키 focus 까지 넓힌 판정면이다(항목이 focus 강조를 받아도 실제 키 입력은 문서
     * window 로 가는 불일치를 막는다).
     */
    @Test
    fun `텍스트 컨텍스트 메뉴 항목은 popup 창의 전역 터치 모드 이탈로도 focus 를 얻지 않는다`() {
        val anchor = Offset(40f, 60f)

        composeTestRule.setContent {
            DocunoteTheme {
                TextContextMenu(
                    anchorScreenPx = anchor,
                    actions = listOf(TextContextMenuAction.Copy, TextContextMenuAction.Paste),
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
