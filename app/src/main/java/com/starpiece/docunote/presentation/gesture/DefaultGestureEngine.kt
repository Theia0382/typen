package com.starpiece.docunote.presentation.gesture

import com.starpiece.docunote.domain.common.input.PointerKind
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
 *    [ProgressTermination] 의 종료 액션으로 끝낸 뒤 viewport 변형으로 연속된다.
 * 2. **취소 신호**: [GestureEvent.Cancel](어댑터가 합성하는 중단 신호)은 모든 상태에서 진행 제스처를
 *    종료하고 [GestureState.Idle] 로 복귀한다.
 * 3. **상태별 전이**: 위 둘에 해당하지 않으면 `prev` 상태별 본 전이 규칙을 적용한다.
 * 4. **미정의 조합**: 어느 규칙에도 매칭되지 않으면 `prev` 를 유지하고 [GestureAction.None] 을 산출한다
 *    (no-op).
 *
 * ## 진입 라우팅의 단일 권위
 *
 * gesture 첫 down 의 경로(손글씨 · 지우개 · 도형 그리기 / 의도 미확정 대기 / 배치 / 무시)는 [GestureState.Idle] +
 * [GestureEvent.PointerDown] 전이 하나가 정한다([fromIdle]). 어댑터는 이 전이가 낸 상태로 경로를 고를 뿐 스스로 판정하지
 * 않는다. 그리기 상태([GestureState.Handwriting] · [GestureState.ShapeDrawing])는 진입 판정 결과이자 두 번째 손가락 핸드오프의
 * 진행 상태다 — 그리기 진행(이동 · 손 뗌 · 확정)은 어댑터의 그리기 경로가 소유하고, 엔진은 이 상태에서 2-finger 승격 · 취소만
 * 받으며 나머지 이벤트는 흡수한다.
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
            GestureState.ZoomPan -> fromZoomPan(event)
            // 그리기 진행은 어댑터의 그리기 경로가 소유한다 — 엔진은 이 세 상태에서 2-finger 승격 · 취소(위 1 · 2)만 받고
            //   나머지 이벤트는 흡수한다.
            GestureState.Handwriting, GestureState.ShapeDrawing, GestureState.Lassoing -> noOp(prev)
            GestureState.ElementManipulating -> fromElementManipulating(event)
            GestureState.SelectionDragging -> fromSelectionDragging(event)
            GestureState.ImagePlacing -> fromImagePlacing(event)
            is GestureState.Lingering -> fromLingering(prev, event, ctx)
        }
    }

    // ── 공통 전이 (모든 상태) ───────────────────────────────────────────────────

    /**
     * 2-finger 승격 — 진행 제스처를 [ProgressTermination] 의 종료 액션으로 끝낸 뒤 viewport 변형으로 연속.
     *
     * 산출 액션은 `[종료 액션*, ViewportTransform]` 순서다(종료가 viewport 보다 먼저). 진행 제스처가
     * 없으면(`Idle` / `SingleTouch` / `Panning` / `ZoomPan` / `Lingering`) 종료 액션 없이 viewport 변형만 산출한다.
     */
    private fun promoteToZoomPan(
        prev: GestureState,
        event: GestureEvent.MultiFingerMove
    ): GestureTransition {
        val viewport = GestureAction.ViewportTransform(
            centroid = event.centroid,
            factor = event.zoomChange,
            panDelta = event.panChange
        )
        return GestureTransition(
            newState = GestureState.ZoomPan,
            actions = ProgressTermination.actionsFor(prev) + viewport
        )
    }

    /**
     * 취소 신호([GestureEvent.Cancel]) — 진행 제스처를 [ProgressTermination] 의 종료 액션으로 끝내고 [GestureState.Idle] 로
     * 복귀. 진행 제스처가 없으면(잔여 대기 [GestureState.Lingering] 포함) [GestureAction.None] 을 산출한다.
     */
    private fun cancelAll(prev: GestureState): GestureTransition =
        GestureTransition(
            GestureState.Idle,
            ProgressTermination.actionsFor(prev).ifEmpty { listOf(GestureAction.None) }
        )

    // ── Idle ────────────────────────────────────────────────────────────────────

    /**
     * [GestureState.Idle] 전이 — gesture 첫 down 의 **진입 판정**. 어댑터는 이 전이가 낸 상태로 down 의 경로를 고른다
     * (그리기 상태 → 그리기 경로, 의도 미확정 대기 · 배치 → 엔진 펌프, `Idle` → 무시).
     *
     * [GestureEvent.PointerDown] 만 의미 있는 전이를 만든다. 위에서부터 첫 매칭이다:
     * 1. 지우개 입력(Eraser — 지우개 끝 · 측면 버튼을 누른 스타일러스) ∧ 배치 모드 아님 → [GestureState.Handwriting]
     *    (`None`) — 입력 모드보다 먼저(도형 도구가 무장돼 있어도 지운다).
     * 2. [InputMode.ShapeDrawing] 모드 & `shapeAvailable` → [GestureState.ShapeDrawing] (`None`) — 포인터 종류 무관(지우개
     *    입력은 1 이 먼저 받는다), 배치 모드보다 먼저.
     * 2′. [InputMode.Lasso] 모드 → 스타일러스는 [GestureState.Lassoing](언제나 올가미 — 선택 위에서 시작해도), 손가락은
     *    현재 선택 위(묶음 경계 · 선택된 element 핸들 · 본체 — [routesToSelection])면 [GestureState.SingleTouch](조작 · 메뉴),
     *    아니면 [GestureState.Lassoing](한 손가락은 올가미), 그 밖 포인터는 [GestureState.Idle] (모두 `None`).
     *    배치 모드에 들어가면 화면이 입력 모드를 텍스트 입력으로 되돌리므로 배치 모드와 함께 성립하지 않는다.
     * 3. [GestureContext.placementActive] → [GestureState.ImagePlacing] (`PlacementStart`) — 포인터 종류 무관.
     * 4. 손글씨(Stylus / 손가락-펜 — 손가락-펜 손가락은 hit 가 직행 대상이 아닐 때) → [GestureState.Handwriting] (`None`).
     * 5. Touch & (!손가락-펜, 또는 손가락-펜이고 hit 가 직행 대상 — 텍스트 선택 핸들 · 선택된 element,
     *    [FingerPenTouch.routesToEngine]) → [GestureState.SingleTouch] (의도 미확정 대기, 액션 없음).
     * 6. 그 외(Mouse / Unknown) → [GestureState.Idle] (`None` — 어댑터가 처리하지 않는다).
     *
     * 그리기 상태는 진입 판정 결과일 뿐 그리기 진행 액션을 내지 않는다 — 진행은 어댑터의 그리기 경로가 소유한다.
     * 배치 모드 갈래(3)보다 뒤인 4 · 5 · 6 은 배치 모드에서 닿지 않는다. 배치 모드에 들어가면 화면이 입력 모드를 텍스트 입력으로
     * 되돌리므로 2 와 3 이 함께 성립하는 down 은 production 에서 지속되지 않는다.
     *
     * 그 외 이벤트(Move / Up / Timeout)는 down 없는 상태이므로 no-op.
     */
    private fun fromIdle(event: GestureEvent, ctx: GestureContext): GestureTransition {
        if (event !is GestureEvent.PointerDown) {
            return noOp(GestureState.Idle)
        }
        return when {
            event.pointerKind == PointerKind.Eraser && !ctx.placementActive -> noOp(GestureState.Handwriting)

            ctx.inputMode is InputMode.ShapeDrawing && ctx.shapeAvailable -> noOp(GestureState.ShapeDrawing)

            ctx.inputMode is InputMode.Lasso -> when {
                event.pointerKind == PointerKind.Stylus -> noOp(GestureState.Lassoing)
                event.pointerKind == PointerKind.Touch && routesToSelection(ctx.hitTarget) ->
                    noOp(GestureState.SingleTouch(event.pos))
                event.pointerKind == PointerKind.Touch -> noOp(GestureState.Lassoing)
                else -> noOp(GestureState.Idle)
            }

            ctx.placementActive ->
                GestureTransition(
                    GestureState.ImagePlacing,
                    listOf(GestureAction.PlacementStart(event.pos))
                )

            isHandwriting(event.pointerKind, ctx.fingerAsPenEnabled, ctx.hitTarget) -> noOp(GestureState.Handwriting)

            event.pointerKind == PointerKind.Touch -> noOp(GestureState.SingleTouch(event.pos))

            else -> noOp(GestureState.Idle)
        }
    }

    /**
     * 손글씨 분기 여부 — Stylus, 또는 Touch & 손가락-펜 설정 활성 & hit 가 직행 대상이 아님. 손가락-펜 손가락이 텍스트 선택
     * 핸들 · 선택된 element 위에 내려오면([FingerPenTouch.routesToEngine]) 화면 위 조작물 · 방금 고른 element 는 그리기가
     * 아니라 조작 의도라 이 down 은 손글씨가 아니라 의도 미확정 대기다. 지우개 입력(Eraser)은 이보다 앞 갈래가 받는다.
     */
    private fun isHandwriting(kind: PointerKind, fingerAsPenEnabled: Boolean, hit: HitTarget): Boolean =
        kind == PointerKind.Stylus ||
            (kind == PointerKind.Touch && fingerAsPenEnabled && !FingerPenTouch.routesToEngine(hit))

    /**
     * 올가미 모드에서 손가락 down 이 현재 선택의 조작으로 가는지 — 묶음 경계 안, 또는 선택된 element(핸들 · 본체) 위. 그 밖은 올가미다
     * (올가미 모드에는 탭 첫 선택 · 텍스트 처분이 없다).
     */
    private fun routesToSelection(hit: HitTarget): Boolean = when (hit) {
        is HitTarget.Bundle -> true
        is HitTarget.Element -> hit.selected
        HitTarget.Text, HitTarget.TextWithElementSelected, HitTarget.Empty, is HitTarget.SelectionHandle -> false
    }

    // ── SingleTouch ──────────────────────────────────────────────────────────────

    /**
     * [GestureState.SingleTouch] 전이 — 의도 미확정 대기에서 후속 의도 확정.
     *
     * - [GestureEvent.Timeout] (long-press deadline): hit 별 분기 — Element → `ElementContextMenu` + 잔여 대기
     *   [GestureState.Lingering](downPos, pan 아님). 단 자르기 세션([GestureContext.cropSessionActive])의 자르는 이미지
     *   (`selected` — 핸들 · 본체)면 메뉴 없이 [GestureState.SingleTouch] 잔류(`None` — 끌면 element 끌기, 떼면 `ElementTap`), Text → [GestureState.SelectionDragging] 진입 +
     *   `TextLongPress(downPos)`(잡은 채 대기 — 느리게 손을 뗀 뒤 드래그로 확장하는 조작이 죽지 않는다),
     *   TextWithElementSelected → 같은 arm 진입 + `[ElementDeselect, TextLongPress]`(해제 뒤 텍스트
     *   처분 — 순서 유의미), SelectionHandle → 같은 arm 진입 + `SelectionHandleGrab(hit)`
     *   (핸들 위에서 느리게 눌러도 잡은 채 대기), Empty → `None` + 잔여 대기 [GestureState.Lingering](downPos, pan) —
     *   손을 떼지 않고 끌면 pan, 두 번째 손가락이면 pinch.
     * - [GestureEvent.PointerMove] slop 초과: hit 별 분기 — Element → [GestureState.ElementManipulating]
     *   (`ElementGrab` + `ElementDragTo`), SelectionHandle → [GestureState.SelectionDragging]
     *   (`SelectionHandleGrab` + `SelectionDragTo` — element 원형과 동형, tapCount 무관),
     *   Text/Empty/TextWithElementSelected → [GestureState.Panning] (`ViewportTransform`, factor=1f).
     *   slop 이내 → 잔류(`None`).
     * - Bundle(올가미 묶음 경계 — 올가미 모드 손가락): Timeout → `BundleContextMenu` + 잔여 대기, slop 초과 →
     *   [GestureState.ElementManipulating](`BundleGrab` + `ElementDragTo`), 손 뗌 → `BundleContextMenu`.
     * - [GestureEvent.PointerUp]: hit 별 분기 — Element → `ElementTap`(올가미 모드면 `ElementContextMenu` — 메뉴를 다시 띄운다), Text → tapCount ≥ 2 면
     *   `TextMultiTap`, 아니면 `TextTap`, SelectionHandle → tapCount ≥ 2 면 `TextMultiTap`, 아니면
     *   무동작(`None` — 핸들 위 단일 tap 은 아무 것도 하지 않는다), TextWithElementSelected/Empty →
     *   `Deselect`(tapCount 무관). (모두 [GestureState.Idle] 로 종료)
     */
    private fun fromSingleTouch(
        prev: GestureState.SingleTouch,
        event: GestureEvent,
        ctx: GestureContext
    ): GestureTransition = when (event) {
        GestureEvent.Timeout -> when (val hit = ctx.hitTarget) {
            is HitTarget.Element ->
                if (ctx.cropSessionActive && hit.selected) {
                    // 자르기 세션의 자르는 이미지(핸들 · 본체) — 메뉴 없이 의도 미확정 대기를 잇는다(끌면 그 조작, 떼면 tap).
                    noOp(prev)
                } else {
                    GestureTransition(
                        GestureState.Lingering(prev.downPos, panEligible = false),
                        listOf(GestureAction.ElementContextMenu(hit))
                    )
                }
            is HitTarget.Text ->
                GestureTransition(
                    GestureState.SelectionDragging,
                    listOf(GestureAction.TextLongPress(prev.downPos))
                )
            is HitTarget.TextWithElementSelected ->
                GestureTransition(
                    GestureState.SelectionDragging,
                    listOf(GestureAction.ElementDeselect, GestureAction.TextLongPress(prev.downPos))
                )
            is HitTarget.SelectionHandle ->
                GestureTransition(
                    GestureState.SelectionDragging,
                    listOf(GestureAction.SelectionHandleGrab(hit))
                )
            is HitTarget.Empty ->
                noOp(GestureState.Lingering(prev.downPos, panEligible = true))
            is HitTarget.Bundle ->
                GestureTransition(
                    GestureState.Lingering(prev.downPos, panEligible = false),
                    listOf(GestureAction.BundleContextMenu)
                )
        }

        is GestureEvent.PointerMove -> {
            if (!movedBeyondSlop(event.pos, prev.downPos, ctx.touchSlop)) {
                noOp(prev)
            } else when (val hit = ctx.hitTarget) {
                is HitTarget.Element ->
                    GestureTransition(
                        GestureState.ElementManipulating,
                        listOf(GestureAction.ElementGrab(hit), GestureAction.ElementDragTo(event.pos))
                    )
                is HitTarget.SelectionHandle ->
                    GestureTransition(
                        GestureState.SelectionDragging,
                        listOf(
                            GestureAction.SelectionHandleGrab(hit),
                            GestureAction.SelectionDragTo(event.pos)
                        )
                    )
                is HitTarget.Bundle ->
                    GestureTransition(
                        GestureState.ElementManipulating,
                        listOf(GestureAction.BundleGrab(hit), GestureAction.ElementDragTo(event.pos))
                    )
                // hit=Text/Empty/TextWithElementSelected & Touch → 1-finger pan.
                // ViewportTransform 의 panDelta = 직전(down) 대비 현 프레임 증분.
                is HitTarget.Text, is HitTarget.Empty, is HitTarget.TextWithElementSelected ->
                    beginPan(anchor = prev.downPos, pos = event.pos)
            }
        }

        is GestureEvent.PointerUp -> when (val hit = ctx.hitTarget) {
            // 올가미 모드의 선택된 element 손 뗌은 메뉴를 다시 띄운다(올가미 모드의 손가락 element hit 는 언제나 선택된 것이다).
            is HitTarget.Element ->
                if (ctx.inputMode is InputMode.Lasso) {
                    GestureTransition(GestureState.Idle, listOf(GestureAction.ElementContextMenu(hit)))
                } else {
                    GestureTransition(GestureState.Idle, listOf(GestureAction.ElementTap(hit)))
                }
            is HitTarget.Bundle ->
                GestureTransition(GestureState.Idle, listOf(GestureAction.BundleContextMenu))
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
    private fun fromZoomPan(event: GestureEvent): GestureTransition = when (event) {
        is GestureEvent.PointerUp -> noOp(GestureState.Idle)
        else -> noOp(GestureState.ZoomPan)
    }

    // ── ElementManipulating ──────────────────────────────────────────────────────

    /**
     * [GestureState.ElementManipulating] 전이 — element 조작(이동 / 리사이즈 / 회전) 진행.
     *
     * - [GestureEvent.PointerMove] → 잔류, `ElementDragTo`.
     * - [GestureEvent.PointerUp] → [GestureState.Idle], `ElementRelease` (finishTransform).
     */
    private fun fromElementManipulating(event: GestureEvent): GestureTransition = when (event) {
        is GestureEvent.PointerMove ->
            GestureTransition(
                GestureState.ElementManipulating,
                listOf(GestureAction.ElementDragTo(event.pos))
            )

        is GestureEvent.PointerUp ->
            GestureTransition(GestureState.Idle, listOf(GestureAction.ElementRelease))

        else -> noOp(GestureState.ElementManipulating)
    }

    // ── SelectionDragging ────────────────────────────────────────────────────────

    /**
     * [GestureState.SelectionDragging] 전이 — 텍스트 선택 확장 드래그 진행(핸들 grab 또는
     * long-press 유지 드래그).
     *
     * - [GestureEvent.PointerMove] → 잔류, `SelectionDragTo`.
     * - [GestureEvent.PointerUp] → [GestureState.Idle], `SelectionDragEnd`.
     *
     * [GestureEvent.MultiFingerMove] / [GestureEvent.Cancel] 은 `process()` 상단에서 선처리되므로
     * 여기 도달하지 않는다 — 둘 다 [ProgressTermination] 의 `SelectionDragEnd` 를 산출한다. 그 외(PointerDown /
     * Timeout)는 정의되지 않은 입력이라 잔류(`None`).
     */
    private fun fromSelectionDragging(event: GestureEvent): GestureTransition = when (event) {
        is GestureEvent.PointerMove ->
            GestureTransition(
                GestureState.SelectionDragging,
                listOf(GestureAction.SelectionDragTo(event.pos))
            )

        is GestureEvent.PointerUp ->
            GestureTransition(GestureState.Idle, listOf(GestureAction.SelectionDragEnd))

        else -> noOp(GestureState.SelectionDragging)
    }

    // ── ImagePlacing ─────────────────────────────────────────────────────────────

    /**
     * [GestureState.ImagePlacing] 전이 — 이미지 배치 고스트 끌기 진행.
     *
     * - [GestureEvent.PointerMove] → 잔류, `PlacementMove`.
     * - [GestureEvent.PointerUp] → [GestureState.Idle], `PlacementEnd` (확정).
     *
     * [GestureEvent.MultiFingerMove] / [GestureEvent.Cancel] 은 `process()` 상단에서 선처리되어
     * `PlacementCancel` 을 산출한다(고스트만 거두고 배치 모드는 유지). 그 외(PointerDown / Timeout)는
     * 정의되지 않은 입력이라 잔류(`None`) — 배치에는 long-press 의미가 없다.
     */
    private fun fromImagePlacing(event: GestureEvent): GestureTransition = when (event) {
        is GestureEvent.PointerMove ->
            GestureTransition(
                GestureState.ImagePlacing,
                listOf(GestureAction.PlacementMove(event.pos))
            )

        is GestureEvent.PointerUp ->
            GestureTransition(GestureState.Idle, listOf(GestureAction.PlacementEnd))

        else -> noOp(GestureState.ImagePlacing)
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
