package com.starpiece.docunote.data.serializer.dnote.internal

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import org.junit.Test
import java.lang.reflect.Field

/**
 * [ParentReferenceRestorer] 단위 테스트.
 *
 * 검증 항목:
 * - 빈 Document: 예외 없이 통과
 * - 단순 Document: Section / Paragraph / Run 부모 참조 복원
 * - 깊은 Document: 다중 Section, 다중 Paragraph, 모든 ParagraphElement 타입 복원
 * - ShapeElement / ImageElement 부모 참조 복원
 * - 호출 멱등성: 두 번 호출해도 동일 결과
 *
 * 테스트 전략:
 * - 직렬화 환경을 흉내내기 위해 Reflection 으로 부모 참조를 강제로 null 로 설정
 * - 그 후 [ParentReferenceRestorer.restore] 호출
 * - 모든 부모 참조가 올바르게 복원되었는지 검증
 */
class ParentReferenceRestorerTest {

    private val restorer = ParentReferenceRestorer()

    /**
     * 역직렬화 직후 상태(@Transient parent 필드 = null)를 시뮬레이션합니다.
     *
     * 도메인 모델은 [Paragraph.addElement] / [Section.addParagraph] 등을 통해
     * 부모 참조를 자동 설정하기 때문에, 테스트에서는 일부러 null 로 되돌립니다.
     */
    private fun clearAllParents(document: Document) {
        document.sections.forEach { section ->
            setField(Section::class.java, section, "parentDocument", null)

            section.paragraphs.forEach { paragraph ->
                setField(Paragraph::class.java, paragraph, "parentSection", null)

                paragraph.elements.forEach { element ->
                    when (element) {
                        is Run -> element.parentParagraph = null
                        is ShapeElement -> element.parentParagraph = null
                        is ImageElement -> element.parentParagraph = null
                        else -> { /* skip */ }
                    }
                }
            }
        }
    }

    /**
     * Reflection 으로 private 필드에 값을 강제 설정합니다 (테스트 전용 helper).
     */
    private fun setField(clazz: Class<*>, target: Any, fieldName: String, value: Any?) {
        val field: Field = clazz.getDeclaredField(fieldName).apply { isAccessible = true }
        field.set(target, value)
    }

    @Test
    fun `restore - 빈 Document 는 예외 없이 통과`() {
        // Given
        val document = Document()

        // When / Then: 예외 발생하지 않아야 함
        restorer.restore(document)

        // 추가 검증: section 이 없으므로 별다른 상태 변경 없음
        assertThat(document.sections).isEmpty()
    }

    @Test
    fun `restore - Section 만 있는 Document 의 parentDocument 복원`() {
        // Given
        val document = Document()
        val section = Section()
        document.addSection(section)
        clearAllParents(document)

        // 사전 조건: parentDocument 가 null
        assertThat(section.parentDocument).isNull()

        // When
        restorer.restore(document)

        // Then
        assertThat(section.parentDocument).isSameInstanceAs(document)
    }

    @Test
    fun `restore - 단순 Document Section Paragraph Run 부모 참조 복원`() {
        // Given
        val document = Document()
        val section = Section()
        val paragraph = Paragraph()
        val run = Run(text = "Hello")

        paragraph.addElement(run)
        section.addParagraph(paragraph)
        document.addSection(section)

        clearAllParents(document)

        // 사전 조건: 모두 null
        assertThat(section.parentDocument).isNull()
        assertThat(paragraph.parentSection).isNull()
        assertThat(run.parentParagraph).isNull()

        // When
        restorer.restore(document)

        // Then
        assertThat(section.parentDocument).isSameInstanceAs(document)
        assertThat(paragraph.parentSection).isSameInstanceAs(section)
        assertThat(run.parentParagraph).isSameInstanceAs(paragraph)
    }

    @Test
    fun `restore - ShapeElement parentParagraph 복원`() {
        // Given
        val document = Document()
        val section = Section()
        val paragraph = Paragraph()
        val shape = ShapeElement(
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(listOf(PointEMU(0, 0), PointEMU(100, 100))),
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform.IDENTITY,
            bounds = RectEMU(0, 0, 100, 100)
        )

        paragraph.addElement(shape)
        section.addParagraph(paragraph)
        document.addSection(section)

        clearAllParents(document)
        assertThat(shape.parentParagraph).isNull()

        // When
        restorer.restore(document)

        // Then
        assertThat(shape.parentParagraph).isSameInstanceAs(paragraph)
    }

