package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.presentation.image.cache.ImageBitmapCache
import com.starpiece.docunote.presentation.layout.PaintPool

/**
 * [RenderingPipeline] 의 표준 구현체.
 *
 * # 책임 (Renderer spec v0.1 §11.1)
 *
 * 본 클래스는 [RenderingPipeline] 의 4 메서드 ([renderPage] / [renderDocument] /
 * [renderViewport] / [invalidateAllCaches]) 를 구현하는 표준 진입점이다. 한 [Page] 의
 * 합성 (Background → TextFlow → overlays) 은 본 클래스가 직접 수행하지 않고
 * [PageRenderer] 로 위임한다 — 책임 분리 (Renderer spec v0.1 §11.1 / §11.2).
 *
 * # 매체 무관 단일 진입점
 *
 * 매체 차이 (Editor / Thumbnail / PDF) 는 [RenderMediaContext] 만으로 표현된다.
 * 호출자 (ViewModel / [com.starpiece.docunote.domain.export.PdfExporter] /
 * [com.starpiece.docunote.presentation.library.thumbnail.CanvasThumbnailGenerator]) 는
 * 본 클래스를 동일하게 호출하며, DPI / 색상 공간 / target context 차이는 mediaContext 가
 * 강제한다. 캔버스 좌표 변환 트릭 사용 안 함 (Renderer spec v0.1 §3.2) — 이는 본 클래스
 * **내부**에서 EMU→px 변환을 `canvas.scale` 로 대체하지 않는다는 뜻이다(변환은 항상
 * [DefaultPageRenderer] 의 스칼라 산식으로 수행). 호출자가 좌표 계약(위 "좌표 계약" 절 —
 * 좌표계 정렬은 호출자 책임)에 따라 페이지 원점을 옮기거나(위 `renderViewport` 의 page
 * advance translate) 표면 전체를 맞춰 넣는(예: [com.starpiece.docunote.presentation.library.thumbnail.CanvasThumbnailGenerator.renderToCanvas]
 * 의 표면-정합 `translate`/`scale`, Editor 의 viewport `graphicsLayer`) **호출자 층위**의
 * canvas 변환은 이 금지의 대상이 아니다 — 파이프라인은 그 변환이 이미 적용된 [Canvas] 를
 * 그대로 소비할 뿐이다.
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
 * # invalidateAllCaches — 캐시 참조 직접 주입
 *
 * [invalidateAllCaches] 는 constructor injection 으로 주입된 [PaintPool] /
 * [ImageBitmapCache] 의 캐시를 무효화한다. 캐시 참조가 null 이면 해당 캐시 clear 를
 * skip 한다 — 격리된 일회용 스택 (ThumbnailRenderingStackFactory /
 * PdfRenderingStackFactory) 에서는 캐시 무효화가 불필요하므로 null 전달이 자연스럽다.
 *
 * @property pageRenderer 한 [Page] 의 합성을 위임하는 [PageRenderer] 구현체.
 * @property paintPool [PaintPool] 캐시 참조. null 이면 [invalidateAllCaches] 시 skip.
 * @property imageBitmapCache [ImageBitmapCache] 참조. null 이면 [invalidateAllCaches] 시 skip.
 *
 * @see RenderingPipeline
 * @see PageRenderer
 * @see DefaultPageRenderer
 * @see RenderMediaContext
 */
class RenderingPipelineImpl(
    private val pageRenderer: PageRenderer,
    private val paintPool: PaintPool? = null,
    private val imageBitmapCache: ImageBitmapCache? = null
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
        mediaContext: RenderMediaContext,
        skipElementIds: Set<ElementId>
    ) {
        // 각 PageViewport.pageLocalClip 을 RenderMediaContext.clipBounds 로 page 별
        // override — sub-renderer 가 자기 bounds 교차만 그리도록 위임.
        // pageLocalClip = null 이면 mediaContext 원본 clipBounds 가 그대로 보존된다.
        //
        // 각 page 별로 Canvas.save / Canvas.translate / Canvas.restore 사용 — multi-page
        // vertical advance 의 SSoT 위임 (PageViewport.pageTopContentPx). page A 의 translate
        // 가 page B 에 누적되지 않도록 save / restore 로 transform 격리한다.
        //
        // skipElementIds 는 Screen 매체 전용 — renderPage / renderDocument (PDF / Thumbnail)
        // 경로는 본 인자를 미전달하므로 매체 무관성이 보존된다 (default emptySet).
        viewportPages.forEach { viewport ->
            canvas.save()
            canvas.translate(0f, viewport.pageTopContentPx)
            val pageMediaContext = mediaContext.copy(clipBounds = viewport.pageLocalClip)
            pageRenderer.render(canvas, document, viewport.page, pageMediaContext, skipElementIds)
            canvas.restore()
        }
    }

    override fun invalidateAllCaches() {
        // PaintPool.clearCache() — Typeface LRU + FontMetric LRU 전체 무효화.
        paintPool?.clearCache()
        // ImageBitmapCache.clear() — referenceKey → Bitmap LRU 전체 무효화.
        imageBitmapCache?.clear()
    }
}
