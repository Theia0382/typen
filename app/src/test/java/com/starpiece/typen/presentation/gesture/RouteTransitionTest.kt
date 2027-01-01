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
import com.starpiece.typen.domain.editor.SelectionEdge
import com.starpiece.typen.presentation.input.InputMode
import org.junit.Test

/**
 * [DefaultGestureEngine] 의 **라우팅 우선순위 불변식** 회귀 게이트.
 *
 * `GestureEngineTest` 가 상태 × 이벤트 셀의 개별 전이를 그룹별로 덮는다면, 본 테스트는
 * `process()` 의 **분기 우선순위 자체**(어느 규칙이 어느 규칙보다 먼저 매칭되는가)를 상태 전수
 * 순회로 고정한다. 이 우선순위가 깨지면 진행 제스처가 2-finger / 시스템 취소에 선점되지 못해
 * stroke / shape / element 조작이 viewport 변형과 충돌하는 회귀가 발생한다.
 *
 * 고정하는 불변식:
 * 1. **2-finger 승격 최우선** — 모든 상태에서 [GestureEvent.MultiFingerMove] 가 상태별 전이보다
 *    먼저 매칭되어 [GestureState.ZoomPan] 으로 승격된다.
 * 2. **시스템 취소 차순위** — 모든 상태에서 [GestureEvent.Cancel] 이 상태별 전이보다 먼저
 *    매칭되어 [GestureState.Idle] 로 복귀한다.
 * 3. **종료 액션 → viewport 순서** — 진행 제스처가 있는 상태에서 2-finger 승격 시 종료 액션이
 *    `ViewportTransform` 보다 앞선다.
 * 4. **Idle PointerDown 진입 순서** — 지우개 입력(배치 모드 아님) > ShapeDrawing > 올가미 > 배치 > 손글씨 > SingleTouch > 무시.
 *    어댑터는 이 전이가 낸 상태로 down 의 경로를 고른다(진입 판정의 단일 권위).
 * 5. **초기 동시 2-finger** — 첫 프레임이 2-finger 이면 부작용 없이 곧장 ZoomPan 승격.
 *
 * 엔진은 순수 함수이므로 Robolectric / mock 이 불필요하다.
 */
class RouteTransitionTest : BaseTest() {

    private val engine = DefaultGestureEngine()

    private val p0 = PointPx(Px(0f), Px(0f))
    private val centroid = PointPx(Px(10f), Px(10f))

    private fun ctx(
        inputMode: InputMode = InputMode.TextInput,
        fingerAsPenEnabled: Boolean = false,
        shapeAvailable: Boolean = false,
        hitTarget: HitTarget = HitTarget.Empty,
        placementActive: Boolean = false
    ) = GestureContext(
        inputMode = inputMode,
        fingerAsPenEnabled = fingerAsPenEnabled,
        shapeAvailable = shapeAvailable,
        hitTarget = hitTarget,
        touchSlop = Px(8f),
        placementActive = placementActive
    )

    /** 11 arm 전수 — 우선순위 불변식을 상태 무관하게 순회 검증하기 위한 대표 인스턴스. */
    private val allStates: List<GestureState> = listOf(
        GestureState.Idle,
        GestureState.SingleTouch(p0),
        GestureState.Panning(p0),
        GestureState.ZoomPan,
        GestureState.Handwriting,
        GestureState.ShapeDrawing,
        GestureState.Lassoing,
        GestureState.ElementManipulating,
        GestureState.SelectionDragging,
        GestureState.ImagePlacing,
        GestureState.Lingering(p0, panEligible = true)
    )

    private val multi = GestureEvent.MultiFingerMove(
        centroid = centroid,
        zoomChange = 1.2f,
        panChange = PointPx(Px(2f), Px(0f))
    )

    // ── 불변식 1: 2-finger 승격 최우선 (모든 상태) ──────────────────────────────────

    @Test
    fun `MultiFingerMove promotes to ZoomPan from every one of the eleven states`() {
        for (state in allStates) {
            val t = engine.process(state, multi, ctx())
            assertThat(t.newState).isEqualTo(GestureState.ZoomPan)
            // 마지막 액션은 항상 ViewportTransform (앞에 종료 액션이 0~1개 prepend 가능)
            assertThat(t.actions.last()).isInstanceOf(GestureAction.ViewportTransform::class.java)
        }
    }

    @Test
    fun `MultiFingerMove ViewportTransform carries event centroid zoom and pan unchanged`() {
        for (state in allStates) {
            val vt = engine.process(state, multi, ctx()).actions
                .last() as GestureAction.ViewportTransform
            assertThat(vt.centroid).isEqualTo(centroid)
            assertThat(vt.factor).isEqualTo(1.2f)
            assertThat(vt.panDelta).isEqualTo(PointPx(Px(2f), Px(0f)))
        }
    }

    // ── 불변식 2: 시스템 취소 차순위 (모든 상태) ────────────────────────────────────

    @Test
    fun `Cancel returns to Idle from every one of the eleven states`() {
        for (state in allStates) {
            val t = engine.process(state, GestureEvent.Cancel, ctx())
            assertThat(t.newState).isEqualTo(GestureState.Idle)
        }
    }

