package com.starpiece.docunote.domain.image

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Before
import org.junit.Test

/**
 * ImageEngineImpl 단위 테스트 (DOCUNOTE-22)
 *
 * 테스트 범위:
 * - insertImage(): ImageElement 생성 + Document 추가 + EMU 변환
 * - getImage(): ID로 조회
 * - getImagesInParagraph(): Paragraph 내 이미지 목록
 * - applyTransform(): transform 변경
 * - deleteImage(): 삭제 후 조회 불가
 * - findImageAt(): 히트 테스트 (Z-order 역순)
 *
 * 테스트 전략:
 * - Real Document/Section/Paragraph 객체 사용 (ShapeEngineImplTest 패턴)
 * - ImageEngineImpl의 모든 public 메서드를 직접 테스트
 */
class ImageEngineImplTest : BaseTest() {

    private lateinit var document: Document
    private lateinit var section: Section
    private lateinit var paragraph: Paragraph
    private lateinit var engine: ImageEngineImpl

    companion object {
        private const val TEST_IMAGE_DATA = "iVBORw0KGgoAAAANSUhEUg=="
        private const val TEST_MIME_TYPE = "image/png"
        private const val TEST_DPI = 160f
    }

    @Before
    fun setUp() {
        document = Document()
        section = Section()
        paragraph = Paragraph()
        section.addParagraph(paragraph)
        document.addSection(section)
        engine = ImageEngineImpl(document)
    }

    // ========================================================================
    // insertImage() 테스트
    // ========================================================================

    @Test
    fun `insertImage creates element with correct properties`() {
        val image = engine.insertImage(
            imageData = TEST_IMAGE_DATA,
            mimeType = TEST_MIME_TYPE,
            originalWidth = 800,
            originalHeight = 600,
            targetParagraph = paragraph,
            dpi = TEST_DPI
        )

        assertThat(image.imageData).isEqualTo(TEST_IMAGE_DATA)
        assertThat(image.mimeType).isEqualTo(TEST_MIME_TYPE)
        assertThat(image.originalWidth).isEqualTo(800)
        assertThat(image.originalHeight).isEqualTo(600)
        assertThat(image.id).isNotEmpty()
    }

    @Test
    fun `insertImage calculates EMU bounds correctly`() {
        // EMU = pixel / dpi * 914400
        // width: 800 / 160 * 914400 = 4572000
        // height: 600 / 160 * 914400 = 3429000
        val image = engine.insertImage(
            imageData = TEST_IMAGE_DATA,
            mimeType = TEST_MIME_TYPE,
            originalWidth = 800,
            originalHeight = 600,
            targetParagraph = paragraph,
            dpi = TEST_DPI
        )

        assertThat(image.bounds.left).isEqualTo(0)
        assertThat(image.bounds.top).isEqualTo(0)
        assertThat(image.bounds.right).isEqualTo(4572000)
        assertThat(image.bounds.bottom).isEqualTo(3429000)
    }

    @Test
    fun `insertImage adds element to paragraph`() {
        assertThat(paragraph.elements).isEmpty()

        engine.insertImage(
            imageData = TEST_IMAGE_DATA,
            mimeType = TEST_MIME_TYPE,
            originalWidth = 100,
            originalHeight = 100,
            targetParagraph = paragraph,
            dpi = TEST_DPI
        )

        assertThat(paragraph.elements).hasSize(1)
        assertThat(paragraph.elements[0]).isInstanceOf(ImageElement::class.java)
    }

    @Test
    fun `insertImage sets parentParagraph reference`() {
        val image = engine.insertImage(
            imageData = TEST_IMAGE_DATA,
            mimeType = TEST_MIME_TYPE,
            originalWidth = 100,
            originalHeight = 100,
            targetParagraph = paragraph,
            dpi = TEST_DPI
        )

        assertThat(image.parentParagraph).isEqualTo(paragraph)
    }

