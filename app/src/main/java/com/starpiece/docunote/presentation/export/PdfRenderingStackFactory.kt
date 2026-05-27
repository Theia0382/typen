package com.starpiece.docunote.presentation.export

import android.content.Context
import com.starpiece.docunote.domain.common.logging.Logger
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
// DOCUNOTE-157 Stage 7 (UDQ-7=A 회복): Stage 6 에서 LegacyXxx 3 클래스 폐기 완료 →
//   본 팩토리는 v2 [RenderingPipeline] interface + [RenderingPipelineImpl] + [DefaultPageRenderer]
//   + 5 sub-renderer (TextRendererImpl / BackgroundRendererImpl / HandwritingRenderer /
//   `presentation.shape.rendering.ShapeRendererImpl` v2 wire / `presentation.image.rendering.ImageRendererImpl` v2 wire)
//   를 직접 생성하여 격리된 PDF 렌더링 스택을 구성합니다.
import com.starpiece.docunote.presentation.rendering.BackgroundRendererImpl
import com.starpiece.docunote.presentation.rendering.DefaultPageRenderer
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.RenderingPipelineImpl
import com.starpiece.docunote.presentation.rendering.TextRendererImpl
import com.starpiece.docunote.presentation.shape.rendering.ShapeRendererImpl
import com.starpiece.docunote.presentation.image.rendering.ImageRendererImpl

