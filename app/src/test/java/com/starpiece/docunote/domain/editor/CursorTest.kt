package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.layout.model.CursorAffinity
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue

/**
 * [Cursor] 의 invariant / equality / copy 동작 단위 테스트.
 *
 * Editor spec §3.1 의 invariant 를 검증합니다.
 */
class CursorTest {

    private val paragraphIdSample = ParagraphId("paragraph-001")

    @Test
    fun `cursor with non-negative charOffset is constructed`() {
        val cursor = Cursor(paragraphIdSample, charOffset = 0)
        assertEquals(0, cursor.charOffset)
    }

    @Test
    fun `cursor with positive charOffset is constructed`() {
        val cursor = Cursor(paragraphIdSample, charOffset = 42)
        assertEquals(42, cursor.charOffset)
    }

    @Test
    fun `cursor with negative charOffset throws IllegalArgumentException`() {
        assertThrows(IllegalArgumentException::class.java) {
            Cursor(paragraphIdSample, charOffset = -1)
        }
    }

    @Test
    fun `cursor data equality based on all fields`() {
        val cursorA = Cursor(paragraphIdSample, charOffset = 5)
        val cursorB = Cursor(paragraphIdSample, charOffset = 5)
        assertEquals(cursorA, cursorB)
    }

    @Test
    fun `cursor copy preserves init invariant validation`() {
        val original = Cursor(paragraphIdSample, charOffset = 5)
        assertThrows(IllegalArgumentException::class.java) {
            original.copy(charOffset = -10)
        }
    }

    // =================================================================================
    // affinity — 기본값·자동 equals·samePositionAs(ADR-0106)
    // =================================================================================

    @Test
    fun `affinity defaults to Downstream when omitted`() {
        val cursor = Cursor(paragraphIdSample, charOffset = 5)
        assertEquals(CursorAffinity.Downstream, cursor.affinity)
    }

    /** data class 자동 equals — affinity 도 동등 판정에 포함된다(ADR-0106, 좁히지 않는 기본형). */
    @Test
    fun `data equality distinguishes cursors that differ only in affinity`() {
        val upstream = Cursor(paragraphIdSample, charOffset = 5, affinity = CursorAffinity.Upstream)
        val downstream = Cursor(paragraphIdSample, charOffset = 5, affinity = CursorAffinity.Downstream)
        assertNotEquals(upstream, downstream)
    }

    /** [Cursor.samePositionAs] 는 affinity 무감 — 논리 위치만 같으면 true. */
    @Test
    fun `samePositionAs ignores affinity when paragraphId and charOffset match`() {
        val upstream = Cursor(paragraphIdSample, charOffset = 5, affinity = CursorAffinity.Upstream)
        val downstream = Cursor(paragraphIdSample, charOffset = 5, affinity = CursorAffinity.Downstream)
        assertTrue(upstream.samePositionAs(downstream))
    }

    @Test
    fun `samePositionAs is false when charOffset differs even with the same affinity`() {
        val a = Cursor(paragraphIdSample, charOffset = 5, affinity = CursorAffinity.Upstream)
        val b = Cursor(paragraphIdSample, charOffset = 6, affinity = CursorAffinity.Upstream)
        assertFalse(a.samePositionAs(b))
    }

    @Test
    fun `samePositionAs is false when paragraphId differs even with the same offset and affinity`() {
        val other = ParagraphId("paragraph-002")
        val a = Cursor(paragraphIdSample, charOffset = 5, affinity = CursorAffinity.Upstream)
        val b = Cursor(other, charOffset = 5, affinity = CursorAffinity.Upstream)
        assertFalse(a.samePositionAs(b))
    }
}
