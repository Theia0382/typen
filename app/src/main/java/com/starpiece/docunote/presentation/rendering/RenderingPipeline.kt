package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.Page

/**
 * Renderer Pipeline public API.
 *
 * # 책임 (Renderer spec v0.1 §11.1)
 *
 * ViewModel / [com.starpiece.docunote.domain.export.PdfExporter] /
 * [com.starpiece.docunote.presentation.library.thumbnail.CanvasThumbnailGenerator] 가
 * 호출하는 매체 무관 단일 진입점이다. 본 interface 는 다음을 책임진다:
 *
 * - 단일 [Page] 렌더링 ([renderPage]) — `PermanentPage` / `EphemeralPage` 분기 결정
 * - 전체 [Document] 의 평탄 페이지 sequence 순회 ([renderDocument]) — PDF Export 등 전체 출력 매체
 * - 가시 영역 (viewport) 안 페이지만 렌더링 ([renderViewport]) — Screen 매체 최적화 진입점
 * - Paint pool / Typeface cache / Bitmap cache 무효화 ([invalidateAllCaches]) — DPI / 폰트 변경 시
 *
 * 본 interface 는 다음을 명시적으로 책임지지 않는다 (책임 분리):
 *
 * - 좌표 변환 (EMU ↔ pixel) — [com.starpiece.docunote.domain.layout.CoordinateSystem] 책임
 * - Page 격자 합성 단일 위임 — [PageRenderer] 책임 (내부 위임 interface)
 * - Sub-renderer 책임 — [TextRenderer] / [StrokeRenderer] / [ShapeRenderer] /
 *   [ImageRenderer] / [BackgroundRenderer] 책임
 * - 줄 바꿈 / 페이지 분리 — [com.starpiece.docunote.domain.layout.LayoutEngine] 책임
 *
 * # 합성 순서 (Renderer spec v0.1 §11.1)
 *
 * [renderPage] 는 `PermanentPage` / `EphemeralPage` 분기 후 다음 결정론적 합성 순서를 강제한다:
 *
 * 1. **Background** — 페이지 배경 ([BackgroundRenderer])
 * 2. **TextFlow** — paragraphs 시퀀스 ([TextRenderer]) + page-local viewport 안 paragraph 만
 * 3. **Overlays** — `PermanentPage.overlays` zOrder ascending 순서로 ([StrokeRenderer] /
 *    [ShapeRenderer] / [ImageRenderer]). `EphemeralPage` 는 overlays 0 (I-EP1) 이므로 본 단계는 skip.
 *
 * # 매체 무관 단일 진입점
 *
 * 매체 차이 (Editor / Thumbnail / PDF) 는 [RenderMediaContext] 만으로 표현된다. 호출자는
 * 본 interface 를 동일하게 호출하며, DPI / 색상 공간 / target context 차이는 mediaContext 가
 * 강제한다.
 *
 * 본 interface 의 표준 구현은 [RenderingPipelineImpl] 이다.
 *
 * # 도메인 명명 — `RenderingPipeline`
 *
 * 약식 식별자 (`RP`, `Pipeline`) 사용 금지. Renderer spec v0.1 §11.1 의 도메인 명명 강제.
 *
 * @see PageRenderer
 * @see RenderMediaContext
 * @see TextRenderer
 * @see StrokeRenderer
 * @see ShapeRenderer
 * @see ImageRenderer
 * @see BackgroundRenderer
 * @see RenderingPipelineImpl
 */
interface RenderingPipeline {

    /**
     * 단일 [Page] 를 매체에 그린다.
     *
     * `PermanentPage` / `EphemeralPage` 분기는 본 함수 안에서 sealed match 한다. 매체 차이는
     * [mediaContext] 만으로 표현된다 (DPI / 색상 공간 / target context).
     *
     * # 합성 순서 (결정론)
     *
     * 1. Background — [BackgroundRenderer]
     * 2. TextFlow — [TextRenderer] (paragraphs 시퀀스, page-local viewport 안만)
     * 3. Overlays — `PermanentPage.overlays` zOrder ascending. `EphemeralPage` 는 skip (I-EP1).
     *
     * # 좌표 계약
     *
     * 호출자는 본 메서드 호출 전 [canvas] 의 좌표계를 페이지 좌상단 (page-local origin) 으로
     * 정렬해 두어야 한다. 본 메서드는 page-local 좌표계 안에서만 그린다 — multi-page 격자
     * (페이지 간 vertical advance) 는 호출자 책임이다.
     *
     * @param canvas 렌더링 대상 [Canvas]. 호출자가 page-local origin 으로 정렬한 상태.
     * @param document 렌더링 대상 [Document] (텍스트 / overlays 모두 본 인스턴스에서 derive).
     * @param page 렌더링할 [Page] (PermanentPage / EphemeralPage sealed type).
     * @param mediaContext 매체별 DPI / 색상 공간 / target context.
     */
    fun renderPage(
        canvas: Canvas,
        document: Document,
        page: Page,
        mediaContext: RenderMediaContext
    )

