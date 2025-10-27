package com.starpiece.docunote.domain.handwriting

import android.view.MotionEvent
import java.util.UUID

/**
 * 손글씨 모듈 통합 테스트 유틸리티
 *
 * MotionEvent 생성, 테스트 데이터 생성 등의 헬퍼 함수를 제공합니다.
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

    /**
     * 테스트용 스트로크 생성
     *
     * @param startX 시작 X 좌표 (EMU)
     * @param startY 시작 Y 좌표 (EMU)
     * @param pointCount 포인트 개수
     * @param penType 펜 타입
     * @return Stroke 객체
     */
    fun createTestStroke(
        startX: Int,
        startY: Int,
        pointCount: Int,
        penType: com.starpiece.docunote.domain.handwriting.model.PenType =
            com.starpiece.docunote.domain.handwriting.model.PenType.PEN
    ): com.starpiece.docunote.domain.handwriting.model.Stroke {
        val points = mutableListOf<com.starpiece.docunote.domain.handwriting.model.StrokePoint>()
        repeat(pointCount) { i ->
            points.add(
                com.starpiece.docunote.domain.handwriting.model.StrokePoint(
                    x = startX + i * 100000,
                    y = startY + i * 100000,
                    pressure = 0.8f + (i % 3) * 0.05f,
                    timestamp = System.currentTimeMillis()
                )
            )
        }

        return com.starpiece.docunote.domain.handwriting.model.Stroke(
            id = UUID.randomUUID().toString(),
            _points = points,
            penType = penType,
            color = 0xFF000000.toInt(),
            baseWidth = 2.0f
        )
    }

    /**
     * 테스트용 스트로크 시퀀스 생성
     *
     * @param count 스트로크 개수
     * @param pointsPerStroke 각 스트로크당 포인트 개수
     * @return List<Stroke>
     */
    fun createStrokeSequence(
        count: Int,
        pointsPerStroke: Int = 5
    ): List<com.starpiece.docunote.domain.handwriting.model.Stroke> {
        return (0 until count).map { i ->
            createTestStroke(
                startX = 1000000 + i * 500000,
                startY = 2000000 + i * 500000,
                pointCount = pointsPerStroke
            )
        }
    }

    /**
     * 스트로크 유사성 검증 헬퍼
     *
     * 두 스트로크가 거의 동일한지 검증합니다 (좌표 오차 허용).
     *
     * @param stroke1 첫 번째 스트로크
     * @param stroke2 두 번째 스트로크
     * @param tolerance EMU 좌표 오차 허용 범위
     * @return 유사한지 여부
     */
    fun strokesAreSimilar(
        stroke1: com.starpiece.docunote.domain.handwriting.model.Stroke,
        stroke2: com.starpiece.docunote.domain.handwriting.model.Stroke,
        tolerance: Int = 100
    ): Boolean {
        if (stroke1.getPointCount() != stroke2.getPointCount()) return false
        if (stroke1.penType != stroke2.penType) return false
        if (stroke1.color != stroke2.color) return false

        for (i in 0 until stroke1.getPointCount()) {
            val p1 = stroke1.points[i]
            val p2 = stroke2.points[i]

            if (kotlin.math.abs(p1.x - p2.x) > tolerance) return false
            if (kotlin.math.abs(p1.y - p2.y) > tolerance) return false
            if (kotlin.math.abs(p1.pressure - p2.pressure) > 0.01f) return false
        }

        return true
    }
}
