package com.starpiece.docunote.presentation.image.rendering

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.LineDash
import com.starpiece.docunote.domain.shape.model.LineStyle
import com.starpiece.docunote.presentation.image.cache.ImageBitmapCache
import com.starpiece.docunote.presentation.image.cache.ScreenOriginal
import com.starpiece.docunote.presentation.rendering.ColorSpaceHint
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.starpiece.docunote.testMedia
import com.starpiece.docunote.testImage
import com.starpiece.docunote.TestBodies

/**
 * [ImageRendererImpl] 사용자 테두리 렌더링 단위 테스트.
 *
 * 테스트 범위:
 * - border 상이 2-element 연속 render 시 풀링 borderPaint 의 per-call 전 필드 재설정
 *   (element 간 속성 누수 0 — draw 호출 시점 Paint 필드 capture 로 관측)
 * - 테두리 rect == bitmap dst rect (stroke 중심 정렬 — inset/expand 0, 독립 리터럴
 *   1 inch @ 160dpi => RectF(0, 0, 160, 160))
 * - border null([ImageStyle.DEFAULT]) 이미지에는 테두리 drawRect 미발생
 * - placeholder 경로(bitmap null)에는 border 미적용 — 테두리 drawRect 가
 *   `bitmap != null` 분기 내부에만 존재
 *
 * Canvas 는 MockK record 로 관측한다 — 풀링 Paint / RectF 는 호출 간 변이되므로 draw
 * 호출 "시점"의 필드 값을 snapshot 으로 capture 한다 (참조 비교 금지).
 */
@RunWith(RobolectricTestRunner::class)
class ImageRendererImplBorderTest : BaseTest() {

    /** draw 호출 시점의 Paint / RectF 필드 snapshot (풀링 인스턴스 변이 대비 — 값 복사). */
    private data class PaintSnapshot(
        val color: Int,
        val strokeWidth: Float,
        val pathEffectPresent: Boolean,
        val style: Paint.Style,
        val rect: RectF
    )

    private val screenDpi = 160f

    /** strokeWidth float 비교 허용 오차. */
    private val tolerance = 1e-4f

    private val redDashBorder = LineStyle(
        color = 0xFFFF0000.toInt(),
        width = 2f,
        dashPattern = LineDash.DASH
    )

    private val blueSolidBorder = LineStyle(
        color = 0xFF0000FF.toInt(),
        width = 1f,
        dashPattern = LineDash.SOLID
    )

    private fun imageElement(id: String, border: LineStyle?): ImageElement = testImage(
        id = ElementId(id),
        bounds = RectEMU(left = 0L, top = 0L, right = 914_400L, bottom = 914_400L),
        zOrder = 0,
        media = testMedia("media/img-$id.png"),
        mimeType = "image/png",
        style = ImageStyle(border = border)
    )

