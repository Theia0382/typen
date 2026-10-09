package com.starpiece.docunote.presentation.gesture

import com.starpiece.docunote.domain.common.input.PointerKind
import com.starpiece.docunote.domain.editor.SelectionEdge
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.presentation.input.InputMode

/**
 * 통합 순수 제스처 엔진의 기본 구현.
 *
 * [process] 는 10-arm FSM([GestureState]) × 입력 이벤트([GestureEvent]) 전이를 exhaustive 하게
 * 판정한다. 부작용은 전혀 없다 — consume / timer / dispatch / `TransformState` 변이를 수행하지
 * 않으며, androidx 타입을 import 하지 않는다(순수성 게이트). 동일한 `(prev, event, ctx)` 입력은
 * 항상 동일한 [GestureTransition] 을 반환한다(참조 투명성).
 *
 * ## 판정 원칙
 *
 * 다음 우선순위로 분기한다:
 * 1. **2-finger 승격(최우선)**: 모든 상태에서 [GestureEvent.MultiFingerMove] 는 진행 제스처를
 *    [GestureConflictResolver] 로 종료한 뒤 viewport 변형으로 연속된다.
 * 2. **취소 신호**: [GestureEvent.Cancel](어댑터가 합성하는 중단 신호)은 모든 상태에서 진행 제스처를
 *    종료하고 [GestureState.Idle] 로 복귀한다.
 * 3. **상태별 전이**: 위 둘에 해당하지 않으면 `prev` 상태별 본 전이 규칙을 적용한다.
 * 4. **미정의 조합**: 어느 규칙에도 매칭되지 않으면 `prev` 를 유지하고 [GestureAction.None] 을 산출한다
 *    (no-op).
 *
 * ## 어댑터 pre-gate 전제
 *
 * 손글씨 선차단(Stylus / Eraser / 손가락-펜)과 [InputMode.ShapeDrawing] 모드 분기는 어댑터의 진입
 * pre-gate 가 담당한다(엔진 `process` 호출 전). 따라서 [GestureState.Idle] + [GestureEvent.PointerDown]
 * 의 손글씨 / 도형 분기는 pre-gate 가 그 모드의 첫 이벤트를 주입한 상황을 기술한 것이며, 실제로는
 * pre-gate 가 해당 이벤트를 손글씨·도형 경로로 직접 보내 이 분기 자체가 production 에서 도달되지
 * 않는다. 손가락-펜 손가락은 예외가 하나 있다 — down 의 hit 가 텍스트 선택 핸들 · 선택된 element 이면
 * ([FingerPenTouch.routesToEngine]) 어댑터가 손글씨 pre-gate 를 건너뛰고 `PointerDown` 을 엔진에 주입하며,
 * [GestureState.Idle] 의 손글씨 분기가 그 hit 를 빼므로 이 down 은 손가락-펜 꺼짐 Touch 처럼
 * [GestureState.SingleTouch] 로 간다(이 분기의 조건 판정은 production 경로다).
 *
 * 이미지 배치 모드는 예외다 — 어댑터가 [GestureContext.placementActive] 를 baking 해 지우개 입력·손글씨·Mouse
 * pre-gate 를 건너뛰고 `PointerDown` 을 엔진에 주입하면, [GestureState.Idle] 의 첫 분기가 포인터 종류와
 * 무관하게 [GestureState.ImagePlacing] 을 연다. 배치 끌기를 엔진 상태로 두어 2-finger 승격 규칙을 그대로
 * 쓴다.
 */
class DefaultGestureEngine : GestureEngine {

