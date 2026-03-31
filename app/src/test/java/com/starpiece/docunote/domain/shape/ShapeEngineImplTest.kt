package com.starpiece.docunote.domain.shape

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.FillType
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.shape.model.ShapeType
import org.junit.Before
import org.junit.Test

/**
 * ShapeEngineImpl 단위 테스트 (DOCUNOTE-21 Stage 11)
 *
 * 테스트 범위:
 * - createShape(): 각 ShapeType별 도형 생성 및 Paragraph 추가
 * - getShape() / getAllShapes() / getShapesInParagraph(): 조회
 * - updateGeometry() / updateStyle() / applyTransform(): 수정
 * - deleteShape(): 삭제
 * - findShapeAt(): 히트 테스트 (위임)
 *
 * 테스트 전략:
 * - Real Document/Section/Paragraph 객체 사용 (실제 통합 시뮬레이션)
 * - ShapeEngineImpl의 모든 public 메서드를 직접 테스트
 */
class ShapeEngineImplTest : BaseTest() {

    private lateinit var document: Document
    private lateinit var section: Section
    private lateinit var paragraph: Paragraph
    private lateinit var engine: ShapeEngineImpl

    @Before
    fun setUp() {
        document = Document()
        section = Section()
        paragraph = Paragraph()
        section.addParagraph(paragraph)
        document.addSection(section)
        engine = ShapeEngineImpl(document)
    }

    // ========================================================================
    // createShape() 테스트
    // ========================================================================

    @Test
    fun `createShape LINE creates element with correct type and geometry`() {
        val start = PointEMU(100000, 200000)
        val end = PointEMU(500000, 600000)

        val shape = engine.createShape(ShapeType.LINE, start, end, targetParagraph = paragraph)

        assertThat(shape.shapeType).isEqualTo(ShapeType.LINE)
        assertThat(shape.geometry.vertices).hasSize(2)
        assertThat(shape.geometry.vertices[0]).isEqualTo(start)
        assertThat(shape.geometry.vertices[1]).isEqualTo(end)
        assertThat(shape.id).isNotEmpty()
    }

    @Test
    fun `createShape RECTANGLE creates element with correct bounds`() {
        val start = PointEMU(100000, 200000)
        val end = PointEMU(500000, 600000)

        val shape = engine.createShape(ShapeType.RECTANGLE, start, end, targetParagraph = paragraph)

        assertThat(shape.shapeType).isEqualTo(ShapeType.RECTANGLE)
        assertThat(shape.bounds).isNotEqualTo(RectEMU.empty())
        assertThat(shape.bounds.left).isEqualTo(100000)
        assertThat(shape.bounds.top).isEqualTo(200000)
        assertThat(shape.bounds.right).isEqualTo(500000)
        assertThat(shape.bounds.bottom).isEqualTo(600000)
    }

    @Test
    fun `createShape ELLIPSE creates element`() {
        val start = PointEMU(100000, 200000)
        val end = PointEMU(400000, 500000)

        val shape = engine.createShape(ShapeType.ELLIPSE, start, end, targetParagraph = paragraph)

        assertThat(shape.shapeType).isEqualTo(ShapeType.ELLIPSE)
        assertThat(shape.geometry.vertices).hasSize(2)
    }

    @Test
    fun `createShape ARROW creates element`() {
        val start = PointEMU(0, 0)
        val end = PointEMU(300000, 300000)

        val shape = engine.createShape(ShapeType.ARROW, start, end, targetParagraph = paragraph)

        assertThat(shape.shapeType).isEqualTo(ShapeType.ARROW)
        assertThat(shape.geometry.vertices).hasSize(2)
    }

    @Test
    fun `createShape TEXT_BOX creates element`() {
        val start = PointEMU(100000, 100000)
        val end = PointEMU(500000, 300000)

        val shape = engine.createShape(ShapeType.TEXT_BOX, start, end, targetParagraph = paragraph)

        assertThat(shape.shapeType).isEqualTo(ShapeType.TEXT_BOX)
        assertThat(shape.geometry.vertices).hasSize(2)
    }

    @Test
    fun `createShape POLYGON creates triangle from two points`() {
        val start = PointEMU(100000, 100000)
        val end = PointEMU(300000, 400000)

        val shape = engine.createShape(ShapeType.POLYGON, start, end, targetParagraph = paragraph)

        assertThat(shape.shapeType).isEqualTo(ShapeType.POLYGON)
        // POLYGON의 createGeometry는 3개 꼭짓점 (시작, 끝, (시작x, 끝y))
        assertThat(shape.geometry.vertices).hasSize(3)
        assertThat(shape.geometry.vertices[0]).isEqualTo(start)
        assertThat(shape.geometry.vertices[1]).isEqualTo(end)
        assertThat(shape.geometry.vertices[2]).isEqualTo(PointEMU(start.x, end.y))
    }

