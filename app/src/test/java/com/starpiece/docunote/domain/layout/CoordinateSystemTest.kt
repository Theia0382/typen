package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.abs

/**
 * CoordinateSystem 단위 테스트
 *
 * P0 Critical - 좌표 변환 정확성 검증
 *
 * 검증 항목:
 * 1. 양방향 변환 정확성 (픽셀 ↔ EMU, 포인트 ↔ EMU)
 * 2. Round-trip 변환 정확성 (원래 값 복원)
 * 3. 경계값 처리 (0, 음수, 최대값)
 * 4. DPI 유효성 검증
 *
 * 허용 오차:
 * - 픽셀 변환: < 0.5 픽셀
 * - 포인트 변환: < 0.01 포인트
 */
class CoordinateSystemTest {

    // ========================================================================
    // Test 1-4: 양방향 변환 정확성 (Pixel ↔ EMU)
    // ========================================================================

    @Test
    fun `pixelToEMU should convert correctly for standard DPI`() {
        // Given: 표준 DPI 값
        val testCases = listOf(
            Triple(100f, 160f, 571_500),  // 100px @ 160 DPI
            Triple(100f, 320f, 285_750),  // 100px @ 320 DPI (2x density)
            Triple(50f, 160f, 285_750),   // 50px @ 160 DPI
            Triple(2560f, 480f, 4_876_800) // Full HD width @ 480 DPI
        )

        // When & Then: 변환 결과 검증
        testCases.forEach { (pixel, dpi, expectedEMU) ->
            val emu = CoordinateSystem.pixelToEMU(pixel, dpi)
            assertThat(emu).isEqualTo(expectedEMU)
        }
    }

    @Test
    fun `pixelToEMU and emuToPixel should be inverse operations`() {
        // Given: 다양한 픽셀 값과 DPI
        val testCases = listOf(
            100f to 160f,
            100f to 320f,
            50.5f to 160f,  // 소수점
            0f to 160f,     // 경계값
            2560f to 480f   // 최대값
        )

        // When & Then: 왕복 변환 후 원래 값 복원 검증
        testCases.forEach { (pixel, dpi) ->
            val emu = CoordinateSystem.pixelToEMU(pixel, dpi)
            val recovered = CoordinateSystem.emuToPixel(emu, dpi)

            // 허용 오차: 0.5 픽셀 이내
            val diff = abs(recovered - pixel)
            assertThat(diff).isLessThan(0.5f)
        }
    }

    // ========================================================================
    // Test 5-6: 양방향 변환 정확성 (Point ↔ EMU)
    // ========================================================================

    @Test
    fun `pointToEMU and emuToPoint should be inverse operations`() {
        // Given: 일반적인 폰트 크기
        val testPoints = listOf(8f, 10f, 12f, 14f, 16f, 18f, 22f, 24f, 36f)

        // When & Then: 왕복 변환 후 원래 값 복원 검증
        testPoints.forEach { point ->
            val emu = CoordinateSystem.pointToEMU(point)
            val recovered = CoordinateSystem.emuToPoint(emu)

            // 허용 오차: 0.01 포인트 이내
            val diff = abs(recovered - point)
            assertThat(diff).isLessThan(0.01f)
        }
    }

    @Test
    fun `cmToEMU and emuToCm should be inverse operations`() {
        // Given: A4 용지 크기 관련 값
        val testCm = listOf(1f, 2.54f, 10f, 21f, 29.7f) // 1cm, 1inch, A4 width, A4 height

        // When & Then: 왕복 변환 후 원래 값 복원 검증
        testCm.forEach { cm ->
            val emu = CoordinateSystem.cmToEMU(cm)
            val recovered = CoordinateSystem.emuToCm(emu)

            // 허용 오차: 0.001 cm 이내
            val diff = abs(recovered - cm)
            assertThat(diff).isLessThan(0.001f)
        }
    }

    // ========================================================================
    // Test 7-8: 경계값 및 예외 처리
    // ========================================================================

    @Test
    fun `zero values should convert to zero`() {
        // Given: 0 값
        val dpi = 160f

        // When & Then: 0 → 0 변환
        assertThat(CoordinateSystem.pixelToEMU(0f, dpi)).isEqualTo(0)
        assertThat(CoordinateSystem.emuToPixel(0, dpi)).isEqualTo(0f)
        assertThat(CoordinateSystem.pointToEMU(0f)).isEqualTo(0)
        assertThat(CoordinateSystem.emuToPoint(0)).isEqualTo(0f)
        assertThat(CoordinateSystem.cmToEMU(0f)).isEqualTo(0)
        assertThat(CoordinateSystem.emuToCm(0)).isEqualTo(0f)
    }

    @Test
    fun `invalid DPI should fallback to default DPI`() {
        // Given: 유효하지 않은 DPI 값
        val pixel = 100f

        // When: 음수 DPI, 0 DPI 사용
        val result1 = CoordinateSystem.pixelToEMU(pixel, -10f)
        val result2 = CoordinateSystem.pixelToEMU(pixel, 0f)

        // Then: DEFAULT_DPI (160) 사용 결과와 동일
        val expected = CoordinateSystem.pixelToEMU(pixel, CoordinateSystem.DEFAULT_DPI)
        assertThat(result1).isEqualTo(expected)
        assertThat(result2).isEqualTo(expected)
    }

    // ========================================================================
    // Bonus Tests: 추가 검증
    // ========================================================================

    @Test
    fun `pointsToPixels should convert correctly`() {
        // Given: 타이포그래피 폰트 크기
        val testCases = listOf(
            Triple(14f, 160f, 31.11f),  // 14pt @ 160 DPI
            Triple(14f, 320f, 62.22f),  // 14pt @ 320 DPI
            Triple(12f, 160f, 26.67f)   // 12pt @ 160 DPI
        )

        // When & Then: 변환 결과 검증
        testCases.forEach { (points, dpi, expectedPixels) ->
            val pixels = CoordinateSystem.pointsToPixels(points, dpi)

            // 허용 오차: 0.1 픽셀
            val diff = abs(pixels - expectedPixels)
            assertThat(diff).isLessThan(0.1f)
        }
    }

    @Test
    fun `very large values should not overflow`() {
        // Given: 매우 큰 픽셀 값
        val largePixel = 10_000f
        val dpi = 480f

        // When: 변환
        val emu = CoordinateSystem.pixelToEMU(largePixel, dpi)

        // Then: 오버플로우 없이 양수 값 반환
        assertThat(emu).isGreaterThan(0)
        assertThat(emu).isLessThan(Int.MAX_VALUE)
    }

    @Test
    fun `fractional pixels should be handled with precision`() {
        // Given: 소수점 픽셀 값
        val dpi = 160f
        val pixel1 = 100.0f
        val pixel2 = 100.1f
        val pixel3 = 100.5f

        // When: 변환
        val emu1 = CoordinateSystem.pixelToEMU(pixel1, dpi)
        val emu2 = CoordinateSystem.pixelToEMU(pixel2, dpi)
        val emu3 = CoordinateSystem.pixelToEMU(pixel3, dpi)

        // Then: 소수점 차이가 EMU에 반영
        assertThat(emu2).isGreaterThan(emu1)
        assertThat(emu3).isGreaterThan(emu2)
    }
}