    override fun process(
        prev: GestureState,
        event: GestureEvent,
        ctx: GestureContext
    ): GestureTransition {
        // ── 1. 2-finger 승격 (모든 상태 최우선) ─────────────────────────────────
        if (event is GestureEvent.MultiFingerMove) {
            return promoteToZoomPan(prev, event)
        }

        // ── 2. 취소 신호 (모든 상태) ───────────────────────────────────────────
        if (event is GestureEvent.Cancel) {
            return cancelAll(prev)
        }

        // ── 3. 상태별 전이 ──────────────────────────────────────────────────────
        return when (prev) {
            is GestureState.Idle -> fromIdle(event, ctx)
            is GestureState.SingleTouch -> fromSingleTouch(prev, event, ctx)
            is GestureState.Panning -> fromPanning(prev, event)
            is GestureState.ZoomPan -> fromZoomPan(prev, event)
            is GestureState.Handwriting -> fromHandwriting(prev, event)
            is GestureState.ShapeDrawing -> fromShapeDrawing(prev, event)
            is GestureState.ElementManipulating -> fromElementManipulating(prev, event)
            is GestureState.SelectionDragging -> fromSelectionDragging(prev, event)
            is GestureState.ImagePlacing -> fromImagePlacing(prev, event)
            is GestureState.Lingering -> fromLingering(prev, event, ctx)
        }
    }

    // ── 공통 전이 (모든 상태) ───────────────────────────────────────────────────

    /**
     * 2-finger 승격 — 진행 제스처를 [GestureConflictResolver] 로 종료한 뒤 viewport 변형으로 연속.
     *
     * 산출 액션은 `[종료 액션*, ViewportTransform]` 순서다(종료가 viewport 보다 먼저). 진행 제스처가
     * 없으면(`Idle` / `SingleTouch` / `Panning` / `ZoomPan` / `Lingering`) 종료 액션 없이 viewport 변형만 산출한다.
     */
    private fun promoteToZoomPan(
        prev: GestureState,
        event: GestureEvent.MultiFingerMove
    ): GestureTransition {
        val conflict = GestureConflictResolver.resolveConflict(prev)
        val viewport = GestureAction.ViewportTransform(
            centroid = event.centroid,
            factor = event.zoomChange,
            panDelta = event.panChange
        )
        return GestureTransition(
            newState = GestureState.ZoomPan(event.centroid),
            actions = conflict + viewport
        )
    }

    /**
     * 취소 신호([GestureEvent.Cancel]) — 진행 제스처를 종료(취소)하고 [GestureState.Idle] 로 복귀.
     *
     * 진행 제스처의 취소 액션(`StrokeCancel` / `ShapeDrawCancel` / `ElementCancel` / `SelectionDragEnd` /
     * `PlacementCancel`)을
     * 산출하며, 진행 제스처가 없으면(잔여 대기 [GestureState.Lingering] 포함) [GestureAction.None] 을 산출한다.
     *
     * 포괄 갈래 없이 상태를 전수 나열한다 — 새 상태가 추가되면 그 상태의 취소 처분을 정하지 않는 한
     * 컴파일이 실패한다.
     */
    private fun cancelAll(prev: GestureState): GestureTransition {
        val action: GestureAction = when (prev) {
            is GestureState.Handwriting -> GestureAction.StrokeCancel
            is GestureState.ShapeDrawing -> GestureAction.ShapeDrawCancel
            is GestureState.ElementManipulating -> GestureAction.ElementCancel
            is GestureState.SelectionDragging -> GestureAction.SelectionDragEnd
            is GestureState.ImagePlacing -> GestureAction.PlacementCancel
            is GestureState.Idle,
            is GestureState.SingleTouch,
            is GestureState.Panning,
            is GestureState.ZoomPan,
            is GestureState.Lingering -> GestureAction.None
        }
        return GestureTransition(GestureState.Idle, listOf(action))
    }

    // ── Idle ────────────────────────────────────────────────────────────────────

