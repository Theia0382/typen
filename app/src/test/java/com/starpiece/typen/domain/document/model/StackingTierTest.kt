package com.starpiece.typen.domain.document.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.stroke.PenType
import com.starpiece.typen.core.document.stroke.StrokePoint
import com.starpiece.typen.domain.image.ImageEngineImpl
import com.starpiece.typen.core.document.geometry.PointEMU
import com.starpiece.typen.core.document.geometry.RectEMU
import com.starpiece.typen.domain.shape.ShapeEngineImpl
import com.starpiece.typen.core.document.shape.ShapeType
import com.starpiece.typen.core.document.testing.testMedia
import org.junit.Test
import com.starpiece.typen.core.document.testing.testCreateStroke
import com.starpiece.typen.buildImage
import com.starpiece.typen.core.document.model.ImageElement
import com.starpiece.typen.core.document.model.ShapeElement
import com.starpiece.typen.core.document.model.StackingTier
import com.starpiece.typen.core.document.model.StrokeElement

/**
 * [StackingTier] 단위 테스트 — type → 겹침 층 분류(`of`)와 겹침 층 값(`zOrder`) 리터럴,
 * 그리고 생산자 3곳(`StrokeElement.create` / `ShapeEngineImpl.buildShape` /
 * `ImageEngineImpl.buildImage`) 출력이 그 값과 일치함을 한 곳에서 봉인한다.
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class StackingTierTest {

    private fun strokeElement(): StrokeElement = testCreateStroke(
        points = listOf(
            StrokePoint(x = 0, y = 0, pressure = 0.5f, timestamp = 0L),
            StrokePoint(x = 100_000, y = 100_000, pressure = 0.5f, timestamp = 1L)
        ),
        penType = PenType.PEN,
        color = 0xFF000000.toInt(),
        baseWidth = 2.0f
    )

    private fun shapeElement(): ShapeElement = ShapeEngineImpl().buildShape(
        type = ShapeType.LINE,
        startEMU = PointEMU(0, 0),
        endEMU = PointEMU(100_000, 100_000)
    )

    private fun imageElement(): ImageElement = ImageEngineImpl().buildImage(
        media = testMedia("media/img-test.png"),
        mimeType = "image/png",
        bounds = RectEMU(0, 0, 2_286_000, 1_714_500)
    )

    // ===== T-S1-2: StackingTier.of / zOrder 리터럴 =====

    @Test
    fun `of classifies stroke as handwriting tier`() {
        assertThat(StackingTier.of(strokeElement())).isEqualTo(StackingTier.HANDWRITING)
    }

    @Test
    fun `of classifies shape as graphics tier`() {
        assertThat(StackingTier.of(shapeElement())).isEqualTo(StackingTier.GRAPHICS)
    }

    @Test
    fun `of classifies image as graphics tier`() {
        assertThat(StackingTier.of(imageElement())).isEqualTo(StackingTier.GRAPHICS)
    }

    @Test
    fun `graphics tier zOrder is 0`() {
        assertThat(StackingTier.GRAPHICS.zOrder).isEqualTo(0)
    }

    @Test
    fun `handwriting tier zOrder is 1`() {
        assertThat(StackingTier.HANDWRITING.zOrder).isEqualTo(1)
    }

    // ===== T-S1-3: 생산자 3곳 대조 — StackingTier 값과의 일치를 한 곳에서 봉인 =====

    @Test
    fun `StrokeElement create produces handwriting tier zOrder`() {
        val element = strokeElement()

        assertThat(element.zOrder).isEqualTo(1)
        assertThat(element.zOrder).isEqualTo(StackingTier.of(element).zOrder)
    }

    @Test
    fun `ShapeEngineImpl buildShape produces graphics tier zOrder`() {
        val element = shapeElement()

        assertThat(element.zOrder).isEqualTo(0)
        assertThat(element.zOrder).isEqualTo(StackingTier.of(element).zOrder)
    }

    @Test
    fun `ImageEngineImpl buildImage produces graphics tier zOrder`() {
        val element = imageElement()

        assertThat(element.zOrder).isEqualTo(0)
        assertThat(element.zOrder).isEqualTo(StackingTier.of(element).zOrder)
    }
}
