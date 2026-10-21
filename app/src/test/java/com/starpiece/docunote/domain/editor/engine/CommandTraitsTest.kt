package com.starpiece.docunote.domain.editor.engine

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.domain.document.OverlayReorder
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.FormulaPiece
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.DeletePageFailureException
import com.starpiece.docunote.domain.editor.DocumentSnapshot
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.domain.editor.OverlayAddResult
import com.starpiece.docunote.domain.editor.ParagraphFormatPatch
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.SelectionEdge
import com.starpiece.docunote.domain.editor.TextFormatPatch
import com.starpiece.docunote.domain.editor.TextSelectionUnit
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fragment.FlowFragment
import com.starpiece.docunote.domain.editor.fragment.FragmentParagraph
import com.starpiece.docunote.domain.editor.fragment.FragmentPiece
import com.starpiece.docunote.domain.formula.FormulaDisplay
import com.starpiece.docunote.domain.layout.exception.PromotionFailureException
import com.starpiece.docunote.domain.layout.model.PointEMU
import org.junit.Test

/**
 * [traits] · [mutatesForUndo] — 편집 명령의 실행 속성 표.
 *
 * 35종 명령 각각의 선택 대체 본 동작 · Undo 기록 대상 · 연속 입력 묶음 대상을 리터럴로 고정한다.
 * 기대값은 명령마다 정한 정책 값(선택 대체 대상 · 대체 뒤 연쇄 · Undo 기록 · debounce 묶음)을 손으로
 * 적은 리터럴이다 — 이 표가 바뀌면 Undo 단위 · 선택 대체 동작이 바뀐다.
 *
 * 실행 경로에서의 같은 속성은 `EditorEngineImplBufferableTest` 의 `execute` 경유 legs 가 대조한다.
 */
class CommandTraitsTest {

    private enum class Plan { NONE, INSERT, INSERT_FORMULA, INSERT_FRAGMENT, PARAGRAPH_BREAK, DELETE_ONLY }

    private data class Row(val command: EditorCommand, val plan: Plan, val recordsUndo: Boolean, val bufferable: Boolean)

    private val pageId = PageId.generate()
    private val point = PointEMU(0, 0)
    private val element = EditorEngineFixtures.newShapeOverlay()
    private val snapshotBuilder = EditorEngineFixtures.singleParagraphDocument("A")
    private val snapshotCursor = EditorEngineFixtures.cursorAt(snapshotBuilder, 0, 0)

    private val inlinePiece = FormulaPiece("x", FormulaDisplay.INLINE, null)
    private val fragment = FlowFragment(listOf(FragmentParagraph.Inline(listOf(FragmentPiece.Text("a")))))

