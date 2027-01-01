package com.starpiece.typen.document.model.domain.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import com.starpiece.typen.document.StackingTier
import com.starpiece.typen.document.model.ShapeElement
import org.junit.Test

/**
 * [ShapeElement.baseAxisDegrees] — 회전을 얹기 전 도형 고유 축의 화면상 각도.
 *
 * 기대값은 수기 리터럴이다: (866_025, 500_000) 방향은 tan⁻¹(500000 / 866025) ≈ 30°, (0, 1_000_000) 은 90°,
 * scaleY = 2 인 (1_000_000, 1_000_000) 은 tan⁻¹(2) ≈ 63.4349°. 로컬 좌표는 Y 아래 · 시계 방향 양수다.
 */
class ShapeElementBaseAxisTest {

    private fun shape(
        type: ShapeType,
        vertices: List<PointEMU>,
        transform: ElementTransform = ElementTransform.IDENTITY
    ): ShapeElement {
        val geometry = ShapeGeometry(vertices = vertices)
        return ShapeElement(
            id = ElementId.generate(),
            // 수직선 · 길이 0 선은 폭이 0 이라 제품 경로(rebuilder)와 같이 1 EMU 로 편다 — I-SE1 epsilon 안이다.
            bounds = geometry.calculateBounds().ensurePositive(),
            zOrder = StackingTier.GRAPHICS.zOrder,
            shapeType = type,
            geometry = geometry,
            style = ShapeStyle.DEFAULT,
            transform = transform
        )
    }

    private val thirtyDegrees = listOf(PointEMU(Emu(0L), Emu(0L)), PointEMU(Emu(866_025L), Emu(500_000L)))

    @Test
    fun `line axis is the start to end direction`() {
        assertThat(shape(ShapeType.LINE, thirtyDegrees).baseAxisDegrees()).isWithin(1e-4).of(30.0)
    }

    @Test
    fun `arrow axis is the start to end direction`() {
        assertThat(shape(ShapeType.ARROW, thirtyDegrees).baseAxisDegrees()).isWithin(1e-4).of(30.0)
    }

    @Test
    fun `downward vertical line is 90 degrees`() {
        val vertical = listOf(PointEMU(Emu(0L), Emu(0L)), PointEMU(Emu(0L), Emu(1_000_000L)))
        assertThat(shape(ShapeType.LINE, vertical).baseAxisDegrees()).isEqualTo(90.0)
    }

    @Test
    fun `zero length line has no axis`() {
        val point = listOf(PointEMU(Emu(500_000L), Emu(500_000L)), PointEMU(Emu(500_000L), Emu(500_000L)))
        assertThat(shape(ShapeType.LINE, point).baseAxisDegrees()).isEqualTo(0.0)
    }

    @Test
    fun `non uniform scale is applied before the direction`() {
        val diagonal = listOf(PointEMU(Emu(0L), Emu(0L)), PointEMU(Emu(1_000_000L), Emu(1_000_000L)))
        val scaled = shape(ShapeType.LINE, diagonal, ElementTransform(scaleY = 2f))
        assertThat(scaled.baseAxisDegrees()).isWithin(1e-3).of(63.4349)
    }

    /** 왼쪽 수평선은 180°, 음수 scaleY 가 세로 차를 −0.0 으로 만들면 −180° — 범위 양 끝. */
    @Test
    fun `leftward horizontal line is 180 or minus 180 under negative scaleY`() {
        val leftward = listOf(PointEMU(Emu(1_000_000L), Emu(0L)), PointEMU(Emu(0L), Emu(0L)))
        assertThat(shape(ShapeType.LINE, leftward).baseAxisDegrees()).isEqualTo(180.0)
        assertThat(shape(ShapeType.LINE, leftward, ElementTransform(scaleY = -1f)).baseAxisDegrees()).isEqualTo(-180.0)
    }

    @Test
    fun `other shape kinds have zero axis`() {
        val box = listOf(PointEMU(Emu(0L), Emu(0L)), PointEMU(Emu(866_025L), Emu(500_000L)))
        val triangle = listOf(PointEMU(Emu(0L), Emu(0L)), PointEMU(Emu(866_025L), Emu(500_000L)), PointEMU(Emu(0L), Emu(500_000L)))
        assertThat(shape(ShapeType.RECTANGLE, box).baseAxisDegrees()).isEqualTo(0.0)
        assertThat(shape(ShapeType.ELLIPSE, box).baseAxisDegrees()).isEqualTo(0.0)
        assertThat(shape(ShapeType.TEXT_BOX, box).baseAxisDegrees()).isEqualTo(0.0)
        assertThat(shape(ShapeType.POLYGON, triangle).baseAxisDegrees()).isEqualTo(0.0)
    }
}
