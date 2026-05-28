package com.starpiece.docunote.presentation.rendering

import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.layout.model.RectEMU

/**
 * 가시 영역 안 한 [Page] 의 렌더 명세 — [Page] 와 그 [Page] 의 page-local viewport clip rect +
 * cumulative content space 의 page top Y.
 *
 * # 의미 (page-local 좌표계 정합 + cumulative content space 의 page top Y)
 *
 * - [page]: 그릴 [Page] (PermanentPage / EphemeralPage sealed type 모두).
 * - [pageLocalClip]: [Page] 좌상단 = (0, 0) 기준 EMU 좌표계의 viewport clip rect.
 *   - `null` 이면 [Page] 전체 그리기 (clip 미적용).
 *   - `non-null` 이면 sub-renderer 가 자기 bounds 와 [pageLocalClip] 의 교차하지 않는 element 는
 *     skip (page-local culling 정합).
 * - [pageTopContentPx]: 본 [page] 의 좌상단이 cumulative content space (모든 page 의 누적 height
 *   가 이루는 단일 vertical column) 안에서 차지하는 top Y 좌표 (px, dpi 기준, [Float]).
 *   [com.starpiece.docunote.presentation.rendering.RenderingPipelineImpl.renderViewport] 의
 *   page-by-page translate 의 SSoT — 각 page 별로 `canvas.translate(0f, pageTopContentPx)` 호출
 *   하여 page A 의 translate 가 page B 에 누적되지 않도록 `canvas.save()` / `canvas.restore()`
 *   로 격리한다.
 *
 * # 좌표 계약 (page-local origin + content cumulative space)
 *
 * - [pageLocalClip] 의 좌표계는 항상 page-local origin (페이지 좌상단 = (0, 0)) 이다 — page
 *   별 독립.
 * - [pageTopContentPx] 의 좌표계는 cumulative content space (모든 page 의 누적 layout 의 (0, 0)
 *   = 첫 page 의 좌상단) 이다 — multi-page 격자 (페이지 간 vertical advance) 의 page top.
 *
 * # 도메인 명명 — `PageViewport`
 *
 * 약식 식별자 (`PV`, `Viewport`) 사용 금지.
 *
 * @property page 그릴 [Page] (PermanentPage / EphemeralPage).
 * @property pageLocalClip [Page] 좌상단 = (0, 0) 기준 EMU 좌표계의 viewport clip rect. null
 *   이면 Page 전체 그리기 (clip 미적용).
 * @property pageTopContentPx cumulative content space 안에서 본 [page] 의 좌상단 top Y
 *   좌표 (px, dpi 기준, [Float]). [RenderingPipelineImpl.renderViewport] 의
 *   `canvas.translate(0f, pageTopContentPx)` 의 SSoT.
 *
 * @see com.starpiece.docunote.presentation.rendering.RenderingPipeline.renderViewport
 * @see com.starpiece.docunote.presentation.rendering.ViewportCalculator
 * @see com.starpiece.docunote.presentation.rendering.ViewportCalculator.computeCumulativeContentHeightPx
 */
data class PageViewport(
    val page: Page,
    val pageLocalClip: RectEMU?,
    val pageTopContentPx: Float
)
