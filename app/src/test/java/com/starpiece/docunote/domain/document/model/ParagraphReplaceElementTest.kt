package com.starpiece.docunote.domain.document.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import org.junit.Test

/**
 * [Paragraph.replaceElement] 단위 테스트.
 *
 * 검증 항목:
 * - 정상 교체: 인덱스 위치의 요소가 새 요소로 교체됨
 * - 양방향 참조 갱신: 새 요소의 parentParagraph = paragraph
 * - 이전 요소 참조 해제: oldElement.parentParagraph = null
 * - 인덱스 범위 밖 → IllegalArgumentException (require 위반)
 * - 빈 Paragraph 에 대한 호출 → IllegalArgumentException
 * - ShapeElement, ImageElement 등 다양한 ParagraphElement 타입 지원
 */
class ParagraphReplaceElementTest {

    @Test
    fun `replaceElement - Run을 새 Run으로 교체`() {
        // Given
        val paragraph = Paragraph()
        val oldRun = Run(text = "Old")
        val newRun = Run(text = "New")
        paragraph.addElement(oldRun)

        // When
        paragraph.replaceElement(0, newRun)

        // Then
        assertThat(paragraph.elements).hasSize(1)
        assertThat(paragraph.getElementAt(0)).isSameInstanceAs(newRun)
        assertThat(paragraph.getText()).isEqualTo("New")
    }

    @Test
    fun `replaceElement - 새 요소의 parentParagraph가 설정됨`() {
        // Given
        val paragraph = Paragraph()
        val oldRun = Run(text = "Old")
        val newRun = Run(text = "New")
        paragraph.addElement(oldRun)

        // When
        paragraph.replaceElement(0, newRun)

        // Then
        assertThat(newRun.parentParagraph).isSameInstanceAs(paragraph)
    }

    @Test
    fun `replaceElement - 기존 요소의 parentParagraph가 해제됨`() {
        // Given
        val paragraph = Paragraph()
        val oldRun = Run(text = "Old")
        val newRun = Run(text = "New")
        paragraph.addElement(oldRun)

        // 사전 조건
        assertThat(oldRun.parentParagraph).isSameInstanceAs(paragraph)

        // When
        paragraph.replaceElement(0, newRun)

        // Then
        assertThat(oldRun.parentParagraph).isNull()
    }

    @Test
    fun `replaceElement - 중간 인덱스 교체 시 다른 요소 영향 없음`() {
        // Given
        val paragraph = Paragraph()
        val run1 = Run(text = "First")
        val run2 = Run(text = "Middle")
        val run3 = Run(text = "Last")
        val newRun = Run(text = "Replaced")

        paragraph.addElement(run1)
        paragraph.addElement(run2)
        paragraph.addElement(run3)

        // When
        paragraph.replaceElement(1, newRun)

        // Then
        assertThat(paragraph.elements).hasSize(3)
        assertThat(paragraph.getElementAt(0)).isSameInstanceAs(run1)
        assertThat(paragraph.getElementAt(1)).isSameInstanceAs(newRun)
        assertThat(paragraph.getElementAt(2)).isSameInstanceAs(run3)

        // 다른 요소의 parent 참조는 유지됨
        assertThat(run1.parentParagraph).isSameInstanceAs(paragraph)
        assertThat(run3.parentParagraph).isSameInstanceAs(paragraph)
    }

    @Test
    fun `replaceElement - ImageElement 교체 (직렬화 후 imageData 복원 시나리오)`() {
        // Given: 직렬화 단계에서 referenceKey 로 치환된 ImageElement
        val paragraph = Paragraph()
        val placeholder = ImageElement(
            imageData = "media/image-uuid.png",  // referenceKey
            mimeType = "image/png",
            originalWidth = 100,
            originalHeight = 100,
            bounds = RectEMU(0, 0, 100, 100)
        )
        paragraph.addElement(placeholder)

        // 역직렬화 단계에서 실제 Base64 데이터로 복원된 ImageElement
        val restored = placeholder.copy(imageData = "iVBORw0KGgoAAAANSUhEUgAA...")

        // When
        paragraph.replaceElement(0, restored)

        // Then
        assertThat(paragraph.getElementAt(0)).isSameInstanceAs(restored)
        assertThat((paragraph.getElementAt(0) as ImageElement).imageData)
            .isEqualTo("iVBORw0KGgoAAAANSUhEUgAA...")
        assertThat(restored.parentParagraph).isSameInstanceAs(paragraph)
        assertThat(placeholder.parentParagraph).isNull()
    }

    @Test
    fun `replaceElement - ShapeElement 교체 시 양방향 참조 정상 갱신`() {
        // Given
        val paragraph = Paragraph()
        val oldShape = ShapeElement(
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(listOf(PointEMU(0, 0), PointEMU(100, 100))),
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform.IDENTITY,
            bounds = RectEMU(0, 0, 100, 100)
        )
        val newShape = ShapeElement(
            shapeType = ShapeType.ELLIPSE,
            geometry = ShapeGeometry(listOf(PointEMU(0, 0), PointEMU(200, 200))),
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform.IDENTITY,
            bounds = RectEMU(0, 0, 200, 200)
        )

        paragraph.addElement(oldShape)

        // When
        paragraph.replaceElement(0, newShape)

        // Then
        assertThat(paragraph.getElementAt(0)).isSameInstanceAs(newShape)
        assertThat(newShape.parentParagraph).isSameInstanceAs(paragraph)
        assertThat(oldShape.parentParagraph).isNull()
    }

    @Test
    fun `replaceElement - 다른 타입으로 교체 가능 (Run을 ImageElement로)`() {
        // Given
        val paragraph = Paragraph()
        val oldRun = Run(text = "text")
        val newImage = ImageElement(
            imageData = "data",
            mimeType = "image/png",
            originalWidth = 10,
            originalHeight = 10,
            bounds = RectEMU(0, 0, 10, 10)
        )
        paragraph.addElement(oldRun)

        // When
        paragraph.replaceElement(0, newImage)

        // Then
        assertThat(paragraph.getElementAt(0)).isSameInstanceAs(newImage)
        assertThat(newImage.parentParagraph).isSameInstanceAs(paragraph)
        assertThat(oldRun.parentParagraph).isNull()
    }

    @Test(expected = IllegalArgumentException::class)
    fun `replaceElement - 음수 인덱스는 IllegalArgumentException`() {
        // Given
        val paragraph = Paragraph()
        paragraph.addElement(Run(text = "First"))

        // When: 음수 인덱스
        paragraph.replaceElement(-1, Run(text = "New"))

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `replaceElement - 범위 초과 인덱스는 IllegalArgumentException`() {
        // Given
        val paragraph = Paragraph()
        paragraph.addElement(Run(text = "First"))

        // When: size 와 같은 인덱스 (마지막+1)
        paragraph.replaceElement(1, Run(text = "New"))

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `replaceElement - 빈 Paragraph 호출 시 IllegalArgumentException`() {
        // Given
        val paragraph = Paragraph()

        // When: 빈 paragraph 에서 0 인덱스 호출
        paragraph.replaceElement(0, Run(text = "New"))

        // Then: IllegalArgumentException 발생
    }
}
