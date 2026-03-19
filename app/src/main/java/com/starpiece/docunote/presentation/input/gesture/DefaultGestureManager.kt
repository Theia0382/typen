package com.starpiece.docunote.presentation.input.gesture

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerType
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * GestureManager의 기본 구현체.
 *
 * Pure State Machine 패턴으로 상태 전이 로직을 캡슐화합니다.
 * 타이머 관리, 이벤트 수집, 액션 디스패치는 호출자(UnifiedGestureLayer)가 담당합니다.
 *
 * ## 2-finger 우선순위
 *
 * [processEvent] 최상단에서 2-finger 이벤트를 감지하고,
 * 어떤 상태에서든 즉시 ZoomPan으로 전이합니다.
 *
 * ## 상태 전이 흐름
 *
 * 1. 2-finger 우선순위 체크 ([shouldTransitionToZoomPan])
 * 2. 현재 상태별 핸들러 호출 (handleXxxState)
 * 3. 새 상태와 액션 반환 ([GestureResult])
 *
 * ## 설계 원칙
 *
 * - **SRP**: 상태 전이 로직만 담당, 타이머/콜백/UI는 외부 책임
 * - **DIP**: GestureManager 인터페이스 구현
 * - **Exhaustive When**: 모든 상태/이벤트 조합 명시적 처리
 * - **Stateless Logic**: 상태 변경은 _currentState만, 나머지는 순수 함수
 *
 * @see GestureManager 인터페이스 정의
 * @see GestureConflictResolver 2-finger 충돌 해결
 * @see GestureResult 전이 결과
 */
class DefaultGestureManager : GestureManager {

    /**
     * 현재 상태를 저장하는 내부 변수.
     *
     * 외부에서는 [currentState] 프로퍼티로만 접근 가능합니다.
     */
    private var _currentState: GestureState = GestureState.Idle

    /**
     * 현재 상태.
     *
     * 읽기 전용으로 외부에서 상태 조회에 사용합니다.
     * 상태 변경은 [processEvent]를 통해서만 가능합니다.
     */
    override val currentState: GestureState
        get() = _currentState

    /**
     * 이벤트를 처리하고 상태 전이 결과를 반환합니다.
     *
     * ## 처리 순서
     *
     * 1. **2-finger 최우선 처리**: 2-finger 이벤트가 감지되면 즉시 ZoomPan으로 전이
     * 2. **상태별 핸들러 호출**: 현재 상태에 맞는 핸들러에서 전이 로직 처리
     * 3. **상태 업데이트**: 결과의 newState로 _currentState 업데이트
     *
     * @param event 처리할 제스처 이벤트
     * @param context 전이 결정에 필요한 컨텍스트 정보
     * @return 새 상태와 발생한 액션 목록을 포함한 결과
     */
    override fun processEvent(
        event: GestureEvent,
        context: GestureContext
    ): GestureResult {
        // 1. 2-finger 최우선 처리
        if (shouldTransitionToZoomPan(event)) {
            return handleTransitionToZoomPan(event)
        }

        // 2. 현재 상태별 처리
        val result = when (val state = _currentState) {
            is GestureState.Idle -> handleIdleState(event, context)
            is GestureState.SingleTouch -> handleSingleTouchState(event, context, state)
            is GestureState.LongPressDetected -> handleLongPressDetectedState(event, context, state)
            is GestureState.Dragging -> handleDraggingState(event, context, state)
            is GestureState.ZoomPan -> handleZoomPanState(event, context, state)
            is GestureState.Handwriting -> handleHandwritingState(event, context, state)
            is GestureState.Erasing -> handleErasingState(event, context, state)
            is GestureState.HandleDragging -> handleHandleDraggingState(event, context, state)
            is GestureState.ShapeDrawing -> handleShapeDrawingState(event, context, state)
        }

        // 3. 상태 업데이트
        _currentState = result.newState
        return result
    }

    /**
     * 상태를 Idle로 리셋합니다.
     *
     * 다음 상황에서 사용합니다:
     * - 제스처 취소 (예: 화면 밖으로 손가락 이동)
     * - 화면 전환
     * - 입력 모드 변경
     * - 에러 복구
     *
     * 리셋 시 현재 상태에 따른 종료 액션은 발생하지 않습니다.
     */
    override fun reset() {
        _currentState = GestureState.Idle
    }