    @Test
    fun `Cancel emits a single cancel-or-none action for every state`() {
        for (state in allStates) {
            val actions = engine.process(state, GestureEvent.Cancel, ctx()).actions
            assertThat(actions).hasSize(1)
            val expected: GestureAction = when (state) {
                is GestureState.Handwriting -> GestureAction.StrokeCancel
                is GestureState.ShapeDrawing -> GestureAction.ShapeDrawCancel
                is GestureState.Lassoing -> GestureAction.LassoCancel
                is GestureState.ElementManipulating -> GestureAction.ElementCancel
                is GestureState.SelectionDragging -> GestureAction.SelectionDragEnd
                is GestureState.ImagePlacing -> GestureAction.PlacementCancel
                else -> GestureAction.None
            }
            assertThat(actions.single()).isEqualTo(expected)
        }
    }

    // ── 불변식 3: 종료 액션 → viewport 순서 (진행 제스처 상태) ───────────────────────

    @Test
    fun `progress states prepend their cancel action before ViewportTransform on two-finger`() {
        val expectedHead = mapOf(
            GestureState.Handwriting to GestureAction.StrokeCancel,
            GestureState.ShapeDrawing to GestureAction.ShapeDrawCancel,
            GestureState.Lassoing to GestureAction.LassoCancel,
            GestureState.ElementManipulating to GestureAction.ElementCancel,
            GestureState.SelectionDragging to GestureAction.SelectionDragEnd,
            GestureState.ImagePlacing to GestureAction.PlacementCancel
        )
        for ((state, head) in expectedHead) {
            val actions = engine.process(state, multi, ctx()).actions
            assertThat(actions).hasSize(2)
            assertThat(actions[0]).isEqualTo(head)
            assertThat(actions[1]).isInstanceOf(GestureAction.ViewportTransform::class.java)
        }
    }

    @Test
    fun `non-progress states emit ViewportTransform only on two-finger (no termination prepend)`() {
        val nonProgress = listOf(
            GestureState.Idle,
            GestureState.SingleTouch(p0),
            GestureState.Panning(p0),
            GestureState.ZoomPan,
            GestureState.Lingering(p0, panEligible = true),
            GestureState.Lingering(p0, panEligible = false)
        )
        for (state in nonProgress) {
            val actions = engine.process(state, multi, ctx()).actions
            assertThat(actions).hasSize(1)
            assertThat(actions.single()).isInstanceOf(GestureAction.ViewportTransform::class.java)
        }
    }

    // ── 불변식 4: Idle PointerDown 진입 순서 ──────────────────────────────────────────

