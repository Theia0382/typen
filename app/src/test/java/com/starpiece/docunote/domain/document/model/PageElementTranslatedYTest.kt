package com.starpiece.docunote.domain.document.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.LineDash
import com.starpiece.docunote.domain.shape.model.LineStyle
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import org.junit.Test
import com.starpiece.docunote.testMedia
import com.starpiece.docunote.testStroke
import com.starpiece.docunote.testImage
import com.starpiece.docunote.absolutePoints

/**
 * [PageElement.translatedY] 자체 검증 단위 테스트 (산출).
 *
 * Spec §8.3 Step 4 (Split overlay 분배 — `translatedY(-splitLineY)`) / §9.3 Step 4
 * (Merge overlay 결합 — `translatedY(deltaY)`) 의 좌표 변환 contract 를 자식 3 종에 대해
 * exhaustive 하게 검증합니다.
 *
 * **검증 항목**:
 * - bounds.top / bottom 평행 이동 정확성 (left / right 보존)
 * - 자식별 좌표 평행 이동 (획은 bounds 만 옮기고 원점 기준 상대 원본 · LOD 를 그대로 둔다 — 절대 점으로 확인 / ShapeGeometry.vertices)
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
        val original = testStroke(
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
        assertThat(translated.absolutePoints.map { it.y }).containsExactly(350L, 500L, 700L).inOrder()
        assertThat(translated.absolutePoints.map { it.x }).containsExactly(150L, 200L, 250L).inOrder()
        assertThat(translated.absolutePoints.map { it.pressure }).containsExactly(0.5f, 0.7f, 0.9f).inOrder()
        assertThat(translated.absolutePoints.map { it.timestamp }).containsExactly(1_000L, 1_100L, 1_200L).inOrder()
        assertThat(translated.id).isEqualTo(originalId)
        assertThat(translated.zOrder).isEqualTo(3)
        assertThat(translated.penType).isEqualTo(PenType.PEN)
        assertThat(translated.color).isEqualTo(0xFF112233.toInt())
        assertThat(translated.baseWidth).isEqualTo(1.5f)
    }

    @Test
    fun `StrokeElement translatedY negative moves bounds and points up`() {
        val original = testStroke(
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
        assertThat(translated.absolutePoints.first().y).isEqualTo(250)
    }

    @Test
    fun `StrokeElement translatedY zero is idempotent on coordinates`() {
        val original = testStroke(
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
        assertThat(translated.absolutePoints).isEqualTo(original.absolutePoints)
        assertThat(translated.id).isEqualTo(original.id)
    }

    @Test
    fun `StrokeElement translatedY preserves empty points list`() {
        // Note: points 가 비어있어도 bounds 만 의미 있게 평행 이동 (실 사용에서 비정상이지만 contract 검증)
        val original = testStroke(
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
        assertThat(translated.absolutePoints).isEmpty()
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
        val original = testImage(
            id = originalId,
            bounds = baseBounds,
            zOrder = 2,
            media = testMedia("media/img-test.png"),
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
        assertThat(translated.body.raw).isEqualTo("media/img-test.png")
        assertThat(translated.body).isSameInstanceAs(original.body)
        assertThat(translated.mimeType).isEqualTo("image/png")
        assertThat(translated.transform).isEqualTo(originalTransform)
    }

    @Test
    fun `ImageElement translatedY preserves non-default style`() {
        val nonDefaultStyle = ImageStyle(
            border = LineStyle(
                color = 0xFFFF0000.toInt(),
                width = 4.0f,
                dashPattern = LineDash.DASH
            )
        )
        val original = testImage(
            id = ElementId.generate(),
            bounds = baseBounds,
            zOrder = 1,
            media = testMedia("media/img-style.png"),
            mimeType = "image/png",
            style = nonDefaultStyle
        )

        val translated = original.translatedY(deltaY = 300L)

        assertThat(translated.style).isEqualTo(nonDefaultStyle)
        assertThat(translated.bounds.top).isEqualTo(500)
        assertThat(translated.bounds.bottom).isEqualTo(1_100)
    }

    @Test
    fun `ImageElement translatedY negative moves bounds up`() {
        val original = testImage(
            id = ElementId.generate(),
            bounds = RectEMU(left = 100, top = 500, right = 1_000, bottom = 800),
            zOrder = 0,
            media = testMedia("media/img-x.jpg"),
            mimeType = "image/jpeg"
        )

        val translated = original.translatedY(deltaY = -400L)

        assertThat(translated.bounds.top).isEqualTo(100)
        assertThat(translated.bounds.bottom).isEqualTo(400)
    }

    @Test
    fun `ImageElement translatedY zero is idempotent on bounds`() {
        val original = testImage(
            id = ElementId.generate(),
            bounds = baseBounds,
            zOrder = 0,
            media = testMedia("media/img-y.webp"),
            mimeType = "image/webp"
        )

        val translated = original.translatedY(deltaY = 0L)

        assertThat(translated.bounds).isEqualTo(original.bounds)
    }

    // ========================================================================
    // Long deltaY (large) 회귀 검증
    // ========================================================================

    /**
     * Long deltaY (large) 회귀 검증** .
     *
     * 안 `StrokeElement.translatedY` 의 narrow conversion (`deltaY.toInt`)
     * 폐기 + `strokePoint.copy(y = strokePoint.y + deltaY)` Long 자연 산술 격상의 회귀 안전성
     * 검증.
     *
     * **회귀 검증 path**:
     * - `deltaY` 가 `Int.MAX_VALUE` 초과 영역 (`Int.MAX_VALUE.toLong() + 1L = 2_147_483_648L`)
     *   일 때, 폐기된 narrow path (`deltaY.toInt()`) 는 음수 wrap-around (Int overflow) 발생.
     * - 본 testcase 가 PASS = Long 자연 산술 안 회귀 0. 본 testcase 가 fail (예: narrow path
     *   회귀로 인한 음수 wrap-around) = `translatedY` 회귀 발생.
     *
     * **검증 의도**:
     * - StrokePoint y + (Int.MAX_VALUE 초과 deltaY) 안 wider Long 영역 보존 검증.
     * - `bounds.top` / `bounds.bottom` 평행 이동 정확성 (Long 자연 산술).
     * - `points` 안 StrokePoint y 평행 이동 정확성 (Int narrow 자연 해소).
     *
     * stage 21 (PageElementTranslatedYTest containsExactly Long literal) 와 분리**:
     * 은 기존 testcase 안 containsExactly literal Long 격상 (회귀 해소). 본 testcase 는
     * Long boundary deltaY 영역 안 신규 회귀 검증.
     */
    @Test
    fun `StrokeElement translatedY large deltaY (Int MAX_VALUE 초과) - Long 자연 산술 회귀 검증`() {
        // Given: StrokePoint y 영역 + deltaY 가 Int.MAX_VALUE 초과 영역
        //   pre-164 안 `deltaY.toInt()` narrow path: Int overflow → 음수 wrap-around
        //   164 격상 안 Long 자연 산술 path: deltaY = Int.MAX_VALUE + 1L → y + deltaY 정합 보존
        val largeDeltaY: Long = Int.MAX_VALUE.toLong() + 1L  // 2_147_483_648L (Int 영역 초과)
        val baseY: Long = 100_000L

        val original = testStroke(
            id = ElementId.generate(),
            // bounds.top/bottom 영역 — Long 자연 산술 안 평행 이동 보장
            bounds = RectEMU(left = 100, top = baseY, right = 1_000, bottom = baseY + 100_000L),
            zOrder = 0,
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 1.0f,
            points = listOf(
                StrokePoint(x = 150L, y = baseY, pressure = 0.5f, timestamp = 0L),
                StrokePoint(x = 200L, y = baseY + 50_000L, pressure = 0.7f, timestamp = 1L)
            )
        )

        // When: Long deltaY (Int.MAX_VALUE 초과 영역) 안 translatedY 호출
        //   pre-164 narrow path (`deltaY.toInt()`) 회귀 시: Int.MAX_VALUE + 1 → Int.MIN_VALUE
        //     → y + deltaYInt = 100_000 + (-2_147_483_648) = 음수 wrap-around
        //   164 Long 자연 산술 path: y + deltaY = 100_000 + 2_147_483_648 = 2_147_583_648L
        val translated = original.translatedY(deltaY = largeDeltaY)

        // Then: Long 자연 산술 안 정합 검증 (Int narrow 회귀 시 음수 wrap-around → fail)
        val expectedTop: Long = baseY + largeDeltaY  // 100_000 + 2_147_483_648 = 2_147_583_648L
        val expectedBottom: Long = (baseY + 100_000L) + largeDeltaY
        assertThat(translated.bounds.top).isEqualTo(expectedTop)
        assertThat(translated.bounds.bottom).isEqualTo(expectedBottom)
        // bounds left/right 보존 (deltaY 영역 외)
        assertThat(translated.bounds.left).isEqualTo(100L)
        assertThat(translated.bounds.right).isEqualTo(1_000L)

        // StrokePoint y 평행 이동 (Long 자연 산술 — narrow conversion 0)
        val expectedY1: Long = baseY + largeDeltaY  // 2_147_583_648L
        val expectedY2: Long = (baseY + 50_000L) + largeDeltaY  // 2_147_633_648L
        assertThat(translated.absolutePoints.map { it.y }).containsExactly(expectedY1, expectedY2).inOrder()
        // x / pressure / timestamp 보존 (deltaY 영역 외)
        assertThat(translated.absolutePoints.map { it.x }).containsExactly(150L, 200L).inOrder()
        assertThat(translated.absolutePoints.map { it.pressure }).containsExactly(0.5f, 0.7f).inOrder()
        assertThat(translated.absolutePoints.map { it.timestamp }).containsExactly(0L, 1L).inOrder()

        // 본질적 회귀 검증 — expectedTop 영역이 Int.MAX_VALUE 초과임을 명시 (회귀 시 음수 발생)
        assertThat(expectedTop).isGreaterThan(Int.MAX_VALUE.toLong())
        assertThat(translated.bounds.top).isGreaterThan(Int.MAX_VALUE.toLong())
    }

    // ========================================================================
    // PageElement sealed 자식 — translatedY 분기 exhaustive
    // ========================================================================

    @Test
    fun `PageElement translatedY returns same sealed branch for all 3 children`() {
        val children: List<PageElement> = listOf(
            testStroke(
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
            testImage(
                id = ElementId.generate(),
                bounds = baseBounds,
                zOrder = 0,
                media = testMedia("media/img-z.png"),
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
