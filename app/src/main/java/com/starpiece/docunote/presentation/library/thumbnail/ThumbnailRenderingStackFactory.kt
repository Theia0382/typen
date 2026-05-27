package com.starpiece.docunote.presentation.library.thumbnail

import android.content.Context
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.image.ImageByteSourceResolver
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.PositionCalculatorImpl
import com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer
import com.starpiece.docunote.presentation.image.cache.ImageBitmapCache
import com.starpiece.docunote.presentation.image.rendering.ImageRendererImpl
import com.starpiece.docunote.presentation.layout.AndroidLineBreaker
import com.starpiece.docunote.presentation.layout.AndroidTextMeasurement
import com.starpiece.docunote.presentation.layout.FontResolver
import com.starpiece.docunote.presentation.layout.PaintPool
// DOCUNOTE-157 Stage 7 (UDQ-7=A 회복): Stage 6 에서 LegacyXxx 3 클래스 폐기 완료 →
//   본 팩토리는 v2 [RenderingPipeline] interface + [RenderingPipelineImpl] + [DefaultPageRenderer]
//   + 5 sub-renderer 를 직접 생성하여 격리된 Thumbnail 렌더링 스택을 구성합니다.
import com.starpiece.docunote.presentation.rendering.BackgroundRendererImpl
import com.starpiece.docunote.presentation.rendering.DefaultPageRenderer
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.RenderingPipelineImpl
import com.starpiece.docunote.presentation.rendering.TextRendererImpl
import com.starpiece.docunote.presentation.shape.rendering.ShapeRendererImpl

/**
 * 썸네일 전용 렌더링 스택 팩토리 (DOCUNOTE-135 Stage 1 Step 2 + DOCUNOTE-157 Stage 7 v2 마이그레이션).
 *
 * # 책임
 *
 * Editor 의 활성 [RenderingPipeline] / [PositionCalculator] / [LayoutEngine] 인스턴스를
 * 직접 재사용하면 viewport / screenSize / scale 상태가 오염될 위험이 있다 (Planning P6).
 * 본 팩토리는 [create] 호출마다 격리된 새 인스턴스 그래프를 생성하여 동시성/멱등성을 보장한다.
 *
 * # DOCUNOTE-157 Stage 7 — v2 [RenderingPipeline] interface 격상
 *
 * Stage 6 에서 LegacyXxx 3 클래스가 폐기되었으며, 본 팩토리는 Stage 7 에서 v2
 * [RenderingPipeline] interface 를 직접 생성합니다:
 *
 * - [RenderingPipelineImpl] = [RenderingPipeline] 의 표준 구현 (4 진입점).
 * - [DefaultPageRenderer] = [PageRenderer] 의 표준 구현 — 한 [Page] 의 합성 결정론.
 * - 5 sub-renderer (TextRendererImpl / BackgroundRendererImpl / HandwritingRenderer /
 *   ShapeRenderer / ImageRenderer — 모두 v2 sub-renderer interface 정합).
 *
 * # Koin 우회 (KISS)
 *
 * 의존성 그래프가 단순하고 일회용이므로 Koin DSL 우회하여 직접 생성한다 (Planning §2.4).
 * [com.starpiece.docunote.di.viewModelModule] 의 RenderingPipeline 정의와 1:1 미러링한다.
 *
 * # 격리 보장
 *
 * 호출 시마다 새로 생성되는 인스턴스:
 * - [PaintPool], [TextRendererImpl], [AndroidTextMeasurement], [AndroidLineBreaker]
 * - [LayoutEngineImpl], [PositionCalculatorImpl] (screenSize = widthPx × heightPx)
 * - [HandwritingRenderer], [ShapeRendererImpl], [ImageRendererImpl], [BackgroundRendererImpl]
 * - [DefaultPageRenderer], [RenderingPipelineImpl]
 *
 * 각 호출이 끝나면 GC 가 자동 회수 → 메모리 누수 없음.
 *
 * # 사용 예 (DOCUNOTE-157 Stage 7 v2 시그니처)
 *
 * ```kotlin
 * val factory = ThumbnailRenderingStackFactory(context, logger, fontResolver, byteSourceResolver)
 * val stack = factory.create(document, widthPx = 400, heightPx = 560)
 * stack.layoutEngine.calculateLayout(document)
 * // v2 진입점 — RenderMediaContext 로 매체 차이 표현.
 * ```
 *
 * @property context Application [Context] (DPI / density 조회용)
 * @property logger Domain [Logger] ([PositionCalculatorImpl] 의존성)
 * @property fontResolver [FontResolver] (DOCUNOTE-142 Stage 3, [PaintPool] 의존성, 앱 내장 폰트 + fallback chain)
 * @property byteSourceResolver [ImageByteSourceResolver] (DOCUNOTE-174 D-174-8 = A, R-174-4 해소) —
 *   [ImageRendererImpl] 안 [ImageBitmapCache.get] 의 `byteSource` lambda 가 referenceKey → raw byte
 *   → Bitmap 디코딩 path 를 결선. Editor scope 안 wire 된 [MediaBytesStore] singleton 인스턴스를
 *   Thumbnail 격리 스택 안 공유 — placeholder fallback 영역 안 의미 정합.
 *
 * @see ThumbnailRenderingStack
 * @see CanvasThumbnailGenerator
 */
