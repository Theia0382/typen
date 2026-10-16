package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import org.junit.Assert.assertThrows
import org.junit.Test
import kotlin.math.abs

/**
 * CoordinateSystem 단위 테스트 — 좌표 변환 정확성 검증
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
class CoordinateSystemTest : BaseTest() {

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
            2560f to 480f,  // 최대값
            100f to 240f,   // hdpi
            100f to 640f    // xxxhdpi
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

    @Test
    fun `origin maps to origin exactly in both directions for every density bucket`() {
        // 0 px ↔ 0 EMU 는 왕복 허용오차 없이 정확히 대응한다 — page-local 원점이 어느 밀도에서도 흔들리지 않는다.
        for (dpi in listOf(160f, 240f, 320f, 480f, 640f)) {
            assertThat(CoordinateSystem.pixelToEMU(0f, dpi)).isEqualTo(0L)
            assertThat(CoordinateSystem.emuToPixel(0L, dpi)).isEqualTo(0f)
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
        assertThat(CoordinateSystem.pixelToEMU(0f, dpi)).isEqualTo(0L)
        assertThat(CoordinateSystem.emuToPixel(0L, dpi)).isEqualTo(0f)
        assertThat(CoordinateSystem.pointToEMU(0f)).isEqualTo(0L)
        assertThat(CoordinateSystem.emuToPoint(0L)).isEqualTo(0f)
        assertThat(CoordinateSystem.cmToEMU(0f)).isEqualTo(0L)
        assertThat(CoordinateSystem.emuToCm(0L)).isEqualTo(0f)
    }

    @Test
    fun `invalid DPI should throw exception`() {
        // Given: 유효하지 않은 DPI 값
        val pixel = 100f

        // When & Then: 음수 DPI, 0 DPI 사용 시 예외 발생
        assertThrows(IllegalArgumentException::class.java) {
            CoordinateSystem.pixelToEMU(pixel, -10f)
        }
        assertThrows(IllegalArgumentException::class.java) {
            CoordinateSystem.pixelToEMU(pixel, 0f)
        }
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

    // ========================================================================
    // Test Input Validation: pointToEMU
    // ========================================================================

    @Test
    fun `pointToEMU should accept valid positive values`() {
        // Given: 정상 범위의 포인트 값
        val validPoints = listOf(0f, 6f, 12f, 14f, 72f, 144f, 1000f, 10000f)

        // When & Then: 예외 없이 변환 성공
        validPoints.forEach { point ->
            val emu = CoordinateSystem.pointToEMU(point)
            assertThat(emu).isAtLeast(0)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `pointToEMU should reject negative point`() {
        // Given: 음수 포인트 값
        val negativePoint = -10f

        // When: 변환 시도
        CoordinateSystem.pointToEMU(negativePoint)

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `pointToEMU should reject point larger than 10000`() {
        // Given: 최댓값 초과 포인트
        val tooLargePoint = 10001f

        // When: 변환 시도
        CoordinateSystem.pointToEMU(tooLargePoint)

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `pointToEMU should reject NaN`() {
        // Given: NaN 값
        val nanPoint = Float.NaN

        // When: 변환 시도
        CoordinateSystem.pointToEMU(nanPoint)

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `pointToEMU should reject positive infinity`() {
        // Given: Positive Infinite 값
        val infinitePoint = Float.POSITIVE_INFINITY

        // When: 변환 시도
        CoordinateSystem.pointToEMU(infinitePoint)

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `pointToEMU should reject negative infinity`() {
        // Given: Negative Infinite 값
        val infinitePoint = Float.NEGATIVE_INFINITY

        // When: 변환 시도
        CoordinateSystem.pointToEMU(infinitePoint)

        // Then: IllegalArgumentException 발생
    }

    // ========================================================================
    // Test Input Validation: cmToEMU
    // ========================================================================

    @Test
    fun `cmToEMU should accept valid positive values`() {
        // Given: 정상 범위의 cm 값
        val validCm = listOf(0f, 1f, 10f, 21f, 29.7f, 100f, 1000f)

        // When & Then: 예외 없이 변환 성공
        validCm.forEach { cm ->
            val emu = CoordinateSystem.cmToEMU(cm)
            assertThat(emu).isAtLeast(0)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `cmToEMU should reject negative cm`() {
        // Given: 음수 cm 값
        val negativeCm = -5f

        // When: 변환 시도
        CoordinateSystem.cmToEMU(negativeCm)

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `cmToEMU should reject cm larger than 1000`() {
        // Given: 최댓값 초과 cm
        val tooLargeCm = 1001f

        // When: 변환 시도
        CoordinateSystem.cmToEMU(tooLargeCm)

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `cmToEMU should reject NaN`() {
        // Given: NaN 값
        val nanCm = Float.NaN

        // When: 변환 시도
        CoordinateSystem.cmToEMU(nanCm)

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `cmToEMU should reject positive infinity`() {
        // Given: Positive Infinite 값
        val infiniteCm = Float.POSITIVE_INFINITY

        // When: 변환 시도
        CoordinateSystem.cmToEMU(infiniteCm)

        // Then: IllegalArgumentException 발생
    }

    // ========================================================================
    // Test Input Validation: emuToPoint
    // ========================================================================

    @Test
    fun `emuToPoint should accept valid non-negative EMU`() {
        // Given: 정상 범위의 EMU 값
        val validEmu = listOf(0L, 100_000L, 177_800L, 1_000_000L, Long.MAX_VALUE)

        // When & Then: 예외 없이 변환 성공
        validEmu.forEach { emu ->
            val point = CoordinateSystem.emuToPoint(emu)
            assertThat(point).isAtLeast(0f)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `emuToPoint should reject negative EMU`() {
        // Given: 음수 EMU 값
        val negativeEmu = -127000L

        // When: 변환 시도
        CoordinateSystem.emuToPoint(negativeEmu)

        // Then: IllegalArgumentException 발생
    }

    // ========================================================================
    // emuToPointRounded: 가장 가까운 정수 point (정확히 .5 는 올림)
    // ========================================================================

    @Test
    fun `emuToPointRounded rounds half up at the exact half point boundary`() {
        // 12,700 × 100 = 1,270,000 EMU = 100 pt. 절반 6,350 EMU = 0.5 pt.
        assertThat(CoordinateSystem.emuToPointRounded(1_270_000L + 6_349L)).isEqualTo(100L)
        assertThat(CoordinateSystem.emuToPointRounded(1_270_000L + 6_350L)).isEqualTo(101L)
        assertThat(CoordinateSystem.emuToPointRounded(1_270_000L)).isEqualTo(100L)
    }

    @Test
    fun `emuToPointRounded matches hand-rounded paper sizes`() {
        // A4 높이 10,692,000 = 12,700 × 841 + 11,300 → 841.8898 → 842, A4 폭 7,560,000 = 12,700 × 595 + 3,500 → 595.
        assertThat(CoordinateSystem.emuToPointRounded(10_692_000L)).isEqualTo(842L)
        assertThat(CoordinateSystem.emuToPointRounded(7_560_000L)).isEqualTo(595L)
        // 편집기 입력 상한 1,500 mm = 54,000,000 EMU = 12,700 × 4,251 + 12,300 → 4,251.9685 → 4,252.
        assertThat(CoordinateSystem.emuToPointRounded(54_000_000L)).isEqualTo(4_252L)
        assertThat(CoordinateSystem.emuToPointRounded(0L)).isEqualTo(0L)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `emuToPointRounded should reject negative EMU`() {
        CoordinateSystem.emuToPointRounded(-1L)
    }

    // ========================================================================
    // Test Input Validation: emuToCm
    // ========================================================================

    @Test
    fun `emuToCm should accept valid non-negative EMU`() {
        // Given: 정상 범위의 EMU 값
        val validEmu = listOf(0L, 360_000L, 914_400L, 10_000_000L, Long.MAX_VALUE)

        // When & Then: 예외 없이 변환 성공
        validEmu.forEach { emu ->
            val cm = CoordinateSystem.emuToCm(emu)
            assertThat(cm).isAtLeast(0f)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `emuToCm should reject negative EMU`() {
        // Given: 음수 EMU 값
        val negativeEmu = -360000L

        // When: 변환 시도
        CoordinateSystem.emuToCm(negativeEmu)

        // Then: IllegalArgumentException 발생
    }

    // ========================================================================
    // Edge Case Tests: 경계값 테스트
    // ========================================================================

    @Test
    fun `pointToEMU should handle boundary value zero`() {
        // Given: 경계값 0
        val result = CoordinateSystem.pointToEMU(0f)

        // Then: 0 EMU 반환
        assertThat(result).isEqualTo(0)
    }

    @Test
    fun `pointToEMU should handle boundary value max`() {
        // Given: 경계값 최댓값 10000
        val result = CoordinateSystem.pointToEMU(10000f)

        // Then: 정상 변환
        assertThat(result).isEqualTo(127_000_000)
    }

    @Test
    fun `cmToEMU should handle boundary value zero`() {
        // Given: 경계값 0
        val result = CoordinateSystem.cmToEMU(0f)

        // Then: 0 EMU 반환
        assertThat(result).isEqualTo(0)
    }

    @Test
    fun `cmToEMU should handle boundary value max`() {
        // Given: 경계값 최댓값 1000
        val result = CoordinateSystem.cmToEMU(1000f)

        // Then: 정상 변환
        assertThat(result).isEqualTo(360_000_000)
    }

    // ========================================================================
    // pixelToEMU NaN/Infinite 검증 테스트
    // ========================================================================

    @Test
    fun `pixelToEMU should accept valid positive pixels`() {
        // Given: 정상 범위의 픽셀 값
        val validPixels = listOf(0f, 1f, 100f, 1920f, 2560f, 3840f)
        val dpi = 320f

        // When & Then: 예외 없이 변환 성공
        validPixels.forEach { pixel ->
            val emu = CoordinateSystem.pixelToEMU(pixel, dpi)
            assertThat(emu).isAtLeast(0)
        }
    }

    @Test
    fun `pixelToEMU should accept negative pixels (clamped by caller)`() {
        // Given: 음수 픽셀 값 (클램핑은 호출자 책임)
        val negativePixel = -100f
        val dpi = 320f

        // When: 변환 시도
        val emu = CoordinateSystem.pixelToEMU(negativePixel, dpi)

        // Then: 예외 없이 변환 (음수 EMU 반환 가능)
        // 음수 EMU 는 page-local 좌표의 합법 값이다(owner page 왼쪽 · 위로 돌출한 element)
        assertThat(emu).isLessThan(0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `pixelToEMU should reject NaN pixel`() {
        // Given: NaN 픽셀 값
        val nanPixel = Float.NaN
        val dpi = 320f

        // When: 변환 시도
        CoordinateSystem.pixelToEMU(nanPixel, dpi)

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `pixelToEMU should reject positive infinity pixel`() {
        // Given: Positive Infinite 픽셀 값
        val infinitePixel = Float.POSITIVE_INFINITY
        val dpi = 320f

        // When: 변환 시도
        CoordinateSystem.pixelToEMU(infinitePixel, dpi)

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `pixelToEMU should reject negative infinity pixel`() {
        // Given: Negative Infinite 픽셀 값
        val infinitePixel = Float.NEGATIVE_INFINITY
        val dpi = 320f

        // When: 변환 시도
        CoordinateSystem.pixelToEMU(infinitePixel, dpi)

        // Then: IllegalArgumentException 발생
    }

    @Test
    fun `pixelToEMU exception message should include invalid value`() {
        // Given: NaN 픽셀 값
        val nanPixel = Float.NaN
        val dpi = 320f

        // When: 변환 시도 및 예외 캡처
        try {
            CoordinateSystem.pixelToEMU(nanPixel, dpi)
            org.junit.Assert.fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            // Then: 예외 메시지에 "NaN" 포함
            assertThat(e.message).contains("NaN")
            assertThat(e.message).contains("pixel")
        }
    }

    // ========================================================================
    // pixelToEMU 범위 검증 테스트
    // ========================================================================

    @Test
    fun `pixelToEMU should log warning for negative pixel in DEBUG build`() {
        // Given: 음수 픽셀 값
        val negativePixel = -100f
        val dpi = 320f

        // When: 변환 실행 (DEBUG 빌드에서 로그 출력 예상)
        val emu = CoordinateSystem.pixelToEMU(negativePixel, dpi)

        // Then: 예외 없이 변환 (로그 확인은 수동)
        assertThat(emu).isLessThan(0)
    }

    @Test
    fun `pixelToEMU should accept arbitrarily large pixel value`() {
        // Given: 매우 큰 픽셀 값 (content-space 좌표는 screen dimension 제한 없음)
        val largePixel = 50_000f
        val dpi = 320f

        // When: 변환 실행
        val emu = CoordinateSystem.pixelToEMU(largePixel, dpi)

        // Then: 정상 변환 (큰 content-space 좌표는 허용됨) — 독립 손계산: 50,000 × (914,400/320)
        //   = 142,875,000 (수학값). Float32 는 이 크기에서 16 단위 해상도라 142,875,000 은 두
        //   후보(142,874,992 / 142,875,008)의 정중앙 tie 이고 round-half-even 이 짝수 가수인
        //   142,875,008 을 택한다 — 프로덕션 산식을 재호출하지 않은 독립 리터럴이다.
        assertThat(emu).isEqualTo(142_875_008L)
    }

    @Test
    fun `pixelToEMU should accept pixels within normal range without warning`() {
        // Given: 정상 범위 픽셀 값
        val normalPixels = listOf(0f, 100f, 1920f, 3840f, 10_000f)
        val dpi = 320f

        // When & Then: 예외 및 경고 없이 변환 (로그 확인)
        normalPixels.forEach { pixel ->
            val emu = CoordinateSystem.pixelToEMU(pixel, dpi)
            assertThat(emu).isAtLeast(0)
        }
    }

    @Test
    fun `pixelToEMU should handle boundary value zero without warning`() {
        // Given: 경계값 0
        val zeroPixel = 0f
        val dpi = 320f

        // When: 변환 실행
        val emu = CoordinateSystem.pixelToEMU(zeroPixel, dpi)

        // Then: 0 EMU 반환 (경고 없음)
        assertThat(emu).isEqualTo(0)
    }

    // ========================================================================
    //  : EMU_PER_MM 신규 const 검증
    // ========================================================================

    @Test
    fun `EMU_PER_MM should equal EMU_PER_CM divided by 10`() {
        // Given/When: EMU SSoT 자기 일관성
        val expected = CoordinateSystem.EMU_PER_CM / 10

        // Then: 정확값 = 36,000 EMU
        assertThat(CoordinateSystem.EMU_PER_MM).isEqualTo(expected)
        assertThat(CoordinateSystem.EMU_PER_MM).isEqualTo(36_000)
    }

    @Test
    fun `EMU_PER_MM should match ISO IEC 29500 1mm definition`() {
        // Given: ISO/IEC 29500 표준 (1 inch = 914,400 EMU = 25.4 mm)
        // When: 1 mm = 1/25.4 inch = 914,400 / 25.4 EMU
        val isoExpected = (CoordinateSystem.EMU_PER_INCH / 25.4f).toInt()

        // Then: 36_000 EMU 정확값 (반올림 차이 ±1 허용)
        val diff = abs(CoordinateSystem.EMU_PER_MM - isoExpected)
        assertThat(diff).isAtMost(1)
    }

    // 정합: PageSettings.companion.EMU_PER_MM 폐기 (Page-First Domain Model) — SSoT 는
    // CoordinateSystem.EMU_PER_MM 단일 위치 . 위임 검증 자체가 무의미해진
    // 다음의 test 는 EMU_PER_MM SSoT 단일 위치만 직접 검증한다.
    @Test
    fun `CoordinateSystem EMU_PER_MM is SSoT for mm-to-EMU conversion`() {
        // Then: 1 mm = 36,000 EMU (ISO/IEC 29500 EMU 표준 + 메트릭 cm 변환 정합)
        assertThat(CoordinateSystem.EMU_PER_MM).isEqualTo(36_000)
        assertThat(CoordinateSystem.EMU_PER_CM / 10).isEqualTo(CoordinateSystem.EMU_PER_MM)
    }
}
