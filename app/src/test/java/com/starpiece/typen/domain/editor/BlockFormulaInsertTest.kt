package com.starpiece.typen.domain.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.formula.FormulaDisplay
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.FormulaPiece
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.PageSettings
import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.document.model.ParagraphFormat
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.RunId
import com.starpiece.typen.core.document.model.TextAlignment
import com.starpiece.typen.core.document.model.TextFlow
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.core.layout.model.CursorAffinity
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import org.junit.Test
import com.starpiece.typen.core.layout.DefaultElementPageTranslation

/**
 * 블록 수식 넣기와 수식 내용 교체의 표시 형식 규칙(editor Spec §36 · ADR-0288).
 *
 * 블록 수식은 커서 자리에서 문단을 나눠 그 사이에 블록 수식 문단으로 들어간다(머리면 앞 · 끝이면 뒤 · 빈 문단이면 그 문단).
 * 문단은 Run 열 `(텍스트, 표시 형식 — 텍스트면 null)` 리터럴로, 서식은 손으로 적은 리터럴로 단언한다.
 */
class BlockFormulaInsertTest {

    private val plain = TextFormat(fontSize = 22)

    /** 넣는 자리 문단 서식 — 왼쪽 정렬 · 줄 간격 1.5 · 첫 줄 들여쓰기 0.25 inch. */
    private val host = ParagraphFormat(alignment = TextAlignment.LEFT, firstLineIndent = 228_600L, lineSpacing = 1.5f)

    /** 블록 수식 문단의 기대 서식 — 넣는 자리 서식에서 정렬 가운데 · 첫 줄 들여쓰기 0. */
    private val expectedBlock = ParagraphFormat(alignment = TextAlignment.CENTER, firstLineIndent = 0L, lineSpacing = 1.5f)

    private val blockPiece = FormulaPiece("sum_(i=1)^n i", FormulaDisplay.BLOCK, null)

    private fun text(value: String) = Run(RunId.generate(), value, plain, null)

    private fun paragraph(vararg runs: Run, format: ParagraphFormat = host) =
        Paragraph(ParagraphId.generate(), format, runs.toList())

    private fun blockParagraph(piece: FormulaPiece = FormulaPiece("y", FormulaDisplay.BLOCK, null)) =
        Paragraph(ParagraphId.generate(), expectedBlock, listOf(Run(RunId.generate(), FC, plain, piece)))

    private fun documentOf(vararg paragraphs: Paragraph): Document = Document(
        id = DocumentId.generate(),
        pages = listOf(
            PermanentPage(
                id = PageId.generate(),
                pageSettings = PageSettings(),
                overlays = emptyList(),
                flow = TextFlow(paragraphs = paragraphs.toList()),
                ephemeralPageIds = emptyList()
            )
        ),
        metadata = null
    )

    private fun Document.paragraphs(): List<Paragraph> = (pages.first() as PermanentPage).flow.paragraphs

    /** 문단의 Run 열 — (텍스트, 표시 형식). */
    private fun Paragraph.shape() = runs.map { it.text to it.formula?.display }

    private fun engine() = EditorEngineImpl(layoutEngine = StubLayoutEngine(), undoStack = DefaultUndoStack(), pageTranslation = DefaultElementPageTranslation())

    private fun insert(document: Document, cursor: Cursor, selection: Selection = Selection.collapsed(cursor)) =
        engine().execute(document, cursor, selection, EditorCommand.InsertFormula(blockPiece, plain))

    // ── 넣는 자리 ───────────────────────────────────────────────────────────────────────────────

    @Test
    fun `문단 가운데에 넣으면 문단을 나눠 그 사이에 블록 수식 문단을 둔다`() {
        val p = paragraph(text("abcd"))

        val result = insert(documentOf(p), Cursor(p.id, 2))

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        val paragraphs = result.document.paragraphs()
        assertThat(paragraphs.map { it.shape() }).containsExactly(
            listOf("ab" to null),
            listOf(FC to FormulaDisplay.BLOCK),
            listOf("cd" to null),
        ).inOrder()
        assertThat(paragraphs[0].id).isEqualTo(p.id)
        assertThat(paragraphs[0].format).isEqualTo(host)
        assertThat(paragraphs[1].format).isEqualTo(expectedBlock)
        assertThat(paragraphs[1].runs.single().formula).isEqualTo(blockPiece)
        assertThat(paragraphs[1].runs.single().format).isEqualTo(plain)
        assertThat(paragraphs[2].format).isEqualTo(host)
        assertThat(paragraphs[2].id).isNotEqualTo(p.id)
        assertThat(result.cursor).isEqualTo(Cursor(paragraphs[1].id, 1, CursorAffinity.Upstream))
        assertThat(result.selection).isEqualTo(Selection.collapsed(result.cursor))
    }

