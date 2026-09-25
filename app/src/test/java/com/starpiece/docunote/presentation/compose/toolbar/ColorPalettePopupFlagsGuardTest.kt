package com.starpiece.docunote.presentation.compose.toolbar

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.handwriting.model.PenColors
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowWindowManagerImpl

/**
 * 색상 팔레트가 여는 [PaletteModalWindow] 의 창 속성(focus 를 갖는 전체 창)과 `Back` 복원을
 * [ColorPaletteSelector] 실호스팅으로 봉인하는 가드. [ColorPaletteSurfaceSourceGateTest] 의 소스
 * pin 과 짝을 이룬다 — 이 클래스는 Compose 가 실제로 채택한 window flags 와
 * `OnBackPressedDispatcher` 등록 상태를 실측한다.
 *
 * `createComposeRule` 은 windowManager shadow·dispatcher 접근이 불가해
 * `createAndroidComposeRule<ComponentActivity>` 를 쓴다([TextContextMenuPopupFlagsGuardTest]
 * 동형).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class ColorPalettePopupFlagsGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private fun setSelector() {
        composeTestRule.setContent {
            DocunoteTheme {
                ColorPaletteSelector(
                    palette = PenColors.ALL,
                    currentColor = PenColors.BLACK,
                    onColorSelected = {},
                    surfaceTag = "penColor",
                    modifier = Modifier.width(208.dp)
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    /** `paletteColor-` 접두 노드 전건 매처(그리드 스와치) — [ColorPaletteSelectorTest] 동형. */
    private fun paletteGridNodesMatcher(): SemanticsMatcher =
        SemanticsMatcher("testTag starts with paletteColor-") {
            it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("paletteColor-") == true
        }

    private fun popupLayoutViews() =
        (Shadows.shadowOf(composeTestRule.activity.windowManager) as ShadowWindowManagerImpl)
            .views
            .filter { it.javaClass.simpleName == POPUP_LAYOUT_VIEW_SIMPLE_NAME }

    /**
     * G71 — 트리거 클릭이 여는 창이 채택하는 `WindowManager.LayoutParams.flags` 가
     * `FLAG_NOT_FOCUSABLE` 없이 `FLAG_WATCH_OUTSIDE_TOUCH` 를 갖는다(`focusable = true`) —
     * 카드 밖 탭 dismiss 트리거는 받되, focus·IME 타깃은 창이 그대로 갖는다.
     */
    @Test
    fun `색상 팔레트 모달 창은 focusable하고 watch-outside-touch flags를 채택한다`() {
        setSelector()

        composeTestRule.onNodeWithTag("paletteTrigger-penColor").performClick()
        composeTestRule.waitForIdle()

        val views = popupLayoutViews()
        assertWithMessage(
            "${POPUP_LAYOUT_VIEW_SIMPLE_NAME} view 를 windowManager 의 등록된 view 에서 찾지 못했다" +
                " (등록된 view = ${(Shadows.shadowOf(composeTestRule.activity.windowManager) as ShadowWindowManagerImpl).views.map { it.javaClass.simpleName }})"
        ).that(views).hasSize(1)

        val layoutParams = views.single().layoutParams
        assertWithMessage(
            "${POPUP_LAYOUT_VIEW_SIMPLE_NAME}.layoutParams 가 WindowManager.LayoutParams 로" +
                " 캐스팅되지 않는다 (실 타입 = ${layoutParams.javaClass})"
        ).that(layoutParams).isInstanceOf(WindowManager.LayoutParams::class.java)

        val flags = (layoutParams as WindowManager.LayoutParams).flags

        assertWithMessage(
            "FLAG_NOT_FOCUSABLE 이 서 있다 — focusable = true 여야 편집 세션이 창으로 넘어간다" +
                " (flags=${flags.toString(2)})"
        ).that(flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE).isEqualTo(0)

        assertWithMessage(
            "FLAG_WATCH_OUTSIDE_TOUCH 가 서 있지 않다 — 밖 터치 dismiss 트리거를 수신하지 못한다" +
                " (flags=${flags.toString(2)})"
        ).that(flags and WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH).isNotEqualTo(0)
    }

    /**
     * G72 — 창이 열려 있어도 활동 `onBackPressedDispatcher` 는 활성 콜백을 갖지 않는다(창 자신이
     * `Back` 을 받는다 — activity dispatcher 비경유). `PopupLayout` view 에 직접 `KEYCODE_BACK`
     * 을 배달하면 창이 닫혀 그리드 노드가 사라진다.
     */
    @Test
    fun `팝업이 열려 있어도 활동 디스패처는 활성 콜백이 없고 창 Back이 그리드를 닫는다`() {
        setSelector()

        composeTestRule.onNodeWithTag("paletteTrigger-penColor").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onAllNodes(paletteGridNodesMatcher()).assertCountEquals(PenColors.ALL.size)
        assertWithMessage("팝업이 열려 있는데 onBackPressedDispatcher 에 활성 콜백이 있다")
            .that(composeTestRule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
            .isFalse()

        val view = popupLayoutViews().single()
        composeTestRule.runOnUiThread {
            view.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_BACK))
            view.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_BACK))
        }
        composeTestRule.waitForIdle()

        composeTestRule.onAllNodes(paletteGridNodesMatcher()).assertCountEquals(0)
        assertWithMessage("Back 뒤에도 onBackPressedDispatcher 에 활성 콜백이 있다")
            .that(composeTestRule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
            .isFalse()
    }

    /**
     * G73 — 그리드에서 "사용자 지정…" 으로 넘어가도 `PopupLayout` view 인스턴스가 그대로다(한
     * 창 안에서 카드만 교체되고 창 자신은 추가·제거되지 않는다). 교체 뒤에는 편집 카드가 뜨고
     * 그리드 노드는 사라진다.
     */
    @Test
    fun `그리드에서 사용자 지정으로 넘어가도 같은 창 인스턴스가 유지된다`() {
        setSelector()

        composeTestRule.onNodeWithTag("paletteTrigger-penColor").performClick()
        composeTestRule.waitForIdle()
        val viewBeforeSwitch = popupLayoutViews().single()

        composeTestRule.onNodeWithTag("palettePicker-custom").performClick()
        composeTestRule.waitForIdle()

        val viewsAfterSwitch = popupLayoutViews()
        assertWithMessage("카드 교체 뒤 PopupLayout view 가 1개가 아니다").that(viewsAfterSwitch).hasSize(1)
        assertWithMessage("카드 교체 뒤 PopupLayout view 인스턴스가 바뀌었다 — 창이 다시 만들어졌다")
            .that(viewsAfterSwitch.single()).isSameInstanceAs(viewBeforeSwitch)

        composeTestRule.onNodeWithTag("palettePicker-editor").assertExists()
        composeTestRule.onAllNodes(paletteGridNodesMatcher()).assertCountEquals(0)
    }

    private companion object {
        private const val POPUP_LAYOUT_VIEW_SIMPLE_NAME = "PopupLayout"
    }
}