    @Test
    fun `createShape adds element to paragraph`() {
        val start = PointEMU(100000, 200000)
        val end = PointEMU(500000, 600000)

        assertThat(paragraph.elements).isEmpty()

        engine.createShape(ShapeType.RECTANGLE, start, end, targetParagraph = paragraph)

        assertThat(paragraph.elements).hasSize(1)
        assertThat(paragraph.elements[0]).isInstanceOf(ShapeElement::class.java)
    }

    @Test
    fun `createShape sets parentParagraph reference`() {
        val start = PointEMU(100000, 200000)
        val end = PointEMU(500000, 600000)

        val shape = engine.createShape(ShapeType.RECTANGLE, start, end, targetParagraph = paragraph)

        assertThat(shape.parentParagraph).isEqualTo(paragraph)
    }

    @Test
    fun `createShape with custom style applies style`() {
        val customStyle = ShapeStyle.DEFAULT
            .withLineColor(0xFFFF0000.toInt())
            .withLineWidth(4.0f)
            .withFillColor(0xFF00FF00.toInt())

        val shape = engine.createShape(
            ShapeType.RECTANGLE,
            PointEMU(0, 0), PointEMU(100000, 100000),
            style = customStyle,
            targetParagraph = paragraph
        )

        assertThat(shape.style.lineStyle.color).isEqualTo(0xFFFF0000.toInt())
        assertThat(shape.style.lineStyle.width).isEqualTo(4.0f)
        assertThat(shape.style.fillStyle.type).isEqualTo(FillType.SOLID)
        assertThat(shape.style.fillStyle.color).isEqualTo(0xFF00FF00.toInt())
    }

    @Test
    fun `createShape calculates bounds automatically`() {
        val shape = engine.createShape(
            ShapeType.RECTANGLE,
            PointEMU(100000, 200000), PointEMU(500000, 600000),
            targetParagraph = paragraph
        )

        assertThat(shape.bounds.isEmpty()).isFalse()
        assertThat(shape.bounds.left).isEqualTo(100000)
        assertThat(shape.bounds.top).isEqualTo(200000)
    }

    // ========================================================================
    // getShape() 테스트
    // ========================================================================

    @Test
    fun `getShape returns shape by id`() {
        val shape = engine.createShape(
            ShapeType.RECTANGLE,
            PointEMU(0, 0), PointEMU(100000, 100000),
            targetParagraph = paragraph
        )

        val found = engine.getShape(shape.id)

        assertThat(found).isNotNull()
        assertThat(found!!.id).isEqualTo(shape.id)
    }

    @Test
    fun `getShape returns null for non-existent id`() {
        val found = engine.getShape("non-existent-id")

        assertThat(found).isNull()
    }

    @Test
    fun `getShape finds shape across multiple paragraphs`() {
        val paragraph2 = Paragraph()
        section.addParagraph(paragraph2)

        val shape1 = engine.createShape(
            ShapeType.LINE, PointEMU(0, 0), PointEMU(100000, 100000),
            targetParagraph = paragraph
        )
        val shape2 = engine.createShape(
            ShapeType.RECTANGLE, PointEMU(200000, 200000), PointEMU(400000, 400000),
            targetParagraph = paragraph2
        )

        assertThat(engine.getShape(shape1.id)).isNotNull()
        assertThat(engine.getShape(shape2.id)).isNotNull()
    }

    // ========================================================================
    // getShapesInParagraph() 테스트
    // ========================================================================

    @Test
    fun `getShapesInParagraph returns empty for paragraph without shapes`() {
        val result = engine.getShapesInParagraph(paragraph)

        assertThat(result).isEmpty()
    }

    @Test
    fun `getShapesInParagraph returns all shapes in paragraph`() {
        engine.createShape(ShapeType.LINE, PointEMU(0, 0), PointEMU(100, 100), targetParagraph = paragraph)
        engine.createShape(ShapeType.RECTANGLE, PointEMU(200, 200), PointEMU(400, 400), targetParagraph = paragraph)

        val result = engine.getShapesInParagraph(paragraph)

        assertThat(result).hasSize(2)
    }

