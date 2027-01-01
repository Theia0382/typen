package com.starpiece.typen.core.rendering

import com.starpiece.typen.document.Emu
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.PointEMU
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
import com.starpiece.typen.viewport.TransformState
import com.starpiece.typen.viewport.ViewportAnchor
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.math.abs

/**
 * [ViewportAnchor] 를 입력받는 [ViewportManagerImpl.computeInitialTransform] 목표점 교체와
 * [ViewportManagerImpl.captureViewportAnchor] · [ViewportManagerImpl.captureViewportAnchorOn] 캡처
 * 산식의 순수 함수 테스트.
 *
 * 오라클은 EMU 리터럴에서 손 계산한 독립값이다 — production 산식을 재호출해 기대값을 만들지
 * 않는다. 허용 오차: px ±0.01 · scale ±0.001(순수 산식), EMU ±10(1 px = 5,715 EMU @160dpi).
 *
 * 이웃한 page 사이에는 주축 간격 1.5mm = 54,000 EMU(= 54,000 / 5,715 = 9.448819 px @160dpi)이 있다 — page k 원점 Y =
 * k × (page 높이 + 9.448819), 주축 누적 길이 = page 높이 합 + 9.448819 × (page 수 − 1).
 */
@RunWith(RobolectricTestRunner::class)
class ViewportAnchorPlacementTest : BaseTest() {

    private lateinit var viewportManager: ViewportManagerImpl

    @Before
    fun setup() {
        viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
    }

    companion object {
        private const val DPI = 160f
        private val VIEWPORT = IntSize(width = 2000, height = 1400)
        private const val PX_TOLERANCE = 0.01f
        private const val SCALE_TOLERANCE = 0.001f
        private const val EMU_TOLERANCE = 10L
    }

    // ==============================
    // computeInitialTransform — 앵커 목표점
    // ==============================

    /** 앵커가 해상되면 목표점이 첫 페이지 중앙 대신 앵커 지점이 된다. */
    @Test
    fun `computeInitialTransform targets anchor point when anchor resolves by pageId`() {
        val document = buildF5Document()
        val anchor = ViewportAnchor(
            pageId = document.pages[2].id,
            pageIndex = 2,
            point = PointEMU(Emu(3_780_000L), Emu(2_000_000L))
        )

        val result = viewportManager.computeInitialTransform(document, VIEWPORT, DPI, anchor)

        assertThat(result.scale).isWithin(SCALE_TOLERANCE).of(0.688451f)
        assertThat(result.offsetX.value).isWithin(PX_TOLERANCE).of(-338.582677f)
        // content y = page2 원점 2·(1870.866142 + 9.448819) = 3760.629921 + 2,000,000/5,715 = 349.956255
        //   → 4110.586176, offsetY = 4110.586176 − Py 700 = 3410.586176.
        assertThat(result.offsetY.value).isWithin(PX_TOLERANCE).of(3410.586176f)
    }

    /** pageId 가 문서에 없으면 pageIndex 폴백으로 pageId 로 해상했을 때와 동일한 결과에 수렴한다. */
    @Test
    fun `computeInitialTransform falls back to pageIndex when pageId is absent`() {
        val document = buildF5Document()
        val anchor = ViewportAnchor(
            pageId = PageId.generate(),
            pageIndex = 2,
            point = PointEMU(Emu(3_780_000L), Emu(2_000_000L))
        )

        val result = viewportManager.computeInitialTransform(document, VIEWPORT, DPI, anchor)

        assertThat(result.scale).isWithin(SCALE_TOLERANCE).of(0.688451f)
        assertThat(result.offsetX.value).isWithin(PX_TOLERANCE).of(-338.582677f)
        assertThat(result.offsetY.value).isWithin(PX_TOLERANCE).of(3410.586176f)
    }

