package com.starpiece.docunote.presentation.gesture

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.common.input.PointerKind
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.editor.SelectionEdge
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.presentation.input.InputMode
import org.junit.Test

/**
 * [DefaultGestureEngine] 의 순수 FSM 전이 단위 테스트.
 *
 * 10 상태 × 6 이벤트 = 60 셀 전이 매트릭스를 빠짐없이 덮고(상태별 그룹), 분기 조건이 있는 셀
 * (`SingleTouch` 의 hit / pointerKind / inputMode / fingerAsPen / tapCount)은 전수 검증한다. 또한
 * 참조 투명성(동일 입력 → 동일 출력)을 property 로 검증한다.
 *
 * 엔진은 순수 함수이므로 Robolectric / mock 이 불필요하다.
 */
class GestureEngineTest : BaseTest() {

    private val engine = DefaultGestureEngine()

    // ── 고정 fixture ─────────────────────────────────────────────────────────────

    private val p0 = PointPx(0f, 0f)
    private val p10 = PointPx(10f, 10f)
    private val pFar = PointPx(100f, 100f)
    private val slop = 8f

    private fun elementHit(
        id: String = "el-1",
        handle: HandlePosition? = null,
        selected: Boolean = handle != null
    ): HitTarget.Element = HitTarget.Element(
        elementId = ElementId(id),
        grabbedHandle = handle,
        grabBase = GrabBase(PageId("p-1"), PointEMU(1_000L, 2_000L)),
        selected = selected
    )

    private fun ctx(
        inputMode: InputMode = InputMode.TextInput,
        pointerKind: PointerKind = PointerKind.Touch,
        fingerAsPenEnabled: Boolean = false,
        shapeAvailable: Boolean = false,
        hitTarget: HitTarget = HitTarget.Empty,
        touchSlop: Float = slop,
        tapCount: Int = 1,
        placementActive: Boolean = false
    ) = GestureContext(
        inputMode = inputMode,
        pointerKind = pointerKind,
        fingerAsPenEnabled = fingerAsPenEnabled,
        shapeAvailable = shapeAvailable,
        hitTarget = hitTarget,
        touchSlop = touchSlop,
        tapCount = tapCount,
        placementActive = placementActive
    )

    private fun down(
        pos: PointPx = p0,
        kind: PointerKind = PointerKind.Touch,
        id: Long = 1L,
        pressure: Float = 0.5f
    ) = GestureEvent.PointerDown(pos, kind, id, pressure)

    private fun move(pos: PointPx, pressure: Float = 0.5f) = GestureEvent.PointerMove(pos, pressure)
    private fun up(pos: PointPx = p0) = GestureEvent.PointerUp(pos)
    private fun timeout(pos: PointPx = p0) = GestureEvent.Timeout(TimeoutKind.LONG_PRESS, pos)
    private fun multi(
        centroid: PointPx = p10,
        zoom: Float = 1.2f,
        pan: PointPx = PointPx(2f, 0f)
    ) = GestureEvent.MultiFingerMove(centroid, zoom, pan)

    // 진행 상태 fixture
    private val singleTouch = GestureState.SingleTouch(p0, PointerKind.Touch, 1L)
    private val panning = GestureState.Panning(p0)
    private val zoomPan = GestureState.ZoomPan(p0)
    private val handwriting = GestureState.Handwriting(p0, PointerKind.Stylus)
    private val shapeDrawing = GestureState.ShapeDrawing(p0, p0)
    private val elementManipulating = GestureState.ElementManipulating(elementHit(), p0)
    private val selectionDragging = GestureState.SelectionDragging(SelectionEdge.End, p0)
    private val imagePlacing = GestureState.ImagePlacing(p0, p0)

    // ════════════════════════════════════════════════════════════════════════════
    //  상태 1 — Idle (× 6 이벤트)
    // ════════════════════════════════════════════════════════════════════════════

    @Test
    fun `Idle + PointerDown ShapeDrawing mode and available begins ShapeDrawing (G4)`() {
        val t = engine.process(
            GestureState.Idle,
            down(p10, PointerKind.Touch),
            ctx(inputMode = InputMode.ShapeDrawing, shapeAvailable = true)
        )

        assertThat(t.newState).isEqualTo(GestureState.ShapeDrawing(p10, p10))
        assertThat(t.actions).containsExactly(GestureAction.ShapeDrawStart(p10))
    }

