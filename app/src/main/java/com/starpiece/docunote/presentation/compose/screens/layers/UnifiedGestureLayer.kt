package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.zIndex
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.presentation.compose.selection.HandleType
import com.starpiece.docunote.presentation.compose.selection.SelectionState
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.input.gesture.DefaultGestureManager
import com.starpiece.docunote.presentation.rendering.ViewportManager

/**
 * 통합 제스처 레이어 (GestureManager 기반).
 *
 * 모든 포인터 입력을 단일 pointerInput에서 처리하여
 * GestureManager 상태 머신으로 라우팅합니다. Z=5.
 *
 * @see com.starpiece.docunote.presentation.input.gesture.GestureManager
 */
@Composable
fun UnifiedGestureLayer(
    inputMode: InputMode, selectionState: SelectionState,
    currentPenConfig: PenConfig, positionCalculator: PositionCalculator,
    onHandwritingStart: (StrokePoint) -> Unit, onHandwritingMove: (StrokePoint) -> Unit,
    onHandwritingEnd: () -> Unit, onTextTap: (Offset) -> Unit,
    onTextLongPress: (Offset) -> Unit, onTextDrag: (Offset) -> Unit,
    onTextDragEnd: () -> Unit, onHandleDragStart: (HandleType) -> Unit,
    onHandleDrag: (HandleType, Offset) -> Unit, onHandleDragEnd: (HandleType) -> Unit,
    onEraseMove: (Offset) -> Unit, onEraseEnd: () -> Unit,
    onShapeDrawStart: (Offset) -> Unit = {}, onShapeDrawMove: (Offset) -> Unit = {},
    onShapeDrawEnd: () -> Unit = {}, onShapeTap: (Offset) -> Unit = {},
    viewportManager: ViewportManager? = null, onTransformChanged: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val viewConfiguration = LocalViewConfiguration.current
    val currentSelectionState = rememberUpdatedState(selectionState)
    val currentPenConfigState = rememberUpdatedState(currentPenConfig)
    val gestureManager = remember { DefaultGestureManager() }
    val callbacks = remember(
        onHandwritingStart, onHandwritingMove, onHandwritingEnd, onTextTap,
        onTextLongPress, onTextDrag, onTextDragEnd, onHandleDragStart,
        onHandleDrag, onHandleDragEnd, onEraseMove, onEraseEnd,
        onShapeDrawStart, onShapeDrawMove, onShapeDrawEnd, onShapeTap,
        onTransformChanged
    ) {
        GestureCallbacks(
            onHandwritingStart, onHandwritingMove, onHandwritingEnd, onTextTap,
            onTextLongPress, onTextDrag, onTextDragEnd, onHandleDragStart,
            onHandleDrag, onHandleDragEnd, onEraseMove, onEraseEnd,
            onShapeDrawStart, onShapeDrawMove, onShapeDrawEnd, onShapeTap,
            onTransformChanged
        )
    }
    Box(modifier = modifier.fillMaxSize().zIndex(5f)
        .pointerInput("unified_gestures", inputMode) {
            val handwritingHandler = HandwritingGestureHandler(
                positionCalculator = positionCalculator,
                transformStateProvider = {
                    viewportManager?.getCurrentTransform() ?: TransformState.IDENTITY
                }
            )
            val longPressTimeoutMillis = viewConfiguration.longPressTimeoutMillis
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val context = createGestureContext(
                    change = down,
                    inputMode = inputMode,
                    penConfig = currentPenConfigState.value,
                    selectionState = currentSelectionState.value,
                    density = density,
                    transformState = viewportManager?.getCurrentTransform()
                        ?: TransformState.IDENTITY
                )
                processGestureLoop(
                    down = down,
                    gestureManager = gestureManager,
                    context = context,
                    callbacks = callbacks,
                    viewportManager = viewportManager,
                    handwritingHandler = handwritingHandler,
                    longPressTimeoutMillis = longPressTimeoutMillis
                )
            }
        }
    )
}
