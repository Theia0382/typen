package com.starpiece.docunote.presentation.compose.screens.layers

import android.util.Log
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.zIndex
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.input.ZoomPanGestureHandler
import com.starpiece.docunote.presentation.compose.selection.SelectionState
import com.starpiece.docunote.presentation.compose.selection.SelectionHandleCalculator
import com.starpiece.docunote.presentation.compose.selection.HandleType
import com.starpiece.docunote.presentation.input.gesture.GestureContext
import com.starpiece.docunote.presentation.input.gesture.GestureEvent
import com.starpiece.docunote.presentation.input.gesture.TimeoutType
import com.starpiece.docunote.presentation.rendering.ViewportManager
import com.starpiece.docunote.domain.layout.TransformState
import androidx.compose.ui.platform.LocalDensity

/**
 * 통합 제스처 레이어
 *
 * 모든 포인터 입력(스타일러스, 지우개, 터치)을 단일 pointerInput에서 처리하여
 * 포인터 캡처 충돌 문제를 해결합니다.
 *
 * ## 입력 분기 로직
 *
 * 1. **스타일러스 (PointerType.Stylus)**: 항상 손글씨 처리
 *    - InputMode와 무관하게 손글씨 입력으로 처리
 *    - Stage 11에서 HandwritingGestureHandler 연결
 *
 * 2. **지우개 (PointerType.Eraser)**: 항상 지우개 처리
 *    - DrawingElement 삭제
 *    - Stage 11에서 HandwritingGestureHandler 연결
 *
 * 3. **터치 (PointerType.Touch) + TextInput 모드**:
 *    - Tap: 커서 이동
 *    - Long Press: 단어 선택
 *    - Long Press + Drag: 선택 영역 확장
 *    - Stage 12에서 TextGestureHandler 연결
 *
 * 4. **터치 + HandwritingInput 모드**:
 *    - 손글씨 입력 (터치 펜 제스처)
 *    - Stage 11에서 HandwritingGestureHandler 연결
 *
 * ## Z-Order
 *
 * Z=5로 설정하여 모든 렌더링 레이어 위에 위치
 * - Z=0: TextLayer
 * - Z=1: SelectionLayer
 * - Z=2: InkRenderLayer (손글씨 렌더링)
 * - Z=3: CursorLayer
 * - Z=5: UnifiedGestureLayer (입력 처리)
 *
 * ## State Hoisting
 *
 * 상태 관리는 상위 컴포저블(EditorCanvas)에서 수행:
 * - liveStroke: 현재 그리는 스트로크 (렌더링)
 * - eraserPosition: 지우개 커서 위치
 *
 * ## Stage별 구현
 *
 * - Stage 10: 기본 구조 및 입력 분기 로직
 * - Stage 11: HandwritingGestureHandler 구현 및 연결
 * - Stage 12 (현재): TextGestureHandler 구현 및 연결
 *   - onTextTap, onTextLongPress, onTextDrag, onTextDragEnd 콜백 추가
 *   - TextInput 모드 및 기타 입력에서 TextGestureHandler.handleTextGestures() 호출
 * - Stage 13: EditorCanvas에 통합
 * - Stage 14: InkLayer 렌더링 전용 변경
 * - Stage 15: 정리 및 최종 테스트
 * - Stage 21: 지우개 콜백 추가
 * - DOCUNOTE-48 Stage 2: 핸들 터치 감지 추가
 * - DOCUNOTE-101 Stage 5: 줌/패닝 제스처 통합 (2-finger gestures)
 * - DOCUNOTE-101 Stage 16: 손글씨 입력 Transform 적용 (Screen -> Content 변환)
 * - DOCUNOTE-101 Stage 23: 선택 핸들 히트 테스트 Transform 적용 (screenToContent)
 *
 * @param inputMode 현재 입력 모드 (TextInput, HandwritingInput)
 * @param selectionState 현재 선택 상태 (핸들 히트 테스트용, DOCUNOTE-48 Stage 2)
 * @param positionCalculator 화면 좌표 → EMU 좌표 변환기
 * @param onHandwritingStart 손글씨 시작 콜백 (StrokePoint)
 * @param onHandwritingMove 손글씨 포인트 추가 콜백 (StrokePoint)
 * @param onHandwritingEnd 손글씨 종료 콜백
 * @param onTextTap 텍스트 Tap 제스처 콜백 (Offset - 터치 위치)
 * @param onTextLongPress 텍스트 Long Press 제스처 콜백 (Offset - Long Press 위치)
 * @param onTextDrag 텍스트 Drag 제스처 콜백 (Offset - 현재 위치)
 * @param onTextDragEnd 텍스트 Drag 종료 콜백
 * @param onHandleDragStart 핸들 드래그 시작 콜백 (HandleType, DOCUNOTE-48 Stage 2)
 * @param onHandleDrag 핸들 드래그 중 콜백 (HandleType, Offset, DOCUNOTE-48 Stage 3)
 * @param onHandleDragEnd 핸들 드래그 종료 콜백 (HandleType, DOCUNOTE-48 Stage 3)
 * @param onEraseMove 지우개 이동 콜백 (Offset - 지우개 위치)
 * @param onEraseEnd 지우개 종료 콜백
 * @param viewportManager 뷰포트 매니저 (줌/패닝용, null이면 줌/패닝 비활성화)
 * @param onTransformChanged Transform 변경 콜백 (재렌더링 요청)
 * @param modifier 레이아웃 모디파이어
 *
 * @see com.starpiece.docunote.presentation.input.InputMode 입력 모드 정의
 * @see com.starpiece.docunote.presentation.compose.screens.EditorCanvas 상위 컴포저블
 * @see TextGestureHandler 텍스트 제스처 처리
 * @see ZoomPanGestureHandler 줌/패닝 제스처 처리
 */
