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
 * 색상 팔레트 팝업([ColorPalettePopup])의 창 속성(editor Spec §18.9 — non-focusable 원천
 * 제거)과 Back 복원을 봉인하는 가드. [ColorPaletteSurfaceSourceGateTest] 의 소스 pin 과 짝을
 * 이룬다 — 이 클래스는 Compose 가 실제로 채택한 window flags 와 `OnBackPressedDispatcher`
 * 등록 상태를 실측한다.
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

    /**
     * T29 — 팝업이 채택하는 `WindowManager.LayoutParams.flags` 가 `FLAG_NOT_FOCUSABLE` 과
     * `FLAG_WATCH_OUTSIDE_TOUCH` 를 함께 갖는다(`focusable = false`). `focusable = true`
     * 였던 pre-fix 에서는 `FLAG_NOT_FOCUSABLE` 비트가 서지 않아 이 단언이 RED 다.
     */
    @Test
    fun `색상 팔레트 popup은 not-focusable과 watch-outside-touch flags를 채택한다`() {
        setSelector()

        composeTestRule.onNodeWithTag("paletteTrigger-penColor").performClick()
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
            "FLAG_NOT_FOCUSABLE 이 서 있지 않다 — 팝업이 window focus·IME 타깃을 가져가" +
                " 편집 화면의 IME 세션을 끊는다 (flags=${flags.toString(2)})"
        ).that(flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE).isNotEqualTo(0)

        assertWithMessage(
            "FLAG_WATCH_OUTSIDE_TOUCH 가 서 있지 않다 — 밖 터치 dismiss 트리거를 수신하지 못한다" +
                " (flags=${flags.toString(2)})"
        ).that(flags and WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH).isNotEqualTo(0)
    }

    /**
     * T31 — 팝업이 열려 있으면 `onBackPressedDispatcher` 에 활성 콜백이 있고(`BackHandler`),
     * Back 을 누르면 그리드가 닫히면서 콜백도 비활성화된다. `BackHandler` 부재 pre-fix
     * 에서는 `hasEnabledCallbacks()` 가 항상 false 라 RED 다.
     */
    @Test
    fun `팝업이 열려 있으면 Back이 그리드를 닫고 콜백을 비활성화한다`() {
        setSelector()

        composeTestRule.onNodeWithTag("paletteTrigger-penColor").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onAllNodes(paletteGridNodesMatcher()).assertCountEquals(PenColors.ALL.size)
        assertWithMessage("팝업이 열려 있는데 onBackPressedDispatcher 에 활성 콜백이 없다")
            .that(composeTestRule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
            .isTrue()

        composeTestRule.runOnUiThread {
            composeTestRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeTestRule.waitForIdle()

        composeTestRule.onAllNodes(paletteGridNodesMatcher()).assertCountEquals(0)
        assertWithMessage("Back 뒤에도 onBackPressedDispatcher 에 활성 콜백이 남아 있다")
            .that(composeTestRule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
            .isFalse()
    }

    private companion object {
        private const val FRAME_ADVANCE_MS = 32L
        private const val POPUP_LAYOUT_VIEW_SIMPLE_NAME = "PopupLayout"
    }
}
