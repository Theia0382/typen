package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.presentation.compose.toolbar.LineSpacingFieldTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * HOME 탭 줄 간격 칸이 편집 중인 값을 쥔 채 프리셋 버튼을 열어도 여러 문단 선택이 남고, 메뉴에서 고른 값이
 * 선택한 문단 모두에 적용되는지 — 실 `EditorScreenHost` · 실 [EditorViewModel] · 실 편집 엔진에서 잰다.
 *
 * 앵커가 칸의 focus 를 놓으면 칸의 양보가 풀려 편집 화면이 선택을 접고, 메뉴 값은 커서 문단 하나에만 닿는다.
 * 앵커는 focus 를 놓지 않고 칸의 편집을 그 자리에서 확정해야 한다(editor Spec §18.9). 선택은 dispatch
 * (`MoveCursor` + `ExtendSelection`)로 두 문단에 걸쳐 세우고, 판정은 문서의 문단별 줄 간격과 선택 상태다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
class LineSpacingAnchorSelectionGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun twoParagraphDocument(): Document {
        fun paragraph(text: String) = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(Run(id = RunId.generate(), text = text, format = TextFormat()))
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph("가나"), paragraph("다라"))),
            ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
    }

    private fun host(document: Document): EditorViewModel {
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        return PageNavigationGuardHarness.resolveEditorViewModel(store)
    }

    /** 첫 문단 처음부터 둘째 문단 1번 글자까지 — 두 문단에 걸친 선택. */
    private fun EditorViewModel.selectAcrossBothParagraphs() {
        dispatch(EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.ParagraphStart, MoveGranularity.Character)))
        repeat(4) {
            dispatch(EditorCommand.ExtendSelection(CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character)))
        }
        composeTestRule.waitForIdle()
        val paragraphs = paragraphs()
        assertWithMessage("사전조건 — anchor 는 첫 문단")
            .that(selection.value.anchor.paragraphId).isEqualTo(paragraphs[0].id)
        assertWithMessage("사전조건 — focus 는 둘째 문단")
            .that(selection.value.focus.paragraphId).isEqualTo(paragraphs[1].id)
    }

    private fun EditorViewModel.paragraphs(): List<Paragraph> =
        (document.value.pages.first() as PermanentPage).flow.paragraphs

    private fun EditorViewModel.lineSpacings(): List<Float> = paragraphs().map { it.format.lineSpacing }

    private fun hasNoEditableText() = SemanticsMatcher("not editable") {
        !it.config.contains(SemanticsProperties.EditableText)
    }

    @Test
    fun `a preset chosen after the anchor commits a held edit applies to every selected paragraph`() {
        val vm = host(twoParagraphDocument())
        vm.selectAcrossBothParagraphs()

        val field = composeTestRule.onNodeWithTag(LineSpacingFieldTags.FIELD)
        field.performScrollTo().performClick()
        composeTestRule.waitForIdle()
        field.performTextReplacement("1.3")
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(LineSpacingFieldTags.MENU_BUTTON).performClick()
        composeTestRule.waitForIdle()

        assertWithMessage("앵커 열기가 칸의 편집 1.3 을 선택한 두 문단에 확정한다")
            .that(vm.lineSpacings()).containsExactly(1.3f, 1.3f).inOrder()
        assertWithMessage("앵커 열기 뒤에도 두 문단 선택이 남는다")
            .that(vm.selection.value.isCollapsed).isFalse()
        field.assertIsFocused()

        composeTestRule.onNode(hasText("2.5") and hasNoEditableText()).performClick()
        composeTestRule.waitForIdle()

        assertWithMessage("메뉴에서 고른 2.5 가 선택한 두 문단 모두에 적용된다")
            .that(vm.lineSpacings()).containsExactly(2.5f, 2.5f).inOrder()
    }
}
