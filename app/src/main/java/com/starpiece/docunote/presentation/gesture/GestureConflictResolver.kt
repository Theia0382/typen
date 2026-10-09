package com.starpiece.docunote.presentation.gesture

/**
 * 2-finger 승격 시 진행 중이던 제스처를 종료시키는 액션을 산출한다.
 *
 * 산출 액션은 `ViewportTransform` 앞에 prepend 되어, 진행 stroke / shape / element 조작을
 * 먼저 종료(취소)한 뒤 viewport 변형으로 연속된다. 종료 액션은 정상 종료(`ShapeDrawEnd` /
 * `ElementRelease`)와 구별되는 취소 의미(`ShapeDrawCancel` / `ElementCancel`)를 사용한다.
 */
object GestureConflictResolver {

    /**
     * 직전 상태에 대응하는 진행 제스처 종료 액션을 반환한다.
     *
     * - [GestureState.Handwriting] → `StrokeCancel`
     * - [GestureState.ShapeDrawing] → `ShapeDrawCancel` (진행 도형 폐기)
     * - [GestureState.ElementManipulating] → `ElementCancel` (조작 원복)
     * - [GestureState.SelectionDragging] → `SelectionDragEnd` (원복 없음 — release 와 공용)
     * - [GestureState.ImagePlacing] → `PlacementCancel` (고스트만 거둠 — 배치 모드는 유지)
     * - [GestureState.Panning] → empty (1-finger pan → 2-finger 는 viewport 연속, cancel 불요)
     * - [GestureState.Idle] / [GestureState.SingleTouch] / [GestureState.ZoomPan] / [GestureState.Lingering] → empty
     *   (진행 제스처 없음)
     *
     * 포괄 갈래 없이 상태를 전수 나열한다 — 새 상태가 추가되면 그 상태의 종료 처분을 정하지 않는 한
     * 컴파일이 실패한다.
     *
     * @param prev 2-finger 승격 직전 상태
     * @return prepend 할 종료 액션 (없으면 empty)
     */
    fun resolveConflict(prev: GestureState): List<GestureAction> = when (prev) {
        is GestureState.Handwriting -> listOf(GestureAction.StrokeCancel)
        is GestureState.ShapeDrawing -> listOf(GestureAction.ShapeDrawCancel)
        is GestureState.ElementManipulating -> listOf(GestureAction.ElementCancel)
        is GestureState.SelectionDragging -> listOf(GestureAction.SelectionDragEnd)
        is GestureState.ImagePlacing -> listOf(GestureAction.PlacementCancel)
        is GestureState.Panning -> emptyList()
        is GestureState.Idle,
        is GestureState.SingleTouch,
        is GestureState.ZoomPan,
        is GestureState.Lingering -> emptyList()
    }
}
