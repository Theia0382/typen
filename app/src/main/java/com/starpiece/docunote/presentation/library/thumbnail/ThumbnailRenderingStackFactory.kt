package com.starpiece.docunote.presentation.library.thumbnail

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.image.ImageByteSourceResolver
import com.starpiece.docunote.domain.layout.DpiConstants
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
// 본 팩토리는 [RenderingPipeline] interface + [RenderingPipelineImpl] + [DefaultPageRenderer]
//   + 5 sub-renderer 를 직접 생성하여 격리된 Thumbnail 렌더링 스택을 구성합니다.
import com.starpiece.docunote.presentation.rendering.BackgroundRendererImpl
import com.starpiece.docunote.presentation.rendering.DefaultPageRenderer
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.RenderingPipelineImpl
import com.starpiece.docunote.presentation.rendering.TextRendererImpl
import com.starpiece.docunote.presentation.shape.rendering.ShapeRendererImpl

/**
 * 썸네일 전용 렌더링 스택 팩토리.
 *
 * # 책임
 *
 * Editor 의 활성 [RenderingPipeline] / [PositionCalculator] / [LayoutEngine] 인스턴스를
 * 직접 재사용하면 viewport / screenSize / scale 상태가 오염될 위험이 있다.
 * 본 팩토리는 [create] 호출마다 격리된 새 인스턴스 그래프를 생성하여 동시성/멱등성을 보장한다.
 *
 * # [RenderingPipeline] interface 직접 생성
 *
 * 본 팩토리는 [RenderingPipeline] interface 를 직접 생성합니다:
 *
 * - [RenderingPipelineImpl] = [RenderingPipeline] 의 표준 구현 (4 진입점).
 * - [DefaultPageRenderer] = [PageRenderer] 의 표준 구현 — 한 [Page] 의 합성 결정론.
 * - 5 sub-renderer (TextRendererImpl / BackgroundRendererImpl / HandwritingRenderer /
 *   ShapeRenderer / ImageRenderer — 모두 sub-renderer interface 정합).
 *
 * # DPI SSoT 정책 — 래스터·측정 2 역할
 *
 * 본 팩토리는 썸네일 경로의 **래스터 DPI** 를 **단일 변수 `targetDPI = THUMBNAIL_DPI = 72f`**
 * 에서 파생합니다 — 출력 비트맵의 실제 표면 px 는 이 DPI 와 무관하게 [CanvasThumbnailGenerator]
 * 의 출력 치수(기본 400×560) 로 고정되고, `72f` 는 EMU → page-local px 변환의 DPI 스칼라일 뿐입니다 (표면-정합 fit 은
 * [CanvasThumbnailGenerator] 가 소비, 본 팩토리는 관여하지 않는다 — [com.starpiece.docunote.presentation.export.PdfRenderingStackFactory]
 * 와 동형: 표면 정합은 팩토리 밖 호출자 소유). **측정 DPI** 는 이와 독립인 정준 상수
 * ([com.starpiece.docunote.presentation.layout.CanonicalLayoutDpi.DPI], 값은 같은 72f 이지만
 * 다른 SSoT)로 [PaintPool.measurement] 가 고정하며, `targetDPI` 에서 파생되지 않습니다.
 *
 * - 1계층 — 래스터 [PaintPool] / [HandwritingRenderer] / [ShapeRendererImpl] /
 *   [ImageRendererImpl] → `targetDPI` 직접 주입 (생성자 인자). [AndroidTextMeasurement] 는
 *   `targetDPI` 가 아니라 측정 [PaintPool] (`PaintPool.measurement`, 정준 DPI)에서 생성한다
 *   — 별도 소유
 * - 2계층 — [TextRendererImpl] → DPI 를 직접 받지 않고 래스터 [PaintPool] 경유로 간접 반영
 * - [PositionCalculatorImpl] → `screenDensity = DpiConstants.dpiToDensity(targetDPI)` 로
 *   등식 역산 주입 → `getDPI() = screenDensity × 160 = targetDPI` 자동 정합
 * - 3계층 — [BackgroundRendererImpl] / [DefaultPageRenderer] / [RenderingPipelineImpl] → DPI 자체
 *   미보유. 호출 시점에 [com.starpiece.docunote.presentation.rendering.RenderMediaContext.dpi]
 *   를 통해 매체별 DPI 가 흡수됩니다.
 *
 * `THUMBNAIL_DPI = 72f` 는 본 팩토리 companion 의 단일 소유이며 [com.starpiece.docunote.presentation.export.PdfRenderingStackFactory.PDF_DPI]
 * 를 import/재사용하지 않는다 — Library → Export 횡단 의존을 막는다. 두 매체의 72 는 각각
 * [com.starpiece.docunote.domain.layout.CoordinateValidator.MIN_DPI] 하한에서 독립 도출된
 * 값이며 공유 SSoT 가 아니다.
 *
 * # PDF 팩토리와의 동형성
 *
 * 조립 순서 18단계 중 12단계는 [com.starpiece.docunote.presentation.export.PdfRenderingStackFactory] 와 문자 단위 동일하다. 위 3계층 분류
 * (1계층 = targetDPI 직접 주입 5곳, 2계층 = PaintPool 경유 간접, 3계층 = DPI 미보유) 역시
 * 두 팩토리가 동형이며, 다른 것은 `targetDPI` 상수의 소유자뿐이다.
 *
 * # 격리 보장
 *
 * 호출 시마다 새로 생성되는 인스턴스:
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
 * val factory = ThumbnailRenderingStackFactory(fontResolver, byteSourceResolver)
 * val stack = factory.create(document)
 * // 진입점 — RenderMediaContext 로 매체 차이 표현, 표면-정합 변환은 호출자(CanvasThumbnailGenerator) 책임.
 * // 렌더 대상은 항상 stack.document (create 내부에서 이미 재-layout 됐다).
 * ```
 *
 * @property fontResolver [FontResolver] ([PaintPool] 의존성, 앱 내장 폰트 + fallback chain)
 * @property byteSourceResolver [ImageByteSourceResolver] —
 *   [ImageRendererImpl] 안 [ImageBitmapCache.get] 의 `byteSource` lambda 가 referenceKey → raw byte
 *   → Bitmap 디코딩 path 를 결선. Editor scope 안 wire 된 [MediaBytesStore] singleton 인스턴스를
 *   Thumbnail 격리 스택에서 공유 — placeholder fallback 시 의미 정합.
 *
 * @see ThumbnailRenderingStack
 * @see CanvasThumbnailGenerator
 * @see com.starpiece.docunote.presentation.export.PdfRenderingStackFactory
 */
