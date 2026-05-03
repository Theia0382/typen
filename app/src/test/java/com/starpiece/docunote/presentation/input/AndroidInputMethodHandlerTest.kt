package com.starpiece.docunote.presentation.input

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.DocumentSnapshot
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.Selection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * DOCUNOTE-155 Stage 7 단위 테스트 — [AndroidInputMethodHandler] 의 IME composing buffer
 * 단순화 정책 (UDQ-8 = B) + cancel path (UDQ-7 = B) + 직접 입력 path 검증.
 *
 * # 검증 영역
 *
 * - **beginComposing**: snapshotProvider 호출 + buffer 활성화 + 초기 InsertText dispatch.
 * - **updateComposing**: 직전 buffer 길이만큼 DeleteBackward + 새 buffer InsertText (UDQ-8 = B).
 * - **commitComposing**: finalText == buffer 인 happy path 는 추가 dispatch 0. finalText !=
 *   buffer 인 케이스는 DeleteBackward + InsertText.
 * - **cancelComposing**: RollbackToSnapshot dispatch + buffer 비활성화 (UDQ-7 = B).
 * - **commitText**: 직접 입력 path — composing 무관 단일 InsertText.
 * - **상태 query**: composingText / isComposing 의 정합.
 * - **invariant 위반 시 IllegalArgumentException**: beginComposing 없이 update / commit /
 *   cancel 호출 시.
 *
 * # JVM 단위 테스트 가능성
 *
 * [AndroidInputMethodHandler] 는 Presentation Layer 위치이지만 `android.*` 의존이 없습니다
 * (closure 기반 설계 — `commitDispatcher` / `snapshotProvider` 만 보유). 따라서 본 테스트는
 * Robolectric / Instrumented 없이 순수 JVM 환경에서 실행됩니다.
 */
class AndroidInputMethodHandlerTest {

    private lateinit var dispatchedCommands: MutableList<EditorCommand>
    private lateinit var fakeSnapshot: DocumentSnapshot
    private var snapshotProviderCallCount: Int = 0
    private lateinit var handler: AndroidInputMethodHandler

    @Before
    fun setUp() {
        dispatchedCommands = mutableListOf()
        snapshotProviderCallCount = 0
        fakeSnapshot = createFakeSnapshot()
        handler = AndroidInputMethodHandler(
            commitDispatcher = { command -> dispatchedCommands.add(command) },
            snapshotProvider = {
                snapshotProviderCallCount++
                fakeSnapshot
            }
        )
    }

    // =================================================================================
    // beginComposing
    // =================================================================================

    @Test
    fun `beginComposing should activate composing state and dispatch InsertText for non-empty initialText`() {
        handler.beginComposing("ㄱ")

        assertTrue("isComposing should be true after beginComposing", handler.isComposing)
        assertEquals("ㄱ", handler.composingText)
        assertEquals(1, snapshotProviderCallCount)
        assertEquals(1, dispatchedCommands.size)
        assertEquals(EditorCommand.InsertText("ㄱ"), dispatchedCommands[0])
    }

    @Test
    fun `beginComposing should activate composing state without dispatch for empty initialText`() {
        handler.beginComposing("")

        assertTrue("isComposing should be true after beginComposing", handler.isComposing)
        assertEquals("", handler.composingText)
        assertEquals(1, snapshotProviderCallCount)
        // 빈 initialText 는 dispatch 차단.
        assertEquals(0, dispatchedCommands.size)
    }

    // =================================================================================
    // updateComposing — UDQ-8 = B 단순화 정책
    // =================================================================================

    @Test
    fun `updateComposing should dispatch DeleteBackward for previous buffer length then InsertText for new buffer`() {
        handler.beginComposing("ㄱ")
        dispatchedCommands.clear()

        handler.updateComposing("가")

        // 직전 buffer "ㄱ" (length 1) → DeleteBackward 1 회 + InsertText("가") 1 회.
        assertEquals(2, dispatchedCommands.size)
        assertEquals(EditorCommand.DeleteBackward, dispatchedCommands[0])
        assertEquals(EditorCommand.InsertText("가"), dispatchedCommands[1])
        assertEquals("가", handler.composingText)
    }

