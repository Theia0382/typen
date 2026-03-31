package com.starpiece.docunote.domain.shape

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.shape.model.ShapeType

/**
 * ShapeEngine 구현체
 *
 * Document 구조와 통합하여 도형을 관리합니다.
 * Document를 순회하여 ShapeElement를 검색하고, Paragraph의 elements 리스트를
 * 통해 도형을 추가/제거합니다.
 *
 * 핵심 설계 결정:
 * - ShapeElement는 data class이므로 필드 직접 수정이 불가합니다.
 *   수정 시 copy() + removeElement() + addElement(index) 패턴으로 교체합니다.
 *   이는 불변성 유지와 직렬화 안전성을 보장합니다.
 * - iterateAllShapes()를 Sequence로 구현하여 lazy 순회합니다.
 *   전체 도형 수가 많을 때 불필요한 리스트 생성을 방지합니다.
 *
 * 패턴 참조: StrokeEngineImpl (domain/handwriting/StrokeEngineImpl.kt)
 *
 * @property document 현재 편집 중인 Document (EditorDependencies에서 주입)
 */
class ShapeEngineImpl(
    private val document: Document
) : ShapeEngine {

    // ========== 생성 ==========

    override fun createShape(
        type: ShapeType,
        startEMU: PointEMU,
        endEMU: PointEMU,
        style: ShapeStyle,
        targetParagraph: Paragraph
    ): ShapeElement {
        // 1. Geometry 생성 (ShapeType.createGeometry() 활용)
        val geometry = type.createGeometry(startEMU, endEMU)

        // 2. ShapeElement 생성
        val shapeElement = ShapeElement(
            shapeType = type,
            geometry = geometry,
            style = style
        )

        // 3. bounds 계산 (geometry.calculateBounds() 기반)
        shapeElement.updateBounds()

        // 4. Paragraph에 추가
        // Paragraph.addElement()가 ShapeElement의 parentParagraph를 설정하지 않는 경우
        // (Stage 3에서 Paragraph 확장 전까지) 여기서 직접 설정합니다.
        targetParagraph.addElement(shapeElement)
        shapeElement.parentParagraph = targetParagraph

        return shapeElement
    }

    // ========== 조회 ==========

    override fun getShape(shapeId: String): ShapeElement? {
        return iterateAllShapes().find { it.id == shapeId }
    }

    override fun getShapesInParagraph(paragraph: Paragraph): List<ShapeElement> {
        return paragraph.elements.filterIsInstance<ShapeElement>()
    }

    override fun getAllShapes(): List<ShapeElement> {
        return iterateAllShapes().toList()
    }

    // ========== 수정 ==========

    override fun updateGeometry(shapeId: String, geometry: ShapeGeometry): Boolean {
        val shape = getShape(shapeId) ?: return false
        val parent = shape.parentParagraph ?: return false
        val index = findElementIndex(parent, shapeId) ?: return false

        val updated = shape.copy(geometry = geometry)
        updated.updateBounds()
        updated.parentParagraph = parent

        parent.removeElement(shape)
        parent.addElement(updated, index)
        updated.parentParagraph = parent

        return true
    }

    override fun updateStyle(shapeId: String, style: ShapeStyle): Boolean {
        val shape = getShape(shapeId) ?: return false
        val parent = shape.parentParagraph ?: return false
        val index = findElementIndex(parent, shapeId) ?: return false

        val updated = shape.copy(style = style)
        // bounds는 스타일 변경으로 영향받지 않지만, 일관성을 위해 재계산
        updated.updateBounds()
        updated.parentParagraph = parent

        parent.removeElement(shape)
        parent.addElement(updated, index)
        updated.parentParagraph = parent

        return true
    }

    override fun applyTransform(shapeId: String, transform: ElementTransform): Boolean {
        val shape = getShape(shapeId) ?: return false
        val parent = shape.parentParagraph ?: return false
        val index = findElementIndex(parent, shapeId) ?: return false

        // 기존 transform과 새 transform을 결합
        val combined = shape.transform.combine(transform)
        val updated = shape.copy(transform = combined)
        updated.updateBounds()
        updated.parentParagraph = parent

        parent.removeElement(shape)
        parent.addElement(updated, index)
        updated.parentParagraph = parent

        return true
    }

    // ========== 삭제 ==========

    override fun deleteShape(shapeId: String): Boolean {
        val shape = getShape(shapeId) ?: return false
        val parent = shape.parentParagraph ?: return false
        return parent.removeElement(shape)
    }

    // ========== 히트 테스트 ==========

    override fun findShapeAt(x: Int, y: Int): ShapeElement? {
        // 역순 순회: 나중에 추가된 도형이 Z-order 상위이므로 우선 반환
        // Sequence의 lastOrNull은 전체를 순회해야 하므로,
        // toList() 후 reversed().firstOrNull() 패턴 대신
        // filter 결과의 마지막 요소를 반환합니다.
        return iterateAllShapes()
            .filter { it.containsPoint(x, y) }
            .lastOrNull()
    }

    // ========== Private ==========

    /**
     * Document 전체의 ShapeElement를 순회하는 Sequence
     *
     * Section -> Paragraph -> Element 순서로 순회하며,
     * ShapeElement 타입인 요소만 yield합니다.
     *
     * Sequence를 사용하여 lazy 순회하므로, find/firstOrNull 등에서
     * 조건을 만족하는 첫 요소를 찾으면 즉시 순회를 중단합니다.
     *
     * 패턴 참조: RenderingPipeline.renderHandwritingLayer() (line 929-932)
     */
    private fun iterateAllShapes(): Sequence<ShapeElement> = sequence {
        document.sections.forEach { section ->
            section.paragraphs.forEach { paragraph ->
                paragraph.elements.forEach { element ->
                    if (element is ShapeElement) {
                        yield(element)
                    }
                }
            }
        }
    }

    /**
     * Paragraph 내에서 특정 ID를 가진 요소의 인덱스를 찾습니다.
     *
     * data class 교체 패턴에서 원본 요소를 제거하고 같은 위치에
     * 새 요소를 삽입하기 위해 인덱스가 필요합니다.
     *
     * @param paragraph 대상 Paragraph
     * @param shapeId 검색할 도형 ID
     * @return 요소 인덱스, 찾지 못하면 null
     */
    private fun findElementIndex(paragraph: Paragraph, shapeId: String): Int? {
        val index = paragraph.elements.indexOfFirst { it.id == shapeId }
        return if (index >= 0) index else null
    }
}
