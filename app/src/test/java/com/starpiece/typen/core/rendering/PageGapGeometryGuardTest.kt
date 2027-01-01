package com.starpiece.typen.core.rendering

import com.starpiece.typen.document.Emu
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.Px
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.viewport.RangePx
import com.starpiece.typen.viewport.TransformState
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * 편집 화면 페이지 사이 간격(1.5 mm = 54,000 EMU)의 기하 가드 — 원점 · 주축 누적 길이 · 간격 안 포인터의 소속.
 *
 * | 가드 | 대상 | 단언 |
 * |---|---|---|
 * | G1 | 원점 (상하 · 좌우) | 2 · 3 쪽 원점 주축 성분 = 앞 page 주축 길이 합 + 간격 1 · 2 개, 교차축 성분 0 |
 * | G2 | 주축 누적 길이 | `Σ 주축 길이 + 간격 × (n − 1)`, 1 쪽 문서는 간격 없음, 빈 문서 0 |
 * | G3 | 간격 안 소속 | 간격 위 절반 → 앞 page · 주축 변(높이)으로 clamp · 간격 표지, 아래 절반 → 뒤 page · 주축 0 ·
 *   간격 표지. page 안 점은 표지 없음, 문서 주축 범위 밖은 null. 큰 content 좌표에서도 간격 전체에 null 틈이 없다 |
 * | G4 | 최근접 · 뷰포트 앵커 | 간격 아래 절반의 점 · 화면 중앙은 뒤 page(마지막 page 아님) |
 *
 * 리터럴은 손 산출 독립값이다 — A4 세로 EMU `7,560,000 × 10,692,000` 을 dpi 160 에서 `EMU / 5,715` 로 환산하면
 * 폭 1322.8346 · 높이 1870.8661 px, 간격 1.5 mm = 54,000 EMU 는 `54,000 / 5,715` = 9.4488 px · 절반 4.7244 px 다
 * (구현 상수를 읽지 않는다).
 */
@RunWith(RobolectricTestRunner::class)
class PageGapGeometryGuardTest : BaseTest() {

    private val dpi = 160f

    // ============================================================
    // G1 — 원점
    // ============================================================

    @Test
    fun `G1 상하 배열 2 · 3 쪽 원점은 앞 page 높이 합에 간격 1 · 2 개를 더한 자리다`() {
        val document = a4Document(pageCount = 3)
        val manager = ViewportManagerImpl(PageFlowAxis.VERTICAL)

        val origins = document.pages.map { manager.pageOriginContentPx(document, it.id, dpi)!! }

        assertThat(origins[0].y).isEqualTo(Px(0f))
        assertThat(origins[1].y.value).isWithin(0.01f).of(1880.3150f) // 1870.8661 + 9.4488
        assertThat(origins[2].y.value).isWithin(0.01f).of(3760.6299f) // (1870.8661 + 9.4488) × 2
        origins.forEach { assertThat(it.x).isEqualTo(Px(0f)) }

        // 가시 page 가 나르는 원점도 같은 순회에서 나온다
        val viewports = manager.getPageViewportsInMainRange(document, RangePx(Px(0f), Px(10_000f)), dpi)
        assertThat(viewports.map { it.pageOriginContentPx }).isEqualTo(origins)
    }

    @Test
    fun `G1 좌우 배열 2 · 3 쪽 원점은 앞 page 폭 합에 간격 1 · 2 개를 더한 자리다`() {
        val document = a4Document(pageCount = 3)
        val manager = ViewportManagerImpl(PageFlowAxis.HORIZONTAL)

        val origins = document.pages.map { manager.pageOriginContentPx(document, it.id, dpi)!! }

        assertThat(origins[0].x).isEqualTo(Px(0f))
        assertThat(origins[1].x.value).isWithin(0.01f).of(1332.2835f) // 1322.8346 + 9.4488
        assertThat(origins[2].x.value).isWithin(0.01f).of(2664.5669f) // (1322.8346 + 9.4488) × 2
        origins.forEach { assertThat(it.y).isEqualTo(Px(0f)) }
    }

    // ============================================================
    // G2 — 주축 누적 길이
    // ============================================================

