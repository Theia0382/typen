package com.starpiece.docunote.domain.layout

import org.junit.Assert.*
import org.junit.Test

/**
 * CoordinateValidator 단위 테스트
 *
 * 모든 검증 함수의 정상 케이스 및 예외 케이스를 검증합니다.
 */
class CoordinateValidatorTest {

    // ========================================================================
    // requireValidScreenCoordinate() 테스트
    // ========================================================================

    @Test
    fun `requireValidScreenCoordinate - 정상 범위 값`() {
        // 예외 발생하지 않아야 함
        CoordinateValidator.requireValidScreenCoordinate(0f, "test")
        CoordinateValidator.requireValidScreenCoordinate(100f, "test")
        CoordinateValidator.requireValidScreenCoordinate(1920f, "test")
        CoordinateValidator.requireValidScreenCoordinate(3840f, "test")
        CoordinateValidator.requireValidScreenCoordinate(10000f, "test")
    }

    @Test
    fun `requireValidScreenCoordinate - NaN 입력 시 예외 발생`() {
        val exception = assertThrows(IllegalArgumentException::class.java) {
            CoordinateValidator.requireValidScreenCoordinate(Float.NaN, "testParam")
        }
        assertTrue(exception.message!!.contains("testParam must not be NaN"))
    }

    @Test
    fun `requireValidScreenCoordinate - 양의 무한대 입력 시 예외 발생`() {
        val exception = assertThrows(IllegalArgumentException::class.java) {
            CoordinateValidator.requireValidScreenCoordinate(Float.POSITIVE_INFINITY, "testParam")
        }
        assertTrue(exception.message!!.contains("testParam must not be Infinite"))
    }

    @Test
    fun `requireValidScreenCoordinate - 음의 무한대 입력 시 예외 발생`() {
        val exception = assertThrows(IllegalArgumentException::class.java) {
            CoordinateValidator.requireValidScreenCoordinate(Float.NEGATIVE_INFINITY, "testParam")
        }
        assertTrue(exception.message!!.contains("testParam must not be Infinite"))
    }

    // 주의: DEBUG 빌드에서만 최대값 검증 수행
    // RELEASE 빌드에서는 이 테스트가 실패할 수 있음 (BuildConfig.DEBUG = false)
    // 테스트 실행 시 DEBUG 빌드로 실행해야 함

    // ========================================================================
    // requireValidEMU() 테스트
    // ========================================================================

    @Test
    fun `requireValidEMU - 정상 범위 값`() {
        // 예외 발생하지 않아야 함
        CoordinateValidator.requireValidEMU(0, "test")
        CoordinateValidator.requireValidEMU(1000, "test")
        CoordinateValidator.requireValidEMU(1_000_000, "test")
        CoordinateValidator.requireValidEMU(10_000_000, "test")
        CoordinateValidator.requireValidEMU(100_000_000, "test")
    }

    @Test
    fun `requireValidEMU - 음수 입력 시 예외 발생`() {
        val exception = assertThrows(IllegalArgumentException::class.java) {
            CoordinateValidator.requireValidEMU(-1, "testEMU")
        }
        assertTrue(exception.message!!.contains("testEMU must be non-negative: -1"))
    }

    @Test
    fun `requireValidEMU - 경계값 테스트 - 0은 허용`() {
        // 예외 발생하지 않아야 함
        CoordinateValidator.requireValidEMU(0, "test")
    }

    @Test
    fun `requireValidEMU - 경계값 테스트 - MAX_EMU_COORDINATE는 허용`() {
        // 예외 발생하지 않아야 함
        CoordinateValidator.requireValidEMU(CoordinateValidator.MAX_EMU_COORDINATE, "test")
    }

    // 주의: DEBUG 빌드에서만 최대값 검증 수행

    // ========================================================================
    // requireValidDPI() 테스트
    // ========================================================================

    @Test
    fun `requireValidDPI - 정상 범위 값`() {
        assertEquals(160f, CoordinateValidator.requireValidDPI(160f), 0.01f)
        assertEquals(320f, CoordinateValidator.requireValidDPI(320f), 0.01f)
        assertEquals(480f, CoordinateValidator.requireValidDPI(480f), 0.01f)
        assertEquals(640f, CoordinateValidator.requireValidDPI(640f), 0.01f)
    }

    @Test
    fun `requireValidDPI - NaN 입력 시 예외 발생`() {
        val exception = assertThrows(IllegalArgumentException::class.java) {
            CoordinateValidator.requireValidDPI(Float.NaN, "testDPI")
        }
        assertTrue(exception.message!!.contains("testDPI must not be NaN"))
    }

    @Test
    fun `requireValidDPI - 양의 무한대 입력 시 예외 발생`() {
        val exception = assertThrows(IllegalArgumentException::class.java) {
            CoordinateValidator.requireValidDPI(Float.POSITIVE_INFINITY, "testDPI")
        }
        assertTrue(exception.message!!.contains("testDPI must not be Infinite"))
    }

    @Test
    fun `requireValidDPI - MIN_DPI 미만 입력 시 예외 발생`() {
        val exception = assertThrows(IllegalArgumentException::class.java) {
            CoordinateValidator.requireValidDPI(50f, "testDPI")
        }
        assertTrue(exception.message!!.contains("testDPI below minimum"))
    }

    @Test
    fun `requireValidDPI - PDF 표준 DPI(72f) 허용 (DOCUNOTE-99 Stage 6 Hotfix)`() {
        // PDF 표준 (1 point = 1/72 inch) DPI=72f 가 거부되지 않아야 함
        // PdfRenderingStackFactory.PDF_DPI 와 정합
        assertEquals(72f, CoordinateValidator.requireValidDPI(72f), 0.01f)
    }

    @Test
    fun `requireValidDPI - 71f는 거부 (MIN_DPI=72 경계 직전)`() {
        val exception = assertThrows(IllegalArgumentException::class.java) {
            CoordinateValidator.requireValidDPI(71f, "testDPI")
        }
        assertTrue(exception.message!!.contains("testDPI below minimum"))
    }

    @Test
    fun `requireValidDPI - MAX_DPI 초과 입력 시 예외 발생`() {
        val exception = assertThrows(IllegalArgumentException::class.java) {
            CoordinateValidator.requireValidDPI(1000f, "testDPI")
        }
        assertTrue(exception.message!!.contains("testDPI exceeds maximum"))
    }

    @Test
    fun `requireValidDPI - 경계값 테스트 - MIN_DPI는 허용`() {
        assertEquals(100f, CoordinateValidator.requireValidDPI(100f), 0.01f)
    }

    @Test
    fun `requireValidDPI - 경계값 테스트 - MAX_DPI는 허용`() {
        assertEquals(800f, CoordinateValidator.requireValidDPI(800f), 0.01f)
    }
}
