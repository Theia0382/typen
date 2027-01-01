package com.starpiece.typen.viewport

import com.starpiece.typen.document.Px

/**
 * 한 축 위의 닫힌 픽셀 구간 `[start, endInclusive]` — 화면이 덮는 주축 content px 구간처럼 양 끝을 함께 넘기는 자리에 쓴다.
 *
 * 성분이 [Px] 라 `ClosedFloatingPointRange<Float>` 와 달리 끝값을 읽을 때 감싸지 않는다. 포함 판정 같은 비교는 부르는 쪽이
 * 성분의 `value` 로 한다([Px] 에는 비교 연산자가 없다). 양 끝의 순서를 검사하지 않는다.
 *
 * @property start 구간 시작 (px)
 * @property endInclusive 구간 끝 — 구간에 든다 (px)
 */
data class RangePx(
    val start: Px,
    val endInclusive: Px
)