    @Test
    fun `문단 머리에 넣으면 그 문단 앞 · 끝에 넣으면 그 문단 뒤에 둔다`() {
        val p = paragraph(text("abcd"))

        val headResult = insert(documentOf(p), Cursor(p.id, 0))
        val atHead = headResult.document.paragraphs()
        assertThat(atHead.map { it.shape() })
            .containsExactly(listOf(FC to FormulaDisplay.BLOCK), listOf("abcd" to null)).inOrder()
        assertThat(atHead[1]).isSameInstanceAs(p)
        assertThat(atHead[0].format).isEqualTo(expectedBlock)
        assertThat(headResult.cursor).isEqualTo(Cursor(atHead[0].id, 1, CursorAffinity.Upstream))

        val endResult = insert(documentOf(p), Cursor(p.id, 4))
        val atEnd = endResult.document.paragraphs()
        assertThat(atEnd.map { it.shape() })
            .containsExactly(listOf("abcd" to null), listOf(FC to FormulaDisplay.BLOCK)).inOrder()
        assertThat(atEnd[0]).isSameInstanceAs(p)
        assertThat(atEnd[1].format).isEqualTo(expectedBlock)
        assertThat(endResult.cursor).isEqualTo(Cursor(atEnd[1].id, 1, CursorAffinity.Upstream))
    }

    @Test
    fun `빈 문단에 넣으면 그 문단이 블록 수식 문단이 된다`() {
        val p = paragraph(text(""))

        val result = insert(documentOf(p), Cursor(p.id, 0))

        val single = result.document.paragraphs().single()
        assertThat(single.id).isEqualTo(p.id)
        assertThat(single.shape()).containsExactly(FC to FormulaDisplay.BLOCK)
        assertThat(single.format).isEqualTo(expectedBlock)
        assertThat(result.cursor).isEqualTo(Cursor(p.id, 1, CursorAffinity.Upstream))
    }

    @Test
    fun `블록 수식 문단의 수식 앞 · 뒤에 넣으면 새 블록 수식 문단이 그 앞 · 뒤에 놓인다`() {
        val b = blockParagraph()

        val before = insert(documentOf(b), Cursor(b.id, 0)).document.paragraphs()
        assertThat(before.map { it.runs.single().formula?.source }).containsExactly("sum_(i=1)^n i", "y").inOrder()
        assertThat(before[1]).isSameInstanceAs(b)

        val after = insert(documentOf(b), Cursor(b.id, 1)).document.paragraphs()
        assertThat(after.map { it.runs.single().formula?.source }).containsExactly("y", "sum_(i=1)^n i").inOrder()
        assertThat(after[0]).isSameInstanceAs(b)
        assertThat(after[1].format).isEqualTo(expectedBlock)
    }

    @Test
    fun `선택 위에 넣으면 선택을 지운 자리에 블록 수식 문단을 둔다`() {
        val p = paragraph(text("abcd"))
        val selection = Selection(Cursor(p.id, 1), Cursor(p.id, 3))

        val result = insert(documentOf(p), selection.focus, selection)

        val paragraphs = result.document.paragraphs()
        assertThat(paragraphs.map { it.shape() }).containsExactly(
            listOf("a" to null),
            listOf(FC to FormulaDisplay.BLOCK),
            listOf("d" to null),
        ).inOrder()
        assertThat(result.cursor).isEqualTo(Cursor(paragraphs[1].id, 1, CursorAffinity.Upstream))
    }

    // ── 수식 내용 교체 ─────────────────────────────────────────────────────────────────────────

    /**
     * 표시 형식이 다른 조각은 NoOp 이 아니라 전환이다(ADR-0289). 이웃이 없는 블록 수식 문단은 기본 문단 서식의 보통 문단이
     * 되어 인라인 수식 하나를 담는다.
     */
    @Test
    fun `블록 수식 자리에 인라인 조각을 주면 인라인 수식 하나 든 보통 문단으로 전환한다`() {
        val b = blockParagraph()
        val cursor = Cursor(b.id, 0)
        val inlinePiece = FormulaPiece("z", FormulaDisplay.INLINE, null)

        val result = engine().execute(
            documentOf(b), cursor, Selection.collapsed(cursor), EditorCommand.ReplaceFormula(b.id, 0, inlinePiece)
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        val converted = result.document.paragraphs().single()
        assertThat(converted.id).isEqualTo(b.id)
        assertThat(converted.format).isEqualTo(ParagraphFormat())
        assertThat(converted.runs.map { it.text to it.formula }).containsExactly(FC to inlinePiece)
        assertThat(result.cursor).isEqualTo(Cursor(b.id, 1, CursorAffinity.Upstream))
    }

    @Test
    fun `블록 수식 자리에 블록 조각을 주면 소스를 바꾸고 id · 서식은 그대로다`() {
        val b = blockParagraph()
        val cursor = Cursor(b.id, 1)
        val newPiece = FormulaPiece("frac(a, b)", FormulaDisplay.BLOCK, null)

        val result = engine().execute(
            documentOf(b), cursor, Selection.collapsed(cursor), EditorCommand.ReplaceFormula(b.id, 0, newPiece)
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        val replaced = result.document.paragraphs().single()
        assertThat(replaced.id).isEqualTo(b.id)
        assertThat(replaced.format).isEqualTo(expectedBlock)
        assertThat(replaced.runs.single().id).isEqualTo(b.runs.single().id)
        assertThat(replaced.runs.single().formula).isEqualTo(newPiece)
        assertThat(result.cursor).isEqualTo(cursor)
    }

    private companion object {
        val FC: String = Run.FORMULA_CHAR.toString()
    }
}
