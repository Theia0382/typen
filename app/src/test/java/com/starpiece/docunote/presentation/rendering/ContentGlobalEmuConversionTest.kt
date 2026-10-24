package com.starpiece.docunote.presentation.rendering

import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageElement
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
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.layout.ViewportPivot
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.starpiece.docunote.testMedia
import com.starpiece.docunote.testImage

/**
 * `screenPixelToContentGlobalEMU`(inverse) + `pageLocalToContentGlobalEMU`(forward) —
 * content-global unzoomed EMU 변환 단위 검증.
 *
 * 네 성질을 봉인한다:
 * - **연속성**: page 경계를 넘는 screen pixel 이 좌표공간 전환 없이 단조 연속 EMU 를 낸다
 *   (per-page banding 이 있는 `screenPixelToPageLocalEMU` 는 경계에서 pageId 전환 + local Y
 *   리셋으로 불연속임을 대비 관측).
 * - **round-trip**: forward(`pageLocalToContentGlobalEMU`) ∘ inverse 산출점이 inverse
 *   (`screenPixelToContentGlobalEMU`) 와 동일 content-global EMU 를 복원 (cumulativeTop 대칭).
 * - **clamp 미적용**: page 폭을 넘는 X 가 `pageWidthEmu` 로 절단되지 않고 raw EMU 유지
 *   (page-local 변환의 clamp 와 대비).
 * - **null 경계**: 빈 pages 만 null. 문서 위 · 아래 밖도 연속 좌표(음수 Y · 문서 높이 이상 Y)다.
 *
 * **replica 금지**: 합성 forward 산식(cumulativeTop + pivot 산술)을 테스트에서 재유도하지 않는다.
 * 역함수 합성 round-trip · 구조적 대비(new vs 기존 page-local) · 원자 [CoordinateSystem] oracle
 * 만 사용한다.
 */
@RunWith(RobolectricTestRunner::class)
class ContentGlobalEmuConversionTest : BaseTest() {

    private lateinit var viewportManager: ViewportManagerImpl

    private val dpi = CoordinateSystem.DEFAULT_DPI

    /** scale = 1.0 → screenToContent 이 identity (pivot 항 0) — screen pixel == content 좌표. */
    private val identity = TransformState.IDENTITY

    @Before
    fun setup() {
        viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
    }

    // ==============================
    // 연속성 — page 경계 무전환 단조 EMU
    // ==============================

    /**
     * A4→A5 이종 두 page 경계를 넘는 두 screen pixel 이 content-global EMU 에서 단조 연속.
     * 동일 지점에서 `screenPixelToPageLocalEMU` 는 pageId 전환 + local Y 리셋(불연속)임을 대비 관측.
     */
    @Test
    fun `screenPixelToContentGlobalEMU stays continuous across page boundary`() {
        val document = twoPageDocument(PageSize.A4, PageSize.A5)
        val page0HeightPx = CoordinateSystem.emuToPixel(PageSize.A4.heightEmu, dpi)
        val delta = 500f
        val cx = 300f
        val below = page0HeightPx - delta
        val above = page0HeightPx + delta

        val globalLow = globalAt(document, cx, below)
        val globalHigh = globalAt(document, cx, above)
        assertThat(globalLow).isNotNull()
        assertThat(globalHigh).isNotNull()

        // 단조 증가 — 경계에서 0 으로 리셋되지 않음.
        assertThat(globalHigh!!.y).isGreaterThan(globalLow!!.y)
        // 증분이 한 page 높이보다 훨씬 작음 — full-page jump 부재 (연속성 구조 단언).
        val onePageEmu = CoordinateSystem.pixelToEMU(page0HeightPx, dpi)
        assertThat(globalHigh.y - globalLow.y).isLessThan(onePageEmu)

        // 대비: 기존 page-local 변환은 동일 경계에서 pageId 전환 + local Y 리셋 (불연속).
        val localLow = localAt(document, cx, below)
        val localHigh = localAt(document, cx, above)
        assertThat(localLow!!.pageId).isEqualTo(document.pages[0].id)
        assertThat(localHigh!!.pageId).isEqualTo(document.pages[1].id)
        assertThat(localHigh.point.y).isLessThan(localLow.point.y)
    }

