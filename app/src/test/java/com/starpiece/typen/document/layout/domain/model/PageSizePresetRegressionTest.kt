package com.starpiece.typen.document.layout.domain.model

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.PageSizePreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * PageSizePreset 회귀 테스트
 *
 * 검증 범위:
 * - **PSP-1**: A4 / A5 EMU 보정 (ISO 216 정확값)
 * - **PSP-2**: B5 / LETTER / LEGAL EMU 보정 (ISO 216 / ANSI A 정확값)
 * - **PSP-3**: PageSizePreset.fromDimensions() 정상 동작 회귀
 * - **PSP-4**: 보정 전 EMU 호환성 (CUSTOM fallback)
 *
 * 보정 근거:
 * - 1 mm = 36,000 EMU (com.starpiece.typen.document.Emu.PER_CM / 10)
 * - 1 inch = 914,400 EMU (com.starpiece.typen.document.Emu.PER_INCH)
 *
 * | Preset  | 정확값 EMU                 | 산출 |
 * |---------|----------------------------|------|
 * | A4      | 7,560,000 × 10,692,000     | 210 × 297 mm |
 * | A5      | 5,328,000 × 7,560,000      | 148 × 210 mm |
 * | B5      | 6,336,000 × 9,000,000      | 176 × 250 mm |
 * | LETTER  | 7,772,400 × 10,058,400     | 8.5 × 11 inch |
 * | LEGAL   | 7,772,400 × 12,801,600     | 8.5 × 14 inch |
 *
 * @see PageSizePreset
 */
class PageSizePresetRegressionTest {

    /**
     * **PSP-1**: A4 EMU 가 ISO 216 정확값 (210 × 297 mm)
     */
    @Test
    fun `PSP-1 A4 has corrected ISO 216 EMU`() {
        assertEquals("PSP-1: A4 widthEMU must be 7,560,000", 7_560_000, PageSizePreset.A4.widthEMU.value)
        assertEquals("PSP-1: A4 heightEMU must be 10,692,000", 10_692_000, PageSizePreset.A4.heightEMU.value)

        // mm 표시값은 변경 없음
        assertEquals("PSP-1: A4 widthMM remains 210f", 210f, PageSizePreset.A4.widthMM)
        assertEquals("PSP-1: A4 heightMM remains 297f", 297f, PageSizePreset.A4.heightMM)
    }

    /**
     * **PSP-1**: A5 EMU 가 ISO 216 정확값 (148 × 210 mm)
     */
    @Test
    fun `PSP-1 A5 has corrected ISO 216 EMU`() {
        assertEquals("PSP-1: A5 widthEMU must be 5,328,000", 5_328_000, PageSizePreset.A5.widthEMU.value)
        assertEquals("PSP-1: A5 heightEMU must be 7,560,000", 7_560_000, PageSizePreset.A5.heightEMU.value)

        // mm 표시값은 변경 없음
        assertEquals("PSP-1: A5 widthMM remains 148f", 148f, PageSizePreset.A5.widthMM)
        assertEquals("PSP-1: A5 heightMM remains 210f", 210f, PageSizePreset.A5.heightMM)
    }

    /**
     * **PSP-1 보강**: 보정 전 EMU 값과 명확히 다름을 확인
     */
    @Test
    fun `PSP-1 A4 and A5 must NOT use uncorrected legacy EMU`() {
        assertNotEquals(
            "PSP-1: A4.widthEMU must NOT be legacy 11,906,000",
            11_906_000,
            PageSizePreset.A4.widthEMU.value
        )
        assertNotEquals(
            "PSP-1: A4.heightEMU must NOT be legacy 16,838,000",
            11_906_000,
            PageSizePreset.A4.heightEMU.value
        )
        assertNotEquals(
            "PSP-1: A5.widthEMU must NOT be legacy 8,391,000",
            8_391_000,
            PageSizePreset.A5.widthEMU.value
        )
        assertNotEquals(
            "PSP-1: A5.heightEMU must NOT be legacy 11,906,000",
            11_906_000,
            PageSizePreset.A5.heightEMU.value
        )
    }

    /**
     * **PSP-1 정합성**: A5 의 height 가 A4 의 width 와 일치 (A5 = A4 × 1/2 ISO 216 규칙)
     */
    @Test
    fun `PSP-1 A5 height equals A4 width per ISO 216 halving rule`() {
        assertEquals(
            "PSP-1: A5.heightEMU must equal A4.widthEMU (ISO 216 halving rule)",
            PageSizePreset.A4.widthEMU,
            PageSizePreset.A5.heightEMU
        )
    }