    /** pageId 부재 + pageIndex 가 문서 범위를 넘으면 마지막 페이지로 clamp 된다. */
    @Test
    fun `computeInitialTransform clamps out-of-range pageIndex to last page`() {
        val document = buildF5Document()
        val anchor = ViewportAnchor(
            pageId = PageId.generate(),
            pageIndex = 99,
            point = PointEMU(Emu(3_780_000L), Emu(2_000_000L))
        )

        val result = viewportManager.computeInitialTransform(document, VIEWPORT, DPI, anchor)

        assertThat(result.scale).isWithin(SCALE_TOLERANCE).of(0.688451f)
        assertThat(result.offsetX.value).isWithin(PX_TOLERANCE).of(-338.582677f)
        // 마지막 page(4) 원점 4·(1870.866142 + 9.448819) = 7521.259843 + 349.956255 − Py 700 = 7171.216098.
        assertThat(result.offsetY.value).isWithin(PX_TOLERANCE).of(7171.216098f)
    }

    /**
     * 앵커 point 가 페이지 높이를 넘으면 그 페이지 사각형으로 clamp 되고, 세로(주축) 성분은 다시
     * page 높이에서 content 1 px(5,715 EMU @160dpi) 안쪽까지로 잘린다 — 끝 변의 점이 그 page 소속 띠
     * 경계(다음 page 와의 간격 중간점)에 붙어 float 반올림으로 다른 page 소속이 되지 않게 한다.
     */
    @Test
    fun `computeInitialTransform clamps anchor point exceeding page height`() {
        val document = buildF5Document()
        val anchor = ViewportAnchor(
            pageId = document.pages[2].id,
            pageIndex = 2,
            point = PointEMU(Emu(3_780_000L), Emu(20_000_000L))
        )

        val result = viewportManager.computeInitialTransform(document, VIEWPORT, DPI, anchor)

        assertThat(result.scale).isWithin(SCALE_TOLERANCE).of(0.688451f)
        assertThat(result.offsetX.value).isWithin(PX_TOLERANCE).of(-338.582677f)
        // y = min(10,692,000, 10,692,000 − 5,715) = 10,686,285 EMU = 1869.866142 px,
        // content y = page2 원점 2·(1870.866142 + 9.448819) = 3760.629921 + 1869.866142 = 5630.496063,
        // offsetY = 5630.496063 − Py 700 = 4930.496063 (주축 밴드 [−700, 9392.125985 − 700] 안 —
        // C = 5·1870.866142 + 4·9.448819 = 9392.125985).
        assertThat(result.offsetY.value).isWithin(PX_TOLERANCE).of(4930.496063f)
    }

    /**
     * 마지막 페이지 하단 근처 앵커도 화면 세로 중앙에 그대로 놓인다 — 주축 clamp 밴드
     * `[−Py, C − Py]` 는 화면 중앙이 문서 안이기만 하면 되므로 문서 끝 근처 앵커를 끌어올리지 않는다.
     */
    @Test
    fun `computeInitialTransform centers anchor near last page end without clamp`() {
        val document = buildF5Document()
        val anchor = ViewportAnchor(
            pageId = document.pages[4].id,
            pageIndex = 4,
            point = PointEMU(Emu(3_780_000L), Emu(10_000_000L))
        )

        val result = viewportManager.computeInitialTransform(document, VIEWPORT, DPI, anchor)

        assertThat(result.scale).isWithin(SCALE_TOLERANCE).of(0.688451f)
        assertThat(result.offsetX.value).isWithin(PX_TOLERANCE).of(-338.582677f)
        // content y = page4 원점 4·(1870.866142 + 9.448819) = 7521.259843 + 10,000,000/5,715 = 1749.781277
        //   → 9271.041120, offsetY = 9271.041120 − Py 700 = 8571.041120
        //   (주축 상한 C − Py = 9392.125985 − 700 = 8692.125985 아래 — clamp 미개입).
        assertThat(result.offsetY.value).isWithin(PX_TOLERANCE).of(8571.041120f)
    }

