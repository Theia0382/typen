package com.starpiece.docunote.presentation.compose.screens.editor

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * [deriveFormattingViewState] 의 줄 간격 표시 — 선택이 없으면 커서 문단의 값, 선택 범위 문단이 모두 같으면 그 값,
 * 섞이면 `null`(빈 칸). 문서 기본값은 1.0. 기대값은 사람이 적은 리터럴이다.
 */
class FormattingViewStateLineSpacingTest {

    private fun paragraph(text: String, lineSpacing: Float) = Paragraph(
        id = ParagraphId.generate(),
        format = ParagraphFormat(lineSpacing = lineSpacing),
        runs = listOf(Run(id = RunId.generate(), text = text, format = TextFormat()))
    )

    private fun document(vararg paragraphs: Paragraph) = Document(
        id = DocumentId.generate(),
        pages = listOf(
            PermanentPage(
                id = PageId.generate(),
                pageSettings = EditorEngineFixtures.defaultPageSettings(),
                overlays = emptyList(),
                flow = TextFlow(paragraphs = paragraphs.toList()),
                ephemeralPageIds = emptyList()
            )
        ),
        metadata = null
    )

    private fun derive(doc: Document, selection: Selection) =
        deriveFormattingViewState(doc, selection.focus, selection, null)

    @Test
    fun `caret paragraph line spacing is shown`() {
        val p = paragraph("AB", 1.5f)
        assertEquals(1.5f, derive(document(p), Selection.collapsed(Cursor(p.id, 1))).currentLineSpacing)
    }

    @Test
    fun `range over paragraphs with the same line spacing shows it`() {
        val p1 = paragraph("AB", 2.0f)
        val p2 = paragraph("CD", 2.0f)
        assertEquals(2.0f, derive(document(p1, p2), Selection(Cursor(p1.id, 0), Cursor(p2.id, 1))).currentLineSpacing)
    }

    @Test
    fun `range over paragraphs with mixed line spacing shows an empty value`() {
        val p1 = paragraph("AB", 1.0f)
        val p2 = paragraph("CD", 1.15f)
        assertEquals(null, derive(document(p1, p2), Selection(Cursor(p1.id, 0), Cursor(p2.id, 1))).currentLineSpacing)
    }

    @Test
    fun `unknown caret paragraph shows the default line spacing`() {
        val doc = document(paragraph("AB", 2.0f))
        assertEquals(1.0f, derive(doc, Selection.collapsed(Cursor(ParagraphId.generate(), 0))).currentLineSpacing)
    }
}