    /**
     * [GestureState.Idle] 전이.
     *
     * [GestureEvent.PointerDown] 만 의미 있는 전이를 만든다(2~6 의 순서 = 어댑터 pre-gate 순서):
     * 1. [GestureContext.placementActive] → [GestureState.ImagePlacing] (`PlacementStart`) — 포인터 종류 무관.
     * 2. 지우개 입력(Eraser — 지우개 끝 · 측면 버튼을 누른 스타일러스) → [GestureState.Handwriting]
     *    (`StrokeStart`) — 입력 모드보다 먼저(도형 도구가 무장돼 있어도 지운다).
     * 3. [InputMode.ShapeDrawing] 모드 & `shapeAvailable` → [GestureState.ShapeDrawing] (`ShapeDrawStart`).
     * 4. 손글씨(Stylus / 손가락-펜 — 손가락-펜 손가락은 hit 가 직행 대상이 아닐 때) → [GestureState.Handwriting] (`StrokeStart`).
     * 5. Touch & (!손가락-펜, 또는 손가락-펜이고 hit 가 직행 대상 — 텍스트 선택 핸들 · 선택된 element,
     *    [FingerPenTouch.routesToEngine]) → [GestureState.SingleTouch] (의도 미확정 대기, 액션 없음).
     * 6. 그 외(Mouse / Unknown) → [GestureState.Idle] (`None`, 어댑터 skip).
     *
     * 1 은 pre-gate 가 아니라 어댑터가 baking 한 컨텍스트다. 어댑터는 도형 pre-gate 를 이 컨텍스트보다 먼저
     * 세우므로(지우개 입력·손글씨·Mouse pre-gate 만 배치 모드에서 건너뛴다), 도형 모드와 배치 모드가 함께 켜진 down 은
     * 엔진에 오지 않고 도형 그리기로 간다.
     *
     * 그 외 이벤트(Move / Up / Timeout)는 down 없는 상태이므로 no-op.
     */
    private fun fromIdle(event: GestureEvent, ctx: GestureContext): GestureTransition {
        if (event !is GestureEvent.PointerDown) {
            return noOp(GestureState.Idle)
        }
        return when {
            ctx.placementActive ->
                GestureTransition(
                    GestureState.ImagePlacing(event.pos, event.pos),
                    listOf(GestureAction.PlacementStart(event.pos))
                )

            event.pointerKind == PointerKind.Eraser ->
                GestureTransition(
                    GestureState.Handwriting(event.pos, event.pointerKind),
                    listOf(GestureAction.StrokeStart(event.pos, event.pressure))
                )

            ctx.inputMode is InputMode.ShapeDrawing && ctx.shapeAvailable ->
                GestureTransition(
                    GestureState.ShapeDrawing(event.pos, event.pos),
                    listOf(GestureAction.ShapeDrawStart(event.pos))
                )

            isHandwriting(event.pointerKind, ctx.fingerAsPenEnabled, ctx.hitTarget) ->
                GestureTransition(
                    GestureState.Handwriting(event.pos, event.pointerKind),
                    listOf(GestureAction.StrokeStart(event.pos, event.pressure))
                )

            event.pointerKind == PointerKind.Touch ->
                noOp(
                    GestureState.SingleTouch(event.pos, event.pointerKind, event.pointerId)
                )

            else -> noOp(GestureState.Idle)
        }
    }

    /**
     * 손글씨 분기 여부 — Stylus, 또는 Touch & 손가락-펜 설정 활성 & hit 가 직행 대상이 아님. 손가락-펜 손가락이 텍스트 선택
     * 핸들 · 선택된 element 위에 내려오면 어댑터가 판정 없이 엔진 경로로 보내므로([FingerPenTouch.routesToEngine]) 이 down 은
     * 손글씨가 아니라 의도 미확정 대기다. 지우개 입력(Eraser)은 이보다 앞 갈래가 받는다.
     */
    private fun isHandwriting(kind: PointerKind, fingerAsPenEnabled: Boolean, hit: HitTarget): Boolean =
        kind == PointerKind.Stylus ||
            (kind == PointerKind.Touch && fingerAsPenEnabled && !FingerPenTouch.routesToEngine(hit))

    // ── SingleTouch ──────────────────────────────────────────────────────────────

