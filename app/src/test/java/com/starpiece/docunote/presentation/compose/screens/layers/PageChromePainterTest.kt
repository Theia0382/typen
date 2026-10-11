package com.starpiece.docunote.presentation.compose.screens.layers

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.layout.model.RectPx
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * [PageChromePainter] — 편집 화면 전용 페이지 그림자 · 테두리의 화소 결과와 [PageChromeStyle] 값.
 *
 * # 기하 (200 × 200 투명 Bitmap, 사각형 (10, 10) ~ (110, 150))
 *
 * - 그림자: (14, 14) ~ (114, 154) 채우기 — 안티에일리어싱이 없어 화소 중심이 안인 열 14 ~ 113 · 행 14 ~ 153.
 * - 테두리: 사각형을 선 두께 절반(0.5)만큼 넓힌 (9.5, 9.5) ~ (110.5, 150.5) 의 폭 1 외곽선 — 열 9 · 110, 행 9 · 150.
 *   페이지마다 그림자 다음 테두리를 그리므로 두 영역이 겹친 화소(예: (110, 50))는 테두리 색이다.
 * - 용지는 그리지 않는다 — 사각형 안 · 그림자 밖 (12, 12) 은 투명으로 남는다.
 *
 * 그 위에 편집 화면처럼 흰 용지(렌더 파이프라인의 용지 채우기와 같은 비안티에일리어싱 FILL, 열 10 ~ 109 · 행 10 ~ 149)를
 * 덮으면 테두리가 용지 바깥 열 · 행에 온전히 남는다.
 *
 * 페이지 두 장 leg 는 편집 화면 배치처럼 간격 없이 붙인다(위 (10, 10) ~ (110, 150), 아래 (10, 150) ~ (110, 290)).
 *
 * 실 Bitmap 화소를 읽으므로 `@GraphicsMode(NATIVE)` 다(LEGACY 는 화소를 증명하지 못한다).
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
    fun `시각 값은 그림자 4 content px · #CCCCCC, 테두리 1 content px · #DDDDDD 다`() {
        assertThat(PageChromeStyle.SHADOW_OFFSET_PX).isEqualTo(4f)
        assertThat(PageChromeStyle.BORDER_STROKE_WIDTH_PX).isEqualTo(1f)
        assertThat(PageChromeStyle.SHADOW_COLOR).isEqualTo(0xFFCCCCCC.toInt())
        assertThat(PageChromeStyle.BORDER_COLOR).isEqualTo(0xFFDDDDDD.toInt())
    }

    @Test
    fun `그림자는 오른쪽 아래로 밀린 채움, 테두리는 용지 바깥 1 px 외곽선이고 용지는 그리지 않는다`() {
        val (bitmap, canvas) = surface(200, 200)

        PageChromePainter().draw(canvas, listOf(PAGE))

        assertWithMessage("그림자 (112,152)").that(bitmap.getPixel(112, 152)).isEqualTo(SHADOW)
        assertWithMessage("왼쪽 테두리 (9,50)").that(bitmap.getPixel(9, 50)).isEqualTo(BORDER)
        assertWithMessage("오른쪽 테두리 — 그림자 위 (110,50)").that(bitmap.getPixel(110, 50)).isEqualTo(BORDER)
        assertWithMessage("위 테두리 (50,9)").that(bitmap.getPixel(50, 9)).isEqualTo(BORDER)
        assertWithMessage("사각형 안 · 그림자 밖 (12,12)").that(bitmap.getPixel(12, 12)).isEqualTo(TRANSPARENT)
    }

    @Test
    fun `흰 용지를 덮으면 테두리는 용지 바깥 열에 남고 그림자는 용지 오른쪽에 보인다`() {
        val (bitmap, canvas) = surface(200, 200)

        PageChromePainter().draw(canvas, listOf(PAGE))
        coverWithPaper(canvas, PAGE)

        assertWithMessage("용지 마지막 열 (109,50)").that(bitmap.getPixel(109, 50)).isEqualTo(WHITE)
        assertWithMessage("용지 바깥 테두리 열 (110,50)").that(bitmap.getPixel(110, 50)).isEqualTo(BORDER)
        assertWithMessage("용지 바깥 첫 열 왼쪽 (9,50)").that(bitmap.getPixel(9, 50)).isEqualTo(BORDER)
        assertWithMessage("그림자 (112,50)").that(bitmap.getPixel(112, 50)).isEqualTo(SHADOW)
    }

    @Test
    fun `붙어 있는 두 페이지 — 위 페이지 그림자는 아래 페이지 용지에 덮이고 오른쪽 바깥에만 남는다`() {
        val upper = PAGE
        val lower = RectPx(10f, 150f, 110f, 290f)
        val (bitmap, canvas) = surface(200, 320)

        PageChromePainter().draw(canvas, listOf(upper, lower))
        coverWithPaper(canvas, upper)
        coverWithPaper(canvas, lower)

        assertWithMessage("아래 페이지 용지 위 (50,152)").that(bitmap.getPixel(50, 152)).isEqualTo(WHITE)
        assertWithMessage("두 페이지 오른쪽 바깥 그림자 (112,152)").that(bitmap.getPixel(112, 152)).isEqualTo(SHADOW)
        assertWithMessage("아래 페이지 그림자 (112,292)").that(bitmap.getPixel(112, 292)).isEqualTo(SHADOW)
        assertWithMessage("아래 페이지 아래 테두리 (50,290)").that(bitmap.getPixel(50, 290)).isEqualTo(BORDER)
    }

    private fun surface(width: Int, height: Int): Pair<Bitmap, Canvas> {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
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
        canvas.drawRect(rect.left, rect.top, rect.right, rect.bottom, paper)
    }

    private companion object {
        val PAGE = RectPx(10f, 10f, 110f, 150f)
        const val SHADOW = 0xFFCCCCCC.toInt()
        const val BORDER = 0xFFDDDDDD.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
        const val TRANSPARENT = 0x00000000
    }
}
