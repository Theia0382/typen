package com.starpiece.docunote.presentation.layout

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize

/**
 * viewport 중앙 screen-px pivot 의 단일 진실 공급원 (SSoT).
 *
 * `Px = viewportSize.width / 2`, `Py = viewportSize.height / 2` (Float screen-px).
 *
 * presentation 의 inverse (screenToContent transformOrigin) · 점변환 소비처는 본 함수만 읽는다 —
 * round-trip 정합의 단일 source 다. 편집 화면 변환 layer 의 pivot(forward)은 domain
 * `TransformState.graphicsLayerSpec` 의 `originScreenX/Y` 가 같은 화면점을 layer-local px 로 내며,
 * 두 산출의 동치는 `ViewportPivotTest` 가 봉인한다.
 */
object ViewportPivot {

    /**
     * viewport 중앙 screen-px pivot 을 산출한다.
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