    /**
     * [GestureState.SingleTouch] 전이 — 의도 미확정 대기에서 후속 의도 확정.
     *
     * - [GestureEvent.Timeout] (LONG_PRESS): hit 별 분기 — Element → `ElementContextMenu` + 잔여 대기
     *   [GestureState.Lingering](downPos, pan 아님), Text → [GestureState.SelectionDragging](End, downPos) 진입 +
     *   `TextLongPress`(잡은 채 대기 — 느리게 손을 뗀 뒤 드래그로 확장하는 조작이 죽지 않는다),
     *   TextWithElementSelected → 같은 arm 진입 + `[ElementDeselect, TextLongPress]`(해제 뒤 텍스트
     *   처분 — 순서 유의미), SelectionHandle → 같은 arm(hit.edge) 진입 + `SelectionHandleGrab`
     *   (핸들 위에서 느리게 눌러도 잡은 채 대기), Empty → `None` + 잔여 대기 [GestureState.Lingering](downPos, pan) —
     *   손을 떼지 않고 끌면 pan, 두 번째 손가락이면 pinch.
     * - [GestureEvent.PointerMove] slop 초과: hit 별 분기 — Element → [GestureState.ElementManipulating]
     *   (`ElementGrab` + `ElementDragTo`), SelectionHandle → [GestureState.SelectionDragging](hit.edge)
     *   (`SelectionHandleGrab` + `SelectionDragTo` — element 원형과 동형, tapCount 무관),
     *   Text/Empty/TextWithElementSelected → [GestureState.Panning] (`ViewportTransform`, factor=1f).
     *   slop 이내 → 잔류(`None`).
     * - [GestureEvent.PointerUp]: hit 별 분기 — Element → `ElementTap`, Text → tapCount ≥ 2 면
     *   `TextMultiTap`, 아니면 `TextTap`, SelectionHandle → tapCount ≥ 2 면 `TextMultiTap`, 아니면
     *   무동작(`None` — 핸들 위 단일 tap 은 아무 것도 하지 않는다), TextWithElementSelected/Empty →
     *   `Deselect`(tapCount 무관). (모두 [GestureState.Idle] 로 종료)
     */
    private fun fromSingleTouch(
        prev: GestureState.SingleTouch,
        event: GestureEvent,
        ctx: GestureContext
    ): GestureTransition = when (event) {
        is GestureEvent.Timeout -> when (val hit = ctx.hitTarget) {
            is HitTarget.Element ->
                GestureTransition(
                    GestureState.Lingering(prev.downPos, panEligible = false),
                    listOf(GestureAction.ElementContextMenu(hit))
                )
            is HitTarget.Text ->
                GestureTransition(
                    GestureState.SelectionDragging(SelectionEdge.End, prev.downPos),
                    listOf(GestureAction.TextLongPress(prev.downPos))
                )
            is HitTarget.TextWithElementSelected ->
                GestureTransition(
                    GestureState.SelectionDragging(SelectionEdge.End, prev.downPos),
                    listOf(GestureAction.ElementDeselect, GestureAction.TextLongPress(prev.downPos))
                )
            is HitTarget.SelectionHandle ->
                GestureTransition(
                    GestureState.SelectionDragging(hit.edge, prev.downPos),
                    listOf(GestureAction.SelectionHandleGrab(hit))
                )
            is HitTarget.Empty ->
                noOp(GestureState.Lingering(prev.downPos, panEligible = true))
        }

        is GestureEvent.PointerMove -> {
            if (!movedBeyondSlop(event.pos, prev.downPos, ctx.touchSlop)) {
                noOp(prev)
            } else when (val hit = ctx.hitTarget) {
                is HitTarget.Element ->
                    GestureTransition(
                        GestureState.ElementManipulating(hit, event.pos),
                        listOf(GestureAction.ElementGrab(hit), GestureAction.ElementDragTo(event.pos))
                    )
                is HitTarget.SelectionHandle ->
                    GestureTransition(
                        GestureState.SelectionDragging(hit.edge, event.pos),
                        listOf(
                            GestureAction.SelectionHandleGrab(hit),
                            GestureAction.SelectionDragTo(event.pos)
                        )
                    )
                // hit=Text/Empty/TextWithElementSelected & Touch → 1-finger pan.
                // ViewportTransform 의 panDelta = 직전(down) 대비 현 프레임 증분.
                is HitTarget.Text, is HitTarget.Empty, is HitTarget.TextWithElementSelected ->
                    beginPan(anchor = prev.downPos, pos = event.pos)
            }
        }

        is GestureEvent.PointerUp -> when (val hit = ctx.hitTarget) {
            is HitTarget.Element ->
                GestureTransition(GestureState.Idle, listOf(GestureAction.ElementTap(hit)))
            is HitTarget.Text ->
                if (ctx.tapCount >= 2) {
                    GestureTransition(
                        GestureState.Idle,
                        listOf(GestureAction.TextMultiTap(event.pos, ctx.tapCount))
                    )
                } else {
                    GestureTransition(GestureState.Idle, listOf(GestureAction.TextTap(event.pos)))
                }
            is HitTarget.SelectionHandle ->
                if (ctx.tapCount >= 2) {
                    GestureTransition(
                        GestureState.Idle,
                        listOf(GestureAction.TextMultiTap(event.pos, ctx.tapCount))
                    )
                } else {
                    // 핸들 위 단일 tap 은 무동작 — TextTap/TextLongPress 어느 것도 내지 않는다.
                    noOp(GestureState.Idle)
                }
            is HitTarget.TextWithElementSelected ->
                GestureTransition(GestureState.Idle, listOf(GestureAction.Deselect))
            is HitTarget.Empty ->
                GestureTransition(GestureState.Idle, listOf(GestureAction.Deselect))
        }

        // MultiFingerMove / Cancel 은 process() 상단에서 선처리. PointerDown 은 미정의.
        else -> noOp(prev)
    }