    @Test
    fun `Idle + PointerDown ShapeDrawing mode but unavailable falls through to SingleTouch`() {
        val t = engine.process(
            GestureState.Idle,
            down(p10, PointerKind.Touch),
            ctx(inputMode = InputMode.ShapeDrawing, shapeAvailable = false)
        )

        assertThat(t.newState).isInstanceOf(GestureState.SingleTouch::class.java)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `Idle + PointerDown Stylus begins Handwriting (G1)`() {
        val t = engine.process(
            GestureState.Idle,
            down(p10, PointerKind.Stylus, pressure = 0.7f),
            ctx(pointerKind = PointerKind.Stylus)
        )

        assertThat(t.newState).isEqualTo(GestureState.Handwriting(p10, PointerKind.Stylus))
        assertThat(t.actions).containsExactly(GestureAction.StrokeStart(p10, 0.7f))
    }

    @Test
    fun `Idle + PointerDown Eraser begins Handwriting (G2)`() {
        val t = engine.process(
            GestureState.Idle,
            down(p10, PointerKind.Eraser, pressure = 1f),
            ctx(pointerKind = PointerKind.Eraser)
        )

        assertThat(t.newState).isEqualTo(GestureState.Handwriting(p10, PointerKind.Eraser))
        assertThat(t.actions).containsExactly(GestureAction.StrokeStart(p10, 1f))
    }

    @Test
    fun `Idle + PointerDown Eraser in ShapeDrawing mode begins Handwriting before ShapeDrawing`() {
        // 지우개 끝은 입력 모드보다 먼저 — 도형 도구가 무장돼 있어도 지운다(어댑터 pre-gate 순서와 같다).
        val t = engine.process(
            GestureState.Idle,
            down(p10, PointerKind.Eraser, pressure = 1f),
            ctx(inputMode = InputMode.ShapeDrawing, pointerKind = PointerKind.Eraser, shapeAvailable = true)
        )

        assertThat(t.newState).isEqualTo(GestureState.Handwriting(p10, PointerKind.Eraser))
        assertThat(t.actions).containsExactly(GestureAction.StrokeStart(p10, 1f))
    }

    @Test
    fun `Idle + PointerDown Stylus in ShapeDrawing mode still begins ShapeDrawing`() {
        // 대조 — 지우개 끝이 아닌 스타일러스는 도형 도구를 따른다.
        val t = engine.process(
            GestureState.Idle,
            down(p10, PointerKind.Stylus, pressure = 1f),
            ctx(inputMode = InputMode.ShapeDrawing, pointerKind = PointerKind.Stylus, shapeAvailable = true)
        )

        assertThat(t.newState).isEqualTo(GestureState.ShapeDrawing(p10, p10))
        assertThat(t.actions).containsExactly(GestureAction.ShapeDrawStart(p10))
    }

    @Test
    fun `Idle + PointerDown Touch with fingerAsPen begins Handwriting (G1)`() {
        val t = engine.process(
            GestureState.Idle,
            down(p10, PointerKind.Touch),
            ctx(pointerKind = PointerKind.Touch, fingerAsPenEnabled = true)
        )

        assertThat(t.newState).isEqualTo(GestureState.Handwriting(p10, PointerKind.Touch))
        assertThat(t.actions).containsExactly(GestureAction.StrokeStart(p10, 0.5f))
    }

    // 손가락 펜 손가락의 직행 hit(텍스트 선택 핸들 · 선택된 element 의 핸들 · 본체)는 손글씨가 아니라 의도 미확정 대기다 —
    //   어댑터가 이 hit 로 엔진에 down 을 넣는다. 그 밖의 hit(텍스트 · 미선택 element)는 손글씨 그대로다.

    @Test
    fun `손가락 펜 Touch 가 선택된 element 본체에 내려오면 SingleTouch 로 대기한다`() {
        val t = engine.process(
            GestureState.Idle,
            down(p10, PointerKind.Touch, id = 4L),
            ctx(pointerKind = PointerKind.Touch, fingerAsPenEnabled = true, hitTarget = elementHit(selected = true))
        )

        assertThat(t.newState).isEqualTo(GestureState.SingleTouch(p10, PointerKind.Touch, 4L))
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `손가락 펜 Touch 가 선택된 element 핸들에 내려오면 SingleTouch 로 대기한다`() {
        val t = engine.process(
            GestureState.Idle,
            down(p10, PointerKind.Touch, id = 4L),
            ctx(
                pointerKind = PointerKind.Touch,
                fingerAsPenEnabled = true,
                hitTarget = elementHit(handle = HandlePosition.TOP_LEFT)
            )
        )

        assertThat(t.newState).isEqualTo(GestureState.SingleTouch(p10, PointerKind.Touch, 4L))
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `손가락 펜 Touch 가 텍스트 선택 핸들에 내려오면 SingleTouch 로 대기한다`() {
        val t = engine.process(
            GestureState.Idle,
            down(p10, PointerKind.Touch, id = 4L),
            ctx(
                pointerKind = PointerKind.Touch,
                fingerAsPenEnabled = true,
                hitTarget = HitTarget.SelectionHandle(SelectionEdge.Start)
            )
        )

        assertThat(t.newState).isEqualTo(GestureState.SingleTouch(p10, PointerKind.Touch, 4L))
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `손가락 펜 Touch 가 미선택 element 본체에 내려오면 손글씨다`() {
        val t = engine.process(
            GestureState.Idle,
            down(p10, PointerKind.Touch),
            ctx(pointerKind = PointerKind.Touch, fingerAsPenEnabled = true, hitTarget = elementHit(selected = false))
        )

        assertThat(t.newState).isEqualTo(GestureState.Handwriting(p10, PointerKind.Touch))
        assertThat(t.actions).containsExactly(GestureAction.StrokeStart(p10, 0.5f))
    }

    @Test
    fun `손가락 펜 Touch 가 텍스트에 내려오면 손글씨다`() {
        val t = engine.process(
            GestureState.Idle,
            down(p10, PointerKind.Touch),
            ctx(pointerKind = PointerKind.Touch, fingerAsPenEnabled = true, hitTarget = HitTarget.Text)
        )

        assertThat(t.newState).isEqualTo(GestureState.Handwriting(p10, PointerKind.Touch))
        assertThat(t.actions).containsExactly(GestureAction.StrokeStart(p10, 0.5f))
    }

    @Test
    fun `Stylus 가 선택된 element 본체에 내려와도 손글씨다`() {
        val t = engine.process(
            GestureState.Idle,
            down(p10, PointerKind.Stylus),
            ctx(pointerKind = PointerKind.Stylus, hitTarget = elementHit(selected = true))
        )

        assertThat(t.newState).isEqualTo(GestureState.Handwriting(p10, PointerKind.Stylus))
        assertThat(t.actions).containsExactly(GestureAction.StrokeStart(p10, 0.5f))
    }

    @Test
    fun `Idle + PointerDown Touch on Element waits in SingleTouch (deferred grab)`() {
        val t = engine.process(
            GestureState.Idle,
            down(p10, PointerKind.Touch, id = 3L),
            ctx(pointerKind = PointerKind.Touch, hitTarget = elementHit())
        )

        assertThat(t.newState).isEqualTo(GestureState.SingleTouch(p10, PointerKind.Touch, 3L))
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `Idle + PointerDown Touch on Text waits in SingleTouch`() {
        val t = engine.process(
            GestureState.Idle,
            down(p10, PointerKind.Touch, id = 5L),
            ctx(pointerKind = PointerKind.Touch, hitTarget = HitTarget.Text)
        )

        assertThat(t.newState).isEqualTo(GestureState.SingleTouch(p10, PointerKind.Touch, 5L))
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `Idle + PointerDown Mouse is skipped (defensive)`() {
        val t = engine.process(
            GestureState.Idle,
            down(p10, PointerKind.Mouse),
            ctx(pointerKind = PointerKind.Mouse)
        )

        assertThat(t.newState).isEqualTo(GestureState.Idle)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `Idle + PointerDown Unknown is skipped (defensive)`() {
        val t = engine.process(
            GestureState.Idle,
            down(p10, PointerKind.Unknown),
            ctx(pointerKind = PointerKind.Unknown)
        )

        assertThat(t.newState).isEqualTo(GestureState.Idle)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `Idle + PointerMove is no-op`() {
        val t = engine.process(GestureState.Idle, move(p10), ctx())
        assertThat(t.newState).isEqualTo(GestureState.Idle)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `Idle + PointerUp is no-op`() {
        val t = engine.process(GestureState.Idle, up(p10), ctx())
        assertThat(t.newState).isEqualTo(GestureState.Idle)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `Idle + Timeout is no-op`() {
        val t = engine.process(GestureState.Idle, timeout(), ctx())
        assertThat(t.newState).isEqualTo(GestureState.Idle)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `Idle + MultiFingerMove promotes to ZoomPan with no conflict action (G16)`() {
        val t = engine.process(GestureState.Idle, multi(centroid = p10), ctx())

        assertThat(t.newState).isEqualTo(GestureState.ZoomPan(p10))
        assertThat(t.actions).containsExactly(
            GestureAction.ViewportTransform(p10, factor = 1.2f, panDelta = PointPx(2f, 0f))
        )
    }

    @Test
    fun `Idle + Cancel is no-op`() {
        val t = engine.process(GestureState.Idle, GestureEvent.Cancel, ctx())
        assertThat(t.newState).isEqualTo(GestureState.Idle)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    // ════════════════════════════════════════════════════════════════════════════
    //  상태 2 — SingleTouch (× 6 이벤트, hit 분기 전수)
    // ════════════════════════════════════════════════════════════════════════════

    // PointerDown (미정의 — no-op)
    @Test
    fun `SingleTouch + PointerDown is no-op`() {
        val t = engine.process(singleTouch, down(p10), ctx())
        assertThat(t.newState).isEqualTo(singleTouch)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    // PointerMove — Element / Text / Empty / TextWithElementSelected × slop
    @Test
    fun `SingleTouch + PointerMove beyond slop on Element grabs (G10)`() {
        val hit = elementHit()
        val t = engine.process(singleTouch, move(pFar), ctx(hitTarget = hit))

        assertThat(t.newState).isEqualTo(GestureState.ElementManipulating(hit, pFar))
        assertThat(t.actions).containsExactly(
            GestureAction.ElementGrab(hit),
            GestureAction.ElementDragTo(pFar)
        ).inOrder()
    }

    @Test
    fun `SingleTouch + PointerMove beyond slop on handle grabs resize handle (G11)`() {
        val hit = elementHit(handle = HandlePosition.BOTTOM_RIGHT)
        val t = engine.process(singleTouch, move(pFar), ctx(hitTarget = hit))

        assertThat(t.newState).isEqualTo(GestureState.ElementManipulating(hit, pFar))
        assertThat((t.actions[0] as GestureAction.ElementGrab).hit.grabbedHandle)
            .isEqualTo(HandlePosition.BOTTOM_RIGHT)
    }

    @Test
    fun `SingleTouch + PointerMove beyond slop on SelectionHandle grabs and drags regardless of tapCount`() {
        // 핸들 드래그는 element grab 과 동형 — tapCount 는 무관하다(더블탭 창 안에서도 핸들 드래그가
        // 즉시 선다).
        val hit = HitTarget.SelectionHandle(SelectionEdge.Start)
        for (count in listOf(1, 2)) {
            val t = engine.process(singleTouch, move(pFar), ctx(hitTarget = hit, tapCount = count))

            assertThat(t.newState).isEqualTo(GestureState.SelectionDragging(SelectionEdge.Start, pFar))
            assertThat(t.actions).containsExactly(
                GestureAction.SelectionHandleGrab(hit),
                GestureAction.SelectionDragTo(pFar)
            ).inOrder()
        }
    }

    @Test
    fun `SingleTouch + PointerMove beyond slop on Text starts Panning (G15)`() {
        val t = engine.process(singleTouch, move(pFar), ctx(hitTarget = HitTarget.Text))

        assertThat(t.newState).isEqualTo(GestureState.Panning(pFar))
        assertThat(t.actions).containsExactly(
            GestureAction.ViewportTransform(pFar, factor = 1f, panDelta = pFar - p0)
        )
    }

    @Test
    fun `SingleTouch + PointerMove beyond slop on Empty starts Panning (G15)`() {
        val t = engine.process(singleTouch, move(pFar), ctx(hitTarget = HitTarget.Empty))

        assertThat(t.newState).isEqualTo(GestureState.Panning(pFar))
        val vt = t.actions.single() as GestureAction.ViewportTransform
        assertThat(vt.factor).isEqualTo(1f)
        assertThat(vt.panDelta).isEqualTo(pFar - p0)
    }

    @Test
    fun `SingleTouch + PointerMove beyond slop on TextWithElementSelected starts Panning (G15)`() {
        val t = engine.process(singleTouch, move(pFar), ctx(hitTarget = HitTarget.TextWithElementSelected))

        assertThat(t.newState).isEqualTo(GestureState.Panning(pFar))
        val vt = t.actions.single() as GestureAction.ViewportTransform
        assertThat(vt.factor).isEqualTo(1f)
        assertThat(vt.panDelta).isEqualTo(pFar - p0)
    }

    @Test
    fun `SingleTouch + PointerMove within slop stays (no-op)`() {
        // p0 기준 (4,4) → 거리 ≈ 5.66 < slop 8
        val within = PointPx(4f, 4f)
        val t = engine.process(singleTouch, move(within), ctx(hitTarget = elementHit()))

        assertThat(t.newState).isEqualTo(singleTouch)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    // Timeout — Element / Text / Empty / TextWithElementSelected
    @Test
    fun `SingleTouch + Timeout on Element requests context menu and lingers without pan (G13)`() {
        val hit = elementHit()
        val t = engine.process(singleTouch, timeout(), ctx(hitTarget = hit))

        assertThat(t.newState).isEqualTo(GestureState.Lingering(p0, panEligible = false))
        assertThat(t.actions).containsExactly(GestureAction.ElementContextMenu(hit))
    }

    @Test
    fun `SingleTouch + Timeout on Text enters SelectionDragging and signals TextLongPress (G7)`() {
        // long-press deadline 은 이제 Idle 로 종결하지 않고 SelectionDragging(End) 으로 진입해
        // 잡은 채 대기한다(느리게 손을 뗀 뒤 드래그로 확장하는 조작이 죽지 않는다).
        val st = GestureState.SingleTouch(p10, PointerKind.Touch, 1L)
        val t = engine.process(st, timeout(p10), ctx(hitTarget = HitTarget.Text))

        assertThat(t.newState).isEqualTo(GestureState.SelectionDragging(SelectionEdge.End, p10))
        assertThat(t.actions).containsExactly(GestureAction.TextLongPress(p10))
    }

    @Test
    fun `SingleTouch + Timeout on Empty lingers with pan and no action`() {
        val t = engine.process(singleTouch, timeout(), ctx(hitTarget = HitTarget.Empty))

        assertThat(t.newState).isEqualTo(GestureState.Lingering(p0, panEligible = true))
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `SingleTouch + Timeout on TextWithElementSelected deselects then signals TextLongPress in order and enters SelectionDragging (ADR-0081)`() {
        val st = GestureState.SingleTouch(p10, PointerKind.Touch, 1L)
        val t = engine.process(st, timeout(p10), ctx(hitTarget = HitTarget.TextWithElementSelected))

        assertThat(t.newState).isEqualTo(GestureState.SelectionDragging(SelectionEdge.End, p10))
        assertThat(t.actions).containsExactly(
            GestureAction.ElementDeselect,
            GestureAction.TextLongPress(p10)
        ).inOrder()
    }

    @Test
    fun `SingleTouch + Timeout on SelectionHandle enters SelectionDragging with grab signal`() {
        val st = GestureState.SingleTouch(p10, PointerKind.Touch, 1L)
        val hit = HitTarget.SelectionHandle(SelectionEdge.Start)
        val t = engine.process(st, timeout(p10), ctx(hitTarget = hit))

        // 핸들 위에서 느리게 눌러도 잡은 채 대기 — TextTap/TextLongPress 어느 것도 내지 않는다.
        assertThat(t.newState).isEqualTo(GestureState.SelectionDragging(SelectionEdge.Start, p10))
        assertThat(t.actions).containsExactly(GestureAction.SelectionHandleGrab(hit))
    }

    // PointerUp — Element / Text / Empty / TextWithElementSelected
    @Test
    fun `SingleTouch + PointerUp on Element taps to select (G9)`() {
        val hit = elementHit()
        val t = engine.process(singleTouch, up(p0), ctx(hitTarget = hit))

        assertThat(t.newState).isEqualTo(GestureState.Idle)
        assertThat(t.actions).containsExactly(GestureAction.ElementTap(hit))
    }

    @Test
    fun `SingleTouch + PointerUp on Text places cursor (G6)`() {
        val t = engine.process(singleTouch, up(p10), ctx(hitTarget = HitTarget.Text))

        assertThat(t.newState).isEqualTo(GestureState.Idle)
        assertThat(t.actions).containsExactly(GestureAction.TextTap(p10))
    }

    @Test
    fun `SingleTouch + PointerUp on Text with tapCount 2 or 3 signals TextMultiTap instead of TextTap`() {
        for (count in listOf(2, 3)) {
            val t = engine.process(singleTouch, up(p10), ctx(hitTarget = HitTarget.Text, tapCount = count))

            assertThat(t.newState).isEqualTo(GestureState.Idle)
            assertThat(t.actions).containsExactly(GestureAction.TextMultiTap(p10, count))
        }
    }

    @Test
    fun `SingleTouch + PointerUp on SelectionHandle with tapCount 1 is no-op`() {
        val hit = HitTarget.SelectionHandle(SelectionEdge.End)
        val t = engine.process(singleTouch, up(p0), ctx(hitTarget = hit))

        // 핸들 위 단일 tap 은 아무 것도 하지 않는다 — TextTap/TextLongPress 어느 것도 내지 않는다.
        assertThat(t.newState).isEqualTo(GestureState.Idle)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `SingleTouch + PointerUp on SelectionHandle with tapCount 3 signals TextMultiTap (triple-tap protection)`() {
        val hit = HitTarget.SelectionHandle(SelectionEdge.End)
        val t = engine.process(singleTouch, up(p10), ctx(hitTarget = hit, tapCount = 3))

        assertThat(t.newState).isEqualTo(GestureState.Idle)
        assertThat(t.actions).containsExactly(GestureAction.TextMultiTap(p10, 3))
    }

    @Test
    fun `SingleTouch + PointerUp on Empty deselects (G8)`() {
        val t = engine.process(singleTouch, up(p0), ctx(hitTarget = HitTarget.Empty))

        assertThat(t.newState).isEqualTo(GestureState.Idle)
        assertThat(t.actions).containsExactly(GestureAction.Deselect)
    }

    @Test
    fun `SingleTouch + PointerUp on TextWithElementSelected deselects`() {
        val t = engine.process(singleTouch, up(p0), ctx(hitTarget = HitTarget.TextWithElementSelected))

        assertThat(t.newState).isEqualTo(GestureState.Idle)
        assertThat(t.actions).containsExactly(GestureAction.Deselect)
    }

    @Test
    fun `SingleTouch + PointerUp on TextWithElementSelected deselects regardless of tapCount`() {
        val t = engine.process(
            singleTouch,
            up(p0),
            ctx(hitTarget = HitTarget.TextWithElementSelected, tapCount = 2)
        )

        assertThat(t.newState).isEqualTo(GestureState.Idle)
        assertThat(t.actions).containsExactly(GestureAction.Deselect)
    }

    @Test
    fun `SingleTouch + MultiFingerMove promotes to ZoomPan with no conflict`() {
        val t = engine.process(singleTouch, multi(centroid = p10), ctx())

        assertThat(t.newState).isEqualTo(GestureState.ZoomPan(p10))
        assertThat(t.actions).containsExactly(
            GestureAction.ViewportTransform(p10, factor = 1.2f, panDelta = PointPx(2f, 0f))
        )
    }

    @Test
    fun `SingleTouch + Cancel returns to Idle with no-op`() {
        val t = engine.process(singleTouch, GestureEvent.Cancel, ctx())
        assertThat(t.newState).isEqualTo(GestureState.Idle)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    // ════════════════════════════════════════════════════════════════════════════
    //  상태 3 — Panning (× 6 이벤트)
    // ════════════════════════════════════════════════════════════════════════════

    @Test
    fun `Panning + PointerDown is no-op`() {
        val t = engine.process(panning, down(p10), ctx())
        assertThat(t.newState).isEqualTo(panning)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `Panning + PointerMove emits ViewportTransform with frame delta (G15)`() {
        val t = engine.process(GestureState.Panning(p0), move(p10), ctx())

        assertThat(t.newState).isEqualTo(GestureState.Panning(p10))
        assertThat(t.actions).containsExactly(
            GestureAction.ViewportTransform(p10, factor = 1f, panDelta = p10 - p0)
        )
    }

    @Test
    fun `Panning + PointerUp returns to Idle`() {
        val t = engine.process(panning, up(p10), ctx())
        assertThat(t.newState).isEqualTo(GestureState.Idle)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `Panning + Timeout is no-op`() {
        val t = engine.process(panning, timeout(), ctx())
        assertThat(t.newState).isEqualTo(panning)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `Panning + MultiFingerMove promotes to ZoomPan with no conflict (continuity)`() {
        val t = engine.process(panning, multi(centroid = p10), ctx())

        assertThat(t.newState).isEqualTo(GestureState.ZoomPan(p10))
        // Panning conflict = empty → viewport 만
        assertThat(t.actions).containsExactly(
            GestureAction.ViewportTransform(p10, factor = 1.2f, panDelta = PointPx(2f, 0f))
        )
    }

    @Test
    fun `Panning + Cancel returns to Idle with no-op`() {
        val t = engine.process(panning, GestureEvent.Cancel, ctx())
        assertThat(t.newState).isEqualTo(GestureState.Idle)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    // ════════════════════════════════════════════════════════════════════════════
    //  상태 4 — ZoomPan (× 6 이벤트)
    // ════════════════════════════════════════════════════════════════════════════

    @Test
    fun `ZoomPan + PointerDown is no-op`() {
        val t = engine.process(zoomPan, down(p10), ctx())
        assertThat(t.newState).isEqualTo(zoomPan)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `ZoomPan + PointerMove is no-op (single pointer ignored mid-zoom)`() {
        val t = engine.process(zoomPan, move(p10), ctx())
        assertThat(t.newState).isEqualTo(zoomPan)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `ZoomPan + PointerUp returns to Idle (G16)`() {
        val t = engine.process(zoomPan, up(p10), ctx())
        assertThat(t.newState).isEqualTo(GestureState.Idle)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `ZoomPan + Timeout is no-op`() {
        val t = engine.process(zoomPan, timeout(), ctx())
        assertThat(t.newState).isEqualTo(zoomPan)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `ZoomPan + MultiFingerMove continues zoom (G16)`() {
        val t = engine.process(zoomPan, multi(centroid = pFar, zoom = 0.9f, pan = PointPx(1f, 1f)), ctx())

        assertThat(t.newState).isEqualTo(GestureState.ZoomPan(pFar))
        assertThat(t.actions).containsExactly(
            GestureAction.ViewportTransform(pFar, factor = 0.9f, panDelta = PointPx(1f, 1f))
        )
    }

    @Test
    fun `ZoomPan + Cancel returns to Idle with no-op`() {
        val t = engine.process(zoomPan, GestureEvent.Cancel, ctx())
        assertThat(t.newState).isEqualTo(GestureState.Idle)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    // ════════════════════════════════════════════════════════════════════════════
    //  상태 5 — Handwriting (× 6 이벤트)
    // ════════════════════════════════════════════════════════════════════════════

    @Test
    fun `Handwriting + PointerDown is no-op`() {
        val t = engine.process(handwriting, down(p10), ctx())
        assertThat(t.newState).isEqualTo(handwriting)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `Handwriting + PointerMove emits StrokeMove and preserves pointerKind (G1)`() {
        val hw = GestureState.Handwriting(p0, PointerKind.Stylus)
        val t = engine.process(hw, move(p10, pressure = 0.6f), ctx())

        assertThat(t.newState).isEqualTo(GestureState.Handwriting(p10, PointerKind.Stylus))
        assertThat(t.actions).containsExactly(GestureAction.StrokeMove(p10, 0.6f))
    }

    @Test
    fun `Handwriting + PointerUp ends stroke (G1)`() {
        val t = engine.process(handwriting, up(p10), ctx())
        assertThat(t.newState).isEqualTo(GestureState.Idle)
        assertThat(t.actions).containsExactly(GestureAction.StrokeEnd)
    }

    @Test
    fun `Handwriting + Timeout is no-op`() {
        val t = engine.process(handwriting, timeout(), ctx())
        assertThat(t.newState).isEqualTo(handwriting)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `Handwriting + MultiFingerMove cancels stroke then promotes (G3)`() {
        val t = engine.process(handwriting, multi(centroid = p10), ctx())

        assertThat(t.newState).isEqualTo(GestureState.ZoomPan(p10))
        assertThat(t.actions).containsExactly(
            GestureAction.StrokeCancel,
            GestureAction.ViewportTransform(p10, factor = 1.2f, panDelta = PointPx(2f, 0f))
        ).inOrder()
    }

    @Test
    fun `Handwriting + Cancel cancels stroke and returns to Idle`() {
        val t = engine.process(handwriting, GestureEvent.Cancel, ctx())
        assertThat(t.newState).isEqualTo(GestureState.Idle)
        assertThat(t.actions).containsExactly(GestureAction.StrokeCancel)
    }

    // ════════════════════════════════════════════════════════════════════════════
    //  상태 6 — ShapeDrawing (× 6 이벤트)
    // ════════════════════════════════════════════════════════════════════════════

    @Test
    fun `ShapeDrawing + PointerDown is no-op`() {
        val t = engine.process(shapeDrawing, down(p10), ctx())
        assertThat(t.newState).isEqualTo(shapeDrawing)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `ShapeDrawing + PointerMove emits ShapeDrawMove and preserves startPos (G4)`() {
        val sd = GestureState.ShapeDrawing(p0, p0)
        val t = engine.process(sd, move(p10), ctx())

        assertThat(t.newState).isEqualTo(GestureState.ShapeDrawing(p0, p10))
        assertThat(t.actions).containsExactly(GestureAction.ShapeDrawMove(p10))
    }

    @Test
    fun `ShapeDrawing + PointerUp commits shape (G4)`() {
        val t = engine.process(shapeDrawing, up(p10), ctx())
        assertThat(t.newState).isEqualTo(GestureState.Idle)
        assertThat(t.actions).containsExactly(GestureAction.ShapeDrawEnd)
    }

    @Test
    fun `ShapeDrawing + Timeout is no-op`() {
        val t = engine.process(shapeDrawing, timeout(), ctx())
        assertThat(t.newState).isEqualTo(shapeDrawing)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `ShapeDrawing + MultiFingerMove cancels shape then promotes (G5)`() {
        val t = engine.process(shapeDrawing, multi(centroid = p10), ctx())

        assertThat(t.newState).isEqualTo(GestureState.ZoomPan(p10))
        assertThat(t.actions).containsExactly(
            GestureAction.ShapeDrawCancel,
            GestureAction.ViewportTransform(p10, factor = 1.2f, panDelta = PointPx(2f, 0f))
        ).inOrder()
        // commit 과 구별
        assertThat(t.actions).doesNotContain(GestureAction.ShapeDrawEnd)
    }

    @Test
    fun `ShapeDrawing + Cancel discards shape and returns to Idle`() {
        val t = engine.process(shapeDrawing, GestureEvent.Cancel, ctx())
        assertThat(t.newState).isEqualTo(GestureState.Idle)
        assertThat(t.actions).containsExactly(GestureAction.ShapeDrawCancel)
        assertThat(t.actions).doesNotContain(GestureAction.ShapeDrawEnd)
    }

    // ════════════════════════════════════════════════════════════════════════════
    //  상태 7 — ElementManipulating (× 6 이벤트)
    // ════════════════════════════════════════════════════════════════════════════

    @Test
    fun `ElementManipulating + PointerDown is no-op`() {
        val t = engine.process(elementManipulating, down(p10), ctx())
        assertThat(t.newState).isEqualTo(elementManipulating)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `ElementManipulating + PointerMove drags and preserves hit (G10)`() {
        val hit = elementHit()
        val em = GestureState.ElementManipulating(hit, p0)
        val t = engine.process(em, move(p10), ctx())

        assertThat(t.newState).isEqualTo(GestureState.ElementManipulating(hit, p10))
        assertThat(t.actions).containsExactly(GestureAction.ElementDragTo(p10))
    }

    @Test
    fun `ElementManipulating + PointerUp releases (finishTransform) (G10)`() {
        val t = engine.process(elementManipulating, up(p10), ctx())
        assertThat(t.newState).isEqualTo(GestureState.Idle)
        assertThat(t.actions).containsExactly(GestureAction.ElementRelease)
    }

    @Test
    fun `ElementManipulating + Timeout is no-op`() {
        val t = engine.process(elementManipulating, timeout(), ctx())
        assertThat(t.newState).isEqualTo(elementManipulating)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `ElementManipulating + MultiFingerMove cancels element then promotes (G14)`() {
        val t = engine.process(elementManipulating, multi(centroid = p10), ctx())

        assertThat(t.newState).isEqualTo(GestureState.ZoomPan(p10))
        assertThat(t.actions).containsExactly(
            GestureAction.ElementCancel,
            GestureAction.ViewportTransform(p10, factor = 1.2f, panDelta = PointPx(2f, 0f))
        ).inOrder()
        // release 와 구별
        assertThat(t.actions).doesNotContain(GestureAction.ElementRelease)
    }

    @Test
    fun `ElementManipulating + Cancel cancels element and returns to Idle`() {
        val t = engine.process(elementManipulating, GestureEvent.Cancel, ctx())
        assertThat(t.newState).isEqualTo(GestureState.Idle)
        assertThat(t.actions).containsExactly(GestureAction.ElementCancel)
        assertThat(t.actions).doesNotContain(GestureAction.ElementRelease)
    }

    // ════════════════════════════════════════════════════════════════════════════
    //  상태 8 — SelectionDragging (× 6 이벤트)
    // ════════════════════════════════════════════════════════════════════════════

    @Test
    fun `SelectionDragging + PointerDown is no-op`() {
        val t = engine.process(selectionDragging, down(p10), ctx())
        assertThat(t.newState).isEqualTo(selectionDragging)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `SelectionDragging + PointerMove drags and preserves edge`() {
        val sd = GestureState.SelectionDragging(SelectionEdge.Start, p0)
        val t = engine.process(sd, move(p10), ctx())

        assertThat(t.newState).isEqualTo(GestureState.SelectionDragging(SelectionEdge.Start, p10))
        assertThat(t.actions).containsExactly(GestureAction.SelectionDragTo(p10))
    }

    @Test
    fun `SelectionDragging + PointerUp ends drag`() {
        val t = engine.process(selectionDragging, up(p10), ctx())
        assertThat(t.newState).isEqualTo(GestureState.Idle)
        assertThat(t.actions).containsExactly(GestureAction.SelectionDragEnd)
    }

    @Test
    fun `SelectionDragging + Timeout is no-op`() {
        val t = engine.process(selectionDragging, timeout(), ctx())
        assertThat(t.newState).isEqualTo(selectionDragging)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `SelectionDragging + MultiFingerMove ends drag then promotes`() {
        val t = engine.process(selectionDragging, multi(centroid = p10), ctx())

        assertThat(t.newState).isEqualTo(GestureState.ZoomPan(p10))
        assertThat(t.actions).containsExactly(
            GestureAction.SelectionDragEnd,
            GestureAction.ViewportTransform(p10, factor = 1.2f, panDelta = PointPx(2f, 0f))
        ).inOrder()
    }

    @Test
    fun `SelectionDragging + Cancel ends drag and returns to Idle`() {
        val t = engine.process(selectionDragging, GestureEvent.Cancel, ctx())
        assertThat(t.newState).isEqualTo(GestureState.Idle)
        assertThat(t.actions).containsExactly(GestureAction.SelectionDragEnd)
    }

    // ════════════════════════════════════════════════════════════════════════════
    //  참조 투명성 (property) — 동일 입력 → 동일 출력
    // ════════════════════════════════════════════════════════════════════════════

    @Test
    fun `process is referentially transparent across all 60 cells`() {
        val states = listOf(
            GestureState.Idle,
            singleTouch,
            panning,
            zoomPan,
            handwriting,
            shapeDrawing,
            elementManipulating,
            selectionDragging,
            imagePlacing,
            lingeringPan,
            lingeringHold
        )
        val events = listOf(
            down(p10, PointerKind.Touch),
            move(p10),
            up(p10),
            timeout(),
            multi(),
            GestureEvent.Cancel
        )
        val contexts = listOf(
            ctx(hitTarget = HitTarget.Empty),
            ctx(hitTarget = HitTarget.Text),
            ctx(hitTarget = HitTarget.TextWithElementSelected),
            ctx(hitTarget = elementHit()),
            ctx(hitTarget = HitTarget.SelectionHandle(SelectionEdge.Start)),
            ctx(inputMode = InputMode.ShapeDrawing, shapeAvailable = true),
            ctx(pointerKind = PointerKind.Stylus),
            ctx(hitTarget = HitTarget.Text, tapCount = 2),
            ctx(placementActive = true)
        )

        for (s in states) {
            for (e in events) {
                for (c in contexts) {
                    val first = engine.process(s, e, c)
                    val second = engine.process(s, e, c)
                    // 구조 동등성 (HitTarget.Element 가 식별 키만 보유 → 람다 인스턴스 무관)
                    assertThat(first).isEqualTo(second)
                }
            }
        }
    }

    @Test
    fun `every transition yields at least one action`() {
        // 60 셀 + 분기 전수에서 actions 가 비지 않음(항상 None 이상) — 어댑터 라우팅 누락 방지.
        val states = listOf(
            GestureState.Idle,
            singleTouch,
            panning,
            zoomPan,
            handwriting,
            shapeDrawing,
            elementManipulating,
            selectionDragging,
            imagePlacing,
            lingeringPan,
            lingeringHold
        )
        val events = listOf(down(p10), move(pFar), up(p10), timeout(), multi(), GestureEvent.Cancel)
        val contexts = listOf(ctx(hitTarget = elementHit()), ctx(placementActive = true))

        for (s in states) {
            for (e in events) {
                for (c in contexts) {
                    val t = engine.process(s, e, c)
                    assertThat(t.actions).isNotEmpty()
                }
            }
        }
    }

    // ════════════════════════════════════════════════════════════════════════════
    //  배치 모드 진입 (Idle + PointerDown, placementActive) · 상태 9 — ImagePlacing (× 6 이벤트)
    // ════════════════════════════════════════════════════════════════════════════

    @Test
    fun `Idle + PointerDown in placement mode begins ImagePlacing for Touch`() {
        val t = engine.process(GestureState.Idle, down(p10, PointerKind.Touch), ctx(placementActive = true))

        assertThat(t.newState).isEqualTo(GestureState.ImagePlacing(p10, p10))
        assertThat(t.actions).containsExactly(GestureAction.PlacementStart(p10))
    }

    @Test
    fun `Idle + PointerDown in placement mode begins ImagePlacing for Stylus instead of Handwriting`() {
        val t = engine.process(
            GestureState.Idle,
            down(p10, PointerKind.Stylus),
            ctx(pointerKind = PointerKind.Stylus, placementActive = true)
        )

        assertThat(t.newState).isEqualTo(GestureState.ImagePlacing(p10, p10))
        assertThat(t.actions).containsExactly(GestureAction.PlacementStart(p10))
    }

    @Test
    fun `Idle + PointerDown in placement mode begins ImagePlacing for Mouse instead of skipping`() {
        val t = engine.process(
            GestureState.Idle,
            down(p10, PointerKind.Mouse),
            ctx(pointerKind = PointerKind.Mouse, placementActive = true)
        )

        assertThat(t.newState).isEqualTo(GestureState.ImagePlacing(p10, p10))
        assertThat(t.actions).containsExactly(GestureAction.PlacementStart(p10))
    }

    @Test
    fun `Idle + PointerDown in placement mode wins over ShapeDrawing mode and finger-as-pen`() {
        val t = engine.process(
            GestureState.Idle,
            down(p10, PointerKind.Touch),
            ctx(
                inputMode = InputMode.ShapeDrawing,
                shapeAvailable = true,
                fingerAsPenEnabled = true,
                placementActive = true
            )
        )

        assertThat(t.newState).isEqualTo(GestureState.ImagePlacing(p10, p10))
        assertThat(t.actions).containsExactly(GestureAction.PlacementStart(p10))
    }

    @Test
    fun `Idle + PointerDown outside placement mode keeps the existing routes`() {
        // 대조 — placementActive 가 false 면 Touch 는 SingleTouch, Stylus 는 Handwriting, Mouse 는 skip.
        val touch = engine.process(GestureState.Idle, down(p10, PointerKind.Touch), ctx())
        val stylus = engine.process(
            GestureState.Idle,
            down(p10, PointerKind.Stylus),
            ctx(pointerKind = PointerKind.Stylus)
        )
        val mouse = engine.process(
            GestureState.Idle,
            down(p10, PointerKind.Mouse),
            ctx(pointerKind = PointerKind.Mouse)
        )

        assertThat(touch.newState).isEqualTo(GestureState.SingleTouch(p10, PointerKind.Touch, 1L))
        assertThat(stylus.newState).isEqualTo(GestureState.Handwriting(p10, PointerKind.Stylus))
        assertThat(mouse.newState).isEqualTo(GestureState.Idle)
        assertThat(mouse.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `ImagePlacing + PointerDown is no-op`() {
        val t = engine.process(imagePlacing, down(p10), ctx())

        assertThat(t.newState).isEqualTo(imagePlacing)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `ImagePlacing + PointerMove moves the ghost and keeps the start position`() {
        val t = engine.process(imagePlacing, move(pFar), ctx())

        assertThat(t.newState).isEqualTo(GestureState.ImagePlacing(p0, pFar))
        assertThat(t.actions).containsExactly(GestureAction.PlacementMove(pFar))
    }

    @Test
    fun `ImagePlacing + PointerUp commits the placement and returns to Idle`() {
        val t = engine.process(GestureState.ImagePlacing(p0, pFar), up(pFar), ctx())

        assertThat(t.newState).isEqualTo(GestureState.Idle)
        assertThat(t.actions).containsExactly(GestureAction.PlacementEnd)
    }

    @Test
    fun `ImagePlacing + Timeout is no-op`() {
        val t = engine.process(imagePlacing, timeout(), ctx())

        assertThat(t.newState).isEqualTo(imagePlacing)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `ImagePlacing + MultiFingerMove cancels the ghost then promotes to ZoomPan`() {
        val t = engine.process(imagePlacing, multi(), ctx())

        assertThat(t.newState).isEqualTo(GestureState.ZoomPan(p10))
        assertThat(t.actions).hasSize(2)
        assertThat(t.actions[0]).isEqualTo(GestureAction.PlacementCancel)
        assertThat(t.actions[1]).isEqualTo(GestureAction.ViewportTransform(p10, 1.2f, PointPx(2f, 0f)))
    }

    @Test
    fun `ImagePlacing + Cancel cancels the ghost and returns to Idle`() {
        val t = engine.process(imagePlacing, GestureEvent.Cancel, ctx())

        assertThat(t.newState).isEqualTo(GestureState.Idle)
        assertThat(t.actions).containsExactly(GestureAction.PlacementCancel)
    }

    // ════════════════════════════════════════════════════════════════════════════
    //  ViewportTransform 판정 (G15 1-finger / G16 2-finger)
    // ════════════════════════════════════════════════════════════════════════════

    @Test
    fun `one-finger pan yields factor one ViewportTransform (G15)`() {
        val t = engine.process(GestureState.Panning(p0), move(p10), ctx())
        val vt = t.actions.single() as GestureAction.ViewportTransform
        assertThat(vt.factor).isEqualTo(1f)
    }

    // ════════════════════════════════════════════════════════════════════════════
    //  상태 10 — Lingering 잔여 대기 (× 6 이벤트)
    // ════════════════════════════════════════════════════════════════════════════

    private val lingeringPan = GestureState.Lingering(p0, panEligible = true)
    private val lingeringHold = GestureState.Lingering(p0, panEligible = false)

    @Test
    fun `Lingering with pan + move beyond slop pans from the anchor`() {
        val far = PointPx(0f, 100f)
        val t = engine.process(lingeringPan, move(far), ctx())

        assertThat(t.newState).isEqualTo(GestureState.Panning(far))
        assertThat(t.actions).containsExactly(
            GestureAction.ViewportTransform(centroid = far, factor = 1f, panDelta = PointPx(0f, 100f))
        )
    }

    @Test
    fun `Lingering with pan + move within slop stays`() {
        val near = PointPx(0f, slop / 2f)
        val t = engine.process(lingeringPan, move(near), ctx())

        assertThat(t.newState).isEqualTo(lingeringPan)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `Lingering without pan + move beyond slop stays`() {
        val t = engine.process(lingeringHold, move(PointPx(0f, 100f)), ctx())

        assertThat(t.newState).isEqualTo(lingeringHold)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `Lingering + up ends in Idle without a tap`() {
        for (state in listOf(lingeringPan, lingeringHold)) {
            val t = engine.process(state, up(), ctx(hitTarget = HitTarget.Text))

            assertThat(t.newState).isEqualTo(GestureState.Idle)
            assertThat(t.actions).containsExactly(GestureAction.None)
        }
    }

    @Test
    fun `Lingering + two-finger promotes to ZoomPan without a conflict action`() {
        for (state in listOf(lingeringPan, lingeringHold)) {
            val t = engine.process(state, multi(), ctx())

            assertThat(t.newState).isEqualTo(GestureState.ZoomPan(p10))
            assertThat(t.actions).containsExactly(
                GestureAction.ViewportTransform(centroid = p10, factor = 1.2f, panDelta = PointPx(2f, 0f))
            )
        }
    }

    @Test
    fun `Lingering + cancel ends in Idle with no action`() {
        for (state in listOf(lingeringPan, lingeringHold)) {
            val t = engine.process(state, GestureEvent.Cancel, ctx())

            assertThat(t.newState).isEqualTo(GestureState.Idle)
            assertThat(t.actions).containsExactly(GestureAction.None)
        }
    }

    @Test
    fun `Lingering + down or timeout stays`() {
        for (state in listOf(lingeringPan, lingeringHold)) {
            for (event in listOf(down(), timeout())) {
                val t = engine.process(state, event, ctx())

                assertThat(t.newState).isEqualTo(state)
                assertThat(t.actions).containsExactly(GestureAction.None)
            }
        }
    }

    @Test
    fun `two-finger move carries zoom factor and pan from event (G16)`() {
        val t = engine.process(
            zoomPan,
            multi(centroid = PointPx(50f, 60f), zoom = 1.5f, pan = PointPx(3f, -4f)),
            ctx()
        )
        val vt = t.actions.single() as GestureAction.ViewportTransform
        assertThat(vt.centroid).isEqualTo(PointPx(50f, 60f))
        assertThat(vt.factor).isEqualTo(1.5f)
        assertThat(vt.panDelta).isEqualTo(PointPx(3f, -4f))
    }
}
