package com.starpiece.docunote.domain.shape

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DrawingElement
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.shape.model.FillType
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.shape.model.ShapeType
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * ShapeEngine 통합 테스트 (DOCUNOTE-21 Stage 12)
 *
 * 실제 Document 객체로 ShapeEngine CRUD 전체 흐름을 검증합니다.
 * 단위 테스트(ShapeEngineImplTest)와 달리 Android Runtime 환경에서 실행되며,
 * 실제 Document 계층 구조를 통한 전체 통합 흐름을 검증합니다.
 *
 * 테스트 시나리오:
 * 1. 도형 생성 -> Document에 추가 -> 조회 -> 수정 -> 삭제 (CRUD 전체 흐름)
 * 2. 멀티 Paragraph/Section 환경에서의 도형 관리
 * 3. 도형과 DrawingElement(손글씨) 공존 시나리오
 * 4. 연속 편집 시나리오 (생성 -> 스타일 변경 -> 이동 -> 크기 조절 -> 삭제)
 * 5. 히트 테스트 통합 시나리오
 *
 * 패턴 참조: DocumentHandwritingPersistenceTest (persistence/)
 */
@RunWith(AndroidJUnit4::class)
class ShapeEngineIntegrationTest {

    private lateinit var document: Document
    private lateinit var engine: ShapeEngineImpl

    @Before
    fun setUp() {
        document = Document()
    }

    // ========================================================================
    // Test 1: 전체 CRUD 흐름 (생성 -> 조회 -> 수정 -> 삭제)
    // ========================================================================

    /**
     * 도형 CRUD 전체 흐름 테스트
     *
     * Given: 빈 Document with Section and Paragraph
     * When: RECTANGLE 도형 생성 -> ID로 조회 -> Geometry 수정 -> Style 수정 -> 삭제
     * Then: 각 단계에서 Document 구조가 올바르게 반영됨
     */
    @Test
    fun shapeEngine_fullCrudFlow_rectangle() {
        // Setup: Document with Section + Paragraph
        val section = Section()
        val paragraph = Paragraph()
        section.addParagraph(paragraph)
        document.addSection(section)
        engine = ShapeEngineImpl(document)

        // === CREATE ===
        val start = PointEMU(100000, 200000)
        val end = PointEMU(500000, 600000)
        val shape = engine.createShape(
            ShapeType.RECTANGLE, start, end, targetParagraph = paragraph
        )

        // 생성 검증
        assertThat(shape.shapeType).isEqualTo(ShapeType.RECTANGLE)
        assertThat(shape.geometry.vertices).hasSize(2)
        assertThat(shape.geometry.vertices[0]).isEqualTo(start)
        assertThat(shape.geometry.vertices[1]).isEqualTo(end)
        assertThat(shape.bounds.isEmpty()).isFalse()
        assertThat(shape.parentParagraph).isEqualTo(paragraph)
        assertThat(paragraph.elements).hasSize(1)
        assertThat(paragraph.elements[0].id).isEqualTo(shape.id)

        val shapeId = shape.id

        // === READ ===
        val retrieved = engine.getShape(shapeId)
        assertThat(retrieved).isNotNull()
        assertThat(retrieved!!.id).isEqualTo(shapeId)
        assertThat(retrieved.shapeType).isEqualTo(ShapeType.RECTANGLE)

        // getAllShapes
        val allShapes = engine.getAllShapes()
        assertThat(allShapes).hasSize(1)
        assertThat(allShapes[0].id).isEqualTo(shapeId)

        // getShapesInParagraph
        val paragraphShapes = engine.getShapesInParagraph(paragraph)
        assertThat(paragraphShapes).hasSize(1)

        // === UPDATE (Geometry) ===
        val newGeometry = ShapeGeometry(
            vertices = listOf(PointEMU(0, 0), PointEMU(800000, 800000))
        )
        val geometryUpdated = engine.updateGeometry(shapeId, newGeometry)
        assertThat(geometryUpdated).isTrue()

        val afterGeometryUpdate = engine.getShape(shapeId)
        assertThat(afterGeometryUpdate).isNotNull()
        assertThat(afterGeometryUpdate!!.geometry.vertices[0]).isEqualTo(PointEMU(0, 0))
        assertThat(afterGeometryUpdate.geometry.vertices[1]).isEqualTo(PointEMU(800000, 800000))
        assertThat(afterGeometryUpdate.bounds.right).isEqualTo(800000)
        assertThat(afterGeometryUpdate.bounds.bottom).isEqualTo(800000)

        // === UPDATE (Style) ===
        val newStyle = ShapeStyle.DEFAULT
            .withLineColor(0xFFFF0000.toInt())
            .withLineWidth(5.0f)
            .withFillColor(0xFF00FF00.toInt())
        val styleUpdated = engine.updateStyle(shapeId, newStyle)
        assertThat(styleUpdated).isTrue()

        val afterStyleUpdate = engine.getShape(shapeId)
        assertThat(afterStyleUpdate).isNotNull()
        assertThat(afterStyleUpdate!!.style.lineStyle.color).isEqualTo(0xFFFF0000.toInt())
        assertThat(afterStyleUpdate.style.lineStyle.width).isEqualTo(5.0f)
        assertThat(afterStyleUpdate.style.fillStyle.type).isEqualTo(FillType.SOLID)
        assertThat(afterStyleUpdate.style.fillStyle.color).isEqualTo(0xFF00FF00.toInt())
        // Geometry가 보존되는지 확인
        assertThat(afterStyleUpdate.geometry.vertices[0]).isEqualTo(PointEMU(0, 0))

        // === DELETE ===
        val deleted = engine.deleteShape(shapeId)
        assertThat(deleted).isTrue()
        assertThat(engine.getShape(shapeId)).isNull()
        assertThat(engine.getAllShapes()).isEmpty()
        assertThat(paragraph.elements).isEmpty()
    }

