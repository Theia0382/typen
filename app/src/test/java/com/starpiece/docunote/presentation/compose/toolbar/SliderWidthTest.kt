package com.starpiece.docunote.presentation.compose.toolbar

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * [snappedWidth] · [widthLabel] — 두께 Slider 의 커밋 값과 라벨이 가장 가까운 정수 pt 다.
 */
class SliderWidthTest {

    @Test
    fun `snappedWidth rounds to the nearest integer`() {
        assertEquals(7f, snappedWidth(7.0000005f), 0f)
        assertEquals(8f, snappedWidth(7.9999995f), 0f)
        assertEquals(3f, snappedWidth(3.4f), 0f)
        assertEquals(4f, snappedWidth(3.5f), 0f)
        assertEquals(1f, snappedWidth(1f), 0f)
        assertEquals(20f, snappedWidth(20f), 0f)
    }

    @Test
    fun `widthLabel shows the nearest integer pt`() {
        assertEquals("8pt", widthLabel(7.9999995f))
        assertEquals("7pt", widthLabel(7.0000005f))
        assertEquals("3pt", widthLabel(3f))
        assertEquals("10pt", widthLabel(9.6f))
    }
}
