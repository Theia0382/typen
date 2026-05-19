package com.starpiece.docunote.presentation.handwriting.rendering

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.Log
import android.util.LruCache
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.handwriting.brush.DeterministicBrush
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.presentation.compose.screens.layers.BrushPathBuilder
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.StrokePathConverter
import com.starpiece.docunote.presentation.rendering.StrokePathGenerator
import com.starpiece.docunote.presentation.rendering.StrokeRenderer
import java.lang.ref.WeakReference

/**
 * 손글씨 렌더러 — Page-First Domain Model v2 정합 (DOCUNOTE-157 Stage 5 + DOCUNOTE-158 Iteration 12 Stage 2).
 *
 * Canvas 에 손글씨 [StrokeElement] (PageElement sealed 자식 1/3) 를 렌더링합니다.
 *
 * # 책임
 *
 * - [StrokeElement] → Android [Path] 변환 및 캐싱
 * - 실시간 렌더링 (그리는 중인 스트로크) — UDQ-8 = B 정합 (Compose State<List<StrokePoint>>
 *   기반 live preview 의 endStroke 시점 immutable [StrokeElement] 산출)
 * - 완성된 스트로크 렌더링
 * - 펜 타입별 렌더링 (PEN / PRESSURE_PEN / HIGHLIGHTER / ERASER)
 * - Path 캐싱 (LRU Cache, key = `ElementId.raw`)
 *
 * # v1 → v2 마이그레이션 (DOCUNOTE-158 Stage 2 — Tier B-1)
 *
 * v1 `Stroke` (`handwriting/model/Stroke.kt`) / v1 `DrawingElement`
 * (`document/model/DrawingElement.kt`) 는 폐기되었으며, 본 renderer 는 v2 [StrokeElement]
 * 만 입력으로 받습니다 (PageElement sealed polymorphism). DeterministicBrush 알고리즘
 * (Catmull-Rom + variable-width + tangent-continuous caps k=0.75 + 4 brush 종류) 은 그대로
 * 보존되며 entity 시그니처만 정합화되었습니다.
 *
 * v1 `DrawingElement.strokes: List<Stroke>` 의 paragraph-level 컨테이너 패턴은 v2 에서
 * 폐기되었습니다 — v2 의 각 손글씨 stroke 는 독립된 [StrokeElement] 로서 [Page.overlays]
 * 안에 직접 보유됩니다 (Page-First 정합). 따라서 v1 의 `renderDrawingElement` 메서드는
 * 폐기됩니다 — 호출자 (RenderingPipeline / DefaultPageRenderer) 는 [Page.overlays] 의 각
 * [StrokeElement] 마다 [render] 또는 [renderStrokeElement] 를 호출합니다.
 *
 * # DOCUNOTE-158 Iteration 12 Stage 2 — Pre-144 정합 회복 (D_ITER12-3 = B)
 *
 * Iteration 11 산출의 [render] override 본문 (단순 `path.lineTo` for-loop + uniform width
 * fallback + 신규 [Paint] 인스턴스) 은 폐기되고 Pre-144 (`dced842`) 정합 회복:
 *
 * 1. [BrushPathBuilder.buildPath] — PenType 분기 Path 산출 (UDQ_ITER12-2 = B + UDQ_ITER12-3 = A):
 *    - PEN / HIGHLIGHTER → [StrokePathGenerator.generateCenterPath] (Catmull-Rom 보간)
 *    - PRESSURE_PEN → [StrokePathGenerator.generateOutlinePath] (variable-width outline,
 *      D_ITER12-2 = A — DeterministicBrush variable-width outline 회복)
 *    - ERASER → null (영구 stroke 안 ERASER 자체 0 — Iter 11 Stage 3 의 ERASER mutation 0 정합)
 * 2. [BrushPathBuilder.configureLivePaint] — Pre-144 §부록 B.4 정합 (UDQ_ITER12-5 = A
 *    Paint 풀 활용 + UDQ_ITER12-7 = A HIGHLIGHTER cap/join ROUND/ROUND).
 *
 * 본 회복 path 는 Stage 1 ([com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer])
 * 과 동일 helper 활용 — 영구 ↔ 실시간 시각 동등성 자동 보장 (D_ITER12-3 = B 정합).
 *
 * # 두 진입점 (v2 정합)
 *
 * 1. [render] — [StrokeRenderer] interface override (DOCUNOTE-157 Stage 5 산출 시그니처
 *    + DOCUNOTE-158 Iteration 12 Stage 2 본문 회복). page-local 좌표계 + [RenderMediaContext.dpi]
 *    기반 영구 stroke 렌더링 진입점. 호출자:
 *    [com.starpiece.docunote.presentation.rendering.DefaultPageRenderer].
 * 2. [renderStrokeElement] / [renderLiveStroke] — module-internal 진입점. Path 캐시 + Paint
 *    풀 + DeterministicBrush 가변 굵기 알고리즘 분기를 활용. 호출자: 렌더링 파이프라인 안
 *    캐시 활용 영역 + Compose live preview path.
 *
 * # 성능 목표
 *
 * - 60fps (16ms 레이턴시), 120Hz 환경에서 8.3ms 프레임 budget
 * - Path 캐싱 (LRU 100) 으로 불필요한 재계산 방지
 * - Paint 풀 (per-PenType reusable [Paint]) GC 압력 0 (UDQ_ITER12-5 = A)
 * - WeakReference 로 메모리 효율 향상 (OOM 방지)
 *
 * @property dpi 화면 DPI (EMU → Pixel 변환용).
 *
 * @see StrokeElement
 * @see StrokeRenderer
 * @see DeterministicBrush
 * @see BrushPathBuilder
 */
