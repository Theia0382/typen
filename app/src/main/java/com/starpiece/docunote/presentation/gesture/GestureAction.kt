package com.starpiece.docunote.presentation.gesture

import com.starpiece.docunote.domain.layout.model.PointPx

/**
 * 엔진이 산출하는 제스처 의도 — "무엇을 하라" 만 담고 입력 소스(터치 / 펜 / 마우스)는 모른다.
 *
 * 어댑터가 각 액션을 application / domain 계층 명령으로 라우팅한다. 좌표는 모두 화면 px([PointPx]) —
 * EMU 변환은 어댑터의 실행 시점 책임이다.
 */
sealed interface GestureAction {

    // ── Viewport ──────────────────────────────────────────────────────────────
    /**
     * viewport 변형(zoom + pan 합성) — 단일 트랜잭션.
     *
     * 1-finger pan 은 [factor] = 1f 로 동일 path 를 탄다. [centroid] / [panDelta] 는 화면 px.
     *
     * @property centroid zoom pivot / pan 기준 무게중심 (화면 px)
     * @property factor 배율 변화 비 (1-finger pan = 1f)
     * @property panDelta 프레임 간 이동량 (화면 px)
     */
    data class ViewportTransform(
        val centroid: PointPx,
        val factor: Float,
        val panDelta: PointPx
    ) : GestureAction

    // ── Text ──────────────────────────────────────────────────────────────────
    /**
     * 텍스트 영역 tap — cursor 배치.
     *
     * @property pos tap 위치 (화면 px)
     */
    data class TextTap(val pos: PointPx) : GestureAction

    /**
     * 텍스트 영역 long-press 신호 — 어댑터가 `EditorCommand.SelectWordAt` 으로 라우팅한다.
     *
     * @property pos long-press 위치 (화면 px)
     */
    data class TextLongPress(val pos: PointPx) : GestureAction

    /**
     * 더블탭 이상(둘째 탭 이상) 신호 — 어댑터가 `EditorCommand.SelectTextUnitAt` 으로 라우팅한다.
     *
     * @property pos tap 위치 (화면 px)
     * @property count 이 tap 이 속한 사슬의 누적 탭 횟수 (2 이상)
     */
    data class TextMultiTap(val pos: PointPx, val count: Int) : GestureAction

    // ── Selection drag (핸들 grab / long-press 유지 드래그) ──────────────────────
    /**
     * 선택 핸들 grab — 드래그 확장 시작 신호.
     *
     * 어댑터가 grab 시점에 기하 provider 를 재질의해 focus 기준점 대비 오프셋을 계산한다.
     *
     * @property hit grab 대상 선택 핸들 hit
     */
    data class SelectionHandleGrab(val hit: HitTarget.SelectionHandle) : GestureAction

    /**
     * 선택 드래그 진행 좌표.
     *
     * @property pos 현재 위치 (화면 px)
     */
    data class SelectionDragTo(val pos: PointPx) : GestureAction

    /**
     * 선택 드래그 종료 — 정상 release / 2-finger 승격 / 취소 신호 공용(원복 없음이라 하나로
     * 족하다).
     */
    data object SelectionDragEnd : GestureAction

    // ── Stroke (단일 신호 — PEN / ERASER 분기는 어댑터 penConfig) ────────────────
    /**
     * 스트로크 시작.
     *
     * @property pos 시작 위치 (화면 px)
     * @property pressure 필압 (0.0 ~ 1.0)
     */
    data class StrokeStart(val pos: PointPx, val pressure: Float) : GestureAction

    /**
     * 스트로크 이동.
     *
     * @property pos 현재 위치 (화면 px)
     * @property pressure 필압 (0.0 ~ 1.0)
     */
    data class StrokeMove(val pos: PointPx, val pressure: Float) : GestureAction

    /** 스트로크 정상 종료. */
    data object StrokeEnd : GestureAction

    /** 스트로크 취소(2-finger 승격 · 취소 신호 — 진행 stroke 폐기). */
    data object StrokeCancel : GestureAction

    // ── Shape (Stroke 와 대칭: End=commit / Cancel=폐기) ────────────────────────
    /**
     * 도형 그리기 시작.
     *
     * @property pos 시작 위치 (화면 px)
     */
    data class ShapeDrawStart(val pos: PointPx) : GestureAction

    /**
     * 도형 그리기 이동.
     *
     * @property pos 현재 위치 (화면 px)
     */
    data class ShapeDrawMove(val pos: PointPx) : GestureAction

    /** 도형 그리기 정상 종료(commit). */
    data object ShapeDrawEnd : GestureAction

    /** 도형 그리기 취소(2-finger 승격 · 취소 신호 — 진행 도형 폐기). */
    data object ShapeDrawCancel : GestureAction

    // ── Image placement (배치 모드 고스트 끌기: End=확정 / Cancel=고스트만 거둠) ────────────
    /**
     * 배치 고스트 시작 — 누른 위치.
     *
     * @property pos 누른 위치 (화면 px)
     */
    data class PlacementStart(val pos: PointPx) : GestureAction

    /**
     * 배치 고스트 이동.
     *
     * @property pos 현재 위치 (화면 px)
     */
    data class PlacementMove(val pos: PointPx) : GestureAction

    /** 배치 확정 — 떼는 순간 고스트가 놓인 곳에 삽입. */
    data object PlacementEnd : GestureAction

    /** 배치 고스트 취소 — 고스트만 거두고 배치 모드는 유지(2-finger 진입 · 입력 취소). */
    data object PlacementCancel : GestureAction

    // ── Element (산식은 controller 위임 — 엔진은 grab 신호만) ────────────────────
    /**
     * element grab — 조작 시작 신호.
     *
     * 어댑터가 grabBase 로 controller 를 resolve 한 뒤, 미선택이면 select 선행 후 beginTransform.
     *
     * @property hit grab 대상 element hit
     */
    data class ElementGrab(val hit: HitTarget.Element) : GestureAction

    /**
     * element 진행 좌표.
     *
     * 진행 좌표는 raw screen px 이며, EMU 변환은 어댑터의 실행 시점 fresh read 책임이다.
     *
     * @property pos 현재 위치 (화면 px)
     */
    data class ElementDragTo(val pos: PointPx) : GestureAction

    /** element 조작 정상 종료(finishTransform). */
    data object ElementRelease : GestureAction

    /** element 조작 취소(2-finger 승격 · 취소 신호 — cancelTransform, 원복). */
    data object ElementCancel : GestureAction

    /**
     * element tap — 선택.
     *
     * @property hit tap 대상 element hit
     */
    data class ElementTap(val hit: HitTarget.Element) : GestureAction

    /**
     * element long-press — context menu 요청.
     *
     * @property hit context menu 대상 element hit
     */
    data class ElementContextMenu(val hit: HitTarget.Element) : GestureAction

    /**
     * element 선택 해제만 — long-press 보조 액션. [Deselect] 와 달리 커서 이동을 동반하지 않는다
     * (뒤따르는 [TextLongPress] 가 텍스트 처분을 정한다). 어댑터는 `deselectAll()` 만 수행한다.
     */
    data object ElementDeselect : GestureAction

    /**
     * 빈 영역 tap — 선택 해제 + 커서 이동(해제와 동시에 그 위치로 텍스트 커서를 이동한다).
     * [ElementDeselect] 와 달리 커서 이동을 동반한다.
     */
    data object Deselect : GestureAction

    // ── 무동작 ──────────────────────────────────────────────────────────────────
    /** 산출 액션 없음(no-op). */
    data object None : GestureAction
}
