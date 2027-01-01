package com.starpiece.typen.presentation.compose.screens.layers

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import com.starpiece.typen.viewport.RectPx
import com.starpiece.typen.core.rendering.util.DimOverlay

/**
 * 이미지 배치 모드의 페이지 바깥 dim 레이어 — [outer] 전체를 칠하되 [holes](페이지 사각형)를 뚫어, 이미지를 놓을 수
 * 없는 곳(교차축이 작은 페이지 옆 회색 · 문서 교차축 바깥 · 문서 주축 범위 밖)만 어둡게 한다.
 *
 * 편집 캔버스의 content 원점 영역 안에 두고, 좌표는 모두 content px 다. [outer] 는 노드 크기가 아니라 호출자가
 * 문서 누적 치수와 viewport 여유에서 직접 잡는다 — 콘텐츠 노드 치수는 치수 예산으로 절사될 수 있어 노드 크기로
 * 잡으면 긴 문서의 주축 끝 쪽이 dim 되지 않는다. 노드 밖으로 그려도 잘리지 않는다(이 영역에는 clip 이 없다).
 *
 * @param outer 칠할 바깥 사각형 (content px) provider — 그리기 단계에서 부른다. 바깥 사각형은 배율에 따라 바뀌는 viewport 여유를
 *   품어 pinch 프레임마다 달라지므로, 값으로 받으면 호출한 캔버스가 프레임마다 다시 구성된다.
 * @param holes 뚫을 페이지 사각형 목록 (content px) — [visiblePageRectsContentPx].
 * @param color dim 색 (호출자가 1단계 dim — `dimColor(DimLevel.LIGHT)` — 을 준다).
 * @param modifier 배치 modifier.
 */
@Composable
internal fun ImagePlacementDimLayer(
    outer: () -> RectPx,
    holes: List<RectPx>,
    color: Color,
    modifier: Modifier = Modifier
) {
    val dimOverlay = remember { DimOverlay() }
    Canvas(modifier = modifier) {
        val outer = outer()
        dimOverlay.draw(
            drawContext.canvas.nativeCanvas,
            DimOverlay.rectPath(outer.left.value, outer.top.value, outer.right.value, outer.bottom.value),
            holes.map { DimOverlay.rectPath(it.left.value, it.top.value, it.right.value, it.bottom.value) },
            color.toArgb()
        )
    }
}
