package com.starpiece.docunote.domain.handwriting

import android.view.MotionEvent
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.model.RectEMU

/**
 * 손글씨 모듈 통합 테스트 유틸리티 — v2 Page-First Domain Model 정합.
 *
 * # DOCUNOTE-178 Stage 1 — helper UPDATE 재설계 (UDQ-11 = A)
 *
 * v1 Stroke (단독 클래스) 는 v2 에서 폐기되었으며 [StrokeElement] 의 `points: List<StrokePoint>`
 * inline 으로 흡수되었습니다 (D4 결정). 본 helper 는 [StrokeElement] 와 [StrokePoint] 만으로
 * 손글씨 fixture 를 만듭니다.
 *
 * ## v1 → v2 매핑 (Planning §5)
 *
 * | v1 helper | v2 helper |
 * |-----------|-----------|
 * | `createTestStroke(startX, startY, pointCount, penType): Stroke` | `createTestStrokeElement(...): StrokeElement` — v2 신설 |
 * | `createStrokeSequence(count, pointsPerStroke): List<Stroke>` | `createTestStrokeElementSequence(count, pointsPerStroke): List<StrokeElement>` |
 * | `strokesAreSimilar(s1, s2, tolerance)` | `strokeElementsAreSimilar(s1, s2, tolerance)` — 동등 시그니처 (D4 정합) |
 * | (없음) | `createStrokePointSequence(count, startX, startY): List<StrokePoint>` — 점 sequence 만 (Stroke 클래스 우회) |
 * | `createMotionEvent(...)` / `createMotionEventWithHistory(...)` | 유지 — Android MotionEvent 영역 (v2 무관) |
 * | `pixelsToEMU` / `emuToPixels` | 유지 — 좌표 변환 (v2 무관) |
 *
 * @see com.starpiece.docunote.domain.handwriting.HandwritingTestFixtures
 * @see StrokeElement
 * @see StrokePoint
 */
object HandwritingTestUtils {

    /**
     * 테스트용 MotionEvent 생성
     *
     * @param action MotionEvent 액션 (ACTION_DOWN, ACTION_MOVE, ACTION_UP 등)
     * @param x 화면 X 좌표 (픽셀)
     * @param y 화면 Y 좌표 (픽셀)
     * @param pressure 필압 (0.0 ~ 1.0)
     * @param toolType 입력 도구 타입 (TOOL_TYPE_STYLUS, TOOL_TYPE_FINGER 등)
     * @param pointerCount 포인터 개수 (멀티터치 시뮬레이션)
     * @return MotionEvent 객체
     */
    fun createMotionEvent(
        action: Int,
        x: Float,
        y: Float,
        pressure: Float = 1.0f,
        toolType: Int = MotionEvent.TOOL_TYPE_STYLUS,
        pointerCount: Int = 1
    ): MotionEvent {
        val downTime = System.currentTimeMillis()
        val eventTime = downTime

        val properties = Array(pointerCount) { MotionEvent.PointerProperties() }
        properties[0].apply {
            id = 0
            this.toolType = toolType
        }

        val coords = Array(pointerCount) { MotionEvent.PointerCoords() }
        coords[0].apply {
            this.x = x
            this.y = y
            this.pressure = pressure
        }

        // Use the correct obtain() overload that accepts PointerProperties and PointerCoords
        // This ensures toolType is properly set (previous version used a simpler obtain() that doesn't support toolType)
        return MotionEvent.obtain(
            downTime,
            eventTime,
            action,
            pointerCount,
            properties,
            coords,
            0,  // metaState
            0,  // buttonState
            1.0f,  // xPrecision
            1.0f,  // yPrecision
            0,  // deviceId
            0,  // edgeFlags
            0,  // source
            0   // flags
        )
    }

