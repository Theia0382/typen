package com.starpiece.typen.document.layout.domain

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Pt
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.LineStyle
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testStroke
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.StackingTier

/**
 * [ElementPageTranslation.translatedIntoPage] 단위 테스트 — 용지 크기·방향 변경으로 새 페이지 사각형 밖에 놓이게 된 element 의
 * 종류별 처분.
 *
 * 페이지 사각형은 A4 세로 (0, 0)-(7,560,000, 10,692,000) (page-local EMU). 기대값은 모두 수기 리터럴이다.
 * - 도형·이미지는 **잉크 경계**(변환 반영 외접 사각형인 표시 rect 를 선 잉크 돌출만큼 넓힌 경계)를 기준으로
 *   페이지 안으로 옮기고, 옮긴 양은 transform offset 에만 더한다 — `bounds`·`geometry`·`style` 등 나머지
 *   필드는 그대로다. 테두리 없는 이미지는 잉크 경계가 표시 rect 와 같다.
 * - 페이지보다 큰 축은 페이지를 덮는 범위 안으로 옮긴다.
 * - 이미 안이면 같은 인스턴스를 돌려준다.
 * - 손글씨는 밖이어도 같은 인스턴스다.
 */
class PageElementTranslatedIntoPageTest {

    private val page = RectEMU(Emu(0L), Emu(0L), Emu(7_560_000L), Emu(10_692_000L))

