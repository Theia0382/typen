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
 * [DefaultGestureEngine] 10-arm FSM 의 **구조 불변식** 유한 전수 순회 게이트.
 *
 * 11 상태(arm) × 6 이벤트 = 66 셀 전수를 oracle 로 순회하며, 개별 route 전이 결과가 아니라
 * `process()` 전체에 걸친 구조 불변식만 단언한다. `RouteTransitionTest`(route 전이 I3/I4)·
 * `GestureEngineTest`(per-cell 전이)와 셀 단언이 겹치지 않도록, 본 파일은 아래 미swept 불변식만
 * 고정한다:
 *
 * - **I1**(전역 closure): 66 셀 모두 예외 없이 non-null [GestureTransition] 을 반환한다.
 * - **I2**(미정의 입력 보존): 각 arm 의 `else→noOp` 가 흡수하는 미정의 이벤트 셀은 `prev` 를
 *   유지하고 `[None]` 만 산출한다.
 * - **I5**(terminal action ⟹ Idle, 단방향 — gesture Spec INV-G12): terminal 액션 12개 중 하나라도 산출하는 셀은
 *   `newState is Idle` 이다. 역방향(Idle ⟹ terminal)은 단언하지 않는다. long-press 유지 드래그
 *   진입(`TextLongPress`)과 element 선택 해제만(`ElementDeselect`)은 [GestureState.SelectionDragging]
 *   진입 신호이고, element 컨텍스트 메뉴(`ElementContextMenu`)는 잔여 대기 [GestureState.Lingering] 진입
 *   신호라 terminal 이 아니다(묶음 메뉴 `BundleContextMenu` 도 손 뗌에서는 `Idle`, long-press 에서는 잔여 대기라 terminal 집합 밖이다). 그리기의 정상 종료는 엔진이 내지 않는다(그리기 진행은 어댑터의 그리기 경로 소유).
 * - **I6**(MultiFingerMove 최우선): 모든 arm 에서 [GestureEvent.MultiFingerMove] ⟹
 *   `newState is ZoomPan` 이고 액션 말미가 [GestureAction.ViewportTransform].
 * - **I7-승격**(Cancel 전역): 모든 arm 에서 [GestureEvent.Cancel] ⟹ `newState is Idle`.
 * - **I8**(None 배제): noOp 아닌 셀(`actions != [None]`)은 [GestureAction.None] 을 원소로 갖지
 *   않는다(sentinel false-green 차단).
 * - **I9**(진입 전이 출력 집합): `Idle` + `PointerDown` 의 새 상태는 진입 라우팅이 받는 여섯 상태(`Handwriting` ·
 *   `ShapeDrawing` · `Lassoing` · `ImagePlacing` · `SingleTouch` · `Idle`) 중 하나이고, 액션은 `ImagePlacing` 이면 `[PlacementStart(pos)]`,
 *   그 밖은 `[None]` 이다 — 입력 계층의 진입 라우팅은 나머지 상태를 받으면 실패한다.
 *
 * 엔진은 순수 함수이므로 Robolectric / mock 이 불필요하다.
 */
class GestureInvariantTest : BaseTest() {

    private val engine = DefaultGestureEngine()

    private val p0 = PointPx(Px(0f), Px(0f))
    private val pFar = PointPx(Px(1_000f), Px(1_000f))
    private val centroid = PointPx(Px(10f), Px(10f))

    /** down 시점 baking 컨텍스트 — hit 별 분기를 covers 하도록 hitTarget 파라미터화. */
    private fun ctx(hitTarget: HitTarget = HitTarget.Empty) = GestureContext(
        inputMode = InputMode.TextInput,
        fingerAsPenEnabled = false,
        shapeAvailable = false,
        hitTarget = hitTarget,
        touchSlop = Px(8f)
    )

    // ── 11 arm 전수 (대표 인스턴스) ────────────────────────────────────────────────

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

    // ── 6 event 전수 ──────────────────────────────────────────────────────────────
    //
    // PointerMove 는 slop 을 크게 초과(pFar)하도록 두어, SingleTouch arm 에서 slop-이내
    // noOp(prev) 경로가 아니라 hit 별 정상 전이로 흐르게 한다. 이로써 SingleTouch 의 `else`
    // 가 흡수하는 미정의 이벤트는 PointerDown 으로 한정되어 I2 화이트리스트가 깔끔히 닫힌다.

