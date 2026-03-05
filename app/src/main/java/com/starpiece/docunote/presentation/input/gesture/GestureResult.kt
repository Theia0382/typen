package com.starpiece.docunote.presentation.input.gesture

/**
 * 제스처 전이 결과.
 *
 * [GestureManager.processEvent]의 반환 타입입니다.
 * 상태 전이 후의 새 상태와 발생한 액션 목록을 포함합니다.
 *
 * ## 액션 처리 흐름
 * ```
 * GestureEvent ──> GestureManager.processEvent() ──> GestureResult
 *                                                         │
 *                                                         ├── newState: 새 상태
 *                                                         └── actions: 액션 목록
 *                                                                │
 *                                                                ▼
 *                                                    UnifiedGestureLayer에서 처리
 * ```
 *
 * ## 액션 목록
 *
 * 대부분의 경우 액션은 0개 또는 1개입니다.
 * 2-finger 전이 시 복수 액션이 발생할 수 있습니다:
 *
 * - **0개**: 상태 전이만 발생하고 외부 효과가 없는 경우 (예: Idle -> SingleTouch)
 * - **1개**: 일반적인 전이 (예: SingleTouch -> Idle + Tap)
 * - **2개+**: 2-finger 전이 시 기존 제스처 종료 + 새 제스처 시작
 *
 * ## 사용 예시
 * ```kotlin
 * val result = gestureManager.processEvent(event, context)
 *
 * // 상태 확인
 * when (result.newState) {
 *     is GestureState.Idle -> { /* ... */ }
 *     is GestureState.Handwriting -> { /* ... */ }
 *     // ...
 * }
 *
 * // 액션 처리 (순서대로)
 * result.actions.forEach { action ->
 *     dispatchAction(action)
 * }
 * ```
 *
 * @property newState 전이 후 새 상태
 * @property actions 발생한 액션 목록 (순서대로 처리해야 함)
 *
 * @see GestureManager.processEvent 이 결과를 반환하는 메서드
 * @see GestureState 상태 타입
 * @see GestureAction 액션 타입
 */
data class GestureResult(
    val newState: GestureState,
    val actions: List<GestureAction>
) {
    companion object {
        /**
         * 상태 변경 없이 유지하는 결과를 생성합니다.
         *
         * 이벤트가 현재 상태에서 무시되는 경우에 사용합니다.
         *
         * @param currentState 유지할 현재 상태
         * @return 상태 유지 + NoAction 결과
         */
        fun noChange(currentState: GestureState): GestureResult {
            return GestureResult(
                newState = currentState,
                actions = listOf(GestureAction.NoAction)
            )
        }

        /**
         * 상태 전이만 발생하고 액션이 없는 결과를 생성합니다.
         *
         * @param newState 새 상태
         * @return 상태 전이 + 빈 액션 목록
         */
        fun transitionOnly(newState: GestureState): GestureResult {
            return GestureResult(
                newState = newState,
                actions = emptyList()
            )
        }

        /**
         * 상태 전이와 단일 액션을 포함하는 결과를 생성합니다.
         *
         * @param newState 새 상태
         * @param action 발생한 액션
         * @return 상태 전이 + 단일 액션
         */
        fun withAction(newState: GestureState, action: GestureAction): GestureResult {
            return GestureResult(
                newState = newState,
                actions = listOf(action)
            )
        }

        /**
         * 상태 전이와 복수 액션을 포함하는 결과를 생성합니다.
         *
         * 2-finger 전이 시 기존 제스처 종료 + 새 제스처 시작 등에 사용합니다.
         *
         * @param newState 새 상태
         * @param actions 발생한 액션 목록
         * @return 상태 전이 + 복수 액션
         */
        fun withActions(newState: GestureState, actions: List<GestureAction>): GestureResult {
            return GestureResult(
                newState = newState,
                actions = actions
            )
        }
    }

    /**
     * 액션이 있는지 확인합니다.
     *
     * @return 액션이 1개 이상 있으면 true
     */
    fun hasActions(): Boolean {
        return actions.isNotEmpty() && actions.any { it != GestureAction.NoAction }
    }

    /**
     * 상태가 변경되었는지 확인합니다.
     *
     * @param previousState 이전 상태
     * @return 상태가 변경되었으면 true
     */
    fun hasStateChanged(previousState: GestureState): Boolean {
        return newState != previousState
    }
}