    /**
     * 대조 — anchor = null 은 앵커 없는 현행 fit-whole(첫 페이지 중앙) 과 일치한다. 기대값은
     * F5 EMU 로부터 독립 계산한 리터럴이며, anchor 를 생략한 호출과의 `==` 비교가 아니다(같은
     * 코드 경로의 자기 비교는 판별력이 없다).
     */
    @Test
    fun `computeInitialTransform with null anchor matches independent fit-whole literal`() {
        val document = buildF5Document()

        val result = viewportManager.computeInitialTransform(document, VIEWPORT, DPI, anchor = null)

        assertThat(result.scale).isWithin(SCALE_TOLERANCE).of(0.688451f)
        assertThat(result.offsetX.value).isWithin(PX_TOLERANCE).of(-338.582677f)
        // fit 상자 중앙 offsetY = (1870.866142 − 1400)/2 = 235.433071 — 주축 밴드
        // [−700, 8692.125985] 안이라 clamp 미개입(첫 페이지가 세로 가운데).
        assertThat(result.offsetY.value).isWithin(PX_TOLERANCE).of(235.433071f)
    }

    /** 문서 최대 폭이 viewport 대비 매우 넓어 fit scale 이 하한(0.25)에 걸리는 경우, 가로 앵커가 살아남는다. */
    @Test
    fun `computeInitialTransform preserves anchor horizontal position when fit scale hits floor`() {
        val document = buildFWideDocument()
        val anchor = ViewportAnchor(
            pageId = document.pages[0].id,
            pageIndex = 0,
            point = PointEMU(Emu(25_717_500L), Emu(5_346_000L))
        )

        val result = viewportManager.computeInitialTransform(document, VIEWPORT, DPI, anchor)

        assertThat(result.scale).isWithin(SCALE_TOLERANCE).of(0.25f)
        assertThat(result.offsetX.value).isWithin(PX_TOLERANCE).of(3500.0f)
    }

    // ==============================
    // captureViewportAnchor
    // ==============================

    /**
     * 화면 중앙 pivot 이 가리키는 페이지 지점을 그대로 캡처한다. 화면 중앙 content = (−300 + 1000, 3000 + 700) =
     * (700, 3700) → page 1(원점 Y 1870.866142 + 9.448819 = 1880.314961) 의 (700 × 5,715, (3700 − 1880.314961) × 5,715) =
     * (4,000,500, 10,399,500) EMU(= 간격 없는 값 10,453,500 − 간격 54,000).
     */
    @Test
    fun `captureViewportAnchor resolves the page point under the viewport center`() {
        val document = buildF5Document()
        val transform = TransformState(scale = 2.0f, offsetX = Px(-300f), offsetY = Px(3000f))

        val anchor = viewportManager.captureViewportAnchor(document, transform, VIEWPORT, DPI)

        assertThat(anchor).isNotNull()
        assertThat(anchor!!.pageId).isEqualTo(document.pages[1].id)
        assertThat(anchor.pageIndex).isEqualTo(1)
        assertThat(abs((anchor.point.x - Emu(4_000_500L)).value)).isAtMost(EMU_TOLERANCE)
        assertThat(abs((anchor.point.y - Emu(10_399_500L)).value)).isAtMost(EMU_TOLERANCE)
    }

    /** pageId 로 해상한 앵커 배치를 그대로 캡처하면 원 앵커로 세로 왕복한다(가로는 clamp 수렴이라 페이지 중앙). */
    @Test
    fun `captureViewportAnchor round-trips the vertical component of an anchor placement`() {
        val document = buildF5Document()
        val anchor = ViewportAnchor(
            pageId = document.pages[2].id,
            pageIndex = 2,
            point = PointEMU(Emu(3_780_000L), Emu(2_000_000L))
        )
        val placed = viewportManager.computeInitialTransform(document, VIEWPORT, DPI, anchor)

        val recaptured = viewportManager.captureViewportAnchor(document, placed, VIEWPORT, DPI)

        assertThat(recaptured).isNotNull()
        assertThat(recaptured!!.pageId).isEqualTo(document.pages[2].id)
        assertThat(recaptured.pageIndex).isEqualTo(2)
        assertThat(abs((recaptured.point.x - Emu(3_780_000L)).value)).isAtMost(EMU_TOLERANCE)
        assertThat(abs((recaptured.point.y - Emu(2_000_000L)).value)).isAtMost(EMU_TOLERANCE)
    }

