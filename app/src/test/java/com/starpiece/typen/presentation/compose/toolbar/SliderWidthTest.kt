package com.starpiece.typen.presentation.compose.toolbar

import org.junit.Assert.assertEquals
import org.junit.Test
import com.starpiece.typen.document.Pt

/**
 * [snappedWidth] · [widthLabel] — 두께 Slider 의 커밋 값과 라벨이 가장 가까운 정수 pt 다.
 */
class SliderWidthTest {

    @Test
    fun `snappedWidth rounds to the nearest integer`() {
        assertEquals(7f, snappedWidth(Pt(7.0000005f)).value, 0f)
        assertEquals(8f, snappedWidth(Pt(7.9999995f)).value, 0f)
        assertEquals(3f, snappedWidth(Pt(3.4f)).value, 0f)
        assertEquals(4f, snappedWidth(Pt(3.5f)).value, 0f)
        assertEquals(1f, snappedWidth(Pt(1f)).value, 0f)
        assertEquals(20f, snappedWidth(Pt(20f)).value, 0f)
    }

    @Test
    fun `widthLabel shows the nearest integer pt`() {
        assertEquals("8pt", widthLabel(Pt(7.9999995f)))
        assertEquals("7pt", widthLabel(Pt(7.0000005f)))
        assertEquals("3pt", widthLabel(Pt(3f)))
        assertEquals("10pt", widthLabel(Pt(9.6f)))
    }
}
