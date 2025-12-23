package com.starpiece.docunote.presentation.compose.screens.layers

import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputChange
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.TransformState

/**
 * 손글씨 제스처 핸들러 (Compose PointerInput 기반)
 *
 * UnifiedGestureLayer에서 스타일러스, 지우개, 터치 입력을 받아
 * 손글씨 스트로크로 변환합니다.
 *
 * ## 책임
 * - PointerInputChange → StrokePoint 변환
 * - 화면 좌표 → EMU 좌표 변환
 * - 필압 감지 및 처리
 * - 도구 타입 감지 (스타일러스, 지우개, 터치)
 *
 * ## 입력 처리 흐름
 *
 * UnifiedGestureLayer의 awaitEachGesture 스코프 내에서:
 * 1. **DOWN**: createStrokePoint() 호출 → onInputStart() 콜백
 * 2. **MOVE**: 각 포인트마다 createStrokePoint() → onInputMove() 콜백
 * 3. **UP/CANCEL**: onInputEnd() 콜백
 *
 * ## 프레임워크 통합
 *
 * Compose PointerInput이 Android MotionEvent와 다르므로,
 * HandwritingInputHandler와는 별개의 구현이 필요합니다:
 *
 * - HandwritingInputHandler: MotionEvent 기반 (Legacy View System)
 * - HandwritingGestureHandler: PointerInputChange 기반 (Compose)
 *
 * 향후 두 구현을 통합하거나 Compose로 완전히 전환 가능합니다.
 *
 * ## Stage별 구현
 *
 * - Stage 11 (현재): 기본 손글씨 처리 (스타일러스, 터치)
 * - Stage 12: 지우개 처리 (DrawingElement 삭제)
 * - Stage 13+: 속도 기반 필압 시뮬레이션 (터치용)
 * - DOCUNOTE-101 Stage 16: Transform 적용 (Screen -> Content 변환)
 *
 * @param positionCalculator 화면 좌표 → EMU 좌표 변환기
 * @param transformStateProvider 현재 TransformState를 제공하는 람다 (Screen -> Content 변환용)
 */
class HandwritingGestureHandler(
    private val positionCalculator: PositionCalculator,
    private val transformStateProvider: () -> TransformState = { TransformState.IDENTITY }
) {
    companion object {
        private const val TAG = "HandwritingGestureHandler"
    }

    /**
     * PointerInputChange를 StrokePoint로 변환
     *
     * 화면 좌표 → EMU 좌표 변환 및 필압 처리를 수행합니다.
     *
     * ## 구현 세부사항
     *
     * - **좌표**: PointerInputChange.position에서 추출
     * - **필압**: PointerInputChange.pressure (0.0f ~ 1.0f)
     * - **타임스탬프**: System.currentTimeMillis()
     * - **EMU 변환**: positionCalculator.screenToDocumentEMU()
     *
     * ## 좌표 변환 흐름 (DOCUNOTE-101 Stage 16)
     *
     * ```
     * Screen Space (터치 좌표)
     *     |
     *     | TransformState.screenToContent() (줌/패닝 역변환)
     *     v
     * Content Space (스케일 1.0 기준 좌표)
     *     |
     *     | PositionCalculator.screenToDocumentEMU()
     *     v
     * Document Space (EMU 좌표)
     * ```
     *
     * @param change PointerInputChange
     * @return StrokePoint (EMU 좌표)
     */
    fun createStrokePoint(change: PointerInputChange): StrokePoint {
        val screenX = change.position.x
        val screenY = change.position.y
        val pressure = change.pressure.coerceIn(0.0f, 1.0f)

        // DOCUNOTE-101 Stage 16: Screen -> Content 변환 (줌/패닝 역변환)
        val transformState = transformStateProvider()
        val (contentX, contentY) = transformState.screenToContent(screenX, screenY)

        // Content 좌표 → EMU 좌표 변환
        val coord = positionCalculator.screenToDocumentEMU(contentX, contentY)

        return StrokePoint(
            x = coord.x_EMU,
            y = coord.y_EMU,
            pressure = pressure,
            timestamp = System.currentTimeMillis()
        )
    }

    /**
     * 포지션 변화 감지
     *
     * @param oldPosition 이전 포지션
     * @param newPosition 새 포지션
     * @return true: 포지션 변화 있음, false: 변화 없음
     */
    fun hasPositionChanged(oldPosition: androidx.compose.ui.geometry.Offset, newPosition: androidx.compose.ui.geometry.Offset): Boolean {
        return oldPosition != newPosition
    }

    /**
     * 디버그 로그 기록
     *
     * @param stage 단계 (Started, Moved, Ended)
     * @param position 포지션
     * @param pressure 필압
     * @param extra 추가 정보
     */
    fun logDebug(stage: String, position: Offset, pressure: Float, extra: String = "") {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "processHandwritingGesture: $stage at $position, " +
                "pressure=$pressure" + if (extra.isNotEmpty()) ", $extra" else "")
        }
    }

    /**
     * 디버그 로그 기록 (상세)
     *
     * @param stage 단계
     * @param extra 추가 정보
     */
    fun logDebugVerbose(stage: String, extra: String = "") {
        if (BuildConfig.DEBUG) {
            Log.v(TAG, "processHandwritingGesture: $stage" + if (extra.isNotEmpty()) " - $extra" else "")
        }
    }

    /**
     * 포인터 UP 여부 확인
     *
     * @param change PointerInputChange
     * @return true: UP 상태, false: 다른 상태
     */
    fun isPointerUp(change: PointerInputChange): Boolean {
        return !change.pressed && change.previousPressed
    }
}
