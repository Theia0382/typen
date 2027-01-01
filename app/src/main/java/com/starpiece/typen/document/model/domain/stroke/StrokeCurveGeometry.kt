package com.starpiece.typen.document.model.domain.stroke

import com.starpiece.typen.document.Px

/**
 * 획 렌더 곡선의 기하 매개변수 — 렌더(점 걸러내기 · Catmull-Rom 보간 · 필압 펜 끝 캡)와 잉크 경계 산출이 같은 값을 쓴다.
 *
 * 걸러내기 · 곡선 규칙을 바꾸면 잉크 경계 산식(`StrokeElement.strokeInkBoundsEmu`)이 렌더 곡선을 덮는다는 근거도 함께 바뀐다 —
 * 두 곳을 같이 고친다(렌더 포함 속성 테스트가 어긋남을 잡는다).
 */
object StrokeCurveGeometry {

    /**
     * Catmull-Rom 장력. 구간 `P1 → P2` 의 cubic 제어점은 `P1 + (P2 − P0) × TENSION / 3` · `P2 − (P3 − P1) × TENSION / 3` 이다
     * (0.5 = 표준값 — 0 에 가까울수록 직선, 1 에 가까울수록 팽팽한 곡선).
     */
    const val TENSION: Float = 0.5f

    /** 필압 펜 끝 캡의 제어점 오프셋 비율 — 오프셋 = 좌/우 외곽선 끝 사이 거리 × 이 값(반원에 가까운 둥근 끝). */
    const val CAP_CONTROL_RATIO: Float = 0.75f

    /** 렌더가 연속한 점을 같은 점으로 보고 버리는 최소 거리 — 법선 계산의 영벡터를 막는다. */
    val MIN_SEGMENT_DISTANCE_PX: Px = Px(0.5f)

    /**
     * 점 걸러내기 거리의 반폭 비례분 — 걸러내기 거리 = `max(MIN_SEGMENT_DISTANCE_PX, 두 점 반폭 중 큰 값 × 이 값)`. 반폭이 큰 점
     * 근처에서는 외곽선 오프셋이 커서 이웃 점도 그만큼 떨어져야 외곽선이 안정적이다.
     */
    const val HALF_WIDTH_DISTANCE_RATIO: Float = 0.5f
}
