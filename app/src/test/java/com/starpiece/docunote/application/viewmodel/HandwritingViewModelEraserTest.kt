package com.starpiece.docunote.application.viewmodel

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DrawingElement
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.editor.TextEditorEngineImpl
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.PositionCalculatorImpl
import com.starpiece.docunote.domain.layout.model.RectEMU
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * HandwritingViewModel 지우개 기능 단위 테스트 (DOCUNOTE-51 Stage 5)
 *
 * **테스트 범위**:
 * - eraseDrawingElementsAt(): 기본 교차 감지 및 삭제
 * - intersectsWithEraser(): Bounding Box + 선분-원 교차 2단계 감지
 * - strokeIntersectsCircle(): Stroke 교차 감지
 * - segmentIntersectsCircle(): 선분-원 교차 알고리즘
 *
 * **테스트 전략**:
 * - Real Document/Paragraph 사용 (실제 통합 시뮬레이션)
 * - Stroke 실제 객체 (올바른 데이터 구조)
 * - 기하학적 교차 케이스 포함 (정확성 검증)
 *
 * **P0 Critical 테스트**:
 * - 교차하는 DrawingElement 삭제 여부
 * - 교차하지 않는 DrawingElement 유지 여부
 * - 지우개 반경 유효성 검증
 * - 존재하지 않는 Paragraph 처리
 */
class HandwritingViewModelEraserTest : BaseTest() {

    private lateinit var document: Document
    private lateinit var textEditorEngine: TextEditorEngineImpl
    private lateinit var viewModel: HandwritingViewModel
    private lateinit var testSection: Section
    private lateinit var testParagraph: Paragraph

    @Before
    fun setUp() {
        // Real Document 구조 생성
        document = Document()
        testSection = Section()
        testParagraph = Paragraph()

        testSection.addParagraph(testParagraph)
        document.addSection(testSection)

        // Mock 객체 생성 (TextEditorEngineImpl 의존성)
        val positionCalculator = mockk<PositionCalculatorImpl>(relaxed = true)
        val layoutEngine = mockk<LayoutEngineImpl>(relaxed = true)
        val logger = mockk<Logger>(relaxed = true)

        // TextEditorEngine 초기화
        textEditorEngine = TextEditorEngineImpl(
            document = document,
            positionCalculator = positionCalculator,
            layoutEngine = layoutEngine,
            logger = logger
        )

        // HandwritingViewModel 생성
        viewModel = HandwritingViewModel(textEditorEngine)
    }

    // ========================================
    // eraseDrawingElementsAt() 테스트
    // ========================================

    /**
     * 지우개가 DrawingElement와 교차할 때, DrawingElement 삭제 검증
     *
     * 시나리오:
     * - DrawingElement 1개 생성 (중심: 500000, 500000)
     * - 지우개로 교차하는 위치 터치 (중심: 500000, 500000, 반경: 100000)
     * - DrawingElement 삭제 확인
     */
    @Test
    fun `eraseDrawingElementsAt deletes intersecting DrawingElement`() = runTest {
        // Arrange: Stroke와 DrawingElement 생성
        val stroke = createStroke(
            points = listOf(
                StrokePoint(450000, 450000, 0.5f),
                StrokePoint(550000, 550000, 0.5f)
            )
        )
        val drawingElement = DrawingElement()
        drawingElement.addStroke(stroke)
        testParagraph.addElement(drawingElement)

        val eraserCenterX = 500000
        val eraserCenterY = 500000
        val eraserRadius = 100000

        // Act: 지우개 실행
        viewModel.eraseDrawingElementsAt(testParagraph.id, eraserCenterX, eraserCenterY, eraserRadius)

        // Assert: DrawingElement 삭제 확인
        assertEquals(
            "DrawingElement should be erased when it intersects with eraser",
            0,
            testParagraph.elements.size
        )
    }

    /**
     * 지우개가 DrawingElement와 교차하지 않을 때, DrawingElement 유지 검증
     *
     * 시나리오:
     * - DrawingElement 1개 생성 (중심: 100000, 100000)
     * - 지우개로 교차하지 않는 위치 터치 (중심: 900000, 900000, 반경: 50000)
     * - DrawingElement 유지 확인
     */
    @Test
    fun `eraseDrawingElementsAt preserves non-intersecting DrawingElement`() = runTest {
        // Arrange: Stroke와 DrawingElement 생성
        val stroke = createStroke(
            points = listOf(
                StrokePoint(50000, 50000, 0.5f),
                StrokePoint(150000, 150000, 0.5f)
            )
        )
        val drawingElement = DrawingElement()
        drawingElement.addStroke(stroke)
        testParagraph.addElement(drawingElement)

        val eraserCenterX = 900000
        val eraserCenterY = 900000
        val eraserRadius = 50000

        // Act: 지우개 실행
        viewModel.eraseDrawingElementsAt(testParagraph.id, eraserCenterX, eraserCenterY, eraserRadius)

        // Assert: DrawingElement 유지 확인
        assertEquals(
            "DrawingElement should be preserved when it doesn't intersect with eraser",
            1,
            testParagraph.elements.size
        )
    }

