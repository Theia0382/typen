package com.starpiece.docunote.presentation.gesture

import com.starpiece.docunote.domain.common.input.PointerKind
import com.starpiece.docunote.domain.layout.model.PointPx

/**
 * 통합 제스처 엔진의 입력 이벤트.
 *
 * 어댑터(`EditorInputLayer`)가 Compose 포인터 입력을 도메인 어휘로 변환해 생성한다.
 * 좌표는 모두 화면 픽셀([PointPx]) — 엔진은 EMU 좌표를 다루지 않는다.
 */
sealed interface GestureEvent {

    /**
     * 첫 포인터 접촉.
     *
     * @property pos 접촉 위치 (화면 px)
     * @property pointerKind 포인터 종류 (어댑터가 down 시점 baking)
     * @property pointerId 포인터 식별자
     * @property pressure 필압 (0.0 ~ 1.0)
     */
    data class PointerDown(
        val pos: PointPx,
        val pointerKind: PointerKind,
        val pointerId: Long,
        val pressure: Float
    ) : GestureEvent

    /**
     * 단일 포인터 이동.
     *
     * @property pos 현재 위치 (화면 px)
     * @property pressure 필압 (0.0 ~ 1.0)
     */
    data class PointerMove(
        val pos: PointPx,
        val pressure: Float
    ) : GestureEvent

    /**
     * 포인터 해제(접촉 종료).
     *
     * @property pos 해제 위치 (화면 px)
     */
    data class PointerUp(
        val pos: PointPx
    ) : GestureEvent

    /**
     * 2개 이상 포인터의 이동(pinch + pan).
     *
     * [centroid] / [panChange] 는 화면 px(zoom 무관 물리량), [zoomChange] 는 배율 비다.
     *
     * @property centroid 포인터 무게중심 (화면 px)
     * @property zoomChange 프레임 간 배율 변화 비
     * @property panChange 프레임 간 무게중심 이동량 (화면 px)
     */
    data class MultiFingerMove(
        val centroid: PointPx,
        val zoomChange: Float,
        val panChange: PointPx
    ) : GestureEvent

    /**
     * 어댑터가 주입하는 타임아웃 신호(절대 deadline 기반).
     *
     * @property kind 타임아웃 종류
     * @property pos 타임아웃 시점 기준 위치 (화면 px)
     */
    data class Timeout(
        val kind: TimeoutKind,
        val pos: PointPx
    ) : GestureEvent

    /**
     * 진행 중 제스처를 확정하지 않고 끝내라는 취소 신호 — 어댑터가 만든다.
     *
     * 어댑터는 세 경우에 이 이벤트를 만든다: 시스템 터치 취소(모든 포인터가 떨어졌고 그 떨어짐이 이미
     * 소비된 채 도착한 이벤트 — 펌프 분류가 손 뗌보다 먼저 가른다), 선택 드래그 미성립, 드래그 진행 중 외부
     * 소거 관측. 엔진은 어느 경우인지 모르고 같은 취소 전이를 낸다(gesture Spec §4.2 · §4.3).
     */
    data object Cancel : GestureEvent
}

/** 타임아웃 종류. */
enum class TimeoutKind {
    /** long-press deadline 경과. */
    LONG_PRESS
}
