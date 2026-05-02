package com.starpiece.docunote.domain.image

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.findElementIndex
import com.starpiece.docunote.domain.document.model.iterateElements
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.ElementTransform

/**
 * ImageEngine 구현체
 *
 * Document 구조와 통합하여 이미지를 관리합니다.
 * ShapeEngineImpl과 동일한 패턴을 따릅니다.
 *
 * 핵심 설계 결정:
 * - ImageElement는 data class이므로 copy() + removeElement/addElement 패턴으로 교체
 * - iterateAllImages()를 Sequence로 구현하여 lazy 순회
 * - bounds 계산: 원본 크기(px) -> EMU 변환 (dpi 기반)
 *
 * @property document 현재 편집 중인 Document (EditorDependencies에서 주입)
 */
class ImageEngineImpl(
    private val document: Document
) : ImageEngine {

    // ========== 생성 ==========

    override fun insertImage(
        imageData: String,
        mimeType: String,
        originalWidth: Int,
        originalHeight: Int,
        targetParagraph: Paragraph,
        dpi: Float
    ): ImageElement {
        // 1. EMU 크기 계산
        // EMU = pixel / dpi * EMU_PER_INCH
        // DOCUNOTE-146 Stage 7: 914400 magic 을 CoordinateSystem.EMU_PER_INCH SSoT 로 위임
        val emuPerInch = CoordinateSystem.EMU_PER_INCH.toDouble()
        val widthEMU = (originalWidth.toDouble() / dpi * emuPerInch).toInt()
        val heightEMU = (originalHeight.toDouble() / dpi * emuPerInch).toInt()

        // 2. ImageElement 생성
        val imageElement = ImageElement(
            imageData = imageData,
            mimeType = mimeType,
            originalWidth = originalWidth,
            originalHeight = originalHeight
        )

        // 3. bounds 설정 (left=0, top=0 기준으로 초기 배치)
        imageElement.updateBounds(
            left = 0,
            top = 0,
            right = widthEMU,
            bottom = heightEMU
        )

        // 4. Paragraph에 추가
        // Paragraph.addElement()가 ImageElement의 parentParagraph를 설정합니다.
        // 추가로 여기서도 직접 설정하여 양방향 참조를 보장합니다.
        targetParagraph.addElement(imageElement)
        imageElement.parentParagraph = targetParagraph

        return imageElement
    }

    // ========== 조회 ==========

    override fun getImage(imageId: String): ImageElement? {
        return document.iterateElements<ImageElement>().find { it.id == imageId }
    }

    override fun getImagesInParagraph(paragraph: Paragraph): List<ImageElement> {
        return paragraph.elements.filterIsInstance<ImageElement>()
    }

    // ========== 수정 ==========

    override fun applyTransform(imageId: String, transform: ElementTransform): Boolean {
        val image = getImage(imageId) ?: return false
        val parent = image.parentParagraph ?: return false
        val index = parent.findElementIndex(imageId) ?: return false

        // 기존 transform과 새 transform을 결합
        val combined = image.transform.combine(transform)
        val updated = image.copy(transform = combined)
        updated.parentParagraph = parent

        parent.removeElement(image)
        parent.addElement(updated, index)
        updated.parentParagraph = parent

        return true
    }

    // ========== 삭제 ==========

    override fun deleteImage(imageId: String): Boolean {
        val image = getImage(imageId) ?: return false
        val parent = image.parentParagraph ?: return false
        return parent.removeElement(image)
    }

    // ========== 히트 테스트 ==========

    override fun findImageAt(x: Int, y: Int): ImageElement? {
        // 역순 순회: 나중에 추가된 이미지가 Z-order 상위이므로 우선 반환
        return document.iterateElements<ImageElement>()
            .filter { it.containsPoint(x, y) }
            .lastOrNull()
    }
}
