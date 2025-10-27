package com.starpiece.docunote.presentation.rendering.layer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.DrawingElement
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.handwriting.model.PenType
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * LayerManager 통합 테스트
 *
 * 테스트 범위:
 * - 텍스트 + 손글씨 레이어 동시 렌더링
 * - 레이어 Z-Order 검증
 * - 레이어 가시성 토글
 * - 레이어 무효화
 *
 * 성능 목표:
 * - 레이어 합성 렌더링 < 16ms (60fps)
 * - 전체 성능 저하 < 5%
 */
class LayerIntegrationTest {

    private lateinit var layerManager: LayerManager
    private lateinit var document: Document

    @Before
    fun setUp() {
        layerManager = LayerManager()
        document = createTestDocument()
    }

    // ============================
    // 통합 테스트
    // ============================

    @Test
    fun `text and handwriting layers render correctly`() {
        // 1. Mock layers 생성
        val textLayer = mockk<Layer>(relaxed = true)
        every { textLayer.id } returns "text_layer"
        every { textLayer.zOrder } returns 100
        every { textLayer.isVisible } returns true

        val handwritingLayer = mockk<Layer>(relaxed = true)
        every { handwritingLayer.id } returns "handwriting_layer"
        every { handwritingLayer.zOrder } returns 200
        every { handwritingLayer.isVisible } returns true

        // 2. LayerManager에 레이어 추가
        layerManager.addLayer(textLayer)
        layerManager.addLayer(handwritingLayer)

        // 3. CompositeRenderer로 렌더링
        val compositeRenderer = CompositeRenderer(layerManager)

        val canvas = mockk<Canvas>(relaxed = true)
        val viewport = Rect(0, 0, 800, 600)
        val dpi = 160f

        compositeRenderer.render(canvas, viewport, dpi)

        // 4. 렌더링 검증
        verify { textLayer.render(canvas, viewport, dpi) }
        verify { handwritingLayer.render(canvas, viewport, dpi) }

        // 5. 가시 레이어 개수 확인
        assertEquals(2, layerManager.getVisibleLayers().size)
    }

    @Test
    fun `layer visibility toggle works correctly`() {
        // 1. TextLayer 추가 (var isVisible로 실제 가변 상태 관리)
        var isVisible = true
        val textLayer = mockk<Layer>(relaxed = true)
        every { textLayer.id } returns "text_layer"
        every { textLayer.zOrder } returns 100
        every { textLayer.isVisible } answers { isVisible }
        every { textLayer.isVisible = any() } answers { isVisible = firstArg() }

        layerManager.addLayer(textLayer)

        // 2. 초기 상태: 가시
        assertEquals(1, layerManager.getVisibleLayers().size)

        // 3. 숨기기
        layerManager.setLayerVisibility("text_layer", false)
        assertEquals(0, layerManager.getVisibleLayers().size)

        // 4. 다시 표시
        layerManager.setLayerVisibility("text_layer", true)
        assertEquals(1, layerManager.getVisibleLayers().size)
    }

    @Test
    fun `layer Z-Order is respected`() {
        // 1. Z-Order 역순으로 레이어 추가 (200 → 100)
        val handwritingLayer = mockk<Layer>(relaxed = true)
        every { handwritingLayer.id } returns "handwriting_layer"
        every { handwritingLayer.zOrder } returns 200
        every { handwritingLayer.isVisible } returns true

        val textLayer = mockk<Layer>(relaxed = true)
        every { textLayer.id } returns "text_layer"
        every { textLayer.zOrder } returns 100
        every { textLayer.isVisible } returns true

        layerManager.addLayer(handwritingLayer)  // 먼저 추가
        layerManager.addLayer(textLayer)  // 나중에 추가

        // 2. 가시 레이어 조회
        val visibleLayers = layerManager.getVisibleLayers()

        // 3. Z-Order 정렬 확인 (100 → 200 순서)
        assertEquals(2, visibleLayers.size)
        assertEquals("text_layer", visibleLayers[0].id)
        assertEquals(100, visibleLayers[0].zOrder)
        assertEquals("handwriting_layer", visibleLayers[1].id)
        assertEquals(200, visibleLayers[1].zOrder)
    }

    @Test
    fun `layer invalidation works correctly`() {
        // 1. Mock layer 추가
        val textLayer = mockk<Layer>(relaxed = true)
        every { textLayer.id } returns "text_layer"
        every { textLayer.zOrder } returns 100

        layerManager.addLayer(textLayer)

        // 2. 레이어 무효화
        val result = layerManager.invalidateLayer("text_layer")

        // 3. 무효화 호출 확인
        assertTrue(result)
        verify { textLayer.invalidate() }
    }

    // ============================
    // 성능 테스트
    // ============================