    /**
     * 히스토리 포인트를 포함한 MotionEvent 생성 (배치된 이벤트)
     *
     * @param action MotionEvent 액션
     * @param points 포인트 리스트 (x, y, pressure)
     * @return MotionEvent 객체
     */
    fun createMotionEventWithHistory(
        action: Int,
        points: List<Triple<Float, Float, Float>>
    ): MotionEvent {
        require(points.isNotEmpty()) { "Points must not be empty" }

        val downTime = System.currentTimeMillis()
        val firstPoint = points.first()

        val properties = Array(1) { MotionEvent.PointerProperties() }
        properties[0].apply {
            id = 0
            toolType = MotionEvent.TOOL_TYPE_STYLUS
        }

        val coords = Array(1) { MotionEvent.PointerCoords() }
        coords[0].apply {
            x = firstPoint.first
            y = firstPoint.second
            pressure = firstPoint.third
        }

        // Use the correct obtain() overload that accepts PointerProperties and PointerCoords
        val event = MotionEvent.obtain(
            downTime,
            downTime,
            action,
            1,  // pointerCount
            properties,
            coords,
            0,  // metaState
            0,  // buttonState
            1.0f,  // xPrecision
            1.0f,  // yPrecision
            0,  // deviceId
            0,  // edgeFlags
            0,  // source
            0   // flags
        )

        // 히스토리 포인트 추가
        for (i in 1 until points.size) {
            val point = points[i]
            coords[0].apply {
                x = point.first
                y = point.second
                pressure = point.third
            }
            event.addBatch(downTime + i, coords, 0)
        }

        return event
    }

    /**
     * EMU 좌표 변환 헬퍼
     *
     * @param pixels 픽셀 값
     * @param dpi DPI (dots per inch)
     * @return EMU 값
     */
    fun pixelsToEMU(pixels: Float, dpi: Float): Int {
        return (pixels * 914400 / dpi).toInt()
    }

    /**
     * EMU 좌표를 픽셀로 변환
     *
     * @param emu EMU 값
     * @param dpi DPI (dots per inch)
     * @return 픽셀 값
     */
    fun emuToPixels(emu: Int, dpi: Float): Float {
        return emu * dpi / 914400f
    }

    // ========================================================================
    // v2 신설 — StrokePoint sequence (Stroke 클래스 우회)
    // ========================================================================

    /**
     * 테스트용 [StrokePoint] sequence 생성 — v2 신설.
     *
     * Stroke 단독 클래스는 v2 에서 폐기되었으므로 (D4 결정) [StrokePoint] 만 생성합니다.
     * 호출 측은 본 sequence 를 [StrokeElement.points] inline 필드에 직접 주입합니다.
     *
     * 좌표는 단조 증가 (i 마다 +100,000 EMU) 로 invariant I-PE1 자연 만족 (bounds.width / height > 0).
     *
     * @param pointCount 생성할 점 개수 (>= 2)
     * @param startX 시작 X 좌표 (EMU)
     * @param startY 시작 Y 좌표 (EMU)
     * @return [StrokePoint] 리스트 (EMU 좌표 + 필압 + timestamp)
     */
    fun createStrokePointSequence(
        pointCount: Int,
        startX: Int = 1_000_000,
        startY: Int = 2_000_000
    ): List<StrokePoint> {
        require(pointCount >= 2) { "pointCount must be >= 2: $pointCount" }
        val baseTimestamp = System.currentTimeMillis()
        return (0 until pointCount).map { i ->
            StrokePoint(
                x = startX + i * 100_000,
                y = startY + i * 100_000,
                pressure = 0.8f + (i % 3) * 0.05f,
                timestamp = baseTimestamp + i
            )
        }
    }

