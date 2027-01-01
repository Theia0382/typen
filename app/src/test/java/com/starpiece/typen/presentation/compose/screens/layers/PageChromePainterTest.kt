package com.starpiece.typen.presentation.compose.screens.layers

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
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
 * [PageChromePainter] — 편집 화면 전용 페이지 테두리의 화소 결과와 [PageChromeStyle] 값.
 *
 * 편집 캔버스처럼 Canvas 에 배율 `s` 와 화면 소수 위치 이동을 건 뒤 테두리를 그리고, 그 위에 흰 용지(렌더 파이프라인의 용지
 * 채우기와 같은 비안티에일리어싱 FILL)를 덮어 화면 화소를 센다. 오라클은 화소 수와 색 리터럴이다 — 테두리 띠 두께 산식을
 * 테스트에 다시 쓰지 않는다.
 *
 * - 네 변 각각 용지 바깥에 테두리 색 화소가 정확히 1 줄(위 · 아래) · 1 열(왼 · 오른)이다 — 배율 0.25 · 0.47 · 1 · 4 와 화면
 *   소수 위치 0 · 0.25 · 0.5 · 0.75 의 모든 조합에서
 * - 네 모서리 — 용지 첫 · 끝 행과 첫 · 끝 열 바깥의 대각 화소도 테두리 색이다(모서리가 비지 않는다)
 * - 테두리를 그린 화면의 용지(흰색) 화소 수가 용지만 그린 대조 화면과 같다 — 테두리가 용지를 덮지 않는다
 * - 그림자가 없다 — 테두리 · 용지 · 투명 말고 다른 색 화소가 없다
 *
 * 페이지 사각형은 화면에서 (40, 40) ~ (240, 300) 근처에 오도록 content px 로 `화면 / s` 를 쓴다. 실 Bitmap 화소를 읽으므로
 * `@GraphicsMode(NATIVE)` 다(LEGACY 는 화소를 증명하지 못한다).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PageChromePainterTest : BaseTest() {

    private val bitmaps = mutableListOf<Bitmap>()

    @After
    fun recycle() {
        bitmaps.forEach { it.recycle() }
    }

    @Test
    fun `시각 값은 테두리 화면 1 px · #DDDDDD 다`() {
        assertThat(PageChromeStyle.BORDER_SCREEN_PX).isEqualTo(Px(1f))
        assertThat(PageChromeStyle.BORDER_COLOR).isEqualTo(0xFFDDDDDD.toInt())
    }

    @Test
    fun `배율과 화면 소수 위치와 무관하게 네 변 테두리는 용지 바깥 정확히 1 px 이고 용지를 덮지 않는다`() {
        for (s in SCALES) for (frac in FRACTIONS) {
            val page = RectPx(Px(40.3f / s), Px(40.6f / s), Px(240.2f / s), Px(300.7f / s))
            val label = "s=$s frac=$frac"

            val (withBorder, canvas) = surface()
            canvas.translate(frac, frac)
            canvas.scale(s, s)
            PageChromePainter().draw(canvas, listOf(page), s)
            coverWithPaper(canvas, page)

            val (paperOnly, controlCanvas) = surface()
            controlCanvas.translate(frac, frac)
            controlCanvas.scale(s, s)
            coverWithPaper(controlCanvas, page)

            assertWithMessage("$label 용지 화소 수").that(count(withBorder, WHITE)).isEqualTo(count(paperOnly, WHITE))
            assertWithMessage("$label 다른 색 화소(그림자 등)").that(countOther(withBorder)).isEqualTo(0)

            val midX = 140
            val midY = 170
            assertWithMessage("$label 위 변").that(runAbove(withBorder, midX)).isEqualTo(1)
            assertWithMessage("$label 아래 변").that(runBelow(withBorder, midX)).isEqualTo(1)
            assertWithMessage("$label 왼 변").that(runLeft(withBorder, midY)).isEqualTo(1)
            assertWithMessage("$label 오른 변").that(runRight(withBorder, midY)).isEqualTo(1)

            val firstRow = (0 until withBorder.height).first { withBorder.getPixel(midX, it) == WHITE }
            val lastRow = (withBorder.height - 1 downTo 0).first { withBorder.getPixel(midX, it) == WHITE }
            val firstCol = (0 until withBorder.width).first { withBorder.getPixel(it, midY) == WHITE }
            val lastCol = (withBorder.width - 1 downTo 0).first { withBorder.getPixel(it, midY) == WHITE }
            assertWithMessage("$label 왼 위 모서리").that(withBorder.getPixel(firstCol - 1, firstRow - 1)).isEqualTo(BORDER)
            assertWithMessage("$label 오른 위 모서리").that(withBorder.getPixel(lastCol + 1, firstRow - 1)).isEqualTo(BORDER)
            assertWithMessage("$label 왼 아래 모서리").that(withBorder.getPixel(firstCol - 1, lastRow + 1)).isEqualTo(BORDER)
            assertWithMessage("$label 오른 아래 모서리").that(withBorder.getPixel(lastCol + 1, lastRow + 1)).isEqualTo(BORDER)
        }
    }

    @Test
    fun `간격을 둔 두 페이지 — 진입 배율에서 간격 안에 위 페이지 아래 테두리와 아래 페이지 위 테두리가 각 1 줄 보인다`() {
        val s = 0.47f
        for (frac in FRACTIONS) {
            // 화면 높이 약 120 px 의 위 페이지, 그 아래 content 9.4488 px(1.5 mm, dpi 160) 간격, 아래 페이지
            val top = RectPx(Px(40.3f / s), Px(20.6f / s), Px(240.2f / s), Px(140.4f / s))
            val bottom = RectPx(top.left, top.bottom + Px(9.4488f), top.right, top.bottom + Px(9.4488f) + Px(120f / s))
            val (bitmap, canvas) = surface()
            canvas.translate(frac, frac)
            canvas.scale(s, s)
            PageChromePainter().draw(canvas, listOf(top, bottom), s)
            coverWithPaper(canvas, top)
            coverWithPaper(canvas, bottom)

            val column = (0 until bitmap.height).map { bitmap.getPixel(140, it) }
            val lastTopPaper = (0 until bitmap.height - 1).first { y -> column[y] == WHITE && column[y + 1] != WHITE }
            val firstBottomPaper = (lastTopPaper + 1 until bitmap.height).first { column[it] == WHITE }
            val between = column.subList(lastTopPaper + 1, firstBottomPaper)
            assertWithMessage("frac=$frac 간격 첫 줄 = 위 페이지 아래 테두리").that(between.first()).isEqualTo(BORDER)
            assertWithMessage("frac=$frac 간격 끝 줄 = 아래 페이지 위 테두리").that(between.last()).isEqualTo(BORDER)
            assertWithMessage("frac=$frac 간격 안 테두리 줄 수").that(between.count { it == BORDER }).isEqualTo(2)
        }
    }

    private fun surface(): Pair<Bitmap, Canvas> {
        val bitmap = Bitmap.createBitmap(SURFACE_W, SURFACE_H, Bitmap.Config.ARGB_8888)
        bitmaps += bitmap
        return bitmap to Canvas(bitmap)
    }

    /** 렌더 파이프라인의 용지 채우기와 같은 흰색 · FILL · 비안티에일리어싱 사각형. */
    private fun coverWithPaper(canvas: Canvas, rect: RectPx) {
        val paper = Paint().apply {
            color = WHITE
            style = Paint.Style.FILL
            isAntiAlias = false
        }
        canvas.drawRect(rect.left.value, rect.top.value, rect.right.value, rect.bottom.value, paper)
    }

    private fun count(bitmap: Bitmap, color: Int): Int {
        var n = 0
        for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) if (bitmap.getPixel(x, y) == color) n++
        return n
    }

    private fun countOther(bitmap: Bitmap): Int {
        var n = 0
        for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
            val p = bitmap.getPixel(x, y)
            if (p != WHITE && p != BORDER && p != TRANSPARENT) n++
        }
        return n
    }

    /** 용지 위 변 바로 바깥(위쪽)으로 이어지는 테두리 색 화소 수 — 열 [x]. */
    private fun runAbove(bitmap: Bitmap, x: Int): Int {
        val firstPaper = (0 until bitmap.height).first { bitmap.getPixel(x, it) == WHITE }
        return (firstPaper - 1 downTo 0).takeWhile { bitmap.getPixel(x, it) == BORDER }.count()
    }

    private fun runBelow(bitmap: Bitmap, x: Int): Int {
        val lastPaper = (bitmap.height - 1 downTo 0).first { bitmap.getPixel(x, it) == WHITE }
        return (lastPaper + 1 until bitmap.height).takeWhile { bitmap.getPixel(x, it) == BORDER }.count()
    }

    private fun runLeft(bitmap: Bitmap, y: Int): Int {
        val firstPaper = (0 until bitmap.width).first { bitmap.getPixel(it, y) == WHITE }
        return (firstPaper - 1 downTo 0).takeWhile { bitmap.getPixel(it, y) == BORDER }.count()
    }

    private fun runRight(bitmap: Bitmap, y: Int): Int {
        val lastPaper = (bitmap.width - 1 downTo 0).first { bitmap.getPixel(it, y) == WHITE }
        return (lastPaper + 1 until bitmap.width).takeWhile { bitmap.getPixel(it, y) == BORDER }.count()
    }

    private companion object {
        val SCALES = listOf(0.25f, 0.47f, 1f, 4f)
        val FRACTIONS = listOf(0f, 0.25f, 0.5f, 0.75f)
        const val SURFACE_W = 300
        const val SURFACE_H = 340
        const val BORDER = 0xFFDDDDDD.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
        const val TRANSPARENT = 0x00000000
    }
}
