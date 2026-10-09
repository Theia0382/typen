package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.fixtures.DocumentBuilderResult
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 단위 테스트 — [SelectionFormat.summarize] (editor Spec §11.4.3, ADR-0187).
 *
 * 기대값은 픽스처 Run 서식에서 사람이 적은 리터럴이다 — 요약 산식을 테스트 안에서 다시 계산하지
 * 않는다.
 *
 * # 검증 영역
 *
 * - 균일 / 한 필드만 섞임 / 반열림 경계(범위 밖 Run 은 세지 않음)
 * - 역방향 선택 = 정방향 선택
 * - 길이 0 carrier 는 세지 않음 · 보이는 글자 없는 선택은 insertionBase 균일 값
 * - 흐름 횡단(PermanentPage 2개) 선택
 * - leading = 범위 첫 보이는 글자 (시작점이 문단 끝인 다단락에서 insertionBase 와 갈림)
 * - 일곱 필드 모두 혼합 뒤 조기 종료 — 뒤 Run 이 결과를 바꾸지 않음
 * - collapsed · 끝점 미해상 → null
 */
class SelectionFormatSummaryTest {

    private val red = 0xFFD32F2F.toInt()
    private val blue = 0xFF1976D2.toInt()
    private val green = 0xFF388E3C.toInt()
    private val black = 0xFF000000.toInt()

    private fun run(text: String, format: TextFormat) = Run(id = RunId.generate(), text = text, format = format)

    private fun paragraph(vararg runs: Run) = Paragraph(
        id = ParagraphId.generate(),
        format = ParagraphFormat(),
        runs = runs.toList()
    )

    private fun page(vararg paragraphs: Paragraph) = PermanentPage(
        id = PageId.generate(),
        pageSettings = EditorEngineFixtures.defaultPageSettings(),
        overlays = emptyList(),
        flow = TextFlow(paragraphs = paragraphs.toList()),
        ephemeralPageIds = emptyList()
    )

    private fun document(vararg pages: PermanentPage) =
        Document(id = DocumentId.generate(), pages = pages.toList(), metadata = null)

