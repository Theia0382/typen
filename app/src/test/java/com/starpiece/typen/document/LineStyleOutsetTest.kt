package com.starpiece.typen.document

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.LineCap
import com.starpiece.typen.document.LineDash
import com.starpiece.typen.document.LineJoin
import com.starpiece.typen.document.LineStyle
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.ShapeType
import org.junit.Test

/**
 * 선 잉크 돌출([LineStyle.outsetEmu] · [LineStyle.shapeOutsetEmu]) 단위 테스트 — 선 잉크의 축 방향 최대 돌출량(보수적 상한) 산식.
 *
 * 기대값은 모두 수기 리터럴이다(1pt = 12,700 EMU, 올림).
 * - 2pt ROUND/ROUND: 12,700 × 1 = 12,700
 * - 8pt: 50,800 · 3.5pt: 22,225
 * - 직각 MITER · SQUARE cap: 12,700 × √2 = 17,960.51… → 17,961
 * - 레거시 배율 1.5: 12,700 × 1.5 = 19,050
 */
class LineStyleOutsetTest {

    private val rectangle = listOf(PointEMU(Emu(1_000_000L), Emu(1_000_000L)), PointEMU(Emu(2_000_000L), Emu(2_000_000L)))

    private fun shapeOutset(type: ShapeType, line: LineStyle, vertices: List<PointEMU> = rectangle, scale: Float = 1f) =
        line.shapeOutsetEmu(type, vertices, scale)

    @Test
    fun `default 2pt round line sticks out by half its width`() {
        assertThat(shapeOutset(ShapeType.RECTANGLE, LineStyle()).value).isEqualTo(12_700L)
        assertThat(shapeOutset(ShapeType.ELLIPSE, LineStyle()).value).isEqualTo(12_700L)
        assertThat(shapeOutset(ShapeType.LINE, LineStyle()).value).isEqualTo(12_700L)
    }

    @Test
    fun `thicker lines scale linearly with width`() {
        assertThat(shapeOutset(ShapeType.RECTANGLE, LineStyle(width = Pt(8f))).value).isEqualTo(50_800L)
        assertThat(shapeOutset(ShapeType.RECTANGLE, LineStyle(width = Pt(3.5f))).value).isEqualTo(22_225L)
    }

    @Test
    fun `butt cap and bevel join stay within half width`() {
        val line = LineStyle(capStyle = LineCap.BUTT, joinStyle = LineJoin.BEVEL)
        assertThat(shapeOutset(ShapeType.RECTANGLE, line).value).isEqualTo(12_700L)
        assertThat(shapeOutset(ShapeType.LINE, line).value).isEqualTo(12_700L)
    }

    @Test
    fun `miter join on right angle corners uses sqrt 2`() {
        val miter = LineStyle(joinStyle = LineJoin.MITER)
        assertThat(shapeOutset(ShapeType.RECTANGLE, miter).value).isEqualTo(17_961L)
        assertThat(shapeOutset(ShapeType.TEXT_BOX, miter).value).isEqualTo(17_961L)
        // 모서리가 없는 타원 · 한 구간 선에는 join 이 그려지지 않는다.
        assertThat(shapeOutset(ShapeType.ELLIPSE, miter).value).isEqualTo(12_700L)
        assertThat(shapeOutset(ShapeType.LINE, miter).value).isEqualTo(12_700L)
    }

    @Test
    fun `square cap applies to open paths and to dashed closed paths only`() {
        val square = LineStyle(capStyle = LineCap.SQUARE)
        assertThat(shapeOutset(ShapeType.LINE, square).value).isEqualTo(17_961L)
        assertThat(shapeOutset(ShapeType.ARROW, square).value).isEqualTo(17_961L)
        // 닫힌 실선에는 끝점이 없어 cap 이 그려지지 않는다.
        assertThat(shapeOutset(ShapeType.RECTANGLE, square).value).isEqualTo(12_700L)
        // 점선은 dash 끝마다 cap 이 그려진다.
        assertThat(shapeOutset(ShapeType.RECTANGLE, square.copy(dashPattern = LineDash.DASH)).value).isEqualTo(17_961L)
    }

    /**
     * 정수 좌표 삼각형 (0, 0)-(2,000,000, 0)-(1,000,000, 1,732,051) — 꼭짓점 각이 60° 에서 아주 조금 작아
     * 비율이 2.00000017 이다 → 12,700 × 2.00000017 = 25,400.0021 → 올림 25,401.
     */
    @Test
    fun `near equilateral polygon miter uses the sharpest corner within the limit`() {
        val triangle = listOf(PointEMU(Emu(0L), Emu(0L)), PointEMU(Emu(2_000_000L), Emu(0L)), PointEMU(Emu(1_000_000L), Emu(1_732_051L)))
        assertThat(shapeOutset(ShapeType.POLYGON, LineStyle(joinStyle = LineJoin.MITER), triangle).value).isEqualTo(25_401L)
    }

