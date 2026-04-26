package com.starpiece.docunote.data.serializer.dnote

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DrawingElement
import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeType
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64

/**
 * [DnoteDocumentSerializer] 라운드트립 테스트 (Planning §5.1, R1~R9).
 *
 * `serialize → deserialize` 후 결과 [Document] 가 원본과 동일한 구조와 값을 가지는지,
 * 그리고 양방향 부모 참조가 모두 복원되는지 검증합니다.
 *
 * 검증 패턴:
 * - Document.id, sections.size 일치
 * - 각 Section.id, pageSettings, paragraphs.size 일치
 * - 각 Paragraph.id, format, elements.size 일치
 * - 각 ParagraphElement (Run / DrawingElement / ShapeElement / ImageElement) 의 핵심 필드 일치
 * - 양방향 참조: parentDocument / parentSection / parentParagraph 모두 non-null 이며 정확한 부모를 가리킴
 *
 * 테스트 ID 매핑:
 * - R1: 빈 Document (sections.isEmpty)
 * - R2: 단순 텍스트 (Section 1 / Paragraph 1 / Run 1)
 * - R3: 멀티 Section / Paragraph / Run (3 × 5 × 2)
 * - R4: DrawingElement (손글씨) 포함
 * - R5: ShapeElement 포함
 * - R6: ImageElement 1 개 (PNG)
 * - R7: ImageElement 다수 (3 PNG + 2 JPG)
 * - R8: 모든 요소 혼합 (Run + Drawing + Shape + Image)
 * - R9: 한글/이모지/특수문자 텍스트
 */
class DnoteDocumentSerializerRoundtripTest {

    private val serializer = DnoteDocumentSerializer()

    // ============================================================
    // 헬퍼
    // ============================================================

    private fun roundTrip(document: Document): Document {
        val baos = ByteArrayOutputStream()
        serializer.serialize(document, baos)
        return serializer.deserialize(ByteArrayInputStream(baos.toByteArray()))
    }

    private fun encodeBase64(bytes: ByteArray): String =
        Base64.getEncoder().encodeToString(bytes)

    private fun makeImageElement(
        bytes: ByteArray,
        mimeType: String = "image/png",
        boundsRight: Int = 1_000_000,
        boundsBottom: Int = 1_000_000
    ): ImageElement = ImageElement(
        imageData = encodeBase64(bytes),
        mimeType = mimeType,
        originalWidth = 100,
        originalHeight = 100,
        bounds = RectEMU(0, 0, boundsRight, boundsBottom)
    )

    private fun makeStroke(): Stroke = Stroke(
        _points = mutableListOf(
            StrokePoint(x = 100, y = 100, pressure = 0.5f, timestamp = 1000L),
            StrokePoint(x = 200, y = 150, pressure = 0.7f, timestamp = 1010L),
            StrokePoint(x = 300, y = 200, pressure = 0.6f, timestamp = 1020L)
        ),
        penType = PenType.PEN,
        color = 0xFF0000FF.toInt(),
        baseWidth = 2.0f,
        timestamp = 1000L
    )

    private fun makeDrawingElement(): DrawingElement {
        val drawing = DrawingElement()
        drawing.addStroke(makeStroke())
        return drawing
    }

    private fun makeShapeElement(): ShapeElement {
        val geometry = ShapeGeometry(
            vertices = listOf(
                com.starpiece.docunote.domain.layout.model.PointEMU(0, 0),
                com.starpiece.docunote.domain.layout.model.PointEMU(500_000, 500_000)
            )
        )
        val shape = ShapeElement(
            shapeType = ShapeType.RECTANGLE,
            geometry = geometry
        )
        shape.updateBounds()
        return shape
    }

