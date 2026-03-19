package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.ui.geometry.Offset
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.presentation.compose.selection.HandleType

/**
 * UnifiedGestureLayer의 제스처 처리 결과를 전달받는 콜백 그룹.
 *
 * 손글씨, 텍스트 제스처, 핸들 드래그, 지우개, 도형, Transform 등
 * 모든 제스처 콜백을 캡슐화하여 dispatchActions 함수에 전달합니다.
 *
 * @property onHandwritingStart 손글씨 시작 콜백
 * @property onHandwritingMove 손글씨 이동 콜백
 * @property onHandwritingEnd 손글씨 종료 콜백
 * @property onTextTap 텍스트 Tap 제스처 콜백
 * @property onTextLongPress 텍스트 Long Press 제스처 콜백
 * @property onTextDrag 텍스트 Drag 제스처 콜백
 * @property onTextDragEnd 텍스트 Drag 종료 콜백
 * @property onHandleDragStart 핸들 드래그 시작 콜백
 * @property onHandleDrag 핸들 드래그 중 콜백
 * @property onHandleDragEnd 핸들 드래그 종료 콜백
 * @property onEraseMove 지우개 이동 콜백
 * @property onEraseEnd 지우개 종료 콜백
 * @property onShapeDrawStart 도형 그리기 시작 콜백 (좌표: Screen 픽셀)
 * @property onShapeDrawMove 도형 그리기 이동 콜백 (좌표: Screen 픽셀)
 * @property onShapeDrawEnd 도형 그리기 종료 콜백
 * @property onShapeTap 도형 탭 콜백 (선택/해제, 좌표: Screen 픽셀)
 * @property onTransformChanged Transform 변경 콜백 (재렌더링 요청)
 */
internal data class GestureCallbacks(
    val onHandwritingStart: (StrokePoint) -> Unit,
    val onHandwritingMove: (StrokePoint) -> Unit,
    val onHandwritingEnd: () -> Unit,
    val onTextTap: (Offset) -> Unit,
    val onTextLongPress: (Offset) -> Unit,
    val onTextDrag: (Offset) -> Unit,
    val onTextDragEnd: () -> Unit,
    val onHandleDragStart: (HandleType) -> Unit,
    val onHandleDrag: (HandleType, Offset) -> Unit,
    val onHandleDragEnd: (HandleType) -> Unit,
    val onEraseMove: (Offset) -> Unit,
    val onEraseEnd: () -> Unit,
    val onShapeDrawStart: (Offset) -> Unit,
    val onShapeDrawMove: (Offset) -> Unit,
    val onShapeDrawEnd: () -> Unit,
    val onShapeTap: (Offset) -> Unit,
    val onTransformChanged: () -> Unit
)