    // ==================== 2-finger 우선순위 처리 ====================

    /**
     * 2-finger 제스처로 전이해야 하는지 판단합니다.
     *
     * 다음 조건 중 하나라도 만족하면 2-finger 제스처로 전이합니다:
     * - [GestureEvent.MultiFingerMove]: pointerCount >= 2
     * - [GestureEvent.PointerMove]: pointerCount >= 2
     *
     * @param event 처리할 이벤트
     * @return 2-finger 제스처로 전이해야 하면 true
     */
    private fun shouldTransitionToZoomPan(event: GestureEvent): Boolean {
        return when (event) {
            is GestureEvent.MultiFingerMove -> event.pointerCount >= 2
            is GestureEvent.PointerMove -> event.pointerCount >= 2
            else -> false
        }
    }

    /**
     * 2-finger 제스처로 전이합니다.
     *
     * 현재 상태에 따라 적절한 종료 액션을 발생시키고,
     * ZoomPan 상태로 전이하며 Zoom/Pan 액션을 생성합니다.
     *
     * ## 처리 흐름
     *
     * 1. [GestureConflictResolver]로 현재 제스처 종료 액션 획득
     * 2. 이벤트 타입에 따라 Zoom/Pan 액션 생성
     * 3. ZoomPan 상태로 전이
     * 4. 종료 액션 + Zoom/Pan 액션 반환
     *
     * @param event 2-finger 이벤트 (MultiFingerMove 또는 PointerMove)
     * @return ZoomPan 상태 전이 결과
     */
    private fun handleTransitionToZoomPan(event: GestureEvent): GestureResult {
        // 1. 기존 제스처 종료 액션
        val endActions = GestureConflictResolver.resolveConflict(_currentState)

        // 2. ZoomPan 액션 생성
        val zoomPanActions = when (event) {
            is GestureEvent.MultiFingerMove -> buildList {
                if (event.zoomChange != 1.0f) {
                    add(GestureAction.Zoom(event.zoomChange, event.centroid))
                }
                if (event.panChange != Offset.Zero) {
                    add(GestureAction.Pan(event.panChange))
                }
            }
            else -> emptyList()
        }

        // 3. ZoomPan 상태 생성
        val newState = when (event) {
            is GestureEvent.MultiFingerMove -> GestureState.ZoomPan(
                initialCentroid = event.centroid,
                previousCentroid = event.centroid
            )
            is GestureEvent.PointerMove -> GestureState.ZoomPan(
                initialCentroid = event.position,
                previousCentroid = event.position
            )
            else -> GestureState.ZoomPan(
                initialCentroid = Offset.Zero,
                previousCentroid = Offset.Zero
            )
        }

        // 4. 상태 업데이트 및 결과 반환
        _currentState = newState
        return GestureResult(
            newState = newState,
            actions = endActions + zoomPanActions
        )
    }

    // ==================== 상태별 핸들러 (Stage 4-8에서 구현) ====================

    /**
     * Idle 상태에서의 이벤트 처리.
     *
     * ## 상태 전이 규칙
     *
     * | Event | Context Condition | Next State | Actions |
     * |-------|-------------------|------------|---------|
     * | PointerDown | Touch + TextInput + handleHit != null | HandleDragging | [HandleDragStart] |
     * | PointerDown | Touch + TextInput | SingleTouch | [] |
     * | PointerDown | Touch + HandwritingInput | Handwriting | [HandwritingStart] |
     * | PointerDown | Stylus + penType=ERASER | Erasing | [EraseMove] |
     * | PointerDown | Stylus (else) | Handwriting | [HandwritingStart] |
     * | PointerDown | Eraser (PointerType) | Erasing | [EraseMove] |
     * | 기타 이벤트 | - | Idle | [NoAction] |
     *
     * @param event 처리할 이벤트
     * @param context 전이 컨텍스트
     * @return 전이 결과
     */
    private fun handleIdleState(
        event: GestureEvent,
        context: GestureContext
    ): GestureResult {
        return when (event) {
            is GestureEvent.PointerDown -> handleIdlePointerDown(event, context)
            else -> GestureResult.noChange(_currentState)
        }
    }

