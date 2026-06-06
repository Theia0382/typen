package com.starpiece.docunote.presentation.gesture

/**
 * 순수 엔진 출력 — 다음 상태와 산출 액션 리스트.
 *
 * 액션은 0~2개다. 2-finger 승격 시에는 진행 제스처 종료 액션(예: `StrokeCancel`)이
 * `ViewportTransform` 앞에 prepend 되어 2개가 된다.
 *
 * @property newState 전이 후 상태
 * @property actions 산출 액션 (순서 유의미 — 종료 액션이 viewport 보다 먼저)
 */
data class GestureTransition(
    val newState: GestureState,
    val actions: List<GestureAction>
)
