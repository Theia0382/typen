package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.model.PointEMU
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

/**
 * [EditorCommand] sealed interface 의 자식 구성 / data class equality / exhaustive when
 * 구조 검증 단위 테스트.
 *
 * Editor v0.3 spec §10.1 / §11 의 정책을 검증합니다.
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

    @Test
    fun `sealed interface exhaustive when covers all 13 commands`() {
        // Compile-time exhaustive when 검증 — 누락된 분기가 있으면 컴파일 실패.
        val sampleCommand: EditorCommand = EditorCommand.DeleteBackward
        val branchName: String = when (sampleCommand) {
            is EditorCommand.InsertText -> "InsertText"
            is EditorCommand.DeleteBackward -> "DeleteBackward"
            is EditorCommand.DeleteForward -> "DeleteForward"
            is EditorCommand.InsertParagraphBreak -> "InsertParagraphBreak"
            is EditorCommand.ApplyTextFormat -> "ApplyTextFormat"
            is EditorCommand.ApplyParagraphFormat -> "ApplyParagraphFormat"
            is EditorCommand.MoveCursor -> "MoveCursor"
            is EditorCommand.ExtendSelection -> "ExtendSelection"
            is EditorCommand.AddOverlay -> "AddOverlay"
            is EditorCommand.InsertNewPageAfter -> "InsertNewPageAfter"
            is EditorCommand.Undo -> "Undo"
            is EditorCommand.Redo -> "Redo"
            is EditorCommand.RollbackToSnapshot -> "RollbackToSnapshot"
        }
        assertEquals("DeleteBackward", branchName)
    }
}
