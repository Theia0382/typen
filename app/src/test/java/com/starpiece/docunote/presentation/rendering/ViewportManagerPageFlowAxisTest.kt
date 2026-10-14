package com.starpiece.docunote.presentation.rendering

import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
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
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.PointEMU
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 페이지 배열 축(상하 · 좌우) 별 [ViewportManagerImpl] 의 배치 산출 — 원점 순회 · content 크기 ·
 * fit 상자 · 컬링 · 소속 판정 · 최근접 page 해상 · 원점 차 · 축 역할 clamp.
 *
 * 오라클 fixture 는 **dpi 254** 다 — 1mm = 10 px 이고 1 px = 3,600 EMU 라 page 치수 · 원점이 손으로
 * 유도한 정수 px 로 떨어진다(A4 세로 210×297mm = 2100×2970 px, A4 가로 2970×2100, A5 세로
 * 148×210mm = 1480×2100). 리터럴은 아래 KDoc 의 산식으로 손으로 유도한 값이며 테스트가 산식을
 * 코드로 다시 계산하지 않는다. viewport 는 2000×1500 px(pivot (1000, 750)).
 *
 * 상하 leg 는 상하 배치(원점 X = 최대 폭 중심축 정렬, Y = 높이 누적)의 값이다 — 같은 배치를
 * ViewportManager 계열 테스트가 함께 봉인한다.
 *
 * 환산 순서 leg 는 **dpi 280** 을 쓴다 — page px 가 정수가 아니어서(A4 세로 2314.9607 × 3274.0159,
 * A5 세로 1631.4961 × 2314.9607, B5 세로 1940.1576 × 2755.9055 px) "px 차를 구한 뒤 EMU 화" 와
 * "각자 EMU 화한 뒤 차" 가 1 EMU 갈린다. 그 leg 의 리터럴은 float32 산술(`emuToPixel` =
 * `emu · (dpi / 914400)`, `pixelToEMU` = `px · (914400 / dpi)` 를 버림, 원점 = 중심축 반-차 · page 순서
 * 누적)을 테스트 밖에서 따로 모사해 얻은 값이고, 순서를 바꾼 값을 함께 적어 둔다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class ViewportManagerPageFlowAxisTest : BaseTest() {

    private val dpi = 254f
    private val viewportSize = IntSize(width = 2000, height = 1500)

    private val vertical = ViewportManagerImpl(PageFlowAxis.VERTICAL)
    private val horizontal = ViewportManagerImpl(PageFlowAxis.HORIZONTAL)

    private val a4Portrait = PageSize(widthEmu = 7_560_000L, heightEmu = 10_692_000L) // 2100×2970 px
    private val a4Landscape = PageSize(widthEmu = 10_692_000L, heightEmu = 7_560_000L) // 2970×2100 px
    private val a5Portrait = PageSize(widthEmu = 5_328_000L, heightEmu = 7_560_000L) // 1480×2100 px
    private val b5Portrait = PageSize(widthEmu = 6_336_000L, heightEmu = 9_000_000L) // 176×250 mm

    private val identity = { TransformState.IDENTITY }
    private val zeroPivot = { 0f }

    // ==============================
    // 원점 · content 크기 · fit 상자
    // ==============================

    /**
     * 좌우: 주축 X = 앞 page 폭 누적(0 · 2100 · 2100+2970=5070), 교차축 Y = 문서 최대 높이 2970 의
     * 중심축 정렬((2970 − 2970)/2 = 0 · (2970 − 2100)/2 = 435 · 435).
     */
    @Test
    fun horizontal_pageOrigins_accumulateWidthsAndCenterOnMaxHeight() {
        val doc = buildDocument(a4Portrait, a4Landscape, a5Portrait)

        assertOrigin(horizontal, doc, 0, 0f, 0f)
        assertOrigin(horizontal, doc, 1, 2100f, 435f)
        assertOrigin(horizontal, doc, 2, 5070f, 435f)
    }

    /** 같은 문서의 상하 원점 — X = (최대 폭 2970 − w)/2 (435 · 0 · 745), Y = 높이 누적 (0 · 2970 · 5070). */
    @Test
    fun vertical_pageOrigins_unchangedFromVerticalLayout() {
        val doc = buildDocument(a4Portrait, a4Landscape, a5Portrait)

        assertOrigin(vertical, doc, 0, 435f, 0f)
        assertOrigin(vertical, doc, 1, 0f, 2970f)
        assertOrigin(vertical, doc, 2, 745f, 5070f)
    }

    /** content 크기 — 좌우 (폭 합 2100+2970+1480 = 6550, 최대 높이 2970), 상하 (최대 폭 2970, 높이 합 2970+2100+2100 = 7170). */
    @Test
    fun contentExtent_swapsSumAndMaxByAxis() {
        val doc = buildDocument(a4Portrait, a4Landscape, a5Portrait)

        assertThat(horizontal.computeCumulativeContentWidthPx(doc, dpi)).isWithin(TOL).of(6550f)
        assertThat(horizontal.computeCumulativeContentHeightPx(doc, dpi)).isWithin(TOL).of(2970f)
        assertThat(vertical.computeCumulativeContentWidthPx(doc, dpi)).isWithin(TOL).of(2970f)
        assertThat(vertical.computeCumulativeContentHeightPx(doc, dpi)).isWithin(TOL).of(7170f)
    }

    /** fit 상자 — 좌우 (첫 page 폭 2100, 최대 높이 2970), 상하 (최대 폭 2970, 첫 page 높이 2970). */
    @Test
    fun fitBox_isFirstPageMainLengthByMaxCrossLength() {
        val doc = buildDocument(a4Portrait, a4Landscape, a5Portrait)

        val (hw, hh) = horizontal.computeFitBoxPx(doc, dpi)
        assertThat(hw).isWithin(TOL).of(2100f)
        assertThat(hh).isWithin(TOL).of(2970f)

        val (vw, vh) = vertical.computeFitBoxPx(doc, dpi)
        assertThat(vw).isWithin(TOL).of(2970f)
        assertThat(vh).isWithin(TOL).of(2970f)
    }

    // ==============================
    // 컬링 · 소속 판정
    // ==============================

    /**
     * 좌우 컬링은 X 구간 교차 — scale 1 · offsetX 4000 이면 가시 X = [4000, 6000), page 2 [2100, 5070) ·
     * page 3 [5070, 6550) 만 포함. 상하 leg — 같은 offsetX 4000 이어도 offsetY 0 이면 Y 구간 [0, 1500)
     * 이라 page 1 만.
     */
    @Test
    fun getPageViewports_cullsOnMainAxisInterval() {
        val doc = buildDocument(a4Portrait, a4Landscape, a5Portrait)
        val transform = TransformState(scale = 1f, offsetX = 4000f, offsetY = 0f)

        val h = horizontal.getPageViewports(doc, transform, viewportSize, dpi)
        assertThat(h.map { it.page.id }).containsExactly(doc.pages[1].id, doc.pages[2].id).inOrder()
        assertThat(h[0].pageOriginContentPx.x).isWithin(TOL).of(2100f)
        assertThat(h[0].pageOriginContentPx.y).isWithin(TOL).of(435f)

        val v = vertical.getPageViewports(doc, transform, viewportSize, dpi)
        assertThat(v.map { it.page.id }).containsExactly(doc.pages[0].id)
    }

    /**
     * 좌우 소속 판정은 X 구간 — content (3000, 1000) 은 page 2. page-local 주축 X = (3000 − 2100) px =
     * 900 px = 3,240,000 EMU, 교차축 Y = 1000·3600 − 435·3600 = 2,034,000 EMU.
     */
    @Test
    fun horizontal_contentPixelToPageLocal_bandsOnX() {
        val doc = buildDocument(a4Portrait, a4Landscape, a5Portrait)

        val hit = horizontal.contentPixelToPageLocalEMU(doc, 3000f, 1000f, dpi, identity, zeroPivot, zeroPivot)

        assertThat(hit).isNotNull()
        assertThat(hit!!.pageId).isEqualTo(doc.pages[1].id)
        assertThat(hit.point).isEqualTo(PointEMU(3_240_000L, 2_034_000L))
    }

    /** 좌우 문서 주축 밖(x < 0 · x ≥ 6550)은 null — "포인터가 문서 밖" 판정은 그대로다. */
    @Test
    fun horizontal_contentPixelToPageLocal_nullOutsideMainExtent() {
        val doc = buildDocument(a4Portrait, a4Landscape, a5Portrait)

        assertThat(horizontal.contentPixelToPageLocalEMU(doc, -50f, 1000f, dpi, identity, zeroPivot, zeroPivot)).isNull()
        assertThat(horizontal.contentPixelToPageLocalEMU(doc, 6600f, 1000f, dpi, identity, zeroPivot, zeroPivot)).isNull()
    }

    // ==============================
    // 최근접 page 해상 (G13)
    // ==============================

    /**
     * 좌우: x −50 → 첫 page(점 x 는 0 으로 clamp), x 6600 → 마지막 page(점 x 는 그 page 폭 5,328,000 EMU
     * 로 clamp), x 3000 → band page(page 2, [contentPixelToPageLocalEMU] 와 같은 값).
     */
    @Test
    fun horizontal_nearestPage_attributesOutsideByMainAxisSign() {
        val doc = buildDocument(a4Portrait, a4Landscape, a5Portrait)

        val before = horizontal.contentPixelToNearestPageLocalEMU(doc, -50f, 1000f, dpi, identity, zeroPivot, zeroPivot)!!
        assertThat(before.pageId).isEqualTo(doc.pages[0].id)
        assertThat(before.point.x).isEqualTo(0L)

        val after = horizontal.contentPixelToNearestPageLocalEMU(doc, 6600f, 1000f, dpi, identity, zeroPivot, zeroPivot)!!
        assertThat(after.pageId).isEqualTo(doc.pages[2].id)
        assertThat(after.point.x).isEqualTo(5_328_000L)

        val inside = horizontal.contentPixelToNearestPageLocalEMU(doc, 3000f, 1000f, dpi, identity, zeroPivot, zeroPivot)!!
        assertThat(inside).isEqualTo(
            horizontal.contentPixelToPageLocalEMU(doc, 3000f, 1000f, dpi, identity, zeroPivot, zeroPivot)
        )
    }

    /** 상하 leg: y −50 → 첫 page, y 7200(높이 합 7170 밖) → 마지막 page. */
    @Test
    fun vertical_nearestPage_attributesOutsideByMainAxisSign() {
        val doc = buildDocument(a4Portrait, a4Landscape, a5Portrait)

        val before = vertical.contentPixelToNearestPageLocalEMU(doc, 1000f, -50f, dpi, identity, zeroPivot, zeroPivot)!!
        assertThat(before.pageId).isEqualTo(doc.pages[0].id)

        val after = vertical.contentPixelToNearestPageLocalEMU(doc, 1000f, 7200f, dpi, identity, zeroPivot, zeroPivot)!!
        assertThat(after.pageId).isEqualTo(doc.pages[2].id)
        assertThat(after.point.y).isEqualTo(7_560_000L)
    }

    /** 문서 주축 끝값 자체(반열린 구간 밖)는 소속 판정 null 이고 최근접 해상은 마지막 page 다. */
    @Test
    fun nearestPage_mainExtentEndBelongsToLastPage() {
        val doc = buildDocument(a4Portrait, a4Portrait)

        assertThat(vertical.contentPixelToPageLocalEMU(doc, 1000f, 5940f, dpi, identity, zeroPivot, zeroPivot)).isNull()
        val end = vertical.contentPixelToNearestPageLocalEMU(doc, 1000f, 5940f, dpi, identity, zeroPivot, zeroPivot)!!
        assertThat(end.pageId).isEqualTo(doc.pages[1].id)
        assertThat(end.point.y).isEqualTo(10_692_000L)
    }

    // ==============================
    // 원점 차 · content-global 정변환
    // ==============================

    /**
     * 상하 원점 차 page 3 − page 1: 교차축 X = 745·3600 − 435·3600 = 1,116,000 EMU, 주축 Y =
     * (5070 − 0)·3600 = 18,252,000 EMU — 상하 원점 차 산식
     * (`pixelToEMU(from.x) − pixelToEMU(to.x)` · `pixelToEMU(from.y − to.y)`)의 값.
     */
    @Test
    fun vertical_pageOriginDelta_matchesReattributionFormulas() {
        val doc = buildDocument(a4Portrait, a4Landscape, a5Portrait)

        val delta = vertical.pageOriginDeltaEmu(doc, doc.pages[2].id, doc.pages[0].id, dpi)

        assertThat(delta).isEqualTo(PointEMU(1_116_000L, 18_252_000L))
    }

    /** 좌우 원점 차 page 3 − page 1: 주축 X = 5070·3600 = 18,252,000, 교차축 Y = 435·3600 − 0 = 1,566,000. */
    @Test
    fun horizontal_pageOriginDelta_swapsRoles() {
        val doc = buildDocument(a4Portrait, a4Landscape, a5Portrait)

        val delta = horizontal.pageOriginDeltaEmu(doc, doc.pages[2].id, doc.pages[0].id, dpi)

        assertThat(delta).isEqualTo(PointEMU(18_252_000L, 1_566_000L))
    }

    /** 원점 차는 어느 한쪽 page 가 문서에 없으면 null. */
    @Test
    fun pageOriginDelta_nullForMissingPage() {
        val doc = buildDocument(a4Portrait)

        assertThat(horizontal.pageOriginDeltaEmu(doc, doc.pages[0].id, PageId.generate(), dpi)).isNull()
    }

    /**
     * 좌우 page-local → content-global: page 2 의 (3,240,000, 2,034,000) EMU → 주축 X = (900 + 2100) px ·
     * 3600 = 10,800,000, 교차축 Y = 2,034,000 + 435·3600 = 3,600,000 — 소속 역변환의 역.
     */
    @Test
    fun horizontal_pageLocalToContentGlobal_isInverseOfBand() {
        val doc = buildDocument(a4Portrait, a4Landscape, a5Portrait)

        val global = horizontal.pageLocalToContentGlobalEMU(doc, doc.pages[1].id, PointEMU(3_240_000L, 2_034_000L), dpi)

        assertThat(global).isEqualTo(PointEMU(10_800_000L, 3_600_000L))
    }

    // ==============================
    // 환산 순서 (dpi 280 — 순서에 따라 1 EMU 갈리는 fixture)
    // ==============================

    /**
     * 상하 원점 차 page 3 − page 2, 문서 [A4 세로, A5 세로, B5 세로] · dpi 280. 원점 page 2 =
     * (341.7323, 3274.0159) px, page 3 = (187.40155, 5588.9766) px. 교차축 X 는 각자 EMU 화 후 차 —
     * 611,999 − 1,116,000 = **−504,001**, 주축 Y 는 px 차(2314.9607) 후 EMU 화 — **7,560,000**.
     * 순서를 바꾸면 (−504,000, 7,559,999) 다.
     */
    @Test
    fun vertical_pageOriginDelta_convertsCrossBeforeAndMainAfterSubtraction() {
        val doc = buildDocument(a4Portrait, a5Portrait, b5Portrait)

        val delta = vertical.pageOriginDeltaEmu(doc, doc.pages[2].id, doc.pages[1].id, DPI_280)

        assertThat(delta).isEqualTo(PointEMU(-504_001L, 7_560_000L))
    }

    /**
     * 좌우 원점 차 page 3 − page 2, 같은 문서 · dpi 280. 원점 page 2 = (2314.9607, 479.5276) px,
     * page 3 = (3946.4568, 259.05518) px. 주축 X 는 px 차(1631.4961) 후 EMU 화 — **5,328,000**,
     * 교차축 Y 는 각자 EMU 화 후 차 — 846,000 − 1,566,000 = **−720,000**. 순서를 바꾸면
     * (5,328,001, −719,999) 다.
     */
    @Test
    fun horizontal_pageOriginDelta_convertsCrossBeforeAndMainAfterSubtraction() {
        val doc = buildDocument(a4Portrait, a5Portrait, b5Portrait)

        val delta = horizontal.pageOriginDeltaEmu(doc, doc.pages[2].id, doc.pages[1].id, DPI_280)

        assertThat(delta).isEqualTo(PointEMU(5_328_000L, -720_000L))
    }

    /**
     * 상하 소속 판정의 환산 순서 — content (900, 6000) 은 page 3(원점 (187.40155, 5588.9766)). 교차축
     * X = 2,939,143 − 611,999 = **2,327,144**(각자 EMU 화 후 차), 주축 Y = pixelToEMU(411.02344) =
     * **1,342,285**(px 차 후 EMU 화). 순서를 바꾸면 (2,327,143, 1,342,286) 이다.
     */
    @Test
    fun vertical_contentPixelToPageLocal_convertsCrossBeforeAndMainAfterSubtraction() {
        val doc = buildDocument(a4Portrait, a5Portrait, b5Portrait)

        val hit = vertical.contentPixelToPageLocalEMU(doc, 900f, 6000f, DPI_280, identity, zeroPivot, zeroPivot)

        assertThat(hit).isNotNull()
        assertThat(hit!!.pageId).isEqualTo(doc.pages[2].id)
        assertThat(hit.point).isEqualTo(PointEMU(2_327_144L, 1_342_285L))
    }

    /**
     * 좌우 소속 판정의 환산 순서 — content (4003, 500.5) 는 page 3(원점 (3946.4568, 259.05518)). 주축
     * X = pixelToEMU(56.543213) = **184,653**(px 차 후 EMU 화), 교차축 Y = 1,634,490 − 846,000 =
     * **788,490**(각자 EMU 화 후 차). 순서를 바꾸면 (184,654, 788,489) 다.
     */
    @Test
    fun horizontal_contentPixelToPageLocal_convertsCrossBeforeAndMainAfterSubtraction() {
        val doc = buildDocument(a4Portrait, a5Portrait, b5Portrait)

        val hit = horizontal.contentPixelToPageLocalEMU(doc, 4003f, 500.5f, DPI_280, identity, zeroPivot, zeroPivot)

        assertThat(hit).isNotNull()
        assertThat(hit!!.pageId).isEqualTo(doc.pages[2].id)
        assertThat(hit.point).isEqualTo(PointEMU(184_653L, 788_490L))
    }

    // ==============================
    // 축 역할 clamp
    // ==============================

    /**
     * 좌우 A4 세로 3장(content 6300 × 2970), viewport 2000×1500, scale 1: 주축 X 는 화면 중앙이 문서
     * 안인 [−Px, C − Px] = [−1000, 6300 − 1000 = 5300], 교차축 Y 는 여유 m = 0.12·1500 = 180 으로
     * 2970 + 2·180 > 1500 이라 pan 경계 [750·0 − 180, 2970 − (1500 − 750·0) + 180] = [−180, 1650] —
     * 큰 요청 (99999, 99999) 은 (5300, 1650) 으로 접힌다.
     */
    @Test
    fun horizontal_constrainTransform_mapsRulesToRoles() {
        val doc = buildDocument(a4Portrait, a4Portrait, a4Portrait)

        val clamped = horizontal.constrainTransform(
            doc,
            TransformState(scale = 1f, offsetX = 99_999f, offsetY = 99_999f),
            viewportSize,
            dpi
        )

        assertThat(clamped.offsetX).isWithin(TOL).of(5300f)
        assertThat(clamped.offsetY).isWithin(TOL).of(1650f)
    }

    /**
     * 좌우 교차축(Y) 중심축 보존 — 최대 높이가 2100 → 2970 으로 바뀐 확대 상태(scale 1)에서 offsetY 에
     * (2970 − 2100)/2 = 435 를 더한 뒤 clamp: 요청 offsetY 100 → 535(교차축 밴드 [−180, 1650] 안).
     * offsetX 는 그대로 500.
     */
    @Test
    fun horizontal_keepingCenterAxis_shiftsCrossAxisOffset() {
        val doc = buildDocument(a4Landscape, a4Portrait)

        val kept = horizontal.constrainTransformKeepingCenterAxis(
            doc,
            TransformState(scale = 1f, offsetX = 500f, offsetY = 100f),
            previousCrossExtentPx = 2100f,
            viewportSize = viewportSize,
            dpi = dpi
        )

        assertThat(kept.offsetX).isWithin(TOL).of(500f)
        assertThat(kept.offsetY).isWithin(TOL).of(535f)
    }

    private fun assertOrigin(manager: ViewportManagerImpl, doc: Document, index: Int, x: Float, y: Float) {
        val origin = manager.pageOriginContentPx(doc, doc.pages[index].id, dpi)!!
        assertThat(origin.x).isWithin(TOL).of(x)
        assertThat(origin.y).isWithin(TOL).of(y)
    }

    private fun buildDocument(vararg sizes: PageSize): Document {
        val pages = sizes.map { size ->
            val run = Run(id = RunId.generate(), text = "", format = SimpleTextFormat().toTextFormat())
            val paragraph = Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = listOf(run))
            PermanentPage(
                id = PageId.generate(),
                pageSettings = PageSettings(pageSize = size, margins = PageMargins.DEFAULT_40MM),
                overlays = emptyList(),
                flow = TextFlow(paragraphs = listOf(paragraph)),
                ephemeralPageIds = emptyList()
            )
        }
        return Document(id = DocumentId.generate(), pages = pages, metadata = null)
    }

    private companion object {
        const val TOL = 1e-3f
        const val DPI_280 = 280f
    }

    // ── 화면 주축 구간 — 가시 페이지 culling 구간과 원본 비트맵 보존 띠의 기준 ──────────────────────────────
    // viewport 1000 × 800, pivot = 중앙(500, 400). 시작 = 주축 offset − pivot주축 × (1 − 배율) / 배율, 길이 = viewport 주축 / 배율.

    @Test
    fun `세로 축 화면 주축 구간 - 배율 1 · 2 · 0_5`() {
        val viewport = IntSize(1000, 800)

        assertThat(vertical.visibleMainRangeContentPx(TransformState(scale = 1f, offsetY = 1000f), viewport))
            .isEqualTo(1000f..1800f)
        assertThat(vertical.visibleMainRangeContentPx(TransformState(scale = 2f, offsetY = 1000f), viewport))
            .isEqualTo(1200f..1600f)
        assertThat(vertical.visibleMainRangeContentPx(TransformState(scale = 0.5f, offsetY = 1000f), viewport))
            .isEqualTo(600f..2200f)
    }

    @Test
    fun `가로 축 화면 주축 구간은 x 성분으로 잰다`() {
        assertThat(horizontal.visibleMainRangeContentPx(TransformState(scale = 1f, offsetX = 1000f), IntSize(1000, 800)))
            .isEqualTo(1000f..2000f)
    }

    @Test
    fun `빈 viewport 의 화면 주축 구간은 없다`() {
        assertThat(vertical.visibleMainRangeContentPx(TransformState(), IntSize(0, 800))).isNull()
    }
}
