package com.starpiece.typen.presentation.compose.toolbar

import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.TextAlignment
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.core.ui.theme.TypenTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.Pt

/**
 * 줄 간격 프리셋 메뉴가 열린 동안의 뒤로 가기 — 메뉴만 닫고 화면의 뒤로 가기(편집 화면 이탈)로 새지 않는다.
 *
 * 프리셋 메뉴 팝업은 focus 를 갖지 않아(문서 IME 중립) 팝업 창이 뒤로 가기 key 를 받지 않는다. 뒤로 가기는
 * 활동의 `onBackPressedDispatcher` 로 가므로, 메뉴가 열린 동안 그 디스패처에서 메뉴를 닫는 처리가 있어야 한다.
 * 호스트는 화면의 뒤로 가기를 흉내 내는 콜백을 먼저 등록하고 호출 수를 센다. 메뉴가 닫힌 상태의 뒤로 가기는
 * 호스트 콜백으로 가야 한다(대조).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h1280dp-land")
class LineSpacingPresetMenuBackTest : BaseTest() {

    // 뒤로 가기가 activity.onBackPressedDispatcher 에 닿아야 하므로 실 ComponentActivity 를 호스트한다
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var hostBackPresses = 0

    private fun hostHomeTab() {
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.addCallback(
                object : OnBackPressedCallback(true) {
                    override fun handleOnBackPressed() {
                        hostBackPresses++
                    }
                }
            )
        }
        composeRule.setContent {
            TypenTheme {
                HomeTab(
                    isBold = false,
                    isItalic = false,
                    isUnderline = false,
                    isStrikethrough = false,
                    currentFontSize = Pt(12f),
                    currentColor = 0xFF000000.toInt(),
                    customStartColor = 0xFF000000.toInt(),
                    onFormatToggled = { _, _ -> },
                    onFontSizeChanged = {},
                    currentAlignment = TextAlignment.LEFT,
                    currentLineSpacing = 1.0f,
                    onAlignmentChanged = {},
                    onLineSpacingChanged = {},
                    onColorSelected = {},
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun pressBack() {
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    private val presetItem = hasText("2.5") and SemanticsMatcher("not editable") {
        !it.config.contains(SemanticsProperties.EditableText)
    }

    @Test
    fun `back while the preset menu is open closes only the menu`() {
        hostHomeTab()
        composeRule.onNodeWithTag(LineSpacingFieldTags.MENU_BUTTON).performClick()
        composeRule.waitForIdle()
        composeRule.onNode(presetItem).assertExists()

        pressBack()

        composeRule.onNode(presetItem).assertDoesNotExist()
        assertWithMessage("메뉴가 열린 동안의 뒤로 가기가 화면의 뒤로 가기로 샜다").that(hostBackPresses).isEqualTo(0)
    }

    @Test
    fun `back with the preset menu closed goes to the screen`() {
        hostHomeTab()

        pressBack()

        assertWithMessage("메뉴가 닫힌 상태의 뒤로 가기가 화면에 닿지 않았다").that(hostBackPresses).isEqualTo(1)
    }
}
