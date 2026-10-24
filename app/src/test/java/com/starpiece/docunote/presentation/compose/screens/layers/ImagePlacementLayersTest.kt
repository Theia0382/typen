package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.StackingTier
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.RectPx
import com.starpiece.docunote.presentation.rendering.ImageRenderer
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.Test
import com.starpiece.docunote.testMedia
import com.starpiece.docunote.testImage
import com.starpiece.docunote.TestBodies

/**
 * 이미지 배치 모드의 시각 레이어 — dim 구멍 산출([visiblePageRectsContentPx])과 고스트 그리기 본문([drawPlacementGhost]).
 *
 * 픽셀 결과(반투명 · dim 농도 · 가림)는 실기기가 1차 근거다 — Robolectric 은 Canvas draw 람다를 실행하지 않으므로
 * 여기서는 draw 람다 밖으로 뗀 산출과 캔버스 호출만 잰다.
 *
 * # dim 구멍 fixture
 *
 * 폭이 다른 두 페이지 — 첫 페이지 254 × 254 mm, 둘째 페이지 127 × 254 mm. dpi 72 에서 1 px = 12,700 EMU
 * 정확이라 첫 페이지는 720 × 720 px, 둘째 페이지는 360 × 720 px 다. 편집 화면은 각 페이지를 문서 최대 폭(720 px)
 * 중심축에 가로 중앙 정렬하므로 둘째 페이지 원점 X 는 (720 − 360) / 2 = 180, Y 는 첫 페이지 높이 720 + 페이지 사이
 * 간격 1.5mm(54,000 EMU × 72 / 914,400 = 4.251969 px) 이다. 가시
 * 페이지는 실 [ViewportManagerImpl.getPageViewports](편집 캔버스와 같은 호출)로 얻는다 — 원점을 손으로 넣으면
 * 가로 중앙 정렬을 재지 못한다.
 *
 * 두 페이지 모두 여백이 25.4 mm(72 px)다 — 구멍은 본문 영역이 아니라 페이지 사각형 전체다(여백에도 이미지를 놓을 수
 * 있어 dim 하지 않는다). 여백이 0 이면 두 사각형이 같아 이 차이를 가르지 못한다.
 */
class ImagePlacementLayersTest : BaseTest() {

    private val dpi = 72f

    // ========================================================================
    // dim 구멍
    // ========================================================================

    @Test
    fun `dim 구멍 - 폭이 다른 페이지는 가로 중앙 정렬된 자기 페이지 사각형 전체로 뚫린다(여백 포함)`() {
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page(widthEmu = 9_144_000L), page(widthEmu = 4_572_000L)),
            metadata = null
        )
        val viewportPages = ViewportManagerImpl(PageFlowAxis.VERTICAL).getPageViewports(
            document = document,
            transformState = TransformState.IDENTITY,
            viewportSize = IntSize(2_000, 3_000),
            dpi = dpi
        )

        assertThat(visiblePageRectsContentPx(viewportPages, dpi)).containsExactly(
            RectPx(0f, 0f, 720f, 720f),
            RectPx(180f, 720f + 4.251969f, 540f, 1_440f + 4.251969f)
        ).inOrder()
    }

    // ========================================================================
    // 고스트 그리기
    // ========================================================================

    @Test
    fun `고스트 - 페이지 원점으로 옮기고 고스트 사각형 범위의 반투명 레이어 안에서 이미지를 그린다`() {
        val canvas = mockk<android.graphics.Canvas>(relaxed = true)
        every { canvas.save() } returns 7
        val renderer = mockk<ImageRenderer>(relaxed = true)
        val mediaContext = RenderMediaContext(target = RenderTarget.Screen, dpi = dpi, bodies = TestBodies.store)
        // page-local (1,270,000, 2,540,000)-(2,540,000, 3,810,000) EMU = (100, 200)-(200, 300) px
        val ghost = image(RectEMU(1_270_000L, 2_540_000L, 2_540_000L, 3_810_000L))

        drawPlacementGhost(canvas, ghost, PointPx(180f, 720f), mediaContext, renderer)

        verifyOrder {
            canvas.save()
            canvas.translate(180f, 720f)
            canvas.saveLayerAlpha(100f, 200f, 200f, 300f, 128)
            renderer.render(canvas, ghost, mediaContext)
            canvas.restoreToCount(7)
        }
    }

    @Test
    fun `고스트 - 고스트나 페이지 원점이 없으면 아무것도 그리지 않는다`() {
        val canvas = mockk<android.graphics.Canvas>(relaxed = true)
        val renderer = mockk<ImageRenderer>(relaxed = true)
        val mediaContext = RenderMediaContext(target = RenderTarget.Screen, dpi = dpi, bodies = TestBodies.store)
        val ghost = image(RectEMU(0L, 0L, 12_700L, 12_700L))

        drawPlacementGhost(canvas, null, PointPx(0f, 0f), mediaContext, renderer)
        drawPlacementGhost(canvas, ghost, null, mediaContext, renderer)

        verify(exactly = 0) { canvas.save() }
        verify(exactly = 0) { renderer.render(any(), any(), any()) }
    }

    // ========================================================================
    // helpers
    // ========================================================================

    private fun page(widthEmu: Long): PermanentPage {
        val base = Document.createEmpty().pages.first() as PermanentPage
        return PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize(widthEmu = widthEmu, heightEmu = 9_144_000L),
                margins = PageMargins(top = 914_400L, right = 914_400L, bottom = 914_400L, left = 914_400L)
            ),
            overlays = emptyList(),
            flow = base.flow,
            ephemeralPageIds = emptyList()
        )
    }

    private fun image(bounds: RectEMU) = testImage(
        id = ElementId.generate(),
        bounds = bounds,
        zOrder = StackingTier.GRAPHICS.zOrder,
        media = testMedia("media/img-ghost.png"),
        mimeType = "image/png"
    )
}
