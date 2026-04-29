package com.starpiece.docunote.data.export

import android.content.Context
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.PositionCalculatorImpl
import com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer
import com.starpiece.docunote.presentation.image.cache.ImageBitmapCache
import com.starpiece.docunote.presentation.image.rendering.ImageRenderer
import com.starpiece.docunote.presentation.layout.AndroidLineBreaker
import com.starpiece.docunote.presentation.layout.AndroidTextMeasurement
import com.starpiece.docunote.presentation.layout.FontResolver
import com.starpiece.docunote.presentation.layout.PaintPool
import com.starpiece.docunote.presentation.rendering.BackgroundRenderer
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.TextRenderer
import com.starpiece.docunote.presentation.shape.rendering.ShapeRenderer

/**
 * PDF Export 전용 격리 렌더링 스택 팩토리 (DOCUNOTE-99 Stage 2).
 *
 * # 책임
 *
 * [com.starpiece.docunote.data.library.thumbnail.ThumbnailRenderingStackFactory]
 * (DOCUNOTE-135) 와 동일한 격리 보장 패턴을 적용하되, **DPI=72f** 차이로 PDF 표준
 * 좌표계 (1 point = 1/72 inch) 와 일치시킵니다.
 *
 * # 격리 보장 (DOCUNOTE-135 §1.2 패턴 준용)
 *
 * Editor 의 활성 [RenderingPipeline] / [PositionCalculator] / [LayoutEngine]
 * 인스턴스를 직접 재사용하면 viewport / screenSize / scale 상태가 오염됩니다.
 * 본 팩토리는 [create] 호출마다 격리된 새 인스턴스 그래프를 생성하여 동시성/멱등성을
 * 보장합니다.
 *
 * # ThumbnailRenderingStackFactory 와의 차이
 *
 * | 항목 | Thumbnail | PDF |
 * |---|---|---|
 * | DPI | 화면 densityDpi (320 등) | 72f (PDF 표준) |
 * | viewport | 비트맵 전체 (widthPx × heightPx) | 페이지 전체 (pageWidthPt × pageHeightPt) |
 * | 출력 | Bitmap → WEBP_LOSSY | PDF text/path operator |
 * | 좌표 단위 | pixel | point |
 * | screenDensity | displayMetrics.density | 1f (PDF 는 density 무관) |
 *
 * 그 외 [PaintPool] / [TextRenderer] / [FontResolver] / [LayoutEngine] /
 * [RenderingPipeline] 의 ctor 시그니처와 의존성 순서는
 * [com.starpiece.docunote.data.library.thumbnail.ThumbnailRenderingStackFactory] 와
 * 1:1 미러링합니다.
 *
 * # FontResolver (DOCUNOTE-142, R1 자연 해소)
 *
 * `PaintPool(dpi, fontResolver)` 에 주입되어 앱 내장 NotoSansKR / NotoSerifKR /
 * NotoSansMono 가 디바이스 무관 동일하게 사용됩니다. PDF 에 글리프가 자동 임베딩됩니다.
 *
 * # 격리 컴포넌트 (호출마다 신규 인스턴스)
 *
 * - [PaintPool], [TextRenderer], [AndroidTextMeasurement], [AndroidLineBreaker]
 * - [LayoutEngineImpl], [PositionCalculatorImpl] (screenSize = pageWidthPt × pageHeightPt)
 * - [HandwritingRenderer], [ShapeRenderer], [ImageRenderer], [BackgroundRenderer]
 * - [RenderingPipeline]
 *
 * 각 호출이 끝나면 GC 가 자동 회수 → 메모리 누수 없음.
 *
 * # 사용 예
 *
 * ```kotlin
 * val factory = PdfRenderingStackFactory(context, logger, fontResolver)
 * val stack = factory.create(document, pageWidthPt = 595, pageHeightPt = 842)
 * stack.layoutEngine.calculateLayout(document)
 * stack.pipeline.updateViewport(Rect(0, 0, 595, 842))
 * stack.pipeline.renderDocumentOnly(canvas, document, stack.layoutEngine::getParagraphBounds)
 * ```
 *
 * @property context Application [Context] (PositionCalculator 의존성)
 * @property logger Domain [Logger] ([PositionCalculatorImpl] 의존성)
 * @property fontResolver [FontResolver] (DOCUNOTE-142 Stage 3, [PaintPool] 의존성, 앱 내장 폰트 + fallback chain)
 *
 * @see PdfRenderingStack
 * @see com.starpiece.docunote.data.export.PdfExporterImpl
 * @see com.starpiece.docunote.data.library.thumbnail.ThumbnailRenderingStackFactory
 */
class PdfRenderingStackFactory(
    private val context: Context,
    private val logger: Logger,
    private val fontResolver: FontResolver,
) {

    companion object {
        /**
         * PDF 표준 DPI = 72f.
         *
         * PDF 좌표계는 1 point = 1/72 inch 표준을 사용합니다. EMU → point 변환
         * ([com.starpiece.docunote.data.serializer.pdf.PdfFormat.emuToPoint])
         * 와 일치시켜 시각 동등성을 보장합니다.
         *
         * 사용처:
         * - [PaintPool] ctor 첫 인자 (글리프 측정 단위 결정)
         * - [TextRenderer] ctor 첫 인자
         * - [LayoutEngineImpl] / [HandwritingRenderer] / [ShapeRenderer] /
         *   [ImageRenderer] 의 dpi 파라미터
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
        val dpi: Float = PDF_DPI

        // ThumbnailRenderingStackFactory 시그니처 1:1 미러링 (의존성 순서 동일)
        // DOCUNOTE-142 Stage 3: PaintPool 에 FontResolver 주입
        val paintPool = PaintPool(dpi, fontResolver)
        val textRenderer = TextRenderer(dpi, paintPool)
        val textMeasurement = AndroidTextMeasurement(paintPool)
        val lineBreaker = AndroidLineBreaker(textMeasurement, paintPool)

        val layoutEngine: LayoutEngine = LayoutEngineImpl(textRenderer, dpi, lineBreaker)
        val positionCalculator: PositionCalculator = PositionCalculatorImpl(
            document = document,
            screenDensity = 1f, // PDF 는 density 무관 (point 단위 직접 사용)
            textMeasurement = textMeasurement,
            logger = logger,
            layoutEngine = layoutEngine,
        ).apply {
            setScreenSize(pageWidthPt.toFloat(), pageHeightPt.toFloat())
        }

        val handwritingRenderer = HandwritingRenderer(dpi)
        val shapeRenderer = ShapeRenderer(dpi)
        val imageRenderer = ImageRenderer(ImageBitmapCache(), dpi)
        val backgroundRenderer = BackgroundRenderer(positionCalculator)

        val pipeline = RenderingPipeline(
            positionCalculator = positionCalculator,
            textRenderer = textRenderer,
            handwritingRenderer = handwritingRenderer,
            paintPool = paintPool,
            backgroundRenderer = backgroundRenderer,
            shapeRenderer = shapeRenderer,
            imageRenderer = imageRenderer,
            layoutEngine = layoutEngine,
            lineBreaker = lineBreaker,
        )

        return PdfRenderingStack(
            pipeline = pipeline,
            layoutEngine = layoutEngine,
            positionCalculator = positionCalculator,
        )
    }
}
