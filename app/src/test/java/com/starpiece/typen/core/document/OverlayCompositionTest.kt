package com.starpiece.typen.core.document

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.model.ElementId
import com.starpiece.typen.core.document.model.ImageElement
import com.starpiece.typen.core.document.model.PageElement
import com.starpiece.typen.core.document.model.ShapeElement
import com.starpiece.typen.core.document.model.StrokeElement
import com.starpiece.typen.core.document.stroke.PenType
import com.starpiece.typen.core.document.stroke.StrokePoint
import com.starpiece.typen.core.document.geometry.PointEMU
import com.starpiece.typen.core.document.geometry.RectEMU
import com.starpiece.typen.core.document.shape.ShapeGeometry
import com.starpiece.typen.core.document.shape.ShapeStyle
import com.starpiece.typen.core.document.shape.ShapeType
import org.junit.Test
import com.starpiece.typen.core.document.testing.testMedia
import com.starpiece.typen.core.document.testing.testStroke
import com.starpiece.typen.core.document.testing.testImage

/**
 * [PageElement.inCompositionOrder] 단위 테스트 — [PageElement.zOrder] 오름차순, 같은 값은
 * 리스트 순서 보존(stable sort)임을 독립 리터럴로 검증한다.
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class OverlayCompositionTest {

    private val sampleBounds = RectEMU(left = 0, top = 0, right = 100_000, bottom = 100_000)

    private fun shape(zOrder: Int): ShapeElement = ShapeElement(
        id = ElementId.generate(),
        bounds = sampleBounds,
        zOrder = zOrder,
        shapeType = ShapeType.LINE,
        geometry = ShapeGeometry(
            vertices = listOf(
                PointEMU(sampleBounds.left, sampleBounds.top),
                PointEMU(sampleBounds.right, sampleBounds.bottom)
            )
        ),
        style = ShapeStyle.DEFAULT
    )

    private fun image(zOrder: Int): ImageElement = testImage(
        id = ElementId.generate(),
        bounds = sampleBounds,
        zOrder = zOrder,
        media = testMedia("media/img-test.png"),
        mimeType = "image/png"
    )

    private fun stroke(zOrder: Int): StrokeElement = testStroke(
        id = ElementId.generate(),
        bounds = sampleBounds,
        zOrder = zOrder,
        penType = PenType.PEN,
        color = 0xFF000000.toInt(),
        baseWidth = 2.0f,
        points = listOf(
            StrokePoint(x = 0, y = 0, pressure = 0.5f, timestamp = 0L),
            StrokePoint(x = 100_000, y = 100_000, pressure = 0.5f, timestamp = 1L)
        )
    )

    @Test
    fun `inCompositionOrder sorts by zOrder and preserves list order within a tier`() {
        val s = shape(0)
        val k1 = stroke(1)
        val i = image(0)
        val k2 = stroke(2)

        val result = PageElement.inCompositionOrder(listOf<PageElement>(s, k1, i, k2))

        assertThat(result).containsExactly(s, i, k1, k2).inOrder()
    }

    @Test
    fun `inCompositionOrder preserves list order for elements sharing a tier`() {
        val a = shape(0)
        val b = image(0)

        val result = PageElement.inCompositionOrder(listOf<PageElement>(a, b))

        assertThat(result).containsExactly(a, b).inOrder()
    }

    @Test
    fun `inCompositionOrder of empty list is empty`() {
        val result = PageElement.inCompositionOrder(emptyList<PageElement>())

        assertThat(result).isEmpty()
    }
}
