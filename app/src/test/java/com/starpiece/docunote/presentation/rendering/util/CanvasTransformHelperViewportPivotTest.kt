package com.starpiece.docunote.presentation.rendering.util

import android.graphics.Canvas
import android.graphics.Matrix
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.layout.TransformState
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * P-EQ2 — `withViewportTransform` Canvas 합성 == `TransformState.contentToScreen` (4-arg, center-pivot)
 * 동일변환 동치 봉인 (단일 forward 권위, AC1).
 *
 * # 측정 source — production [CanvasTransformHelper.withViewportTransform] 실 호출
 *
 * 헬퍼가 Canvas 에 적용하는 `translate` / `scale` 인자를 production 호출에서 그대로 포착한 뒤,
 * Canvas 의 보편 합성 규칙 (translate 후 scale → 점 `c` 에 대해 `screen = translate + scale·c`)
 * 으로 [Matrix] 를 구성하여 [Matrix.mapPoints] 결과를 production
 * [TransformState.contentToScreen] (4-arg, center-pivot) 와 대조한다.
 *
 * forward 산식을 테스트가 재유도 (replica) 하지 않는다 — 포착된 인자는 production 코드가 산출하며,
 * 테스트가 아는 것은 "translate 후 scale" 라는 Canvas 의 보편 합성 순서뿐이다. 기대값은 production
 * 점변환 함수의 반환을 직접 사용한다 (독립 oracle 합성).
 *
 * Robolectric — `android.graphics.Matrix` / `Canvas` 가 순수 JVM 에서 불가하므로 Robolectric 에서
 * 구동한다 (Canvas 합성 Matrix 의 `mapPoints` 대조).
 */
@RunWith(RobolectricTestRunner::class)
class CanvasTransformHelperViewportPivotTest : BaseTest() {

    /**
     * [CanvasTransformHelper.withViewportTransform] 를 [state] / pivot 으로 실행하고,
     * 포착한 `translate` / `scale` 인자로 합성한 변환을 content 점 [contentX],[contentY] 에
     * 적용한 결과 (screen px) 를 반환한다.
     *
     * 헬퍼가 isIdentity short-circuit 으로 `translate` / `scale` 를 호출하지 않으면 (no-op)
     * identity 변환이 적용되어 content 점이 그대로 반환된다 (scale = 1 경로 = `contentToScreen`
     * 항등과 동치).
     */
    private fun mapThroughHelper(
        state: TransformState,
        pivotScreenX: Float,
        pivotScreenY: Float,
        contentX: Float,
        contentY: Float
    ): Pair<Float, Float> {
        val canvas = mockk<Canvas>(relaxed = true)
        val txSlot = slot<Float>()
        val tySlot = slot<Float>()
        val sxSlot = slot<Float>()
        val sySlot = slot<Float>()
        var translateCalled = false
        var scaleCalled = false
        every { canvas.translate(capture(txSlot), capture(tySlot)) } answers { translateCalled = true }
        every { canvas.scale(capture(sxSlot), capture(sySlot)) } answers { scaleCalled = true }

        CanvasTransformHelper.withViewportTransform(
            canvas = canvas,
            transformState = state,
            pivotScreenX = pivotScreenX,
            pivotScreenY = pivotScreenY
        ) { /* render block — 변환 인자 포착만 필요 */ }

        val matrix = Matrix()
        if (translateCalled && scaleCalled) {
            // Canvas 보편 합성: translate 후 scale → 점 c 에 대해 screen = translate + scale·c.
            matrix.setTranslate(txSlot.captured, tySlot.captured)
            matrix.preScale(sxSlot.captured, sySlot.captured)
        }
        // (short-circuit no-op → identity matrix → content 점 그대로 반환)
        val pts = floatArrayOf(contentX, contentY)
        matrix.mapPoints(pts)
        return Pair(pts[0], pts[1])
    }

