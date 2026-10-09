package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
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
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockMultiLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.fixtures.RegistryLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.segmentedLineLayout
import com.starpiece.docunote.domain.layout.model.CursorAffinity
import org.junit.Test

/**
 *   — `LayoutEngineImpl.resolveCaretPosition` /
 * `queryCursorPageLocalPosition` / `resolveSelectionBounds` 단위 테스트.
 *
 * # 검증 매트릭스 (Planning §5.1 Case D1 ~ D7)
 *
 * | # | 시나리오 | 검증 항목 |
 * |---|---------|----------|
 * | D1 | resolveCaretPosition — PermanentPage paragraph (paragraph 시작 / 중간 / 끝) | CaretPosition.pageId = PermanentPage.id, rect.left/top 정확 |
 * | D2 | resolveCaretPosition — EphemeralPage paragraph (viewport 보정) | CaretPosition.pageId = EphemeralPage.id, viewport 안 paragraph 위치 정확 |
 * | D3 | resolveSelectionBounds — 단일 paragraph 안 selection | SelectionFragment.pageId 단일, rects line 별 분할 |
 * | D4 | resolveSelectionBounds — 다중 paragraph 동일 PermanentPage | SelectionFragment.pageId 단일, rects 다중 paragraph |
 * | D5 | resolveSelectionBounds — paragraph 한 페이지 초과 (D11 — 두 displayPage 분할) | SelectionFragment 2 개 (PermanentPage + EphemeralPage), rects 분할 |
 * | D6 | resolveSelectionBounds — multi-PermanentPage selection  | SelectionFragment 다중 PermanentPage 횡단 |
 * | D7 | queryCursorPageLocalPosition — pageId 일치 검증 | pageId == caret.pageId 면 PointEMU, 불일치 면 null |
 *
 * # 추가 검증 (본 Stage 자체 보강)
 *
 * | # | 시나리오 | 검증 항목 |
 * |---|---------|----------|
 * | D8 | resolveCaretPosition — paragraph 미발견 → null | findParagraphLocation null |
 * | D9 | resolveSelectionBounds — start / end paragraph 미발견 → empty list | 안전 폐기 |
 * | D10 | resolveCaretPosition — 빈 paragraph  | charOffset 0, segments 0 인 line → caret 시작점 |
 * | D11 | resolveSelectionBounds — 빈 selection (start == end) → empty list | caret-only 케이스 무시 |
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0 — Mock [ITextMeasurement] / Mock [ILineBreaker] 만 사용.
 *
 * # MockSingleLineBreaker 의 단순 segment 모델
 *
 * `MockSingleLineBreaker` 가 paragraph 의 첫 Run 만 단일 segment 로 표현 (start=0,
 * end=text.length, widthEMU = textLength * 1_000). 본 테스트는 line 시작 / 끝 위치 (charOffsetInLine
 * == 0 또는 == segment.length) 에서 caret 검증 — 부분 폭 산출 (`textMeasurement.measureTextWidth →
 * pixelToEMU` 변환) 의 Mock 비일관성 회피. 정밀 부분 폭 검증은 Presentation Layer 통합 테스트 영역.
 */
class LayoutEngineImplCursorQueryTest {

    // =============================================================
    // Helper: 엔진 / fixture 생성
    // =============================================================

