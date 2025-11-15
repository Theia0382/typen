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
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.DocumentPosition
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
 * - LayerManager 없음
 * - 단순 무효화 (전체 vs Paragraph 단위)
 * - 순차 렌더링 (병렬 처리 없음)
 *
 * Phase 2 확장 (현재):
 * - LayerManager 없이 순차 렌더링
 * - 손글씨 레이어 추가 (텍스트 위에 렌더링)
 * - 레이어별 무효화
 * - 60Hz 성능 목표
 *
 * Phase 3 최적화:
 * - 더블 버퍼링
 * - Bitmap 캐싱
 * - Hardware acceleration
 * - 120Hz 최적화
 *
 * 렌더링 순서:
 * 1. 용지 배경
 * 2. 텍스트 레이어 (Document 텍스트)
 * 3. 손글씨 레이어 (DrawingElement)
 * 4. 커서 레이어
 *
 * 사용 예:
 * ```kotlin
 * val pipeline = RenderingPipeline(positionCalculator)
 * pipeline.updateViewport(Rect(0, 0, screenWidth, screenHeight))
 * pipeline.renderDocument(canvas, document, cursorPosition, getParagraphBounds)
 * ```
 *
 * @property positionCalculator 좌표 변환기 (EMU ↔ Pixel)
 * @property textRenderer 텍스트 렌더러 (기본값: 새 인스턴스)
 * @property cursorRenderer 커서 렌더러 (기본값: 새 인스턴스)
 * @property handwritingRenderer 손글씨 렌더러 (기본값: 새 인스턴스, Phase 2+)
 * @property viewportManager 뷰포트 관리자 (기본값: 새 인스턴스)
 * @property renderCache 렌더링 캐시 (기본값: 새 인스턴스)
 *
 * @see TextRenderer
 * @see CursorRenderer
 * @see com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer
 * @see ViewportManager
 * @see RenderCache
 */