class ThumbnailRenderingStackFactory(
    private val context: Context,
    private val logger: Logger,
    private val fontResolver: FontResolver,
    private val byteSourceResolver: ImageByteSourceResolver,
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

        // viewModelModule §RenderingPipeline factory 시그니처 1:1 미러링 (의존성 순서 동일)
        val paintPool = PaintPool(dpi, fontResolver)
        val textRenderer = TextRendererImpl(paintPool)
        val textMeasurement = AndroidTextMeasurement(paintPool)
        val lineBreaker = AndroidLineBreaker(textMeasurement, paintPool)

        // DOCUNOTE-152 / DOCUNOTE-157 Stage 7: LayoutEngineImpl v2 시그니처 =
        //   (textMeasurement, lineBreaker, defaultDpi, cacheConfig).
        //   ViewModelModule §LayoutEngine factory 정합.
        val layoutEngine: LayoutEngine = LayoutEngineImpl(
            textMeasurement = textMeasurement,
            lineBreaker = lineBreaker,
            defaultDpi = dpi
        )
        val positionCalculator: PositionCalculator = PositionCalculatorImpl(
            document = document,
            screenDensity = density,
            textMeasurement = textMeasurement,
            logger = logger,
            layoutEngine = layoutEngine,
        ).apply {
            setScreenSize(widthPx.toFloat(), heightPx.toFloat())
        }

        // 5 sub-renderer 인스턴스 (v2 interface 정합)
        // DOCUNOTE-174 D-174-8 = A — R-174-4 해소: byteSourceResolver 인자 명시 주입.
        //   2-인자 호출 (EMPTY fallback) → 3-인자 호출 (DI MediaBytesStore singleton 주입)
        //   path 안 referenceKey → raw byte → Bitmap 디코딩 결선 정합.
        val handwritingRenderer = HandwritingRenderer(dpi)
        val shapeRenderer = ShapeRendererImpl(dpi)
        val imageRenderer = ImageRendererImpl(ImageBitmapCache(), dpi, byteSourceResolver)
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

        return ThumbnailRenderingStack(
            pipeline = pipeline,
            layoutEngine = layoutEngine,
            positionCalculator = positionCalculator,
        )
    }
}

/**
 * 썸네일 생성에 필요한 격리된 렌더링 컴포넌트 묶음 (DOCUNOTE-135 Stage 1 Step 2 + DOCUNOTE-157 Stage 7 v2 격상).
 *
 * [ThumbnailRenderingStackFactory.create] 가 반환하는 일회용 그래프.
 * 호출 흐름이 끝나면 GC 가 회수하므로 별도 dispose 불필요.
 *
 * # DOCUNOTE-157 Stage 7 — v2 [RenderingPipeline] interface 격상
 *
 * `pipeline` 필드 타입이 Stage 6 폐기된 `LegacyRenderingPipeline` 에서 v2
 * [RenderingPipeline] interface 로 격상되었습니다.
 *
 * @property pipeline 격리된 v2 [RenderingPipeline] 인스턴스
 * @property layoutEngine 격리된 [LayoutEngine] 인스턴스 ([RenderingPipeline] 과 의존성 공유)
 * @property positionCalculator 격리된 [PositionCalculator] 인스턴스 (screenSize 설정 완료)
 */
data class ThumbnailRenderingStack(
    val pipeline: RenderingPipeline,
    val layoutEngine: LayoutEngine,
    val positionCalculator: PositionCalculator,
)
