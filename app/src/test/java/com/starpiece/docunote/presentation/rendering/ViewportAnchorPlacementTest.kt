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
import com.starpiece.docunote.domain.layout.ViewportAnchor
import com.starpiece.docunote.domain.layout.model.PointEMU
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
            point = PointEMU(3_780_000L, 2_000_000L)
        )

        val result = viewportManager.computeInitialTransform(document, VIEWPORT, DPI, anchor)

        assertThat(result.scale).isWithin(SCALE_TOLERANCE).of(0.688451f)
        assertThat(result.offsetX).isWithin(PX_TOLERANCE).of(-338.582677f)
        assertThat(result.offsetY).isWithin(PX_TOLERANCE).of(3391.688539f)
    }

    /** pageId 가 문서에 없으면 pageIndex 폴백으로 pageId 로 해상했을 때와 동일한 결과에 수렴한다. */
    @Test
    fun `computeInitialTransform falls back to pageIndex when pageId is absent`() {
        val document = buildF5Document()
        val anchor = ViewportAnchor(
            pageId = PageId.generate(),
            pageIndex = 2,
            point = PointEMU(3_780_000L, 2_000_000L)
        )

        val result = viewportManager.computeInitialTransform(document, VIEWPORT, DPI, anchor)

        assertThat(result.scale).isWithin(SCALE_TOLERANCE).of(0.688451f)
        assertThat(result.offsetX).isWithin(PX_TOLERANCE).of(-338.582677f)
        assertThat(result.offsetY).isWithin(PX_TOLERANCE).of(3391.688539f)
    }

    /** pageId 부재 + pageIndex 가 문서 범위를 넘으면 마지막 페이지로 clamp 된다. */
    @Test
    fun `computeInitialTransform clamps out-of-range pageIndex to last page`() {
        val document = buildF5Document()
        val anchor = ViewportAnchor(
            pageId = PageId.generate(),
            pageIndex = 99,
            point = PointEMU(3_780_000L, 2_000_000L)
        )

        val result = viewportManager.computeInitialTransform(document, VIEWPORT, DPI, anchor)

        assertThat(result.scale).isWithin(SCALE_TOLERANCE).of(0.688451f)
        assertThat(result.offsetX).isWithin(PX_TOLERANCE).of(-338.582677f)
        assertThat(result.offsetY).isWithin(PX_TOLERANCE).of(7133.420822f)
    }

    /**
     * 앵커 point 가 페이지 높이를 넘으면 그 페이지 사각형으로 clamp 되고, 세로(주축) 성분은 다시
     * page 높이에서 content 1 px(5,715 EMU @160dpi) 안쪽까지로 잘린다 — 끝 변의 점이 다음 page
     * 원점과 겹치지 않게 한다.
     */
    @Test
    fun `computeInitialTransform clamps anchor point exceeding page height`() {
        val document = buildF5Document()
        val anchor = ViewportAnchor(
            pageId = document.pages[2].id,
            pageIndex = 2,
            point = PointEMU(3_780_000L, 20_000_000L)
        )

        val result = viewportManager.computeInitialTransform(document, VIEWPORT, DPI, anchor)

        assertThat(result.scale).isWithin(SCALE_TOLERANCE).of(0.688451f)
        assertThat(result.offsetX).isWithin(PX_TOLERANCE).of(-338.582677f)
        // y = min(10,692,000, 10,692,000 − 5,715) = 10,686,285 EMU = 1869.866142 px,
        // content y = page2 원점 3741.732283 + 1869.866142 = 5611.598425,
        // offsetY = 5611.598425 − Py 700 = 4911.598425 (주축 밴드 [−700, 9354.330709 − 700] 안).
        assertThat(result.offsetY).isWithin(PX_TOLERANCE).of(4911.598425f)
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
            point = PointEMU(3_780_000L, 10_000_000L)
        )

        val result = viewportManager.computeInitialTransform(document, VIEWPORT, DPI, anchor)

        assertThat(result.scale).isWithin(SCALE_TOLERANCE).of(0.688451f)
        assertThat(result.offsetX).isWithin(PX_TOLERANCE).of(-338.582677f)
        // content y = page4 원점 4·1870.866142 = 7483.464567 + 10,000,000/5,715 = 1749.781277
        //   → 9233.245844, offsetY = 9233.245844 − Py 700 = 8533.245844
        //   (주축 상한 C − Py = 9354.330709 − 700 = 8654.330709 아래 — clamp 미개입).
        assertThat(result.offsetY).isWithin(PX_TOLERANCE).of(8533.245844f)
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
        assertThat(result.offsetX).isWithin(PX_TOLERANCE).of(-338.582677f)
        // fit 상자 중앙 offsetY = (1870.866142 − 1400)/2 = 235.433071 — 주축 밴드
        // [−700, 8654.330709] 안이라 clamp 미개입(첫 페이지가 세로 가운데).
        assertThat(result.offsetY).isWithin(PX_TOLERANCE).of(235.433071f)
    }

    /** 문서 최대 폭이 viewport 대비 매우 넓어 fit scale 이 하한(0.25)에 걸리는 경우, 가로 앵커가 살아남는다. */
    @Test
    fun `computeInitialTransform preserves anchor horizontal position when fit scale hits floor`() {
        val document = buildFWideDocument()
        val anchor = ViewportAnchor(
            pageId = document.pages[0].id,
            pageIndex = 0,
            point = PointEMU(25_717_500L, 5_346_000L)
        )

        val result = viewportManager.computeInitialTransform(document, VIEWPORT, DPI, anchor)

        assertThat(result.scale).isWithin(SCALE_TOLERANCE).of(0.25f)
        assertThat(result.offsetX).isWithin(PX_TOLERANCE).of(3500.0f)
    }

    // ==============================
    // captureViewportAnchor
    // ==============================

    /** 화면 중앙 pivot 이 가리키는 페이지 지점을 그대로 캡처한다. */
    @Test
    fun `captureViewportAnchor resolves the page point under the viewport center`() {
        val document = buildF5Document()
        val transform = TransformState(scale = 2.0f, offsetX = -300f, offsetY = 3000f)

        val anchor = viewportManager.captureViewportAnchor(document, transform, VIEWPORT, DPI)

        assertThat(anchor).isNotNull()
        assertThat(anchor!!.pageId).isEqualTo(document.pages[1].id)
        assertThat(anchor.pageIndex).isEqualTo(1)
        assertThat(abs(anchor.point.x - 4_000_500L)).isAtMost(EMU_TOLERANCE)
        assertThat(abs(anchor.point.y - 10_453_500L)).isAtMost(EMU_TOLERANCE)
    }

    /** pageId 로 해상한 앵커 배치를 그대로 캡처하면 원 앵커로 세로 왕복한다(가로는 clamp 수렴이라 페이지 중앙). */
    @Test
    fun `captureViewportAnchor round-trips the vertical component of an anchor placement`() {
        val document = buildF5Document()
        val anchor = ViewportAnchor(
            pageId = document.pages[2].id,
            pageIndex = 2,
            point = PointEMU(3_780_000L, 2_000_000L)
        )
        val placed = viewportManager.computeInitialTransform(document, VIEWPORT, DPI, anchor)

        val recaptured = viewportManager.captureViewportAnchor(document, placed, VIEWPORT, DPI)

        assertThat(recaptured).isNotNull()
        assertThat(recaptured!!.pageId).isEqualTo(document.pages[2].id)
        assertThat(recaptured.pageIndex).isEqualTo(2)
        assertThat(abs(recaptured.point.x - 3_780_000L)).isAtMost(EMU_TOLERANCE)
        assertThat(abs(recaptured.point.y - 2_000_000L)).isAtMost(EMU_TOLERANCE)
    }

    /**
     * 폭이 다른 페이지가 섞인 문서를 확대해 viewport 중앙이 좁은 페이지 옆 회색 여백에
     * 있으면, 캡처된 X 는 그 페이지 사각형 경계(0)로 clamp 된다(가로 clamp 특성 고정).
     */
    @Test
    fun `captureViewportAnchor clamps X to page rect when viewport center is over gray margin`() {
        val document = buildFMixDocument()
        val transform = TransformState(scale = 4.0f, offsetX = -750f, offsetY = 1300f)

        val anchor = viewportManager.captureViewportAnchor(document, transform, VIEWPORT, DPI)

        assertThat(anchor).isNotNull()
        assertThat(anchor!!.pageId).isEqualTo(document.pages[1].id)
        assertThat(anchor.pageIndex).isEqualTo(1)
        assertThat(anchor.point.x).isEqualTo(0L)
        assertThat(abs(anchor.point.y - 3_870_000L)).isAtMost(EMU_TOLERANCE)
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
        val transform = TransformState(scale = 2.0f, offsetX = -300f, offsetY = 3000f)

        val anchor = viewportManager.captureViewportAnchorOn(document, document.pages[1].id, transform, VIEWPORT, DPI)

        assertThat(anchor).isNotNull()
        assertThat(anchor!!.pageId).isEqualTo(document.pages[1].id)
        assertThat(anchor.pageIndex).isEqualTo(1)
        assertThat(abs(anchor.point.x - 4_000_500L)).isAtMost(EMU_TOLERANCE)
        assertThat(abs(anchor.point.y - 10_453_500L)).isAtMost(EMU_TOLERANCE)
    }

    /**
     * 화면 중앙이 좁은 페이지 옆 회색 여백이면 [captureViewportAnchor] 는 X 를 페이지 경계(0)로
     * 자르지만, 지정 페이지 캡처는 자르지 않는다 — 배치 쪽이 clamp 하므로 캡처는 화면 중앙 그대로를
     * 나른다.
     */
    @Test
    fun `captureViewportAnchorOn keeps the unclamped point when the center is over gray margin`() {
        val document = buildFMixDocument()
        val transform = TransformState(scale = 4.0f, offsetX = -750f, offsetY = 1300f)

        val anchor = viewportManager.captureViewportAnchorOn(document, document.pages[1].id, transform, VIEWPORT, DPI)

        assertThat(anchor).isNotNull()
        assertThat(anchor!!.pageId).isEqualTo(document.pages[1].id)
        assertThat(anchor.point.x).isLessThan(0L)
        assertThat(abs(anchor.point.y - 3_870_000L)).isAtMost(EMU_TOLERANCE)
    }

    /** 지정 페이지 캡처를 같은 문서 · 같은 배율로 중앙 배치하면 원래 화면 중앙 점으로 왕복한다. */
    @Test
    fun `captureViewportAnchorOn round-trips through computeAnchorCenteredTransform`() {
        val document = buildF5Document()
        val transform = TransformState(scale = 2.0f, offsetX = -300f, offsetY = 3000f)
        val anchor = viewportManager.captureViewportAnchorOn(document, document.pages[1].id, transform, VIEWPORT, DPI)!!

        val placed = viewportManager.computeAnchorCenteredTransform(document, anchor, transform.scale, VIEWPORT, DPI)
        val recaptured = viewportManager.captureViewportAnchorOn(document, document.pages[1].id, placed, VIEWPORT, DPI)!!

        assertThat(abs(recaptured.point.x - anchor.point.x)).isAtMost(EMU_TOLERANCE)
        assertThat(abs(recaptured.point.y - anchor.point.y)).isAtMost(EMU_TOLERANCE)
    }

    /** 대조 — 문서에 없는 페이지 · 측정 전 viewport 는 null. */
    @Test
    fun `captureViewportAnchorOn returns null for an absent page or before measurement`() {
        val document = buildF5Document()
        val transform = TransformState(scale = 2.0f, offsetX = -300f, offsetY = 3000f)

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
        margins = PageMargins(left = 914_400L, top = 914_400L, right = 914_400L, bottom = 914_400L)
    )

    /** F-wide — [CUSTOM 1500×297mm, A4 세로]. 문서 최대 폭이 viewport 대비 매우 넓다. */
    private fun buildFWideDocument(): Document = buildDocumentOfSizes(
        listOf(
            PageSize(widthEmu = 54_000_000L, heightEmu = 10_692_000L),
            PageSize.A4
        )
    )

    /** F-mix — [A4 가로, A4 세로]. 이종 폭 문서 — 세로 페이지가 더 좁다. */
    private fun buildFMixDocument(): Document = buildDocumentOfSizes(
        listOf(
            PageSize(widthEmu = 10_692_000L, heightEmu = 7_560_000L),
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
                format = SimpleTextFormat().toTextFormat()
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
