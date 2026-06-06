package com.starpiece.docunote.presentation.layout

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize

/**
 * viewport 중앙 screen-px pivot 의 단일 진실 공급원 (SSoT).
 *
 * `Px = viewportSize.width / 2`, `Py = viewportSize.height / 2` (Float screen-px).
 *
 * forward (graphicsLayer transformOrigin) 와 inverse (screenToContent transformOrigin) 가
 * 동일 pivot 을 공유하도록 양쪽이 본 함수만 읽는다 — round-trip 정합의 단일 source 다.
 * fraction 변환 (예: `Px / paddedW`) 은 호출부가 자신의 분모로 나눠 잔류한다 — 본 helper 는
 * screen-px pivot 만 제공한다 (최소 결합).
 */
object ViewportPivot {

    /**
     * viewport 중앙 screen-px pivot 을 산출한다.
     *
     * fraction 변환은 호출부가 paddedW / paddedH 로 나눠 잔류한다 (helper 는 screen-px 만 제공).
     *
     * @param viewportSize viewport pixel 크기.
     * @return 중앙 screen-px pivot `Offset(width / 2, height / 2)`.
     */
    fun center(viewportSize: IntSize): Offset =
        Offset(
            x = viewportSize.width.toFloat() / 2f,
            y = viewportSize.height.toFloat() / 2f
        )
}