    /**
     * Idle 상태에서 PointerDown 이벤트 처리.
     *
     * PointerType과 InputMode에 따라 적절한 상태로 전이합니다.
     *
     * ## 처리 우선순위
     *
     * 1. PointerType.Eraser: 항상 Erasing 상태로 전이
     * 2. PointerType.Stylus: penType에 따라 Erasing 또는 Handwriting
     * 3. PointerType.Touch/Mouse: inputMode에 따라 분기
     *    - handleHitResult != null: HandleDragging
     *    - TextInput: SingleTouch
     *    - HandwritingInput: Handwriting
     *
     * @param event PointerDown 이벤트
     * @param context 전이 컨텍스트
     * @return 전이 결과
     */
    private fun handleIdlePointerDown(
        event: GestureEvent.PointerDown,
        context: GestureContext
    ): GestureResult {
        return when (event.pointerType) {
            // 1. PointerType.Eraser: 항상 Erasing 상태로 전이
            PointerType.Eraser -> {
                GestureResult(
                    newState = GestureState.Erasing(lastPosition = event.position),
                    actions = listOf(GestureAction.EraseMove(event.position))
                )
            }

            // 2. PointerType.Stylus: penType에 따라 분기
            PointerType.Stylus -> {
                if (context.isEraserMode()) {
                    GestureResult(
                        newState = GestureState.Erasing(lastPosition = event.position),
                        actions = listOf(GestureAction.EraseMove(event.position))
                    )
                } else {
                    // Handwriting 시작
                    GestureResult(
                        newState = GestureState.Handwriting(
                            startPosition = event.position,
                            lastPosition = event.position,
                            pointerType = event.pointerType
                        ),
                        actions = listOf(
                            GestureAction.HandwritingStart(event.position, event.pressure)
                        )
                    )
                }
            }

            // 3. PointerType.Touch/Mouse: inputMode에 따라 분기
            PointerType.Touch, PointerType.Mouse -> {
                when {
                    // 3-1. Handle 히트 테스트 성공
                    context.handleHitResult != null -> {
                        GestureResult(
                            newState = GestureState.HandleDragging(
                                handleType = context.handleHitResult,
                                startPosition = event.position,
                                currentPosition = event.position
                            ),
                            actions = listOf(GestureAction.HandleDragStart(context.handleHitResult))
                        )
                    }

                    // 3-2. TextInput 모드
                    context.isTextInputMode() -> {
                        GestureResult.transitionOnly(
                            GestureState.SingleTouch(
                                downPosition = event.position,
                                downTime = event.timestamp,
                                pointerType = event.pointerType,
                                pointerId = event.pointerId
                            )
                        )
                    }

                    // 3-3. HandwritingInput 모드
                    context.isHandwritingMode() -> {
                        GestureResult(
                            newState = GestureState.Handwriting(
                                startPosition = event.position,
                                lastPosition = event.position,
                                pointerType = event.pointerType
                            ),
                            actions = listOf(
                                GestureAction.HandwritingStart(event.position, event.pressure)
                            )
                        )
                    }

                    // 3-4. ShapeDrawing 모드
                    context.isShapeDrawingMode() -> {
                        GestureResult(
                            newState = GestureState.ShapeDrawing(
                                startPosition = event.position,
                                lastPosition = event.position,
                                pointerType = event.pointerType
                            ),
                            actions = listOf(
                                GestureAction.ShapeDrawStart(event.position)
                            )
                        )
                    }

                    // 3-5. 기타: 상태 유지
                    else -> GestureResult.noChange(_currentState)
                }
            }

            // 4. Unknown PointerType: 상태 유지
            else -> GestureResult.noChange(_currentState)
        }
    }

    // ==================== 헬퍼 메서드 ====================

