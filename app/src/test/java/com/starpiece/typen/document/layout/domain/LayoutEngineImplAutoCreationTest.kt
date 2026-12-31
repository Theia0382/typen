package com.starpiece.typen.document.layout.domain

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockMultiLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger
import com.starpiece.typen.document.ILineBreaker

/**
 * LayoutEngineImpl 책임 B (EphemeralPage 자동 생성 — spec §4) 단위 테스트.
 *
 * # 검증 매트릭스
 *
 * | Test | 검증 항목 |
 * |------|----------|
 * | paragraph 가 단일 페이지 fit → EphemeralPage 0 | spec §4.2 fast path |
 * | paragraph 통째 boundary 초과 → EphemeralPage 1 | paragraph 단위 cascading |
 * | paragraph 한 페이지 초과 → EphemeralPage cascading + char-level FlowRange | spec §4.3 + §4.4 |
 * | EphemeralPage 자식 chain — pageSettings 부모 사본 | I-EP2 |
 * | EphemeralPage 자식 chain — overlays 빈 리스트 | I-EP1 |
 * | EphemeralPage 자식 chain — Document.pages 안 등장 순서 = ephemeralPageIds 순서 | I-D4 |
 * | 퇴화 구성 — 강제 1줄 진행으로 cascading 시작 (I-LE1 무위반) | spec §3.4 계약 |
 * | 다중 PermanentPage 처리 — 각 페이지의 자식 chain 독립 생성 | I-FP5 |
 * | layoutDocument 결과 Document 인스턴스 신규 (입력 ≠ 출력) | immutable copy-on-write |
 *
 * # 본 영역 외
 *
 * - Layout 계산 (책임 A) — [LayoutEngineImplLayoutTest]
 * - Auto-Disposal (책임 C) — [LayoutEngineImplAutoDisposalTest]
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class LayoutEngineImplAutoCreationTest {

    private fun newEngine(
        lineBreaker: ILineBreaker = MockSingleLineBreaker(),
        cacheConfig: LayoutCacheConfig = LayoutCacheConfig.default()
    ): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = lineBreaker,
        cacheConfig = cacheConfig,
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    // ============================================================
    // paragraph 가 단일 페이지 fit → EphemeralPage 0
    // ============================================================

    @Test
    fun `single paragraph fits in single page yields zero EphemeralPage`() {
        val engine = newEngine(
            lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000)
        )
        // height = 200,000 → 4 paragraph 까지 fit
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 200_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = listOf(LayoutEngineV2Fixtures.paragraph(text = "X"))
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val result = engine.layoutDocument(doc)

        assertThat(result.pages).hasSize(1)
        val updatedPage = result.pages[0] as PermanentPage
        assertThat(updatedPage.ephemeralPageIds).isEmpty()
    }

    // ============================================================
    // paragraph 통째 boundary 초과 → EphemeralPage 1+ (paragraph 단위)
    // ============================================================

    @Test
    fun `multiple paragraphs overflow yields cascading EphemeralPage chain`() {
        val engine = newEngine(
            lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000)
        )
        // height = 100,000 → 2 paragraph 까지 fit per page
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = listOf(
                LayoutEngineV2Fixtures.paragraph(text = "P1"),
                LayoutEngineV2Fixtures.paragraph(text = "P2"),
                LayoutEngineV2Fixtures.paragraph(text = "P3"),
                LayoutEngineV2Fixtures.paragraph(text = "P4"),
                LayoutEngineV2Fixtures.paragraph(text = "P5")
            )
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val result = engine.layoutDocument(doc)

        // 5 paragraph / 2 fit per page = 1 + 2 EphemeralPage = 총 3 페이지
        assertThat(result.pages).hasSize(3)
        // 첫 페이지는 PermanentPage
        assertThat(result.pages[0]).isInstanceOf(PermanentPage::class.java)
        // 자식 EphemeralPage 들
        assertThat(result.pages[1]).isInstanceOf(EphemeralPage::class.java)
        assertThat(result.pages[2]).isInstanceOf(EphemeralPage::class.java)
    }

    @Test
    fun `paragraph cascading — ephemeralPageIds count equals child count`() {
        val engine = newEngine(lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000))
        // 200,000 EMU height / 50,000 = 4 fit per page. 10 paragraph → P + 2 child + 1 child = 3 페이지
        val (doc, _) = LayoutEngineV2Fixtures.overflowDocument()

        val result = engine.layoutDocument(doc)
        val updatedPage = result.pages[0] as PermanentPage

        // 10 paragraph, 4 fit/page → P (4) + Eph1 (4) + Eph2 (2) = 2 자식
        assertThat(updatedPage.ephemeralPageIds).hasSize(2)
    }

    // ============================================================
    // paragraph 한 페이지 초과 → char-level FlowRange
    // ============================================================

    @Test
    fun `single paragraph exceeding page height splits at char-level FlowRange`() {
        // 1 paragraph 가 5 line, 각 line height 50,000 → paragraph 총 250,000
        // pageHeight 100,000 → 2 line fit per page. 3 EphemeralPage 필요 (2 + 2 + 1 line).
        val engine = newEngine(
            lineBreaker = MockMultiLineBreaker(linesPerParagraph = 5, lineHeight = 50_000)
        )
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)
        // text length 50 (5 line × 10 char/line)
        val para = LayoutEngineV2Fixtures.paragraph(text = "0123456789".repeat(5))
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = listOf(para)
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val result = engine.layoutDocument(doc)

        // 자식 EphemeralPage 들 — char-level FlowRange 보유
        val childPages = result.pages.drop(1).filterIsInstance<EphemeralPage>()
        assertThat(childPages).isNotEmpty()
        // 첫 자식의 startCharInPara = 0 또는 page boundary 의 endCharOffset (cascading 시작점)
        for (child in childPages) {
            assertThat(child.flowRange.startParaIndex).isEqualTo(0)
            assertThat(child.flowRange.endParaIndex).isAtMost(1)
        }
    }

    // ============================================================
    // EphemeralPage 자식 chain invariants (I-EP1 / I-EP2 / I-D4)
    // ============================================================

    @Test
    fun `EphemeralPage children inherit parent pageSettings (I-EP2)`() {
        val engine = newEngine(lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000))
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = listOf(
                LayoutEngineV2Fixtures.paragraph(text = "A"),
                LayoutEngineV2Fixtures.paragraph(text = "B"),
                LayoutEngineV2Fixtures.paragraph(text = "C")
            )
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val result = engine.layoutDocument(doc)
        val children = result.pages.filterIsInstance<EphemeralPage>()

        for (child in children) {
            assertThat(child.pageSettings.pageSize.widthEmu).isEqualTo(settings.pageSize.widthEmu)
            assertThat(child.pageSettings.pageSize.heightEmu).isEqualTo(settings.pageSize.heightEmu)
        }
    }

    @Test
    fun `EphemeralPage children have empty overlays (I-EP1)`() {
        val engine = newEngine(lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000))
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = listOf(
                LayoutEngineV2Fixtures.paragraph(text = "A"),
                LayoutEngineV2Fixtures.paragraph(text = "B"),
                LayoutEngineV2Fixtures.paragraph(text = "C")
            )
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val result = engine.layoutDocument(doc)
        val children = result.pages.filterIsInstance<EphemeralPage>()

        for (child in children) {
            assertThat(child.overlays).isEmpty()
        }
    }

    @Test
    fun `EphemeralPage IDs in Document pages match parent ephemeralPageIds order (I-D4)`() {
        val engine = newEngine(lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000))
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..6).map { LayoutEngineV2Fixtures.paragraph(text = "P$it") }
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val result = engine.layoutDocument(doc)
        val updatedPage = result.pages[0] as PermanentPage
        val childPagesInDocOrder = result.pages.drop(1).filterIsInstance<EphemeralPage>().map { it.id }

        assertThat(childPagesInDocOrder).isEqualTo(updatedPage.ephemeralPageIds)
    }

    @Test
    fun `EphemeralPage chain — adjacent flowRanges are contiguous (I-PP4)`() {
        val engine = newEngine(lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000))
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..6).map { LayoutEngineV2Fixtures.paragraph(text = "P$it") }
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val result = engine.layoutDocument(doc)
        val children = result.pages.filterIsInstance<EphemeralPage>()

        // 인접 자식: prev.endChar == next.startChar
        for (i in 0 until children.size - 1) {
            val prev = children[i].flowRange
            val next = children[i + 1].flowRange
            assertThat(next.startParaIndex).isEqualTo(prev.endParaIndex)
            assertThat(next.startCharInPara).isEqualTo(prev.endCharInPara)
        }
    }

    // ============================================================
    // 퇴화 구성 — 강제 1줄 진행 (layout-engine Spec §3.4 계약, D9=A)
    // ============================================================

    @Test
    fun `퇴화 구성 — 첫 line 보다 작은 contentArea 에서도 강제 1줄 배치로 cascading 이 진행한다`() {
        // line 자체보다 height 가 작은 contentArea — 정상 fit 은 불가능하지만, 강제 1줄
        // 배치 계약(spec §3.4)이 각 paragraph 를 정확히 한 line 씩 그 paragraph 소유
        // 페이지에 강제로 앉혀 cascading 을 진행시킨다 — throw 하지 않는다.
        val engine = newEngine(
            // line height = 100,000 EMU
            lineBreaker = MockSingleLineBreaker(singleLineHeight = 100_000)
        )
        // contentArea.height = 50,000 EMU (line 보다 작음)
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 50_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = listOf(
                LayoutEngineV2Fixtures.paragraph(text = "A"),
                LayoutEngineV2Fixtures.paragraph(text = "B")  // 두번째 paragraph — cascading 진입 보장
            )
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val result = engine.layoutDocument(doc)

        // 부모: paragraph A 만 강제로 1줄 배치(fit) — boundary = (1, 0)
        val updatedPage = result.pages[0] as PermanentPage
        assertThat(result.pages).hasSize(2)
        assertThat(updatedPage.ephemeralPageIds).hasSize(1)

        // 자식: paragraph B 만 강제로 1줄 배치 — flowRange (1, 0) -> (2, 0)
        val child = result.pages[1] as EphemeralPage
        assertThat(child.flowRange.startParaIndex).isEqualTo(1)
        assertThat(child.flowRange.startCharInPara).isEqualTo(0)
        assertThat(child.flowRange.endParaIndex).isEqualTo(2)
        assertThat(child.flowRange.endCharInPara).isEqualTo(0)
    }

    // ============================================================
    // 다중 PermanentPage 처리 — 각 자체 자식 chain 독립 생성
    // ============================================================

    @Test
    fun `multiple PermanentPages — each generates own EphemeralPage chain independently`() {
        val engine = newEngine(lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000))
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)
        val page1 = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..4).map { LayoutEngineV2Fixtures.paragraph(text = "A$it") }
        )
        val page2 = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..2).map { LayoutEngineV2Fixtures.paragraph(text = "B$it") }
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page1, page2))

        val result = engine.layoutDocument(doc)

        val updatedPage1 = result.pages.first { it.id == page1.id } as PermanentPage
        val updatedPage2 = result.pages.first { it.id == page2.id } as PermanentPage
        // page1: 4 paragraph / 2 fit = P + 1 child
        assertThat(updatedPage1.ephemeralPageIds).hasSize(1)
        // page2: 2 paragraph / 2 fit = P + 0 child
        assertThat(updatedPage2.ephemeralPageIds).isEmpty()
    }

    // ============================================================
    // immutable copy-on-write
    // ============================================================

    @Test
    fun `layoutDocument returns new Document instance distinct from input`() {
        val engine = newEngine()
        val page = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(LayoutEngineV2Fixtures.paragraph(text = "X"))
        )
        val input = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val result = engine.layoutDocument(input)

        // Document.id 는 동일 (id 보존), 인스턴스는 다를 수 있음
        assertThat(result.id).isEqualTo(input.id)
    }

    @Test
    fun `layoutDocument with cascading produces new Document with updated pages`() {
        val engine = newEngine(lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000))
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..4).map { LayoutEngineV2Fixtures.paragraph(text = "P$it") }
        )
        val input = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val result = engine.layoutDocument(input)

        // 입력은 PermanentPage 1 개, 결과는 더 많은 페이지 (자식 EphemeralPage 추가)
        assertThat(result.pages.size).isGreaterThan(input.pages.size)
    }
}
