package com.starpiece.docunote.presentation.rendering.layer

import android.graphics.Canvas
import android.graphics.Rect
import android.util.Log
import com.starpiece.docunote.domain.layout.TransformState

/**
 * 합성 렌더러
 *
 * 책임:
 * - 모든 레이어를 Z-Order 순서로 렌더링
 * - Canvas 상태 보존 (각 레이어마다 save/restore)
 * - 에러 격리 (한 레이어 실패 시 다른 레이어 계속 렌더링)
 *
 * Phase 2: TextLayer, HandwritingLayer 합성
 * Phase 3+: 더 많은 레이어 지원
 *
 * v1.1 Update (DOCUNOTE-101 Stage 6):
 * - Added TransformState parameter to render() for zoom/pan support
 * - Passes TransformState to each layer's render() method
 * - Backward compatible: render(canvas, viewport, dpi) uses IDENTITY transform
 *
 * 성능 최적화:
 * - 가시 레이어만 렌더링
 * - Canvas 상태 보존 (save/restore)
 * - 에러 격리 (try-catch)
 */
class CompositeRenderer(
    private val layerManager: LayerManager
) {
    companion object {
        private const val TAG = "CompositeRenderer"
    }

    /**
     * 모든 레이어 합성 렌더링 (Legacy - without Transform)
     *
     * Delegates to render(canvas, viewport, dpi, TransformState.IDENTITY).
     *
     * @param canvas Android Canvas 객체
     * @param viewport 가시 영역 (픽셀 좌표)
     * @param dpi 화면 DPI (EMU → Pixel 변환용)
     */
    fun render(canvas: Canvas, viewport: Rect, dpi: Float) {
        render(canvas, viewport, dpi, TransformState.IDENTITY)
    }

    /**
     * 모든 레이어 합성 렌더링 (with Transform support)
     *
     * v1.1 Update (DOCUNOTE-101 Stage 6):
     * - Added TransformState parameter for zoom/pan support
     * - Passes TransformState to each layer's render() method
     *
     * @param canvas Android Canvas 객체
     * @param viewport 가시 영역 (픽셀 좌표)
     * @param dpi 화면 DPI (EMU → Pixel 변환용)
     * @param transformState Transform state for zoom/pan
     *
     * 플로우:
     * 1. 가시 레이어 조회 (Z-Order 정렬)
     * 2. 각 레이어 순차 렌더링 (TransformState 전달)
     * 3. Canvas 상태 보존 (save/restore)
     * 4. 에러 격리 (try-catch)
     */
    fun render(canvas: Canvas, viewport: Rect, dpi: Float, transformState: TransformState) {
        val visibleLayers = layerManager.getVisibleLayers()

        if (visibleLayers.isEmpty()) {
            Log.w(TAG, "No visible layers to render")
            return
        }

        Log.d(TAG, "Rendering ${visibleLayers.size} layers, transform=${if (transformState.isIdentity()) "IDENTITY" else "scale=${transformState.scale}"}")

        visibleLayers.forEach { layer ->
            // Canvas 상태 보존
            canvas.save()

            try {
                // 레이어 렌더링 (TransformState 전달)
                layer.render(canvas, viewport, dpi, transformState)

                Log.d(TAG, "Rendered layer: ${layer.id} (zOrder=${layer.zOrder})")
            } catch (e: Exception) {
                // 에러 격리: 한 레이어 실패 시 다른 레이어 계속 렌더링
                Log.e(TAG, "Failed to render layer: ${layer.id}", e)
            } finally {
                // Canvas 상태 복원
                canvas.restore()
            }
        }
    }

    /**
     * 특정 레이어만 렌더링 (디버깅용, Legacy - without Transform)
     *
     * Delegates to renderLayer(canvas, viewport, dpi, layerId, TransformState.IDENTITY).
     *
     * @param canvas Android Canvas 객체
     * @param viewport 가시 영역 (픽셀 좌표)
     * @param dpi 화면 DPI
     * @param layerId 렌더링할 레이어 ID
     */
    fun renderLayer(canvas: Canvas, viewport: Rect, dpi: Float, layerId: String) {
        renderLayer(canvas, viewport, dpi, layerId, TransformState.IDENTITY)
    }

    /**
     * 특정 레이어만 렌더링 (디버깅용, with Transform support)
     *
     * v1.1 Update (DOCUNOTE-101 Stage 6):
     * - Added TransformState parameter for zoom/pan support
     *
     * @param canvas Android Canvas 객체
     * @param viewport 가시 영역 (픽셀 좌표)
     * @param dpi 화면 DPI
     * @param layerId 렌더링할 레이어 ID
     * @param transformState Transform state for zoom/pan
     */
    fun renderLayer(
        canvas: Canvas,
        viewport: Rect,
        dpi: Float,
        layerId: String,
        transformState: TransformState
    ) {
        val layer = layerManager.getLayer(layerId)

        if (layer == null) {
            Log.w(TAG, "Layer not found: $layerId")
            return
        }

        if (!layer.isVisible) {
            Log.w(TAG, "Layer not visible: $layerId")
            return
        }

        canvas.save()
        try {
            layer.render(canvas, viewport, dpi, transformState)
            Log.d(TAG, "Rendered single layer: $layerId")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to render layer: $layerId", e)
        } finally {
            canvas.restore()
        }
    }
}
