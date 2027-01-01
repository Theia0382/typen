package com.starpiece.typen.presentation.gesture

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Px
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Test

/**
 * 진행 조작 종료 액션 표([ProgressTermination.actionsFor]) 단위 테스트.
 *
 * 2-finger 승격과 취소 신호가 함께 쓰는 단일 표다 — 진행 조작 상태마다 정상 종료가 아니라 취소 의미의 종료 액션 하나를 내고,
 * 진행 조작이 없는 상태는 빈 목록을 낸다. 기대값은 상태별 수기 리터럴이다.
 */
class ProgressTerminationTest : BaseTest() {

    // ── ProgressTermination 종료 액션 표 ─────────────────────────────────────

    @Test
    fun `progress termination maps Handwriting to StrokeCancel`() {
        assertThat(ProgressTermination.actionsFor(GestureState.Handwriting))
            .containsExactly(GestureAction.StrokeCancel)
    }

    @Test
    fun `progress termination maps ShapeDrawing to ShapeDrawCancel`() {
        assertThat(ProgressTermination.actionsFor(GestureState.ShapeDrawing))
            .containsExactly(GestureAction.ShapeDrawCancel)
    }

    @Test
    fun `progress termination maps Lassoing to LassoCancel`() {
        assertThat(ProgressTermination.actionsFor(GestureState.Lassoing))
            .containsExactly(GestureAction.LassoCancel)
    }

    @Test
    fun `progress termination maps ElementManipulating to ElementCancel not ElementRelease`() {
        val actions = ProgressTermination.actionsFor(GestureState.ElementManipulating)

        assertThat(actions).containsExactly(GestureAction.ElementCancel)
        assertThat(actions).doesNotContain(GestureAction.ElementRelease)
    }

    @Test
    fun `progress termination maps SelectionDragging to SelectionDragEnd`() {
        assertThat(ProgressTermination.actionsFor(GestureState.SelectionDragging))
            .containsExactly(GestureAction.SelectionDragEnd)
    }

    @Test
    fun `progress termination maps ImagePlacing to PlacementCancel not PlacementEnd`() {
        val actions = ProgressTermination.actionsFor(GestureState.ImagePlacing)

        assertThat(actions).containsExactly(GestureAction.PlacementCancel)
        assertThat(actions).doesNotContain(GestureAction.PlacementEnd)
    }

    @Test
    fun `progress termination returns empty for Panning`() {
        assertThat(ProgressTermination.actionsFor(GestureState.Panning(PointPx(Px(2f), Px(2f))))).isEmpty()
    }

    @Test
    fun `progress termination returns empty for Idle and SingleTouch and ZoomPan and Lingering`() {
        assertThat(ProgressTermination.actionsFor(GestureState.Idle)).isEmpty()
        assertThat(ProgressTermination.actionsFor(GestureState.SingleTouch(PointPx(Px(0f), Px(0f))))).isEmpty()
        assertThat(ProgressTermination.actionsFor(GestureState.ZoomPan)).isEmpty()
        assertThat(ProgressTermination.actionsFor(GestureState.Lingering(PointPx(Px(0f), Px(0f)), panEligible = true))).isEmpty()
    }
}