    /**
     * **PSP-2** : B5 EMU 가 ISO 216 정확값 (176 × 250 mm)
     *
     * 산출: 176 mm × 36,000 EMU/mm = 6,336,000 EMU / 250 mm × 36,000 EMU/mm = 9,000,000 EMU
     */
    @Test
    fun `PSP-2 B5 has corrected ISO 216 EMU`() {
        assertEquals(
            "PSP-2: B5 widthEMU must be 6,336,000 (176mm × 36,000 EMU/mm)",
            6_336_000,
            PageSizePreset.B5.widthEMU.value
        )
        assertEquals(
            "PSP-2: B5 heightEMU must be 9,000,000 (250mm × 36,000 EMU/mm)",
            9_000_000,
            PageSizePreset.B5.heightEMU.value
        )

        // mm 표시값은 변경 없음
        assertEquals("PSP-2: B5 widthMM remains 176f", 176f, PageSizePreset.B5.widthMM)
        assertEquals("PSP-2: B5 heightMM remains 250f", 250f, PageSizePreset.B5.heightMM)
    }

    /**
     * **PSP-2** : LETTER EMU 가 ANSI A 정확값 (8.5 × 11 inch)
     *
     * 산출: 8.5 inch × 914,400 EMU/inch = 7,772,400 EMU / 11 inch × 914,400 EMU/inch = 10,058,400 EMU
     */
    @Test
    fun `PSP-2 LETTER has corrected ANSI A EMU`() {
        assertEquals(
            "PSP-2: LETTER widthEMU must be 7,772,400 (8.5in × 914,400 EMU/in)",
            7_772_400,
            PageSizePreset.LETTER.widthEMU.value
        )
        assertEquals(
            "PSP-2: LETTER heightEMU must be 10,058,400 (11in × 914,400 EMU/in)",
            10_058_400,
            PageSizePreset.LETTER.heightEMU.value
        )

        // mm 표시값은 변경 없음 (8.5in × 25.4mm/in = 215.9mm, 11in × 25.4mm/in = 279.4mm)
        assertEquals("PSP-2: LETTER widthMM remains 215.9f", 215.9f, PageSizePreset.LETTER.widthMM)
        assertEquals("PSP-2: LETTER heightMM remains 279.4f", 279.4f, PageSizePreset.LETTER.heightMM)
    }

    /**
     * **PSP-2** : LEGAL EMU 가 정확값 (8.5 × 14 inch)
     *
     * 산출: 8.5 inch × 914,400 EMU/inch = 7,772,400 EMU / 14 inch × 914,400 EMU/inch = 12,801,600 EMU
     */
    @Test
    fun `PSP-2 LEGAL has corrected EMU`() {
        assertEquals(
            "PSP-2: LEGAL widthEMU must be 7,772,400 (8.5in × 914,400 EMU/in)",
            7_772_400,
            PageSizePreset.LEGAL.widthEMU.value
        )
        assertEquals(
            "PSP-2: LEGAL heightEMU must be 12,801,600 (14in × 914,400 EMU/in)",
            12_801_600,
            PageSizePreset.LEGAL.heightEMU.value
        )

        // mm 표시값은 변경 없음 (14in × 25.4mm/in = 355.6mm)
        assertEquals("PSP-2: LEGAL widthMM remains 215.9f", 215.9f, PageSizePreset.LEGAL.widthMM)
        assertEquals("PSP-2: LEGAL heightMM remains 355.6f", 355.6f, PageSizePreset.LEGAL.heightMM)
    }

    /**
     * **PSP-2 보강** : B5 / LETTER / LEGAL 이 보정 전 (legacy) EMU 와 다름을 확인
     */
    @Test
    fun `PSP-2 B5 LETTER LEGAL must NOT use legacy pre-correction EMU`() {
        // B5 보정 전: 9,842,000 × 13,919,000
        assertNotEquals(
            "PSP-2: B5.widthEMU must NOT be legacy 9,842,000",
            9_842_000,
            PageSizePreset.B5.widthEMU.value
        )
        assertNotEquals(
            "PSP-2: B5.heightEMU must NOT be legacy 13,919,000",
            13_919_000,
            PageSizePreset.B5.heightEMU.value
        )

        // LETTER 보정 전: 10,972,800 × 14,198,400
        assertNotEquals(
            "PSP-2: LETTER.widthEMU must NOT be legacy 10,972,800",
            10_972_800,
            PageSizePreset.LETTER.widthEMU.value
        )
        assertNotEquals(
            "PSP-2: LETTER.heightEMU must NOT be legacy 14,198,400",
            14_198_400,
            PageSizePreset.LETTER.heightEMU.value
        )

        // LEGAL 보정 전: 10,972,800 × 18,288,000
        assertNotEquals(
            "PSP-2: LEGAL.widthEMU must NOT be legacy 10,972,800",
            10_972_800,
            PageSizePreset.LEGAL.widthEMU.value
        )
        assertNotEquals(
            "PSP-2: LEGAL.heightEMU must NOT be legacy 18,288,000",
            18_288_000,
            PageSizePreset.LEGAL.heightEMU.value
        )
    }

