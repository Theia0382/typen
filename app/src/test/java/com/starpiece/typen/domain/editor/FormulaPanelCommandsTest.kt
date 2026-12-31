package com.starpiece.typen.domain.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.formula.FormulaDisplay
import com.starpiece.typen.core.document.geometry.PointEMU
import com.starpiece.typen.core.document.geometry.RectEMU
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
import com.starpiece.typen.core.layout.model.SelectionFragment
import com.starpiece.typen.core.layout.model.TextHitResult
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import org.junit.Test
import com.starpiece.typen.core.layout.DefaultElementPageTranslation

/**
 * 수식 편집 패널이 쓰는 편집 엔진 명령 · 질의 — `ReplaceFormula` 의 표시 형식 전환(ADR-0289 · editor Spec §35.1),
 * `RemoveFormula`, 지점 아래 수식(`formulaAt` — ADR-0290).
 *
 * 문단은 Run 열 `(텍스트, 표시 형식 — 텍스트면 null)` 리터럴로, 서식은 손으로 적은 리터럴로 단언한다.
 */
class FormulaPanelCommandsTest {

    private val plain = TextFormat(fontSize = 22)
    private val bold = TextFormat(fontSize = 22, bold = true)

    /** 넣는 자리 문단 서식 — 왼쪽 정렬 · 줄 간격 1.5 · 첫 줄 들여쓰기 0.25 inch. */
    private val host = ParagraphFormat(alignment = TextAlignment.LEFT, firstLineIndent = 228_600L, lineSpacing = 1.5f)

    /** 블록 수식 문단의 기대 서식 — 넣는 자리 서식에서 정렬 가운데 · 첫 줄 들여쓰기 0. */
    private val expectedBlock = ParagraphFormat(alignment = TextAlignment.CENTER, firstLineIndent = 0L, lineSpacing = 1.5f)

    private val inlinePiece = FormulaPiece("x", FormulaDisplay.INLINE, null)
    private val blockPiece = FormulaPiece("x", FormulaDisplay.BLOCK, null)

    private fun text(value: String) = Run(RunId.generate(), value, plain, null)

    private fun inline(format: TextFormat = plain) = Run(RunId.generate(), FC, format, inlinePiece)

    private fun paragraph(vararg runs: Run, format: ParagraphFormat = host) = Paragraph(ParagraphId.generate(), format, runs.toList())

    private fun blockParagraph(format: TextFormat = plain) =
        Paragraph(ParagraphId.generate(), expectedBlock, listOf(Run(RunId.generate(), FC, format, blockPiece)))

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

    /** Run 열의 관측 형상 — (텍스트, 표시 형식). */
    private fun Paragraph.shape() = runs.map { it.text to it.formula?.display }

    private fun engine(layout: StubLayoutEngine = StubLayoutEngine()) =
        EditorEngineImpl(layoutEngine = layout, undoStack = DefaultUndoStack(), pageTranslation = DefaultElementPageTranslation())

    private fun replace(document: Document, target: Paragraph, offset: Int, piece: FormulaPiece, engine: EditorEngine = engine()): EditorResult {
        val cursor = Cursor(target.id, 0)
        return engine.execute(document, cursor, Selection.collapsed(cursor), EditorCommand.ReplaceFormula(target.id, offset, piece))
    }

    // ── ReplaceFormula 의 표시 형식 전환 ─────────────────────────────────────────────────────

    @Test
    fun `문단 중간 인라인 수식을 블록으로 바꾸면 그 자리에서 문단을 나눠 블록 수식 문단이 든다`() {
        val p = paragraph(text("ab"), inline(bold), text("cd"))

        val result = replace(documentOf(p), p, 2, blockPiece)

        val paragraphs = result.document.paragraphs()
        assertThat(paragraphs.map { it.shape() }).containsExactly(
            listOf("ab" to null),
            listOf(FC to FormulaDisplay.BLOCK),
            listOf("cd" to null),
        ).inOrder()
        assertThat(paragraphs[0].id).isEqualTo(p.id)
        assertThat(paragraphs[1].format).isEqualTo(expectedBlock)
        assertThat(paragraphs[1].runs.single().format).isEqualTo(bold)
        assertThat(result.cursor).isEqualTo(Cursor(paragraphs[1].id, 1, CursorAffinity.Upstream))
        assertThat(result.selection).isEqualTo(Selection.collapsed(result.cursor))
    }

    @Test
    fun `문단 머리 · 끝 인라인 수식을 블록으로 바꾸면 그 앞 · 뒤에 블록 수식 문단이 든다`() {
        val head = paragraph(inline(), text("cd"))
        val atHead = replace(documentOf(head), head, 0, blockPiece).document.paragraphs()
        assertThat(atHead.map { it.shape() }).containsExactly(listOf(FC to FormulaDisplay.BLOCK), listOf("cd" to null)).inOrder()

        val tail = paragraph(text("ab"), inline())
        val atTail = replace(documentOf(tail), tail, 2, blockPiece).document.paragraphs()
        assertThat(atTail.map { it.shape() }).containsExactly(listOf("ab" to null), listOf(FC to FormulaDisplay.BLOCK)).inOrder()
    }