    @Test
    fun `restore - ImageElement parentParagraph 복원`() {
        // Given
        val document = Document()
        val section = Section()
        val paragraph = Paragraph()
        val image = ImageElement(
            imageData = "base64data",
            mimeType = "image/png",
            originalWidth = 100,
            originalHeight = 100,
            bounds = RectEMU(0, 0, 100, 100)
        )

        paragraph.addElement(image)
        section.addParagraph(paragraph)
        document.addSection(section)

        clearAllParents(document)
        assertThat(image.parentParagraph).isNull()

        // When
        restorer.restore(document)

        // Then
        assertThat(image.parentParagraph).isSameInstanceAs(paragraph)
    }

    @Test
    fun `restore - 깊은 Document 모든 계층 부모 참조 복원`() {
        // Given: 2 Sections × 3 Paragraphs × 다양한 Element
        val document = Document()
        val sections = List(2) { Section() }
        val createdParagraphs = mutableListOf<Paragraph>()
        val createdRuns = mutableListOf<Run>()
        val createdShapes = mutableListOf<ShapeElement>()
        val createdImages = mutableListOf<ImageElement>()

        sections.forEach { section ->
            repeat(3) { pIdx ->
                val paragraph = Paragraph()
                createdParagraphs.add(paragraph)

                // Run 2개
                repeat(2) { rIdx ->
                    val run = Run(text = "p$pIdx-r$rIdx")
                    createdRuns.add(run)
                    paragraph.addElement(run)
                }

                // ShapeElement 1개
                val shape = ShapeElement(
                    shapeType = ShapeType.RECTANGLE,
                    geometry = ShapeGeometry(listOf(PointEMU(0, 0), PointEMU(100, 100))),
                    style = ShapeStyle.DEFAULT,
                    transform = ElementTransform.IDENTITY,
                    bounds = RectEMU(0, 0, 100, 100)
                )
                createdShapes.add(shape)
                paragraph.addElement(shape)

                // ImageElement 1개
                val image = ImageElement(
                    imageData = "base64-$pIdx",
                    mimeType = "image/png",
                    originalWidth = 100,
                    originalHeight = 100,
                    bounds = RectEMU(0, 0, 100, 100)
                )
                createdImages.add(image)
                paragraph.addElement(image)

                section.addParagraph(paragraph)
            }
            document.addSection(section)
        }

        clearAllParents(document)

        // When
        restorer.restore(document)

        // Then: 모든 계층 검증
        document.sections.forEachIndexed { sIdx, s ->
            assertThat(s.parentDocument).isSameInstanceAs(document)

            s.paragraphs.forEach { p ->
                assertThat(p.parentSection).isSameInstanceAs(s)

                p.elements.forEach { element ->
                    when (element) {
                        is Run -> assertThat(element.parentParagraph).isSameInstanceAs(p)
                        is ShapeElement -> assertThat(element.parentParagraph).isSameInstanceAs(p)
                        is ImageElement -> assertThat(element.parentParagraph).isSameInstanceAs(p)
                        else -> { /* skip */ }
                    }
                }
            }
            // 컴파일러 unused 경고 회피
            assertThat(sIdx).isAtLeast(0)
        }

        // 추가 검증: 모든 child 가 null 이 아님
        createdRuns.forEach { assertThat(it.parentParagraph).isNotNull() }
        createdShapes.forEach { assertThat(it.parentParagraph).isNotNull() }
        createdImages.forEach { assertThat(it.parentParagraph).isNotNull() }
        createdParagraphs.forEach { assertThat(it.parentSection).isNotNull() }
    }

    @Test
    fun `restore - 멱등성 두 번 호출해도 동일 결과`() {
        // Given
        val document = Document()
        val section = Section()
        val paragraph = Paragraph()
        val run = Run(text = "Idempotent")

        paragraph.addElement(run)
        section.addParagraph(paragraph)
        document.addSection(section)
        clearAllParents(document)

        // When: 두 번 호출
        restorer.restore(document)
        restorer.restore(document)

        // Then: 두 번째 호출 후에도 동일한 부모 참조 유지
        assertThat(section.parentDocument).isSameInstanceAs(document)
        assertThat(paragraph.parentSection).isSameInstanceAs(section)
        assertThat(run.parentParagraph).isSameInstanceAs(paragraph)
    }
}
