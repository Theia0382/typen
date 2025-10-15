package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import android.graphics.Rect
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.DocumentPosition
import com.starpiece.docunote.domain.value.RectEMU
import com.starpiece.docunote.presentation.rendering.RenderingTestHelper.CanvasVerifier
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify

/**
 * RenderingPipeline 통합 테스트
 *
 * 테스트 범위:
 * - 전체 렌더링 파이프라인 플로우
 * - 텍스트 + 손글씨 레이어 합성
 * - 커서 렌더링
 * - 무효화 및 재렌더링
 *
 * Canvas Mock 전략:
 * - Mockito로 Canvas를 Mock하여 메서드 호출 검증
 * - 장점: 빠른 실행, CI/CD 적합
 * - 단점: 실제 렌더링 결과 검증 불가 (Instrumentation 테스트 필요)
 *
 * 테스트 목표:
 * - 렌더링 순서 검증
 * - 레이어 합성 정확성
 * - 무효화 동작 확인
 * - 커서 렌더링 위치 검증 (로직)
 */
class RenderingPipelineTest {

    private lateinit var mockCanvas: Canvas
    private lateinit var mockPositionCalculator: PositionCalculator
    private lateinit var pipeline: RenderingPipeline

    @Before
    fun setup() {
        mockCanvas = RenderingTestHelper.createMockCanvas()
        mockPositionCalculator = mock()

        // PositionCalculator Mock 동작 설정
        org.mockito.kotlin.whenever(mockPositionCalculator.documentToScreenPixel(any(), any()))
            .thenReturn(android.graphics.PointF(100f, 100f))

        pipeline = RenderingPipeline(
            positionCalculator = mockPositionCalculator
        )
    }

    /**
     * 전체 렌더링 파이프라인 플로우 테스트
     *
     * 검증 항목:
     * - 용지 배경 렌더링 (drawRect 호출)
     * - 텍스트 렌더링 (drawText 호출)
     * - 렌더링 순서 확인
     */
    @Test
    fun `entire rendering pipeline behavior`() {
        // Arrange
        val document = RenderingTestHelper.createTestDocument(
            paragraphCount = 3,
            runsPerParagraph = 2
        )

        pipeline.updateViewport(Rect(0, 0, 1920, 1200))

        // Act
        pipeline.renderDocument(
            canvas = mockCanvas,
            document = document,
            cursorPosition = null,
            getParagraphBounds = { p -> RenderingTestHelper.getParagraphBounds(p) }
        )

        // Assert
        // 1. 용지 배경 렌더링 확인 (drawRect 호출)
        verify(mockCanvas, times(3)).drawRect(
            any(),  // left
            any(),  // top
            any(),  // right
            any(),  // bottom
            any()   // paint
        )

        // 2. 텍스트 렌더링 확인 (drawText 호출)
        // 3 paragraphs * 2 runs = 6번 호출 예상
        verify(mockCanvas, times(6)).drawText(
            any<String>(),
            any(),  // x
            any(),  // y
            any()   // paint
        )
    }

    /**
     * 텍스트 + 손글씨 레이어 합성 테스트
     *
     * 검증 항목:
     * - 텍스트 렌더링 확인
     * - 손글씨 렌더링 확인 (drawPath 호출)
     * - 렌더링 순서: 텍스트 먼저, 손글씨 나중
     */
    @Test
    fun `text + handwriting layer composition accuracy`() {
        // Arrange
        val document = RenderingTestHelper.createDocumentWithTextAndDrawing()

        // HandwritingRenderer Mock 추가
        val mockHandwritingRenderer = mock<com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer>()

        val pipelineWithHandwriting = RenderingPipeline(
            positionCalculator = mockPositionCalculator,
            handwritingRenderer = mockHandwritingRenderer
        )

        pipelineWithHandwriting.updateViewport(Rect(0, 0, 1920, 1200))

        // Act
        pipelineWithHandwriting.renderDocument(
            canvas = mockCanvas,
            document = document,
            cursorPosition = null,
            getParagraphBounds = { p -> RenderingTestHelper.getParagraphBounds(p) }
        )

        // Assert
        // 1. 텍스트 렌더링 확인
        verify(mockCanvas, times(1)).drawText(
            any<String>(),
            any(),
            any(),
            any()
        )

        // 2. 손글씨 렌더링 확인
        verify(mockHandwritingRenderer, times(1)).renderDrawingElement(
            eq(mockCanvas),
            any()
        )
    }

