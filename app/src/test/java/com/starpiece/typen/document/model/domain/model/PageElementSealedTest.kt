package com.starpiece.typen.document.model.domain.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testStroke
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.model.StrokeElement

/**
 * [PageElement] sealed interface 분기 covering 단위 테스트.
 *
 * spec §3.9 의 sealed 분기 (StrokeElement / ShapeElement / ImageElement) 가 컴파일
 * 타임에 exhaustive 함을 검증합니다.
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0. (단, ShapeGeometry 의 자식
 * `LineGeometry` 는 동일 Domain Layer 의 `shape` 패키지.)
 */
class PageElementSealedTest {

    private val nonEmptyBounds = RectEMU(0, 0, 100_000, 100_000)

    @Test
    fun `StrokeElement matches stroke branch`() {
        val element: PageElement = testStroke(
            id = ElementId.generate(),
            bounds = nonEmptyBounds,
            zOrder = 0,
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 2f,
            points = emptyList()
        )
        val tag: String = when (element) {
            is StrokeElement -> "stroke"
            is ShapeElement -> "shape"
            is ImageElement -> "image"
        }
        assertThat(tag).isEqualTo("stroke")
    }

    @Test
    fun `ShapeElement matches shape branch`() {
        val element: PageElement = ShapeElement(
            id = ElementId.generate(),
            bounds = nonEmptyBounds,
            zOrder = 0,
            shapeType = ShapeType.LINE,
            geometry = ShapeGeometry(
                vertices = listOf(
                    PointEMU(x = 0, y = 0),
                    PointEMU(x = 100_000, y = 100_000)
                )
            ),
            style = ShapeStyle.DEFAULT
        )
        val tag: String = when (element) {
            is StrokeElement -> "stroke"
            is ShapeElement -> "shape"
            is ImageElement -> "image"
        }
        assertThat(tag).isEqualTo("shape")
    }

    @Test
    fun `ImageElement matches image branch`() {
        val element: PageElement = testImage(
            id = ElementId.generate(),
            bounds = nonEmptyBounds,
            zOrder = 0,
            media = testMedia("media/img-test.png"),
            mimeType = "image/png"
        )
        val tag: String = when (element) {
            is StrokeElement -> "stroke"
            is ShapeElement -> "shape"
            is ImageElement -> "image"
        }
        assertThat(tag).isEqualTo("image")
    }

    @Test
    fun `PageElement hierarchy provides common fields`() {
        val id = ElementId.generate()
        val element: PageElement = testStroke(
            id = id,
            bounds = nonEmptyBounds,
            zOrder = 5,
            penType = PenType.PEN,
            color = 0,
            baseWidth = 1f,
            points = emptyList()
        )
        assertThat(element.id).isEqualTo(id)
        assertThat(element.bounds).isEqualTo(nonEmptyBounds)
        assertThat(element.zOrder).isEqualTo(5)
    }
}