    private val pointerDown = GestureEvent.PointerDown(p0, PointerKind.Touch)
    private val pointerMove = GestureEvent.PointerMove(pFar)
    private val pointerUp = GestureEvent.PointerUp(p0)
    private val timeout = GestureEvent.Timeout
    private val multiFinger = GestureEvent.MultiFingerMove(
        centroid = centroid,
        zoomChange = 1.2f,
        panChange = PointPx(Px(2f), Px(0f))
    )
    private val cancel = GestureEvent.Cancel

    private val allEvents: List<GestureEvent> = listOf(
        pointerDown, pointerMove, pointerUp, timeout, multiFinger, cancel
    )

    /**
     * I5 terminal 액션 집합 — 12개 전체 열거(부분집합 임의 선택에 의한 약화 차단).
     *
     * 산출 시 즉시 [GestureState.Idle] 로 종결해야 하는 액션:
     * ElementTap / TextTap / Deselect(SingleTouch Up) · ElementRelease(ElementManipulating Up) · SelectionDragEnd
     * (SelectionDragging Up · Cancel · 2-finger 승격) · TextMultiTap(SingleTouch/SelectionHandle
     * tapCount≥2 Up) · StrokeCancel / ShapeDrawCancel / LassoCancel / ElementCancel(Cancel) · PlacementEnd
     * (ImagePlacing Up) · PlacementCancel(ImagePlacing Cancel).
     *
     * `TextLongPress`·`ElementDeselect` 는 [GestureState.SelectionDragging] **진입** 신호라
     * terminal 집합에서 빠진다. `ElementContextMenu` 는 잔여 대기 [GestureState.Lingering] 진입 신호라
     * 빠진다(메뉴를 띄운 손가락이 남아 있다 — 두 번째 손가락은 pinch).
     */
    private fun isTerminalAction(action: GestureAction): Boolean = when (action) {
        is GestureAction.ElementTap,
        is GestureAction.TextTap,
        is GestureAction.Deselect,
        is GestureAction.ElementRelease,
        is GestureAction.SelectionDragEnd,
        is GestureAction.TextMultiTap,
        is GestureAction.StrokeCancel,
        is GestureAction.ShapeDrawCancel,
        is GestureAction.LassoCancel,
        is GestureAction.ElementCancel,
        is GestureAction.PlacementEnd,
        is GestureAction.PlacementCancel -> true
        else -> false
    }

    /**
     * I2 화이트리스트 — 각 arm 의 `else` 가지가 흡수하는 미정의 이벤트 집합.
     *
     * `MultiFingerMove`/`Cancel` 은 `process()` 상단에서 선처리되어 arm 의 `else` 에 미도달하므로
     * 제외한다(I6/I7-승격 소관). PointerMove 는 slop 초과(pFar)라 진행 arm 에서 정상 전이를 타므로
     * `else` 에 흡수되지 않는다 — 따라서 화이트리스트에서 제외한다(ZoomPan · 그리기 상태 · pan 아닌 Lingering 은 아래처럼 흡수).
     *
     * - Idle: 그 외 이벤트(Move/Up/Timeout)는 `noOp(Idle)`. prev==Idle 이므로 `newState==prev` 동치.
     * - SingleTouch: PointerDown 만 `else→noOp(prev)`.
     * - Panning / ZoomPan / ElementManipulating / SelectionDragging / ImagePlacing:
     *   PointerDown / Timeout 이 `else→noOp(prev)`(ZoomPan 은 PointerMove 도 `else`이나 slop 초과
     *   여부와 무관하게 ZoomPan arm 은 PointerMove 를 처리하지 않으므로 포함).
     * - Handwriting / ShapeDrawing / Lassoing: 승격 · 취소 밖의 모든 이벤트(PointerDown / PointerMove / PointerUp / Timeout)를
     *   흡수한다 — 그리기 진행은 어댑터의 그리기 경로가 소유한다.
     * - Lingering: PointerDown / Timeout 이 `else→noOp(prev)`. pan 대상이 아니면 slop 초과 PointerMove 도 잔류.
     */
    private fun undefinedEvents(state: GestureState): List<GestureEvent> = when (state) {
        is GestureState.Idle -> listOf(pointerMove, pointerUp, timeout)
        is GestureState.SingleTouch -> listOf(pointerDown)
        is GestureState.Panning -> listOf(pointerDown, timeout)
        GestureState.ZoomPan -> listOf(pointerDown, pointerMove, timeout)
        GestureState.Handwriting -> listOf(pointerDown, pointerMove, pointerUp, timeout)
        GestureState.ShapeDrawing -> listOf(pointerDown, pointerMove, pointerUp, timeout)
        GestureState.Lassoing -> listOf(pointerDown, pointerMove, pointerUp, timeout)
        GestureState.ElementManipulating -> listOf(pointerDown, timeout)
        GestureState.SelectionDragging -> listOf(pointerDown, timeout)
        GestureState.ImagePlacing -> listOf(pointerDown, timeout)
        is GestureState.Lingering ->
            if (state.panEligible) listOf(pointerDown, timeout) else listOf(pointerDown, pointerMove, timeout)
    }

