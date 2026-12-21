package com.starpiece.docunote.presentation.rendering

import com.google.common.collect.Range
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
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.PointEMU
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * `screenPixelToOwnerPageLocalEMU` — owner page 기준 page-local unclamped EMU 변환 보조 검증.
 *
 * 세 성질을 봉인한다:
 * - **in-page 동치 (≤1 EMU)**: pointer 가 owner band 안이면 기존 `screenPixelToPageLocalEMU` 의
 *   `point` 와 ±1 EMU 이내로 동치 (convert-then-subtract vs subtract-then-convert 절삭 순서차 →
 *   strict equality 아님).
 * - **cross-band 음수 Y**: pointer 가 owner page **위** (앞선 band) 를 가리키면 clamp 없이 음수
 *   owner-local Y 를 산출 (page-local 이 0 으로 절단하는 것과 대비).
 * - **null 경계**: owner page 미소속(과 빈 pages)만 null — 문서 위 · 아래 밖도 owner 기준 좌표
 *   (`screenPixelToContentGlobalEMU` 와 같은 연속 좌표 — 핸들 grab 과 drag 가 문서 밖에서도 같은
 *   좌표계를 쓴다).
 *
 * **replica 금지**: 합성 forward 산식을 재유도하지 않는다. 기존 `screenPixelToPageLocalEMU` 와의
 * 구조적 대비 · 부호 · null 경계를 단언하고, 문서 위 · 아래 밖 두 leg 는 수기 리터럴(원점 px 왕복
 * 절삭 ±1 EMU)로 좌표를 단언한다 — 문서 밖 연속 좌표 계약의 가드다(`resolveHit` 경유 핸들 가드는 별도).
 */
@RunWith(RobolectricTestRunner::class)
class OwnerPageLocalEmuConversionTest : BaseTest() {

    private lateinit var viewportManager: ViewportManagerImpl

    private val dpi = CoordinateSystem.DEFAULT_DPI

    /** scale = 1.0 → screenToContent 이 identity (pivot 항 0) — screen pixel == content 좌표. */
    private val identity = TransformState.IDENTITY

    @Before
    fun setup() {
        viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
    }

    // ==============================
    // in-page 동치 — page-local 과 ±1 EMU
    // ==============================

    /**
     * owner (두 번째 page) band 안 strict-interior pointer: owner-page-local 이 기존
     * `screenPixelToPageLocalEMU` 의 point 와 ±1 EMU 이내로 동치. clamp no-op 영역이라 두 경로가
     * 절삭 순서차만큼만 갈린다 (strict equality 금지).
     */
    @Test
    fun `screenPixelToOwnerPageLocalEMU matches page-local within 1 EMU for in-page pointer`() {
        val document = twoPageDocument(PageSize.A4, PageSize.A5)
        val ownerPageId = document.pages[1].id
        val page0HeightPx = CoordinateSystem.emuToPixel(PageSize.A4.heightEmu, dpi)

        // 두 번째 page (A5) band 안 interior — X·Y 모두 clamp 정의역 안 (clamp no-op).
        val cx = 300f
        val cy = page0HeightPx + 400f

        val ownerLocal = ownerLocalAt(document, cx, cy, ownerPageId)
        val firstHit = viewportManager.screenPixelToPageLocalEMU(
            document = document,
            screenX = cx,
            screenY = cy,
            dpi = dpi,
            transformStateProvider = { identity }
        )
        assertThat(ownerLocal).isNotNull()
        assertThat(firstHit).isNotNull()
        // 동일 owner band 소속 확인 (owner-local 이 이 band 를 기준으로 삼음).
        assertThat(firstHit!!.pageId).isEqualTo(ownerPageId)

        // ±1 EMU 이내 동치 (절삭 순서차 — strict equality 금지). handle radius ≫ 1 EMU 라 무해.
        assertThat(kotlin.math.abs(ownerLocal!!.x - firstHit.point.x)).isAtMost(1L)
        assertThat(kotlin.math.abs(ownerLocal.y - firstHit.point.y)).isAtMost(1L)
    }

    // ==============================
    // cross-band — owner 위 돌출 음수 Y
    // ==============================

