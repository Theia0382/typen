package com.starpiece.typen.core.rendering

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Px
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
import com.starpiece.typen.viewport.TransformState
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.starpiece.typen.viewport.ScreenPxProvider

/**
 * T21 — 이종 폭·wide 페이지가 섞인 문서에서 [ViewportManagerImpl] 의 max 폭 정책·누적·hit-test
 * 왕복이 실효 치수로 정합함을 가드한다(renderer Spec §11.9.1/§21, P7(c) — [ViewportManagerTest]
 * `:35` 의 "max width policy" 주장은 그 파일 안에서는 single-page 케이스만 다뤄 아직 실증되지
 * 않았고, 본 파일이 그 실증을 진다).
 *
 * 리터럴은 전부 수기 산출(부록 A — Planning-01) 독립값이며, `ViewportManagerImpl` 산식을
 * 재유도하지 않는다.
 *
 * # 본 파일 외
 *
 * 단일 페이지·동일 폭 케이스는 [ViewportManagerTest] 소관 — 본 파일은 이종 폭·wide 조합만
 * 다룬다(중복 방지).
 */
@RunWith(RobolectricTestRunner::class)
class ViewportManagerPageExtentTest : BaseTest() {

    private lateinit var viewportManager: ViewportManagerImpl

    private val dpi = Px.DEFAULT_DPI // 160f

    @Before
    fun setup() {
        viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
    }

    /**
     * ⓐ [A5 세로, LETTER 세로] — 폭이 다른 두 세로 페이지에서 max 정책이 첫 페이지가 아니라
     * 전 페이지의 max 를 고른다(P7(c) 실증). LETTER(1360.0px)가 A5(932.2835px)보다 넓다.
     *
     * 손 산출(160dpi, ÷5,715): A5 5,328,000/5,715 = 932.2835 / LETTER 7,772,400/5,715 =
     * 1360.0(정확 — 7,772,400 = 5,715 × 1360). 첫 페이지 높이 = A5 7,560,000/5,715 =
     * 1322.8346.
     */
    @Test
    fun computeCumulativeContentWidthPx_pickMaxAcrossDissimilarWidths_notFirstPage() {
        val document = buildDocument(
            PageSize(widthEmu = Emu(5_328_000L), heightEmu = Emu(7_560_000L)), // A5 세로
            PageSize(widthEmu = Emu(7_772_400L), heightEmu = Emu(10_058_400L)) // LETTER 세로
        )

        val widthPx = viewportManager.computeCumulativeContentWidthPx(document, dpi).value
        val firstPageHeightPx = viewportManager.computeFitBoxPx(document, dpi).height.value

        assertThat(widthPx).isWithin(0.01f).of(1360.0f)
        assertThat(firstPageHeightPx).isWithin(0.01f).of(1322.8346f)
    }

    /**
     * ⓑ [A4 세로, A4 wide] — 누적 폭·누적 높이·`pageOriginContentPx` 의 y 성분이 실효 치수로 정합.
     *
     * 손 산출(160dpi): A4 세로 7,560,000/5,715 = 1322.8346, 10,692,000/5,715 = 1870.8661 /
     * A4 wide 10,692,000/5,715 = 1870.8661, 7,560,000/5,715 = 1322.8346. 누적 폭 =
     * max(1322.8346, 1870.8661) = 1870.8661. 누적 높이 = 1870.8661 + 페이지 사이 간격(54,000 / 5,715 = 9.448819) +
     * 1322.8346 = 3203.1496. page2 앞 누적(`pageOriginContentPx` 의 y) = page1 높이 + 간격 = 1880.3150.
     */
    @Test
    fun cumulativeWidthAndHeight_andPageOriginContentPx_matchEffectiveDimensions() {
        val document = buildDocument(
            PageSize(widthEmu = Emu(7_560_000L), heightEmu = Emu(10_692_000L)), // A4 세로
            PageSize(widthEmu = Emu(10_692_000L), heightEmu = Emu(7_560_000L)) // A4 wide
        )

        val widthPx = viewportManager.computeCumulativeContentWidthPx(document, dpi).value
        val heightPx = viewportManager.computeCumulativeContentHeightPx(document, dpi).value
        val page2TopPx = viewportManager.pageOriginContentPx(document, document.pages[1].id, dpi)?.y

        assertThat(widthPx).isWithin(0.01f).of(1870.8661f)
        assertThat(heightPx).isWithin(0.01f).of(3193.7008f + 9.448819f)
        assertThat(page2TopPx).isNotNull()
        assertThat(page2TopPx!!.value).isWithin(0.01f).of(1870.8661f + 9.448819f)
    }