    // ── Panning ──────────────────────────────────────────────────────────────────

    /**
     * [GestureState.Panning] 전이 — 1-finger pan 진행.
     *
     * - [GestureEvent.PointerMove] → 잔류, `ViewportTransform`(factor=1f, panDelta=직전 대비 증분).
     * - [GestureEvent.PointerUp] → [GestureState.Idle] (`None`).
     */
    private fun fromPanning(
        prev: GestureState.Panning,
        event: GestureEvent
    ): GestureTransition = when (event) {
        is GestureEvent.PointerMove ->
            GestureTransition(
                GestureState.Panning(event.pos),
                listOf(
                    GestureAction.ViewportTransform(
                        centroid = event.pos,
                        factor = 1f,
                        panDelta = event.pos - prev.previousPos
                    )
                )
            )

        is GestureEvent.PointerUp -> noOp(GestureState.Idle)

        else -> noOp(prev)
    }

    // ── ZoomPan ──────────────────────────────────────────────────────────────────

    /**
     * [GestureState.ZoomPan] 전이 — 2-finger pinch + pan 진행.
     *
     * [GestureEvent.MultiFingerMove] 는 process() 상단에서 선처리되므로 여기 도달하지 않는다.
     *
     * - [GestureEvent.PointerUp] (모든 포인터가 떨어짐) → [GestureState.Idle] (`None`).
     * - [GestureEvent.PointerMove] (포인터 1개만 남음 — 어댑터는 이 경우를 `PointerUp` 이 아니라
     *   `PointerMove` 로 분류한다) → 잔류(`None`, 이 상태에서 무시).
     */
    private fun fromZoomPan(
        prev: GestureState.ZoomPan,
        event: GestureEvent
    ): GestureTransition = when (event) {
        is GestureEvent.PointerUp -> noOp(GestureState.Idle)
        else -> noOp(prev)
    }

    // ── Handwriting ──────────────────────────────────────────────────────────────