    @Test
    fun `getShapesInParagraph does not return shapes from other paragraphs`() {
        val paragraph2 = Paragraph()
        section.addParagraph(paragraph2)

        engine.createShape(ShapeType.LINE, PointEMU(0, 0), PointEMU(100, 100), targetParagraph = paragraph)
        engine.createShape(ShapeType.RECTANGLE, PointEMU(200, 200), PointEMU(400, 400), targetParagraph = paragraph2)

        val result = engine.getShapesInParagraph(paragraph)

        assertThat(result).hasSize(1)
        assertThat(result[0].shapeType).isEqualTo(ShapeType.LINE)
    }

    // ========================================================================
    // getAllShapes() 테스트
    // ========================================================================

    @Test
    fun `getAllShapes returns empty when no shapes`() {
        assertThat(engine.getAllShapes()).isEmpty()
    }

    @Test
    fun `getAllShapes returns all shapes across paragraphs`() {
        val paragraph2 = Paragraph()
        section.addParagraph(paragraph2)

        engine.createShape(ShapeType.LINE, PointEMU(0, 0), PointEMU(100, 100), targetParagraph = paragraph)
        engine.createShape(ShapeType.RECTANGLE, PointEMU(200, 200), PointEMU(400, 400), targetParagraph = paragraph2)
        engine.createShape(ShapeType.ELLIPSE, PointEMU(500, 500), PointEMU(700, 700), targetParagraph = paragraph)

        val allShapes = engine.getAllShapes()

        assertThat(allShapes).hasSize(3)
    }

    @Test
    fun `getAllShapes returns all shapes across sections`() {
        val section2 = Section()
        val paragraph2 = Paragraph()
        section2.addParagraph(paragraph2)
        document.addSection(section2)

        engine.createShape(ShapeType.LINE, PointEMU(0, 0), PointEMU(100, 100), targetParagraph = paragraph)
        engine.createShape(ShapeType.RECTANGLE, PointEMU(200, 200), PointEMU(400, 400), targetParagraph = paragraph2)

        assertThat(engine.getAllShapes()).hasSize(2)
    }

    // ========================================================================
    // updateGeometry() 테스트
    // ========================================================================

    @Test
    fun `updateGeometry changes geometry and recalculates bounds`() {
        val shape = engine.createShape(
            ShapeType.RECTANGLE,
            PointEMU(100000, 200000), PointEMU(300000, 400000),
            targetParagraph = paragraph
        )

        val newGeometry = ShapeGeometry(
            vertices = listOf(PointEMU(0, 0), PointEMU(500000, 500000))
        )

        val result = engine.updateGeometry(shape.id, newGeometry)

        assertThat(result).isTrue()
        val updated = engine.getShape(shape.id)
        assertThat(updated).isNotNull()
        assertThat(updated!!.geometry.vertices[0]).isEqualTo(PointEMU(0, 0))
        assertThat(updated.geometry.vertices[1]).isEqualTo(PointEMU(500000, 500000))
        assertThat(updated.bounds.right).isEqualTo(500000)
    }

    @Test
    fun `updateGeometry preserves style and transform`() {
        val customStyle = ShapeStyle.DEFAULT.withLineColor(0xFFFF0000.toInt())
        val shape = engine.createShape(
            ShapeType.RECTANGLE,
            PointEMU(0, 0), PointEMU(100000, 100000),
            style = customStyle,
            targetParagraph = paragraph
        )

        val newGeometry = ShapeGeometry(
            vertices = listOf(PointEMU(0, 0), PointEMU(200000, 200000))
        )
        engine.updateGeometry(shape.id, newGeometry)

        val updated = engine.getShape(shape.id)
        assertThat(updated!!.style.lineStyle.color).isEqualTo(0xFFFF0000.toInt())
    }

    @Test
    fun `updateGeometry returns false for non-existent shape`() {
        val result = engine.updateGeometry(
            "non-existent-id",
            ShapeGeometry(listOf(PointEMU(0, 0), PointEMU(100, 100)))
        )

        assertThat(result).isFalse()
    }

    @Test
    fun `updateGeometry preserves element position in paragraph`() {
        // 3개 도형 생성
        val shape1 = engine.createShape(ShapeType.LINE, PointEMU(0, 0), PointEMU(100, 100), targetParagraph = paragraph)
        val shape2 = engine.createShape(ShapeType.RECTANGLE, PointEMU(200, 200), PointEMU(400, 400), targetParagraph = paragraph)
        val shape3 = engine.createShape(ShapeType.ELLIPSE, PointEMU(500, 500), PointEMU(700, 700), targetParagraph = paragraph)

        // shape2의 geometry 업데이트
        val newGeometry = ShapeGeometry(listOf(PointEMU(0, 0), PointEMU(600, 600)))
        engine.updateGeometry(shape2.id, newGeometry)

        // 위치 유지 확인: shape1, updatedShape2, shape3 순서
        val elements = paragraph.elements
        assertThat(elements).hasSize(3)
        assertThat(elements[0].id).isEqualTo(shape1.id)
        assertThat(elements[1].id).isEqualTo(shape2.id)
        assertThat(elements[2].id).isEqualTo(shape3.id)
    }