    @Test
    fun `uniform single run selection reports every field with that run's value`() {
        val format = TextFormat(fontSize = 40, bold = true, color = red)
        val builder = EditorEngineFixtures.singleParagraphMultiRunDocument(listOf("Hello" to format))
        val selection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 1),
            focus = EditorEngineFixtures.cursorAt(builder, 0, 4)
        )

        val summary = SelectionFormat.summarize(builder.document, selection)

        assertEquals(
            TextFormatSummary(
                fontFamily = FontFamily.SANS_SERIF,
                fontSize = 40,
                bold = true,
                italic = false,
                underline = false,
                strikethrough = false,
                color = red,
                leading = format
            ),
            summary
        )
    }

    @Test
    fun `runs differing only in size report size as mixed and keep the other fields`() {
        val first = TextFormat(fontSize = 24, italic = true)
        val second = TextFormat(fontSize = 40, italic = true)
        val builder = EditorEngineFixtures.singleParagraphMultiRunDocument(listOf("AB" to first, "CD" to second))
        val selection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 0),
            focus = EditorEngineFixtures.cursorAt(builder, 0, 4)
        )

        val summary = SelectionFormat.summarize(builder.document, selection)!!

        assertNull("size is mixed (24 vs 40)", summary.fontSize)
        assertEquals(true, summary.italic)
        assertEquals(false, summary.bold)
        assertEquals(black, summary.color)
        assertEquals(first, summary.leading)
    }

    @Test
    fun `a run touching the range only at its boundary is not counted`() {
        val builder = EditorEngineFixtures.singleParagraphMultiRunDocument(
            listOf("AB" to TextFormat(bold = true), "CD" to TextFormat(bold = false))
        )
        val onlyB = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 1),
            focus = EditorEngineFixtures.cursorAt(builder, 0, 2)
        )
        val onlyC = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 2),
            focus = EditorEngineFixtures.cursorAt(builder, 0, 3)
        )

        assertEquals("only 'B' (bold) is inside [1, 2)", true, SelectionFormat.summarize(builder.document, onlyB)!!.bold)
        assertEquals("only 'C' (plain) is inside [2, 3)", false, SelectionFormat.summarize(builder.document, onlyC)!!.bold)
    }

    @Test
    fun `backward selection yields the same summary as the forward one`() {
        val builder = EditorEngineFixtures.singleParagraphMultiRunDocument(
            listOf("Plain" to TextFormat(bold = false, fontSize = 24), "Bold" to TextFormat(bold = true, fontSize = 24))
        )
        val forward = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 5),
            focus = EditorEngineFixtures.cursorAt(builder, 0, 9)
        )
        val backward = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 9),
            focus = EditorEngineFixtures.cursorAt(builder, 0, 5)
        )

        val forwardSummary = SelectionFormat.summarize(builder.document, forward)!!
        val backwardSummary = SelectionFormat.summarize(builder.document, backward)!!

        assertEquals("the range holds only 'Bold'", true, backwardSummary.bold)
        assertEquals(forwardSummary, backwardSummary)
    }

    @Test
    fun `an empty paragraph carrier inside the range is not counted`() {
        val first = paragraph(run("AB", TextFormat(fontSize = 24)))
        val emptyCarrier = paragraph(run("", TextFormat(fontSize = 72, bold = true)))
        val last = paragraph(run("CD", TextFormat(fontSize = 24)))
        val doc = document(page(first, emptyCarrier, last))
        val selection = Selection(anchor = Cursor(first.id, 0), focus = Cursor(last.id, 2))

        val summary = SelectionFormat.summarize(doc, selection)!!

        assertEquals("the 72 half-point carrier has no visible character", 24, summary.fontSize)
        assertEquals(false, summary.bold)
    }

    @Test
    fun `a selection with no visible character uses insertionBase as the uniform value`() {
        val first = paragraph(run("Hi", TextFormat(bold = true, color = red)))
        val second = paragraph(run("World", TextFormat(bold = false, color = blue)))
        val doc = document(page(first, second))
        // 첫 문단 끝 ~ 둘째 문단 처음 — 문단 경계만 덮는다. insertionBase 는 시작 문단에 뒤따르는
        // 글자가 없어 F(첫 문단, 2) = "Hi" 서식으로 폴백한다.
        val selection = Selection(anchor = Cursor(first.id, 2), focus = Cursor(second.id, 0))

        val summary = SelectionFormat.summarize(doc, selection)!!

        val hiFormat = TextFormat(bold = true, color = red)
        assertEquals(true, summary.bold)
        assertEquals(red, summary.color)
        assertEquals(hiFormat, summary.leading)
    }

    @Test
    fun `leading is the first visible character of the range, not the character before it`() {
        val first = paragraph(run("Hi", TextFormat(color = red)))
        val second = paragraph(run("Wo", TextFormat(color = blue)), run("rld", TextFormat(color = green)))
        val doc = document(page(first, second))
        // 시작점이 비어 있지 않은 첫 문단의 끝 — insertionBase 라면 선택 앞 "Hi"(빨강)이다.
        val selection = Selection(anchor = Cursor(first.id, 2), focus = Cursor(second.id, 5))

        val summary = SelectionFormat.summarize(doc, selection)!!

        assertNull("blue and green are both inside", summary.color)
        assertEquals("first visible character 'W' is blue", blue, summary.leading.color)
    }

    @Test
    fun `a selection across two flows summarizes both flows`() {
        val upper = paragraph(run("AB", TextFormat(fontSize = 24, underline = true)))
        val lower = paragraph(run("CD", TextFormat(fontSize = 40, underline = true)))
        val doc = document(page(upper), page(lower))
        val selection = Selection(anchor = Cursor(upper.id, 1), focus = Cursor(lower.id, 1))

        val summary = SelectionFormat.summarize(doc, selection)!!

        assertNull("24 on the first page, 40 on the second", summary.fontSize)
        assertEquals(true, summary.underline)
    }

    @Test
    fun `once every field is mixed later runs do not change the result`() {
        val a = TextFormat(
            fontFamily = FontFamily.SANS_SERIF, fontSize = 24, bold = true, italic = true,
            underline = true, strikethrough = true, color = red
        )
        val b = TextFormat(
            fontFamily = FontFamily.SERIF, fontSize = 40, bold = false, italic = false,
            underline = false, strikethrough = false, color = blue
        )
        val tailOne = EditorEngineFixtures.singleParagraphMultiRunDocument(
            listOf("A" to a, "B" to b, "C" to TextFormat(fontFamily = FontFamily.MONOSPACE))
        )
        val tailTwo = EditorEngineFixtures.singleParagraphMultiRunDocument(
            listOf("A" to a, "B" to b, "C" to a)
        )

        fun summarizeAll(builder: DocumentBuilderResult) = SelectionFormat.summarize(
            builder.document,
            Selection(EditorEngineFixtures.cursorAt(builder, 0, 0), EditorEngineFixtures.cursorAt(builder, 0, 3))
        )

        val expected = TextFormatSummary(
            fontFamily = null, fontSize = null, bold = null, italic = null,
            underline = null, strikethrough = null, color = null, leading = a
        )
        assertEquals(expected, summarizeAll(tailOne))
        assertEquals(expected, summarizeAll(tailTwo))
    }

    @Test
    fun `collapsed selection returns null`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, 2)

        assertNull(SelectionFormat.summarize(builder.document, Selection.collapsed(cursor)))
    }

    @Test
    fun `selection with an unresolvable endpoint returns null`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val selection = Selection(
            anchor = Cursor(ParagraphId.generate(), 0),
            focus = EditorEngineFixtures.cursorAt(builder, 0, 3)
        )

        assertNull(SelectionFormat.summarize(builder.document, selection))
    }
}
