package com.starpiece.docunote.domain.layout.model

import com.starpiece.docunote.BaseTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * PageSizePreset 회귀 테스트 (DOCUNOTE-99 Stage 1, D12 옵션 B)
 *
 * 검증 범위:
 * - **PSP-1**: PageSizePreset.A4 / A5 EMU 보정 (ISO 216 정확값)
 * - **PSP-2**: B5 / LETTER / LEGAL 은 본 이슈 범위 외 — 기존 EMU 보존 (영향 없음)
 * - **PSP-3**: PageSizePreset.fromDimensions() 정상 동작 회귀
 *
 * 보정 근거:
 * - 1 mm = 36,000 EMU
 * - A4: 210mm × 297mm = 7,560,000 × 10,692,000 EMU
 * - A5: 148mm × 210mm = 5,328,000 × 7,560,000 EMU
 *
 * @see PageSizePreset
 */
class PageSizePresetRegressionTest : BaseTest() {

    /**
     * **PSP-1**: A4 EMU 가 ISO 216 정확값 (210 × 297 mm)
     */
    @Test
    fun `PSP-1 A4 has corrected ISO 216 EMU`() {
        assertEquals("PSP-1: A4 widthEMU must be 7,560,000", 7_560_000, PageSizePreset.A4.widthEMU)
        assertEquals("PSP-1: A4 heightEMU must be 10,692,000", 10_692_000, PageSizePreset.A4.heightEMU)

        // mm 표시값은 변경 없음
        assertEquals("PSP-1: A4 widthMM remains 210f", 210f, PageSizePreset.A4.widthMM)
        assertEquals("PSP-1: A4 heightMM remains 297f", 297f, PageSizePreset.A4.heightMM)
    }

    /**
     * **PSP-1**: A5 EMU 가 ISO 216 정확값 (148 × 210 mm)
     */
    @Test
    fun `PSP-1 A5 has corrected ISO 216 EMU`() {
        assertEquals("PSP-1: A5 widthEMU must be 5,328,000", 5_328_000, PageSizePreset.A5.widthEMU)
        assertEquals("PSP-1: A5 heightEMU must be 7,560,000", 7_560_000, PageSizePreset.A5.heightEMU)

        // mm 표시값은 변경 없음
        assertEquals("PSP-1: A5 widthMM remains 148f", 148f, PageSizePreset.A5.widthMM)
        assertEquals("PSP-1: A5 heightMM remains 210f", 210f, PageSizePreset.A5.heightMM)
    }

    /**
     * **PSP-1 보강**: 보정 전 (v0.x) EMU 값과 명확히 다름을 확인
     */
    @Test
    fun `PSP-1 A4 and A5 must NOT use legacy v0_x EMU`() {
        assertNotEquals(
            "PSP-1: A4.widthEMU must NOT be legacy 11,906,000",
            11_906_000,
            PageSizePreset.A4.widthEMU
        )
        assertNotEquals(
            "PSP-1: A4.heightEMU must NOT be legacy 16,838,000",
            16_838_000,
            PageSizePreset.A4.heightEMU
        )
        assertNotEquals(
            "PSP-1: A5.widthEMU must NOT be legacy 8,391,000",
            8_391_000,
            PageSizePreset.A5.widthEMU
        )
        assertNotEquals(
            "PSP-1: A5.heightEMU must NOT be legacy 11,906,000",
            11_906_000,
            PageSizePreset.A5.heightEMU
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
     * **PSP-2**: B5 / LETTER / LEGAL 은 본 이슈 범위 외 — 기존 EMU 그대로 보존
     *
     * 후속 이슈에서 보정 예정 (Planning §3.2.1 표).
     */
    @Test
    fun `PSP-2 B5 EMU unchanged by DOCUNOTE-99 Stage 1`() {
        assertEquals(9_842_000, PageSizePreset.B5.widthEMU)
        assertEquals(13_919_000, PageSizePreset.B5.heightEMU)
    }

    @Test
    fun `PSP-2 LETTER EMU unchanged by DOCUNOTE-99 Stage 1`() {
        assertEquals(10_972_800, PageSizePreset.LETTER.widthEMU)
        assertEquals(14_198_400, PageSizePreset.LETTER.heightEMU)
    }

    @Test
    fun `PSP-2 LEGAL EMU unchanged by DOCUNOTE-99 Stage 1`() {
        assertEquals(10_972_800, PageSizePreset.LEGAL.widthEMU)
        assertEquals(18_288_000, PageSizePreset.LEGAL.heightEMU)
    }

    @Test
    fun `PSP-2 CUSTOM remains zero placeholder`() {
        assertEquals(0, PageSizePreset.CUSTOM.widthEMU)
        assertEquals(0, PageSizePreset.CUSTOM.heightEMU)
    }

    /**
     * **PSP-3**: fromDimensions() 가 보정된 A4 EMU 를 정상 매칭
     */
    @Test
    fun `PSP-3 fromDimensions matches corrected A4 EMU`() {
        val matched = PageSizePreset.fromDimensions(7_560_000, 10_692_000)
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
        val matched = PageSizePreset.fromDimensions(5_328_000, 7_560_000)
        assertEquals(
            "PSP-3: fromDimensions(5,328,000, 7,560,000) must match A5",
            PageSizePreset.A5,
            matched
        )
    }

    /**
     * **PSP-3 호환성**: 기존 .dnote 의 legacy EMU (11,906,000) 는 더 이상 A4 로 매칭되지 않고
     * CUSTOM 으로 분류된다.
     *
     * 이는 §12.3 호환성 정책의 알려진 사이드이펙트 — 기존 파일의 pageWidth/pageHeight 값은
     * 보존되지만, preset 필드는 직렬화된 enum 값 ("A4") 을 그대로 신뢰하므로 UI 동작은
     * 영향받지 않는다 (preset 필드가 SSoT, fromDimensions 는 detection fallback).
     */
    @Test
    fun `PSP-3 fromDimensions returns CUSTOM for legacy A4 EMU`() {
        val matched = PageSizePreset.fromDimensions(11_906_000, 16_838_000)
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
        val matched = PageSizePreset.fromDimensions(10_692_000, 7_560_000)
        assertEquals(
            "PSP-3: A4 landscape (swap) must match A4",
            PageSizePreset.A4,
            matched
        )
    }
}
