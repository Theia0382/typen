package com.starpiece.docunote.domain.handwriting

import android.view.MotionEvent
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.createMockTextMeasurement
import com.starpiece.docunote.domain.document.model.DrawingElement
import com.starpiece.docunote.domain.layout.PositionCalculatorImpl
import com.starpiece.docunote.presentation.viewmodel.RenderingViewModel
import com.starpiece.docunote.presentation.input.HandwritingInputHandler
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 손글씨 입력 파이프라인 통합 테스트
 *
 * 사용자 터치 입력부터 Document 추가까지 전체 파이프라인을 검증합니다.
 *
 * 테스트 시나리오:
 * 1. 정상 스트로크 입력 전체 흐름 (DOWN → MOVE → UP)
 * 2. 화면 좌표 → EMU 변환 정확도
 * 3. 필압 감지 및 처리
 * 4. 멀티터치 감지 및 취소
 * 5. 히스토리 포인트 처리
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])  // Android 12 (API 31)
class HandwritingInputPipelineTest : BaseTest() {

    private lateinit var renderingViewModel: RenderingViewModel

    @Before
    fun setup() {
        // Mock RenderingViewModel (relaxed = true: 모든 메서드 호출 허용)
        renderingViewModel = mockk(relaxed = true)
    }

    /**
     * 테스트 1.1: 정상 스트로크 입력 전체 흐름
     *
     * Given: 모든 컴포넌트 초기화
     * When: ACTION_DOWN → MOVE → MOVE → UP
     * Then: Document에 DrawingElement 추가, renderingViewModel.triggerRender() 호출
     */
    @Test
    fun `complete handwriting input flow should work correctly`() {
        // Given: 모든 컴포넌트 초기화
        val document = HandwritingTestFixtures.createEmptyDocument()
        val paragraph = document.sections[0].paragraphs[0]

        val textMeasurement = createMockTextMeasurement()
        val positionCalculator = PositionCalculatorImpl(document, HandwritingTestFixtures.DEFAULT_SCREEN_DENSITY, textMeasurement, mockk(relaxUnitFun = true))
        val strokeEngine = StrokeEngineImpl(document)
        val inputHandler = HandwritingInputHandler(renderingViewModel, strokeEngine, positionCalculator)

        // When: ACTION_DOWN → MOVE → MOVE → UP
        val downEvent = HandwritingTestUtils.createMotionEvent(
            action = MotionEvent.ACTION_DOWN,
            x = 100f, y = 200f,
            pressure = 0.8f,
            toolType = MotionEvent.TOOL_TYPE_STYLUS
        )
        val moveEvent1 = HandwritingTestUtils.createMotionEvent(
            action = MotionEvent.ACTION_MOVE,
            x = 150f, y = 250f,
            pressure = 0.9f
        )
        val moveEvent2 = HandwritingTestUtils.createMotionEvent(
            action = MotionEvent.ACTION_MOVE,
            x = 200f, y = 300f,
            pressure = 0.85f
        )
        val upEvent = HandwritingTestUtils.createMotionEvent(
            action = MotionEvent.ACTION_UP,
            x = 200f, y = 300f,
            pressure = 0.8f
        )

        inputHandler.onTouchEvent(downEvent)
        inputHandler.onTouchEvent(moveEvent1)
        inputHandler.onTouchEvent(moveEvent2)
        inputHandler.onTouchEvent(upEvent)

        // Then: Document에 DrawingElement 추가 확인
        // Note: Paragraph starts with 1 empty Run, so after adding DrawingElement we have 2 elements
        assertEquals(2, paragraph.elements.size)
        assertTrue("Second element should be DrawingElement", paragraph.elements[1] is DrawingElement)

        val drawing = paragraph.elements[1] as DrawingElement
        assertEquals(1, drawing.getStrokeCount())
        assertEquals(4, drawing.strokes[0].getPointCount())  // DOWN + MOVE*2 + UP

        // Then: renderingViewModel.triggerRender() 호출 확인 (MOVE*2 + UP = 최소 3회)
        verify(atLeast = 3) { renderingViewModel.triggerRender() }

        // 정리
        downEvent.recycle()
        moveEvent1.recycle()
        moveEvent2.recycle()
        upEvent.recycle()
    }