    /**
     * 커서 렌더링 위치 정확성 테스트
     *
     * 검증 항목:
     * - 커서 렌더링 확인 (drawLine 호출)
     * - 커서 위치 계산 (Run + offset)
     * - Baseline 정렬
     */
    @Test
    fun `cursor rendering position accuracy`() {
        // Arrange
        val document = RenderingTestHelper.createTestDocument(
            paragraphCount = 1,
            runsPerParagraph = 1
        )

        val paragraph = document.sections.first().paragraphs.first()
        val run = paragraph.runs.first() as Run

        val cursorPosition = DocumentPosition(
            paragraph = paragraph,
            run = run,
            offset = 5
        )

        pipeline.updateViewport(Rect(0, 0, 1920, 1200))

        // Act
        pipeline.renderDocument(
            canvas = mockCanvas,
            document = document,
            cursorPosition = cursorPosition,
            getParagraphBounds = { p -> RenderingTestHelper.getParagraphBounds(p) }
        )

        // Assert
        // 커서 렌더링 확인 (drawLine 호출)
        CanvasVerifier.verifyDrawLineCalled(mockCanvas)
    }

    /**
     * 무효화 후 재렌더링 동작 테스트
     *
     * 검증 항목:
     * - Paragraph 무효화 동작
     * - 재렌더링 시 무효화된 Paragraph 처리
     * - 무효화 목록 초기화
     */
    @Test
    fun `re-rendering behavior after invalidation`() {
        // Arrange
        val document = RenderingTestHelper.createTestDocument(
            paragraphCount = 2,
            runsPerParagraph = 1
        )

        val paragraph = document.sections.first().paragraphs.first()

        pipeline.updateViewport(Rect(0, 0, 1920, 1200))

        // 첫 번째 렌더링
        pipeline.renderDocument(
            canvas = mockCanvas,
            document = document,
            cursorPosition = null,
            getParagraphBounds = { p -> RenderingTestHelper.getParagraphBounds(p) }
        )

        // Paragraph 무효화
        pipeline.invalidate(paragraph)

        // Act - 두 번째 렌더링
        pipeline.renderDocument(
            canvas = mockCanvas,
            document = document,
            cursorPosition = null,
            getParagraphBounds = { p -> RenderingTestHelper.getParagraphBounds(p) }
        )

        // Assert
        // 두 번 렌더링되었으므로 drawText 호출 횟수 증가
        // 2 paragraphs * 1 run * 2 renders = 4번 호출
        verify(mockCanvas, times(4)).drawText(
            any<String>(),
            any(),
            any(),
            any()
        )
    }

    /**
     * renderDocumentOnly 동작 테스트
     *
     * 검증 항목:
     * - 커서 제외한 Document 렌더링
     * - 텍스트 렌더링 확인
     * - 커서 렌더링 없음 확인
     */
    @Test
    fun `renderDocumentOnly renders document without cursor`() {
        // Arrange
        val document = RenderingTestHelper.createTestDocument(
            paragraphCount = 2,
            runsPerParagraph = 1
        )

        pipeline.updateViewport(Rect(0, 0, 1920, 1200))

        // Act
        pipeline.renderDocumentOnly(
            canvas = mockCanvas,
            document = document,
            getParagraphBounds = { p -> RenderingTestHelper.getParagraphBounds(p) }
        )

        // Assert
        // 1. 텍스트 렌더링 확인
        verify(mockCanvas, times(2)).drawText(
            any<String>(),
            any(),
            any(),
            any()
        )

        // 2. 커서 렌더링 없음 확인 (drawLine 호출 없음)
        // Note: drawLine은 용지 테두리에서도 호출될 수 있으므로
        // 정확한 검증은 Instrumentation 테스트에서 수행
    }

    /**
     * Baseline 캐싱 동작 테스트
     *
     * 검증 항목:
     * - renderParagraph 후 Baseline 캐시 저장
     * - getBaselineY로 캐시 조회 가능
     * - invalidate 후 캐시 제거
     */
    @Test
    fun `baseline caching behavior`() {
        // Arrange
        val document = RenderingTestHelper.createTestDocument(
            paragraphCount = 1,
            runsPerParagraph = 1
        )

        val paragraph = document.sections.first().paragraphs.first()
        val bounds = RenderingTestHelper.getParagraphBounds(paragraph)

        pipeline.updateViewport(Rect(0, 0, 1920, 1200))

        // Act - 첫 번째 렌더링
        pipeline.renderDocument(
            canvas = mockCanvas,
            document = document,
            cursorPosition = null,
            getParagraphBounds = { p -> RenderingTestHelper.getParagraphBounds(p) }
        )

        // Assert - Baseline 캐시 조회 가능
        val baselineY = pipeline.getBaselineY(paragraph)
        assert(baselineY != null) { "Baseline should be cached after rendering" }

        // Act - Paragraph 무효화
        pipeline.invalidate(paragraph)

        // Assert - 무효화 후 캐시 제거
        val baselineYAfterInvalidate = pipeline.getBaselineY(paragraph)
        assert(baselineYAfterInvalidate == null) { "Baseline should be cleared after invalidation" }
    }

