package com.starpiece.docunote.presentation.handwriting.rendering

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.Log
import android.util.LruCache
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.ink.strokes.Stroke as InkStroke
import com.starpiece.docunote.domain.document.model.DrawingElement
import com.starpiece.docunote.domain.handwriting.brush.DeterministicBrush
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.presentation.handwriting.compose.InkStrokeConverter
import com.starpiece.docunote.presentation.handwriting.compose.BrushFactory
import com.starpiece.docunote.presentation.rendering.StrokePathConverter
import com.starpiece.docunote.presentation.rendering.StrokePathGenerator
import java.lang.ref.WeakReference

/**
 * 손글씨 렌더러 (Phase 4 완성)
 *
 * Canvas에 손글씨 스트로크를 렌더링합니다.
 *
 * 책임:
 * - Stroke → Android Path 변환 및 캐싱
 * - 실시간 렌더링 (그리는 중인 스트로크)
 * - 완성된 스트로크 렌더링
 * - 펜 타입별 렌더링 (PEN, PRESSURE_PEN, HIGHLIGHTER)
 * - Path 캐싱 (LRU Cache)
 *
 * MVP Phase 4:
 * - 벡터 기반 렌더링 (Android Path)
 * - LRU 캐싱 (최대 100개)
 * - 필압 기반 선 굵기 변화
 * - 하드웨어 가속 지원
 *
 * Phase 5+:
 * - Dirty Region Tracking (변경된 영역만 재렌더링)
 * - OpenGL ES 렌더링 (120Hz 최적화)
 * - 스트로크 선택 UI
 * - 지우개 효과
 *
 * 성능 목표:
 * - 60fps (16ms 레이턴시)
 * - Path 캐싱으로 불필요한 재계산 방지
 * - WeakReference로 메모리 효율 향상
 *
 * 사용 예:
 * ```kotlin
 * val renderer = HandwritingRenderer(dpi)
 * canvas.save()
 * renderer.renderDrawingElement(canvas, drawingElement)
 * canvas.restore()
 * ```
 *
 * @property dpi 화면 DPI (EMU → Pixel 변환용)
 */
