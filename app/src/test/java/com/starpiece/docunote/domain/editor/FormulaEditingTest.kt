package com.starpiece.docunote.domain.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.plainText
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.FormulaPiece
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
import com.starpiece.docunote.domain.editor.engine.ParagraphRunEdits
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.docunote.domain.formula.FormulaDiagnostic
import com.starpiece.docunote.domain.formula.FormulaDisplay
import com.starpiece.docunote.domain.formula.FormulaFailureKind
import com.starpiece.docunote.domain.formula.FormulaLayout
import com.starpiece.docunote.domain.formula.FormulaLayoutKey
import com.starpiece.docunote.domain.formula.FormulaRequest
import com.starpiece.docunote.domain.formula.FormulaTypesetResult
import com.starpiece.docunote.domain.formula.FormulaTypesetter
import com.starpiece.docunote.domain.layout.model.CursorAffinity
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.SelectionFragment
import com.starpiece.docunote.domain.layout.model.TextHitResult
import org.junit.Test

/**
 * 인라인 수식 Run 의 편집 원자성 · 수식 명령 · 글자 크기 재조판(ADR-0281 · ADR-0282).
 *
 * 문단은 Run 열 `(텍스트, 수식인가, 굵게)` 리터럴로 단언한다. 수식 Run 의 텍스트는 대체 문자 1 자([FC]).
 */
class FormulaEditingTest {

    private val plain = TextFormat(fontSize = 22)
    private val bold = TextFormat(fontSize = 22, bold = true)
    private val piece = FormulaPiece("x^2", FormulaDisplay.INLINE, null)

    private fun text(value: String, format: TextFormat = plain) =
        Run(id = RunId.generate(), text = value, format = format, formula = null)

    private fun formula(format: TextFormat = plain, p: FormulaPiece = piece) =
        Run(id = RunId.generate(), text = FC, format = format, formula = p)

