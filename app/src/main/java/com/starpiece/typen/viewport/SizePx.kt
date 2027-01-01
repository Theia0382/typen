package com.starpiece.typen.viewport

import com.starpiece.typen.document.Px

/**
 * 픽셀 폭 · 높이 한 쌍 — 위치가 없는 크기다.
 *
 * 화면 변환이 내는 가시 영역의 content px 치수([TransformState.visibleSize])처럼 두 축의 길이를 함께 돌려주는 자리에 쓴다.
 * 성분이 [Px] 라 제네릭 쌍(`Pair`)과 달리 값을 감싸지 않는다.
 *
 * @property width 가로 길이 (px)
 * @property height 세로 길이 (px)
 */
data class SizePx(
    val width: Px,
    val height: Px
)