    // ========================================================================
    // Test 2: 모든 ShapeType CRUD
    // ========================================================================

    /**
     * 6가지 도형 타입 각각 생성 및 검증
     *
     * Given: 빈 Document
     * When: LINE, RECTANGLE, ELLIPSE, ARROW, POLYGON, TEXT_BOX 순서대로 생성
     * Then: 모든 도형이 Document에 추가되고 조회 가능
     */
    @Test
    fun shapeEngine_allShapeTypes_createAndRetrieve() {
        val section = Section()
        val paragraph = Paragraph()
        section.addParagraph(paragraph)
        document.addSection(section)
        engine = ShapeEngineImpl(document)

        val types = ShapeType.entries
        val createdShapes = mutableListOf<ShapeElement>()

        for (type in types) {
            val shape = engine.createShape(
                type,
                PointEMU(100000, 100000),
                PointEMU(400000, 400000),
                targetParagraph = paragraph
            )
            createdShapes.add(shape)
        }

        // 모든 도형이 생성되었는지 확인
        assertThat(engine.getAllShapes()).hasSize(types.size)
        assertThat(paragraph.elements).hasSize(types.size)

        // 각 도형 타입이 올바른지 확인
        for ((index, type) in types.withIndex()) {
            val retrieved = engine.getShape(createdShapes[index].id)
            assertThat(retrieved).isNotNull()
            assertThat(retrieved!!.shapeType).isEqualTo(type)
        }

        // POLYGON은 3개 꼭짓점
        val polygonShape = createdShapes.first { it.shapeType == ShapeType.POLYGON }
        assertThat(polygonShape.geometry.vertices).hasSize(3)

        // 나머지는 2개 꼭짓점
        val twoVertexShapes = createdShapes.filter { it.shapeType != ShapeType.POLYGON }
        for (shape in twoVertexShapes) {
            assertThat(shape.geometry.vertices).hasSize(2)
        }
    }

    // ========================================================================
    // Test 3: 멀티 Paragraph/Section 환경
    // ========================================================================