    private fun paragraph(vararg runs: Run) = Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = runs.toList())

    /** Run 열의 관측 형상 — (텍스트, 수식인가, 굵게). */
    private fun Paragraph.shape() = runs.map { Triple(it.text, it.isFormula, it.format.bold) }

    private fun documentOf(paragraph: Paragraph): Document = Document(
        id = DocumentId.generate(),
        pages = listOf(
            PermanentPage(
                id = PageId.generate(),
                pageSettings = PageSettings(),
                overlays = emptyList(),
                flow = TextFlow(paragraphs = listOf(paragraph)),
                ephemeralPageIds = emptyList()
            )
        ),
        metadata = null
    )

    private fun Document.firstParagraph(): Paragraph = (pages.first() as PermanentPage).flow.paragraphs.first()

    // ── Run 수술: 병합 · 경계 입력 · carrier · 서식 ─────────────────────────────────────────────

    @Test
    fun `같은 서식의 이웃 텍스트와 수식 Run 은 병합되지 않는다`() {
        val merged = ParagraphRunEdits.mergeAdjacentSameFormat(listOf(text("ab"), formula(), text("cd")))

        assertThat(merged.map { it.text to it.isFormula }).containsExactly("ab" to false, FC to true, "cd" to false).inOrder()
    }

    @Test
    fun `대조 — 수식이 없는 같은 서식 텍스트 Run 은 병합된다`() {
        val merged = ParagraphRunEdits.mergeAdjacentSameFormat(listOf(text("ab"), text("cd")))

        assertThat(merged.map { it.text }).containsExactly("abcd")
    }

    @Test
    fun `서식 적용은 수식 Run 에 굵게를 반영하지 않고 이웃과 병합하지 않는다`() {
        val result = ParagraphRunEdits.applyTextFormat(paragraph(text("ab"), formula(), text("cd")), 0, 5, TextFormatPatch(bold = true))

        assertThat(result.shape()).containsExactly(
            Triple("ab", false, true),
            Triple(FC, true, false),
            Triple("cd", false, true),
        ).inOrder()
    }

    @Test
    fun `서식 적용은 수식 Run 에 글자 크기 · 색을 반영한다`() {
        val result = ParagraphRunEdits.applyTextFormat(
            paragraph(formula()), 0, 1, TextFormatPatch(fontSize = 30, color = 0xFF0000FF.toInt(), italic = true)
        )

        val run = result.runs.single()
        assertThat(run.format.fontSize).isEqualTo(30)
        assertThat(run.format.color).isEqualTo(0xFF0000FF.toInt())
        assertThat(run.format.italic).isFalse()
        assertThat(run.formula).isEqualTo(piece)
    }

    @Test
    fun `서식 적용으로 이웃과 서식이 같아진 수식 Run 도 병합되지 않는다`() {
        val red = 0xFFFF0000.toInt()

        val result = ParagraphRunEdits.applyTextFormat(paragraph(text("ab"), formula(), text("cd")), 0, 5, TextFormatPatch(color = red))

        assertThat(result.runs.map { Triple(it.text, it.isFormula, it.format.color) }).containsExactly(
            Triple("ab", false, red),
            Triple(FC, true, red),
            Triple("cd", false, red),
        ).inOrder()
    }

    @Test
    fun `문단 나누기는 수식 Run 을 조각째 앞 문단 · 뒤 문단으로 옮긴다`() {
        val withLayout = piece.withLayout(layoutFor(22))
        val p = paragraph(text("ab"), formula(p = withLayout), text("cd"))

        val afterFormula = Cursor(p.id, 3)
        val splitAfter = engine().execute(documentOf(p), afterFormula, Selection.collapsed(afterFormula), EditorCommand.InsertParagraphBreak)
        val head = (splitAfter.document.pages.first() as PermanentPage).flow.paragraphs[0]
        assertThat(head.runs.map { it.text to it.formula }).containsExactly("ab" to null, FC to withLayout).inOrder()

        val beforeFormula = Cursor(p.id, 2)
        val splitBefore = engine().execute(documentOf(p), beforeFormula, Selection.collapsed(beforeFormula), EditorCommand.InsertParagraphBreak)
        val tail = (splitBefore.document.pages.first() as PermanentPage).flow.paragraphs[1]
        assertThat(tail.plainText()).isEqualTo(FC + "cd")
        assertThat(tail.runs.filter { it.isFormula }.map { it.formula }).containsExactly(withLayout)
    }

    @Test
    fun `문단 병합은 수식 Run 을 이웃 텍스트에 합치지 않는다`() {
        val merged = ParagraphRunEdits.mergeContent(paragraph(text("ab"), formula()), paragraph(text("cd")))

        assertThat(merged.shape().map { it.first to it.second })
            .containsExactly("ab" to false, FC to true, "cd" to false).inOrder()
    }

    @Test
    fun `수식 뒤에서 친 글자는 수식 Run 서식의 새 텍스트 Run 이 되어 뒤 텍스트와 병합된다`() {
        val result = ParagraphRunEdits.insert(paragraph(text("ab"), formula(), text("cd")), 3, "x", null)

        assertThat(result.shape().map { it.first to it.second })
            .containsExactly("ab" to false, FC to true, "xcd" to false).inOrder()
    }

    @Test
    fun `문단 끝 수식 뒤에서 친 글자도 수식 Run 에 들어가지 않는다`() {
        val result = ParagraphRunEdits.insert(paragraph(text("ab"), formula(bold)), 3, "x", null)

        assertThat(result.shape()).containsExactly(
            Triple("ab", false, false),
            Triple(FC, true, true),
            Triple("x", false, true),
        ).inOrder()
    }

    @Test
    fun `문단 맨 앞 수식 앞에서 친 글자는 수식 앞의 새 텍스트 Run 이 된다`() {
        val result = ParagraphRunEdits.insert(paragraph(formula(), text("cd")), 0, "x", null)

        assertThat(result.shape().map { it.first to it.second })
            .containsExactly("x" to false, FC to true, "cd" to false).inOrder()
    }

    @Test
    fun `대조 — 텍스트 Run 끝 입력은 그 Run 에 붙는다`() {
        val result = ParagraphRunEdits.insert(paragraph(text("ab"), formula()), 2, "x", null)

        assertThat(result.shape().map { it.first to it.second }).containsExactly("abx" to false, FC to true).inOrder()
    }

    @Test
    fun `pending 서식 입력도 수식 Run 과 병합되지 않는다`() {
        val result = ParagraphRunEdits.insert(paragraph(text("ab"), formula()), 3, "x", plain)

        assertThat(result.shape().map { it.first to it.second }).containsExactly("ab" to false, FC to true, "x" to false).inOrder()
    }

    @Test
    fun `수식 하나뿐인 문단에서 수식을 지우면 수식 조각 없는 carrier 가 남는다`() {
        val result = ParagraphRunEdits.deleteCharAt(paragraph(formula(bold)), 0)

        val carrier = result.runs.single()
        assertThat(carrier.text).isEmpty()
        assertThat(carrier.isFormula).isFalse()
        assertThat(carrier.format.bold).isTrue()
    }

    @Test
    fun `수식 삽입은 텍스트 Run 을 갈라 수식 Run 을 끼운다`() {
        val run = formula()
        val result = ParagraphRunEdits.insertFormula(paragraph(text("abcd")), 2, run)

        assertThat(result.shape().map { it.first to it.second })
            .containsExactly("ab" to false, FC to true, "cd" to false).inOrder()
        assertThat(result.runs[1].formula).isEqualTo(piece)
    }

    @Test
    fun `수식 교체는 그 자리 수식 조각만 바꾸고 텍스트 자리면 null 이다`() {
        val target = formula(bold)
        val original = paragraph(text("ab"), target)
        val newPiece = FormulaPiece("y", FormulaDisplay.INLINE, null)

        val replaced = ParagraphRunEdits.replaceFormula(original, 2, newPiece)!!
        assertThat(replaced.runs[1].formula).isEqualTo(newPiece)
        assertThat(replaced.runs[1].id).isEqualTo(target.id)
        assertThat(replaced.runs[1].format).isEqualTo(bold)

        assertThat(ParagraphRunEdits.replaceFormula(original, 1, newPiece)).isNull()
    }

    // ── 명령: 삽입 · 교체 · 삭제 · Undo ───────────────────────────────────────────────────────

    private fun engine(typesetter: FormulaTypesetter = FakeTypesetter()) =
        EditorEngineImpl(layoutEngine = StubLayoutEngine(), undoStack = DefaultUndoStack(), formulaTypesetter = typesetter)

    @Test
    fun `InsertFormula 는 커서 자리에 수식을 넣고 커서를 수식 뒤 Upstream 에 둔다`() {
        val p = paragraph(text("abcd"))
        val cursor = Cursor(p.id, 2)

        val result = engine().execute(documentOf(p), cursor, Selection.collapsed(cursor), EditorCommand.InsertFormula(piece, bold))

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.document.firstParagraph().shape())
            .containsExactly(Triple("ab", false, false), Triple(FC, true, true), Triple("cd", false, false)).inOrder()
        assertThat(result.cursor).isEqualTo(Cursor(p.id, 3, CursorAffinity.Upstream))
    }

    @Test
    fun `InsertFormula 는 선택 범위를 지우고 그 자리에 넣는다`() {
        val p = paragraph(text("abcd"))
        val selection = Selection(Cursor(p.id, 1), Cursor(p.id, 3))

        val result = engine().execute(documentOf(p), selection.focus, selection, EditorCommand.InsertFormula(piece, plain))

        assertThat(result.document.firstParagraph().shape().map { it.first to it.second })
            .containsExactly("a" to false, FC to true, "d" to false).inOrder()
        assertThat(result.cursor.charOffset).isEqualTo(2)
    }

    @Test
    fun `블록 InsertFormula 는 선택 위에서 문서와 선택을 바꾸지 않는다`() {
        val p = paragraph(text("abcd"))
        val document = documentOf(p)
        val selection = Selection(Cursor(p.id, 1), Cursor(p.id, 3))
        val block = FormulaPiece("x", FormulaDisplay.BLOCK, null)

        val result = engine().execute(document, selection.focus, selection, EditorCommand.InsertFormula(block, plain))

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.NoOp(INSERT_FORMULA_BLOCK_REASON))
        assertThat(result.document).isSameInstanceAs(document)
        assertThat(result.selection).isEqualTo(selection)
    }

    @Test
    fun `ReplaceFormula 는 수식 조각을 바꾸고 텍스트 자리 · 블록 조각이면 NoOp 이다`() {
        val p = paragraph(text("ab"), formula())
        val document = documentOf(p)
        val cursor = Cursor(p.id, 0)
        val newPiece = FormulaPiece("y", FormulaDisplay.INLINE, null)

        val replaced = engine().execute(document, cursor, Selection.collapsed(cursor), EditorCommand.ReplaceFormula(p.id, 2, newPiece))
        assertThat(replaced.document.firstParagraph().runs[1].formula).isEqualTo(newPiece)
        assertThat(replaced.cursor).isEqualTo(cursor)

        val onText = engine().execute(document, cursor, Selection.collapsed(cursor), EditorCommand.ReplaceFormula(p.id, 1, newPiece))
        assertThat(onText.outcome).isEqualTo(ExecutionOutcome.NoOp(REPLACE_FORMULA_NOT_FORMULA_REASON))
        assertThat(onText.document).isSameInstanceAs(document)

        val blockPiece = FormulaPiece("y", FormulaDisplay.BLOCK, null)
        val toBlock = engine().execute(document, cursor, Selection.collapsed(cursor), EditorCommand.ReplaceFormula(p.id, 2, blockPiece))
        assertThat(toBlock.outcome).isEqualTo(ExecutionOutcome.NoOp(REPLACE_FORMULA_NOT_FORMULA_REASON))
        assertThat(toBlock.document).isSameInstanceAs(document)
    }

    @Test
    fun `Backspace 한 번 · Delete 한 번이 수식 하나를 지운다`() {
        val p = paragraph(text("ab"), formula(), text("cd"))
        val document = documentOf(p)

        val afterFormula = Cursor(p.id, 3)
        val backspaced = engine().execute(document, afterFormula, Selection.collapsed(afterFormula), EditorCommand.DeleteBackward)
        assertThat(backspaced.document.firstParagraph().plainText()).isEqualTo("abcd")
        assertThat(backspaced.document.firstParagraph().runs.none { it.isFormula }).isTrue()
        assertThat(backspaced.cursor.charOffset).isEqualTo(2)

        val beforeFormula = Cursor(p.id, 2)
        val deleted = engine().execute(document, beforeFormula, Selection.collapsed(beforeFormula), EditorCommand.DeleteForward)
        assertThat(deleted.document.firstParagraph().plainText()).isEqualTo("abcd")
        assertThat(deleted.document.firstParagraph().runs.none { it.isFormula }).isTrue()
    }

    @Test
    fun `Undo 는 넣은 수식을 거두고 Redo 는 결과째 되살린다`() {
        val p = paragraph(text("ab"))
        val withLayout = piece.withLayout(layoutFor(22))
        val engine = engine()
        val cursor = Cursor(p.id, 2)

        val inserted = engine.execute(documentOf(p), cursor, Selection.collapsed(cursor), EditorCommand.InsertFormula(withLayout, plain))
        val undone = engine.execute(inserted.document, inserted.cursor, inserted.selection, EditorCommand.Undo)
        assertThat(undone.document.firstParagraph().runs.none { it.isFormula }).isTrue()

        val redone = engine.execute(undone.document, undone.cursor, undone.selection, EditorCommand.Redo)
        assertThat(redone.document.firstParagraph().runs.single { it.isFormula }.formula).isEqualTo(withLayout)
    }

    // ── 글자 크기 서식의 명령 안 재조판 ───────────────────────────────────────────────────────

    @Test
    fun `수식 크기를 바꾸는 서식은 새 크기로 다시 조판해 결과를 바꾼다`() {
        val typesetter = FakeTypesetter()
        val p = paragraph(text("ab"), formula(p = piece.withLayout(layoutFor(22))))
        val selection = Selection(Cursor(p.id, 0), Cursor(p.id, 3))

        val result = engine(typesetter).execute(documentOf(p), selection.focus, selection, EditorCommand.ApplyTextFormat(TextFormatPatch(fontSize = 30)))

        assertThat(typesetter.requests).containsExactly(FormulaRequest("x^2", FormulaDisplay.INLINE, 30))
        assertThat(result.document.firstParagraph().runs.single { it.isFormula }.formula!!.layout).isEqualTo(layoutFor(30))
    }

    @Test
    fun `크기가 그대로인 서식은 엔진을 부르지 않는다`() {
        val typesetter = FakeTypesetter()
        val p = paragraph(text("ab"), formula(p = piece.withLayout(layoutFor(22))))
        val selection = Selection(Cursor(p.id, 0), Cursor(p.id, 3))
        val engine = engine(typesetter)
        val document = documentOf(p)

        engine.execute(document, selection.focus, selection, EditorCommand.ApplyTextFormat(TextFormatPatch(color = 0xFF00FF00.toInt())))
        engine.execute(document, selection.focus, selection, EditorCommand.ApplyTextFormat(TextFormatPatch(fontSize = 22, bold = true)))

        assertThat(typesetter.requests).isEmpty()
    }

    @Test
    fun `다시 조판에 실패한 수식은 결과 없음이 된다`() {
        val typesetter = FakeTypesetter(fail = true)
        val p = paragraph(formula(p = piece.withLayout(layoutFor(22))))
        val selection = Selection(Cursor(p.id, 0), Cursor(p.id, 1))

        val result = engine(typesetter).execute(documentOf(p), selection.focus, selection, EditorCommand.ApplyTextFormat(TextFormatPatch(fontSize = 30)))

        assertThat(result.document.firstParagraph().runs.single().formula!!.layout).isNull()
    }

    // ── 선택 서식 표시 · 단어 선택 ────────────────────────────────────────────────────────────

    @Test
    fun `선택 서식의 굵게 집계는 수식 Run 을 세지 않고 크기는 센다`() {
        val p = paragraph(text("ab", bold), formula(TextFormat(fontSize = 30)))
        val summary = SelectionFormat.summarize(documentOf(p), Selection(Cursor(p.id, 0), Cursor(p.id, 3)))!!

        assertThat(summary.bold).isTrue()
        assertThat(summary.fontSize).isNull()
    }

    @Test
    fun `수식만 덮은 선택의 서식 표시는 그 수식 Run 의 값이다`() {
        val p = paragraph(text("ab"), formula(bold))
        val summary = SelectionFormat.summarize(documentOf(p), Selection(Cursor(p.id, 2), Cursor(p.id, 3)))!!

        assertThat(summary.bold).isTrue()
        assertThat(summary.fontSize).isEqualTo(22)
    }

    @Test
    fun `수식 위 단어 선택은 그 수식 하나를 고른다`() {
        val p = paragraph(text("ab"), formula(), text("cd"))
        val document = documentOf(p)
        val pageId = document.pages.first().id
        val stub = StubLayoutEngine().apply {
            stubTextHitResult = TextHitResult(p.id, 0, 0, 1, 2)
            stubSelectionBounds = listOf(SelectionFragment(pageId, listOf(RectEMU(0, 0, 100, 100))))
        }
        val engine = EditorEngineImpl(layoutEngine = stub)
        val cursor = Cursor(p.id, 0)

        val result = engine.execute(document, cursor, Selection.collapsed(cursor), EditorCommand.SelectWordAt(pageId, PointEMU(50, 50)))

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.WordSelected)
        assertThat(result.selection).isEqualTo(Selection(Cursor(p.id, 2), Cursor(p.id, 3)))
    }

    @Test
    fun `대조 — 수식 밖 글자 위 단어 선택은 지금 규칙이다`() {
        val p = paragraph(text("ab"), formula(), text("cd"))
        val document = documentOf(p)
        val pageId = document.pages.first().id
        val stub = StubLayoutEngine().apply {
            stubTextHitResult = TextHitResult(p.id, 0, 0, 2, 3)
            stubSelectionBounds = listOf(SelectionFragment(pageId, listOf(RectEMU(0, 0, 100, 100))))
        }
        val cursor = Cursor(p.id, 0)

        val result = EditorEngineImpl(layoutEngine = stub)
            .execute(document, cursor, Selection.collapsed(cursor), EditorCommand.SelectWordAt(pageId, PointEMU(50, 50)))

        assertThat(result.selection).isEqualTo(Selection(Cursor(p.id, 3), Cursor(p.id, 5)))
    }

    /** 요청을 기록하고 요청 크기의 수기 결과(또는 실패)를 돌려주는 가짜 조판기. */
    private class FakeTypesetter(private val fail: Boolean = false) : FormulaTypesetter {
        val requests = mutableListOf<FormulaRequest>()
        override fun typeset(request: FormulaRequest): FormulaTypesetResult {
            requests += request
            return if (fail) {
                FormulaTypesetResult.Failure(FormulaFailureKind.TIMEOUT, listOf(FormulaDiagnostic("t", null)))
            } else {
                FormulaTypesetResult.Success(layoutFor(request.fontSizeHalfPoints))
            }
        }
    }

    private companion object {
        val FC: String = Run.FORMULA_CHAR.toString()

        /** 크기마다 다른 수기 결과 — 폭은 크기 × 1,000 EMU. */
        fun layoutFor(size: Int) = FormulaLayout(
            advance = size * 1_000L,
            ascent = 500,
            descent = 100,
            items = emptyList(),
            key = FormulaLayoutKey("d", FormulaDisplay.INLINE, size, "f", "typst 0.15.1"),
        )
    }
}
