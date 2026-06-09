package com.starpiece.docunote.presentation.gesture

import com.starpiece.docunote.domain.common.input.PointerKind
import com.starpiece.docunote.domain.layout.model.PointPx

/**
 * 통합 제스처 엔진의 유한 상태 기계(FSM) 상태 — 7개 arm.
 *
 * Idle / SingleTouch / Panning / ZoomPan / Handwriting / ShapeDrawing / ElementManipulating.
 *
 * 진행 좌표는 화면 px([Point2D]) 로 표현하고, element grab base 만 page-local EMU([GrabBase]) 로
 * 표현한다 — 이 단위 비대칭은 의도적이다(진행 좌표는 zoom 무관 화면 물리 거리, base 는 문서 좌표계).
 */
sealed interface GestureState {

    /** 대기 상태. */
    data object Idle : GestureState

    /**
     * 단일 포인터 접촉 후 의도 미확정 대기.
     *
     * slop 초과 이동 / long-press deadline / up 중 무엇이 먼저 오는지에 따라 후속 상태가 갈린다.
     *
     * @property downPos 접촉 위치 (화면 px)
     * @property pointerKind 포인터 종류
     * @property pointerId 포인터 식별자
     */
    data class SingleTouch(
        val downPos: PointPx,
        val pointerKind: PointerKind,
        val pointerId: Long
    ) : GestureState

    /**
     * 1-finger Touch pan 진행.
     *
     * @property previousPos 직전 프레임 위치 (화면 px) — pan 증분 산출 기준
     */
    data class Panning(
        val previousPos: PointPx
    ) : GestureState

    /**
     * 2-finger pinch + pan 진행.
     *
     * @property previousCentroid 직전 프레임 무게중심 (화면 px)
     */
    data class ZoomPan(
        val previousCentroid: PointPx
    ) : GestureState

    /**
     * 손글씨 스트로크 진행 (PEN / ERASER 공통).
     *
     * PEN vs ERASER 분기는 어댑터의 penConfig 가 담당하며, 엔진은 단일 신호만 산출한다.
     *
     * @property lastPos 직전 위치 (화면 px)
     * @property pointerKind 포인터 종류
     */
    data class Handwriting(
        val lastPos: PointPx,
        val pointerKind: PointerKind
    ) : GestureState

    /**
     * 도형 그리기 진행.
     *
     * @property startPos 시작 위치 (화면 px)
     * @property lastPos 직전 위치 (화면 px)
     */
    data class ShapeDrawing(
        val startPos: PointPx,
        val lastPos: PointPx
    ) : GestureState

    /**
     * element 조작(이동 / 리사이즈 / 회전) 진행.
     *
     * [currentPos] 는 화면 px, [hit] 의 grabBase 는 page-local EMU — 단위 비대칭은 의도적이다.
     *
     * @property hit grab 된 element hit (grab base = EMU)
     * @property currentPos 현재 위치 (화면 px)
     */
    data class ElementManipulating(
        val hit: HitTarget.Element,
        val currentPos: PointPx
    ) : GestureState
}
