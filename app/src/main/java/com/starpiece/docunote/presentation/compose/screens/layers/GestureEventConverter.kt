package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.unit.Density
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.presentation.compose.selection.SelectionHandleCalculator
import com.starpiece.docunote.presentation.compose.selection.SelectionState
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.input.gesture.GestureContext
import com.starpiece.docunote.presentation.input.gesture.GestureEvent

/**
 * Compose 포인터 이벤트를 GestureManager 이벤트로 변환하는 유틸리티 함수 모음.
 *
 * [UnifiedGestureLayer]에서 사용하는 이벤트 변환 로직을 분리하여
 * 단일 책임 원칙을 준수합니다.
 */

/**
 * PointerInputChange를 GestureEvent.PointerDown으로 변환합니다.
 *
 * Compose의 PointerInputChange를 GestureManager가 처리할 수 있는
 * GestureEvent.PointerDown으로 변환합니다.
 *
 * @return 변환된 GestureEvent.PointerDown
 */
internal fun PointerInputChange.toPointerDown(): GestureEvent.PointerDown {
    return GestureEvent.PointerDown(
        position = this.position,
        pointerType = this.type,
        pressure = this.pressure,
        pointerId = this.id.value,
        timestamp = System.currentTimeMillis()
    )
}

/**
 * PointerEvent를 GestureEvent로 변환합니다.
 *
 * 2-finger 이상이면 MultiFingerMove, 그렇지 않으면 PointerMove/PointerUp.
 *
 * @param primaryPointerId 주 포인터 ID (첫 번째 터치 포인터)
 * @return 변환된 GestureEvent
 */
internal fun PointerEvent.toGestureEvent(primaryPointerId: Long): GestureEvent {
    val activeChanges = changes.filter { it.pressed }

    return when {
        activeChanges.size >= 2 -> {
            GestureEvent.MultiFingerMove(
                zoomChange = calculateZoom(),
                panChange = calculatePan(),
                centroid = calculateCentroid(useCurrent = true),
                pointerCount = activeChanges.size
            )
        }
        activeChanges.isNotEmpty() -> {
            val primary = changes.find { it.id.value == primaryPointerId }
                ?: changes.first()
            GestureEvent.PointerMove(
                position = primary.position,
                pointerCount = activeChanges.size,
                pressure = primary.pressure,
                pointerId = primary.id.value,
                timestamp = System.currentTimeMillis()
            )
        }
        else -> {
            val lastChange = changes.first()
            GestureEvent.PointerUp(
                position = lastChange.position,
                pointerId = lastChange.id.value,
                remainingPointerCount = 0,
                timestamp = System.currentTimeMillis()
            )
        }
    }
}

/**
 * PointerInputChange와 현재 상태로부터 GestureContext를 생성합니다.
 *
 * GestureManager가 올바른 상태 전이를 결정하기 위해 필요한 컨텍스트 정보를 생성합니다.
 * 핸들 히트 테스트 시 Screen 좌표를 Content 좌표로 변환하여 수행합니다.
 *
 * @param change 현재 PointerInputChange
 * @param inputMode 현재 입력 모드
 * @param penConfig 현재 펜 설정
 * @param selectionState 현재 선택 상태
 * @param density Compose Density (핸들 히트 테스트용)
 * @param transformState 현재 Transform 상태 (좌표 변환용)
 * @return 생성된 GestureContext
 */
internal fun createGestureContext(
    change: PointerInputChange,
    inputMode: InputMode,
    penConfig: PenConfig,
    selectionState: SelectionState,
    density: Density,
    transformState: TransformState
): GestureContext {
    // 핸들 히트 테스트 (Screen -> Content 변환 후)
    val screenPos = change.position
    val (contentX, contentY) = transformState.screenToContent(screenPos.x, screenPos.y)
    val contentTouchPosition = Offset(contentX, contentY)

    val hitHandleType = SelectionHandleCalculator.getHitHandleType(
        touchPosition = contentTouchPosition,
        selectionState = selectionState,
        density = density
    )

    // HandleType은 typealias이므로 변환 없이 직접 사용
    return GestureContext(
        inputMode = inputMode,
        penType = penConfig.penType,
        handleHitResult = hitHandleType,
        pointerType = change.type
    )
}
