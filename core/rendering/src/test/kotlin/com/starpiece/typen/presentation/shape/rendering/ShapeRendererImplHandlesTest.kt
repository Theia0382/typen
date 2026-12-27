package com.starpiece.typen.presentation.shape.rendering

import android.graphics.Canvas
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.model.ElementId
import com.starpiece.typen.core.document.testing.TestBodies
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.presentation.rendering.RenderMediaContext
import com.starpiece.typen.presentation.rendering.RenderTarget
import com.starpiece.typen.presentation.rendering.fixtures.CropPreviewInputs
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [ShapeRendererImpl.renderHandles] 의 선택 핸들 집합 — 도형은 변 중점 핸들을 늘 그린다(변 중점을 빼는 것은 crop rect 가
 * 이미지 축에 나란하지 않은 이미지뿐이다).
 *
 * 오라클(손계산, 0.1 px 반올림): (0,0)-(914,400, 914,400) EMU 사각형 @ 160 dpi → px (0,0)-(160,160), 회전 오프셋
 * 228,600 EMU = 40 px. 핸들 9개(꼭짓점 4 · 변 중점 4 · 회전 1) × 원 2(흰 채우기 + 파란 테두리) = drawCircle 18 회.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class ShapeRendererImplHandlesTest : BaseTest() {

    @Test
    fun `renderHandles draws corners, edge midpoints and the rotation handle of a shape`() {
        val renderer = ShapeRendererImpl()
        val shape = ShapeRendererImplTestSupport.rectShape(ElementId.generate(), 0L, 0L, 914_400L, 914_400L)
        val canvas = mockk<Canvas>(relaxed = true)
        val xs = mutableListOf<Float>()
        val ys = mutableListOf<Float>()

        renderer.renderHandles(
            canvas,
            shape,
            CropPreviewInputs.handleChrome(),
            RenderMediaContext(target = RenderTarget.Screen, dpi = 160f, bodies = TestBodies.store)
        )

        verify(exactly = 18) { canvas.drawCircle(capture(xs), capture(ys), any(), any()) }
        val centers = xs.zip(ys).map { (x, y) -> Math.round(x * 10f) / 10f to Math.round(y * 10f) / 10f }.toSet()
        assertThat(centers).containsExactly(
            0f to 0f, 80f to 0f, 160f to 0f,
            0f to 80f, 160f to 80f,
            0f to 160f, 80f to 160f, 160f to 160f,
            80f to -40f
        )
    }
}
