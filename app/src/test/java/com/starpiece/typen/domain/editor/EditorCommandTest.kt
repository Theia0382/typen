package com.starpiece.typen.domain.editor

import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testImage

/**
 * [EditorCommand] sealed interface 의 자식 구성 / data class equality / exhaustive when
 * 구조 검증 단위 테스트.
 *
 * Editor spec §11.1 / §13.1 의 정책을 검증합니다.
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
        val point = PointEMU(Emu(914_400), Emu(457_200))
        val target = CursorTarget.Coordinate(pageId, point)
        val command = EditorCommand.MoveCursor(target)
        val resolvedTarget = command.target as CursorTarget.Coordinate
        assertEquals(pageId, resolvedTarget.pageId)
        assertEquals(point, resolvedTarget.pointPageLocal)
    }

    @Test
    fun `sealed interface exhaustive when covers all 35 commands`() {
        // Compile-time exhaustive when 검증 — 누락된 분기가 있으면 컴파일 실패.
        val sampleCommand: EditorCommand = EditorCommand.InsertParagraphBreak
        val branchName: String = when (sampleCommand) {
            is EditorCommand.InsertText -> "InsertText"
            is EditorCommand.ReplaceTextBeforeCursor -> "ReplaceTextBeforeCursor"
            is EditorCommand.DeleteBackward -> "DeleteBackward"
            is EditorCommand.DeleteForward -> "DeleteForward"
            is EditorCommand.InsertParagraphBreak -> "InsertParagraphBreak"
            is EditorCommand.InsertFormula -> "InsertFormula"
            is EditorCommand.InsertFragment -> "InsertFragment"
            is EditorCommand.ReplaceFormula -> "ReplaceFormula"
            is EditorCommand.RemoveFormula -> "RemoveFormula"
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
            is EditorCommand.AddOverlays -> "AddOverlays"
            is EditorCommand.RemoveOverlays -> "RemoveOverlays"
            is EditorCommand.ReplaceOverlays -> "ReplaceOverlays"
            is EditorCommand.RelocateOverlays -> "RelocateOverlays"
            is EditorCommand.ReorderOverlay -> "ReorderOverlay"
            is EditorCommand.InsertNewPageAfter -> "InsertNewPageAfter"
            is EditorCommand.DeletePage -> "DeletePage"
            is EditorCommand.Undo -> "Undo"
            is EditorCommand.Redo -> "Redo"
            is EditorCommand.ApplyPageSettings -> "ApplyPageSettings"
            is EditorCommand.RollbackToSnapshot -> "RollbackToSnapshot"
        }
        assertEquals("InsertParagraphBreak", branchName)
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
        bounds = RectEMU(left = Emu(0), top = Emu(0), right = Emu(100), bottom = Emu(100)),
        zOrder = 0,
        media = testMedia("media/test.png"),
        mimeType = "image/png"
    )

    @Test
    fun `ExecutionOutcome sealed interface exhaustive when covers all 10 variants`() {
        // Compile-time exhaustive when 검증 — 누락된 분기가 있으면 컴파일 실패.
        val sampleOutcome: ExecutionOutcome = ExecutionOutcome.NoOp("sample")
        val branchName: String = when (sampleOutcome) {
            is ExecutionOutcome.Success -> "Success"
            is ExecutionOutcome.OverlayAdded -> "OverlayAdded"
            is ExecutionOutcome.PromotionFailed -> "PromotionFailed"
            is ExecutionOutcome.BackspaceNoOp -> "BackspaceNoOp"
            is ExecutionOutcome.NoOp -> "NoOp"
            is ExecutionOutcome.DeletePageFailed -> "DeletePageFailed"
            is ExecutionOutcome.WordSelected -> "WordSelected"
            is ExecutionOutcome.WordAbsentCaretPlaced -> "WordAbsentCaretPlaced"
            is ExecutionOutcome.TextUnitSelected -> "TextUnitSelected"
            is ExecutionOutcome.TextUnitAbsentCaretPlaced -> "TextUnitAbsentCaretPlaced"
        }
        assertEquals("NoOp", branchName)
    }
}