    @Test
    fun `insertImage with different DPI produces different EMU sizes`() {
        // DPI 96: 100 / 96 * 914400 = 952500
        val image96 = engine.insertImage(
            imageData = TEST_IMAGE_DATA,
            mimeType = TEST_MIME_TYPE,
            originalWidth = 100,
            originalHeight = 100,
            targetParagraph = paragraph,
            dpi = 96f
        )

        val paragraph2 = Paragraph()
        section.addParagraph(paragraph2)

        // DPI 320: 100 / 320 * 914400 = 285750
        val image320 = engine.insertImage(
            imageData = TEST_IMAGE_DATA,
            mimeType = TEST_MIME_TYPE,
            originalWidth = 100,
            originalHeight = 100,
            targetParagraph = paragraph2,
            dpi = 320f
        )

        assertThat(image96.bounds.width).isGreaterThan(image320.bounds.width)
    }

    @Test
    fun `insertImage to multiple paragraphs works correctly`() {
        val paragraph2 = Paragraph()
        section.addParagraph(paragraph2)

        engine.insertImage(TEST_IMAGE_DATA, TEST_MIME_TYPE, 100, 100, paragraph, TEST_DPI)
        engine.insertImage(TEST_IMAGE_DATA, TEST_MIME_TYPE, 200, 200, paragraph2, TEST_DPI)

        assertThat(paragraph.elements).hasSize(1)
        assertThat(paragraph2.elements).hasSize(1)
    }

    @Test
    fun `insertImage bounds are non-empty`() {
        val image = engine.insertImage(
            imageData = TEST_IMAGE_DATA,
            mimeType = TEST_MIME_TYPE,
            originalWidth = 500,
            originalHeight = 300,
            targetParagraph = paragraph,
            dpi = TEST_DPI
        )

        assertThat(image.bounds.isEmpty()).isFalse()
        assertThat(image.bounds.width).isGreaterThan(0)
        assertThat(image.bounds.height).isGreaterThan(0)
    }

    // ========================================================================
    // getImage() 테스트
    // ========================================================================

    @Test
    fun `getImage returns image by id`() {
        val image = engine.insertImage(
            imageData = TEST_IMAGE_DATA,
            mimeType = TEST_MIME_TYPE,
            originalWidth = 100,
            originalHeight = 100,
            targetParagraph = paragraph,
            dpi = TEST_DPI
        )

        val found = engine.getImage(image.id)

        assertThat(found).isNotNull()
        assertThat(found!!.id).isEqualTo(image.id)
    }

    @Test
    fun `getImage returns null for non-existent id`() {
        val found = engine.getImage("non-existent-id")

        assertThat(found).isNull()
    }

    @Test
    fun `getImage finds image across multiple paragraphs`() {
        val paragraph2 = Paragraph()
        section.addParagraph(paragraph2)

        val image1 = engine.insertImage(
            TEST_IMAGE_DATA, TEST_MIME_TYPE, 100, 100, paragraph, TEST_DPI
        )
        val image2 = engine.insertImage(
            TEST_IMAGE_DATA, TEST_MIME_TYPE, 200, 200, paragraph2, TEST_DPI
        )

        assertThat(engine.getImage(image1.id)).isNotNull()
        assertThat(engine.getImage(image2.id)).isNotNull()
    }

    @Test
    fun `getImage finds image across multiple sections`() {
        val section2 = Section()
        val paragraph2 = Paragraph()
        section2.addParagraph(paragraph2)
        document.addSection(section2)

        val image1 = engine.insertImage(
            TEST_IMAGE_DATA, TEST_MIME_TYPE, 100, 100, paragraph, TEST_DPI
        )
        val image2 = engine.insertImage(
            TEST_IMAGE_DATA, TEST_MIME_TYPE, 200, 200, paragraph2, TEST_DPI
        )

        assertThat(engine.getImage(image1.id)).isNotNull()
        assertThat(engine.getImage(image2.id)).isNotNull()
    }

    // ========================================================================
    // getImagesInParagraph() 테스트
    // ========================================================================

    @Test
    fun `getImagesInParagraph returns empty for paragraph without images`() {
        val result = engine.getImagesInParagraph(paragraph)

        assertThat(result).isEmpty()
    }

    @Test
    fun `getImagesInParagraph returns all images in paragraph`() {
        engine.insertImage(TEST_IMAGE_DATA, TEST_MIME_TYPE, 100, 100, paragraph, TEST_DPI)
        engine.insertImage(TEST_IMAGE_DATA, "image/jpeg", 200, 200, paragraph, TEST_DPI)

        val result = engine.getImagesInParagraph(paragraph)

        assertThat(result).hasSize(2)
    }

