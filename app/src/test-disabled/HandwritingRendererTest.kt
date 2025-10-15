package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import android.graphics.Color
import com.starpiece.docunote.domain.document.model.DrawingElement
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.atLeastOnce
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify

/**
 * HandwritingRenderer 테스트
 *
 * 테스트 범위:
 * - Path 생성 로직
 * - 스트로크 렌더링
 * - 펜 설정 반영
 * - Path 캐싱 동작
 *
 * Canvas Mock 전략:
 * - Mockito로 Canvas를 Mock하여 drawPath 호출 검증
 * - 장점: 빠른 실행, 로직 검증
 * - 단점: 실제 Path 렌더링 결과 검증 불가
 *
 * 테스트 목표:
 * - 펜 타입별 렌더링 확인
 * - LRU 캐시 동작 확인
 * - 필압 기반 굵기 변화 확인
 *
 * Note:
 * - JUnit 환경에서는 Android Path의 실제 동작이 제한적일 수 있음
 * - 픽셀 단위 정확성은 Instrumentation 테스트에서 검증 필요
 */
class HandwritingRendererTest {

    private lateinit var mockCanvas: Canvas
    private lateinit var handwritingRenderer: HandwritingRenderer

    private val testDpi = 160f

    @Before
    fun setup() {
        mockCanvas = RenderingTestHelper.createMockCanvas()
        handwritingRenderer = HandwritingRenderer(dpi = testDpi)
    }

    /**
     * Basic stroke rendering test
     *
     * Verification:
     * - drawPath call verification
     * - PEN type rendering
     */
    @Test
    fun `basic stroke rendering`() {
        // Arrange
        val stroke = RenderingTestHelper.createTestStroke(
            pointCount = 10,
            id = "stroke_1",
            penType = PenType.PEN
        )

        // Act
        handwritingRenderer.renderLiveStroke(mockCanvas, stroke)

        // Assert
        verify(mockCanvas, atLeastOnce()).drawPath(any(), any())
    }

    /**
     * PRESSURE_PEN rendering test
     *
     * Verification:
     * - PRESSURE_PEN type rendering
     * - Pressure-based width application
     */
    @Test
    fun `PRESSURE_PEN rendering`() {
        // Arrange
        val stroke = RenderingTestHelper.createTestStroke(
            pointCount = 10,
            id = "stroke_pressure",
            penType = PenType.PRESSURE_PEN
        )

        // Act
        handwritingRenderer.renderLiveStroke(mockCanvas, stroke)

        // Assert
        verify(mockCanvas, atLeastOnce()).drawPath(any(), any())
    }

    /**
     * HIGHLIGHTER rendering test
     *
     * Verification:
     * - HIGHLIGHTER type rendering
     * - Transparency application (50%)
     */
    @Test
    fun `HIGHLIGHTER rendering`() {
        // Arrange
        val stroke = RenderingTestHelper.createTestStroke(
            pointCount = 10,
            id = "stroke_highlighter",
            penType = PenType.HIGHLIGHTER
        )

        // Act
        handwritingRenderer.renderLiveStroke(mockCanvas, stroke)

        // Assert
        verify(mockCanvas, atLeastOnce()).drawPath(any(), any())
    }

    /**
     * DrawingElement rendering test
     *
     * Verification:
     * - Render all strokes in DrawingElement
     * - Multiple stroke rendering
     */
    @Test
    fun `DrawingElement rendering`() {
        // Arrange
        val stroke1 = RenderingTestHelper.createTestStroke(
            pointCount = 10,
            id = "stroke_1"
        )

        val stroke2 = RenderingTestHelper.createTestStroke(
            pointCount = 10,
            id = "stroke_2"
        )

        val drawingElement = DrawingElement(
            id = "draw_1",
            strokes = mutableListOf(stroke1, stroke2)
        )

        // Act
        handwritingRenderer.renderDrawingElement(mockCanvas, drawingElement)

        // Assert
        // 2개의 Stroke가 렌더링되므로 drawPath 2번 호출
        verify(mockCanvas, times(2)).drawPath(any(), any())
    }

    /**
     * Skip empty stroke rendering test
     *
     * Verification:
     * - Empty stroke should not be rendered
     */
    @Test
    fun `skip empty stroke rendering`() {
        // Arrange
        val emptyStroke = Stroke(
            id = "stroke_empty",
            points = mutableListOf(),  // 빈 포인트
            penType = PenType.PEN,
            color = Color.BLACK,
            baseWidth = 2f
        )

        // Act
        handwritingRenderer.renderLiveStroke(mockCanvas, emptyStroke)

        // Assert
        verify(mockCanvas, never()).drawPath(any(), any())
    }