    @Test
    fun `withViewportTransform 합성 == contentToScreen (center-pivot) 동치 — scale x pivot x offset x content 그리드`() {
        // viewport 별 center-pivot screen-px (Px = w/2) 그리드.
        val pivots = listOf(
            Pair(1165f, 747f),   // 2330 x 1494
            Pair(1280f, 800f),   // 2560 x 1600
            Pair(1000f, 750f)    // 2000 x 1500
        )
        val scales = listOf(0.25f, 0.42f, 0.5f, 1.0f, 2.0f, 4.0f)
        val offsets = listOf(
            Pair(0f, 0f),
            Pair(120f, -80f),
            Pair(-300f, 240f),
            Pair(640f, 360f)
        )
        val contents = listOf(
            Pair(50f, 70f),
            Pair(900f, 1200f),
            Pair(-150f, 480f),
            Pair(2100f, -60f)
        )

        for ((px, py) in pivots) {
            for (scale in scales) {
                for ((offX, offY) in offsets) {
                    val state = TransformState(scale = scale, offsetX = offX, offsetY = offY)
                    for ((cx, cy) in contents) {
                        val actual = mapThroughHelper(state, px, py, cx, cy)
                        val expected = state.contentToScreen(cx, cy, px, py)
                        // scale 의존 tolerance — 큰 scale 일수록 절대 오차 허용 폭 증가.
                        val tol = 0.05f * maxOf(1f, scale)
                        assertEquals(
                            "screenX mismatch (scale=$scale, pivot=($px,$py), offset=($offX,$offY), content=($cx,$cy))",
                            expected.first, actual.first, tol
                        )
                        assertEquals(
                            "screenY mismatch (scale=$scale, pivot=($px,$py), offset=($offX,$offY), content=($cx,$cy))",
                            expected.second, actual.second, tol
                        )
                    }
                }
            }
        }
    }

    @Test
    fun `withViewportTransform 은 pivot 항을 소비한다 — pivot=0 과 center-pivot 이 zoom 시 다르다`() {
        // pivot 파라미터가 누락 (drop) 되면 origin=0 forward 로 회귀하므로, zoom (scale != 1) 에서
        // center-pivot 과 origin=0 결과가 달라야 한다 (pivot 항 소비 영속 가드).
        val state = TransformState(scale = 0.25f, offsetX = 200f, offsetY = 150f)
        val px = 1165f
        val py = 747f
        val cx = 900f
        val cy = 600f

        val centerPivot = mapThroughHelper(state, px, py, cx, cy)
        val originZero = mapThroughHelper(state, 0f, 0f, cx, cy)

        // pivot 항 (1 - scale) != 0 이므로 두 결과가 달라야 한다.
        assertNotEquals(
            "center-pivot X 가 origin=0 X 와 같다 — pivot 항이 소비되지 않았다",
            originZero.first, centerPivot.first
        )
        assertNotEquals(
            "center-pivot Y 가 origin=0 Y 와 같다 — pivot 항이 소비되지 않았다",
            originZero.second, centerPivot.second
        )

        // center-pivot 결과는 production 점변환 (4-arg) 과 일치하고,
        // origin=0 결과는 무인자 점변환과 일치한다 — 두 forward 모델의 정확 구분.
        val expectedCenter = state.contentToScreen(cx, cy, px, py)
        val expectedZero = state.contentToScreen(cx, cy)
        assertEquals(expectedCenter.first, centerPivot.first, 0.05f)
        assertEquals(expectedCenter.second, centerPivot.second, 0.05f)
        assertEquals(expectedZero.first, originZero.first, 0.05f)
        assertEquals(expectedZero.second, originZero.second, 0.05f)
    }

    @Test
    fun `scale=1 identity short-circuit 시 합성 == contentToScreen 항등 (no-op)`() {
        // IDENTITY (scale = 1, offset = 0) 는 isIdentity short-circuit 으로 no-op → content 그대로.
        // pivot 항 (1 - scale) = 0 이므로 center-pivot 과 무인자 forward 가 동일 (항등).
        val state = TransformState.IDENTITY
        val px = 1165f
        val py = 747f
        val cx = 814f
        val cy = 532f

        val actual = mapThroughHelper(state, px, py, cx, cy)
        val expected = state.contentToScreen(cx, cy, px, py)

        assertEquals(expected.first, actual.first, 0.001f)
        assertEquals(expected.second, actual.second, 0.001f)
        // 항등 — content 점이 그대로 screen 점 (no-op).
        assertEquals(cx, actual.first, 0.001f)
        assertEquals(cy, actual.second, 0.001f)
    }
}
