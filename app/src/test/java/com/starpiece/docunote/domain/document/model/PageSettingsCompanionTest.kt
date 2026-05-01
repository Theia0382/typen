package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.MarginPreset
import com.starpiece.docunote.domain.layout.model.PageSizePreset
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * PageSettings.Companion SSoT sync 검증 테스트 (DOCUNOTE-146 Stage 5, D8)
 *
 * 검증 범위:
 * - **PSC-1**: `DEFAULT_PAGE_WIDTH` == `PageSizePreset.A4.widthEMU` (단일 변경점 강제)
 * - **PSC-2**: `DEFAULT_PAGE_HEIGHT` == `PageSizePreset.A4.heightEMU` (단일 변경점 강제)
 * - **PSC-3**: `DEFAULT_MARGIN` == `MarginPreset.NORMAL.topEMU` 등 4면 (단일 변경점 강제)
 * - **PSC-4**: `EMU_PER_MM` == `CoordinateSystem.EMU_PER_CM / 10` (SSoT 위임 검증)
 * - **PSC-5**: 새 `PageSettings()` 인스턴스가 위 default const 값을 그대로 채택
 *
 * # 도입 배경
 *
 * Planning §3.6 (D8 SSoT 강제):
 * - `PageSettings.pageWidth` 등 default value 가 직접 literal (`7_560_000`) 이어서
 *   `PageSizePreset.A4.widthEMU` 와 두 곳 SSoT 가 공존하던 문제를 해결.
 * - Companion 의 `DEFAULT_*` const 가 `PageSizePreset` / `MarginPreset` 의 값을 미러링하고,
 *   본 테스트가 sync 를 강제하여 향후 누군가 한쪽만 보정 시 즉시 검출.
 *
 * # 단일 변경점 정책
 *
 * 향후 `PageSizePreset.A4` 또는 `MarginPreset.NORMAL` 보정 시:
 * 1. 해당 enum entry 의 EMU 값 보정
 * 2. `PageSettings.Companion.DEFAULT_*` 도 동시 보정
 * 3. 본 테스트가 PASS 되어야 sync 보장
 *
 * @see PageSettings
 * @see PageSizePreset
 * @see MarginPreset
 * @see CoordinateSystem
 */
class PageSettingsCompanionTest : BaseTest() {

    /**
     * **PSC-1**: `DEFAULT_PAGE_WIDTH` 가 `PageSizePreset.A4.widthEMU` 와 일치
     *
     * Planning §3.6.2 — 두 SSoT (PageSettings.companion vs PageSizePreset.A4) 간 sync 강제.
     * 향후 `PageSizePreset.A4` 보정 시 `DEFAULT_PAGE_WIDTH` 도 보정하지 않으면 본 테스트 실패.
     */
    @Test
    fun `PSC-1 DEFAULT_PAGE_WIDTH must match PageSizePreset_A4_widthEMU`() {
        assertEquals(
            "PSC-1: DEFAULT_PAGE_WIDTH must mirror PageSizePreset.A4.widthEMU (D8 SSoT)",
            PageSizePreset.A4.widthEMU,
            PageSettings.DEFAULT_PAGE_WIDTH
        )
    }

    /**
     * **PSC-2**: `DEFAULT_PAGE_HEIGHT` 가 `PageSizePreset.A4.heightEMU` 와 일치
     */
    @Test
    fun `PSC-2 DEFAULT_PAGE_HEIGHT must match PageSizePreset_A4_heightEMU`() {
        assertEquals(
            "PSC-2: DEFAULT_PAGE_HEIGHT must mirror PageSizePreset.A4.heightEMU (D8 SSoT)",
            PageSizePreset.A4.heightEMU,
            PageSettings.DEFAULT_PAGE_HEIGHT
        )
    }

