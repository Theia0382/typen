package com.starpiece.typen.presentation.gesture

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.Px
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.common.input.PointerKind
import com.starpiece.typen.presentation.input.InputMode
import org.junit.Test

/**
 * [DefaultGestureEngine] 의 올가미 모드 전이 — 진입 판정(스타일러스는 언제나 올가미, 손가락은 현재 선택 위면 조작 · 메뉴 대기,
 * 그 밖은 올가미), 묶음 hit 의 대기 전이(끌기 · 길게 누르기 · 손 뗌), 올가미 진행 상태의 흡수 · 취소.
 */
class LassoGestureTest : BaseTest() {

    private val engine = DefaultGestureEngine()

    private val p0 = PointPx(Px(0f), Px(0f))
    private val bundle = HitTarget.Bundle(GrabBase(PageId("p-1"), PointEMU(Emu(1_000L), Emu(2_000L))))
    private val selectedElement = HitTarget.Element(
        elementId = ElementId("el-1"),
        grabbedHandle = null,
        grabBase = GrabBase(PageId("p-1"), PointEMU(Emu(1_000L), Emu(2_000L))),
        selected = true
    )
    private val unselectedElement = HitTarget.Element(
        elementId = ElementId("el-2"),
        grabbedHandle = null,
        grabBase = GrabBase(PageId("p-1"), PointEMU(Emu(3_000L), Emu(4_000L))),
        selected = false
    )

    private fun ctx(hitTarget: HitTarget = HitTarget.Empty, inputMode: InputMode = InputMode.Lasso) = GestureContext(
        inputMode = inputMode,
        fingerAsPenEnabled = false,
        shapeAvailable = false,
        hitTarget = hitTarget,
        touchSlop = Px(8f)
    )

    private fun down(kind: PointerKind, hit: HitTarget): GestureTransition =
        engine.process(GestureState.Idle, GestureEvent.PointerDown(p0, kind), ctx(hit))

    // ── 진입 판정 ─────────────────────────────────────────────────────────────────

    @Test
    fun `stylus always lassoes even on the current selection`() {
        for (hit in listOf(HitTarget.Empty, bundle, selectedElement, unselectedElement, HitTarget.Text)) {
            val t = down(PointerKind.Stylus, hit)
            assertThat(t.newState).isEqualTo(GestureState.Lassoing)
            assertThat(t.actions).containsExactly(GestureAction.None)
        }
    }

    @Test
    fun `a finger on the current selection waits in SingleTouch`() {
        for (hit in listOf(bundle, selectedElement)) {
            val t = down(PointerKind.Touch, hit)
            assertThat(t.newState).isEqualTo(GestureState.SingleTouch(p0))
            assertThat(t.actions).containsExactly(GestureAction.None)
        }
    }

    @Test
    fun `a finger off the current selection lassoes`() {
        // 선택되지 않은 element · 텍스트 · 빈 곳 — 올가미 모드에는 탭 첫 선택 · 텍스트 처분이 없다.
        for (hit in listOf(HitTarget.Empty, HitTarget.Text, HitTarget.TextWithElementSelected, unselectedElement)) {
            val t = down(PointerKind.Touch, hit)
            assertThat(t.newState).isEqualTo(GestureState.Lassoing)
        }
    }

    @Test
    fun `mouse and unknown pointers are ignored in lasso mode`() {
        for (kind in listOf(PointerKind.Mouse, PointerKind.Unknown)) {
            assertThat(down(kind, HitTarget.Empty).newState).isEqualTo(GestureState.Idle)
        }
    }

    // ── 묶음 hit 대기 전이 ────────────────────────────────────────────────────────

    @Test
    fun `dragging the bundle beyond slop grabs the bundle and drags`() {
        val pos = PointPx(Px(20f), Px(0f))
        val t = engine.process(GestureState.SingleTouch(p0), GestureEvent.PointerMove(pos), ctx(bundle))
        assertThat(t.newState).isEqualTo(GestureState.ElementManipulating)
        assertThat(t.actions).containsExactly(GestureAction.BundleGrab(bundle), GestureAction.ElementDragTo(pos)).inOrder()
    }

    @Test
    fun `moving within slop on the bundle keeps waiting`() {
        val t = engine.process(GestureState.SingleTouch(p0), GestureEvent.PointerMove(PointPx(Px(3f), Px(0f))), ctx(bundle))
        assertThat(t.newState).isEqualTo(GestureState.SingleTouch(p0))
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `long-press and release on the bundle request its menu`() {
        val held = engine.process(GestureState.SingleTouch(p0), GestureEvent.Timeout, ctx(bundle))
        assertThat(held.newState).isEqualTo(GestureState.Lingering(p0, panEligible = false))
        assertThat(held.actions).containsExactly(GestureAction.BundleContextMenu)

        val released = engine.process(GestureState.SingleTouch(p0), GestureEvent.PointerUp(p0), ctx(bundle))
        assertThat(released.newState).isEqualTo(GestureState.Idle)
        assertThat(released.actions).containsExactly(GestureAction.BundleContextMenu)
    }

    @Test
    fun `releasing a selected element reopens its menu in lasso mode but taps it in text mode`() {
        val lasso = engine.process(GestureState.SingleTouch(p0), GestureEvent.PointerUp(p0), ctx(selectedElement))
        assertThat(lasso.actions).containsExactly(GestureAction.ElementContextMenu(selectedElement))

        val text = engine.process(
            GestureState.SingleTouch(p0),
            GestureEvent.PointerUp(p0),
            ctx(selectedElement, inputMode = InputMode.TextInput)
        )
        assertThat(text.actions).containsExactly(GestureAction.ElementTap(selectedElement))
    }

    // ── 올가미 진행 상태 ─────────────────────────────────────────────────────────

    @Test
    fun `Lassoing absorbs single-pointer events and cancels on two fingers or system cancel`() {
        for (event in listOf(GestureEvent.PointerMove(PointPx(Px(30f), Px(30f))), GestureEvent.PointerUp(p0), GestureEvent.Timeout)) {
            val t = engine.process(GestureState.Lassoing, event, ctx())
            assertThat(t.newState).isEqualTo(GestureState.Lassoing)
            assertThat(t.actions).containsExactly(GestureAction.None)
        }

        val multi = engine.process(
            GestureState.Lassoing,
            GestureEvent.MultiFingerMove(PointPx(Px(5f), Px(5f)), 1f, PointPx(Px(1f), Px(0f))),
            ctx()
        )
        assertThat(multi.newState).isEqualTo(GestureState.ZoomPan)
        assertThat(multi.actions.first()).isEqualTo(GestureAction.LassoCancel)

        val cancel = engine.process(GestureState.Lassoing, GestureEvent.Cancel, ctx())
        assertThat(cancel.newState).isEqualTo(GestureState.Idle)
        assertThat(cancel.actions).containsExactly(GestureAction.LassoCancel)
    }
}