class ThumbnailRenderingStackFactory(
    private val fontResolver: FontResolver,
    private val byteSourceResolver: ImageByteSourceResolver,
) {

    companion object {
        /**
         * 썸네일 표준 DPI = 72f.
         *
         * [com.starpiece.docunote.domain.layout.CoordinateValidator.MIN_DPI] 경계값에서
         * 독립 도출된 썸네일 매체 고유 상수다 — [com.starpiece.docunote.presentation.export.PdfRenderingStackFactory.PDF_DPI] 와 값은
         * 같지만 서로 다른 SSoT 이며, 본 팩토리는 그 상수를 import/재사용하지 않는다
         * (Library → Export 횡단 의존 금지).
         */
        const val THUMBNAIL_DPI: Float = 72f
    }

    /**
     * 격리된 [ThumbnailRenderingStack] 을 생성한다.
     *
     * 본 메서드는 매 호출마다 완전히 새로운 인스턴스 그래프를 반환한다 — 호출 간 상태 공유 없음.
     *
     * @param document 썸네일 대상 문서 — 본 메서드가 [layoutEngine]`.layoutDocument` 로
     *   재-layout 한 산출을 [ThumbnailRenderingStack.document] 에 실어 반환한다
     * @return 격리된 렌더링 스택 — 렌더 대상은 [ThumbnailRenderingStack.document] 뿐이다
     */
    fun create(document: Document): ThumbnailRenderingStack {
        // === SSoT: 썸네일 경로의 래스터 DPI 는 본 변수에서 파생 (측정 DPI 는 CanonicalLayoutDpi 별도 소유) ===
        val targetDPI: Float = THUMBNAIL_DPI                                    // 72f — 진실의 단일 공급원
        val virtualScreenDensity: Float = DpiConstants.dpiToDensity(targetDPI)  // 0.45f (= 72 / 160)

        // PdfRenderingStackFactory 시그니처 1:1 미러링 (의존성 순서 동일)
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
        // byteSourceResolver 인자 명시 주입 (DI MediaBytesStore singleton) →
        //   referenceKey → raw byte → Bitmap 디코딩 결선 정합.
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

        return ThumbnailRenderingStack(
            pipeline = pipeline,
            layoutEngine = layoutEngine,
            positionCalculator = positionCalculator,
            document = laidOutDocument,
        )
    }
}

/**
 * 썸네일 생성에 필요한 격리된 렌더링 컴포넌트 묶음.
 *
 * [ThumbnailRenderingStackFactory.create] 가 반환하는 일회용 그래프.
 * 호출 흐름이 끝나면 GC 가 회수하므로 별도 dispose 불필요.
 *
 * `pipeline` 필드 타입은 [RenderingPipeline] interface 이다.
 *
 * # [document] — 유일한 렌더 대상
 *
 * 본 스택으로 렌더할 문서는 이 [document] 뿐입니다. [ThumbnailRenderingStackFactory.create]
 * 인자로 넘긴 원본은 이 엔진의 격자로 재-layout 되기 전의 문서이며, 그 안의
 * [com.starpiece.docunote.domain.document.model.EphemeralPage.flowRange] 는 구 앱 버전의
 * 산출일 수 있습니다(정준 측정 DPI 도입 전 저장 — 매체 DPI 로 측정한 격자) — 렌더에 쓰면
 * 교차 엔진 경계 불일치가 재발합니다.
 *
 * @property pipeline 격리된 [RenderingPipeline] 인스턴스
 * @property layoutEngine 격리된 [LayoutEngine] 인스턴스 ([RenderingPipeline] 과 의존성 공유)
 * @property positionCalculator 격리된 [PositionCalculator] 인스턴스 (`getDPI() ==`
 *   [ThumbnailRenderingStackFactory.THUMBNAIL_DPI]) — [document] 와 동일 인스턴스를 hold
 * @property document [create] 인자를 [layoutEngine]`.layoutDocument` 로 재-layout 한 산출
 *   — 이 스택의 유일한 렌더 대상
 */
data class ThumbnailRenderingStack(
    val pipeline: RenderingPipeline,
    val layoutEngine: LayoutEngine,
    val positionCalculator: PositionCalculator,
    val document: Document,
)
