package com.starpiece.docunote.presentation.compose.screens.components

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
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
 * [AnchoredContextMenuPopup] 의 `PopupProperties(focusable = true)` 가 프레임워크에 실제로
 * 반영하는 flags 조합 — `FLAG_NOT_TOUCH_MODAL` 미설정(모달 밖 터치가 하위 window 로 전달),
 * `FLAG_WATCH_OUTSIDE_TOUCH` 설정(밖 터치 시 dismiss 트리거 수신), `FLAG_NOT_FOCUSABLE`
 * 미설정(포커스 가능) — 을 [SelectedElementContextMenuPopupPlumbingProbeTest] 의 경로 B(
 * [ShadowWindowManagerImpl.getViews] → `PopupLayout` view → `layoutParams` 직독)와 동형으로
 * 관측한다.
 *
 * 이 가드가 봉인하는 것은 "Compose 가 채택한 LayoutParams" 뿐이다 — 밖 터치가 실제로 캔버스에
 * 전달되는지는 실기기 판정면의 몫이다.
 *
 * **세 단언의 판별력은 균일하지 않다.** `PopupProperties` 가 노출하는 boolean 파라미터
 * `focusable` · `dismissOnBackPress` · `dismissOnClickOutside` · `clippingEnabled` 4 개를
 * 전수 뒤집어 `flags` 변화를 관측한 결과, `focusable` 만 `FLAG_NOT_FOCUSABLE`(해당 단언)을
 * 뒤집었고 나머지 세 파라미터는 이 두 flag 어느 쪽도 뒤집지 않았다(`dismissOnBackPress` ·
 * `dismissOnClickOutside` 는 flags 무변화, `clippingEnabled` 는 `FLAG_LAYOUT_NO_LIMITS` 만
 * 토글). 따라서 `FLAG_NOT_TOUCH_MODAL` · `FLAG_WATCH_OUTSIDE_TOUCH` 두 단언은 현재 프로덕션
 * knob 전수로는 뒤집을 변이가 없는 **문서화 단언**(Compose Popup 프레임워크가 고정 산출하는
 * 값에 대한 회귀 기록)이고, `FLAG_NOT_FOCUSABLE` 단언만 `focusable` 변이로 판별력이 실증됐다.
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
    fun `텍스트 컨텍스트 메뉴 popup 은 not-touch-modal 미설정 · watch-outside-touch 설정 · not-focusable 미설정 flags 를 채택한다`() {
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
            "[문서화 단언] FLAG_NOT_TOUCH_MODAL 이 서 있다 — 모달 밖 터치가 하위 window 로" +
                " 전달되지 않는다. 프로덕션 PopupProperties 의 boolean 4개(focusable ·" +
                " dismissOnBackPress · dismissOnClickOutside · clippingEnabled) 중 이 flag 를" +
                " 뒤집는 knob 은 없다 — 값이 바뀌면 Compose Popup 프레임워크의 flags 산출 자체가" +
                " 바뀐 것이다 (flags=${flags.toString(2)})"
        ).that(flags and WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL).isEqualTo(0)

        assertWithMessage(
            "[문서화 단언] FLAG_WATCH_OUTSIDE_TOUCH 가 서 있지 않다 — 밖 터치 dismiss 트리거를" +
                " 수신하지 못한다. 프로덕션 PopupProperties 의 boolean 4개 중 이 flag 를 뒤집는" +
                " knob 은 없다 — 값이 바뀌면 Compose Popup 프레임워크의 flags 산출 자체가 바뀐" +
                " 것이다 (flags=${flags.toString(2)})"
        ).that(flags and WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH).isNotEqualTo(0)

        assertWithMessage(
            "FLAG_NOT_FOCUSABLE 이 서 있다 — popup 이 포커스를 받지 못한다" +
                " (flags=${flags.toString(2)})"
        ).that(flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE).isEqualTo(0)
    }

    private companion object {
        private const val FRAME_ADVANCE_MS = 32L
    }
}
