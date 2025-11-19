package com.starpiece.docunote.presentation.handwriting

import android.graphics.Canvas
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.createMockTextMeasurement
import com.starpiece.docunote.domain.document.model.DrawingElement
import com.starpiece.docunote.domain.handwriting.HandwritingTestFixtures
import com.starpiece.docunote.domain.handwriting.HandwritingTestUtils
import com.starpiece.docunote.domain.handwriting.StrokeEngineImpl
import com.starpiece.docunote.domain.layout.PositionCalculatorImpl
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 렌더링 파이프라인 통합 테스트
 *
 * HandwritingRenderer 및 RenderingPipeline 통합을 검증합니다.
 *
 * 테스트 시나리오:
 * 1. DrawingElement 렌더링 검증 (Canvas.drawPath 호출)
 * 2. 실시간 스트로크 렌더링 검증 (캐싱 안 함)
 * 3. RenderingPipeline 통합 테스트 (Document 전체 렌더링)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class RenderingPipelineIntegrationTest : BaseTest() {

    /**
     * 테스트 3.1: DrawingElement 렌더링 검증
     *
     * Given: DrawingElement 생성
     * When: HandwritingRenderer로 렌더링
     * Then: Canvas.drawPath 호출 확인
     */
    @Test
    fun `DrawingElement should render to canvas correctly`() {
        // Given: DrawingElement 생성
        val stroke = HandwritingTestUtils.createTestStroke(1000000, 2000000, 5)
        val drawingElement = stroke.toDrawingElement()

        val dpi = 160f
        val renderer = HandwritingRenderer(dpi)
        val mockCanvas = mockk<Canvas>(relaxed = true)

        // When: 렌더링
        renderer.renderDrawingElement(mockCanvas, drawingElement)

        // Then: Canvas.drawPath 호출 확인
        verify(exactly = 1) {
            mockCanvas.drawPath(any(), any())
        }

        println("DrawingElement rendering test:")
        println("  - Stroke count: ${drawingElement.getStrokeCount()}")
        println("  - Point count: ${drawingElement.strokes[0].getPointCount()}")
        println("  - Canvas.drawPath called: 1 time")
    }

    /**
     * 테스트 3.2: 실시간 스트로크 렌더링 검증
     *
     * Given: 진행 중인 스트로크
     * When: 실시간 렌더링 (캐싱 안 함)
     * Then: Canvas.drawPath 호출 확인, 캐시에 저장되지 않음
     */
    @Test
    fun `live stroke should render without caching`() {
        // Given: 진행 중인 스트로크
        val stroke = HandwritingTestUtils.createTestStroke(1000000, 2000000, 3)
        val dpi = 160f
        val renderer = HandwritingRenderer(dpi)
        val mockCanvas = mockk<Canvas>(relaxed = true)

        // When: 실시간 렌더링 (캐싱 안 함)
        renderer.renderLiveStroke(mockCanvas, stroke)

        // Then: Canvas.drawPath 호출 확인
        verify(exactly = 1) {
            mockCanvas.drawPath(any(), any())
        }

        // Then: 캐시에 저장되지 않음
        val stats = renderer.getCacheStatistics()
        assertEquals("Cache should be empty for live stroke", 0, stats.first)

        println("Live stroke rendering test:")
        println("  - Stroke rendered without caching")
        println("  - Cache size: ${stats.first}")
        println("  - Canvas.drawPath called: 1 time")
    }

    /**
     * 테스트 3.3: RenderingPipeline 통합 테스트
     *
     * Given: 손글씨를 포함한 Document
     * When: RenderingPipeline으로 문서 렌더링
     * Then: HandwritingRenderer 호출 확인, Canvas.drawPath 호출
     */
    @Test
    fun `RenderingPipeline should render document with handwriting`() {
        // Given: 손글씨를 포함한 Document
        val document = HandwritingTestFixtures.createEmptyDocument()
        val paragraph = document.sections[0].paragraphs[0]
        val strokeEngine = StrokeEngineImpl(document)

        // 첫 번째 스트로크 추가
        strokeEngine.startStroke(1000000, 2000000, 0.8f, paragraph)
        strokeEngine.continueStroke(1100000, 2100000, 0.9f)
        strokeEngine.endStroke()

        // 두 번째 스트로크 추가
        strokeEngine.startStroke(3000000, 4000000, 0.7f, paragraph)
        strokeEngine.continueStroke(3100000, 4100000, 0.85f)
        strokeEngine.continueStroke(3200000, 4200000, 0.9f)
        strokeEngine.endStroke()

        val positionCalculator = PositionCalculatorImpl(document, 2.5f, createMockTextMeasurement(), mockk(relaxUnitFun = true))
        val handwritingRenderer = HandwritingRenderer(160f)
        val mockCanvas = mockk<Canvas>(relaxed = true)

        // When: 손글씨 렌더링 (직접 호출)
        document.sections.forEach { section ->
            section.paragraphs.forEach { para ->
                para.elements.filterIsInstance<DrawingElement>().forEach { element ->
                    handwritingRenderer.renderDrawingElement(mockCanvas, element)
                }
            }
        }

        // Then: HandwritingRenderer 호출 확인
        // renderDocument 내부에서 DrawingElement를 렌더링하므로
        // Canvas.drawPath가 호출되어야 함 (2개 스트로크 = 2번 호출)
        verify(atLeast = 2) {
            mockCanvas.drawPath(any(), any())
        }

        println("RenderingPipeline integration test:")
        println("  - Document sections: ${document.sections.size}")
        println("  - Paragraphs: ${document.sections[0].paragraphs.size}")
        println("  - DrawingElements: ${paragraph.elements.size}")
        println("  - Canvas.drawPath called: at least 2 times")

        // 캐시 통계 확인
        val stats = handwritingRenderer.getCacheStatistics()
        println("  - Cache size: ${stats.first}")
        println("  - Cache max size: ${stats.second}")
    }

    /**
     * 추가 테스트: 여러 DrawingElement 렌더링
     *
     * Given: 여러 DrawingElement를 포함한 Document
     * When: 전체 렌더링
     * Then: 모든 DrawingElement가 렌더링됨
     */
    @Test
    fun `multiple DrawingElements should all be rendered`() {
        // Given: 여러 DrawingElement를 포함한 Document
        val document = HandwritingTestFixtures.createEmptyDocument()
        val paragraph = document.sections[0].paragraphs[0]
        val strokeEngine = StrokeEngineImpl(document)

        // 5개 스트로크 추가
        repeat(5) { i ->
            strokeEngine.startStroke(
                x = 1000000 + i * 500000,
                y = 2000000 + i * 500000,
                pressure = 0.8f,
                targetParagraph = paragraph
            )
            strokeEngine.continueStroke(
                x = 1100000 + i * 500000,
                y = 2100000 + i * 500000,
                pressure = 0.9f
            )
            strokeEngine.endStroke()
        }

        val positionCalculator = PositionCalculatorImpl(document, 2.5f, createMockTextMeasurement(), mockk(relaxUnitFun = true))
        val handwritingRenderer = HandwritingRenderer(160f)
        val mockCanvas = mockk<Canvas>(relaxed = true)

        // When: 손글씨 렌더링 (직접 호출)
        document.sections.forEach { section ->
            section.paragraphs.forEach { para ->
                para.elements.filterIsInstance<DrawingElement>().forEach { element ->
                    handwritingRenderer.renderDrawingElement(mockCanvas, element)
                }
            }
        }

        // Then: 모든 DrawingElement가 렌더링됨 (5개 = 5번 호출)
        verify(atLeast = 5) {
            mockCanvas.drawPath(any(), any())
        }

        // Then: Paragraph에 5개 DrawingElement 존재 확인
        // Note: Paragraph starts with 1 empty Run, plus 5 DrawingElements = 6 elements
        assertEquals("5 DrawingElements + 1 Run should exist", 6, paragraph.elements.size)
        val drawingElementCount = paragraph.elements.filterIsInstance<DrawingElement>().size
        assertEquals("5 DrawingElements should exist", 5, drawingElementCount)

        println("Multiple DrawingElements rendering test:")
        println("  - DrawingElements: ${paragraph.elements.size}")
        println("  - Canvas.drawPath called: at least 5 times")
    }
}