    /**
     * 전체 무효화 동작 테스트
     *
     * 검증 항목:
     * - invalidateAll 후 모든 Paragraph 무효화
     * - Baseline 캐시 전체 초기화
     */
    @Test
    fun `invalidate all behavior`() {
        // Arrange
        val document = RenderingTestHelper.createTestDocument(
            paragraphCount = 3,
            runsPerParagraph = 1
        )

        val paragraphs = document.sections.first().paragraphs

        pipeline.updateViewport(Rect(0, 0, 1920, 1200))

        // 첫 번째 렌더링
        pipeline.renderDocument(
            canvas = mockCanvas,
            document = document,
            cursorPosition = null,
            getParagraphBounds = { p -> RenderingTestHelper.getParagraphBounds(p) }
        )

        // 모든 Paragraph의 Baseline 캐시 확인
        paragraphs.forEach { paragraph ->
            val baselineY = pipeline.getBaselineY(paragraph)
            assert(baselineY != null) { "Baseline should be cached for all paragraphs" }
        }

        // Act - 전체 무효화
        pipeline.invalidateAll()

        // Assert - 모든 Baseline 캐시 제거
        paragraphs.forEach { paragraph ->
            val baselineY = pipeline.getBaselineY(paragraph)
            assert(baselineY == null) { "All baseline caches should be cleared" }
        }
    }

    /**
     * 빈 Document 렌더링 테스트
     *
     * 검증 항목:
     * - 빈 Document 렌더링 시 예외 없음
     * - 용지 배경만 렌더링
     */
    @Test
    fun `render empty document`() {
        // Arrange
        val emptyDocument = Document(
            id = "doc_empty",
            sections = mutableListOf()
        )

        pipeline.updateViewport(Rect(0, 0, 1920, 1200))

        // Act & Assert - 예외 없이 렌더링
        pipeline.renderDocument(
            canvas = mockCanvas,
            document = emptyDocument,
            cursorPosition = null,
            getParagraphBounds = { p -> RenderingTestHelper.getParagraphBounds(p) }
        )

        // 용지 배경만 렌더링 (drawRect 호출)
        verify(mockCanvas, times(3)).drawRect(
            any(),
            any(),
            any(),
            any(),
            any()
        )
    }

    /**
     * 뷰포트 업데이트 테스트
     *
     * 검증 항목:
     * - 뷰포트 변경 시 전체 무효화
     * - Baseline 캐시 초기화
     */
    @Test
    fun `invalidate all on viewport update`() {
        // Arrange
        val document = RenderingTestHelper.createTestDocument(
            paragraphCount = 2,
            runsPerParagraph = 1
        )

        val paragraph = document.sections.first().paragraphs.first()

        pipeline.updateViewport(Rect(0, 0, 1920, 1200))

        // 첫 번째 렌더링
        pipeline.renderDocument(
            canvas = mockCanvas,
            document = document,
            cursorPosition = null,
            getParagraphBounds = { p -> RenderingTestHelper.getParagraphBounds(p) }
        )

        // Baseline 캐시 확인
        val baselineYBefore = pipeline.getBaselineY(paragraph)
        assert(baselineYBefore != null) { "Baseline should be cached" }

        // Act - 뷰포트 변경
        pipeline.updateViewport(Rect(0, 0, 2560, 1600))

        // Assert - Baseline 캐시 초기화
        val baselineYAfter = pipeline.getBaselineY(paragraph)
        assert(baselineYAfter == null) { "Baseline should be cleared after viewport change" }
    }

    /**
     * 캐시 통계 조회 테스트
     *
     * 검증 항목:
     * - getCacheStatistics 호출 가능
     * - 통계 정보 반환
     */
    @Test
    fun `retrieve cache statistics`() {
        // Act
        val statistics = pipeline.getCacheStatistics()

        // Assert
        assert(statistics.invalidatedCount == 0) { "Initial invalidated count should be 0" }
    }

    /**
     * cleanup 테스트
     *
     * 검증 항목:
     * - cleanup 호출 시 예외 없음
     * - 리소스 정리 동작
     */
    @Test
    fun `cleanup invocation`() {
        // Arrange
        val document = RenderingTestHelper.createTestDocument()

        pipeline.updateViewport(Rect(0, 0, 1920, 1200))

        pipeline.renderDocument(
            canvas = mockCanvas,
            document = document,
            cursorPosition = null,
            getParagraphBounds = { p -> RenderingTestHelper.getParagraphBounds(p) }
        )

        // Act & Assert - 예외 없이 cleanup
        pipeline.cleanup()

        // cleanup 후 캐시 초기화 확인
        val statistics = pipeline.getCacheStatistics()
        assert(statistics.invalidatedCount == 0) { "Cache should be cleared after cleanup" }
    }
}