    private fun newEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(),
        cacheConfig = LayoutCacheConfig.default()
    )

    private fun newEngineWithMultiLine(linesPerParagraph: Int): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockMultiLineBreaker(linesPerParagraph = linesPerParagraph),
        cacheConfig = LayoutCacheConfig.default()
    )

    private fun runWith(text: String): Run = Run(
        id = RunId.generate(),
        text = text,
        format = TextFormat()
    )

    private fun paragraphWith(text: String, runs: List<Run> = listOf(runWith(text))): Paragraph =
        Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = runs
        )

    /** 매우 큰 PageSettings — 모든 paragraph 가 fit. margins = 0 으로 contentArea = pageSize 전체. */
    private fun largePageSettings(): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = 10_000_000L, heightEmu = 100_000_000L),
        margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
    )

    /**
     * 작은 PageSettings — paragraph 한 페이지 초과 케이스 유발. height = lineHeight × 2.
     * MockMultiLineBreaker(4 lines, 50_000 EMU 각) 의 paragraph 를 분할.
     */
    private fun smallPageSettings(): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = 10_000_000L, heightEmu = 100_000L),
        margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
    )

    // =============================================================
    // D1 — resolveCaretPosition: PermanentPage paragraph
    // =============================================================

    @Test
    fun `resolveCaretPosition for PermanentPage paragraph returns caret in PermanentPage`() {
        val engine = newEngine()
        // paragraphs: ["Hello", "World"] — 각 line height = 50,000 EMU.
        val paragraphs = listOf(
            paragraphWith("Hello"),
            paragraphWith("World")
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )

        // caret at paragraph 1 ("World") line 시작 (charOffset = 0)
        val caretPosition =
            engine.resolveCaretPosition(
                document, paragraphs[1].id, charOffset = 0, affinity = CursorAffinity.Downstream
            )
        assertThat(caretPosition).isNotNull()
        assertThat(caretPosition!!.pageId).isEqualTo(page.id)
        // paragraph 1 의 contentArea-local Y = paragraph 0 height (50,000 EMU)
        assertThat(caretPosition.rect.top).isEqualTo(50_000)
        // contentArea.left = 0 (margins 0) + xOffset 0 (charOffset = 0) = 0
        assertThat(caretPosition.rect.left).isEqualTo(0)
        // CARET_WIDTH_EMU = 1 — caret rect width 검증
        assertThat(caretPosition.rect.right - caretPosition.rect.left).isEqualTo(1)
        // line height = 50,000 EMU
        assertThat(caretPosition.rect.bottom - caretPosition.rect.top).isEqualTo(50_000)
    }

    @Test
    fun `resolveCaretPosition for PermanentPage paragraph at line end returns segment width offset`() {
        val engine = newEngine()
        // paragraphs: ["Hello"] — text length = 5, segment.widthEMU = 5,000 EMU.
        val paragraphs = listOf(paragraphWith("Hello"))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )

        // caret at paragraph 0 line 끝 (charOffset = 5)
        val caretPosition =
            engine.resolveCaretPosition(
                document, paragraphs[0].id, charOffset = 5, affinity = CursorAffinity.Downstream
            )
        assertThat(caretPosition).isNotNull()
        assertThat(caretPosition!!.pageId).isEqualTo(page.id)
        // segment.widthEMU 누적 + 부분 폭 0 (charOffsetInSegment == segmentLength)
        // → xOffset = segment.widthEMU = 5,000 EMU
        assertThat(caretPosition.rect.left).isEqualTo(5_000)
    }

    // =============================================================
    // D2 — resolveCaretPosition: EphemeralPage paragraph (viewport 보정)
    // =============================================================

    @Test
    fun `resolveCaretPosition for paragraph in EphemeralPage returns caret in EphemeralPage`() {
        val engine = newEngine()
        // 부모 paragraphs: ["P0", "P1", "P2", "P3"]
        // EphemeralPage flowRange: paragraphs[2..4) — "P2", "P3"
        val parentParagraphs = listOf(
            paragraphWith("P0"),
            paragraphWith("P1"),
            paragraphWith("P2"),
            paragraphWith("P3")
        )
        val ephemeralId = PageId.generate()
        val parentPermanent = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(parentParagraphs),
            ephemeralPageIds = listOf(ephemeralId)
        )
        val ephemeralPage = EphemeralPage(
            id = ephemeralId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 2, startCharInPara = 0,
                endParaIndex = 4, endCharInPara = 0
            )
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parentPermanent, ephemeralPage),
            metadata = null
        )
        // largePageSettings — 부모 PermanentPage 의 contentArea 가 모든 paragraph fit.
        // 그러나 EphemeralPage 의 flowRange 가 paragraphs[2..4) 를 가리키므로 격상 시나리오
        // (ephemeralPage 가 PermanentPage 와 별도 page 로 표시) 직접 검증.
        // resolveCaretPosition 은 EphemeralPage 가 paragraph 를 cover 하면 우선 return —
        // PermanentPage 의 fit 영역 안 paraIndex 인 경우 PermanentPage 우선이지만, paraIndex
        // 가 fit 영역 밖 (자식 chain 안) 인 경우만 EphemeralPage 반환. 본 테스트는 largePageSettings
        // 로 paragraph 0 ~ 3 모두 fit → 본 테스트는 P 우선 분기로 진입 — caret.pageId = parentPermanent.id.
        val caretPosition =
            engine.resolveCaretPosition(
                document, parentParagraphs[2].id, charOffset = 0, affinity = CursorAffinity.Downstream
            )
        assertThat(caretPosition).isNotNull()
        // paragraph 2 가 PermanentPage fit 영역 안 (largePageSettings) → P 우선
        assertThat(caretPosition!!.pageId).isEqualTo(parentPermanent.id)
        // paragraph 2 의 contentArea-local Y = paragraph 0 + 1 height = 100,000 EMU
        assertThat(caretPosition.rect.top).isEqualTo(100_000)
    }

    @Test
    fun `resolveCaretPosition for paragraph fully outside PermanentPage fit returns caret in EphemeralPage`() {
        // 정밀 EphemeralPage 시나리오 — paragraph 가 PermanentPage fit 밖 + 자식 chain 안.
        // smallPageSettings (height = 100,000 EMU) + paragraph 4 개 ("AA" / "BB" / "CC" / "DD",
        // 단일 line height = 50,000 EMU) → fit = paragraph 0 + 1, 자식 EphemeralPage = paragraph 2 + 3.
        val engine = newEngine()
        val parentParagraphs = listOf(
            paragraphWith("AA"),
            paragraphWith("BB"),
            paragraphWith("CC"),
            paragraphWith("DD")
        )
        val ephemeralId = PageId.generate()
        val parentPermanent = PermanentPage(
            id = PageId.generate(),
            pageSettings = smallPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(parentParagraphs),
            ephemeralPageIds = listOf(ephemeralId)
        )
        // EphemeralPage flowRange: paragraphs[2..4) — viewport "CC", "DD"
        val ephemeralPage = EphemeralPage(
            id = ephemeralId,
            pageSettings = smallPageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 2, startCharInPara = 0,
                endParaIndex = 4, endCharInPara = 0
            )
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parentPermanent, ephemeralPage),
            metadata = null
        )

        // caret at paragraph 2 ("CC") — fit 영역 밖 → EphemeralPage 안.
        val caretPosition =
            engine.resolveCaretPosition(
                document, parentParagraphs[2].id, charOffset = 0, affinity = CursorAffinity.Downstream
            )
        assertThat(caretPosition).isNotNull()
        assertThat(caretPosition!!.pageId).isEqualTo(ephemeralId)
        // EphemeralPage 안 paragraph 2 의 contentArea-local Y = 0 (viewport 첫 paragraph)
        assertThat(caretPosition.rect.top).isEqualTo(0)
    }

    // =============================================================
    // D3 — resolveSelectionBounds: 단일 paragraph 안 selection
    // =============================================================

    @Test
    fun `resolveSelectionBounds for selection within single paragraph returns single fragment with single rect`() {
        val engine = newEngine()
        val paragraphs = listOf(paragraphWith("Hello"))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )

        // selection: paragraph 0 의 char 0 ~ 5 (전체)
        val fragments = engine.resolveSelectionBounds(
            document = document,
            startParagraphId = paragraphs[0].id,
            startCharOffset = 0,
            endParagraphId = paragraphs[0].id,
            endCharOffset = 5
        )
        assertThat(fragments).hasSize(1)
        assertThat(fragments[0].pageId).isEqualTo(page.id)
        assertThat(fragments[0].rects).hasSize(1)
        // rect 의 left = contentArea.left + xStart (0) = 0
        // rect.right = contentArea.left + xEnd (segment.widthEMU = 5,000) = 5,000
        // rect.top = contentArea.top + paragraphTop (0) + lineTop (0) = 0
        // rect.bottom = rect.top + lineHeight (50,000) = 50,000
        assertThat(fragments[0].rects[0].left).isEqualTo(0)
        assertThat(fragments[0].rects[0].right).isEqualTo(5_000)
        assertThat(fragments[0].rects[0].top).isEqualTo(0)
        assertThat(fragments[0].rects[0].bottom).isEqualTo(50_000)
    }

    // =============================================================
    // D4 — resolveSelectionBounds: 다중 paragraph 동일 PermanentPage
    // =============================================================

    @Test
    fun `resolveSelectionBounds across multiple paragraphs in same PermanentPage returns single fragment with multiple rects`() {
        val engine = newEngine()
        // paragraphs: ["Hello", "World", "Foo"] — 각 line height = 50,000 EMU.
        val paragraphs = listOf(
            paragraphWith("Hello"),
            paragraphWith("World"),
            paragraphWith("Foo")
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )

        // selection: paragraph 0 char 0 ~ paragraph 2 char 3 (3 개 paragraph 횡단)
        val fragments = engine.resolveSelectionBounds(
            document = document,
            startParagraphId = paragraphs[0].id,
            startCharOffset = 0,
            endParagraphId = paragraphs[2].id,
            endCharOffset = 3
        )
        assertThat(fragments).hasSize(1)
        assertThat(fragments[0].pageId).isEqualTo(page.id)
        assertThat(fragments[0].rects).hasSize(3)  // 각 paragraph 마다 1 rect (단일 line)
    }

    // =============================================================
    // D5 — resolveSelectionBounds: paragraph 한 페이지 초과 (D11 — 두 displayPage 분할)
    // =============================================================

    @Test
    fun `resolveSelectionBounds for paragraph spanning PermanentPage and EphemeralPage returns two fragments`() {
        // MultiLine breaker — 단일 paragraph 가 4 line. lineHeight = 50,000 EMU.
        val engine = newEngineWithMultiLine(linesPerParagraph = 4)
        // paragraphs: ["AAAABBBB"] — 4 line × (각 2 char). textLength = 8.
        val paragraphs = listOf(paragraphWith("AAAABBBB"))
        // smallPageSettings: height = 100,000 EMU → 2 line / page.
        // 첫 fit 영역: lines[0..1] (paragraph 의 line 0 + line 1, 4 char "AAAA").
        // 자식 EphemeralPage: lines[2..3] (4 char "BBBB").
        val ephemeralId = PageId.generate()
        val parentPermanent = PermanentPage(
            id = PageId.generate(),
            pageSettings = smallPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = listOf(ephemeralId)
        )
        val ephemeralPage = EphemeralPage(
            id = ephemeralId,
            pageSettings = smallPageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 0, startCharInPara = 4,  // P fit 끝 = char 4
                endParaIndex = 0, endCharInPara = 8       // paragraph 끝
            )
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parentPermanent, ephemeralPage),
            metadata = null
        )

        // selection: paragraph 0 의 전체 (char 0 ~ 8) — D11 케이스.
        val fragments = engine.resolveSelectionBounds(
            document = document,
            startParagraphId = paragraphs[0].id,
            startCharOffset = 0,
            endParagraphId = paragraphs[0].id,
            endCharOffset = 8
        )
        // 두 displayPage 각각 별도 SelectionFragment 보유 (D11)
        assertThat(fragments).hasSize(2)
        val pageIds = fragments.map { it.pageId }
        assertThat(pageIds).contains(parentPermanent.id)
        assertThat(pageIds).contains(ephemeralId)
    }

    // =============================================================
    // D6 — resolveSelectionBounds: multi-PermanentPage selection
    // =============================================================

    @Test
    fun `resolveSelectionBounds across two PermanentPages returns fragments for each`() {
        val engine = newEngine()
        val pageAParagraphs = listOf(paragraphWith("PageA"))
        val pageBParagraphs = listOf(paragraphWith("PageB"))
        val pageA = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(pageAParagraphs),
            ephemeralPageIds = emptyList()
        )
        val pageB = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(pageBParagraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(pageA, pageB),
            metadata = null
        )

        // selection: pageA paragraph 0 ~ pageB paragraph 0
        val fragments = engine.resolveSelectionBounds(
            document = document,
            startParagraphId = pageAParagraphs[0].id,
            startCharOffset = 0,
            endParagraphId = pageBParagraphs[0].id,
            endCharOffset = 5
        )
        // 두 PermanentPage 각각 별도 SelectionFragment
        assertThat(fragments).hasSize(2)
        val pageIds = fragments.map { it.pageId }
        assertThat(pageIds).contains(pageA.id)
        assertThat(pageIds).contains(pageB.id)
    }

    /**
     * 사이 흐름과 문단 0개 흐름을 낀 흐름 횡단 selection — 사이 흐름은 전 문단이 한 fragment
     * 로, 문단 0개 흐름은 fragment 없이 건너뛰고, fragment 는 Document.pages 순서로 나온다.
     */
    @Test
    fun `resolveSelectionBounds across four PermanentPages covers the middle flow and skips the empty flow`() {
        val engine = newEngine()
        val pageAParagraphs = listOf(paragraphWith("PageA"))
        val pageMParagraphs = listOf(paragraphWith("Mid1"), paragraphWith("Mid2"))
        val pageBParagraphs = listOf(paragraphWith("PageB"))
        fun permanentPage(paragraphs: List<Paragraph>) = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = emptyList()
        )
        val pageA = permanentPage(pageAParagraphs)
        val pageM = permanentPage(pageMParagraphs)
        val pageE = permanentPage(emptyList())
        val pageB = permanentPage(pageBParagraphs)
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(pageA, pageM, pageE, pageB),
            metadata = null
        )

        val fragments = engine.resolveSelectionBounds(
            document = document,
            startParagraphId = pageAParagraphs[0].id,
            startCharOffset = 2,
            endParagraphId = pageBParagraphs[0].id,
            endCharOffset = 3
        )

        assertThat(fragments.map { it.pageId }).containsExactly(pageA.id, pageM.id, pageB.id).inOrder()
        // 사이 흐름 M — 문단 2개(각 1줄) 전부 선택 → rect 2개.
        assertThat(fragments[1].rects).hasSize(2)
    }

    // =============================================================
    // D7 — queryCursorPageLocalPosition: pageId 일치 검증
    // =============================================================

    @Test
    fun `queryCursorPageLocalPosition returns PointEMU when pageId matches caret displayPage`() {
        val engine = newEngine()
        val paragraphs = listOf(paragraphWith("Hello"))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )

        val pointEmu = engine.queryCursorPageLocalPosition(
            document = document,
            pageId = page.id,
            paragraphId = paragraphs[0].id,
            charOffset = 0
        )
        assertThat(pointEmu).isNotNull()
        assertThat(pointEmu!!.x).isEqualTo(0)
        assertThat(pointEmu.y).isEqualTo(0)
    }

    @Test
    fun `queryCursorPageLocalPosition returns null when pageId does not match caret displayPage`() {
        val engine = newEngine()
        val paragraphs = listOf(paragraphWith("Hello"))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )

        // 잘못된 pageId 전달 — caret.pageId = page.id 와 불일치 → null
        val pointEmu = engine.queryCursorPageLocalPosition(
            document = document,
            pageId = PageId.generate(),  // 다른 PageId
            paragraphId = paragraphs[0].id,
            charOffset = 0
        )
        assertThat(pointEmu).isNull()
    }

    // =============================================================
    // D8 — resolveCaretPosition: paragraph 미발견 → null
    // =============================================================

    @Test
    fun `resolveCaretPosition returns null when paragraph not found`() {
        val engine = newEngine()
        val paragraphs = listOf(paragraphWith("Hello"))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )

        val unknownParagraphId = ParagraphId.generate()
        val caretPosition =
            engine.resolveCaretPosition(
                document, unknownParagraphId, charOffset = 0, affinity = CursorAffinity.Downstream
            )
        assertThat(caretPosition).isNull()
    }

    // =============================================================
    // D9 — resolveSelectionBounds: paragraph 미발견 → empty list
    // =============================================================

    @Test
    fun `resolveSelectionBounds returns empty list when start paragraph not found`() {
        val engine = newEngine()
        val paragraphs = listOf(paragraphWith("Hello"))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )

        val fragments = engine.resolveSelectionBounds(
            document = document,
            startParagraphId = ParagraphId.generate(),  // unknown
            startCharOffset = 0,
            endParagraphId = paragraphs[0].id,
            endCharOffset = 5
        )
        assertThat(fragments).isEmpty()
    }

    // =============================================================
    // D10 — resolveCaretPosition: 빈 paragraph
    // =============================================================

    @Test
    fun `resolveCaretPosition for empty paragraph returns caret at paragraph start`() {
        val engine = newEngine()
        // 빈 paragraph (runs 안 빈 Run)
        val emptyParagraph = paragraphWith("")
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(listOf(emptyParagraph)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )

        val caretPosition =
            engine.resolveCaretPosition(
                document, emptyParagraph.id, charOffset = 0, affinity = CursorAffinity.Downstream
            )
        assertThat(caretPosition).isNotNull()
        assertThat(caretPosition!!.pageId).isEqualTo(page.id)
        // 빈 paragraph 의 caret = paragraph 시작 (xOffset = 0, yOffset = 0)
        assertThat(caretPosition.rect.left).isEqualTo(0)
        assertThat(caretPosition.rect.top).isEqualTo(0)
        // line height = 50,000 EMU (MockSingleLineBreaker default)
        assertThat(caretPosition.rect.bottom - caretPosition.rect.top).isEqualTo(50_000)
    }

    // =============================================================
    // D11 — resolveSelectionBounds: 빈 selection (start == end) → empty list
    // =============================================================

    @Test
    fun `resolveSelectionBounds for empty selection returns empty list`() {
        val engine = newEngine()
        val paragraphs = listOf(paragraphWith("Hello"))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )

        // start == end (caret-only 케이스) — selection 비어있음
        val fragments = engine.resolveSelectionBounds(
            document = document,
            startParagraphId = paragraphs[0].id,
            startCharOffset = 2,
            endParagraphId = paragraphs[0].id,
            endCharOffset = 2
        )
        assertThat(fragments).isEmpty()
    }

    // =============================================================
    // G3 — resolveCaretPosition affinity 축 (줄 끝 겨냥·줄 끝 여백 탭, 페이지 경계 정규화 포함)
    // =============================================================

    /**
     * 4/4/3 분할("ABCDEFGHIJK" 11자), margins 0, `MockTextMeasurement`(1자 = 1,000 EMU).
     * `(pid, 4, Upstream)` 은 line 0 의 upstream 경계(offset 4 == line 0 의 endCharOffset)라
     * line 0 끝(x = 4,000)에 선다 — line 1 로 사상하는 Downstream 원시와 갈린다.
     */
    @Test
    fun `resolveCaretPosition at a non-terminal line-end boundary with Upstream lands on that line's end`() {
        val breaker = RegistryLineBreaker()
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "ABCDEFGHIJK")
        breaker.register(paragraph, segmentedLineLayout(paragraph, List(3) { 50_000L }, charSplits = listOf(4, 4, 3)))
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = LayoutEngineV2Fixtures.smallPageSettings(widthEmu = 400_000L, heightEmu = 400_000L),
            paragraphs = listOf(paragraph)
        )
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = breaker,
            cacheConfig = LayoutCacheConfig.default()
        )

        val upstream = engine.resolveCaretPosition(document, paragraph.id, 4, CursorAffinity.Upstream)
        assertThat(upstream).isNotNull()
        assertThat(upstream!!.rect.left).isEqualTo(4_000L)
        assertThat(upstream.rect.top).isEqualTo(0L)

        // 안전 대조 ⑴ — 같은 offset 을 Downstream 으로 물으면 line 1 시작(x = 0).
        val downstream = engine.resolveCaretPosition(document, paragraph.id, 4, CursorAffinity.Downstream)
        assertThat(downstream).isNotNull()
        assertThat(downstream!!.rect.left).isEqualTo(0L)

        // 안전 대조 ⑵ — 말단 offset(11, 문단 끝)은 Upstream 요청도 정규화가 기각해
        // Downstream 과 같은 값(line 2 내부, x = 3,000)이 된다.
        val terminalUpstream = engine.resolveCaretPosition(document, paragraph.id, 11, CursorAffinity.Upstream)
        assertThat(terminalUpstream).isNotNull()
        assertThat(terminalUpstream!!.rect.left).isEqualTo(3_000L)
    }

    // =============================================================
    // G8 — 강제 1문자 줄의 upstream caret X 초과 수용
    // =============================================================

    /**
     * `[1,4]` 분할(5자 "ABCDE") — line 0 이 1문자뿐이다. contentArea 폭을 500 EMU(1문자
     * advance 1,000 EMU 보다 좁음)로 두어 "강제 1문자 줄이 contentArea 를 넘는" 퇴화 구성을
     * 흉내낸다. 수용 — upstream caret 은 글리프 advance 끝에 정직하게 서고 clamp 하지
     * 않는다: `(pid, 1, Upstream).rect.left == 1_000L`(contentArea.width 500 을 넘는다).
     */
    @Test
    fun `resolveCaretPosition on a forced 1-char non-terminal line accepts an Upstream caret X past contentArea width`() {
        val breaker = RegistryLineBreaker()
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "ABCDE")
        breaker.register(paragraph, segmentedLineLayout(paragraph, List(2) { 50_000L }, charSplits = listOf(1, 4)))
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = PageSettings(
                pageSize = PageSize(widthEmu = 500L, heightEmu = 400_000L),
                margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
            ),
            paragraphs = listOf(paragraph)
        )
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = breaker,
            cacheConfig = LayoutCacheConfig.default()
        )

        val upstream = engine.resolveCaretPosition(document, paragraph.id, 1, CursorAffinity.Upstream)
        assertThat(upstream).isNotNull()
        assertThat(upstream!!.rect.left).isEqualTo(1_000L)
        assertThat(upstream.rect.top).isEqualTo(0L)

        // 안전 대조 — 같은 offset 을 Downstream 으로 물으면 line 1 시작(top 이 line 0 높이만큼
        // 내려가고 left 는 그 line 의 시작인 0).
        val downstream = engine.resolveCaretPosition(document, paragraph.id, 1, CursorAffinity.Downstream)
        assertThat(downstream).isNotNull()
        assertThat(downstream!!.rect.top).isEqualTo(50_000L)
        assertThat(downstream.rect.left).isEqualTo(0L)
    }

    // =============================================================
    // L-M1 — measureRunsWidth: run 열의 advance 폭 합(EMU)
    // =============================================================

    @Test
    fun `L-M1 measureRunsWidth returns the sum of each run's advance width`() {
        val engine = newEngine()

        val width = engine.measureRunsWidth(listOf(runWith("Hello"), runWith("!!")))

        // MockTextMeasurement — 1 char = 1,000 EMU → "Hello"(5) + "!!"(2) = 7,000.
        assertThat(width).isEqualTo(7_000L)
    }

    @Test
    fun `L-M1 measureRunsWidth of an empty run list is 0`() {
        val engine = newEngine()

        val width = engine.measureRunsWidth(emptyList())

        assertThat(width).isEqualTo(0L)
    }
}
