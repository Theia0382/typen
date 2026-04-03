package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.SelectableElement
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import java.util.UUID

/**
 * 이미지 요소 (ParagraphElement + SelectableElement 구현체)
 *
 * Paragraph 내에 포함되는 이미지 데이터 모델입니다.
 * ShapeElement(도형), DrawingElement(손글씨)와 동일한 계층 위치에서 독립적으로 운영됩니다.
 *
 * ParagraphElement 계층:
 * - [Run] (텍스트) - Phase 1
 * - [DrawingElement] (손글씨) - Phase 2
 * - [ShapeElement] (도형) - Phase 3
 * - ImageElement (이미지) - Phase 3 (본 클래스)
 *
 * [SelectableElement] 인터페이스를 구현하여 바운딩 박스 기반의
 * 선택/크기조절/회전 핸들 인터랙션을 제공합니다 (DOCUNOTE-114 Stage 2).
 * 핸들 좌표 계산과 히트 테스트 로직은 [HandlePosition.boundsHandlePositions] 및
 * [HandlePosition.findHandleAt] 공유 함수에 위임합니다.
 *
 * 패키지 배치: ShapeElement, DrawingElement와 동일하게 domain.document.model 패키지에 배치합니다.
 * Kotlin의 sealed interface는 같은 패키지 내에서만 구현할 수 있기 때문입니다.
 *
 * 좌표계: 모든 좌표는 EMU (English Metric Unit) 단위
 * 직렬화: @SerialName("ImageElement")으로 ParagraphElement 다형적 직렬화 자동 지원
 * 이미지 데이터: Base64 인코딩 문자열로 인라인 저장 (Phase 1)
 *
 * @property id 요소 고유 ID (UUID)
 * @property imageData Base64 인코딩된 이미지 바이너리 데이터
 * @property mimeType MIME 타입 ("image/png", "image/jpeg", "image/webp")
 * @property originalWidth 원본 이미지 너비 (픽셀, 다운샘플링 후)
 * @property originalHeight 원본 이미지 높이 (픽셀, 다운샘플링 후)
 * @property transform 변환 정보 (이동, 회전, 스케일) - 공유 인프라 ElementTransform 재사용
 * @property bounds 바운딩 박스 (EMU 좌표)
 *
 * @see ParagraphElement
 * @see SelectableElement
 * @see ElementTransform
 * @see HandlePosition
 */
