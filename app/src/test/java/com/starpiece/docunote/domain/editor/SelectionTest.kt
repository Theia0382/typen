package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.layout.model.CursorAffinity
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

/**
 * [Selection] 의 isCollapsed / start / end / collapsed factory 단위 테스트.
 *
 * Editor spec §3.2 의 정책을 검증합니다.
 */
class SelectionTest {

    private val paragraphIdAlpha = ParagraphId("paragraph-alpha")
    private val paragraphIdBeta = ParagraphId("paragraph-beta")

    @Test
    fun `isCollapsed is true when anchor and focus point to same paragraph and charOffset`() {
        val cursor = Cursor(paragraphIdAlpha, charOffset = 5)
        val selection = Selection(cursor, cursor)
        assertTrue(selection.isCollapsed)
    }

    @Test
    fun `isCollapsed is false when charOffset differs`() {
        val anchor = Cursor(paragraphIdAlpha, charOffset = 5)
        val focus = Cursor(paragraphIdAlpha, charOffset = 10)
        assertFalse(Selection(anchor, focus).isCollapsed)
    }

    /** [Cursor.samePositionAs] 로 접으므로 affinity 만 다른 anchor/focus 는 여전히 collapsed. */
    @Test
    fun `isCollapsed is true when anchor and focus share the same logical position but differ only in affinity`() {
        val anchor = Cursor(paragraphIdAlpha, charOffset = 5, affinity = CursorAffinity.Upstream)
        val focus = Cursor(paragraphIdAlpha, charOffset = 5, affinity = CursorAffinity.Downstream)
        assertTrue(Selection(anchor, focus).isCollapsed)
    }

    @Test
    fun `start and end resolve correctly for same-paragraph forward selection`() {
        val anchor = Cursor(paragraphIdAlpha, charOffset = 3)
        val focus = Cursor(paragraphIdAlpha, charOffset = 12)
        val selection = Selection(anchor, focus)
        assertEquals(anchor, selection.start())
        assertEquals(focus, selection.end())
    }

    @Test
    fun `start and end resolve correctly for same-paragraph reverse selection`() {
        val anchor = Cursor(paragraphIdAlpha, charOffset = 12)
        val focus = Cursor(paragraphIdAlpha, charOffset = 3)
        val selection = Selection(anchor, focus)
        assertEquals(focus, selection.start())
        assertEquals(anchor, selection.end())
    }

    @Test
    fun `collapsed factory produces selection with anchor equal to focus`() {
        val cursor = Cursor(paragraphIdBeta, charOffset = 7)
        val collapsed = Selection.collapsed(cursor)
        assertEquals(cursor, collapsed.anchor)
        assertEquals(cursor, collapsed.focus)
        assertTrue(collapsed.isCollapsed)
    }
}
