package com.starpiece.typen.core.rendering.util

import com.starpiece.typen.document.Emu
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * [CanvasTransformHelper.elementMatrix] 는 [CanvasTransformHelper.withElementTransform] 이 Canvas 에 거는 변환과 같다 — 변환
 * 블록 밖에서 element 로컬 점을 옮기는 그리기(crop 미리보기의 source rect 밖 dim 구멍)와 블록 안의 그리기가 같은 자리에 닿는다.
 *
 * 같은 변환을 두 표현(Canvas 호출 · 행렬)으로 두므로, 실제 Canvas 의 현재 행렬(`@GraphicsMode(NATIVE)`)로 두 쪽을 점 사상으로
 * 대조하고, 90° 한 경우는 손계산 리터럴로 고정한다.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CanvasTransformHelperElementMatrixTest : BaseTest() {

    private val dpi = 160f

    /** [withElementTransform] 블록 안 Canvas 의 현재 행렬. */
    private fun canvasMatrix(transform: ElementTransform, bounds: RectEMU): Matrix {
        val canvas = Canvas(Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888))
        val captured = Matrix()
        CanvasTransformHelper.withElementTransform(canvas, transform, bounds, dpi) {
            @Suppress("DEPRECATION")
            captured.set(canvas.matrix)
        }
        return captured
    }

    private fun mapped(matrix: Matrix, points: FloatArray): FloatArray = points.copyOf().also { matrix.mapPoints(it) }

    private fun assertSameMapping(what: String, transform: ElementTransform, bounds: RectEMU) {
        val points = floatArrayOf(0f, 0f, 37f, 11f, 160f, 80f, -25f, 300f)
        val expected = mapped(canvasMatrix(transform, bounds), points)
        val actual = mapped(CanvasTransformHelper.elementMatrix(transform, bounds, dpi, Matrix()), points)
        for (i in points.indices) {
            assertWithMessage("$what — 좌표 $i").that(actual[i]).isWithin(1e-3f).of(expected[i])
        }
    }

    @Test
    fun `offset · 회전 · 비균일 scale 을 함께 건 변환에서 두 표현이 같은 점으로 보낸다`() {
        assertSameMapping(
            "offset · 30° · scale (1.5, 0.75)",
            ElementTransform(offsetX = Emu(91_440L), offsetY = Emu(-45_720L), rotation = 30f, scaleX = 1.5f, scaleY = 0.75f),
            RectEMU(Emu(914_400L), Emu(457_200L), Emu(2_743_200L), Emu(1_828_800L))
        )
    }

    @Test
    fun `회전만 · scale 만 · 항등 변환에서도 두 표현이 같다`() {
        val bounds = RectEMU(Emu(0L), Emu(0L), Emu(914_400L), Emu(685_800L))
        assertSameMapping("회전만", ElementTransform(rotation = 245f), bounds)
        assertSameMapping("scale 만", ElementTransform(scaleX = 2f, scaleY = 0.5f), bounds)
        assertSameMapping("항등", ElementTransform.IDENTITY, bounds)
    }

    @Test
    fun `90도 회전은 pivot 둘레로 시계 방향 — 손계산 리터럴`() {
        // bounds 1 inch @ 160 dpi = (0, 0)-(160, 160) px, pivot (80, 80). 점 (160, 80) 은 시계 방향 90° 로 (80, 160).
        val matrix = CanvasTransformHelper.elementMatrix(
            ElementTransform(rotation = 90f), RectEMU(Emu(0L), Emu(0L), Emu(914_400L), Emu(914_400L)), dpi, Matrix()
        )

        val point = mapped(matrix, floatArrayOf(160f, 80f))

        assertWithMessage("x").that(point[0]).isWithin(1e-3f).of(80f)
        assertWithMessage("y").that(point[1]).isWithin(1e-3f).of(160f)
    }
}
