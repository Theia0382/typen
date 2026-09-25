package com.starpiece.docunote.presentation.rendering

import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.layout.model.PointPx

/**
 * 가시 영역 안 한 [Page] 의 렌더 명세 — [Page] 와 cumulative content space 의 page 원점.
 *
 * # 의미 (cumulative content space 의 page 원점)
 *
 * - [page]: 그릴 [Page] (PermanentPage / EphemeralPage sealed type 모두).
 * - [pageOriginContentPx]: 본 [page] 의 좌상단이 cumulative content space (모든 page 의 누적
 *   height 가 이루는 단일 vertical column) 안에서 차지하는 좌상단 좌표 (px, dpi 기준, [PointPx]).
 *   x 는 문서 최대 폭 중심축 정렬(`(W − w)/2`, W = 문서 최대 폭, w = 본 page 폭), y 는 앞선 page
 *   들의 누적 height 다. [com.starpiece.docunote.presentation.rendering.RenderingPipelineImpl.renderViewport]
 *   의 page-by-page translate 의 SSoT — 각 page 별로 `canvas.translate(o.x, o.y)` 호출하여
 *   page A 의 translate 가 page B 에 누적되지 않도록 `canvas.save()` / `canvas.restore()` 로
 *   격리한다.
 *
 * # 좌표 계약 (content cumulative space)
 *
 * - [pageOriginContentPx] 의 좌표계는 cumulative content space (모든 page 의 누적 layout 의
 *   (0, 0) = 문서 최대 폭 중심축 위 첫 page 의 좌상단) 이다 — 가로는 최대 폭 page 의 원점 x 가 0,
 *   세로는 multi-page 격자 (페이지 간 vertical advance) 의 page top.
 *
 * # 도메인 명명 — `PageViewport`
 *
 * 약식 식별자 (`PV`, `Viewport`) 사용 금지.
 *
 * @property page 그릴 [Page] (PermanentPage / EphemeralPage).
 * @property pageOriginContentPx cumulative content space 안에서 본 [page] 의 좌상단 좌표
 *   (px, dpi 기준, [PointPx]). [RenderingPipelineImpl.renderViewport] 의
 *   `canvas.translate(o.x, o.y)` 의 SSoT.
 *
 * @see com.starpiece.docunote.presentation.rendering.RenderingPipeline.renderViewport
 * @see com.starpiece.docunote.presentation.rendering.ViewportCalculator
 * @see com.starpiece.docunote.presentation.rendering.ViewportCalculator.computeCumulativeContentHeightPx
 */
data class PageViewport(
    val page: Page,
    val pageOriginContentPx: PointPx
)