    /**
     * 테스트용 [StrokeElement] 생성 — v2 신설 (Stroke 클래스 폐기 정합, D4).
     *
     * 단일 [StrokeElement] 는 단일 점 sequence 를 inline 으로 보유합니다 (v1 Stroke 의 1:1 대응).
     * 호출 측이 다중 stroke 가 필요하면 [createTestStrokeElementSequence] 또는 [StrokeElement] 를
     * 여러 개 만들어 [com.starpiece.docunote.domain.document.model.PermanentPage.overlays] 에 추가.
     *
     * @param startX 시작 X 좌표 (EMU)
     * @param startY 시작 Y 좌표 (EMU)
     * @param pointCount 점 개수 (>= 2)
     * @param penType 펜 타입 (default [PenType.PEN])
     * @param color ARGB Int (default 검정)
     * @param baseWidth 기본 굵기 Points (default 2.0)
     * @return 단일 [StrokeElement] (PageElement sealed 자식 1/3)
     */
    fun createTestStrokeElement(
        startX: Int,
        startY: Int,
        pointCount: Int,
        penType: PenType = PenType.PEN,
        color: Int = 0xFF000000.toInt(),
        baseWidth: Float = 2.0f
    ): StrokeElement {
        val points = createStrokePointSequence(pointCount = pointCount, startX = startX, startY = startY)
        val xs = points.map { it.x }
        val ys = points.map { it.y }
        // NOTE: StrokePoint.x/y(Int) → RectEMU(Long) cascade로 .toLong() 변환 (164 영역에서 자연 해소).
        return StrokeElement(
            id = ElementId.generate(),
            bounds = RectEMU(
                left = xs.min().toLong(),
                top = ys.min().toLong(),
                right = (xs.max() + 1).toLong(),   // I-PE1: width > 0 보장 (단조 증가이므로 +1 충분)
                bottom = (ys.max() + 1).toLong()
            ),
            zOrder = 0,
            penType = penType,
            color = color,
            baseWidth = baseWidth,
            points = points
        )
    }

    /**
     * 테스트용 [StrokeElement] sequence 생성 — v2 신설.
     *
     * v1 의 `createStrokeSequence(count, pointsPerStroke): List<Stroke>` 의 v2 대체. 각 element
     * 는 독립된 시작 좌표를 가집니다 (i * 500,000 EMU stride).
     *
     * @param count 생성할 [StrokeElement] 개수
     * @param pointsPerStroke 각 element 의 점 개수 (>= 2)
     * @return [StrokeElement] 리스트 (overlays 에 통째로 추가 가능)
     */
    fun createTestStrokeElementSequence(
        count: Int,
        pointsPerStroke: Int = 5
    ): List<StrokeElement> {
        return (0 until count).map { i ->
            createTestStrokeElement(
                startX = 1_000_000 + i * 500_000,
                startY = 2_000_000 + i * 500_000,
                pointCount = pointsPerStroke
            )
        }
    }

    /**
     * [StrokeElement] 유사성 검증 헬퍼 — v2 정합 시그니처 (Stroke → StrokeElement rename).
     *
     * 두 [StrokeElement] 가 거의 동일한지 검증합니다 (좌표 오차 허용).
     *
     * @param stroke1 첫 번째 [StrokeElement]
     * @param stroke2 두 번째 [StrokeElement]
     * @param tolerance EMU 좌표 오차 허용 범위
     * @return 유사한지 여부
     */
    fun strokeElementsAreSimilar(
        stroke1: StrokeElement,
        stroke2: StrokeElement,
        tolerance: Int = 100
    ): Boolean {
        if (stroke1.points.size != stroke2.points.size) return false
        if (stroke1.penType != stroke2.penType) return false
        if (stroke1.color != stroke2.color) return false

        for (i in stroke1.points.indices) {
            val p1 = stroke1.points[i]
            val p2 = stroke2.points[i]

            if (kotlin.math.abs(p1.x - p2.x) > tolerance) return false
            if (kotlin.math.abs(p1.y - p2.y) > tolerance) return false
            if (kotlin.math.abs(p1.pressure - p2.pressure) > 0.01f) return false
        }

        return true
    }
}
