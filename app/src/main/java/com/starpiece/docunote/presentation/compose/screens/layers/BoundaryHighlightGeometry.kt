package com.starpiece.docunote.presentation.compose.screens.layers

import com.starpiece.docunote.domain.layout.PageSide
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.RectPx
import com.starpiece.docunote.presentation.layout.pageLocalRectToContentPx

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
internal fun contactSpanEmu(contactBounds: RectEMU, page: RectEMU, side: PageSide): LongRange = when (side) {
    PageSide.LEFT, PageSide.RIGHT ->
        contactBounds.top.coerceIn(page.top, page.bottom)..contactBounds.bottom.coerceIn(page.top, page.bottom)
    PageSide.TOP, PageSide.BOTTOM ->
        contactBounds.left.coerceIn(page.left, page.right)..contactBounds.right.coerceIn(page.left, page.right)
}

/**
 * 한 변의 네온 그리기 기하 (content px).
 *
 * @property core 코어 선 사각형 — 페이지 변에서 용지 바깥쪽으로 코어 굵기만큼.
 * @property glow 빛 띠 사각형 — 코어 바깥에서 빛 폭만큼.
 * @property alongEdgeIsVertical 변이 세로인가(왼쪽 · 오른쪽 변) — 변 방향 그라데이션의 축.
 * @property fadeInStart 변 방향 알파가 0 인 시작 자리(접촉 구간 시작 − 퍼짐). 사각형은 페이지 변 길이로 잘리지만 이 값은 자르지 않는다.
 * @property solidStart 변 방향 알파가 1 이 되는 자리(접촉 구간 시작).
 * @property solidEnd 변 방향 알파가 1 로 끝나는 자리(접촉 구간 끝).
 * @property fadeOutEnd 변 방향 알파가 0 이 되는 자리(접촉 구간 끝 + 퍼짐).
 * @property glowFrom 빛 띠 그라데이션이 시작하는(코어에 붙은) 수직 방향 좌표.
 * @property glowTo 빛 띠 그라데이션이 0 이 되는(바깥 끝) 수직 방향 좌표.
 */
internal data class NeonEdgeRects(
    val core: RectPx,
    val glow: RectPx,
    val alongEdgeIsVertical: Boolean,
    val fadeInStart: Float,
    val solidStart: Float,
    val solidEnd: Float,
    val fadeOutEnd: Float,
    val glowFrom: Float,
    val glowTo: Float
)

/**
 * 막힌 [side] 의 네온 그리기 기하 — 코어는 페이지 변에서 용지 바깥쪽으로 [coreWidthPx], 빛 띠는 그 바깥으로 [glowWidthPx] 다.
 * 변 방향 범위는 접촉 구간 [span] 을 양쪽으로 [spreadPx] 넓힌 뒤 페이지 변 길이로 자른다.
 *
 * 위치는 위치 합성 함수([pageLocalRectToContentPx])로 놓는다. 굵기 · 길이는 이미 content px 로 환산된 값을 받는다(화면 dp 의
 * 배율 역보정은 호출하는 레이어가 화면 길이 환산 권위로 한다).
 *
 * @param pageOriginContentPx 페이지의 content px 원점.
 * @param page 페이지 사각형 (page-local EMU).
 * @param side 막힌 변.
 * @param span 접촉 구간 ([contactSpanEmu], page-local EMU).
 * @param dpi 매체 dpi.
 * @param coreWidthPx 코어 굵기 (content px).
 * @param glowWidthPx 빛 폭 (content px).
 * @param spreadPx 퍼짐 길이 (content px).
 * @return 그리기 기하.
 */
internal fun neonEdgeRects(
    pageOriginContentPx: PointPx,
    page: RectEMU,
    side: PageSide,
    span: LongRange,
    dpi: Float,
    coreWidthPx: Float,
    glowWidthPx: Float,
    spreadPx: Float
): NeonEdgeRects {
    val pagePx = pageLocalRectToContentPx(page, pageOriginContentPx, dpi)
    val vertical = side == PageSide.LEFT || side == PageSide.RIGHT
    val spanPx = pageLocalRectToContentPx(
        if (vertical) RectEMU(page.left, span.first, page.left, span.last) else RectEMU(span.first, page.top, span.last, page.top),
        pageOriginContentPx,
        dpi
    )
    val solidStart = if (vertical) spanPx.top else spanPx.left
    val solidEnd = if (vertical) spanPx.bottom else spanPx.right
    val fadeInStart = solidStart - spreadPx
    val fadeOutEnd = solidEnd + spreadPx
    val alongStart = maxOf(fadeInStart, if (vertical) pagePx.top else pagePx.left)
    val alongEnd = minOf(fadeOutEnd, if (vertical) pagePx.bottom else pagePx.right)
    // 바깥 방향 — 왼쪽 · 위 변은 좌표가 줄어드는 쪽, 오른쪽 · 아래 변은 늘어나는 쪽.
    val edge = when (side) {
        PageSide.LEFT -> pagePx.left
        PageSide.TOP -> pagePx.top
        PageSide.RIGHT -> pagePx.right
        PageSide.BOTTOM -> pagePx.bottom
    }
    val outward = if (side == PageSide.LEFT || side == PageSide.TOP) -1f else 1f
    val coreOuter = edge + outward * coreWidthPx
    val glowOuter = coreOuter + outward * glowWidthPx
    fun band(from: Float, to: Float): RectPx = if (vertical) {
        RectPx(minOf(from, to), alongStart, maxOf(from, to), alongEnd)
    } else {
        RectPx(alongStart, minOf(from, to), alongEnd, maxOf(from, to))
    }
    return NeonEdgeRects(
        core = band(edge, coreOuter),
        glow = band(coreOuter, glowOuter),
        alongEdgeIsVertical = vertical,
        fadeInStart = fadeInStart,
        solidStart = solidStart,
        solidEnd = solidEnd,
        fadeOutEnd = fadeOutEnd,
        glowFrom = coreOuter,
        glowTo = glowOuter
    )
}
