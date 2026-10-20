package com.starpiece.docunote.application.viewmodel.text

import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.OverlayAddResult
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.TextSelectionUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * [TextContextMenuController] 단위 테스트 — selection·outcome → 신호 파생 규칙(editor Spec
 * §24.4)을 검증한다.
 *
 * 파생 우선순위: ① selection 비-collapsed → [TextContextMenuRequest.Selection](outcome 무관,
 * 유지) ② selection collapsed ∧ outcome = [ExecutionOutcome.WordAbsentCaretPlaced] →
 * [TextContextMenuRequest.Caret](1회성) ③ 그 밖 → `null`.
 *
 * G4-b·c 는 guard-first 가드다 — 규칙 ①(selection 우선 판정)이 구현되기 전, 신호가 outcome
 * 만으로 판정되던 중간 상태에서는 비-collapsed selection 위의 `Success`/`NoOp`/`OverlayAdded`
 * outcome 이 [TextContextMenuRequest.Selection] 을 그르고 `null` 로 지워 RED 로 관측된다.
 */
class TextContextMenuControllerTest {

    private val paragraphId = ParagraphId.generate()
    private fun cursor(offset: Int) = Cursor(paragraphId = paragraphId, charOffset = offset)
    private val collapsedSelection = Selection.collapsed(cursor(0))
    private val nonCollapsedSelection = Selection(anchor = cursor(0), focus = cursor(3))

    @Test
    fun `G4-a WordSelected with non-collapsed selection maps to Selection request`() {
        val controller = TextContextMenuController()

        controller.applyOutcome(ExecutionOutcome.WordSelected, nonCollapsedSelection)

        assertEquals(TextContextMenuRequest.Selection, controller.request.value)
    }

    @Test
    fun `G4-b Success with non-collapsed selection keeps Selection request`() {
        val controller = TextContextMenuController()
        controller.applyOutcome(ExecutionOutcome.WordSelected, nonCollapsedSelection)

        controller.applyOutcome(ExecutionOutcome.Success, nonCollapsedSelection)

        assertEquals(TextContextMenuRequest.Selection, controller.request.value)
    }

    @Test
    fun `G4-c NoOp and OverlayAdded with non-collapsed selection keep Selection request`() {
        val controller = TextContextMenuController()
        controller.applyOutcome(ExecutionOutcome.WordSelected, nonCollapsedSelection)

        controller.applyOutcome(ExecutionOutcome.NoOp("unrelated"), nonCollapsedSelection)
        assertEquals(TextContextMenuRequest.Selection, controller.request.value)

        controller.applyOutcome(
            ExecutionOutcome.OverlayAdded(OverlayAddResult.AddedToPermanent),
            nonCollapsedSelection
        )
        assertEquals(TextContextMenuRequest.Selection, controller.request.value)
    }

    @Test
    fun `G4-d Success with collapsed selection clears request, WordAbsentCaretPlaced surfaces Caret`() {
        val controller = TextContextMenuController()
        controller.applyOutcome(ExecutionOutcome.WordSelected, nonCollapsedSelection)

        controller.applyOutcome(ExecutionOutcome.Success, collapsedSelection)
        assertNull(controller.request.value)

        controller.applyOutcome(ExecutionOutcome.WordAbsentCaretPlaced, collapsedSelection)
        assertEquals(TextContextMenuRequest.Caret, controller.request.value)
    }

    @Test
    fun `G4-g dismissCaret clears Caret but leaves Selection request untouched`() {
        val caretController = TextContextMenuController()
        caretController.applyOutcome(ExecutionOutcome.WordAbsentCaretPlaced, collapsedSelection)

        val caretDismissed = caretController.dismissCaret()

        assertEquals(true, caretDismissed)
        assertNull(caretController.request.value)

        val selectionController = TextContextMenuController()
        selectionController.applyOutcome(ExecutionOutcome.WordSelected, nonCollapsedSelection)

        val selectionDismissed = selectionController.dismissCaret()

        assertEquals(false, selectionDismissed)
        assertEquals(TextContextMenuRequest.Selection, selectionController.request.value)
    }

    @Test
    fun `initial request is null`() {
        val controller = TextContextMenuController()

        assertNull(controller.request.value)
    }

    // =================================================================================
    // G11 — TextUnitAbsentCaretPlaced / TextUnitSelected 도 WordAbsentCaretPlaced /
    // WordSelected 와 같은 파생 규칙을 따른다(ADR-0116).
    // =================================================================================

    @Test
    fun `G11-a TextUnitAbsentCaretPlaced with collapsed selection surfaces Caret`() {
        val controller = TextContextMenuController()

        controller.applyOutcome(
            ExecutionOutcome.TextUnitAbsentCaretPlaced(TextSelectionUnit.Sentence),
            collapsedSelection
        )

        assertEquals(TextContextMenuRequest.Caret, controller.request.value)
    }

    @Test
    fun `G11-b TextUnitSelected with non-collapsed selection maps to Selection request`() {
        val controller = TextContextMenuController()

        controller.applyOutcome(
            ExecutionOutcome.TextUnitSelected(TextSelectionUnit.Paragraph),
            nonCollapsedSelection
        )

        assertEquals(TextContextMenuRequest.Selection, controller.request.value)
    }

    @Test
    fun `caret request keeps the press point and every other request clears it`() {
        val controller = TextContextMenuController()
        val press = CaretPress(PageId("p"), PointEMU(1_000L, 2_000L))

        controller.applyOutcome(ExecutionOutcome.WordAbsentCaretPlaced, collapsedSelection, press)
        assertEquals(TextContextMenuRequest.Caret, controller.request.value)
        assertEquals(press, controller.caretPress)

        // 단어를 고르면(비-collapsed) Selection 신호 — 누른 점은 버린다.
        controller.applyOutcome(ExecutionOutcome.WordSelected, nonCollapsedSelection, press)
        assertNull(controller.caretPress)

        // Caret 를 다시 세운 뒤 닫으면 누른 점도 사라진다.
        controller.applyOutcome(ExecutionOutcome.WordAbsentCaretPlaced, collapsedSelection, press)
        controller.dismissCaret()
        assertNull(controller.request.value)
        assertNull(controller.caretPress)
    }
}