    // ── I1: 전역 closure (66 셀 전수) ──────────────────────────────────────────────

    @Test
    fun `I1 every state-event cell yields a non-null transition without throwing`() {
        for (state in allStates) {
            for (event in allEvents) {
                val transition = engine.process(state, event, ctx())
                // 66 셀 순회가 예외 없이 완주하는 것 자체가 closure 증명.
                assertThat(transition).isNotNull()
                assertThat(transition.actions).isNotEmpty()
            }
        }
    }

    // ── I2: 미정의 입력 보존 (else→noOp 흡수 셀) ────────────────────────────────────

    @Test
    fun `I2 undefined events are absorbed preserving prev state with a sole None action`() {
        for (state in allStates) {
            for (event in undefinedEvents(state)) {
                val transition = engine.process(state, event, ctx())
                assertThat(transition.newState).isEqualTo(state)
                assertThat(transition.actions).containsExactly(GestureAction.None)
            }
        }
    }

    // ── I5: terminal action ⟹ Idle (단방향) ────────────────────────────────────────

    @Test
    fun `I5 any cell emitting a terminal action ends in Idle`() {
        // hit 별 분기를 모두 covers 하도록 Element / Text / TextWithElementSelected / Empty /
        // SelectionHandle / Bundle hit 으로 각 셀을 순회한다.
        val hits = listOf(HitTarget.Element(
            elementId = ElementId("el-1"),
            grabbedHandle = null,
            grabBase = GrabBase(PageId("p-1"), PointEMU(Emu(1_000L), Emu(2_000L)))
        ), HitTarget.Text, HitTarget.TextWithElementSelected, HitTarget.Empty,
            HitTarget.SelectionHandle(SelectionEdge.Start), HitTarget.Bundle(GrabBase(PageId("p-1"), PointEMU(Emu(1_000L), Emu(2_000L)))))
        // MultiFingerMove 는 진행 제스처 종료 액션(StrokeCancel/ShapeDrawCancel/ElementCancel 등)을
        // ViewportTransform 앞에 prepend 하면서 ZoomPan 으로 승격한다 — 이 종료 액션 prepend 는 I6
        // 소관이며 I5 의 terminal⟹Idle 단방향 범위가 아니다(셀 미침범, 재단언 금지 경계). 따라서
        // I5 순회는 MultiFingerMove 를 제외한다.
        val nonPromotingEvents = allEvents.filter { it !is GestureEvent.MultiFingerMove }
        for (state in allStates) {
            for (event in nonPromotingEvents) {
                for (hit in hits) {
                    val transition = engine.process(state, event, ctx(hitTarget = hit))
                    if (transition.actions.any { isTerminalAction(it) }) {
                        assertThat(transition.newState).isEqualTo(GestureState.Idle)
                    }
                }
            }
        }
    }

    // ── I6: MultiFingerMove 최우선 (모든 arm) ───────────────────────────────────────

    @Test
    fun `I6 MultiFingerMove promotes every arm to ZoomPan with a trailing ViewportTransform`() {
        for (state in allStates) {
            val transition = engine.process(state, multiFinger, ctx())
            assertThat(transition.newState).isInstanceOf(GestureState.ZoomPan::class.java)
            assertThat(transition.actions.last())
                .isInstanceOf(GestureAction.ViewportTransform::class.java)
        }
    }

    // ── I7-승격: Cancel 전역 (모든 arm) ──────────────────────────────────────────────

