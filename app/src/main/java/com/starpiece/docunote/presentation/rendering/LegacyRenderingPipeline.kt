package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.util.Log
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DrawingElement
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphElement
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.editor.model.Selection
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.presentation.layout.toRectangle2D
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.DocumentPosition
import com.starpiece.docunote.domain.layout.model.PageInfo
import com.starpiece.docunote.domain.layout.model.ParagraphInPage
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.rendering.cache.RenderCache

/**
 * 렌더링 파이프라인 (렌더링 엔진)
 *
 * 책임:
 * - 전체 문서 렌더링 조정
 * - 무효화 관리 (변경된 Paragraph 추적)
 * - 뷰포트 기반 부분 렌더링
 * - 텍스트 + 손글씨 + 커서 렌더링 통합
 *
 * MVP Phase 1 간소화:
 * - 단일 레이어 (텍스트만)
 * - 단순 무효화 (전체 vs Paragraph 단위)
 * - 순차 렌더링 (병렬 처리 없음)
 *
 * Phase 2 확장 (현재):
 * - 순차 렌더링
 * - 손글씨 레이어 추가 (텍스트 위에 렌더링)
 * - 60Hz 성능 목표
 *
 * Phase 3 최적화:
 * - 더블 버퍼링
 * - Bitmap 캐싱
 * - Hardware acceleration
 * - 120Hz 최적화
 *
 * DOCUNOTE-41 Stage 6:
 * - SelectionRenderer에 PaintPool 주입
 *
 * DOCUNOTE-101 Stage 6 (v1.1):
 * - TransformState 지원 추가 (renderDocumentOnly, renderDocumentOnlyWithTransform)
 * - ViewportManager.transformState와 통합
 *
 * DOCUNOTE-110 Stage 3:
 * - Legacy Layer 시스템 제거
 * - Legacy dead path 제거
 * - 순차 렌더링 경로만 유지
 *
 * DOCUNOTE-21 Stage 5:
 * - ShapeRenderer 통합 (도형 레이어 추가)
 * - renderShapeLayer() 메서드 추가
 * - renderHandwritingLayer() 이후에 도형 렌더링
 *
 * 렌더링 순서:
 * 1. 용지 배경
 * 2. 텍스트 레이어 (Document 텍스트)
 * 3. 손글씨 레이어 (DrawingElement)
 * 4. 도형 레이어 (ShapeElement)
 * 5. 이미지 레이어 (ImageElement) [DOCUNOTE-22 Stage 3]
 * 6. 커서 레이어
 *
 * 사용 예:
 * ```kotlin
 * val pipeline = LegacyRenderingPipeline(positionCalculator, textRenderer, paintPool = paintPool)
 * pipeline.updateViewport(Rect(0, 0, screenWidth, screenHeight))
 * pipeline.renderDocument(canvas, document, cursorPosition, getParagraphBounds)
 *
 * // With transform (v1.1)
 * val transformState = viewportManager.getCurrentTransform()
 * pipeline.renderDocumentOnlyWithTransform(canvas, document, getParagraphBounds, transformState)
 * ```
 *
 * # DOCUNOTE-157 Stage 3 (UDQ-7 = A) — Legacy rename
 *
 * 본 클래스는 Renderer Pipeline 재설계 (DOCUNOTE-157) 의 임시 호환 레이어이다.
 * 동일 패키지의 신규 [RenderingPipeline] interface (Stage 3 영역에서 신설, Renderer spec
 * v0.1 §11.1 정합) 와의 이름 충돌을 해소하기 위해 `LegacyRenderingPipeline` 으로 임시 rename
 * 되었다. Stage 6 영역에서 신규 impl (RenderingPipelineImpl) 로 일괄 교체 후 본 클래스는
 * 폐기될 예정이다.
 *
 * - 신규 interface: [RenderingPipeline] (Stage 3 영역, Spec §11.1 — 4 메서드)
 * - 사용처: ViewModelModule / EditorDependencies / RenderingViewModel /
 *   RenderingViewModelFactory / PdfRenderingStack(Factory) /
 *   ThumbnailRenderingStack(Factory) (Stage 6 영역에서 신규 impl 로 일괄 교체 예정).
 *
 * @property positionCalculator 좌표 변환기 (EMU ↔ Pixel)
 * @property textRenderer 텍스트 렌더러 (DOCUNOTE-69: Factory에서 PaintPool과 함께 주입)
 * @property cursorRenderer 커서 렌더러 (기본값: 새 인스턴스)
 * @property handwritingRenderer 손글씨 렌더러 (기본값: 새 인스턴스, Phase 2+)
 * @property viewportManager 뷰포트 관리자 (기본값: 새 인스턴스)
 * @property renderCache 렌더링 캐시 (기본값: 새 인스턴스)
 * @property paintPool Paint 객체 풀 (DOCUNOTE-41: SelectionRenderer에 주입)
 * @property shapeRenderer 도형 렌더러 (기본값: null, DOCUNOTE-21 Stage 5)
 * @property imageRenderer 이미지 렌더러 (기본값: null, DOCUNOTE-22 Stage 3)
 *
 * @see RenderingPipeline
 * @see LegacyTextRenderer
 * @see CursorRenderer
 * @see com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer
 * @see com.starpiece.docunote.presentation.shape.rendering.ShapeRenderer
 * @see com.starpiece.docunote.presentation.image.rendering.ImageRenderer
 * @see ViewportManager
 * @see RenderCache
 * @see TransformState
 */
