package com.starpiece.docunote.presentation.compose.screens.layers

import android.graphics.Canvas
import android.graphics.Paint
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.RectPx
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * D9=C — element 종류별 되돌림 강조 형상의 recording Canvas 가드(seam 단계).
 *
 * 실 [buildRevealDrawItems] → [drawRevealHighlightContent] 를 `mockk<Canvas>(relaxed = true)` 로
 * 직접 구동한다(replica 아님 — 선례 [ElementLayerOwnerPageTopRenderTest]). `Paint` 는 mock 이 아니라
 * 실 인스턴스를 쓰고(Robolectric shadow), 각 leg 이 단일 항 입력이라 draw 호출도 정확히 1 회이므로
 * 호출 직후 read-back 한 필드값이 그 호출이 설정한 값과 항상 같다.
 *
 * 본 단계는 [revealBandShapes] 가 모든 element 를 [RevealBandShape.Rect] 로만 분류하는 현행
 * 거동(결함 ② 수리 이후 강조 표시와 동치)을 봉인한다 — element 종류별 leg(L-S0~L-S3)은
 * [revealBandShapes] 가 종류별로 분류하도록 바뀐 뒤 추가된다.
 *
 * dpi 는 72f 로 고정한다 — [CoordinateSystem.emuToPixel] 이 `emu / 12,700` 이 되어 기대값이
 * 손계산 리터럴로 닫힌다. `positionCalculator` 는 그 dpi 로 직접 계산하는 fake
 * ([FixedDpiPositionCalculator]).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class RevealBandGeometryRenderTest : BaseTest() {

    private val dpi = 72f
    private val mediaContext = RenderMediaContext(target = RenderTarget.Screen, dpi = dpi)
    private val positionCalculator = FixedDpiPositionCalculator(dpi)

    private val pageId = PageId.generate()
    private val ownerTopPx = 500f
    private val page = PermanentPage(
        id = pageId,
        pageSettings = pageSettings(),
        overlays = emptyList(),
        flow = TextFlow(listOf(paragraph("Body"))),
        ephemeralPageIds = emptyList()
    )
    private val pageViewports = listOf(PageViewport(page, ownerTopPx))

    /** 피크 alpha 0x4C(=76) — factor 스케일이 손계산으로 닫히도록 alpha 를 고정한 리터럴. */
    private val peakArgb = 0x4C112233

    private fun pageSettings(): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = 10_000_000L, heightEmu = 100_000_000L),
        margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
    )

    private fun paragraph(text: String): Paragraph = Paragraph(
        id = ParagraphId.generate(),
        format = ParagraphFormat(),
        runs = listOf(Run(id = RunId.generate(), text = text, format = TextFormat()))
    )

    @Test
    fun `L-S4 Rect band 는 drawRect 로 그려지고 좌표는 손계산 리터럴과 일치`() {
        val rect = RectEMU(left = 0L, top = 0L, right = 127_000L, bottom = 254_000L)
        val band = RevealHighlightBand(pageId, listOf(RevealBandShape.Rect(rect)))
        val items = buildRevealDrawItems(listOf(band), pageViewports, positionCalculator, dpi)

        val canvas = mockk<Canvas>(relaxed = true)
        drawRevealHighlightContent(
            canvas = canvas,
            items = items,
            factor = 1f,
            peakArgb = peakArgb,
            paint = Paint(),
            shapeRenderer = null,
            mediaContext = mediaContext
        )

        // dpi 72 → emu / 12,700. rect = (0,0,127_000,254_000) → (0,0,10,20)px, ownerTopPx 가산.
        verify(exactly = 1) {
            canvas.drawRect(0f, 0f + ownerTopPx, 10f, 20f + ownerTopPx, any())
        }
        verify(exactly = 0) { canvas.drawPath(any(), any()) }
    }

    @Test
    fun `L-S5 factor 가 0 이면 아무것도 그리지 않고, 0 초과면 alpha 가 factor 로 스케일된다`() {
        val rect = RectEMU(left = 0L, top = 0L, right = 127_000L, bottom = 254_000L)
        val band = RevealHighlightBand(pageId, listOf(RevealBandShape.Rect(rect)))
        val items = buildRevealDrawItems(listOf(band), pageViewports, positionCalculator, dpi)

        val zeroCanvas = mockk<Canvas>(relaxed = true)
        drawRevealHighlightContent(zeroCanvas, items, factor = 0f, peakArgb, Paint(), null, mediaContext)
        verify(exactly = 0) { zeroCanvas.drawRect(any(), any(), any(), any(), any()) }
        verify(exactly = 0) { zeroCanvas.drawPath(any(), any()) }

        val paint = Paint()
        val canvas = mockk<Canvas>(relaxed = true)
        drawRevealHighlightContent(canvas, items, factor = 0.5f, peakArgb, paint, null, mediaContext)
        // peakArgb 알파 0x4C(76) × 0.5 = 38.0 → toInt() = 38 (절사, 반올림 아님).
        assertThat(paint.alpha).isEqualTo(38)
    }
}

/**
 * dpi 를 그대로 갖는 [PositionCalculator] fake — [CoordinateSystem.emuToPixel] 로 직접 계산한다
 * (`PositionCalculatorImpl` 의 `densityToDpi` 역산 없이 dpi=72 리터럴을 그대로 쓴다).
 */
private class FixedDpiPositionCalculator(private val dpi: Float) : PositionCalculator {
    override fun getDPI(): Float = dpi

    override fun documentToScreenPixel(emuX: Long, emuY: Long): PointPx = PointPx(
        x = CoordinateSystem.emuToPixel(emuX, dpi),
        y = CoordinateSystem.emuToPixel(emuY, dpi)
    )

    override fun documentToScreenRect(rect: RectEMU): RectPx = RectPx(
        left = CoordinateSystem.emuToPixel(rect.left, dpi),
        top = CoordinateSystem.emuToPixel(rect.top, dpi),
        right = CoordinateSystem.emuToPixel(rect.right, dpi),
        bottom = CoordinateSystem.emuToPixel(rect.bottom, dpi)
    )
}