    /**
     * 테스트 1.2: 좌표 변환 정확도 검증
     *
     * Given: 알려진 DPI와 화면 밀도
     * When: 화면 좌표 (100px, 200px) 터치
     * Then: EMU 좌표 변환 정확도 검증 (±100 EMU 오차 허용)
     */
    @Test
    fun `screen coordinates should convert to EMU correctly`() {
        // Given: 알려진 DPI와 화면 크기
        val document = HandwritingTestFixtures.createEmptyDocument()
        val screenDensity = 2.5f  // 160 DPI * 2.5 = 400 DPI
        val textMeasurement = createMockTextMeasurement()
        val positionCalculator = PositionCalculatorImpl(document, screenDensity, textMeasurement, mockk(relaxUnitFun = true))

        val strokeEngine = StrokeEngineImpl(document)
        val inputHandler = HandwritingInputHandler(renderingViewModel, strokeEngine, positionCalculator)

        // When: 화면 좌표 (100px, 200px) 터치
        val screenX = 100f
        val screenY = 200f
        val event = HandwritingTestUtils.createMotionEvent(
            action = MotionEvent.ACTION_DOWN,
            x = screenX,
            y = screenY,
            pressure = 0.8f
        )

        inputHandler.onTouchEvent(event)

        // Then: EMU 좌표 변환 확인
        val stroke = strokeEngine.getCurrentStroke()
        assertNotNull("Current stroke should not be null", stroke)

        val firstPoint = stroke!!.points[0]

        // EMU = Pixel * 914400 / DPI
        // 100px * 914400 / 400 = 228,600 EMU
        val expectedX_EMU = HandwritingTestUtils.pixelsToEMU(screenX, 160 * screenDensity)
        val expectedY_EMU = HandwritingTestUtils.pixelsToEMU(screenY, 160 * screenDensity)

        val deltaX = kotlin.math.abs(expectedX_EMU - firstPoint.x)
        val deltaY = kotlin.math.abs(expectedY_EMU - firstPoint.y)

        assertTrue("X coordinate should be within ±100 EMU (delta: $deltaX)", deltaX <= 100)
        assertTrue("Y coordinate should be within ±100 EMU (delta: $deltaY)", deltaY <= 100)

        // 정리
        event.recycle()
    }

    /**
     * 테스트 1.3: 필압 감지 및 처리 검증
     *
     * Given: StrokeEngine 초기화
     * When: 다양한 필압으로 입력 (0.3 → 0.9 → 0.5)
     * Then: 필압 값 정확도 검증
     */
    @Test
    fun `stylus pressure should be captured correctly`() {
        // Given
        val document = HandwritingTestFixtures.createEmptyDocument()
        val strokeEngine = StrokeEngineImpl(document)
        val textMeasurement = createMockTextMeasurement()
        val positionCalculator = PositionCalculatorImpl(document, 2.5f, textMeasurement, mockk(relaxUnitFun = true))
        val inputHandler = HandwritingInputHandler(renderingViewModel, strokeEngine, positionCalculator)

        // When: 다양한 필압으로 입력
        val downEvent = HandwritingTestUtils.createMotionEvent(
            action = MotionEvent.ACTION_DOWN,
            x = 100f, y = 100f,
            pressure = 0.3f,
            toolType = MotionEvent.TOOL_TYPE_STYLUS
        )
        val moveEvent = HandwritingTestUtils.createMotionEvent(
            action = MotionEvent.ACTION_MOVE,
            x = 150f, y = 150f,
            pressure = 0.9f
        )
        val upEvent = HandwritingTestUtils.createMotionEvent(
            action = MotionEvent.ACTION_UP,
            x = 200f, y = 200f,
            pressure = 0.5f
        )

        inputHandler.onTouchEvent(downEvent)
        inputHandler.onTouchEvent(moveEvent)
        inputHandler.onTouchEvent(upEvent)

        // Then: 필압 값 검증
        val stroke = strokeEngine.getCurrentStroke()
        assertNull("Stroke should be finished (getCurrentStroke returns null)", stroke)

        val paragraph = document.sections[0].paragraphs[0]
        // Note: Paragraph starts with 1 empty Run, DrawingElement is at index 1
        val drawing = paragraph.elements[1] as DrawingElement
        val finishedStroke = drawing.strokes[0]

        assertEquals(3, finishedStroke.getPointCount())
        assertEquals(0.3f, finishedStroke.points[0].pressure, 0.01f)
        assertEquals(0.9f, finishedStroke.points[1].pressure, 0.01f)
        assertEquals(0.5f, finishedStroke.points[2].pressure, 0.01f)

        // 정리
        downEvent.recycle()
        moveEvent.recycle()
        upEvent.recycle()
    }

