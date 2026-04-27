package com.starpiece.docunote.domain.handwriting

import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.data.handwriting.serializer.StrokeSerializerUtil
import com.starpiece.docunote.domain.document.model.DrawingElement
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 직렬화 사이클 통합 테스트
 *
 * 손글씨 데이터의 직렬화/역직렬화 무결성을 검증합니다.
 *
 * 테스트 시나리오:
 * 1. 단일 Stroke 직렬화 사이클 (JSON → Stroke → JSON)
 * 2. DrawingElement 직렬화 사이클 (여러 스트로크 포함)
 * 3. Document 전체 직렬화 사이클 (Section-Paragraph 구조 보존)
 * 4. 대량 스트로크 직렬화 성능 검증 (100개)
 */
class SerializationCycleTest : BaseTest() {

    /**
     * 테스트 2.1: 단일 스트로크 직렬화 사이클
     *
     * Given: 스트로크 생성
     * When: JSON 직렬화 → 역직렬화
     * Then: 데이터 무결성 검증 (좌표, 필압, 색상, 펜 타입 등)
     */
    @Test
    fun `single stroke should survive serialization cycle`() {
        // Given: 스트로크 생성
        val stroke = Stroke(
            id = "test-stroke-1",
            _points = mutableListOf(
                StrokePoint(1000000, 2000000, 0.8f, System.currentTimeMillis()),
                StrokePoint(1100000, 2100000, 0.9f, System.currentTimeMillis()),
                StrokePoint(1200000, 2200000, 0.85f, System.currentTimeMillis())
            ),
            penType = PenType.PRESSURE_PEN,
            color = 0xFF0000FF.toInt(),
            baseWidth = 3.0f
        )

        // When: JSON 직렬화 → 역직렬화
        val json = StrokeSerializerUtil.serializeStroke(stroke, prettyPrint = false)
        val deserializedStroke = StrokeSerializerUtil.deserializeStroke(json)

        // Then: 데이터 무결성 검증
        assertEquals("Stroke ID should match", stroke.id, deserializedStroke.id)
        assertEquals("Point count should match", stroke.getPointCount(), deserializedStroke.getPointCount())
        assertEquals("Pen type should match", stroke.penType, deserializedStroke.penType)
        assertEquals("Color should match", stroke.color, deserializedStroke.color)
        assertEquals("Base width should match", stroke.baseWidth, deserializedStroke.baseWidth, 0.001f)

        // 포인트 좌표 및 필압 정확도 검증
        for (i in 0 until stroke.getPointCount()) {
            assertEquals("X coordinate should match for point $i",
                stroke.points[i].x, deserializedStroke.points[i].x)
            assertEquals("Y coordinate should match for point $i",
                stroke.points[i].y, deserializedStroke.points[i].y)
            assertEquals("Pressure should match for point $i",
                stroke.points[i].pressure, deserializedStroke.points[i].pressure, 0.001f)
        }
    }

    /**
     * 테스트 2.2: DrawingElement 직렬화 사이클
     *
     * Given: 여러 스트로크를 포함한 DrawingElement
     * When: JSON 직렬화 → 역직렬화
     * Then: DrawingElement 구조, 바운딩 박스 검증
     */
    @Test
    fun `DrawingElement with multiple strokes should survive serialization`() {
        // Given: 여러 스트로크를 포함한 DrawingElement
        val stroke1 = HandwritingTestUtils.createTestStroke(1000000, 2000000, 3)
        val stroke2 = HandwritingTestUtils.createTestStroke(3000000, 4000000, 5)

        val drawingElement = DrawingElement(
            id = "test-drawing-1",
            _strokes = mutableListOf(stroke1, stroke2)
        )

        // When: JSON 직렬화 → 역직렬화
        val json = StrokeSerializerUtil.serializeDrawingElement(drawingElement)
        val deserialized = StrokeSerializerUtil.deserializeDrawingElement(json)

        // Then: DrawingElement 검증
        assertEquals("DrawingElement ID should match", drawingElement.id, deserialized.id)
        assertEquals("Stroke count should match", 2, deserialized.getStrokeCount())

        // 바운딩 박스 검증
        assertEquals("Bounding box left should match",
            drawingElement.bounds.left, deserialized.bounds.left)
        assertEquals("Bounding box top should match",
            drawingElement.bounds.top, deserialized.bounds.top)
        assertEquals("Bounding box right should match",
            drawingElement.bounds.right, deserialized.bounds.right)
        assertEquals("Bounding box bottom should match",
            drawingElement.bounds.bottom, deserialized.bounds.bottom)

        // 각 스트로크 검증
        for (i in 0 until 2) {
            val originalStroke = drawingElement.strokes[i]
            val deserializedStroke = deserialized.strokes[i]

            assertEquals("Stroke $i point count should match",
                originalStroke.getPointCount(), deserializedStroke.getPointCount())
            assertEquals("Stroke $i pen type should match",
                originalStroke.penType, deserializedStroke.penType)
        }
    }

