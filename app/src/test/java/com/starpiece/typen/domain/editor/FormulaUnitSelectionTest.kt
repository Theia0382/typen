package com.starpiece.typen.domain.editor

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.FormulaDisplay
import com.starpiece.typen.document.FormulaLayout
import com.starpiece.typen.document.FormulaLayoutKey
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.FormulaPiece
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.document.layout.domain.testing.TEST_FORMULA_FONT_DIGEST
import org.junit.Test
import com.starpiece.typen.document.layout.domain.engine.LineBreaker
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.platform.logging.api.NoOpLogger

/** 수식 위를 눌러 단어 · 문장을 고르면 누른 쪽과 무관하게 그 수식을 기준으로 고른다(ADR-0281) — 실제 레이아웃 엔진과 줄바꿈 위에서 본다. */
class FormulaUnitSelectionTest {

    private fun layoutEngine() = MockTextMeasurement().let { LayoutEngineImpl(it, LineBreaker(it, TestFormulaFonts), formulaFonts = TestFormulaFonts, logger = NoOpLogger) }

    private fun text(value: String) = Run(RunId.generate(), value, TextFormat(), null)

    private fun formula(advance: Long) = Run(
        RunId.generate(), Run.FORMULA_CHAR.toString(), TextFormat(),
        FormulaPiece("x", FormulaDisplay.INLINE, FormulaLayout(
            advance = Emu(advance),
            ascent = Emu(50),
            descent = Emu(5),
            items = emptyList(),
            key = FormulaLayoutKey(
                FormulaPiece.sourceDigest("x"), FormulaDisplay.INLINE, TextFormat().fontSize, TEST_FORMULA_FONT_DIGEST, "typst 0.15.1"
            ),
        ))
    )

    private fun paragraph(vararg runs: Run) = Paragraph(ParagraphId.generate(), ParagraphFormat(), runs.toList())

    /** 문단이 한 줄에 드는 여백 없는 페이지. */
    private fun documentOf(paragraph: Paragraph) = Document(
        DocumentId.generate(),
        listOf(
            PermanentPage(
                PageId.generate(),
                PageSettings(PageSize(widthEmu = Emu(10_000_000), heightEmu = Emu(10_000_000)), PageMargins(left = Emu(0), top = Emu(0), right = Emu(0), bottom = Emu(0))),
                emptyList(), TextFlow(listOf(paragraph)), emptyList()
            )
        ),
        null
    )

    @Test
    fun `수식 오른쪽 절반의 단어 · 문장 선택도 그 수식을 기준으로 한다`() {
        val layoutEngine = layoutEngine()
        val paragraph = paragraph(text("ab "), formula(advance = 600_000), text(" cd. ef"))
        val document = layoutEngine.layoutDocument(documentOf(paragraph))
        val pageId = document.pages.first().id
        val box = layoutEngine.resolveSelectionBounds(document, paragraph.id, 3, paragraph.id, 4)
            .single { it.pageId == pageId }.rects.single()
        val rightHalf = PointEMU(box.left + (box.right - box.left) * 3 / 4, (box.top + box.bottom) / 2)
        val engine = EditorEngineImpl(layoutEngine = layoutEngine, pageTranslation = DefaultElementPageTranslation())
        val cursor = Cursor(paragraph.id, 0)

        val word = engine.execute(document, cursor, Selection.collapsed(cursor), EditorCommand.SelectWordAt(pageId, rightHalf))
        assertThat(word.selection).isEqualTo(Selection(Cursor(paragraph.id, 3), Cursor(paragraph.id, 4)))

        val sentence = engine.execute(
            document, cursor, Selection.collapsed(cursor), EditorCommand.SelectTextUnitAt(pageId, rightHalf, TextSelectionUnit.Sentence)
        )
        assertThat(sentence.selection.focus.charOffset).isAtLeast(4)
        assertThat(sentence.selection.anchor.charOffset).isEqualTo(0)
    }

    @Test
    fun `대조 — 수식 왼쪽 절반의 단어 선택은 hit offset 의 수식 글자로 고른다`() {
        val layoutEngine = layoutEngine()
        val paragraph = paragraph(text("ab "), formula(advance = 600_000), text(" cd. ef"))
        val document = layoutEngine.layoutDocument(documentOf(paragraph))
        val pageId = document.pages.first().id
        val box = layoutEngine.resolveSelectionBounds(document, paragraph.id, 3, paragraph.id, 4)
            .single { it.pageId == pageId }.rects.single()
        val leftHalf = PointEMU(box.left + (box.right - box.left) / 4, (box.top + box.bottom) / 2)
        val cursor = Cursor(paragraph.id, 0)

        val word = EditorEngineImpl(layoutEngine = layoutEngine, pageTranslation = DefaultElementPageTranslation())
            .execute(document, cursor, Selection.collapsed(cursor), EditorCommand.SelectWordAt(pageId, leftHalf))

        assertThat(word.selection).isEqualTo(Selection(Cursor(paragraph.id, 3), Cursor(paragraph.id, 4)))
    }
}