    /**
     * 여러 Paragraph와 Section에 걸친 도형 관리
     *
     * Given: Document with 2 Sections, 각 Section에 2 Paragraphs
     * When: 각 Paragraph에 도형을 생성
     * Then: getAllShapes()로 모든 도형 조회 가능, getShapesInParagraph()로 필터링 가능
     */
    @Test
    fun shapeEngine_multiParagraphMultiSection_managedCorrectly() {
        val section1 = Section()
        val para1 = Paragraph()
        val para2 = Paragraph()
        section1.addParagraph(para1)
        section1.addParagraph(para2)

        val section2 = Section()
        val para3 = Paragraph()
        val para4 = Paragraph()
        section2.addParagraph(para3)
        section2.addParagraph(para4)

        document.addSection(section1)
        document.addSection(section2)
        engine = ShapeEngineImpl(document)

        // 각 Paragraph에 도형 생성
        val shape1 = engine.createShape(ShapeType.LINE, PointEMU(0, 0), PointEMU(100000, 100000), targetParagraph = para1)
        val shape2 = engine.createShape(ShapeType.RECTANGLE, PointEMU(0, 0), PointEMU(200000, 200000), targetParagraph = para2)
        val shape3 = engine.createShape(ShapeType.ELLIPSE, PointEMU(0, 0), PointEMU(300000, 300000), targetParagraph = para3)
        val shape4 = engine.createShape(ShapeType.ARROW, PointEMU(0, 0), PointEMU(400000, 400000), targetParagraph = para4)

        // 전체 조회
        assertThat(engine.getAllShapes()).hasSize(4)

        // Paragraph별 조회
        assertThat(engine.getShapesInParagraph(para1)).hasSize(1)
        assertThat(engine.getShapesInParagraph(para1)[0].id).isEqualTo(shape1.id)

        assertThat(engine.getShapesInParagraph(para2)).hasSize(1)
        assertThat(engine.getShapesInParagraph(para2)[0].id).isEqualTo(shape2.id)

        assertThat(engine.getShapesInParagraph(para3)).hasSize(1)
        assertThat(engine.getShapesInParagraph(para3)[0].id).isEqualTo(shape3.id)

        assertThat(engine.getShapesInParagraph(para4)).hasSize(1)
        assertThat(engine.getShapesInParagraph(para4)[0].id).isEqualTo(shape4.id)

        // 다른 Section의 도형도 ID로 조회 가능
        assertThat(engine.getShape(shape3.id)).isNotNull()
        assertThat(engine.getShape(shape4.id)).isNotNull()

        // Section 2의 도형 삭제
        engine.deleteShape(shape3.id)
        assertThat(engine.getAllShapes()).hasSize(3)
        assertThat(engine.getShapesInParagraph(para3)).isEmpty()
    }

    // ========================================================================
    // Test 4: 도형과 DrawingElement 공존
    // ========================================================================

    /**
     * 도형(ShapeElement)과 손글씨(DrawingElement)가 같은 Paragraph에 공존
     *
     * Given: Paragraph with DrawingElement (손글씨)
     * When: ShapeElement 추가
     * Then: 두 타입의 요소가 올바르게 공존하며 getShapesInParagraph()로 도형만 필터링
     */
    @Test
    fun shapeEngine_coexistWithDrawingElement_filteredCorrectly() {
        val section = Section()
        val paragraph = Paragraph()
        section.addParagraph(paragraph)
        document.addSection(section)
        engine = ShapeEngineImpl(document)

        // DrawingElement (손글씨) 추가
        val drawingElement = DrawingElement(id = "drawing-1")
        paragraph.addElement(drawingElement)

        // ShapeElement (도형) 추가
        val shape = engine.createShape(
            ShapeType.RECTANGLE,
            PointEMU(100000, 100000), PointEMU(500000, 500000),
            targetParagraph = paragraph
        )

        // Paragraph에는 2개 요소 (DrawingElement + ShapeElement)
        assertThat(paragraph.elements).hasSize(2)
        assertThat(paragraph.elements[0]).isInstanceOf(DrawingElement::class.java)
        assertThat(paragraph.elements[1]).isInstanceOf(ShapeElement::class.java)

        // getShapesInParagraph은 ShapeElement만 반환
        val shapes = engine.getShapesInParagraph(paragraph)
        assertThat(shapes).hasSize(1)
        assertThat(shapes[0].id).isEqualTo(shape.id)

        // getAllShapes도 ShapeElement만 반환
        assertThat(engine.getAllShapes()).hasSize(1)

        // 도형 삭제해도 DrawingElement는 유지
        engine.deleteShape(shape.id)
        assertThat(paragraph.elements).hasSize(1)
        assertThat(paragraph.elements[0]).isInstanceOf(DrawingElement::class.java)
    }