    @Test
    fun `Idle down with eraser tip wins over ShapeDrawing mode (first match)`() {
        // 도형 도구가 무장돼 있어도 지우개 끝은 도형보다 먼저 매칭되어 손글씨(지우기) 상태로 간다.
        val t = engine.process(
            GestureState.Idle,
            GestureEvent.PointerDown(p0, PointerKind.Eraser),
            ctx(
                inputMode = InputMode.ShapeDrawing,
                fingerAsPenEnabled = false,
                shapeAvailable = true
            )
        )
        assertThat(t.newState).isEqualTo(GestureState.Handwriting)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `Idle down with ShapeDrawing mode wins over handwriting and single-touch (first match)`() {
        // ShapeDrawing 모드 & shapeAvailable 이면, 손글씨 유발 조건(fingerAsPen)이 동시에 켜져도
        // ShapeDrawing 이 먼저 매칭된다.
        val t = engine.process(
            GestureState.Idle,
            GestureEvent.PointerDown(p0, PointerKind.Touch),
            ctx(
                inputMode = InputMode.ShapeDrawing,
                fingerAsPenEnabled = true,
                shapeAvailable = true
            )
        )
        assertThat(t.newState).isEqualTo(GestureState.ShapeDrawing)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `Idle down with handwriting wins over single-touch when not in shape mode`() {
        // shapeAvailable=false 이면 ShapeDrawing 분기 탈락 → 손글씨(fingerAsPen)가 SingleTouch 보다 먼저.
        val t = engine.process(
            GestureState.Idle,
            GestureEvent.PointerDown(p0, PointerKind.Touch),
            ctx(
                inputMode = InputMode.ShapeDrawing,
                fingerAsPenEnabled = true,
                shapeAvailable = false
            )
        )
        assertThat(t.newState).isEqualTo(GestureState.Handwriting)
        assertThat(t.actions).containsExactly(GestureAction.None)
    }

    @Test
    fun `Idle down plain Touch falls through to SingleTouch when neither shape nor handwriting`() {
        val t = engine.process(
            GestureState.Idle,
            GestureEvent.PointerDown(p0, PointerKind.Touch),
            ctx(inputMode = InputMode.TextInput, fingerAsPenEnabled = false, shapeAvailable = false)
        )
        assertThat(t.newState).isEqualTo(GestureState.SingleTouch(p0))
        assertThat(t.actions.single()).isEqualTo(GestureAction.None)
    }

    @Test
    fun `Idle down with ShapeDrawing mode wins over placement mode`() {
        // 도형 모드와 배치 모드가 함께 켜진 down 은 도형으로 간다 — 지우개 입력도 배치 모드에서는 지우개 갈래를 건너뛰어 도형으로 간다.
        for (kind in listOf(PointerKind.Touch, PointerKind.Eraser)) {
            val t = engine.process(
                GestureState.Idle,
                GestureEvent.PointerDown(p0, kind),
                ctx(inputMode = InputMode.ShapeDrawing, shapeAvailable = true, placementActive = true)
            )
            assertThat(t.newState).isEqualTo(GestureState.ShapeDrawing)
            assertThat(t.actions).containsExactly(GestureAction.None)
        }
    }

    @Test
    fun `Idle down in placement mode alone places for stylus and eraser`() {
        // 대조 — 도형 모드가 아니면 배치 모드가 지우개 입력 · 스타일러스 갈래보다 먼저다.
        for (kind in listOf(PointerKind.Stylus, PointerKind.Eraser)) {
            val t = engine.process(
                GestureState.Idle,
                GestureEvent.PointerDown(p0, kind),
                ctx(inputMode = InputMode.TextInput, placementActive = true)
            )
            assertThat(t.newState).isEqualTo(GestureState.ImagePlacing)
            assertThat(t.actions).containsExactly(GestureAction.PlacementStart(p0))
        }
    }

    @Test
    fun `Idle down with mouse or unknown pointer is ignored`() {
        for (kind in listOf(PointerKind.Mouse, PointerKind.Unknown)) {
            val t = engine.process(GestureState.Idle, GestureEvent.PointerDown(p0, kind), ctx())
            assertThat(t.newState).isEqualTo(GestureState.Idle)
            assertThat(t.actions).containsExactly(GestureAction.None)
        }
    }

    @Test
    fun `Idle down with finger-as-pen on a direct-route hit waits in SingleTouch`() {
        // 손가락 펜 켬이어도 텍스트 선택 핸들 · 선택된 element 위 down 은 손글씨가 아니라 의도 미확정 대기다.
        val selectedElement = HitTarget.Element(
            elementId = ElementId("el-1"),
            grabbedHandle = null,
            grabBase = GrabBase(
                PageId("p-1"),
                PointEMU(Emu(1_000L), Emu(2_000L))
            ),
            selected = true
        )
        val hits = listOf(HitTarget.SelectionHandle(SelectionEdge.End), selectedElement)
        for (hit in hits) {
            val t = engine.process(
                GestureState.Idle,
                GestureEvent.PointerDown(p0, PointerKind.Touch),
                ctx(fingerAsPenEnabled = true, hitTarget = hit)
            )
            assertThat(t.newState).isEqualTo(GestureState.SingleTouch(p0))
            assertThat(t.actions).containsExactly(GestureAction.None)
        }
    }

    @Test
    fun `Idle down in lasso mode wins over placement and finger-as-pen handwriting`() {
        // 올가미 모드는 배치 · 손글씨 갈래보다 먼저다 — 손가락 펜이 켜져 있어도 한 손가락은 올가미다.
        for (kind in listOf(PointerKind.Stylus, PointerKind.Touch)) {
            val t = engine.process(
                GestureState.Idle,
                GestureEvent.PointerDown(p0, kind),
                ctx(inputMode = InputMode.Lasso, fingerAsPenEnabled = true, placementActive = true)
            )
            assertThat(t.newState).isEqualTo(GestureState.Lassoing)
            assertThat(t.actions).containsExactly(GestureAction.None)
        }
    }

    @Test
    fun `Idle down in lasso mode yields to eraser input and shape mode`() {
        // 대조 — 지우개 입력은 올가미 모드에서도 지운다, 도형 모드는 올가미 갈래 앞이다.
        val eraser = engine.process(
            GestureState.Idle,
            GestureEvent.PointerDown(p0, PointerKind.Eraser),
            ctx(inputMode = InputMode.Lasso)
        )
        assertThat(eraser.newState).isEqualTo(GestureState.Handwriting)
        val shape = engine.process(
            GestureState.Idle,
            GestureEvent.PointerDown(p0, PointerKind.Touch),
            ctx(inputMode = InputMode.ShapeDrawing, shapeAvailable = true)
        )
        assertThat(shape.newState).isEqualTo(GestureState.ShapeDrawing)
    }

    // ── 불변식 5: 초기 동시 2-finger ────────────────────────────────────────────────

    @Test
    fun `initial two-finger from Idle promotes straight to ZoomPan with no side-effect action`() {
        // 어댑터가 첫 프레임 2-finger 를 MultiFingerMove 로 주입했을 때, Idle 은 진행 제스처가
        // 없으므로 종료 액션 없이 ViewportTransform 만 산출 → stroke/element 첫 프레임 부작용 0.
        val t = engine.process(GestureState.Idle, multi, ctx())
        assertThat(t.newState).isEqualTo(GestureState.ZoomPan)
        assertThat(t.actions).hasSize(1)
        assertThat(t.actions.single()).isInstanceOf(GestureAction.ViewportTransform::class.java)
    }
}
