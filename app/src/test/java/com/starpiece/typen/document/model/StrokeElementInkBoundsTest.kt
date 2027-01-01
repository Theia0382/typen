package com.starpiece.typen.document.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.model.domain.testing.testStroke
import org.junit.Test
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.StackingTier
import com.starpiece.typen.document.model.StrokeElement

/**
 * 획 잉크 경계([PageElement.inkBoundsEmu] 의 획 갈래) — 렌더 곡선 · 끝 캡 · 반폭이 넘지 않는 상한.
 *
 * 기대값은 손으로 계산한 리터럴이다(프로덕션 상수 · 산식을 재사용하지 않는다). 2 pt 획의 반폭 상한 `h` = 1 pt = 12,700 EMU,
 * 걸러내기 거리 상한 `δ` = ⌈1.01 × max(0.5 px @ 72 dpi = 6,350, 0.5 × h = 6,350)⌉ = 6,414, LOD 허용 오차 `T` = 1,440.
 *
 * | 획 | 계산 | 기대 |
 * |---|---|---|
 * | PEN 직선 (0,0) · (127,000, 0) · (254,000, 0) | 가운데 점은 LOD 가 솎음 — 곡선 상자 = 점 범위, 여유 `h + T` = 14,140 | (−14,140, −14,140, 268,140, 14,140) |
 * | PEN 꺾임 (0,0) · (254,000, 0) · (0, 25,400) | 가운데 점의 y 벌어짐 25,400 × 1/6 = 4,233.3 → 곡선 상자 위 −4,234 | (−14,140, −18,374, 268,140, 39,540) |
 * | PRESSURE_PEN 직선 | 배수 5/2 → 31,750 + T = 33,190 | (−33,190, −33,190, 287,190, 33,190) |
 * | ERASER 꺾임 | 그리지 않음 — 점 범위 + h | (−12,700, −12,700, 266,700, 38,100) |
 */
class StrokeElementInkBoundsTest {

    private fun stroke(penType: PenType, vararg points: Pair<Long, Long>): StrokeElement = testStroke(
        id = ElementId.generate(),
        bounds = RectEMU(
            Emu(points.minOf { it.first }), Emu(points.minOf { it.second }), Emu(points.maxOf { it.first }), Emu(maxOf(points.maxOf { it.second }, 1L))
        ),
        zOrder = StackingTier.HANDWRITING.zOrder,
        penType = penType,
        color = 0xFF000000.toInt(),
        baseWidth = 2f,
        points = points.mapIndexed { i, (x, y) -> StrokePoint(x = Emu(x), y = Emu(y), pressure = 0.5f, timestamp = i.toLong()) }
    )

    @Test
    fun `a straight pen stroke adds only the half width and the lod tolerance`() {
        val ink = stroke(PenType.PEN, 0L to 0L, 127_000L to 0L, 254_000L to 0L).inkBoundsEmu()

        assertThat(ink).isEqualTo(RectEMU(Emu(-14_140L), Emu(-14_140L), Emu(268_140L), Emu(14_140L)))
    }

    @Test
    fun `a bent pen stroke includes the curve overshoot beyond its points`() {
        val ink = stroke(PenType.PEN, 0L to 0L, 254_000L to 0L, 0L to 25_400L).inkBoundsEmu()

        assertThat(ink).isEqualTo(RectEMU(Emu(-14_140L), Emu(-18_374L), Emu(268_140L), Emu(39_540L)))
    }

    @Test
    fun `a pressure pen stroke widens by five halves of the half width for its outline and caps`() {
        val ink = stroke(PenType.PRESSURE_PEN, 0L to 0L, 127_000L to 0L, 254_000L to 0L).inkBoundsEmu()

        assertThat(ink).isEqualTo(RectEMU(Emu(-33_190L), Emu(-33_190L), Emu(287_190L), Emu(33_190L)))
    }

    @Test
    fun `an eraser stroke keeps its point bounds widened by the half width`() {
        val ink = stroke(PenType.ERASER, 0L to 0L, 254_000L to 0L, 0L to 25_400L).inkBoundsEmu()

        assertThat(ink).isEqualTo(RectEMU(Emu(-12_700L), Emu(-12_700L), Emu(266_700L), Emu(38_100L)))
    }
}