    /**
     * 모든 양방향 부모 참조가 올바르게 복원되었는지 검증.
     */
    private fun assertParentReferences(document: Document) {
        document.sections.forEach { section ->
            assertThat(section.parentDocument).isSameInstanceAs(document)
            section.paragraphs.forEach { paragraph ->
                assertThat(paragraph.parentSection).isSameInstanceAs(section)
                paragraph.elements.forEach { element ->
                    when (element) {
                        is Run -> assertThat(element.parentParagraph).isSameInstanceAs(paragraph)
                        is ShapeElement -> assertThat(element.parentParagraph).isSameInstanceAs(paragraph)
                        is ImageElement -> assertThat(element.parentParagraph).isSameInstanceAs(paragraph)
                        is DrawingElement -> { /* 양방향 참조 미사용 */ }
                    }
                }
            }
        }
    }

    // ============================================================
    // R1: 빈 Document
    // ============================================================

    @Test
    fun `R1 - 빈 Document 라운드트립`() {
        // Given
        val original = Document()

        // When
        val restored = roundTrip(original)

        // Then
        assertThat(restored.id).isEqualTo(original.id)
        assertThat(restored.sections).isEmpty()
    }

    // ============================================================
    // R2: 단순 텍스트
    // ============================================================

    @Test
    fun `R2 - 단순 텍스트 (Section 1 Paragraph 1 Run 1) 라운드트립`() {
        // Given
        val document = Document()
        val section = Section()
        val paragraph = Paragraph()
        val run = Run(
            text = "Hello, .dnote!",
            format = TextFormat(
                fontFamily = FontFamily.SERIF,
                fontSize = 24,
                bold = true,
                italic = false,
                color = 0xFF112233.toInt()
            )
        )
        paragraph.addElement(run)
        section.addParagraph(paragraph)
        document.addSection(section)

        // When
        val restored = roundTrip(document)

        // Then
        assertThat(restored.id).isEqualTo(document.id)
        assertThat(restored.sections).hasSize(1)
        val restoredSection = restored.sections[0]
        assertThat(restoredSection.id).isEqualTo(section.id)
        assertThat(restoredSection.paragraphs).hasSize(1)
        val restoredParagraph = restoredSection.paragraphs[0]
        assertThat(restoredParagraph.id).isEqualTo(paragraph.id)
        assertThat(restoredParagraph.elements).hasSize(1)
        val restoredRun = restoredParagraph.elements[0] as Run
        assertThat(restoredRun.id).isEqualTo(run.id)
        assertThat(restoredRun.text).isEqualTo(run.text)
        assertThat(restoredRun.format).isEqualTo(run.format)

        assertParentReferences(restored)
    }

    // ============================================================
    // R3: 멀티 Section / Paragraph / Run
    // ============================================================

    @Test
    fun `R3 - 다중 Section 다중 Paragraph 다중 Run 라운드트립 (3 by 5 by 2)`() {
        // Given
        val document = Document()
        repeat(3) { sectionIdx ->
            val section = Section(pageSettings = PageSettings())
            repeat(5) { paragraphIdx ->
                val paragraph = Paragraph(
                    format = ParagraphFormat(
                        alignment = TextAlignment.entries[paragraphIdx % TextAlignment.entries.size]
                    )
                )
                repeat(2) { runIdx ->
                    paragraph.addElement(
                        Run(
                            text = "S${sectionIdx}P${paragraphIdx}R${runIdx}",
                            format = TextFormat(bold = (runIdx == 0))
                        )
                    )
                }
                section.addParagraph(paragraph)
            }
            document.addSection(section)
        }

        // When
        val restored = roundTrip(document)

        // Then
        assertThat(restored.sections).hasSize(3)
        restored.sections.forEachIndexed { sIdx, section ->
            assertThat(section.paragraphs).hasSize(5)
            section.paragraphs.forEachIndexed { pIdx, paragraph ->
                assertThat(paragraph.elements).hasSize(2)
                paragraph.elements.forEachIndexed { rIdx, element ->
                    val run = element as Run
                    assertThat(run.text).isEqualTo("S${sIdx}P${pIdx}R${rIdx}")
                }
            }
        }
        assertParentReferences(restored)
    }

