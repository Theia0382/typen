package com.starpiece.docunote.presentation.rendering

import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.layout.model.RectEMU

/**
 * 가시 영역 안 한 [Page] 의 렌더 명세 — [Page] 와 그 [Page] 의 page-local viewport clip rect
 * 결합 (DOCUNOTE-158 Iteration 2 Stage 1).
 *
 * # 도입 배경 (Renderer spec v0.2 — UDQ_ITER2-5 = D 사전 적용)
 *
 * Iteration 2 사전 결정 UDQ_ITER2-5 = D 정합 — `RenderingPipeline.renderViewport` 의 인자
 * 시그니처가 v0.1 의 `viewportPages: List<Page>` 에서 v0.2 의 `viewportPages: List<PageViewport>`
 * 로 격상되었다. 이 격상은 ViewportManager (Stage 2 영역) 가 가시 page 별로 page-local clip
 * rect 를 산출하여 sub-renderer 에게 culling 정밀도를 위임할 수 있도록 한다.
 *
 * # 의미 (page-local 좌표계 정합)
 *
 * - [page]: 그릴 [Page] (PermanentPage / EphemeralPage sealed type 모두).
 * - [pageLocalClip]: [Page] 좌상단 = (0, 0) 기준 EMU 좌표계의 viewport clip rect.
 *   - `null` 이면 [Page] 전체 그리기 (clip 미적용).
 *   - `non-null` 이면 sub-renderer 가 자기 bounds 와 [pageLocalClip] 의 교차하지 않는 element 는
 *     skip (page-local culling 정합).
 *
 * # 좌표 계약 (page-local origin)
 *
 * [pageLocalClip] 의 좌표계는 항상 page-local origin (페이지 좌상단 = (0, 0)) 이다.
 * Multi-page 격자 (페이지 간 vertical advance) 의 viewport clip 은 호출자가 본 데이터
 * 클래스를 page 별로 분리하여 산출한다 — 본 데이터 클래스는 page-local 만 표현한다.
 *
 * # Stage 1 정책 (단순 path)
 *
 * Stage 1 의 [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 는 가시성
 * 산출 결선이 아직 없으므로 `viewportPages = document.pages.map { PageViewport(it, null) }`
 * 단순 path 만 사용한다 — Stage 2 에서 ViewportManager.getPageViewports 결선 후 가시 page
 * 만 + page-local clip 산출한다.
 *
 * # 도메인 명명 — `PageViewport`
 *
 * 약식 식별자 (`PV`, `Viewport`) 사용 금지. Renderer spec v0.2 의 도메인 명명 강제.
 *
 * @property page 그릴 [Page] (PermanentPage / EphemeralPage).
 * @property pageLocalClip [Page] 좌상단 = (0, 0) 기준 EMU 좌표계의 viewport clip rect. null
 *   이면 Page 전체 그리기 (clip 미적용).
 *
 * @see RenderingPipeline.renderViewport
 * @see com.starpiece.docunote.presentation.rendering.ViewportManager
 */
data class PageViewport(
    val page: Page,
    val pageLocalClip: RectEMU?
)
