package com.starpiece.docunote.presentation.compose.screens.model

import androidx.compose.ui.geometry.Offset
import com.starpiece.docunote.domain.editor.SelectionEdge
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.bottomLeft
import com.starpiece.docunote.domain.layout.model.bottomRight

/**
 * 텍스트 선택 핸들 두 끝의 page 귀속 시각 anchor 와 grab 오프셋 기준점.
 *
 * @property start 선택 시작 핸들의 시각 anchor(첫 rect 좌하단, page-local EMU).
 * @property end 선택 끝 핸들의 시각 anchor(마지막 rect 우하단, page-local EMU).
 * @property startFocusRef 시작 핸들 grab 오프셋 계산의 기준점(첫 rect 좌측 x · 세로 중앙).
 * @property endFocusRef 끝 핸들 grab 오프셋 계산의 기준점(마지막 rect 우측 x · 세로 중앙).
 */
internal data class SelectionHandleAnchors(
    val start: PageAnchoredPoint,
    val end: PageAnchoredPoint,
    val startFocusRef: PageAnchoredPoint,
    val endFocusRef: PageAnchoredPoint
)

/**
 * 문서 순서 rect 목록으로부터 선택 핸들의 시각 anchor 2점과 grab 오프셋 기준점 2점을
 * 산출한다.
 *
 * [rects] 는 호출부가 문서 순서(line 순)로 공급한다 — 첫 원소가 선택 시작 fragment, 마지막
 * 원소가 선택 끝 fragment 다. 시각 anchor 는 첫 원소의 좌하단(시작) / 마지막 원소의
 * 우하단(끝)이다. grab 오프셋 기준점은 각 원소의 (바깥쪽 x, 세로 중앙)으로 시각 anchor 와
 * 분리한다 — 시각 anchor(좌하/우하)를 그대로 grab 오프셋 기준으로 쓰면 다음 줄로 hit 이
 * 붙어버리는 오차가 생기기 때문이다.
 *
 * 화면 draw 경로와 hit 판정 경로가 이 함수 하나만을 anchor 산출처로 공유한다 — 어느
 * 소비자도 이미 화면 좌표로 변환된 목록에서 anchor 를 다시 유도하지 않는다.
 *
 * @param rects 문서 순서의 page 귀속 rect 목록.
 * @return 산출된 [SelectionHandleAnchors]. [rects] 가 비어 있으면 `null`.
 */
internal fun selectionHandleAnchors(rects: List<PageAnchoredRect>): SelectionHandleAnchors? =
    rects.firstOrNull()?.let { first ->
        val last = rects.last()
        SelectionHandleAnchors(
            start = PageAnchoredPoint(first.pageId, first.rect.bottomLeft),
            end = PageAnchoredPoint(last.pageId, last.rect.bottomRight),
            startFocusRef = PageAnchoredPoint(first.pageId, PointEMU(first.rect.left, first.rect.centerY)),
            endFocusRef = PageAnchoredPoint(last.pageId, PointEMU(last.rect.right, last.rect.centerY))
        )
    }

/**
 * anchor 점과 핸들 크기로부터 핸들 원의 중심을 산출한다.
 *
 * 핸들은 anchor 위에 물방울 모양으로 얹힌다 — [SelectionEdge.Start] 핸들은 anchor 의 왼쪽
 * 위, [SelectionEdge.End] 핸들은 anchor 의 오른쪽 위에 원의 중심이 오도록 이동시켜, 두
 * 핸들이 선택 영역 바깥쪽으로 벌어지게 한다.
 *
 * draw 경로(content pixel, `size / scale` 로 이미 보정된 [sizePx])와 hit 판정 경로(화면
 * pixel, 보정 없는 [sizePx])가 이 함수 하나를 공유한다.
 *
 * @param anchorPx anchor 점의 pixel 좌표.
 * @param edge 핸들이 잡고 있는 선택 끝.
 * @param sizePx 핸들 원의 지름(pixel).
 * @return 핸들 원의 중심 pixel 좌표.
 */
internal fun selectionHandleCircleCenter(anchorPx: Offset, edge: SelectionEdge, sizePx: Float): Offset {
    val half = sizePx / 2f
    val dx = if (edge == SelectionEdge.Start) -half else half
    return Offset(anchorPx.x + dx, anchorPx.y + half)
}

/**
 * [selectionHandleCircleCenter] 의 산출 결과 — 원(중심·반지름)과, 원과 anchor 사이를 채워
 * 물방울 모양을 이루는 모서리 사각형(좌상단·한 변)만 담는 순수 데이터.
 */
internal data class HandleDrawSpec(
    val circleCenter: Offset,
    val radiusPx: Float,
    val cornerSquareTopLeft: Offset,
    val cornerSquareSize: Float
)

/**
 * 핸들의 draw 사양을 산출한다 — 원과, 원과 anchor 사이를 채워 물방울 모양을 이루는 모서리
 * 사각형.
 *
 * 모서리 사각형은 원의 중심에서 anchor 쪽 사분면([SelectionEdge.Start] 는 우상단,
 * [SelectionEdge.End] 는 좌상단)을 채운다 — [selectionHandleCircleCenter] 가 그 사분면
 * 방향으로 중심을 이동시키기 때문이다. 본 함수는 이미 산출된 [centerPx] 를 그대로 받을 뿐,
 * anchor 로부터 중심을 다시 유도하지 않는다.
 *
 * @param centerPx 핸들 원의 중심 pixel 좌표([selectionHandleCircleCenter] 산출값).
 * @param edge 핸들이 잡고 있는 선택 끝.
 * @param sizePx 핸들 원의 지름(pixel).
 * @return 원 + 모서리 사각형의 draw 사양.
 */
internal fun selectionHandleDrawSpec(centerPx: Offset, edge: SelectionEdge, sizePx: Float): HandleDrawSpec {
    val radius = sizePx / 2f
    val cornerLeft = if (edge == SelectionEdge.Start) centerPx.x else centerPx.x - radius
    val cornerTop = centerPx.y - radius
    return HandleDrawSpec(
        circleCenter = centerPx,
        radiusPx = radius,
        cornerSquareTopLeft = Offset(cornerLeft, cornerTop),
        cornerSquareSize = radius
    )
}

/**
 * 선택 핸들의 시각 크기와 hit 판정 반경(dp) — 화면 배율(zoom)과 무관하게 화면상 항상 같은
 * 크기로 보이고 잡힌다.
 *
 * dp 단위 SSoT 는 이 객체 하나다 — pixel 환산은 소비자가 각자의
 * [androidx.compose.ui.unit.Density] 로 수행한다.
 */
internal object SelectionHandleMetrics {
    /** 핸들 원의 시각 지름(dp). */
    const val HANDLE_SIZE_DP: Int = 25

    /** 핸들 hit 판정 반경(dp) — 시각 크기와 별개로 넉넉한 터치 타깃을 보장한다. */
    const val HIT_RADIUS_DP: Int = 24
}
