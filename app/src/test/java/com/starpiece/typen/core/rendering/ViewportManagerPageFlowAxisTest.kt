package com.starpiece.typen.core.rendering

import com.starpiece.typen.document.Emu
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.PointEMU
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
import org.robolectric.annotation.Config
import com.starpiece.typen.document.Px
import com.starpiece.typen.viewport.ScreenPxProvider

/**
 * 페이지 배열 축(상하 · 좌우) 별 [ViewportManagerImpl] 의 배치 산출 — 원점 순회 · content 크기 ·
 * fit 상자 · 컬링 · 소속 판정 · 최근접 page 해상 · 원점 차 · 축 역할 clamp.
 *
 * 오라클 fixture 는 **dpi 254** 다 — 1mm = 10 px 이고 1 px = 3,600 EMU 라 page 치수 · 원점이 손으로
 * 유도한 정수 px 로 떨어진다(A4 세로 210×297mm = 2100×2970 px, A4 가로 2970×2100, A5 세로
 * 148×210mm = 1480×2100). 이웃한 page 사이에는 주축 간격 1.5mm = 54,000 EMU = 15 px 가 있어 원점 주축 성분은 앞 page
 * 주축 길이 합 + 15 × 앞 page 수, 주축 누적 길이는 주축 길이 합 + 15 × (page 수 − 1) 이다. 리터럴은 아래 KDoc 의 산식으로 손으로 유도한 값이며 테스트가 산식을
 * 코드로 다시 계산하지 않는다. viewport 는 2000×1500 px(pivot (1000, 750)).
 *
 * 상하 leg 는 상하 배치(원점 X = 최대 폭 중심축 정렬, Y = 높이 · 간격 누적)의 값이다 — 같은 배치를
 * ViewportManager 계열 테스트가 함께 봉인한다.
 *
 * 환산 순서 leg 는 **dpi 280** 을 쓴다 — page px 가 정수가 아니어서(A4 세로 2314.9607 × 3274.0159,
 * A5 세로 1631.4961 × 2314.9607, B5 세로 1940.1576 × 2755.9055 px) "px 차를 구한 뒤 EMU 화" 와
 * "각자 EMU 화한 뒤 차" 가 1 EMU 갈린다. 그 leg 의 리터럴은 float32 산술(`Emu.toPx` =
 * `emu · (dpi / 914400)`, `Px.toEmu` = `px · (914400 / dpi)` 를 버림, 원점 = 중심축 반-차 · page 순서
 * 누적 — page 마다 주축 길이를 더한 뒤 간격 `54,000 · (dpi / 914400)` 을 따로 더함, dpi 280 에서 16.535433 px)을 테스트
 * 밖에서 따로 모사해 얻은 값이고, 순서를 바꾼 값을 함께 적어 둔다.
 * 원점 차 leg 는 **dpi 250**(간격 14.76378 px) 을 쓴다 — dpi 280 원점에 간격이 더해지면 좌우 원점 차의 주축 px 차
 * (1648.0315)를 두 환산 순서가 같은 5,382,000 으로 바꿔 주축 순서를 가르지 못하기 때문이다(dpi 250: A4 세로
 * 2066.9292 × 2923.2285, A5 세로 1456.693 × 2066.9292, B5 세로 1732.2836 × 2460.6299 px).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class ViewportManagerPageFlowAxisTest : BaseTest() {

    private val dpi = 254f
    private val viewportSize = IntSize(width = 2000, height = 1500)

    private val vertical = ViewportManagerImpl(PageFlowAxis.VERTICAL)
    private val horizontal = ViewportManagerImpl(PageFlowAxis.HORIZONTAL)

    private val a4Portrait = PageSize(widthEmu = Emu(7_560_000L), heightEmu = Emu(10_692_000L)) // 2100×2970 px
    private val a4Landscape = PageSize(widthEmu = Emu(10_692_000L), heightEmu = Emu(7_560_000L)) // 2970×2100 px
    private val a5Portrait = PageSize(widthEmu = Emu(5_328_000L), heightEmu = Emu(7_560_000L)) // 1480×2100 px
    private val b5Portrait = PageSize(widthEmu = Emu(6_336_000L), heightEmu = Emu(9_000_000L)) // 176×250 mm

    private val identity = { TransformState.IDENTITY }
    private val zeroPivot = ScreenPxProvider { Px(0f) }

    // ==============================
    // 원점 · content 크기 · fit 상자
    // ==============================

    /**
     * 좌우: 주축 X = 앞 page 폭 · 간격 누적(0 · 2100+15=2115 · 2100+2970+2×15=5100), 교차축 Y = 문서 최대 높이 2970 의
     * 중심축 정렬((2970 − 2970)/2 = 0 · (2970 − 2100)/2 = 435 · 435).
     */
    @Test
    fun horizontal_pageOrigins_accumulateWidthsAndCenterOnMaxHeight() {
        val doc = buildDocument(a4Portrait, a4Landscape, a5Portrait)

        assertOrigin(horizontal, doc, 0, 0f, 0f)
        assertOrigin(horizontal, doc, 1, 2115f, 435f)
        assertOrigin(horizontal, doc, 2, 5100f, 435f)
    }

    /** 같은 문서의 상하 원점 — X = (최대 폭 2970 − w)/2 (435 · 0 · 745), Y = 높이 · 간격 누적 (0 · 2970+15=2985 · 2970+2100+2×15=5100). */
    @Test
    fun vertical_pageOrigins_unchangedFromVerticalLayout() {
        val doc = buildDocument(a4Portrait, a4Landscape, a5Portrait)

        assertOrigin(vertical, doc, 0, 435f, 0f)
        assertOrigin(vertical, doc, 1, 0f, 2985f)
        assertOrigin(vertical, doc, 2, 745f, 5100f)
    }

    /** content 크기 — 좌우 (폭 합 2100+2970+1480 + 간격 2×15 = 6580, 최대 높이 2970), 상하 (최대 폭 2970, 높이 합 2970+2100+2100 + 2×15 = 7200). */
    @Test
    fun contentExtent_swapsSumAndMaxByAxis() {
        val doc = buildDocument(a4Portrait, a4Landscape, a5Portrait)

        assertThat(horizontal.computeCumulativeContentWidthPx(doc, dpi).value).isWithin(TOL).of(6580f)
        assertThat(horizontal.computeCumulativeContentHeightPx(doc, dpi).value).isWithin(TOL).of(2970f)
        assertThat(vertical.computeCumulativeContentWidthPx(doc, dpi).value).isWithin(TOL).of(2970f)
        assertThat(vertical.computeCumulativeContentHeightPx(doc, dpi).value).isWithin(TOL).of(7200f)
    }

    /** fit 상자 — 좌우 (첫 page 폭 2100, 최대 높이 2970), 상하 (최대 폭 2970, 첫 page 높이 2970). */
    @Test
    fun fitBox_isFirstPageMainLengthByMaxCrossLength() {
        val doc = buildDocument(a4Portrait, a4Landscape, a5Portrait)

        val (hw, hh) = horizontal.computeFitBoxPx(doc, dpi)
        assertThat(hw.value).isWithin(TOL).of(2100f)
        assertThat(hh.value).isWithin(TOL).of(2970f)

        val (vw, vh) = vertical.computeFitBoxPx(doc, dpi)
        assertThat(vw.value).isWithin(TOL).of(2970f)
        assertThat(vh.value).isWithin(TOL).of(2970f)
    }

    // ==============================
    // 컬링 · 소속 판정
    // ==============================

    /**
     * 좌우 컬링은 X 구간 교차 — scale 1 · offsetX 4000 이면 가시 X = [4000, 6000), page 2 [2115, 5085) ·
     * page 3 [5100, 6580) 만 포함. 상하 leg — 같은 offsetX 4000 이어도 offsetY 0 이면 Y 구간 [0, 1500)
     * 이라 page 1 만.
     */
    @Test
    fun getPageViewports_cullsOnMainAxisInterval() {
        val doc = buildDocument(a4Portrait, a4Landscape, a5Portrait)
        val transform = TransformState(scale = 1f, offsetX = Px(4000f), offsetY = Px(0f))

        val h = horizontal.getPageViewports(doc, transform, viewportSize, dpi)
        assertThat(h.map { it.page.id }).containsExactly(doc.pages[1].id, doc.pages[2].id).inOrder()
        assertThat(h[0].pageOriginContentPx.x.value).isWithin(TOL).of(2115f)
        assertThat(h[0].pageOriginContentPx.y.value).isWithin(TOL).of(435f)

        val v = vertical.getPageViewports(doc, transform, viewportSize, dpi)
        assertThat(v.map { it.page.id }).containsExactly(doc.pages[0].id)
    }

    /**
     * 좌우 소속 판정은 X 구간 — content (3000, 1000) 은 page 2(원점 X 2100 + 15). page-local 주축 X = (3000 − 2115) px =
     * 885 px = 3,186,000 EMU, 교차축 Y = 1000·3600 − 435·3600 = 2,034,000 EMU.
     */
    @Test
    fun horizontal_screenPixelToPageLocal_bandsOnX() {
        val doc = buildDocument(a4Portrait, a4Landscape, a5Portrait)

        val hit = horizontal.screenPixelToPageLocalEMU(doc, Px(3000f), Px(1000f), dpi, identity, zeroPivot, zeroPivot)

        assertThat(hit).isNotNull()
        assertThat(hit!!.pageId).isEqualTo(doc.pages[1].id)
        assertThat(hit.point).isEqualTo(PointEMU(Emu(3_186_000L), Emu(2_034_000L)))
    }

    /** 좌우 문서 주축 밖(x < 0 · x ≥ 6580)은 null — "포인터가 문서 밖" 판정은 그대로다. */
    @Test
    fun horizontal_screenPixelToPageLocal_nullOutsideMainExtent() {
        val doc = buildDocument(a4Portrait, a4Landscape, a5Portrait)

        assertThat(horizontal.screenPixelToPageLocalEMU(doc, Px(-50f), Px(1000f), dpi, identity, zeroPivot, zeroPivot)).isNull()
        assertThat(horizontal.screenPixelToPageLocalEMU(doc, Px(6600f), Px(1000f), dpi, identity, zeroPivot, zeroPivot)).isNull()
    }

    // ==============================
    // 최근접 page 해상 (G13)
    // ==============================

    /**
     * 좌우: x −50 → 첫 page(점 x 는 0 으로 clamp), x 6600 → 마지막 page(점 x 는 그 page 폭 5,328,000 EMU
     * 로 clamp), x 3000 → band page(page 2, [screenPixelToPageLocalEMU] 와 같은 값).
     */
    @Test
    fun horizontal_nearestPage_attributesOutsideByMainAxisSign() {
        val doc = buildDocument(a4Portrait, a4Landscape, a5Portrait)

        val before = horizontal.screenPixelToNearestPageLocalEMU(doc, Px(-50f), Px(1000f), dpi, identity, zeroPivot, zeroPivot)!!
        assertThat(before.pageId).isEqualTo(doc.pages[0].id)
        assertThat(before.point.x).isEqualTo(Emu(0L))

        val after = horizontal.screenPixelToNearestPageLocalEMU(doc, Px(6600f), Px(1000f), dpi, identity, zeroPivot, zeroPivot)!!
        assertThat(after.pageId).isEqualTo(doc.pages[2].id)
        assertThat(after.point.x).isEqualTo(Emu(5_328_000L))

        val inside = horizontal.screenPixelToNearestPageLocalEMU(doc, Px(3000f), Px(1000f), dpi, identity, zeroPivot, zeroPivot)!!
        assertThat(inside).isEqualTo(
            horizontal.screenPixelToPageLocalEMU(doc, Px(3000f), Px(1000f), dpi, identity, zeroPivot, zeroPivot)
        )
    }

    /**
     * 상하 leg: y −50 → 첫 page, y 7250(높이 · 간격 합 7200 밖) → 마지막 page. 마지막 page 쪽 입력은 문서 끝(7200)보다
     * 뒤에 둔다 — 7200 은 간격 2 × 15 가 더해진 문서 끝값 자체라, 그 경계는 아래 끝값 leg 가 따로 본다.
     */
    @Test
    fun vertical_nearestPage_attributesOutsideByMainAxisSign() {
        val doc = buildDocument(a4Portrait, a4Landscape, a5Portrait)

        val before = vertical.screenPixelToNearestPageLocalEMU(doc, Px(1000f), Px(-50f), dpi, identity, zeroPivot, zeroPivot)!!
        assertThat(before.pageId).isEqualTo(doc.pages[0].id)

        val after = vertical.screenPixelToNearestPageLocalEMU(doc, Px(1000f), Px(7250f), dpi, identity, zeroPivot, zeroPivot)!!
        assertThat(after.pageId).isEqualTo(doc.pages[2].id)
        assertThat(after.point.y).isEqualTo(Emu(7_560_000L))
    }

    /**
     * 문서 주축 끝값 자체(반열린 구간 밖)는 소속 판정 null 이고 최근접 해상은 마지막 page 다. 문서 주축 끝 =
     * 2970 + 간격 15 + 2970 = 5955 — 입력을 그 끝값으로 옮겼다(5940 은 이제 마지막 page 안이다).
     */
    @Test
    fun nearestPage_mainExtentEndBelongsToLastPage() {
        val doc = buildDocument(a4Portrait, a4Portrait)

        assertThat(vertical.screenPixelToPageLocalEMU(doc, Px(1000f), Px(5955f), dpi, identity, zeroPivot, zeroPivot)).isNull()
        val end = vertical.screenPixelToNearestPageLocalEMU(doc, Px(1000f), Px(5955f), dpi, identity, zeroPivot, zeroPivot)!!
        assertThat(end.pageId).isEqualTo(doc.pages[1].id)
        assertThat(end.point.y).isEqualTo(Emu(10_692_000L))
    }

    // ==============================
    // 원점 차 · content-global 정변환
    // ==============================

    /**
     * 상하 원점 차 page 3 − page 1: 교차축 X = 745·3600 − 435·3600 = 1,116,000 EMU, 주축 Y =
     * (5100 − 0)·3600 = 18,360,000 EMU(5100 = 2970 + 2100 + 2 × 15) — 상하 원점 차 산식
     * (`toEmu(from.x) − toEmu(to.x)` · `toEmu(from.y − to.y)`)의 값.
     */
    @Test
    fun vertical_pageOriginDelta_matchesReattributionFormulas() {
        val doc = buildDocument(a4Portrait, a4Landscape, a5Portrait)

        val delta = vertical.pageOriginDeltaEmu(doc, doc.pages[2].id, doc.pages[0].id, dpi)

        assertThat(delta).isEqualTo(PointEMU(Emu(1_116_000L), Emu(18_360_000L)))
    }

    /** 좌우 원점 차 page 3 − page 1: 주축 X = 5100·3600 = 18,360,000(5100 = 2100 + 2970 + 2 × 15), 교차축 Y = 435·3600 − 0 = 1,566,000. */
    @Test
    fun horizontal_pageOriginDelta_swapsRoles() {
        val doc = buildDocument(a4Portrait, a4Landscape, a5Portrait)

        val delta = horizontal.pageOriginDeltaEmu(doc, doc.pages[2].id, doc.pages[0].id, dpi)

        assertThat(delta).isEqualTo(PointEMU(Emu(18_360_000L), Emu(1_566_000L)))
    }

    /** 원점 차는 어느 한쪽 page 가 문서에 없으면 null. */
    @Test
    fun pageOriginDelta_nullForMissingPage() {
        val doc = buildDocument(a4Portrait)

        assertThat(horizontal.pageOriginDeltaEmu(doc, doc.pages[0].id, PageId.generate(), dpi)).isNull()
    }

    /**
     * 좌우 page-local → content-global: page 2 의 (3,186,000, 2,034,000) EMU → 주축 X = (885 + 2115) px ·
     * 3600 = 10,800,000, 교차축 Y = 2,034,000 + 435·3600 = 3,600,000 — 소속 역변환(content (3000, 1000))의 역.
     */
    @Test
    fun horizontal_pageLocalToContentGlobal_isInverseOfBand() {
        val doc = buildDocument(a4Portrait, a4Landscape, a5Portrait)

        val global = horizontal.pageLocalToContentGlobalEMU(doc, doc.pages[1].id, PointEMU(Emu(3_186_000L), Emu(2_034_000L)), dpi)

        assertThat(global).isEqualTo(PointEMU(Emu(10_800_000L), Emu(3_600_000L)))
    }

    // ==============================
    // 환산 순서 (dpi 280 · 250 — 순서에 따라 1 EMU 갈리는 fixture)
    // ==============================

    /**
     * 상하 원점 차 page 3 − page 2, 문서 [A4 세로, A5 세로, B5 세로] · dpi 250(간격 14.76378 px). 원점 page 2 =
     * (305.1181, 2923.2285 + 14.76378 = 2937.9923) px, page 3 = (167.32281, 2937.9923 + 2066.9292 + 14.76378 = 5019.6853) px.
     * 교차축 X 는 각자 EMU 화 후 차 — 611,999 − 1,116,000 = **−504,001**, 주축 Y 는 px 차(2066.9292 + 14.76378 =
     * 2081.6929) 후 EMU 화 — **7,614,000**. 순서를 바꾸면 (−504,000, 7,613,999) 다.
     */
    @Test
    fun vertical_pageOriginDelta_convertsCrossBeforeAndMainAfterSubtraction() {
        val doc = buildDocument(a4Portrait, a5Portrait, b5Portrait)

        val delta = vertical.pageOriginDeltaEmu(doc, doc.pages[2].id, doc.pages[1].id, DPI_250)

        assertThat(delta).isEqualTo(PointEMU(Emu(-504_001L), Emu(7_614_000L)))
    }

    /**
     * 좌우 원점 차 page 3 − page 2, 같은 문서 · dpi 250. 원점 page 2 = (2066.9292 + 14.76378 = 2081.6929, 428.14966) px,
     * page 3 = (2081.6929 + 1456.693 + 14.76378 = 3553.1494, 231.29932) px. 주축 X 는 px 차(1456.693 + 14.76378 = 1471.4565)
     * 후 EMU 화 — **5,381,999**, 교차축 Y 는 각자 EMU 화 후 차 — 846,000 − 1,566,000 = **−720,000**. 순서를 바꾸면
     * (5,382,000, −719,999) 다.
     */
    @Test
    fun horizontal_pageOriginDelta_convertsCrossBeforeAndMainAfterSubtraction() {
        val doc = buildDocument(a4Portrait, a5Portrait, b5Portrait)

        val delta = horizontal.pageOriginDeltaEmu(doc, doc.pages[2].id, doc.pages[1].id, DPI_250)

        assertThat(delta).isEqualTo(PointEMU(Emu(5_381_999L), Emu(-720_000L)))
    }

    /**
     * 상하 소속 판정의 환산 순서 — content (900, 6000) 은 page 3(원점 (187.40155, 3274.0159 + 2314.9607 + 2 × 16.535433 =
     * 5622.0474)). 교차축 X = 2,939,143 − 611,999 = **2,327,144**(각자 EMU 화 후 차), 주축 Y = toEmu(377.95264) =
     * **1,234,285**(px 차 후 EMU 화). 순서를 바꾸면 (2,327,143, 1,234,286) 이다.
     */
    @Test
    fun vertical_screenPixelToPageLocal_convertsCrossBeforeAndMainAfterSubtraction() {
        val doc = buildDocument(a4Portrait, a5Portrait, b5Portrait)

        val hit = vertical.screenPixelToPageLocalEMU(doc, Px(900f), Px(6000f), DPI_280, identity, zeroPivot, zeroPivot)

        assertThat(hit).isNotNull()
        assertThat(hit!!.pageId).isEqualTo(doc.pages[2].id)
        assertThat(hit.point).isEqualTo(PointEMU(Emu(2_327_144L), Emu(1_234_285L)))
    }

    /**
     * 좌우 소속 판정의 환산 순서 — content (4003, 500.5) 는 page 3(원점 (2314.9607 + 1631.4961 + 2 × 16.535433 = 3979.5276,
     * 259.05518)). 주축 X = toEmu(23.472412) = **76,654**(px 차 후 EMU 화), 교차축 Y = 1,634,490 − 846,000 =
     * **788,490**(각자 EMU 화 후 차). 순서를 바꾸면 (76,655, 788,489) 다.
     */
    @Test
    fun horizontal_screenPixelToPageLocal_convertsCrossBeforeAndMainAfterSubtraction() {
        val doc = buildDocument(a4Portrait, a5Portrait, b5Portrait)

        val hit = horizontal.screenPixelToPageLocalEMU(doc, Px(4003f), Px(500.5f), DPI_280, identity, zeroPivot, zeroPivot)

        assertThat(hit).isNotNull()
        assertThat(hit!!.pageId).isEqualTo(doc.pages[2].id)
        assertThat(hit.point).isEqualTo(PointEMU(Emu(76_654L), Emu(788_490L)))
    }

    // ==============================
    // 축 역할 clamp
    // ==============================

    /**
     * 좌우 A4 세로 3장(content 3 × 2100 + 2 × 15 = 6330 × 2970), viewport 2000×1500, scale 1: 주축 X 는 화면 중앙이 문서
     * 안인 [−Px, C − Px] = [−1000, 6330 − 1000 = 5330], 교차축 Y 는 여유 m = 0.12·1500 = 180 으로
     * 2970 + 2·180 > 1500 이라 pan 경계 [750·0 − 180, 2970 − (1500 − 750·0) + 180] = [−180, 1650] —
     * 큰 요청 (99999, 99999) 은 (5330, 1650) 으로 접힌다.
     */
    @Test
    fun horizontal_constrainTransform_mapsRulesToRoles() {
        val doc = buildDocument(a4Portrait, a4Portrait, a4Portrait)

        val clamped = horizontal.constrainTransform(
            doc,
            TransformState(scale = 1f, offsetX = Px(99_999f), offsetY = Px(99_999f)),
            viewportSize,
            dpi
        )

        assertThat(clamped.offsetX.value).isWithin(TOL).of(5330f)
        assertThat(clamped.offsetY.value).isWithin(TOL).of(1650f)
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
            TransformState(scale = 1f, offsetX = Px(500f), offsetY = Px(100f)),
            previousCrossExtentPx = Px(2100f),
            viewportSize = viewportSize,
            dpi = dpi
        )

        assertThat(kept.offsetX.value).isWithin(TOL).of(500f)
        assertThat(kept.offsetY.value).isWithin(TOL).of(535f)
    }

    private fun assertOrigin(manager: ViewportManagerImpl, doc: Document, index: Int, x: Float, y: Float) {
        val origin = manager.pageOriginContentPx(doc, doc.pages[index].id, dpi)!!
        assertThat(origin.x.value).isWithin(TOL).of(x)
        assertThat(origin.y.value).isWithin(TOL).of(y)
    }

    private fun buildDocument(vararg sizes: PageSize): Document {
        val pages = sizes.map { size ->
            val run = Run(id = RunId.generate(), text = "", format = TextFormat())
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
        const val DPI_250 = 250f
    }

    // ── 화면 주축 구간 — 가시 페이지 culling 구간과 원본 비트맵 보존 띠의 기준 ──────────────────────────────
    // viewport 1000 × 800, pivot = 중앙(500, 400). 시작 = 주축 offset − pivot주축 × (1 − 배율) / 배율, 길이 = viewport 주축 / 배율.

    @Test
    fun `세로 축 화면 주축 구간 - 배율 1 · 2 · 0_5`() {
        val viewport = IntSize(1000, 800)

        assertThat(vertical.visibleMainRangeContentPx(TransformState(scale = 1f, offsetY = Px(1000f)), viewport))
            .isEqualTo(RangePx(Px(1000f), Px(1800f)))
        assertThat(vertical.visibleMainRangeContentPx(TransformState(scale = 2f, offsetY = Px(1000f)), viewport))
            .isEqualTo(RangePx(Px(1200f), Px(1600f)))
        assertThat(vertical.visibleMainRangeContentPx(TransformState(scale = 0.5f, offsetY = Px(1000f)), viewport))
            .isEqualTo(RangePx(Px(600f), Px(2200f)))
    }

    @Test
    fun `가로 축 화면 주축 구간은 x 성분으로 잰다`() {
        assertThat(horizontal.visibleMainRangeContentPx(TransformState(scale = 1f, offsetX = Px(1000f)), IntSize(1000, 800)))
            .isEqualTo(RangePx(Px(1000f), Px(2000f)))
    }

    @Test
    fun `빈 viewport 의 화면 주축 구간은 없다`() {
        assertThat(vertical.visibleMainRangeContentPx(TransformState(), IntSize(0, 800))).isNull()
    }
}