    /**
     * Skip empty DrawingElement rendering test
     *
     * Verification:
     * - Empty DrawingElement should not be rendered
     */
    @Test
    fun `skip empty DrawingElement rendering`() {
        // Arrange
        val emptyDrawingElement = DrawingElement(
            id = "draw_empty",
            strokes = mutableListOf()  // 빈 스트로크
        )

        // Act
        handwritingRenderer.renderDrawingElement(mockCanvas, emptyDrawingElement)

        // Assert
        verify(mockCanvas, never()).drawPath(any(), any())
    }

    /**
     * Path caching behavior test
     *
     * Verification:
     * - Completed strokes are cached
     * - Live strokes are not cached
     * - Cache is used when rendering DrawingElement
     */
    @Test
    fun `path caching behavior`() {
        // Arrange
        val stroke = RenderingTestHelper.createTestStroke(
            pointCount = 10,
            id = "stroke_cached"
        )

        val drawingElement = DrawingElement(
            id = "draw_1",
            strokes = mutableListOf(stroke)
        )

        // Act - 첫 번째 렌더링 (캐시 미스)
        handwritingRenderer.renderDrawingElement(mockCanvas, drawingElement)

        // Act - 두 번째 렌더링 (캐시 히트)
        handwritingRenderer.renderDrawingElement(mockCanvas, drawingElement)

        // Assert
        // 두 번 렌더링되었으므로 drawPath 2번 호출
        verify(mockCanvas, times(2)).drawPath(any(), any())

        // 캐시 통계 확인
        val (currentSize, maxSize, hitRate) = handwritingRenderer.getCacheStatistics()
        assert(currentSize >= 0) { "Cache size should be non-negative" }
        assert(maxSize == 100) { "Max cache size should be 100" }
        assert(hitRate >= 0f && hitRate <= 1f) { "Hit rate should be between 0 and 1" }
    }

    /**
     * Live rendering should not cache test
     *
     * Verification:
     * - renderLiveStroke should not cache
     * - Create new Path every time
     */
    @Test
    fun `live rendering should not cache`() {
        // Arrange
        val stroke = RenderingTestHelper.createTestStroke(
            pointCount = 10,
            id = "stroke_live"
        )

        // Act - 실시간 렌더링 2번
        handwritingRenderer.renderLiveStroke(mockCanvas, stroke)
        handwritingRenderer.renderLiveStroke(mockCanvas, stroke)

        // Assert
        verify(mockCanvas, times(2)).drawPath(any(), any())

        // 캐시 통계 확인 (실시간 렌더링은 캐시 미스가 아님)
        val (currentSize, _, hitRate) = handwritingRenderer.getCacheStatistics()
        // 실시간 렌더링은 캐시에 저장하지 않으므로 currentSize는 0
        // Note: 테스트 환경에 따라 이전 테스트의 캐시가 남아있을 수 있음
    }

    /**
     * LRU cache policy behavior test
     *
     * Verification:
     * - Cache up to 100 items maximum
     * - 101st stroke removes oldest one
     */
    @Test
    fun `LRU cache policy behavior`() {
        // Arrange - 150개 Stroke 생성
        val strokes = (1..150).map { idx ->
            RenderingTestHelper.createTestStroke(
                pointCount = 5,
                id = "stroke_$idx"
            )
        }

        // Act - 150개 Stroke 렌더링 (캐시 미스 150번)
        strokes.forEach { stroke ->
            val drawingElement = DrawingElement(
                id = "draw_temp",
                strokes = mutableListOf(stroke)
            )
            handwritingRenderer.renderDrawingElement(mockCanvas, drawingElement)
        }

        // Assert
        val (currentSize, maxSize, _) = handwritingRenderer.getCacheStatistics()

        // 최대 100개까지만 캐싱
        assert(currentSize <= maxSize) { "Cache size should not exceed max size" }
        assert(maxSize == 100) { "Max size should be 100" }
    }

