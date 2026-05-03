package com.starpiece.docunote.presentation.library.thumbnail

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
// DOCUNOTE-157 Stage 2 (UDQ-7 = A): BackgroundRenderer / TextRenderer 는 신규 sub-renderer
// interface 와의 이름 충돌 해소를 위해 LegacyBackgroundRenderer / LegacyTextRenderer 로 임시 rename.
// Stage 6 영역에서 신규 impl 로 일괄 교체 후 폐기 예정.
// DOCUNOTE-157 Stage 3 (UDQ-7 = A): RenderingPipeline 구체 클래스도 신규 [RenderingPipeline]
// interface (Spec §11.1) 와의 이름 충돌 해소를 위해 LegacyRenderingPipeline 으로 임시 rename.
import com.starpiece.docunote.presentation.rendering.LegacyBackgroundRenderer
import com.starpiece.docunote.presentation.rendering.LegacyRenderingPipeline
import com.starpiece.docunote.presentation.rendering.LegacyTextRenderer
import com.starpiece.docunote.presentation.shape.rendering.ShapeRenderer

/**
 * 썸네일 전용 렌더링 스택 팩토리 (DOCUNOTE-135 Stage 1 Step 2)
 *
 * # 책임
 *
 * Editor 의 활성 [RenderingPipeline] / [PositionCalculator] / [LayoutEngine] 인스턴스를
 * 직접 재사용하면 viewport / screenSize / scale 상태가 오염될 위험이 있다 (Planning P6).
 * 본 팩토리는 [create] 호출마다 격리된 새 인스턴스 그래프를 생성하여 동시성/멱등성을 보장한다.
 *
 * # Koin 우회 (KISS)
 *
 * 의존성 그래프가 단순하고 일회용이므로 Koin DSL 우회하여 직접 생성한다 (Planning §2.4).
 * [ViewModelModule] §325 의 RenderingPipeline factory 시그니처와 1:1 미러링한다.
 *
 * # 격리 보장
 *
 * 호출 시마다 새로 생성되는 인스턴스:
 * - [PaintPool], [LegacyTextRenderer], [AndroidTextMeasurement], [AndroidLineBreaker]
 * - [LayoutEngineImpl], [PositionCalculatorImpl] (screenSize = widthPx × heightPx)
 * - [HandwritingRenderer], [ShapeRenderer], [ImageRenderer], [LegacyBackgroundRenderer]
 * - [RenderingPipeline]
 *
 * 각 호출이 끝나면 GC 가 자동 회수 → 메모리 누수 없음.
 *
 * # 사용 예
 *
 * ```kotlin
 * val factory = ThumbnailRenderingStackFactory(context, logger)
 * val stack = factory.create(document, widthPx = 400, heightPx = 560)
 * stack.layoutEngine.calculateLayout(document)
 * stack.pipeline.updateViewport(Rect(0, 0, 400, 560))
 * stack.pipeline.renderDocumentOnly(canvas, document, stack.layoutEngine::getParagraphBounds)
 * ```
 *
 * @property context Application [Context] (DPI / density 조회용)
 * @property logger Domain [Logger] ([PositionCalculatorImpl] 의존성)
 * @property fontResolver [FontResolver] (DOCUNOTE-142 Stage 3, [PaintPool] 의존성, 앱 내장 폰트 + fallback chain)
 *
 * @see ThumbnailRenderingStack
 * @see CanvasThumbnailGenerator
 */
class ThumbnailRenderingStackFactory(
    private val context: Context,
    private val logger: Logger,
    private val fontResolver: FontResolver,
) {

    /**
     * 격리된 [ThumbnailRenderingStack] 을 생성한다.
     *
     * 본 메서드는 매 호출마다 완전히 새로운 인스턴스 그래프를 반환한다 — 호출 간 상태 공유 없음.
     *
     * @param document 썸네일 대상 문서 ([PositionCalculatorImpl] 가 hold 함)
     * @param widthPx 출력 비트맵 너비 (픽셀)
     * @param heightPx 출력 비트맵 높이 (픽셀)
     * @return 격리된 렌더링 스택
     */
    fun create(document: Document, widthPx: Int, heightPx: Int): ThumbnailRenderingStack {
        val displayMetrics = context.resources.displayMetrics
        val dpi: Float = displayMetrics.densityDpi.toFloat()
        val density: Float = displayMetrics.density

        // ViewModelModule §325 factory 시그니처 1:1 미러링 (의존성 순서 동일)
        // DOCUNOTE-142 Stage 3: PaintPool 에 FontResolver 주입
        val paintPool = PaintPool(dpi, fontResolver)
        val textRenderer = LegacyTextRenderer(dpi, paintPool)
        val textMeasurement = AndroidTextMeasurement(paintPool)
        val lineBreaker = AndroidLineBreaker(textMeasurement, paintPool)

        // DOCUNOTE-149 Stage 2 (D6): TextRenderer → ITextMeasurement (Domain Layer DIP 강화)
        val layoutEngine: LayoutEngine = LayoutEngineImpl(textMeasurement, dpi, lineBreaker)
        val positionCalculator: PositionCalculator = PositionCalculatorImpl(
            document = document,
            screenDensity = density,
            textMeasurement = textMeasurement,
            logger = logger,
            layoutEngine = layoutEngine,
        ).apply {
            setScreenSize(widthPx.toFloat(), heightPx.toFloat())
        }

        val handwritingRenderer = HandwritingRenderer(dpi)
        val shapeRenderer = ShapeRenderer(dpi)
        val imageRenderer = ImageRenderer(ImageBitmapCache(), dpi)
        val backgroundRenderer = LegacyBackgroundRenderer(positionCalculator)

        val pipeline = LegacyRenderingPipeline(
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

        return ThumbnailRenderingStack(
            pipeline = pipeline,
            layoutEngine = layoutEngine,
            positionCalculator = positionCalculator,
        )
    }
}

/**
 * 썸네일 생성에 필요한 격리된 렌더링 컴포넌트 묶음 (DOCUNOTE-135 Stage 1 Step 2).
 *
 * [ThumbnailRenderingStackFactory.create] 가 반환하는 일회용 그래프.
 * 호출 흐름이 끝나면 GC 가 회수하므로 별도 dispose 불필요.
 *
 * # DOCUNOTE-157 Stage 3 (UDQ-7 = A) — Legacy rename
 *
 * `pipeline` 필드는 신규 interface [com.starpiece.docunote.presentation.rendering.RenderingPipeline]
 * 가 아닌 임시 호환 클래스 [LegacyRenderingPipeline] 을 보유한다. Stage 6 영역에서 신규
 * impl 로 일괄 교체 후 본 필드 타입도 interface 로 격상될 예정이다.
 *
 * @property pipeline 격리된 [LegacyRenderingPipeline] 인스턴스 (Stage 6 폐기 예정)
 * @property layoutEngine 격리된 [LayoutEngine] 인스턴스 ([LegacyRenderingPipeline] 과 동일 인스턴스 공유)
 * @property positionCalculator 격리된 [PositionCalculator] 인스턴스 (screenSize 설정 완료)
 */
data class ThumbnailRenderingStack(
    val pipeline: LegacyRenderingPipeline,
    val layoutEngine: LayoutEngine,
    val positionCalculator: PositionCalculator,
)