    @Test
    fun `getImagesInParagraph does not return images from other paragraphs`() {
        val paragraph2 = Paragraph()
        section.addParagraph(paragraph2)

        engine.insertImage(TEST_IMAGE_DATA, TEST_MIME_TYPE, 100, 100, paragraph, TEST_DPI)
        engine.insertImage(TEST_IMAGE_DATA, TEST_MIME_TYPE, 200, 200, paragraph2, TEST_DPI)

        val result = engine.getImagesInParagraph(paragraph)

        assertThat(result).hasSize(1)
    }

    // ========================================================================
    // applyTransform() 테스트
    // ========================================================================

    @Test
    fun `applyTransform combines with existing transform`() {
        val image = engine.insertImage(
            TEST_IMAGE_DATA, TEST_MIME_TYPE, 100, 100, paragraph, TEST_DPI
        )

        // 첫 번째 이동
        val move1 = ElementTransform(offsetX = 50000, offsetY = 30000)
        engine.applyTransform(image.id, move1)

        // 두 번째 이동
        val move2 = ElementTransform(offsetX = 20000, offsetY = 10000)
        engine.applyTransform(image.id, move2)

        val updated = engine.getImage(image.id)
        assertThat(updated!!.transform.offsetX).isEqualTo(70000)
        assertThat(updated.transform.offsetY).isEqualTo(40000)
    }

    @Test
    fun `applyTransform with rotation`() {
        val image = engine.insertImage(
            TEST_IMAGE_DATA, TEST_MIME_TYPE, 100, 100, paragraph, TEST_DPI
        )

        val rotateTransform = ElementTransform(rotation = 45f)
        engine.applyTransform(image.id, rotateTransform)

        val updated = engine.getImage(image.id)
        assertThat(updated!!.transform.rotation).isEqualTo(45f)
    }

    @Test
    fun `applyTransform with scale`() {
        val image = engine.insertImage(
            TEST_IMAGE_DATA, TEST_MIME_TYPE, 100, 100, paragraph, TEST_DPI
        )

        val scaleTransform = ElementTransform(scaleX = 2f, scaleY = 1.5f)
        engine.applyTransform(image.id, scaleTransform)

        val updated = engine.getImage(image.id)
        assertThat(updated!!.transform.scaleX).isEqualTo(2f)
        assertThat(updated.transform.scaleY).isEqualTo(1.5f)
    }

    @Test
    fun `applyTransform returns false for non-existent image`() {
        val result = engine.applyTransform("non-existent-id", ElementTransform(offsetX = 100))

        assertThat(result).isFalse()
    }

    @Test
    fun `applyTransform preserves element position in paragraph`() {
        val image1 = engine.insertImage(
            TEST_IMAGE_DATA, TEST_MIME_TYPE, 100, 100, paragraph, TEST_DPI
        )
        val image2 = engine.insertImage(
            TEST_IMAGE_DATA, TEST_MIME_TYPE, 200, 200, paragraph, TEST_DPI
        )
        val image3 = engine.insertImage(
            TEST_IMAGE_DATA, TEST_MIME_TYPE, 300, 300, paragraph, TEST_DPI
        )

        // image2에 transform 적용
        engine.applyTransform(image2.id, ElementTransform(offsetX = 50000))

        // 순서 유지 확인
        val elements = paragraph.elements
        assertThat(elements).hasSize(3)
        assertThat(elements[0].id).isEqualTo(image1.id)
        assertThat(elements[1].id).isEqualTo(image2.id)
        assertThat(elements[2].id).isEqualTo(image3.id)
    }

    @Test
    fun `applyTransform preserves parentParagraph after copy`() {
        val image = engine.insertImage(
            TEST_IMAGE_DATA, TEST_MIME_TYPE, 100, 100, paragraph, TEST_DPI
        )

        engine.applyTransform(image.id, ElementTransform(offsetX = 50000))

        val updated = engine.getImage(image.id)
        assertThat(updated!!.parentParagraph).isEqualTo(paragraph)
    }

    // ========================================================================
    // deleteImage() 테스트
    // ========================================================================

