package com.starpiece.docunote.presentation.compose.screens.layers

import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.RectPx
import com.starpiece.docunote.presentation.layout.pageLocalRectToContentPx
import com.starpiece.docunote.presentation.rendering.PageViewport

/**
 * page-local EMU 좌표 [rects] 를 content space pixel [RectPx] list 로 변환한다 — [SelectionLayer]
 * 의 텍스트 선택 rect, [ComposingUnderlineLayer] 의 조합 구간 rect(둘 다
 * [computeSelectionContentRects] 경유), [CursorLayer] 의 caret rect 가 공유하는 진입점이다. 세 Layer
 * 본문에는 page 원점 가산이 없다.
 *
 * [pageViewports] 안에서 [pageId] 와 일치하는 [PageViewport] 를 찾아, 없으면 결과를 빈 list 로
 * 반환한다(page culling — viewport 밖 page 는 표시하지 않는다). 찾으면 [rects] 각각을 위치 계산
 * 권위 [pageLocalRectToContentPx] 로 그 page 의 [PageViewport.pageOriginContentPx] 위에 놓는다 —
 * 원점은 주축 누적 · 교차축 중심축 정렬이고, 축 사상은 원점 산출점의 몫이다.
 *
 * 본 함수를 `SelectionLayer.kt` 안이 아니라 전용 파일에 두는 것은 draw 책임과 분리된 순수 좌표
 * 변환이기 때문이다(SRP — `PageLocalContentRectsTest` 가 Compose 없이 독립 검증한다). `UptimeClock.kt`
 * 와 같은 전용 소형 파일 선례를 따른다.
 *
 * @param pageId [rects] 가 속한 Page 의 식별자.
 * @param rects 변환할 page-local EMU 좌표 사각형 list.
 * @param pageViewports 현재 가시 영역 안 [PageViewport] list. [pageId] 가 본 list 에 없으면
 *   빈 list 를 반환한다.
 * @param dpi 매체 래스터 DPI — 원점을 낸 콘텐츠 캔버스의 dpi 와 같은 값.
 * @return 변환된 [RectPx] list. [pageId] 가 [pageViewports] 에 없으면 빈 list.
 *
 * @see SelectionLayer
 * @see CursorLayer
 * @see pageLocalRectToContentPx
 */
internal fun computePageLocalContentRects(
    pageId: PageId,
    rects: List<RectEMU>,
    pageViewports: List<PageViewport>,
    dpi: Float
): List<RectPx> {
    val pageViewport = pageViewports.firstOrNull { it.page.id == pageId } ?: return emptyList()
    val origin = pageViewport.pageOriginContentPx

    return rects.map { rect -> pageLocalRectToContentPx(rect, origin, dpi) }
}
