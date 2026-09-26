package com.starpiece.docunote.presentation.compose.toolbar

import android.view.Window
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.handwriting.model.PenColors
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 색상 팔레트가 여는 [PaletteModalWindow] 의 창 속성(focus 를 갖는 전체 화면 [Dialog])과
 * `Back` 복원을 [ColorPaletteSelector] 실호스팅으로 봉인하는 가드. [ColorPaletteSurfaceSourceGateTest]
 * 의 소스 pin 과 짝을 이룬다 — 이 클래스는 Compose 가 실제로 채택한 `Window` 속성과
 * `OnBackPressedDispatcher` 등록 상태를 실측한다.
 *
 * `createComposeRule` 은 활동 dispatcher 접근이 불가해 `createAndroidComposeRule<ComponentActivity>`
 * 를 쓴다([TextContextMenuPopupFlagsGuardTest] 동형).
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

    /**
     * 열린 [PaletteModalWindow] 의 창 — 카드 노드(`paletteModal-card`, 그리드·편집 카드 공통
     * 태그)의 루트 view 의 부모가 언제나 [DialogWindowProvider] 다.
     */
    private fun dialogWindow(): Window {
        val root = composeTestRule.onNodeWithTag("paletteModal-card").fetchSemanticsNode().root as ViewRootForTest
        return (root.view.parent as DialogWindowProvider).window
    }

    /**
     * 트리거 클릭이 여는 창의 `Window` 속성이 `FLAG_NOT_FOCUSABLE` 없이(`focusable` 그대로 —
     * 카드 안 입력이 창으로 간다) `SOFT_INPUT_ADJUST_NOTHING` 을 채택한다.
     */
    @Test
    fun `색상 팔레트 모달 창은 focusable하고 화면 키보드에 창을 줄이지 않는다`() {
        setSelector()

        composeTestRule.onNodeWithTag("paletteTrigger-penColor").performClick()
        composeTestRule.waitForIdle()

        val attrs = dialogWindow().attributes

        assertWithMessage(
            "FLAG_NOT_FOCUSABLE 이 서 있다 — focus·IME 타깃이 창으로 넘어가지 못한다" +
                " (flags=${attrs.flags.toString(2)})"
        ).that(attrs.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE).isEqualTo(0)

        assertWithMessage(
            "softInputMode 의 조정 비트가 SOFT_INPUT_ADJUST_NOTHING 이 아니다" +
                " (실측=${attrs.softInputMode})"
        ).that(attrs.softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST)
            .isEqualTo(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
    }

    /**
     * 창이 열려 있어도 활동 `onBackPressedDispatcher` 는 활성 콜백을 갖지 않는다(창 자신이
     * `Back` 을 받는다 — activity dispatcher 비경유). 창의 `decorView` 에 직접 `KEYCODE_BACK`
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

        // 사전조건 — 카드 안 자식이 focus 면 Compose 루트가 Back KeyDown 을 focus 이동으로
        // 소비해 창의 Back 추적이 시작되지 못한다. 루트 자신이 focus 여야 한다.
        composeTestRule.onNodeWithTag("paletteModal-root").assertIsFocused()

        val window = dialogWindow()
        composeTestRule.runOnUiThread {
            window.decorView.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_BACK))
            window.decorView.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_BACK))
        }
        composeTestRule.waitForIdle()

        composeTestRule.onAllNodes(paletteGridNodesMatcher()).assertCountEquals(0)
        assertWithMessage("Back 뒤에도 onBackPressedDispatcher 에 활성 콜백이 있다")
            .that(composeTestRule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
            .isFalse()
    }

    /**
     * 그리드에서 "사용자 지정…" 으로 넘어가도 창 인스턴스가 그대로다(한 창 안에서 카드만
     * 교체되고 창 자신은 추가·제거되지 않는다). 교체 뒤에는 편집 카드가 뜨고 그리드 노드는
     * 사라진다.
     */
    @Test
    fun `그리드에서 사용자 지정으로 넘어가도 같은 창 인스턴스가 유지된다`() {
        setSelector()

        composeTestRule.onNodeWithTag("paletteTrigger-penColor").performClick()
        composeTestRule.waitForIdle()
        val windowBeforeSwitch = dialogWindow()

        composeTestRule.onNodeWithTag("palettePicker-custom").performClick()
        composeTestRule.waitForIdle()

        val windowAfterSwitch = dialogWindow()
        assertWithMessage("카드 교체 뒤 창 인스턴스가 바뀌었다 — 창이 다시 만들어졌다")
            .that(windowAfterSwitch).isSameInstanceAs(windowBeforeSwitch)

        composeTestRule.onNodeWithTag("palettePicker-editor").assertExists()
        composeTestRule.onAllNodes(paletteGridNodesMatcher()).assertCountEquals(0)
    }
}
