package com.starpiece.docunote.domain.image

import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.layout.model.ElementTransform

/**
 * 이미지 CRUD 인터페이스
 *
 * 이미지의 생성, 조회, 수정, 삭제를 담당하는 도메인 레이어 인터페이스입니다.
 * Document 구조와의 통합 (Paragraph.addElement/removeElement)을 관리합니다.
 *
 * DIP: ImageViewModel은 이 인터페이스에 의존하며, 구현체(ImageEngineImpl)에 직접 의존하지 않습니다.
 * 패턴 참조: ShapeEngine (domain/shape/ShapeEngine.kt)
 *
 * @see ImageEngineImpl
 */
interface ImageEngine {

    // ========== 생성 ==========

    /**
     * 이미지 생성 및 Paragraph에 추가
     *
     * 1. ImageElement 인스턴스 생성
     * 2. bounds 자동 계산 (원본 크기 -> EMU 변환)
     * 3. targetParagraph.addElement(imageElement) 호출
     * 4. parentParagraph 양방향 참조 설정
     *
     * @param imageData Base64 인코딩된 이미지 데이터
     * @param mimeType MIME 타입 ("image/png", "image/jpeg" 등)
     * @param originalWidth 원본 이미지 너비 (px, 다운샘플링 후)
     * @param originalHeight 원본 이미지 높이 (px, 다운샘플링 후)
     * @param targetParagraph 대상 Paragraph
     * @param dpi 화면 DPI (EMU 변환용)
     * @return 생성된 ImageElement
     */
    fun insertImage(
        imageData: String,
        mimeType: String,
        originalWidth: Int,
        originalHeight: Int,
        targetParagraph: Paragraph,
        dpi: Float
    ): ImageElement

    // ========== 조회 ==========

    /**
     * ID로 이미지 조회
     *
     * Document 전체를 순회하여 해당 ID의 ImageElement를 찾습니다.
     *
     * @param imageId 이미지 ID
     * @return ImageElement 또는 null
     */
    fun getImage(imageId: String): ImageElement?

    /**
     * 특정 Paragraph 내 모든 이미지 조회
     *
     * @param paragraph 대상 Paragraph
     * @return ImageElement 리스트
     */
    fun getImagesInParagraph(paragraph: Paragraph): List<ImageElement>

    // ========== 수정 ==========

    /**
     * 이미지 변환 적용
     *
     * 기존 transform과 새 transform을 결합(combine)하여 적용합니다.
     * data class copy() + removeElement/addElement 패턴으로 교체합니다.
     *
     * @param imageId 대상 이미지 ID
     * @param transform 적용할 변환
     * @return 업데이트 성공 여부
     */
    fun applyTransform(imageId: String, transform: ElementTransform): Boolean

    // ========== 삭제 ==========

    /**
     * 이미지 삭제
     *
     * ImageElement를 소속 Paragraph에서 제거합니다.
     *
     * @param imageId 대상 이미지 ID
     * @return 삭제 성공 여부
     */
    fun deleteImage(imageId: String): Boolean

    // ========== 히트 테스트 ==========

    /**
     * 지정 좌표의 이미지 검색
     *
     * Document 전체에서 해당 좌표를 포함하는 ImageElement를 찾습니다.
     * 여러 이미지가 겹치는 경우 가장 나중에 추가된 이미지(Z-order 상위)를 반환합니다.
     *
     * @param x X좌표 (EMU)
     * @param y Y좌표 (EMU)
     * @return ImageElement 또는 null
     */
    fun findImageAt(x: Int, y: Int): ImageElement?
}
