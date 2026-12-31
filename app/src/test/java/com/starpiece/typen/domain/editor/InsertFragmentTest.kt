package com.starpiece.typen.domain.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.formula.FormulaDisplay
import com.starpiece.typen.core.document.fragment.FlowFragment
import com.starpiece.typen.core.document.fragment.FragmentParagraph
import com.starpiece.typen.core.document.fragment.FragmentPiece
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
 * 흐름 조각 넣기 [EditorCommand.InsertFragment] — 붙여넣기의 문단 배치 · 서식 · 되돌리기 단위(editor Spec §37).
 *
 * 문단은 Run 열 `(텍스트, 표시 형식 — 텍스트면 null)` 리터럴로, 서식은 손으로 적은 리터럴로 단언한다. 문단 배치의 기대는 "조각
 * 문단마다 한 줄인 평문 붙여넣기" 이고 블록 수식 문단은 혼자 한 문단이다.
 */
class InsertFragmentTest {

    private val plain = TextFormat(fontSize = 22)
    private val bold = TextFormat(fontSize = 22, bold = true)
    private val big = TextFormat(fontSize = 40)
    private val host = ParagraphFormat(alignment = TextAlignment.LEFT, lineSpacing = 1.5f)
    private val blockFormat = ParagraphFormat(alignment = TextAlignment.CENTER, firstLineIndent = 0L, lineSpacing = 1.5f)

    private val alpha = FormulaPiece("x^2", FormulaDisplay.INLINE, null)
    private val beta = FormulaPiece("sum_(i=1)^n i", FormulaDisplay.BLOCK, null)

    private fun text(value: String, format: TextFormat = plain) = Run(RunId.generate(), value, format, null)
    private fun paragraph(vararg runs: Run) = Paragraph(ParagraphId.generate(), host, runs.toList())
    private fun blockParagraph() = Paragraph(ParagraphId.generate(), blockFormat, listOf(Run(RunId.generate(), FC, big, beta)))

    private fun inline(vararg pieces: FragmentPiece) = FragmentParagraph.Inline(pieces.toList())
    private fun t(value: String) = FragmentPiece.Text(value)
    private fun fragmentOf(vararg paragraphs: FragmentParagraph) = FlowFragment(paragraphs.toList())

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

    private fun paste(
        document: Document,
        cursor: Cursor,
        fragment: FlowFragment,
        selection: Selection = Selection.collapsed(cursor),
        overrideFormat: TextFormat? = null,
        engine: EditorEngineImpl = engine(),
    ) = engine.execute(document, cursor, selection, EditorCommand.InsertFragment(fragment, overrideFormat))

    // ── 문단 배치 ───────────────────────────────────────────────────────────────────────────────

    @Test
    fun `줄 · 블록 · 줄 조각은 앞줄을 커서 앞에 잇고 끝줄을 커서 뒤 텍스트 앞에 잇는다`() {
        val p = paragraph(text("XYZ"))

        val result = paste(documentOf(p), Cursor(p.id, 2), fragmentOf(inline(t("ab")), FragmentParagraph.BlockFormula(beta, big), inline(t("cd"))))

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        val paragraphs = result.document.paragraphs()
        assertThat(paragraphs.map { it.shape() }).containsExactly(
            listOf("XYab" to null),
            listOf(FC to FormulaDisplay.BLOCK),
            listOf("cdZ" to null),
        ).inOrder()
        assertThat(paragraphs[0].id).isEqualTo(p.id)
        assertThat(paragraphs[1].format).isEqualTo(blockFormat)
        assertThat(paragraphs[1].runs.single().formula).isEqualTo(beta)
        assertThat(paragraphs[1].runs.single().format).isEqualTo(big)
        assertThat(result.cursor.paragraphId).isEqualTo(paragraphs[2].id)
        assertThat(result.cursor.charOffset).isEqualTo(2)
        assertThat(result.selection.isCollapsed).isTrue()
    }

    @Test
    fun `블록 하나뿐인 조각은 수식 넣기의 블록 자리 규칙과 같다 — 가운데는 나누고 커서는 블록 뒤`() {
        val p = paragraph(text("XYZ"))

        val result = paste(documentOf(p), Cursor(p.id, 2), fragmentOf(FragmentParagraph.BlockFormula(beta, big)))

        val paragraphs = result.document.paragraphs()
        assertThat(paragraphs.map { it.shape() }).containsExactly(
            listOf("XY" to null),
            listOf(FC to FormulaDisplay.BLOCK),
            listOf("Z" to null),
        ).inOrder()
        assertThat(result.cursor).isEqualTo(Cursor(paragraphs[1].id, 1, CursorAffinity.Upstream))
    }