    /**
     * 여러 DrawingElement 중 교차하는 것만 삭제 검증
     *
     * 시나리오:
     * - DrawingElement 3개 생성
     *   - elem1: 중심 100000 (교차하지 않음)
     *   - elem2: 중심 500000 (교차함)
     *   - elem3: 중심 900000 (교차하지 않음)
     * - 지우개로 500000 위치 터치
     * - elem2만 삭제 확인
     */
    @Test
    fun `eraseDrawingElementsAt deletes only intersecting elements`() = runTest {
        // Arrange: 3개 DrawingElement 생성
        val elem1 = DrawingElement()
        elem1.addStroke(createStroke(listOf(StrokePoint(50000, 50000, 0.5f))))

        val elem2 = DrawingElement()
        elem2.addStroke(createStroke(listOf(
            StrokePoint(450000, 450000, 0.5f),
            StrokePoint(550000, 550000, 0.5f)
        )))

        val elem3 = DrawingElement()
        elem3.addStroke(createStroke(listOf(StrokePoint(950000, 950000, 0.5f))))

        testParagraph.addElement(elem1)
        testParagraph.addElement(elem2)
        testParagraph.addElement(elem3)

        // Act: 지우개로 elem2와 교차하는 위치 터치
        viewModel.eraseDrawingElementsAt(testParagraph.id, 500000, 500000, 100000)

        // Assert: elem2만 삭제되고 elem1, elem3은 유지
        assertEquals("Should have 2 remaining elements", 2, testParagraph.elements.size)
        assertFalse("elem2 should be removed", testParagraph.elements.contains(elem2))
        assertTrue("elem1 should be preserved", testParagraph.elements.contains(elem1))
        assertTrue("elem3 should be preserved", testParagraph.elements.contains(elem3))
    }

    /**
     * 존재하지 않는 Paragraph ID로 호출 시, 예외 없이 처리 검증
     *
     * 시나리오:
     * - 존재하지 않는 Paragraph ID로 eraseDrawingElementsAt() 호출
     * - 예외 발생 없음 (정상 처리)
     */
    @Test
    fun `eraseDrawingElementsAt handles non-existent paragraph gracefully`() = runTest {
        // Arrange
        val nonExistentParagraphId = "non-existent-id"

        // Act & Assert: 예외 발생하지 않음
        try {
            viewModel.eraseDrawingElementsAt(nonExistentParagraphId, 500000, 500000, 100000)
        } catch (e: Exception) {
            fail("Should not throw exception for non-existent paragraph: ${e.message}")
        }
    }

    /**
     * 지우개 반경 음수 검증
     *
     * 시나리오:
     * - 음수 반경으로 eraseDrawingElementsAt() 호출
     * - IllegalArgumentException 발생 확인
     */
    @Test(expected = IllegalArgumentException::class)
    fun `eraseDrawingElementsAt throws for negative radius`() = runTest {
        // Act & Assert
        viewModel.eraseDrawingElementsAt(testParagraph.id, 500000, 500000, -100000)
    }

    /**
     * 지우개 반경 0 (점)으로 정확한 교차 감지 검증
     *
     * 시나리오:
     * - 매우 짧은 Stroke (2개 포인트, 거의 같은 위치)
     * - 반경 0으로 정확한 위치에서 지우개 사용
     * - 지우개 중심이 선분 위에 있을 때 삭제
     */
    @Test
    fun `eraseDrawingElementsAt with zero radius detects exact point intersection`() = runTest {
        // Arrange: 거의 같은 위치의 2개 포인트를 가진 Stroke
        val stroke = createStroke(
            points = listOf(
                StrokePoint(500000, 500000, 0.5f),
                StrokePoint(500001, 500001, 0.5f)  // 매우 가까운 점
            )
        )
        val drawingElement = DrawingElement()
        drawingElement.addStroke(stroke)
        testParagraph.addElement(drawingElement)

        // Act: 반경 0으로 정확한 위치 터치
        viewModel.eraseDrawingElementsAt(testParagraph.id, 500000, 500000, 0)

        // Assert: DrawingElement 삭제 확인
        assertEquals(
            "DrawingElement should be erased when eraser point exactly matches stroke point",
            0,
            testParagraph.elements.size
        )
    }

    // ========================================
    // 선분-원 교차 알고리즘 테스트
    // (Private 메서드를 간접적으로 테스트)
    // ========================================