    @Test
    fun `updateComposing should handle multi-char buffer transition`() {
        // beginComposing 의 dispatch 1 회는 setup, updateComposing 의 검증을 분리.
        handler.beginComposing("hello")
        dispatchedCommands.clear()

        handler.updateComposing("world!")

        // 직전 buffer "hello" (length 5) → DeleteBackward 5 회 + InsertText("world!") 1 회.
        assertEquals(6, dispatchedCommands.size)
        assertEquals(
            List(5) { EditorCommand.DeleteBackward },
            dispatchedCommands.subList(0, 5)
        )
        assertEquals(EditorCommand.InsertText("world!"), dispatchedCommands[5])
        assertEquals("world!", handler.composingText)
    }

    @Test
    fun `updateComposing without preceding beginComposing should throw IllegalArgumentException`() {
        // composingActive == false 인 상태에서 update 호출.
        assertThrows(IllegalArgumentException::class.java) {
            handler.updateComposing("가")
        }
    }

    // =================================================================================
    // commitComposing
    // =================================================================================

    @Test
    fun `commitComposing with same finalText as buffer should not dispatch additional commands`() {
        handler.beginComposing("가")
        dispatchedCommands.clear()

        handler.commitComposing("가")

        // 단순화 정책 (spec §9.1.2): finalText == buffer 면 추가 dispatch 0.
        assertEquals(0, dispatchedCommands.size)
        // commit 후 buffer 초기화 + 비활성화.
        assertFalse("isComposing should be false after commit", handler.isComposing)
        assertEquals("", handler.composingText)
    }

    @Test
    fun `commitComposing with different finalText should dispatch DeleteBackward and InsertText`() {
        handler.beginComposing("ㄱ")
        dispatchedCommands.clear()

        handler.commitComposing("가")

        // 직전 buffer "ㄱ" (length 1) 폐기 + InsertText("가") 1 회.
        assertEquals(2, dispatchedCommands.size)
        assertEquals(EditorCommand.DeleteBackward, dispatchedCommands[0])
        assertEquals(EditorCommand.InsertText("가"), dispatchedCommands[1])
        assertFalse(handler.isComposing)
        assertEquals("", handler.composingText)
    }

    @Test
    fun `commitComposing without preceding beginComposing should throw IllegalArgumentException`() {
        assertThrows(IllegalArgumentException::class.java) {
            handler.commitComposing("가")
        }
    }

    // =================================================================================
    // cancelComposing — UDQ-7 = B (RollbackToSnapshot dispatch)
    // =================================================================================

    @Test
    fun `cancelComposing should dispatch RollbackToSnapshot with snapshot from beginComposing`() {
        handler.beginComposing("ㄱ")
        dispatchedCommands.clear()

        handler.cancelComposing()

        assertEquals(1, dispatchedCommands.size)
        val rollbackCommand = dispatchedCommands[0]
        assertTrue(
            "Dispatched command must be RollbackToSnapshot",
            rollbackCommand is EditorCommand.RollbackToSnapshot
        )
        rollbackCommand as EditorCommand.RollbackToSnapshot
        // RollbackToSnapshot 의 snapshot 은 beginComposing 시점에 보존된 fakeSnapshot.
        assertSame(fakeSnapshot, rollbackCommand.snapshot)
    }

    @Test
    fun `cancelComposing should reset composing state`() {
        handler.beginComposing("hello")
        handler.cancelComposing()

        assertFalse(handler.isComposing)
        assertEquals("", handler.composingText)
    }

    @Test
    fun `cancelComposing without preceding beginComposing should throw IllegalArgumentException`() {
        assertThrows(IllegalArgumentException::class.java) {
            handler.cancelComposing()
        }
    }