    /**
     * [GestureState.Handwriting] 전이 — 스트로크 진행(PEN / ERASER 공통).
     *
     * - [GestureEvent.PointerMove] → 잔류, `StrokeMove`.
     * - [GestureEvent.PointerUp] → [GestureState.Idle], `StrokeEnd`.
     */
    private fun fromHandwriting(
        prev: GestureState.Handwriting,
        event: GestureEvent
    ): GestureTransition = when (event) {
        is GestureEvent.PointerMove ->
            GestureTransition(
                GestureState.Handwriting(event.pos, prev.pointerKind),
                listOf(GestureAction.StrokeMove(event.pos, event.pressure))
            )

        is GestureEvent.PointerUp ->
            GestureTransition(GestureState.Idle, listOf(GestureAction.StrokeEnd))

        else -> noOp(prev)
    }

    // ── ShapeDrawing ─────────────────────────────────────────────────────────────

    /**
     * [GestureState.ShapeDrawing] 전이 — 도형 그리기 진행.
     *
     * - [GestureEvent.PointerMove] → 잔류, `ShapeDrawMove`.
     * - [GestureEvent.PointerUp] → [GestureState.Idle], `ShapeDrawEnd` (commit).
     */
    private fun fromShapeDrawing(
        prev: GestureState.ShapeDrawing,
        event: GestureEvent
    ): GestureTransition = when (event) {
        is GestureEvent.PointerMove ->
            GestureTransition(
                GestureState.ShapeDrawing(prev.startPos, event.pos),
                listOf(GestureAction.ShapeDrawMove(event.pos))
            )

        is GestureEvent.PointerUp ->
            GestureTransition(GestureState.Idle, listOf(GestureAction.ShapeDrawEnd))

        else -> noOp(prev)
    }

    // ── ElementManipulating ──────────────────────────────────────────────────────

    /**
     * [GestureState.ElementManipulating] 전이 — element 조작(이동 / 리사이즈 / 회전) 진행.
     *
     * - [GestureEvent.PointerMove] → 잔류, `ElementDragTo`.
     * - [GestureEvent.PointerUp] → [GestureState.Idle], `ElementRelease` (finishTransform).
     */
    private fun fromElementManipulating(
        prev: GestureState.ElementManipulating,
        event: GestureEvent
    ): GestureTransition = when (event) {
        is GestureEvent.PointerMove ->
            GestureTransition(
                GestureState.ElementManipulating(prev.hit, event.pos),
                listOf(GestureAction.ElementDragTo(event.pos))
            )

        is GestureEvent.PointerUp ->
            GestureTransition(GestureState.Idle, listOf(GestureAction.ElementRelease))

        else -> noOp(prev)
    }

    // ── SelectionDragging ────────────────────────────────────────────────────────

    /**
     * [GestureState.SelectionDragging] 전이 — 텍스트 선택 확장 드래그 진행(핸들 grab 또는
     * long-press 유지 드래그).
     *
     * - [GestureEvent.PointerMove] → 잔류(같은 edge), `SelectionDragTo`.
     * - [GestureEvent.PointerUp] → [GestureState.Idle], `SelectionDragEnd`.
     *
     * [GestureEvent.MultiFingerMove] / [GestureEvent.Cancel] 은 `process()` 상단에서 선처리되므로
     * 여기 도달하지 않는다 — `MultiFingerMove` 는 [GestureConflictResolver] 를 경유해, `Cancel` 은
     * [cancelAll] 을 경유해 각각 `SelectionDragEnd` 를 산출한다. 그 외(PointerDown / Timeout)는
     * 정의되지 않은 입력이라 잔류(`None`).
     */
    private fun fromSelectionDragging(
        prev: GestureState.SelectionDragging,
        event: GestureEvent
    ): GestureTransition = when (event) {
        is GestureEvent.PointerMove ->
            GestureTransition(
                GestureState.SelectionDragging(prev.edge, event.pos),
                listOf(GestureAction.SelectionDragTo(event.pos))
            )

        is GestureEvent.PointerUp ->
            GestureTransition(GestureState.Idle, listOf(GestureAction.SelectionDragEnd))

        else -> noOp(prev)
    }

