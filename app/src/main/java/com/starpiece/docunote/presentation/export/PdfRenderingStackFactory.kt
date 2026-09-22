package com.starpiece.docunote.presentation.export

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.image.ImageByteSourceResolver
import com.starpiece.docunote.domain.layout.DpiConstants
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.PositionCalculatorImpl
import com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer
import com.starpiece.docunote.presentation.image.cache.ImageBitmapCache
import com.starpiece.docunote.presentation.layout.AndroidLineBreaker
import com.starpiece.docunote.presentation.layout.AndroidTextMeasurement
import com.starpiece.docunote.presentation.layout.FontResolver
import com.starpiece.docunote.presentation.layout.PaintPool
// RenderingPipeline 으로 격상 완료.
//   본 팩토리는 [RenderingPipeline] interface + [RenderingPipelineImpl] + [DefaultPageRenderer]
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
 * - [RenderingPipelineImpl] = [RenderingPipeline] 의 표준 구현 ([renderPage] / [renderDocument]
 *   / [renderViewport] / [invalidateAllCaches] 4 진입점).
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
 * Editor 의 활성 [RenderingPipeline] / [PositionCalculator] / [LayoutEngine]
 * 인스턴스를 직접 재사용하면 viewport / screenSize / scale 상태가 오염됩니다.
 * 본 팩토리는 [create] 호출마다 격리된 새 인스턴스 그래프를 생성하여 동시성/멱등성을
 * 보장합니다.
 *
 * # DPI SSoT 정책 — 래스터·측정 2 역할
 *
 * 본 팩토리는 PDF 경로의 **래스터 DPI** 를 **단일 변수 `targetDPI = PDF_DPI = 72f`** 에서
 * 파생합니다. **측정 DPI** 는 이와 독립인 정준 상수
 * ([com.starpiece.docunote.presentation.layout.CanonicalLayoutDpi.DPI], 값은 같은 72f 이지만
 * 다른 SSoT)로 [PaintPool.measurement] 가 고정하며, `targetDPI` 에서 파생되지
 * 않습니다 — PDF 매체는 측정 DPI == 래스터 DPI (둘 다 72) 라 이 분리가 화면(160)과 달리
 * 관측되지 않을 뿐입니다.
 *
 * 실코드 기준 3 계층으로 나뉜다:
 *
 * - **1 계층 — `targetDPI` 직접 주입 (4 곳, 래스터 축)**: 래스터 [PaintPool] /
 *   [HandwritingRenderer] / [ShapeRendererImpl] / [ImageRendererImpl] (생성자 인자). 부가로
 *   [PositionCalculatorImpl] 은 `screenDensity = targetDPI / DEFAULT_DENSITY_DPI` 등식 역산
 *   주입 → `getDPI() = screenDensity × 160 = targetDPI` 자동 정합. [AndroidTextMeasurement]
 *   는 `targetDPI` 가 아니라 측정 [PaintPool] (`PaintPool.measurement`, 정준 DPI)에서
 *   생성한다 — 별도 소유
 * - **2 계층 — 간접 (PaintPool 경유)**: [TextRendererImpl] — `TextRendererImpl(rasterPaintPool)`
 *   로 DPI 를 직접 받지 않는다
 * - **3 계층 — DPI 미보유**: [BackgroundRendererImpl] / [DefaultPageRenderer] /
 *   [RenderingPipelineImpl] + [LayoutEngineImpl](`textMeasurement`/`lineBreaker` 경유,
 *   DPI 인자 없음). 호출 시점에
 *   [com.starpiece.docunote.presentation.rendering.RenderMediaContext.dpi] 를 통해
 *   매체별 DPI 가 흡수됩니다 (Renderer spec §3.2 / §11.4).
 *
 * **래스터 컴포넌트는 DPI 를 자체 계산/하드코딩하지 않습니다.** 향후 PDF Print, 고해상도
 * export 등의 매체가 추가되면 `targetDPI` 단일 변수만 변경하면 됩니다. 측정 DPI 는 매체와
 * 무관하게 항상 정준값입니다.
 *
 * # ThumbnailRenderingStackFactory 와의 차이
 *
 * 두 팩토리는 `targetDPI = 72f` 파생 SSoT 정책·`create(document)` 시그니처·조립 순서까지
 * 동형이다 (D1=B 재구성 — [com.starpiece.docunote.presentation.library.thumbnail.ThumbnailRenderingStackFactory]
 * 의 "재구성 대응표" 참조). 실질적인 차이는 산출 표면과 좌표 단위뿐이다:
 *
 * | 항목 | Thumbnail | PDF |
 * |---|---|---|
 * | targetDPI | `THUMBNAIL_DPI` = 72f (companion 독립 소유) | `PDF_DPI` = 72f (companion 독립 소유) |
 * | 산출 표면 | Bitmap (400×560 px 고정, fit 은 호출자 [com.starpiece.docunote.presentation.library.thumbnail.CanvasThumbnailGenerator] 소유) | PDF 페이지 (pageWidthPt × pageHeightPt, [PdfExporterImpl] 소유) |
 * | 출력 | Bitmap → WEBP_LOSSY | PDF text/path operator |
 * | 좌표 단위 | pixel | point |
 * | screenDensity | `DpiConstants.dpiToDensity(targetDPI)` (역산 derive) | `DpiConstants.dpiToDensity(targetDPI)` (동일 헬퍼) |
 *
 * # FontResolver
 *
 * `PaintPool.measurement(fontResolver)` / `PaintPool.raster(dpi, fontResolver)` 양쪽에
 * 주입되어 앱 내장 NotoSansKR / NotoSerifKR / NotoSansMono 가 디바이스 무관 동일하게
 * 사용됩니다. PDF 에 글리프가 자동 임베딩됩니다.
 *
 * # 격리 컴포넌트 (호출마다 신규 인스턴스)
 *
 * - [PaintPool], [TextRendererImpl], [AndroidTextMeasurement], [AndroidLineBreaker]
 * - [LayoutEngineImpl], [PositionCalculatorImpl]
 * - [HandwritingRenderer], [ShapeRendererImpl], [ImageRendererImpl], [BackgroundRendererImpl]
 * - [DefaultPageRenderer], [RenderingPipelineImpl]
 *
 * 각 호출이 끝나면 GC 가 자동 회수 → 메모리 누수 없음.
 *
 * # 사용 예
 *
 * ```kotlin
 * val factory = PdfRenderingStackFactory(fontResolver, byteSourceResolver)
 * val stack = factory.create(document)
 * // 진입점 — RenderMediaContext 로 매체 차이 표현, page-local 좌표 정렬 호출자 책임.
 * // 렌더 대상은 항상 stack.document (create 내부에서 이미 재-layout 됐다).
 * ```
 *
 * # DPI SSoT
 *
 * `DEFAULT_DENSITY_DPI = 160f` 등 density 상수는 [DpiConstants.DEFAULT_DENSITY_DPI] /
 * [DpiConstants.dpiToDensity] SSoT 를 사용합니다.
 *
 * @property fontResolver [FontResolver] ([PaintPool] 의존성, 앱 내장 폰트 + fallback chain)
 * @property byteSourceResolver [ImageByteSourceResolver] —
 *   [ImageRendererImpl] 안 [ImageBitmapCache.get] 의 `byteSource` lambda 가 referenceKey → raw byte
 *   → Bitmap 디코딩 path 를 결선합니다. Editor scope 안 wire 된 [com.starpiece.docunote.data.image.MediaBytesStore]
 *   singleton 인스턴스를 PDF 격리 스택 안에서 공유합니다.
 *
 * @see PdfRenderingStack
 * @see PdfExporterImpl
 * @see com.starpiece.docunote.presentation.library.thumbnail.ThumbnailRenderingStackFactory
 */