    // =================================================================================
    // commitText — 직접 입력 path
    // =================================================================================

    @Test
    fun `commitText should dispatch single InsertText without composing`() {
        handler.commitText("Hello")

        assertEquals(1, dispatchedCommands.size)
        assertEquals(EditorCommand.InsertText("Hello"), dispatchedCommands[0])
        // composing 비활성 상태 유지.
        assertFalse(handler.isComposing)
        assertEquals("", handler.composingText)
    }

    @Test
    fun `commitText with empty string should be no-op`() {
        handler.commitText("")

        assertEquals(0, dispatchedCommands.size)
        assertFalse(handler.isComposing)
    }

    // =================================================================================
    // 복합 시나리오 — IME composing 의 전체 lifecycle
    // =================================================================================

    @Test
    fun `IME composing lifecycle - begin update commit should dispatch correct sequence`() {
        // 시나리오: 사용자가 "ㄱ" → "가" → "각" 로 composing 후 commit.
        handler.beginComposing("ㄱ")
        handler.updateComposing("가")
        handler.updateComposing("각")
        handler.commitComposing("각")

        // 1. begin: InsertText("ㄱ")
        // 2. update("가"): DeleteBackward × 1 + InsertText("가")
        // 3. update("각"): DeleteBackward × 1 + InsertText("각")
        // 4. commit("각"): finalText == buffer → 추가 dispatch 0
        assertEquals(5, dispatchedCommands.size)
        assertEquals(EditorCommand.InsertText("ㄱ"), dispatchedCommands[0])
        assertEquals(EditorCommand.DeleteBackward, dispatchedCommands[1])
        assertEquals(EditorCommand.InsertText("가"), dispatchedCommands[2])
        assertEquals(EditorCommand.DeleteBackward, dispatchedCommands[3])
        assertEquals(EditorCommand.InsertText("각"), dispatchedCommands[4])

        assertFalse(handler.isComposing)
        assertEquals("", handler.composingText)
    }

    @Test
    fun `IME composing lifecycle - begin update cancel should rollback to begin snapshot`() {
        // 시나리오: 사용자가 "ㄱ" → "가" 입력 후 ESC 로 취소.
        handler.beginComposing("ㄱ")
        handler.updateComposing("가")
        dispatchedCommands.clear()

        handler.cancelComposing()

        // RollbackToSnapshot 1 회 dispatch.
        assertEquals(1, dispatchedCommands.size)
        val rollbackCommand = dispatchedCommands[0] as EditorCommand.RollbackToSnapshot
        // begin 시점에 보존된 snapshot — 사용자의 update 갱신은 무관.
        assertSame(fakeSnapshot, rollbackCommand.snapshot)
        // snapshotProvider 는 beginComposing 시 1 회만 호출.
        assertEquals(1, snapshotProviderCallCount)
    }

    @Test
    fun `commitText after composing finished should work correctly`() {
        // composing 끝낸 직후 직접 입력 (영문 / 하드웨어 키보드).
        handler.beginComposing("가")
        handler.commitComposing("가")
        dispatchedCommands.clear()

        handler.commitText("A")

        assertEquals(1, dispatchedCommands.size)
        assertEquals(EditorCommand.InsertText("A"), dispatchedCommands[0])
    }

    // =================================================================================
    // helper
    // =================================================================================

    /**
     * 단순 빈 [DocumentSnapshot] 생성 — RollbackToSnapshot dispatch 검증의 referential equality
     * 비교용이므로 내용 자체는 검증 영역 외.
     */
    private fun createFakeSnapshot(): DocumentSnapshot {
        val pageId = PageId.generate()
        val paragraphId = ParagraphId.generate()
        val cursor = Cursor(
            pageId = pageId,
            paragraphId = paragraphId,
            charOffset = 0
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = emptyList(),
            metadata = null
        )
        return DocumentSnapshot(
            document = document,
            cursor = cursor,
            selection = Selection.collapsed(cursor)
        )
    }
}
