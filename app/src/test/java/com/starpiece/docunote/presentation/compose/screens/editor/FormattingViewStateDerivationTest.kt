package com.starpiece.docunote.presentation.compose.screens.editor

import com.starpiece.docunote.application.viewstate.FormattingViewState
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.TextFormatPatch
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 단위 테스트 — [deriveFormattingViewState] (editor Spec §11.4, ADR-0187).
 *
 * 선택 범위 요약이 툴바 표시로 옮겨지는 규칙(혼합 토글 = 꺼짐 · 혼합 크기 = null · 혼합 색 = null +
 * 첫 보이는 글자 색)과, 선택이 없을 때의 커서 서식 + 대기 서식 overlay 가 그대로인지를 잰다.
 * 기대값은 사람이 적은 [FormattingViewState] 리터럴이다.
 */
class FormattingViewStateDerivationTest {

    private val red = 0xFFD32F2F.toInt()
    private val blue = 0xFF1976D2.toInt()
    private val black = 0xFF000000.toInt()

    private fun run(text: String, format: TextFormat) = Run(id = RunId.generate(), text = text, format = format)

    private fun paragraph(vararg runs: Run, alignment: TextAlignment = TextAlignment.LEFT) = Paragraph(
        id = ParagraphId.generate(),
        format = ParagraphFormat(alignment = alignment),
        runs = runs.toList()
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

    /** 문단 하나씩을 가진 PermanentPage(흐름) 두 개 — [first] 의 흐름이 문서 순서상 앞이다. */
    private fun twoFlowDocument(first: Paragraph, second: Paragraph) = Document(
        id = DocumentId.generate(),
        pages = listOf(first, second).map { paragraph ->
            PermanentPage(
                id = PageId.generate(),
                pageSettings = EditorEngineFixtures.defaultPageSettings(),
                overlays = emptyList(),
                flow = TextFlow(paragraphs = listOf(paragraph)),
                ephemeralPageIds = emptyList()
            )
        },
        metadata = null
    )

    private fun derive(doc: Document, selection: Selection, pending: TextFormatPatch? = null) =
        deriveFormattingViewState(doc, selection.focus, selection, pending)

    @Test
    fun `uniform range shows its values`() {
        val p = paragraph(run("ABCD", TextFormat(fontSize = 40, bold = true, color = red)))
        val doc = document(p)

        assertEquals(
            FormattingViewState(
                isBold = true, fontSize = 20f, color = red, customStartColor = red
            ),
            derive(doc, Selection(Cursor(p.id, 1), Cursor(p.id, 3)))
        )
    }

    @Test
    fun `range mixing bold and plain shows bold off`() {
        val p = paragraph(run("AB", TextFormat(bold = false)), run("CD", TextFormat(bold = true)))
        val doc = document(p)

        assertEquals(false, derive(doc, Selection(Cursor(p.id, 0), Cursor(p.id, 4))).isBold)
    }

    @Test
    fun `range mixing sizes shows no size`() {
        val p = paragraph(run("AB", TextFormat(fontSize = 24)), run("CD", TextFormat(fontSize = 40)))
        val doc = document(p)

        assertEquals(null, derive(doc, Selection(Cursor(p.id, 0), Cursor(p.id, 4))).fontSize)
    }

    @Test
    fun `range mixing colors shows no color and starts custom editing from the first visible character`() {
        val p = paragraph(run("AB", TextFormat(color = red)), run("CD", TextFormat(color = blue)))
        val doc = document(p)

        val state = derive(doc, Selection(Cursor(p.id, 0), Cursor(p.id, 4)))

        assertEquals(null, state.color)
        assertEquals(red, state.customStartColor)
    }

    @Test
    fun `backward selection shows the same state as the forward one`() {
        val p = paragraph(run("Plain", TextFormat(fontSize = 24)), run("Big", TextFormat(fontSize = 40)))
        val doc = document(p)

        val backward = derive(doc, Selection(Cursor(p.id, 8), Cursor(p.id, 5)))

        assertEquals("the range holds only 'Big' (20pt), not the preceding 'Plain'", 20f, backward.fontSize)
        assertEquals(derive(doc, Selection(Cursor(p.id, 5), Cursor(p.id, 8))), backward)
    }

    @Test
    fun `forward selection ending at the start of the next paragraph shows the range, not the next paragraph`() {
        val first = paragraph(run("AB", TextFormat(fontSize = 24)))
        val second = paragraph(run("CD", TextFormat(fontSize = 40, bold = true)))
        val doc = document(first, second)

        val state = derive(doc, Selection(Cursor(first.id, 0), Cursor(second.id, 0)))

        assertEquals(12f, state.fontSize)
        assertEquals(false, state.isBold)
    }

    @Test
    fun `range ignores a pending format`() {
        val p = paragraph(run("ABCD", TextFormat(bold = false)))
        val doc = document(p)

        val state = derive(doc, Selection(Cursor(p.id, 0), Cursor(p.id, 4)), pending = TextFormatPatch(bold = true))

        assertEquals(false, state.isBold)
    }

    @Test
    fun `caret shows the run before it`() {
        val p = paragraph(run("AB", TextFormat(fontSize = 24, italic = true, color = red)), run("CD", TextFormat()))
        val doc = document(p)

        assertEquals(
            FormattingViewState(
                isItalic = true, fontSize = 12f, color = red, customStartColor = red
            ),
            derive(doc, Selection.collapsed(Cursor(p.id, 2)))
        )
    }

    @Test
    fun `caret overlays the pending format on the run before it`() {
        val p = paragraph(run("AB", TextFormat(fontSize = 24, color = red)))
        val doc = document(p)

        assertEquals(
            FormattingViewState(
                isBold = true, fontSize = 12f, color = red, customStartColor = red
            ),
            derive(doc, Selection.collapsed(Cursor(p.id, 1)), pending = TextFormatPatch(bold = true))
        )
    }

    @Test
    fun `unresolvable selection falls back to the caret format`() {
        val p = paragraph(run("AB", TextFormat(fontSize = 40)))
        val doc = document(p)
        val selection = Selection(anchor = Cursor(ParagraphId.generate(), 0), focus = Cursor(p.id, 1))

        assertEquals(20f, derive(doc, selection).fontSize)
    }

    @Test
    fun `alignment of a single paragraph range and of the caret paragraph is that paragraph's`() {
        val p = paragraph(run("AB", TextFormat()), alignment = TextAlignment.CENTER)
        val doc = document(p)

        assertEquals(TextAlignment.CENTER, derive(doc, Selection(Cursor(p.id, 0), Cursor(p.id, 2))).currentAlignment)
        assertEquals(TextAlignment.CENTER, derive(doc, Selection.collapsed(Cursor(p.id, 1))).currentAlignment)
    }

    @Test
    fun `range over paragraphs with the same alignment shows it`() {
        val p1 = paragraph(run("AB", TextFormat()), alignment = TextAlignment.RIGHT)
        val p2 = paragraph(run("CD", TextFormat()), alignment = TextAlignment.RIGHT)
        val doc = document(p1, p2)

        assertEquals(TextAlignment.RIGHT, derive(doc, Selection(Cursor(p1.id, 1), Cursor(p2.id, 1))).currentAlignment)
    }

    @Test
    fun `range over paragraphs with mixed alignment shows no alignment`() {
        // 포커스(커서) 문단은 CENTER 지만 범위에 LEFT 문단이 섞였다 — 버튼이 모두 꺼져야 한다
        val p1 = paragraph(run("AB", TextFormat()), alignment = TextAlignment.LEFT)
        val p2 = paragraph(run("CD", TextFormat()), alignment = TextAlignment.CENTER)
        val doc = document(p1, p2)

        assertEquals(null, derive(doc, Selection(Cursor(p1.id, 1), Cursor(p2.id, 1))).currentAlignment)
    }

    @Test
    fun `range ending at offset zero of a paragraph still counts that paragraph`() {
        // 문단 서식 적용과 같은 범위 — 끝 offset 이 0 이어도 끝 문단이 대상이므로 LEFT · CENTER 혼합
        val p1 = paragraph(run("AB", TextFormat()), alignment = TextAlignment.CENTER)
        val p2 = paragraph(run("CD", TextFormat()), alignment = TextAlignment.LEFT)
        val doc = document(p1, p2)

        assertEquals(null, derive(doc, Selection(Cursor(p1.id, 0), Cursor(p2.id, 0))).currentAlignment)
    }

    @Test
    fun `a middle paragraph with another alignment makes the range mixed`() {
        // 양끝 문단은 LEFT 로 같고 가운데 문단만 CENTER — 양끝만 보는 요약이면 LEFT 가 된다
        val p1 = paragraph(run("AB", TextFormat()), alignment = TextAlignment.LEFT)
        val p2 = paragraph(run("CD", TextFormat()), alignment = TextAlignment.CENTER)
        val p3 = paragraph(run("EF", TextFormat()), alignment = TextAlignment.LEFT)
        val doc = document(p1, p2, p3)

        assertEquals(null, derive(doc, Selection(Cursor(p1.id, 1), Cursor(p3.id, 1))).currentAlignment)
    }

    @Test
    fun `range across two flows with the same alignment shows it`() {
        val p1 = paragraph(run("AB", TextFormat()), alignment = TextAlignment.RIGHT)
        val p2 = paragraph(run("CD", TextFormat()), alignment = TextAlignment.RIGHT)
        val doc = twoFlowDocument(p1, p2)

        assertEquals(TextAlignment.RIGHT, derive(doc, Selection(Cursor(p1.id, 1), Cursor(p2.id, 1))).currentAlignment)
    }

    @Test
    fun `range across two flows counts the paragraphs of both flows`() {
        // 첫 흐름의 문단은 RIGHT, 둘째 흐름(포커스)의 문단은 CENTER — 첫 흐름만 세거나 포커스 문단만 보면 섞임을 놓친다
        val p1 = paragraph(run("AB", TextFormat()), alignment = TextAlignment.RIGHT)
        val p2 = paragraph(run("CD", TextFormat()), alignment = TextAlignment.CENTER)
        val doc = twoFlowDocument(p1, p2)

        assertEquals(null, derive(doc, Selection(Cursor(p1.id, 1), Cursor(p2.id, 1))).currentAlignment)
    }

    @Test
    fun `unresolvable selection shows the caret paragraph alignment`() {
        val p = paragraph(run("AB", TextFormat()), alignment = TextAlignment.RIGHT)
        val doc = document(p)
        val selection = Selection(anchor = Cursor(ParagraphId.generate(), 0), focus = Cursor(p.id, 1))

        assertEquals(TextAlignment.RIGHT, derive(doc, selection).currentAlignment)
    }

    @Test
    fun `unknown caret paragraph shows document defaults`() {
        val doc = document(paragraph(run("AB", TextFormat(fontSize = 40))))

        assertEquals(
            FormattingViewState(fontSize = 12f, color = black, customStartColor = black),
            derive(doc, Selection.collapsed(Cursor(ParagraphId.generate(), 0)))
        )
    }
}