    // ========================================================================
    // Test 5: 연속 편집 시나리오
    // ========================================================================

    /**
     * 연속 편집 흐름: 생성 -> 스타일 변경 -> Transform(이동) -> Transform(회전) -> 삭제
     *
     * Given: RECTANGLE 도형 생성
     * When: 스타일 변경 -> 이동 -> 회전을 순차적으로 적용
     * Then: 최종 상태에 모든 변환이 누적되어 반영
     */
    @Test
    fun shapeEngine_sequentialEditing_stateAccumulated() {
        val section = Section()
        val paragraph = Paragraph()
        section.addParagraph(paragraph)
        document.addSection(section)
        engine = ShapeEngineImpl(document)

        // Step 1: 도형 생성
        val shape = engine.createShape(
            ShapeType.RECTANGLE,
            PointEMU(100000, 100000), PointEMU(400000, 400000),
            targetParagraph = paragraph
        )
        val shapeId = shape.id

        // Step 2: 스타일 변경 (빨간색 3pt 실선, 파란색 채우기)
        val redStyle = ShapeStyle.DEFAULT
            .withLineColor(0xFFFF0000.toInt())
            .withLineWidth(3.0f)
            .withFillColor(0xFF0000FF.toInt())
        engine.updateStyle(shapeId, redStyle)

        // Step 3: 이동 (Transform 적용)
        val moveTransform = ElementTransform(offsetX = 50000L, offsetY = 30000L)
        engine.applyTransform(shapeId, moveTransform)

        // Step 4: 회전 (Transform 누적)
        val rotateTransform = ElementTransform(rotation = 45f)
        engine.applyTransform(shapeId, rotateTransform)

        // Step 5: 추가 이동 (Transform 누적)
        val move2 = ElementTransform(offsetX = 20000L, offsetY = 10000L)
        engine.applyTransform(shapeId, move2)

        // 최종 상태 검증
        val finalShape = engine.getShape(shapeId)
        assertThat(finalShape).isNotNull()

        // 스타일 유지
        assertThat(finalShape!!.style.lineStyle.color).isEqualTo(0xFFFF0000.toInt())
        assertThat(finalShape.style.lineStyle.width).isEqualTo(3.0f)
        assertThat(finalShape.style.fillStyle.type).isEqualTo(FillType.SOLID)
        assertThat(finalShape.style.fillStyle.color).isEqualTo(0xFF0000FF.toInt())

        // Transform 누적 확인
        assertThat(finalShape.transform.offsetX).isEqualTo(70000L) // 50000 + 20000
        assertThat(finalShape.transform.offsetY).isEqualTo(40000L) // 30000 + 10000
        assertThat(finalShape.transform.rotation).isEqualTo(45f)

        // Geometry 원본 유지
        assertThat(finalShape.geometry.vertices[0]).isEqualTo(PointEMU(100000, 100000))
        assertThat(finalShape.geometry.vertices[1]).isEqualTo(PointEMU(400000, 400000))

        // Paragraph 내 위치 유지 (요소 수)
        assertThat(paragraph.elements).hasSize(1)

        // Step 6: 삭제
        engine.deleteShape(shapeId)
        assertThat(engine.getAllShapes()).isEmpty()
        assertThat(paragraph.elements).isEmpty()
    }