    /**
     * ⓒ/ⓓ — 같은 [A4 세로, A4 wide] 문서에서 `screenPixelToPageLocalEMU` (scale 1, offset 0,
     * pivot 0 — 항등 변환이라 content px == screen px 입력) 이 page2(wide) 대역에서는 X 를
     * clamp 하지 않고, 같은 X 를 page1(세로) 대역에 넣으면 clamp 됨을 단언한다. 이어 그 결과를
     * `pageLocalEmuToScreenPx` 로 되돌려 원 content px 를 복원함으로써(round-trip) forward·
     * inverse 가 같은 실효 치수 기준 위에 있음을 봉인한다.
     *
     * 손 산출: page2 band 진입 시 localPixelY = 2500 − (1870.8661 + 페이지 사이 간격 9.448819) = 619.6850,
     * rawEmuY = 619.6850 × 5,715 = 3,541,500(= 3,595,500 − 간격 54,000) → 버림 3,541,500 (Px.toEmu
     * 는 toLong 버림). page2 는 문서 최대 폭 page 라 원점 X 가 0 이므로
     * rawEmuX = 1800 × 5,715 = 10,287,000(정확) — page2 폭(10,692,000) 안이라 미clamp.
     * 같은 X 를 page1 대역(폭 7,560,000)에 넣으면 page1 원점 X((1870.8661 − 1322.8346) / 2 =
     * 274.01575px → × 5,715 = 1,566,000 EMU)를 EMU 화 이후 감산해 10,287,000 − 1,566,000 =
     * 8,721,000 이 되고, `coerceIn(0, 7,560,000)` 으로 7,560,000 clamp.
     */
    @Test
    fun screenPixelToPageLocalEMU_clampsOnlyOnNarrowerPageBand_andRoundTrips() {
        val document = buildDocument(
            PageSize(widthEmu = Emu(7_560_000L), heightEmu = Emu(10_692_000L)), // A4 세로 (page1)
            PageSize(widthEmu = Emu(10_692_000L), heightEmu = Emu(7_560_000L)) // A4 wide (page2)
        )
        val page1Id = document.pages[0].id
        val page2Id = document.pages[1].id
        val identityState = { TransformState.IDENTITY }
        val zeroPivot = ScreenPxProvider { Px(0f) }

        val hitOnWidePage = viewportManager.screenPixelToPageLocalEMU(
            document = document,
            screenX = Px(1800f),
            screenY = Px(2500f),
            dpi = dpi,
            transformStateProvider = identityState,
            transformOriginScreenXProvider = zeroPivot,
            transformOriginScreenYProvider = zeroPivot
        )
        assertThat(hitOnWidePage).isNotNull()
        assertThat(hitOnWidePage!!.pageId).isEqualTo(page2Id)
        assertThat(hitOnWidePage.point.x).isEqualTo(Emu(10_287_000L))
        assertThat(hitOnWidePage.point.y).isEqualTo(Emu(3_541_500L))

        val hitOnPortraitPage = viewportManager.screenPixelToPageLocalEMU(
            document = document,
            screenX = Px(1800f),
            screenY = Px(500f),
            dpi = dpi,
            transformStateProvider = identityState,
            transformOriginScreenXProvider = zeroPivot,
            transformOriginScreenYProvider = zeroPivot
        )
        assertThat(hitOnPortraitPage).isNotNull()
        assertThat(hitOnPortraitPage!!.pageId).isEqualTo(page1Id)
        assertThat(hitOnPortraitPage.point.x).isEqualTo(Emu(7_560_000L)) // clamp — X 는 page1 폭까지만.

        // ⓔ page1(좁은 page) band 의 in-page(cx 500·1500)·좌측 clamp(cx 100) 판별 leg — 문서
        //   최대 폭(A4 가로 1870.8661px) 중심축 정렬의 page1 원점 X(274.01575px = 1,566,000 EMU,
        //   위 KDoc 손 산출)를 EMU 로 감산(convert-then-subtract)한 값이어야 한다: cx 500 →
        //   2,857,500 − 1,566,000 = 1,291,500 · cx 1500 → 8,572,500 − 1,566,000 = 7,006,500 ·
        //   cx 100 → 571,500 − 1,566,000 < 0 → 0 clamp. cx 1800 leg(위)는 중앙 정렬 후에도
        //   clamp 되어(8,721,000 > page1 폭 7,560,000) 원점 무지 구현도 우연히 통과하므로 판별력이
        //   없다 — 이 leg 들이 그 판별력을 복원한다.
        val hitNearLeftOfPortraitPage = viewportManager.screenPixelToPageLocalEMU(
            document = document,
            screenX = Px(500f),
            screenY = Px(500f),
            dpi = dpi,
            transformStateProvider = identityState,
            transformOriginScreenXProvider = zeroPivot,
            transformOriginScreenYProvider = zeroPivot
        )
        assertThat(hitNearLeftOfPortraitPage).isNotNull()
        assertThat(hitNearLeftOfPortraitPage!!.pageId).isEqualTo(page1Id)
        assertThat(hitNearLeftOfPortraitPage.point.x).isEqualTo(Emu(1_291_500L))

        val hitMidOfPortraitPage = viewportManager.screenPixelToPageLocalEMU(
            document = document,
            screenX = Px(1500f),
            screenY = Px(500f),
            dpi = dpi,
            transformStateProvider = identityState,
            transformOriginScreenXProvider = zeroPivot,
            transformOriginScreenYProvider = zeroPivot
        )
        assertThat(hitMidOfPortraitPage).isNotNull()
        assertThat(hitMidOfPortraitPage!!.pageId).isEqualTo(page1Id)
        assertThat(hitMidOfPortraitPage.point.x).isEqualTo(Emu(7_006_500L))

        val hitLeftGrayOfPortraitPage = viewportManager.screenPixelToPageLocalEMU(
            document = document,
            screenX = Px(100f),
            screenY = Px(500f),
            dpi = dpi,
            transformStateProvider = identityState,
            transformOriginScreenXProvider = zeroPivot,
            transformOriginScreenYProvider = zeroPivot
        )
        assertThat(hitLeftGrayOfPortraitPage).isNotNull()
        assertThat(hitLeftGrayOfPortraitPage!!.pageId).isEqualTo(page1Id)
        assertThat(hitLeftGrayOfPortraitPage.point.x).isEqualTo(Emu(0L)) // 좌측 clamp.

        // ⓓ round-trip — ⓒ page2 결과를 forward 로 되돌려 원 content px 복원.
        val screen = viewportManager.pageLocalEmuToScreenPx(
            document = document,
            pageId = page2Id,
            anchor = PointEMU(hitOnWidePage.point.x, hitOnWidePage.point.y),
            dpi = dpi,
            transformStateProvider = identityState,
            transformOriginScreenXProvider = zeroPivot,
            transformOriginScreenYProvider = zeroPivot
        )
        assertThat(screen).isNotNull()
        assertThat(screen!!.x).isWithin(0.01f).of(1800f)
        assertThat(screen.y).isWithin(0.01f).of(2500f)
    }

    // ==============================
    // Helper
    // ==============================

    /**
     * [sizes] 개수만큼 40mm 여백 PermanentPage 를 순서대로 갖는 Document 를 빌드한다
     * ([ViewportManagerTest] 의 `buildSinglePagePortraitA4Document` 계열과 동형 — P21:
     * 268 이 append 하는 `LayoutEngineV2Fixtures.kt` 는 건드리지 않고 본 파일 안에 지역 헬퍼로
     * 둔다).
     */
    private fun buildDocument(vararg sizes: PageSize): Document {
        val pages = sizes.map { size ->
            val run = Run(id = RunId.generate(), text = "", format = TextFormat())
            val paragraph = Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = listOf(run))
            val flow = TextFlow(paragraphs = listOf(paragraph))
            PermanentPage(
                id = PageId.generate(),
                pageSettings = PageSettings(pageSize = size, margins = PageMargins.DEFAULT_40MM),
                overlays = emptyList(),
                flow = flow,
                ephemeralPageIds = emptyList()
            )
        }
        return Document(id = DocumentId.generate(), pages = pages, metadata = null)
    }
}
