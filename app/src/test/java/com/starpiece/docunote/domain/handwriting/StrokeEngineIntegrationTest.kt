package com.starpiece.docunote.domain.handwriting

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DrawingElement
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Section
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * StrokeEngine Document 통합 테스트
 *
 * StrokeEngine.endStroke()에서 DrawingElement를 생성하여
 * targetParagraph에 추가하는 통합 과정을 검증합니다.
 *
 * 테스트 범위:
 * - Stroke 완료 시 DrawingElement 자동 생성
 * - DrawingElement가 올바른 Paragraph에 추가
 * - 여러 Stroke를 동일 Paragraph에 추가
 * - 직렬화 후 DrawingElement 보존
 * - 유효하지 않은 Stroke 처리
 */
class StrokeEngineIntegrationTest {

    private lateinit var document: Document
    private lateinit var strokeEngine: StrokeEngine
    private lateinit var paragraph: Paragraph

    @Before
    fun setup() {
        // Document 초기화 (Section 1개, Paragraph 1개)
        document = Document()
        val section = Section()
        paragraph = Paragraph()

        section.addParagraph(paragraph)
        document.addSection(section)

        strokeEngine = StrokeEngineImpl(document)
    }

    @Test
    fun `endStroke should add DrawingElement to target paragraph`() {
        // Given: 유효한 스트로크 생성 (3개 포인트)
        strokeEngine.startStroke(1000000, 2000000, 0.8f, paragraph)
        strokeEngine.continueStroke(1100000, 2100000, 0.9f)
        strokeEngine.continueStroke(1200000, 2200000, 0.85f)

        // When: 스트로크 완료
        val finishedStroke = strokeEngine.endStroke()

        // Then: Paragraph에 DrawingElement 1개 추가 확인
        assertEquals(1, paragraph.elements.size)
        assertTrue(
            "First element should be DrawingElement",
            paragraph.elements[0] is DrawingElement
        )

        // DrawingElement 내부 검증
        val drawingElement = paragraph.elements[0] as DrawingElement
        assertEquals(1, drawingElement.getStrokeCount())
        assertEquals(finishedStroke.id, drawingElement.strokes[0].id)
        assertEquals(3, drawingElement.strokes[0].getPointCount())
    }

    @Test
    fun `endStroke should validate stroke before adding`() {
        // Given: 유효하지 않은 스트로크 (1개 포인트만)
        strokeEngine.startStroke(1000000, 2000000, 0.8f, paragraph)

        // When/Then: 예외 발생
        try {
            strokeEngine.endStroke()
            fail("Should throw IllegalStateException for invalid stroke")
        } catch (e: IllegalStateException) {
            // 예외 발생 확인
            assertTrue(
                "Exception message should mention validation",
                e.message?.contains("validation") == true ||
                e.message?.contains("2 points") == true
            )
        }

        // Paragraph에 추가되지 않았는지 확인
        assertEquals(0, paragraph.elements.size)
    }

    @Test
    fun `multiple strokes should be added to same paragraph`() {
        // Given/When: 첫 번째 스트로크 추가
        strokeEngine.startStroke(1000000, 2000000, 0.8f, paragraph)
        strokeEngine.continueStroke(1100000, 2100000, 0.9f)
        val stroke1 = strokeEngine.endStroke()

        // 두 번째 스트로크 추가
        strokeEngine.startStroke(2000000, 3000000, 0.7f, paragraph)
        strokeEngine.continueStroke(2100000, 3100000, 0.8f)
        val stroke2 = strokeEngine.endStroke()

        // Then: 2개의 DrawingElement 추가 확인
        assertEquals(2, paragraph.elements.size)
        assertTrue(paragraph.elements[0] is DrawingElement)
        assertTrue(paragraph.elements[1] is DrawingElement)

        // 각 DrawingElement에 올바른 Stroke 포함 확인
        val drawing1 = paragraph.elements[0] as DrawingElement
        val drawing2 = paragraph.elements[1] as DrawingElement

        assertEquals(stroke1.id, drawing1.strokes[0].id)
        assertEquals(stroke2.id, drawing2.strokes[0].id)
    }

