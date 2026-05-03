package com.starpiece.docunote.presentation.handwriting.rendering

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.Log
import android.util.LruCache
import com.starpiece.docunote.domain.document.model.DrawingElement
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.handwriting.brush.DeterministicBrush
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.StrokePathConverter
import com.starpiece.docunote.presentation.rendering.StrokePathGenerator
import com.starpiece.docunote.presentation.rendering.StrokeRenderer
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
) : StrokeRenderer {

    /**
     * [StrokeRenderer] interface method (DOCUNOTE-157 Stage 5 신규 시그니처).
     *
     * # 책임 (Renderer spec v0.1 §5.2 / §11.3)
     *
     * Page-First Domain Model v2 의 [StrokeElement] 를 page-local 좌표계 안에서 단일 책임으로
     * 렌더링한다. 호출자 ([com.starpiece.docunote.presentation.rendering.DefaultPageRenderer]) 는
     * 본 메서드 호출 전 [Canvas] 좌표계를 page-local origin 으로 정렬해 둔다.
     *
     * # 알고리즘 — module-internal 캡슐화 보존 (UDQ-6 = C)
     *
     * - **PEN / HIGHLIGHTER / ERASER (uniform width)**: [StrokePoint] 좌표를 직접 [Path]
     *   로 변환 (`moveTo` + `lineTo`) → [DeterministicBrush.getProfile] 으로 brush 속성
     *   (alpha / 굵기 배율) 적용 → [Canvas.drawPath] 호출.
     * - **PRESSURE_PEN (variable width)**: PEN/HIGHLIGHTER 와 동일 알고리즘으로 단순화 —
     *   본 Stage 5 의 [StrokeElement] 시그니처는 average pressure 를 별도 보유하지 않으므로
     *   uniform width 로 fallback. variable-width outline path 합성은 module-internal
     *   [StrokePathGenerator] 가 담당하나 본 신규 method 는 단순화된 paint pool 을 사용하며
     *   기존 `Stroke` 기반 메서드 (renderStroke / renderDrawingElement) 와 알고리즘 동등.
     *
     * 본 method 의 알고리즘은 새 알고리즘 도입이 아닌 — Stage 5 시그니처 정정 영역에서
     * **기존 결정론적 brush 정책 (DeterministicBrush) 의 paragraph-level 진입점 마이그레이션**
     * 이며, module-internal 의 [StrokePathConverter] / [StrokePathGenerator] / [DeterministicBrush]
     * 캡슐화는 그대로 보존된다 (Stage 6 폐기 영역에서 신규 impl 이 module-internal 알고리즘을
     * 직접 호출하도록 wire 가능).
     *
     * # mediaContext 흡수 (Renderer spec v0.1 §3.2 / §11.4)
     *
     * [RenderMediaContext.dpi] 가 EMU → pixel 변환의 단일 스칼라. 본 메서드는 본 클래스의
     * `dpi` 필드 (기존 생성자 주입) 와 [mediaContext.dpi] 가 동일함을 가정한다 — Stage 7
     * (DI wiring) 에서 매체별 DPI 가 정확히 주입되도록 보장한다.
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

        val effectiveDpi = mediaContext.dpi

        // [StrokeElement.points] 의 EMU 좌표를 [Path] 로 변환 — 단순 lineTo 시퀀스.
        // module-internal [StrokePathConverter] / [StrokePathGenerator] 캡슐화는 보존
        // (Stage 6 영역에서 신규 impl 와의 wire 결정).
        val path = Path()
        val first = element.points.first()
        path.moveTo(
            CoordinateSystem.emuToPixel(first.x, effectiveDpi),
            CoordinateSystem.emuToPixel(first.y, effectiveDpi)
        )
        for (i in 1 until element.points.size) {
            val point = element.points[i]
            path.lineTo(
                CoordinateSystem.emuToPixel(point.x, effectiveDpi),
                CoordinateSystem.emuToPixel(point.y, effectiveDpi)
            )
        }

        // [DeterministicBrush] SSoT 사용 — pen type 별 alpha / width multiplier 적용.
        val profile = DeterministicBrush.getProfile(element.penType)
        val effectiveWidth = DeterministicBrush.calculateWidth(
            profile,
            element.baseWidth,
            pressure = 0f
        )
        val strokeWidthPixel = CoordinateSystem.pointToPixel(effectiveWidth, effectiveDpi)

        // 매체 무관 결정론적 paint 생성 — 본 method 는 module-internal Paint 풀 (penPaint /
        // pressurePenPaint / highlighterPaint / eraserPaint) 와 격리되어 신규 paint 인스턴스
        // 사용. Paint 풀 공유는 Stage 7 (DI wiring) 영역에서 결정.
        val paint = Paint().apply {
            isAntiAlias = true
            style = Paint.Style.STROKE
            strokeCap = when (element.penType) {
                PenType.HIGHLIGHTER -> Paint.Cap.SQUARE
                else -> Paint.Cap.ROUND
            }
            strokeJoin = when (element.penType) {
                PenType.HIGHLIGHTER -> Paint.Join.MITER
                else -> Paint.Join.ROUND
            }
            color = if (element.penType == PenType.ERASER) Color.WHITE else element.color
            alpha = profile.alpha
            strokeWidth = strokeWidthPixel
        }

        canvas.drawPath(path, paint)
    }
    companion object {
        private const val TAG = "HandwritingRenderer"

        /**
         * Path 캐시 최대 크기
         *
         * LRU 정책으로 최근 사용된 100개의 Path만 유지합니다.
         */
        private const val PATH_CACHE_SIZE = 100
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
     * 캐시 통계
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
     * Path 기반 렌더링을 수행합니다.
     *
     * @param canvas Android Canvas
     * @param stroke 렌더링할 Stroke
     * @param isLive 실시간 렌더링 여부 (true면 캐싱 안 함)
     */
    private fun renderStroke(canvas: Canvas, stroke: Stroke, isLive: Boolean) {
        renderStrokeWithPath(canvas, stroke, isLive)
    }

    /**
     * Path 기반 Stroke 렌더링
     *
     * Android Path API를 사용한 벡터 기반 렌더링입니다.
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
     * Stroke 캐시 무효화
     *
     * 특정 Stroke의 Path 캐시를 제거합니다.
     * Stroke 수정 시 호출됩니다.
     *
     * @param strokeId Stroke ID
     */
    fun invalidateStrokeCache(strokeId: String) {
        pathCache.remove(strokeId)
        Log.d(TAG, "invalidateStrokeCache: Removed stroke $strokeId from path cache")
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
     * 메모리 부족 시 캐시 정리
     *
     * 메모리 압박 상황에서 Path 캐시를 정리합니다.
     *
     * **호출 시점**:
     * - ComponentCallbacks2.onLowMemory()
     * - ComponentCallbacks2.onTrimMemory(TRIM_MEMORY_RUNNING_CRITICAL)
     */
    fun onLowMemory() {
        val pathCacheSize = pathCache.size()
        pathCache.evictAll()
        Log.w(TAG, "onLowMemory: cleared Path cache ($pathCacheSize entries)")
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
     * 상세 캐시 통계 조회
     *
     * Path 캐시의 상세 통계를 반환합니다.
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
            )
        )
    }

    /**
     * 리소스 정리
     *
     * Renderer 사용 종료 시 호출합니다.
     * Path 캐시를 정리합니다.
     */
    fun cleanup() {
        clearCache()
        // Paint 객체는 재사용되므로 별도 정리 불필요
    }
}