    // ========================================================================
    // Test 6: 히트 테스트 통합
    // ========================================================================

    /**
     * 히트 테스트: 여러 도형이 겹치는 상황에서 올바른 도형 반환
     *
     * Given: RECTANGLE A (100000,100000 ~ 500000,500000),
     *        RECTANGLE B (300000,300000 ~ 700000,700000)
     * When: 겹치는 영역 (400000, 400000)에서 히트 테스트
     * Then: 나중에 추가된 B가 반환 (Z-order 상위)
     */
    @Test
    fun shapeEngine_hitTest_overlappingShapes_returnsTopmost() {
        val section = Section()
        val paragraph = Paragraph()
        section.addParagraph(paragraph)
        document.addSection(section)
        engine = ShapeEngineImpl(document)

        // 도형 A (먼저 추가)
        engine.createShape(
            ShapeType.RECTANGLE,
            PointEMU(100000, 100000), PointEMU(500000, 500000),
            targetParagraph = paragraph
        )
        // 도형 B (나중에 추가)
        val shapeB = engine.createShape(
            ShapeType.RECTANGLE,
            PointEMU(300000, 300000), PointEMU(700000, 700000),
            targetParagraph = paragraph
        )

        // 겹치는 영역 히트 테스트 -> B 반환 (Z-order 상위)
        val hitResult = engine.findShapeAt(400000, 400000)
        assertThat(hitResult).isNotNull()
        assertThat(hitResult!!.id).isEqualTo(shapeB.id)

        // A만 포함하는 영역 히트 테스트
        val hitA = engine.findShapeAt(150000, 150000)
        assertThat(hitA).isNotNull()
        assertThat(hitA!!.shapeType).isEqualTo(ShapeType.RECTANGLE)
        // A는 첫 번째 도형
        assertThat(hitA.id).isNotEqualTo(shapeB.id)

        // 아무 도형도 없는 영역
        val hitNone = engine.findShapeAt(800000, 800000)
        assertThat(hitNone).isNull()
    }

    /**
     * 히트 테스트: 다양한 도형 타입 혼합
     *
     * Given: LINE + ELLIPSE + RECTANGLE in same Paragraph
     * When: 각 도형 내부/외부에서 히트 테스트
     * Then: 올바른 도형 반환 또는 null
     */
    @Test
    fun shapeEngine_hitTest_mixedShapeTypes() {
        val section = Section()
        val paragraph = Paragraph()
        section.addParagraph(paragraph)
        document.addSection(section)
        engine = ShapeEngineImpl(document)

        // 수평 LINE (y=100000, x: 100000~500000)
        val line = engine.createShape(
            ShapeType.LINE,
            PointEMU(100000, 100000), PointEMU(500000, 100000),
            targetParagraph = paragraph
        )

        // ELLIPSE (바운딩 박스: 600000,600000 ~ 1000000,900000)
        val ellipse = engine.createShape(
            ShapeType.ELLIPSE,
            PointEMU(600000, 600000), PointEMU(1000000, 900000),
            targetParagraph = paragraph
        )

        // LINE 위의 점 (threshold 이내)
        val hitLine = engine.findShapeAt(300000, 100000)
        assertThat(hitLine).isNotNull()
        assertThat(hitLine!!.id).isEqualTo(line.id)

        // ELLIPSE 중심
        val hitEllipse = engine.findShapeAt(800000, 750000)
        assertThat(hitEllipse).isNotNull()
        assertThat(hitEllipse!!.id).isEqualTo(ellipse.id)

        // LINE에서 매우 먼 점 (y=500000으로 이동)
        val hitMiss = engine.findShapeAt(300000, 500000)
        assertThat(hitMiss).isNull()
    }

    // ========================================================================
    // Test 7: 대량 도형 생성 및 관리
    // ========================================================================

