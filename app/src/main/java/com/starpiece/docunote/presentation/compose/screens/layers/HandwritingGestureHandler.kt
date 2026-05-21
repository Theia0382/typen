package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.ui.input.pointer.PointerInputChange
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.TransformState

/**
 * 손글씨 좌표 변환 유틸리티 (Compose PointerInput 기반)
 *
 * PointerInputChange의 화면 좌표를 EMU 좌표의 [StrokePoint]로 변환합니다.
 * [TransformState] (줌/패닝)과 [PositionCalculator] (DPI)를 사용하여 정확한 변환을 수행합니다.
 *
 * ## 좌표 변환 흐름
 *
 * ```
 * Screen Space (터치 좌표)
 *     |
 *     | TransformState.screenToContent() (줌/패닝 역변환)
 *     v
 * Content Space (스케일 1.0 기준 좌표)
 *     |
 *     | PositionCalculator.screenToDocumentEMU() (DPI 기반)
 *     v
 * Document Space (EMU 좌표)
 * ```
 *
 * ## 사용처
 *
 * UnifiedGestureLayer.dispatchActions()에서 [GestureAction.HandwritingStart]/[GestureAction.HandwritingMove]
 * 처리 시 이 클래스를 사용하여 정확한 [StrokePoint]를 생성합니다.
 *
 * ## 설계 결정
 *
 * GestureManager는 순수 상태 머신으로, [PositionCalculator]나 [TransformState]에
 * 의존하지 않습니다. 따라서 정확한 DPI 기반 EMU 좌표 변환은 이 유틸리티 클래스에서 수행합니다.
 * GestureManager가 제공하는 screen 좌표(GestureAction의 position)는 디버깅/로깅 목적이며,
 * 실제 StrokePoint 생성에는 이 클래스의 [createStrokePoint]가 사용됩니다.
 *
 * @param positionCalculator 화면 좌표 -> EMU 좌표 변환기
 * @param transformStateProvider 현재 [TransformState]를 제공하는 람다 (Screen -> Content 변환용)
 */
class HandwritingGestureHandler(
    private val positionCalculator: PositionCalculator,
    private val transformStateProvider: () -> TransformState = { TransformState.IDENTITY }
) {
    /**
     * [PointerInputChange]를 [StrokePoint]로 변환합니다.
     *
     * 화면 좌표에서 줌/패닝 역변환(TransformState)과 DPI 기반 EMU 변환(PositionCalculator)을
     * 순차적으로 적용하여 정확한 문서 좌표의 StrokePoint를 생성합니다.
     *
     * @param change Compose 터치 이벤트 ([PointerInputChange])
     * @return EMU 좌표 및 필압 정보를 포함하는 [StrokePoint]
     */
    fun createStrokePoint(change: PointerInputChange): StrokePoint {
        val screenX = change.position.x
        val screenY = change.position.y
        val pressure = change.pressure.coerceIn(0.0f, 1.0f)

        // Screen -> Content 변환 (줌/패닝 역변환)
        val transformState = transformStateProvider()
        val (contentX, contentY) = transformState.screenToContent(screenX, screenY)

        // Content 좌표 -> EMU 좌표 변환
        val coord = positionCalculator.screenToDocumentEMU(contentX, contentY)

        // DOCUNOTE-158 Stage 5: v2 DocumentCoordinate 정합 (x_EMU/y_EMU → emuX/emuY).
        // v2 [com.starpiece.docunote.domain.layout.model.DocumentCoordinate] (DOCUNOTE-153 Stage 5)
        // 의 EMU 좌표 명명: v1 `x_EMU` / `y_EMU` → v2 `emuX` / `emuY` 로 통일됨.
        //
        // NOTE: DocumentCoordinate.emuX/emuY(Long) → StrokePoint.x/y(Int) 호환을 위한 .toInt() 임시 변환.
        //       Phase 2/3 StrokePoint Int → Long 격상 영역 (DOCUNOTE-163 Non-Blocking)
        //       에서 자연 해소.
        return StrokePoint(
            x = coord.emuX.toInt(),
            y = coord.emuY.toInt(),
            pressure = pressure,
            timestamp = System.currentTimeMillis()
        )
    }
}
