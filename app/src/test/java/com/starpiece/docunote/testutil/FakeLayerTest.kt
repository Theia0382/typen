package com.starpiece.docunote.testutil

import android.graphics.Canvas
import android.graphics.Rect
import com.starpiece.docunote.BaseTest
import io.mockk.mockk
import org.junit.Assert.*
import org.junit.Test

/**
 * FakeLayer 단위 테스트
 */
class FakeLayerTest : BaseTest() {

    @Test
    fun `default layer has expected values`() {
        val layer = FakeLayer.default()

        assertEquals("test-layer", layer.id)
        assertTrue(layer.isVisible)
        assertEquals(0, layer.zOrder)
    }

    @Test
    fun `render increments call count`() {
        val layer = FakeLayer()
        val canvas = mockk<Canvas>()
        val viewport = Rect(0, 0, 100, 100)
        val dpi = 160f

        assertEquals(0, layer.getRenderCallCount())

        layer.render(canvas, viewport, dpi)
        assertEquals(1, layer.getRenderCallCount())

        layer.render(canvas, viewport, dpi)
        assertEquals(2, layer.getRenderCallCount())
    }

    @Test
    fun `render stores call information`() {
        val layer = FakeLayer()
        val canvas = mockk<Canvas>()
        val viewport = Rect(10, 20, 110, 120)
        val dpi = 320f

        layer.render(canvas, viewport, dpi)

        val lastCall = layer.getLastRenderCall()
        assertNotNull(lastCall)
        assertEquals(canvas, lastCall!!.canvas)
        assertEquals(viewport.left, lastCall.viewport.left)
        assertEquals(viewport.top, lastCall.viewport.top)
        assertEquals(viewport.right, lastCall.viewport.right)
        assertEquals(viewport.bottom, lastCall.viewport.bottom)
        assertEquals(dpi, lastCall.dpi, 0.01f)
    }

    @Test
    fun `getAllRenderCalls returns all calls`() {
        val layer = FakeLayer()
        val canvas1 = mockk<Canvas>()
        val canvas2 = mockk<Canvas>()
        val viewport = Rect(0, 0, 100, 100)

        layer.render(canvas1, viewport, 160f)
        layer.render(canvas2, viewport, 320f)

        val calls = layer.getAllRenderCalls()
        assertEquals(2, calls.size)
        assertEquals(canvas1, calls[0].canvas)
        assertEquals(canvas2, calls[1].canvas)
    }

    @Test
    fun `invalidate increments call count`() {
        val layer = FakeLayer()

        assertEquals(0, layer.getInvalidateCallCount())

        layer.invalidate()
        assertEquals(1, layer.getInvalidateCallCount())

        layer.invalidate()
        assertEquals(2, layer.getInvalidateCallCount())
    }

    @Test
    fun `cleanup increments call count`() {
        val layer = FakeLayer()

        assertEquals(0, layer.getCleanupCallCount())

        layer.cleanup()
        assertEquals(1, layer.getCleanupCallCount())
    }

    @Test
    fun `isVisible can be modified`() {
        val layer = FakeLayer(isVisibleInitial = true)
        assertTrue(layer.isVisible)

        layer.isVisible = false
        assertFalse(layer.isVisible)

        layer.isVisible = true
        assertTrue(layer.isVisible)
    }

    @Test
    fun `clearRenderHistory resets render count and calls`() {
        val layer = FakeLayer()
        val canvas = mockk<Canvas>()
        val viewport = Rect(0, 0, 100, 100)

        layer.render(canvas, viewport, 160f)
        layer.render(canvas, viewport, 160f)
        assertEquals(2, layer.getRenderCallCount())
        assertEquals(2, layer.getAllRenderCalls().size)

        layer.clearRenderHistory()
        assertEquals(0, layer.getRenderCallCount())
        assertEquals(0, layer.getAllRenderCalls().size)
    }

    @Test
    fun `reset clears all counters`() {
        val layer = FakeLayer()
        val canvas = mockk<Canvas>()
        val viewport = Rect(0, 0, 100, 100)

        layer.render(canvas, viewport, 160f)
        layer.invalidate()
        layer.cleanup()

        assertEquals(1, layer.getRenderCallCount())
        assertEquals(1, layer.getInvalidateCallCount())
        assertEquals(1, layer.getCleanupCallCount())

        layer.reset()

        assertEquals(0, layer.getRenderCallCount())
        assertEquals(0, layer.getInvalidateCallCount())
        assertEquals(0, layer.getCleanupCallCount())
    }

    @Test
    fun `factory methods create correct layers`() {
        // withId
        assertEquals("custom-id", FakeLayer.withId("custom-id").id)

        // visible / hidden
        assertTrue(FakeLayer.visible().isVisible)
        assertFalse(FakeLayer.hidden().isVisible)

        // withZOrder
        assertEquals(5, FakeLayer.withZOrder(5).zOrder)

        // textLayer
        val textLayer = FakeLayer.textLayer()
        assertEquals("text-layer", textLayer.id)
        assertEquals(100, textLayer.zOrder)

        // handwritingLayer
        val handwritingLayer = FakeLayer.handwritingLayer()
        assertEquals("handwriting-layer", handwritingLayer.id)
        assertEquals(200, handwritingLayer.zOrder)

        // shapeLayer
        val shapeLayer = FakeLayer.shapeLayer()
        assertEquals("shape-layer", shapeLayer.id)
        assertEquals(300, shapeLayer.zOrder)

        // imageLayer
        val imageLayer = FakeLayer.imageLayer()
        assertEquals("image-layer", imageLayer.id)
        assertEquals(400, imageLayer.zOrder)
    }

    @Test
    fun `multiple layers are independent`() {
        val layer1 = FakeLayer.withId("layer1")
        val layer2 = FakeLayer.withId("layer2")
        val canvas = mockk<Canvas>()
        val viewport = Rect(0, 0, 100, 100)

        layer1.render(canvas, viewport, 160f)
        layer1.render(canvas, viewport, 160f)

        assertEquals(2, layer1.getRenderCallCount())
        assertEquals(0, layer2.getRenderCallCount())
    }
}