    /**
     * **PSP-2 정합성** : LETTER / LEGAL 의 width 가 동일 (둘 다 8.5 inch)
     */
    @Test
    fun `PSP-2 LETTER and LEGAL share 8_5 inch width per ANSI A`() {
        assertEquals(
            "PSP-2: LETTER.widthEMU must equal LEGAL.widthEMU (both 8.5 inch)",
            PageSizePreset.LETTER.widthEMU,
            PageSizePreset.LEGAL.widthEMU
        )
    }

    /**
     * **PSP-2 정합성** : CUSTOM 은 0 placeholder 유지
     */
    @Test
    fun `PSP-2 CUSTOM remains zero placeholder`() {
        assertEquals(0, PageSizePreset.CUSTOM.widthEMU.value)
        assertEquals(0, PageSizePreset.CUSTOM.heightEMU.value)
    }

    /**
     * **PSP-3**: fromDimensions() 가 보정된 A4 EMU 를 정상 매칭
     */
    @Test
    fun `PSP-3 fromDimensions matches corrected A4 EMU`() {
        val matched = PageSizePreset.fromDimensions(Emu(7_560_000), Emu(10_692_000))
        assertEquals(
            "PSP-3: fromDimensions(7,560,000, 10,692,000) must match A4",
            PageSizePreset.A4,
            matched
        )
    }

    /**
     * **PSP-3**: fromDimensions() 가 보정된 A5 EMU 를 정상 매칭
     */
    @Test
    fun `PSP-3 fromDimensions matches corrected A5 EMU`() {
        val matched = PageSizePreset.fromDimensions(Emu(5_328_000), Emu(7_560_000))
        assertEquals(
            "PSP-3: fromDimensions(5,328,000, 7,560,000) must match A5",
            PageSizePreset.A5,
            matched
        )
    }

    /**
     * **PSP-3** : fromDimensions 가 보정된 B5 EMU 를 정상 매칭
     */
    @Test
    fun `PSP-3 fromDimensions matches corrected B5 EMU`() {
        val matched = PageSizePreset.fromDimensions(Emu(6_336_000), Emu(9_000_000))
        assertEquals(
            "PSP-3: fromDimensions(6,336,000, 9,000,000) must match B5",
            PageSizePreset.B5,
            matched
        )
    }

    /**
     * **PSP-3** : fromDimensions 가 보정된 LETTER EMU 를 정상 매칭
     */
    @Test
    fun `PSP-3 fromDimensions matches corrected LETTER EMU`() {
        val matched = PageSizePreset.fromDimensions(Emu(7_772_400), Emu(10_058_400))
        assertEquals(
            "PSP-3: fromDimensions(7,772,400, 10,058,400) must match LETTER",
            PageSizePreset.LETTER,
            matched
        )
    }

    /**
     * **PSP-3** : fromDimensions 가 보정된 LEGAL EMU 를 정상 매칭
     */
    @Test
    fun `PSP-3 fromDimensions matches corrected LEGAL EMU`() {
        val matched = PageSizePreset.fromDimensions(Emu(7_772_400), Emu(12_801_600))
        assertEquals(
            "PSP-3: fromDimensions(7,772,400, 12,801,600) must match LEGAL",
            PageSizePreset.LEGAL,
            matched
        )
    }

    /**
     * **PSP-3 호환성**: 기존 .typen 의 legacy EMU (11,906,000) 는 더 이상 A4 로 매칭되지 않고
     * CUSTOM 으로 분류된다.
     *
     * 이는 알려진 사이드이펙트다 — v2 는 `preset` 필드를 저장하지 않으므로(PageSettings
     * 시그니처에 preset 없음), 표시용 프리셋 라벨은 [PageSizePreset.fromDimensions] 의
     * detection 경로가 유일하다. 이 EMU 로 저장된 문서를 로드하면 UI 프리셋 라벨은 실제로
     * CUSTOM 으로 표시된다 (pageSize 자체는 그대로 보존되어 페이지 크기는 동일).
     */
    @Test
    fun `PSP-3 fromDimensions returns CUSTOM for legacy A4 EMU`() {
        val matched = PageSizePreset.fromDimensions(Emu(11_906_000), Emu(16_838_000))
        assertEquals(
            "PSP-3: legacy 11,906,000 EMU is no longer A4 — falls to CUSTOM (compatibility note)",
            PageSizePreset.CUSTOM,
            matched
        )
    }