    // ==============================
    // round-trip — forward ∘ inverse cumulativeTop 대칭
    // ==============================

    /**
     * 두 번째 page (cumulativeTop > 0) strict-interior 지점: 기존 inverse 로 얻은 page-local hit 을
     * forward(`pageLocalToContentGlobalEMU`) 로 content-global 화하면 동일 pixel 의 inverse
     * (`screenPixelToContentGlobalEMU`) 와 동일 content-global EMU 를 복원한다.
     */
    @Test
    fun `pageLocalToContentGlobalEMU forward matches inverse on second page`() {
        val document = twoPageDocument(PageSize.A4, PageSize.A5)
        val viewportSize = IntSize(width = 2330, height = 1494)
        val pivot = ViewportPivot.center(viewportSize)
        val state = TransformState(scale = 0.5f, offsetX = -7.52f, offsetY = 890.01f)

        // 두 번째 page 내부(strict-interior, X·Y 모두 clamp 정의역 안)를 가리키는 screen px.
        val screenX = 786f
        val screenY = 1000f

        val localHit = viewportManager.screenPixelToPageLocalEMU(
            document = document,
            screenX = screenX,
            screenY = screenY,
            dpi = dpi,
            transformStateProvider = { state },
            transformOriginScreenXProvider = { pivot.x },
            transformOriginScreenYProvider = { pivot.y }
        )
        assertThat(localHit).isNotNull()
        assertThat(localHit!!.pageId).isEqualTo(document.pages[1].id)

        val forwardGlobal = viewportManager.pageLocalToContentGlobalEMU(
            document = document,
            pageId = localHit.pageId,
            localPoint = localHit.point,
            dpi = dpi
        )
        val inverseGlobal = viewportManager.screenPixelToContentGlobalEMU(
            document = document,
            screenX = screenX,
            screenY = screenY,
            dpi = dpi,
            transformStateProvider = { state },
            transformOriginScreenXProvider = { pivot.x },
            transformOriginScreenYProvider = { pivot.y }
        )
        assertThat(inverseGlobal).isNotNull()

        // pixelToEMU 버림 + Float round-trip 허용 오차 (저배율일수록 확대 — scale 의존 tolerance).
        val tol = (6000f / state.scale).toLong()
        assertThat(kotlin.math.abs(forwardGlobal.x - inverseGlobal!!.x)).isAtMost(tol)
        assertThat(kotlin.math.abs(forwardGlobal.y - inverseGlobal.y)).isAtMost(tol)
    }

    /**
     * 첫 page (cumulativeTop = 0) forward: X 는 page-local 그대로 통과, Y 는 EMU↔pixel round-trip
     * 오차 안에서 입력 page-local Y 를 보존.
     */
    @Test
    fun `pageLocalToContentGlobalEMU passes X through and preserves Y on first page`() {
        val document = twoPageDocument(PageSize.A4, PageSize.A5)
        val local = PointEMU(2_000_000L, 4_000_000L)

        val global = viewportManager.pageLocalToContentGlobalEMU(
            document = document,
            pageId = document.pages[0].id,
            localPoint = local,
            dpi = dpi
        )

        // X 축 offset 0 — page-local X 그대로 통과 (동일성).
        assertThat(global.x).isEqualTo(local.x)
        // 첫 page cumulativeTop = 0 → EMU→pixel→EMU 왕복 오차 안에서 Y 보존.
        assertThat(kotlin.math.abs(global.y - local.y)).isAtMost(6000L)
    }