class HandwritingRenderer(
    private val dpi: Float
) : StrokeRenderer {

    /**
     * [StrokeRenderer] interface method (DOCUNOTE-157 Stage 5 시그니처 + DOCUNOTE-158
     * Iteration 12 Stage 2 본문 회복 — Pre-144 정합).
     *
     * # 책임 (Renderer spec v0.1 §5.2 / §11.3)
     *
     * Page-First Domain Model v2 의 [StrokeElement] 를 page-local 좌표계 안에서 단일 책임으로
     * 렌더링한다. 호출자 ([com.starpiece.docunote.presentation.rendering.DefaultPageRenderer]) 는
     * 본 메서드 호출 전 [Canvas] 좌표계를 page-local origin 으로 정렬해 둔다.
     *
     * # DOCUNOTE-158 Iteration 12 Stage 2 — Pre-144 정합 회복 (D_ITER12-3 = B)
     *
     * Iteration 11 산출의 단순 [Path.lineTo] for-loop + uniform width fallback + 신규 [Paint]
     * 인스턴스 path 는 폐기. Stage 1 ([com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer])
     * 과 동일 [BrushPathBuilder] 활용 — 영구 ↔ 실시간 시각 동등성 자동 보장:
     *
     * 1. [BrushPathBuilder.buildPath] — PenType 분기 Path 산출 (UDQ_ITER12-2 = B + UDQ_ITER12-3 = A):
     *    - PEN / HIGHLIGHTER → [StrokePathGenerator.generateCenterPath] (Catmull-Rom 보간)
     *    - PRESSURE_PEN → [StrokePathGenerator.generateOutlinePath] (variable-width outline path —
     *      D_ITER12-2 = A 회복)
     *    - ERASER → null (영구 stroke 안 ERASER 자체 0 — Iter 11 Stage 3 ERASER mutation 0 정합)
     * 2. [BrushPathBuilder.configureLivePaint] — Pre-144 §부록 B.4 정합 (UDQ_ITER12-7 = A
     *    HIGHLIGHTER cap/join ROUND/ROUND).
     *
     * # Paint 풀 활용 (UDQ_ITER12-5 = A)
     *
     * 본 클래스 안 [PenType] 별 reusable [Paint] 인스턴스 ([penPaint] / [pressurePenPaint] /
     * [highlighterPaint] / [eraserPaint]) 를 [Paint] 풀로 활용. 매 frame 신규 [Paint] 인스턴스
     * 생성 0 (GC 압력 회피). [BrushPathBuilder.configureLivePaint] 가 in-place reset + reconfigure
     * 정합.
     *
     * # ERASER 영역 (Iter 11 Stage 3 정합)
     *
     * 영구 stroke 영역에서 ERASER stroke 자체 0 — [com.starpiece.docunote.application.viewmodel.HandwritingViewModel.endLiveStroke]
     * 의 ERASER mutation 0 정합 (Iter 11 Stage 3 — `eraseStrokeElementsAt` 결선). 본
     * defensive guard 는 [BrushPathBuilder.buildPath] / [BrushPathBuilder.configureLivePaint]
     * 의 ERASER 분기 (null / false) 를 통해 자동 회피.
     *
     * # mediaContext 흡수 (Renderer spec v0.1 §3.2 / §11.4)
     *
     * [RenderMediaContext.dpi] 가 EMU → pixel 변환의 단일 스칼라. [StrokePathGenerator] 인스턴스는
     * 생성자 주입 dpi 기반이므로 본 method 는 본 클래스의 `dpi` 필드 (기존 생성자 주입) 와
     * [mediaContext.dpi] 가 동일함을 가정한다 — DI wiring 영역에서 매체별 DPI 가 정확히 주입되도록
     * 보장한다.
     *
     * # Path 캐시 (UDQ_ITER12-3 영역)
     *
     * 본 [render] override 는 영구 stroke 진입점이므로 [reusablePath] in-place reset path 활용.
     * [BrushPathBuilder.buildPath] 의 `reusePath` 인자에 본 클래스의 [reusablePath] 를 전달하여
     * GC 압력 최소화 (LRU Path 캐시는 [renderStrokeElement] / [renderLiveStroke] 진입점 영역).
     *
     * @param canvas 렌더링 대상 [Canvas]. 호출자가 page-local 좌표계로 정렬한 상태.
     * @param element 렌더링할 [StrokeElement] (penType / color / baseWidth / points).
     * @param mediaContext 매체별 DPI / 색상 공간 / target context (현 v0.1 sRGB 만).
     */
    override fun render(
        canvas: Canvas,
        element: StrokeElement,
        mediaContext: RenderMediaContext
    ) {
        if (element.points.isEmpty()) return

        // Iteration 12 Stage 2 — Pre-144 정합 회복 본문 (D_ITER12-3 = B + UDQ_ITER12-2 = B +
        //   UDQ_ITER12-3 = A + UDQ_ITER12-5 = A + UDQ_ITER12-7 = A).
        //
        //   Iter 11 산출의 단순 lineTo for-loop + uniform width fallback + 신규 Paint 인스턴스
        //   path 는 폐기. Stage 1 (InkPreviewLayer) 과 동일 BrushPathBuilder 활용 — 영구 ↔ 실시간
        //   시각 동등성 자동 보장.

        // Step 1 — Path 산출 (BrushPathBuilder helper — UDQ_ITER12-2 = B + UDQ_ITER12-3 = A).
        //   PEN / HIGHLIGHTER → generateCenterPath (Catmull-Rom)
        //   PRESSURE_PEN → generateOutlinePath (variable-width outline — D_ITER12-2 = A)
        //   ERASER → null (영구 stroke 안 ERASER 자체 0 — Iter 11 Stage 3 정합)
        //
        //   reusablePath in-place reset path 활용 — GC 압력 최소화.
        val path = BrushPathBuilder.buildPath(
            strokeElement = element,
            strokePathGenerator = strokePathGenerator,
            reusePath = reusablePath
        ) ?: return  // ERASER 분기 — buildPath null → 본 영구 stroke 진입점에서 도달 0.

        // Step 2 — PenConfig 변환 (Pre-144 정합 path).
        //   StrokeElement 의 penType / color / baseWidth → PenConfig 로 packing.
        //   BrushPathBuilder.configureLivePaint 인자 시그니처 정합 (Stage 1 과 동일 helper 활용).
        //   minWidth / maxWidth / alpha 는 PenType SSoT 에서 회복 (PenConfig.withPenType 정합) —
        //   본 helper 가 활용하지 않는 필드 (configureLivePaint 는 penType / color / baseWidth /
        //   profile.alpha 만 활용) 이므로 default 값 보존.
        val penConfig = PenConfig(
            penType = element.penType,
            color = element.color,
            baseWidth = element.baseWidth
        )

        // Step 3 — Paint 풀 활용 (UDQ_ITER12-5 = A — per-PenType reusable Paint, GC 압력 0).
        //   매 frame 신규 Paint 인스턴스 생성 0. configureLivePaint 가 in-place reset + reconfigure.
        val paint = acquirePaintForPenType(element.penType)
        val configured = BrushPathBuilder.configureLivePaint(
            paint = paint,
            penConfig = penConfig,
            dpi = mediaContext.dpi
        )
        if (!configured) return  // ERASER 분기 — configureLivePaint false → 본 진입점에서 도달 0.

        // Step 4 — 단일 Path drawPath (Pre-144 정합).
        //   호출자 (DefaultPageRenderer) 가 canvas 를 page-local origin 으로 정렬한 상태.
        canvas.drawPath(path, paint)

        if (Log.isLoggable(TAG, Log.DEBUG)) {
            Log.d(
                TAG,
                "render (Iter 12 Stage 2): element=${element.id.raw}, " +
                    "penType=${element.penType}, points=${element.points.size}, " +
                    "dpi=${mediaContext.dpi}"
            )
        }
    }

    /**
     * Paint 풀 활용 — [PenType] 별 reusable [Paint] 인스턴스 반환 (UDQ_ITER12-5 = A 정합).
     *
     * 본 클래스 안 미리 생성된 [PenType] 별 [Paint] 인스턴스 ([penPaint] / [pressurePenPaint] /
     * [highlighterPaint] / [eraserPaint]) 를 반환. [BrushPathBuilder.configureLivePaint] 가
     * in-place reset + reconfigure 하므로 호출자는 별도 release 불요 (PaintPool acquire/release
     * pattern 정합).
     *
     * # ERASER 영역
     *
     * 영구 stroke 영역에서 ERASER stroke 자체 0 (Iter 11 Stage 3 정합) 이지만, defensive 정합으로
     * [eraserPaint] 반환. 호출자 [render] 의 [BrushPathBuilder.configureLivePaint] false 분기로
     * drawPath 자체 0.
     *
     * @param penType [StrokeElement.penType].
     * @return 해당 [PenType] 의 reusable [Paint] 인스턴스 (in-place 변경 가능).
     */
    private fun acquirePaintForPenType(penType: PenType): Paint {
        return when (penType) {
            PenType.PEN -> penPaint
            PenType.PRESSURE_PEN -> pressurePenPaint
            PenType.HIGHLIGHTER -> highlighterPaint
            PenType.ERASER -> eraserPaint
        }
    }

    /**
     * 재사용 [Path] 인스턴스 ([render] override 진입점 전용 — UDQ_ITER12-3 정합).
     *
     * [BrushPathBuilder.buildPath] 의 `reusePath` 인자로 전달되어 in-place reset + reconfigure
     * 활용. 매 frame 신규 [Path] 인스턴스 생성 0 — GC 압력 최소화.
     *
     * 본 [reusablePath] 는 [render] override 영구 stroke 진입점 전용. [renderStrokeElement] /
     * [renderLiveStroke] 진입점은 별도 LRU [pathCache] / [strokePathGenerator] reusePath 활용
     * (보존 영역).
     */
    private val reusablePath: Path = Path()

    companion object {
        private const val TAG = "HandwritingRenderer"

        /**
         * Path 캐시 최대 크기.
         *
         * LRU 정책으로 최근 사용된 100개의 Path만 유지합니다.
         */
        private const val PATH_CACHE_SIZE = 100
    }

    /**
     * Path 캐시 (LRU).
     *
     * Key: [com.starpiece.docunote.domain.document.model.ElementId.raw] (StrokeElement 식별자).
     * Value: WeakReference<CachedPath>.
     *
     * WeakReference 사용 이유:
     * - 메모리 압박 시 GC가 캐시를 회수할 수 있음
     * - OOM 방지
     */
    private val pathCache = object : LruCache<String, WeakReference<CachedPath>>(PATH_CACHE_SIZE) {
        override fun sizeOf(key: String, value: WeakReference<CachedPath>): Int {
            return 1  // 각 항목을 1로 계산
        }

        override fun entryRemoved(
            evicted: Boolean,
            key: String,
            oldValue: WeakReference<CachedPath>,
            newValue: WeakReference<CachedPath>?
        ) {
            // LRU로 제거되거나 GC될 때
            if (evicted) {
                Log.d(TAG, "Path cache: Evicted stroke $key")
                pathCacheStats.evictions++
            }
        }
    }

    /**
     * 캐시 통계.
     *
     * 캐시 성능 모니터링용 통계를 수집합니다.
     */
    private data class CacheStats(
        var hits: Int = 0,
        var misses: Int = 0,
        var evictions: Int = 0
    ) {
        /**
         * 캐시 히트율 (0.0 ~ 1.0).
         */
        val hitRate: Float
            get() = if (hits + misses > 0) hits.toFloat() / (hits + misses) else 0f
    }

    /**
     * Path 캐시 통계.
     */
    private val pathCacheStats = CacheStats()

    /**
     * 캐시된 Path 데이터.
     *
     * @property path Android Path 객체.
     * @property timestamp 캐시 생성 시각 (무효화 판단용).
     */
    private data class CachedPath(
        val path: Path,
        val timestamp: Long = System.currentTimeMillis()
    )

    /**
     * 가변 굵기 외곽선 Path 생성기.
     *
     * PRESSURE_PEN 의 가변 굵기 렌더링에 사용됩니다.
     * Paint.style = FILL 방식의 Outline Path 를 생성합니다.
     *
     * @see StrokePathGenerator
     */
    private val strokePathGenerator = StrokePathGenerator(dpi)

    /**
     * 가변 굵기 외곽선 채우기 Paint.
     */
    private val outlineFillPaint = Paint().apply {
        style = Paint.Style.FILL
        isAntiAlias = true
    }

    /**
     * Paint 객체 풀 (재사용).
     *
     * Paint 생성 비용을 줄이기 위해 펜 타입별로 미리 생성해둡니다.
     */
    private val penPaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        isAntiAlias = true
    }

    private val pressurePenPaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        isAntiAlias = true
    }

    private val highlighterPaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.SQUARE
        strokeJoin = Paint.Join.MITER
        isAntiAlias = true
        alpha = 128  // 50% 투명도
    }

    private val eraserPaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        isAntiAlias = true
    }

    /**
     * [StrokeElement] 렌더링 — module-internal 진입점 (Path 캐시 + Paint 풀 + 가변 굵기 분기).
     *
     * v2 page overlay 의 [StrokeElement] 를 캐시 기반으로 렌더링합니다. 외부 호출자는
     * 본 메서드 또는 [render] (StrokeRenderer interface) 중 적절한 것을 사용합니다.
     *
     * # v1 → v2 마이그레이션 (DOCUNOTE-158 Stage 2)
     *
     * v1 `renderDrawingElement(element: DrawingElement)` 는 폐기되었습니다 — v2 의
     * 각 stroke 는 [Page.overlays] 안 독립된 [StrokeElement] 이므로, 호출자는 페이지
     * 단위로 본 메서드를 element 마다 직접 호출합니다 (Page-First 정합).
     *
     * @param canvas Android [Canvas].
     * @param element 렌더링할 [StrokeElement] (PageElement sealed 자식 1/3).
     */
    fun renderStrokeElement(canvas: Canvas, element: StrokeElement) {
        if (element.points.isEmpty()) {
            return
        }

        renderElementInternal(canvas, element, isLive = false)
    }

    /**
     * 실시간 스트로크 렌더링 — UDQ-8 = B 정합.
     *
     * 그리는 중인 스트로크를 실시간으로 렌더링합니다. 캐싱하지 않고 매번 새로 그립니다
     * (동적 변화).
     *
     * # UDQ-8 = B 정합 (Compose State<List<StrokePoint>> 기반)
     *
     * EditorCanvas 의 live preview 는 Compose [androidx.compose.runtime.State]<List<StrokePoint>>
     * 에 사용자 펜 입력 중 immutable List 를 누적합니다. endStroke 시점에 모은 List 가
     * 즉시 새 [StrokeElement] 로 packing 되어 [com.starpiece.docunote.domain.editor.EditorCommand.AddOverlay]
     * 로 dispatch 되며, 본 메서드는 endStroke *직전* 까지의 부분 stroke 를 미리보기 위한
     * intermediate immutable [StrokeElement] 를 입력으로 받습니다 (Builder 패턴 회피).
     *
     * @param canvas Android [Canvas].
     * @param element 렌더링할 현재 진행 중인 [StrokeElement] (실시간 미리보기).
     */
    fun renderLiveStroke(canvas: Canvas, element: StrokeElement) {
        if (element.points.isEmpty()) {
            return
        }

        renderElementInternal(canvas, element, isLive = true)
    }

    /**
     * Path 기반 [StrokeElement] 렌더링 (내부 분기 entry point).
     *
     * [PenType] 에 따라 렌더링 방식을 분기합니다:
     * - **PRESSURE_PEN** ([PenType.supportsVariableWidth] = true):
     *   [StrokePathGenerator] 로 가변 굵기 Outline Path 를 생성하고
     *   Paint.style = FILL 로 채워서 렌더링합니다.
     * - **PEN, HIGHLIGHTER, ERASER** (균일 굵기):
     *   [StrokePathConverter] 로 중심선 Path 를 생성하고
     *   Paint.style = STROKE 로 렌더링합니다.
     *
     * @param canvas Android Canvas.
     * @param element 렌더링할 [StrokeElement].
     * @param isLive 실시간 렌더링 여부 (true면 캐싱 안 함).
     */
    private fun renderElementInternal(
        canvas: Canvas,
        element: StrokeElement,
        isLive: Boolean
    ) {
        if (element.penType.supportsVariableWidth()) {
            renderVariableWidthStroke(canvas, element, isLive)
        } else {
            renderUniformWidthStroke(canvas, element, isLive)
        }
    }

    /**
     * 가변 굵기 스트로크 렌더링 (PRESSURE_PEN).
     *
     * [StrokePathGenerator] 로 Outline Path 를 생성하고 [outlineFillPaint] (Paint.style = FILL)
     * 로 채워서 렌더링합니다. 가변 굵기 정보는 Outline Path 자체에 인코딩되어 있으므로
     * Paint 의 strokeWidth 는 설정하지 않습니다.
     *
     * @param canvas Android Canvas.
     * @param element 렌더링할 [StrokeElement] (PRESSURE_PEN).
     * @param isLive 실시간 렌더링 여부 (true면 캐싱 안 함).
     */
    private fun renderVariableWidthStroke(
        canvas: Canvas,
        element: StrokeElement,
        isLive: Boolean
    ) {
        val outlinePath = if (isLive) {
            strokePathGenerator.generateOutlinePath(element)
        } else {
            getCachedOutlinePath(element)
        }
        val paint = configureOutlineFillPaint(element)
        canvas.drawPath(outlinePath, paint)

        if (Log.isLoggable(TAG, Log.DEBUG)) {
            Log.d(
                TAG,
                "renderVariableWidthStroke: element=${element.id.raw}, " +
                    "points=${element.points.size}, isLive=$isLive"
            )
        }
    }

    /**
     * 균일 굵기 스트로크 렌더링 (PEN, HIGHLIGHTER, ERASER).
     *
     * [StrokePathConverter] 로 중심선 Path 를 생성하고 Paint.style = STROKE 로 렌더링합니다.
     *
     * @param canvas Android Canvas.
     * @param element 렌더링할 [StrokeElement] (PEN, HIGHLIGHTER, ERASER).
     * @param isLive 실시간 렌더링 여부 (true면 캐싱 안 함).
     */
    private fun renderUniformWidthStroke(
        canvas: Canvas,
        element: StrokeElement,
        isLive: Boolean
    ) {
        // Paint 설정
        val paint = configurePaint(element)

        // Path 가져오기 (캐시 또는 새로 생성)
        val path = if (isLive) {
            // 실시간: 캐싱하지 않음.
            StrokePathConverter.toPath(element, dpi)
        } else {
            // 완성: 캐시 사용.
            getCachedPath(element)
        }

        // 렌더링
        canvas.drawPath(path, paint)

        if (Log.isLoggable(TAG, Log.DEBUG)) {
            Log.d(
                TAG,
                "renderUniformWidthStroke: element=${element.id.raw}, " +
                    "points=${element.points.size}, isLive=$isLive"
            )
        }
    }

    /**
     * Paint 설정 — 펜 타입과 속성에 따라 풀에서 Paint 를 구성합니다.
     *
     * @param element [StrokeElement].
     * @return 설정된 Paint.
     */
    private fun configurePaint(element: StrokeElement): Paint {
        return when (element.penType) {
            PenType.PEN -> configurePenPaint(element, penPaint)
            PenType.PRESSURE_PEN -> configurePressurePenPaint(element, pressurePenPaint)
            PenType.HIGHLIGHTER -> configureHighlighterPaint(element, highlighterPaint)
            PenType.ERASER -> configureEraserPaint(element, eraserPaint)
        }
    }

    /**
     * 일반 펜 Paint 설정.
     */
    private fun configurePenPaint(element: StrokeElement, paint: Paint): Paint {
        val profile = DeterministicBrush.getProfile(element.penType)

        // 색상 설정
        paint.color = element.color

        // 선 굵기 설정 (DeterministicBrush SSoT → Points → Pixels 변환)
        val effectiveWidth = DeterministicBrush.calculateWidth(
            profile, element.baseWidth, pressure = 0f
        )
        val strokeWidthPixel = CoordinateSystem.pointToPixel(effectiveWidth, dpi)
        paint.strokeWidth = strokeWidthPixel

        // 투명도 설정 (BrushProfile SSoT)
        paint.alpha = profile.alpha

        return paint
    }

    /**
     * 필압 펜 Paint 설정 — 평균 필압으로 대표 굵기 계산 (MVP 간소화).
     *
     * Phase 5+: 포인트별 가변 굵기 outline 은 [StrokePathGenerator] 가 담당합니다 — 본
     * 메서드는 STROKE 모드 fallback 경로 (가변 굵기 분기에서 호출되지 않음).
     */
    private fun configurePressurePenPaint(element: StrokeElement, paint: Paint): Paint {
        val profile = DeterministicBrush.getProfile(element.penType)

        // 색상 설정
        paint.color = element.color

        // 평균 필압 계산 (StrokeElement 는 average 필드를 보유하지 않음 — 인라인 계산).
        val avgPressure = if (element.points.isEmpty()) {
            0f
        } else {
            element.points.map { it.pressure }.average().toFloat()
        }

        val effectiveWidth = DeterministicBrush.calculateStrokeWidth(
            profile, element.baseWidth, avgPressure
        )
        val strokeWidthPixel = CoordinateSystem.pointToPixel(effectiveWidth, dpi)
        paint.strokeWidth = strokeWidthPixel

        // 투명도 설정 (BrushProfile SSoT)
        paint.alpha = profile.alpha

        Log.d(
            TAG,
            "configurePressurePenPaint: avgPressure=$avgPressure, " +
                "effectiveWidth=$effectiveWidth, widthPixel=$strokeWidthPixel"
        )

        return paint
    }

    /**
     * 형광펜 Paint 설정 — 반투명, 넓은 선.
     */
    private fun configureHighlighterPaint(element: StrokeElement, paint: Paint): Paint {
        val profile = DeterministicBrush.getProfile(element.penType)

        // 색상 설정
        paint.color = element.color

        // 형광펜 선 굵기 설정 (DeterministicBrush SSoT: widthMultiplier=3.0x)
        val effectiveWidth = DeterministicBrush.calculateWidth(
            profile, element.baseWidth, pressure = 0f
        )
        val strokeWidthPixel = CoordinateSystem.pointToPixel(effectiveWidth, dpi)
        paint.strokeWidth = strokeWidthPixel

        // 투명도 설정 (BrushProfile SSoT: alpha=128)
        paint.alpha = profile.alpha

        return paint
    }

    /**
     * 지우개 Paint 설정 — 시각적 피드백 전용 (실제 삭제는 Application Layer 책임).
     */
    private fun configureEraserPaint(element: StrokeElement, paint: Paint): Paint {
        val profile = DeterministicBrush.getProfile(element.penType)

        // 지우개 색상: 흰색 (시각적 표시용)
        paint.color = Color.WHITE

        // 지우개 팁 크기 설정 (DeterministicBrush SSoT)
        val effectiveWidth = DeterministicBrush.calculateWidth(
            profile, element.baseWidth, pressure = 0f
        )
        val strokeWidthPixel = CoordinateSystem.pointToPixel(effectiveWidth, dpi)
        paint.strokeWidth = strokeWidthPixel

        // 투명도 설정 (BrushProfile SSoT)
        paint.alpha = profile.alpha

        return paint
    }

    /**
     * 캐시에서 Path 가져오기 — 캐시 미스 시 [StrokePathConverter] 로 새로 생성.
     */
    private fun getCachedPath(element: StrokeElement): Path {
        val cacheKey = element.id.raw

        // 캐시 조회
        val cachedRef = pathCache.get(cacheKey)
        val cached = cachedRef?.get()

        if (cached != null) {
            // 캐시 히트
            pathCacheStats.hits++
            if (Log.isLoggable(TAG, Log.DEBUG)) {
                Log.d(
                    TAG,
                    "getCachedPath: Cache HIT for stroke $cacheKey " +
                        "(hits=${pathCacheStats.hits})"
                )
            }
            return cached.path
        }

        // 캐시 미스 → 새로 생성
        pathCacheStats.misses++
        if (Log.isLoggable(TAG, Log.DEBUG)) {
            Log.d(
                TAG,
                "getCachedPath: Cache MISS for stroke $cacheKey, creating new Path " +
                    "(misses=${pathCacheStats.misses})"
            )
        }
        val newPath = StrokePathConverter.toPath(element, dpi)
        val cachedPath = CachedPath(newPath)

        // 캐시에 저장 (WeakReference로)
        pathCache.put(cacheKey, WeakReference(cachedPath))

        return newPath
    }

    /**
     * 가변 굵기 외곽선 채우기 Paint 설정.
     */
    private fun configureOutlineFillPaint(element: StrokeElement): Paint {
        val profile = DeterministicBrush.getProfile(element.penType)
        outlineFillPaint.color = element.color
        outlineFillPaint.alpha = profile.alpha
        return outlineFillPaint
    }

    /**
     * 캐시에서 Outline Path 가져오기 — 캐시 미스 시 [StrokePathGenerator] 로 새로 생성.
     */
    private fun getCachedOutlinePath(element: StrokeElement): Path {
        val cacheKey = element.id.raw

        // 캐시 조회
        val cachedRef = pathCache.get(cacheKey)
        val cached = cachedRef?.get()

        if (cached != null) {
            // 캐시 히트
            pathCacheStats.hits++
            if (Log.isLoggable(TAG, Log.DEBUG)) {
                Log.d(
                    TAG,
                    "getCachedOutlinePath: Cache HIT for stroke $cacheKey " +
                        "(hits=${pathCacheStats.hits})"
                )
            }
            return cached.path
        }

        // 캐시 미스 -> StrokePathGenerator로 Outline Path 생성
        pathCacheStats.misses++
        if (Log.isLoggable(TAG, Log.DEBUG)) {
            Log.d(
                TAG,
                "getCachedOutlinePath: Cache MISS for stroke $cacheKey, generating outline " +
                    "Path (misses=${pathCacheStats.misses})"
            )
        }
        val newPath = strokePathGenerator.generateOutlinePath(element)
        val cachedPath = CachedPath(newPath)

        // 캐시에 저장 (WeakReference로)
        pathCache.put(cacheKey, WeakReference(cachedPath))

        return newPath
    }

    /**
     * 캐시 무효화 — 특정 [StrokeElement] 의 캐시를 제거합니다.
     *
     * @param elementIdRaw [com.starpiece.docunote.domain.document.model.ElementId.raw] 값.
     */
    fun invalidateCache(elementIdRaw: String) {
        pathCache.remove(elementIdRaw)
        Log.d(TAG, "invalidateCache: Removed stroke $elementIdRaw from cache")
    }

    /**
     * Stroke 캐시 무효화 — [invalidateCache] 와 동등 (역사적 호환 alias).
     */
    fun invalidateStrokeCache(elementIdRaw: String) {
        pathCache.remove(elementIdRaw)
        Log.d(TAG, "invalidateStrokeCache: Removed stroke $elementIdRaw from path cache")
    }

    /**
     * 전체 캐시 초기화 — 메모리 압박 시 또는 Document 변경 시 호출됩니다.
     */
    fun clearCache() {
        pathCache.evictAll()
        Log.d(TAG, "clearCache: All cache cleared")
    }

    /**
     * 메모리 부족 시 캐시 정리.
     */
    fun onLowMemory() {
        val pathCacheSize = pathCache.size()
        pathCache.evictAll()
        Log.w(TAG, "onLowMemory: cleared Path cache ($pathCacheSize entries)")
    }

    /**
     * 캐시 통계 조회 (디버깅 및 성능 분석용).
     *
     * @return (현재 크기, 최대 크기, 히트율).
     */
    fun getCacheStatistics(): Triple<Int, Int, Float> {
        val currentSize = pathCache.size()
        val maxSize = pathCache.maxSize()
        val hitCount = pathCache.hitCount()
        val missCount = pathCache.missCount()
        val hitRate = if (hitCount + missCount > 0) {
            hitCount.toFloat() / (hitCount + missCount)
        } else {
            0f
        }

        return Triple(currentSize, maxSize, hitRate)
    }

    /**
     * 상세 캐시 통계 조회.
     */
    fun getCacheStatisticsDetailed(): Map<String, Any> {
        return mapOf(
            "path" to mapOf(
                "size" to pathCache.size(),
                "maxSize" to pathCache.maxSize(),
                "hits" to pathCacheStats.hits,
                "misses" to pathCacheStats.misses,
                "evictions" to pathCacheStats.evictions,
                "hitRate" to pathCacheStats.hitRate
            )
        )
    }

    /**
     * 리소스 정리 — Renderer 사용 종료 시 호출.
     */
    fun cleanup() {
        clearCache()
        // Paint 객체는 재사용되므로 별도 정리 불필요
    }
}
