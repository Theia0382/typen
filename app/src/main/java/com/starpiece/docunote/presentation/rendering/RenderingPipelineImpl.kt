package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Page

/**
 * [RenderingPipeline] 의 표준 구현체 (DOCUNOTE-157 Stage 4).
 *
 * # 책임 (Renderer spec v0.1 §11.1)
 *
 * 본 클래스는 [RenderingPipeline] 의 4 메서드 ([renderPage] / [renderDocument] /
 * [renderViewport] / [invalidateAllCaches]) 를 구현하는 표준 진입점이다. 한 [Page] 의
 * 합성 (Background → TextFlow → overlays) 은 본 클래스가 직접 수행하지 않고
 * [PageRenderer] 로 위임한다 — 책임 분리 (Renderer spec v0.1 §11.1 / §11.2).
 *
 * # 매체 무관 단일 진입점 (UDQ-1 정합)
 *
 * 매체 차이 (Editor / Thumbnail / PDF) 는 [RenderMediaContext] 만으로 표현된다.
 * 호출자 (ViewModel / [com.starpiece.docunote.domain.export.PdfExporter] /
 * [com.starpiece.docunote.presentation.library.thumbnail.CanvasThumbnailGenerator]) 는
 * 본 클래스를 동일하게 호출하며, DPI / 색상 공간 / target context 차이는 mediaContext 가
 * 강제한다. 캔버스 좌표 변환 트릭 사용 안 함 (Renderer spec v0.1 §3.2).
 *
 * # Page sealed match — [PageRenderer] 책임
 *
 * `PermanentPage` / `EphemeralPage` sealed match 후 각 분기의 합성 정책은 [PageRenderer]
 * 가 담당한다. 본 클래스는 Page 의 종류를 직접 알지 않고 단순 위임만 수행한다 (책임 분리
 * — Renderer spec v0.1 §11.2).
 *
 * # 좌표 계약
 *
 * 본 클래스의 메서드들은 호출자가 [Canvas] 좌표계를 다음과 같이 정렬한 상태를 가정한다:
 *
 * - [renderPage]: page-local origin 으로 정렬 (페이지 좌상단 = (0, 0)).
 * - [renderDocument]: 매체별 setup ([onPageBegin]) 이 매 페이지마다 새 Canvas 를 반환하므로,
 *   본 메서드는 각 Canvas 가 page-local origin 으로 정렬된다고 가정한다.
 * - [renderViewport]: 호출자가 multi-page 격자 변환 (페이지 간 vertical advance) 을
 *   미리 적용한 상태. 본 메서드는 가시 페이지 list 를 순회하며 [PageRenderer.render]
 *   를 위임 호출한다.
 *
 * # invalidateAllCaches no-op 정책 (Stage 4 영역)
 *
 * 본 Stage 4 에서는 [invalidateAllCaches] 를 no-op 으로 둔다. PaintPool / TypefaceCache /
 * BitmapCache 의 실제 무효화 wire 는 Stage 7 (Cache 인프라 보존 정합 영역) 에서 추가된다.
 *
 * @property pageRenderer 한 [Page] 의 합성을 위임하는 [PageRenderer] 구현체.
 *
 * @see RenderingPipeline
 * @see PageRenderer
 * @see DefaultPageRenderer
 * @see RenderMediaContext
 */
class RenderingPipelineImpl(
    private val pageRenderer: PageRenderer
) : RenderingPipeline {

    override fun renderPage(
        canvas: Canvas,
        document: Document,
        page: Page,
        mediaContext: RenderMediaContext
    ) {
        pageRenderer.render(canvas, document, page, mediaContext)
    }

    override fun renderDocument(
        document: Document,
        mediaContext: RenderMediaContext,
        onPageBegin: (page: Page, pageIndex: Int) -> Canvas,
        onPageEnd: (page: Page, pageIndex: Int) -> Unit
    ) {
        document.pages.forEachIndexed { pageIndex, page ->
            val canvas = onPageBegin(page, pageIndex)
            pageRenderer.render(canvas, document, page, mediaContext)
            onPageEnd(page, pageIndex)
        }
    }

    override fun renderViewport(
        canvas: Canvas,
        document: Document,
        viewportPages: List<PageViewport>,
        mediaContext: RenderMediaContext
    ) {
        // DOCUNOTE-158 Iteration 2 Stage 1 (UDQ_ITER2-5 = D 사전 적용 / Renderer spec v0.2):
        //   각 [PageViewport.pageLocalClip] 을 [RenderMediaContext.clipBounds] 로 page 별
        //   override — sub-renderer 가 자기 bounds ∩ clipBounds 만 그리도록 위임.
        //   pageLocalClip = null 이면 mediaContext 원본 clipBounds 가 그대로 보존된다 (단순 path).
        //
        // DOCUNOTE-158 Iteration 3 Stage 1 (D_ITER3-2 = A — Renderer spec v0.3):
        //   각 page 별로 [Canvas.save] / [Canvas.translate] / [Canvas.restore] 사용 — multi-page
        //   vertical advance 의 SSoT 위임 ([PageViewport.pageTopContentPx]). page A 의 translate
        //   가 page B 에 누적되지 않도록 save / restore 로 transform 격리한다. R2 회귀 복구 —
        //   첫 page 위에 둘째 page overdraw 방지.
        viewportPages.forEach { viewport ->
            canvas.save()
            canvas.translate(0f, viewport.pageTopContentPx)
            val pageMediaContext = mediaContext.copy(clipBounds = viewport.pageLocalClip)
            pageRenderer.render(canvas, document, viewport.page, pageMediaContext)
            canvas.restore()
        }
    }

    override fun invalidateAllCaches() {
        // DOCUNOTE-157 Stage 4: PaintPool / TypefaceCache / BitmapCache 무효화 본문은
        // Stage 7 (Cache 인프라 보존 정합 영역) 에서 wire. 본 Stage 는 stub no-op 으로
        // [RenderingPipeline] 계약만 만족시킨다.
    }
}
