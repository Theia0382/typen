package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.ui.input.pointer.PointerInputChange
import com.starpiece.docunote.presentation.input.gesture.GestureAction
import com.starpiece.docunote.presentation.rendering.ViewportManager

/**
 * GestureAction 목록을 적절한 콜백으로 디스패치합니다.
 *
 * Handwriting 액션은 HandwritingGestureHandler로 좌표 변환 후 콜백을 호출합니다.
 * Handle 액션은 HandleType을 직접 전달합니다 (typealias이므로 변환 불필요).
 *
 * @param actions GestureManager가 반환한 액션 목록
 * @param callbacks 제스처 처리 콜백 그룹
 * @param viewportManager 뷰포트 매니저 (ZoomPan 처리용, null이면 ZoomPan 무시)
 * @param handwritingHandler 손글씨 제스처 핸들러 (좌표 변환용)
 * @param lastPointerChange 마지막 PointerInputChange (손글씨 StrokePoint 생성용)
 */
internal fun dispatchActions(
    actions: List<GestureAction>,
    callbacks: GestureCallbacks,
    viewportManager: ViewportManager?,
    handwritingHandler: HandwritingGestureHandler,
    lastPointerChange: PointerInputChange?
) {
    actions.forEach { action ->
        when (action) {
            // Text 액션
            is GestureAction.Tap -> {
                callbacks.onTextTap(action.position)
            }
            is GestureAction.LongPress -> {
                callbacks.onTextLongPress(action.position)
            }
            is GestureAction.DragStart -> {
                // DragStart는 선택적 처리 - 현재 사용하지 않음
            }
            is GestureAction.Drag -> {
                callbacks.onTextDrag(action.position)
            }
            is GestureAction.DragEnd -> {
                callbacks.onTextDragEnd()
            }

            // ZoomPan 액션
            is GestureAction.Zoom -> {
                viewportManager?.zoom(action.factor, action.centroid.x, action.centroid.y)
            }
            is GestureAction.Pan -> {
                viewportManager?.let { vm ->
                    val scale = vm.getCurrentTransform().scale
                    vm.pan(-action.delta.x / scale, -action.delta.y / scale)
                }
            }

            // Handwriting 액션
            is GestureAction.HandwritingStart -> {
                lastPointerChange?.let { change ->
                    val point = handwritingHandler.createStrokePoint(change)
                    callbacks.onHandwritingStart(point)
                }
            }
            is GestureAction.HandwritingMove -> {
                lastPointerChange?.let { change ->
                    val point = handwritingHandler.createStrokePoint(change)
                    callbacks.onHandwritingMove(point)
                }
            }
            is GestureAction.HandwritingEnd -> {
                callbacks.onHandwritingEnd()
            }

            // Eraser 액션
            is GestureAction.EraseMove -> {
                callbacks.onEraseMove(action.position)
            }
            is GestureAction.EraseEnd -> {
                callbacks.onEraseEnd()
            }

            // Handle 액션 (HandleType typealias이므로 직접 전달)
            is GestureAction.HandleDragStart -> {
                callbacks.onHandleDragStart(action.handleType)
            }
            is GestureAction.HandleDrag -> {
                callbacks.onHandleDrag(action.handleType, action.position)
            }
            is GestureAction.HandleDragEnd -> {
                callbacks.onHandleDragEnd(action.handleType)
            }

            // Shape 액션
            is GestureAction.ShapeDrawStart -> {
                callbacks.onShapeDrawStart(action.position)
            }
            is GestureAction.ShapeDrawMove -> {
                callbacks.onShapeDrawMove(action.position)
            }
            is GestureAction.ShapeDrawEnd -> {
                callbacks.onShapeDrawEnd()
            }
            is GestureAction.ShapeTap -> {
                callbacks.onShapeTap(action.position)
            }

            // Utility
            is GestureAction.NoAction -> {
                // 액션 없음 - 무시
            }
        }
    }
}
