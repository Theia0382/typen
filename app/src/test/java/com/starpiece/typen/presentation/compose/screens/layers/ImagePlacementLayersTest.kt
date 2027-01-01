package com.starpiece.typen.presentation.compose.screens.layers

import com.starpiece.typen.document.Emu
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Px
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.StackingTier
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.viewport.TransformState
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.viewport.RectPx
import com.starpiece.typen.core.rendering.ImageRenderer
import com.starpiece.typen.core.rendering.RenderMediaContext
import com.starpiece.typen.core.rendering.RenderTarget
import com.starpiece.typen.core.rendering.ViewportManagerImpl
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.RectEMU
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.model.domain.testing.TestBodies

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
            RectPx(Px(0f), Px(0f), Px(720f), Px(720f)),
            RectPx(Px(180f), Px(720f + 4.251969f), Px(540f), Px(1_440f + 4.251969f))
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
        val ghost = image(RectEMU(Emu(1_270_000L), Emu(2_540_000L), Emu(2_540_000L), Emu(3_810_000L)))

        drawPlacementGhost(canvas, ghost, PointPx(Px(180f), Px(720f)), mediaContext, renderer)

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
        val ghost = image(RectEMU(Emu(0L), Emu(0L), Emu(12_700L), Emu(12_700L)))

        drawPlacementGhost(canvas, null, PointPx(Px(0f), Px(0f)), mediaContext, renderer)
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
                pageSize = PageSize(widthEmu = Emu(widthEmu), heightEmu = Emu(9_144_000L)),
                margins = PageMargins(top = Emu(914_400L), right = Emu(914_400L), bottom = Emu(914_400L), left = Emu(914_400L))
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