    /**
     * 폭이 다른 페이지가 섞인 문서를 확대해 viewport 중앙이 좁은 페이지 옆 회색 여백에
     * 있으면, 캡처된 X 는 그 페이지 사각형 경계(0)로 clamp 된다(가로 clamp 특성 고정). 세로는 화면 중앙 content
     * y 1300 + 700 = 2000 − page 1 원점 Y(1322.8346 + 9.448819) = 667.7165 px = 11,430,000 − 7,560,000 − 54,000 =
     * 3,816,000 EMU.
     */
    @Test
    fun `captureViewportAnchor clamps X to page rect when viewport center is over gray margin`() {
        val document = buildFMixDocument()
        val transform = TransformState(scale = 4.0f, offsetX = Px(-750f), offsetY = Px(1300f))

        val anchor = viewportManager.captureViewportAnchor(document, transform, VIEWPORT, DPI)

        assertThat(anchor).isNotNull()
        assertThat(anchor!!.pageId).isEqualTo(document.pages[1].id)
        assertThat(anchor.pageIndex).isEqualTo(1)
        assertThat(anchor.point.x).isEqualTo(Emu(0L))
        assertThat(abs((anchor.point.y - Emu(3_816_000L)).value)).isAtMost(EMU_TOLERANCE)
    }

    /** 대조 — 측정 전(0x0) viewport 는 캡처를 방어적으로 null 강등한다. */
    @Test
    fun `captureViewportAnchor returns null before measurement`() {
        val document = buildF5Document()

        val anchor = viewportManager.captureViewportAnchor(
            document,
            TransformState.IDENTITY,
            IntSize(width = 0, height = 0),
            DPI
        )

        assertThat(anchor).isNull()
    }

    // ==============================
    // captureViewportAnchorOn — 지정 페이지 기준 캡처 (페이지 명령 뒤 화면 유지)
    // ==============================

    /** 화면 중앙을 품은 페이지를 지정하면 [captureViewportAnchor] 와 같은 페이지 · 같은 점이다. */
    @Test
    fun `captureViewportAnchorOn on the page under the center matches the center point`() {
        val document = buildF5Document()
        val transform = TransformState(scale = 2.0f, offsetX = Px(-300f), offsetY = Px(3000f))

        val anchor = viewportManager.captureViewportAnchorOn(document, document.pages[1].id, transform, VIEWPORT, DPI)

        assertThat(anchor).isNotNull()
        assertThat(anchor!!.pageId).isEqualTo(document.pages[1].id)
        assertThat(anchor.pageIndex).isEqualTo(1)
        assertThat(abs((anchor.point.x - Emu(4_000_500L)).value)).isAtMost(EMU_TOLERANCE)
        assertThat(abs((anchor.point.y - Emu(10_399_500L)).value)).isAtMost(EMU_TOLERANCE)
    }

    /**
     * 화면 중앙이 좁은 페이지 옆 회색 여백이면 [captureViewportAnchor] 는 X 를 페이지 경계(0)로
     * 자르지만, 지정 페이지 캡처는 자르지 않는다 — 배치 쪽이 clamp 하므로 캡처는 화면 중앙 그대로를
     * 나른다.
     */
    @Test
    fun `captureViewportAnchorOn keeps the unclamped point when the center is over gray margin`() {
        val document = buildFMixDocument()
        val transform = TransformState(scale = 4.0f, offsetX = Px(-750f), offsetY = Px(1300f))

        val anchor = viewportManager.captureViewportAnchorOn(document, document.pages[1].id, transform, VIEWPORT, DPI)

        assertThat(anchor).isNotNull()
        assertThat(anchor!!.pageId).isEqualTo(document.pages[1].id)
        assertThat(anchor.point.x.value).isLessThan(0L)
        assertThat(abs((anchor.point.y - Emu(3_816_000L)).value)).isAtMost(EMU_TOLERANCE)
    }

