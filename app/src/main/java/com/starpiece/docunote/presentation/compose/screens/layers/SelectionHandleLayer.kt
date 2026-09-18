package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.domain.editor.SelectionEdge
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.SelectionFragment
import com.starpiece.docunote.presentation.compose.screens.model.HandleDrawSpec
import com.starpiece.docunote.presentation.compose.screens.model.PageAnchoredPoint
import com.starpiece.docunote.presentation.compose.screens.model.PageAnchoredRect
import com.starpiece.docunote.presentation.compose.screens.model.SelectionHandleMetrics
import com.starpiece.docunote.presentation.compose.screens.model.selectionHandleAnchors
import com.starpiece.docunote.presentation.compose.screens.model.selectionHandleCircleCenter
import com.starpiece.docunote.presentation.compose.screens.model.selectionHandleDrawSpec
import com.starpiece.docunote.presentation.compose.theme.TextSelectionColors
import com.starpiece.docunote.presentation.rendering.PageViewport

/**
 * 텍스트 선택 핸들 Layer Composable.
 *
 * 비어 있지 않은 텍스트 선택의 시작·끝에 핸들을 그린다. 좌표 산식은 이 파일 밖에 두지 않는다
 * — anchor 산출은 [selectionHandleAnchors], 중심·culling 산출은
 * [computeSelectionHandleCenters] 하나로 수렴한다.
 *
 * [fragments] 의 각 끝은 [pageViewports] 안에 그 page 의 [PageViewport] 가 있을 때만 그려진다
 * — 없으면(viewport 밖 page) 그 핸들만 그려지지 않는다(다른 쪽 끝의 표시 여부와 독립).
 *
 * [scaleProvider] 는 draw 시점에만 읽는다 — 배율(zoom)이 바뀌어도 recomposition 없이 다음
 * draw 프레임에서 반영된다. 핸들이 놓이는 sub-Box 는 화면 배율만큼 확대된 content space
 * 안이므로, 화면상 항상 같은 크기로 보이려면 시각 크기(dp→pixel)를 그 배율로 나눠야 한다.
 *
 * @param fragments 화면에 그릴 선택 영역 단편 list(page-local EMU 좌표).
 * @param pageViewports 현재 가시 영역 안 [PageViewport] list.
 * @param positionCalculator [PositionCalculator] 인스턴스 — anchor 점을 content pixel 로
 *   변환하는 SSoT.
 * @param scaleProvider 현재 화면 배율(zoom) 제공자.
 * @param modifier Compose [Modifier].
 *
 * @see computeSelectionHandleCenters
 */
@Composable
fun SelectionHandleLayer(
    fragments: List<SelectionFragment>,
    pageViewports: List<PageViewport>,
    positionCalculator: PositionCalculator,
    scaleProvider: () -> Float,
    modifier: Modifier = Modifier
) {
    val handleColor = TextSelectionColors.handle()

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag(SelectionHandleLayerTestTags.HANDLE_CANVAS)
    ) {
        val sizePx = SelectionHandleMetrics.HANDLE_SIZE_DP.dp.toPx() / scaleProvider()
        val centers = computeSelectionHandleCenters(fragments, pageViewports, positionCalculator, sizePx)
        centers?.start?.let {
            drawSelectionHandle(this, selectionHandleDrawSpec(it, SelectionEdge.Start, sizePx), handleColor)
        }
        centers?.end?.let {
            drawSelectionHandle(this, selectionHandleDrawSpec(it, SelectionEdge.End, sizePx), handleColor)
        }
    }
}

/**
 * [computeSelectionHandleCenters] 의 산출 — 시작·끝 각각의 중심 pixel 좌표(culling 시
 * `null`).
 */
internal data class SelectionHandleCenters(val start: Offset?, val end: Offset?)

/**
 * 시작·끝 핸들의 중심 pixel 좌표 — culling 판정을 포함한 [SelectionHandleLayer] 좌표 산식의
 * 전부.
 *
 * [fragments] 로부터 [selectionHandleAnchors] 로 anchor 2점을 얻은 뒤, 각 anchor 의 page 가
 * [pageViewports] 에 없으면 그 핸들의 중심을 `null` 로 둔다(그려지지 않는다) — 이미 화면
 * 좌표로 변환된 다른 rect 목록에서 anchor 를 다시 유도하지 않는다.
 *
 * @return 시작·끝 각각의 중심(culling 시 `null`). anchor 자체가 없으면(빈 [fragments])
 *   `null`.
 */
internal fun computeSelectionHandleCenters(
    fragments: List<SelectionFragment>,
    pageViewports: List<PageViewport>,
    positionCalculator: PositionCalculator,
    sizePx: Float
): SelectionHandleCenters? {
    val anchors = selectionHandleAnchors(
        fragments.flatMap { fragment -> fragment.rects.map { PageAnchoredRect(fragment.pageId, it) } }
    ) ?: return null

    fun centerFor(anchor: PageAnchoredPoint, edge: SelectionEdge): Offset? {
        val pageViewport = pageViewports.firstOrNull { it.page.id == anchor.pageId } ?: return null
        val anchorPx = positionCalculator.documentToScreenPixel(anchor.point.x, anchor.point.y)
        val anchorContentPx = Offset(anchorPx.x, anchorPx.y + pageViewport.pageTopContentPx)
        return selectionHandleCircleCenter(anchorContentPx, edge, sizePx)
    }

    return SelectionHandleCenters(
        start = centerFor(anchors.start, SelectionEdge.Start),
        end = centerFor(anchors.end, SelectionEdge.End)
    )
}

/**
 * [spec] 을 [color] 로 그린다 — 원 + 모서리 사각형(물방울 형태), [SelectionHandleLayer] draw
 * 본체(순수 함수).
 */
internal fun drawSelectionHandle(scope: DrawScope, spec: HandleDrawSpec, color: Color) {
    scope.drawCircle(color = color, radius = spec.radiusPx, center = spec.circleCenter)
    scope.drawRect(
        color = color,
        topLeft = spec.cornerSquareTopLeft,
        size = Size(spec.cornerSquareSize, spec.cornerSquareSize)
    )
}

/**
 * [SelectionHandleLayer] 내부 노드의 테스트 가시성 태그.
 */
object SelectionHandleLayerTestTags {
    /** 핸들 표시 [Canvas] 태그 — 선택이 비어 있어 핸들이 0개 그려질 때도 이 노드는 존재한다. */
    const val HANDLE_CANVAS: String = "selection_handle_layer_canvas"
}
