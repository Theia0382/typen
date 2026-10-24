package com.starpiece.docunote.presentation.rendering

import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.layout.model.PointPx

/**
 * 가시 영역 안 한 [Page] 의 렌더 명세 — [Page] 와 cumulative content space 의 page 원점.
 *
 * # 의미 (cumulative content space 의 page 원점)
 *
 * - [page]: 그릴 [Page] (PermanentPage / EphemeralPage sealed type 모두).
 * - [pageOriginContentPx]: 본 [page] 의 좌상단이 cumulative content space (모든 page 가 페이지 배열
 *   축을 따라 이어진 단일 열 — 상하는 세로, 좌우는 가로) 안에서 차지하는 좌상단 좌표 (px, dpi 기준,
 *   [PointPx]). 주축 성분은 앞선 page 들의 주축 길이와 그 사이 간격([PageGap.contentPx])의 누적, 교차축 성분은 문서 교차축 최대 길이
 *   중심축 정렬(`(M − m)/2`, M = 문서 교차축 최대 길이, m = 본 page 교차축 길이)이다 — 상하는
 *   x = `(W − w)/2` · y = 높이와 간격의 누적, 좌우는 x = 폭과 간격의 누적 · y = `(H − h)/2`. [com.starpiece.docunote.presentation.rendering.RenderingPipelineImpl.renderViewport]
 *   의 page-by-page translate 의 SSoT — 각 page 별로 `canvas.translate(o.x, o.y)` 호출하여
 *   page A 의 translate 가 page B 에 누적되지 않도록 `canvas.save()` / `canvas.restore()` 로
 *   격리한다.
 *
 * # 좌표 계약 (content cumulative space)
 *
 * - [pageOriginContentPx] 의 좌표계는 cumulative content space (모든 page 의 누적 layout 의
 *   (0, 0) = 주축 시작 · 교차축 최대 page 의 교차축 시작) 이다 — 교차축은 교차축 최대 page 의 원점
 *   성분이 0, 주축은 multi-page 격자 (페이지 간 주축 advance — page 주축 길이 + 간격) 의 page 시작.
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