    // ── ImagePlacing ─────────────────────────────────────────────────────────────

    /**
     * [GestureState.ImagePlacing] 전이 — 이미지 배치 고스트 끌기 진행.
     *
     * - [GestureEvent.PointerMove] → 잔류(같은 시작 위치), `PlacementMove`.
     * - [GestureEvent.PointerUp] → [GestureState.Idle], `PlacementEnd` (확정).
     *
     * [GestureEvent.MultiFingerMove] / [GestureEvent.Cancel] 은 `process()` 상단에서 선처리되어
     * `PlacementCancel` 을 산출한다(고스트만 거두고 배치 모드는 유지). 그 외(PointerDown / Timeout)는
     * 정의되지 않은 입력이라 잔류(`None`) — 배치에는 long-press 의미가 없다.
     */
    private fun fromImagePlacing(
        prev: GestureState.ImagePlacing,
        event: GestureEvent
    ): GestureTransition = when (event) {
        is GestureEvent.PointerMove ->
            GestureTransition(
                GestureState.ImagePlacing(prev.startPos, event.pos),
                listOf(GestureAction.PlacementMove(event.pos))
            )

        is GestureEvent.PointerUp ->
            GestureTransition(GestureState.Idle, listOf(GestureAction.PlacementEnd))

        else -> noOp(prev)
    }

    // ── Lingering ────────────────────────────────────────────────────────────────

    /**
     * [GestureState.Lingering] 전이 — 의도 조작이 끝난 뒤 남은 포인터.
     *
     * - [GestureEvent.PointerMove] — [GestureState.Lingering.panEligible] 이고 기준점에서 slop 을 넘으면
     *   [GestureState.Panning] (`ViewportTransform`, factor=1f, panDelta=기준점 대비 증분 — [GestureState.SingleTouch] 의
     *   pan 진입과 같은 [beginPan]). 그 밖은 잔류(`None`).
     * - [GestureEvent.PointerUp] → [GestureState.Idle] (`None` — tap 이 아니다).
     * - 그 외(PointerDown / Timeout)는 잔류(`None`).
     *
     * [GestureEvent.MultiFingerMove] / [GestureEvent.Cancel] 은 `process()` 상단에서 선처리된다 — 두 번째 손가락은
     * viewport 승격, 취소는 [GestureState.Idle].
     */
    private fun fromLingering(
        prev: GestureState.Lingering,
        event: GestureEvent,
        ctx: GestureContext
    ): GestureTransition = when (event) {
        is GestureEvent.PointerMove ->
            if (prev.panEligible && movedBeyondSlop(event.pos, prev.anchorPos, ctx.touchSlop)) {
                beginPan(anchor = prev.anchorPos, pos = event.pos)
            } else {
                noOp(prev)
            }

        is GestureEvent.PointerUp -> noOp(GestureState.Idle)

        else -> noOp(prev)
    }

    // ── 헬퍼 ─────────────────────────────────────────────────────────────────────

    /**
     * 한 손가락 pan 진입 — [GestureState.Panning] 으로 가며 `ViewportTransform`(factor=1f, panDelta = [anchor] 대비
     * [pos] 의 증분)을 낸다. 의도 미확정 대기와 잔여 대기의 pan 진입이 함께 쓴다.
     */
    private fun beginPan(anchor: PointPx, pos: PointPx): GestureTransition =
        GestureTransition(
            GestureState.Panning(pos),
            listOf(GestureAction.ViewportTransform(centroid = pos, factor = 1f, panDelta = pos - anchor))
        )

    /** 상태 유지 + [GestureAction.None] 산출(no-op). */
    private fun noOp(state: GestureState): GestureTransition =
        GestureTransition(state, listOf(GestureAction.None))
}
