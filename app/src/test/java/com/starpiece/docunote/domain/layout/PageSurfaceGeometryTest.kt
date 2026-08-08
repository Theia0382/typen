package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Orientation
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * [PageSurfaceGeometry] 단위 테스트 (PSG-1~6).
 *
 * 독립 리터럴 기대값(production 산식 재유도 금지) — 값의 출처는 Planning Worklog 부록 A
 * (변환식 `px = EMU * 72 / 914,400`, A4/A5/Landscape fit 재계산).
 *
 * 허용오차: 치수·offset ±0.01, scale ±1e-5.
 */
class PageSurfaceGeometryTest : BaseTest() {

    private val dimensionTolerance = 0.01f
    private val scaleTolerance = 1e-5f

    // ========================================================================
    // PSG-1/2 — orientedPageSize
    // ========================================================================

    @Test
    fun `PSG-1 orientedPageSize returns pageSize unchanged for Portrait`() {
        val settings = PageSettings(pageSize = PageSize.A4, orientation = Orientation.Portrait)

        val oriented = PageSurfaceGeometry.orientedPageSize(settings)

        assertThat(oriented.widthEmu).isEqualTo(7_560_000L)
        assertThat(oriented.heightEmu).isEqualTo(10_692_000L)
    }

    @Test
    fun `PSG-2 orientedPageSize swaps width and height for Landscape`() {
        val settings = PageSettings(pageSize = PageSize.A4, orientation = Orientation.Landscape)

        val oriented = PageSurfaceGeometry.orientedPageSize(settings)

        assertThat(oriented.widthEmu).isEqualTo(10_692_000L)
        assertThat(oriented.heightEmu).isEqualTo(7_560_000L)
    }

    // ========================================================================
    // PSG-3~5 — computeContainPlacement (A4 / A5 / Landscape A4, marginFactor=1f)
    // ========================================================================

    @Test
    fun `PSG-3 computeContainPlacement A4 portrait 400x560 surface is height-binding`() {
        // A4 세로 595.2756 x 841.8898 px @ 72dpi, 표면 400x560, marginFactor=1f.
        val placement = PageSurfaceGeometry.computeContainPlacement(
            surfaceWidthPx = 400f,
            surfaceHeightPx = 560f,
            pageWidthPx = 595.2756f,
            pageHeightPx = 841.8898f,
            marginFactor = 1f
        )

        assertThat(placement.scale).isWithin(scaleTolerance).of(0.665170f)
        assertThat(placement.offsetXpx).isWithin(dimensionTolerance).of(2.0202f)
        assertThat(placement.offsetYpx).isWithin(dimensionTolerance).of(0f)
    }

    @Test
    fun `PSG-4 computeContainPlacement A5 400x560 surface stays below 1_0 upper bound`() {
        // A5 419.5276 x 595.2756 px @ 72dpi, 표면 400x560. 무-clamp — 상한 미적용 확인.
        val placement = PageSurfaceGeometry.computeContainPlacement(
            surfaceWidthPx = 400f,
            surfaceHeightPx = 560f,
            pageWidthPx = 419.5276f,
            pageHeightPx = 595.2756f,
            marginFactor = 1f
        )

        assertThat(placement.scale).isWithin(scaleTolerance).of(0.940741f)
        assertThat(placement.offsetXpx).isWithin(dimensionTolerance).of(2.6667f)
        assertThat(placement.offsetYpx).isWithin(dimensionTolerance).of(0f)
    }

    @Test
    fun `PSG-5 computeContainPlacement Landscape A4 400x560 surface is width-binding`() {
        // orientedPageSize(Landscape A4) 841.8898 x 595.2756 px @ 72dpi, 표면 400x560.
        val placement = PageSurfaceGeometry.computeContainPlacement(
            surfaceWidthPx = 400f,
            surfaceHeightPx = 560f,
            pageWidthPx = 841.8898f,
            pageHeightPx = 595.2756f,
            marginFactor = 1f
        )

        assertThat(placement.scale).isWithin(scaleTolerance).of(0.475122f)
        assertThat(placement.offsetXpx).isWithin(dimensionTolerance).of(0f)
        assertThat(placement.offsetYpx).isWithin(dimensionTolerance).of(138.5859f)
    }

    // ========================================================================
    // PSG-6 — marginFactor 0.92 케이스 (Editor 여백 계수 재사용 확인) + require 위반
    // ========================================================================

    @Test
    fun `PSG-6a computeContainPlacement applies non-default marginFactor`() {
        // marginFactor=0.92 는 (surface * 0.92 / page) 로 각 항에 곱해져 scale 이 비례 축소된다.
        // widthFit=(400*0.92)/595.2756=0.618421..., heightFit=(560*0.92)/841.8898=0.611957...
        val placement = PageSurfaceGeometry.computeContainPlacement(
            surfaceWidthPx = 400f,
            surfaceHeightPx = 560f,
            pageWidthPx = 595.2756f,
            pageHeightPx = 841.8898f,
            marginFactor = 0.92f
        )

        assertThat(placement.scale).isWithin(scaleTolerance).of(0.611957f)
    }

    @Test
    fun `PSG-6b computeContainPlacement rejects non-positive surfaceWidthPx`() {
        assertThrows(IllegalArgumentException::class.java) {
            PageSurfaceGeometry.computeContainPlacement(
                surfaceWidthPx = 0f,
                surfaceHeightPx = 560f,
                pageWidthPx = 595.2756f,
                pageHeightPx = 841.8898f
            )
        }
    }

    @Test
    fun `PSG-6c computeContainPlacement rejects non-positive pageHeightPx`() {
        assertThrows(IllegalArgumentException::class.java) {
            PageSurfaceGeometry.computeContainPlacement(
                surfaceWidthPx = 400f,
                surfaceHeightPx = 560f,
                pageWidthPx = 595.2756f,
                pageHeightPx = -1f
            )
        }
    }
}
