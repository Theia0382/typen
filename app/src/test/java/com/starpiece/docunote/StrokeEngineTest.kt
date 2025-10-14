package com.starpiece.docunote.domain.handwriting

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * StrokeEngine 단위 테스트
 *
 * P0 Critical 테스트:
 * - 스트로크 생성/수정/삭제 정확성
 * - 상태 관리 (isDrawing 플래그)
 * - 예외 처리 (IllegalStateException, require)
 * - Paragraph 통합 (DrawingElement 추가)
 *
 * 테스트 패턴:
 * - Real 객체 사용 (Document, Paragraph, Section)
 * - 상태 기반 테스트 (startStroke → continueStroke → endStroke)
 * - 예외 발생 시나리오 검증
 */
class StrokeEngineTest {

    private lateinit var document: Document
    private lateinit var strokeEngine: StrokeEngine
    private lateinit var testParagraph: Paragraph
    private lateinit var testSection: Section

    @Before
    fun setup() {
        // Real Document 구조 생성
        document = Document()
        testSection = Section()
        testParagraph = Paragraph()

        testSection.addParagraph(testParagraph)
        document.addSection(testSection)

        // StrokeEngine 생성
        strokeEngine = StrokeEngineImpl(document)
    }

    // ========================================
    // startStroke 테스트 (3개)
    // ========================================