    /**
     * 두 번째 page forward 는 첫 page 높이 + 페이지 사이 간격(1.5mm = 54,000 EMU)만큼 content-global Y 가
     * 앞선다 (cumulativeTop 가산).
     */
    @Test
    fun `pageLocalToContentGlobalEMU adds preceding page height for second page`() {
        val document = twoPageDocument(PageSize.A4, PageSize.A5)
        val local = PointEMU(1_000_000L, 3_000_000L)

        val onPage0 = viewportManager.pageLocalToContentGlobalEMU(
            document = document,
            pageId = document.pages[0].id,
            localPoint = local,
            dpi = dpi
        )
        val onPage1 = viewportManager.pageLocalToContentGlobalEMU(
            document = document,
            pageId = document.pages[1].id,
            localPoint = local,
            dpi = dpi
        )

        // 동일 page-local Y 라도 두 번째 page 는 첫 page 전체 높이(A4) + 간격 54,000 EMU 만큼 아래.
        val firstPageEmu = CoordinateSystem.pixelToEMU(
            CoordinateSystem.emuToPixel(PageSize.A4.heightEmu, dpi), dpi
        )
        val originDelta = onPage1.y - onPage0.y
        assertThat(originDelta).isGreaterThan(0L)
        assertThat(kotlin.math.abs(originDelta - (firstPageEmu + 54_000L))).isAtMost(6000L)
    }

    // ==============================
    // clamp 미적용 — page 폭 초과 X raw 보존
    // ==============================

    /**
     * page 폭을 넘는 X: content-global 은 raw EMU 유지, 기존 page-local 은 `pageWidthEmu` 로 절단.
     */
    @Test
    fun `screenPixelToContentGlobalEMU does not clamp X beyond page width`() {
        val document = twoPageDocument(PageSize.A4, PageSize.A5)
        val pageWidthEmu = PageSize.A4.widthEmu
        val pageWidthPx = CoordinateSystem.emuToPixel(pageWidthEmu, dpi)
        // page 폭을 확실히 초과하는 X, page 0 세로 band 안 Y.
        val cx = pageWidthPx + 800f
        val cy = 200f

        val global = globalAt(document, cx, cy)
        val local = localAt(document, cx, cy)
        assertThat(global).isNotNull()
        assertThat(local).isNotNull()

        // content-global: clamp 없음 — page 폭 초과 raw EMU.
        assertThat(global!!.x).isGreaterThan(pageWidthEmu)
        // page-local: page 폭으로 절단.
        assertThat(local!!.point.x).isEqualTo(pageWidthEmu)
    }

    /**
     * page 좌측 origin 이전(음수) X: content-global 은 raw 음수 EMU 유지, 기존 page-local 은 0 으로 절단.
     * 상한(폭 초과) 가드와 대칭으로 '무-clamp' 계약을 양방향 봉인 — 하한에 `coerceIn(0, …)` 를
     * 재도입하는 회귀를 RED 로 관측한다 (element 를 page 좌측 밖으로 끄는 좌표역).
     */
    @Test
    fun `screenPixelToContentGlobalEMU does not clamp negative X below page origin`() {
        val document = twoPageDocument(PageSize.A4, PageSize.A5)
        // page 좌측 origin 이전을 확실히 넘는 음수 X, page 0 세로 band 안 Y.
        val cx = -800f
        val cy = 200f

        val global = globalAt(document, cx, cy)
        val local = localAt(document, cx, cy)
        assertThat(global).isNotNull()
        assertThat(local).isNotNull()

        // content-global: clamp 없음 — page 좌측 이전 raw 음수 EMU.
        assertThat(global!!.x).isLessThan(0L)
        // page-local: 0 으로 절단.
        assertThat(local!!.point.x).isEqualTo(0L)
    }

    // ==============================
    // null 경계 — 빈 문서뿐, 문서 세로 범위 밖은 연속 좌표
    // ==============================

    /** 빈 Document.pages → null. */
    @Test
    fun `screenPixelToContentGlobalEMU returns null for empty document`() {
        val emptyDocument = Document(
            id = DocumentId.generate(),
            pages = emptyList(),
            metadata = null
        )

        val result = viewportManager.screenPixelToContentGlobalEMU(
            document = emptyDocument,
            screenX = 100f,
            screenY = 100f,
            dpi = dpi
        )

        assertThat(result).isNull()
    }