    @Test
    fun `빈 문단에 블록 하나를 넣으면 그 문단이 블록 수식 문단이 된다`() {
        val p = Paragraph(ParagraphId.generate(), host, listOf(text("")))

        val result = paste(documentOf(p), Cursor(p.id, 0), fragmentOf(FragmentParagraph.BlockFormula(beta, big)))

        val paragraphs = result.document.paragraphs()
        assertThat(paragraphs.map { it.shape() }).containsExactly(listOf(FC to FormulaDisplay.BLOCK))
        assertThat(paragraphs.single().id).isEqualTo(p.id)
    }

    @Test
    fun `빈 줄 다음 블록은 빈 줄을 남긴다 — 평문 붙여넣기의 줄 구조와 같다`() {
        val p = paragraph(text("Z"))

        val result = paste(documentOf(p), Cursor(p.id, 0), fragmentOf(inline(), FragmentParagraph.BlockFormula(beta, big), inline()))

        assertThat(result.document.paragraphs().map { it.shape() }).containsExactly(
            listOf("" to null),
            listOf(FC to FormulaDisplay.BLOCK),
            listOf("Z" to null),
        ).inOrder()
    }

    @Test
    fun `문단 끝에서 블록 뒤 빈 줄로 끝나는 조각은 블록 뒤에 빈 문단을 둔다`() {
        val p = paragraph(text("XY"))

        val result = paste(documentOf(p), Cursor(p.id, 2), fragmentOf(FragmentParagraph.BlockFormula(beta, big), inline()))

        val paragraphs = result.document.paragraphs()
        assertThat(paragraphs.map { it.shape() }).containsExactly(
            listOf("XY" to null),
            listOf(FC to FormulaDisplay.BLOCK),
            listOf("" to null),
        ).inOrder()
        assertThat(result.cursor.paragraphId).isEqualTo(paragraphs[2].id)
        assertThat(paragraphs[2].runs.single().format).isEqualTo(plain)
    }

    @Test
    fun `블록 둘이 이어지면 블록 수식 문단 둘이다`() {
        val p = paragraph(text("XY"))

        val result = paste(
            documentOf(p),
            Cursor(p.id, 2),
            fragmentOf(FragmentParagraph.BlockFormula(beta, big), FragmentParagraph.BlockFormula(beta, plain))
        )

        assertThat(result.document.paragraphs().map { it.shape() }).containsExactly(
            listOf("XY" to null),
            listOf(FC to FormulaDisplay.BLOCK),
            listOf(FC to FormulaDisplay.BLOCK),
        ).inOrder()
    }

    @Test
    fun `블록 둘 뒤의 끝줄은 커서 뒤 텍스트 앞에 잇는다`() {
        val p = paragraph(text("XYZ"))

        val result = paste(
            documentOf(p),
            Cursor(p.id, 2),
            fragmentOf(FragmentParagraph.BlockFormula(beta, big), FragmentParagraph.BlockFormula(beta, plain), inline(t("k")))
        )

        val paragraphs = result.document.paragraphs()
        assertThat(paragraphs.map { it.shape() }).containsExactly(
            listOf("XY" to null),
            listOf(FC to FormulaDisplay.BLOCK),
            listOf(FC to FormulaDisplay.BLOCK),
            listOf("kZ" to null),
        ).inOrder()
        assertThat(result.cursor.paragraphId).isEqualTo(paragraphs[3].id)
        assertThat(result.cursor.charOffset).isEqualTo(1)
    }

    @Test
    fun `블록 둘 뒤의 끝줄은 커서 뒤 텍스트가 없으면 블록 뒤 새 문단이다`() {
        val p = paragraph(text("XY"))

        val result = paste(
            documentOf(p),
            Cursor(p.id, 2),
            fragmentOf(FragmentParagraph.BlockFormula(beta, big), FragmentParagraph.BlockFormula(beta, plain), inline(t("k")))
        )

        val paragraphs = result.document.paragraphs()
        assertThat(paragraphs.map { it.shape() }).containsExactly(
            listOf("XY" to null),
            listOf(FC to FormulaDisplay.BLOCK),
            listOf(FC to FormulaDisplay.BLOCK),
            listOf("k" to null),
        ).inOrder()
        assertThat(result.cursor.paragraphId).isEqualTo(paragraphs[3].id)
        assertThat(result.cursor.charOffset).isEqualTo(1)
    }