    @Test
    fun `인라인 수식 하나뿐인 문단을 블록으로 바꾸면 그 문단이 블록 수식 문단이 된다`() {
        val p = paragraph(inline())

        val result = replace(documentOf(p), p, 0, blockPiece)

        val only = result.document.paragraphs().single()
        assertThat(only.id).isEqualTo(p.id)
        assertThat(only.shape()).containsExactly(FC to FormulaDisplay.BLOCK)
        assertThat(only.format).isEqualTo(expectedBlock)
        assertThat(result.cursor).isEqualTo(Cursor(p.id, 1, CursorAffinity.Upstream))
    }

    @Test
    fun `블록 수식을 인라인으로 바꾸면 그 문단이 이웃 서식의 보통 문단이 되어 인라인 수식 하나가 든다`() {
        val before = paragraph(text("ab"))
        val block = blockParagraph(bold)
        val after = paragraph(text("cd"), format = ParagraphFormat())

        val result = replace(documentOf(before, block, after), block, 0, inlinePiece)

        val paragraphs = result.document.paragraphs()
        assertThat(paragraphs.map { it.shape() }).containsExactly(
            listOf("ab" to null),
            listOf(FC to FormulaDisplay.INLINE),
            listOf("cd" to null),
        ).inOrder()
        // 이웃 서식 — 앞쪽으로 가장 가까운 블록이 아닌 문단(host)의 서식
        assertThat(paragraphs[1].id).isEqualTo(block.id)
        assertThat(paragraphs[1].format).isEqualTo(host)
        assertThat(paragraphs[1].runs.single().format).isEqualTo(bold)
        assertThat(result.cursor).isEqualTo(Cursor(block.id, 1, CursorAffinity.Upstream))
    }

    @Test
    fun `대조 — 같은 표시 형식 교체는 Run id · 서식 · 커서를 그대로 두고 조각만 바꾼다`() {
        val formulaRun = inline(bold)
        val p = paragraph(text("ab"), formulaRun)
        val newPiece = FormulaPiece("y", FormulaDisplay.INLINE, null)

        val result = replace(documentOf(p), p, 2, newPiece)

        val run = result.document.paragraphs().single().runs[1]
        assertThat(run.id).isEqualTo(formulaRun.id)
        assertThat(run.format).isEqualTo(bold)
        assertThat(run.formula).isEqualTo(newPiece)
        assertThat(result.cursor).isEqualTo(Cursor(p.id, 0))
    }

    @Test
    fun `전환은 Undo 1 회로 원래 문서가 된다`() {
        val p = paragraph(text("ab"), inline(), text("cd"))
        val document = documentOf(p)
        val engine = engine()

        val converted = replace(document, p, 2, blockPiece, engine)
        assertThat(converted.document.paragraphs().map { it.shape() }).containsExactly(
            listOf("ab" to null),
            listOf(FC to FormulaDisplay.BLOCK),
            listOf("cd" to null),
        ).inOrder()
        val undone = engine.execute(converted.document, converted.cursor, converted.selection, EditorCommand.Undo)

        assertThat(undone.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(undone.document.paragraphs().map { it.shape() })
            .containsExactly(listOf("ab" to null, FC to FormulaDisplay.INLINE, "cd" to null))
    }

    // ── RemoveFormula ────────────────────────────────────────────────────────────────────────

    @Test
    fun `RemoveFormula 는 인라인 수식 1 자를 지우고 커서를 지운 자리에 둔다`() {
        val p = paragraph(text("ab"), inline(), text("cd"))
        val cursor = Cursor(p.id, 4)

        val result = engine().execute(documentOf(p), cursor, Selection.collapsed(cursor), EditorCommand.RemoveFormula(p.id, 2))

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.document.paragraphs().single().runs.joinToString("") { it.text }).isEqualTo("abcd")
        assertThat(result.document.paragraphs().single().runs.none { it.isFormula }).isTrue()
        assertThat(result.cursor).isEqualTo(Cursor(p.id, 2, CursorAffinity.Downstream))
    }

    @Test
    fun `RemoveFormula 는 블록 수식 문단을 이웃 서식의 빈 문단으로 만든다`() {
        val before = paragraph(text("ab"))
        val block = blockParagraph()

        val cursor = Cursor(before.id, 0)
        val result = engine().execute(documentOf(before, block), cursor, Selection.collapsed(cursor), EditorCommand.RemoveFormula(block.id, 0))

        val emptied = result.document.paragraphs()[1]
        assertThat(emptied.id).isEqualTo(block.id)
        assertThat(emptied.runs.none { it.isFormula }).isTrue()
        assertThat(emptied.runs.sumOf { it.text.length }).isEqualTo(0)
        assertThat(emptied.format).isEqualTo(host)
        assertThat(result.cursor).isEqualTo(Cursor(block.id, 0, CursorAffinity.Downstream))
    }