    @Test
    fun `stroke serialization should preserve DrawingElement`() {
        // Given: 스트로크 추가
        strokeEngine.startStroke(1000000, 2000000, 0.8f, paragraph)
        strokeEngine.continueStroke(1100000, 2100000, 0.9f)
        val originalStroke = strokeEngine.endStroke()

        // When: JSON 직렬화 → 역직렬화
        val json = Json.encodeToString(document)
        val deserializedDoc = Json.decodeFromString<Document>(json)

        // Then: DrawingElement 유지 확인
        val deserializedParagraph = deserializedDoc.sections[0].paragraphs[0]
        assertEquals(1, deserializedParagraph.elements.size)

        val drawingElement = deserializedParagraph.elements[0] as DrawingElement
        assertEquals(originalStroke.id, drawingElement.strokes[0].id)
        assertEquals(originalStroke.getPointCount(), drawingElement.strokes[0].getPointCount())

        // 첫 번째와 마지막 포인트 좌표 확인 (정밀도 검증)
        val originalPoints = originalStroke.points
        val deserializedPoints = drawingElement.strokes[0].points

        assertEquals(originalPoints[0].x, deserializedPoints[0].x)
        assertEquals(originalPoints[0].y, deserializedPoints[0].y)
        assertEquals(originalPoints[0].pressure, deserializedPoints[0].pressure, 0.001f)
    }

    @Test
    fun `stroke should contain correct pressure values`() {
        // Given: 다양한 필압 값으로 스트로크 생성
        strokeEngine.startStroke(1000000, 2000000, 0.5f, paragraph)
        strokeEngine.continueStroke(1100000, 2100000, 0.8f)
        strokeEngine.continueStroke(1200000, 2200000, 0.3f)
        val finishedStroke = strokeEngine.endStroke()

        // When: DrawingElement에서 Stroke 가져오기
        val drawingElement = paragraph.elements[0] as DrawingElement
        val stroke = drawingElement.strokes[0]

        // Then: 필압 값 검증
        assertEquals(3, stroke.getPointCount())
        assertEquals(0.5f, stroke.points[0].pressure, 0.001f)
        assertEquals(0.8f, stroke.points[1].pressure, 0.001f)
        assertEquals(0.3f, stroke.points[2].pressure, 0.001f)
    }

    @Test
    fun `stroke bounds should be calculated correctly`() {
        // Given: 특정 영역에 스트로크 생성
        val x1 = 1000000
        val y1 = 2000000
        val x2 = 1500000
        val y2 = 2500000

        strokeEngine.startStroke(x1, y1, 0.8f, paragraph)
        strokeEngine.continueStroke(x2, y2, 0.9f)
        strokeEngine.endStroke()

        // When: DrawingElement의 bounds 가져오기
        val drawingElement = paragraph.elements[0] as DrawingElement
        val bounds = drawingElement.bounds

        // Then: 바운딩 박스가 스트로크 영역을 포함하는지 확인
        assertTrue("Bounds should include all stroke points", bounds.left <= x1)
        assertTrue("Bounds should include all stroke points", bounds.top <= y1)
        assertTrue("Bounds should include all stroke points", bounds.right >= x2)
        assertTrue("Bounds should include all stroke points", bounds.bottom >= y2)
    }

    @Test
    fun `different paragraphs should receive different strokes`() {
        // Given: 두 번째 Paragraph 추가
        val paragraph2 = Paragraph()
        document.sections[0].addParagraph(paragraph2)

        // When: 각 Paragraph에 스트로크 추가
        strokeEngine.startStroke(1000000, 2000000, 0.8f, paragraph)
        strokeEngine.continueStroke(1100000, 2100000, 0.9f)
        strokeEngine.endStroke()

        strokeEngine.startStroke(3000000, 4000000, 0.7f, paragraph2)
        strokeEngine.continueStroke(3100000, 4100000, 0.8f)
        strokeEngine.endStroke()

        // Then: 각 Paragraph에 1개씩 DrawingElement 추가 확인
        assertEquals(1, paragraph.elements.size)
        assertEquals(1, paragraph2.elements.size)

        val drawing1 = paragraph.elements[0] as DrawingElement
        val drawing2 = paragraph2.elements[0] as DrawingElement

        // 바운딩 박스가 다른지 확인 (다른 위치)
        assertNotEquals(drawing1.bounds, drawing2.bounds)
    }
}
