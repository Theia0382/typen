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
import com.starpiece.docunote.domain.editor.model.Selection
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.TransformState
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
 * DOCUNOTE-41 Stage 6:
 * - SelectionRenderer에 PaintPool 주입
 *
 * DOCUNOTE-101 Stage 6 (v1.1):
 * - TransformState 지원 추가 (renderDocumentOnly, renderDocumentOnlyWithTransform)
 * - ViewportManager.transformState와 통합
 * - CompositeRenderer에 TransformState 전달
 *
 * 렌더링 순서:
 * 1. 용지 배경
 * 2. 텍스트 레이어 (Document 텍스트)
 * 3. 손글씨 레이어 (DrawingElement)
 * 4. 커서 레이어
 *
 * 사용 예:
 * ```kotlin
 * val pipeline = RenderingPipeline(positionCalculator, textRenderer, paintPool = paintPool)
 * pipeline.updateViewport(Rect(0, 0, screenWidth, screenHeight))
 * pipeline.renderDocument(canvas, document, cursorPosition, getParagraphBounds)
 *
 * // With transform (v1.1)
 * val transformState = viewportManager.getCurrentTransform()
 * pipeline.renderDocumentOnlyWithTransform(canvas, document, getParagraphBounds, transformState)
 * ```
 *
 * @property positionCalculator 좌표 변환기 (EMU ↔ Pixel)
 * @property textRenderer 텍스트 렌더러 (DOCUNOTE-69: Factory에서 PaintPool과 함께 주입)
 * @property cursorRenderer 커서 렌더러 (기본값: 새 인스턴스)
 * @property handwritingRenderer 손글씨 렌더러 (기본값: 새 인스턴스, Phase 2+)
 * @property viewportManager 뷰포트 관리자 (기본값: 새 인스턴스)
 * @property renderCache 렌더링 캐시 (기본값: 새 인스턴스)
 * @property paintPool Paint 객체 풀 (DOCUNOTE-41: SelectionRenderer에 주입)
 *
 * @see TextRenderer
 * @see CursorRenderer
 * @see com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer
 * @see ViewportManager
 * @see RenderCache
 * @see TransformState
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
    paintPool: com.starpiece.docunote.presentation.layout.PaintPool? = null,  // DOCUNOTE-41 Stage 6: SelectionRenderer에 주입
    private val backgroundRenderer: BackgroundRenderer? = null  // DOCUNOTE-41 Stage 3: 배경 렌더링 전담 클래스
) {
    // DOCUNOTE-41 Stage 6: paintPool을 사용하여 SelectionRenderer 생성
    private val selectionRenderer: SelectionRenderer = if (paintPool != null) {
        SelectionRenderer(positionCalculator, textRenderer, paintPool)
    } else {
        // Fallback: paintPool이 없는 경우 (테스트 또는 레거시 코드)
        throw IllegalArgumentException("PaintPool must be provided for SelectionRenderer")
    }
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
     * DOCUNOTE-41 Stage 3: BackgroundRenderer로 위임
     *
     * 책임:
     * - backgroundRenderer가 있으면 위임
     * - 없으면 fallback 로직 사용 (호환성)
     *
     * 기존 로직 제거:
     * - Paint 생성 코드 약 40줄 제거
     * - GC 압력 감소: 360개/초 Paint 생성 → 0개/초
     *
     * @param canvas Android Canvas 객체
     * @param document 렌더링할 문서
     */
    private fun renderPageBackground(canvas: Canvas, document: Document) {
        if (backgroundRenderer != null) {
            // DOCUNOTE-41 Stage 3: BackgroundRenderer 위임
            backgroundRenderer.renderPageBackground(canvas, document)
        } else {
            // Fallback: 기존 로직 유지 (호환성)
            val section = document.sections.firstOrNull() ?: return
            val pageSettings = section.pageSettings

            val pageWidthPx = CoordinateSystem.emuToPixel(pageSettings.pageWidth, actualDPI)
            val pageHeightPx = CoordinateSystem.emuToPixel(pageSettings.pageHeight, actualDPI)

            val pageLeft = 0f
            val pageTop = 0f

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
            // Phase 2 MVP: Single selection만 지원
            if (selection is Selection.Single) {
                val sel = selection
                if (!sel.isEmpty) {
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
     * Document 렌더링 (Transform 적용 버전)
     *
     * v1.1 Update (DOCUNOTE-101 Stage 6):
     * - TransformState를 받아 Canvas 변환 적용
     * - LayerManager/CompositeRenderer 경로 및 레거시 경로 모두 지원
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
        // Phase 3: LayerManager + CompositeRenderer 사용 (있는 경우)
        if (layerManager != null && compositeRenderer != null) {
            Log.d(TAG, "renderDocumentOnlyWithTransform() - using LayerManager + CompositeRenderer")

            // CompositeRenderer로 모든 레이어 렌더링 (TransformState 전달)
            val viewport = viewportManager.getViewport()
            compositeRenderer.render(canvas, viewport, actualDPI, transformState)

            // 선택 영역 렌더링 (LayerManager 경로에서도 필요)
            renderSelectionWithTransform(canvas, selection, getParagraphBounds, transformState)

            // 무효화 목록 초기화
            renderCache.clear()
            return
        }

        // Phase 2 이전 로직: 레거시 렌더링 (TransformState 적용)
        Log.d(TAG, "renderDocumentOnlyWithTransform() - using legacy rendering with transform: scale=${transformState.scale}")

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

        // 2. 가시 영역 Paragraph 조회
        val visibleParagraphs = viewportManager.getVisibleParagraphs(document, getParagraphBounds)

        Log.d(TAG, "renderDocumentOnlyWithTransform() - visibleParagraphs=${visibleParagraphs.size}")

        // 3. 각 Paragraph 렌더링 (텍스트 레이어)
        visibleParagraphs.forEach { paragraph ->
            val bounds = getParagraphBounds(paragraph)

            if (bounds.isEmpty()) {
                Log.w(TAG, "renderDocumentOnlyWithTransform() - skipping paragraph with empty bounds")
                return@forEach
            }

            // Composing text 주입 및 렌더링
            val paragraphToRender = if (shouldInjectComposing(paragraph, composingPosition, composingText)) {
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "[Transform] Injecting composing text: '$composingText'")
                }
                injectComposingText(paragraph, composingText, composingPosition!!)
            } else {
                paragraph
            }

            // Paragraph 렌더링
            renderParagraph(canvas, paragraphToRender, bounds)
        }

        // 3.5. 손글씨 레이어 렌더링 (Phase 2+)
        renderHandwritingLayer(canvas, document, getParagraphBounds)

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