    /**
     * 100개 도형 생성/조회/삭제 성능 및 정확성 검증
     *
     * Given: 빈 Document
     * When: 100개 RECTANGLE 도형을 생성
     * Then: 모두 생성, 조회 가능하며 순차 삭제 후 Document가 빈 상태
     */
    @Test
    fun shapeEngine_bulkOperations_100Shapes() {
        val section = Section()
        val paragraph = Paragraph()
        section.addParagraph(paragraph)
        document.addSection(section)
        engine = ShapeEngineImpl(document)

        val shapeCount = 100
        val createdIds = mutableListOf<String>()

        // 100개 도형 생성
        for (i in 0 until shapeCount) {
            val offset = i * 10000
            val shape = engine.createShape(
                ShapeType.RECTANGLE,
                PointEMU(offset, offset),
                PointEMU(offset + 50000, offset + 50000),
                targetParagraph = paragraph
            )
            createdIds.add(shape.id)
        }

        // 생성 검증
        assertThat(engine.getAllShapes()).hasSize(shapeCount)
        assertThat(paragraph.elements).hasSize(shapeCount)

        // ID 유일성 검증
        assertThat(createdIds.toSet()).hasSize(shapeCount)

        // 각 도형 개별 조회 검증
        for (id in createdIds) {
            assertThat(engine.getShape(id)).isNotNull()
        }

        // 절반 삭제
        for (i in 0 until shapeCount / 2) {
            val deleted = engine.deleteShape(createdIds[i])
            assertThat(deleted).isTrue()
        }
        assertThat(engine.getAllShapes()).hasSize(shapeCount / 2)

        // 나머지 전체 삭제
        for (i in shapeCount / 2 until shapeCount) {
            engine.deleteShape(createdIds[i])
        }
        assertThat(engine.getAllShapes()).isEmpty()
        assertThat(paragraph.elements).isEmpty()
    }

    // ========================================================================
    // Test 8: parentParagraph 양방향 참조 무결성
    // ========================================================================

    /**
     * 도형의 parentParagraph 양방향 참조가 CRUD 전체에서 유지되는지 검증
     *
     * Given: 도형 생성 후 parentParagraph 설정됨
     * When: Geometry/Style/Transform 수정
     * Then: 수정된 도형의 parentParagraph가 올바르게 유지됨
     */
    @Test
    fun shapeEngine_parentParagraphReference_maintainedAfterUpdates() {
        val section = Section()
        val paragraph = Paragraph()
        section.addParagraph(paragraph)
        document.addSection(section)
        engine = ShapeEngineImpl(document)

        // 생성 시 parentParagraph 설정
        val shape = engine.createShape(
            ShapeType.RECTANGLE,
            PointEMU(100000, 100000), PointEMU(400000, 400000),
            targetParagraph = paragraph
        )
        assertThat(shape.parentParagraph).isEqualTo(paragraph)

        // Geometry 수정 후 parentParagraph 유지
        engine.updateGeometry(shape.id, ShapeGeometry(listOf(PointEMU(0, 0), PointEMU(500000, 500000))))
        val afterGeometry = engine.getShape(shape.id)
        assertThat(afterGeometry!!.parentParagraph).isEqualTo(paragraph)

        // Style 수정 후 parentParagraph 유지
        engine.updateStyle(shape.id, ShapeStyle.DEFAULT.withLineColor(0xFFFF0000.toInt()))
        val afterStyle = engine.getShape(shape.id)
        assertThat(afterStyle!!.parentParagraph).isEqualTo(paragraph)

        // Transform 적용 후 parentParagraph 유지
        engine.applyTransform(shape.id, ElementTransform(offsetX = 10000L))
        val afterTransform = engine.getShape(shape.id)
        assertThat(afterTransform!!.parentParagraph).isEqualTo(paragraph)
    }

    // ========================================================================
    // Test 9: Paragraph 내 요소 순서 보존
    // ========================================================================