/**
 * PDF Export 전용 격리 렌더링 스택 팩토리 (DOCUNOTE-99 Stage 2 + DOCUNOTE-157 Stage 7 v2 마이그레이션).
 *
 * # 책임
 *
 * [com.starpiece.docunote.presentation.library.thumbnail.ThumbnailRenderingStackFactory]
 * (DOCUNOTE-135) 와 동일한 격리 보장 패턴을 적용하되, **DPI=72f** 차이로 PDF 표준
 * 좌표계 (1 point = 1/72 inch) 와 일치시킵니다.
 *
 * # DOCUNOTE-157 Stage 7 — v2 [RenderingPipeline] interface 격상
 *
 * Stage 6 에서 LegacyXxx 3 클래스 (`LegacyRenderingPipeline` / `LegacyTextRenderer` /
 * `LegacyBackgroundRenderer`) 가 폐기되었으며, 본 팩토리는 Stage 7 에서 v2
 * [RenderingPipeline] interface 를 직접 생성합니다:
 *
 * - [RenderingPipelineImpl] = [RenderingPipeline] 의 표준 구현 ([renderPage] / [renderDocument]
 *   / [renderViewport] / [invalidateAllCaches] 4 진입점).
 * - [DefaultPageRenderer] = [PageRenderer] 의 표준 구현 — 한 [Page] 의 합성 (Background →
 *   TextFlow → overlays) 결정론.
 * - 5 sub-renderer:
 *   - [TextRendererImpl] (paragraph 단위)
 *   - [BackgroundRendererImpl] (Plain 흰색 fallback — UDQ-2 = A)
 *   - [HandwritingRenderer] (v2 [com.starpiece.docunote.presentation.rendering.StrokeRenderer]
 *     interface 를 implement — DOCUNOTE-157 Stage 5 구현 정합)
 *   - [ShapeRendererImpl] (v2 [com.starpiece.docunote.presentation.rendering.ShapeRenderer]
 *     interface 를 implement — DOCUNOTE-157 Stage 7 wire)
 *   - [ImageRendererImpl] (v2 [com.starpiece.docunote.presentation.rendering.ImageRenderer]
 *     interface 를 implement — DOCUNOTE-157 Stage 7 wire)
 *
 * # 격리 보장 (DOCUNOTE-135 §1.2 패턴 준용)
 *
 * Editor 의 활성 [RenderingPipeline] / [PositionCalculator] / [LayoutEngine]
 * 인스턴스를 직접 재사용하면 viewport / screenSize / scale 상태가 오염됩니다.
 * 본 팩토리는 [create] 호출마다 격리된 새 인스턴스 그래프를 생성하여 동시성/멱등성을
 * 보장합니다.
 *
 * # DPI SSoT 정책 (DOCUNOTE-99 Stage 8 좌표 버그 fix, D1 Option B-4 보존)
 *
 * 본 팩토리는 PDF 경로의 모든 DPI 를 **단일 변수 `targetDPI = PDF_DPI = 72f`** 에서 파생합니다.
 *
 * - [PaintPool] / [TextRendererImpl] / [LayoutEngineImpl] / [HandwritingRenderer] /
 *   [ShapeRendererImpl] / [ImageRendererImpl] → `targetDPI` 직접 주입 (생성자 인자)
 * - [PositionCalculatorImpl] → `screenDensity = targetDPI / DEFAULT_DENSITY_DPI` 로 등식 역산 주입
 *   → `getDPI() = screenDensity × 160 = targetDPI` 자동 정합
 * - [BackgroundRendererImpl] / [DefaultPageRenderer] / [RenderingPipelineImpl] → DPI 자체
 *   미보유. 호출 시점에 [com.starpiece.docunote.presentation.rendering.RenderMediaContext.dpi]
 *   를 통해 매체별 DPI 가 흡수됩니다 (Renderer spec v0.1 §3.2 / §11.4).
 *
 * **컴포넌트는 DPI 를 자체 계산/하드코딩하지 않습니다.** 향후 PDF Print, 고해상도 export 등의
 * 매체가 추가되면 `targetDPI` 단일 변수만 변경하면 됩니다.
 *
 * # ThumbnailRenderingStackFactory 와의 차이
 *
 * | 항목 | Thumbnail | PDF |
 * |---|---|---|
 * | DPI | 화면 densityDpi (320 등) | 72f (PDF 표준) |
 * | viewport | 비트맵 전체 (widthPx × heightPx) | 페이지 전체 (pageWidthPt × pageHeightPt) |
 * | 출력 | Bitmap → WEBP_LOSSY | PDF text/path operator |
 * | 좌표 단위 | pixel | point |
 * | screenDensity | displayMetrics.density (자연 등식) | targetDPI / DEFAULT_DENSITY_DPI (역산 derive) |
 *
 * # FontResolver (DOCUNOTE-142, R1 자연 해소)
 *
 * `PaintPool(dpi, fontResolver)` 에 주입되어 앱 내장 NotoSansKR / NotoSerifKR /
 * NotoSansMono 가 디바이스 무관 동일하게 사용됩니다. PDF 에 글리프가 자동 임베딩됩니다.
 *
 * # 격리 컴포넌트 (호출마다 신규 인스턴스)
 *
 * - [PaintPool], [TextRendererImpl], [AndroidTextMeasurement], [AndroidLineBreaker]
 * - [LayoutEngineImpl], [PositionCalculatorImpl] (screenSize = pageWidthPt × pageHeightPt)
 * - [HandwritingRenderer], [ShapeRendererImpl], [ImageRendererImpl], [BackgroundRendererImpl]
 * - [DefaultPageRenderer], [RenderingPipelineImpl]
 *
 * 각 호출이 끝나면 GC 가 자동 회수 → 메모리 누수 없음.
 *
 * # 사용 예 (DOCUNOTE-157 Stage 7 v2 시그니처)
 *
 * ```kotlin
 * val factory = PdfRenderingStackFactory(context, logger, fontResolver, byteSourceResolver)
 * val stack = factory.create(document, pageWidthPt = 595, pageHeightPt = 842)
 * stack.layoutEngine.calculateLayout(document)
 * // v2 진입점 — RenderMediaContext 로 매체 차이 표현, page-local 좌표 정렬 호출자 책임.
 * ```
 *
 * # SSoT 통합 이력 (DOCUNOTE-146 Stage 7)
 *
 * `DEFAULT_DENSITY_DPI = 160f` 등 임시 const 가 [DpiConstants.DEFAULT_DENSITY_DPI] /
 * [DpiConstants.dpiToDensity] SSoT 로 통합되었습니다.
 *
 * @property context Application [Context] (PositionCalculator 의존성)
 * @property logger Domain [Logger] ([PositionCalculatorImpl] 의존성)
 * @property fontResolver [FontResolver] (DOCUNOTE-142 Stage 3, [PaintPool] 의존성, 앱 내장 폰트 + fallback chain)
 * @property byteSourceResolver [ImageByteSourceResolver] (DOCUNOTE-174 D-174-8 = A, R-174-4 해소) —
 *   [ImageRendererImpl] 안 [ImageBitmapCache.get] 의 `byteSource` lambda 가 referenceKey → raw byte
 *   → Bitmap 디코딩 path 를 결선. Editor scope 안 wire 된 [com.starpiece.docunote.data.image.MediaBytesStore]
 *   singleton 인스턴스를 PDF 격리 스택 안 공유 — placeholder fallback 영역 안 의미 정합.
 *
 * @see PdfRenderingStack
 * @see PdfExporterImpl
 * @see com.starpiece.docunote.presentation.library.thumbnail.ThumbnailRenderingStackFactory
 */
