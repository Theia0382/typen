package com.starpiece.typen.document.model.domain.model

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Pt
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.ImageStyle
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.LineJoin
import com.starpiece.typen.document.LineStyle
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testStroke
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.StackingTier
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.model.ShapeElement

/**
 * [PageElement.inkBoundsEmu] 단위 테스트 — 표시 rect 를 선 잉크 돌출량만큼 넓힌 배치 판정 경계.
 *
 * 기대값은 모두 수기 리터럴이다. 표시 rect 는 (1,000,000, 1,000,000)-(2,000,000, 2,000,000) 이고,
 * 돌출량은 2pt = 12,700 · 8pt = 50,800 · 4pt 테두리 = 25,400 · 2pt MITER 사각형 = 17,961 이다.
 */
class PageElementInkBoundsTest {

    private fun rectangle(style: ShapeStyle = ShapeStyle.DEFAULT, transform: ElementTransform = ElementTransform.IDENTITY) =
        ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(1_000_000L), Emu(1_000_000L), Emu(2_000_000L), Emu(2_000_000L)),
            zOrder = StackingTier.GRAPHICS.zOrder,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(Emu(1_000_000L), Emu(1_000_000L)), PointEMU(Emu(2_000_000L), Emu(2_000_000L)))
            ),
            style = style,
            transform = transform
        )

    private fun image(style: ImageStyle = ImageStyle.DEFAULT) = testImage(
        id = ElementId.generate(),
        bounds = RectEMU(Emu(1_000_000L), Emu(1_000_000L), Emu(2_000_000L), Emu(2_000_000L)),
        zOrder = StackingTier.GRAPHICS.zOrder,
        media = testMedia("media/fixture.png"),
        mimeType = "image/png",
        style = style
    )

    @Test
    fun `bundle union covers every element ink and display rect`() {
        // 사각형 잉크 (987 300, 987 300)-(2 012 700, 2 012 700), 테두리 없는 이미지를 오른쪽으로 2 000 000 옮겨 (3 000 000,
        // 1 000 000)-(4 000 000, 2 000 000).
        val bundle = listOf(rectangle(), image().translatedBy(Emu(2_000_000L), Emu(0L)))

        assertThat(PageElement.unionInkBoundsEmu(bundle)).isEqualTo(RectEMU(Emu(987_300L), Emu(987_300L), Emu(4_000_000L), Emu(2_012_700L)))
        assertThat(PageElement.unionDisplayBoundsEmu(bundle)).isEqualTo(RectEMU(Emu(1_000_000L), Emu(1_000_000L), Emu(4_000_000L), Emu(2_000_000L)))
        assertThat(PageElement.unionInkBoundsEmu(emptyList<PageElement>())).isNull()
    }

    @Test
    fun `default shape ink widens the display rect by half the line width`() {
        assertThat(rectangle().inkBoundsEmu()).isEqualTo(RectEMU(Emu(987_300L), Emu(987_300L), Emu(2_012_700L), Emu(2_012_700L)))
    }

    @Test
    fun `thick shape line widens the ink further`() {
        val shape = rectangle(ShapeStyle.DEFAULT.copy(lineStyle = LineStyle(width = Pt(8f))))
        assertThat(shape.inkBoundsEmu()).isEqualTo(RectEMU(Emu(949_200L), Emu(949_200L), Emu(2_050_800L), Emu(2_050_800L)))
    }

    @Test
    fun `miter rectangle uses the right angle upper bound`() {
        val shape = rectangle(ShapeStyle.DEFAULT.copy(lineStyle = LineStyle(joinStyle = LineJoin.MITER)))
        assertThat(shape.inkBoundsEmu()).isEqualTo(RectEMU(Emu(982_039L), Emu(982_039L), Emu(2_017_961L), Emu(2_017_961L)))
    }

    /** 오프셋 (+500,000, 0) 이 반영된 표시 rect (1,500,000, …)-(2,500,000, …) 를 기준으로 넓힌다. */
    @Test
    fun `ink follows the transformed display rect`() {
        val shape = rectangle(transform = ElementTransform(offsetX = Emu(500_000L)))
        assertThat(shape.displayBoundsEmu()).isEqualTo(RectEMU(Emu(1_500_000L), Emu(1_000_000L), Emu(2_500_000L), Emu(2_000_000L)))
        assertThat(shape.inkBoundsEmu()).isEqualTo(RectEMU(Emu(1_487_300L), Emu(987_300L), Emu(2_512_700L), Emu(2_012_700L)))
    }

    @Test
    fun `image without border keeps the display rect`() {
        val plain = image()
        assertThat(plain.inkOutsetEmu().value).isEqualTo(0L)
        assertThat(plain.inkBoundsEmu()).isEqualTo(plain.displayBoundsEmu())
    }

    @Test
    fun `image border widens the ink`() {
        val bordered = image(ImageStyle(border = LineStyle(width = Pt(4f))))
        assertThat(bordered.inkBoundsEmu()).isEqualTo(RectEMU(Emu(974_600L), Emu(974_600L), Emu(2_025_400L), Emu(2_025_400L)))
    }

    @Test
    fun `stroke ink is its curve box widened by the max half pen width and the lod tolerance`() {
        val stroke = testStroke(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(1_000_000L), Emu(1_000_000L), Emu(2_000_000L), Emu(2_000_000L)),
            zOrder = StackingTier.HANDWRITING.zOrder,
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 8f,
            points = listOf(
                StrokePoint(x = Emu(1_000_000L), y = Emu(1_000_000L), pressure = 1f, timestamp = 0L),
                StrokePoint(x = Emu(2_000_000L), y = Emu(2_000_000L), pressure = 1f, timestamp = 1L)
            )
        )
        // PEN 8pt — 최대 굵기 8pt(필압 무관), 반폭 4pt = 4 × 12 700 = 50 800 EMU. 점 둘(내부 점 없음)이라 곡선 상자는 점 범위이고,
        // 그 상자를 반폭 + LOD 허용 오차 1 440 = 52 240 만큼 넓힌다(점 범위를 반폭만큼 넓힌 사각형을 포함한다).
        assertThat(stroke.inkBoundsEmu()).isEqualTo(RectEMU(Emu(947_760L), Emu(947_760L), Emu(2_052_240L), Emu(2_052_240L)))
    }
}
