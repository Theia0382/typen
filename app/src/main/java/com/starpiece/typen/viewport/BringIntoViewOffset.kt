package com.starpiece.typen.viewport

import com.starpiece.typen.document.Px

/**
 * content 사각형을 viewport 여백 밴드 안으로 들여오는 축별 offset — [TransformState.bringRectIntoViewOffset] 의 결과.
 *
 * 축마다 옮기는지([movesX] · [movesY])와 옮긴 뒤의 offset 을 함께 담는다. 옮기지 않는 축의 offset 은 그 변환의 지금 offset
 * 그대로다. 두 축 모두 옮기지 않으면 소비자는 변환을 바꾸지 않는다.
 *
 * @property offsetX 정렬한 content offset X (px) — [movesX] 가 false 면 지금 offsetX
 * @property offsetY 정렬한 content offset Y (px) — [movesY] 가 false 면 지금 offsetY
 * @property movesX 가로 축의 사각형 구간이 여백 밴드를 벗어나 offset 을 옮기는가
 * @property movesY 세로 축의 사각형 구간이 여백 밴드를 벗어나 offset 을 옮기는가
 */
data class BringIntoViewOffset(
    val offsetX: Px,
    val offsetY: Px,
    val movesX: Boolean,
    val movesY: Boolean
)