class PdfRenderingStackFactory(
    private val context: Context,
    private val logger: Logger,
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
     * @param document 출력 대상 문서 ([PositionCalculatorImpl] 가 hold)
     * @param pageWidthPt PDF 페이지 너비 (point)
     * @param pageHeightPt PDF 페이지 높이 (point)
     * @return 격리된 PDF 렌더링 스택
     */
    @Suppress("UNUSED_PARAMETER") // context 는 향후 imageRenderer 등 확장에 대비하여 보유
    fun create(
        document: Document,
        pageWidthPt: Int,
        pageHeightPt: Int,
    ): PdfRenderingStack {
        // === SSoT (DOCUNOTE-99 Stage 8, D1 Option B-4): PDF 경로의 모든 DPI 는 본 변수에서 파생 ===
        val targetDPI: Float = PDF_DPI                                       // 72f — 진실의 단일 공급원
        val virtualScreenDensity: Float = DpiConstants.dpiToDensity(targetDPI)  // 0.45f (= 72 / 160)

        // ThumbnailRenderingStackFactory 시그니처 1:1 미러링 (의존성 순서 동일)
        val paintPool = PaintPool(targetDPI, fontResolver)
        val textRenderer = TextRendererImpl(paintPool)
        val textMeasurement = AndroidTextMeasurement(paintPool)
        val lineBreaker = AndroidLineBreaker(textMeasurement, paintPool)

        // DOCUNOTE-152 / DOCUNOTE-157 Stage 7: LayoutEngineImpl v2 시그니처 =
        //   (textMeasurement, lineBreaker, defaultDpi, cacheConfig).
        //   ViewModelModule §LayoutEngine factory 정합.
        val layoutEngine: LayoutEngine = LayoutEngineImpl(
            textMeasurement = textMeasurement,
            lineBreaker = lineBreaker,
            defaultDpi = targetDPI
        )
        val positionCalculator: PositionCalculator = PositionCalculatorImpl(
            document = document,
            screenDensity = virtualScreenDensity, // SSoT 에서 derive (0.45f) → getDPI() = 72f
            textMeasurement = textMeasurement,
            logger = logger,
            layoutEngine = layoutEngine,
        ).apply {
            setScreenSize(pageWidthPt.toFloat(), pageHeightPt.toFloat())
        }

        // 5 sub-renderer 인스턴스 (v2 interface 정합)
        // DOCUNOTE-174 D-174-8 = A — R-174-4 해소: byteSourceResolver 인자 명시 주입.
        //   2-인자 호출 (EMPTY fallback) → 3-인자 호출 (DI MediaBytesStore singleton 주입)
        //   path 안 referenceKey → raw byte → Bitmap 디코딩 결선 정합.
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
        )
    }
}