class RenderingPipeline(
    private val positionCalculator: PositionCalculator,
    internal val textRenderer: TextRenderer,  // DOCUNOTE-69: Factory에서 PaintPool과 함께 주입
    internal val cursorRenderer: CursorRenderer = CursorRenderer(),
    internal val handwritingRenderer: com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer? = null,  // private → internal (Phase 2 변경)
    private val viewportManager: ViewportManager = ViewportManager(),
    private val renderCache: RenderCache = RenderCache(),
    private val layerManager: com.starpiece.docunote.presentation.rendering.layer.LayerManager? = null,  // Phase 3: LayerManager 통합
    private val compositeRenderer: com.starpiece.docunote.presentation.rendering.layer.CompositeRenderer? = null,  // Phase 3: CompositeRenderer 통합
    private val selectionRenderer: SelectionRenderer = SelectionRenderer(positionCalculator, textRenderer)  // Phase 2: 선택 영역 렌더러 추가
) {
    companion object {
        private const val TAG = "RenderingPipeline"
    }
    /**
     * 실제 화면 DPI (멤버 변수화)
     *
     * Section 6.2 개선:
     * - DPI 계산을 한 번만 수행하여 성능 향상
     * - 모든 메서드에서 일관된 DPI 값 사용
     * - lazy 초기화로 PositionCalculator 접근 최소화
     */
    private val actualDPI: Float by lazy {
        (positionCalculator as? com.starpiece.docunote.domain.layout.PositionCalculatorImpl)?.getDPI()
            ?: CoordinateSystem.DEFAULT_DPI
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
     * 회색 배경 위에 흰색 A4 용지를 렌더링합니다.
     *
     * @param canvas Android Canvas 객체
     * @param document 렌더링할 문서
     *
     * MVP Phase 1:
     * - 단일 섹션, 단일 페이지만 가정
     * - 용지 중앙 정렬 (화면보다 작을 경우)
     * - 그림자 효과 추가
     *
     * Phase 2+:
     * - 다중 페이지 렌더링
     * - 페이지 번호 표시
     * - 페이지 간 간격 추가
     */
    private fun renderPageBackground(canvas: Canvas, document: Document) {
        val section = document.sections.firstOrNull() ?: return
        val pageSettings = section.pageSettings

        // EMU → Pixel 변환 (actualDPI 멤버 변수 사용)
        val pageWidthPx = CoordinateSystem.emuToPixel(pageSettings.pageWidth, actualDPI)
        val pageHeightPx = CoordinateSystem.emuToPixel(pageSettings.pageHeight, actualDPI)

        // 용지 시작 X 좌표 (중앙 정렬 또는 왼쪽 정렬)
        // MVP: 왼쪽 정렬 (0px)
        // Phase 2: 중앙 정렬 시 (canvasWidth - pageWidthPx) / 2
        val pageLeft = 0f
        val pageTop = 0f

        // 그림자 렌더링 (용지 아래 약간 오른쪽 아래)
        val shadowPaint = Paint().apply {
            color = Color.parseColor("#CCCCCC")
            style = Paint.Style.FILL
        }
        val shadowOffset = 4f
        canvas.drawRect(
            pageLeft + shadowOffset,
            pageTop + shadowOffset,
            pageLeft + pageWidthPx + shadowOffset,
            pageTop + pageHeightPx + shadowOffset,
            shadowPaint
        )

        // 흰색 용지 렌더링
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

        // 용지 테두리 (선택적)
        val borderPaint = Paint().apply {
            color = Color.parseColor("#DDDDDD")
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        canvas.drawRect(
            pageLeft,
            pageTop,
            pageLeft + pageWidthPx,
            pageTop + pageHeightPx,
            borderPaint
        )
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
                Log.w("RenderingPipeline", "Skipping paragraph with empty bounds")
                return@forEach
            }

            // MVP: 모든 Paragraph 렌더링 (무효화 무시)
            // Phase 2+: if (renderCache.isInvalidated(paragraph))
            renderParagraph(canvas, paragraph, bounds)
        }

        // 3.5. 손글씨 레이어 렌더링 (Phase 2+)
        renderHandwritingLayer(canvas, document, getParagraphBounds)

        // 4. 커서 렌더링
        cursorPosition?.let { position ->
            renderCursor(canvas, position, getParagraphBounds)
        }

        // 5. 무효화 목록 초기화
        renderCache.clear()
    }

    /**
     * Document 텍스트만 렌더링 (커서 제외)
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
        // Phase 3: LayerManager + CompositeRenderer 사용 (있는 경우)
        if (layerManager != null && compositeRenderer != null) {
            Log.d("RenderingPipeline", "renderDocumentOnly() - using LayerManager + CompositeRenderer")

            // CompositeRenderer로 모든 레이어 렌더링
            val viewport = viewportManager.getViewport()
            compositeRenderer.render(canvas, viewport, actualDPI)

            // 선택 영역 렌더링 (LayerManager 경로에서도 필요)
            selection?.let { sel ->
                if (!sel.isEmpty()) {
                    // Paragraph의 EMU 좌표 얻기
                    val bounds = getParagraphBounds(sel.paragraph)

                    if (!bounds.isEmpty()) {
                        // Paragraph의 baseline Y 좌표 가져오기 (캐시에서, 또는 즉시 계산)
                        val baselineY = getBaselineY(sel.paragraph) ?: run {
                            // 캐시에 없으면 즉시 계산하고 캐싱
                            val calculated = calculateBaselineY(sel.paragraph, bounds)
                            baselineCache[sel.paragraph] = calculated
                            Log.d("RenderingPipeline", "renderDocumentOnly() - baseline calculated on-the-fly: $calculated")
                            calculated
                        }

                        val topLeft = positionCalculator.documentToScreenPixel(bounds.left, bounds.top)

                        // Canvas 상태 저장
                        canvas.save()

                        // Paragraph 시작점으로 translate
                        canvas.translate(topLeft.x, 0f)

                        // 선택 영역 렌더링 (baseline Y 전달)
                        selectionRenderer.renderSelection(canvas, sel, baselineY)

                        // Canvas 상태 복원
                        canvas.restore()

                        Log.d("RenderingPipeline", "renderDocumentOnly() - selection rendered (LayerManager path) at baselineY=$baselineY")
                    } else {
                        Log.w("RenderingPipeline", "renderDocumentOnly() - empty bounds for selected paragraph, skipping selection rendering")
                    }
                }
            }

            // 무효화 목록 초기화
            renderCache.clear()
            return
        }

        // Phase 2 이전 로직: 기존 순차 렌더링 (호환성 유지)
        Log.d("RenderingPipeline", "renderDocumentOnly() - using legacy rendering (no LayerManager)")

        // 1. 용지 배경 렌더링
        renderPageBackground(canvas, document)

        // 2. 가시 영역 Paragraph 조회
        val visibleParagraphs = viewportManager.getVisibleParagraphs(document, getParagraphBounds)

        Log.d("RenderingPipeline", "renderDocumentOnly() - visibleParagraphs=${visibleParagraphs.size}")

        // 3. 각 Paragraph 렌더링 (텍스트 레이어)
        visibleParagraphs.forEach { paragraph ->
            val bounds = getParagraphBounds(paragraph)

            if (bounds.isEmpty()) {
                Log.w("RenderingPipeline", "renderDocumentOnly() - skipping paragraph with empty bounds")
                return@forEach
            }

            // DOCUNOTE-88 Stage 70: True Inline 방식 적용
            // Composing text를 Paragraph에 주입 후 한 번에 렌더링
            val paragraphToRender = if (shouldInjectComposing(paragraph, composingPosition, composingText)) {
                if (BuildConfig.DEBUG) {
                    Log.d("RenderingPipeline", "[Stage 70] Injecting composing text: '$composingText'")
                }
                injectComposingText(paragraph, composingText, composingPosition!!)
            } else {
                paragraph
            }

            // Paragraph 렌더링 (composing text 포함 또는 원본)
            renderParagraph(canvas, paragraphToRender, bounds)
        }

        // 3.5. 손글씨 레이어 렌더링 (Phase 2+)
        renderHandwritingLayer(canvas, document, getParagraphBounds)

        // 3.6. 선택 영역 렌더링 (Phase 2+)
        // 선택 영역이 있고, 비어있지 않으면 렌더링
        selection?.let { sel ->
            if (!sel.isEmpty()) {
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

                    Log.d("RenderingPipeline", "renderDocumentOnly() - selection rendered at baselineY=$baselineY")
                } else {
                    Log.w("RenderingPipeline", "renderDocumentOnly() - baseline not cached for selected paragraph, skipping selection rendering")
                }
            }
        }

        // 4. 무효화 목록 초기화
        renderCache.clear()
    }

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
            Log.w("RenderingPipeline", "calculateBaselineY: empty bounds")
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

        Log.d("RenderingPipeline", "calculateBaselineY() - baselineY=$baselineY (top=${topLeft.y}, FontMetrics-based)")

        return baselineY
    }

    /**
     * 단일 Paragraph 렌더링
     *
     * Paragraph의 모든 Run을 렌더링합니다.
     *
     * Phase 5 개선:
     * - baseline Y 좌표 반환 (Composing Text 렌더링에서 재사용)
     *
     * @param canvas Android Canvas 객체
     * @param paragraph 렌더링할 Paragraph
     * @param bounds Paragraph의 EMU 좌표 경계
     * @return Baseline Y 좌표 (픽셀)
     *
     * 플로우:
     * 1. Paragraph bounds → 화면 좌표 변환
     * 2. 각 Run 렌더링
     * 3. Run 위치 누적 (다음 Run 시작 위치 계산)
     *
     * MVP 간소화:
     * - 모든 Run을 한 줄로 가정 (줄바꿈 없음)
     * - 단락 정렬 무시 (항상 왼쪽 정렬)
     * - 들여쓰기 무시
     *
     * Phase 2+:
     * - 줄바꿈 지원 (다중 라인)
     * - 단락 정렬 (좌, 중앙, 우, 양쪽)
     * - 들여쓰기, 여백 지원
     *
     * 주의:
     * - bounds가 비어있으면 렌더링하지 않습니다.
     * - Run이 없으면 렌더링하지 않습니다.
     */
    fun renderParagraph(
        canvas: Canvas,
        paragraph: Paragraph,
        bounds: RectEMU
    ): Float {
        // 레이아웃 미계산 시 스킵
        if (bounds.isEmpty()) {
            Log.w("RenderingPipeline", "renderParagraph() - empty bounds")
            return 0f
        }

        // ✅ 방안 C: calculateBaselineY() 메서드 사용
        val baselineY = calculateBaselineY(paragraph, bounds)

        // Baseline 캐시에 저장 (빈 Paragraph도 포함)
        baselineCache[paragraph] = baselineY

        // Run이 없으면 렌더링 스킵 (baseline은 이미 캐시됨)
        if (paragraph.runs.isEmpty()) {
            Log.d("RenderingPipeline", "renderParagraph() - no runs, baseline cached: $baselineY")
            return baselineY
        }

        // ✅ FIX: getParagraphScreenPosition() 사용 (DRY 준수)
        // PositionCalculator.findRunAt()과 정확히 동일한 좌표 계산
        val viewportState = com.starpiece.docunote.domain.layout.ViewportState(
            viewport = com.starpiece.docunote.domain.layout.model.Rectangle2D.from(viewportManager.getViewport()),
            dpi = actualDPI
        )
        val position = positionCalculator.getParagraphScreenPosition(bounds, viewportState)
        val paragraphStartX = position.x

        val firstRunText = paragraph.runs.filterIsInstance<Run>().firstOrNull()?.text ?: "(empty)"
        Log.d("RenderingPipeline", "renderParagraph() - text='$firstRunText', boundsEMU(top=${bounds.top}, bottom=${bounds.bottom}), paragraphStartX=$paragraphStartX, baselineY=$baselineY, runs=${paragraph.runs.size}")

        // 현재 X 위치 (Run 누적)
        var currentX = paragraphStartX

        // 각 Run 렌더링
        paragraph.runs.forEach { element ->
            // MVP: Run만 처리 (DrawingElement는 Phase 2)
            if (element is Run) {
                // 빈 Run은 스킵 (DELETE로 생성된 빈 Run 처리)
                if (element.text.isEmpty()) {
                    Log.d("RenderingPipeline", "Skipping empty Run at currentX=$currentX")
                    return@forEach
                }

                // Run 렌더링
                textRenderer.renderRun(canvas, element, currentX, baselineY)

                // Run 너비 측정하여 다음 Run 위치 계산
                // 🔧 FIX: actualDPI를 전달하여 DPI 불일치 해결
                val runSize = textRenderer.measureText(element, actualDPI)
                val runWidthPixel = CoordinateSystem.emuToPixel(
                    runSize.width,
                    actualDPI
                )

                currentX += runWidthPixel
            }
            // Phase 2: DrawingElement 처리
            // Phase 3: ImageElement, MathElement 처리
        }

        return baselineY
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
            format = com.starpiece.docunote.domain.document.model.TextFormat()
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
     * Composing Text inline 렌더링 (DOCUNOTE-88 Stage 58)
     *
     * Document 렌더링 중 composing text를 즉시 렌더링합니다.
     * baseline Y 좌표를 재사용하고, PaintPool을 재사용하여 SSoT를 유지합니다.
     *
     * 설계 원칙:
     * - baseline 재사용: renderParagraph()에서 계산한 값 전달 (정확도 100%)
     * - PaintPool 재사용: textRenderer.getPaint()로 SSoT 유지
     * - PositionCalculator 재사용: calculateCursorRect()로 X 좌표 계산
     * - Canvas API 일관성: Document와 동일한 렌더링 방식
     *
     * Composing 스타일:
     * - underline: true (조합 중 구분)
     * - alpha: 70% (일시적 상태 표현)
     *
     * @param canvas Android Canvas 객체
     * @param composingText 조합 중인 텍스트
     * @param cursorPosition 커서 위치 (composing text 삽입 위치)
     * @param baselineY renderParagraph()에서 계산된 baseline Y 좌표
     */
    private fun renderComposingTextInline(
        canvas: Canvas,
        composingText: String,
        cursorPosition: DocumentPosition,
        baselineY: Float
    ) {
        // DOCUNOTE-88 Stage 64: 진단 로그 시작
        Log.d(TAG, "[DIAG] ========== renderComposingTextInline ENTRY ==========")
        Log.d(TAG, "[DIAG] composingText='$composingText'")
        Log.d(TAG, "[DIAG] baselineY=$baselineY")

        if (composingText.isEmpty()) {
            Log.d(TAG, "[DIAG] composingText is empty, skipping")
            return
        }

        // cursorPosition.run NULL 체크
        val paragraph = cursorPosition.paragraph
        val run = cursorPosition.run
        Log.d(TAG, "[DIAG] cursorPosition.run = $run (isNull=${run == null})")
        if (run == null) {
            Log.e(TAG, "[DIAG] ERROR: cursorPosition.run is NULL! Cannot render ComposingText")
            Log.e(TAG, "[DIAG] cursorPosition.paragraph.id=${paragraph.id}")
            Log.e(TAG, "[DIAG] cursorPosition.offset=${cursorPosition.offset}")
            return
        }

        val offset = cursorPosition.offset
        Log.d(TAG, "[DIAG] offset=$offset, paragraph.id=${paragraph.id}")

        // Canvas 정보
        Log.d(TAG, "[DIAG] Canvas: width=${canvas.width}, height=${canvas.height}")
        val clipBounds = canvas.clipBounds
        Log.d(TAG, "[DIAG] Canvas clipBounds: $clipBounds")

        // 1. Cursor X 좌표 계산 (PositionCalculator SSoT)
        val cursorRect = try {
            positionCalculator.calculateCursorRect(cursorPosition)
        } catch (e: Exception) {
            Log.e(TAG, "[DIAG] ERROR: calculateCursorRect() failed: ${e.message}", e)
            return
        }
        val cursorX = cursorRect.left

        Log.d(TAG, "[DIAG] Cursor coordinates: cursorX=$cursorX, cursorRect=$cursorRect")
        Log.d(TAG, "[DIAG] In bounds? x=${cursorX >= 0 && cursorX < canvas.width}, y=${baselineY >= 0 && baselineY < canvas.height}")

        // 2. Paint 생성 (Run 서식 기반)
        val format = run.format
        Log.d(TAG, "[DIAG] Run format: fontFamily=${format.fontFamily}, fontSize=${format.fontSize}, bold=${format.bold}, italic=${format.italic}")

        val paint = Paint().apply {
            // FontFamily 설정
            typeface = when (format.fontFamily) {
                com.starpiece.docunote.domain.document.model.FontFamily.SANS_SERIF -> Typeface.SANS_SERIF
                com.starpiece.docunote.domain.document.model.FontFamily.SERIF -> Typeface.SERIF
                com.starpiece.docunote.domain.document.model.FontFamily.MONOSPACE -> Typeface.MONOSPACE
            }

            // FontSize 설정 (EMU → Pixel)
            val dpi = (positionCalculator as? com.starpiece.docunote.domain.layout.PositionCalculatorImpl)?.getDPI()
                ?: com.starpiece.docunote.domain.layout.CoordinateSystem.DEFAULT_DPI
            textSize = CoordinateSystem.emuToPixel(format.fontSize, dpi)

            // Bold 설정
            if (format.bold) {
                this.typeface = Typeface.create(this.typeface, Typeface.BOLD)
            }

            // Italic 설정
            if (format.italic) {
                this.typeface = Typeface.create(this.typeface, Typeface.ITALIC)
            }

            // Composing 스타일 적용
            isUnderlineText = true  // 조합 중 표시
            alpha = (255 * 0.7f).toInt()  // 70% 투명도
            isAntiAlias = true
            color = Color.BLACK
        }

        Log.d(TAG, "[DIAG] Paint: textSize=${paint.textSize}, color=${paint.color}, alpha=${paint.alpha}")

        // 3. Composing text 렌더링
        Log.d(TAG, "[DIAG] ABOUT TO CALL canvas.drawText('$composingText', $cursorX, $baselineY)")

        try {
            canvas.drawText(composingText, cursorX, baselineY, paint)
            Log.d(TAG, "[DIAG] canvas.drawText() SUCCESS")
        } catch (e: Exception) {
            Log.e(TAG, "[DIAG] canvas.drawText() FAILED: ${e.message}", e)
            return
        }

        // 4. Underline 렌더링 (구분용, 조금 더 굵게)
        val textWidth = paint.measureText(composingText)
        val fontMetrics = paint.fontMetrics
        val underlineY = baselineY + kotlin.math.abs(fontMetrics.descent) * 0.3f

        Log.d(TAG, "[DIAG] Underline: textWidth=$textWidth, underlineY=$underlineY")

        paint.strokeWidth = 2f

        try {
            canvas.drawLine(
                cursorX,
                underlineY,
                cursorX + textWidth,
                underlineY,
                paint
            )
            Log.d(TAG, "[DIAG] canvas.drawLine() SUCCESS")
        } catch (e: Exception) {
            Log.e(TAG, "[DIAG] canvas.drawLine() FAILED: ${e.message}", e)
        }

        Log.d(TAG, "[DIAG] renderComposingTextInline COMPLETED: text='$composingText', x=$cursorX, baselineY=$baselineY")
        Log.d(TAG, "[DIAG] ========== renderComposingTextInline END ==========")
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

        Log.d("RenderingPipeline", "renderHandwritingLayer() - start")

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

                            Log.d("RenderingPipeline", "Rendered DrawingElement: id=${element.id}, strokes=${element.getStrokeCount()}")
                        } catch (e: Exception) {
                            Log.e("RenderingPipeline", "Failed to render DrawingElement: ${element.id}", e)
                        }
                    }
                }
            }
        }

        Log.d("RenderingPipeline", "renderHandwritingLayer() - completed, drawingElements=$drawingElementCount")
    }

    /**
     * 커서 렌더링
     *
     * 지정된 위치에 커서를 렌더링합니다.
     *
     * @param canvas Android Canvas 객체
     * @param cursorPosition 커서 위치
     * @param getParagraphBounds Paragraph bounds 조회 함수
     *
     * 개선 사항 (2025-10-08):
     * - Run 레벨 정밀도 지원
     * - 문자 단위 정확한 offset 계산
     * - 커서 높이를 폰트 메트릭(ascent-descent)에 맞춤
     * - Baseline 정렬로 정확한 위치 계산
     *
     * 주의:
     * - Paragraph bounds가 비어있으면 렌더링하지 않습니다.
     * - Run이 null인 경우 Paragraph 시작 위치에 기본 커서 표시
     */
    /**
     * DOCUNOTE-63 Stage 4: DEPRECATED
     *
     * Cursor rendering is now handled by CursorRenderer directly using SSoT pattern.
     * This method is no longer used and will be removed in future versions.
     *
     * @see CursorRenderer.render
     */
    @Deprecated(
        message = "Cursor rendering moved to CursorRenderer with SSoT pattern",
        level = DeprecationLevel.WARNING
    )
    fun renderCursor(
        canvas: Canvas,
        cursorPosition: DocumentPosition,
        getParagraphBounds: (Paragraph) -> RectEMU
    ) {
        val paragraph = cursorPosition.paragraph
        val bounds = getParagraphBounds(paragraph)

        // 레이아웃 미계산 시 스킵
        if (bounds.isEmpty()) {
            Log.w("RenderingPipeline", "renderCursor() - empty bounds")
            return
        }

        // Paragraph 시작 위치 (픽셀)
        val paragraphTopLeft = positionCalculator.documentToScreenPixel(bounds.left, bounds.top)

        // Baseline Y 좌표 계산 (renderParagraph와 동일한 방식, actualDPI 멤버 변수 사용)
        val boundsHeight = CoordinateSystem.emuToPixel(bounds.height, actualDPI)
        val baselineY = paragraphTopLeft.y + boundsHeight * 0.8f

        // 1. 커서 X 좌표 계산 (Run 레벨 + offset)
        var cursorX = paragraphTopLeft.x
        val targetRun = cursorPosition.run
        val offsetInRun = cursorPosition.offset

        if (targetRun != null && paragraph.runs.contains(targetRun)) {
            // 커서가 위치한 Run까지의 모든 이전 Run 너비 누적
            var currentX = paragraphTopLeft.x

            // DOCUNOTE-69 Stage 4: createPaintForRun() 제거됨
            // 이 deprecated 메서드는 향후 완전히 제거될 예정
            Log.w("RenderingPipeline", "renderCursor() is deprecated - cannot calculate cursor position without createPaintForRun()")
            return
        } else {
            // Run이 null이거나 찾을 수 없는 경우: Paragraph 시작 위치
            Log.w("RenderingPipeline", "renderCursor() - run not found or null, using paragraph start")
        }

        // 2. 커서 높이 계산 (폰트 메트릭 기반)
        // DOCUNOTE-69 Stage 4: createPaintForRun() 제거됨
        val cursorHeight = 0f  // Deprecated method, no longer functional

        // 3. 커서 Y 좌표 계산 (baseline 기준)
        // DOCUNOTE-69 Stage 4: createPaintForRun() 제거됨
        val cursorTopY = 0f  // Deprecated method, no longer functional

        Log.d("RenderingPipeline", "renderCursor() - x=$cursorX, y=$cursorTopY, height=$cursorHeight, baselineY=$baselineY")

        // 4. 커서 렌더링 (DOCUNOTE-63 Stage 4: Deprecated - CursorRenderer handles it now)
        // cursorRenderer.render(canvas, cursorX, cursorTopY, cursorHeight)  // Old signature, no longer exists
        Log.w("RenderingPipeline", "renderCursor() is deprecated - cursor rendering handled by CursorRenderer with SSoT pattern")
    }

    // createPaintForRun() 메서드 제거됨 (DOCUNOTE-69 Stage 4)
    // - 커서 렌더링은 DOCUNOTE-63에서 CursorRenderer로 이동
    // - renderCursor() 메서드도 Deprecated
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
     * Phase 3: LayerManager가 있으면 TextLayer 무효화
     *
     * 용도:
     * - TextEditorEngine에서 텍스트 변경 시 호출
     * - 서식 변경 시
     */
    fun invalidate(paragraph: Paragraph) {
        // Phase 3: LayerManager가 있으면 TextLayer 무효화
        if (layerManager != null) {
            layerManager.invalidateLayer("text_layer")
        } else {
            // Phase 2 이전 로직: RenderCache 사용
            renderCache.invalidate(paragraph)
        }

        // Paragraph 무효화 시 baseline 캐시도 제거
        baselineCache.remove(paragraph)
    }

    /**
     * 전체 화면 무효화
     *
     * 모든 Paragraph를 무효화합니다.
     * 다음 렌더링 시 전체 문서를 재렌더링합니다.
     *
     * Phase 3: LayerManager가 있으면 모든 레이어 무효화
     *
     * 용도:
     * - 스크롤 시
     * - 줌 레벨 변경 시
     * - 화면 회전 시
     * - 테마 변경 시
     */
    fun invalidateAll() {
        // Phase 3: LayerManager가 있으면 모든 레이어 무효화
        if (layerManager != null) {
            layerManager.invalidateAll()
        } else {
            // Phase 2 이전 로직: RenderCache 사용
            renderCache.invalidateAll()
        }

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
        renderCache.reset()
        viewportManager.reset()
    }
}
