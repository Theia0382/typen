package com.starpiece.typen.domain.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.LayoutEngine
import com.starpiece.typen.document.SelectionFragment
import com.starpiece.typen.document.TextHitResult
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import org.junit.Test
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation

/**
 * 좌표 명령이 실은 해석 기준 문서([LayoutBasis])가 편집 엔진의 실행부까지 가는지 — 커서 이동([CursorTarget.Coordinate]),
 * long-press 단어 선택([EditorCommand.SelectWordAt]), 다중 tap 단위 선택([EditorCommand.SelectTextUnitAt]) 각각에서 hit
 * 와 글자 box 판정을 기준 문서로 하고 결과를 지금 문서에 두는지 잰다.
 *
 * 레이아웃 질의는 문서 참조마다 다른 답을 주는 가짜다. 문단 "abc def" 하나짜리 문서에서 같은 점이 기준 문서(조작 때
 * 화면에 그려진 문서)에서는 offset 5(글자 "e") 이고 그 글자 box 안이며, 지금 문서(글자가 같은 다른 참조 — 칸 확정이
 * 문단 서식 · 페이지 설정만 바꾼 뒤의 문서)에서는 offset 1 이고 글자 box 가 없다.
 */
class EditorEngineImplLayoutBasisTest {

    private val built = EditorEngineFixtures.singleParagraphDocument("abc def")
    private val pageId: PageId = built.permanentPageIds[0]
    private val paragraphId: ParagraphId = built.paragraphIds[0]
    private val basisDocument: Document = built.document
    private val currentDocument = Document(id = basisDocument.id, pages = basisDocument.pages, metadata = basisDocument.metadata)
    private val point = PointEMU(Emu(50), Emu(50))
    private val start = Cursor(paragraphId, 0)

    private val layoutEngine: LayoutEngine = object : LayoutEngine by StubLayoutEngine() {
        override fun hitTestText(document: Document, pageId: PageId, pointPageLocal: PointEMU): TextHitResult =
            TextHitResult(
                paragraphId = paragraphId,
                paragraphIndex = 0,
                lineIndex = 0,
                segmentIndex = 0,
                charOffset = if (document === basisDocument) 5 else 1
            )

        override fun resolveSelectionBounds(
            document: Document,
            startParagraphId: ParagraphId,
            startCharOffset: Int,
            endParagraphId: ParagraphId,
            endCharOffset: Int
        ): List<SelectionFragment> =
            if (document === basisDocument) listOf(SelectionFragment(pageId, listOf(RectEMU(Emu(0), Emu(0), Emu(100), Emu(100))))) else emptyList()
    }

    private val engine = EditorEngineImpl(layoutEngine = layoutEngine, undoStack = DefaultUndoStack(), pageTranslation = DefaultElementPageTranslation())

    private fun execute(command: EditorCommand): EditorResult =
        engine.execute(currentDocument, start, Selection.collapsed(start), command)

    @Test
    fun `a coordinate move with a basis places the cursor where the basis layout points`() {
        val result = execute(EditorCommand.MoveCursor(CursorTarget.Coordinate(pageId, point, LayoutBasis(basisDocument))))

        assertThat(result.cursor.paragraphId to result.cursor.charOffset).isEqualTo(paragraphId to 5)
        assertThat(result.document).isSameInstanceAs(currentDocument)
    }

    @Test
    fun `a coordinate move without a basis places the cursor where the current layout points`() {
        val result = execute(EditorCommand.MoveCursor(CursorTarget.Coordinate(pageId, point)))

        assertThat(result.cursor.paragraphId to result.cursor.charOffset).isEqualTo(paragraphId to 1)
    }

    @Test
    fun `a word selection with a basis selects the word under the point in the basis layout`() {
        val result = execute(EditorCommand.SelectWordAt(pageId, point, LayoutBasis(basisDocument)))

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.WordSelected)
        assertThat(result.selection).isEqualTo(Selection(anchor = Cursor(paragraphId, 4), focus = Cursor(paragraphId, 7)))
        assertThat(result.document).isSameInstanceAs(currentDocument)
    }

    @Test
    fun `a word selection without a basis judges the point on the current layout`() {
        val result = execute(EditorCommand.SelectWordAt(pageId, point))

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.WordAbsentCaretPlaced)
        assertThat(result.cursor.charOffset).isEqualTo(1)
    }

    @Test
    fun `a text unit selection with a basis selects the unit under the point in the basis layout`() {
        val result = execute(EditorCommand.SelectTextUnitAt(pageId, point, TextSelectionUnit.Paragraph, LayoutBasis(basisDocument)))

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.TextUnitSelected(TextSelectionUnit.Paragraph))
        assertThat(result.selection).isEqualTo(Selection(anchor = Cursor(paragraphId, 0), focus = Cursor(paragraphId, 7)))
        assertThat(result.document).isSameInstanceAs(currentDocument)
    }

    @Test
    fun `a text unit selection without a basis judges the point on the current layout`() {
        val result = execute(EditorCommand.SelectTextUnitAt(pageId, point, TextSelectionUnit.Paragraph))

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.TextUnitAbsentCaretPlaced(TextSelectionUnit.Paragraph))
        assertThat(result.cursor.charOffset).isEqualTo(1)
    }
}