    @Test
    fun `RemoveFormula 는 텍스트 자리에서 NoOp 이고 문서를 바꾸지 않는다`() {
        val p = paragraph(text("ab"), inline())
        val document = documentOf(p)
        val cursor = Cursor(p.id, 0)

        val result = engine().execute(document, cursor, Selection.collapsed(cursor), EditorCommand.RemoveFormula(p.id, 1))

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.NoOp(REMOVE_FORMULA_NOT_FORMULA_REASON))
        assertThat(result.document).isSameInstanceAs(document)
    }

    // ── formulaAt ────────────────────────────────────────────────────────────────────────────

    /** 글자 offset k 의 box 를 x 구간 `[k × 100, (k + 1) × 100)` 로 두는 스텁 — 지점 x 가 어느 글자 box 에 드는지 정한다. */
    private fun perCharBoxes(pageId: PageId, hitOffset: Int, paragraphId: ParagraphId) = StubLayoutEngine().apply {
        stubTextHitResult = TextHitResult(paragraphId, 0, 0, 0, hitOffset)
        stubSelectionBoundsFor = { start, _ -> listOf(SelectionFragment(pageId, listOf(RectEMU(start * 100L, 0, (start + 1) * 100L, 100)))) }
    }

    @Test
    fun `지점이 수식 box 안이면 formulaAt 은 그 수식 자리를 낸다`() {
        val p = paragraph(text("ab"), inline(), text("cd"))
        val document = documentOf(p)
        val pageId = document.pages.first().id

        // hit 가 수식 앞(offset 2)에 붙고 지점 x = 250 은 글자 2(수식) box 안
        val before = engine(perCharBoxes(pageId, 2, p.id)).formulaAt(document, pageId, PointEMU(250, 50))
        // hit 가 수식 폭 절반 뒤(offset 3)에 붙었어도 지점 x = 280 은 수식 box 안
        val after = engine(perCharBoxes(pageId, 3, p.id)).formulaAt(document, pageId, PointEMU(280, 50))

        assertThat(before).isEqualTo(FormulaTarget(p.id, 2))
        assertThat(after).isEqualTo(FormulaTarget(p.id, 2))
    }

    @Test
    fun `지점이 텍스트 글자 위이거나 글자 밖이면 formulaAt 은 null 이다`() {
        val p = paragraph(text("ab"), inline(), text("cd"))
        val document = documentOf(p)
        val pageId = document.pages.first().id

        val onText = engine(perCharBoxes(pageId, 3, p.id)).formulaAt(document, pageId, PointEMU(350, 50))
        val outside = engine(perCharBoxes(pageId, 5, p.id)).formulaAt(document, pageId, PointEMU(900, 50))

        assertThat(onText).isNull()
        assertThat(outside).isNull()
    }

    @Test
    fun `문단 끝 수식의 box 오른쪽 여백은 hit 가 수식 뒤에 붙어도 formulaAt 이 null 이다`() {
        val p = paragraph(text("ab"), inline())
        val document = documentOf(p)
        val pageId = document.pages.first().id
        // 글자는 0 ~ 2(수식) 세 개 — 문단 끝 offset 3 에는 글자 box 가 없다
        val layout = StubLayoutEngine().apply {
            stubTextHitResult = TextHitResult(p.id, 0, 0, 0, 3)
            stubSelectionBoundsFor = { start, _ ->
                if (start < 3) listOf(SelectionFragment(pageId, listOf(RectEMU(start * 100L, 0, (start + 1) * 100L, 100)))) else emptyList()
            }
        }

        // x = 350 은 수식 box [200, 300) 오른쪽 — 수식 옆 여백
        assertThat(engine(layout).formulaAt(document, pageId, PointEMU(350, 50))).isNull()
        // 대조 — 같은 hit 에서 x = 280 은 수식 box 안
        assertThat(engine(layout).formulaAt(document, pageId, PointEMU(280, 50))).isEqualTo(FormulaTarget(p.id, 2))
    }

    @Test
    fun `대조 — 단위 선택은 formulaAt 이 수식을 내는 같은 지점에서 그 수식 하나를 고른다`() {
        val p = paragraph(text("ab"), inline(), text("cd"))
        val document = documentOf(p)
        val pageId = document.pages.first().id
        val cursor = Cursor(p.id, 0)

        val result = engine(perCharBoxes(pageId, 3, p.id))
            .execute(document, cursor, Selection.collapsed(cursor), EditorCommand.SelectWordAt(pageId, PointEMU(280, 50)))

        assertThat(result.selection).isEqualTo(Selection(Cursor(p.id, 2), Cursor(p.id, 3)))
    }

    private companion object {
        val FC: String = Run.FORMULA_CHAR.toString()
    }
}
