package com.starpiece.docunote.presentation.gesture

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.editor.SelectionEdge
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.PointEMU
import org.junit.Test

/**
 * 제스처 카탈로그 sealed 타입 골격 단위 테스트.
 *
 * Stage 5b 의 그린필드 타입(상태 / 액션 / 이벤트 / hit / 종료 액션 표)이 설계 명세대로 구조화되었는지,
 * 그리고 [HitTarget.Element] 가 식별 키만 보유해 **구조 동등성**(참조 투명성 기반)을 만족하는지 검증한다.
 */
class GestureCatalogTest : BaseTest() {

    private fun elementHit(
        id: String = "el-1",
        handle: HandlePosition? = null
    ): HitTarget.Element = HitTarget.Element(
        elementId = ElementId(id),
        grabbedHandle = handle,
        grabBase = GrabBase(PageId("p-1"), PointEMU(1_000L, 2_000L))
    )

    // ── HitTarget 구조 동등성 (참조 투명성 기반) ──────────────────────────────

    @Test
    fun `HitTarget Element with same identity keys is structurally equal`() {
        assertThat(elementHit()).isEqualTo(elementHit())
    }

    @Test
    fun `HitTarget Element distinguishes body grab from handle grab`() {
        val body = elementHit(handle = null)
        val handle = elementHit(handle = HandlePosition.TOP_LEFT)

        assertThat(body.grabbedHandle).isNull()
        assertThat(handle.grabbedHandle).isEqualTo(HandlePosition.TOP_LEFT)
        assertThat(body).isNotEqualTo(handle)
    }

    @Test
    fun `HitTarget Text and Empty are distinct singletons`() {
        assertThat(HitTarget.Text).isNotSameInstanceAs(HitTarget.Empty)
        assertThat(HitTarget.Text).isSameInstanceAs(HitTarget.Text)
    }

    @Test
    fun `HitTarget SelectionHandle is structurally equal by edge`() {
        assertThat(HitTarget.SelectionHandle(SelectionEdge.Start))
            .isEqualTo(HitTarget.SelectionHandle(SelectionEdge.Start))
        assertThat(HitTarget.SelectionHandle(SelectionEdge.Start))
            .isNotEqualTo(HitTarget.SelectionHandle(SelectionEdge.End))
    }

    @Test
    fun `HitTarget TextWithElementSelected is a distinct singleton`() {
        assertThat(HitTarget.TextWithElementSelected).isNotSameInstanceAs(HitTarget.Text)
        assertThat(HitTarget.TextWithElementSelected).isNotSameInstanceAs(HitTarget.Empty)
        assertThat(HitTarget.TextWithElementSelected).isSameInstanceAs(HitTarget.TextWithElementSelected)
    }

    // ── GrabBase 동등성 ─────────────────────────────────────────────────────

    @Test
    fun `GrabBase equality is component-wise`() {
        val a = GrabBase(PageId("p"), PointEMU(10L, 20L))
        val b = GrabBase(PageId("p"), PointEMU(10L, 20L))
        val c = GrabBase(PageId("q"), PointEMU(10L, 20L))

        assertThat(a).isEqualTo(b)
        assertThat(a).isNotEqualTo(c)
    }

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
        assertThat(ProgressTermination.actionsFor(GestureState.Panning(PointPx(2f, 2f)))).isEmpty()
    }

    @Test
    fun `progress termination returns empty for Idle and SingleTouch and ZoomPan and Lingering`() {
        assertThat(ProgressTermination.actionsFor(GestureState.Idle)).isEmpty()
        assertThat(ProgressTermination.actionsFor(GestureState.SingleTouch(PointPx(0f, 0f)))).isEmpty()
        assertThat(ProgressTermination.actionsFor(GestureState.ZoomPan)).isEmpty()
        assertThat(ProgressTermination.actionsFor(GestureState.Lingering(PointPx(0f, 0f), panEligible = true))).isEmpty()
    }

    // ── GestureTransition / GestureAction 카탈로그 ───────────────────────────

    @Test
    fun `transition carries new state and ordered actions`() {
        val transition = GestureTransition(
            newState = GestureState.ZoomPan,
            actions = listOf(
                GestureAction.StrokeCancel,
                GestureAction.ViewportTransform(PointPx(4f, 4f), factor = 1.2f, panDelta = PointPx(1f, 0f))
            )
        )

        assertThat(transition.newState).isInstanceOf(GestureState.ZoomPan::class.java)
        assertThat(transition.actions).hasSize(2)
        // 종료 액션이 viewport 보다 먼저 (prepend 순서)
        assertThat(transition.actions.first()).isEqualTo(GestureAction.StrokeCancel)
    }

    @Test
    fun `ViewportTransform models one-finger pan as factor one`() {
        val pan = GestureAction.ViewportTransform(
            centroid = PointPx(10f, 10f),
            factor = 1f,
            panDelta = PointPx(3f, -2f)
        )

        assertThat(pan.factor).isEqualTo(1f)
        assertThat(pan.panDelta).isEqualTo(PointPx(3f, -2f))
    }

    @Test
    fun `element release and cancel are distinct singletons`() {
        assertThat(GestureAction.ElementRelease).isNotSameInstanceAs(GestureAction.ElementCancel)
    }

    @Test
    fun `Deselect and ElementDeselect are distinct singletons`() {
        assertThat(GestureAction.Deselect).isNotSameInstanceAs(GestureAction.ElementDeselect)
    }
}