class HandwritingRenderer(
    private val dpi: Float
) {
    companion object {
        private const val TAG = "HandwritingRenderer"

        /**
         * Path 캐시 최대 크기
         *
         * LRU 정책으로 최근 사용된 100개의 Path만 유지합니다.
         */
        private const val PATH_CACHE_SIZE = 100

        /**
         * InkStroke 캐시 최대 크기
         *
         * LRU 정책으로 최근 사용된 100개의 InkStroke만 유지합니다.
         * Phase 2: Ink API 통합 시 사용
         */
        private const val INK_STROKE_CACHE_SIZE = 100

        /**
         * Ink API 최대 연속 실패 횟수 (Stage 3)
         *
         * 이 횟수 이상 연속으로 실패하면 Ink API 자동 비활성화
         */
        private const val MAX_INK_API_FAILURES = 3
    }

    /**
     * Path 캐시 (LRU)
     *
     * Key: Stroke ID
     * Value: WeakReference<CachedPath>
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
     * Ink API 렌더러 (lazy 초기화)
     *
     * Android Ink API 기반 렌더링에 사용됩니다.
     * Phase 2: Ink API 통합 시 활성화
     *
     * Lazy 초기화:
     * - 실제 사용 시점에만 생성
     * - 메모리 효율성 향상
     */
    private var canvasStrokeRenderer: CanvasStrokeRenderer? = null

    /**
     * Ink API 사용 여부
     *
     * true: Ink API 기반 렌더링 사용
     * false: Path 기반 렌더링 사용 (커스텀 StrokePathGenerator/StrokePathConverter)
     *
     * DOCUNOTE-98 Stage 1: 기본값을 false로 변경하여 완성 스트로크를 커스텀 Path 경로로 전환.
     * - PRESSURE_PEN: StrokePathGenerator.generateOutlinePath() + Paint.FILL
     * - PEN/HIGHLIGHTER/ERASER: StrokePathConverter.toPath() + Paint.STROKE
     *
     * Ink API 관련 코드(renderStrokeWithInkApi, getCachedInkStroke 등)는
     * DOCUNOTE-95에서 일괄 제거 예정이므로 이 파일에서는 삭제하지 않습니다.
     */
    private var useInkApi: Boolean = false

    /**
     * InkStroke 캐시 (LRU)
     *
     * Key: Stroke ID
     * Value: WeakReference<CachedInkStroke>
     *
     * Phase 2: Ink API 통합 시 사용
     * - Domain Stroke를 Ink Stroke로 변환 후 캐싱
     * - WeakReference로 메모리 효율성 확보
     */
    private val inkStrokeCache = object : LruCache<String, WeakReference<CachedInkStroke>>(INK_STROKE_CACHE_SIZE) {
        override fun sizeOf(key: String, value: WeakReference<CachedInkStroke>): Int {
            return 1  // 각 항목을 1로 계산
        }

        override fun entryRemoved(
            evicted: Boolean,
            key: String,
            oldValue: WeakReference<CachedInkStroke>,
            newValue: WeakReference<CachedInkStroke>?
        ) {
            // LRU로 제거되거나 GC될 때
            if (evicted) {
                Log.d(TAG, "InkStroke cache: Evicted stroke $key")
                inkStrokeCacheStats.evictions++
            }
        }
    }

    /**
     * 캐시 통계 (Stage 3)
     *
     * 캐시 성능 모니터링용 통계를 수집합니다.
     * - hits: 캐시 히트 횟수
     * - misses: 캐시 미스 횟수
     * - evictions: 캐시 제거 횟수 (LRU 또는 메모리 압박)
     */
    private data class CacheStats(
        var hits: Int = 0,
        var misses: Int = 0,
        var evictions: Int = 0
    ) {
        /**
         * 캐시 히트율 (0.0 ~ 1.0)
         *
         * 0.0: 모든 요청이 미스 (캐시 부재)
         * 1.0: 모든 요청이 히트 (캐시 완벽)
         */
        val hitRate: Float
            get() = if (hits + misses > 0) hits.toFloat() / (hits + misses) else 0f
    }

    /**
     * Path 캐시 통계
     */
    private val pathCacheStats = CacheStats()

    /**
     * InkStroke 캐시 통계
     */
    private val inkStrokeCacheStats = CacheStats()

    /**
     * Ink API 연속 실패 카운터 (Stage 3)
     *
     * Ink API 렌더링이 연속으로 실패하면, 자동으로 Path 기반 렌더링으로 폴백합니다.
     * 반복적인 오류 로깅을 줄이고 성능을 보장합니다.
     */
    private var inkApiFailureCount = 0

    /**
     * 캐시된 Path 데이터
     *
     * @property path Android Path 객체
     * @property timestamp 캐시 생성 시각 (무효화 판단용)
     */
    private data class CachedPath(
        val path: Path,
        val timestamp: Long = System.currentTimeMillis()
    )

    /**
     * 캐시된 InkStroke 데이터 (Phase 2+)
     *
     * @property inkStroke Android Ink API InkStroke 객체
     * @property timestamp 캐시 생성 시각 (무효화 판단용)
     */
    private data class CachedInkStroke(
        val inkStroke: InkStroke,
        val timestamp: Long = System.currentTimeMillis()
    )

    /**
     * 가변 굵기 외곽선 Path 생성기
     *
     * PRESSURE_PEN의 가변 굵기 렌더링에 사용됩니다.
     * Paint.style = FILL 방식의 Outline Path를 생성합니다.
     *
     * @see StrokePathGenerator
     */
    private val strokePathGenerator = StrokePathGenerator(dpi)

    /**
     * 가변 굵기 외곽선 채우기 Paint
     *
     * [StrokePathGenerator]가 생성한 Outline Path를 채우는 데 사용됩니다.
     * Paint.style = FILL이므로 strokeWidth, strokeCap, strokeJoin은 불필요합니다.
     * 가변 굵기 정보는 Path 자체에 인코딩되어 있습니다.
     */
    private val outlineFillPaint = Paint().apply {
        style = Paint.Style.FILL
        isAntiAlias = true
    }

    /**
     * Paint 객체 풀 (재사용)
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
     * DrawingElement 렌더링
     *
     * DrawingElement 내 모든 Stroke를 렌더링합니다.
     *
     * @param canvas Android Canvas
     * @param element 렌더링할 DrawingElement
     */
    fun renderDrawingElement(canvas: Canvas, element: DrawingElement) {
        if (element.isEmpty()) {
            return
        }

        for (stroke in element.strokes) {
            renderStroke(canvas, stroke, isLive = false)
        }
    }

    /**
     * 실시간 스트로크 렌더링
     *
     * 그리는 중인 스트로크를 실시간으로 렌더링합니다.
     * 캐싱하지 않고 매번 새로 그립니다 (동적 변화).
     *
     * @param canvas Android Canvas
     * @param stroke 렌더링할 현재 Stroke
     */
    fun renderLiveStroke(canvas: Canvas, stroke: Stroke) {
        if (stroke.isEmpty()) {
            return
        }

        renderStroke(canvas, stroke, isLive = true)
    }

    /**
     * Stroke 렌더링 (메인 진입점)
     *
     * useInkApi 플래그에 따라 Ink API 또는 Path 기반 렌더링으로 분기합니다.
     *
     * @param canvas Android Canvas
     * @param stroke 렌더링할 Stroke
     * @param isLive 실시간 렌더링 여부 (true면 캐싱 안 함)
     */
    private fun renderStroke(canvas: Canvas, stroke: Stroke, isLive: Boolean) {
        if (useInkApi) {
            renderStrokeWithInkApi(canvas, stroke, isLive)
        } else {
            renderStrokeWithPath(canvas, stroke, isLive)
        }
    }

    /**
     * Ink API 기반 Stroke 렌더링
     *
     * Android Ink API를 사용하여 가변 굵기 렌더링을 수행합니다.
     * InkStroke로 변환하여 렌더링하며, 실패 시 Path 기반으로 폴백합니다.
     *
     * **렌더링 과정**:
     * 1. InkStroke 변환 (Domain Stroke → Ink API InkStroke)
     * 2. 캐시 조회 또는 생성
     * 3. CanvasStrokeRenderer로 렌더링
     * 4. 실패 시 Path 기반으로 폴백
     *
     * **Stage 3: 연속 실패 처리**:
     * - 연속 MAX_INK_API_FAILURES(3)회 실패 시 Ink API 자동 비활성화
     * - Path 기반 렌더링으로 자동 폴백하여 성능 저하 방지
     *
     * @param canvas Android Canvas
     * @param stroke 렌더링할 Stroke
     * @param isLive 실시간 렌더링 여부
     */
    private fun renderStrokeWithInkApi(canvas: Canvas, stroke: Stroke, isLive: Boolean) {
        // 연속 실패 시 자동으로 Path로 전환
        if (inkApiFailureCount >= MAX_INK_API_FAILURES) {
            Log.w(TAG, "Ink API disabled due to repeated failures ($inkApiFailureCount/$MAX_INK_API_FAILURES), using Path")
            renderStrokeWithPath(canvas, stroke, isLive)
            return
        }

        val startTime = System.nanoTime()
        try {
            // 1. InkStroke 변환 또는 캐시에서 조회
            val strokeId = stroke.id
            val inkStroke = if (isLive) {
                // 실시간: 캐싱하지 않음
                InkStrokeConverter.toInkStroke(stroke, dpi)
            } else {
                // 완성: 캐시 사용
                getCachedInkStroke(stroke)
            }

            // 2. CanvasStrokeRenderer로 렌더링
            val renderer = getOrCreateStrokeRenderer()
            renderer.draw(canvas, inkStroke, android.graphics.Matrix())

            // 성공 시 실패 카운터 리셋
            if (inkApiFailureCount > 0) {
                Log.d(TAG, "Ink API rendering succeeded, resetting failure counter from $inkApiFailureCount")
                inkApiFailureCount = 0
            }

            // 성능 로깅 (Stage 3)
            val elapsedMs = (System.nanoTime() - startTime) / 1_000_000f
            if (Log.isLoggable(TAG, Log.DEBUG)) {
                Log.d(TAG, "renderStrokeWithInkApi: stroke=$strokeId, points=${stroke.getPointCount()}, time=${String.format("%.2f", elapsedMs)}ms, isLive=$isLive")
            }
            if (elapsedMs > 8.3f) { // 120fps 프레임 시간 초과
                Log.w(TAG, "Ink API render exceeded 120fps budget: ${String.format("%.2f", elapsedMs)}ms")
            }

        } catch (e: Exception) {
            // 실패 카운터 증가
            inkApiFailureCount++
            Log.w(TAG, "Ink API rendering failed for stroke ${stroke.id} ($inkApiFailureCount/$MAX_INK_API_FAILURES), falling back to Path", e)

            // 실패 시 Path 기반으로 폴백
            renderStrokeWithPath(canvas, stroke, isLive)
        }
    }

    /**
     * Path 기반 Stroke 렌더링 (폴백용)
     *
     * 기존 Path 기반 렌더링입니다.
     * Ink API 실패 시 또는 useInkApi=false일 때 사용됩니다.
     *
     * PenType에 따라 렌더링 방식을 분기합니다:
     * - **PRESSURE_PEN** ([PenType.supportsVariableWidth] = true):
     *   [StrokePathGenerator]로 가변 굵기 Outline Path를 생성하고
     *   Paint.style = FILL로 채워서 렌더링합니다.
     * - **PEN, HIGHLIGHTER, ERASER** (균일 굵기):
     *   기존 [StrokePathConverter]로 중심선 Path를 생성하고
     *   Paint.style = STROKE로 렌더링합니다.
     *
     * @param canvas Android Canvas
     * @param stroke 렌더링할 Stroke
     * @param isLive 실시간 렌더링 여부 (true면 캐싱 안 함)
     */
    private fun renderStrokeWithPath(canvas: Canvas, stroke: Stroke, isLive: Boolean) {
        if (stroke.penType.supportsVariableWidth()) {
            // 가변 굵기 -> Outline Path + FILL
            renderVariableWidthStroke(canvas, stroke, isLive)
        } else {
            // 균일 굵기 -> 기존 STROKE 방식
            renderUniformWidthStroke(canvas, stroke, isLive)
        }
    }

    /**
     * 가변 굵기 스트로크 렌더링 (PRESSURE_PEN)
     *
     * [StrokePathGenerator]로 Outline Path를 생성하고
     * [outlineFillPaint] (Paint.style = FILL)로 채워서 렌더링합니다.
     *
     * 가변 굵기 정보는 Outline Path 자체에 인코딩되어 있으므로
     * Paint의 strokeWidth는 설정하지 않습니다.
     *
     * @param canvas Android Canvas
     * @param stroke 렌더링할 Stroke (PRESSURE_PEN)
     * @param isLive 실시간 렌더링 여부 (true면 캐싱 안 함)
     */
    private fun renderVariableWidthStroke(canvas: Canvas, stroke: Stroke, isLive: Boolean) {
        val outlinePath = if (isLive) {
            strokePathGenerator.generateOutlinePath(stroke)
        } else {
            getCachedOutlinePath(stroke)
        }
        val paint = configureOutlineFillPaint(stroke)
        canvas.drawPath(outlinePath, paint)

        // 디버깅 (성능 영향 최소화)
        if (Log.isLoggable(TAG, Log.DEBUG)) {
            Log.d(TAG, "renderVariableWidthStroke: stroke=${stroke.id}, points=${stroke.getPointCount()}, isLive=$isLive")
        }
    }

    /**
     * 균일 굵기 스트로크 렌더링 (PEN, HIGHLIGHTER, ERASER)
     *
     * 기존 [StrokePathConverter]로 중심선 Path를 생성하고
     * Paint.style = STROKE로 렌더링합니다.
     * 기존 동작을 그대로 유지합니다.
     *
     * @param canvas Android Canvas
     * @param stroke 렌더링할 Stroke (PEN, HIGHLIGHTER, ERASER)
     * @param isLive 실시간 렌더링 여부 (true면 캐싱 안 함)
     */
    private fun renderUniformWidthStroke(canvas: Canvas, stroke: Stroke, isLive: Boolean) {
        // Paint 설정
        val paint = configurePaint(stroke)

        // Path 가져오기 (캐시 또는 새로 생성)
        val path = if (isLive) {
            // 실시간: 캐싱하지 않음
            // Domain Stroke를 Presentation Path로 변환 (StrokePathConverter 사용)
            StrokePathConverter.toPath(stroke, dpi)
        } else {
            // 완성: 캐시 사용
            getCachedPath(stroke)
        }

        // 렌더링
        canvas.drawPath(path, paint)

        // 디버깅 (성능 영향 최소화)
        if (Log.isLoggable(TAG, Log.DEBUG)) {
            Log.d(TAG, "renderUniformWidthStroke: stroke=${stroke.id}, points=${stroke.getPointCount()}, isLive=$isLive")
        }
    }

    /**
     * Paint 설정
     *
     * 펜 타입과 속성에 따라 Paint를 구성합니다.
     *
     * @param stroke Stroke 객체
     * @return 설정된 Paint
     */
    private fun configurePaint(stroke: Stroke): Paint {
        return when (stroke.penType) {
            PenType.PEN -> configurePenPaint(stroke, penPaint)
            PenType.PRESSURE_PEN -> configurePressurePenPaint(stroke, pressurePenPaint)
            PenType.HIGHLIGHTER -> configureHighlighterPaint(stroke, highlighterPaint)
            PenType.ERASER -> configureEraserPaint(stroke, eraserPaint)
        }
    }

    /**
     * 일반 펜 Paint 설정
     *
     * @param stroke Stroke 객체
     * @param paint Paint 객체 (재사용)
     * @return 설정된 Paint
     */
    private fun configurePenPaint(stroke: Stroke, paint: Paint): Paint {
        val profile = DeterministicBrush.getProfile(stroke.penType)

        // 색상 설정
        paint.color = stroke.color

        // 선 굵기 설정 (DeterministicBrush SSoT → Points → Pixels 변환)
        val effectiveWidth = DeterministicBrush.calculateWidth(
            profile, stroke.baseWidth, pressure = 0f
        )
        val strokeWidthPixel = CoordinateSystem.pointToPixel(effectiveWidth, dpi)
        paint.strokeWidth = strokeWidthPixel

        // 투명도 설정 (BrushProfile SSoT)
        paint.alpha = profile.alpha

        return paint
    }

    /**
     * 필압 펜 Paint 설정
     *
     * 필압에 따라 선 굵기가 변화합니다.
     * 평균 필압으로 대표 굵기를 계산합니다 (MVP 간소화).
     * Phase 5+: 포인트별로 굵기를 다르게 렌더링
     *
     * @param stroke Stroke 객체
     * @param paint Paint 객체 (재사용)
     * @return 설정된 Paint
     */
    private fun configurePressurePenPaint(stroke: Stroke, paint: Paint): Paint {
        val profile = DeterministicBrush.getProfile(stroke.penType)

        // 색상 설정
        paint.color = stroke.color

        // 필압 기반 선 굵기 계산 (DeterministicBrush SSoT)
        val avgPressure = stroke.getAveragePressure()
        val effectiveWidth = DeterministicBrush.calculateStrokeWidth(
            profile, stroke.baseWidth, avgPressure
        )
        val strokeWidthPixel = CoordinateSystem.pointToPixel(effectiveWidth, dpi)
        paint.strokeWidth = strokeWidthPixel

        // 투명도 설정 (BrushProfile SSoT)
        paint.alpha = profile.alpha

        Log.d(TAG, "configurePressurePenPaint: avgPressure=$avgPressure, effectiveWidth=$effectiveWidth, widthPixel=$strokeWidthPixel")

        return paint
    }

    /**
     * 형광펜 Paint 설정
     *
     * 반투명하고 넓은 선으로 렌더링됩니다.
     *
     * @param stroke Stroke 객체
     * @param paint Paint 객체 (재사용)
     * @return 설정된 Paint
     */
    private fun configureHighlighterPaint(stroke: Stroke, paint: Paint): Paint {
        val profile = DeterministicBrush.getProfile(stroke.penType)

        // 색상 설정
        paint.color = stroke.color

        // 형광펜 선 굵기 설정 (DeterministicBrush SSoT: widthMultiplier=3.0x)
        val effectiveWidth = DeterministicBrush.calculateWidth(
            profile, stroke.baseWidth, pressure = 0f
        )
        val strokeWidthPixel = CoordinateSystem.pointToPixel(effectiveWidth, dpi)
        paint.strokeWidth = strokeWidthPixel

        // 투명도 설정 (BrushProfile SSoT: alpha=128)
        paint.alpha = profile.alpha

        return paint
    }

    /**
     * 지우개 Paint 설정
     *
     * 지우개 팁 크기로 렌더링됩니다.
     * 실제 삭제는 HitTest 기반으로 Application Layer에서 처리됩니다.
     * 여기서는 시각적 피드백(흰색 선)만 제공합니다.
     *
     * @param stroke Stroke 객체
     * @param paint Paint 객체 (재사용)
     * @return 설정된 Paint
     */
    private fun configureEraserPaint(stroke: Stroke, paint: Paint): Paint {
        val profile = DeterministicBrush.getProfile(stroke.penType)

        // 지우개 색상: 흰색 (시각적 표시용)
        paint.color = Color.WHITE

        // 지우개 팁 크기 설정 (DeterministicBrush SSoT)
        val effectiveWidth = DeterministicBrush.calculateWidth(
            profile, stroke.baseWidth, pressure = 0f
        )
        val strokeWidthPixel = CoordinateSystem.pointToPixel(effectiveWidth, dpi)
        paint.strokeWidth = strokeWidthPixel

        // 투명도 설정 (BrushProfile SSoT)
        paint.alpha = profile.alpha

        return paint
    }

    /**
     * 캐시에서 Path 가져오기
     *
     * 캐시에 없으면 새로 생성하여 캐시에 저장합니다.
     *
     * **Stage 3: 통계 추적**
     * - pathCacheStats 업데이트 (히트/미스)
     *
     * @param stroke Stroke 객체
     * @return Android Path
     */
    private fun getCachedPath(stroke: Stroke): Path {
        val strokeId = stroke.id

        // 캐시 조회
        val cachedRef = pathCache.get(strokeId)
        val cached = cachedRef?.get()

        if (cached != null) {
            // 캐시 히트
            pathCacheStats.hits++
            if (Log.isLoggable(TAG, Log.DEBUG)) {
                Log.d(TAG, "getCachedPath: Cache HIT for stroke $strokeId (hits=${pathCacheStats.hits})")
            }
            return cached.path
        }

        // 캐시 미스 → 새로 생성
        pathCacheStats.misses++
        if (Log.isLoggable(TAG, Log.DEBUG)) {
            Log.d(TAG, "getCachedPath: Cache MISS for stroke $strokeId, creating new Path (misses=${pathCacheStats.misses})")
        }
        // Domain Stroke를 Presentation Path로 변환 (StrokePathConverter 사용)
        val newPath = StrokePathConverter.toPath(stroke, dpi)
        val cachedPath = CachedPath(newPath)

        // 캐시에 저장 (WeakReference로)
        pathCache.put(strokeId, WeakReference(cachedPath))

        return newPath
    }

    /**
     * 가변 굵기 외곽선 채우기 Paint 설정
     *
     * [StrokePathGenerator]가 생성한 Outline Path를 FILL로 채울 때의 Paint를 구성합니다.
     * 가변 굵기 정보는 Path 자체에 인코딩되어 있으므로
     * STROKE 관련 속성(strokeWidth, strokeCap, strokeJoin)은 불필요합니다.
     *
     * color와 alpha만 설정합니다.
     *
     * @param stroke Stroke 객체 (PRESSURE_PEN)
     * @return 설정된 Paint (style = FILL)
     */
    private fun configureOutlineFillPaint(stroke: Stroke): Paint {
        val profile = DeterministicBrush.getProfile(stroke.penType)
        outlineFillPaint.color = stroke.color
        outlineFillPaint.alpha = profile.alpha
        return outlineFillPaint
    }

    /**
     * 캐시에서 Outline Path 가져오기
     *
     * [StrokePathGenerator]가 생성한 Outline Path를 캐시합니다.
     * 기존 [pathCache]를 동일하게 사용합니다.
     *
     * 캐시 키: stroke.id (기존과 동일)
     * 캐시 크기: LRU [PATH_CACHE_SIZE] (기존과 동일)
     *
     * PRESSURE_PEN 스트로크와 다른 PenType의 스트로크는
     * stroke.id가 고유하므로 캐시 키 충돌이 발생하지 않습니다.
     *
     * @param stroke Stroke 객체 (PRESSURE_PEN)
     * @return Outline Path (Paint.style = FILL용)
     */
    private fun getCachedOutlinePath(stroke: Stroke): Path {
        val strokeId = stroke.id

        // 캐시 조회
        val cachedRef = pathCache.get(strokeId)
        val cached = cachedRef?.get()

        if (cached != null) {
            // 캐시 히트
            pathCacheStats.hits++
            if (Log.isLoggable(TAG, Log.DEBUG)) {
                Log.d(TAG, "getCachedOutlinePath: Cache HIT for stroke $strokeId (hits=${pathCacheStats.hits})")
            }
            return cached.path
        }

        // 캐시 미스 -> StrokePathGenerator로 Outline Path 생성
        pathCacheStats.misses++
        if (Log.isLoggable(TAG, Log.DEBUG)) {
            Log.d(TAG, "getCachedOutlinePath: Cache MISS for stroke $strokeId, generating outline Path (misses=${pathCacheStats.misses})")
        }
        val newPath = strokePathGenerator.generateOutlinePath(stroke)
        val cachedPath = CachedPath(newPath)

        // 캐시에 저장 (WeakReference로)
        pathCache.put(strokeId, WeakReference(cachedPath))

        return newPath
    }

    /**
     * 캐시에서 InkStroke 가져오기
     *
     * 캐시에 없으면 새로 생성하여 캐시에 저장합니다.
     * Phase 2+: Ink API 통합 시 사용
     *
     * **Stage 3: 통계 추적**
     * - inkStrokeCacheStats 업데이트 (히트/미스)
     *
     * @param stroke Domain Stroke 객체
     * @return Ink API InkStroke
     */
    private fun getCachedInkStroke(stroke: Stroke): InkStroke {
        val strokeId = stroke.id

        // 캐시 조회
        val cachedRef = inkStrokeCache.get(strokeId)
        val cached = cachedRef?.get()

        if (cached != null) {
            // 캐시 히트
            inkStrokeCacheStats.hits++
            if (Log.isLoggable(TAG, Log.DEBUG)) {
                Log.d(TAG, "getCachedInkStroke: Cache HIT for stroke $strokeId (hits=${inkStrokeCacheStats.hits})")
            }
            return cached.inkStroke
        }

        // 캐시 미스 → 새로 생성
        inkStrokeCacheStats.misses++
        if (Log.isLoggable(TAG, Log.DEBUG)) {
            Log.d(TAG, "getCachedInkStroke: Cache MISS for stroke $strokeId, creating new InkStroke (misses=${inkStrokeCacheStats.misses})")
        }
        // Domain Stroke를 Ink API InkStroke로 변환 (InkStrokeConverter 사용)
        val newInkStroke = InkStrokeConverter.toInkStroke(stroke, dpi)
        val cachedInkStroke = CachedInkStroke(newInkStroke)

        // 캐시에 저장 (WeakReference로)
        inkStrokeCache.put(strokeId, WeakReference(cachedInkStroke))

        return newInkStroke
    }

    /**
     * 캐시 무효화
     *
     * 특정 Stroke의 캐시를 제거합니다.
     * Stroke 수정 시 호출됩니다.
     *
     * @param strokeId Stroke ID
     */
    fun invalidateCache(strokeId: String) {
        pathCache.remove(strokeId)
        Log.d(TAG, "invalidateCache: Removed stroke $strokeId from cache")
    }

    /**
     * Stroke 캐시 무효화 (Stage 3)
     *
     * 특정 Stroke의 모든 캐시(Path, InkStroke)를 제거합니다.
     * 통합된 캐시 관리 메서드입니다.
     *
     * @param strokeId Stroke ID
     */
    fun invalidateStrokeCache(strokeId: String) {
        pathCache.remove(strokeId)
        inkStrokeCache.remove(strokeId)
        Log.d(TAG, "invalidateStrokeCache: Removed stroke $strokeId from all caches")
    }

    /**
     * 전체 캐시 초기화
     *
     * 모든 캐시를 제거합니다.
     * 메모리 압박 시 또는 Document 변경 시 호출됩니다.
     */
    fun clearCache() {
        pathCache.evictAll()
        Log.d(TAG, "clearCache: All cache cleared")
    }

    /**
     * 메모리 부족 시 캐시 정리 (Stage 3)
     *
     * 메모리 압박 상황에서 캐시 크기를 줄입니다.
     * 각 캐시의 50%를 제거합니다.
     *
     * **호출 시점**:
     * - ComponentCallbacks2.onLowMemory()
     * - ComponentCallbacks2.onTrimMemory(TRIM_MEMORY_RUNNING_CRITICAL)
     */
    fun onLowMemory() {
        val pathCacheSize = pathCache.size()
        val inkCacheSize = inkStrokeCache.size()

        // 각 캐시의 50% 정리 (LRU 순서로)
        val pathToRemove = pathCacheSize / 2
        val inkToRemove = inkCacheSize / 2

        repeat(pathToRemove) {
            pathCache.evictAll()  // LRU 정책 기반 제거
        }

        repeat(inkToRemove) {
            inkStrokeCache.evictAll()  // LRU 정책 기반 제거
        }

        Log.w(TAG, "onLowMemory: cleared Path cache ($pathToRemove/$pathCacheSize), InkStroke cache ($inkToRemove/$inkCacheSize)")
    }

    /**
     * 캐시 통계 조회
     *
     * 디버깅 및 성능 분석용
     *
     * @return (현재 크기, 최대 크기, 히트율)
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
     * 상세 캐시 통계 조회 (Stage 3)
     *
     * Path 캐시, InkStroke 캐시의 상세 통계를 반환합니다.
     * 디버깅 및 성능 분석용입니다.
     *
     * **반환 구조**:
     * ```
     * {
     *   "path": {
     *     "size": 50,
     *     "maxSize": 100,
     *     "hits": 1000,
     *     "misses": 200,
     *     "evictions": 50,
     *     "hitRate": 0.833
     *   },
     *   "inkStroke": {
     *     "size": 30,
     *     "maxSize": 100,
     *     "hits": 500,
     *     "misses": 100,
     *     "evictions": 20,
     *     "hitRate": 0.833
     *   }
     * }
     * ```
     *
     * @return Map<String, Any> 상세 통계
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
            ),
            "inkStroke" to mapOf(
                "size" to inkStrokeCache.size(),
                "maxSize" to inkStrokeCache.maxSize(),
                "hits" to inkStrokeCacheStats.hits,
                "misses" to inkStrokeCacheStats.misses,
                "evictions" to inkStrokeCacheStats.evictions,
                "hitRate" to inkStrokeCacheStats.hitRate
            ),
            "inkApiStatus" to mapOf(
                "enabled" to useInkApi,
                "failureCount" to inkApiFailureCount,
                "maxFailures" to MAX_INK_API_FAILURES,
                "isDisabled" to (inkApiFailureCount >= MAX_INK_API_FAILURES)
            )
        )
    }

    /**
     * CanvasStrokeRenderer 가져오기 또는 생성
     *
     * Lazy 초기화 패턴:
     * - 첫 호출 시 CanvasStrokeRenderer.create() 호출
     * - 이후 호출 시 기존 객체 반환
     *
     * Phase 2: Ink API 통합 시 사용
     *
     * @return CanvasStrokeRenderer (Ink API 렌더러)
     */
    private fun getOrCreateStrokeRenderer(): CanvasStrokeRenderer {
        return canvasStrokeRenderer ?: CanvasStrokeRenderer.create().also {
            canvasStrokeRenderer = it
            Log.d(TAG, "getOrCreateStrokeRenderer: Created new CanvasStrokeRenderer")
        }
    }

    /**
     * Ink API 렌더링 모드 설정 (Stage 3)
     *
     * 런타임에 Ink API 사용 여부를 전환합니다.
     * - true: Ink API 기반 렌더링 (필압 감지, 부드러운 곡선)
     * - false: Path 기반 렌더링 (안정적, 폴백)
     *
     * **활성화 시**:
     * - 연속 실패 카운터 리셋
     * - Ink API 기반 렌더링 시작
     *
     * **비활성화 시**:
     * - Path 기반 렌더링으로 즉시 전환
     * - 기존 캐시 유지
     *
     * @param enabled true면 Ink API 활성화, false면 Path 기반으로 폴백
     */
    fun setUseInkApi(enabled: Boolean) {
        useInkApi = enabled
        if (enabled) {
            resetInkApiFailures()
        }
        Log.d(TAG, "setUseInkApi: Ink API rendering ${if (enabled) "enabled" else "disabled"}")
    }

    /**
     * Ink API 렌더링 상태 조회
     *
     * @return true면 Ink API 활성화, false면 Path 기반
     */
    fun isUseInkApi(): Boolean = useInkApi

    /**
     * Ink API 실패 카운터 리셋 (Stage 3)
     *
     * Ink API 렌더링이 성공하거나, 사용자가 재활성화할 때 호출됩니다.
     * 연속 실패 카운터를 0으로 초기화합니다.
     */
    fun resetInkApiFailures() {
        if (inkApiFailureCount > 0) {
            Log.d(TAG, "resetInkApiFailures: Reset from $inkApiFailureCount to 0")
            inkApiFailureCount = 0
        }
    }

    /**
     * 리소스 정리
     *
     * Renderer 사용 종료 시 호출합니다.
     * InkStroke 캐시도 함께 정리합니다.
     */
    fun cleanup() {
        clearCache()
        clearInkStrokeCache()
        // Paint 객체는 재사용되므로 별도 정리 불필요
    }

    /**
     * InkStroke 캐시 무효화
     *
     * 특정 Stroke의 InkStroke 캐시를 제거합니다.
     * Stroke 수정 시 호출됩니다.
     *
     * Phase 2: Ink API 통합 시 사용
     *
     * @param strokeId Stroke ID
     */
    fun invalidateInkStrokeCache(strokeId: String) {
        inkStrokeCache.remove(strokeId)
        Log.d(TAG, "invalidateInkStrokeCache: Removed stroke $strokeId from InkStroke cache")
    }

    /**
     * 전체 InkStroke 캐시 초기화
     *
     * 모든 InkStroke 캐시를 제거합니다.
     * 메모리 압박 시 또는 Document 변경 시 호출됩니다.
     *
     * Phase 2: Ink API 통합 시 사용
     */
    fun clearInkStrokeCache() {
        inkStrokeCache.evictAll()
        Log.d(TAG, "clearInkStrokeCache: All InkStroke cache cleared")
    }
}
