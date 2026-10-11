package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.exception.MergeFailureException
import com.starpiece.docunote.domain.layout.exception.SplitFailureException
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import com.starpiece.docunote.testMedia
import com.starpiece.docunote.testImage

/**
 * [EditorCommand] sealed interface 의 자식 구성 / data class equality / exhaustive when
 * 구조 검증 단위 테스트.
 *
 * Editor spec §11.1 / §13.1 의 정책을 검증합니다 (Split / Merge
 * command 자식 + outcome 변형 추가).
 */
class EditorCommandTest {

    @Test
    fun `InsertText carries text payload and supports data class equality`() {
        val commandA = EditorCommand.InsertText("hello")
        val commandB = EditorCommand.InsertText("hello")
        assertEquals(commandA, commandB)
        assertEquals("hello", commandA.text)
    }

    @Test
    fun `data object commands are singletons referentially equal`() {
        val backspaceA = EditorCommand.DeleteBackward
        val backspaceB = EditorCommand.DeleteBackward
        assertTrue(backspaceA === backspaceB)

        val undoA = EditorCommand.Undo
        val undoB = EditorCommand.Undo
        assertTrue(undoA === undoB)
    }

    @Test
    fun `MoveCursor with Direction target supports nested data class equality`() {
        val targetA = CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character)
        val targetB = CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character)
        val commandA = EditorCommand.MoveCursor(targetA)
        val commandB = EditorCommand.MoveCursor(targetB)
        assertEquals(commandA, commandB)
    }

    @Test
    fun `MoveCursor with Coordinate target carries pageId and pointPageLocal`() {
        val pageId = PageId("page-001")
        val point = PointEMU(914_400, 457_200)
        val target = CursorTarget.Coordinate(pageId, point)
        val command = EditorCommand.MoveCursor(target)
        val resolvedTarget = command.target as CursorTarget.Coordinate
        assertEquals(pageId, resolvedTarget.pageId)
        assertEquals(point, resolvedTarget.pointPageLocal)
    }

    // ---------------------------------------------------------------------------------
    // SplitPageAtCursor / MergeAdjacentPages 자식 검증
    // ---------------------------------------------------------------------------------

    @Test
    fun `SplitPageAtCursor is data object singleton`() {
        val splitA: EditorCommand = EditorCommand.SplitPageAtCursor
        val splitB: EditorCommand = EditorCommand.SplitPageAtCursor
        assertSame(splitA, splitB)
        assertEquals(splitA, splitB)
    }

    @Test
    fun `MergeAdjacentPages carries anchor and merged PageId payloads`() {
        val anchorPermanentPageId = PageId("page-anchor")
        val mergedPermanentPageId = PageId("page-merged")
        val command = EditorCommand.MergeAdjacentPages(
            anchorPermanentPageId = anchorPermanentPageId,
            mergedPermanentPageId = mergedPermanentPageId
        )
        assertEquals(anchorPermanentPageId, command.anchorPermanentPageId)
        assertEquals(mergedPermanentPageId, command.mergedPermanentPageId)
    }

    @Test
    fun `MergeAdjacentPages supports data class equality and copy`() {
        val anchorPermanentPageId = PageId("page-A")
        val mergedPermanentPageId = PageId("page-B")
        val commandA = EditorCommand.MergeAdjacentPages(anchorPermanentPageId, mergedPermanentPageId)
        val commandB = EditorCommand.MergeAdjacentPages(anchorPermanentPageId, mergedPermanentPageId)
        assertEquals(commandA, commandB)

        // copy with different mergedPermanentPageId — distinct instance.
        val commandC = commandA.copy(mergedPermanentPageId = PageId("page-C"))
        assertNotEquals(commandA, commandC)
        assertEquals(anchorPermanentPageId, commandC.anchorPermanentPageId)
        assertEquals(PageId("page-C"), commandC.mergedPermanentPageId)
    }

    @Test
    fun `sealed interface exhaustive when covers all 29 commands`() {
        // Compile-time exhaustive when 검증 — 누락된 분기가 있으면 컴파일 실패.
        val sampleCommand: EditorCommand = EditorCommand.SplitPageAtCursor
        val branchName: String = when (sampleCommand) {
            is EditorCommand.InsertText -> "InsertText"
            is EditorCommand.ReplaceTextBeforeCursor -> "ReplaceTextBeforeCursor"
            is EditorCommand.DeleteBackward -> "DeleteBackward"
            is EditorCommand.DeleteForward -> "DeleteForward"
            is EditorCommand.InsertParagraphBreak -> "InsertParagraphBreak"
            is EditorCommand.ApplyTextFormat -> "ApplyTextFormat"
            is EditorCommand.ApplyTextFormatToPrecedingText -> "ApplyTextFormatToPrecedingText"
            is EditorCommand.ApplyParagraphFormat -> "ApplyParagraphFormat"
            is EditorCommand.MoveCursor -> "MoveCursor"
            is EditorCommand.ExtendSelection -> "ExtendSelection"
            is EditorCommand.SelectWordAt -> "SelectWordAt"
            is EditorCommand.SelectTextUnitAt -> "SelectTextUnitAt"
            is EditorCommand.AlignSelectionFocus -> "AlignSelectionFocus"
            is EditorCommand.CollapseSelection -> "CollapseSelection"
            is EditorCommand.DeleteSelection -> "DeleteSelection"
            is EditorCommand.SelectPageText -> "SelectPageText"
            is EditorCommand.AddOverlay -> "AddOverlay"
            is EditorCommand.RemoveOverlay -> "RemoveOverlay"
            is EditorCommand.ReplaceOverlay -> "ReplaceOverlay"
            is EditorCommand.RelocateOverlay -> "RelocateOverlay"
            is EditorCommand.ReorderOverlay -> "ReorderOverlay"
            is EditorCommand.InsertNewPageAfter -> "InsertNewPageAfter"
            is EditorCommand.SplitPageAtCursor -> "SplitPageAtCursor"
            is EditorCommand.MergeAdjacentPages -> "MergeAdjacentPages"
            is EditorCommand.DeletePage -> "DeletePage"
            is EditorCommand.Undo -> "Undo"
            is EditorCommand.Redo -> "Redo"
            is EditorCommand.ApplyPageSettings -> "ApplyPageSettings"
            is EditorCommand.RollbackToSnapshot -> "RollbackToSnapshot"
        }
        assertEquals("SplitPageAtCursor", branchName)
    }

    @Test
    fun `DeleteSelection is a data object singleton`() {
        val a = EditorCommand.DeleteSelection
        val b = EditorCommand.DeleteSelection
        assertTrue(a === b)
    }

    @Test
    fun `SelectPageText is a data object singleton`() {
        val a = EditorCommand.SelectPageText
        val b = EditorCommand.SelectPageText
        assertTrue(a === b)
    }

    // ---------------------------------------------------------------------------------
    // ReplaceOverlay 자식 검증
    // ---------------------------------------------------------------------------------

    @Test
    fun `ReplaceOverlay carries pageId and element payloads`() {
        val pageId = PageId("page-overlay")
        val element = imageElement(ElementId("element-001"))
        val command = EditorCommand.ReplaceOverlay(pageId = pageId, element = element)
        assertEquals(pageId, command.pageId)
        assertSame(element, command.element)
    }

    @Test
    fun `ReplaceOverlay supports data class equality and inequality`() {
        val pageId = PageId("page-overlay")
        val element = imageElement(ElementId("element-001"))
        val commandA = EditorCommand.ReplaceOverlay(pageId, element)
        val commandB = EditorCommand.ReplaceOverlay(pageId, element)
        // 동일 pageId + 동일 element 인스턴스 — 동등.
        assertEquals(commandA, commandB)

        // 다른 element 인스턴스 — 비동등 (PageElement 는 referential identity).
        val commandC = EditorCommand.ReplaceOverlay(pageId, imageElement(ElementId("element-002")))
        assertNotEquals(commandA, commandC)
    }

    private fun imageElement(elementId: ElementId): ImageElement = testImage(
        id = elementId,
        bounds = RectEMU(left = 0, top = 0, right = 100, bottom = 100),
        zOrder = 0,
        media = testMedia("media/test.png"),
        mimeType = "image/png"
    )

    // ---------------------------------------------------------------------------------
    // SplitFailed / MergeFailed outcome 변형 검증
    // ---------------------------------------------------------------------------------

    @Test
    fun `SplitFailed outcome preserves SplitFailureException cause`() {
        val cause = SplitFailureException("splitParaIndex out of range")
        val outcome: ExecutionOutcome = ExecutionOutcome.SplitFailed(cause)
        outcome as ExecutionOutcome.SplitFailed
        assertSame(cause, outcome.cause)
        assertEquals("splitParaIndex out of range", outcome.cause.message)
    }

    @Test
    fun `MergeFailed outcome preserves MergeFailureException cause`() {
        val cause = MergeFailureException("anchor and merged are not adjacent")
        val outcome: ExecutionOutcome = ExecutionOutcome.MergeFailed(cause)
        outcome as ExecutionOutcome.MergeFailed
        assertSame(cause, outcome.cause)
        assertEquals("anchor and merged are not adjacent", outcome.cause.message)
    }

    @Test
    fun `ExecutionOutcome sealed interface exhaustive when covers all 12 variants`() {
        // Compile-time exhaustive when 검증 — 누락된 분기가 있으면 컴파일 실패.
        val sampleOutcome: ExecutionOutcome = ExecutionOutcome.SplitFailed(
            SplitFailureException("sample")
        )
        val branchName: String = when (sampleOutcome) {
            is ExecutionOutcome.Success -> "Success"
            is ExecutionOutcome.OverlayAdded -> "OverlayAdded"
            is ExecutionOutcome.PromotionFailed -> "PromotionFailed"
            is ExecutionOutcome.BackspaceNoOp -> "BackspaceNoOp"
            is ExecutionOutcome.NoOp -> "NoOp"
            is ExecutionOutcome.SplitFailed -> "SplitFailed"
            is ExecutionOutcome.MergeFailed -> "MergeFailed"
            is ExecutionOutcome.DeletePageFailed -> "DeletePageFailed"
            is ExecutionOutcome.WordSelected -> "WordSelected"
            is ExecutionOutcome.WordAbsentCaretPlaced -> "WordAbsentCaretPlaced"
            is ExecutionOutcome.TextUnitSelected -> "TextUnitSelected"
            is ExecutionOutcome.TextUnitAbsentCaretPlaced -> "TextUnitAbsentCaretPlaced"
        }
        assertEquals("SplitFailed", branchName)
    }
}