    @Test
    fun `커서가 블록 수식 문단 안이면 이웃 새 문단에 넣는다`() {
        val block = blockParagraph()

        val result = paste(documentOf(block), Cursor(block.id, 1), fragmentOf(inline(t("k"))))

        assertThat(result.document.paragraphs().map { it.shape() }).containsExactly(
            listOf(FC to FormulaDisplay.BLOCK),
            listOf("k" to null),
        ).inOrder()
    }

    @Test
    fun `빈 줄 하나뿐인 조각은 문서를 바꾸지 않는다`() {
        val p = paragraph(text("XY"))
        val document = documentOf(p)

        val result = paste(document, Cursor(p.id, 1), fragmentOf(inline()))

        assertThat(result.outcome).isInstanceOf(ExecutionOutcome.NoOp::class.java)
        assertThat(result.document).isSameInstanceAs(document)
    }

    // ── 서식 ────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `수식은 조각의 자기 서식이고 뒤 텍스트는 접합점 서식이다`() {
        val p = paragraph(text("ab"))

        val result = paste(documentOf(p), Cursor(p.id, 2), fragmentOf(inline(FragmentPiece.Formula(alpha, big), t("k"))))

        val runs = result.document.paragraphs().single().runs
        assertThat(runs.map { it.text to it.format }).containsExactly(
            "ab" to plain,
            FC to big,
            "k" to plain,
        ).inOrder()
        assertThat(runs[1].formula).isEqualTo(alpha)
    }

    @Test
    fun `대기 서식은 텍스트에만 쓰이고 수식은 자기 서식이다`() {
        val p = paragraph(text("ab"))

        val result = paste(
            documentOf(p),
            Cursor(p.id, 2),
            fragmentOf(inline(FragmentPiece.Formula(alpha, big), t("k"))),
            overrideFormat = bold
        )

        assertThat(result.document.paragraphs().single().runs.map { it.text to it.format }).containsExactly(
            "ab" to plain,
            FC to big,
            "k" to bold,
        ).inOrder()
    }

    @Test
    fun `범위를 대체하면 텍스트는 지우기 전 범위 첫 글자 서식이다 — 텍스트 붙여넣기와 같다`() {
        val p = paragraph(text("ab", bold), text("cd", plain))
        val selection = Selection(Cursor(p.id, 2), Cursor(p.id, 4))

        val fragmentResult = paste(documentOf(p), selection.focus, fragmentOf(inline(t("x"), FragmentPiece.Formula(alpha, big))), selection)
        val textResult = engine().execute(documentOf(p), selection.focus, selection, EditorCommand.InsertText("x"))

        assertThat(fragmentResult.document.paragraphs().single().runs.map { it.text to it.format }).containsExactly(
            "ab" to bold,
            "x" to plain,
            FC to big,
        ).inOrder()
        assertThat(textResult.document.paragraphs().single().runs.map { it.text to it.format }).containsExactly(
            "ab" to bold,
            "x" to plain,
        ).inOrder()
    }

    // ── 왕복 · 되돌리기 ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `블록을 걸친 범위를 잘라 같은 자리에 붙이면 구조가 돌아온다`() {
        val first = paragraph(text("XYab"))
        val block = blockParagraph()
        val last = paragraph(text("cdZ"))
        val engine = engine()
        val selection = Selection(Cursor(first.id, 2), Cursor(last.id, 2))
        val document = documentOf(first, block, last)

        val fragment = engine.extractSelectedFragment(document, selection)!!
        val cut = engine.execute(document, selection.focus, selection, EditorCommand.DeleteSelection)
        val pasted = paste(cut.document, cut.cursor, fragment, engine = engine)

        val paragraphs = pasted.document.paragraphs()
        assertThat(paragraphs.map { it.shape() }).containsExactly(
            listOf("XYab" to null),
            listOf(FC to FormulaDisplay.BLOCK),
            listOf("cdZ" to null),
        ).inOrder()
        assertThat(paragraphs[1].runs.single().formula).isEqualTo(beta)
        assertThat(paragraphs[1].runs.single().format).isEqualTo(big)
    }

    @Test
    fun `붙여넣기 한 번은 되돌리기 한 번으로 돌아간다`() {
        val p = paragraph(text("XYZ"))
        val engine = engine()
        val document = documentOf(p)

        val pasted = paste(document, Cursor(p.id, 2), fragmentOf(inline(t("ab")), FragmentParagraph.BlockFormula(beta, big), inline(t("cd"))), engine = engine)
        val undone = engine.execute(pasted.document, pasted.cursor, pasted.selection, EditorCommand.Undo)

        assertThat(undone.document.paragraphs().map { it.shape() }).containsExactly(listOf("XYZ" to null))
        assertThat(engine.canUndo).isFalse()
    }

    companion object {
        val FC: String = Run.FORMULA_CHAR.toString()
    }
}