class LegacyRenderingPipeline(
    private val positionCalculator: PositionCalculator,
    // DOCUNOTE-157 Stage 2 (UDQ-7 = A): TextRenderer / BackgroundRenderer 는 신규 sub-renderer
    // interface 와의 이름 충돌 해소를 위해 LegacyTextRenderer / LegacyBackgroundRenderer 로 임시
    // rename. Stage 6 영역에서 신규 impl 로 일괄 교체 후 폐기 예정.
    internal val textRenderer: LegacyTextRenderer,  // DOCUNOTE-69: Factory에서 PaintPool과 함께 주입
    internal val cursorRenderer: CursorRenderer = CursorRenderer(),
    internal val handwritingRenderer: com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer? = null,  // private → internal (Phase 2 변경)
    private val viewportManager: ViewportManager = ViewportManager(),
    private val renderCache: RenderCache = RenderCache(),
    paintPool: com.starpiece.docunote.presentation.layout.PaintPool? = null,  // DOCUNOTE-41 Stage 6: SelectionRenderer에 주입
    private val backgroundRenderer: LegacyBackgroundRenderer? = null,  // DOCUNOTE-41 Stage 3: 배경 렌더링 전담 클래스
    internal val shapeRenderer: com.starpiece.docunote.presentation.shape.rendering.ShapeRenderer? = null,  // DOCUNOTE-21 Stage 5: 도형 렌더러
    internal val imageRenderer: com.starpiece.docunote.presentation.image.rendering.ImageRenderer? = null,  // DOCUNOTE-22 Stage 3: 이미지 렌더러
    private val layoutEngine: com.starpiece.docunote.domain.layout.LayoutEngine? = null,  // DOCUNOTE-115 Stage 5: 다중 줄 렌더링용
    private val lineBreaker: com.starpiece.docunote.domain.layout.ILineBreaker? = null  // DOCUNOTE-115 Stage 5: composingText 재계산용
) {
    // DOCUNOTE-41 Stage 6: paintPool을 사용하여 SelectionRenderer 생성
    private val selectionRenderer: SelectionRenderer = if (paintPool != null) {
        SelectionRenderer(positionCalculator, textRenderer, paintPool)
    } else {
        // Fallback: paintPool이 없는 경우 (테스트 또는 레거시 코드)
        throw IllegalArgumentException("PaintPool must be provided for SelectionRenderer")
    }
    companion object {
        // DOCUNOTE-157 Stage 3 (UDQ-7 = A): Legacy rename — TAG 도 신규 interface
        // [RenderingPipeline] 와 logcat 상 구분되도록 `LegacyRenderingPipeline` 으로 변경.
        // (LegacyTextRenderer / LegacyBackgroundRenderer 패턴 정합).
        private const val TAG = "LegacyRenderingPipeline"
    }
    /**
     * 실제 화면 DPI (멤버 변수화).
     *
     * Section 6.2 개선:
     * - DPI 계산을 한 번만 수행하여 성능 향상
     * - 모든 메서드에서 일관된 DPI 값 사용
     * - lazy 초기화로 PositionCalculator 접근 최소화
     *
     * # SSoT 의존성 (DOCUNOTE-99 Stage 8 좌표 버그 fix, DOCUNOTE-146 Stage 2 인터페이스 격상)
     *
     * 본 값은 [com.starpiece.docunote.domain.layout.PositionCalculator.getDPI] 에 lazy
     * 의존합니다 — 외부 SSoT 의존이며 본 클래스에서 값을 자체 계산/하드코딩하지 않습니다.
     *
     * 매체별 SSoT 보장 책임:
     * - **PDF**: [com.starpiece.docunote.presentation.export.PdfRenderingStackFactory] 가
     *   `targetDPI = PDF_DPI = 72f` 를 단일 변수로 두고 PaintPool / PositionCalculator 등
     *   모든 컴포넌트의 DPI 를 파생시킨다.
     * - **화면**: `EditorCanvas` 가 디바이스 density (`displayMetrics.density`) 기반으로 결정
     *   (자연 등식 `density × 160 = densityDpi`).
     * - **썸네일**: [com.starpiece.docunote.presentation.library.thumbnail.ThumbnailRenderingStackFactory]
     *   가 디바이스 density 기반으로 결정 (자연 등식 동일).
     *
     * # 좌표 버그 회귀 방지
     *
     * **하드코딩 금지**: 본 값을 직접 상수 (예: 72f, 160f) 로 변경하면 같은 스택의 PaintPool /
     * TextRenderer / LayoutEngine / Renderer 의 DPI 와 분리되어 좌표계가 어긋납니다 (Stage 7
     * 잔존 버그 root cause: PaintPool DPI=72f 와 actualDPI=160f 불일치 → 모든 위치가
     * 160/72=2.222× 어긋남).
     *
     * **올바른 변경**: PdfRenderingStackFactory 의 `targetDPI` 단일 변수 (또는 다른 매체의 SSoT)
     * 만 변경. 모든 컴포넌트의 DPI 가 자동 정합됩니다. PaintPool DPI 와 actualDPI 의 일치
     * 검증은 RenderingStackFactory 책임 (각 매체별).
     *
     * # DOCUNOTE-146 Stage 2 (DIP 강화)
     *
     * `PositionCalculator.getDPI()` 인터페이스 시그니처를 활용 — cast 패턴 제거.
     * default implementation (`CoordinateSystem.DEFAULT_DPI`) 이 모든 구현체의
     * fallback 을 보장하므로 별도 `?: CoordinateSystem.DEFAULT_DPI` 불필요.
     *
     * @see DpiConstants.densityToDpi
     * @see PositionCalculator.getDPI
     */
    private val actualDPI: Float by lazy {
        positionCalculator.getDPI()
    }

    /**
     * Baseline Y 좌표 캐시
     *
     * 방안 B 구현 (보고서 섹션 5.2):
     * - renderParagraph()에서 계산한 baseline 값을 저장
     * - getCursorScreenPosition()에서 재사용하여 계산 일관성 보장
     * - 문서 변경 시 자동 초기화
     *
     * Key: Paragraph 인스턴스
     * Value: Baseline Y 좌표 (픽셀)
     */
    private val baselineCache = mutableMapOf<Paragraph, Float>()

    /**
     * 용지 배경 렌더링
     *
     * DOCUNOTE-41 Stage 3: BackgroundRenderer로 위임
     * DOCUNOTE-115 Stage 6: 다중 페이지 배경 렌더링 지원
     *
     * 책임:
     * - layoutEngine이 있으면 다중 페이지 배경 렌더링 (renderMultiPageBackground)
     * - backgroundRenderer만 있으면 단일 페이지 위임
     * - 둘 다 없으면 fallback 로직 사용 (호환성)
     *
     * 우선순위:
     * 1. backgroundRenderer + layoutEngine → 다중 페이지 배경
     * 2. backgroundRenderer만 → 단일 페이지 배경
     * 3. 둘 다 없음 → inline fallback
     *
     * @param canvas Android Canvas 객체
     * @param document 렌더링할 문서
     */
    private fun renderPageBackground(canvas: Canvas, document: Document) {
        if (backgroundRenderer != null && layoutEngine != null) {
            // DOCUNOTE-115 Stage 6: 다중 페이지 배경 렌더링
            val pages = layoutEngine.getPages()
            if (pages.isNotEmpty()) {
                val section = document.sections.firstOrNull()
                val pageWidthEMU = section?.pageSettings?.pageWidth
                if (pageWidthEMU != null) {
                    backgroundRenderer.renderMultiPageBackground(canvas, pages, pageWidthEMU)
                } else {
                    // pageSettings 조회 실패: 단일 페이지 fallback
                    backgroundRenderer.renderPageBackground(canvas, document)
                }
            } else {
                // 레이아웃 미계산 또는 빈 문서: 단일 페이지 fallback
                backgroundRenderer.renderPageBackground(canvas, document)
            }
        } else if (backgroundRenderer != null) {
            // DOCUNOTE-41 Stage 3: BackgroundRenderer 위임 (LayoutEngine 없을 때)
            backgroundRenderer.renderPageBackground(canvas, document)
        } else {
            // Fallback: 기존 로직 유지 (호환성)
            //
            // DOCUNOTE-146 Stage 6 (UDQ-1 Option A): 색상/치수 SSoT 위임.
            // BackgroundRenderer.companion 의 const 를 참조하여 직접 hex/magic 사용 제거.
            // (BackgroundRenderer 가 페이지 배경 렌더링의 주 책임 — RenderingPipeline 이 위임)
            val section = document.sections.firstOrNull() ?: return
            val pageSettings = section.pageSettings

            val pageWidthPx = CoordinateSystem.emuToPixel(pageSettings.pageWidth, actualDPI)
            val pageHeightPx = CoordinateSystem.emuToPixel(pageSettings.pageHeight, actualDPI)

            val pageLeft = 0f
            val pageTop = 0f

            val shadowPaint = Paint().apply {
                color = Color.parseColor(LegacyBackgroundRenderer.SHADOW_COLOR_HEX)
                style = Paint.Style.FILL
            }
            val shadowOffset = LegacyBackgroundRenderer.SHADOW_OFFSET_PX
            canvas.drawRect(
                pageLeft + shadowOffset,
                pageTop + shadowOffset,
                pageLeft + pageWidthPx + shadowOffset,
                pageTop + pageHeightPx + shadowOffset,
                shadowPaint
            )

            val pagePaint = Paint().apply {
                color = Color.WHITE
                style = Paint.Style.FILL
            }
            canvas.drawRect(
                pageLeft,
                pageTop,
                pageLeft + pageWidthPx,
                pageTop + pageHeightPx,
                pagePaint
            )

            val borderPaint = Paint().apply {
                color = Color.parseColor(LegacyBackgroundRenderer.BORDER_COLOR_HEX)
                style = Paint.Style.STROKE
                strokeWidth = LegacyBackgroundRenderer.BORDER_STROKE_WIDTH_PX
            }
            canvas.drawRect(
                pageLeft,
                pageTop,
                pageLeft + pageWidthPx,
                pageTop + pageHeightPx,
                borderPaint
            )
        }
    }

    /**
     * 전체 문서 렌더링
     *
     * 문서의 가시 영역을 렌더링합니다.
     *
     * @param canvas Android Canvas 객체
     * @param document 렌더링할 문서
     * @param cursorPosition 커서 위치 (null이면 커서 렌더링 안 함)
     * @param getParagraphBounds Paragraph bounds 조회 함수 (LayoutEngine 대용)
     *
     * 플로우:
     * 1. 용지 배경 렌더링
     * 2. ViewportManager로 가시 영역 Paragraph 조회
     * 3. 각 Paragraph 렌더링 (무효화된 것 또는 전체)
     * 4. 커서 렌더링
     * 5. 무효화 목록 초기화
     *
     * MVP 간소화:
     * - 모든 가시 Paragraph 렌더링 (선택적 렌더링 없음)
     * - 단순 순차 렌더링 (병렬 처리 없음)
     * - 레이어 합성 없음 (텍스트만)
     *
     * Phase 2+:
     * - 무효화된 Paragraph만 재렌더링
     * - 레이어별 렌더링 (텍스트 + 손글씨)
     * - 병렬 렌더링 (코루틴 사용)
     *
     * 주의:
     * - Canvas는 이미 화면 좌표계로 설정되어 있어야 합니다.
     * - getParagraphBounds는 LayoutEngine에서 제공되어야 합니다.
     */
    fun renderDocument(
        canvas: Canvas,
        document: Document,
        cursorPosition: DocumentPosition? = null,
        getParagraphBounds: (Paragraph) -> RectEMU
    ) {
        // 1. 용지 배경 렌더링
        renderPageBackground(canvas, document)

        // 2. 가시 영역 Paragraph 조회
        val visibleParagraphs = viewportManager.getVisibleParagraphs(document, getParagraphBounds)

        // 3. 각 Paragraph 렌더링 (텍스트 레이어)
        visibleParagraphs.forEach { paragraph ->
            val bounds = getParagraphBounds(paragraph)

            if (bounds.isEmpty()) {
                Log.w("LegacyRenderingPipeline", "Skipping paragraph with empty bounds")
                return@forEach
            }

            // MVP: 모든 Paragraph 렌더링 (무효화 무시)
            // Phase 2+: if (renderCache.isInvalidated(paragraph))
            renderParagraph(canvas, paragraph, bounds)
        }

        // 3.5. 손글씨 레이어 렌더링 (Phase 2+)
        renderHandwritingLayer(canvas, document, getParagraphBounds)

        // 3.6. 도형 레이어 렌더링 (DOCUNOTE-21 Stage 5)
        renderShapeLayer(canvas, document, getParagraphBounds)

        // 3.7. 이미지 레이어 렌더링 (DOCUNOTE-22 Stage 3)
        renderImageLayer(canvas, document, getParagraphBounds)

        // 4. 커서 렌더링 (CursorRenderer에서 SSoT 패턴으로 처리)
        // renderCursor()는 DOCUNOTE-63 Stage 4에서 deprecated됨

        // 5. 무효화 목록 초기화
        renderCache.clear()
    }

    /**
     * 단일 페이지를 그리는 진입점 (DOCUNOTE-99 Stage 7, D1 Option B + D2 + D4).
     *
     * # 책임
     *
     * 주어진 [pageInfo] 가 가리키는 1 페이지를 [canvas] 의 (0, 0)..(pageWidthPx, pageHeightPx)
     * 영역에 그린다. PDF / 단일 페이지 미리보기 / 페이지 단위 인쇄 등 "출력 단위 = 1 페이지" 인
     * 경로 전용 진입점이다.
     *
     * multi-page document 를 한 캔버스에 길게 그리는 의도라면 [renderDocumentOnly] 또는
     * [renderDocumentOnlyWithTransform] 를 사용한다 (화면 / Thumbnail 경로).
     *
     * # 동작 (wrapper 패턴 — KISS)
     *
     * 1. `canvas.save()`
     * 2. `canvas.clipRect(0, 0, pageWidthPx, pageHeightPx)` — 페이지 경계 안전망 (D2, R5)
     * 3. `canvas.translate(0, -pageOffsetYPx)` — 절대 document 좌표 → 캔버스 페이지 시작점 (0,0)
     * 4. [renderDocumentOnly] 위임 (multi-page 그리기 → translate + clipRect 로 자연 잘림)
     * 5. `canvas.restore()`
     *
     * 주의 — `translate` 는 `clipRect` **이후**에 호출되어야 한다. 그렇지 않으면 clipRect 의
     * 인자 (0, 0, pageWidthPx, pageHeightPx) 가 캔버스 좌표계 기준이라 translate 후의 좌표계와
     * 의미가 일치하지 않는다. 본 메서드의 순서는 검증된 순서이다.
     *
     * # 좌표 단위
     *
     * - 모든 px 인자는 [actualDPI] 에 의해 결정 (= [PaintPool] 의 DPI 와 동일).
     * - PDF 모드에서는 [com.starpiece.docunote.presentation.export.PdfRenderingStackFactory.PDF_DPI] = 72f
     *   이므로 px == point.
     * - Thumbnail / 화면 모드에서는 px == 디바이스 픽셀.
     *
     * # 페이지 컬링 (현재 미구현 — KISS / YAGNI)
     *
     * 본 wrapper 는 매번 document 전체를 그리고 clipRect 로 잘라낸다. 페이지 외 콘텐츠는
     * Canvas 가 자동 스킵하므로 정확성은 보장되며, 큰 문서에서의 N×M 비효율은 후속 이슈
     * (시각 회귀 자동화 동반) 로 분리한다.
     *
     * # 출력 전용 — selection / composingText 미사용
     *
     * 향후 페이지 단위 화면 미리보기에서 selection 노출이 필요하면 default 인자 추가로 OCP
     * 확장 가능. 현 단계 YAGNI.
     *
     * @param canvas 렌더링 대상 (px / pt 단위)
     * @param document 그릴 문서
     * @param pageIndex 0-based page index (검증 / 로깅 용도)
     * @param pageInfo 해당 페이지의 [PageInfo] (절대 EMU 좌표 + 페이지 크기 SSoT)
     * @param getParagraphBounds Paragraph EMU 좌표 조회 ([com.starpiece.docunote.domain.layout.LayoutEngine] 위임)
     */
    fun renderPage(
        canvas: Canvas,
        document: Document,
        pageIndex: Int,
        pageInfo: PageInfo,
        getParagraphBounds: (Paragraph) -> RectEMU
    ) {
        val firstSection = document.sections.firstOrNull() ?: run {
            Log.w(TAG, "renderPage(idx=$pageIndex) - skipped: document has no sections")
            return
        }
        val pageWidthPx = CoordinateSystem.emuToPixel(firstSection.pageSettings.pageWidth, actualDPI)
        val pageHeightPx = CoordinateSystem.emuToPixel(pageInfo.pageHeight, actualDPI)
        val pageOffsetYPx = CoordinateSystem.emuToPixel(pageInfo.pageOffsetY, actualDPI)

        Log.d(
            TAG,
            "renderPage(idx=$pageIndex, offsetY=${pageInfo.pageOffsetY}emu/${pageOffsetYPx}px, size=${pageWidthPx}x${pageHeightPx}px)"
        )

        canvas.save()
        try {
            // D2 / R5 — 페이지 경계 안전망 (손글씨/도형이 페이지 경계를 가로지를 때 다음 PDF page 누출 방지).
            // clipRect 는 translate 전 (캔버스 좌표계 기준 0..pageHeightPx) 에 적용한다.
            canvas.clipRect(0f, 0f, pageWidthPx, pageHeightPx)
            // 절대 document 좌표 → 캔버스 페이지 시작점 (0,0).
            // multi-page renderDocumentOnly 가 page N 의 콘텐츠를 절대 좌표 (pageOffsetYPx..) 에
            // 그릴 것이므로, 미리 translate(0, -pageOffsetYPx) 로 캔버스 좌표계를 page N 시작점으로 옮긴다.
            canvas.translate(0f, -pageOffsetYPx)
            // multi-page 단일 캔버스 그리기에 위임 (clipRect 가 다른 페이지 콘텐츠를 자동 잘라냄).
            renderDocumentOnly(
                canvas = canvas,
                document = document,
                getParagraphBounds = getParagraphBounds,
            )
        } finally {
            canvas.restore()
        }
    }

    /**
     * Document 텍스트만 렌더링 (커서 제외)
     *
     * # 책임 — multi-page 단일 캔버스 그리기 (DOCUNOTE-99 Stage 7, D4)
     *
     * 본 메서드는 **document 전체를 단일 캔버스에 절대 EMU 좌표로** 그린다.
     * 즉 page N 의 콘텐츠는 캔버스의 (pageOffsetYPx..pageOffsetYPx + pageHeightPx) 영역에
     * 그려진다. 캔버스의 (0..pageHeightPx) 영역에는 첫 페이지만 표시된다.
     *
     * # 사용처
     *
     * - **화면 (TextLayer)**: [renderDocumentOnlyWithTransform] 의 위임 — viewport scroll 표현.
     *   화면은 단일 Compose Canvas + `canvas.translate(-offsetY)` 로 multi-page 를 한 화면에 보여줌.
     * - **Thumbnail (CanvasThumbnailGenerator)**: 첫 페이지만 비트맵에 들어가도록 의도된 단일 페이지 사용.
     *
     * # 사용 금지 — PDF / 단일 페이지 출력 (DOCUNOTE-99 Stage 7)
     *
     * **PDF / 단일 페이지 미리보기 / 페이지 단위 인쇄 등 "출력 단위 = 1 페이지" 인 경로에서는
     * [renderPage] 를 사용한다.** 본 메서드를 PDF Canvas 에 직접 호출하면 page N 의 콘텐츠가
     * 캔버스 0..pageHeightPx 영역 밖에 그려져 PDF page 영역 밖으로 잘려 사라진다 (DOCUNOTE-99
     * 버그 보고 RCA — 모든 PDF page 가 첫 페이지 콘텐츠와 동일).
     *
     * # 설계 이력
     *
     * 하이브리드 패턴 (Phase 1.5):
     * - Document의 영속적 콘텐츠만 렌더링
     * - IME 관련 일시적 UI 상태(커서, Composing 텍스트)는 MainEditorView에서 처리
     * - 이를 통해 렌더링 순서를 완전히 제어 가능
     *
     * Phase 2: 선택 영역 추가
     * - 선택 영역 하이라이트 렌더링 (텍스트 위, 커서 아래)
     *
     * Phase 5: Composing Text Inline 렌더링 (DOCUNOTE-88 Stage 58)
     * - Composing text를 Document 렌더링 중 inline으로 렌더링
     * - baseline 재사용으로 정확도 100%
     * - anchor 불필요 (즉시 렌더링)
     *
     * 책임:
     * - 영속적인 문서 콘텐츠 렌더링
     * - 용지 배경, Paragraph, Run 렌더링
     * - 선택 영역 하이라이트 (Phase 2+)
     * - Composing Text inline 렌더링 (Phase 5+)
     * - Baseline 캐싱
     *
     * 제외:
     * - 일시적 UI 상태 (커서)
     *
     * @param canvas 렌더링 대상 Canvas
     * @param document 렌더링할 Document
     * @param getParagraphBounds Paragraph의 EMU 좌표 조회 함수
     * @param selection 선택 영역 (null이면 렌더링 안 함, Phase 2+)
     * @param composingText 조합 중인 텍스트 (Phase 5+, 빈 문자열이면 렌더링 안 함)
     * @param composingPosition Composing text 렌더링 위치 (Phase 5+, null이면 렌더링 안 함)
     *
     * 플로우:
     * 1. 용지 배경 렌더링
     * 2. 가시 영역 Paragraph 조회
     * 3. 각 Paragraph 렌더링 (baseline 캐싱 포함)
     * 4. Composing Text inline 렌더링 (Phase 5+)
     * 5. 선택 영역 렌더링 (Phase 2+)
     * 6. 무효화 목록 초기화
     *
     * 렌더링 순서 (Z-Order):
     * 1. 배경 (용지)
     * 2. 텍스트 (TextLayer, Z-Order 0)
     * 3. Composing Text (inline, Z-Order 0, Phase 5+)
     * 4. **선택 영역 하이라이트** (Phase 2, Z-Order 1)
     * 5. 커서 (최상위, MainEditorView에서 처리)
     *
     * 사용 예:
     * ```kotlin
     * override fun onDraw(canvas: Canvas) {
     *     // 1. Document 렌더링 (Pipeline 위임)
     *     pipeline.renderDocumentOnly(canvas, document, { p -> vm.getParagraphBounds(p) },
     *         vm.selectionState.value, vm.composingText, vm.composingPosition)
     *
     *     // 2. IME 상태 렌더링 (View 제어)
     *     renderIMEState(canvas, vm)
     * }
     * ```
     *
     * Phase 1.5 개선 목표:
     * - UX 일관성: Composing 텍스트가 항상 커서 앞에 표시
     * - 코드 일관성: Document vs IME 책임 분리 명확화
     * - 확장성: Selection, 툴팁 등 추가 시 패턴 유지
     */
    fun renderDocumentOnly(
        canvas: Canvas,
        document: Document,
        getParagraphBounds: (Paragraph) -> RectEMU,
        selection: com.starpiece.docunote.domain.editor.model.Selection? = null,
        composingText: String = "",
        composingPosition: DocumentPosition? = null
    ) {
        // 순차 렌더링 (텍스트 → 손글씨 → 선택 영역)
        Log.d(TAG, "renderDocumentOnly() - sequential rendering")

        // 1. 용지 배경 렌더링
        renderPageBackground(canvas, document)

        // 2-3. Paragraph 렌더링 (텍스트 레이어)
        // DOCUNOTE-115 Stage 5: ParagraphInPage 기반 렌더링 (페이지 분할 대응)
        val pages = layoutEngine?.getPages()
        if (pages != null && pages.isNotEmpty()) {
            // ParagraphInPage 기반 렌더링 (다중 줄, 페이지 분할 지원)
            renderParagraphsByPages(canvas, pages, getParagraphBounds, composingText, composingPosition)
        } else {
            // Fallback: 기존 visibleParagraphs 기반 렌더링
            val visibleParagraphs = viewportManager.getVisibleParagraphs(document, getParagraphBounds)
            Log.d(TAG, "renderDocumentOnly() - fallback: visibleParagraphs=${visibleParagraphs.size}")

            visibleParagraphs.forEach { paragraph ->
                val bounds = getParagraphBounds(paragraph)
                if (bounds.isEmpty()) {
                    Log.w(TAG, "renderDocumentOnly() - skipping paragraph with empty bounds")
                    return@forEach
                }
                val paragraphToRender = if (shouldInjectComposing(paragraph, composingPosition, composingText)) {
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "[Stage 70] Injecting composing text: '$composingText'")
                    }
                    injectComposingText(paragraph, composingText, composingPosition!!)
                } else {
                    paragraph
                }
                renderParagraph(canvas, paragraphToRender, bounds)
            }
        }

        // 3.5. 손글씨 레이어 렌더링 (Phase 2+)
        renderHandwritingLayer(canvas, document, getParagraphBounds)

        // 3.55. 도형 레이어 렌더링 (DOCUNOTE-21 Stage 5)
        renderShapeLayer(canvas, document, getParagraphBounds)

        // 3.56. 이미지 레이어 렌더링 (DOCUNOTE-22 Stage 3)
        renderImageLayer(canvas, document, getParagraphBounds)

        // 3.6. 선택 영역 렌더링 (Phase 2+)
        // Phase 2 MVP: Single selection만 지원
        if (selection is Selection.Single) {
            val sel = selection
            if (!sel.isEmpty) {
                // Paragraph의 baseline Y 좌표 가져오기 (캐시에서)
                val baselineY = getBaselineY(sel.paragraph)

                if (baselineY != null) {
                    // baseline 정보가 있으면 선택 영역 렌더링
                    // (renderParagraph에서 baseline이 캐싱되어 있어야 함)

                    // Paragraph의 EMU 좌표 얻기
                    val bounds = getParagraphBounds(sel.paragraph)
                    val topLeft = positionCalculator.documentToScreenPixel(bounds.left, bounds.top)

                    // Canvas 상태 저장
                    canvas.save()

                    // Paragraph 시작점으로 translate
                    canvas.translate(topLeft.x, 0f)

                    // 선택 영역 렌더링 (baseline Y 전달)
                    selectionRenderer.renderSelection(canvas, sel, baselineY)

                    // Canvas 상태 복원
                    canvas.restore()

                    Log.d("LegacyRenderingPipeline", "renderDocumentOnly() - selection rendered at baselineY=$baselineY")
                } else {
                    Log.w("LegacyRenderingPipeline", "renderDocumentOnly() - baseline not cached for selected paragraph, skipping selection rendering")
                }
            }
        }

        // 4. 무효화 목록 초기화
        renderCache.clear()
    }

    /**
     * Document 렌더링 (Transform 적용 버전)
     *
     * v1.1 Update (DOCUNOTE-101 Stage 6):
     * - TransformState를 받아 Canvas 변환 적용
     *
     * Canvas Transform 적용 순서:
     * 1. canvas.save()
     * 2. canvas.scale(transformState.scale, transformState.scale)
     * 3. canvas.translate(-transformState.offsetX, -transformState.offsetY)
     * 4. 콘텐츠 렌더링 (Content 좌표계)
     * 5. canvas.restore()
     *
     * @param canvas 렌더링 대상 Canvas
     * @param document 렌더링할 Document
     * @param getParagraphBounds Paragraph의 EMU 좌표 조회 함수
     * @param transformState Transform state for zoom/pan
     * @param selection 선택 영역 (null이면 렌더링 안 함, Phase 2+)
     * @param composingText 조합 중인 텍스트 (Phase 5+, 빈 문자열이면 렌더링 안 함)
     * @param composingPosition Composing text 렌더링 위치 (Phase 5+, null이면 렌더링 안 함)
     *
     * 사용 예:
     * ```kotlin
     * val transformState = viewportManager.getCurrentTransform()
     * pipeline.renderDocumentOnlyWithTransform(canvas, document, getParagraphBounds, transformState)
     * ```
     */
    fun renderDocumentOnlyWithTransform(
        canvas: Canvas,
        document: Document,
        getParagraphBounds: (Paragraph) -> RectEMU,
        transformState: TransformState,
        selection: com.starpiece.docunote.domain.editor.model.Selection? = null,
        composingText: String = "",
        composingPosition: DocumentPosition? = null
    ) {
        // 순차 렌더링 (TransformState 적용)
        Log.d(TAG, "renderDocumentOnlyWithTransform() - sequential rendering with transform: scale=${transformState.scale}")

        // Apply transform if not identity
        val hasTransform = !transformState.isIdentity()
        if (hasTransform) {
            canvas.save()
            canvas.scale(transformState.scale, transformState.scale)
            canvas.translate(-transformState.offsetX, -transformState.offsetY)
            Log.d(TAG, "renderDocumentOnlyWithTransform() - applied transform: scale=${transformState.scale}, offset=(${transformState.offsetX}, ${transformState.offsetY})")
        }

        // 1. 용지 배경 렌더링
        renderPageBackground(canvas, document)

        // 2-3. Paragraph 렌더링 (텍스트 레이어)
        // DOCUNOTE-115 Stage 5: ParagraphInPage 기반 렌더링 (페이지 분할 대응)
        val pages = layoutEngine?.getPages()
        if (pages != null && pages.isNotEmpty()) {
            // ParagraphInPage 기반 렌더링 (다중 줄, 페이지 분할 지원)
            renderParagraphsByPages(canvas, pages, getParagraphBounds, composingText, composingPosition)
        } else {
            // Fallback: 기존 visibleParagraphs 기반 렌더링 (layoutEngine 미주입 시)
            val visibleParagraphs = viewportManager.getVisibleParagraphs(document, getParagraphBounds)
            Log.d(TAG, "renderDocumentOnlyWithTransform() - fallback: visibleParagraphs=${visibleParagraphs.size}")

            visibleParagraphs.forEach { paragraph ->
                val bounds = getParagraphBounds(paragraph)
                if (bounds.isEmpty()) {
                    Log.w(TAG, "renderDocumentOnlyWithTransform() - skipping paragraph with empty bounds")
                    return@forEach
                }
                val paragraphToRender = if (shouldInjectComposing(paragraph, composingPosition, composingText)) {
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "[Transform] Injecting composing text: '$composingText'")
                    }
                    injectComposingText(paragraph, composingText, composingPosition!!)
                } else {
                    paragraph
                }
                renderParagraph(canvas, paragraphToRender, bounds)
            }
        }

        // 3.5. 손글씨 레이어 렌더링 (Phase 2+)
        renderHandwritingLayer(canvas, document, getParagraphBounds)

        // 3.55. 도형 레이어 렌더링 (DOCUNOTE-21 Stage 5)
        renderShapeLayer(canvas, document, getParagraphBounds)

        // 3.56. 이미지 레이어 렌더링 (DOCUNOTE-22 Stage 3)
        renderImageLayer(canvas, document, getParagraphBounds)

        // Restore canvas if transform was applied
        if (hasTransform) {
            canvas.restore()
        }

        // 3.6. 선택 영역 렌더링 (Phase 2+) - Transform 복원 후
        // 선택 영역은 Screen 좌표계로 렌더링하므로 Transform 밖에서 처리
        renderSelectionWithTransform(canvas, selection, getParagraphBounds, transformState)

        // 4. 무효화 목록 초기화
        renderCache.clear()
    }

    /**
     * 선택 영역 렌더링 (Transform 적용 버전)
     *
     * v1.1 Update (DOCUNOTE-101 Stage 6):
     * - Transform 적용 상태에서 선택 영역 렌더링
     * - 선택 영역은 Content 좌표계로 렌더링되므로 Transform 적용 필요
     *
     * @param canvas Android Canvas 객체
     * @param selection 선택 영역 (null이면 렌더링 안 함)
     * @param getParagraphBounds Paragraph의 EMU 좌표 조회 함수
     * @param transformState Transform state for zoom/pan
     */
    private fun renderSelectionWithTransform(
        canvas: Canvas,
        selection: Selection?,
        getParagraphBounds: (Paragraph) -> RectEMU,
        transformState: TransformState
    ) {
        if (selection !is Selection.Single) return
        if (selection.isEmpty) return

        // Paragraph의 baseline Y 좌표 가져오기 (캐시에서, 또는 즉시 계산)
        val baselineY = getBaselineY(selection.paragraph) ?: run {
            val bounds = getParagraphBounds(selection.paragraph)
            if (bounds.isEmpty()) return
            val calculated = calculateBaselineY(selection.paragraph, bounds)
            baselineCache[selection.paragraph] = calculated
            Log.d(TAG, "renderSelectionWithTransform() - baseline calculated on-the-fly: $calculated")
            calculated
        }

        val bounds = getParagraphBounds(selection.paragraph)
        if (bounds.isEmpty()) {
            Log.w(TAG, "renderSelectionWithTransform() - empty bounds for selected paragraph, skipping")
            return
        }

        val topLeft = positionCalculator.documentToScreenPixel(bounds.left, bounds.top)

        // Apply transform for selection rendering
        val hasTransform = !transformState.isIdentity()
        if (hasTransform) {
            canvas.save()
            canvas.scale(transformState.scale, transformState.scale)
            canvas.translate(-transformState.offsetX, -transformState.offsetY)
        }

        // Canvas 상태 저장
        canvas.save()

        // Paragraph 시작점으로 translate
        canvas.translate(topLeft.x, 0f)

        // 선택 영역 렌더링 (baseline Y 전달)
        selectionRenderer.renderSelection(canvas, selection, baselineY)

        // Canvas 상태 복원
        canvas.restore()

        // Restore transform
        if (hasTransform) {
            canvas.restore()
        }

        Log.d(TAG, "renderSelectionWithTransform() - selection rendered at baselineY=$baselineY")
    }

    /**
     * 현재 ViewportManager의 TransformState 조회
     *
     * v1.1 Update (DOCUNOTE-101 Stage 6):
     * - EditorCanvas에서 TransformState를 조회하는 편의 메서드
     *
     * @return 현재 TransformState
     */
    fun getCurrentTransform(): TransformState {
        return viewportManager.getCurrentTransform()
    }

    /**
     * ViewportManager 접근자 (DOCUNOTE-101 Stage 7 Bug Fix)
     *
     * UnifiedGestureLayer에서 줌/패닝 제스처 처리를 위해
     * ViewportManager에 접근해야 합니다.
     *
     * Usage:
     * ```kotlin
     * val viewportManager = renderingViewModel.renderingPipeline.getViewportManager()
     * viewportManager.zoom(zoomChange, centroid.x, centroid.y)
     * viewportManager.pan(deltaX, deltaY)
     * ```
     *
     * @return ViewportManager 인스턴스
     */
    fun getViewportManager(): ViewportManager = viewportManager

    /**
     * Paragraph의 baseline Y 좌표 계산
     *
     * Paragraph의 경계 영역으로부터 baseline 위치를 계산합니다.
     * - 내부: renderParagraph()에서 캐싱 전 계산
     * - 외부: composing text 위치 계산 시 fallback
     *
     * @param paragraph 대상 Paragraph (현재 미사용, Phase 2+에서 Run 기반 계산 시 필요)
     * @param bounds Paragraph의 EMU 좌표 경계
     * @return Baseline Y 좌표 (픽셀)
     *
     * Stage 48 개선:
     * - FontMetrics 기반 정확한 baseline 계산
     * - baseline = top + abs(fontMetrics.ascent)
     * - 정확도: ±0% (실제 폰트 측정값 사용)
     *
     * Phase 2+ 개선 방향:
     * - Run별 서로 다른 폰트 크기 고려
     * - 줄바꿈 시 각 줄의 baseline 개별 계산
     *
     * 주의사항:
     * - bounds가 비어있으면 0f 반환 (호출자가 bounds 검증 권장)
     * - actualDPI 멤버 변수 사용 (DPI 일관성 보장)
     * - 첫 번째 Run의 서식을 기준으로 baseline 계산 (단일 라인 가정)
     */
    fun calculateBaselineY(paragraph: Paragraph, bounds: RectEMU): Float {
        if (bounds.isEmpty()) {
            Log.w("LegacyRenderingPipeline", "calculateBaselineY: empty bounds")
            return 0f
        }

        val topLeft = positionCalculator.documentToScreenPixel(bounds.left, bounds.top)

        // Stage 48: FontMetrics 기반 정확한 baseline 계산
        // 첫 번째 Run의 서식을 사용 (MVP: 단일 라인 가정)
        val firstRun = paragraph.runs.filterIsInstance<Run>().firstOrNull()
        val baselineY = if (firstRun != null) {
            // Run의 서식으로 FontMetrics 획득
            val fontMetrics = textRenderer.getFontMetrics(firstRun.format)
            // baseline = top + abs(ascent)
            topLeft.y + kotlin.math.abs(fontMetrics.ascent)
        } else {
            // Run이 없으면 기본 서식 사용
            val defaultFormat = com.starpiece.docunote.domain.document.model.TextFormat()
            val fontMetrics = textRenderer.getFontMetrics(defaultFormat)
            topLeft.y + kotlin.math.abs(fontMetrics.ascent)
        }

        Log.d("LegacyRenderingPipeline", "calculateBaselineY() - baselineY=$baselineY (top=${topLeft.y}, FontMetrics-based)")

        return baselineY
    }

    /**
     * 단일 Paragraph 렌더링 (다중 줄 지원)
     *
     * DOCUNOTE-115 Stage 5: LineInfo 기반 줄별 렌더링.
     * LayoutEngine에서 ParagraphLineLayout을 가져와 줄별로 렌더링한다.
     * lineLayout이 null이면 기존 단일 줄 렌더링(renderParagraphLegacy)으로 fallback.
     *
     * @param canvas Android Canvas 객체
     * @param paragraph 렌더링할 Paragraph
     * @param bounds Paragraph의 EMU 좌표 경계 (Document 좌표계)
     * @param startLine 렌더링할 시작 줄 인덱스 (0-based, inclusive, 페이지 분할 시 사용)
     * @param endLine 렌더링할 끝 줄 인덱스 (exclusive, Int.MAX_VALUE이면 모든 줄)
     * @param lineYOffsetPixel 줄 렌더링 시작 Y 오프셋 보정값 (pixel, 페이지 분할 시 사용)
     * @return 마지막 줄의 Baseline Y 좌표 (픽셀)
     *
     * 렌더링 흐름:
     * 1. LayoutEngine에서 lineLayout 조회
     * 2. null이면 renderParagraphLegacy() fallback
     * 3. lineLayout이 있으면 startLine~endLine 범위의 줄을 순회
     * 4. 각 줄의 정렬(LEFT/CENTER/RIGHT/JUSTIFY) 적용
     * 5. 각 줄의 segment(LineSegment)를 TextRenderer.renderRunSegment()로 렌더링
     * 6. Baseline 캐시 갱신
     */
    fun renderParagraph(
        canvas: Canvas,
        paragraph: Paragraph,
        bounds: RectEMU,
        startLine: Int = 0,
        endLine: Int = Int.MAX_VALUE,
        lineYOffsetPixel: Float = 0f
    ): Float {
        // 레이아웃 미계산 시 스킵
        if (bounds.isEmpty()) {
            Log.w(TAG, "renderParagraph() - empty bounds")
            return 0f
        }

        // LayoutEngine에서 lineLayout 조회
        val lineLayout = resolveLineLayout(paragraph)

        if (lineLayout == null) {
            // fallback: 기존 단일 줄 렌더링
            return renderParagraphLegacy(canvas, paragraph, bounds)
        }

        // 실제 endLine 결정 (lineCount 초과 방지)
        val effectiveEndLine = endLine.coerceAtMost(lineLayout.lineCount)

        // 줄이 없거나 범위가 유효하지 않으면 스킵
        if (startLine >= effectiveEndLine || lineLayout.lines.isEmpty()) {
            val fallbackBaselineY = calculateBaselineY(paragraph, bounds)
            baselineCache[paragraph] = fallbackBaselineY
            Log.d(TAG, "renderParagraph() - no lines to render (startLine=$startLine, endLine=$effectiveEndLine)")
            return fallbackBaselineY
        }

        // 화면 좌표 계산
        val viewportState = com.starpiece.docunote.domain.layout.ViewportState(
            viewport = viewportManager.getViewport().toRectangle2D(),
            dpi = actualDPI
        )
        val position = positionCalculator.getParagraphScreenPosition(bounds, viewportState)
        val paragraphStartX = position.x
        val paragraphTopY = position.y

        // 콘텐츠 너비 (정렬 계산용)
        val contentWidthPixel = CoordinateSystem.emuToPixel(
            bounds.right - bounds.left, actualDPI
        )

        // startLine까지의 Y 오프셋 계산 (EMU -> Pixel)
        val startLineTopOffsetEMU = lineLayout.getLineTopOffset(startLine)
        val startLineTopOffsetPixel = CoordinateSystem.emuToPixel(startLineTopOffsetEMU, actualDPI)

        // 현재 Y 좌표: paragraph 상단 + lineYOffsetPixel 보정 (페이지 분할 시 사용)
        // lineYOffsetPixel이 0이면 (전체 렌더링) paragraphTopY + startLine까지의 오프셋
        var currentY = if (lineYOffsetPixel != 0f) {
            lineYOffsetPixel
        } else {
            paragraphTopY + startLineTopOffsetPixel
        }
        var lastBaselineY = currentY

        for (lineIdx in startLine until effectiveEndLine) {
            val line = lineLayout.lines[lineIdx]
            val baselineY = currentY + CoordinateSystem.emuToPixel(line.baselineOffset, actualDPI)

            // 정렬 적용
            val lineWidthPixel = CoordinateSystem.emuToPixel(line.width, actualDPI)
            val lineStartX = when (paragraph.format.alignment) {
                TextAlignment.LEFT -> paragraphStartX
                TextAlignment.CENTER -> paragraphStartX + (contentWidthPixel - lineWidthPixel) / 2f
                TextAlignment.RIGHT -> paragraphStartX + contentWidthPixel - lineWidthPixel
                TextAlignment.JUSTIFY -> paragraphStartX  // JUSTIFY는 LEFT와 동일 (Phase 3+에서 구현)
            }

            var currentX = lineStartX

            for (segment in line.segments) {
                val text = segment.text
                if (text.isEmpty()) continue

                // Run의 서식으로 segment 텍스트 렌더링
                textRenderer.renderRunSegment(canvas, segment.run, text, currentX, baselineY)
                currentX += CoordinateSystem.emuToPixel(segment.widthEMU, actualDPI)
            }

            lastBaselineY = baselineY
            currentY += CoordinateSystem.emuToPixel(line.lineHeight, actualDPI)
        }

        // Baseline 캐시 저장 (첫 줄의 baseline, 전체 렌더링 시)
        if (startLine == 0) {
            val firstLineBaseline = if (lineLayout.lines.isNotEmpty()) {
                paragraphTopY + CoordinateSystem.emuToPixel(lineLayout.lines[0].baselineOffset, actualDPI)
            } else {
                paragraphTopY
            }
            baselineCache[paragraph] = firstLineBaseline
        } else {
            // 페이지 분할 시: 현재 페이지에서의 첫 줄 baseline 캐시
            baselineCache[paragraph] = lastBaselineY
        }

        Log.d(TAG, "renderParagraph() - multiline: lines[$startLine..$effectiveEndLine), lastBaseline=$lastBaselineY")

        return lastBaselineY
    }

    /**
     * Paragraph의 lineLayout을 결정하는 헬퍼
     *
     * composing text가 주입된 Paragraph(_composing suffix)인 경우
     * lineBreaker로 즉석 재계산한다.
     * 일반 Paragraph는 LayoutEngine 캐시에서 조회한다.
     *
     * @param paragraph 대상 Paragraph
     * @return ParagraphLineLayout 또는 null
     */
    private fun resolveLineLayout(paragraph: Paragraph): ParagraphLineLayout? {
        // composing text가 주입된 임시 Paragraph인지 확인
        if (paragraph.id.raw.endsWith("_composing") && lineBreaker != null && layoutEngine != null) {
            // 원본 Paragraph의 lineLayout에서 contentWidth를 추정하기 위해
            // LayoutEngine의 페이지 설정 사용
            val pages = layoutEngine.getPages()
            if (pages.isNotEmpty()) {
                // DOCUNOTE-153 Stage 5: v2 시그니처 정합 — String → ParagraphId wrap.
                // composing paragraph 의 originalId 추출 (composing suffix 제거).
                val originalId = com.starpiece.docunote.domain.document.model.ParagraphId(
                    paragraph.id.raw.removeSuffix("_composing")
                )
                // 원본 paragraph 의 lineLayout 조회 (v1 호환 wrapper — internal lastLayoutDocument 활용)
                @Suppress("DEPRECATION")
                val originalLayout = layoutEngine.getLineLayout(originalId)
                if (originalLayout != null) {
                    // 원본 paragraph 의 bounds 로 contentWidth 계산 (v1 호환 wrapper 활용)
                    val originalBounds = try {
                        layoutEngine.getParagraphBounds(originalId)
                    } catch (e: Exception) {
                        null
                    }
                    // bounds 에서 contentWidth 계산
                    if (originalBounds != null && !originalBounds.isEmpty()) {
                        val contentWidthEMU = originalBounds.right - originalBounds.left
                        return lineBreaker.calculateLineLayout(paragraph, contentWidthEMU, actualDPI)
                    }
                }
            }
            // contentWidth를 알 수 없는 경우 null fallback (legacy 렌더링)
            return null
        }

        // 일반 Paragraph: LayoutEngine 캐시에서 조회 (v1 호환 wrapper — DOCUNOTE-153 Stage 5)
        @Suppress("DEPRECATION")
        return layoutEngine?.getLineLayout(paragraph.id)
    }

    /**
     * 기존 단일 줄 렌더링 (Legacy fallback)
     *
     * DOCUNOTE-115 Stage 5: lineLayout이 null일 때 사용하는 fallback.
     * 기존 renderParagraph()의 원본 로직을 그대로 유지한다.
     * LayoutEngine 또는 ILineBreaker가 미주입된 환경에서 100% 호환.
     *
     * @param canvas Android Canvas 객체
     * @param paragraph 렌더링할 Paragraph
     * @param bounds Paragraph의 EMU 좌표 경계
     * @return Baseline Y 좌표 (픽셀)
     */
    private fun renderParagraphLegacy(
        canvas: Canvas,
        paragraph: Paragraph,
        bounds: RectEMU
    ): Float {
        // 레이아웃 미계산 시 스킵
        if (bounds.isEmpty()) {
            Log.w(TAG, "renderParagraphLegacy() - empty bounds")
            return 0f
        }

        val baselineY = calculateBaselineY(paragraph, bounds)

        // Baseline 캐시에 저장 (빈 Paragraph도 포함)
        baselineCache[paragraph] = baselineY

        // Run이 없으면 렌더링 스킵 (baseline은 이미 캐시됨)
        if (paragraph.runs.isEmpty()) {
            Log.d(TAG, "renderParagraphLegacy() - no runs, baseline cached: $baselineY")
            return baselineY
        }

        val viewportState = com.starpiece.docunote.domain.layout.ViewportState(
            viewport = viewportManager.getViewport().toRectangle2D(),
            dpi = actualDPI
        )
        val position = positionCalculator.getParagraphScreenPosition(bounds, viewportState)
        val paragraphStartX = position.x

        val firstRunText = paragraph.runs.filterIsInstance<Run>().firstOrNull()?.text ?: "(empty)"
        Log.d(TAG, "renderParagraphLegacy() - text='$firstRunText', paragraphStartX=$paragraphStartX, baselineY=$baselineY, runs=${paragraph.runs.size}")

        // 현재 X 위치 (Run 누적)
        var currentX = paragraphStartX

        // 각 Run 렌더링
        paragraph.runs.forEach { element ->
            if (element is Run) {
                if (element.text.isEmpty()) {
                    Log.d(TAG, "Skipping empty Run at currentX=$currentX")
                    return@forEach
                }

                textRenderer.renderRun(canvas, element, currentX, baselineY)

                val runSize = textRenderer.measureText(element, actualDPI)
                val runWidthPixel = CoordinateSystem.emuToPixel(
                    runSize.width,
                    actualDPI
                )

                currentX += runWidthPixel
            }
        }

        return baselineY
    }

    /**
     * ParagraphInPage 기반 Paragraph 렌더링
     *
     * DOCUNOTE-115 Stage 5: 페이지 목록에서 ParagraphInPage를 순회하며
     * 각 항목의 startLine/endLine에 따라 부분 줄만 렌더링한다.
     * 같은 Paragraph가 여러 페이지에 분할된 경우 각 페이지에서
     * 해당 줄 범위만 렌더링.
     *
     * @param canvas Android Canvas 객체
     * @param pages 페이지 목록 (LayoutEngine.getPages())
     * @param getParagraphBounds Paragraph의 EMU 좌표 조회 함수
     * @param composingText 조합 중인 텍스트
     * @param composingPosition Composing text 위치
     */
    private fun renderParagraphsByPages(
        canvas: Canvas,
        pages: List<com.starpiece.docunote.domain.layout.model.PageInfo>,
        getParagraphBounds: (Paragraph) -> RectEMU,
        composingText: String,
        composingPosition: DocumentPosition?
    ) {
        var totalParagraphsRendered = 0

        for (page in pages) {
            for (pip in page.paragraphs) {
                val paragraph = pip.paragraph
                val bounds = getParagraphBounds(paragraph)

                if (bounds.isEmpty()) {
                    Log.w(TAG, "renderParagraphsByPages() - skipping paragraph with empty bounds on page ${page.pageNumber}")
                    continue
                }

                // Composing text 주입 처리
                val paragraphToRender = if (shouldInjectComposing(paragraph, composingPosition, composingText)) {
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "[PIP] Injecting composing text: '$composingText' on page ${page.pageNumber}")
                    }
                    injectComposingText(paragraph, composingText, composingPosition!!)
                } else {
                    paragraph
                }

                // ParagraphInPage의 startLine/endLine으로 부분 줄 렌더링
                // boundsInPage의 top이 이 부분 paragraph의 페이지 내 Y 좌표를 나타냄
                val pipBoundsTop = pip.boundsInPage.top
                val pipBoundsLeft = pip.boundsInPage.left
                val pipBoundsRight = pip.boundsInPage.right

                // pip의 boundsInPage를 이용하여 렌더링할 영역의 bounds 생성
                // 페이지 내 bounds를 document 좌표계로 변환하기 위해:
                // boundsInPage.top은 page content area 기준이므로
                // document Y = pageOffsetY + boundsInPage.top
                val documentBoundsForPip = RectEMU(
                    left = bounds.left,  // X 좌표는 원본 paragraph와 동일
                    top = page.pageOffsetY + pipBoundsTop,
                    right = bounds.right,
                    bottom = page.pageOffsetY + pipBoundsTop + (pip.boundsInPage.bottom - pipBoundsTop)
                )

                renderParagraph(
                    canvas = canvas,
                    paragraph = paragraphToRender,
                    bounds = documentBoundsForPip,
                    startLine = pip.startLine,
                    endLine = pip.endLine
                )
                totalParagraphsRendered++
            }
        }

        Log.d(TAG, "renderParagraphsByPages() - rendered $totalParagraphsRendered paragraph entries across ${pages.size} pages")
    }

    /**
     * Composing Text 주입 여부 판단 (DOCUNOTE-88 Stage 70)
     *
     * renderDocumentOnly()에서 특정 Paragraph에 composing text를 주입할지 여부를 판단합니다.
     * True Inline 방식의 가드 조건입니다.
     *
     * 판단 기준:
     * - composingText가 비어있지 않음
     * - composingPosition이 null이 아님
     * - 현재 paragraph가 composingPosition의 target paragraph와 동일
     *
     * @param paragraph 현재 렌더링할 Paragraph
     * @param composingPosition Composing text의 위치 정보 (null이면 false)
     * @param composingText 조합 중인 텍스트 (빈 문자열이면 false)
     * @return Composing text를 주입해야 하면 true, 아니면 false
     */
    private fun shouldInjectComposing(
        paragraph: Paragraph,
        composingPosition: DocumentPosition?,
        composingText: String
    ): Boolean {
        return composingText.isNotEmpty() &&
               composingPosition != null &&
               composingPosition.paragraph == paragraph
    }

    /**
     * Composing Text을 Paragraph에 삽입하여 새 Paragraph 반환 (DOCUNOTE-88 Stage 69)
     *
     * renderDocumentOnly()에서 composing text가 있을 때 호출되며,
     * 임시 Paragraph를 생성하여 즉시 렌더링하기 위한 helper 메서드입니다.
     *
     * 설계 원칙 (v2):
     * - DRY: paragraph.mapToRun() 재사용 (새로운 메서드 생성 금지)
     * - Format 상속: composing run이 target run의 모든 format 상속 + underline=true
     * - Null 처리: mapToRun()이 null 반환할 수 있음 (빈 paragraph)
     * - 단순화: buildList{}로 elements 재구성, case 분리 없음
     *
     * 알고리즘:
     * 1. mapToRun()으로 (nullableRun, runOffset) 획득
     * 2. Null 처리: nullableRun이 null이면 빈 Run 생성
     * 3. ComposingRun 생성 (targetRun.format.copy(underline=true))
     * 4. Run 분할 (beforeRun, afterRun)
     * 5. elements 재구성 (buildList 사용)
     * 6. 새 Paragraph 반환
     *
     * 주의:
     * - renderParagraph() (line 594-597)가 빈 Run을 스킵하므로 case 분리 불필요
     * - offset이 범위 초과면 mapToRun()이 require() 예외 발생
     * - 반환된 Paragraph는 임시 객체 (id="_composing" suffix)
     *
     * @param paragraph 원본 Paragraph
     * @param composingText 삽입할 composing text
     * @param composingPosition Composing text 위치 (offset, paragraph, run 정보 포함)
     * @return Composing text가 삽입된 새 Paragraph
     * @throws IllegalArgumentException composingPosition.offset이 범위 초과 시
     */
    private fun injectComposingText(
        paragraph: Paragraph,
        composingText: String,
        composingPosition: DocumentPosition
    ): Paragraph {
        // 1. Run 매핑 (DRY: domain 메서드 재사용)
        val offset = composingPosition.offset
        val (nullableRun, runOffset) = paragraph.mapToRun(offset)

        // Null 처리: 빈 Paragraph인 경우
        val targetRun = nullableRun ?: Run(
            id = java.util.UUID.randomUUID().toString(),
            text = "",
            format = SimpleTextFormat().toTextFormat()
        )

        // 2. ComposingRun 생성 (모든 서식 상속 + underline=true)
        val composingRun = Run(
            id = java.util.UUID.randomUUID().toString(),
            text = composingText,
            format = targetRun.format.copy(underline = true)
        )

        // 3. Run 분할 (단순화: 항상 분할, renderParagraph()가 빈 Run 스킵)
        val beforeRun = targetRun.copy(
            text = targetRun.text.substring(0, runOffset)
        )
        val afterRun = targetRun.copy(
            text = targetRun.text.substring(runOffset)
        )

        // 4. elements 리스트 재구성 (buildList 사용, case 분리 없음)
        val targetIndex = paragraph.elements.indexOfFirst { it === nullableRun }

        val newElements = buildList {
            // Before target: targetIndex 이전의 모든 요소
            if (targetIndex >= 0) {
                addAll(paragraph.elements.subList(0, targetIndex))
            } else {
                // targetIndex < 0: nullableRun이 elements에 없음 (null이거나 DrawingElement 등)
                // 모든 요소 추가
                addAll(paragraph.elements)
            }

            // Split runs (case 분리 없음)
            add(beforeRun)
            add(composingRun)
            add(afterRun)

            // After target
            if (targetIndex >= 0 && targetIndex + 1 < paragraph.elements.size) {
                addAll(paragraph.elements.subList(targetIndex + 1, paragraph.elements.size))
            }
        }

        // 5. 새 Paragraph 반환
        return Paragraph(
            id = paragraph.id + "_composing",
            format = paragraph.format,
            _elements = newElements.toMutableList()
        )
    }

    /**
     * 손글씨 레이어 렌더링
     *
     * Document의 모든 DrawingElement를 렌더링합니다.
     *
     * Phase 2: 기본 구현
     * - 모든 Section, Paragraph를 순회
     * - DrawingElement를 찾아서 HandwritingRenderer에 위임
     * - 뷰포트 밖 요소는 스킵 (최적화)
     *
     * Phase 3+:
     * - 레이어별 Z-order 지원
     * - 선택된 요소 하이라이트
     * - 그림자 효과
     *
     * @param canvas Android Canvas 객체
     * @param document 렌더링할 문서
     * @param getParagraphBounds Paragraph bounds 조회 함수
     *
     * 주의:
     * - handwritingRenderer가 null이면 아무것도 렌더링하지 않습니다 (Phase 1 호환성)
     * - DrawingElement의 bounds가 뷰포트와 겹치는 것만 렌더링 (최적화)
     */
    private fun renderHandwritingLayer(
        canvas: Canvas,
        document: Document,
        getParagraphBounds: (Paragraph) -> RectEMU
    ) {
        // handwritingRenderer가 없으면 스킵 (Phase 1 호환성)
        if (handwritingRenderer == null) {
            return
        }

        Log.d("LegacyRenderingPipeline", "renderHandwritingLayer() - start")

        var drawingElementCount = 0

        // 모든 Section, Paragraph를 순회
        document.sections.forEach { section ->
            section.paragraphs.forEach { paragraph ->
                // Paragraph의 모든 요소 검사
                paragraph.elements.forEach { element ->
                    // DrawingElement만 처리
                    if (element is DrawingElement) {
                        // 빈 DrawingElement 스킵
                        if (element.isEmpty()) {
                            return@forEach
                        }

                        // DrawingElement 렌더링
                        try {
                            handwritingRenderer.renderDrawingElement(canvas, element)
                            drawingElementCount++

                            Log.d("LegacyRenderingPipeline", "Rendered DrawingElement: id=${element.id}, strokes=${element.getStrokeCount()}")
                        } catch (e: Exception) {
                            Log.e("LegacyRenderingPipeline", "Failed to render DrawingElement: ${element.id}", e)
                        }
                    }
                }
            }
        }

        Log.d("LegacyRenderingPipeline", "renderHandwritingLayer() - completed, drawingElements=$drawingElementCount")
    }

    /**
     * 도형 레이어 렌더링 (DOCUNOTE-21 Stage 5)
     *
     * Document를 순회하여 모든 [ShapeElement]를 [shapeRenderer]에 위임합니다.
     * [renderHandwritingLayer] 패턴과 동일한 구조를 따릅니다.
     *
     * 호출 시점: renderDocument(), renderDocumentOnly(), renderDocumentOnlyWithTransform() 내부,
     *           renderHandwritingLayer() 이후 (Canvas Transform 적용 상태)
     *
     * 역호환성: shapeRenderer가 null이면 아무것도 렌더링하지 않습니다. (Phase 1/2 호환)
     *
     * @param canvas Android Canvas 객체
     * @param document 렌더링할 문서
     * @param getParagraphBounds Paragraph bounds 조회 함수
     */
    private fun renderShapeLayer(
        canvas: Canvas,
        document: Document,
        getParagraphBounds: (Paragraph) -> RectEMU
    ) {
        // shapeRenderer가 없으면 스킵 (Phase 1/2 호환성)
        if (shapeRenderer == null) {
            return
        }

        var shapeCount = 0

        // 모든 Section, Paragraph를 순회
        document.sections.forEach { section ->
            section.paragraphs.forEach { paragraph ->
                // Paragraph의 모든 요소 검사
                paragraph.elements.forEach { element ->
                    // ShapeElement만 처리
                    if (element is ShapeElement) {
                        // 빈 bounds의 ShapeElement 스킵
                        if (element.bounds.isEmpty()) {
                            return@forEach
                        }

                        // ShapeElement 렌더링
                        try {
                            shapeRenderer.renderShapeElement(canvas, element)
                            shapeCount++
                        } catch (e: Exception) {
                            Log.e(TAG, "Failed to render ShapeElement: ${element.id}", e)
                        }
                    }
                }
            }
        }

        if (shapeCount > 0) {
            Log.d(TAG, "renderShapeLayer() - completed, shapes=$shapeCount")
        }
    }

    /**
     * 이미지 레이어 렌더링 (DOCUNOTE-22 Stage 3)
     *
     * Document의 모든 Paragraph를 순회하며 ImageElement를 렌더링합니다.
     * imageRenderer가 없으면 스킵합니다 (Phase 1/2 호환성).
     *
     * 패턴 참조: [renderShapeLayer] (동일한 Document 순회 구조)
     *
     * 렌더링 순서: 도형 레이어 이후, 커서 레이어 이전
     *
     * @param canvas Android Canvas 객체
     * @param document 렌더링할 Document
     * @param getParagraphBounds Paragraph bounds 조회 함수
     */
    private fun renderImageLayer(
        canvas: Canvas,
        document: Document,
        getParagraphBounds: (Paragraph) -> RectEMU
    ) {
        // imageRenderer가 없으면 스킵 (역호환)
        if (imageRenderer == null) {
            return
        }

        var imageCount = 0

        // 모든 Section, Paragraph를 순회
        document.sections.forEach { section ->
            section.paragraphs.forEach { paragraph ->
                // Paragraph의 모든 요소 검사
                paragraph.elements.forEach { element ->
                    // ImageElement만 처리
                    if (element is ImageElement) {
                        // 빈 bounds의 ImageElement 스킵
                        if (element.bounds.isEmpty()) {
                            return@forEach
                        }

                        // ImageElement 렌더링
                        try {
                            imageRenderer.renderImageElement(canvas, element)
                            imageCount++
                        } catch (e: Exception) {
                            Log.e(TAG, "Failed to render ImageElement: ${element.id}", e)
                        }
                    }
                }
            }
        }

        if (imageCount > 0) {
            Log.d(TAG, "renderImageLayer() - completed, images=$imageCount")
        }
    }

    // DOCUNOTE-110 Stage 4: renderCursor() 제거됨
    // - DOCUNOTE-63 Stage 4에서 deprecated 후 완전 제거
    // - 커서 렌더링은 CursorRenderer가 SSoT 패턴으로 처리
    // - Paint 생성은 PaintPool을 통해 TextRenderer에서 처리

    /**
     * Paragraph의 Baseline Y 좌표 조회
     *
     * 방안 B 구현 (보고서 섹션 5.2):
     * - renderParagraph()에서 계산한 baseline을 반환
     * - 계산 일관성 보장으로 composing text 위치 정확도 향상
     *
     * @param paragraph 조회할 Paragraph
     * @return Baseline Y 좌표 (픽셀), 캐시에 없으면 null
     *
     * 주의:
     * - 반드시 renderDocument() 호출 후에 사용
     * - 캐시에 없으면 null 반환 (레이아웃 미계산 또는 가시 영역 밖)
     */
    fun getBaselineY(paragraph: Paragraph): Float? {
        return baselineCache[paragraph]
    }

    /**
     * 특정 Paragraph 무효화
     *
     * Paragraph가 변경되었음을 표시합니다.
     * 다음 렌더링 시 해당 Paragraph를 재렌더링합니다.
     *
     * @param paragraph 변경된 Paragraph
     *
     * MVP: 무효화 추적만, 실제 재렌더링은 renderDocument() 호출 시
     * Phase 2+: 자동 재렌더링 트리거
     *
     * 용도:
     * - TextEditorEngine에서 텍스트 변경 시 호출
     * - 서식 변경 시
     */
    fun invalidate(paragraph: Paragraph) {
        renderCache.invalidate(paragraph)

        // Paragraph 무효화 시 baseline 캐시도 제거
        baselineCache.remove(paragraph)
    }

    /**
     * 전체 화면 무효화
     *
     * 모든 Paragraph를 무효화합니다.
     * 다음 렌더링 시 전체 문서를 재렌더링합니다.
     *
     * 용도:
     * - 스크롤 시
     * - 줌 레벨 변경 시
     * - 화면 회전 시
     * - 테마 변경 시
     */
    fun invalidateAll() {
        renderCache.invalidateAll()

        // 전체 무효화 시 baseline 캐시도 전체 초기화
        baselineCache.clear()
    }

    /**
     * 뷰포트 업데이트
     *
     * 화면 영역을 업데이트하고 전체 화면을 무효화합니다.
     *
     * @param viewport 새로운 화면 영역 (픽셀 좌표)
     *
     * 용도:
     * - 스크롤 시
     * - 화면 크기 변경 시
     *
     * Phase 2+:
     * - 스마트 무효화 (변경된 영역만)
     * - 줌 레벨 적용
     */
    fun updateViewport(viewport: Rect) {
        viewportManager.setViewport(viewport)
        invalidateAll()  // 뷰포트 변경 시 전체 재렌더링
    }

    /**
     * 커서 깜박임 시작
     *
     * 커서 깜박임 애니메이션을 시작합니다.
     *
     * 용도:
     * - 문서 포커스 획득 시
     * - 텍스트 입력 모드 진입 시
     */
    fun startCursorBlink() {
        cursorRenderer.startBlink()
    }

    /**
     * 커서 깜박임 중지
     *
     * 커서 깜박임 애니메이션을 중지합니다.
     *
     * 용도:
     * - 문서 포커스 상실 시
     * - 텍스트 선택 모드 진입 시
     */
    fun stopCursorBlink() {
        cursorRenderer.stopBlink()
    }

    /**
     * 커서 즉시 표시
     *
     * 깜박임 상태를 무시하고 커서를 즉시 표시합니다.
     *
     * 용도:
     * - 키 입력 시
     * - 커서 이동 시
     */
    fun showCursorImmediately() {
        cursorRenderer.showImmediately()
    }

    /**
     * 캐시 통계 조회
     *
     * 렌더링 캐시의 통계 정보를 반환합니다.
     * 디버깅 및 성능 분석에 사용됩니다.
     *
     * @return 캐시 통계
     */
    fun getCacheStatistics(): com.starpiece.docunote.presentation.rendering.cache.CacheStatistics {
        return renderCache.getStatistics()
    }

    /**
     * 리소스 정리
     *
     * 렌더링 파이프라인 사용 종료 시 호출됩니다.
     * 모든 리소스를 정리합니다.
     *
     * 용도:
     * - Activity/Fragment onDestroy
     * - ViewModel onCleared
     * - 문서 닫기 시
     */
    fun cleanup() {
        cursorRenderer.cleanup()
        shapeRenderer?.cleanup()  // DOCUNOTE-21 Stage 5: 도형 렌더러 리소스 정리
        imageRenderer?.cleanup()  // DOCUNOTE-22 Stage 3: 이미지 렌더러 리소스 정리
        renderCache.reset()
        viewportManager.reset()
    }
}
