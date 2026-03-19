package com.starpiece.docunote.presentation.input.gesture

/**
 * 2-finger 전이 시 기존 제스처 충돌 해결.
 *
 * 어떤 상태에서든 2-finger 제스처가 감지되면 현재 제스처를 종료하고
 * ZoomPan 상태로 전이해야 합니다. 이 객체는 현재 상태에 따라
 * 적절한 종료 액션을 결정합니다.
 *
 * ## 2-finger 최우선 규칙
 *
 * State Machine의 핵심 규칙 중 하나로, 사용자가 두 손가락을 화면에 접촉하면
 * 현재 진행 중인 제스처(손글씨, 드래그, 지우개 등)를 안전하게 종료하고
 * ZoomPan 모드로 전환합니다.
 *
 * ## 충돌 해결 로직
 *
 * | 현재 상태 | 반환 액션 | 설명 |
 * |----------|----------|------|
 * | Idle | emptyList() | 종료할 제스처 없음 |
 * | SingleTouch | emptyList() | 아직 제스처 확정 안됨 |
 * | ZoomPan | emptyList() | 이미 ZoomPan 상태 |
 * | LongPressDetected | [DragEnd] | 롱프레스 선택 취소 |
 * | Dragging | [DragEnd] | 드래그 종료 |
 * | Handwriting | [HandwritingEnd] | 손글씨 스트로크 완료 |
 * | Erasing | [EraseEnd] | 지우개 동작 완료 |
 * | HandleDragging | [HandleDragEnd(type)] | 핸들 드래그 종료 |
 * | ShapeDrawing | [ShapeDrawEnd] | 도형 그리기 종료 |
 *
 * ## 설계 원칙
 *
 * - **SRP**: 충돌 해결 로직만 담당 (상태 전이는 GestureManager 책임)
 * - **Stateless**: object로 구현하여 상태 없음, 순수 함수 동작
 * - **Exhaustive When**: sealed interface의 모든 상태를 처리
 *
 * @see GestureManager 상태 머신에서 이 resolver 사용
 * @see GestureState 처리 대상 상태들
 * @see GestureAction 반환하는 종료 액션들
 */
object GestureConflictResolver {

    /**
     * 현재 상태에 따른 충돌 해결 액션을 반환합니다.
     *
     * 2-finger 제스처가 감지되었을 때 호출되어, 현재 진행 중인 제스처를
     * 안전하게 종료하기 위한 액션 목록을 반환합니다.
     *
     * ## 반환 값
     *
     * - **emptyList()**: 종료할 제스처가 없는 경우 (Idle, SingleTouch, ZoomPan)
     * - **[종료 액션]**: 진행 중인 제스처를 종료하는 액션 1개
     *
     * ## 사용 예시
     *
     * ```kotlin
     * // GestureManager에서 2-finger 전이 시
     * val conflictActions = GestureConflictResolver.resolveConflict(currentState)
     * val allActions = conflictActions + listOf(GestureAction.Zoom(...))
     * return GestureResult(newState = GestureState.ZoomPan(...), actions = allActions)
     * ```
     *
     * @param currentState 현재 제스처 상태
     * @return 종료 액션 목록 (상태에 따라 0개 또는 1개)
     */
    fun resolveConflict(currentState: GestureState): List<GestureAction> {
        return when (currentState) {
            // 종료할 제스처가 없는 상태들
            is GestureState.Idle -> emptyList()
            is GestureState.SingleTouch -> emptyList()
            is GestureState.ZoomPan -> emptyList()

            // 텍스트 선택 관련 상태 -> DragEnd로 종료
            is GestureState.LongPressDetected -> listOf(GestureAction.DragEnd)
            is GestureState.Dragging -> listOf(GestureAction.DragEnd)

            // 손글씨 상태 -> HandwritingEnd로 종료
            is GestureState.Handwriting -> listOf(GestureAction.HandwritingEnd)

            // 지우개 상태 -> EraseEnd로 종료
            is GestureState.Erasing -> listOf(GestureAction.EraseEnd)

            // 핸들 드래그 상태 -> HandleDragEnd(handleType)로 종료
            is GestureState.HandleDragging -> listOf(
                GestureAction.HandleDragEnd(currentState.handleType)
            )

            // 도형 그리기 상태 -> ShapeDrawEnd로 종료
            is GestureState.ShapeDrawing -> listOf(GestureAction.ShapeDrawEnd)
        }
    }
}