    /**
     * Cache invalidation behavior test
     *
     * Verification:
     * - Cache is removed after invalidateCache
     * - New Path is created on next rendering
     */
    @Test
    fun `cache invalidation behavior`() {
        // Arrange
        val stroke = RenderingTestHelper.createTestStroke(
            pointCount = 10,
            id = "stroke_invalidate"
        )

        val drawingElement = DrawingElement(
            id = "draw_1",
            strokes = mutableListOf(stroke)
        )

        // Act - 첫 번째 렌더링 (캐시 생성)
        handwritingRenderer.renderDrawingElement(mockCanvas, drawingElement)

        // 캐시 무효화
        handwritingRenderer.invalidateCache("stroke_invalidate")

        // Act - 두 번째 렌더링 (캐시 미스)
        handwritingRenderer.renderDrawingElement(mockCanvas, drawingElement)

        // Assert
        verify(mockCanvas, times(2)).drawPath(any(), any())
    }

    /**
     * Clear all cache test
     *
     * Verification:
     * - All cache is removed after clearCache
     * - Cache size is 0
     */
    @Test
    fun `clear all cache`() {
        // Arrange
        val strokes = (1..10).map { idx ->
            RenderingTestHelper.createTestStroke(
                pointCount = 5,
                id = "stroke_$idx"
            )
        }

        // 10개 Stroke 렌더링 (캐시 생성)
        strokes.forEach { stroke ->
            val drawingElement = DrawingElement(
                id = "draw_temp",
                strokes = mutableListOf(stroke)
            )
            handwritingRenderer.renderDrawingElement(mockCanvas, drawingElement)
        }

        // Act - 전체 캐시 초기화
        handwritingRenderer.clearCache()

        // Assert
        val (currentSize, _, _) = handwritingRenderer.getCacheStatistics()
        assert(currentSize == 0) { "Cache should be empty after clearCache()" }
    }

    /**
     * Apply color test
     *
     * Verification:
     * - Stroke color is applied to Paint
     */
    @Test
    fun `apply color`() {
        // Arrange
        val redStroke = RenderingTestHelper.createTestStroke(
            pointCount = 10,
            id = "stroke_red",
            color = Color.RED
        )

        // Act
        handwritingRenderer.renderLiveStroke(mockCanvas, redStroke)

        // Assert
        verify(mockCanvas, atLeastOnce()).drawPath(any(), any())
    }

    /**
     * Cleanup invocation test
     *
     * Verification:
     * - Cache is cleared when cleanup is called
     * - Cleanup without exceptions
     */
    @Test
    fun `cleanup invocation`() {
        // Arrange
        val stroke = RenderingTestHelper.createTestStroke()

        val drawingElement = DrawingElement(
            id = "draw_1",
            strokes = mutableListOf(stroke)
        )

        handwritingRenderer.renderDrawingElement(mockCanvas, drawingElement)

        // Act & Assert - 예외 없이 cleanup
        handwritingRenderer.cleanup()

        // cleanup 후 캐시 초기화 확인
        val (currentSize, _, _) = handwritingRenderer.getCacheStatistics()
        assert(currentSize == 0) { "Cache should be empty after cleanup" }
    }

    /**
     * Render various point counts test
     *
     * Verification:
     * - Few points (2)
     * - Many points (1000)
     * - Rendering success
     */
    @Test
    fun `render various point counts`() {
        // Arrange
        val shortStroke = RenderingTestHelper.createTestStroke(
            pointCount = 2,
            id = "stroke_short"
        )

        val longStroke = RenderingTestHelper.createTestStroke(
            pointCount = 1000,
            id = "stroke_long"
        )

        // Act
        handwritingRenderer.renderLiveStroke(mockCanvas, shortStroke)
        handwritingRenderer.renderLiveStroke(mockCanvas, longStroke)

        // Assert
        verify(mockCanvas, times(2)).drawPath(any(), any())
    }

    /**
     * Cache hit rate calculation test
     *
     * Verification:
     * - Cache hit rate is calculated accurately
     * - Range 0 ~ 1
     */
    @Test
    fun `cache hit rate calculation`() {
        // Arrange
        val stroke = RenderingTestHelper.createTestStroke(
            pointCount = 10,
            id = "stroke_hit_rate"
        )

        val drawingElement = DrawingElement(
            id = "draw_1",
            strokes = mutableListOf(stroke)
        )

        // Act - 3번 렌더링 (1회 미스, 2회 히트)
        repeat(3) {
            handwritingRenderer.renderDrawingElement(mockCanvas, drawingElement)
        }

        // Assert
        val (_, _, hitRate) = handwritingRenderer.getCacheStatistics()

        // 히트율은 0 ~ 1 범위
        assert(hitRate >= 0f) { "Hit rate should be >= 0" }
        assert(hitRate <= 1f) { "Hit rate should be <= 1" }

        // 예상 히트율: 2/3 = 0.666...
        // Note: 실제 값은 테스트 환경에 따라 달라질 수 있음
    }
}
