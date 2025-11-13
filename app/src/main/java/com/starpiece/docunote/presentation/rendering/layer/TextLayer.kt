package com.starpiece.docunote.presentation.rendering.layer

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.util.Log
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.PositionCalculatorImpl
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.rendering.TextRenderer
import com.starpiece.docunote.presentation.rendering.ViewportManager
import com.starpiece.docunote.presentation.rendering.cache.RenderCache

/**
 * 텍스트 렌더링 레이어
 *
 * 책임:
 * - Document의 텍스트 콘텐츠 렌더링 (Run)
 * - 용지 배경 렌더링
 * - TextRenderer 사용
 *
 * Phase 2 기존 렌더링 로직 래핑:
 * - RenderingPipeline.renderPageBackground()
 * - RenderingPipeline.renderParagraph()
 *
 * 최적화:
 * - ViewportManager로 가시 영역 Paragraph만 렌더링
 * - Baseline 캐싱 활용 (기존 로직 유지)
 * - RenderCache로 무효화 관리 (기존 로직 유지)
 *
 * 사용 예:
 * ```kotlin
 * val textLayer = TextLayer(
 *     document = document,
 *     positionCalculator = positionCalculator,
 *     textRenderer = textRenderer,
 *     viewportManager = viewportManager,
 *     renderCache = renderCache,
 *     getParagraphBounds = { paragraph -> layoutEngine.getParagraphBounds(paragraph) }
 * )
 * layerManager.addLayer(textLayer)
 * ```
 *
 * @property document 렌더링할 Document
 * @property positionCalculator 좌표 변환기
 * @property textRenderer 텍스트 렌더러
 * @property viewportManager 뷰포트 관리자
 * @property renderCache 렌더링 캐시
 * @property getParagraphBounds Paragraph bounds 조회 함수
 */
class TextLayer(
    private val document: Document,
    private val positionCalculator: PositionCalculator,
    private val textRenderer: TextRenderer,
    private val viewportManager: ViewportManager,
    private val renderCache: RenderCache,
    private val getParagraphBounds: (Paragraph) -> RectEMU
) : Layer {

    companion object {
        private const val TAG = "TextLayer"
    }

    override val id: String = "text_layer"
    override val zOrder: Int = 100  // 텍스트는 Z-Order 100
    override var isVisible: Boolean = true

    private var isDirty: Boolean = true

    /**
     * 실제 화면 DPI (멤버 변수화)
     *
     * RenderingPipeline과 동일한 방식으로 DPI 계산
     */
    private val actualDPI: Float by lazy {
        (positionCalculator as? PositionCalculatorImpl)?.getDPI()
            ?: CoordinateSystem.DEFAULT_DPI
    }

    /**
     * 레이어 렌더링
     *
     * RenderingPipeline.renderDocumentOnly()에서 텍스트 렌더링 부분을 이전.
     *
     * @param canvas Android Canvas 객체
     * @param viewport 가시 영역 (픽셀 좌표)
     * @param dpi 화면 DPI (EMU → Pixel 변환용)
     */
    override fun render(canvas: Canvas, viewport: Rect, dpi: Float) {
        if (!isVisible) {
            Log.d(TAG, "render() - layer not visible, skipping")
            return
        }

        try {
            // 1. 용지 배경 렌더링
            renderPageBackground(canvas)

            // 2. 가시 영역 Paragraph 조회
            val visibleParagraphs = viewportManager.getVisibleParagraphs(document, getParagraphBounds)

            Log.d(TAG, "render() - visibleParagraphs=${visibleParagraphs.size}")

            // 3. 각 Paragraph 렌더링
            visibleParagraphs.forEach { paragraph ->
                val bounds = getParagraphBounds(paragraph)

                if (bounds.isEmpty()) {
                    Log.w(TAG, "render() - skipping paragraph with empty bounds")
                    return@forEach
                }

                renderParagraph(canvas, paragraph, bounds)
            }

            // 4. Dirty 플래그 초기화
            isDirty = false

            // 5. 무효화 목록 초기화
            renderCache.clear()

            Log.d(TAG, "render() - completed successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to render text layer", e)
        }
    }

    /**
     * 레이어 무효화
     *
     * 텍스트 변경 시 호출됩니다.
     */
    override fun invalidate() {
        isDirty = true
        Log.d(TAG, "invalidate() - layer marked as dirty")
    }

    /**
     * 용지 배경 렌더링
     *
     * RenderingPipeline.renderPageBackground() 로직 재사용
     *
     * 책임:
     * - 흰색 A4 용지 렌더링
     * - 그림자 효과
     * - 용지 테두리
     */
    private fun renderPageBackground(canvas: Canvas) {
        val section = document.sections.firstOrNull() ?: return
        val pageSettings = section.pageSettings

        // EMU → Pixel 변환
        val pageWidthPx = CoordinateSystem.emuToPixel(pageSettings.pageWidth, actualDPI)
        val pageHeightPx = CoordinateSystem.emuToPixel(pageSettings.pageHeight, actualDPI)

        // 용지 시작 위치
        val pageLeft = 0f
        val pageTop = 0f

        // 그림자 렌더링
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

        // 용지 테두리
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

        Log.d(TAG, "renderPageBackground() - rendered ${pageWidthPx}x${pageHeightPx}px (DPI=$actualDPI)")
    }

    /**
     * Paragraph 렌더링
     *
     * RenderingPipeline.renderParagraph() 로직 재사용
     *
     * 책임:
     * - Paragraph의 모든 Run 렌더링
     * - Run 위치 누적 계산
     * - Baseline 계산 및 캐싱 (기존 로직 유지)
     *
     * Stage 48 개선:
     * - FontMetrics 기반 정확한 baseline 계산
     * - baseline = top + abs(fontMetrics.ascent)
     *
     * @param canvas Android Canvas 객체
     * @param paragraph 렌더링할 Paragraph
     * @param bounds Paragraph의 EMU 좌표 경계
     */
    private fun renderParagraph(canvas: Canvas, paragraph: Paragraph, bounds: RectEMU) {
        // 레이아웃 미계산 시 스킵
        if (bounds.isEmpty()) {
            Log.w(TAG, "renderParagraph() - empty bounds")
            return
        }

        // Stage 48: FontMetrics 기반 정확한 baseline 계산
        val topLeft = positionCalculator.documentToScreenPixel(bounds.left, bounds.top)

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

        // Run이 없으면 스킵 (baseline은 이미 계산됨)
        if (paragraph.runs.isEmpty()) {
            Log.d(TAG, "renderParagraph() - no runs, baselineY=$baselineY (FontMetrics-based)")
            return
        }

        val firstRunText = paragraph.runs.filterIsInstance<Run>().firstOrNull()?.text ?: "(empty)"
        Log.d(TAG, "renderParagraph() - text='$firstRunText', baselineY=$baselineY (FontMetrics-based), runs=${paragraph.runs.size}")

        // 현재 X 위치 (Run 누적)
        var currentX = topLeft.x

        // 각 Run 렌더링
        paragraph.runs.forEach { element ->
            if (element is Run) {
                // 빈 Run은 스킵
                if (element.text.isEmpty()) {
                    Log.d(TAG, "renderParagraph() - skipping empty Run at currentX=$currentX")
                    return@forEach
                }

                // Run 렌더링
                textRenderer.renderRun(canvas, element, currentX, baselineY)

                // Run 너비 측정하여 다음 Run 위치 계산
                val runSize = textRenderer.measureText(element, actualDPI)
                val runWidthPixel = CoordinateSystem.emuToPixel(runSize.width, actualDPI)

                currentX += runWidthPixel
            }
        }
    }
}