    /**
     * 두 점 사이의 유클리드 거리를 계산합니다.
     *
     * 드래그 threshold 판단에 사용됩니다.
     *
     * @param from 시작 좌표
     * @param to 끝 좌표
     * @return 두 점 사이의 픽셀 거리
     */
    private fun calculateDistance(from: Offset, to: Offset): Float {
        return sqrt((to.x - from.x).pow(2) + (to.y - from.y).pow(2))
    }

    companion object {
        /**
         * 드래그 시작 판정 threshold (픽셀 단위).
         *
         * 포인터가 이 거리 이상 이동하면 드래그로 판정합니다.
         * Android 기본값은 보통 8~16dp이며, 여기서는 10px을 사용합니다.
         */
        private const val DRAG_THRESHOLD = 10f
    }

    /**
     * SingleTouch 상태에서의 이벤트 처리.
     *
     * 단일 터치가 감지된 후 제스처 종류를 결정하는 상태입니다.
     * 터치 지속 시간, 이동 거리에 따라 Tap, LongPress, Drag로 분기합니다.
     *
     * ## 상태 전이 규칙
     *
     * | Event | Context Condition | Next State | Actions |
     * |-------|-------------------|------------|---------|
     * | PointerUp | - | Idle | [Tap] |
     * | Timeout | LONG_PRESS | LongPressDetected | [LongPress] |
     * | PointerMove | threshold exceeded | Dragging | [DragStart, Drag] |
     * | PointerMove | threshold not exceeded | SingleTouch (유지) | [] |
     * | 기타 | - | SingleTouch (유지) | [] |
     *
     * @param event 처리할 이벤트
     * @param context 전이 컨텍스트
     * @param state 현재 SingleTouch 상태
     * @return 전이 결과
     */
    private fun handleSingleTouchState(
        event: GestureEvent,
        context: GestureContext,
        state: GestureState.SingleTouch
    ): GestureResult {
        return when (event) {
            // 1. PointerUp: Tap 액션 발생 후 Idle로 전이
            is GestureEvent.PointerUp -> {
                GestureResult(
                    newState = GestureState.Idle,
                    actions = listOf(GestureAction.Tap(event.position))
                )
            }

            // 2. Timeout: Long Press 타임아웃이면 LongPressDetected로 전이
            is GestureEvent.Timeout -> {
                if (event.timeoutType == TimeoutType.LONG_PRESS) {
                    GestureResult(
                        newState = GestureState.LongPressDetected(position = event.position),
                        actions = listOf(GestureAction.LongPress(event.position))
                    )
                } else {
                    GestureResult.noChange(_currentState)
                }
            }

            // 3. PointerMove: threshold 초과 시 Dragging으로 전이
            is GestureEvent.PointerMove -> {
                val distance = calculateDistance(state.downPosition, event.position)
                if (distance > DRAG_THRESHOLD) {
                    GestureResult(
                        newState = GestureState.Dragging(
                            startPosition = state.downPosition,
                            currentPosition = event.position
                        ),
                        actions = listOf(
                            GestureAction.DragStart(state.downPosition),
                            GestureAction.Drag(event.position)
                        )
                    )
                } else {
                    // threshold 미달, 상태 유지
                    GestureResult.noChange(_currentState)
                }
            }

            // 4. 기타 이벤트: 상태 유지
            else -> GestureResult.noChange(_currentState)
        }
    }