    @Test
    fun `startStroke creates new stroke with initial point`() {
        // Arrange
        val x = 914400  // 1 inch EMU
        val y = 914400
        val pressure = 0.5f

        // Act
        strokeEngine.startStroke(x, y, pressure, testParagraph)

        // Assert
        val currentStroke = strokeEngine.getCurrentStroke()
        assertNotNull("Current stroke should not be null after startStroke", currentStroke)
        assertEquals("Stroke should have 1 initial point", 1, currentStroke!!.getPointCount())
        assertEquals("First point X should match", x, currentStroke.points[0].x)
        assertEquals("First point Y should match", y, currentStroke.points[0].y)
        assertEquals("First point pressure should match", pressure, currentStroke.points[0].pressure, 0.001f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `startStroke throws when paragraph not in document`() {
        // Arrange
        val orphanParagraph = Paragraph()  // Document에 속하지 않는 Paragraph

        // Act & Assert
        strokeEngine.startStroke(100, 100, 0.5f, orphanParagraph)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `startStroke throws when already drawing`() {
        // Arrange
        strokeEngine.startStroke(100, 100, 0.5f, testParagraph)

        // Act & Assert: 이미 그리는 중인데 또 startStroke 호출
        strokeEngine.startStroke(200, 200, 0.5f, testParagraph)
    }

    // ========================================
    // continueStroke 테스트 (2개)
    // ========================================

    @Test
    fun `continueStroke adds points to current stroke`() {
        // Arrange
        strokeEngine.startStroke(100, 100, 0.5f, testParagraph)

        // Act: 포인트 3개 추가
        strokeEngine.continueStroke(200, 200, 0.6f)
        strokeEngine.continueStroke(300, 300, 0.7f)
        strokeEngine.continueStroke(400, 400, 0.8f)

        // Assert
        val currentStroke = strokeEngine.getCurrentStroke()
        assertNotNull("Current stroke should exist", currentStroke)
        assertEquals("Stroke should have 4 points (1 start + 3 continue)", 4, currentStroke!!.getPointCount())

        // 각 포인트 검증
        assertEquals(100, currentStroke.points[0].x)
        assertEquals(200, currentStroke.points[1].x)
        assertEquals(300, currentStroke.points[2].x)
        assertEquals(400, currentStroke.points[3].x)

        assertEquals(0.5f, currentStroke.points[0].pressure, 0.001f)
        assertEquals(0.6f, currentStroke.points[1].pressure, 0.001f)
        assertEquals(0.7f, currentStroke.points[2].pressure, 0.001f)
        assertEquals(0.8f, currentStroke.points[3].pressure, 0.001f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `continueStroke throws when no stroke in progress`() {
        // Arrange: startStroke 호출 없음

        // Act & Assert
        strokeEngine.continueStroke(200, 200, 0.5f)
    }

    // ========================================
    // endStroke 테스트 (2개)
    // ========================================

    @Test
    fun `endStroke returns valid stroke and adds to paragraph`() {
        // Arrange
        strokeEngine.startStroke(100, 100, 0.5f, testParagraph)
        strokeEngine.continueStroke(200, 200, 0.6f)
        strokeEngine.continueStroke(300, 300, 0.7f)

        val initialElementCount = testParagraph.elements.size

        // Act
        val finishedStroke = strokeEngine.endStroke()

        // Assert
        assertNotNull("Finished stroke should not be null", finishedStroke)
        assertEquals("Finished stroke should have 3 points", 3, finishedStroke.getPointCount())
        assertTrue("Finished stroke should be valid", finishedStroke.validate())

        // Paragraph에 DrawingElement가 추가되었는지 확인
        assertEquals(
            "Paragraph should have one more element after endStroke",
            initialElementCount + 1,
            testParagraph.elements.size
        )

        // getCurrentStroke()는 null이어야 함 (스트로크 종료)
        assertNull("Current stroke should be null after endStroke", strokeEngine.getCurrentStroke())
    }

    @Test(expected = IllegalStateException::class)
    fun `endStroke throws when stroke has less than 2 points`() {
        // Arrange: 포인트 1개만 있는 스트로크
        strokeEngine.startStroke(100, 100, 0.5f, testParagraph)
        // continueStroke 호출 없음

        // Act & Assert: 유효하지 않은 스트로크이므로 예외 발생
        strokeEngine.endStroke()
    }

    // ========================================
    // cancelStroke 테스트 (1개)
    // ========================================

    @Test
    fun `cancelStroke clears current stroke without saving`() {
        // Arrange
        strokeEngine.startStroke(100, 100, 0.5f, testParagraph)
        strokeEngine.continueStroke(200, 200, 0.6f)

        val initialElementCount = testParagraph.elements.size

        // Act
        strokeEngine.cancelStroke()

        // Assert
        assertNull("Current stroke should be null after cancelStroke", strokeEngine.getCurrentStroke())
        assertEquals(
            "Paragraph element count should not change after cancelStroke",
            initialElementCount,
            testParagraph.elements.size
        )
    }

    // ========================================
    // setPenConfig 테스트 (1개)
    // ========================================

    @Test
    fun `setPenConfig validates config before applying`() {
        // Arrange
        val validConfig = PenConfig.pressurePen(color = 0xFFFF0000.toInt())

        // Act
        strokeEngine.setPenConfig(validConfig)

        // Assert
        val currentConfig = strokeEngine.getPenConfig()
        assertEquals("Pen type should be PRESSURE_PEN", PenType.PRESSURE_PEN, currentConfig.penType)
        assertEquals("Pen color should be red", 0xFFFF0000.toInt(), currentConfig.color)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `setPenConfig throws when config is invalid`() {
        // Arrange: 유효하지 않은 PenConfig (baseWidth <= 0)
        val invalidConfig = PenConfig(
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = -1.0f,  // Invalid
            minWidth = 1.0f,
            maxWidth = 4.0f,
            alpha = 255
        )

        // Act & Assert
        strokeEngine.setPenConfig(invalidConfig)
    }

    // ========================================
    // 통합 시나리오 테스트 (1개)
    // ========================================

    @Test
    fun `full stroke lifecycle - start, continue, end`() {
        // Arrange
        val config = PenConfig.highlighter(color = 0xFFFFFF00.toInt())
        strokeEngine.setPenConfig(config)

        // Act: 스트로크 그리기
        strokeEngine.startStroke(100, 100, 0.5f, testParagraph)
        strokeEngine.continueStroke(150, 120, 0.6f)
        strokeEngine.continueStroke(200, 140, 0.7f)
        strokeEngine.continueStroke(250, 160, 0.8f)
        strokeEngine.continueStroke(300, 180, 0.9f)
        val finishedStroke = strokeEngine.endStroke()

        // Assert
        assertEquals("Stroke should have 5 points", 5, finishedStroke.getPointCount())
        assertEquals("Stroke pen type should be HIGHLIGHTER", PenType.HIGHLIGHTER, finishedStroke.penType)
        assertEquals("Stroke color should be yellow", 0xFFFFFF00.toInt(), finishedStroke.color)
        assertTrue("Stroke should be valid", finishedStroke.validate())

        val avgPressure = finishedStroke.getAveragePressure()
        assertTrue("Average pressure should be around 0.7", avgPressure in 0.6f..0.8f)

        // 새 스트로크 시작 가능
        strokeEngine.startStroke(400, 200, 0.5f, testParagraph)
        assertNotNull("Should be able to start new stroke", strokeEngine.getCurrentStroke())
    }
}