@Composable
fun UnifiedGestureLayer(
    inputMode: InputMode,
    selectionState: SelectionState,
    currentPenConfig: PenConfig,
    positionCalculator: PositionCalculator,
    onHandwritingStart: (StrokePoint) -> Unit,
    onHandwritingMove: (StrokePoint) -> Unit,
    onHandwritingEnd: () -> Unit,
    onTextTap: (Offset) -> Unit,
    onTextLongPress: (Offset) -> Unit,
    onTextDrag: (Offset) -> Unit,
    onTextDragEnd: () -> Unit,
    onHandleDragStart: (HandleType) -> Unit,
    onHandleDrag: (HandleType, Offset) -> Unit,
    onHandleDragEnd: (HandleType) -> Unit,
    onEraseMove: (Offset) -> Unit,
    onEraseEnd: () -> Unit,
    viewportManager: ViewportManager? = null,
    onTransformChanged: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    // DOCUNOTE-48 Stage 2: Compose Density 가져오기 (핸들 히트 테스트용)
    val density = LocalDensity.current

    // DOCUNOTE-48 수정: rememberUpdatedState로 최신 selectionState 참조
    val currentSelectionState = rememberUpdatedState(selectionState)

    // DOCUNOTE-101 Stage 13: rememberUpdatedState로 최신 penConfig 참조
    // pointerInput key에서 currentPenConfig를 제거하여 penConfig 변경 시 제스처 취소 방지
    val currentPenConfigState = rememberUpdatedState(currentPenConfig)

    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(5f)
            .pointerInput("unified_gestures", inputMode) {
                // HandwritingGestureHandler 인스턴스 생성 (pointerInput 스코프 내)
                // DOCUNOTE-101 Stage 16: transformStateProvider 추가 - 줌/패닝 상태에 따른 좌표 변환
                val handwritingHandler = HandwritingGestureHandler(
                    positionCalculator = positionCalculator,
                    transformStateProvider = {
                        viewportManager?.getCurrentTransform() ?: TransformState.IDENTITY
                    }
                )

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)

                    val isStylus = down.type == PointerType.Stylus
                    val isEraser = down.type == PointerType.Eraser
                    val isTouch = down.type == PointerType.Touch

                    when {
                        // Case 1: 스타일러스
                        isStylus -> {
                            // Stage 22: PenType.ERASER 체크 - UI에서 지우개 선택 시에도 지우개 처리
                            // DOCUNOTE-101 Stage 13: currentPenConfigState.value로 최신 상태 참조
                            if (currentPenConfigState.value.penType == PenType.ERASER) {
                                Log.d(
                                    "UnifiedGestureLayer",
                                    "[Stage 22] Stylus input detected at ${down.position}, " +
                                        "penType=ERASER (UI selected). Handling with eraser callbacks"
                                )
                                // 지우개 처리 (Case 2와 동일)
                                onEraseMove(down.position)
                                down.consume()

                                var lastPosition = down.position
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val changes = event.changes

                                    // DOCUNOTE-101 Stage 7: 2-finger zoom/pan 처리
                                    if (changes.size >= 2 && viewportManager != null) {
                                        onEraseEnd()
                                        Log.d("UnifiedGestureLayer", "[Stage 7] 2-finger detected (Stylus + ERASER penType case), entering zoom/pan mode")

                                        // 2-finger zoom/pan 루프
                                        var isZoomPanActive = true
                                        while (isZoomPanActive) {
                                            val zoomPanEvent = awaitPointerEvent()
                                            val touchPointers = zoomPanEvent.changes.filter { it.pressed }

                                            if (touchPointers.size < 2) {
                                                isZoomPanActive = false
                                                onTransformChanged()
                                                Log.d("UnifiedGestureLayer", "[Stage 7] 2-finger ended (Stylus + ERASER penType case)")
                                                break
                                            }

                                            val zoomChange = zoomPanEvent.calculateZoom()
                                            val panChange = zoomPanEvent.calculatePan()
                                            val centroid = zoomPanEvent.calculateCentroid(useCurrent = true)

                                            if (kotlin.math.abs(zoomChange - 1f) > 0.01f) {
                                                viewportManager.zoom(zoomChange, centroid.x, centroid.y)
                                            }

                                            val panDistance = kotlin.math.sqrt(panChange.x * panChange.x + panChange.y * panChange.y)
                                            if (panDistance > 1f) {
                                                val scale = viewportManager.getCurrentTransform().scale
                                                viewportManager.pan(-panChange.x / scale, -panChange.y / scale)
                                            }

                                            onTransformChanged()
                                            zoomPanEvent.changes.forEach { it.consume() }
                                        }
                                        break
                                    }

                                    if (changes.size > 1) {
                                        onEraseEnd()
                                        break
                                    }

                                    val change = changes.firstOrNull() ?: break
                                    if (handwritingHandler.isPointerUp(change)) {
                                        onEraseEnd()
                                        break
                                    }

                                    if (change.pressed) {
                                        if (handwritingHandler.hasPositionChanged(lastPosition, change.position)) {
                                            onEraseMove(change.position)
                                            lastPosition = change.position
                                            change.consume()
                                        }
                                    }
                                }
                            } else {
                                // 손글씨 처리 (기존 로직)
                                Log.d(
                                    "UnifiedGestureLayer",
                                    "[Stage 11] Stylus input detected at ${down.position}, " +
                                        "InputMode=$inputMode. Handling with HandwritingGestureHandler"
                                )
                                // 손글씨 처리 로직 (Stage 11)
                                // 1. 첫 포인트 처리
                                val startPoint = handwritingHandler.createStrokePoint(down)
                                onHandwritingStart(startPoint)
                                down.consume()

                                // 2. 드래그 이벤트 루프
                                var lastPosition = down.position
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val changes = event.changes

                                    // DOCUNOTE-101 Stage 7: 2-finger zoom/pan 처리
                                    if (changes.size >= 2 && viewportManager != null) {
                                        onHandwritingEnd()
                                        Log.d("UnifiedGestureLayer", "[Stage 7] 2-finger detected (Stylus case), entering zoom/pan mode")

                                        // 2-finger zoom/pan 루프
                                        var isZoomPanActive = true
                                        while (isZoomPanActive) {
                                            val zoomPanEvent = awaitPointerEvent()
                                            val touchPointers = zoomPanEvent.changes.filter { it.pressed }

                                            if (touchPointers.size < 2) {
                                                // 2-finger 종료
                                                isZoomPanActive = false
                                                onTransformChanged()
                                                Log.d("UnifiedGestureLayer", "[Stage 7] 2-finger ended (Stylus case)")
                                                break
                                            }

                                            // 줌/패닝 계산 및 적용
                                            val zoomChange = zoomPanEvent.calculateZoom()
                                            val panChange = zoomPanEvent.calculatePan()
                                            val centroid = zoomPanEvent.calculateCentroid(useCurrent = true)

                                            // 줌 적용 (threshold 이상일 때만)
                                            if (kotlin.math.abs(zoomChange - 1f) > 0.01f) {
                                                viewportManager.zoom(zoomChange, centroid.x, centroid.y)
                                            }

                                            // 패닝 적용
                                            val panDistance = kotlin.math.sqrt(panChange.x * panChange.x + panChange.y * panChange.y)
                                            if (panDistance > 1f) {
                                                val scale = viewportManager.getCurrentTransform().scale
                                                viewportManager.pan(-panChange.x / scale, -panChange.y / scale)
                                            }

                                            onTransformChanged()
                                            zoomPanEvent.changes.forEach { it.consume() }
                                        }
                                        break
                                    }

                                    if (changes.size > 1) {
                                        onHandwritingEnd()
                                        break
                                    }

                                    val change = changes.firstOrNull() ?: break
                                    if (handwritingHandler.isPointerUp(change)) {
                                        onHandwritingEnd()
                                        break
                                    }

                                    if (change.pressed) {
                                        if (handwritingHandler.hasPositionChanged(lastPosition, change.position)) {
                                            val movePoint = handwritingHandler.createStrokePoint(change)
                                            onHandwritingMove(movePoint)
                                            lastPosition = change.position
                                            change.consume()
                                        }
                                    }
                                }
                            }
                        }

                        // Case 2: 지우개 → 항상 지우개 처리 (Stage 21)
                        isEraser -> {
                            Log.d(
                                "UnifiedGestureLayer",
                                "[Stage 21] Eraser input detected at ${down.position}. " +
                                    "Handling with eraser callbacks"
                            )
                            // Stage 21: 지우개 처리 로직 (지우개 콜백 호출)
                            onEraseMove(down.position)
                            down.consume()

                            var lastPosition = down.position
                            while (true) {
                                val event = awaitPointerEvent()
                                val changes = event.changes

                                // DOCUNOTE-101 Stage 7: 2-finger zoom/pan 처리
                                if (changes.size >= 2 && viewportManager != null) {
                                    onEraseEnd()
                                    Log.d("UnifiedGestureLayer", "[Stage 7] 2-finger detected (Eraser case), entering zoom/pan mode")

                                    // 2-finger zoom/pan 루프
                                    var isZoomPanActive = true
                                    while (isZoomPanActive) {
                                        val zoomPanEvent = awaitPointerEvent()
                                        val touchPointers = zoomPanEvent.changes.filter { it.pressed }

                                        if (touchPointers.size < 2) {
                                            isZoomPanActive = false
                                            onTransformChanged()
                                            Log.d("UnifiedGestureLayer", "[Stage 7] 2-finger ended (Eraser case)")
                                            break
                                        }

                                        val zoomChange = zoomPanEvent.calculateZoom()
                                        val panChange = zoomPanEvent.calculatePan()
                                        val centroid = zoomPanEvent.calculateCentroid(useCurrent = true)

                                        if (kotlin.math.abs(zoomChange - 1f) > 0.01f) {
                                            viewportManager.zoom(zoomChange, centroid.x, centroid.y)
                                        }

                                        val panDistance = kotlin.math.sqrt(panChange.x * panChange.x + panChange.y * panChange.y)
                                        if (panDistance > 1f) {
                                            val scale = viewportManager.getCurrentTransform().scale
                                            viewportManager.pan(-panChange.x / scale, -panChange.y / scale)
                                        }

                                        onTransformChanged()
                                        zoomPanEvent.changes.forEach { it.consume() }
                                    }
                                    break
                                }

                                if (changes.size > 1) {
                                    onEraseEnd()
                                    break
                                }

                                val change = changes.firstOrNull() ?: break
                                if (handwritingHandler.isPointerUp(change)) {
                                    onEraseEnd()
                                    break
                                }

                                if (change.pressed) {
                                    if (handwritingHandler.hasPositionChanged(lastPosition, change.position)) {
                                        onEraseMove(change.position)
                                        lastPosition = change.position
                                        change.consume()
                                    }
                                }
                            }
                        }

                        // Case 3: 터치 + TextInput → 핸들 히트 테스트 후 텍스트 제스처 처리 (Stage 12, DOCUNOTE-48 Stage 2)
                        isTouch && inputMode == InputMode.TextInput -> {
                            // DOCUNOTE-48 Stage 2: 핸들 히트 테스트
                            // DOCUNOTE-48 수정: currentSelectionState.value로 최신 상태 참조
                            // DOCUNOTE-101 Stage 23: Screen 좌표를 Content 좌표로 변환하여 핸들 히트 테스트
                            // selectionState.bounds는 Content 좌표이므로 터치 위치도 Content 좌표로 변환 필요
                            val screenPos = down.position
                            val transformState = viewportManager?.getCurrentTransform() ?: TransformState.IDENTITY
                            val (contentX, contentY) = transformState.screenToContent(screenPos.x, screenPos.y)
                            val contentTouchPosition = Offset(contentX, contentY)

                            val hitHandleType = SelectionHandleCalculator.getHitHandleType(
                                touchPosition = contentTouchPosition,
                                selectionState = currentSelectionState.value,
                                density = density
                            )

                            if (hitHandleType != null) {
                                // DOCUNOTE-48 Stage 3: 핸들 드래그 루프 구현
                                Log.d(
                                    "UnifiedGestureLayer",
                                    "[DOCUNOTE-48 Stage 3] Handle touch detected: handleType=$hitHandleType at ${down.position}"
                                )
                                onHandleDragStart(hitHandleType)
                                down.consume()

                                // Stage 3: 드래그 루프
                                var isDraggingHandle = true
                                var lastPosition = down.position

                                while (isDraggingHandle) {
                                    val event = awaitPointerEvent()
                                    val changes = event.changes

                                    // DOCUNOTE-101 Stage 7: 2-finger zoom/pan 처리
                                    if (changes.size >= 2 && viewportManager != null) {
                                        onHandleDragEnd(hitHandleType)
                                        isDraggingHandle = false
                                        Log.d("UnifiedGestureLayer", "[Stage 7] 2-finger detected (Handle drag case), entering zoom/pan mode")

                                        // 2-finger zoom/pan 루프
                                        var isZoomPanActive = true
                                        while (isZoomPanActive) {
                                            val zoomPanEvent = awaitPointerEvent()
                                            val touchPointers = zoomPanEvent.changes.filter { it.pressed }

                                            if (touchPointers.size < 2) {
                                                isZoomPanActive = false
                                                onTransformChanged()
                                                Log.d("UnifiedGestureLayer", "[Stage 7] 2-finger ended (Handle drag case)")
                                                break
                                            }

                                            val zoomChange = zoomPanEvent.calculateZoom()
                                            val panChange = zoomPanEvent.calculatePan()
                                            val centroid = zoomPanEvent.calculateCentroid(useCurrent = true)

                                            if (kotlin.math.abs(zoomChange - 1f) > 0.01f) {
                                                viewportManager.zoom(zoomChange, centroid.x, centroid.y)
                                            }

                                            val panDistance = kotlin.math.sqrt(panChange.x * panChange.x + panChange.y * panChange.y)
                                            if (panDistance > 1f) {
                                                val scale = viewportManager.getCurrentTransform().scale
                                                viewportManager.pan(-panChange.x / scale, -panChange.y / scale)
                                            }

                                            onTransformChanged()
                                            zoomPanEvent.changes.forEach { it.consume() }
                                        }
                                        break
                                    }

                                    // 멀티터치 감지 시 드래그 종료 (viewportManager가 없는 경우)
                                    if (changes.size > 1) {
                                        onHandleDragEnd(hitHandleType)
                                        isDraggingHandle = false
                                        break
                                    }

                                    val change = changes.firstOrNull() ?: break

                                    if (!change.pressed) {
                                        // 포인터 업: 드래그 종료
                                        onHandleDragEnd(hitHandleType)
                                        isDraggingHandle = false
                                        if (BuildConfig.DEBUG) {
                                            Log.d("UnifiedGestureLayer", "[DOCUNOTE-48 Stage 3] Handle drag ended: handleType=$hitHandleType")
                                        }
                                        break
                                    }

                                    // 포인터 이동: 드래그 업데이트
                                    if (change.position != lastPosition) {
                                        onHandleDrag(hitHandleType, change.position)
                                        lastPosition = change.position
                                        change.consume()

                                        if (BuildConfig.DEBUG) {
                                            Log.d("UnifiedGestureLayer", "[DOCUNOTE-48 Stage 3] Handle drag: handleType=$hitHandleType, position=${change.position}")
                                        }
                                    }
                                }
                            } else {
                                // 일반 텍스트 제스처 처리
                                Log.d(
                                    "UnifiedGestureLayer",
                                    "[Stage 12] Touch input (TextInput mode) detected at ${down.position}. " +
                                        "Handling with TextGestureHandler"
                                )
                                with(TextGestureHandler) {
                                    handleTextGestures(
                                        down = down,
                                        onTap = { offset ->
                                            if (BuildConfig.DEBUG) {
                                                Log.d("UnifiedGestureLayer", "[Stage 12] TextGestureHandler.onTap: $offset")
                                            }
                                            onTextTap(offset)
                                        },
                                        onLongPress = { offset ->
                                            if (BuildConfig.DEBUG) {
                                                Log.d("UnifiedGestureLayer", "[Stage 12] TextGestureHandler.onLongPress: $offset")
                                            }
                                            onTextLongPress(offset)
                                        },
                                        onDrag = { offset ->
                                            if (BuildConfig.DEBUG) {
                                                Log.d("UnifiedGestureLayer", "[Stage 12] TextGestureHandler.onDrag: $offset")
                                            }
                                            onTextDrag(offset)
                                        },
                                        onDragEnd = {
                                            if (BuildConfig.DEBUG) {
                                                Log.d("UnifiedGestureLayer", "[Stage 12] TextGestureHandler.onDragEnd")
                                            }
                                            onTextDragEnd()
                                        },
                                        // DOCUNOTE-101 Stage 10: 2-finger zoom/pan 지원
                                        viewportManager = viewportManager,
                                        onTransformChanged = onTransformChanged
                                    )
                                }
                            }
                        }

                        // Case 4: 터치 + HandwritingInput → 손글씨 입력
                        isTouch && inputMode == InputMode.HandwritingInput -> {
                            Log.d(
                                "UnifiedGestureLayer",
                                "[Stage 11] Touch input (HandwritingInput mode) detected at ${down.position}. " +
                                    "Handling with HandwritingGestureHandler"
                            )
                            val startPoint = handwritingHandler.createStrokePoint(down)
                            onHandwritingStart(startPoint)
                            down.consume()

                            var lastPosition = down.position
                            while (true) {
                                val event = awaitPointerEvent()
                                val changes = event.changes

                                // DOCUNOTE-101 Stage 7: 2-finger zoom/pan 처리
                                if (changes.size >= 2 && viewportManager != null) {
                                    onHandwritingEnd()
                                    Log.d("UnifiedGestureLayer", "[Stage 7] 2-finger detected (Touch + Handwriting case), entering zoom/pan mode")

                                    // 2-finger zoom/pan 루프
                                    var isZoomPanActive = true
                                    while (isZoomPanActive) {
                                        val zoomPanEvent = awaitPointerEvent()
                                        val touchPointers = zoomPanEvent.changes.filter { it.pressed }

                                        if (touchPointers.size < 2) {
                                            isZoomPanActive = false
                                            onTransformChanged()
                                            Log.d("UnifiedGestureLayer", "[Stage 7] 2-finger ended (Touch + Handwriting case)")
                                            break
                                        }

                                        val zoomChange = zoomPanEvent.calculateZoom()
                                        val panChange = zoomPanEvent.calculatePan()
                                        val centroid = zoomPanEvent.calculateCentroid(useCurrent = true)

                                        if (kotlin.math.abs(zoomChange - 1f) > 0.01f) {
                                            viewportManager.zoom(zoomChange, centroid.x, centroid.y)
                                        }

                                        val panDistance = kotlin.math.sqrt(panChange.x * panChange.x + panChange.y * panChange.y)
                                        if (panDistance > 1f) {
                                            val scale = viewportManager.getCurrentTransform().scale
                                            viewportManager.pan(-panChange.x / scale, -panChange.y / scale)
                                        }

                                        onTransformChanged()
                                        zoomPanEvent.changes.forEach { it.consume() }
                                    }
                                    break
                                }

                                if (changes.size > 1) {
                                    onHandwritingEnd()
                                    break
                                }

                                val change = changes.firstOrNull() ?: break
                                if (handwritingHandler.isPointerUp(change)) {
                                    onHandwritingEnd()
                                    break
                                }

                                if (change.pressed) {
                                    if (handwritingHandler.hasPositionChanged(lastPosition, change.position)) {
                                        val movePoint = handwritingHandler.createStrokePoint(change)
                                        onHandwritingMove(movePoint)
                                        lastPosition = change.position
                                        change.consume()
                                    }
                                }
                            }
                        }

                        // Case 5: 기타 입력 (마우스, 펜 시뮬레이터 등)
                        else -> {
                            Log.d(
                                "UnifiedGestureLayer",
                                "[Stage 12] Other input type detected: ${down.type} at ${down.position}, " +
                                    "InputMode=$inputMode. Handling with TextGestureHandler (fallback)"
                            )
                            // Stage 12: TextGestureHandler로 기본 처리 (TextInput 모드 가정)
                            with(TextGestureHandler) {
                                handleTextGestures(
                                    down = down,
                                    onTap = { offset ->
                                        if (BuildConfig.DEBUG) {
                                            Log.d("UnifiedGestureLayer", "[Stage 12] TextGestureHandler.onTap (fallback): $offset")
                                        }
                                        onTextTap(offset)
                                    },
                                    onLongPress = { offset ->
                                        if (BuildConfig.DEBUG) {
                                            Log.d("UnifiedGestureLayer", "[Stage 12] TextGestureHandler.onLongPress (fallback): $offset")
                                        }
                                        onTextLongPress(offset)
                                    },
                                    onDrag = { offset ->
                                        if (BuildConfig.DEBUG) {
                                            Log.d("UnifiedGestureLayer", "[Stage 12] TextGestureHandler.onDrag (fallback): $offset")
                                        }
                                        onTextDrag(offset)
                                    },
                                    onDragEnd = {
                                        if (BuildConfig.DEBUG) {
                                            Log.d("UnifiedGestureLayer", "[Stage 12] TextGestureHandler.onDragEnd (fallback)")
                                        }
                                        onTextDragEnd()
                                    },
                                    // DOCUNOTE-101 Stage 10: 2-finger zoom/pan 지원
                                    viewportManager = viewportManager,
                                    onTransformChanged = onTransformChanged
                                )
                            }
                        }
                    }
                }
            }
    ) {
        // 렌더링 레이어는 Stage 13에서 통합
    }
}

