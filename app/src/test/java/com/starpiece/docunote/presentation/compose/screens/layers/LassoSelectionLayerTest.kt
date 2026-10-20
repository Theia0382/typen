package com.starpiece.docunote.presentation.compose.screens.layers

import android.graphics.Canvas
import android.graphics.RectF
import androidx.compose.ui.unit.Density
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.element.BundleMovePreview
import com.starpiece.docunote.application.viewmodel.element.BundleSelection
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.translatedBy
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.presentation.rendering.ImageRenderer
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.ShapeRenderer
import com.starpiece.docunote.presentation.rendering.StrokeRenderer
import com.starpiece.docunote.presentation.rendering.fixtures.RenderingFixtures
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 올가미 표시 층의 순수 부분 — 표시 대상 선택([bundleDisplay]), 이동 중 문서 합성 제외 집합([movingBundleIds]), 이동 미리보기
 * 본체 그리기 순서와 페이지 자르기([drawBundleBodies]), 점선 규격의 화면 dp 고정([lassoDashChrome]). Robolectric 은 Compose
 * Canvas 의 그리기 람다를 돌리지 않으므로 층의 그리기 결선은 이 함수들과 실기기로 본다.
 *
 * 오라클은 손으로 계산한 리터럴이다. 페이지 clip 사각형 자체의 산출은 기존 `resolveOwnerPageClipPx` 소관이라 여기서는 넘긴 사각형으로
 * 자르는지만 본다(`RectF` 를 쓰므로 Robolectric).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class LassoSelectionLayerTest : BaseTest() {

    private val pageId = PageId("p")
    private val stroke = RenderingFixtures.buildStrokeOverlay(zOrder = 2)
    private val shape = RenderingFixtures.buildShapeOverlay(zOrder = 1)
    private val image = RenderingFixtures.buildImageOverlay(zOrder = 3)

    private fun document(overlays: List<com.starpiece.docunote.domain.document.model.PageElement>): Document {
        val base = Document.createEmpty().pages.first() as PermanentPage
        val page = PermanentPage(
            id = pageId,
            pageSettings = PageSettings(PageSize.A5, PageMargins(0L, 0L, 0L, 0L)),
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
    fun `display follows the move preview and its owner page while moving`() {
        val doc = document(listOf(stroke))
        val moved = stroke.translatedBy(1_000L, 0L)
        val other = PageId("q")

        val display = bundleDisplay(
            doc,
            BundleSelection(pageId, listOf(stroke.id)),
            BundleMovePreview(other, listOf(moved))
        )

        assertThat(display).isEqualTo(BundleDisplay(other, listOf(moved), moving = true))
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
        assertThat(movingBundleIds(selection, BundleMovePreview(pageId, listOf(stroke, shape))))
            .containsExactly(stroke.id, shape.id)
        assertThat(movingBundleIds(null, BundleMovePreview(pageId, listOf(stroke)))).isEmpty()
    }

    @Test
    fun `moving bodies are drawn at the owner origin clipped to the owner page in order with each renderer`() {
        val canvas = mockk<Canvas>(relaxed = true)
        val strokeRenderer = mockk<StrokeRenderer>(relaxed = true)
        val shapeRenderer = mockk<ShapeRenderer>(relaxed = true)
        val imageRenderer = mockk<ImageRenderer>(relaxed = true)
        val media = mockk<RenderMediaContext>(relaxed = true)
        val elements = listOf(shape, stroke, image)

        val clip = RectF(0f, 0f, 100f, 200f)
        drawBundleBodies(canvas, elements, PointPx(30f, 40f), clip, strokeRenderer, shapeRenderer, imageRenderer, media)

        verifyOrder {
            canvas.translate(30f, 40f)
            canvas.clipRect(clip)
            shapeRenderer.render(canvas, shape, media, 0f)
            strokeRenderer.render(canvas, stroke, media)
            imageRenderer.render(canvas, image, media)
            canvas.restoreToCount(any())
        }
    }

    @Test
    fun `without a page rect the moving bodies are not clipped`() {
        val canvas = mockk<Canvas>(relaxed = true)

        drawBundleBodies(
            canvas, listOf(stroke), PointPx(0f, 0f), null,
            mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true)
        )

        verify(exactly = 0) { canvas.clipRect(any<RectF>()) }
    }

    @Test
    fun `dash chrome stays fixed in screen dp across zoom`() {
        // density 2 → 1.5 dp = 3 px, 6 dp = 12 px, 4 dp = 8 px; 배율 2 로 역보정 → 1.5 · 6 · 4 content px.
        assertThat(lassoDashChrome(Density(2f), scale = 2f)).isEqualTo(LassoDashChrome(1.5f, 6f, 4f))
        // 배율 1 → 3 · 12 · 8.
        assertThat(lassoDashChrome(Density(2f), scale = 1f)).isEqualTo(LassoDashChrome(3f, 12f, 8f))
    }
}
