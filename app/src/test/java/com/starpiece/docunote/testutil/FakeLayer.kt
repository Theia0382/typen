package com.starpiece.docunote.testutil

import android.graphics.Canvas
import android.graphics.Rect
import com.starpiece.docunote.presentation.rendering.layer.Layer

/**
 * Test용 Layer Fake 객체
 *
 * Relaxed mock 대신 사용하여 테스트 가독성과 명확성을 향상시킵니다.
 *
 * 특징:
 * - 실제 Layer 동작을 시뮬레이션
 * - render 호출 추적 기능 제공
 * - 테스트 검증에 필요한 헬퍼 메서드 제공
 *
 * 사용 예:
 * ```kotlin
 * val layer = FakeLayer.withId("text-layer").withZOrder(100)
 * layer.render(canvas, viewport, dpi)
 * assertEquals(1, layer.getRenderCallCount())
 * ```
 */
class FakeLayer(
    override val id: String = "test-layer",
    override val zOrder: Int = 0,
    isVisibleInitial: Boolean = true
) : Layer {

    override var isVisible: Boolean = isVisibleInitial

    private var renderCallCount = 0
    private val renderCalls = mutableListOf<RenderCall>()
    private var invalidateCallCount = 0
    private var cleanupCallCount = 0

    /**
     * 렌더링 호출 정보
     */
    data class RenderCall(
        val canvas: Canvas,
        val viewport: Rect,
        val dpi: Float
    )

    override fun render(canvas: Canvas, viewport: Rect, dpi: Float) {
        renderCallCount++
        renderCalls.add(RenderCall(canvas, viewport, dpi))
    }

    override fun invalidate() {
        invalidateCallCount++
    }

    override fun cleanup() {
        cleanupCallCount++
    }

    // 테스트 검증용 메서드들

    /**
     * render() 호출 횟수 반환
     */
    fun getRenderCallCount(): Int = renderCallCount

    /**
     * 마지막 render() 호출 정보 반환
     */
    fun getLastRenderCall(): RenderCall? = renderCalls.lastOrNull()

    /**
     * 모든 render() 호출 정보 반환
     */
    fun getAllRenderCalls(): List<RenderCall> = renderCalls.toList()

    /**
     * invalidate() 호출 횟수 반환
     */
    fun getInvalidateCallCount(): Int = invalidateCallCount

    /**
     * cleanup() 호출 횟수 반환
     */
    fun getCleanupCallCount(): Int = cleanupCallCount

    /**
     * 렌더링 히스토리 초기화
     */
    fun clearRenderHistory() {
        renderCallCount = 0
        renderCalls.clear()
    }

    /**
     * 모든 카운터 초기화
     */
    fun reset() {
        renderCallCount = 0
        renderCalls.clear()
        invalidateCallCount = 0
        cleanupCallCount = 0
    }

    companion object {
        /**
         * 기본 FakeLayer 생성
         */
        fun default(): FakeLayer = FakeLayer()

        /**
         * ID를 지정한 FakeLayer 생성
         */
        fun withId(id: String): FakeLayer = FakeLayer(id = id)

        /**
         * 보이는 레이어 생성
         */
        fun visible(): FakeLayer = FakeLayer(isVisibleInitial = true)

        /**
         * 숨겨진 레이어 생성
         */
        fun hidden(): FakeLayer = FakeLayer(isVisibleInitial = false)

        /**
         * Z-Order를 지정한 FakeLayer 생성
         */
        fun withZOrder(zOrder: Int): FakeLayer = FakeLayer(zOrder = zOrder)

        /**
         * 텍스트 레이어 (zOrder=100)
         */
        fun textLayer(): FakeLayer = FakeLayer(id = "text-layer", zOrder = 100)

        /**
         * 손글씨 레이어 (zOrder=200)
         */
        fun handwritingLayer(): FakeLayer = FakeLayer(id = "handwriting-layer", zOrder = 200)

        /**
         * 도형 레이어 (zOrder=300)
         */
        fun shapeLayer(): FakeLayer = FakeLayer(id = "shape-layer", zOrder = 300)

        /**
         * 이미지 레이어 (zOrder=400)
         */
        fun imageLayer(): FakeLayer = FakeLayer(id = "image-layer", zOrder = 400)
    }
}
