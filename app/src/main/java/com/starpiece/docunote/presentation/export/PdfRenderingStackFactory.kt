package com.starpiece.docunote.presentation.export

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer
import com.starpiece.docunote.presentation.image.cache.ImageBitmapCache
import com.starpiece.docunote.presentation.layout.AndroidLineBreaker
import com.starpiece.docunote.presentation.layout.AndroidTextMeasurement
import com.starpiece.docunote.presentation.layout.FontResolver
import com.starpiece.docunote.presentation.layout.PaintPool
// 본 팩토리는 [RenderingPipeline] interface + [RenderingPipelineImpl] + [DefaultPageRenderer]
//   + 5 sub-renderer (TextRendererImpl / BackgroundRendererImpl / HandwritingRenderer /
//   `presentation.shape.rendering.ShapeRendererImpl` wire / `presentation.image.rendering.ImageRendererImpl` wire)
//   를 직접 생성하여 격리된 PDF 렌더링 스택을 구성합니다.
import com.starpiece.docunote.presentation.rendering.BackgroundRendererImpl
import com.starpiece.docunote.presentation.rendering.DefaultPageRenderer
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.RenderingPipelineImpl
import com.starpiece.docunote.presentation.rendering.TextRendererImpl
import com.starpiece.docunote.presentation.shape.rendering.ShapeRendererImpl
import com.starpiece.docunote.presentation.image.rendering.ImageRendererImpl

/**
 * PDF Export 전용 격리 렌더링 스택 팩토리 ([RenderingPipeline] interface 기반).
 *
 * # 책임
 *
 * [com.starpiece.docunote.presentation.library.thumbnail.ThumbnailRenderingStackFactory]
 * 격리 보장 패턴을 적용하되, **DPI=72f** 차이로 PDF 표준
 * 좌표계 (1 point = 1/72 inch) 와 일치시킵니다.
 *
 * # [RenderingPipeline] interface 생성
 *
 * 본 팩토리는 [RenderingPipeline] interface 를 직접 생성합니다:
 *
 * - [RenderingPipelineImpl] = [RenderingPipeline] 의 표준 구현 ([renderPage] / [renderViewport] 2 진입점).
 * - [DefaultPageRenderer] = [PageRenderer] 의 표준 구현 — 한 [Page] 의 합성 (Background →
 *   TextFlow → overlays) 결정론.
 * - 5 sub-renderer:
 *   - [TextRendererImpl] (paragraph 단위)
 *   - [BackgroundRendererImpl] (Plain 흰색 fallback)
 *   - [HandwritingRenderer] ([com.starpiece.docunote.presentation.rendering.StrokeRenderer]
 *     interface 를 implement)
 *   - [ShapeRendererImpl] ([com.starpiece.docunote.presentation.rendering.ShapeRenderer]
 *     interface 를 implement)
 *   - [ImageRendererImpl] ([com.starpiece.docunote.presentation.rendering.ImageRenderer]
 *     interface 를 implement)
 *
 * # 격리 보장
 *
 * Editor 의 활성 [RenderingPipeline] / [LayoutEngine]
 * 인스턴스를 직접 재사용하면 viewport / screenSize / scale 상태가 오염됩니다.
 * 본 팩토리는 [create] 호출마다 격리된 새 인스턴스 그래프를 생성하여 동시성/멱등성을
 * 보장합니다.
 *
 * # DPI SSoT 정책 — 래스터·측정 2 역할
 *
 * PDF 경로의 **래스터 DPI** 는 [PDF_DPI](72f) 하나다 — [PdfExporterImpl] 이 그 값을 매체 문맥
 * ([com.starpiece.docunote.presentation.rendering.RenderMediaContext.dpi])에 실어 렌더 진입점에 넘긴다. 본 팩토리가
 * 조립하는 렌더러는 DPI 를 생성 인자로 받지 않고 렌더 시점의 매체 문맥 dpi 를 쓴다 — [TextRendererImpl] 은 그
 * dpi 로 래스터 [PaintPool] 을 만들고(글자 크기), [HandwritingRenderer] / [ShapeRendererImpl] /
 * [ImageRendererImpl] / [BackgroundRendererImpl] / [DefaultPageRenderer] 는 좌표 · 두께를 그 dpi 로 환산한다.
 * 화면 · 썸네일과 같은 경로다.
 *
 * **측정 DPI** 는 이와 독립인 정준 상수([com.starpiece.docunote.presentation.layout.CanonicalLayoutDpi.DPI], 값은 같은
 * 72f 이지만 다른 SSoT)로 [PaintPool.measurement] 가 고정하며 [AndroidTextMeasurement] 가 그 풀에서 측정한다 —
 * PDF 매체는 측정 DPI == 래스터 DPI (둘 다 72) 라 이 분리가 화면과 달리 관측되지 않을 뿐이다.
 *
 * # ThumbnailRenderingStackFactory 와의 차이
 *
 * 두 팩토리는 `create(document)` 시그니처·조립 순서까지 동형이다(래스터 DPI 는 둘 다 매체 문맥으로만 흐른다) — [com.starpiece.docunote.presentation.library.thumbnail.ThumbnailRenderingStackFactory]
 * 가 같은 조립을 독립 소유한다. 실질적인 차이는 산출 표면과 좌표 단위뿐이다:
 *
 * | 항목 | Thumbnail | PDF |
 * |---|---|---|
 * | 래스터 DPI | `THUMBNAIL_DPI` = 72f (companion 독립 소유, [com.starpiece.docunote.presentation.library.thumbnail.CanvasThumbnailGenerator] 가 매체 문맥에) | `PDF_DPI` = 72f (companion 독립 소유, [PdfExporterImpl] 이 매체 문맥에) |
 * | 산출 표면 | Bitmap (400×560 px 고정, fit 은 호출자 [com.starpiece.docunote.presentation.library.thumbnail.CanvasThumbnailGenerator] 소유) | PDF 페이지 (pageWidthPt × pageHeightPt, [PdfExporterImpl] 소유) |
 * | 출력 | Bitmap → WEBP_LOSSY | PDF text/path operator |
 * | 좌표 단위 | pixel | point |
 *
 * # FontResolver
 *
 * `PaintPool.measurement(fontResolver)` 와 텍스트 렌더러의 래스터 풀 공급 함수(`PaintPool.raster(dpi, fontResolver)`) 양쪽에
 * 주입되어 앱 내장 NotoSansKR / NotoSerifKR / NotoSansMono 가 디바이스 무관 동일하게
 * 사용됩니다. PDF 에 글리프가 자동 임베딩됩니다.
 *
 * # 격리 컴포넌트 (호출마다 신규 인스턴스)
 *
 * - [PaintPool], [TextRendererImpl], [AndroidTextMeasurement], [AndroidLineBreaker]
 * - [LayoutEngineImpl]
 * - [HandwritingRenderer], [ShapeRendererImpl], [ImageRendererImpl], [BackgroundRendererImpl]
 * - [DefaultPageRenderer], [RenderingPipelineImpl]
 *
 * 각 호출이 끝나면 GC 가 자동 회수 → 메모리 누수 없음.
 *
 * # 사용 예
 *
 * ```kotlin
 * val factory = PdfRenderingStackFactory(fontResolver)
 * val stack = factory.create(document)
 * // 진입점 — RenderMediaContext 로 매체 차이 표현, page-local 좌표 정렬 호출자 책임.
 * // 렌더 대상은 항상 stack.document (create 내부에서 이미 재-layout 됐다).
 * ```
 *
 * @property fontResolver [FontResolver] ([PaintPool] 의존성, 앱 내장 폰트 + fallback chain)
 *
 * 획 · 이미지 원본은 스택이 쥐지 않는다 — 렌더러가 렌더 매체 문맥의 본문 조회([com.starpiece.docunote.presentation.rendering.RenderMediaContext.bodies], 내보내는
 * 문서와 한 쌍인 저장소)에서 읽고, [ImageRendererImpl] 은 원본을 호출마다 새로 만드는 [ImageBitmapCache] 로 디코딩한다.
 *
 * @see PdfRenderingStack
 * @see PdfExporterImpl
 * @see com.starpiece.docunote.presentation.library.thumbnail.ThumbnailRenderingStackFactory
 */