    private fun mediaContext() = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = screenDpi,
        dirtyRect = null,
        reservedColor = ColorSpaceHint.SRGB,
        bodies = TestBodies.store
    )

    /** drawRect 호출 시점 Paint snapshot 을 기록하는 relaxed Canvas mock. */
    private fun recordingCanvas(snapshots: MutableList<PaintSnapshot>): Canvas {
        val canvas = mockk<Canvas>(relaxed = true)
        every { canvas.drawRect(any<RectF>(), any()) } answers {
            val rect = firstArg<RectF>()
            val paint = secondArg<Paint>()
            snapshots += PaintSnapshot(
                color = paint.color,
                strokeWidth = paint.strokeWidth,
                pathEffectPresent = paint.pathEffect != null,
                style = paint.style,
                // dstRect 는 풀링 인스턴스 — 호출 시점 값 복사 필수 (참조 보관 금지).
                rect = RectF(rect)
            )
        }
        return canvas
    }

    private fun rendererWithBitmap(bitmap: Bitmap?): ImageRendererImpl {
        val cache = mockk<ImageBitmapCache>()
        every { cache.get(any(), any()) } returns bitmap
        every { cache.screenOriginal(any(), any(), any()) } returns (bitmap?.let { ScreenOriginal.Ready(it) } ?: ScreenOriginal.Undecodable)
        return ImageRendererImpl(imageBitmapCache = cache, dpi = screenDpi)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 풀링 borderPaint — element 간 속성 누수 0
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `IRB-1 — border 상이 2-element 연속 render 시 각 drawRect 가 자신의 스타일을 사용한다`() {
        val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        val renderer = rendererWithBitmap(bitmap)
        val snapshots = mutableListOf<PaintSnapshot>()
        val canvas = recordingCanvas(snapshots)

        renderer.render(canvas, imageElement("a", border = redDashBorder), mediaContext())
        renderer.render(canvas, imageElement("b", border = blueSolidBorder), mediaContext())

        assertThat(snapshots).hasSize(2)

        // 첫 번째 element — RED / 2pt @ 160dpi => 4.444444px (독립 리터럴) / DASH pathEffect.
        val first = snapshots[0]
        assertThat(first.color).isEqualTo(0xFFFF0000.toInt())
        assertThat(first.strokeWidth).isWithin(tolerance).of(4.444444f)
        assertThat(first.pathEffectPresent).isTrue()
        assertThat(first.style).isEqualTo(Paint.Style.STROKE)

        // 두 번째 element — BLUE / 1pt @ 160dpi => 2.222222px / SOLID (이전 DASH 누수 0).
        val second = snapshots[1]
        assertThat(second.color).isEqualTo(0xFF0000FF.toInt())
        assertThat(second.strokeWidth).isWithin(tolerance).of(2.222222f)
        assertThat(second.pathEffectPresent).isFalse()
        assertThat(second.style).isEqualTo(Paint.Style.STROKE)

        // 테두리 rect == bitmap dst rect — stroke 중심 정렬 (inset/expand 0).
        // 독립 리터럴: bounds 1 inch (914,400 EMU) @ 160dpi => RectF(0, 0, 160, 160).
        val expectedRect = RectF(0f, 0f, 160f, 160f)
        assertThat(first.rect).isEqualTo(expectedRect)
        assertThat(second.rect).isEqualTo(expectedRect)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // border null — 테두리 미렌더
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `IRB-2 — border null 이미지는 drawBitmap 만 발생하고 drawRect 는 발생하지 않는다`() {
        val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        val renderer = rendererWithBitmap(bitmap)
        val snapshots = mutableListOf<PaintSnapshot>()
        val canvas = recordingCanvas(snapshots)

        renderer.render(canvas, imageElement("a", border = null), mediaContext())

        verify(exactly = 1) { canvas.drawBitmap(eq(bitmap), isNull(), any<RectF>(), any()) }
        assertThat(snapshots).isEmpty()
    }

    // ─────────────────────────────────────────────────────────────────────────
    // placeholder 경로 — border 미적용 (bitmap != null 분기 내부 한정)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `IRB-3 — bitmap null placeholder 경로에서는 border 가 설정되어 있어도 적용되지 않는다`() {
        val renderer = rendererWithBitmap(bitmap = null)
        val snapshots = mutableListOf<PaintSnapshot>()
        val canvas = recordingCanvas(snapshots)

        renderer.render(canvas, imageElement("a", border = redDashBorder), mediaContext())

        // placeholder 자체 시각(회색 배경 FILL + 회색 STROKE)만 발생 — border 색/STROKE 두께의
        // drawRect 가 없어야 한다 (오류 진단 시각과 스타일 비결합).
        assertThat(snapshots).isNotEmpty()
        snapshots.forEach { snapshot ->
            assertThat(snapshot.color).isNotEqualTo(redDashBorder.color)
            assertThat(snapshot.pathEffectPresent).isFalse()
        }
        verify(exactly = 0) { canvas.drawBitmap(any<Bitmap>(), any(), any<RectF>(), any()) }
    }
}
