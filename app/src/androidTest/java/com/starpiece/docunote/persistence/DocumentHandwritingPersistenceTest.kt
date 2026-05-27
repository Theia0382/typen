package com.starpiece.docunote.persistence

import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphElement
import com.starpiece.docunote.domain.document.model.DrawingElement
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumentation Tests for Document-Handwriting Persistence (P1-1)
 *
 * Purpose:
 * - Verify DrawingElement → Document → JSON → Document → DrawingElement 완전 복원
 * - MVP 필수 기능: 손글씨의 영구 저장 검증
 * - Domain 통합: DrawingElement → Paragraph → Document 계층 구조
 *
 * Test Strategy:
 * 1. Create Strokes → DrawingElement → Paragraph → Document
 * 2. Serialize Document to JSON
 * 3. Deserialize JSON to new Document
 * 4. Verify all DrawingElements and Strokes are restored
 *
 * Coverage:
 * - Single DrawingElement persistence
 * - Multiple DrawingElements in same Paragraph
 * - DrawingElements across multiple Paragraphs
 * - Stroke properties preservation (color, width, penType, points)
 * - ID preservation and uniqueness
 *
 * Priority: 🔴 CRITICAL
 * Rationale: 손글씨 데이터 유실은 치명적 (사용자 데이터 손실)
 */
@RunWith(AndroidJUnit4::class)
class DocumentHandwritingPersistenceTest {

    // DOCUNOTE-126: JsonDocumentSerializer → DnoteDocumentSerializer 마이그레이션
    private val serializer = DnoteDocumentSerializer()

    /**
     * Document 라운드트립 헬퍼 (Stream API).
     *
     * .dnote 는 ZIP 바이너리이므로 String 표현이 무의미합니다 (DnoteDocumentSerializer 는
     * serializeToString/deserializeFromString 디버그 메서드를 제공하지 않음). 따라서 본
     * 테스트는 ByteArrayOutputStream/ByteArrayInputStream 을 통한 Stream API 헬퍼로
     * 라운드트립을 수행합니다.
     */
    private fun roundTrip(document: Document): Document {
        val baos = java.io.ByteArrayOutputStream()
        serializer.serialize(document, baos)
        val bytes = baos.toByteArray()
        return serializer.deserialize(java.io.ByteArrayInputStream(bytes))
    }

    /**
     * Test: Single DrawingElement 저장 및 로드
     *
     * Given: Document with 1 Paragraph containing 1 DrawingElement
     * When: Serialize to JSON → Deserialize to new Document
     * Then: DrawingElement fully restored with all strokes and properties
     */
    @Test
    fun document_withDrawingElement_saveAndLoad_strokesRestored() {
        // Given: Create document with DrawingElement
        val originalDocument = Document().apply {
            val section = Section()
            val paragraph = Paragraph()

            // Create stroke with 5 points
            val stroke = Stroke(
                id = "stroke-1",
                penType = PenType.PRESSURE_PEN,
                color = Color.BLUE,
                baseWidth = 3.0f
            ).apply {
                addPoint(StrokePoint(x = 100000L, y = 100000L, pressure = 0.5f))
                addPoint(StrokePoint(x = 200000L, y = 150000L, pressure = 0.7f))
                addPoint(StrokePoint(x = 300000L, y = 200000L, pressure = 1.0f))
                addPoint(StrokePoint(x = 400000L, y = 150000L, pressure = 0.8f))
                addPoint(StrokePoint(x = 500000L, y = 100000L, pressure = 0.6f))
            }

            // Create DrawingElement
            val drawingElement = DrawingElement(id = "drawing-1").apply {
                addStroke(stroke)
            }

            // Add to paragraph → section → document
            paragraph.addElement(drawingElement)
            section.addParagraph(paragraph)
            addSection(section)
        }

        // When: Serialize and deserialize (.dnote ZIP 컨테이너 라운드트립)
        val restoredDocument = roundTrip(originalDocument)

        // Then: Verify document structure
        assertEquals(
            "Document should have 1 section",
            1,
            restoredDocument.sections.size
        )

        val restoredSection = restoredDocument.sections[0]
        assertEquals(
            "Section should have 1 paragraph",
            1,
            restoredSection.paragraphs.size
        )

        val restoredParagraph = restoredSection.paragraphs[0]
        assertEquals(
            "Paragraph should have 1 element",
            1,
            restoredParagraph.elements.size
        )

        // Verify DrawingElement
        val restoredElement = restoredParagraph.elements[0]
        assertTrue(
            "Element should be DrawingElement",
            restoredElement is DrawingElement
        )

        val restoredDrawingElement = restoredElement as DrawingElement
        assertEquals(
            "DrawingElement ID should be preserved",
            "drawing-1",
            restoredDrawingElement.id
        )

        // Verify strokes
        assertEquals(
            "DrawingElement should have 1 stroke",
            1,
            restoredDrawingElement.strokes.size
        )

        val restoredStroke = restoredDrawingElement.strokes[0]
        assertEquals("Stroke ID should be preserved", "stroke-1", restoredStroke.id)
        assertEquals("Pen type should be preserved", PenType.PRESSURE_PEN, restoredStroke.penType)
        assertEquals("Color should be preserved", Color.BLUE, restoredStroke.color)
        assertEquals("Width should be preserved", 3.0f, restoredStroke.baseWidth, 0.01f)

        // Verify points
        assertEquals("Stroke should have 5 points", 5, restoredStroke.points.size)

        val point1 = restoredStroke.points[0]
        assertEquals("Point 1 x", 100000L, point1.x)
        assertEquals("Point 1 y", 100000L, point1.y)
        assertEquals("Point 1 pressure", 0.5f, point1.pressure, 0.01f)

        val point3 = restoredStroke.points[2]
        assertEquals("Point 3 x", 300000L, point3.x)
        assertEquals("Point 3 y", 200000L, point3.y)
        assertEquals("Point 3 pressure", 1.0f, point3.pressure, 0.01f)

        val point5 = restoredStroke.points[4]
        assertEquals("Point 5 x", 500000L, point5.x)
        assertEquals("Point 5 y", 100000L, point5.y)
        assertEquals("Point 5 pressure", 0.6f, point5.pressure, 0.01f)
    }

