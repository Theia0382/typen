package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import com.starpiece.docunote.domain.layout.model.RectPx

/**
 * 이미지 배치 모드의 페이지 바깥 dim 농도 — 색상 팔레트 모달의 화면 dim 과 같은 값이다.
 */
internal const val PLACEMENT_DIM_ALPHA = 0.2f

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
 * @param color dim 색 (호출자가 [PLACEMENT_DIM_ALPHA] 를 입힌 scrim 색을 준다).
 * @param modifier 배치 modifier.
 */
@Composable
internal fun ImagePlacementDimLayer(
    outer: () -> RectPx,
    holes: List<RectPx>,
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val outer = outer()
        val path = Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(Rect(outer.left, outer.top, outer.right, outer.bottom))
            holes.forEach { addRect(Rect(it.left, it.top, it.right, it.bottom)) }
        }
        drawPath(path, color)
    }
}
