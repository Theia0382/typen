package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 색상 팔레트 공유 컴포넌트의 혼합(현재 색 없음) 상태 — `currentColor == null` (ADR-0187).
 *
 * # 검증 영역
 *
 * - 혼합: 인라인 · 팝업 · 최근 행 어느 스와치도 선택 표시 없음, 트리거 상태 설명 "여러 색",
 *   사용자 지정 편집 시작 HEX = `customStartColor`
 * - 대조(단일 색): 같은 조회가 선택 스와치를 1개 찾고 트리거에 상태 설명이 없으며, 시작값을 주지
 *   않으면 편집이 현재 색에서 시작한다 — 펜 · 도형 · 이미지 표면의 현행 거동
 *
 * 기대값은 사람이 적은 리터럴이다(색 hex 태그 · HEX 문자열).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h800dp-land")
class ColorPaletteMixedColorTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private val palette = TextColors.palette.flatten().map { it.toArgb() }

    /** 팔레트 밖 색 — 최근 행에 보이도록 고른 RGB (불투명 합성 ARGB 는 0xFF123456). */
    private val recentRgb = 0x123456

    private fun host(currentColor: Int?, customStartColor: Int? = null) {
        composeRule.setContent {
            DocunoteTheme {
                if (customStartColor != null) {
                    ColorPaletteSelector(
                        palette = palette,
                        currentColor = currentColor,
                        onColorSelected = {},
                        surfaceTag = "textColor",
                        presetIndices = listOf(0, 4, 8),
                        customStartColor = customStartColor,
                        recentColors = listOf(recentRgb),
                        modifier = Modifier.width(208.dp)
                    )
                } else {
                    ColorPaletteSelector(
                        palette = palette,
                        currentColor = currentColor,
                        onColorSelected = {},
                        surfaceTag = "textColor",
                        presetIndices = listOf(0, 4, 8),
                        recentColors = listOf(recentRgb),
                        modifier = Modifier.width(208.dp)
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun tagPrefix(prefix: String) = SemanticsMatcher("testTag starts with $prefix") {
        it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(prefix) == true
    }

    private fun countNodes(matcher: SemanticsMatcher): Int =
        composeRule.onAllNodes(matcher).fetchSemanticsNodes().size

    private fun triggerStateDescription(): String? =
        composeRule.onNodeWithTag("paletteTrigger-textColor").fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.StateDescription)

    private fun openPopup() {
        composeRule.onNodeWithTag("paletteTrigger-textColor").performClick()
        composeRule.waitForIdle()
    }

    private fun openCustomEditorHex(): String? {
        openPopup()
        composeRule.onNodeWithTag("palettePicker-custom").performClick()
        composeRule.waitForIdle()
        return composeRule.onNodeWithTag("palettePicker-hex").fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.EditableText)?.text
    }

    @Test
    fun `mixed color selects no inline swatch and marks the trigger as several colors`() {
        host(currentColor = null, customStartColor = 0xFFD32F2F.toInt())

        assertWithMessage("inline presets exist").that(countNodes(tagPrefix("colorButton-"))).isEqualTo(3)
        assertWithMessage("no inline preset is selected")
            .that(countNodes(tagPrefix("colorButton-") and isSelected())).isEqualTo(0)
        assertWithMessage("trigger state description").that(triggerStateDescription()).isEqualTo("여러 색")
    }

    @Test
    fun `single color selects its inline swatch and leaves the trigger without a state description`() {
        host(currentColor = 0xFFD32F2F.toInt())

        assertWithMessage("red preset is selected")
            .that(countNodes(tagPrefix("colorButton-FFD32F2F") and isSelected())).isEqualTo(1)
        assertWithMessage("trigger state description").that(triggerStateDescription()).isNull()
    }

    @Test
    fun `mixed color selects no popup or recent swatch`() {
        host(currentColor = null, customStartColor = 0xFFD32F2F.toInt())
        openPopup()

        assertWithMessage("popup swatches exist").that(countNodes(tagPrefix("paletteColor-"))).isEqualTo(12)
        assertWithMessage("recent swatch exists").that(countNodes(tagPrefix("recentColor-"))).isEqualTo(1)
        assertWithMessage("no popup swatch is selected")
            .that(countNodes(tagPrefix("paletteColor-") and isSelected())).isEqualTo(0)
        assertWithMessage("no recent swatch is selected")
            .that(countNodes(tagPrefix("recentColor-") and isSelected())).isEqualTo(0)
    }

    @Test
    fun `single color equal to a recent swatch selects that recent swatch`() {
        host(currentColor = 0xFF123456.toInt())
        openPopup()

        assertWithMessage("recent swatch textColor-FF123456 is selected")
            .that(countNodes(tagPrefix("recentColor-textColor-FF123456") and isSelected())).isEqualTo(1)
    }

    @Test
    fun `mixed color starts the custom editor from the given start color`() {
        host(currentColor = null, customStartColor = 0xFFD32F2F.toInt())

        assertWithMessage("custom editor HEX").that(openCustomEditorHex()).isEqualTo("D32F2F")
    }

    @Test
    fun `without a start color the custom editor starts from the current color`() {
        host(currentColor = 0xFF1976D2.toInt())

        assertWithMessage("custom editor HEX").that(openCustomEditorHex()).isEqualTo("1976D2")
    }
}
