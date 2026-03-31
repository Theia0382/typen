package com.starpiece.docunote.domain.shape

import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.shape.model.ShapeType

/**
 * 도형 CRUD 인터페이스
 *
 * 도형의 생성, 조회, 수정, 삭제를 담당하는 도메인 레이어 인터페이스입니다.
 * Document 구조와의 통합 (Paragraph.addElement/removeElement)을 관리합니다.
 *
 * DIP: ShapeViewModel은 이 인터페이스에 의존하며, 구현체(ShapeEngineImpl)에 직접 의존하지 않습니다.
 * 패턴 참조: StrokeEngine (domain/handwriting/StrokeEngine.kt)
 *
 * @see ShapeEngineImpl
 */
interface ShapeEngine {

    // ========== 생성 ==========

    /**
     * 도형 생성 및 Paragraph에 추가
     *
     * 1. ShapeElement 인스턴스 생성
     * 2. bounds 자동 계산 (updateBounds)
     * 3. targetParagraph.addElement(shapeElement) 호출
     * 4. parentParagraph 양방향 참조 설정
     *
     * @param type 도형 타입
     * @param startEMU 시작점 (EMU)
     * @param endEMU 끝점 (EMU)
     * @param style 도형 스타일 (기본: ShapeStyle.DEFAULT)
     * @param targetParagraph 대상 Paragraph
     * @return 생성된 ShapeElement
     */
    fun createShape(
        type: ShapeType,
        startEMU: PointEMU,
        endEMU: PointEMU,
        style: ShapeStyle = ShapeStyle.DEFAULT,
        targetParagraph: Paragraph
    ): ShapeElement

    // ========== 조회 ==========

    /**
     * ID로 도형 조회
     *
     * Document 전체를 순회하여 해당 ID의 ShapeElement를 찾습니다.
     *
     * @param shapeId 도형 ID
     * @return ShapeElement 또는 null
     */
    fun getShape(shapeId: String): ShapeElement?

    /**
     * 특정 Paragraph 내 모든 도형 조회
     *
     * @param paragraph 대상 Paragraph
     * @return ShapeElement 리스트
     */
    fun getShapesInParagraph(paragraph: Paragraph): List<ShapeElement>

    /**
     * 문서 전체의 모든 도형 조회
     *
     * @return ShapeElement 리스트
     */
    fun getAllShapes(): List<ShapeElement>

    // ========== 수정 ==========

    /**
     * 도형 기하 정보 업데이트
     *
     * data class인 ShapeElement를 copy()로 복제하고,
     * 부모 Paragraph에서 기존 요소를 제거 후 같은 위치에 새 요소를 삽입합니다.
     * bounds도 자동으로 재계산됩니다.
     *
     * @param shapeId 대상 도형 ID
     * @param geometry 새 기하 정보
     * @return 업데이트 성공 여부
     */
    fun updateGeometry(shapeId: String, geometry: ShapeGeometry): Boolean

    /**
     * 도형 스타일 업데이트
     *
     * @param shapeId 대상 도형 ID
     * @param style 새 스타일
     * @return 업데이트 성공 여부
     */
    fun updateStyle(shapeId: String, style: ShapeStyle): Boolean

    /**
     * 도형 변환 적용
     *
     * 기존 transform과 새 transform을 결합(combine)하여 적용합니다.
     *
     * @param shapeId 대상 도형 ID
     * @param transform 적용할 변환
     * @return 업데이트 성공 여부
     */
    fun applyTransform(shapeId: String, transform: ElementTransform): Boolean

    // ========== 삭제 ==========

    /**
     * 도형 삭제
     *
     * ShapeElement를 소속 Paragraph에서 제거합니다.
     *
     * @param shapeId 대상 도형 ID
     * @return 삭제 성공 여부
     */
    fun deleteShape(shapeId: String): Boolean

    // ========== 히트 테스트 ==========

    /**
     * 지정 좌표의 도형 검색
     *
     * Document 전체에서 해당 좌표를 포함하는 ShapeElement를 찾습니다.
     * 여러 도형이 겹치는 경우 가장 나중에 추가된 도형(Z-order 상위)을 반환합니다.
     *
     * @param x X좌표 (EMU)
     * @param y Y좌표 (EMU)
     * @return ShapeElement 또는 null
     */
    fun findShapeAt(x: Int, y: Int): ShapeElement?
}