class PdfRenderingStackFactory(
    private val fontResolver: FontResolver,
    private val byteSourceResolver: ImageByteSourceResolver,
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
        // === SSoT: PDF 경로의 래스터 DPI 는 본 변수에서 파생 (측정 DPI 는 CanonicalLayoutDpi 별도 소유) ===
        val targetDPI: Float = PDF_DPI                                       // 72f — 진실의 단일 공급원
        val virtualScreenDensity: Float = DpiConstants.dpiToDensity(targetDPI)  // 0.45f (= 72 / 160)

        // ThumbnailRenderingStackFactory 시그니처 1:1 미러링 (의존성 순서 동일)
        val measurementPaintPool = PaintPool.measurement(fontResolver)
        val rasterPaintPool = PaintPool.raster(targetDPI, fontResolver)
        val textRenderer = TextRendererImpl(rasterPaintPool)
        val textMeasurement = AndroidTextMeasurement(measurementPaintPool)
        val lineBreaker = AndroidLineBreaker(textMeasurement)

        val layoutEngine: LayoutEngine = LayoutEngineImpl(
            textMeasurement = textMeasurement,
            lineBreaker = lineBreaker
        )
        // 재-layout 을 렌더 스택 조립 이전으로 — 이 스택의 렌더 대상은 laid-out 문서 하나만이다
        // (표시 경계 자기정합, ADR-0038).
        val laidOutDocument = layoutEngine.layoutDocument(document)
        val positionCalculator: PositionCalculator = PositionCalculatorImpl(
            screenDensity = virtualScreenDensity, // SSoT 에서 derive (0.45f) → getDPI() = 72f
        )

        // 5 sub-renderer 인스턴스 (interface 정합)
        // byteSourceResolver 인자를 명시 주입한다 (DI MediaBytesStore singleton).
        //   3-인자 호출 path 안 referenceKey → raw byte → Bitmap 디코딩을 결선한다.
        val handwritingRenderer = HandwritingRenderer(targetDPI)
        val shapeRenderer = ShapeRendererImpl(targetDPI)
        val imageRenderer = ImageRendererImpl(ImageBitmapCache(), targetDPI, byteSourceResolver)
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
            positionCalculator = positionCalculator,
            document = laidOutDocument,
        )
    }
}
