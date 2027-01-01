package com.starpiece.typen.presentation.gesture

import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.Px
import com.starpiece.typen.viewport.PointPx
import org.junit.Test

/**
 * [shouldExitPump] 진리표 — 입력 계층의 두 단계 펌프가 언제 반환하는지의 단일 술어.
 *
 * 첫 펌프([PumpPhase.FirstDeadlineBounded] — long-press deadline 으로 감싼다)는 의도 미확정 대기([GestureState.SingleTouch])를
 * 벗어나는 즉시 반환해야 한다. 그래야 deadline 을 넘기는 pan · element 끌기 · pinch 가 deadline 에 묶이지 않고 둘째 펌프
 * ([PumpPhase.SecondUnbounded])로 넘어간다. 둘째 펌프는 [GestureState.Idle] 에서만 반환한다.
 *
 * 기대값은 상태 11종 × 단계 2 의 수기 리터럴이다(술어를 다시 계산하지 않는다).
 */
class PumpDecisionTest {

    private val p = PointPx(Px(1f), Px(2f))

    /** (상태, 첫 펌프 반환, 둘째 펌프 반환). */
    private val table: List<Triple<GestureState, Boolean, Boolean>> = listOf(
        Triple(GestureState.Idle, true, true),
        Triple(GestureState.SingleTouch(p), false, false),
        Triple(GestureState.Panning(p), true, false),
        Triple(GestureState.ZoomPan, true, false),
        Triple(GestureState.Handwriting, true, false),
        Triple(GestureState.ShapeDrawing, true, false),
        Triple(GestureState.Lassoing, true, false),
        Triple(GestureState.ElementManipulating, true, false),
        Triple(GestureState.SelectionDragging, true, false),
        Triple(GestureState.ImagePlacing, true, false),
        Triple(GestureState.Lingering(p, panEligible = true), true, false)
    )

    @Test
    fun `first pump returns on Idle or on leaving SingleTouch`() {
        for ((state, firstExits, _) in table) {
            assertWithMessage("첫 펌프 · $state")
                .that(shouldExitPump(state, PumpPhase.FirstDeadlineBounded))
                .isEqualTo(firstExits)
        }
    }

    @Test
    fun `second pump returns only on Idle`() {
        for ((state, _, secondExits) in table) {
            assertWithMessage("둘째 펌프 · $state")
                .that(shouldExitPump(state, PumpPhase.SecondUnbounded))
                .isEqualTo(secondExits)
        }
    }

    @Test
    fun `table covers every state`() {
        // 표가 GestureState 의 종류를 한 번씩 모두 담는다 — 새 상태가 추가되면 그 행이 없어 실패한다.
        assertWithMessage("진리표 행 수").that(table.size).isEqualTo(11)
        assertWithMessage("진리표 상태 종류").that(table.map { it.first::class }.toSet())
            .isEqualTo(GestureState::class.sealedSubclasses.toSet())
    }
}