    // ========================================================================
    // updateStyle() 테스트
    // ========================================================================

    @Test
    fun `updateStyle changes style`() {
        val shape = engine.createShape(
            ShapeType.RECTANGLE,
            PointEMU(0, 0), PointEMU(100000, 100000),
            targetParagraph = paragraph
        )
        val newStyle = ShapeStyle.DEFAULT.withLineColor(0xFFFF0000.toInt()).withLineWidth(5.0f)

        val result = engine.updateStyle(shape.id, newStyle)

        assertThat(result).isTrue()
        val updated = engine.getShape(shape.id)
        assertThat(updated!!.style.lineStyle.color).isEqualTo(0xFFFF0000.toInt())
        assertThat(updated.style.lineStyle.width).isEqualTo(5.0f)
    }

    @Test
    fun `updateStyle returns false for non-existent shape`() {
        val result = engine.updateStyle("non-existent-id", ShapeStyle.DEFAULT)

        assertThat(result).isFalse()
    }

    @Test
    fun `updateStyle preserves geometry`() {
        val shape = engine.createShape(
            ShapeType.RECTANGLE,
            PointEMU(100000, 200000), PointEMU(300000, 400000),
            targetParagraph = paragraph
        )
        val originalGeometry = shape.geometry

        engine.updateStyle(shape.id, ShapeStyle.DEFAULT.withLineColor(0xFFFF0000.toInt()))

        val updated = engine.getShape(shape.id)
        assertThat(updated!!.geometry).isEqualTo(originalGeometry)
    }

    // ========================================================================
    // applyTransform() 테스트
    // ========================================================================

    @Test
    fun `applyTransform combines with existing transform`() {
        val shape = engine.createShape(
            ShapeType.RECTANGLE,
            PointEMU(0, 0), PointEMU(100000, 100000),
            targetParagraph = paragraph
        )

        // 첫 번째 이동
        val move1 = ElementTransform(offsetX = 50000, offsetY = 30000)
        engine.applyTransform(shape.id, move1)

        // 두 번째 이동
        val move2 = ElementTransform(offsetX = 20000, offsetY = 10000)
        engine.applyTransform(shape.id, move2)

        val updated = engine.getShape(shape.id)
        // 이동량 합산
        assertThat(updated!!.transform.offsetX).isEqualTo(70000)
        assertThat(updated.transform.offsetY).isEqualTo(40000)
    }

    @Test
    fun `applyTransform with rotation`() {
        val shape = engine.createShape(
            ShapeType.RECTANGLE,
            PointEMU(0, 0), PointEMU(100000, 100000),
            targetParagraph = paragraph
        )

        val rotateTransform = ElementTransform(rotation = 45f)
        engine.applyTransform(shape.id, rotateTransform)

        val updated = engine.getShape(shape.id)
        assertThat(updated!!.transform.rotation).isEqualTo(45f)
    }

    @Test
    fun `applyTransform with scale`() {
        val shape = engine.createShape(
            ShapeType.RECTANGLE,
            PointEMU(0, 0), PointEMU(100000, 100000),
            targetParagraph = paragraph
        )

        val scaleTransform = ElementTransform(scaleX = 2f, scaleY = 1.5f)
        engine.applyTransform(shape.id, scaleTransform)

        val updated = engine.getShape(shape.id)
        assertThat(updated!!.transform.scaleX).isEqualTo(2f)
        assertThat(updated.transform.scaleY).isEqualTo(1.5f)
    }

    @Test
    fun `applyTransform returns false for non-existent shape`() {
        val result = engine.applyTransform("non-existent-id", ElementTransform(offsetX = 100))

        assertThat(result).isFalse()
    }

    // ========================================================================
    // deleteShape() 테스트
    // ========================================================================

    @Test
    fun `deleteShape removes shape from paragraph`() {
        val shape = engine.createShape(
            ShapeType.RECTANGLE,
            PointEMU(0, 0), PointEMU(100000, 100000),
            targetParagraph = paragraph
        )

        assertThat(paragraph.elements).hasSize(1)

        val result = engine.deleteShape(shape.id)

        assertThat(result).isTrue()
        assertThat(paragraph.elements).isEmpty()
    }

    @Test
    fun `deleteShape returns false for non-existent shape`() {
        val result = engine.deleteShape("non-existent-id")

        assertThat(result).isFalse()
    }

