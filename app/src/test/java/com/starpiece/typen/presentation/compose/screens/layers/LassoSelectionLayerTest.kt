package com.starpiece.typen.presentation.compose.screens.layers

import com.starpiece.typen.document.Emu
import android.graphics.Canvas
import android.graphics.RectF
import androidx.compose.ui.unit.Density
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.application.viewmodel.element.BundleMovePreview
import com.starpiece.typen.application.viewmodel.element.BundleSelection
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.core.rendering.ImageRenderer
import com.starpiece.typen.core.rendering.RenderMediaContext
import com.starpiece.typen.core.rendering.ShapeRenderer
import com.starpiece.typen.core.rendering.StrokeRenderer
import com.starpiece.typen.core.rendering.testing.RenderingFixtures
import com.starpiece.typen.core.testing.BaseTest
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.Px
import com.starpiece.typen.document.Pt

/**
 * 올가미 표시 층의 순수 부분 — 표시 대상 선택([bundleDisplay] — 이동 중에는 변위와 무관한 값), 이동 중 문서 합성 제외 집합
 * ([movingBundleIds]), 이동 레이어 값([bundleLayerTranslationPx]), 끄는 동안 본체 그리기 순서([drawBundleBodies] — 자르지 않음)와
 * 멈춘 묶음의 페이지 밖 획 몫([drawOffPageStrokeBodies] — 페이지 사각형 밖으로만 clip), 점선 규격의 화면 dp 고정([lassoDashChrome]).
 * Robolectric 은 Compose Canvas 의 그리기 람다를 돌리지 않으므로 층의 그리기 결선(끄는 프레임마다 다시 기록되지 않는지 포함)은 이
 * 함수들과 실기기 · 프레임 측정으로 본다.
 *
 * 오라클은 손으로 계산한 리터럴이다(`RectF` 를 쓰므로 Robolectric). 페이지 밖 몫 leg 의 페이지는 (0, 0)-(1,270,000, 2,540,000) EMU 를
 * dpi 72 로 바꾼 (0, 0)-(100, 200) px 이다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class LassoSelectionLayerTest : BaseTest() {

    private val pageId = PageId("p")
    private val stroke = RenderingFixtures.buildStrokeOverlay(zOrder = 2)
    private val shape = RenderingFixtures.buildShapeOverlay(zOrder = 1)
    private val image = RenderingFixtures.buildImageOverlay(zOrder = 3)

    private fun document(overlays: List<com.starpiece.typen.document.model.PageElement>): Document {
        val base = Document.createEmpty().pages.first() as PermanentPage
        val page = PermanentPage(
            id = pageId,
            pageSettings = PageSettings(PageSize.A5, PageMargins(Emu(0L), Emu(0L), Emu(0L), Emu(0L))),
            overlays = overlays,
            flow = base.flow,
            ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf<Page>(page), metadata = null)
    }

    @Test
    fun `display picks the selected elements in composition order when not moving`() {
        val doc = document(listOf(stroke, shape, image))

        val display = bundleDisplay(doc, BundleSelection(pageId, listOf(image.id, stroke.id)), movePreview = null)

        assertThat(display).isEqualTo(BundleDisplay(pageId, listOf(stroke, image), moving = false))
    }

    @Test
    fun `display while moving is the grabbed elements on the source page whatever the offset or owner`() {
        val doc = document(listOf(stroke))
        val grabbed = listOf(stroke)
        val selection = BundleSelection(pageId, listOf(stroke.id))

        val early = bundleDisplay(doc, selection, BundleMovePreview(pageId, pageId, grabbed, PointEMU(Emu(1_000L), Emu(0L))))
        val switched = bundleDisplay(doc, selection, BundleMovePreview(pageId, PageId("q"), grabbed, PointEMU(Emu(5_000L), Emu(-90_000L))))

        // 변위 · 소유 페이지가 달라도 같은 값 — 끄는 프레임마다 층을 다시 구성하지 않는다(변위는 레이어 이동 값이 맡는다).
        assertThat(early).isEqualTo(BundleDisplay(pageId, grabbed, moving = true))
        assertThat(switched).isEqualTo(early)
    }

    @Test
    fun `display is null without a selection or when the selected elements are gone`() {
        val doc = document(listOf(stroke))

        assertThat(bundleDisplay(doc, null, null)).isNull()
        assertThat(bundleDisplay(doc, BundleSelection(pageId, listOf(ElementId("gone"))), null)).isNull()
    }

    @Test
    fun `document composite skips the bundle ids only while the move preview exists`() {
        val selection = BundleSelection(pageId, listOf(stroke.id, shape.id))

        assertThat(movingBundleIds(selection, movePreview = null)).isEmpty()
        assertThat(movingBundleIds(selection, BundleMovePreview(pageId, pageId, listOf(stroke, shape), PointEMU(Emu(0L), Emu(0L)))))
            .containsExactly(stroke.id, shape.id)
        assertThat(movingBundleIds(null, BundleMovePreview(pageId, pageId, listOf(stroke), PointEMU(Emu(0L), Emu(0L))))).isEmpty()
    }

    @Test
    fun `moving bodies are drawn at the given origin in order with each renderer and are not clipped here`() {
        val canvas = mockk<Canvas>(relaxed = true)
        val strokeRenderer = mockk<StrokeRenderer>(relaxed = true)
        val shapeRenderer = mockk<ShapeRenderer>(relaxed = true)
        val imageRenderer = mockk<ImageRenderer>(relaxed = true)
        val media = mockk<RenderMediaContext>(relaxed = true)
        val elements = listOf(shape, stroke, image)

        drawBundleBodies(canvas, elements, PointPx(Px(30f), Px(40f)), strokeRenderer, shapeRenderer, imageRenderer, media)

        verifyOrder {
            canvas.translate(30f, 40f)
            shapeRenderer.render(canvas, shape, media, Pt(0f))
            strokeRenderer.render(canvas, stroke, media)
            imageRenderer.render(canvas, image, media)
            canvas.restoreToCount(any())
        }
        verify(exactly = 0) { canvas.clipRect(any<RectF>()) }
    }

    @Test
    fun `resting bundle draws only its off page strokes clipped to outside the page`() {
        val canvas = mockk<Canvas>(relaxed = true)
        val strokeRenderer = mockk<StrokeRenderer>(relaxed = true)
        val media = mockk<RenderMediaContext>(relaxed = true)
        // 오른쪽 변 1,270,000 을 넘는 획 · 페이지 안 획 · 도형 · 이미지(둘 다 (0, 0)-(1,000, 1,000)).
        val offStroke = RenderingFixtures.buildStrokeOverlay(zOrder = 4, bounds = RectEMU(Emu(1_200_000L), Emu(100_000L), Emu(1_400_000L), Emu(200_000L)))
        val inStroke = RenderingFixtures.buildStrokeOverlay(zOrder = 5, bounds = RectEMU(Emu(100_000L), Emu(100_000L), Emu(200_000L), Emu(200_000L)))

        drawOffPageStrokeBodies(
            canvas, listOf(shape, inStroke, offStroke, image), PointPx(Px(30f), Px(40f)), RectEMU(Emu(0L), Emu(0L), Emu(1_270_000L), Emu(2_540_000L)), 72f,
            strokeRenderer, media
        )

        verifyOrder {
            canvas.save()
            canvas.translate(30f, 40f)
            canvas.clipOutRect(RectF(0f, 0f, 100f, 200f))
            strokeRenderer.render(canvas, offStroke, media)
            canvas.restoreToCount(any())
        }
        verify(exactly = 0) { strokeRenderer.render(canvas, inStroke, any()) }
        verify(exactly = 0) { canvas.clipRect(any<RectF>()) }
    }

    @Test
    fun `resting bundle draws strokes whose ink crosses any page side`() {
        val canvas = mockk<Canvas>(relaxed = true)
        val strokeRenderer = mockk<StrokeRenderer>(relaxed = true)
        val media = mockk<RenderMediaContext>(relaxed = true)
        // 페이지 (0, 0)-(1,270,000, 2,540,000). 점 범위가 왼쪽 · 위 · 아래 변을 넘는 획과, 점 범위는 안이나 잉크(1 pt 펜 — 반폭만
        // 0.5 pt = 6,350)가 오른쪽 변 1,270,000 을 넘는 획(점 범위 오른쪽 1,265,000).
        val crossings = listOf(
            RenderingFixtures.buildStrokeOverlay(zOrder = 1, bounds = RectEMU(Emu(-100_000L), Emu(100_000L), Emu(100_000L), Emu(200_000L))),
            RenderingFixtures.buildStrokeOverlay(zOrder = 2, bounds = RectEMU(Emu(100_000L), Emu(-100_000L), Emu(200_000L), Emu(100_000L))),
            RenderingFixtures.buildStrokeOverlay(zOrder = 3, bounds = RectEMU(Emu(100_000L), Emu(2_500_000L), Emu(200_000L), Emu(2_600_000L))),
            RenderingFixtures.buildStrokeOverlay(zOrder = 4, bounds = RectEMU(Emu(1_000_000L), Emu(100_000L), Emu(1_265_000L), Emu(200_000L)))
        )

        drawOffPageStrokeBodies(
            canvas, crossings, PointPx(Px(0f), Px(0f)), RectEMU(Emu(0L), Emu(0L), Emu(1_270_000L), Emu(2_540_000L)), 72f, strokeRenderer, media
        )

        crossings.forEach { stroke -> verify(exactly = 1) { strokeRenderer.render(canvas, stroke, media) } }
    }

    @Test
    fun `resting bundle with every stroke inside the page leaves the canvas untouched`() {
        val canvas = mockk<Canvas>(relaxed = true)
        val strokeRenderer = mockk<StrokeRenderer>(relaxed = true)
        val inStroke = RenderingFixtures.buildStrokeOverlay(zOrder = 5, bounds = RectEMU(Emu(100_000L), Emu(100_000L), Emu(200_000L), Emu(200_000L)))

        drawOffPageStrokeBodies(
            canvas, listOf(shape, inStroke, image), PointPx(Px(30f), Px(40f)), RectEMU(Emu(0L), Emu(0L), Emu(1_270_000L), Emu(2_540_000L)), 72f,
            strokeRenderer, mockk(relaxed = true)
        )

        verify(exactly = 0) { canvas.save() }
        verify(exactly = 0) { strokeRenderer.render(any(), any(), any()) }
    }

    @Test
    fun `layer translation on the same page is the offset in content px`() {
        // 914 400 EMU = 1 inch = 160 px @ 160 dpi.
        val origin = PointPx(Px(37.5f), Px(100f))

        val t = bundleLayerTranslationPx(PointEMU(Emu(914_400L), Emu(0L)), ownerOrigin = origin, sourceOrigin = origin, dpi = 160f)

        assertThat(t.x.value).isWithin(0.01f).of(160f)
        assertThat(t.y.value).isWithin(0.01f).of(0f)
        val zero = bundleLayerTranslationPx(PointEMU(Emu(0L), Emu(0L)), origin, origin, 160f)
        assertThat(zero.x.value).isWithin(0.01f).of(0f)
        assertThat(zero.y.value).isWithin(0.01f).of(0f)
    }

    @Test
    fun `layer translation after a page switch puts the bundle half an inch below the new page top`() {
        // 원천 1 쪽 원점 (20, 0) · 소유 2 쪽 원점 (20, 1 600) — 1 쪽 높이 1 600 px = 9 144 000 EMU @ 160 dpi. 변위는 원점 차
        // −9 144 000 에 0.5 inch(457 200) 아래를 더한 −8 686 800 → 2 쪽 원점 + (−1 520 px) = y 80 → 레이어 이동 (0, 80).
        val t = bundleLayerTranslationPx(
            PointEMU(Emu(0L), Emu(-8_686_800L)), ownerOrigin = PointPx(Px(20f), Px(1_600f)), sourceOrigin = PointPx(Px(20f), Px(0f)), dpi = 160f
        )

        assertThat(t.x.value).isWithin(0.01f).of(0f)
        assertThat(t.y.value).isWithin(0.01f).of(80f)
    }

    @Test
    fun `dash chrome stays fixed in screen dp across zoom`() {
        // density 2 → 1.5 dp = 3 px, 6 dp = 12 px, 4 dp = 8 px; 배율 2 로 역보정 → 1.5 · 6 · 4 content px.
        assertThat(lassoDashChrome(Density(2f), scale = 2f)).isEqualTo(LassoDashChrome(Px(1.5f), Px(6f), Px(4f)))
        // 배율 1 → 3 · 12 · 8.
        assertThat(lassoDashChrome(Density(2f), scale = 1f)).isEqualTo(LassoDashChrome(Px(3f), Px(12f), Px(8f)))
    }
}
