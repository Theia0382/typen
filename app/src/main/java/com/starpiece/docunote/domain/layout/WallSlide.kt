package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.layout.model.PointEMU

/**
 * 리사이즈·crop 의 벽 따라 미끄러짐 한 프레임의 결과 — [ElementPagePlacement.wallSlideDelta] 가 내고, 호출측이
 * 보관했다가 다음 프레임의 `previous` 로 돌려준다(접촉 이력). 조작(grab)이 끝나면 버린다.
 *
 * @property delta 쓸 변위 (EMU) — 결과 후보는 이 변위로 만든다.
 * @property mode 규칙 결과(이동 한도 전)를 정한 경로 — 이동 한도가 걸린 프레임에서는 [delta] 가 규칙 결과보다 뒤처진
 *   점이어도 이 값은 규칙 결과의 경로다.
 * @property axis 멈춘 성분 — [WallSlideMode.REDUCE_X] · [WallSlideMode.REDUCE_Y] · [WallSlideMode.CORNER] 와, 접촉
 *   이력을 이어받은 [WallSlideMode.HOLD] 에서만 값이 있다.
 * @property primary 주 제약 — 벽에 처음 닿은 프레임에 고른 페이지 변 번호(0 왼쪽 · 1 위 · 2 오른쪽 · 3 아래). [axis] 와
 *   같은 조건에서만 값이 있다.
 * @property pointer 이 프레임의 포인터 변위 (EMU) — 다음 프레임의 이동 한도가 "포인터 이동" 을 재는 기준.
 * @property blocked 막힌 변 — 이 프레임의 포인터 변위로 만든 후보(벽 적용 전)가 넘는 벽(각 페이지 변과 grab 시점 잉크 경계
 *   중 바깥)의 변. [WallSlideMode.FREE] 면 [PageSides.NONE]. [primary] 와 달리 접촉 이력을 이어받지 않고 프레임마다 다시 잰
 *   값이라 모서리에서는 두 변이 함께 들고, 이동 한도로 [delta] 가 뒤처진 프레임에도 규칙 결과의 값 그대로다.
 */
data class WallSlide(
    val delta: PointEMU,
    val mode: WallSlideMode,
    val axis: WallSlideAxis?,
    val primary: Int?,
    val pointer: PointEMU,
    val blocked: PageSides
)

/** [WallSlide] 의 변위를 정한 경로. */
enum class WallSlideMode {
    /** 포인터 변위가 허용 — 그대로 쓴다. */
    FREE,

    /** x 성분만 멈춤(줄임) — y 는 포인터 그대로(가로선 위의 풀이). */
    REDUCE_X,

    /** y 성분만 멈춤(줄임) — x 는 포인터 그대로(세로선 위의 풀이). */
    REDUCE_Y,

    /**
     * 멈춘 성분의 선으로는 더 따라갈 수 없어 멈춘 모양 — 주 제약과 다른 페이지 변에 모두 닿았거나(두 벽), 멈춘 성분을
     * 어떻게 줄여도 주 제약 안에 들 수 없게 되기 직전이다.
     */
    CORNER,

    /** 위 경로로 결과를 얻지 못함 — 직전 결과에서 포인터 쪽으로 이어간다(튀지 않음 우선). */
    HOLD
}

/** 멈춘 성분. */
enum class WallSlideAxis { X, Y }
