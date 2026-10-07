package com.starpiece.docunote.presentation.compose.screens.layers

import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.RectPx
import com.starpiece.docunote.presentation.rendering.PageViewport

/**
 * page-local EMU 좌표 [rects] 를 content space pixel [RectPx] list 로 변환한다 — [SelectionLayer]
 * 의 텍스트 선택 rect, [ComposingUnderlineLayer] 의 조합 구간 rect(둘 다
 * [computeSelectionScreenRects] 경유), [CursorLayer] 의 caret rect 가 공유하는 page-local → content
 * 좌표 변환의 단일 소유처(SSoT). 세 Layer 본문에는 page 원점 가산이 없다.
 *
 * [pageViewports] 안에서 [pageId] 와 일치하는 [PageViewport] 를 찾아, 없으면 결과를 빈 list 로
 * 반환한다(page culling — viewport 밖 page 는 표시하지 않는다). 찾으면 [rects] 각각을
 * [PositionCalculator.documentToScreenRect] 로 변환한 뒤 [PageViewport.pageOriginContentPx] 를
 * 네 변에 가산([RectPx.offset]) 해 cumulative content space 좌표로 맞춘다 — 원점은 주축 누적 ·
 * 교차축 중심축 정렬이고(page 내부 좌표인 네 변이 모두 그만큼 이동), 축 사상은 원점 산출점의 몫이다.
 *
 * [PositionCalculator.documentToScreenRect] 가 음수 EMU 를 `IllegalArgumentException` 으로 거부하므로
 * [rects] 는 page 안(음수가 아닌 page-local EMU)에 머무는 좌표여야 한다 — 텍스트 선택 · 조합 구간
 * rect 와 caret rect 는 늘 그렇다.
 * owner page 밖으로 돌출할 수 있는 element 표시 기하를 그리는 되돌림 강조([RevealHighlightLayer])는
 * 이 함수를 쓰지 않고 같은 산식([com.starpiece.docunote.domain.layout.CoordinateSystem.emuToPixel])을
 * [buildRevealDrawItems] 에서 직접 쓴다.
 *
 * 본 함수를 `SelectionLayer.kt` 안이 아니라 전용 파일에 두는 것은 draw 책임과 분리된 순수 좌표
 * 변환이기 때문이다(SRP — `PageLocalScreenRectsTest` 가 Compose 없이 독립 검증한다). `UptimeClock.kt`
 * 와 같은 전용 소형 파일 선례를 따른다.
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
 * @see CursorLayer
 * @see PositionCalculator.documentToScreenRect
 */
internal fun computePageLocalScreenRects(
    pageId: PageId,
    rects: List<RectEMU>,
    pageViewports: List<PageViewport>,
    positionCalculator: PositionCalculator
): List<RectPx> {
    val pageViewport = pageViewports.firstOrNull { it.page.id == pageId } ?: return emptyList()
    val origin = pageViewport.pageOriginContentPx

    return rects.map { rect ->
        positionCalculator.documentToScreenRect(rect).offset(origin.x, origin.y)
    }
}