    /** 지정 페이지 캡처를 같은 문서 · 같은 배율로 중앙 배치하면 원래 화면 중앙 점으로 왕복한다. */
    @Test
    fun `captureViewportAnchorOn round-trips through computeAnchorCenteredTransform`() {
        val document = buildF5Document()
        val transform = TransformState(scale = 2.0f, offsetX = Px(-300f), offsetY = Px(3000f))
        val anchor = viewportManager.captureViewportAnchorOn(document, document.pages[1].id, transform, VIEWPORT, DPI)!!

        val placed = viewportManager.computeAnchorCenteredTransform(document, anchor, transform.scale, VIEWPORT, DPI)
        val recaptured = viewportManager.captureViewportAnchorOn(document, document.pages[1].id, placed, VIEWPORT, DPI)!!

        assertThat(abs((recaptured.point.x - anchor.point.x).value)).isAtMost(EMU_TOLERANCE)
        assertThat(abs((recaptured.point.y - anchor.point.y).value)).isAtMost(EMU_TOLERANCE)
    }

    /** 대조 — 문서에 없는 페이지 · 측정 전 viewport 는 null. */
    @Test
    fun `captureViewportAnchorOn returns null for an absent page or before measurement`() {
        val document = buildF5Document()
        val transform = TransformState(scale = 2.0f, offsetX = Px(-300f), offsetY = Px(3000f))

        assertThat(viewportManager.captureViewportAnchorOn(document, PageId.generate(), transform, VIEWPORT, DPI)).isNull()
        assertThat(
            viewportManager.captureViewportAnchorOn(document, document.pages[1].id, transform, IntSize(0, 0), DPI)
        ).isNull()
    }

    // ==============================
    // Fixtures
    // ==============================

    /** F5 — A4 세로 5장, 사방 914,400 EMU(1인치) 여백. */
    private fun buildF5Document(): Document = buildDocumentOfSizes(
        List(5) { PageSize.A4 },
        margins = PageMargins(left = Emu(914_400L), top = Emu(914_400L), right = Emu(914_400L), bottom = Emu(914_400L))
    )

    /** F-wide — [CUSTOM 1500×297mm, A4 세로]. 문서 최대 폭이 viewport 대비 매우 넓다. */
    private fun buildFWideDocument(): Document = buildDocumentOfSizes(
        listOf(
            PageSize(widthEmu = Emu(54_000_000L), heightEmu = Emu(10_692_000L)),
            PageSize.A4
        )
    )

    /** F-mix — [A4 가로, A4 세로]. 이종 폭 문서 — 세로 페이지가 더 좁다. */
    private fun buildFMixDocument(): Document = buildDocumentOfSizes(
        listOf(
            PageSize(widthEmu = Emu(10_692_000L), heightEmu = Emu(7_560_000L)),
            PageSize.A4
        )
    )

    /** [sizes] 순서대로 PermanentPage 를 갖는 문서 — 각 page 1 문단(빈 Run). */
    private fun buildDocumentOfSizes(
        sizes: List<PageSize>,
        margins: PageMargins = PageMargins.DEFAULT_40MM
    ): Document {
        fun buildPage(size: PageSize): PermanentPage {
            val run = Run(
                id = RunId.generate(),
                text = "",
                format = TextFormat()
            )
            val paragraph = Paragraph(
                id = ParagraphId.generate(),
                format = ParagraphFormat(),
                runs = listOf(run)
            )
            val flow = TextFlow(paragraphs = listOf(paragraph))
            return PermanentPage(
                id = PageId.generate(),
                pageSettings = PageSettings(pageSize = size, margins = margins),
                overlays = emptyList(),
                flow = flow,
                ephemeralPageIds = emptyList()
            )
        }
        return Document(
            id = DocumentId.generate(),
            pages = sizes.map { buildPage(it) },
            metadata = null
        )
    }
}
