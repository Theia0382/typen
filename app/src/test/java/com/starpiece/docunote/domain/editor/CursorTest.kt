package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.ParagraphId
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows

/**
 * [Cursor] 의 invariant / equality / copy 동작 단위 테스트.
 *
 * Editor v0.3 spec §3.1 의 invariant 를 검증합니다.
 */
class CursorTest {

    private val pageIdSample = PageId("page-001")
    private val paragraphIdSample = ParagraphId("paragraph-001")

    @Test
    fun `cursor with non-negative charOffset is constructed`() {
        val cursor = Cursor(pageIdSample, paragraphIdSample, charOffset = 0)
        assertEquals(0, cursor.charOffset)
    }

    @Test
    fun `cursor with positive charOffset is constructed`() {
        val cursor = Cursor(pageIdSample, paragraphIdSample, charOffset = 42)
        assertEquals(42, cursor.charOffset)
    }

    @Test
    fun `cursor with negative charOffset throws IllegalArgumentException`() {
        assertThrows(IllegalArgumentException::class.java) {
            Cursor(pageIdSample, paragraphIdSample, charOffset = -1)
        }
    }

    @Test
    fun `cursor data equality based on all fields`() {
        val cursorA = Cursor(pageIdSample, paragraphIdSample, charOffset = 5)
        val cursorB = Cursor(pageIdSample, paragraphIdSample, charOffset = 5)
        assertEquals(cursorA, cursorB)
    }

    @Test
    fun `cursor copy preserves init invariant validation`() {
        val original = Cursor(pageIdSample, paragraphIdSample, charOffset = 5)
        assertThrows(IllegalArgumentException::class.java) {
            original.copy(charOffset = -10)
        }
    }
}
