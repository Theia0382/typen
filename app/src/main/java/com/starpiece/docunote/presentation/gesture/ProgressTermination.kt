package com.starpiece.docunote.presentation.gesture

/**
 * 진행 조작(진행 상태)의 종료 액션 — 2-finger 승격과 취소 신호가 함께 쓰는 단일 표.
 *
 * 2-finger 승격은 이 액션을 `ViewportTransform` 앞에 두어 진행 획 · 도형 · element 조작 · 선택 드래그 · 배치 끌기를
 * 먼저 종료한 뒤 viewport 변형으로 잇고, 취소 신호는 이 액션을 내고 `Idle` 로 간다. 종료 액션은 정상 종료(`ElementRelease`
 * · `PlacementEnd`)와 구별되는 취소 의미(`ElementCancel` · `PlacementCancel` 등)를 쓴다.
 */
object ProgressTermination {

    /**
     * 직전 상태가 진행 조작이면 그 종료 액션을 돌려준다.
     *
     * - [GestureState.Handwriting] → `StrokeCancel`
     * - [GestureState.ShapeDrawing] → `ShapeDrawCancel` (진행 도형 폐기)
     * - [GestureState.Lassoing] → `LassoCancel` (진행 올가미 경로 폐기 — 아무것도 고르지 않는다)
     * - [GestureState.ElementManipulating] → `ElementCancel` (조작 원복)
     * - [GestureState.SelectionDragging] → `SelectionDragEnd` (원복 없음 — release 와 공용)
     * - [GestureState.ImagePlacing] → `PlacementCancel` (고스트만 거둠 — 배치 모드는 유지)
     * - [GestureState.Idle] / [GestureState.SingleTouch] / [GestureState.Panning] / [GestureState.ZoomPan] /
     *   [GestureState.Lingering] → empty (진행 조작 없음 — 1-finger pan 에서 2-finger 로는 viewport 연속)
     *
     * 포괄 갈래 없이 상태를 전수 나열한다 — 새 상태가 추가되면 그 상태의 종료 처분을 정하지 않는 한
     * 컴파일이 실패한다.
     *
     * @param prev 2-finger 승격 · 취소 직전 상태
     * @return 진행 조작이면 종료 액션 1개, 아니면 빈 목록
     */
    fun actionsFor(prev: GestureState): List<GestureAction> = when (prev) {
        GestureState.Handwriting -> listOf(GestureAction.StrokeCancel)
        GestureState.ShapeDrawing -> listOf(GestureAction.ShapeDrawCancel)
        GestureState.Lassoing -> listOf(GestureAction.LassoCancel)
        GestureState.ElementManipulating -> listOf(GestureAction.ElementCancel)
        GestureState.SelectionDragging -> listOf(GestureAction.SelectionDragEnd)
        GestureState.ImagePlacing -> listOf(GestureAction.PlacementCancel)
        GestureState.Idle,
        is GestureState.SingleTouch,
        is GestureState.Panning,
        GestureState.ZoomPan,
        is GestureState.Lingering -> emptyList()
    }
}