    @Test
    fun `G2 주축 누적 길이는 page 주축 길이 합에 이웃 page 사이 간격 수만큼 간격을 더한다`() {
        val three = a4Document(pageCount = 3)
        val vertical = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val horizontal = ViewportManagerImpl(PageFlowAxis.HORIZONTAL)

        assertThat(vertical.computeCumulativeContentHeightPx(three, dpi).value).isWithin(0.01f).of(5631.4961f) // 1870.8661 × 3 + 9.4488 × 2
        assertThat(vertical.computeCumulativeContentWidthPx(three, dpi).value).isWithin(0.01f).of(1322.8346f)
        assertThat(horizontal.computeCumulativeContentWidthPx(three, dpi).value).isWithin(0.01f).of(3987.4016f) // 1322.8346 × 3 + 9.4488 × 2
        assertThat(horizontal.computeCumulativeContentHeightPx(three, dpi).value).isWithin(0.01f).of(1870.8661f)

        val one = a4Document(pageCount = 1)
        assertThat(vertical.computeCumulativeContentHeightPx(one, dpi).value).isWithin(0.01f).of(1870.8661f)

        val empty = Document(id = DocumentId.generate(), pages = emptyList(), metadata = null)
        assertThat(vertical.computeCumulativeContentHeightPx(empty, dpi).value).isEqualTo(0f)
    }

    @Test
    fun `G2 마지막 page 주축 끝은 주축 누적 길이와 비트 단위로 같다`() {
        val document = a4Document(pageCount = 7)
        val manager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val lastOrigin = manager.pageOriginContentPx(document, document.pages.last().id, dpi)!!
        val lastHeight = manager.computeFitBoxPx(a4Document(pageCount = 1), dpi).height.value

        assertThat(lastOrigin.y + Px(lastHeight)).isEqualTo(Px(manager.computeCumulativeContentHeightPx(document, dpi).value))
    }

    // ============================================================
    // G3 — 간격 안 소속
    // ============================================================

    @Test
    fun `G3 간격 위 절반은 앞 page 아래 변, 아래 절반은 뒤 page 위 변으로 붙고 간격 표지가 선다`() {
        val document = a4Document(pageCount = 3)
        val manager = ViewportManagerImpl(PageFlowAxis.VERTICAL)

        // 1 쪽 아래 변 1870.8661, 간격 [1870.8661, 1880.3150), 중간점 1875.5906
        val upper = manager.screenPixelToPageLocalEMU(document, screenX = Px(500f), screenY = Px(1875.53f), dpi = dpi)!!
        assertThat(upper.pageId).isEqualTo(document.pages[0].id)
        assertThat(upper.inPageGap).isTrue()
        assertThat(upper.point.y).isEqualTo(Emu(10_692_000L)) // 높이 EMU — 아래 변으로 clamp

        val lower = manager.screenPixelToPageLocalEMU(document, screenX = Px(500f), screenY = Px(1875.65f), dpi = dpi)!!
        assertThat(lower.pageId).isEqualTo(document.pages[1].id)
        assertThat(lower.inPageGap).isTrue()
        assertThat(lower.point.y).isEqualTo(Emu(0L)) // 위 변으로 clamp

        val inside = manager.screenPixelToPageLocalEMU(document, screenX = Px(500f), screenY = Px(1000f), dpi = dpi)!!
        assertThat(inside.pageId).isEqualTo(document.pages[0].id)
        assertThat(inside.inPageGap).isFalse()

        val insideSecond = manager.screenPixelToPageLocalEMU(document, screenX = Px(500f), screenY = Px(1890f), dpi = dpi)!!
        assertThat(insideSecond.pageId).isEqualTo(document.pages[1].id)
        assertThat(insideSecond.inPageGap).isFalse()

        // 문서 주축 범위 [0, 5631.4961) 밖은 지금처럼 null
        assertThat(manager.screenPixelToPageLocalEMU(document, screenX = Px(500f), screenY = Px(-1f), dpi = dpi)).isNull()
        assertThat(manager.screenPixelToPageLocalEMU(document, screenX = Px(500f), screenY = Px(5632.5f), dpi = dpi)).isNull()
    }

