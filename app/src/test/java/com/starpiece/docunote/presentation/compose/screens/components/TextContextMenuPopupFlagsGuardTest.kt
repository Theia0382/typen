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
 * **세 단언의 판별력은 균일하지 않다.** `PopupProperties` 생성자가 노출하는 파라미터 전 7 개 —
 * boolean 6 개(`focusable` · `dismissOnBackPress` · `dismissOnClickOutside` ·
 * `excludeFromSystemGesture` · `clippingEnabled` · `usePlatformDefaultWidth`) + enum 1 개
 * (`securePolicy`) — 를 하나씩 뒤집어 채택된 `flags` 를 관측한 결과는 아래와 같다. 기준값은
 * `0b1000001000000000000000000`(`FLAG_HARDWARE_ACCELERATED` + `FLAG_WATCH_OUTSIDE_TOUCH`).
 *
 * | 변이 | flags 델타 |
 * |------|-----------|
 * | `focusable = false` | `FLAG_NOT_FOCUSABLE`(bit 3) 추가 |
 * | `clippingEnabled = false` | `FLAG_LAYOUT_NO_LIMITS`(bit 9) 추가 |
 * | `securePolicy = SecureOn` | `FLAG_SECURE`(bit 13) 추가 |
 * | `dismissOnBackPress = false` | 없음 |
 * | `dismissOnClickOutside = false` | 없음 |
 * | `excludeFromSystemGesture = false` | 없음 |
 * | `usePlatformDefaultWidth = true` | 없음 |
 *
 * 즉 `FLAG_NOT_FOCUSABLE` 단언만 `focusable` 변이로 판별력이 실증됐고, `FLAG_NOT_TOUCH_MODAL`
 * (어느 변이에서도 미설정) · `FLAG_WATCH_OUTSIDE_TOUCH`(어느 변이에서도 설정) 두 단언은 프로덕션이
 * 조정할 수 있는 파라미터 전수로도 뒤집을 변이가 없는 **문서화 단언**(Compose Popup 프레임워크가
 * 고정 산출하는 값에 대한 회귀 기록)이다.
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
                " 전달되지 않는다. 프로덕션이 조정 가능한 PopupProperties 파라미터 전수" +
                " (boolean 6 개 + securePolicy) 중 이 flag 를 뒤집는 knob 은 없다 — 값이 바뀌면" +
                " Compose Popup 프레임워크의 flags 산출 자체가 바뀐 것이다" +
                " (flags=${flags.toString(2)})"
        ).that(flags and WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL).isEqualTo(0)

        assertWithMessage(
            "[문서화 단언] FLAG_WATCH_OUTSIDE_TOUCH 가 서 있지 않다 — 밖 터치 dismiss 트리거를" +
                " 수신하지 못한다. 프로덕션이 조정 가능한 PopupProperties 파라미터 전수" +
                " (boolean 6 개 + securePolicy) 중 이 flag 를 뒤집는 knob 은 없다 — 값이 바뀌면" +
                " Compose Popup 프레임워크의 flags 산출 자체가 바뀐 것이다" +
                " (flags=${flags.toString(2)})"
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