    /**
     * 사각형 (0, 0)-(176,327, 0)-(176,327, 100,000)-(0, 1,100,000): 모서리 90° · 90° · 170° · 10°.
     * 10° 는 비율 1/sin5° = 11.47 > 4 라 BEVEL(1), 170° 는 1.0038, 90° 는 √2 → 최댓값 √2 → 17,961.
     */
    @Test
    fun `polygon corner beyond the miter limit is bevelled`() {
        val quad = listOf(
            PointEMU(Emu(0L), Emu(0L)),
            PointEMU(Emu(176_327L), Emu(0L)),
            PointEMU(Emu(176_327L), Emu(100_000L)),
            PointEMU(Emu(0L), Emu(1_100_000L))
        )
        assertThat(shapeOutset(ShapeType.POLYGON, LineStyle(joinStyle = LineJoin.MITER), quad).value).isEqualTo(17_961L)
    }

    /**
     * 모서리 각은 base 정점으로 잰다 — 직각이등변삼각형 (0, 0)-(1,000,000, 0)-(0, 1,000,000) 의 45° 모서리
     * 비율 1/sin22.5° = 2.6131 × 12,700 × 배율 3 = 99,560.1 → 99,561. 배율을 곱한 좌표(y × 3)로 재면
     * 18.4° 모서리가 한도를 넘어 BEVEL 이 되고 71.6° 모서리 비율 1.7105 로 65,161 이 나온다 — 그 값이면 결함.
     */
    @Test
    fun `polygon corners are measured on base vertices before legacy scale`() {
        val triangle = listOf(PointEMU(Emu(0L), Emu(0L)), PointEMU(Emu(1_000_000L), Emu(0L)), PointEMU(Emu(0L), Emu(1_000_000L)))
        assertThat(shapeOutset(ShapeType.POLYGON, LineStyle(joinStyle = LineJoin.MITER), triangle, scale = 3f).value)
            .isEqualTo(99_561L)
    }

    @Test
    fun `legacy scale multiplies the outset`() {
        assertThat(shapeOutset(ShapeType.RECTANGLE, LineStyle(), scale = 1.5f).value).isEqualTo(19_050L)
    }

    @Test
    fun `degenerate polygon vertices fall back to no miter`() {
        val collapsed = listOf(PointEMU(Emu(0L), Emu(0L)), PointEMU(Emu(0L), Emu(0L)), PointEMU(Emu(1_000_000L), Emu(0L)))
        assertThat(LineStyle.polygonMiterRatio(collapsed)).isEqualTo(1.0)
    }

    /**
     * 이웃과 같은 좌표의 정점(길이 0 변)을 건너뛰고 실제 모서리 각을 잰다 — 삼각형 (0, 0)-(2,000,000, 0)-(0, 1,000,000)
     * 의 (0, 1,000,000) 을 두 번 적었다. 모서리 90°(√2) · 26.57°(비율 4.35 > 4 → BEVEL) · 63.43°(비율 1/sin31.72° =
     * 1.9021) → 12,700 × 1.9021 = 24,156.8 → 24,157. 길이 0 변을 건너뛰지 않으면 겹친 정점의 모서리가 사라져
     * √2 → 17,961 이 나온다 — 그 값이면 결함.
     */
    @Test
    fun `duplicated vertex does not hide the real corner`() {
        val triangle = listOf(
            PointEMU(Emu(0L), Emu(0L)),
            PointEMU(Emu(2_000_000L), Emu(0L)),
            PointEMU(Emu(0L), Emu(1_000_000L)),
            PointEMU(Emu(0L), Emu(1_000_000L))
        )
        assertThat(shapeOutset(ShapeType.POLYGON, LineStyle(joinStyle = LineJoin.MITER), triangle).value).isEqualTo(24_157L)
    }

    @Test
    fun `non positive or nan width has no outset`() {
        assertThat(shapeOutset(ShapeType.RECTANGLE, LineStyle(width = Pt(0f))).value).isEqualTo(0L)
        assertThat(shapeOutset(ShapeType.RECTANGLE, LineStyle(width = Pt(-2f))).value).isEqualTo(0L)
        assertThat(shapeOutset(ShapeType.RECTANGLE, LineStyle(width = Pt(Float.NaN))).value).isEqualTo(0L)
    }

    @Test
    fun `miter limit matches the android paint default`() {
        assertThat(LineStyle.MITER_LIMIT).isEqualTo(4f)
    }
}
