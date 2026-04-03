package com.starpiece.docunote.presentation.image.rendering

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.Log
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.presentation.image.cache.ImageBitmapCache
import com.starpiece.docunote.presentation.rendering.util.CanvasTransformHelper

/**
 * Canvas 기반 이미지 렌더러
 *
 * [ImageElement]를 Android Canvas에 렌더링합니다.
 * [CanvasTransformHelper.withElementTransform]를 사용하여 이동/회전/스케일 변환을 적용합니다.
 *
 * 렌더링 경로:
 * 1. [ImageBitmapCache]에서 Bitmap 조회 (Base64 -> Bitmap 디코딩 + LRU 캐시)
 * 2. EMU 좌표 -> Pixel 좌표 변환
 * 3. [CanvasTransformHelper.withElementTransform]으로 transform 적용
 * 4. [Canvas.drawBitmap]으로 렌더링
 *
 * 패턴 참조: [ShapeRenderer][com.starpiece.docunote.presentation.shape.rendering.ShapeRenderer]
 * - Paint 풀링 (GC 압력 제거)
 * - [CanvasTransformHelper] 공유 유틸리티 사용
 * - 편집 핸들 렌더링 ([HandlePosition] 기반)
 *
 * @property imageBitmapCache Bitmap 캐시 (생성자 주입)
 * @property dpi 화면 DPI (EMU -> Pixel 변환용)
 *
 * @see ImageElement
 * @see ImageBitmapCache
 * @see CanvasTransformHelper
 * @see com.starpiece.docunote.presentation.shape.rendering.ShapeRenderer
 */