    // ============================================================
    // R4: DrawingElement (손글씨)
    // ============================================================

    @Test
    fun `R4 - DrawingElement 포함 라운드트립 (strokes 보존)`() {
        // Given
        val document = Document()
        val section = Section()
        val paragraph = Paragraph()
        val drawing = makeDrawingElement()
        paragraph.addElement(Run(text = "Before"))
        paragraph.addElement(drawing)
        paragraph.addElement(Run(text = "After"))
        section.addParagraph(paragraph)
        document.addSection(section)

        // When
        val restored = roundTrip(document)

        // Then
        val restoredParagraph = restored.sections[0].paragraphs[0]
        assertThat(restoredParagraph.elements).hasSize(3)

        val restoredDrawing = restoredParagraph.elements[1] as DrawingElement
        assertThat(restoredDrawing.id).isEqualTo(drawing.id)
        assertThat(restoredDrawing.strokes).hasSize(1)

        val restoredStroke = restoredDrawing.strokes[0]
        val originalStroke = drawing.strokes[0]
        assertThat(restoredStroke.id).isEqualTo(originalStroke.id)
        assertThat(restoredStroke.penType).isEqualTo(originalStroke.penType)
        assertThat(restoredStroke.color).isEqualTo(originalStroke.color)
        assertThat(restoredStroke.baseWidth).isEqualTo(originalStroke.baseWidth)
        assertThat(restoredStroke.points).hasSize(originalStroke.points.size)
        restoredStroke.points.zip(originalStroke.points).forEach { (a, b) ->
            assertThat(a.x).isEqualTo(b.x)
            assertThat(a.y).isEqualTo(b.y)
            assertThat(a.pressure).isEqualTo(b.pressure)
        }

        assertParentReferences(restored)
    }

    // ============================================================
    // R5: ShapeElement
    // ============================================================

    @Test
    fun `R5 - ShapeElement 포함 라운드트립 (geometry style 보존)`() {
        // Given
        val document = Document()
        val section = Section()
        val paragraph = Paragraph()
        val shape = makeShapeElement()
        paragraph.addElement(shape)
        section.addParagraph(paragraph)
        document.addSection(section)

        // When
        val restored = roundTrip(document)

        // Then
        val restoredShape = restored.sections[0].paragraphs[0].elements[0] as ShapeElement
        assertThat(restoredShape.id).isEqualTo(shape.id)
        assertThat(restoredShape.shapeType).isEqualTo(shape.shapeType)
        assertThat(restoredShape.geometry).isEqualTo(shape.geometry)
        assertThat(restoredShape.style).isEqualTo(shape.style)
        assertThat(restoredShape.bounds).isEqualTo(shape.bounds)

        assertParentReferences(restored)
    }

    // ============================================================
    // R6: ImageElement 1 개 (PNG)
    // ============================================================

    @Test
    fun `R6 - ImageElement PNG 1개 라운드트립 (Base64 정확 복원)`() {
        // Given
        val originalBytes = "fake-png-binary-content".toByteArray(Charsets.UTF_8)
        val originalBase64 = encodeBase64(originalBytes)

        val document = Document()
        val section = Section()
        val paragraph = Paragraph()
        paragraph.addElement(makeImageElement(originalBytes, mimeType = "image/png"))
        section.addParagraph(paragraph)
        document.addSection(section)

        // When
        val restored = roundTrip(document)

        // Then
        val restoredImage = restored.sections[0].paragraphs[0].elements[0] as ImageElement
        assertThat(restoredImage.imageData).isEqualTo(originalBase64)
        assertThat(restoredImage.mimeType).isEqualTo("image/png")
        assertThat(restoredImage.parentParagraph).isNotNull()

        assertParentReferences(restored)
    }

    // ============================================================
    // R7: ImageElement 다수 (3 PNG + 2 JPG)
    // ============================================================