    @Test
    fun `deleteShape removes only the target shape`() {
        val shape1 = engine.createShape(ShapeType.LINE, PointEMU(0, 0), PointEMU(100, 100), targetParagraph = paragraph)
        val shape2 = engine.createShape(ShapeType.RECTANGLE, PointEMU(200, 200), PointEMU(400, 400), targetParagraph = paragraph)

        engine.deleteShape(shape1.id)

        assertThat(paragraph.elements).hasSize(1)
        assertThat((paragraph.elements[0] as ShapeElement).shapeType).isEqualTo(ShapeType.RECTANGLE)
    }

    @Test
    fun `getShape returns null after deletion`() {
        val shape = engine.createShape(
            ShapeType.RECTANGLE,
            PointEMU(0, 0), PointEMU(100000, 100000),
            targetParagraph = paragraph
        )
        val shapeId = shape.id

        engine.deleteShape(shapeId)

        assertThat(engine.getShape(shapeId)).isNull()
    }

    // ========================================================================
    // findShapeAt() 히트 테스트
    // ========================================================================

    @Test
    fun `findShapeAt returns shape containing the point`() {
        engine.createShape(
            ShapeType.RECTANGLE,
            PointEMU(100000, 100000), PointEMU(500000, 500000),
            targetParagraph = paragraph
        )

        val found = engine.findShapeAt(300000, 300000)

        assertThat(found).isNotNull()
        assertThat(found!!.shapeType).isEqualTo(ShapeType.RECTANGLE)
    }

    @Test
    fun `findShapeAt returns null when no shape at point`() {
        engine.createShape(
            ShapeType.RECTANGLE,
            PointEMU(100000, 100000), PointEMU(200000, 200000),
            targetParagraph = paragraph
        )

        val found = engine.findShapeAt(500000, 500000)

        assertThat(found).isNull()
    }

    @Test
    fun `findShapeAt returns null for empty document`() {
        val found = engine.findShapeAt(100000, 100000)

        assertThat(found).isNull()
    }

    @Test
    fun `findShapeAt returns last added shape when overlapping`() {
        val shape1 = engine.createShape(
            ShapeType.RECTANGLE,
            PointEMU(100000, 100000), PointEMU(500000, 500000),
            targetParagraph = paragraph
        )
        val shape2 = engine.createShape(
            ShapeType.RECTANGLE,
            PointEMU(200000, 200000), PointEMU(600000, 600000),
            targetParagraph = paragraph
        )

        // 겹치는 영역 (300000, 300000) 에서 히트 테스트
        val found = engine.findShapeAt(300000, 300000)

        // 나중에 추가된 shape2가 반환되어야 함 (Z-order 상위)
        assertThat(found).isNotNull()
        assertThat(found!!.id).isEqualTo(shape2.id)
    }

    @Test
    fun `findShapeAt detects LINE shape near line segment`() {
        engine.createShape(
            ShapeType.LINE,
            PointEMU(100000, 100000), PointEMU(500000, 100000),
            targetParagraph = paragraph
        )

        // 선분 위의 점 (threshold 이내)
        val found = engine.findShapeAt(300000, 100000)

        assertThat(found).isNotNull()
        assertThat(found!!.shapeType).isEqualTo(ShapeType.LINE)
    }

    @Test
    fun `findShapeAt does not detect LINE far from segment`() {
        engine.createShape(
            ShapeType.LINE,
            PointEMU(100000, 100000), PointEMU(500000, 100000),
            targetParagraph = paragraph
        )

        // 선분에서 매우 먼 점
        val found = engine.findShapeAt(300000, 500000)

        assertThat(found).isNull()
    }

    @Test
    fun `findShapeAt detects ELLIPSE inside ellipse`() {
        engine.createShape(
            ShapeType.ELLIPSE,
            PointEMU(100000, 100000), PointEMU(500000, 300000),
            targetParagraph = paragraph
        )

        // 타원 중심 (300000, 200000)
        val found = engine.findShapeAt(300000, 200000)

        assertThat(found).isNotNull()
        assertThat(found!!.shapeType).isEqualTo(ShapeType.ELLIPSE)
    }

    @Test
    fun `findShapeAt searches across multiple paragraphs`() {
        val paragraph2 = Paragraph()
        section.addParagraph(paragraph2)

        engine.createShape(
            ShapeType.RECTANGLE,
            PointEMU(100000, 100000), PointEMU(200000, 200000),
            targetParagraph = paragraph2
        )

        val found = engine.findShapeAt(150000, 150000)

        assertThat(found).isNotNull()
    }
}