    /**
     * 도형 수정 시 Paragraph 내 요소 순서가 보존되는지 검증
     *
     * Given: 3개 도형 (LINE, RECTANGLE, ELLIPSE) 순서로 생성
     * When: 중간 도형(RECTANGLE)의 Geometry/Style 수정
     * Then: Paragraph.elements에서 원래 순서 유지
     */
    @Test
    fun shapeEngine_elementOrder_preservedAfterUpdate() {
        val section = Section()
        val paragraph = Paragraph()
        section.addParagraph(paragraph)
        document.addSection(section)
        engine = ShapeEngineImpl(document)

        val shape1 = engine.createShape(ShapeType.LINE, PointEMU(0, 0), PointEMU(100000, 100000), targetParagraph = paragraph)
        val shape2 = engine.createShape(ShapeType.RECTANGLE, PointEMU(200000, 200000), PointEMU(400000, 400000), targetParagraph = paragraph)
        val shape3 = engine.createShape(ShapeType.ELLIPSE, PointEMU(500000, 500000), PointEMU(700000, 700000), targetParagraph = paragraph)

        // 중간 도형 Geometry 수정
        engine.updateGeometry(shape2.id, ShapeGeometry(listOf(PointEMU(0, 0), PointEMU(600000, 600000))))

        // 순서 유지 확인
        assertThat(paragraph.elements).hasSize(3)
        assertThat(paragraph.elements[0].id).isEqualTo(shape1.id)
        assertThat(paragraph.elements[1].id).isEqualTo(shape2.id)
        assertThat(paragraph.elements[2].id).isEqualTo(shape3.id)

        // 중간 도형 Style 수정
        engine.updateStyle(shape2.id, ShapeStyle.DEFAULT.withLineColor(0xFFFF0000.toInt()))

        // 순서 유지 확인
        assertThat(paragraph.elements[0].id).isEqualTo(shape1.id)
        assertThat(paragraph.elements[1].id).isEqualTo(shape2.id)
        assertThat(paragraph.elements[2].id).isEqualTo(shape3.id)

        // 중간 도형 Transform 적용
        engine.applyTransform(shape2.id, ElementTransform(offsetX = 10000L))

        // 순서 유지 확인
        assertThat(paragraph.elements[0].id).isEqualTo(shape1.id)
        assertThat(paragraph.elements[1].id).isEqualTo(shape2.id)
        assertThat(paragraph.elements[2].id).isEqualTo(shape3.id)
    }

    // ========================================================================
    // Test 10: 존재하지 않는 도형 조작 시 안전 동작
    // ========================================================================

    /**
     * 존재하지 않는 ID로 모든 조작 시 안전하게 실패하는지 검증
     *
     * Given: 빈 Document (도형 없음)
     * When: 존재하지 않는 ID로 getShape/updateGeometry/updateStyle/applyTransform/deleteShape
     * Then: 모두 null 또는 false 반환, 예외 발생하지 않음
     */
    @Test
    fun shapeEngine_nonExistentId_safelyFails() {
        val section = Section()
        val paragraph = Paragraph()
        section.addParagraph(paragraph)
        document.addSection(section)
        engine = ShapeEngineImpl(document)

        val fakeId = "non-existent-shape-id"

        // getShape -> null
        assertThat(engine.getShape(fakeId)).isNull()

        // updateGeometry -> false
        assertThat(engine.updateGeometry(fakeId, ShapeGeometry(listOf(PointEMU(0, 0), PointEMU(100, 100))))).isFalse()

        // updateStyle -> false
        assertThat(engine.updateStyle(fakeId, ShapeStyle.DEFAULT)).isFalse()

        // applyTransform -> false
        assertThat(engine.applyTransform(fakeId, ElementTransform(offsetX = 100L))).isFalse()

        // deleteShape -> false
        assertThat(engine.deleteShape(fakeId)).isFalse()

        // findShapeAt -> null (빈 Document)
        assertThat(engine.findShapeAt(100000, 100000)).isNull()
    }
}