    /**
     * Test: Multiple DrawingElements 저장 및 로드
     *
     * Given: Document with multiple paragraphs, each containing DrawingElements
     * When: Serialize to JSON → Deserialize to new Document
     * Then: All DrawingElements restored in correct order with all data
     */
    @Test
    fun document_multipleDrawingElements_allPersisted() {
        // Given: Create document with 3 paragraphs, each with DrawingElement
        val originalDocument = Document().apply {
            val section = Section()

            // Paragraph 1: PEN stroke (black)
            val para1 = Paragraph().apply {
                val stroke1 = Stroke(
                    id = "stroke-1",
                    penType = PenType.PEN,
                    color = Color.BLACK,
                    baseWidth = 2.0f
                ).apply {
                    addPoint(StrokePoint(x = 100000L, y = 100000L, pressure = 1.0f))
                    addPoint(StrokePoint(x = 200000L, y = 200000L, pressure = 1.0f))
                }
                addElement(DrawingElement(id = "drawing-1").apply { addStroke(stroke1) })
            }

            // Paragraph 2: PRESSURE_PEN stroke (blue)
            val para2 = Paragraph().apply {
                val stroke2 = Stroke(
                    id = "stroke-2",
                    penType = PenType.PRESSURE_PEN,
                    color = Color.BLUE,
                    baseWidth = 3.0f
                ).apply {
                    addPoint(StrokePoint(x = 300000L, y = 300000L, pressure = 0.5f))
                    addPoint(StrokePoint(x = 400000L, y = 400000L, pressure = 1.0f))
                }
                addElement(DrawingElement(id = "drawing-2").apply { addStroke(stroke2) })
            }

            // Paragraph 3: HIGHLIGHTER stroke (yellow) + Multiple strokes
            val para3 = Paragraph().apply {
                val stroke3a = Stroke(
                    id = "stroke-3a",
                    penType = PenType.HIGHLIGHTER,
                    color = Color.YELLOW,
                    baseWidth = 4.0f
                ).apply {
                    addPoint(StrokePoint(x = 500000L, y = 500000L, pressure = 1.0f))
                    addPoint(StrokePoint(x = 600000L, y = 600000L, pressure = 1.0f))
                }
                val stroke3b = Stroke(
                    id = "stroke-3b",
                    penType = PenType.HIGHLIGHTER,
                    color = Color.YELLOW,
                    baseWidth = 4.0f
                ).apply {
                    addPoint(StrokePoint(x = 700000L, y = 700000L, pressure = 1.0f))
                    addPoint(StrokePoint(x = 800000L, y = 800000L, pressure = 1.0f))
                }
                addElement(DrawingElement(id = "drawing-3").apply {
                    addStroke(stroke3a)
                    addStroke(stroke3b)
                })
            }

            section.addParagraph(para1)
            section.addParagraph(para2)
            section.addParagraph(para3)
            addSection(section)
        }

        // When: Serialize and deserialize (.dnote ZIP 컨테이너 라운드트립)
        val restoredDocument = roundTrip(originalDocument)

        // Then: Verify document structure
        assertEquals("Should have 1 section", 1, restoredDocument.sections.size)
        val section = restoredDocument.sections[0]
        assertEquals("Section should have 3 paragraphs", 3, section.paragraphs.size)

        // Verify Paragraph 1: PEN stroke (black)
        val para1 = section.paragraphs[0]
        assertEquals("Para 1 should have 1 element", 1, para1.elements.size)

        val drawing1 = para1.elements[0] as DrawingElement
        assertEquals("Drawing 1 ID", "drawing-1", drawing1.id)
        assertEquals("Drawing 1 should have 1 stroke", 1, drawing1.strokes.size)

        val stroke1 = drawing1.strokes[0]
        assertEquals("Stroke 1 ID", "stroke-1", stroke1.id)
        assertEquals("Stroke 1 type", PenType.PEN, stroke1.penType)
        assertEquals("Stroke 1 color", Color.BLACK, stroke1.color)
        assertEquals("Stroke 1 width", 2.0f, stroke1.baseWidth, 0.01f)
        assertEquals("Stroke 1 points", 2, stroke1.points.size)

        // Verify Paragraph 2: PRESSURE_PEN stroke (blue)
        val para2 = section.paragraphs[1]
        assertEquals("Para 2 should have 1 element", 1, para2.elements.size)

        val drawing2 = para2.elements[0] as DrawingElement
        assertEquals("Drawing 2 ID", "drawing-2", drawing2.id)
        assertEquals("Drawing 2 should have 1 stroke", 1, drawing2.strokes.size)

        val stroke2 = drawing2.strokes[0]
        assertEquals("Stroke 2 ID", "stroke-2", stroke2.id)
        assertEquals("Stroke 2 type", PenType.PRESSURE_PEN, stroke2.penType)
        assertEquals("Stroke 2 color", Color.BLUE, stroke2.color)
        assertEquals("Stroke 2 width", 3.0f, stroke2.baseWidth, 0.01f)
        assertEquals("Stroke 2 points", 2, stroke2.points.size)

        // Verify point pressure preservation
        assertEquals("Stroke 2 point 1 pressure", 0.5f, stroke2.points[0].pressure, 0.01f)
        assertEquals("Stroke 2 point 2 pressure", 1.0f, stroke2.points[1].pressure, 0.01f)

        // Verify Paragraph 3: HIGHLIGHTER strokes (yellow) - Multiple strokes
        val para3 = section.paragraphs[2]
        assertEquals("Para 3 should have 1 element", 1, para3.elements.size)

        val drawing3 = para3.elements[0] as DrawingElement
        assertEquals("Drawing 3 ID", "drawing-3", drawing3.id)
        assertEquals("Drawing 3 should have 2 strokes", 2, drawing3.strokes.size)

        val stroke3a = drawing3.strokes[0]
        assertEquals("Stroke 3a ID", "stroke-3a", stroke3a.id)
        assertEquals("Stroke 3a type", PenType.HIGHLIGHTER, stroke3a.penType)
        assertEquals("Stroke 3a color", Color.YELLOW, stroke3a.color)

        val stroke3b = drawing3.strokes[1]
        assertEquals("Stroke 3b ID", "stroke-3b", stroke3b.id)
        assertEquals("Stroke 3b type", PenType.HIGHLIGHTER, stroke3b.penType)

        // Verify all IDs are unique
        val allStrokeIds = listOf<String>(stroke1.id, stroke2.id, stroke3a.id, stroke3b.id)
        assertEquals("All stroke IDs should be unique", 4, allStrokeIds.toSet().size)

        val allDrawingIds = listOf<String>(drawing1.id, drawing2.id, drawing3.id)
        assertEquals("All drawing IDs should be unique", 3, allDrawingIds.toSet().size)
    }
}
