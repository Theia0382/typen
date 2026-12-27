package com.starpiece.typen.presentation.rendering.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * [DimOverlay] 구멍 뚫린 dim 의 화소 결과 — 바깥 도형은 칠하고 구멍은 바탕 그대로 둔다. 실 화소를 읽으므로 `@GraphicsMode(NATIVE)`.
 *
 * 바탕 흰색, dim 색 검정 alpha 128 → 칠한 곳 (127, 127, 127)(255 × (1 − 128/255)), 구멍 (255, 255, 255).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DimOverlayTest : BaseTest() {

    private val dimArgb = 0x80000000.toInt()

    private fun draw(block: (Canvas) -> Unit): Bitmap =
        Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
            block(Canvas(this))
        }

    private fun assertGray(what: String, bitmap: Bitmap, x: Int, y: Int, expected: Int) {
        val pixel = bitmap.getPixel(x, y)
        val channels = listOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel))
        assertWithMessage("$what ($x, $y) — 기대 회색 $expected, 실제 $channels")
            .that(channels.all { kotlin.math.abs(it - expected) <= 2 }).isTrue()
    }

    @Test
    fun `사각형 구멍 둘 — 바깥은 칠하고 구멍은 비운다`() {
        val bitmap = draw { canvas ->
            DimOverlay().draw(
                canvas,
                DimOverlay.rectPath(0f, 10f, 100f, 100f),
                listOf(DimOverlay.rectPath(20f, 20f, 40f, 40f), DimOverlay.rectPath(60f, 60f, 80f, 80f)),
                dimArgb
            )
        }

        assertGray("바깥", bitmap, 50, 50, 127)
        assertGray("첫 구멍", bitmap, 30, 30, 255)
        assertGray("둘째 구멍", bitmap, 70, 70, 255)
        assertGray("바깥 도형 밖(위 띠)", bitmap, 50, 5, 255)
    }

    @Test
    fun `다각형 바깥에 사각형 구멍 — 마름모 안 · 구멍 밖만 칠한다`() {
        // 마름모 (50,10) · (90,50) · (50,90) · (10,50) — |x − 50| + |y − 50| ≤ 40.
        val bitmap = draw { canvas ->
            DimOverlay().draw(
                canvas,
                DimOverlay.polygonPath(floatArrayOf(50f, 10f, 90f, 50f, 50f, 90f, 10f, 50f)),
                listOf(DimOverlay.rectPath(40f, 40f, 60f, 60f)),
                dimArgb
            )
        }

        assertGray("마름모 안 · 구멍 밖", bitmap, 50, 25, 127)
        assertGray("구멍", bitmap, 50, 50, 255)
        // (15, 15) 화소 중심 (15.5, 15.5): |dx| + |dy| = 69 > 40 — 마름모 밖.
        assertGray("마름모 밖", bitmap, 15, 15, 255)
    }
}
