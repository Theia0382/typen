package com.starpiece.docunote.domain.handwriting.brush

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.handwriting.model.PenType
import org.junit.Test

/**
 * [StrokeInkExtent] — 손글씨 획의 잉크 반폭(EMU).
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
class StrokeInkExtentTest : BaseTest() {

    @Test
    fun `G1-2a highlighter half width includes its width multiplier`() {
        assertThat(StrokeInkExtent.halfWidthEmu(PenType.HIGHLIGHTER, 10f, 0.5f)).isEqualTo(190_500L)
    }

    @Test
    fun `G1-2b pen half width is half the base width`() {
        assertThat(StrokeInkExtent.halfWidthEmu(PenType.PEN, 2f, 0.5f)).isEqualTo(12_700L)
    }

    @Test
    fun `G1-2c pressure pen half width follows the point pressure`() {
        assertThat(StrokeInkExtent.halfWidthEmu(PenType.PRESSURE_PEN, 10f, 0.5f)).isEqualTo(38_100L)
    }

    @Test
    fun `G1-2d max half width is the full pressure width`() {
        assertThat(StrokeInkExtent.maxHalfWidthEmu(PenType.PRESSURE_PEN, 10f)).isEqualTo(63_500L)
        assertThat(StrokeInkExtent.maxHalfWidthEmu(PenType.HIGHLIGHTER, 10f)).isEqualTo(190_500L)
    }

    @Test
    fun `G1-2e out of range stored pressure is clamped instead of throwing`() {
        assertThat(StrokeInkExtent.halfWidthEmu(PenType.PRESSURE_PEN, 10f, 1.5f)).isEqualTo(63_500L)
        assertThat(StrokeInkExtent.halfWidthEmu(PenType.PRESSURE_PEN, 10f, -0.2f)).isEqualTo(12_700L)
    }
}