    /**
     * LongPressDetected 상태에서의 이벤트 처리.
     *
     * Long Press가 감지된 후 드래그로 전환하거나 종료하는 상태입니다.
     * 텍스트 선택 모드에서 손가락을 움직이면 선택 영역이 확장됩니다.
     *
     * ## 상태 전이 규칙
     *
     * | Event | Context Condition | Next State | Actions |
     * |-------|-------------------|------------|---------|
     * | PointerMove | - | Dragging | [Drag] |
     * | PointerUp | - | Idle | [DragEnd] |
     * | 기타 | - | LongPressDetected (유지) | [] |
     *
     * ## 설계 결정
     *
     * LongPress 후 드래그 없이 손가락을 떼면 DragEnd 액션을 발생시킵니다.
     * 이는 선택 모드가 활성화되었다가 종료되는 것을 나타냅니다.
     *
     * @param event 처리할 이벤트
     * @param context 전이 컨텍스트
     * @param state 현재 LongPressDetected 상태
     * @return 전이 결과
     */
    private fun handleLongPressDetectedState(
        event: GestureEvent,
        context: GestureContext,
        state: GestureState.LongPressDetected
    ): GestureResult {
        return when (event) {
            // 1. PointerMove: Dragging으로 전이, Drag 액션 발생
            is GestureEvent.PointerMove -> {
                GestureResult(
                    newState = GestureState.Dragging(
                        startPosition = state.position,
                        currentPosition = event.position
                    ),
                    actions = listOf(GestureAction.Drag(event.position))
                )
            }

            // 2. PointerUp: LongPress 후 드래그 없이 손가락 뗌
            is GestureEvent.PointerUp -> {
                GestureResult(
                    newState = GestureState.Idle,
                    actions = listOf(GestureAction.DragEnd)
                )
            }

            // 3. 기타 이벤트: 상태 유지
            else -> GestureResult.noChange(_currentState)
        }
    }

    /**
     * Dragging 상태에서의 이벤트 처리.
     *
     * 텍스트 선택 영역 드래그 중 이벤트를 처리합니다.
     *
     * ## 상태 전이 규칙
     *
     * | Event | Next State | Actions |
     * |-------|------------|---------|
     * | PointerMove | Dragging (currentPosition 업데이트) | [Drag] |
     * | PointerUp | Idle | [DragEnd] |
     * | 기타 이벤트 | Dragging (유지) | [] |
     *
     * @param event 처리할 이벤트
     * @param context 전이 컨텍스트
     * @param state 현재 Dragging 상태
     * @return 전이 결과
     */
    private fun handleDraggingState(
        event: GestureEvent,
        context: GestureContext,
        state: GestureState.Dragging
    ): GestureResult {
        return when (event) {
            // 드래그 진행: currentPosition 업데이트, Drag 액션 발생
            is GestureEvent.PointerMove -> {
                GestureResult(
                    newState = GestureState.Dragging(
                        startPosition = state.startPosition,
                        currentPosition = event.position
                    ),
                    actions = listOf(GestureAction.Drag(event.position))
                )
            }

            // 드래그 종료: Idle 상태로 전이, DragEnd 액션 발생
            is GestureEvent.PointerUp -> {
                GestureResult(
                    newState = GestureState.Idle,
                    actions = listOf(GestureAction.DragEnd)
                )
            }

            // 기타 이벤트: 상태 유지
            else -> GestureResult.noChange(_currentState)
        }
    }

    /**
     * ZoomPan 상태에서의 이벤트 처리.
     *
     * ## 상태 전이 규칙
     *
     * | Event | Context Condition | Next State | Actions |
     * |-------|-------------------|------------|---------|
     * | MultiFingerMove | - | ZoomPan | [Zoom, Pan] |
     * | PointerUp | remainingPointerCount < 2 | Idle | [] |
     * | PointerUp | remainingPointerCount >= 2 | ZoomPan | [NoAction] |
     * | 기타 이벤트 | - | ZoomPan | [NoAction] |
     *
     * ## 주의사항
     *
     * ZoomPan으로의 전이는 [handleTransitionToZoomPan]에서 처리합니다.
     * 이 핸들러는 이미 ZoomPan 상태일 때의 이벤트 처리만 담당합니다.
     *
     * @param event 처리할 이벤트
     * @param context 전이 컨텍스트
     * @param state 현재 ZoomPan 상태
     * @return 전이 결과
     */
    private fun handleZoomPanState(
        event: GestureEvent,
        context: GestureContext,
        state: GestureState.ZoomPan
    ): GestureResult {
        return when (event) {
            is GestureEvent.MultiFingerMove -> {
                // ZoomPan 진행
                val actions = buildList {
                    if (event.zoomChange != 1.0f) {
                        add(GestureAction.Zoom(event.zoomChange, event.centroid))
                    }
                    if (event.panChange != Offset.Zero) {
                        add(GestureAction.Pan(event.panChange))
                    }
                }
                GestureResult(
                    newState = GestureState.ZoomPan(
                        initialCentroid = state.initialCentroid,
                        previousCentroid = event.centroid
                    ),
                    actions = actions.ifEmpty { listOf(GestureAction.NoAction) }
                )
            }
            is GestureEvent.PointerUp -> {
                // 손가락 수 감소
                if (event.remainingPointerCount < 2) {
                    // 2개 미만이면 ZoomPan 종료
                    GestureResult.transitionOnly(GestureState.Idle)
                } else {
                    // 아직 2개 이상이면 유지
                    GestureResult.noChange(_currentState)
                }
            }
            else -> GestureResult.noChange(_currentState)
        }
    }

