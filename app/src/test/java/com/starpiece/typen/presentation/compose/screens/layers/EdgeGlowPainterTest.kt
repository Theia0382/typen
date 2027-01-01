package com.starpiece.typen.presentation.compose.screens.layers

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.animation.core.CubicBezierEasing
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.PageSide
import com.starpiece.typen.viewport.RectPx
import com.starpiece.typen.core.testing.BaseTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import com.starpiece.typen.document.Px

/**
 * [EdgeGlowPainter] — 선분까지 거리의 ease-out 감쇠, 선분별 최댓값 합성, 사각형 밖 clip 의 화소 결과와 감쇠 곡선 값.
 *
 * # 기하 (200 × 220 투명 Bitmap)
 *
 * 사각형 `(20, 20)-(120, 160)`, 반지름 40 px, 정점 알파 0.8, 색 `#0000FF`, 곡선 `cubic-bezier(0, 0, 0.58, 1)`. 화소 (x, y) 의
 * 중심은 (x + 0.5, y + 0.5) 다. 기대 알파는 `round(255 × 0.8 × a × (1 − E(d / 40)))` 를 코드와 무관한 산출(베지어 x 역산 이분법)로
 * 미리 구한 수기 리터럴이다 — 테스트 안에서 곡선 · 거리 식으로 기대값을 계산하지 않는다. 허용 오차 ±2 는 정지점 16 개 선형
 * 보간(최대 0.385 단계)과 두 번 양자화(층 안 회색 → 합성 알파)의 합이다.
 *
 * 실 Bitmap 화소를 읽으므로 `@GraphicsMode(NATIVE)` 다(LEGACY 는 화소를 증명하지 못한다). 소프트웨어 Skia 결과라 GPU 합성은
 * 실기기에서 본다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EdgeGlowPainterTest : BaseTest() {

    private val bitmaps = mutableListOf<Bitmap>()

    @After
    fun recycle() {
        bitmaps.forEach { it.recycle() }
    }

    // ── 감쇠 곡선 ──

    @Test
    fun `감쇠는 1 − ease-out 이고 거리 비 0 이하는 1, 1 이상은 0 이다`() {
        assertThat(edgeGlowFalloff(-0.2f, EASE_OUT)).isEqualTo(1f)
        assertThat(edgeGlowFalloff(0f, EASE_OUT)).isEqualTo(1f)
        assertThat(edgeGlowFalloff(0.25f, EASE_OUT)).isWithin(1e-3f).of(0.6219f)
        assertThat(edgeGlowFalloff(0.5f, EASE_OUT)).isWithin(1e-3f).of(0.3154f)
        assertThat(edgeGlowFalloff(0.75f, EASE_OUT)).isWithin(1e-3f).of(0.0935f)
        assertThat(edgeGlowFalloff(1f, EASE_OUT)).isEqualTo(0f)
        assertThat(edgeGlowFalloff(1.3f, EASE_OUT)).isEqualTo(0f)
    }

    @Test
    fun `셰이더 정지점 16 개의 회색 값`() {
        assertThat(EDGE_GLOW_STOP_COUNT).isEqualTo(16)
        assertThat(edgeGlowStopGrays(EASE_OUT).toList())
            .containsExactly(255, 227, 201, 176, 153, 130, 109, 90, 71, 55, 40, 27, 16, 7, 2, 0)
            .inOrder()
    }

    // ── 한 선분 ──

    @Test
    fun `오른쪽 변 띠는 바깥으로 ease-out 감쇠하고 색은 칠할 색이다`() {
        val bitmap = draw(listOf(right(60f, 100f)))

        assertAlpha(bitmap, 139, 80, 67, "띠 d=19.5")
        assertThat(Integer.toHexString(bitmap.getPixel(139, 80) and 0xFFFFFF)).isEqualTo("ff")
        assertAlpha(bitmap, 120, 80, 200, "변 바로 바깥 d=0.5")
        assertAlpha(bitmap, 159, 80, 0, "반지름 끝 d=39.5")
    }

    @Test
    fun `구간 끝을 넘으면 끝점에서 둥글게 옅어진다`() {
        val bitmap = draw(listOf(right(60f, 100f)))

        assertAlpha(bitmap, 132, 116, 61, "끝 원 d=20.70")
    }

    @Test
    fun `사각형 안 · 반지름 밖 · 구간 끝에서 반지름 밖은 칠하지 않는다`() {
        val bitmap = draw(listOf(right(60f, 100f)))

        assertAlpha(bitmap, 110, 80, 0, "사각형 안")
        assertAlpha(bitmap, 165, 80, 0, "반지름 밖")
        assertAlpha(bitmap, 121, 145, 0, "구간 끝에서 반지름 밖")
    }

    @Test
    fun `배율이 1 미만이면 띠와 끝 원이 겹친 자리도 띠 값에 배율을 곱한 값이다`() {
        val bitmap = draw(listOf(right(60f, 100f, alpha = 0.4f)))

        assertAlpha(bitmap, 125, 95, 64, "띠 d=5.5 · 끝점까지 7.11 — 겹친 자리")
    }

    @Test
    fun `소수 좌표 변에서 사각형 밖 첫 화소부터 칠하고 사각형 안 마지막 화소는 칠하지 않는다`() {
        val rect = RectPx(Px(20f), Px(20f), Px(120.25f), Px(160f))
        val bitmap = draw(listOf(EdgeGlowSegment(rect, PageSide.RIGHT, Px(60f), Px(100f), 1f)))

        assertAlpha(bitmap, 120, 80, 202, "첫 바깥 화소 d=0.25")
        assertAlpha(bitmap, 119, 80, 0, "사각형 안 마지막 화소")
    }

    @Test
    fun `왼쪽 · 위 변은 각각 왼쪽 · 위로 번진다`() {
        val left = draw(listOf(EdgeGlowSegment(RECT, PageSide.LEFT, Px(60f), Px(100f), 1f)))
        assertAlpha(left, 0, 80, 67, "왼쪽 d=19.5")
        assertAlpha(left, 19, 80, 200, "왼쪽 d=0.5")
        assertAlpha(left, 20, 80, 0, "왼쪽 사각형 안")

        val top = draw(listOf(EdgeGlowSegment(RECT, PageSide.TOP, Px(60f), Px(100f), 1f)))
        assertAlpha(top, 80, 0, 67, "위 d=19.5")
        assertAlpha(top, 80, 19, 200, "위 d=0.5")
        assertAlpha(top, 80, 20, 0, "위 사각형 안")
    }

    @Test
    fun `끝점이 모서리 가까이 있으면 끝 원이 모서리를 돌아 옆 변 바깥까지 번진다`() {
        val bitmap = draw(listOf(EdgeGlowSegment(RECT, PageSide.BOTTOM, Px(60f), Px(110f), 1f)))

        assertAlpha(bitmap, 125, 155, 87, "아래 변 연장선 위 — 끝점까지 16.14")
        assertAlpha(bitmap, 125, 165, 85, "아래 변 연장선 아래 — 끝점까지 16.45")
        assertAlpha(bitmap, 119, 155, 0, "사각형 안")
    }

    // ── 여러 선분 ──

    @Test
    fun `두 변이 모서리에서 함께 막히면 사분면은 모서리까지 거리 하나의 값이다`() {
        val bitmap = draw(CORNER_PAIR)

        assertAlpha(bitmap, 135, 175, 54, "모서리 사분면 d=21.92")
    }

    @Test
    fun `두 선분의 배율이 다르면 겹친 자리는 큰 쪽이다`() {
        val bitmap = draw(listOf(right(60f, 160f, alpha = 1f), bottom(60f, 120f, alpha = 0.4f)))

        assertAlpha(bitmap, 135, 175, 54, "모서리 사분면 — 오른쪽(배율 1) 값")
    }

    @Test
    fun `모서리 사분면 경계를 가로지르는 행 · 열에 줄이나 빈칸이 없다`() {
        val bitmap = draw(CORNER_PAIR)

        val row = listOf(118, 119, 120, 121, 122).map { Color.alpha(bitmap.getPixel(it, 175)) }
        val column = listOf(158, 159, 160, 161, 162).map { Color.alpha(bitmap.getPixel(135, it)) }
        listOf(91, 91, 91, 90, 89).forEachIndexed { i, expected ->
            assertWithMessage("행 y=175 의 ${i}번째 화소").that(row[i]).isIn(expected - 2..expected + 2)
            assertWithMessage("열 x=135 의 ${i}번째 화소").that(column[i]).isIn(expected - 2..expected + 2)
        }
    }

    @Test
    fun `배율 0 선분만 있거나 목록이 비면 아무것도 칠하지 않는다`() {
        listOf(listOf(right(60f, 100f, alpha = 0f)), emptyList()).forEach { segments ->
            val bitmap = draw(segments)
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            assertWithMessage("segments=$segments").that(pixels.all { Color.alpha(it) == 0 }).isTrue()
        }
    }

    // ── 색 · 정점 알파 ──

    /**
     * 한 인스턴스로 색 · 정점 알파를 바꿔 다시 그리면 두 번째 그림은 새 값이다 — 칠할 색과 정점 알파가 고정값이 아니고, 합성
     * 필터 캐시가 바뀐 값을 놓치지 않는다. (120, 80) 은 변 바로 바깥 d = 0.5 라 정점 1 에서 알파 250 이다(정점 0.8 이면 200).
     */
    @Test
    fun `같은 인스턴스로 색과 정점 알파를 바꿔 그리면 바뀐 값으로 칠한다`() {
        val painter = EdgeGlowPainter(EASE_OUT)
        val first = draw(listOf(right(60f, 100f)), painter, Color.BLUE, PEAK)
        assertAlpha(first, 120, 80, 200, "첫 그림 — 파랑 · 정점 0.8")

        val second = draw(listOf(right(60f, 100f)), painter, 0xFFA8C7FA.toInt(), 1f)
        assertAlpha(second, 120, 80, 250, "둘째 그림 — 정점 1")
        val pixel = second.getPixel(120, 80)
        assertWithMessage("둘째 그림 빨강").that(Color.red(pixel)).isIn(0xA8 - 2..0xA8 + 2)
        assertWithMessage("둘째 그림 초록").that(Color.green(pixel)).isIn(0xC7 - 2..0xC7 + 2)
        assertWithMessage("둘째 그림 파랑").that(Color.blue(pixel)).isIn(0xFA - 2..0xFA + 2)
    }

    private fun draw(
        segments: List<EdgeGlowSegment>,
        painter: EdgeGlowPainter = EdgeGlowPainter(EASE_OUT),
        color: Int = Color.BLUE,
        peak: Float = PEAK
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(200, 220, Bitmap.Config.ARGB_8888)
        bitmaps += bitmap
        painter.draw(Canvas(bitmap), segments, Px(RADIUS), peak, color)
        return bitmap
    }

    /** 기대 0 은 정확히 0(칠하지 않음), 그 밖은 ±2. */
    private fun assertAlpha(bitmap: Bitmap, x: Int, y: Int, expected: Int, label: String) {
        val actual = Color.alpha(bitmap.getPixel(x, y))
        if (expected == 0) {
            assertWithMessage("($x, $y) $label").that(actual).isEqualTo(0)
        } else {
            assertWithMessage("($x, $y) $label").that(actual).isIn(expected - 2..expected + 2)
        }
    }

    private companion object {
        val EASE_OUT = CubicBezierEasing(0f, 0f, 0.58f, 1f)
        val RECT = RectPx(Px(20f), Px(20f), Px(120f), Px(160f))
        const val RADIUS = 40f
        const val PEAK = 0.8f

        fun right(from: Float, to: Float, alpha: Float = 1f) = EdgeGlowSegment(RECT, PageSide.RIGHT, Px(from), Px(to), alpha)
        fun bottom(from: Float, to: Float, alpha: Float = 1f) = EdgeGlowSegment(RECT, PageSide.BOTTOM, Px(from), Px(to), alpha)

        val CORNER_PAIR = listOf(right(60f, 160f), bottom(60f, 120f))
    }
}
