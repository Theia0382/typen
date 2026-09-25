package com.starpiece.docunote.presentation.rendering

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
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.PointEMU
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * `contentPixelToOwnerPageLocalEMU` — owner page 기준 page-local unclamped EMU 변환 보조 검증.
 *
 * 세 성질을 봉인한다:
 * - **in-page 동치 (≤1 EMU)**: pointer 가 owner band 안이면 기존 `contentPixelToPageLocalEMU` 의
 *   `point` 와 ±1 EMU 이내로 동치 (convert-then-subtract vs subtract-then-convert 절삭 순서차 →
 *   strict equality 아님).
 * - **cross-band 음수 Y**: pointer 가 owner page **위** (앞선 band) 를 가리키면 clamp 없이 음수
 *   owner-local Y 를 산출 (page-local 이 0 으로 절단하는 것과 대비).
 * - **null 경계**: 문서 세로 누적 extent 밖 / owner page 미소속은 null
 *   (`contentPixelToContentGlobalEMU` 와 대칭 — grab·drag 일관 정지).
 *
 * **replica 금지**: 합성 forward 산식을 재유도하지 않는다. 기존 `contentPixelToPageLocalEMU` 와의
 * 구조적 대비 · 부호 · null 경계만 단언한다. 본 심볼은 baseline 신규라 RED→GREEN 재발방지 가드로
 * 쓰지 않는다 (`resolveHit` 경유 가드는 별도).
 */
@RunWith(RobolectricTestRunner::class)
class OwnerPageLocalEmuConversionTest : BaseTest() {

    private lateinit var viewportManager: ViewportManagerImpl

    private val dpi = CoordinateSystem.DEFAULT_DPI

    /** scale = 1.0 → screenToContent 이 identity (pivot 항 0) — content pixel == content 좌표. */
    private val identity = TransformState.IDENTITY

    @Before
    fun setup() {
        viewportManager = ViewportManagerImpl()
    }

    // ==============================
    // in-page 동치 — page-local 과 ±1 EMU
    // ==============================

    /**
     * owner (두 번째 page) band 안 strict-interior pointer: owner-page-local 이 기존
     * `contentPixelToPageLocalEMU` 의 point 와 ±1 EMU 이내로 동치. clamp no-op 영역이라 두 경로가
     * 절삭 순서차만큼만 갈린다 (strict equality 금지).
     */
    @Test
    fun `contentPixelToOwnerPageLocalEMU matches page-local within 1 EMU for in-page pointer`() {
        val document = twoPageDocument(PageSize.A4, PageSize.A5)
        val ownerPageId = document.pages[1].id
        val page0HeightPx = CoordinateSystem.emuToPixel(PageSize.A4.heightEmu, dpi)

        // 두 번째 page (A5) band 안 interior — X·Y 모두 clamp 정의역 안 (clamp no-op).
        val cx = 300f
        val cy = page0HeightPx + 400f

        val ownerLocal = ownerLocalAt(document, cx, cy, ownerPageId)
        val firstHit = viewportManager.contentPixelToPageLocalEMU(
            document = document,
            contentX = cx,
            contentY = cy,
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
    fun `contentPixelToOwnerPageLocalEMU yields negative Y for cross-band pointer above owner page`() {
        val document = twoPageDocument(PageSize.A4, PageSize.A5)
        val ownerPageId = document.pages[1].id

        // 첫 page band 안 (owner page top 위) pointer — 문서 extent 안이라 non-null.
        val cx = 300f
        val cy = 200f

        val ownerLocal = ownerLocalAt(document, cx, cy, ownerPageId)
        assertThat(ownerLocal).isNotNull()
        // owner page top 위 → 음수 Y (clamp 없음).
        assertThat(ownerLocal!!.y).isLessThan(0L)
    }

    // ==============================
    // null 경계 — extent 밖 / owner 미소속
    // ==============================

    /** 누적 세로 extent 아래(마지막 page 밑) → null (drag 좌표와 대칭). */
    @Test
    fun `contentPixelToOwnerPageLocalEMU returns null below cumulative extent`() {
        val document = twoPageDocument(PageSize.A4, PageSize.A5)
        val extentPx = viewportManager.computeCumulativeContentHeightPx(document, dpi)

        val result = ownerLocalAt(document, 300f, extentPx + 100f, document.pages[1].id)

        assertThat(result).isNull()
    }

    /** 누적 세로 extent 위(첫 page 상단 위) → null. */
    @Test
    fun `contentPixelToOwnerPageLocalEMU returns null above cumulative extent`() {
        val document = twoPageDocument(PageSize.A4, PageSize.A5)

        val result = ownerLocalAt(document, 300f, -100f, document.pages[1].id)

        assertThat(result).isNull()
    }

    /** owner page 가 [Document.pages] 에 없으면 null (pageOriginContentPx null → 전파). */
    @Test
    fun `contentPixelToOwnerPageLocalEMU returns null for owner page absent from document`() {
        val document = twoPageDocument(PageSize.A4, PageSize.A5)
        val alienPageId = PageId.generate()

        val result = ownerLocalAt(document, 300f, 200f, alienPageId)

        assertThat(result).isNull()
    }

    // ==============================
    // Helpers
    // ==============================

    /** IDENTITY (scale = 1) owner-page-local inverse — content pixel == content 좌표 (pivot 항 0). */
    private fun ownerLocalAt(
        document: Document,
        cx: Float,
        cy: Float,
        ownerPageId: PageId
    ): PointEMU? =
        viewportManager.contentPixelToOwnerPageLocalEMU(
            document = document,
            contentX = cx,
            contentY = cy,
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
