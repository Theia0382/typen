package com.starpiece.docunote.presentation.shape.rendering

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.util.Log
import android.util.LruCache
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.shape.model.FillStyle
import com.starpiece.docunote.domain.shape.model.FillType
import com.starpiece.docunote.domain.shape.model.LineCap
import com.starpiece.docunote.domain.shape.model.LineDash
import com.starpiece.docunote.domain.shape.model.LineJoin
import com.starpiece.docunote.domain.shape.model.LineStyle
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import java.lang.ref.WeakReference

/**
 * Canvas 기반 도형 렌더러
 *
 * 두 가지 렌더링 경로를 제공합니다:
 * 1. [renderShapeElement]: 완성된 도형 (RenderingPipeline에서 호출)
 * 2. [renderLiveShape]: 실시간 프리뷰 (Compose ShapeLayer에서 호출)
 *
 * 패턴 참조: HandwritingRenderer (presentation/handwriting/rendering/HandwritingRenderer.kt:59)
 * - LRU Path 캐시 (100개, WeakReference로 메모리 효율)
 * - Paint 풀링 (미리 생성된 Paint 객체 재사용, GC 압력 제거)
 *
 * 6가지 도형 타입 지원:
 * - [ShapeType.LINE]: 직선 (두 끝점)
 * - [ShapeType.RECTANGLE]: 사각형 (대각선 두 꼭짓점)
 * - [ShapeType.ELLIPSE]: 타원 (바운딩 박스)
 * - [ShapeType.ARROW]: 화살표 (시작점 + 끝점 + 머리)
 * - [ShapeType.POLYGON]: 다각형 (N개 꼭짓점)
 * - [ShapeType.TEXT_BOX]: 텍스트 박스 (사각형 + 텍스트, 텍스트 렌더링은 Phase 4+)
 *
 * EMU -> Pixel 변환:
 * - 모든 좌표 변환은 [CoordinateSystem.emuToPixel] 사용 (DRY 원칙)
 * - 선 두께 변환은 [CoordinateSystem.pointToPixel] 사용 (Points -> Pixel)
 *
 * 성능 최적화:
 * - Path LRU 캐시로 동일 도형 재생성 방지
 * - Paint 풀링으로 GC 압력 제거
 * - WeakReference로 메모리 압박 시 GC 회수 허용
 *
 * @property dpi 화면 DPI (EMU -> Pixel 변환용)
 *
 * @see com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer
 * @see com.starpiece.docunote.presentation.rendering.RenderingPipeline
 * @see ShapeElement
 * @see CoordinateSystem
 */
class ShapeRenderer(private val dpi: Float) {

    companion object {
        private const val TAG = "ShapeRenderer"

        /**
         * Path 캐시 최대 크기
         *
         * LRU 정책으로 최근 사용된 100개의 Path만 유지합니다.
         * HandwritingRenderer와 동일한 크기입니다.
         */
        private const val PATH_CACHE_SIZE = 100

        /**
         * 편집 핸들 반경 (픽셀)
         *
         * 선택된 도형의 크기 조절 핸들 시각적 크기입니다.
         */
        private const val HANDLE_RADIUS_PX = 8f

        /**
         * 편집 핸들 테두리 두께 (픽셀)
         */
        private const val HANDLE_STROKE_WIDTH_PX = 2f

        /**
         * 화살표 머리 각도 (라디안)
         *
         * 30도 = PI/6 라디안
         */
        private val ARROW_HEAD_ANGLE = Math.toRadians(30.0)

        /**
         * 화살표 머리 길이 배율
         *
         * lineStyle.width * 이 배율 = 화살표 머리 길이 (Points)
         */
        private const val ARROW_HEAD_LENGTH_MULTIPLIER = 4f
    }

    // ========== Path 캐시 (LRU + WeakReference) ==========

    /**
     * 도형 Path 캐시
     *
     * Key: ShapeElement ID
     * Value: WeakReference<Path> (메모리 압박 시 GC 회수 가능)
     *
     * 패턴 참조: HandwritingRenderer.pathCache (line 107)
     */
    private val pathCache = LruCache<String, WeakReference<Path>>(PATH_CACHE_SIZE)