class ImageRenderer(
    private val imageBitmapCache: ImageBitmapCache,
    private val dpi: Float
) {

    companion object {
        private const val TAG = "ImageRenderer"

        /**
         * 편집 핸들 반경 (픽셀)
         *
         * 선택된 이미지의 크기 조절 핸들 시각적 크기입니다.
         * ShapeRenderer.HANDLE_RADIUS_PX와 동일합니다.
         */
        private const val HANDLE_RADIUS_PX = 8f

        /**
         * 편집 핸들 테두리 두께 (픽셀)
         */
        private const val HANDLE_STROKE_WIDTH_PX = 2f
    }

    // ========== Paint 풀링 (GC 압력 제거) ==========

    /**
     * 이미지 렌더링용 Paint (재사용)
     *
     * [Canvas.drawBitmap]에 사용됩니다.
     * 필터링과 안티앨리어싱을 활성화합니다.
     */
    private val bitmapPaint = Paint().apply {
        isAntiAlias = true
        isFilterBitmap = true
    }

    /**
     * 편집 핸들 테두리 Paint (고정 스타일)
     *
     * 선택된 이미지의 핸들 테두리를 파란색 원으로 렌더링합니다.
     * ShapeRenderer.handlePaint와 동일한 스타일입니다.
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
     * 선택된 이미지의 핸들 내부를 흰색으로 채웁니다.
     * ShapeRenderer.handleFillPaint와 동일한 스타일입니다.
     */
    private val handleFillPaint = Paint().apply {
        isAntiAlias = true
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    /**
     * 디코딩 실패 시 플레이스홀더 Paint
     *
     * Bitmap 디코딩에 실패한 경우 회색 배경과 X 표시를 그립니다.
     */
    private val placeholderFillPaint = Paint().apply {
        isAntiAlias = true
        color = Color.parseColor("#F0F0F0")
        style = Paint.Style.FILL
    }

    private val placeholderStrokePaint = Paint().apply {
        isAntiAlias = true
        color = Color.parseColor("#CCCCCC")
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }

    /**
     * 재사용 가능한 RectF (GC 압력 제거)
     *
     * drawBitmap의 dst 파라미터로 사용됩니다.
     * 매 렌더링 호출마다 새 인스턴스를 생성하지 않습니다.
     */
    private val dstRect = RectF()

    // ========== 공개 API: 이미지 렌더링 ==========

    /**
     * 단일 이미지 요소 렌더링 (RenderingPipeline에서 호출)
     *
     * 호출 경로:
     *   Compose TextLayer(Z=0) -> nativeCanvas
     *   -> RenderingPipeline.renderDocumentOnlyWithTransform()
     *   -> renderImageLayer() -> 본 메서드
     *
     * Canvas Transform은 RenderingPipeline이 이미 적용한 상태입니다.
     *
     * 렌더링 순서:
     * 1. Bitmap 캐시 조회/디코딩
     * 2. EMU -> Pixel 좌표 변환
     * 3. [CanvasTransformHelper.withElementTransform]으로 transform 적용
     * 4. [Canvas.drawBitmap] 또는 플레이스홀더 렌더링
     *
     * @param canvas Android Canvas (nativeCanvas)
     * @param element 렌더링할 ImageElement
     */
    fun renderImageElement(canvas: Canvas, element: ImageElement) {
        if (!element.validate()) {
            Log.w(TAG, "renderImageElement: invalid ImageElement, id=${element.id}")
            return
        }

        if (element.bounds.isEmpty()) {
            Log.w(TAG, "renderImageElement: empty bounds for id=${element.id}")
            return
        }

        // 1. Bitmap 캐시 조회/디코딩
        val bitmap = imageBitmapCache.get(element.id, element.imageData)

        // 2. EMU -> Pixel 좌표 변환
        val left = CoordinateSystem.emuToPixel(element.bounds.left, dpi)
        val top = CoordinateSystem.emuToPixel(element.bounds.top, dpi)
        val right = CoordinateSystem.emuToPixel(element.bounds.right, dpi)
        val bottom = CoordinateSystem.emuToPixel(element.bounds.bottom, dpi)

        dstRect.set(left, top, right, bottom)

        // 3. Transform 적용 후 렌더링
        CanvasTransformHelper.withElementTransform(
            canvas = canvas,
            transform = element.transform,
            boundsEMU = element.bounds,
            dpi = dpi
        ) {
            if (bitmap != null) {
                // 4a. Bitmap 렌더링
                canvas.drawBitmap(bitmap, null, dstRect, bitmapPaint)
            } else {
                // 4b. 플레이스홀더 렌더링 (Bitmap 디코딩 실패)
                renderPlaceholder(canvas, dstRect)
            }
        }

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "renderImageElement: id=${element.id}, " +
                "bounds=(${element.bounds.left},${element.bounds.top}," +
                "${element.bounds.right},${element.bounds.bottom}), " +
                "bitmapLoaded=${bitmap != null}")
        }
    }

    /**
     * 복수 이미지 일괄 렌더링
     *
     * 여러 ImageElement를 순회하며 렌더링합니다.
     * RenderingPipeline의 renderImageLayer()에서 호출됩니다.
     *
     * @param canvas Android Canvas (nativeCanvas)
     * @param elements 렌더링할 ImageElement 리스트
     */
    fun renderAll(canvas: Canvas, elements: List<ImageElement>) {
        if (elements.isEmpty()) return

        for (element in elements) {
            renderImageElement(canvas, element)
        }

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "renderAll: rendered ${elements.size} images")
        }
    }

    // ========== 공개 API: 편집 핸들 렌더링 ==========

    /**
     * 선택된 이미지의 편집 핸들 렌더링
     *
     * 각 핸들은 흰색 채우기 + 파란색 테두리의 원으로 표시됩니다.
     * 핸들 위치는 [ImageElement.getHandlePositions]에서 계산됩니다.
     *
     * 패턴 참조: [ShapeRenderer.renderHandles][com.starpiece.docunote.presentation.shape.rendering.ShapeRenderer.renderHandles]
     *
     * @param canvas Android Canvas (nativeCanvas)
     * @param element 선택된 ImageElement
     */
    fun renderHandles(canvas: Canvas, element: ImageElement) {
        CanvasTransformHelper.withElementTransform(
            canvas = canvas,
            transform = element.transform,
            boundsEMU = element.bounds,
            dpi = dpi
        ) {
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

    // ========== 캐시 위임 ==========

    /**
     * 특정 이미지의 캐시 무효화
     *
     * 이미지 변경 시 호출하여 다음 렌더링에서 Bitmap을 재디코딩합니다.
     *
     * @param imageId ImageElement의 ID
     */
    fun invalidateCache(imageId: String) {
        imageBitmapCache.invalidate(imageId)
    }

    /**
     * 전체 캐시 초기화
     */
    fun clearCache() {
        imageBitmapCache.clear()
    }

    /**
     * 리소스 정리
     *
     * Renderer 사용 종료 시 호출합니다.
     * Bitmap 캐시를 해제합니다.
     */
    fun cleanup() {
        imageBitmapCache.cleanup()
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "cleanup: resources released")
        }
    }

    // ========== Private 헬퍼 ==========

    /**
     * 플레이스홀더 렌더링
     *
     * Bitmap 디코딩 실패 시 회색 배경에 X 표시를 그립니다.
     * 사용자에게 이미지가 로드되지 않았음을 시각적으로 알립니다.
     *
     * @param canvas Android Canvas
     * @param rect 이미지 영역 (Pixel 좌표)
     */
    private fun renderPlaceholder(canvas: Canvas, rect: RectF) {
        // 회색 배경
        canvas.drawRect(rect, placeholderFillPaint)
        // 테두리
        canvas.drawRect(rect, placeholderStrokePaint)
        // X 표시 (대각선 2개)
        canvas.drawLine(rect.left, rect.top, rect.right, rect.bottom, placeholderStrokePaint)
        canvas.drawLine(rect.right, rect.top, rect.left, rect.bottom, placeholderStrokePaint)
    }
}
