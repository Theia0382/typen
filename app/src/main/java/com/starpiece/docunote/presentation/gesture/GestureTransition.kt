package com.starpiece.docunote.presentation.gesture

/**
 * 순수 엔진 출력 — 다음 상태와 산출 액션 리스트.
 *
 * 액션은 1~2개다(빈 리스트 없음 — 무동작은 `None`). 2개인 조합은 네 가지이며 순서가 유의미하다 —
 * 2-finger 승격(종료 액션 + `ViewportTransform`), element 선택 중 본문 long-press(`ElementDeselect` +
 * `TextLongPress`), 텍스트 선택 핸들 드래그(`SelectionHandleGrab` + `SelectionDragTo`),
 * element 드래그(`ElementGrab` + `ElementDragTo`).
 *
 * @property newState 전이 후 상태
 * @property actions 산출 액션 (순서 유의미 — 종료 액션이 viewport 보다 먼저)
 */
data class GestureTransition(
    val newState: GestureState,
    val actions: List<GestureAction>
)