class PdfRenderingStackFactory(
    private val fontResolver: FontResolver,
) {

    companion object {
        /**
         * PDF 표준 DPI = 72f.
         *
         * PDF 좌표계는 1 point = 1/72 inch 표준을 사용합니다. EMU → point 변환
         * ([PdfFormat.emuToPoint]) 와 일치시켜 시각 동등성을 보장합니다.
         */
        const val PDF_DPI: Float = 72f
    }

    /**
     * 격리된 [PdfRenderingStack] 을 생성합니다.
     *
     * 본 메서드는 매 호출마다 완전히 새로운 인스턴스 그래프를 반환합니다 — 호출 간 상태
     * 공유 없음.
     *
     * @param document 출력 대상 문서 — 본 메서드가 [layoutEngine]`.layoutDocument` 로 재-layout한
     *   산출을 [PdfRenderingStack.document] 에 실어 반환한다
     * @return 격리된 PDF 렌더링 스택 — 렌더 대상은 [PdfRenderingStack.document] 뿐이다
     */
    fun create(document: Document): PdfRenderingStack {
        // ThumbnailRenderingStackFactory 시그니처 1:1 미러링 (의존성 순서 동일). 래스터 DPI(PDF_DPI)는
        // PdfExporterImpl 이 매체 문맥으로 넘기고, 텍스트 렌더러가 그 dpi 로 래스터 풀을 만든다.
        val measurementPaintPool = PaintPool.measurement(fontResolver)
        val textRenderer = TextRendererImpl { dpi -> PaintPool.raster(dpi, fontResolver) }
        val textMeasurement = AndroidTextMeasurement(measurementPaintPool)
        val lineBreaker = AndroidLineBreaker(textMeasurement)

        val layoutEngine: LayoutEngine = LayoutEngineImpl(
            textMeasurement = textMeasurement,
            lineBreaker = lineBreaker
        )
        // 재-layout 을 렌더 스택 조립 이전으로 — 이 스택의 렌더 대상은 laid-out 문서 하나만이다
        // (표시 경계 자기정합, ADR-0038).
        val laidOutDocument = layoutEngine.layoutDocument(document)

        // 5 sub-renderer 인스턴스 (interface 정합)
        val handwritingRenderer = HandwritingRenderer()
        val shapeRenderer = ShapeRendererImpl()
        val imageRenderer = ImageRendererImpl(ImageBitmapCache())
        val backgroundRenderer = BackgroundRendererImpl()

        // PageRenderer 표준 구현 — 한 Page 의 합성 (Background → TextFlow → overlays).
        val pageRenderer = DefaultPageRenderer(
            layoutEngine = layoutEngine,
            textRenderer = textRenderer,
            strokeRenderer = handwritingRenderer,
            shapeRenderer = shapeRenderer,
            imageRenderer = imageRenderer,
            backgroundRenderer = backgroundRenderer
        )

        // RenderingPipeline 표준 구현 — RenderMediaContext 를 통한 매체 무관 진입점.
        val pipeline: RenderingPipeline = RenderingPipelineImpl(pageRenderer)

        return PdfRenderingStack(
            pipeline = pipeline,
            layoutEngine = layoutEngine,
            document = laidOutDocument,
        )
    }
}