    @Test
    fun `R7 - ImageElement 다수 라운드트립 (3 PNG + 2 JPG)`() {
        // Given
        val pngList = (1..3).map { "png-content-$it".toByteArray(Charsets.UTF_8) }
        val jpgList = (1..2).map { "jpg-content-$it".toByteArray(Charsets.UTF_8) }

        val document = Document()
        val section = Section()
        val paragraph = Paragraph()
        pngList.forEach { paragraph.addElement(makeImageElement(it, "image/png")) }
        jpgList.forEach { paragraph.addElement(makeImageElement(it, "image/jpeg")) }
        section.addParagraph(paragraph)
        document.addSection(section)

        val originalElements = paragraph.elements.map { it as ImageElement }
            .associate { it.id to it.imageData }

        // When
        val restored = roundTrip(document)

        // Then
        val restoredImages = restored.sections[0].paragraphs[0].elements
            .map { it as ImageElement }
        assertThat(restoredImages).hasSize(5)
        restoredImages.forEach { restoredImg ->
            val originalBase64 = originalElements[restoredImg.id]
            assertThat(restoredImg.imageData).isEqualTo(originalBase64)
        }
        // mimeType 별 개수 검증
        assertThat(restoredImages.count { it.mimeType == "image/png" }).isEqualTo(3)
        assertThat(restoredImages.count { it.mimeType == "image/jpeg" }).isEqualTo(2)

        assertParentReferences(restored)
    }

    // ============================================================
    // R8: 모든 요소 혼합 (Run + Drawing + Shape + Image)
    // ============================================================

    @Test
    fun `R8 - 모든 요소 혼합 라운드트립 (Run Drawing Shape Image 순서 보존)`() {
        // Given
        val imgBytes = "mixed-image".toByteArray(Charsets.UTF_8)
        val document = Document()
        val section = Section()
        val paragraph = Paragraph()
        val run1 = Run(text = "First")
        val drawing = makeDrawingElement()
        val shape = makeShapeElement()
        val image = makeImageElement(imgBytes)
        val run2 = Run(text = "Last")
        paragraph.addElement(run1)
        paragraph.addElement(drawing)
        paragraph.addElement(shape)
        paragraph.addElement(image)
        paragraph.addElement(run2)
        section.addParagraph(paragraph)
        document.addSection(section)

        // When
        val restored = roundTrip(document)

        // Then: 순서 보존
        val elements = restored.sections[0].paragraphs[0].elements
        assertThat(elements).hasSize(5)
        assertThat(elements[0]).isInstanceOf(Run::class.java)
        assertThat((elements[0] as Run).text).isEqualTo("First")
        assertThat(elements[1]).isInstanceOf(DrawingElement::class.java)
        assertThat(elements[2]).isInstanceOf(ShapeElement::class.java)
        assertThat(elements[3]).isInstanceOf(ImageElement::class.java)
        assertThat((elements[3] as ImageElement).imageData).isEqualTo(encodeBase64(imgBytes))
        assertThat(elements[4]).isInstanceOf(Run::class.java)
        assertThat((elements[4] as Run).text).isEqualTo("Last")

        assertParentReferences(restored)
    }

    // ============================================================
    // R9: 한글/이모지/특수문자
    // ============================================================

    @Test
    fun `R9 - UTF-8 한글 이모지 특수문자 텍스트 라운드트립`() {
        // Given
        val tricky = "안녕하세요 😀 — \"quoted\" \\ \n tab\t end"
        val document = Document()
        val section = Section()
        val paragraph = Paragraph()
        paragraph.addElement(Run(text = tricky))
        section.addParagraph(paragraph)
        document.addSection(section)

        // When
        val restored = roundTrip(document)

        // Then
        val restoredText = (restored.sections[0].paragraphs[0].elements[0] as Run).text
        assertThat(restoredText).isEqualTo(tricky)

        assertParentReferences(restored)
    }
}
