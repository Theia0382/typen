package com.starpiece.docunote.domain.document.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import org.junit.Test

/**
 * [PageElement.translatedY] 자체 검증 단위 테스트 (Stage 0 산출).
 *
 * Spec v0.3 §8.3 Step 4 (Split overlay 분배 — `translatedY(-splitLineY)`) / §9.3 Step 4
 * (Merge overlay 결합 — `translatedY(deltaY)`) 의 좌표 변환 contract 를 자식 3 종에 대해
 * exhaustive 하게 검증합니다.
 *
 * **검증 항목**:
 * - bounds.top / bottom 평행 이동 정확성 (left / right 보존)
 * - 자식별 좌표 sequence 평행 이동 (StrokeElement.points / ShapeGeometry.vertices)
 * - inline 필드 보존 (id / zOrder / 자식별 속성)
 * - edge case: deltaY = 0 (idempotent) / 음수 deltaY (Split 패턴) / 양수 deltaY (Merge 패턴)
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class PageElementTranslatedYTest {

    private val baseBounds: RectEMU = RectEMU(left = 100, top = 200, right = 1_000, bottom = 800)

    // ========================================================================
    // StrokeElement.translatedY
    // ========================================================================

    @Test
    fun `StrokeElement translatedY positive moves bounds and points down`() {
        val originalId = ElementId.generate()
        val originalPoints = listOf(
            StrokePoint(x = 150L, y = 250L, pressure = 0.5f, timestamp = 1_000L),
            StrokePoint(x = 200L, y = 400L, pressure = 0.7f, timestamp = 1_100L),
            StrokePoint(x = 250L, y = 600L, pressure = 0.9f, timestamp = 1_200L)
        )
        val original = StrokeElement(
            id = originalId,
            bounds = baseBounds,
            zOrder = 3,
            penType = PenType.PEN,
            color = 0xFF112233.toInt(),
            baseWidth = 1.5f,
            points = originalPoints
        )

        val translated = original.translatedY(deltaY = 100L)

        assertThat(translated.bounds.top).isEqualTo(300)
        assertThat(translated.bounds.bottom).isEqualTo(900)
        assertThat(translated.bounds.left).isEqualTo(100)
        assertThat(translated.bounds.right).isEqualTo(1_000)
        assertThat(translated.points.map { it.y }).containsExactly(350L, 500L, 700L).inOrder()
        assertThat(translated.points.map { it.x }).containsExactly(150L, 200L, 250L).inOrder()
        assertThat(translated.points.map { it.pressure }).containsExactly(0.5f, 0.7f, 0.9f).inOrder()
        assertThat(translated.points.map { it.timestamp }).containsExactly(1_000L, 1_100L, 1_200L).inOrder()
        assertThat(translated.id).isEqualTo(originalId)
        assertThat(translated.zOrder).isEqualTo(3)
        assertThat(translated.penType).isEqualTo(PenType.PEN)
        assertThat(translated.color).isEqualTo(0xFF112233.toInt())
        assertThat(translated.baseWidth).isEqualTo(1.5f)
    }

    @Test
    fun `StrokeElement translatedY negative moves bounds and points up`() {
        val original = StrokeElement(
            id = ElementId.generate(),
            bounds = RectEMU(left = 100, top = 500, right = 1_000, bottom = 800),
            zOrder = 0,
            penType = PenType.HIGHLIGHTER,
            color = 0,
            baseWidth = 2f,
            points = listOf(
                StrokePoint(x = 150L, y = 550L, pressure = 1.0f, timestamp = 0L)
            )
        )

        val translated = original.translatedY(deltaY = -300L)

        assertThat(translated.bounds.top).isEqualTo(200)
        assertThat(translated.bounds.bottom).isEqualTo(500)
        assertThat(translated.points.first().y).isEqualTo(250)
    }

    @Test
    fun `StrokeElement translatedY zero is idempotent on coordinates`() {
        val original = StrokeElement(
            id = ElementId.generate(),
            bounds = baseBounds,
            zOrder = 0,
            penType = PenType.PRESSURE_PEN,
            color = 0,
            baseWidth = 1f,
            points = listOf(
                StrokePoint(x = 150L, y = 250L, pressure = 0.5f, timestamp = 0L)
            )
        )

        val translated = original.translatedY(deltaY = 0L)

        assertThat(translated.bounds).isEqualTo(original.bounds)
        assertThat(translated.points).isEqualTo(original.points)
        assertThat(translated.id).isEqualTo(original.id)
    }

    @Test
    fun `StrokeElement translatedY preserves empty points list`() {
        // Note: points 가 비어있어도 bounds 만 의미 있게 평행 이동 (실 사용에서 비정상이지만 contract 검증)
        val original = StrokeElement(
            id = ElementId.generate(),
            bounds = baseBounds,
            zOrder = 0,
            penType = PenType.PEN,
            color = 0,
            baseWidth = 1f,
            points = emptyList()
        )

        val translated = original.translatedY(deltaY = 50L)

        assertThat(translated.bounds.top).isEqualTo(250)
        assertThat(translated.bounds.bottom).isEqualTo(850)
        assertThat(translated.points).isEmpty()
    }

    // ========================================================================
    // ShapeElement.translatedY
    // ========================================================================

    @Test
    fun `ShapeElement translatedY positive moves bounds and geometry vertices down`() {
        val originalId = ElementId.generate()
        val originalGeometry = ShapeGeometry(
            vertices = listOf(
                PointEMU(x = 100, y = 200),
                PointEMU(x = 1_000, y = 800)
            ),
            controlPoints = listOf(
                PointEMU(x = 500, y = 500)
            )
        )
        val originalTransform = ElementTransform(offsetX = 10L, offsetY = 20L, rotation = 5f)
        val original = ShapeElement(
            id = originalId,
            bounds = baseBounds,
            zOrder = 7,
            shapeType = ShapeType.RECTANGLE,
            geometry = originalGeometry,
            style = ShapeStyle.DEFAULT,
            transform = originalTransform
        )

        val translated = original.translatedY(deltaY = 150L)

        assertThat(translated.bounds.top).isEqualTo(350)
        assertThat(translated.bounds.bottom).isEqualTo(950)
        assertThat(translated.bounds.left).isEqualTo(100)
        assertThat(translated.bounds.right).isEqualTo(1_000)
        assertThat(translated.geometry.vertices.map { it.y }).containsExactly(350L, 950L).inOrder()
        assertThat(translated.geometry.vertices.map { it.x }).containsExactly(100L, 1_000L).inOrder()
        assertThat(translated.geometry.controlPoints.map { it.y }).containsExactly(650L).inOrder()
        assertThat(translated.geometry.controlPoints.map { it.x }).containsExactly(500L).inOrder()
        assertThat(translated.id).isEqualTo(originalId)
        assertThat(translated.zOrder).isEqualTo(7)
        assertThat(translated.shapeType).isEqualTo(ShapeType.RECTANGLE)
        assertThat(translated.style).isSameInstanceAs(ShapeStyle.DEFAULT)
        assertThat(translated.transform).isEqualTo(originalTransform)
    }

    @Test
    fun `ShapeElement translatedY negative moves bounds and geometry vertices up`() {
        val original = ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(left = 100, top = 500, right = 1_000, bottom = 800),
            zOrder = 0,
            shapeType = ShapeType.LINE,
            geometry = ShapeGeometry(
                vertices = listOf(
                    PointEMU(x = 100, y = 500),
                    PointEMU(x = 1_000, y = 800)
                )
            )
        )

        val translated = original.translatedY(deltaY = -200L)

        assertThat(translated.bounds.top).isEqualTo(300)
        assertThat(translated.bounds.bottom).isEqualTo(600)
        assertThat(translated.geometry.vertices.map { it.y }).containsExactly(300L, 600L).inOrder()
    }

    @Test
    fun `ShapeElement translatedY zero is idempotent on coordinates`() {
        val original = ShapeElement(
            id = ElementId.generate(),
            bounds = baseBounds,
            zOrder = 0,
            shapeType = ShapeType.LINE,
            geometry = ShapeGeometry(
                vertices = listOf(
                    PointEMU(x = 100, y = 200),
                    PointEMU(x = 1_000, y = 800)
                )
            )
        )

        val translated = original.translatedY(deltaY = 0L)

        assertThat(translated.bounds).isEqualTo(original.bounds)
        assertThat(translated.geometry.vertices).isEqualTo(original.geometry.vertices)
        assertThat(translated.geometry.controlPoints).isEqualTo(original.geometry.controlPoints)
    }

    // ========================================================================
    // ImageElement.translatedY
    // ========================================================================

    @Test
    fun `ImageElement translatedY positive moves bounds down and preserves inline fields`() {
        val originalId = ElementId.generate()
        val originalTransform = ElementTransform(offsetX = 5L, offsetY = 7L, rotation = 30f)
        val original = ImageElement(
            id = originalId,
            bounds = baseBounds,
            zOrder = 2,
            referenceKey = "media/img-test.png",
            mimeType = "image/png",
            transform = originalTransform
        )

        val translated = original.translatedY(deltaY = 250L)

        assertThat(translated.bounds.top).isEqualTo(450)
        assertThat(translated.bounds.bottom).isEqualTo(1_050)
        assertThat(translated.bounds.left).isEqualTo(100)
        assertThat(translated.bounds.right).isEqualTo(1_000)
        assertThat(translated.id).isEqualTo(originalId)
        assertThat(translated.zOrder).isEqualTo(2)
        assertThat(translated.referenceKey).isEqualTo("media/img-test.png")
        assertThat(translated.mimeType).isEqualTo("image/png")
        assertThat(translated.transform).isEqualTo(originalTransform)
    }

    @Test
    fun `ImageElement translatedY negative moves bounds up`() {
        val original = ImageElement(
            id = ElementId.generate(),
            bounds = RectEMU(left = 100, top = 500, right = 1_000, bottom = 800),
            zOrder = 0,
            referenceKey = "media/img-x.jpg",
            mimeType = "image/jpeg"
        )

        val translated = original.translatedY(deltaY = -400L)

        assertThat(translated.bounds.top).isEqualTo(100)
        assertThat(translated.bounds.bottom).isEqualTo(400)
    }

    @Test
    fun `ImageElement translatedY zero is idempotent on bounds`() {
        val original = ImageElement(
            id = ElementId.generate(),
            bounds = baseBounds,
            zOrder = 0,
            referenceKey = "media/img-y.webp",
            mimeType = "image/webp"
        )

        val translated = original.translatedY(deltaY = 0L)

        assertThat(translated.bounds).isEqualTo(original.bounds)
    }

    // ========================================================================
    // PageElement sealed polymorphism — translatedY 분기 exhaustive
    // ========================================================================

    @Test
    fun `PageElement translatedY returns same sealed branch for all 3 children`() {
        val children: List<PageElement> = listOf(
            StrokeElement(
                id = ElementId.generate(),
                bounds = baseBounds,
                zOrder = 0,
                penType = PenType.PEN,
                color = 0,
                baseWidth = 1f,
                points = listOf(StrokePoint(x = 150L, y = 250L, pressure = 0.5f, timestamp = 0L))
            ),
            ShapeElement(
                id = ElementId.generate(),
                bounds = baseBounds,
                zOrder = 0,
                shapeType = ShapeType.LINE,
                geometry = ShapeGeometry(
                    vertices = listOf(PointEMU(x = 100, y = 200), PointEMU(x = 1_000, y = 800))
                )
            ),
            ImageElement(
                id = ElementId.generate(),
                bounds = baseBounds,
                zOrder = 0,
                referenceKey = "media/img-z.png",
                mimeType = "image/png"
            )
        )

        for (originalElement in children) {
            val translatedElement: PageElement = originalElement.translatedY(deltaY = 50L)
            // 자식 sealed 분기 보존
            val originalBranch: String = when (originalElement) {
                is StrokeElement -> "stroke"
                is ShapeElement -> "shape"
                is ImageElement -> "image"
            }
            val translatedBranch: String = when (translatedElement) {
                is StrokeElement -> "stroke"
                is ShapeElement -> "shape"
                is ImageElement -> "image"
            }
            assertThat(translatedBranch).isEqualTo(originalBranch)
            // 공통 contract: bounds 평행 이동 + id / zOrder 보존
            assertThat(translatedElement.bounds.top).isEqualTo(originalElement.bounds.top + 50)
            assertThat(translatedElement.bounds.bottom).isEqualTo(originalElement.bounds.bottom + 50)
            assertThat(translatedElement.bounds.left).isEqualTo(originalElement.bounds.left)
            assertThat(translatedElement.bounds.right).isEqualTo(originalElement.bounds.right)
            assertThat(translatedElement.id).isEqualTo(originalElement.id)
            assertThat(translatedElement.zOrder).isEqualTo(originalElement.zOrder)
        }
    }
}
