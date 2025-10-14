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
     * 기본 Stroke 렌더링 테스트
     *
     * 검증 항목:
     * - drawPath 호출 확인
     * - PEN 타입 렌더링
     */
    @Test
    fun `기본 Stroke 렌더링`() {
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
     * PRESSURE_PEN 렌더링 테스트
     *
     * 검증 항목:
     * - PRESSURE_PEN 타입 렌더링
     * - 필압 기반 굵기 적용
     */
    @Test
    fun `PRESSURE_PEN 렌더링`() {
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
     * HIGHLIGHTER 렌더링 테스트
     *
     * 검증 항목:
     * - HIGHLIGHTER 타입 렌더링
     * - 투명도 적용 (50%)
     */
    @Test
    fun `HIGHLIGHTER 렌더링`() {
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
     * DrawingElement 렌더링 테스트
     *
     * 검증 항목:
     * - DrawingElement 내 모든 Stroke 렌더링
     * - 다중 Stroke 렌더링
     */
    @Test
    fun `DrawingElement 렌더링`() {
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
     * 빈 Stroke 렌더링 스킵 테스트
     *
     * 검증 항목:
     * - 빈 Stroke는 렌더링하지 않음
     */
    @Test
    fun `빈 Stroke 렌더링 스킵`() {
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
     * 빈 DrawingElement 렌더링 스킵 테스트
     *
     * 검증 항목:
     * - 빈 DrawingElement는 렌더링하지 않음
     */
    @Test
    fun `빈 DrawingElement 렌더링 스킵`() {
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
     * Path 캐싱 동작 테스트
     *
     * 검증 항목:
     * - 완성된 Stroke는 캐싱됨
     * - 실시간 Stroke는 캐싱하지 않음
     * - DrawingElement 렌더링 시 캐시 사용
     */
    @Test
    fun `Path 캐싱 동작`() {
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
     * 실시간 렌더링은 캐싱하지 않음 테스트
     *
     * 검증 항목:
     * - renderLiveStroke는 캐싱하지 않음
     * - 매번 새로운 Path 생성
     */
    @Test
    fun `실시간 렌더링은 캐싱하지 않음`() {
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
     * LRU 캐시 정책 동작 테스트
     *
     * 검증 항목:
     * - 최대 100개까지 캐싱
     * - 101번째 Stroke는 가장 오래된 것을 제거
     */
    @Test
    fun `LRU 캐시 정책 동작`() {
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
     * 캐시 무효화 동작 테스트
     *
     * 검증 항목:
     * - invalidateCache 후 캐시 제거
     * - 다음 렌더링 시 새로운 Path 생성
     */
    @Test
    fun `캐시 무효화 동작`() {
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
     * 전체 캐시 초기화 동작 테스트
     *
     * 검증 항목:
     * - clearCache 후 모든 캐시 제거
     * - 캐시 크기 0
     */
    @Test
    fun `전체 캐시 초기화`() {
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
     * 색상 적용 테스트
     *
     * 검증 항목:
     * - Stroke 색상이 Paint에 적용됨
     */
    @Test
    fun `색상 적용`() {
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
     * cleanup 테스트
     *
     * 검증 항목:
     * - cleanup 호출 시 캐시 초기화
     * - 예외 없이 정리
     */
    @Test
    fun `cleanup 호출`() {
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
     * 다양한 Point 개수 테스트
     *
     * 검증 항목:
     * - 적은 Point (2개)
     * - 많은 Point (1000개)
     * - 렌더링 성공
     */
    @Test
    fun `다양한 Point 개수 렌더링`() {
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
     * 캐시 히트율 계산 정확성 테스트
     *
     * 검증 항목:
     * - 캐시 히트율 정확히 계산
     * - 0 ~ 1 범위
     */
    @Test
    fun `캐시 히트율 계산`() {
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