    @Test
    fun `composite rendering is less than 16ms`() {
        // 1. 복잡한 Document 생성 (10 paragraphs, 실제 렌더링 없이 mock)
        val document = createComplexDocument()

        // 2. Mock layers 생성
        val textLayer = mockk<Layer>(relaxed = true)
        every { textLayer.id } returns "text_layer"
        every { textLayer.zOrder } returns 100
        every { textLayer.isVisible } returns true
        every { textLayer.render(any(), any(), any()) } answers {
            // 실제 텍스트 렌더링 시뮬레이션 (2ms)
            Thread.sleep(2)
        }

        val handwritingLayer = mockk<Layer>(relaxed = true)
        every { handwritingLayer.id } returns "handwriting_layer"
        every { handwritingLayer.zOrder } returns 200
        every { handwritingLayer.isVisible } returns true
        every { handwritingLayer.render(any(), any(), any()) } answers {
            // 실제 손글씨 렌더링 시뮬레이션 (3ms)
            Thread.sleep(3)
        }

        layerManager.addLayer(textLayer)
        layerManager.addLayer(handwritingLayer)

        // 3. CompositeRenderer 생성
        val compositeRenderer = CompositeRenderer(layerManager)

        val canvas = mockk<Canvas>(relaxed = true)
        val viewport = Rect(0, 0, 800, 600)
        val dpi = 160f

        // 4. 30회 반복 렌더링하여 시간 측정
        val times = mutableListOf<Long>()
        repeat(30) {
            val start = System.nanoTime()
            compositeRenderer.render(canvas, viewport, dpi)
            val elapsed = (System.nanoTime() - start) / 1_000_000  // ms
            times.add(elapsed)
        }

        // 5. 통계 계산
        val avgTime = times.average()
        val maxTime = times.maxOrNull() ?: 0

        println("=== LayerManager Performance Test ===")
        println("Average render time: ${String.format("%.2f", avgTime)} ms")
        println("Max render time: $maxTime ms")
        println("Min render time: ${times.minOrNull()} ms")
        println("Median render time: ${times.sorted()[times.size / 2]} ms")

        // 6. 성능 검증 (< 16ms 목표)
        assertTrue(
            "Average render time ($avgTime ms) exceeds 16ms target",
            avgTime < 16
        )
        assertTrue(
            "Max render time ($maxTime ms) exceeds 16ms target",
            maxTime < 16
        )
    }

    @Test
    fun `layer rendering overhead is minimal`() {
        // 1. Mock layer 생성 (실제 렌더링 시간 시뮬레이션)
        val textLayer = mockk<Layer>(relaxed = true)
        every { textLayer.id } returns "text_layer"
        every { textLayer.zOrder } returns 100
        every { textLayer.isVisible } returns true
        every { textLayer.render(any(), any(), any()) } answers {
            Thread.sleep(5)  // 5ms 렌더링
        }

        layerManager.addLayer(textLayer)

        // 2. LayerManager 방식 렌더링 시간 측정
        val compositeRenderer = CompositeRenderer(layerManager)
        val canvas = mockk<Canvas>(relaxed = true)
        val viewport = Rect(0, 0, 800, 600)
        val dpi = 160f

        val times = mutableListOf<Long>()
        repeat(30) {
            val start = System.nanoTime()
            compositeRenderer.render(canvas, viewport, dpi)
            val elapsed = (System.nanoTime() - start) / 1_000_000
            times.add(elapsed)
        }

        val avgTimeWithLayerManager = times.average()

        // 3. 직접 렌더링 시간 측정 (기준선)
        val directTimes = mutableListOf<Long>()
        repeat(30) {
            val start = System.nanoTime()
            Thread.sleep(5)  // 동일한 5ms 렌더링 (save/restore 오버헤드 제외)
            val elapsed = (System.nanoTime() - start) / 1_000_000
            directTimes.add(elapsed)
        }

        val avgTimeDirectRender = directTimes.average()

        // 4. 오버헤드 계산
        val overhead = ((avgTimeWithLayerManager - avgTimeDirectRender) / avgTimeDirectRender) * 100

        println("=== LayerManager Overhead Test ===")
        println("Direct render time: ${String.format("%.2f", avgTimeDirectRender)} ms")
        println("LayerManager render time: ${String.format("%.2f", avgTimeWithLayerManager)} ms")
        println("Overhead: ${String.format("%.2f", overhead)}%")

        // 5. 오버헤드 < 5% 확인
        assertTrue(
            "LayerManager overhead ($overhead%) exceeds 5% target",
            overhead < 5.0
        )
    }

    // ============================
    // Helper 메서드
    // ============================

    /**
     * 테스트용 Document 생성
     */
    private fun createTestDocument(): Document {
        val document = Document()
        val section = Section()
        val paragraph = Paragraph()
        val run = Run(text = "Test Document")
        paragraph.addElement(run)
        section.addParagraph(paragraph)
        document.addSection(section)
        return document
    }

    /**
     * 복잡한 Document 생성 (10 paragraphs, DrawingElement 포함)
     */
    private fun createComplexDocument(): Document {
        val document = Document()
        val section = Section()

        // 10개 Paragraph 추가
        repeat(10) { i ->
            val paragraph = Paragraph()
            val run = Run(text = "Paragraph $i")
            paragraph.addElement(run)

            // 일부 Paragraph에 DrawingElement 추가
            if (i % 2 == 0) {
                val drawingElement = createTestDrawingElement()
                paragraph.addElement(drawingElement)
            }

            section.addParagraph(paragraph)
        }

        document.addSection(section)
        return document
    }

    /**
     * 테스트용 DrawingElement 생성
     */
    private fun createTestDrawingElement(): DrawingElement {
        val drawingElement = DrawingElement()
        val stroke = Stroke(
            id = "test_stroke",
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 2.0f
        )

        // 5개 포인트 추가
        repeat(5) { i ->
            val point = StrokePoint(
                x = 100 + i * 10,
                y = 100 + i * 10,
                pressure = 0.5f,
                timestamp = System.currentTimeMillis()
            )
            stroke.addPoint(point)
        }

        drawingElement.addStroke(stroke)
        return drawingElement
    }
}