    private val rows = listOf(
        Row(EditorCommand.InsertText("a"), Plan.INSERT, recordsUndo = true, bufferable = true),
        Row(EditorCommand.InsertFormula(inlinePiece, TextFormat()), Plan.INSERT_FORMULA, recordsUndo = true, bufferable = false),
        Row(EditorCommand.InsertFragment(fragment), Plan.INSERT_FRAGMENT, recordsUndo = true, bufferable = false),
        Row(
            EditorCommand.ReplaceFormula(ParagraphId("p"), 0, inlinePiece),
            Plan.NONE,
            recordsUndo = true,
            bufferable = false
        ),
        Row(EditorCommand.RemoveFormula(ParagraphId("p"), 0), Plan.NONE, recordsUndo = true, bufferable = false),
        Row(EditorCommand.DeleteBackward, Plan.DELETE_ONLY, recordsUndo = true, bufferable = true),
        Row(EditorCommand.DeleteForward, Plan.DELETE_ONLY, recordsUndo = true, bufferable = true),
        Row(EditorCommand.ReplaceTextBeforeCursor(1, "b", null), Plan.NONE, recordsUndo = true, bufferable = true),
        Row(EditorCommand.InsertParagraphBreak, Plan.PARAGRAPH_BREAK, recordsUndo = true, bufferable = false),
        Row(EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true)), Plan.NONE, recordsUndo = true, bufferable = false),
        Row(
            EditorCommand.ApplyTextFormatToPrecedingText(1, TextFormatPatch(bold = true)),
            Plan.NONE,
            recordsUndo = true,
            bufferable = false
        ),
        Row(EditorCommand.ApplyParagraphFormat(ParagraphFormatPatch()), Plan.NONE, recordsUndo = true, bufferable = false),
        Row(EditorCommand.ApplyPageSettings(pageId, PageSettings()), Plan.NONE, recordsUndo = true, bufferable = false),
        Row(
            EditorCommand.AddOverlay(EditorCommand.AddOverlay.Target.Page(pageId), element),
            Plan.NONE,
            recordsUndo = true,
            bufferable = false
        ),
        Row(EditorCommand.RemoveOverlay(pageId, ElementId.generate()), Plan.NONE, recordsUndo = true, bufferable = false),
        Row(EditorCommand.ReplaceOverlay(pageId, element), Plan.NONE, recordsUndo = true, bufferable = false),
        Row(EditorCommand.RelocateOverlay(pageId, PageId.generate(), element), Plan.NONE, recordsUndo = true, bufferable = false),
        Row(
            EditorCommand.AddOverlays(EditorCommand.AddOverlay.Target.Page(pageId), listOf(element)),
            Plan.NONE,
            recordsUndo = true,
            bufferable = false
        ),
        Row(EditorCommand.RemoveOverlays(pageId, setOf(ElementId.generate())), Plan.NONE, recordsUndo = true, bufferable = false),
        Row(EditorCommand.ReplaceOverlays(pageId, listOf(element)), Plan.NONE, recordsUndo = true, bufferable = false),
        Row(
            EditorCommand.RelocateOverlays(pageId, PageId.generate(), listOf(element)),
            Plan.NONE,
            recordsUndo = true,
            bufferable = false
        ),
        Row(
            EditorCommand.ReorderOverlay(pageId, ElementId.generate(), OverlayReorder.FORWARD),
            Plan.NONE,
            recordsUndo = true,
            bufferable = false
        ),
        Row(EditorCommand.InsertNewPageAfter(pageId), Plan.NONE, recordsUndo = true, bufferable = false),
        Row(EditorCommand.DeletePage(pageId), Plan.NONE, recordsUndo = true, bufferable = false),
        Row(EditorCommand.DeleteSelection, Plan.NONE, recordsUndo = true, bufferable = false),
        Row(
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.Left, MoveGranularity.Character)),
            Plan.NONE,
            recordsUndo = false,
            bufferable = false
        ),
        Row(
            EditorCommand.ExtendSelection(CursorTarget.Coordinate(pageId, point)),
            Plan.NONE,
            recordsUndo = false,
            bufferable = false
        ),
        Row(EditorCommand.SelectWordAt(pageId, point), Plan.NONE, recordsUndo = false, bufferable = false),
        Row(
            EditorCommand.SelectTextUnitAt(pageId, point, TextSelectionUnit.Sentence),
            Plan.NONE,
            recordsUndo = false,
            bufferable = false
        ),
        Row(EditorCommand.AlignSelectionFocus(SelectionEdge.Start), Plan.NONE, recordsUndo = false, bufferable = false),
        Row(EditorCommand.CollapseSelection, Plan.NONE, recordsUndo = false, bufferable = false),
        Row(EditorCommand.SelectPageText, Plan.NONE, recordsUndo = false, bufferable = false),
        Row(EditorCommand.Undo, Plan.NONE, recordsUndo = false, bufferable = false),
        Row(EditorCommand.Redo, Plan.NONE, recordsUndo = false, bufferable = false),
        Row(
            EditorCommand.RollbackToSnapshot(
                DocumentSnapshot(snapshotBuilder.document, snapshotCursor, Selection.collapsed(snapshotCursor))
            ),
            Plan.NONE,
            recordsUndo = false,
            bufferable = false
        )
    )

    private fun planOf(plan: SelectionReplacementPlan?): Plan = when (plan) {
        null -> Plan.NONE
        is SelectionReplacementPlan.Insert -> Plan.INSERT
        is SelectionReplacementPlan.InsertFormula -> Plan.INSERT_FORMULA
        is SelectionReplacementPlan.InsertFragment -> Plan.INSERT_FRAGMENT
        SelectionReplacementPlan.ParagraphBreak -> Plan.PARAGRAPH_BREAK
        SelectionReplacementPlan.DeleteOnly -> Plan.DELETE_ONLY
    }

    @Test
    fun `the table covers all 35 command kinds once`() {
        assertThat(rows).hasSize(35)
        assertThat(rows.map { it.command::class }.toSet()).hasSize(35)
    }

    @Test
    fun `a block formula insert is a selection replacement too`() {
        val block = FormulaPiece("x", FormulaDisplay.BLOCK, null)
        val format = TextFormat(fontSize = 30)

        assertThat(EditorCommand.InsertFormula(block, format).traits().replacement)
            .isEqualTo(SelectionReplacementPlan.InsertFormula(block, format))
    }

    @Test
    fun `an InsertFormula plan carries the piece and the formula run format`() {
        val format = TextFormat(fontSize = 30)

        assertThat(EditorCommand.InsertFormula(inlinePiece, format).traits().replacement)
            .isEqualTo(SelectionReplacementPlan.InsertFormula(inlinePiece, format))
    }

    @Test
    fun `an InsertFragment plan carries the fragment and the text override format`() {
        val format = TextFormat(fontSize = 30, bold = true)

        assertThat(EditorCommand.InsertFragment(fragment, format).traits().replacement)
            .isEqualTo(SelectionReplacementPlan.InsertFragment(fragment, format))
    }

    @Test
    fun `each command carries the literal replacement plan, undo recording and buffering`() {
        for (row in rows) {
            val traits = row.command.traits()
            assertWithMessage("replacement of ${row.command}").that(planOf(traits.replacement)).isEqualTo(row.plan)
            assertWithMessage("recordsUndo of ${row.command}").that(traits.recordsUndo).isEqualTo(row.recordsUndo)
            assertWithMessage("bufferable of ${row.command}").that(traits.bufferable).isEqualTo(row.bufferable)
        }
    }

    @Test
    fun `an empty InsertText is not a selection replacement`() {
        assertThat(EditorCommand.InsertText("").traits().replacement).isNull()
    }

    @Test
    fun `an Insert plan carries the inserted text and override format`() {
        val bold = TextFormat(bold = true)
        assertThat(EditorCommand.InsertText("xy", bold).traits().replacement)
            .isEqualTo(SelectionReplacementPlan.Insert("xy", bold))
    }

    @Test
    fun `only text-adding plans chain after a replacement`() {
        assertThat(SelectionReplacementPlan.Insert("a", null).chainsAfterReplacement).isTrue()
        assertThat(SelectionReplacementPlan.ParagraphBreak.chainsAfterReplacement).isTrue()
        assertThat(SelectionReplacementPlan.DeleteOnly.chainsAfterReplacement).isFalse()
        assertThat(SelectionReplacementPlan.InsertFormula(inlinePiece, TextFormat()).chainsAfterReplacement).isFalse()
    }

    @Test
    fun `only Success and OverlayAdded outcomes mutate for undo`() {
        val promotionFailure = PromotionFailureException("p")
        val expected = listOf(
            ExecutionOutcome.Success to true,
            ExecutionOutcome.OverlayAdded(OverlayAddResult.AddedToPermanent) to true,
            ExecutionOutcome.OverlayAdded(OverlayAddResult.PromotionFailed(promotionFailure)) to true,
            ExecutionOutcome.NoOp("r") to false,
            ExecutionOutcome.BackspaceNoOp("r") to false,
            ExecutionOutcome.PromotionFailed(promotionFailure) to false,
            ExecutionOutcome.DeletePageFailed(DeletePageFailureException("d", IllegalStateException())) to false,
            ExecutionOutcome.WordSelected to false,
            ExecutionOutcome.WordAbsentCaretPlaced to false,
            ExecutionOutcome.TextUnitSelected(TextSelectionUnit.Sentence) to false,
            ExecutionOutcome.TextUnitAbsentCaretPlaced(TextSelectionUnit.Paragraph) to false
        )
        for ((outcome, mutates) in expected) {
            assertWithMessage("mutatesForUndo of $outcome").that(outcome.mutatesForUndo()).isEqualTo(mutates)
        }
    }
}