    /**
     * **PSC-3**: `DEFAULT_MARGIN` 이 `MarginPreset.NORMAL` 의 모든 4면 EMU 와 일치
     *
     * `MarginPreset.NORMAL` 의 top/bottom/left/right 는 모두 동일 값 (`1_440_000`) 이므로
     * 단일 const `DEFAULT_MARGIN` 이 4면 모두 미러링하면 충분.
     */
    @Test
    fun `PSC-3 DEFAULT_MARGIN must match MarginPreset_NORMAL all four sides`() {
        assertEquals(
            "PSC-3: DEFAULT_MARGIN must mirror MarginPreset.NORMAL.topEMU (D8 SSoT)",
            MarginPreset.NORMAL.topEMU,
            PageSettings.DEFAULT_MARGIN
        )
        assertEquals(
            "PSC-3: DEFAULT_MARGIN must mirror MarginPreset.NORMAL.bottomEMU",
            MarginPreset.NORMAL.bottomEMU,
            PageSettings.DEFAULT_MARGIN
        )
        assertEquals(
            "PSC-3: DEFAULT_MARGIN must mirror MarginPreset.NORMAL.leftEMU",
            MarginPreset.NORMAL.leftEMU,
            PageSettings.DEFAULT_MARGIN
        )
        assertEquals(
            "PSC-3: DEFAULT_MARGIN must mirror MarginPreset.NORMAL.rightEMU",
            MarginPreset.NORMAL.rightEMU,
            PageSettings.DEFAULT_MARGIN
        )
    }

    /**
     * **PSC-4**: `EMU_PER_MM` 가 `CoordinateSystem.EMU_PER_CM / 10` 와 일치
     *
     * Planning §3.6 — `1mm = 1cm / 10` 미러링. Stage 7 에서 `CoordinateSystem.EMU_PER_MM`
     * 신규 도입 시 위임 방향으로 정리 예정이지만, 본 Stage 에서는 두 값 sync 만 강제.
     */
    @Test
    fun `PSC-4 EMU_PER_MM must equal CoordinateSystem_EMU_PER_CM_div_10`() {
        assertEquals(
            "PSC-4: PageSettings.EMU_PER_MM must mirror CoordinateSystem.EMU_PER_CM / 10",
            CoordinateSystem.EMU_PER_CM / 10,
            PageSettings.EMU_PER_MM
        )
    }

    /**
     * **PSC-5**: 새 `PageSettings()` 인스턴스가 `DEFAULT_*` const 값을 그대로 채택
     *
     * Stage 5 변경 (default value 를 const 위임으로 전환) 후 동작 검증.
     * `PageSettingsRegressionTest.PS-1` 이 literal 값 (`7_560_000`) 을 검증한다면,
     * 본 테스트는 const 위임 자체가 정상 동작하는지 검증.
     */
    @Test
    fun `PSC-5 new PageSettings instance uses DEFAULT_ const values`() {
        val settings = PageSettings()

        assertEquals(
            "PSC-5: pageWidth default must equal DEFAULT_PAGE_WIDTH",
            PageSettings.DEFAULT_PAGE_WIDTH,
            settings.pageWidth
        )
        assertEquals(
            "PSC-5: pageHeight default must equal DEFAULT_PAGE_HEIGHT",
            PageSettings.DEFAULT_PAGE_HEIGHT,
            settings.pageHeight
        )
        assertEquals(
            "PSC-5: marginTop default must equal DEFAULT_MARGIN",
            PageSettings.DEFAULT_MARGIN,
            settings.marginTop
        )
        assertEquals(
            "PSC-5: marginBottom default must equal DEFAULT_MARGIN",
            PageSettings.DEFAULT_MARGIN,
            settings.marginBottom
        )
        assertEquals(
            "PSC-5: marginLeft default must equal DEFAULT_MARGIN",
            PageSettings.DEFAULT_MARGIN,
            settings.marginLeft
        )
        assertEquals(
            "PSC-5: marginRight default must equal DEFAULT_MARGIN",
            PageSettings.DEFAULT_MARGIN,
            settings.marginRight
        )
    }
}