    @Test
    fun `deleteImage removes image from paragraph`() {
        val image = engine.insertImage(
            TEST_IMAGE_DATA, TEST_MIME_TYPE, 100, 100, paragraph, TEST_DPI
        )

        assertThat(paragraph.elements).hasSize(1)

        val result = engine.deleteImage(image.id)

        assertThat(result).isTrue()
        assertThat(paragraph.elements).isEmpty()
    }

    @Test
    fun `deleteImage returns false for non-existent image`() {
        val result = engine.deleteImage("non-existent-id")

        assertThat(result).isFalse()
    }

    @Test
    fun `deleteImage removes only the target image`() {
        val image1 = engine.insertImage(
            TEST_IMAGE_DATA, TEST_MIME_TYPE, 100, 100, paragraph, TEST_DPI
        )
        val image2 = engine.insertImage(
            TEST_IMAGE_DATA, TEST_MIME_TYPE, 200, 200, paragraph, TEST_DPI
        )

        engine.deleteImage(image1.id)

        assertThat(paragraph.elements).hasSize(1)
        assertThat(paragraph.elements[0].id).isEqualTo(image2.id)
    }

    @Test
    fun `getImage returns null after deletion`() {
        val image = engine.insertImage(
            TEST_IMAGE_DATA, TEST_MIME_TYPE, 100, 100, paragraph, TEST_DPI
        )
        val imageId = image.id

        engine.deleteImage(imageId)

        assertThat(engine.getImage(imageId)).isNull()
    }

    // ========================================================================
    // findImageAt() 히트 테스트
    // ========================================================================

    @Test
    fun `findImageAt returns image containing the point`() {
        // bounds: (0, 0, right, bottom) - EMU 단위
        // 100px / 160dpi * 914400 = 571500 EMU
        engine.insertImage(
            TEST_IMAGE_DATA, TEST_MIME_TYPE, 100, 100, paragraph, TEST_DPI
        )

        // 이미지 중심점 근처 확인
        val found = engine.findImageAt(285000, 285000)

        assertThat(found).isNotNull()
    }

    @Test
    fun `findImageAt returns null when no image at point`() {
        engine.insertImage(
            TEST_IMAGE_DATA, TEST_MIME_TYPE, 100, 100, paragraph, TEST_DPI
        )

        // 이미지 바깥 좌표
        val found = engine.findImageAt(9000000, 9000000)

        assertThat(found).isNull()
    }

    @Test
    fun `findImageAt returns null for empty document`() {
        val found = engine.findImageAt(100000, 100000)

        assertThat(found).isNull()
    }

    @Test
    fun `findImageAt returns last added image when overlapping (Z-order)`() {
        // 두 이미지 모두 (0, 0) 기점으로 생성되어 겹침
        val image1 = engine.insertImage(
            TEST_IMAGE_DATA, TEST_MIME_TYPE, 100, 100, paragraph, TEST_DPI
        )
        val image2 = engine.insertImage(
            TEST_IMAGE_DATA, TEST_MIME_TYPE, 100, 100, paragraph, TEST_DPI
        )

        // 겹치는 영역에서 히트 테스트
        val found = engine.findImageAt(285000, 285000)

        // 나중에 추가된 image2가 반환되어야 함 (Z-order 상위)
        assertThat(found).isNotNull()
        assertThat(found!!.id).isEqualTo(image2.id)
    }

    @Test
    fun `findImageAt searches across multiple paragraphs`() {
        val paragraph2 = Paragraph()
        section.addParagraph(paragraph2)

        engine.insertImage(
            TEST_IMAGE_DATA, TEST_MIME_TYPE, 100, 100, paragraph2, TEST_DPI
        )

        val found = engine.findImageAt(285000, 285000)

        assertThat(found).isNotNull()
    }

    @Test
    fun `findImageAt searches across multiple sections`() {
        val section2 = Section()
        val paragraph2 = Paragraph()
        section2.addParagraph(paragraph2)
        document.addSection(section2)

        engine.insertImage(
            TEST_IMAGE_DATA, TEST_MIME_TYPE, 100, 100, paragraph2, TEST_DPI
        )

        val found = engine.findImageAt(285000, 285000)

        assertThat(found).isNotNull()
    }
}
