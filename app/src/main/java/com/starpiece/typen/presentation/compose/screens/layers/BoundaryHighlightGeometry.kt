package com.starpiece.typen.presentation.compose.screens.layers

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.PageSide
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.viewport.RectPx

/**
 * 막힌 [side] 위 접촉 구간 — [contactBounds](지금 보이는 결과의 잉크 경계)를 그 변 방향으로 투영해 페이지 변 길이로 자른
 * 구간 (page-local EMU). 왼쪽 · 오른쪽 변은 세로 범위, 위 · 아래 변은 가로 범위다. 구간 양 끝을 페이지 변 안으로 넣으므로
 * 늘 비지 않는다 — 경계가 페이지 변 범위 밖이면 가까운 변 끝의 길이 0 구간이다.
 *
 * @param contactBounds 접촉 경계 (page-local EMU).
 * @param page 페이지 사각형 (page-local EMU).
 * @param side 막힌 변.
 * @return 변 방향 구간 (page-local EMU, `first ≤ last`).
 */
internal fun contactSpanEmu(contactBounds: RectEMU, page: RectEMU, side: PageSide): ContactSpanEmu = when (side) {
    PageSide.LEFT, PageSide.RIGHT ->
        ContactSpanEmu(contactBounds.top.coerceIn(page.top, page.bottom), contactBounds.bottom.coerceIn(page.top, page.bottom))
    PageSide.TOP, PageSide.BOTTOM ->
        ContactSpanEmu(contactBounds.left.coerceIn(page.left, page.right), contactBounds.right.coerceIn(page.left, page.right))
}

/**
 * 페이지 변 방향의 닫힌 구간 `[first, last]` — [contactSpanEmu] 의 결과 (page-local EMU).
 *
 * @property first 구간 시작 (EMU)
 * @property last 구간 끝 — 구간에 든다 (EMU)
 */
internal data class ContactSpanEmu(val first: Emu, val last: Emu)

/**
 * 막힌 [side] 의 빛 선분 — 페이지 사각형(content px)의 그 변 위 접촉 구간 [span] 이다. 위치는 위치 합성 함수
 * ([RectPx.fromPageLocal])로 놓는다. 구간을 넓히거나 페이지 변 길이로 자르지 않는다 — 구간 양 끝의 둥근 퍼짐 · 모서리
 * 이음은 빛 그리기([EdgeGlowPainter])가 반지름으로 낸다.
 *
 * @param pageOriginContentPx 페이지의 content px 원점.
 * @param page 페이지 사각형 (page-local EMU).
 * @param side 막힌 변.
 * @param span 접촉 구간 ([contactSpanEmu], page-local EMU).
 * @param dpi 매체 dpi.
 * @param alpha 빛 배율 (0..1 — 페이드).
 * @return 빛 선분 (content px).
 */
internal fun boundaryGlowSegment(
    pageOriginContentPx: PointPx,
    page: RectEMU,
    side: PageSide,
    span: ContactSpanEmu,
    dpi: Float,
    alpha: Float
): EdgeGlowSegment {
    val pagePx = RectPx.fromPageLocal(page, pageOriginContentPx, dpi)
    val vertical = side.isVerticalEdge()
    val spanPx = RectPx.fromPageLocal(
        if (vertical) RectEMU(page.left, span.first, page.left, span.last) else RectEMU(span.first, page.top, span.last, page.top),
        pageOriginContentPx,
        dpi
    )
    return EdgeGlowSegment(
        rect = pagePx,
        side = side,
        from = if (vertical) spanPx.top else spanPx.left,
        to = if (vertical) spanPx.bottom else spanPx.right,
        alpha = alpha
    )
}