    /**
     * 오른쪽 변 밖 1,000,000 폭 도형 (9,000,000..10,000,000) → 잉크(기본 2pt 돌출 12,700)가 오른쪽 변에 닿도록
     * −2,452,700.
     */
    @Test
    fun `shape beyond the right edge moves left by its overflow through the transform offset only`() {
        val geometry = ShapeGeometry(vertices = listOf(PointEMU(Emu(9_000_000L), Emu(1_000_000L)), PointEMU(Emu(10_000_000L), Emu(2_000_000L))))
        val shape = ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(9_000_000L), Emu(1_000_000L), Emu(10_000_000L), Emu(2_000_000L)),
            zOrder = StackingTier.GRAPHICS.zOrder,
            shapeType = ShapeType.RECTANGLE,
            geometry = geometry
        )

        val placed = DefaultElementPageTranslation().translatedIntoPage(shape, page) as ShapeElement

        assertThat(placed.displayBoundsEmu()).isEqualTo(RectEMU(Emu(6_547_300L), Emu(1_000_000L), Emu(7_547_300L), Emu(2_000_000L)))
        assertThat(placed.transform).isEqualTo(ElementTransform(offsetX = Emu(-2_452_700L)))
        assertThat(placed.id).isEqualTo(shape.id)
        assertThat(placed.bounds).isEqualTo(RectEMU(Emu(9_000_000L), Emu(1_000_000L), Emu(10_000_000L), Emu(2_000_000L)))
        assertThat(placed.geometry).isSameInstanceAs(geometry)
        assertThat(placed.style).isSameInstanceAs(shape.style)
        assertThat(placed.zOrder).isEqualTo(StackingTier.GRAPHICS.zOrder)
        assertThat(placed.shapeType).isEqualTo(ShapeType.RECTANGLE)
    }

    /**
     * 판정 기준은 `bounds` 가 아니라 변환이 반영된 경계다(테두리 없는 이미지라 잉크 경계 = 표시 rect) —
     * `bounds` (1,000,000, 9,500,000)-(2,000,000, 10,500,000) 은 페이지 안이지만 2 배 스케일의 표시 rect (500,000, 9,000,000)-(2,500,000, 11,000,000) 은 아래 변을
     * 308,000 넘는다 → 위로 308,000.
     */
    @Test
    fun `image is placed by its display rect not by its bounds`() {
        val image = testImage(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(1_000_000L), Emu(9_500_000L), Emu(2_000_000L), Emu(10_500_000L)),
            zOrder = StackingTier.GRAPHICS.zOrder,
            media = testMedia("media/fixture.png"),
            mimeType = "image/png",
            transform = ElementTransform(scaleX = 2f, scaleY = 2f)
        )

        val placed = DefaultElementPageTranslation().translatedIntoPage(image, page) as ImageElement

        assertThat(placed.displayBoundsEmu()).isEqualTo(RectEMU(Emu(500_000L), Emu(8_692_000L), Emu(2_500_000L), Emu(10_692_000L)))
        assertThat(placed.transform).isEqualTo(ElementTransform(offsetY = Emu(-308_000L), scaleX = 2f, scaleY = 2f))
        assertThat(placed.id).isEqualTo(image.id)
        assertThat(placed.bounds).isEqualTo(RectEMU(Emu(1_000_000L), Emu(9_500_000L), Emu(2_000_000L), Emu(10_500_000L)))
        assertThat(placed.body.raw).isEqualTo("media/fixture.png")
        assertThat(placed.body).isSameInstanceAs(image.body)
        assertThat(placed.mimeType).isEqualTo("image/png")
        assertThat(placed.style).isSameInstanceAs(image.style)
    }

    /**
     * 페이지보다 넓은 이미지(폭 9,560,000)가 왼쪽 변 안쪽(left 1,000,000)에서 시작하면 페이지를 덮는 범위로
     * — left 가 왼쪽 변에 닿도록 −1,000,000 (오른쪽은 계속 페이지 밖에 남는다).
     */
    @Test
    fun `image wider than the page moves so that it covers the page`() {
        val image = testImage(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(1_000_000L), Emu(1_000_000L), Emu(10_560_000L), Emu(2_000_000L)),
            zOrder = StackingTier.GRAPHICS.zOrder,
            media = testMedia("media/fixture.png"),
            mimeType = "image/png"
        )

        val placed = DefaultElementPageTranslation().translatedIntoPage(image, page) as ImageElement

        assertThat(placed.displayBoundsEmu()).isEqualTo(RectEMU(Emu(0L), Emu(1_000_000L), Emu(9_560_000L), Emu(2_000_000L)))
    }

    /** 이미 안인 도형과, 페이지를 이미 덮고 있는 넓은 이미지는 옮길 필요가 없어 같은 인스턴스다. */
    @Test
    fun `elements already placed stay the same instance`() {
        val inside = ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(1_000_000L), Emu(1_000_000L), Emu(2_000_000L), Emu(2_000_000L)),
            zOrder = StackingTier.GRAPHICS.zOrder,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(vertices = listOf(PointEMU(Emu(1_000_000L), Emu(1_000_000L)), PointEMU(Emu(2_000_000L), Emu(2_000_000L))))
        )
        val covering = testImage(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(-1_000_000L), Emu(1_000_000L), Emu(8_560_000L), Emu(2_000_000L)),
            zOrder = StackingTier.GRAPHICS.zOrder,
            media = testMedia("media/fixture.png"),
            mimeType = "image/png"
        )

        assertThat(DefaultElementPageTranslation().translatedIntoPage(inside, page)).isSameInstanceAs(inside)
        assertThat(DefaultElementPageTranslation().translatedIntoPage(covering, page)).isSameInstanceAs(covering)
    }

    /** 손글씨는 페이지 밖(x 10,000,000..10,500,000)이어도 옮기지 않는다. */
    @Test
    fun `stroke outside the page stays the same instance`() {
        val stroke = testStroke(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(10_000_000L), Emu(3_000_000L), Emu(10_500_000L), Emu(3_500_000L)),
            zOrder = StackingTier.HANDWRITING.zOrder,
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 1f,
            points = listOf(
                StrokePoint(x = Emu(10_000_000L), y = Emu(3_000_000L), pressure = 1f, timestamp = 0L),
                StrokePoint(x = Emu(10_500_000L), y = Emu(3_500_000L), pressure = 1f, timestamp = 1L)
            )
        )

        assertThat(DefaultElementPageTranslation().translatedIntoPage(stroke, page)).isSameInstanceAs(stroke)
    }

    /**
     * G10-5 — 판정 입력은 잉크 경계다. 8pt 외곽선(돌출 50,800) 도형 (9,000,000..10,000,000) 은 잉크가 오른쪽
     * 벽에 닿도록 옮긴다 → 표시 right = 7,560,000 − 50,800 = 7,509,200 (이동량 −2,490,800).
     */
    @Test
    fun `G10-5 thick outline shape is placed by its ink, not its display rect`() {
        val shape = ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(9_000_000L), Emu(1_000_000L), Emu(10_000_000L), Emu(2_000_000L)),
            zOrder = StackingTier.GRAPHICS.zOrder,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(vertices = listOf(PointEMU(Emu(9_000_000L), Emu(1_000_000L)), PointEMU(Emu(10_000_000L), Emu(2_000_000L)))),
            style = ShapeStyle.DEFAULT.copy(lineStyle = LineStyle(width = Pt(8f)))
        )

        val placed = DefaultElementPageTranslation().translatedIntoPage(shape, page) as ShapeElement

        assertThat(placed.displayBoundsEmu()).isEqualTo(RectEMU(Emu(6_509_200L), Emu(1_000_000L), Emu(7_509_200L), Emu(2_000_000L)))
        assertThat(placed.transform).isEqualTo(ElementTransform(offsetX = Emu(-2_490_800L)))
    }
}