    /**
     * Handwriting 상태에서의 이벤트 처리.
     *
     * 손글씨 입력 중 PointerMove/PointerUp 이벤트를 처리합니다.
     *
     * ## 상태 전이 규칙
     *
     * | Event | Context Condition | Next State | Actions |
     * |-------|-------------------|------------|---------|
     * | PointerMove | - | Handwriting | [HandwritingMove] |
     * | PointerUp | - | Idle | [HandwritingEnd] |
     * | 기타 이벤트 | - | Handwriting | [NoAction] |
     *
     * @param event 처리할 이벤트
     * @param context 전이 컨텍스트
     * @param state 현재 Handwriting 상태
     * @return 전이 결과
     */
    private fun handleHandwritingState(
        event: GestureEvent,
        context: GestureContext,
        state: GestureState.Handwriting
    ): GestureResult {
        return when (event) {
            is GestureEvent.PointerMove -> {
                // 손글씨 진행: 새 포인트 위치 기록
                GestureResult(
                    newState = GestureState.Handwriting(
                        startPosition = state.startPosition,
                        lastPosition = event.position,
                        pointerType = state.pointerType
                    ),
                    actions = listOf(
                        GestureAction.HandwritingMove(event.position, event.pressure)
                    )
                )
            }

            is GestureEvent.PointerUp -> {
                // 손글씨 종료: Idle 상태로 전이
                GestureResult(
                    newState = GestureState.Idle,
                    actions = listOf(GestureAction.HandwritingEnd)
                )
            }

            // 기타 이벤트는 상태 유지
            else -> GestureResult.noChange(_currentState)
        }
    }

    /**
     * Erasing 상태에서의 이벤트 처리.
     *
     * 지우개 동작 중 PointerMove/PointerUp 이벤트를 처리합니다.
     *
     * ## 상태 전이 규칙
     *
     * | Event | Context Condition | Next State | Actions |
     * |-------|-------------------|------------|---------|
     * | PointerMove | - | Erasing | [EraseMove] |
     * | PointerUp | - | Idle | [EraseEnd] |
     * | 기타 이벤트 | - | Erasing | [NoAction] |
     *
     * @param event 처리할 이벤트
     * @param context 전이 컨텍스트
     * @param state 현재 Erasing 상태
     * @return 전이 결과
     */
    private fun handleErasingState(
        event: GestureEvent,
        context: GestureContext,
        state: GestureState.Erasing
    ): GestureResult {
        return when (event) {
            is GestureEvent.PointerMove -> {
                // 지우개 진행: lastPosition 업데이트, EraseMove 액션 발생
                GestureResult(
                    newState = GestureState.Erasing(lastPosition = event.position),
                    actions = listOf(GestureAction.EraseMove(event.position))
                )
            }

            is GestureEvent.PointerUp -> {
                // 지우개 종료: Idle 상태로 전이
                GestureResult(
                    newState = GestureState.Idle,
                    actions = listOf(GestureAction.EraseEnd)
                )
            }

            // 기타 이벤트는 상태 유지
            else -> GestureResult.noChange(_currentState)
        }
    }