// ============================================================================
// DOCUNOTE-105: GestureManager 통합을 위한 헬퍼 함수들
// Stage 1: 이벤트 변환 함수 및 GestureCallbacks
// ============================================================================

/**
 * 제스처 처리 결과를 전달받는 콜백 그룹.
 *
 * UnifiedGestureLayer의 콜백 파라미터들을 캡슐화하여
 * dispatchActions 함수에 전달합니다.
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
 * @property onTransformChanged Transform 변경 콜백 (재렌더링 요청)
 */
data class GestureCallbacks(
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
    val onTransformChanged: () -> Unit
)

/**
 * PointerInputChange를 GestureEvent.PointerDown으로 변환합니다.
 *
 * Compose의 PointerInputChange를 GestureManager가 처리할 수 있는
 * GestureEvent.PointerDown으로 변환합니다.
 *
 * @return 변환된 GestureEvent.PointerDown
 */
private fun PointerInputChange.toPointerDown(): GestureEvent.PointerDown {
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
private fun PointerEvent.toGestureEvent(primaryPointerId: Long): GestureEvent {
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
private fun createGestureContext(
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

    // selection HandleType -> gesture HandleType 변환
    val gestureHandleType = hitHandleType?.toGestureHandleType()

    return GestureContext(
        inputMode = inputMode,
        penType = penConfig.penType,
        handleHitResult = gestureHandleType,
        pointerType = change.type
    )
}

/**
 * selection HandleType을 gesture HandleType으로 변환합니다.
 *
 * presentation/compose/selection/HandleType (typealias)에서
 * presentation/input/gesture/HandleType으로 변환합니다.
 * 실제로 둘은 같은 타입이지만, 명시적 변환으로 코드 의도를 명확히 합니다.
 *
 * @return gesture 패키지의 HandleType
 */
private fun HandleType.toGestureHandleType(): com.starpiece.docunote.presentation.input.gesture.HandleType {
    return when (this) {
        HandleType.START -> com.starpiece.docunote.presentation.input.gesture.HandleType.START
        HandleType.END -> com.starpiece.docunote.presentation.input.gesture.HandleType.END
    }
}

/**
 * gesture HandleType을 selection HandleType으로 변환합니다.
 *
 * presentation/input/gesture/HandleType에서
 * presentation/compose/selection/HandleType (typealias)으로 변환합니다.
 * 실제로 둘은 같은 타입이지만, 명시적 변환으로 코드 의도를 명확히 합니다.
 *
 * @return selection 패키지의 HandleType (typealias)
 */
private fun com.starpiece.docunote.presentation.input.gesture.HandleType.toSelectionHandleType(): HandleType {
    return when (this) {
        com.starpiece.docunote.presentation.input.gesture.HandleType.START -> HandleType.START
        com.starpiece.docunote.presentation.input.gesture.HandleType.END -> HandleType.END
    }
}

// ============================================================================
// DOCUNOTE-105: Stage 2 - 액션 디스패처 (dispatchActions)
// Stage 3 - 메인 이벤트 루프에서 사용
// ============================================================================

/**
 * GestureAction 목록을 적절한 콜백으로 디스패치합니다.
 *
 * GestureManager가 반환한 액션들을 순회하며, 각 액션 타입에 맞는
 * 콜백을 호출합니다. ZoomPan 액션은 ViewportManager를 직접 호출하고,
 * Handwriting 액션은 HandwritingGestureHandler로 좌표 변환 후 콜백을 호출합니다.
 *
 * @param actions GestureManager가 반환한 액션 목록
 * @param callbacks 제스처 처리 콜백 그룹
 * @param viewportManager 뷰포트 매니저 (ZoomPan 처리용, null이면 ZoomPan 무시)
 * @param handwritingHandler 손글씨 제스처 핸들러 (좌표 변환용)
 * @param lastPointerChange 마지막 PointerInputChange (손글씨 StrokePoint 생성용)
 */
private fun dispatchActions(
    actions: List<com.starpiece.docunote.presentation.input.gesture.GestureAction>,
    callbacks: GestureCallbacks,
    viewportManager: ViewportManager?,
    handwritingHandler: HandwritingGestureHandler,
    lastPointerChange: PointerInputChange?
) {
    actions.forEach { action ->
        when (action) {
            // ==================== Text 액션 ====================
            is com.starpiece.docunote.presentation.input.gesture.GestureAction.Tap -> {
                callbacks.onTextTap(action.position)
            }
            is com.starpiece.docunote.presentation.input.gesture.GestureAction.LongPress -> {
                callbacks.onTextLongPress(action.position)
            }
            is com.starpiece.docunote.presentation.input.gesture.GestureAction.DragStart -> {
                // DragStart는 선택적 처리 - 현재 사용하지 않음
                // 향후 필요 시 콜백 추가 가능
            }
            is com.starpiece.docunote.presentation.input.gesture.GestureAction.Drag -> {
                callbacks.onTextDrag(action.position)
            }
            is com.starpiece.docunote.presentation.input.gesture.GestureAction.DragEnd -> {
                callbacks.onTextDragEnd()
            }

            // ==================== ZoomPan 액션 ====================
            is com.starpiece.docunote.presentation.input.gesture.GestureAction.Zoom -> {
                viewportManager?.zoom(action.factor, action.centroid.x, action.centroid.y)
            }
            is com.starpiece.docunote.presentation.input.gesture.GestureAction.Pan -> {
                viewportManager?.let { vm ->
                    val scale = vm.getCurrentTransform().scale
                    // Pan delta를 현재 스케일로 보정
                    vm.pan(-action.delta.x / scale, -action.delta.y / scale)
                }
            }

            // ==================== Handwriting 액션 ====================
            is com.starpiece.docunote.presentation.input.gesture.GestureAction.HandwritingStart -> {
                // GestureManager의 StrokePoint 대신 HandwritingGestureHandler로 정확한 좌표 변환
                lastPointerChange?.let { change ->
                    val point = handwritingHandler.createStrokePoint(change)
                    callbacks.onHandwritingStart(point)
                }
            }
            is com.starpiece.docunote.presentation.input.gesture.GestureAction.HandwritingMove -> {
                lastPointerChange?.let { change ->
                    val point = handwritingHandler.createStrokePoint(change)
                    callbacks.onHandwritingMove(point)
                }
            }
            is com.starpiece.docunote.presentation.input.gesture.GestureAction.HandwritingEnd -> {
                callbacks.onHandwritingEnd()
            }

            // ==================== Eraser 액션 ====================
            is com.starpiece.docunote.presentation.input.gesture.GestureAction.EraseMove -> {
                callbacks.onEraseMove(action.position)
            }
            is com.starpiece.docunote.presentation.input.gesture.GestureAction.EraseEnd -> {
                callbacks.onEraseEnd()
            }

            // ==================== Handle 액션 ====================
            is com.starpiece.docunote.presentation.input.gesture.GestureAction.HandleDragStart -> {
                val selectionHandleType = action.handleType.toSelectionHandleType()
                callbacks.onHandleDragStart(selectionHandleType)
            }
            is com.starpiece.docunote.presentation.input.gesture.GestureAction.HandleDrag -> {
                val selectionHandleType = action.handleType.toSelectionHandleType()
                callbacks.onHandleDrag(selectionHandleType, action.position)
            }
            is com.starpiece.docunote.presentation.input.gesture.GestureAction.HandleDragEnd -> {
                val selectionHandleType = action.handleType.toSelectionHandleType()
                callbacks.onHandleDragEnd(selectionHandleType)
            }

            // ==================== Utility ====================
            is com.starpiece.docunote.presentation.input.gesture.GestureAction.NoAction -> {
                // 액션 없음 - 무시
            }
        }
    }
}

// ============================================================================
// DOCUNOTE-105: Stage 3 - 메인 이벤트 루프 (Timeout 포함)
// ============================================================================

/**
 * GestureManager 기반 메인 이벤트 루프를 처리합니다.
 *
 * awaitEachGesture 내부에서 호출되며, 제스처 상태 머신을 통해
 * 모든 포인터 이벤트를 처리합니다. Long Press 타임아웃을 포함하여
 * Tap, LongPress, Drag, Handwriting, Erasing, ZoomPan 등 모든 제스처를 지원합니다.
 *
 * ## 처리 흐름
 *
 * 1. GestureContext 생성 (입력 모드, 펜 타입, 핸들 히트 테스트 결과)
 * 2. PointerDown 이벤트 처리
 * 3. Long Press 타임아웃 설정 (SingleTouch 상태일 때만)
 * 4. 이벤트 루프: 상태가 Idle이 될 때까지 반복
 *    - withTimeoutOrNull로 Long Press 감지
 *    - PointerEvent를 GestureEvent로 변환
 *    - GestureManager.processEvent() 호출
 *    - 액션 디스패치
 *    - Transform 변경 알림 (ZoomPan 상태)
 *
 * ## Long Press 타임아웃
 *
 * SingleTouch 상태에서 ViewConfiguration.longPressTimeoutMillis 동안
 * 포인터 이벤트가 없으면 Long Press로 간주합니다.
 *
 * ## 2-finger 우선순위
 *
 * GestureManager 내부에서 2-finger 이벤트를 최우선 처리하므로,
 * 어떤 상태에서든 2-finger 제스처 시 즉시 ZoomPan으로 전이됩니다.
 *
 * @param down 첫 번째 포인터 다운 이벤트
 * @param gestureManager 제스처 상태 머신
 * @param context 제스처 컨텍스트 (입력 모드, 펜 타입, 핸들 히트 결과)
 * @param callbacks 제스처 처리 콜백 그룹
 * @param viewportManager 뷰포트 매니저 (ZoomPan 처리용)
 * @param handwritingHandler 손글씨 제스처 핸들러 (좌표 변환용)
 * @param longPressTimeoutMillis Long Press 타임아웃 (밀리초)
 */
/**
 * Long Press 타임아웃과 함께 PointerEvent를 대기합니다.
 *
 * AwaitPointerEventScope는 restricted coroutine scope이므로 withTimeoutOrNull을 직접 사용할 수 없습니다.
 * 이 함수는 이벤트 도착 후 경과 시간을 체크하여 타임아웃을 판단합니다.
 *
 * @param startTime 제스처 시작 시각
 * @param timeoutMillis 타임아웃 시간 (밀리초)
 * @return Pair(PointerEvent?, isTimeout) - 이벤트와 타임아웃 여부
 */
private suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope.awaitPointerEventWithTimeout(
    startTime: Long,
    timeoutMillis: Long
): Pair<PointerEvent?, Boolean> {
    val elapsed = System.currentTimeMillis() - startTime

    // 이미 타임아웃 시간 경과
    if (elapsed >= timeoutMillis) {
        return null to true
    }

    // 이벤트 대기 (이벤트가 올 때까지 suspend)
    val event = awaitPointerEvent()
    val currentElapsed = System.currentTimeMillis() - startTime

    // 이벤트 도착 시점에 타임아웃 체크
    return if (currentElapsed >= timeoutMillis) {
        event to true
    } else {
        event to false
    }
}

@Suppress("LongMethod")
private suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope.processGestureLoop(
    down: PointerInputChange,
    gestureManager: com.starpiece.docunote.presentation.input.gesture.GestureManager,
    context: GestureContext,
    callbacks: GestureCallbacks,
    viewportManager: ViewportManager?,
    handwritingHandler: HandwritingGestureHandler,
    longPressTimeoutMillis: Long
) {
    // 1. PointerDown 처리
    val downEvent = down.toPointerDown()
    var result = gestureManager.processEvent(downEvent, context)
    dispatchActions(result.actions, callbacks, viewportManager, handwritingHandler, down)
    down.consume()

    var lastChange: PointerInputChange = down

    // 2. Long Press 타임아웃 설정
    val startTime = System.currentTimeMillis()
    var longPressHandled = false

    // 3. 이벤트 루프: 상태가 Idle이 될 때까지 반복
    while (result.newState != com.starpiece.docunote.presentation.input.gesture.GestureState.Idle) {
        // 3-1. 이벤트 대기 (SingleTouch 상태에서만 타임아웃 체크)
        val (pointerEvent, isTimeout) = if (
            result.newState is com.starpiece.docunote.presentation.input.gesture.GestureState.SingleTouch &&
            !longPressHandled
        ) {
            awaitPointerEventWithTimeout(startTime, longPressTimeoutMillis)
        } else {
            awaitPointerEvent() to false
        }

        // 3-2. 이벤트 변환
        val gestureEvent: GestureEvent

        when {
            // 타임아웃 발생 (이벤트 없음)
            isTimeout && pointerEvent == null -> {
                longPressHandled = true
                gestureEvent = GestureEvent.Timeout(TimeoutType.LONG_PRESS, down.position)
            }
            // 타임아웃 발생 (이벤트 있음) - 타임아웃 우선 처리
            isTimeout && pointerEvent != null -> {
                // 이벤트보다 타임아웃을 먼저 처리
                // 다음 루프에서 이벤트 처리됨 (현재 이벤트는 소비하지 않음)
                longPressHandled = true
                gestureEvent = GestureEvent.Timeout(TimeoutType.LONG_PRESS, down.position)
            }
            // 정상 이벤트
            pointerEvent != null -> {
                lastChange = pointerEvent.changes.firstOrNull() ?: lastChange
                gestureEvent = pointerEvent.toGestureEvent(down.id.value)
            }
            // 예외 케이스: 이벤트 없음 (타임아웃 아님) - 발생하지 않아야 함
            else -> {
                gestureEvent = GestureEvent.Timeout(TimeoutType.LONG_PRESS, down.position)
            }
        }

        // 3-3. 상태 처리
        result = gestureManager.processEvent(gestureEvent, context)
        dispatchActions(result.actions, callbacks, viewportManager, handwritingHandler, lastChange)

        // 3-4. Transform 변경 알림 (ZoomPan 상태 또는 Zoom/Pan 액션 발생 시)
        if (result.newState is com.starpiece.docunote.presentation.input.gesture.GestureState.ZoomPan ||
            result.actions.any {
                it is com.starpiece.docunote.presentation.input.gesture.GestureAction.Zoom ||
                    it is com.starpiece.docunote.presentation.input.gesture.GestureAction.Pan
            }
        ) {
            callbacks.onTransformChanged()
        }

        // 3-5. 이벤트 소비 (타임아웃 + 이벤트 있음 케이스에서는 이벤트 소비하지 않음)
        if (!isTimeout) {
            pointerEvent?.changes?.forEach { it.consume() }
        }
    }
}

