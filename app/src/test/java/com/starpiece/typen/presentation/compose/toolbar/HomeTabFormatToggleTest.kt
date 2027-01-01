package com.starpiece.typen.presentation.compose.toolbar

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.TextAlignment
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.core.ui.theme.TypenTheme
import com.starpiece.typen.domain.editor.TextFormatToggle
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.Pt

/**
 * HOME 탭 서식 토글 · 글자 크기 칸의 표시와 방출 (ADR-0187).
 *
 * - 토글 버튼은 켜짐 표시를 토글 상태(`ToggleableState`)로 싣고, 누르면 (토글, 표시의 반대) 를 방출한다
 * - 글자 크기가 `null`(혼합)이면 크기 칸이 빈 칸, 값이 있으면 "N pt"
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h1280dp-land")
class HomeTabFormatToggleTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private val emitted = mutableListOf<Pair<TextFormatToggle, Boolean>>()

    private fun setHomeTab(isBold: Boolean = false, isItalic: Boolean = false, fontSize: Pt? = Pt(12f)) {
        composeRule.setContent {
            TypenTheme {
                HomeTab(
                    isBold = isBold,
                    isItalic = isItalic,
                    isUnderline = false,
                    isStrikethrough = false,
                    currentFontSize = fontSize,
                    currentColor = 0xFF000000.toInt(),
                    customStartColor = 0xFF000000.toInt(),
                    onFormatToggled = { toggle, enabled -> emitted += toggle to enabled },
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

    private fun toggleState(description: String): ToggleableState? =
        composeRule.onNodeWithContentDescription(description).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.ToggleableState)

    @Test
    fun `toggle buttons expose their shown state`() {
        setHomeTab(isBold = true, isItalic = false)

        assertWithMessage("굵게").that(toggleState("굵게")).isEqualTo(ToggleableState.On)
        assertWithMessage("기울임").that(toggleState("기울임")).isEqualTo(ToggleableState.Off)
        assertWithMessage("밑줄").that(toggleState("밑줄")).isEqualTo(ToggleableState.Off)
        assertWithMessage("취소선").that(toggleState("취소선")).isEqualTo(ToggleableState.Off)
    }

    @Test
    fun `pressing a shown-on toggle emits off and a shown-off toggle emits on`() {
        setHomeTab(isBold = true, isItalic = false)

        composeRule.onNodeWithContentDescription("굵게").performClick()
        composeRule.onNodeWithContentDescription("기울임").performClick()
        composeRule.onNodeWithContentDescription("밑줄").performClick()
        composeRule.onNodeWithContentDescription("취소선").performClick()

        assertWithMessage("방출 목록").that(emitted).containsExactly(
            TextFormatToggle.BOLD to false,
            TextFormatToggle.ITALIC to true,
            TextFormatToggle.UNDERLINE to true,
            TextFormatToggle.STRIKETHROUGH to true
        ).inOrder()
    }

    @Test
    fun `font size field shows the size`() {
        setHomeTab(fontSize = Pt(20f))

        assertWithMessage("크기 칸 20 pt").that(composeRule.onAllNodes(hasText("20 pt")).fetchSemanticsNodes()).hasSize(1)
        // 빈 칸 다리의 부정 단언과 같은 조회가 값이 있을 때 노드를 찾는다 — 그 단언의 판별력 대조.
        assertWithMessage("' pt' 를 담은 노드 1개")
            .that(composeRule.onAllNodes(hasText(" pt", substring = true)).fetchSemanticsNodes()).hasSize(1)
    }

    @Test
    fun `font size field is blank for a mixed size`() {
        setHomeTab(fontSize = null)

        assertWithMessage("' pt' 를 담은 노드 없음")
            .that(composeRule.onAllNodes(hasText(" pt", substring = true)).fetchSemanticsNodes()).isEmpty()
    }
}