    /**
     * 테스트 1.4: 멀티터치 감지 및 취소 검증
     *
     * Given: StrokeEngine 초기화
     * When: 단일 터치 시작 → 멀티터치 감지
     * Then: 스트로크 자동 취소, Document에 추가되지 않음
     */
    @Test
    fun `multi touch should cancel current stroke`() {
        // Given
        val document = HandwritingTestFixtures.createEmptyDocument()
        val strokeEngine = StrokeEngineImpl(document)
        val textMeasurement = createMockTextMeasurement()
        val positionCalculator = PositionCalculatorImpl(document, 2.5f, textMeasurement, mockk(relaxUnitFun = true))
        val inputHandler = HandwritingInputHandler(renderingViewModel, strokeEngine, positionCalculator)

        // When: 단일 터치 시작
        val downEvent = HandwritingTestUtils.createMotionEvent(
            action = MotionEvent.ACTION_DOWN,
            x = 100f, y = 100f,
            pressure = 0.8f
        )
        inputHandler.onTouchEvent(downEvent)

        assertNotNull("Stroke should be started", strokeEngine.getCurrentStroke())

        // When: 멀티터치 감지 (pointerCount > 1)
        val multiTouchEvent = HandwritingTestUtils.createMotionEvent(
            action = MotionEvent.ACTION_MOVE,
            x = 150f, y = 150f,
            pressure = 0.8f,
            pointerCount = 2  // 멀티터치
        )
        inputHandler.onTouchEvent(multiTouchEvent)

        // Then: 스트로크 취소됨
        assertNull("Stroke should be cancelled", strokeEngine.getCurrentStroke())
        // Note: Paragraph starts with 1 empty Run, and no DrawingElement should be added after cancellation
        assertEquals("Only the initial empty Run should remain", 1, document.sections[0].paragraphs[0].elements.size)

        // 정리
        downEvent.recycle()
        multiTouchEvent.recycle()
    }

    /**
     * 테스트 1.5: 히스토리 포인트 처리 검증
     *
     * Given: StrokeEngine 초기화
     * When: 히스토리 포인트를 포함한 MotionEvent 처리
     * Then: 모든 히스토리 포인트가 스트로크에 추가됨
     */
    @Test
    fun `history points should be processed correctly`() {
        // Given
        val document = HandwritingTestFixtures.createEmptyDocument()
        val strokeEngine = StrokeEngineImpl(document)
        val textMeasurement = createMockTextMeasurement()
        val positionCalculator = PositionCalculatorImpl(document, 2.5f, textMeasurement, mockk(relaxUnitFun = true))
        val inputHandler = HandwritingInputHandler(renderingViewModel, strokeEngine, positionCalculator)

        // When: ACTION_DOWN
        val downEvent = HandwritingTestUtils.createMotionEvent(
            action = MotionEvent.ACTION_DOWN,
            x = 100f, y = 100f,
            pressure = 0.8f
        )
        inputHandler.onTouchEvent(downEvent)

        // When: 히스토리 포인트를 포함한 ACTION_MOVE
        val moveEventWithHistory = HandwritingTestUtils.createMotionEventWithHistory(
            action = MotionEvent.ACTION_MOVE,
            points = listOf(
                Triple(150f, 150f, 0.9f),
                Triple(200f, 200f, 0.85f),
                Triple(250f, 250f, 0.9f)
            )
        )
        inputHandler.onTouchEvent(moveEventWithHistory)

        // When: ACTION_UP
        val upEvent = HandwritingTestUtils.createMotionEvent(
            action = MotionEvent.ACTION_UP,
            x = 300f, y = 300f,
            pressure = 0.8f
        )
        inputHandler.onTouchEvent(upEvent)

        // Then: 히스토리 포인트가 모두 스트로크에 추가됨
        val paragraph = document.sections[0].paragraphs[0]
        // Note: Paragraph starts with 1 empty Run, DrawingElement is at index 1
        val drawing = paragraph.elements[1] as DrawingElement
        val stroke = drawing.strokes[0]

        // DOWN(1) + MOVE_HISTORY(3) + UP(1) = 5 포인트
        assertEquals("All history points should be processed", 5, stroke.getPointCount())

        // 정리
        downEvent.recycle()
        moveEventWithHistory.recycle()
        upEvent.recycle()
    }
}