    /**
     * 테스트 2.3: Document 전체 직렬화 사이클
     *
     * Given: 손글씨를 포함한 Document
     * When: Document 직렬화 → 역직렬화
     * Then: Section-Paragraph 구조, DrawingElement 보존 검증
     */
    @Test
    fun `Document with handwriting should survive serialization`() {
        // Given: 손글씨를 포함한 Document
        val document = HandwritingTestFixtures.createEmptyDocument()
        val section = document.sections[0]
        val paragraph = section.paragraphs[0]

        val strokeEngine = StrokeEngineImpl(document)
        strokeEngine.startStroke(1000000, 2000000, 0.8f, paragraph)
        strokeEngine.continueStroke(1100000, 2100000, 0.9f)
        strokeEngine.continueStroke(1200000, 2200000, 0.85f)
        strokeEngine.endStroke()  // DrawingElement 추가됨

        // When: Document 직렬화 → 역직렬화 (Stream API, .dnote ZIP 컨테이너)
        val serializer = DnoteDocumentSerializer()
        val baos = java.io.ByteArrayOutputStream()
        serializer.serialize(document, baos)
        val data = baos.toByteArray()
        val deserializedDoc = serializer.deserialize(java.io.ByteArrayInputStream(data))

        // Then: Document 구조 검증
        assertEquals("Section count should match", 1, deserializedDoc.sections.size)
        assertEquals("Paragraph count should match", 1, deserializedDoc.sections[0].paragraphs.size)

        val deserializedParagraph = deserializedDoc.sections[0].paragraphs[0]
        // Note: Paragraph starts with 1 empty Run, plus 1 DrawingElement = 2 elements
        assertEquals("Element count should match", 2, deserializedParagraph.elements.size)
        assertTrue("Second element should be DrawingElement",
            deserializedParagraph.elements[1] is DrawingElement)

        val drawing = deserializedParagraph.elements[1] as DrawingElement
        assertEquals("Stroke count should match", 1, drawing.getStrokeCount())
        assertEquals("Point count should match", 3, drawing.strokes[0].getPointCount())

        // 스트로크 데이터 검증
        val originalStroke = (paragraph.elements[1] as DrawingElement).strokes[0]
        val deserializedStroke = drawing.strokes[0]

        assertTrue("Strokes should be similar",
            HandwritingTestUtils.strokesAreSimilar(originalStroke, deserializedStroke))
    }

    /**
     * 테스트 2.4: 대량 스트로크 직렬화 성능 검증
     *
     * Given: 100개 스트로크를 포함한 Document
     * When: 직렬화 성능 측정
     * Then: 성능 검증 (100개 스트로크 < 2초)
     *
     * DOCUNOTE-126: JsonDocumentSerializer → DnoteDocumentSerializer 마이그레이션.
     * .dnote ZIP 컨테이너는 ZIP DEFLATE level 6 + SHA-256 무결성 누적 + manifest.json
     * 추가 entry 오버헤드를 가지므로 임계값을 1초 → 2초로 완화합니다.
     * 정확한 임계값은 DOCUNOTE-129 (성능 검증 이슈) 에서 실측 후 재정의합니다.
     */
    @Test
    fun `serialization should handle many strokes efficiently`() {
        // Given: 100개 스트로크를 포함한 Document
        val document = HandwritingTestFixtures.createEmptyDocument()
        val paragraph = document.sections[0].paragraphs[0]
        val strokeEngine = StrokeEngineImpl(document)

        repeat(100) { i ->
            strokeEngine.startStroke(
                x = 1000000 + i * 10000,
                y = 2000000 + i * 10000,
                pressure = 0.8f,
                targetParagraph = paragraph
            )
            strokeEngine.continueStroke(
                x = 1100000 + i * 10000,
                y = 2100000 + i * 10000,
                pressure = 0.9f
            )
            strokeEngine.endStroke()
        }

        // When: 직렬화 성능 측정 (Stream API, .dnote ZIP 컨테이너)
        val serializer = DnoteDocumentSerializer()
        val startTime = System.currentTimeMillis()
        val baos = java.io.ByteArrayOutputStream()
        serializer.serialize(document, baos)
        val data = baos.toByteArray()
        val serializeTime = System.currentTimeMillis() - startTime

        // Then: 성능 검증 (100개 스트로크 < 2초, ZIP 압축 + SHA-256 오버헤드 반영)
        assertTrue("Serialization should complete within 2 seconds (took ${serializeTime}ms)",
            serializeTime < 2000)

        // When: 역직렬화 성능 측정 (Stream API)
        val deserializeStart = System.currentTimeMillis()
        val deserializedDoc = serializer.deserialize(java.io.ByteArrayInputStream(data))
        val deserializeTime = System.currentTimeMillis() - deserializeStart

        // Then: 역직렬화 성능 검증 (< 2초)
        assertTrue("Deserialization should complete within 2 seconds (took ${deserializeTime}ms)",
            deserializeTime < 2000)

        // Then: 데이터 무결성 검증
        // Note: Paragraph starts with 1 empty Run, plus 100 DrawingElements = 101 elements
        assertEquals("All DrawingElements should be preserved (plus initial Run)",
            101, deserializedDoc.sections[0].paragraphs[0].elements.size)

        // 샘플 스트로크 검증 (첫 번째, 중간, 마지막)
        // Note: DrawingElements start at index 1 (index 0 is the initial empty Run)
        val indices = listOf(1, 50, 100)  // Adjusted for the initial Run at index 0
        for (idx in indices) {
            val originalElement = paragraph.elements[idx] as DrawingElement
            val deserializedElement = deserializedDoc.sections[0].paragraphs[0].elements[idx] as DrawingElement

            assertEquals("Stroke count should match for element $idx",
                originalElement.getStrokeCount(), deserializedElement.getStrokeCount())
        }

        println("Serialization performance (.dnote ZIP container):")
        println("  - Serialize 100 strokes: ${serializeTime}ms")
        println("  - Deserialize 100 strokes: ${deserializeTime}ms")
        println("  - .dnote data size: ${data.size} bytes")
    }
}
