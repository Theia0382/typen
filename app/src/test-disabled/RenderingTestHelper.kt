package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import com.starpiece.docunote.domain.entity.Document
import com.starpiece.docunote.domain.entity.DrawingElement
import com.starpiece.docunote.domain.entity.Paragraph
import com.starpiece.docunote.domain.entity.Run
import com.starpiece.docunote.domain.entity.Section
import com.starpiece.docunote.domain.entity.Stroke
import com.starpiece.docunote.domain.entity.StrokePoint
import com.starpiece.docunote.domain.entity.TextFormat
import com.starpiece.docunote.domain.value.FontFamily
import com.starpiece.docunote.domain.value.PenType
import com.starpiece.docunote.domain.value.RectEMU
import org.mockito.kotlin.mock

/**
 * Rendering Module 테스트를 위한 헬퍼 유틸리티
 *
 * Canvas Mock 전략:
 * - JUnit 테스트: Mockito로 Canvas를 Mock하여 메서드 호출 검증
 * - 장점: 빠른 실행, CI/CD 적합
 * - 단점: 실제 렌더링 결과 검증 불가
 *
 * Instrumentation 테스트 (추후 구현):
 * - 실제 Canvas와 Bitmap을 사용하여 픽셀 단위 검증
 * - 장점: 시각적 정확성 검증 가능
 * - 단점: 느린 실행 속도
 */
object RenderingTestHelper {

    /**
     * Mock Canvas 생성
     *
     * JUnit 테스트에서 Canvas 메서드 호출 검증용
     */
    fun createMockCanvas(): Canvas {
        return mock()
    }

    /**
     * Test용 Document 생성
     *
     * @param paragraphCount Paragraph 개수
     * @param runsPerParagraph Paragraph당 Run 개수
     */
    fun createTestDocument(
        paragraphCount: Int = 5,
        runsPerParagraph: Int = 3
    ): Document {
        val paragraphs = (1..paragraphCount).map { pIdx ->
            val runs = (1..runsPerParagraph).map { rIdx ->
                Run(
                    text = "Paragraph $pIdx Run $rIdx ",
                    format = TextFormat(
                        fontFamily = FontFamily.SANS_SERIF,
                        fontSize = 28  // 14pt = 28 half-points
                    )
                )
            }
            Paragraph(id = "p_$pIdx", runs = runs.toMutableList())
        }

        val section = Section(id = "s_1", paragraphs = paragraphs.toMutableList())
        return Document(id = "doc_test", sections = mutableListOf(section))
    }

    /**
     * 텍스트 + 손글씨가 포함된 Document 생성
     */
    fun createDocumentWithTextAndDrawing(): Document {
        val run = Run(
            text = "Hello World",
            format = TextFormat(fontSize = 28)
        )

        val stroke = Stroke(
            id = "stroke_1",
            points = mutableListOf(
                StrokePoint(x = 500_000, y = 500_000, pressure = 0.5f, timestamp = 0),
                StrokePoint(x = 600_000, y = 600_000, pressure = 0.8f, timestamp = 100)
            ),
            penType = PenType.PEN,
            color = Color.RED,
            baseWidth = 2f
        )

        val drawingElement = DrawingElement(
            id = "draw_1",
            strokes = mutableListOf(stroke)
        )

        val paragraph = Paragraph(
            id = "p_1",
            runs = mutableListOf(run),
            drawingElements = mutableListOf(drawingElement)
        )

        val section = Section(id = "s_1", paragraphs = mutableListOf(paragraph))
        return Document(id = "doc_test", sections = mutableListOf(section))
    }

    /**
     * 대량 Document 생성 (성능 테스트용)
     */
    fun createLargeDocument(
        paragraphCount: Int = 100,
        runsPerParagraph: Int = 10
    ): Document {
        return createTestDocument(paragraphCount, runsPerParagraph)
    }

    /**
     * 복잡한 Stroke 생성 (성능 테스트용)
     *
     * @param pointCount Point 개수
     * @param id Stroke ID
     */
    fun createTestStroke(
        pointCount: Int = 100,
        id: String = "stroke_test",
        color: Int = Color.BLACK,
        penType: PenType = PenType.PEN
    ): Stroke {
        val points = (0 until pointCount).map { idx ->
            StrokePoint(
                x = (100_000 + idx * 10_000),
                y = (100_000 + idx * 10_000),
                pressure = 0.5f + (idx % 5) * 0.1f,
                timestamp = idx.toLong() * 10
            )
        }

        return Stroke(
            id = id,
            points = points.toMutableList(),
            penType = penType,
            color = color,
            baseWidth = 2f
        )
    }

    /**
     * Test용 Paint 생성
     */
    fun createTestPaint(
        color: Int = Color.BLACK,
        textSize: Float = 14f * (160f / 72f),  // 14pt at 160 DPI
        isBold: Boolean = false,
        isItalic: Boolean = false
    ): Paint {
        return Paint().apply {
            this.color = color
            this.textSize = textSize
            this.isAntiAlias = true

            // Note: JUnit 환경에서는 Typeface.create가 작동하지 않을 수 있음
            // Instrumentation 테스트에서는 실제 Typeface 사용 가능
        }
    }

    /**
     * Paragraph Bounds 계산 (테스트용 간단한 구현)
     */
    fun getParagraphBounds(paragraph: Paragraph): RectEMU {
        // 테스트용 간단한 바운딩 박스 계산
        // 실제로는 PositionCalculator를 사용해야 함
        val paragraphIndex = paragraph.id.removePrefix("p_").toIntOrNull() ?: 0

        return RectEMU(
            left = 0,
            top = paragraphIndex * 1_000_000,  // 각 Paragraph는 1cm 높이로 가정
            right = 10_000_000,  // 10cm 너비
            bottom = (paragraphIndex + 1) * 1_000_000
        )
    }

    /**
     * 커서 X 좌표 계산 (테스트용 간단한 구현)
     */
    fun calculateExpectedCursorX(
        paragraph: Paragraph,
        run: Run,
        offset: Int
    ): Float {
        // 테스트용 간단한 커서 위치 계산
        // 실제로는 TextRenderer.measureText를 사용해야 함
        return 100f + offset * 10f  // 1문자당 10px로 가정
    }

    /**
     * Canvas 호출 검증 헬퍼
     */
    object CanvasVerifier {
        /**
         * drawText 호출 여부 검증
         */
        fun verifyDrawTextCalled(
            canvas: Canvas,
            text: String,
            x: Float,
            y: Float
        ) {
            org.mockito.kotlin.verify(canvas).drawText(
                org.mockito.kotlin.eq(text),
                org.mockito.kotlin.eq(x),
                org.mockito.kotlin.eq(y),
                org.mockito.kotlin.any()
            )
        }

        /**
         * drawPath 호출 여부 검증
         */
        fun verifyDrawPathCalled(canvas: Canvas) {
            org.mockito.kotlin.verify(canvas, org.mockito.kotlin.atLeastOnce())
                .drawPath(
                    org.mockito.kotlin.any(),
                    org.mockito.kotlin.any()
                )
        }

        /**
         * drawLine 호출 여부 검증 (커서)
         */
        fun verifyDrawLineCalled(canvas: Canvas) {
            org.mockito.kotlin.verify(canvas, org.mockito.kotlin.atLeastOnce())
                .drawLine(
                    org.mockito.kotlin.any(),
                    org.mockito.kotlin.any(),
                    org.mockito.kotlin.any(),
                    org.mockito.kotlin.any(),
                    org.mockito.kotlin.any()
                )
        }
    }
}