    @Test
    fun `G3 좌우 배열의 간격도 중간점으로 나뉜다`() {
        val document = a4Document(pageCount = 2)
        val manager = ViewportManagerImpl(PageFlowAxis.HORIZONTAL)

        // 1 쪽 오른 변 1322.8346, 중간점 1327.5591
        val left = manager.screenPixelToPageLocalEMU(document, screenX = Px(1327.50f), screenY = Px(500f), dpi = dpi)!!
        assertThat(left.pageId).isEqualTo(document.pages[0].id)
        assertThat(left.inPageGap).isTrue()
        assertThat(left.point.x).isEqualTo(Emu(7_560_000L))

        val right = manager.screenPixelToPageLocalEMU(document, screenX = Px(1327.62f), screenY = Px(500f), dpi = dpi)!!
        assertThat(right.pageId).isEqualTo(document.pages[1].id)
        assertThat(right.inPageGap).isTrue()
        assertThat(right.point.x).isEqualTo(Emu(0L))
    }

    @Test
    fun `G3 큰 content 좌표의 간격도 null 틈 없이 앞 page 와 뒤 page 로만 나뉜다`() {
        val document = a4Document(pageCount = 20)
        val manager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val pageIds = document.pages.map { it.id }

        // 19 쪽 아래 변 = 1870.8661 × 19 + 9.4488 × 18 = 35716.5354, 20 쪽 원점 = 35725.9843, 중간점 35721.2598
        val upper = manager.screenPixelToPageLocalEMU(document, screenX = Px(500f), screenY = Px(35721.20f), dpi = dpi)!!
        assertThat(upper.pageId).isEqualTo(pageIds[18])
        val lower = manager.screenPixelToPageLocalEMU(document, screenX = Px(500f), screenY = Px(35721.32f), dpi = dpi)!!
        assertThat(lower.pageId).isEqualTo(pageIds[19])

        var y = 35716.0f
        while (y < 35726.5f) {
            val hit = manager.screenPixelToPageLocalEMU(document, screenX = Px(500f), screenY = Px(y), dpi = dpi)
            assertWithMessage("y=$y 에서 null 틈").that(hit).isNotNull()
            assertWithMessage("y=$y 의 소속").that(hit!!.pageId).isAnyOf(pageIds[18], pageIds[19])
            y += 0.01f
        }
    }

    // ============================================================
    // G4 — 최근접 · 뷰포트 앵커
    // ============================================================

    @Test
    fun `G4 간격 아래 절반의 최근접 해상은 뒤 page 다`() {
        val document = a4Document(pageCount = 3)
        val manager = ViewportManagerImpl(PageFlowAxis.VERTICAL)

        val hit = manager.screenPixelToNearestPageLocalEMU(document, screenX = Px(500f), screenY = Px(1875.65f), dpi = dpi)!!

        assertThat(hit.pageId).isEqualTo(document.pages[1].id)
        // 문서 밖 갈래는 지금처럼 끝 page
        val below = manager.screenPixelToNearestPageLocalEMU(document, screenX = Px(500f), screenY = Px(6000f), dpi = dpi)!!
        assertThat(below.pageId).isEqualTo(document.pages[2].id)
        assertThat(below.inPageGap).isFalse()
    }

    @Test
    fun `G4 화면 중앙이 간격 아래 절반이면 뷰포트 앵커는 뒤 page 를 담는다`() {
        val document = a4Document(pageCount = 3)
        val manager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        // viewport 1000 × 1000 의 중앙(500, 500) — 배율 1 에서 content = screen + offset
        val transform = TransformState(scale = 1f, offsetX = Px(0f), offsetY = Px(1375.65f)) // 중앙 content y = 1875.65

        val anchor = manager.captureViewportAnchor(document, transform, IntSize(1000, 1000), dpi)!!

        assertThat(anchor.pageId).isEqualTo(document.pages[1].id)
        assertThat(anchor.pageIndex).isEqualTo(1)
        assertThat(anchor.point.y).isEqualTo(Emu(0L))
    }

    private fun a4Document(pageCount: Int): Document {
        val pages = (1..pageCount).map {
            val run = Run(id = RunId.generate(), text = "", format = TextFormat())
            val paragraph = Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = listOf(run))
            PermanentPage(
                id = PageId.generate(),
                pageSettings = PageSettings(
                    pageSize = PageSize(widthEmu = Emu(7_560_000L), heightEmu = Emu(10_692_000L)),
                    margins = PageMargins.DEFAULT_40MM
                ),
                overlays = emptyList(),
                flow = TextFlow(paragraphs = listOf(paragraph)),
                ephemeralPageIds = emptyList()
            )
        }
        return Document(id = DocumentId.generate(), pages = pages, metadata = null)
    }
}
