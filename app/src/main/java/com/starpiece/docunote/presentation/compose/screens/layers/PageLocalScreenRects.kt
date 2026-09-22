package com.starpiece.docunote.presentation.compose.screens.layers

import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.RectPx
import com.starpiece.docunote.presentation.rendering.PageViewport

/**
 * page-local EMU 좌표 [rects] 를 content space pixel [RectPx] list 로 변환한다 — 시각 Layer
 * 2 곳([SelectionLayer], [RevealHighlightLayer])이 공유하는 좌표 변환의 단일 소유처(SSoT).
 *
 * [pageViewports] 안에서 [pageId] 와 일치하는 [PageViewport] 를 찾아, 없으면 결과를 빈 list 로
 * 반환한다(page culling — viewport 밖 page 는 표시하지 않는다). 찾으면 [rects] 각각을
 * [PositionCalculator.documentToScreenRect] 로 변환한 뒤 `top`/`bottom` 에
 * [PageViewport.pageTopContentPx] 를 가산해 cumulative content space 좌표로 맞춘다
 * ([RectPx.left]/[RectPx.right] 는 page 내부 좌표이므로 가산 없음).
 *
 * 본 함수를 소유하는 파일을 어느 한쪽 Layer 파일(`SelectionLayer.kt` 등) 안에 두지 않고 전용
 * 파일로 분리한 이유는, 두 Layer 가 공유하는 함수를 한쪽 Layer 파일이 소유하면 의존이
 * 비대칭해지기 때문이다(SRP·SSoT) — `UptimeClock.kt` 와 같은 전용 소형 파일 선례를 따른다.
 *
 * @param pageId [rects] 가 속한 Page 의 식별자.
 * @param rects 변환할 page-local EMU 좌표 사각형 list.
 * @param pageViewports 현재 가시 영역 안 [PageViewport] list. [pageId] 가 본 list 에 없으면
 *   빈 list 를 반환한다.
 * @param positionCalculator [PositionCalculator] 인스턴스 — page-local EMU 를 content space
 *   pixel 로 변환하는 SSoT (`documentToScreenRect`).
 * @return 변환된 [RectPx] list. [pageId] 가 [pageViewports] 에 없으면 빈 list.
 *
 * @see SelectionLayer
 * @see RevealHighlightLayer
 * @see PositionCalculator.documentToScreenRect
 */
internal fun computePageLocalScreenRects(
    pageId: PageId,
    rects: List<RectEMU>,
    pageViewports: List<PageViewport>,
    positionCalculator: PositionCalculator
): List<RectPx> {
    val pageViewport = pageViewports.firstOrNull { it.page.id == pageId } ?: return emptyList()

    return rects.map { rect ->
        val screenRect = positionCalculator.documentToScreenRect(rect)
        RectPx(
            left = screenRect.left,
            top = screenRect.top + pageViewport.pageTopContentPx,
            right = screenRect.right,
            bottom = screenRect.bottom + pageViewport.pageTopContentPx
        )
    }
}
