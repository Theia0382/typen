package com.starpiece.docunote.presentation.export

import android.content.Context
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.layout.DpiConstants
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
 * PDF Export 전용 격리 렌더링 스택 팩토리 (DOCUNOTE-99 Stage 2 + Stage 8 좌표 SSoT fix).
 *
 * # 책임
 *
 * [com.starpiece.docunote.presentation.library.thumbnail.ThumbnailRenderingStackFactory]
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
 * # DPI SSoT 정책 (DOCUNOTE-99 Stage 8 좌표 버그 fix, D1 Option B-4)
 *
 * 본 팩토리는 PDF 경로의 모든 DPI 를 **단일 변수 `targetDPI = PDF_DPI = 72f`** 에서 파생합니다.
 *
 * - [PaintPool] / [LegacyTextRenderer] / [LayoutEngineImpl] / [HandwritingRenderer] /
 *   [ShapeRenderer] / [ImageRenderer] → `targetDPI` 직접 주입
 * - [PositionCalculatorImpl] → `screenDensity = targetDPI / DEFAULT_DENSITY_DPI` 로 등식 역산 주입
 *   → `getDPI() = screenDensity × 160 = targetDPI` 자동 정합
 * - [RenderingPipeline].actualDPI / [LegacyBackgroundRenderer].actualDPI →
 *   PositionCalculator.getDPI() 에 lazy 의존 → 자동 `targetDPI` 정합
 *
 * **컴포넌트는 DPI 를 자체 계산/하드코딩하지 않습니다.** 향후 PDF Print, 고해상도 export 등의
 * 매체가 추가되면 `targetDPI` 단일 변수만 변경하면 됩니다.
 *
 * # 좌표 버그 RCA (Stage 8 fix 이전)
 *
 * - 이전 (Stage 1~7): `screenDensity = 1f` 하드코딩 → `getDPI() = 160f` →
 *   PaintPool DPI (72f) 와 불일치 → 모든 콘텐츠 위치가 `160/72 = 2.222×` 어긋남
 * - SSoT 위반 사례 이력:
 *   - Stage 6 Hotfix: `MIN_DPI = 72f` 완화 — 별도 하드코딩
 *   - Stage 7 (renderPage): `screenDensity = 1f` 보존 — 별도 하드코딩
 *   - 본 fix (Stage 8) 가 위 두 사례의 root cause 인 "DPI 다중 채널" 을 구조적으로 차단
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
 * 그 외 [PaintPool] / [LegacyTextRenderer] / [FontResolver] / [LayoutEngine] /
 * [RenderingPipeline] 의 ctor 시그니처와 의존성 순서는
 * [com.starpiece.docunote.presentation.library.thumbnail.ThumbnailRenderingStackFactory] 와
 * 1:1 미러링합니다.
 *
 * # FontResolver (DOCUNOTE-142, R1 자연 해소)
 *
 * `PaintPool(dpi, fontResolver)` 에 주입되어 앱 내장 NotoSansKR / NotoSerifKR /
 * NotoSansMono 가 디바이스 무관 동일하게 사용됩니다. PDF 에 글리프가 자동 임베딩됩니다.
 *
 * # 격리 컴포넌트 (호출마다 신규 인스턴스)
 *
 * - [PaintPool], [LegacyTextRenderer], [AndroidTextMeasurement], [AndroidLineBreaker]
 * - [LayoutEngineImpl], [PositionCalculatorImpl] (screenSize = pageWidthPt × pageHeightPt)
 * - [HandwritingRenderer], [ShapeRenderer], [ImageRenderer], [LegacyBackgroundRenderer]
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
 * # SSoT 통합 이력 (DOCUNOTE-146 Stage 7)
 *
 * 이전에는 본 팩토리에 임시 `DEFAULT_DENSITY_DPI = 160f` const 가 존재했으나 (DOCUNOTE-99
 * Stage 8 PDF 격리 SSoT 시점), DOCUNOTE-146 Stage 7 에서 [DpiConstants.DEFAULT_DENSITY_DPI] /
 * [DpiConstants.dpiToDensity] 로 이관 완료되었습니다. Layout Module 전반의 DPI 등식 9 곳 분산
 * 하드코딩도 [DpiConstants] SSoT 로 통합되었습니다.
 *
 * @property context Application [Context] (PositionCalculator 의존성)
 * @property logger Domain [Logger] ([PositionCalculatorImpl] 의존성)
 * @property fontResolver [FontResolver] (DOCUNOTE-142 Stage 3, [PaintPool] 의존성, 앱 내장 폰트 + fallback chain)
 *
 * @see PdfRenderingStack
 * @see PdfExporterImpl
 * @see com.starpiece.docunote.presentation.library.thumbnail.ThumbnailRenderingStackFactory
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
         * ([PdfFormat.emuToPoint])
         * 와 일치시켜 시각 동등성을 보장합니다.
         *
         * 사용처 (Stage 8 SSoT 통합 후 — `targetDPI` 단일 변수의 원천):
         * - [PaintPool] ctor 첫 인자 (글리프 측정 단위 결정)
         * - [LegacyTextRenderer] ctor 첫 인자
         * - [LayoutEngineImpl] / [HandwritingRenderer] / [ShapeRenderer] /
         *   [ImageRenderer] 의 dpi 파라미터
         * - [PositionCalculatorImpl] 의 `screenDensity` 역산 derive
         *   ([DpiConstants.dpiToDensity] 사용)
         */
        const val PDF_DPI: Float = 72f

        // DOCUNOTE-146 Stage 7: 임시 const `DEFAULT_DENSITY_DPI = 160f` 제거.
        // [DpiConstants.DEFAULT_DENSITY_DPI] / [DpiConstants.dpiToDensity] 직접 참조로 SSoT 통합.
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
        // DOCUNOTE-146 Stage 7: DpiConstants.dpiToDensity SSoT 위임 (등식 분모 단일화)
        val virtualScreenDensity: Float = DpiConstants.dpiToDensity(targetDPI)  // 0.45f (= 72 / 160)
        // virtualScreenDensity 는 PositionCalculatorImpl.getDPI() 의 등식
        // (`screenDensity × 160 = DPI`) 을 역산하여, getDPI() 가 targetDPI 와 일치하도록 한다.
        // 결과: 모든 컴포넌트 (PaintPool / RenderingPipeline.actualDPI / LegacyBackgroundRenderer.actualDPI)
        // 의 DPI 가 단일 SSoT (= targetDPI = 72f) 로 자연 정합된다.

        // ThumbnailRenderingStackFactory 시그니처 1:1 미러링 (의존성 순서 동일)
        // DOCUNOTE-142 Stage 3: PaintPool 에 FontResolver 주입
        val paintPool = PaintPool(targetDPI, fontResolver)
        val textRenderer = LegacyTextRenderer(targetDPI, paintPool)
        val textMeasurement = AndroidTextMeasurement(paintPool)
        val lineBreaker = AndroidLineBreaker(textMeasurement, paintPool)

        // DOCUNOTE-149 Stage 2 (D6): TextRenderer → ITextMeasurement (Domain Layer DIP 강화)
        val layoutEngine: LayoutEngine = LayoutEngineImpl(textMeasurement, targetDPI, lineBreaker)
        val positionCalculator: PositionCalculator = PositionCalculatorImpl(
            document = document,
            screenDensity = virtualScreenDensity, // SSoT 에서 derive (0.45f) → getDPI() = 72f
            textMeasurement = textMeasurement,
            logger = logger,
            layoutEngine = layoutEngine,
        ).apply {
            setScreenSize(pageWidthPt.toFloat(), pageHeightPt.toFloat())
        }

        val handwritingRenderer = HandwritingRenderer(targetDPI)
        val shapeRenderer = ShapeRenderer(targetDPI)
        val imageRenderer = ImageRenderer(ImageBitmapCache(), targetDPI)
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

        return PdfRenderingStack(
            pipeline = pipeline,
            layoutEngine = layoutEngine,
            positionCalculator = positionCalculator,
        )
    }
}