    /**
     * owner = 두 번째 page 이나 pointer 는 첫 page band (owner page **위**) 를 가리킴: owner-local Y
     * 가 clamp 없이 음수. 기존 page-local 은 이 pointer 를 첫 page 로 귀속 (Y 리셋) 하지만, owner
     * 기준 사상은 owner page top 을 감산해 음수 Y 를 낸다 (page 밖 핸들 grab 좌표).
     */
    @Test
    fun `screenPixelToOwnerPageLocalEMU yields negative Y for cross-band pointer above owner page`() {
        val document = twoPageDocument(PageSize.A4, PageSize.A5)
        val ownerPageId = document.pages[1].id

        // 첫 page band 안 (owner page top 위) pointer.
        val cx = 300f
        val cy = 200f

        val ownerLocal = ownerLocalAt(document, cx, cy, ownerPageId)
        assertThat(ownerLocal).isNotNull()
        // owner page top 위 → 음수 Y (clamp 없음).
        assertThat(ownerLocal!!.y).isLessThan(0L)
    }

    // ==============================
    // null 경계 — owner 미소속뿐, 문서 세로 범위 밖은 owner 기준 좌표
    // ==============================

    /**
     * 누적 세로 extent 아래(마지막 page 밑)도 owner 기준 좌표다 — owner = 둘째 page(A5, 첫 page A4 아래 · 페이지 사이
     * 간격 1.5mm = 54,000 EMU(9.448819 px) · 가로 중앙 정렬 원점 x 1,116,000). (300, 3300) px(누적 extent 1870.866 + 9.449 +
     * 1322.835 = 3203.1 아래) → content-global (1,714,500, 18,859,500) − 원점 (1,116,000, 10,692,000 + 54,000 = 10,746,000) =
     * (598,500, 8,113,500). 원점 EMU 는 px 왕복 절삭이라 ±1 허용.
     */
    @Test
    fun `screenPixelToOwnerPageLocalEMU continues below cumulative extent`() {
        val document = twoPageDocument(PageSize.A4, PageSize.A5)

        val result = ownerLocalAt(document, 300f, 3300f, document.pages[1].id)

        assertThat(result).isNotNull()
        assertThat(result!!.x).isIn(Range.closed(598_499L, 598_501L))
        assertThat(result.y).isIn(Range.closed(8_113_499L, 8_113_501L))
    }

    /**
     * 누적 세로 extent 위(첫 page 상단 위)도 owner 기준 좌표다 — (300, −100) px → (598,500, −571,500 − 10,746,000 =
     * −11,317,500) ±1 (owner 원점 Y = A4 높이 10,692,000 + 간격 54,000).
     */
    @Test
    fun `screenPixelToOwnerPageLocalEMU continues above cumulative extent`() {
        val document = twoPageDocument(PageSize.A4, PageSize.A5)

        val result = ownerLocalAt(document, 300f, -100f, document.pages[1].id)

        assertThat(result).isNotNull()
        assertThat(result!!.x).isIn(Range.closed(598_499L, 598_501L))
        assertThat(result.y).isIn(Range.closed(-11_317_501L, -11_317_499L))
    }

    /** owner page 가 [Document.pages] 에 없으면 null (pageOriginContentPx null → 전파). */
    @Test
    fun `screenPixelToOwnerPageLocalEMU returns null for owner page absent from document`() {
        val document = twoPageDocument(PageSize.A4, PageSize.A5)
        val alienPageId = PageId.generate()

        val result = ownerLocalAt(document, 300f, 200f, alienPageId)

        assertThat(result).isNull()
    }

    // ==============================
    // Helpers
    // ==============================

    /** IDENTITY (scale = 1) owner-page-local inverse — screen pixel == content 좌표 (pivot 항 0). */
    private fun ownerLocalAt(
        document: Document,
        cx: Float,
        cy: Float,
        ownerPageId: PageId
    ): PointEMU? =
        viewportManager.screenPixelToOwnerPageLocalEMU(
            document = document,
            screenX = cx,
            screenY = cy,
            ownerPageId = ownerPageId,
            dpi = dpi,
            transformStateProvider = { identity }
        )

    private fun twoPageDocument(first: PageSize, second: PageSize): Document =
        Document(
            id = DocumentId.generate(),
            pages = listOf(page(PageId.generate(), first), page(PageId.generate(), second)),
            metadata = null
        )

    private fun page(pageId: PageId, size: PageSize): PermanentPage {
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
            overlays = emptyList(),
            flow = flow,
            ephemeralPageIds = emptyList()
        )
    }
}
