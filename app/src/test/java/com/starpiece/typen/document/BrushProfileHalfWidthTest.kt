package com.starpiece.typen.document

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.PenType
import org.junit.Test

/**
 * 손글씨 획의 잉크 반폭(EMU) — [com.starpiece.typen.document.BrushProfile.halfWidthEmu] · [com.starpiece.typen.document.BrushProfile.maxHalfWidthEmu].
 *
 * 기대값은 손으로 계산한 리터럴이다(1pt = 12,700 EMU). 굵기 = 기본 굵기 × 필압 계수 × 배율 — 형광펜 배율 3,
 * 압력 펜 필압 계수 0.2 + 0.8 × 필압.
 *
 * | ID | 입력 | 기대 |
 * |----|------|------|
 * | G1-2a | 형광펜 10 | 190,500 EMU (잉크 30pt 의 절반 15pt) |
 * | G1-2b | 펜 2 | 12,700 EMU (1pt) |
 * | G1-2c | 압력 펜 10 · 필압 0.5 | 38,100 EMU (6pt 의 절반 3pt) |
 * | G1-2d | 압력 펜 10 상한 | 63,500 EMU (10pt 의 절반 5pt) |
 * | G1-2e | 압력 펜 10 · 필압 1.5 · −0.2 (범위 밖) | 63,500 · 12,700 EMU (0..1 로 잘림 — 예외 없음) |
 */
class BrushProfileHalfWidthTest {

    @Test
    fun `G1-2a highlighter half width includes its width multiplier`() {
        assertThat(PenType.HIGHLIGHTER.profile.halfWidthEmu(Pt(10f), 0.5f).value).isEqualTo(190_500L)
    }

    @Test
    fun `G1-2b pen half width is half the base width`() {
        assertThat(PenType.PEN.profile.halfWidthEmu(Pt(2f), 0.5f).value).isEqualTo(12_700L)
    }

    @Test
    fun `G1-2c pressure pen half width follows the point pressure`() {
        assertThat(PenType.PRESSURE_PEN.profile.halfWidthEmu(Pt(10f), 0.5f).value).isEqualTo(38_100L)
    }

    @Test
    fun `G1-2d max half width is the full pressure width`() {
        assertThat(PenType.PRESSURE_PEN.profile.maxHalfWidthEmu(Pt(10f)).value).isEqualTo(63_500L)
        assertThat(PenType.HIGHLIGHTER.profile.maxHalfWidthEmu(Pt(10f)).value).isEqualTo(190_500L)
    }

    @Test
    fun `G1-2e out of range stored pressure is clamped instead of throwing`() {
        assertThat(PenType.PRESSURE_PEN.profile.halfWidthEmu(Pt(10f), 1.5f).value).isEqualTo(63_500L)
        assertThat(PenType.PRESSURE_PEN.profile.halfWidthEmu(Pt(10f), -0.2f).value).isEqualTo(12_700L)
    }
}