    /**
     * [Document] 의 모든 페이지를 순서대로 그린다.
     *
     * PDF Export 등 전체 출력 매체에서 호출된다. `Document.pages` 의 평탄 sequence
     * (PermanentPage + EphemeralPage 순서대로) 를 그대로 순회하며, 각 페이지는 [renderPage]
     * 와 동일한 합성 순서로 그려진다.
     *
     * # 매체별 setup / teardown 위임
     *
     * 매체별 페이지 setup / teardown 은 호출자가 [onPageBegin] / [onPageEnd] 콜백으로 제공한다.
     * 본 interface 는 매체 (PDF / Bitmap / 화면) 와 무관하게 동작한다.
     *
     * - **PDF**: [onPageBegin] 에서 `PdfDocument.startPage()` 호출 후 [Canvas] 반환,
     *   [onPageEnd] 에서 `PdfDocument.finishPage()` 호출.
     * - **Bitmap**: [onPageBegin] 에서 매 페이지 별도 Bitmap 생성 후 그 Canvas 반환,
     *   [onPageEnd] 에서 Bitmap encode / 저장.
     * - **화면**: 일반적으로 [renderViewport] 가 더 적절. 전체 페이지 강제 출력이 필요한
     *   경우에만 본 메서드를 사용.
     *
     * @param document 렌더링 대상 [Document].
     * @param mediaContext 매체별 DPI / 색상 공간 / target context.
     * @param onPageBegin 매 페이지 그리기 직전 호출. 매체별 setup 수행 후 그릴 [Canvas] 반환.
     * @param onPageEnd 매 페이지 그리기 직후 호출. 매체별 teardown 수행.
     */
    fun renderDocument(
        document: Document,
        mediaContext: RenderMediaContext,
        onPageBegin: (page: Page, pageIndex: Int) -> Canvas,
        onPageEnd: (page: Page, pageIndex: Int) -> Unit
    )

    /**
     * 가시 영역 (viewport) 안 페이지만 그린다.
     *
     * Screen 매체 최적화 진입점이다. [viewportPages] 는 ViewModel / Compose 가 scroll state
     * 로부터 산출한 가시 [PageViewport] list 다 — 본 interface 는 가시성 산출을 책임지지
     * 않는다.
     *
     * 각 [PageViewport] 는 [Page] 와 그 [Page] 의 page-local viewport clip rect 를 결합한다.
     *
     * # 좌표 계약
     *
     * 호출자는 [canvas] 에 multi-page 격자 변환 (페이지 간 vertical advance) 을 미리 적용해
     * 두어야 한다. 본 메서드는 가시 [PageViewport] 별로 [renderPage] 와 동일한 page-local
     * 합성 순서를 적용한다 — [PageViewport.pageLocalClip] 은 page 별 [RenderMediaContext]
     * 의 [RenderMediaContext.clipBounds] 로 override 되어 전달되지만, 현재 [PageRenderer]
     * 표준 구현([DefaultPageRenderer])은 이 필드를 읽지 않고 contentArea 단독 clip 만
     * 적용한다 — pageLocalClip 자체는 필드 threading 만 되어 있을 뿐 clip 산출에 관여하지
     * 않는다(dirtyRect culling 과는 무관한 별개 필드).
     *
     * @param canvas 렌더링 대상 [Canvas]. 호출자가 multi-page 격자 변환 적용 상태.
     * @param document 렌더링 대상 [Document].
     * @param viewportPages 가시 영역 안 [PageViewport] 리스트 (`Document.pages` 의 부분 집합 +
     *   각 page-local clip rect 결합).
     * @param mediaContext 매체별 DPI / 색상 공간 / target context. [PageViewport.pageLocalClip]
     *   은 본 mediaContext 의 [RenderMediaContext.clipBounds] 로 page 별 override 되어 전달만
     *   된다(위 clipBounds 정책 참조).
     * @param skipElementIds committed overlays 중 본 set 에 포함된 [ElementId] 는 합성에서
     *   skip 한다. 조작 중인 element 의 본체를 Editor 가 ephemeral 소스로 직접 그리는 동안
     *   committed document 의 동일 element 를 이중 렌더하지 않기 위한 Screen 매체 전용 인자다.
     *   기본값 `emptySet()` 이면 모든 overlay 를 그린다 — [renderPage] / [renderDocument]
     *   (PDF / Thumbnail) 경로는 본 인자를 미전달하여 매체 무관성을 보존한다.
     */
    fun renderViewport(
        canvas: Canvas,
        document: Document,
        viewportPages: List<PageViewport>,
        mediaContext: RenderMediaContext,
        skipElementIds: Set<ElementId> = emptySet()
    )

    /**
     * Paint pool / Typeface cache / Bitmap cache 전체를 무효화한다.
     *
     * DPI / 폰트 / 색상 공간 등 매체 파라미터가 변경된 경우 호출한다. 본 메서드는 캐시만
     * 비우며, 다음 [renderPage] / [renderDocument] / [renderViewport] 호출 시 lazy 재생성
     * 된다.
     *
     * # 호출 시점
     *
     * - DPI 변경 (예: 디스플레이 변경, PDF Export 진입)
     * - Typeface 변경 (예: 사용자 폰트 추가, FontResolver 재초기화)
     * - 색상 공간 변경 (예: WIDE_GAMUT ↔ SRGB 전환)
     * - 메모리 압박 시 명시적 cleanup
     */
    fun invalidateAllCaches()
}
