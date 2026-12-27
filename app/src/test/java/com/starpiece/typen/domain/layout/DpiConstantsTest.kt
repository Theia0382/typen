package com.starpiece.typen.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.geometry.CoordinateSystem
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Test

/**
 * DpiConstants 단위 테스트
 *
 *   — DPI 등식 SSoT 검증.
 *
 * 검증 항목:
 * 1. [DpiConstants.densityToDpi] 변환 정확성 (mdpi / xhdpi / xxhdpi)
 * 3. [DpiConstants.DEFAULT_DENSITY_DPI] 값 정확성
 * 4. [DpiConstants.DEFAULT_DENSITY_DPI] == [CoordinateSystem.DEFAULT_DPI] 위임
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
    // Test 7: DEFAULT_DENSITY_DPI 값 정확성
    // ========================================================================

    @Test
    fun `DEFAULT_DENSITY_DPI should equal 160f (Android mdpi bucket)`() {
        // When & Then
        assertThat(DpiConstants.DEFAULT_DENSITY_DPI).isEqualTo(160f)
    }

    // ========================================================================
    // Test 8: 위임 검증 — DEFAULT_DENSITY_DPI 가 CoordinateSystem.DEFAULT_DPI 를 재export
    // ========================================================================

    @Test
    fun `DEFAULT_DENSITY_DPI should delegate to CoordinateSystem_DEFAULT_DPI`() {
        // Given: DpiConstants 는 CoordinateSystem 에 위임한다
        // When & Then: 두 SSoT 가 동일 값을 공유 (한쪽 변경 시 자동 동기화)
        assertThat(DpiConstants.DEFAULT_DENSITY_DPI)
            .isEqualTo(CoordinateSystem.DEFAULT_DPI)
    }
}
