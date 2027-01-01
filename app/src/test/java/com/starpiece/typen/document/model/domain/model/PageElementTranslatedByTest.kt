package com.starpiece.typen.document.model.domain.model

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeType
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.model.domain.testing.absolutePoints
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testStroke
import org.junit.Test
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.StackingTier
import com.starpiece.typen.document.model.ShapeElement

/**
 * [StrokeElement.translated] · [PageElement.translatedBy] — 올가미 묶음 이동 · 붙여넣기의 평행 이동 단일 산출점.
 *
 * 획은 bounds 만 옮기고 원본 키 · LOD 인스턴스를 그대로 둔다(원점 상대 좌표라 모양 불변 — 절대 점이 정확히 이동량만큼 옮겨진다).
 * 도형 · 이미지는 기존 `translated`(변형 오프셋 가산)로 위임해 표시 rect 가 이동량만큼 옮겨진다. 기대값은 손으로 더한 리터럴이다.
 */
class PageElementTranslatedByTest {

    private val stroke = testStroke(
        id = ElementId("s"),
        bounds = RectEMU(Emu(1_000L), Emu(2_000L), Emu(3_000L), Emu(5_000L)),
        zOrder = StackingTier.HANDWRITING.zOrder,
        penType = PenType.PRESSURE_PEN,
        color = 0xFF112233.toInt(),
        baseWidth = 3f,
        points = listOf(
            StrokePoint(x = Emu(1_000L), y = Emu(2_000L), pressure = 0.3f, timestamp = 0L),
            StrokePoint(x = Emu(3_000L), y = Emu(5_000L), pressure = 0.9f, timestamp = 1L)
        )
    )

    @Test
    fun `stroke translated moves bounds and absolute points by the delta keeping body key and lod`() {
        val moved = stroke.translated(Emu(500L), Emu(-700L))

        assertThat(moved.bounds).isEqualTo(RectEMU(Emu(1_500L), Emu(1_300L), Emu(3_500L), Emu(4_300L)))
        assertThat(moved.body).isSameInstanceAs(stroke.body)
        assertThat(moved.lod).isSameInstanceAs(stroke.lod)
        assertThat(moved.id).isEqualTo(stroke.id)
        assertThat(moved.zOrder).isEqualTo(stroke.zOrder)
        assertThat(moved.penType).isEqualTo(PenType.PRESSURE_PEN)
        assertThat(moved.color).isEqualTo(0xFF112233.toInt())
        assertThat(moved.baseWidth.value).isEqualTo(3f)
        assertThat(moved.absolutePoints.map { PointEMU(it.x, it.y) })
            .containsExactly(PointEMU(Emu(1_500L), Emu(1_300L)), PointEMU(Emu(3_500L), Emu(4_300L))).inOrder()
        assertThat(moved.absolutePoints.map { it.pressure }).containsExactly(0.3f, 0.9f).inOrder()
    }

    @Test
    fun `stroke translated by zero returns the same instance`() {
        assertThat(stroke.translated(Emu(0L), Emu(0L))).isSameInstanceAs(stroke)
    }

    @Test
    fun `translatedBy dispatches stroke shape and image so display rect moves by the delta`() {
        val shape = ShapeElement(
            id = ElementId("r"),
            bounds = RectEMU(Emu(100L), Emu(100L), Emu(300L), Emu(200L)),
            zOrder = StackingTier.GRAPHICS.zOrder,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(vertices = listOf(PointEMU(Emu(100L), Emu(100L)), PointEMU(Emu(300L), Emu(200L))))
        )
        val image = testImage(
            id = ElementId("i"),
            bounds = RectEMU(Emu(0L), Emu(0L), Emu(400L), Emu(400L)),
            zOrder = StackingTier.GRAPHICS.zOrder,
            media = testMedia("media/translated-by.png"),
            mimeType = "image/png"
        )

        assertThat(stroke.translatedBy(Emu(10L), Emu(20L)).displayBoundsEmu()).isEqualTo(RectEMU(Emu(1_010L), Emu(2_020L), Emu(3_010L), Emu(5_020L)))
        assertThat(shape.translatedBy(Emu(10L), Emu(20L)).displayBoundsEmu()).isEqualTo(RectEMU(Emu(110L), Emu(120L), Emu(310L), Emu(220L)))
        assertThat(image.translatedBy(Emu(-10L), Emu(20L)).displayBoundsEmu()).isEqualTo(RectEMU(Emu(-10L), Emu(20L), Emu(390L), Emu(420L)))
    }
}