    /**
     * 선분이 원을 통과하는 경우 교차 감지
     *
     * 기하학적 상황:
     * - 선분: (0, 500000) → (1000000, 500000) (수평선)
     * - 원: (500000, 500000), 반경 100000
     * - 결과: 선분이 원의 중심을 통과 → 교차
     */
    @Test
    fun `segment passes through circle center is detected as intersection`() = runTest {
        // Arrange: 원의 중심을 통과하는 수평선
        val stroke = createStroke(
            points = listOf(
                StrokePoint(0, 500000, 0.5f),
                StrokePoint(1000000, 500000, 0.5f)
            )
        )
        val drawingElement = DrawingElement()
        drawingElement.addStroke(stroke)
        testParagraph.addElement(drawingElement)

        // Act: 선분의 중심점에서 지우개 사용
        viewModel.eraseDrawingElementsAt(testParagraph.id, 500000, 500000, 100000)

        // Assert: 교차 감지되어 삭제됨
        assertEquals("Segment passing through circle should be erased", 0, testParagraph.elements.size)
    }

    /**
     * 선분 끝점이 원 내부인 경우 교차 감지
     *
     * 기하학적 상황:
     * - 선분: (450000, 500000) → (600000, 500000)
     * - 원: (500000, 500000), 반경 100000
     * - 결과: 선분의 일부가 원 내부 → 교차
     */
    @Test
    fun `segment with endpoint inside circle is detected as intersection`() = runTest {
        // Arrange: 끝점이 원 내부인 선분
        val stroke = createStroke(
            points = listOf(
                StrokePoint(450000, 500000, 0.5f),
                StrokePoint(550000, 500000, 0.5f)
            )
        )
        val drawingElement = DrawingElement()
        drawingElement.addStroke(stroke)
        testParagraph.addElement(drawingElement)

        // Act: 원의 중심에서 지우개 사용
        viewModel.eraseDrawingElementsAt(testParagraph.id, 500000, 500000, 100000)

        // Assert: 교차 감지되어 삭제됨
        assertEquals("Segment with endpoint inside circle should be erased", 0, testParagraph.elements.size)
    }

    /**
     * 선분이 원과 접하는 경우 교차 감지
     *
     * 기하학적 상황:
     * - 선분: (500000, 0) → (500000, 600000) (수직선)
     * - 원: (500000, 300000), 반경 100000
     * - 결과: 선분이 원과 접함 → 교차 (경계 포함)
     */
    @Test
    fun `segment tangent to circle is detected as intersection`() = runTest {
        // Arrange: 원과 접하는 수직선
        val stroke = createStroke(
            points = listOf(
                StrokePoint(500000, 0, 0.5f),
                StrokePoint(500000, 600000, 0.5f)
            )
        )
        val drawingElement = DrawingElement()
        drawingElement.addStroke(stroke)
        testParagraph.addElement(drawingElement)

        // Act: 선분과 접하는 원으로 지우개 사용
        viewModel.eraseDrawingElementsAt(testParagraph.id, 400000, 300000, 100000)

        // Assert: 교차 감지되어 삭제됨
        assertEquals("Segment tangent to circle should be erased", 0, testParagraph.elements.size)
    }

    /**
     * 선분이 원과 교차하지 않는 경우
     *
     * 기하학적 상황:
     * - 선분: (0, 0) → (100000, 100000)
     * - 원: (500000, 500000), 반경 50000
     * - 결과: 선분과 원이 완전히 분리 → 교차하지 않음
     */
    @Test
    fun `segment outside circle is not detected as intersection`() = runTest {
        // Arrange: 원과 떨어진 선분
        val stroke = createStroke(
            points = listOf(
                StrokePoint(0, 0, 0.5f),
                StrokePoint(100000, 100000, 0.5f)
            )
        )
        val drawingElement = DrawingElement()
        drawingElement.addStroke(stroke)
        testParagraph.addElement(drawingElement)

        // Act: 떨어진 위치에서 지우개 사용
        viewModel.eraseDrawingElementsAt(testParagraph.id, 500000, 500000, 50000)

        // Assert: 교차하지 않으므로 유지됨
        assertEquals(
            "Segment outside circle should not be erased",
            1,
            testParagraph.elements.size
        )
    }