    /**
     * ShapeDrawing 상태에서의 이벤트 처리.
     *
     * 도형 그리기 진행 중 PointerMove/PointerUp 이벤트를 처리합니다.
     * Handwriting 상태 핸들러와 유사한 패턴을 따릅니다.
     *
     * ## 상태 전이 규칙
     *
     * | Event | Context Condition | Next State | Actions |
     * |-------|-------------------|------------|---------|
     * | PointerMove | threshold 미달 | ShapeDrawing (유지) | [NoAction] |
     * | PointerMove | threshold 초과 | ShapeDrawing (lastPosition 업데이트) | [ShapeDrawMove] |
     * | PointerUp | 이동 거리 < threshold | Idle | [ShapeTap] |
     * | PointerUp | 이동 거리 >= threshold | Idle | [ShapeDrawEnd] |
     * | 기타 이벤트 | - | ShapeDrawing (유지) | [NoAction] |
     *
     * ## 설계 결정
     *
     * PointerUp 시 시작점과의 거리가 DRAG_THRESHOLD 미만이면 드래그가 아닌 탭으로 간주합니다.
     * 탭 제스처는 도형 선택(ShapeTap)에 사용되고, 드래그 제스처는 도형 생성(ShapeDrawEnd)에 사용됩니다.
     *
     * @param event 처리할 이벤트
     * @param context 전이 컨텍스트
     * @param state 현재 ShapeDrawing 상태
     * @return 전이 결과
     */
    private fun handleShapeDrawingState(
        event: GestureEvent,
        context: GestureContext,
        state: GestureState.ShapeDrawing
    ): GestureResult {
        return when (event) {
            is GestureEvent.PointerMove -> {
                val distance = calculateDistance(state.startPosition, event.position)
                if (distance > DRAG_THRESHOLD) {
                    // 도형 그리기 진행: lastPosition 업데이트, ShapeDrawMove 액션 발생
                    GestureResult(
                        newState = GestureState.ShapeDrawing(
                            startPosition = state.startPosition,
                            lastPosition = event.position,
                            pointerType = state.pointerType
                        ),
                        actions = listOf(GestureAction.ShapeDrawMove(event.position))
                    )
                } else {
                    // threshold 미달: 상태 유지, 아직 탭인지 드래그인지 불확실
                    GestureResult.noChange(_currentState)
                }
            }

            is GestureEvent.PointerUp -> {
                val distance = calculateDistance(state.startPosition, event.position)
                if (distance > DRAG_THRESHOLD) {
                    // 드래그 후 릴리즈: 도형 생성 확정
                    GestureResult(
                        newState = GestureState.Idle,
                        actions = listOf(GestureAction.ShapeDrawEnd)
                    )
                } else {
                    // 탭: 도형 선택/해제
                    GestureResult(
                        newState = GestureState.Idle,
                        actions = listOf(GestureAction.ShapeTap(event.position))
                    )
                }
            }

            // 기타 이벤트는 상태 유지
            else -> GestureResult.noChange(_currentState)
        }
    }

    /**
     * HandleDragging 상태에서의 이벤트 처리.
     *
     * ## 상태 전이 규칙
     *
     * | Event | Context Condition | Next State | Actions |
     * |-------|-------------------|------------|---------|
     * | PointerMove | - | HandleDragging | [HandleDrag] |
     * | PointerUp | - | Idle | [HandleDragEnd] |
     * | 기타 이벤트 | - | HandleDragging | [NoAction] |
     *
     * @param event 처리할 이벤트
     * @param context 전이 컨텍스트
     * @param state 현재 HandleDragging 상태
     * @return 전이 결과
     */
    private fun handleHandleDraggingState(
        event: GestureEvent,
        context: GestureContext,
        state: GestureState.HandleDragging
    ): GestureResult {
        return when (event) {
            is GestureEvent.PointerMove -> {
                // 핸들 드래그 진행
                GestureResult(
                    newState = GestureState.HandleDragging(
                        handleType = state.handleType,
                        startPosition = state.startPosition,
                        currentPosition = event.position
                    ),
                    actions = listOf(GestureAction.HandleDrag(state.handleType, event.position))
                )
            }
            is GestureEvent.PointerUp -> {
                // 핸들 드래그 종료
                GestureResult(
                    newState = GestureState.Idle,
                    actions = listOf(GestureAction.HandleDragEnd(state.handleType))
                )
            }
            else -> GestureResult.noChange(_currentState)
        }
    }
}
