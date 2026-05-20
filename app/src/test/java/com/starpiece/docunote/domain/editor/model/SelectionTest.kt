package com.starpiece.docunote.domain.editor.model

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.Selection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Selection data class 단위 테스트 — v2 Page-First Domain Model 정합.
 *
 * # DOCUNOTE-178 Stage 4 — v1 → v2 mapping
 *
 * v1 Selection 의 `Single` (단일 Paragraph + startOffset / endOffset) / `Multi` (paragraphs
 * list + startOffset / endOffset) sealed 구조는 v2 에서 폐기되었습니다 (Editor spec v0.3
 * §3.2, UDQ-2 = C). v2 Selection 은 단순 두 [Cursor] (anchor / focus) 쌍 immutable
 * data class 입니다.
 *
 * v1 의 `getSelectedText()` / `contains(offset)` / `length` / `isEmpty` / `normalize()`
 * 등의 메서드 동작은 v2 에서 `Document` 와 `Selection` 을 받는 외부 helper 또는
 * `EditorEngine.querySelectionBounds(...)` 의 `SelectionFragment` 산출 영역으로 위임
 * 됩니다 — Selection entity 단독 책임이 아닙니다 (Domain Layer 순수성).
 *
 * 본 테스트는 v2 Selection 의 핵심 invariant 만 검증합니다:
 * - `Selection.collapsed(cursor)` 가 anchor == focus 인 Selection 생성
 * - `isCollapsed` 동작
 * - 동일 paragraph 안 `start()` / `end()` 순서 보장
 */
class SelectionTest : BaseTest() {

    private val pageId = PageId("page-001")
    private val paragraphId = ParagraphId("para-001")

    @Test
    fun `collapsed selection - anchor equals focus`() {
        // Given
        val cursor = Cursor(pageId = pageId, paragraphId = paragraphId, charOffset = 5)

        // When
        val selection = Selection.collapsed(cursor)

        // Then
        assertTrue(selection.isCollapsed)
        assertEquals(cursor, selection.anchor)
        assertEquals(cursor, selection.focus)
    }

    @Test
    fun `non-collapsed selection - anchor differs from focus`() {
        // Given
        val anchor = Cursor(pageId = pageId, paragraphId = paragraphId, charOffset = 0)
        val focus = Cursor(pageId = pageId, paragraphId = paragraphId, charOffset = 5)

        // When
        val selection = Selection(anchor, focus)

        // Then
        assertFalse(selection.isCollapsed)
    }

    @Test
    fun `start and end - same paragraph forward selection`() {
        // Given: anchor 가 focus 보다 앞 (charOffset 작음)
        val anchor = Cursor(pageId = pageId, paragraphId = paragraphId, charOffset = 2)
        val focus = Cursor(pageId = pageId, paragraphId = paragraphId, charOffset = 7)
        val selection = Selection(anchor, focus)

        // Then
        assertEquals(anchor, selection.start())
        assertEquals(focus, selection.end())
    }

    @Test
    fun `start and end - same paragraph reverse selection`() {
        // Given: anchor 가 focus 보다 뒤 (charOffset 큼)
        val anchor = Cursor(pageId = pageId, paragraphId = paragraphId, charOffset = 9)
        val focus = Cursor(pageId = pageId, paragraphId = paragraphId, charOffset = 3)
        val selection = Selection(anchor, focus)

        // Then: charOffset 작은 쪽이 start
        assertEquals(focus, selection.start())
        assertEquals(anchor, selection.end())
    }

    @Test
    fun `start and end - cross paragraph returns anchor and focus as-is`() {
        // Given: 다른 paragraph (start/end 정렬은 호출자 책임 — Document 인자 helper)
        val paragraphIdA = ParagraphId("para-A")
        val paragraphIdB = ParagraphId("para-B")
        val anchor = Cursor(pageId = pageId, paragraphId = paragraphIdA, charOffset = 5)
        val focus = Cursor(pageId = pageId, paragraphId = paragraphIdB, charOffset = 2)
        val selection = Selection(anchor, focus)

        // Then: cross-paragraph 의 경우 anchor / focus 그대로
        assertEquals(anchor, selection.start())
        assertEquals(focus, selection.end())
    }

    @Test
    fun `data class equality and copy`() {
        // Given
        val anchor = Cursor(pageId = pageId, paragraphId = paragraphId, charOffset = 0)
        val focus = Cursor(pageId = pageId, paragraphId = paragraphId, charOffset = 5)
        val selectionA = Selection(anchor, focus)
        val selectionB = Selection(anchor, focus)

        // Then: data class equality
        assertEquals(selectionA, selectionB)

        // copy 동작
        val newFocus = Cursor(pageId = pageId, paragraphId = paragraphId, charOffset = 10)
        val selectionC = selectionA.copy(focus = newFocus)
        assertEquals(anchor, selectionC.anchor)
        assertEquals(newFocus, selectionC.focus)
    }
}
