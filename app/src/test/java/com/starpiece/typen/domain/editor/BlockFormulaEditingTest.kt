package com.starpiece.typen.domain.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.formula.FormulaDisplay
import com.starpiece.typen.core.document.formula.FormulaLayout
import com.starpiece.typen.core.document.formula.FormulaLayoutKey
import com.starpiece.typen.core.document.formula.FormulaRequest
import com.starpiece.typen.core.document.formula.FormulaTypesetResult
import com.starpiece.typen.core.document.formula.FormulaTypesetter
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
import com.starpiece.typen.domain.editor.engine.FlowCharSpan
import com.starpiece.typen.domain.editor.engine.deleteFlowCharRange
import com.starpiece.typen.domain.editor.engine.remapCursorAfterFlowRangeDeletion
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import org.junit.Test
import com.starpiece.typen.core.layout.DefaultElementPageTranslation

/**
 * 블록 수식 문단 위의 편집 규칙 — 안의 입력 보내기 · 문단 나누기 · 한 글자 삭제 · 경계 병합 · 범위 접합(editor Spec §36 ·
 * ADR-0288).
 *
 * 기본 문서는 `[F15 "앞", 블록 수식 문단, F15 "뒤"]` 이다(F15 = 왼쪽 정렬 · 줄 간격 1.5, 블록 문단 서식 = 가운데 · 1.5).
 * 문단은 Run 열 `(텍스트, 표시 형식 — 텍스트면 null)` 리터럴로, 서식 · id · 커서는 손으로 적은 리터럴로 단언한다.
 */
class BlockFormulaEditingTest {

    private val plain = TextFormat(fontSize = 22)
    private val bold = TextFormat(fontSize = 22, bold = true)

    /** 본문 문단 서식 — 왼쪽 정렬 · 줄 간격 1.5. */
    private val f15 = ParagraphFormat(alignment = TextAlignment.LEFT, lineSpacing = 1.5f)

    /** 블록 수식 문단 서식 — 가운데 · 줄 간격 1.5. */
    private val fb15 = ParagraphFormat(alignment = TextAlignment.CENTER, lineSpacing = 1.5f)

    /** 이웃 탐색 방향을 가르는 다른 본문 서식 — 오른쪽 정렬 · 줄 간격 2.0. */
    private val other = ParagraphFormat(alignment = TextAlignment.RIGHT, lineSpacing = 2.0f)

    private fun text(value: String, format: TextFormat = plain) = Run(RunId.generate(), value, format, null)

    private fun paragraph(value: String, format: ParagraphFormat = f15) =
        Paragraph(ParagraphId.generate(), format, listOf(text(value)))

    private fun block(source: String = "x") = Paragraph(
        ParagraphId.generate(),
        fb15,
        listOf(Run(RunId.generate(), FC, plain, FormulaPiece(source, FormulaDisplay.BLOCK, null)))
    )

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

    private fun Document.shapes() = paragraphs().map { it.shape() }

    private fun engine() = EditorEngineImpl(layoutEngine = StubLayoutEngine(), undoStack = DefaultUndoStack(), pageTranslation = DefaultElementPageTranslation())

    private fun run(document: Document, cursor: Cursor, command: EditorCommand) =
        engine().execute(document, cursor, Selection.collapsed(cursor), command)

    // ── 안의 입력 보내기 ───────────────────────────────────────────────────────────────────────

