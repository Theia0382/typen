package com.starpiece.typen.domain.document.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.domain.image.ImageEngineImpl
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.domain.shape.ShapeEngineImpl
import com.starpiece.typen.document.ShapeType
import com.starpiece.typen.document.model.domain.testing.testMedia
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.testCreateStroke
import com.starpiece.typen.buildImage
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.StackingTier
import com.starpiece.typen.document.model.StrokeElement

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
            StrokePoint(x = Emu(0), y = Emu(0), pressure = 0.5f, timestamp = 0L),
            StrokePoint(x = Emu(100_000), y = Emu(100_000), pressure = 0.5f, timestamp = 1L)
        ),
        penType = PenType.PEN,
        color = 0xFF000000.toInt(),
        baseWidth = 2.0f
    )

    private fun shapeElement(): ShapeElement = ShapeEngineImpl().buildShape(
        type = ShapeType.LINE,
        startEMU = PointEMU(Emu(0), Emu(0)),
        endEMU = PointEMU(Emu(100_000), Emu(100_000))
    )

    private fun imageElement(): ImageElement = ImageEngineImpl().buildImage(
        media = testMedia("media/img-test.png"),
        mimeType = "image/png",
        bounds = RectEMU(Emu(0), Emu(0), Emu(2_286_000), Emu(1_714_500))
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