    /**
     * 매우 짧은 Stroke (거의 점)이 원 내부인 경우 교차 감지
     *
     * 시나리오:
     * - Stroke: 2개 포인트가 거의 같은 위치 (500000, 500000) ~ (500010, 500010)
     * - 원: (500000, 500000), 반경 100000
     * - 결과: Stroke가 원 내부 → 교차
     */
    @Test
    fun `short stroke near point inside circle is detected as intersection`() = runTest {
        // Arrange: 거의 점인 Stroke
        val stroke = createStroke(
            points = listOf(
                StrokePoint(500000, 500000, 0.5f),
                StrokePoint(500010, 500010, 0.5f)  // 매우 가까운 점
            )
        )
        val drawingElement = DrawingElement()
        drawingElement.addStroke(stroke)
        testParagraph.addElement(drawingElement)

        // Act: 점을 포함하는 원으로 지우개 사용
        viewModel.eraseDrawingElementsAt(testParagraph.id, 500000, 500000, 100000)

        // Assert: 교차 감지되어 삭제됨
        assertEquals(
            "Short stroke near point inside circle should be erased",
            0,
            testParagraph.elements.size
        )
    }

    /**
     * 매우 짧은 Stroke가 원 밖인 경우 교차하지 않음
     *
     * 시나리오:
     * - Stroke: 2개 포인트가 거의 같은 위치 (100000, 100000) ~ (100010, 100010)
     * - 원: (500000, 500000), 반경 50000
     * - 결과: Stroke가 원 밖 → 교차하지 않음
     */
    @Test
    fun `short stroke near point outside circle is not detected as intersection`() = runTest {
        // Arrange: 거의 점인 Stroke
        val stroke = createStroke(
            points = listOf(
                StrokePoint(100000, 100000, 0.5f),
                StrokePoint(100010, 100010, 0.5f)  // 매우 가까운 점
            )
        )
        val drawingElement = DrawingElement()
        drawingElement.addStroke(stroke)
        testParagraph.addElement(drawingElement)

        // Act: 점을 포함하지 않는 원으로 지우개 사용
        viewModel.eraseDrawingElementsAt(testParagraph.id, 500000, 500000, 50000)

        // Assert: 교차하지 않으므로 유지됨
        assertEquals(
            "Short stroke near point outside circle should not be erased",
            1,
            testParagraph.elements.size
        )
    }

    /**
     * 여러 Stroke를 가진 DrawingElement에서 하나의 Stroke만 교차하는 경우
     *
     * 시나리오:
     * - DrawingElement: 2개 Stroke
     *   - stroke1: (100000, 100000) → (200000, 200000) (교차하지 않음)
     *   - stroke2: (450000, 450000) → (550000, 550000) (교차함)
     * - 원: (500000, 500000), 반경 100000
     * - 결과: 하나의 Stroke만 교차해도 DrawingElement 전체 삭제
     */
    @Test
    fun `DrawingElement with multiple strokes is erased if any stroke intersects`() = runTest {
        // Arrange: 2개 Stroke를 가진 DrawingElement
        val stroke1 = createStroke(
            points = listOf(
                StrokePoint(100000, 100000, 0.5f),
                StrokePoint(200000, 200000, 0.5f)
            )
        )
        val stroke2 = createStroke(
            points = listOf(
                StrokePoint(450000, 450000, 0.5f),
                StrokePoint(550000, 550000, 0.5f)
            )
        )
        val drawingElement = DrawingElement()
        drawingElement.addStroke(stroke1)
        drawingElement.addStroke(stroke2)
        testParagraph.addElement(drawingElement)

        // Act: stroke2와 교차하는 원으로 지우개 사용
        viewModel.eraseDrawingElementsAt(testParagraph.id, 500000, 500000, 100000)

        // Assert: 전체 DrawingElement 삭제됨
        assertEquals(
            "DrawingElement should be erased if any stroke intersects",
            0,
            testParagraph.elements.size
        )
    }

    /**
     * 빈 Paragraph에 대한 지우개 사용
     *
     * 시나리오:
     * - 빈 Paragraph에 eraseDrawingElementsAt() 호출
     * - 예외 없이 정상 처리
     */
    @Test
    fun `eraseDrawingElementsAt on empty paragraph is handled gracefully`() = runTest {
        // Act & Assert: 예외 발생하지 않음
        try {
            viewModel.eraseDrawingElementsAt(testParagraph.id, 500000, 500000, 100000)
        } catch (e: Exception) {
            fail("Should not throw exception for empty paragraph: ${e.message}")
        }

        // Assert: Paragraph는 여전히 비어있음
        assertEquals("Paragraph should remain empty", 0, testParagraph.elements.size)
    }

    // ========================================
    // 헬퍼 메서드
    // ========================================

    /**
     * Stroke 생성 (실제 객체)
     *
     * @param points 스트로크의 포인트 리스트
     * @return Stroke 객체
     */
    private fun createStroke(points: List<StrokePoint>): Stroke {
        val stroke = Stroke(
            id = java.util.UUID.randomUUID().toString(),
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 2.0f,
            timestamp = System.currentTimeMillis()
        )
        for (point in points) {
            stroke.addPoint(point)
        }
        return stroke
    }
}