    /**
     * 누적 세로 extent 아래(마지막 page 밑)도 연속 좌표다 — A4 + A5 문서 높이 18,252,000 EMU(≈ 3,193.7 px)
     * 아래 (100, 3300) px → (571,500, 18,859,500). 1 px = 5,715 EMU(160 dpi).
     */
    @Test
    fun `screenPixelToContentGlobalEMU continues below cumulative extent`() {
        val document = twoPageDocument(PageSize.A4, PageSize.A5)

        val result = globalAt(document, 100f, 3300f)

        assertThat(result).isEqualTo(PointEMU(571_500L, 18_859_500L))
    }

    /** 누적 세로 extent 위(첫 page 상단 위)도 연속 좌표다 — (100, −100) px → (571,500, −571,500). */
    @Test
    fun `screenPixelToContentGlobalEMU continues above cumulative extent`() {
        val document = twoPageDocument(PageSize.A4, PageSize.A5)

        val result = globalAt(document, 100f, -100f)

        assertThat(result).isEqualTo(PointEMU(571_500L, -571_500L))
    }

    // ==============================
    // forward precondition — pageId 미소속 fail-fast
    // ==============================

    /**
     * forward `pageLocalToContentGlobalEMU` 는 non-nullable 계약이므로 [pageId] 가 [Document.pages]
     * 에 없으면 조용한 phantom 좌표(전 page 높이 누적) 대신 [IllegalArgumentException] 으로 fail-fast
     * 한다. sibling forward `pageLocalEmuToScreenPx` 의 null 신호와 대칭인 precondition 봉인.
     */
    @Test(expected = IllegalArgumentException::class)
    fun `pageLocalToContentGlobalEMU throws for pageId absent from document`() {
        val document = twoPageDocument(PageSize.A4, PageSize.A5)
        val alienPageId = PageId.generate()   // document.pages 에 없는 pageId.

        viewportManager.pageLocalToContentGlobalEMU(
            document = document,
            pageId = alienPageId,
            localPoint = PointEMU(1_000_000L, 1_000_000L),
            dpi = dpi
        )
    }

    // ==============================
    // Helpers
    // ==============================

    /** IDENTITY (scale = 1) inverse — screen pixel == content 좌표 (pivot 항 0). */
    private fun globalAt(document: Document, cx: Float, cy: Float): PointEMU? =
        viewportManager.screenPixelToContentGlobalEMU(
            document = document,
            screenX = cx,
            screenY = cy,
            dpi = dpi,
            transformStateProvider = { identity }
        )

    /** IDENTITY (scale = 1) page-local inverse — screen pixel == content 좌표 (pivot 항 0). */
    private fun localAt(document: Document, cx: Float, cy: Float): PageLocalHit? =
        viewportManager.screenPixelToPageLocalEMU(
            document = document,
            screenX = cx,
            screenY = cy,
            dpi = dpi,
            transformStateProvider = { identity }
        )

    private fun imageOverlay(id: ElementId): ImageElement =
        testImage(
            id = id,
            bounds = RectEMU(0L, 0L, 1_000_000L, 1_000_000L),
            zOrder = 0,
            media = testMedia("media/img-test.png"),
            mimeType = "image/png",
            transform = ElementTransform.IDENTITY
        )

    private fun twoPageDocument(first: PageSize, second: PageSize): Document {
        val page0 = page(PageId.generate(), first, listOf(imageOverlay(ElementId.generate())))
        val page1 = page(PageId.generate(), second, listOf(imageOverlay(ElementId.generate())))
        return Document(
            id = DocumentId.generate(),
            pages = listOf(page0, page1),
            metadata = null
        )
    }

    private fun page(pageId: PageId, size: PageSize, overlays: List<PageElement>): PermanentPage {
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
            id = pageId,
            pageSettings = PageSettings(
                pageSize = size,
                margins = PageMargins.DEFAULT_40MM
            ),
            overlays = overlays,
            flow = flow,
            ephemeralPageIds = emptyList()
        )
    }
}