    /**
     * 캐시 통계
     *
     * 디버깅 및 성능 분석용 캐시 히트/미스/제거 통계입니다.
     */
    private var cacheHits = 0
    private var cacheMisses = 0

    // ========== Paint 풀링 ==========

    /**
     * 선 렌더링용 Paint (재사용)
     *
     * [configureLinePaint]에서 ShapeStyle에 따라 매번 재설정됩니다.
     * Paint 객체 자체는 재사용하여 GC 압력을 제거합니다.
     */
    private val linePaint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
    }

    /**
     * 채우기 렌더링용 Paint (재사용)
     *
     * [configureFillPaint]에서 FillStyle에 따라 매번 재설정됩니다.
     */
    private val fillPaint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.FILL
    }

    /**
     * 편집 핸들 테두리 Paint (고정 스타일)
     *
     * 선택된 도형의 핸들 테두리를 파란색 원으로 렌더링합니다.
     */
    private val handlePaint = Paint().apply {
        isAntiAlias = true
        color = Color.BLUE
        style = Paint.Style.STROKE
        strokeWidth = HANDLE_STROKE_WIDTH_PX
    }

    /**
     * 편집 핸들 채우기 Paint (고정 스타일)
     *
     * 선택된 도형의 핸들 내부를 흰색으로 채웁니다.
     */
    private val handleFillPaint = Paint().apply {
        isAntiAlias = true
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    // ========== 공개 API: 완성된 도형 렌더링 ==========

    /**
     * 완성된 도형 렌더링 (RenderingPipeline에서 호출)
     *
     * 호출 경로:
     *   Compose TextLayer(Z=0) -> nativeCanvas
     *   -> RenderingPipeline.renderDocumentOnlyWithTransform()
     *   -> renderShapeLayer() -> 본 메서드
     *
     * Canvas Transform은 RenderingPipeline이 이미 적용한 상태입니다.
     *
     * 렌더링 순서:
     * 1. 채우기 (닫힌 도형이고 SOLID 채우기인 경우)
     * 2. 선 (모든 도형)
     * 3. 화살표 머리 (ARROW 타입만)
     *
     * @param canvas Android Canvas (nativeCanvas)
     * @param element 렌더링할 ShapeElement
     */
    fun renderShapeElement(canvas: Canvas, element: ShapeElement) {
        if (!element.geometry.validate(element.shapeType)) {
            Log.w(TAG, "renderShapeElement: invalid geometry for ${element.shapeType}, id=${element.id}")
            return
        }

        // 캐시에서 Path 조회 또는 생성
        val path = getOrCreatePath(element)

        // Transform 적용 후 렌더링 (DRY: withShapeTransform 헬퍼 사용)
        withShapeTransform(canvas, element) {
            // 1. 채우기 렌더링 (닫힌 도형이고 SOLID 채우기인 경우)
            if (element.shapeType.isClosed && element.style.fillStyle.type == FillType.SOLID) {
                configureFillPaint(element.style.fillStyle)
                canvas.drawPath(path, fillPaint)
            }

            // 2. 선 렌더링
            configureLinePaint(element.style.lineStyle)
            canvas.drawPath(path, linePaint)

            // 3. 화살표 머리 (ARROW 타입)
            if (element.shapeType == ShapeType.ARROW) {
                renderArrowHead(canvas, element)
            }
        }

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "renderShapeElement: type=${element.shapeType}, id=${element.id}")
        }
    }

    /**
     * 복수 도형 일괄 렌더링
     *
     * 여러 ShapeElement를 순회하며 렌더링합니다.
     * RenderingPipeline의 renderShapeLayer()에서 호출됩니다.
     *
     * @param canvas Android Canvas (nativeCanvas)
     * @param elements 렌더링할 ShapeElement 리스트
     */
    fun renderAll(canvas: Canvas, elements: List<ShapeElement>) {
        if (elements.isEmpty()) return

        for (element in elements) {
            renderShapeElement(canvas, element)
        }

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "renderAll: rendered ${elements.size} shapes")
        }
    }

    // ========== 공개 API: 실시간 프리뷰 렌더링 ==========

    /**
     * 드로잉 중인 임시 도형 렌더링 (Compose ShapeLayer에서 호출)
     *
     * 호출 경로:
     *   Compose ShapeLayer(Z=2.5) -> Canvas.nativeCanvas -> 본 메서드
     *
     * Canvas Transform은 ShapeLayer에서 적용한 상태입니다.
     * 캐시를 사용하지 않습니다 (실시간으로 변경되므로).
     *
     * 프리뷰 시각적 차이:
     * - 채우기 투명도가 50% 감소 (원본 alpha * 0.5)
     * - 선 스타일은 최종 결과와 동일
     *
     * @param canvas Android Canvas (nativeCanvas)
     * @param type 도형 타입
     * @param start 시작점 (EMU)
     * @param end 현재 끝점 (EMU)
     * @param style 도형 스타일
     */
    fun renderLiveShape(
        canvas: Canvas,
        type: ShapeType,
        start: PointEMU,
        end: PointEMU,
        style: ShapeStyle
    ) {
        val path = createPathForType(type, start, end)

        // 1. 채우기 (반투명 프리뷰)
        if (type.isClosed && style.fillStyle.type == FillType.SOLID) {
            configureFillPaint(style.fillStyle)
            fillPaint.alpha = (style.fillStyle.alpha * 0.5f).toInt()
            canvas.drawPath(path, fillPaint)
        }

        // 2. 선
        configureLinePaint(style.lineStyle)
        canvas.drawPath(path, linePaint)

        // 3. 화살표 머리
        if (type == ShapeType.ARROW) {
            renderArrowHeadFromPoints(canvas, start, end, style.lineStyle)
        }
    }

    // ========== 공개 API: 편집 핸들 렌더링 ==========

    /**
     * 선택된 도형의 편집 핸들 렌더링 (Compose ShapeLayer에서 호출)
     *
     * 각 핸들은 흰색 채우기 + 파란색 테두리의 원으로 표시됩니다.
     * 핸들 위치는 ShapeElement.getHandlePositions()에서 계산됩니다.
     *
     * @param canvas Android Canvas (nativeCanvas)
     * @param element 선택된 ShapeElement
     */
    fun renderHandles(canvas: Canvas, element: ShapeElement) {
        // Transform 적용 후 핸들 렌더링 (DRY: withShapeTransform 헬퍼 사용)
        withShapeTransform(canvas, element) {
            val handles = element.getHandlePositions()
            for ((_, point) in handles) {
                val px = CoordinateSystem.emuToPixel(point.x, dpi)
                val py = CoordinateSystem.emuToPixel(point.y, dpi)

                // 흰색 채우기 원
                canvas.drawCircle(px, py, HANDLE_RADIUS_PX, handleFillPaint)
                // 파란색 테두리 원
                canvas.drawCircle(px, py, HANDLE_RADIUS_PX, handlePaint)
            }
        }
    }

    // ========== Private: Canvas Transform 헬퍼 ==========

    /**
     * ShapeElement의 Transform을 Canvas에 적용한 뒤 [block]을 실행합니다.
     *
     * Transform이 identity(기본값)이면 save/restore 없이 바로 실행합니다.
     * [renderShapeElement]과 [renderHandles]에서 동일한 transform 로직을
     * 중복 없이 사용하기 위한 DRY 헬퍼입니다.
     *
     * Canvas transform 적용 순서: translate -> rotate -> scale
     * (포인트에는 역순 적용: scale -> rotate(원본 중심) -> translate)
     *
     * @param canvas Android Canvas (nativeCanvas)
     * @param element Transform을 적용할 ShapeElement
     * @param block Transform이 적용된 Canvas 위에서 실행할 렌더링 블록
     */
    private inline fun withShapeTransform(canvas: Canvas, element: ShapeElement, block: () -> Unit) {
        val t = element.transform
        val hasTransform = !t.isIdentity()
        if (hasTransform) {
            canvas.save()
            val bounds = element.geometry.calculateBounds()
            val pivotX = CoordinateSystem.emuToPixel(bounds.centerX, dpi)
            val pivotY = CoordinateSystem.emuToPixel(bounds.centerY, dpi)
            val offsetX = CoordinateSystem.emuToPixel(t.offsetX, dpi)
            val offsetY = CoordinateSystem.emuToPixel(t.offsetY, dpi)
            canvas.translate(offsetX, offsetY)
            if (t.rotation != 0f) {
                canvas.rotate(t.rotation, pivotX, pivotY)
            }
            if (t.scaleX != 1f || t.scaleY != 1f) {
                canvas.scale(t.scaleX, t.scaleY, pivotX, pivotY)
            }
        }
        block()
        if (hasTransform) {
            canvas.restore()
        }
    }

    // ========== 캐시 관리 ==========

    /**
     * 특정 도형의 캐시 무효화
     *
     * 도형 수정 시 호출하여 다음 렌더링에서 Path를 재생성합니다.
     *
     * @param shapeId ShapeElement의 ID
     */
    fun invalidateCache(shapeId: String) {
        pathCache.remove(shapeId)
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "invalidateCache: removed shape $shapeId")
        }
    }

    /**
     * 전체 캐시 초기화
     *
     * Document 변경 또는 메모리 압박 시 호출합니다.
     */
    fun clearCache() {
        pathCache.evictAll()
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "clearCache: all cache cleared")
        }
    }

    /**
     * 메모리 부족 시 캐시 정리
     *
     * 캐시의 모든 항목을 제거합니다.
     * ComponentCallbacks2.onLowMemory() 또는 onTrimMemory()에서 호출합니다.
     */
    fun onLowMemory() {
        val size = pathCache.size()
        pathCache.evictAll()
        Log.w(TAG, "onLowMemory: cleared $size cached paths")
    }

    /**
     * 캐시 통계 조회
     *
     * 디버깅 및 성능 분석용입니다.
     *
     * @return Map with cache statistics (size, maxSize, hits, misses, hitRate)
     */
    fun getCacheStatistics(): Map<String, Any> {
        val total = cacheHits + cacheMisses
        val hitRate = if (total > 0) cacheHits.toFloat() / total else 0f
        return mapOf(
            "size" to pathCache.size(),
            "maxSize" to pathCache.maxSize(),
            "hits" to cacheHits,
            "misses" to cacheMisses,
            "hitRate" to hitRate
        )
    }

    /**
     * 리소스 정리
     *
     * Renderer 사용 종료 시 호출합니다.
     * 모든 캐시를 해제합니다.
     */
    fun cleanup() {
        clearCache()
        cacheHits = 0
        cacheMisses = 0
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "cleanup: resources released")
        }
    }

    // ========== Private: Path 생성 및 캐싱 ==========

    /**
     * 캐시에서 Path 조회 또는 새로 생성
     *
     * LRU 캐시에서 조회하고, 없으면 새로 생성하여 캐시에 저장합니다.
     * WeakReference를 사용하여 GC가 메모리 압박 시 회수할 수 있습니다.
     *
     * @param element ShapeElement
     * @return Android Path
     */
    private fun getOrCreatePath(element: ShapeElement): Path {
        val cached = pathCache.get(element.id)?.get()
        if (cached != null) {
            cacheHits++
            return cached
        }

        cacheMisses++
        val path = createPathForElement(element)
        pathCache.put(element.id, WeakReference(path))
        return path
    }

    /**
     * ShapeElement로부터 Path 생성
     *
     * POLYGON의 경우 N개 꼭짓점 전체를 사용하여 Path를 생성합니다.
     * 그 외 도형(2-vertex)은 정규화된 꼭짓점으로 createPathForType()에 위임합니다.
     *
     * @param element ShapeElement
     * @return 생성된 Path
     */
    private fun createPathForElement(element: ShapeElement): Path {
        // POLYGON은 N개 꼭짓점을 전부 사용해야 하므로 별도 처리
        if (element.shapeType == ShapeType.POLYGON) {
            return createPolygonPath(element.geometry.vertices)
        }

        // 2-vertex 도형: LINE/ARROW는 원본 좌표 사용 (기울기 보존), 그 외는 정규화
        val verts = when (element.shapeType) {
            ShapeType.LINE, ShapeType.ARROW -> element.geometry.vertices
            else -> element.geometry.normalizedVertices()
        }
        if (verts.size < 2) {
            Log.w(TAG, "createPathForElement: insufficient vertices for ${element.shapeType}")
            return Path()
        }
        return createPathForType(element.shapeType, verts[0], verts[1])
    }

    /**
     * 도형 타입별 Path 생성 (2-vertex 도형용)
     *
     * EMU 좌표를 Pixel로 변환하여 Path를 구성합니다.
     * 좌표 변환: [CoordinateSystem.emuToPixel] 사용 (DRY 원칙)
     *
     * POLYGON은 이 메서드 대신 [createPolygonPath]를 사용합니다.
     *
     * @param type 도형 타입
     * @param start 시작점 (EMU)
     * @param end 끝점 (EMU)
     * @return 생성된 Path
     */
    private fun createPathForType(type: ShapeType, start: PointEMU, end: PointEMU): Path {
        val sx = CoordinateSystem.emuToPixel(start.x, dpi)
        val sy = CoordinateSystem.emuToPixel(start.y, dpi)
        val ex = CoordinateSystem.emuToPixel(end.x, dpi)
        val ey = CoordinateSystem.emuToPixel(end.y, dpi)

        // 닫힌 도형의 경우 좌상단/우하단으로 정규화
        val left = minOf(sx, ex)
        val top = minOf(sy, ey)
        val right = maxOf(sx, ex)
        val bottom = maxOf(sy, ey)

        return Path().apply {
            when (type) {
                ShapeType.LINE, ShapeType.ARROW -> {
                    moveTo(sx, sy)
                    lineTo(ex, ey)
                }
                ShapeType.RECTANGLE, ShapeType.TEXT_BOX -> {
                    addRect(left, top, right, bottom, Path.Direction.CW)
                }
                ShapeType.ELLIPSE -> {
                    addOval(left, top, right, bottom, Path.Direction.CW)
                }
                ShapeType.POLYGON -> {
                    // 실시간 프리뷰에서 호출 시 기본 삼각형(3점)으로 폴백
                    // start와 end에서 세 번째 점(start.x, end.y)을 생성
                    moveTo(sx, sy)
                    lineTo(ex, ey)
                    lineTo(
                        CoordinateSystem.emuToPixel(start.x, dpi),
                        ey
                    )
                    close()
                }
            }
        }
    }

    /**
     * 다각형(POLYGON) Path 생성 (N개 꼭짓점)
     *
     * 모든 꼭짓점을 순서대로 연결하고 닫는 Path를 생성합니다.
     * POLYGON은 3개 이상의 꼭짓점을 가지므로 별도 메서드로 분리합니다.
     *
     * @param vertices 꼭짓점 리스트 (EMU 좌표, 최소 3개)
     * @return 닫힌 다각형 Path
     */
    private fun createPolygonPath(vertices: List<PointEMU>): Path {
        if (vertices.size < 3) {
            Log.w(TAG, "createPolygonPath: need at least 3 vertices, got ${vertices.size}")
            return Path()
        }

        return Path().apply {
            val firstX = CoordinateSystem.emuToPixel(vertices[0].x, dpi)
            val firstY = CoordinateSystem.emuToPixel(vertices[0].y, dpi)
            moveTo(firstX, firstY)

            for (i in 1 until vertices.size) {
                val px = CoordinateSystem.emuToPixel(vertices[i].x, dpi)
                val py = CoordinateSystem.emuToPixel(vertices[i].y, dpi)
                lineTo(px, py)
            }

            close()
        }
    }

    // ========== Private: Paint 설정 ==========

    /**
     * 선 Paint 설정
     *
     * LineStyle의 속성을 linePaint에 적용합니다.
     * - color: 선 색상
     * - strokeWidth: Points -> Pixel 변환
     * - strokeCap: 선 끝 모양
     * - strokeJoin: 선 연결 모양
     * - pathEffect: DashPathEffect (SOLID이면 null)
     *
     * @param lineStyle 적용할 선 스타일
     */
    private fun configureLinePaint(lineStyle: LineStyle) {
        linePaint.color = lineStyle.color
        linePaint.strokeWidth = CoordinateSystem.pointToPixel(lineStyle.width, dpi)

        linePaint.strokeCap = when (lineStyle.capStyle) {
            LineCap.BUTT -> Paint.Cap.BUTT
            LineCap.ROUND -> Paint.Cap.ROUND
            LineCap.SQUARE -> Paint.Cap.SQUARE
        }

        linePaint.strokeJoin = when (lineStyle.joinStyle) {
            LineJoin.MITER -> Paint.Join.MITER
            LineJoin.ROUND -> Paint.Join.ROUND
            LineJoin.BEVEL -> Paint.Join.BEVEL
        }

        // DashPathEffect 적용 (SOLID이면 null로 해제)
        val intervals = lineStyle.dashPattern.toDashIntervals(linePaint.strokeWidth)
        linePaint.pathEffect = if (intervals != null) {
            DashPathEffect(intervals, 0f)
        } else {
            null
        }
    }

    /**
     * 채우기 Paint 설정
     *
     * FillStyle의 색상과 투명도를 fillPaint에 적용합니다.
     *
     * @param fillStyle 적용할 채우기 스타일
     */
    private fun configureFillPaint(fillStyle: FillStyle) {
        fillPaint.color = fillStyle.color
        fillPaint.alpha = fillStyle.alpha
    }

    // ========== Private: 화살표 렌더링 ==========

    /**
     * 완성된 ARROW 도형의 화살표 머리 렌더링
     *
     * ShapeElement의 geometry.vertices에서 시작점/끝점을 추출하여
     * [renderArrowHeadFromPoints]에 위임합니다.
     *
     * @param canvas Android Canvas
     * @param element ARROW 타입 ShapeElement
     */
    private fun renderArrowHead(canvas: Canvas, element: ShapeElement) {
        val vertices = element.geometry.vertices
        if (vertices.size < 2) return
        renderArrowHeadFromPoints(canvas, vertices[0], vertices[1], element.style.lineStyle)
    }

    /**
     * 화살표 머리 렌더링 (두 점 기준)
     *
     * 끝점(end)에 화살표 머리를 렌더링합니다.
     * 화살표 머리의 크기는 lineStyle.width * [ARROW_HEAD_LENGTH_MULTIPLIER]이며,
     * 각도는 [ARROW_HEAD_ANGLE] (30도)입니다.
     *
     * 알고리즘:
     * 1. 시작점->끝점 방향의 각도 계산 (atan2)
     * 2. 끝점에서 화살표 머리 양쪽으로 선분 생성 (각도 +/- 30도)
     *
     * @param canvas Android Canvas
     * @param start 화살표 시작점 (EMU)
     * @param end 화살표 끝점 (EMU, 머리 위치)
     * @param lineStyle 선 스타일 (색상, 두께)
     */
    private fun renderArrowHeadFromPoints(
        canvas: Canvas,
        start: PointEMU,
        end: PointEMU,
        lineStyle: LineStyle
    ) {
        val ex = CoordinateSystem.emuToPixel(end.x, dpi)
        val ey = CoordinateSystem.emuToPixel(end.y, dpi)
        val sx = CoordinateSystem.emuToPixel(start.x, dpi)
        val sy = CoordinateSystem.emuToPixel(start.y, dpi)

        // 시작점->끝점 방향의 각도 (라디안)
        val angle = kotlin.math.atan2(
            (ey - sy).toDouble(),
            (ex - sx).toDouble()
        )

        // 화살표 머리 길이 (Points -> Pixel)
        val arrowLength = CoordinateSystem.pointToPixel(
            lineStyle.width * ARROW_HEAD_LENGTH_MULTIPLIER,
            dpi
        )

        // 화살표 머리 Path (V자 모양)
        val arrowPath = Path().apply {
            moveTo(ex, ey)
            lineTo(
                (ex - arrowLength * kotlin.math.cos(angle - ARROW_HEAD_ANGLE)).toFloat(),
                (ey - arrowLength * kotlin.math.sin(angle - ARROW_HEAD_ANGLE)).toFloat()
            )
            moveTo(ex, ey)
            lineTo(
                (ex - arrowLength * kotlin.math.cos(angle + ARROW_HEAD_ANGLE)).toFloat(),
                (ey - arrowLength * kotlin.math.sin(angle + ARROW_HEAD_ANGLE)).toFloat()
            )
        }

        // 화살표 머리에는 DashPathEffect를 적용하지 않음 (항상 실선)
        configureLinePaint(lineStyle)
        linePaint.pathEffect = null
        canvas.drawPath(arrowPath, linePaint)
    }
}