    @Test
    fun `I7 promotion Cancel returns every arm to Idle`() {
        for (state in allStates) {
            val transition = engine.process(state, cancel, ctx())
            assertThat(transition.newState).isEqualTo(GestureState.Idle)
        }
    }

    // ── I8: None 배제 (sentinel false-green 차단) ───────────────────────────────────

    @Test
    fun `I8 non-noOp cells never carry None as an action element`() {
        val noOp = listOf(GestureAction.None)
        // hit 별 분기를 모두 covers (Element/Text/TextWithElementSelected/Empty/SelectionHandle) 하여
        // 액션 산출 셀 전부를 검사.
        val hits = listOf(HitTarget.Element(
            elementId = ElementId("el-1"),
            grabbedHandle = null,
            grabBase = GrabBase(PageId("p-1"), PointEMU(Emu(1_000L), Emu(2_000L)))
        ), HitTarget.Text, HitTarget.TextWithElementSelected, HitTarget.Empty,
            HitTarget.SelectionHandle(SelectionEdge.Start), HitTarget.Bundle(GrabBase(PageId("p-1"), PointEMU(Emu(1_000L), Emu(2_000L)))))
        for (state in allStates) {
            for (event in allEvents) {
                for (hit in hits) {
                    val transition = engine.process(state, event, ctx(hitTarget = hit))
                    if (transition.actions != noOp) {
                        assertThat(transition.actions).doesNotContain(GestureAction.None)
                    }
                }
            }
        }
    }

    // ── I9: 진입 전이 출력 집합 (진입 컨텍스트 전 조합) ─────────────────────────────

    @Test
    fun `I9 Idle PointerDown yields only an entry-route state with its entry action`() {
        val hits: List<HitTarget> = listOf(
            HitTarget.Empty,
            HitTarget.Text,
            HitTarget.TextWithElementSelected,
            HitTarget.Element(
                elementId = ElementId("el-1"),
                grabbedHandle = null,
                grabBase = GrabBase(PageId("p-1"), PointEMU(Emu(1_000L), Emu(2_000L))),
                selected = false
            ),
            HitTarget.Element(
                elementId = ElementId("el-1"),
                grabbedHandle = null,
                grabBase = GrabBase(PageId("p-1"), PointEMU(Emu(1_000L), Emu(2_000L))),
                selected = true
            ),
            HitTarget.SelectionHandle(SelectionEdge.End),
            HitTarget.Bundle(GrabBase(PageId("p-1"), PointEMU(Emu(1_000L), Emu(2_000L))))
        )
        val modes = listOf(InputMode.TextInput, InputMode.ShapeDrawing, InputMode.Lasso)
        val flags = listOf(false, true)
        var cells = 0
        for (kind in PointerKind.entries) {
            for (mode in modes) {
                for (shapeAvailable in flags) {
                    for (fingerAsPen in flags) {
                        for (placement in flags) {
                            for (hit in hits) {
                                val context = GestureContext(
                                    inputMode = mode,
                                    fingerAsPenEnabled = fingerAsPen,
                                    shapeAvailable = shapeAvailable,
                                    hitTarget = hit,
                                    touchSlop = Px(8f),
                                    placementActive = placement
                                )
                                val t = engine.process(GestureState.Idle, GestureEvent.PointerDown(p0, kind), context)
                                cells++
                                when (t.newState) {
                                    GestureState.ImagePlacing ->
                                        assertThat(t.actions).containsExactly(GestureAction.PlacementStart(p0))
                                    GestureState.Handwriting,
                                    GestureState.ShapeDrawing,
                                    GestureState.Lassoing,
                                    GestureState.SingleTouch(p0),
                                    GestureState.Idle ->
                                        assertThat(t.actions).containsExactly(GestureAction.None)
                                    else -> throw AssertionError(
                                        "진입 전이가 진입 라우팅 밖 상태 ${t.newState} 를 냈다 — kind=$kind mode=$mode " +
                                            "shapeAvailable=$shapeAvailable fingerAsPen=$fingerAsPen placement=$placement hit=$hit"
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        // 조합 수 하한 — 포인터 종류 5 × 입력 모드 3 × 도형 가능 2 × 손가락 펜 2 × 배치 2 × hit 7.
        assertThat(cells).isEqualTo(840)
    }
}
