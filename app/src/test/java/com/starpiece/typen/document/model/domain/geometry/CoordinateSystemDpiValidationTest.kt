package com.starpiece.typen.document.model.domain.geometry

import org.junit.Assert.*
import org.junit.Test

/**
 * DPI 검증([CoordinateSystem.requireValidDPI]) 단위 테스트
 *
 * DPI 검증의 정상 케이스 및 예외 케이스를 검증합니다.
 */
class CoordinateSystemDpiValidationTest {

    // ========================================================================
    // requireValidDPI() 테스트
    // ========================================================================

    @Test
    fun `requireValidDPI - 정상 범위 값`() {
        assertEquals(160f, CoordinateSystem.requireValidDPI(160f), 0.01f)
        assertEquals(320f, CoordinateSystem.requireValidDPI(320f), 0.01f)
        assertEquals(480f, CoordinateSystem.requireValidDPI(480f), 0.01f)
        assertEquals(640f, CoordinateSystem.requireValidDPI(640f), 0.01f)
    }

    @Test
    fun `requireValidDPI - NaN 입력 시 예외 발생`() {
        val exception = assertThrows(IllegalArgumentException::class.java) {
            CoordinateSystem.requireValidDPI(Float.NaN, "testDPI")
        }
        assertTrue(exception.message!!.contains("testDPI must not be NaN"))
    }

    @Test
    fun `requireValidDPI - 양의 무한대 입력 시 예외 발생`() {
        val exception = assertThrows(IllegalArgumentException::class.java) {
            CoordinateSystem.requireValidDPI(Float.POSITIVE_INFINITY, "testDPI")
        }
        assertTrue(exception.message!!.contains("testDPI must not be Infinite"))
    }

    @Test
    fun `requireValidDPI - MIN_DPI 미만 입력 시 예외 발생`() {
        val exception = assertThrows(IllegalArgumentException::class.java) {
            CoordinateSystem.requireValidDPI(50f, "testDPI")
        }
        assertTrue(exception.message!!.contains("testDPI below minimum"))
    }

    @Test
    fun `requireValidDPI - PDF 표준 DPI(72f) 허용 (DOCUNOTE-99 Stage 6 Hotfix)`() {
        // PDF 표준 (1 point = 1/72 inch) DPI=72f 가 거부되지 않아야 함
        // PdfFormat.RASTER_DPI 와 정합
        assertEquals(72f, CoordinateSystem.requireValidDPI(72f), 0.01f)
    }

    @Test
    fun `requireValidDPI - 71f는 거부 (MIN_DPI=72 경계 직전)`() {
        val exception = assertThrows(IllegalArgumentException::class.java) {
            CoordinateSystem.requireValidDPI(71f, "testDPI")
        }
        assertTrue(exception.message!!.contains("testDPI below minimum"))
    }

    @Test
    fun `requireValidDPI - MAX_DPI 초과 입력 시 예외 발생`() {
        val exception = assertThrows(IllegalArgumentException::class.java) {
            CoordinateSystem.requireValidDPI(1000f, "testDPI")
        }
        assertTrue(exception.message!!.contains("testDPI exceeds maximum"))
    }

    @Test
    fun `requireValidDPI - 경계값 테스트 - MIN_DPI는 허용`() {
        assertEquals(100f, CoordinateSystem.requireValidDPI(100f), 0.01f)
    }

    @Test
    fun `requireValidDPI - 경계값 테스트 - MAX_DPI는 허용`() {
        assertEquals(800f, CoordinateSystem.requireValidDPI(800f), 0.01f)
    }
}