    @Test
    fun `수식 뒤에서 친 글자는 블록 수식 문단 뒤 새 문단으로 간다`() {
        val before = paragraph("앞")
        val b = block()
        val after = paragraph("뒤")

        val result = run(documentOf(before, b, after), Cursor(b.id, 1), EditorCommand.InsertText("z"))

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.document.shapes()).containsExactly(
            listOf("앞" to null),
            listOf(FC to FormulaDisplay.BLOCK),
            listOf("z" to null),
            listOf("뒤" to null),
        ).inOrder()
        val routed = result.document.paragraphs()[2]
        assertThat(routed.format).isEqualTo(f15)
        assertThat(routed.runs.single().format).isEqualTo(plain)
        assertThat(result.document.paragraphs()[1]).isSameInstanceAs(b)
        assertThat(result.cursor).isEqualTo(Cursor(routed.id, 1, CursorAffinity.Upstream))
    }

    @Test
    fun `보낸 글자의 서식은 수식 Run 의 서식을 잇는다`() {
        val large = TextFormat(fontSize = 30)
        val b = Paragraph(
            ParagraphId.generate(),
            fb15,
            listOf(Run(RunId.generate(), FC, large, FormulaPiece("x", FormulaDisplay.BLOCK, null)))
        )

        val after = run(documentOf(paragraph("앞"), b), Cursor(b.id, 1), EditorCommand.InsertText("z"))
        assertThat(after.document.paragraphs()[2].runs.single().format).isEqualTo(large)

        val before = run(documentOf(paragraph("앞"), b), Cursor(b.id, 0), EditorCommand.InsertText("z"))
        assertThat(before.document.paragraphs()[1].runs.single().format).isEqualTo(large)
    }

    @Test
    fun `수식 앞에서 친 글자는 블록 수식 문단 앞 새 문단으로 간다`() {
        val b = block()

        val result = run(documentOf(paragraph("앞"), b, paragraph("뒤")), Cursor(b.id, 0), EditorCommand.InsertText("z"))

        assertThat(result.document.shapes()).containsExactly(
            listOf("앞" to null),
            listOf("z" to null),
            listOf(FC to FormulaDisplay.BLOCK),
            listOf("뒤" to null),
        ).inOrder()
        assertThat(result.document.paragraphs()[1].format).isEqualTo(f15)
        assertThat(result.cursor).isEqualTo(Cursor(result.document.paragraphs()[1].id, 1, CursorAffinity.Upstream))
    }

    @Test
    fun `보낸 문단의 서식은 앞쪽이 없으면 뒤쪽 이웃 · 이웃이 없으면 기본 서식이다`() {
        val b = block()
        val fromAfter = run(documentOf(b, paragraph("뒤", other)), Cursor(b.id, 0), EditorCommand.InsertText("z"))
        assertThat(fromAfter.document.paragraphs()[0].format).isEqualTo(other)

        val lone = block()
        val alone = run(documentOf(lone), Cursor(lone.id, 1), EditorCommand.InsertText("z"))
        assertThat(alone.document.shapes()).containsExactly(listOf(FC to FormulaDisplay.BLOCK), listOf("z" to null)).inOrder()
        assertThat(alone.document.paragraphs()[1].format).isEqualTo(ParagraphFormat())
    }

    @Test
    fun `대기 서식이 있으면 보낸 글자는 그 서식이다`() {
        val b = block()

        val result = run(documentOf(paragraph("앞"), b), Cursor(b.id, 1), EditorCommand.InsertText("z", bold))

        assertThat(result.document.paragraphs()[2].runs.single().format).isEqualTo(bold)
    }

    @Test
    fun `줄바꿈이 든 평문 · 인라인 수식도 이웃 새 문단으로 간다`() {
        val b = block()
        val pasted = run(documentOf(paragraph("앞"), b, paragraph("뒤")), Cursor(b.id, 1), EditorCommand.InsertText("a\nb"))
        assertThat(pasted.document.shapes()).containsExactly(
            listOf("앞" to null),
            listOf(FC to FormulaDisplay.BLOCK),
            listOf("a" to null),
            listOf("b" to null),
            listOf("뒤" to null),
        ).inOrder()

        val b2 = block()
        val inline = FormulaPiece("y", FormulaDisplay.INLINE, null)
        val formula = run(documentOf(paragraph("앞"), b2), Cursor(b2.id, 1), EditorCommand.InsertFormula(inline, plain))
        assertThat(formula.document.shapes()).containsExactly(
            listOf("앞" to null),
            listOf(FC to FormulaDisplay.BLOCK),
            listOf(FC to FormulaDisplay.INLINE),
        ).inOrder()
        assertThat(formula.cursor).isEqualTo(Cursor(formula.document.paragraphs()[2].id, 1, CursorAffinity.Upstream))
    }

    // ── 문단 나누기 ────────────────────────────────────────────────────────────────────────────

    @Test
    fun `수식 뒤 Enter 는 뒤에 빈 문단을 만들고 그 빈 문단은 이웃 서식이다`() {
        val b = block()

        val result = run(documentOf(paragraph("앞"), b, paragraph("뒤")), Cursor(b.id, 1), EditorCommand.InsertParagraphBreak)

        assertThat(result.document.shapes()).containsExactly(
            listOf("앞" to null),
            listOf(FC to FormulaDisplay.BLOCK),
            listOf("" to null),
            listOf("뒤" to null),
        ).inOrder()
        val paragraphs = result.document.paragraphs()
        assertThat(paragraphs[1].id).isEqualTo(b.id)
        assertThat(paragraphs[1].format).isEqualTo(fb15)
        assertThat(paragraphs[2].format).isEqualTo(f15)
        assertThat(result.cursor).isEqualTo(Cursor(paragraphs[2].id, 0))
    }

    @Test
    fun `수식 앞 Enter 는 앞에 빈 문단을 만들고 커서는 수식 앞에 남는다`() {
        val b = block()

        val result = run(documentOf(paragraph("앞"), b, paragraph("뒤")), Cursor(b.id, 0), EditorCommand.InsertParagraphBreak)

        assertThat(result.document.shapes()).containsExactly(
            listOf("앞" to null),
            listOf("" to null),
            listOf(FC to FormulaDisplay.BLOCK),
            listOf("뒤" to null),
        ).inOrder()
        val paragraphs = result.document.paragraphs()
        assertThat(paragraphs[1].id).isEqualTo(b.id)
        assertThat(paragraphs[1].format).isEqualTo(f15)
        assertThat(paragraphs[2].id).isNotEqualTo(b.id)
        assertThat(paragraphs[2].format).isEqualTo(fb15)
        assertThat(result.cursor).isEqualTo(Cursor(paragraphs[2].id, 0))
    }

    @Test
    fun `대기 서식 · 선택 첫 글자 서식으로 수식 앞에서 나눠도 블록 쪽에 빈 Run 을 끼우지 않는다`() {
        val b = block()
        val pasted = run(documentOf(paragraph("앞"), b), Cursor(b.id, 0), EditorCommand.InsertText("\nz", bold))
        assertThat(pasted.document.shapes()).containsExactly(
            listOf("앞" to null),
            listOf("" to null),
            listOf("z" to null),
            listOf(FC to FormulaDisplay.BLOCK),
        ).inOrder()

        val carrier = Paragraph(ParagraphId.generate(), f15, listOf(text("", bold)))
        val b2 = block()
        val selection = Selection(Cursor(carrier.id, 0), Cursor(b2.id, 0))
        val entered = engine().execute(documentOf(carrier, b2), selection.focus, selection, EditorCommand.InsertParagraphBreak)
        assertThat(entered.document.shapes()).containsExactly(
            listOf("" to null),
            listOf(FC to FormulaDisplay.BLOCK),
        ).inOrder()
    }

    // ── 한 글자 삭제 ───────────────────────────────────────────────────────────────────────────

    @Test
    fun `수식을 한 글자로 지우면 빈 문단이 남고 그 문단은 이웃 서식이다`() {
        val b = block()
        val backspaced = run(documentOf(paragraph("앞"), b, paragraph("뒤")), Cursor(b.id, 1), EditorCommand.DeleteBackward)
        val emptied = backspaced.document.paragraphs()[1]
        assertThat(emptied.id).isEqualTo(b.id)
        assertThat(emptied.shape()).containsExactly("" to null)
        assertThat(emptied.format).isEqualTo(f15)
        assertThat(backspaced.cursor).isEqualTo(Cursor(b.id, 0))

        val b2 = block()
        val deleted = run(documentOf(paragraph("앞", other), b2, paragraph("뒤")), Cursor(b2.id, 0), EditorCommand.DeleteForward)
        val emptied2 = deleted.document.paragraphs()[1]
        assertThat(emptied2.id).isEqualTo(b2.id)
        assertThat(emptied2.shape()).containsExactly("" to null)
        assertThat(emptied2.format).isEqualTo(other)
    }

    @Test
    fun `IME 조합 교체가 수식을 덮으면 블록이 아닌 글자 문단이 되고 그 문단은 이웃 서식이다`() {
        val b = block()

        val result = run(
            documentOf(paragraph("앞"), b, paragraph("뒤")),
            Cursor(b.id, 1),
            EditorCommand.ReplaceTextBeforeCursor(removedCount = 1, text = "가", overrideFormat = null)
        )

        assertThat(result.document.shapes()).containsExactly(
            listOf("앞" to null),
            listOf("가" to null),
            listOf("뒤" to null),
        ).inOrder()
        val replaced = result.document.paragraphs()[1]
        assertThat(replaced.id).isEqualTo(b.id)
        assertThat(replaced.format).isEqualTo(f15)
    }

    // ── 경계 병합 ──────────────────────────────────────────────────────────────────────────────

    @Test
    fun `블록 수식 문단 뒤 문단 머리 Backspace 는 잇지 않고 커서만 수식 뒤로 옮긴다`() {
        val b = block()
        val after = paragraph("뒤")
        val document = documentOf(paragraph("앞"), b, after)

        val result = run(document, Cursor(after.id, 0), EditorCommand.DeleteBackward)

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.BackspaceNoOp("block-formula-boundary (caret stepped)"))
        assertThat(result.document).isSameInstanceAs(document)
        assertThat(result.cursor).isEqualTo(Cursor(b.id, 1))
        assertThat(result.selection).isEqualTo(Selection.collapsed(Cursor(b.id, 1)))
    }

    @Test
    fun `블록 수식 문단에서 바깥으로의 Backspace · Delete 와 블록 문단 쪽으로의 Delete 는 커서만 옮긴다`() {
        val before = paragraph("앞")
        val b = block()
        val after = paragraph("뒤")
        val document = documentOf(before, b, after)
        val boundary = ExecutionOutcome.BackspaceNoOp("block-formula-boundary (caret stepped)")

        val outward = run(document, Cursor(b.id, 0), EditorCommand.DeleteBackward)
        assertThat(outward.outcome).isEqualTo(boundary)
        assertThat(outward.document).isSameInstanceAs(document)
        assertThat(outward.cursor).isEqualTo(Cursor(before.id, 1))

        val forwardOut = run(document, Cursor(b.id, 1), EditorCommand.DeleteForward)
        assertThat(forwardOut.outcome).isEqualTo(boundary)
        assertThat(forwardOut.document).isSameInstanceAs(document)
        assertThat(forwardOut.cursor).isEqualTo(Cursor(after.id, 0))

        val forwardIn = run(document, Cursor(before.id, 1), EditorCommand.DeleteForward)
        assertThat(forwardIn.outcome).isEqualTo(boundary)
        assertThat(forwardIn.document).isSameInstanceAs(document)
        assertThat(forwardIn.cursor).isEqualTo(Cursor(b.id, 0))

        val b1 = block("a")
        val b2 = block("b")
        val twoBlocks = documentOf(b1, b2)
        val between = run(twoBlocks, Cursor(b2.id, 0), EditorCommand.DeleteBackward)
        assertThat(between.outcome).isEqualTo(boundary)
        assertThat(between.document).isSameInstanceAs(twoBlocks)
        assertThat(between.cursor).isEqualTo(Cursor(b1.id, 1))
    }

    @Test
    fun `블록 수식 문단 옆 빈 문단을 지우면 블록 수식 문단의 id · 서식이 남는다`() {
        val empty = paragraph("")
        val b = block()
        val backspaced = run(documentOf(empty, b), Cursor(b.id, 0), EditorCommand.DeleteBackward)
        assertThat(backspaced.outcome).isEqualTo(ExecutionOutcome.Success)
        val kept = backspaced.document.paragraphs().single()
        assertThat(kept.id).isEqualTo(b.id)
        assertThat(kept.format).isEqualTo(fb15)
        assertThat(kept.shape()).containsExactly(FC to FormulaDisplay.BLOCK)
        assertThat(backspaced.cursor).isEqualTo(Cursor(b.id, 0))

        val before = paragraph("앞")
        val empty2 = paragraph("")
        val b2 = block()
        val deleted = run(documentOf(before, empty2, b2), Cursor(empty2.id, 0), EditorCommand.DeleteForward)
        assertThat(deleted.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(deleted.document.paragraphs().map { it.id }).containsExactly(before.id, b2.id).inOrder()
        assertThat(deleted.document.paragraphs()[1].format).isEqualTo(fb15)
        assertThat(deleted.cursor).isEqualTo(Cursor(b2.id, 0))
    }

    @Test
    fun `블록 수식 문단 뒤 빈 문단을 지우면 커서는 수식 뒤다 (봉인)`() {
        val b = block()
        val empty = paragraph("")
        val backspaced = run(documentOf(b, empty), Cursor(empty.id, 0), EditorCommand.DeleteBackward)
        assertThat(backspaced.document.paragraphs().map { it.id }).containsExactly(b.id)
        assertThat(backspaced.cursor).isEqualTo(Cursor(b.id, 1))

        val b2 = block()
        val empty2 = paragraph("")
        val deleted = run(documentOf(b2, empty2), Cursor(b2.id, 1), EditorCommand.DeleteForward)
        assertThat(deleted.document.paragraphs().map { it.id }).containsExactly(b2.id)
        assertThat(deleted.document.paragraphs().single().format).isEqualTo(fb15)
        assertThat(deleted.cursor).isEqualTo(Cursor(b2.id, 1))
    }

    @Test
    fun `커서만 옮긴 Backspace 는 Undo 를 쌓지 않는다`() {
        val b = block()
        val after = paragraph("뒤")
        val engine = engine()
        val cursor = Cursor(after.id, 0)

        engine.execute(documentOf(paragraph("앞"), b, after), cursor, Selection.collapsed(cursor), EditorCommand.DeleteBackward)

        assertThat(engine.canUndo).isFalse()
    }

    // ── 범위 접합 ──────────────────────────────────────────────────────────────────────────────

    @Test
    fun `수식 뒤에서 시작한 선택을 지우면 두 문단으로 남고 커서는 뒤 잔여 머리다`() {
        val b = block()
        val tail = paragraph("뒤abcd")
        val selection = Selection(Cursor(b.id, 1), Cursor(tail.id, 3))

        val result = engine().execute(documentOf(b, tail), selection.focus, selection, EditorCommand.DeleteSelection)

        assertThat(result.document.shapes())
            .containsExactly(listOf(FC to FormulaDisplay.BLOCK), listOf("cd" to null)).inOrder()
        assertThat(result.document.paragraphs().map { it.id }).containsExactly(b.id, tail.id).inOrder()
        assertThat(result.cursor).isEqualTo(Cursor(tail.id, 0))
    }

    @Test
    fun `블록 수식 문단과 다음 문단 사이의 경계만 덮은 선택을 지우면 내용은 그대로이고 커서는 다음 문단 머리다`() {
        val b = block()
        val tail = paragraph("뒤")
        val selection = Selection(Cursor(b.id, 1), Cursor(tail.id, 0))

        val result = engine().execute(documentOf(b, tail), selection.focus, selection, EditorCommand.DeleteSelection)

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.document.shapes())
            .containsExactly(listOf(FC to FormulaDisplay.BLOCK), listOf("뒤" to null)).inOrder()
        assertThat(result.document.paragraphs().map { it.id }).containsExactly(b.id, tail.id).inOrder()
        assertThat(result.cursor).isEqualTo(Cursor(tail.id, 0))
    }

    @Test
    fun `수식 뒤에서 시작한 선택 위에서 친 글자는 뒤 잔여와 이어진다`() {
        val b = block()
        val tail = paragraph("뒤abcd")
        val selection = Selection(Cursor(b.id, 1), Cursor(tail.id, 3))

        val result = engine().execute(documentOf(b, tail), selection.focus, selection, EditorCommand.InsertText("z"))

        assertThat(result.document.shapes())
            .containsExactly(listOf(FC to FormulaDisplay.BLOCK), listOf("zcd" to null)).inOrder()
        assertThat(result.document.paragraphs()[1].id).isEqualTo(tail.id)
        assertThat(result.cursor).isEqualTo(Cursor(tail.id, 1, CursorAffinity.Upstream))
    }

    @Test
    fun `수식 앞에서 끝난 선택은 앞 잔여 끝이 접합점이고 친 글자는 앞 잔여에 이어진다`() {
        val head = paragraph("앞ab")
        val b = block()
        val selection = Selection(Cursor(head.id, 2), Cursor(b.id, 0))

        val deleted = engine().execute(documentOf(head, b), selection.focus, selection, EditorCommand.DeleteSelection)
        assertThat(deleted.document.shapes())
            .containsExactly(listOf("앞a" to null), listOf(FC to FormulaDisplay.BLOCK)).inOrder()
        val kept = deleted.document.paragraphs()[1]
        assertThat(kept.id).isEqualTo(b.id)
        assertThat(kept.format).isEqualTo(fb15)
        assertThat(kept.runs.single()).isSameInstanceAs(b.runs.single())
        assertThat(deleted.cursor).isEqualTo(Cursor(head.id, 2))

        val typed = engine().execute(documentOf(head, b), selection.focus, selection, EditorCommand.InsertText("z"))
        assertThat(typed.document.shapes())
            .containsExactly(listOf("앞az" to null), listOf(FC to FormulaDisplay.BLOCK)).inOrder()
        assertThat(typed.cursor).isEqualTo(Cursor(head.id, 3, CursorAffinity.Upstream))
    }

    @Test
    fun `앞 문단 전체부터 수식 앞까지 지우면 블록 수식 문단의 id · 서식이 남는다`() {
        val head = paragraph("앞")
        val b = block()
        val selection = Selection(Cursor(head.id, 0), Cursor(b.id, 0))

        val result = engine().execute(documentOf(head, b), selection.focus, selection, EditorCommand.DeleteSelection)

        val kept = result.document.paragraphs().single()
        assertThat(kept.id).isEqualTo(b.id)
        assertThat(kept.format).isEqualTo(fb15)
        assertThat(kept.shape()).containsExactly(FC to FormulaDisplay.BLOCK)
        assertThat(result.cursor).isEqualTo(Cursor(b.id, 0))
    }

    @Test
    fun `수식부터 지운 선택의 남은 글자 문단은 이웃 서식이다`() {
        val head = paragraph("앞", other)
        val b = block()
        val tail = paragraph("뒤xy")
        val selection = Selection(Cursor(b.id, 0), Cursor(tail.id, 1))

        val result = engine().execute(documentOf(head, b, tail), selection.focus, selection, EditorCommand.DeleteSelection)

        assertThat(result.document.shapes()).containsExactly(listOf("앞" to null), listOf("xy" to null)).inOrder()
        val joined = result.document.paragraphs()[1]
        assertThat(joined.id).isEqualTo(b.id)
        assertThat(joined.format).isEqualTo(other)
    }

    @Test
    fun `따로 둔 접합 뒤 끝 문단 뒤쪽 커서는 뒤 잔여 기준으로 옮긴다`() {
        val head = paragraph("앞ab")
        val b = block()
        val separate = listOf(head, b)
        val separateSpan = FlowCharSpan(startParaIndex = 0, startCharInPara = 2, endParaIndex = 1, endCharInPara = 0)
        val separated = deleteFlowCharRange(separate, separateSpan)

        assertThat(remapCursorAfterFlowRangeDeletion(Cursor(b.id, 1), separate, separateSpan, separated))
            .isEqualTo(Cursor(b.id, 1))
    }

    @Test
    fun `이은 접합 뒤 끝 문단 뒤쪽 커서는 접합 문단 안으로 옮긴다`() {
        val first = paragraph("앞ab")
        val second = paragraph("cdef")
        val merged = listOf(first, second)
        val mergeSpan = FlowCharSpan(startParaIndex = 0, startCharInPara = 2, endParaIndex = 1, endCharInPara = 2)
        val joined = deleteFlowCharRange(merged, mergeSpan)

        assertThat(remapCursorAfterFlowRangeDeletion(Cursor(second.id, 3), merged, mergeSpan, joined))
            .isEqualTo(Cursor(first.id, 3))
    }

    // ── 글자 크기 서식 (봉인) ───────────────────────────────────────────────────────────────────

    @Test
    fun `블록 수식의 글자 크기 서식은 블록 표시 형식으로 다시 조판하고 문단은 그 Run 하나다 (봉인)`() {
        val requests = mutableListOf<FormulaRequest>()
        val typesetter = object : FormulaTypesetter {
            override fun typeset(request: FormulaRequest): FormulaTypesetResult {
                requests += request
                return FormulaTypesetResult.Success(
                    FormulaLayout(
                        advance = 30_000L,
                        ascent = 500L,
                        descent = 100L,
                        items = emptyList(),
                        key = FormulaLayoutKey("d", request.display, request.fontSizeHalfPoints, "f", "typst 0.15.1")
                    )
                )
            }
        }
        val b = block("frac(a, b)")
        val selection = Selection(Cursor(b.id, 0), Cursor(b.id, 1))

        val result = EditorEngineImpl(layoutEngine = StubLayoutEngine(), undoStack = DefaultUndoStack(), formulaTypesetter = typesetter, pageTranslation = DefaultElementPageTranslation())
            .execute(documentOf(paragraph("앞"), b), selection.focus, selection, EditorCommand.ApplyTextFormat(TextFormatPatch(fontSize = 30)))

        assertThat(requests).containsExactly(FormulaRequest("frac(a, b)", FormulaDisplay.BLOCK, 30))
        val resized = result.document.paragraphs()[1]
        assertThat(resized.shape()).containsExactly(FC to FormulaDisplay.BLOCK)
        assertThat(resized.runs.single().format.fontSize).isEqualTo(30)
        assertThat(resized.runs.single().formula!!.layout!!.key.display).isEqualTo(FormulaDisplay.BLOCK)
    }

    private companion object {
        val FC: String = Run.FORMULA_CHAR.toString()
    }
}