@Serializable
@SerialName("ImageElement")
data class ImageElement(
    override val id: String = UUID.randomUUID().toString(),
    val imageData: String,
    val mimeType: String,
    val originalWidth: Int,
    val originalHeight: Int,
    override val transform: ElementTransform = ElementTransform.IDENTITY,
    override var bounds: RectEMU = RectEMU.empty()
) : ParagraphElement, SelectableElement {

    /**
     * 소속 Paragraph 참조 (양방향)
     *
     * Serialization에서 제외하여 순환 참조를 방지합니다.
     * [Paragraph.addElement] 시 설정됩니다.
     *
     * 패턴 참조: ShapeElement.parentParagraph, Run.parentParagraph
     */
    @Transient
    var parentParagraph: Paragraph? = null

    /**
     * 유효성 검증
     *
     * ParagraphElement.validate() 구현
     *
     * 규칙:
     * - imageData가 비어있지 않음
     * - originalWidth > 0, originalHeight > 0
     * - bounds가 비어있지 않음 (빈 bounds는 updateBounds() 미호출 의미)
     *
     * @return 유효하면 true
     */
    override fun validate(): Boolean {
        return imageData.isNotEmpty() &&
               originalWidth > 0 &&
               originalHeight > 0 &&
               !bounds.isEmpty()
    }

    /**
     * 종횡비 반환
     *
     * @return width / height 비율
     */
    fun getAspectRatio(): Float {
        if (originalHeight == 0) return 1f
        return originalWidth.toFloat() / originalHeight.toFloat()
    }

    /**
     * 바운딩 박스 업데이트 (외부에서 명시적 호출 - 매개변수 버전)
     *
     * ImageEngine에서 이미지 생성/수정 시 호출합니다.
     * 이미지는 항상 직사각형이므로 bounds는 원본 크기 기반입니다.
     *
     * 패턴 참조: ShapeElement.updateBounds()
     */
    fun updateBounds(left: Int, top: Int, right: Int, bottom: Int) {
        bounds = RectEMU(left, top, right, bottom)
    }

    /**
     * 바운딩 박스 재계산 (SelectableElement 구현)
     *
     * 이미지는 geometry가 없으므로 현재 bounds를 유지합니다.
     * 이미지의 bounds는 [updateBounds(left, top, right, bottom)]을 통해
     * ImageEngine에서 명시적으로 설정됩니다.
     *
     * SelectableElement 인터페이스 계약을 충족하기 위한 no-op 구현입니다.
     */
    override fun updateBounds() {
        // 이미지는 geometry.calculateBounds() 패턴이 아닌
        // 외부에서 명시적으로 updateBounds(left, top, right, bottom)을 호출합니다.
        // 현재 bounds를 유지합니다.
    }

    /**
     * 점이 이미지 내부에 있는지 확인 (SelectableElement 구현)
     *
     * 이미지는 항상 직사각형이므로 바운딩 박스 내부 판정으로 충분합니다.
     * transform이 적용된 경우 역변환 후 판정합니다.
     *
     * @param x 검사할 X 좌표 (EMU)
     * @param y 검사할 Y 좌표 (EMU)
     * @param threshold 근접 판정 임계값 (EMU). 이미지는 직사각형이므로 미사용
     * @return 이미지 내부이면 true
     */
    override fun containsPoint(x: Int, y: Int, threshold: Int): Boolean {
        val inv = inverseTransformPoint(x, y)
        return inv.x in bounds.left..bounds.right &&
               inv.y in bounds.top..bounds.bottom
    }

    /**
     * 지정한 좌표에 위치한 편집 핸들 반환 (SelectableElement 구현)
     *
     * 역변환 후 [HandlePosition.findHandleAt] 공유 함수에 위임합니다.
     *
     * @param x 검사할 X 좌표 (EMU)
     * @param y 검사할 Y 좌표 (EMU)
     * @param handleRadius 핸들 판정 반경 (EMU). 기본값 [HandlePosition.DEFAULT_HANDLE_RADIUS]
     * @return 해당 위치의 HandlePosition, 없으면 null
     */
    override fun getHandleAt(x: Int, y: Int, handleRadius: Int): HandlePosition? {
        val inv = inverseTransformPoint(x, y)
        return HandlePosition.findHandleAt(inv.x, inv.y, getHandlePositions(), handleRadius)
    }

    /**
     * 이미지의 모든 편집 핸들 좌표 반환 (SelectableElement 구현)
     *
     * 이미지는 항상 바운딩 박스 기반이므로 [HandlePosition.boundsHandlePositions]에 위임합니다.
     * LINE_START/LINE_END는 사용하지 않습니다.
     *
     * @return HandlePosition과 EMU 좌표의 Map (9개: 8방향 + ROTATION)
     */
    override fun getHandlePositions(): Map<HandlePosition, PointEMU> {
        return HandlePosition.boundsHandlePositions(bounds)
    }

    // ========== Private 헬퍼 ==========

    /**
     * 터치 좌표를 원본 이미지 공간으로 역변환
     *
     * ElementTransform.inverseApply()에 위임합니다.
     * pivot은 bounds의 중심점을 사용합니다.
     *
     * 패턴 참조: ShapeElement.inverseTransformPoint()
     */
    private fun inverseTransformPoint(x: Int, y: Int): PointEMU {
        if (transform.isIdentity()) return PointEMU(x, y)
        return transform.inverseApply(
            point = PointEMU(x, y),
            pivotX = bounds.centerX,
            pivotY = bounds.centerY
        )
    }

    companion object {
        // 핸들 관련 상수는 공유 인프라로 이동 완료 (DOCUNOTE-114 Stage 2):
        // - ROTATION_HANDLE_OFFSET -> HandlePosition.ROTATION_HANDLE_OFFSET
        // - DEFAULT_HANDLE_RADIUS  -> HandlePosition.DEFAULT_HANDLE_RADIUS

        /** 이미지 최대 크기 (Base64 인코딩 전, 바이트) - 5MB */
        const val MAX_IMAGE_SIZE_BYTES = 5L * 1024 * 1024

        /** 최대 렌더링 해상도 (픽셀) */
        const val MAX_RENDER_DIMENSION = 2048
    }
}
