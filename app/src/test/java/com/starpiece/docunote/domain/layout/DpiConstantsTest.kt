package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import org.junit.Test

/**
 * DpiConstants 단위 테스트
 *
 * DOCUNOTE-146 Stage 1 — DPI 등식 SSoT 검증.
 *
 * 검증 항목:
 * 1. [DpiConstants.densityToDpi] 변환 정확성 (mdpi / xhdpi / xxhdpi)
 * 2. [DpiConstants.dpiToDensity] 역변환 정확성
 * 3. [DpiConstants.DEFAULT_DENSITY_DPI] 값 정확성
 * 4. [DpiConstants.DEFAULT_DENSITY_DPI] == [CoordinateSystem.DEFAULT_DPI] 위임 (D2)
 * 5. Round-trip 변환 정확성
 *
 * 허용 오차: 0f (정수 등식 변환이므로 정확값 비교)
 */
class DpiConstantsTest : BaseTest() {

    // ========================================================================
    // Test 1-3: densityToDpi 변환 정확성
    // ========================================================================

    @Test
    fun `densityToDpi should return 160 for density 1_0 (mdpi)`() {
        // Given: mdpi density
        val density = 1.0f

        // When
        val dpi = DpiConstants.densityToDpi(density)

        // Then: Android default DPI bucket
        assertThat(dpi).isEqualTo(160f)
    }

    @Test
    fun `densityToDpi should return 320 for density 2_0 (xhdpi)`() {
        // Given: xhdpi density
        val density = 2.0f

        // When
        val dpi = DpiConstants.densityToDpi(density)

        // Then
        assertThat(dpi).isEqualTo(320f)
    }

    @Test
    fun `densityToDpi should return 480 for density 3_0 (xxhdpi)`() {
        // Given: xxhdpi density
        val density = 3.0f

        // When
        val dpi = DpiConstants.densityToDpi(density)

        // Then
        assertThat(dpi).isEqualTo(480f)
    }

    // ========================================================================
    // Test 4-6: dpiToDensity 역변환 정확성
    // ========================================================================

    @Test
    fun `dpiToDensity should return 1_0 for 160 DPI (mdpi)`() {
        // Given: mdpi DPI
        val dpi = 160f

        // When
        val density = DpiConstants.dpiToDensity(dpi)

        // Then
        assertThat(density).isEqualTo(1.0f)
    }

    @Test
    fun `dpiToDensity should return 0_45 for 72 DPI (PDF standard)`() {
        // Given: PDF 표준 DPI (72)
        val dpi = 72f

        // When
        val density = DpiConstants.dpiToDensity(dpi)

        // Then: 72 / 160 = 0.45
        assertThat(density).isEqualTo(0.45f)
    }

    @Test
    fun `dpiToDensity should return 2_0 for 320 DPI (xhdpi)`() {
        // Given: xhdpi DPI
        val dpi = 320f

        // When
        val density = DpiConstants.dpiToDensity(dpi)

        // Then
        assertThat(density).isEqualTo(2.0f)
    }

    // ========================================================================
    // Test 7: DEFAULT_DENSITY_DPI 값 정확성
    // ========================================================================

    @Test
    fun `DEFAULT_DENSITY_DPI should equal 160f (Android mdpi bucket)`() {
        // When & Then
        assertThat(DpiConstants.DEFAULT_DENSITY_DPI).isEqualTo(160f)
    }

    // ========================================================================
    // Test 8: D2 위임 검증 — DEFAULT_DENSITY_DPI 가 CoordinateSystem.DEFAULT_DPI 를 재export
    // ========================================================================

    @Test
    fun `DEFAULT_DENSITY_DPI should delegate to CoordinateSystem_DEFAULT_DPI (D2)`() {
        // Given: D2 결정 — DpiConstants 는 CoordinateSystem 위임
        // When & Then: 두 SSoT 가 동일 값을 공유 (한쪽 변경 시 자동 동기화)
        assertThat(DpiConstants.DEFAULT_DENSITY_DPI)
            .isEqualTo(CoordinateSystem.DEFAULT_DPI)
    }

    // ========================================================================
    // Test 9-10: Round-trip 변환 정확성
    // ========================================================================

    @Test
    fun `density should round-trip through densityToDpi and dpiToDensity`() {
        // Given: 다양한 density factor
        val densities = listOf(0.75f, 1.0f, 1.5f, 2.0f, 2.625f, 3.0f, 4.0f)

        // When & Then: density → dpi → density 변환 결과가 원본과 동일
        densities.forEach { original ->
            val dpi = DpiConstants.densityToDpi(original)
            val recovered = DpiConstants.dpiToDensity(dpi)
            assertThat(recovered).isEqualTo(original)
        }
    }

    @Test
    fun `dpi should round-trip through dpiToDensity and densityToDpi`() {
        // Given: 다양한 DPI 값
        val dpis = listOf(72f, 120f, 160f, 240f, 320f, 480f, 640f)

        // When & Then: dpi → density → dpi 변환 결과가 원본과 동일
        dpis.forEach { original ->
            val density = DpiConstants.dpiToDensity(original)
            val recovered = DpiConstants.densityToDpi(density)
            assertThat(recovered).isEqualTo(original)
        }
    }
}
