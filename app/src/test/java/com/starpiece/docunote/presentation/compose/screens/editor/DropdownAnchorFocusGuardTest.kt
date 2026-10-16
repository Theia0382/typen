package com.starpiece.docunote.presentation.compose.screens.editor

import com.starpiece.docunote.domain.document.model.TextAlignment
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.presentation.compose.toolbar.HomeTab
import com.starpiece.docunote.presentation.compose.toolbar.LayoutTab
import com.starpiece.docunote.presentation.compose.toolbar.LayoutTabTestTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * HOME 폰트 크기 / LAYOUT 용지·여백 프리셋 드롭다운 앵커가 클릭 뒤에도 focus 를 갖지 않음을
 * `LayoutTab`/`HomeTab` 단독 호스트에서 확정한다. 실 `EditorScreen` 호스트에는
 * `ImeFocusReclaimEffect`(claims==0 에서 즉시 focus 회수)가 이미 결선돼 있어, hosted 형상에서
 * "앵커가 focus 를 갖지 않는다" 를 단언하면 이 변경 이전에도 통과한다(vacuous) — 그래서 그
 * reclaim 결선이 없는 단독 호스트에서 기대를 세운다. 메뉴는 앵커가 focus 를 얻지 않아도
 * 정상적으로 열리고 항목을 선택할 수 있어야 하므로, 각 leg 는 앵커의 비focus 와 메뉴 항목
 * 노드의 존재를 함께 확인한다.
 *
 * [FocusCoexistencePreProbeTest] 의 PP-3(용지 크기 드롭다운 앵커가 클릭 시 focus 를 얻는다는
 * 실측)를 대체·반전한다 — 이 파일이 그 대체 지점이다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class DropdownAnchorFocusGuardTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun pageSizeDropdownAnchor_doesNotGainFocusOnClick() {
        composeRule.setContent {
            DocunoteTheme {
                LayoutTab(
                    currentPageSettings = PageSettings(),
                    onPageSettingsChanged = {},
                    onMarginPresetSelected = {},
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR).assertIsNotFocused()
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "A4")
            .assertExists()
    }

    @Test
    fun marginPresetDropdownAnchor_doesNotGainFocusOnClick() {
        composeRule.setContent {
            DocunoteTheme {
                LayoutTab(
                    currentPageSettings = PageSettings(),
                    onPageSettingsChanged = {},
                    onMarginPresetSelected = {},
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(LayoutTabTestTags.MARGIN_PRESET_ANCHOR)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(LayoutTabTestTags.MARGIN_PRESET_ANCHOR).assertIsNotFocused()
        composeRule.onNodeWithTag(LayoutTabTestTags.MARGIN_PRESET_ITEM_PREFIX + "NORMAL")
            .assertExists()
    }

    @Test
    fun fontSizeDropdownAnchor_doesNotGainFocusOnClick() {
        composeRule.setContent {
            DocunoteTheme {
                HomeTab(
                    isBold = false,
                    isItalic = false,
                    isUnderline = false,
                    isStrikethrough = false,
                    currentFontSize = SimpleTextFormat().fontSize,
                    currentColor = SimpleTextFormat().color,
                    customStartColor = SimpleTextFormat().color,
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

        // HomeTab 의 편집 가능 텍스트는 폰트 크기 앵커와 줄 간격 칸 둘이다 — 폰트 크기 앵커("12 pt")만 고른다
        val fontSizeAnchorMatcher = SemanticsMatcher("EditableText 보유") {
            it.config.contains(SemanticsProperties.EditableText)
        } and hasText("12 pt")
        composeRule.onNode(fontSizeAnchorMatcher)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNode(fontSizeAnchorMatcher).assertIsNotFocused()
        composeRule.onNodeWithText("14 pt").assertExists()
    }
}