    /**
     * **PSP-3 회귀**: Landscape (swap) 매칭 정상 동작
     */
    @Test
    fun `PSP-3 fromDimensions matches A4 in landscape (swap)`() {
        val matched = PageSizePreset.fromDimensions(Emu(10_692_000), Emu(7_560_000))
        assertEquals(
            "PSP-3: A4 landscape (swap) must match A4",
            PageSizePreset.A4,
            matched
        )
    }

    /**
     * **PSP-3 회귀** : LETTER Landscape (swap) 매칭 정상 동작
     */
    @Test
    fun `PSP-3 fromDimensions matches LETTER in landscape (swap)`() {
        val matched = PageSizePreset.fromDimensions(Emu(10_058_400), Emu(7_772_400))
        assertEquals(
            "PSP-3: LETTER landscape (swap) must match LETTER",
            PageSizePreset.LETTER,
            matched
        )
    }

    /**
     * **PSP-3 강화**: wide A5 (7,560,000 x 5,328,000) 는 A5 halving rule
     * (A5.heightEMU == A4.widthEMU == 7,560,000) 과 오매칭하지 않고 A5 로 매칭한다.
     *
     * 손검산: A4 1절 (7,560,000, 10,692,000) 불일치 · A4 2절(swap) (10,692,000, 7,560,000)
     * 불일치 → A5 2절(swap) (7,560,000, 5,328,000) 일치 → A5.
     */
    @Test
    fun `PSP-3 fromDimensions matches wide A5 without A4 halving rule collision`() {
        val matched = PageSizePreset.fromDimensions(Emu(7_560_000), Emu(5_328_000))
        assertEquals(
            "PSP-3: wide A5 (7,560,000 x 5,328,000) must match A5, not A4 (halving rule collision)",
            PageSizePreset.A5,
            matched
        )
    }

    /**
     * **PSP-3 강화** : LEGAL Landscape (swap) 매칭 정상 동작
     */
    @Test
    fun `PSP-3 fromDimensions matches LEGAL in landscape (swap)`() {
        val matched = PageSizePreset.fromDimensions(Emu(12_801_600), Emu(7_772_400))
        assertEquals(
            "PSP-3: LEGAL landscape (swap) must match LEGAL",
            PageSizePreset.LEGAL,
            matched
        )
    }

    /**
     * **PSP-3 강화** : 정사각(8,000,000 x 8,000,000) 은 어떤 프리셋과도 일치하지 않아
     * CUSTOM 으로 fallback 한다 — 임의 형상 페이지의 라벨 판정 회귀 가드.
     */
    @Test
    fun `PSP-3 fromDimensions returns CUSTOM for square dimensions`() {
        val matched = PageSizePreset.fromDimensions(Emu(8_000_000), Emu(8_000_000))
        assertEquals(
            "PSP-3: square (8,000,000 x 8,000,000) must fall back to CUSTOM",
            PageSizePreset.CUSTOM,
            matched
        )
    }

    // ─────────────────────────────────────────────────────────────────────────
    // PSP-4: 보정 전 EMU 호환성
    //
    // 시나리오:  보정 전에 만들어진 .typen 이 보정 후 코드에서 로딩되는 경우
    // - PageSettings.pageSize(widthEmu/heightEmu, Long) 는 그대로 복원됨 (시각 영향 없음)
    // - fromDimensions() 호출 시 보정 전 EMU 는 CUSTOM 으로 fallback
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * **PSP-4** : 보정 전 B5 EMU 는 CUSTOM 으로 fallback
     */
    @Test
    fun `PSP-4 fromDimensions returns CUSTOM for legacy B5 EMU`() {
        val matched = PageSizePreset.fromDimensions(Emu(9_842_000), Emu(13_919_000))
        assertEquals(
            "PSP-4: legacy B5 EMU (9,842,000 × 13,919,000) falls to CUSTOM",
            PageSizePreset.CUSTOM,
            matched
        )
    }

    /**
     * **PSP-4** : 보정 전 LETTER EMU 는 CUSTOM 으로 fallback
     */
    @Test
    fun `PSP-4 fromDimensions returns CUSTOM for legacy LETTER EMU`() {
        val matched = PageSizePreset.fromDimensions(Emu(10_972_800), Emu(14_198_400))
        assertEquals(
            "PSP-4: legacy LETTER EMU (10,972,800 × 14,198,400) falls to CUSTOM",
            PageSizePreset.CUSTOM,
            matched
        )
    }

    /**
     * **PSP-4** : 보정 전 LEGAL EMU 는 CUSTOM 으로 fallback
     */
    @Test
    fun `PSP-4 fromDimensions returns CUSTOM for legacy LEGAL EMU`() {
        val matched = PageSizePreset.fromDimensions(Emu(10_972_800), Emu(18_288_000))
        assertEquals(
            "PSP-4: legacy LEGAL EMU (10,972,800 × 18,288,000) falls to CUSTOM",
            PageSizePreset.CUSTOM,
            matched
        )
    }
}
