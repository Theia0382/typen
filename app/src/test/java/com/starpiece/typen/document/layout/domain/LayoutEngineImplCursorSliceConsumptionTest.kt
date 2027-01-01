package com.starpiece.typen.document.layout.domain

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.model.FlowRange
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
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.CursorAffinity
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.document.layout.domain.testing.RegistryLineBreaker
import com.starpiece.typen.document.layout.domain.testing.segmentedLineLayout
import org.junit.Assert.assertThrows
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger
import com.starpiece.typen.document.ILineBreaker

/**
 * `resolveCaretPosition` / `resolveSelectionBounds` 의 `computePageTextSlice` entry 소비
 * 전환을 직접 겨냥한 테스트 — `LayoutEngineImplCursorQueryTest` (spacing=0 전건) 이 커버하지
 * 않는 세 축을 보강한다: ⑴ selection 의 spaceBefore 정합, ⑵ caret 의 displayPage 귀속
 * (페이지 자체가 틀리는 결함과 같은 페이지 안 Y 가 틀리는 결함의 구분), ⑶ slice entry 부재
 * 처분(caret fail-loud / selection skip).
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0 — Mock [TextMeasurement] / Mock [ILineBreaker] 만 사용.
 */
class LayoutEngineImplCursorSliceConsumptionTest {

    private fun newEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L),
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    private fun newEngine(lineBreaker: ILineBreaker): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = lineBreaker,
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    private fun paragraphWith(text: String, format: ParagraphFormat = ParagraphFormat()): Paragraph =
        Paragraph(
            id = ParagraphId.generate(),
            format = format,
            runs = listOf(Run(id = RunId.generate(), text = text, format = TextFormat()))
        )

    /** margin 0 — contentArea = pageSize 전체. */
    private fun pageSettings(heightEmu: Long): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = Emu(1_000_000L), heightEmu = Emu(heightEmu)),
        margins = PageMargins(top = Emu(0L), right = Emu(0L), bottom = Emu(0L), left = Emu(0L))
    )

    // =============================================================
    // selection — PermanentPage-표시 문단의 spaceBefore 정합 (entry.topYInContent 소비)
    // =============================================================

    /**
     * fixture: 2 문단 — `P0`(기본 포맷), `P1`(`spaceBefore = 25,000`). 둘 다 1-line
     * (50,000 EMU) 이라 `P1` 의 슬라이스 진입 Y 는 `P0` 높이(50,000) + `P1` 자기
     * spaceBefore(25,000) = 75,000.
     *
     * `resolveSelectionBounds` 가 `entry.topYInContent` 를 그대로 소비하면 selection rect
     * 의 top 도 75,000 이어야 한다 — caret 의 D-G3 와 같은 fixture 로 selection 경로를 pin.
     */
    @Test
    fun `resolveSelectionBounds within a PermanentPage-displayed paragraph includes the paragraph's own spaceBefore`() {
        val engine = newEngine()
        val p0 = paragraphWith("P0")
        val p1 = paragraphWith("P1", format = ParagraphFormat(spaceBefore = Emu(25_000L)))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = pageSettings(heightEmu = 1_000_000L),
            overlays = emptyList(),
            flow = TextFlow(listOf(p0, p1)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)

        val fragments = engine.resolveSelectionBounds(
            document = document,
            startParagraphId = p1.id,
            startCharOffset = 0,
            endParagraphId = p1.id,
            endCharOffset = 2
        )

        assertThat(fragments).hasSize(1)
        assertThat(fragments[0].pageId).isEqualTo(page.id)
        assertThat(fragments[0].rects).hasSize(1)
        assertThat(fragments[0].rects[0].top).isEqualTo(Emu(75_000L))
        assertThat(fragments[0].rects[0].bottom).isEqualTo(Emu(125_000L))
    }

    // =============================================================
    // caret — findParagraphLocation 의 displayPage 귀속 (264 축과의 판별)
    // =============================================================

    /**
     * fixture: 단일 문단 "AAAABBBB"(8 char, 4-line × 2 char, line height 50,000) — 부모
     * contentArea.height = 100,000 (2 line 만 fit) → `lastFitCharInPara = 4`. 자식
     * EphemeralPage 의 flowRange 는 char [4, 8).
     *
     * `charOffset = 3`(< 4)과 `charOffset = 4`(>= 4)는 같은 문단 안 인접 위치이지만,
     * **Downstream 기준**으로는 `findParagraphLocation` 의 disambiguate 가 정확히 이 경계에서
     * caret 의 displayPage(`CaretPosition.pageId`)를 부모 ↔ 자식으로 가른다 — 페이지 귀속
     * 자체가 틀리는 결함(264 축)과 같은 페이지 안 Y 좌표가 틀리는 결함(본 이슈 축)을 구분하는
     * 지점을 직접 pin. 같은 offset 4 를 Upstream 으로 물으면 이 분기가 뒤집혀 부모로 귀속되고,
     * 이는 아래 `atBoundaryUpstream` leg 가 담당한다(G5, ADR-0107).
     */
    @Test
    fun `resolveCaretPosition attributes displayPage to the parent just before the fit boundary and to the child at it`() {
        val paragraph = paragraphWith("AAAABBBB")
        val breaker = RegistryLineBreaker()
        breaker.register(paragraph, segmentedLineLayout(paragraph, listOf(50_000L, 50_000L, 50_000L, 50_000L)))
        val engine = newEngine(breaker)
        val ephemeralId = PageId.generate()
        val parentPermanent = PermanentPage(
            id = PageId.generate(),
            pageSettings = pageSettings(heightEmu = 100_000L),
            overlays = emptyList(),
            flow = TextFlow(listOf(paragraph)),
            ephemeralPageIds = listOf(ephemeralId)
        )
        val ephemeralPage = EphemeralPage(
            id = ephemeralId,
            pageSettings = pageSettings(heightEmu = 100_000L),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 0, startCharInPara = 4,
                endParaIndex = 0, endCharInPara = 8
            )
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parentPermanent, ephemeralPage),
            metadata = null
        )

        val justBeforeBoundary = engine.resolveCaretPosition(
            document, paragraph.id, charOffset = 3, affinity = CursorAffinity.Downstream
        )
        val atBoundary = engine.resolveCaretPosition(
            document, paragraph.id, charOffset = 4, affinity = CursorAffinity.Downstream
        )

        assertThat(justBeforeBoundary).isNotNull()
        assertThat(justBeforeBoundary!!.pageId).isEqualTo(parentPermanent.id)
        // charOffset 3 은 line1([2,4)) 안 — 부모 slice 는 paragraph 0 을 topYInContent=0 로 표시하므로
        // line1 의 top 은 line0 의 높이(50,000) 그대로.
        assertThat(justBeforeBoundary.rect.top).isEqualTo(Emu(50_000L))
        assertThat(atBoundary).isNotNull()
        assertThat(atBoundary!!.pageId).isEqualTo(ephemeralId)
        // 자식의 flowRange 시작 line(line2, [4,6))이 곧 자식 slice 의 첫 가시 line — contentArea.top
        // 정렬 계약(AC2) 의 정직한 리터럴.
        assertThat(atBoundary.rect.top).isEqualTo(Emu(0L))

        // G5(ADR-0107) 확장 — 같은 경계 offset 4 를 Upstream 으로 물으면 정규화가 부모 자신의
        // line 격자에서 upstreamLineIndexOrNull(4) == line1(비말단, endCharOffset 4) 을 찾아
        // effectiveAffinity 가 Upstream 으로 성립하고, 부모 fit 술어가 inclusiveEnd 로 그
        // 경계를 포함해(ADR-0107) 여전히 **부모**로 귀속된다 — Downstream 의 "자식" 답과 갈린다.
        val atBoundaryUpstream = engine.resolveCaretPosition(
            document, paragraph.id, charOffset = 4, affinity = CursorAffinity.Upstream
        )
        assertThat(atBoundaryUpstream).isNotNull()
        assertThat(atBoundaryUpstream!!.pageId).isEqualTo(parentPermanent.id)
        // line1(offset [2,4))의 caret X — 2 chars * 1,000 EMU/char.
        assertThat(atBoundaryUpstream.rect.left).isEqualTo(Emu(2_000L))
        assertThat(atBoundaryUpstream.rect.top).isEqualTo(Emu(50_000L))
    }

    // =============================================================
    // G6(ADR-0107) — 자식 EphemeralPage ↔ 자식 EphemeralPage 이음매도 affinity 정의역
    // =============================================================

    /**
     * "AAAABBBBCCCCDDDD"(16자, 4 줄 × 4자) — 부모는 line0 만 fit(height 50,000), 자식₁
     * (middleChild)이 line1+line2(char [4,12)), 자식₂(lastChild)가 line3(char [12,16))을
     * 각각 담당한다. 이음매 offset 12 는 middleChild 의 **마지막 가시 줄**(line2)의 끝이자
     * lastChild 의 시작이다 — 자식↔자식 경계도 정의역에 포함되므로(ADR-0107), Upstream 은
     * 앞 자식(middleChild)의 그 줄 끝에 귀속된다(첫 매칭 자식이 이긴다).
     */
    @Test
    fun `resolveCaretPosition attributes the child-to-child seam to the preceding child under Upstream (ADR-0107)`() {
        val paragraph = paragraphWith("AAAABBBBCCCCDDDD")
        val breaker = RegistryLineBreaker()
        breaker.register(
            paragraph,
            segmentedLineLayout(paragraph, List(4) { 50_000L }, charSplits = listOf(4, 4, 4, 4))
        )
        val engine = newEngine(breaker)
        val middleChildId = PageId.generate()
        val lastChildId = PageId.generate()
        val parentPermanent = PermanentPage(
            id = PageId.generate(),
            pageSettings = pageSettings(heightEmu = 50_000L),
            overlays = emptyList(),
            flow = TextFlow(listOf(paragraph)),
            ephemeralPageIds = listOf(middleChildId, lastChildId)
        )
        val middleChild = EphemeralPage(
            id = middleChildId,
            pageSettings = pageSettings(heightEmu = 50_000L),
            overlays = emptyList(),
            flowRange = FlowRange(startParaIndex = 0, startCharInPara = 4, endParaIndex = 0, endCharInPara = 12)
        )
        val lastChild = EphemeralPage(
            id = lastChildId,
            pageSettings = pageSettings(heightEmu = 50_000L),
            overlays = emptyList(),
            flowRange = FlowRange(startParaIndex = 0, startCharInPara = 12, endParaIndex = 0, endCharInPara = 16)
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parentPermanent, middleChild, lastChild),
            metadata = null
        )

        val seamDownstream = engine.resolveCaretPosition(
            document, paragraph.id, charOffset = 12, affinity = CursorAffinity.Downstream
        )
        assertThat(seamDownstream).isNotNull()
        assertThat(seamDownstream!!.pageId).isEqualTo(lastChildId)
        // 현행(자식₂ 첫머리) — line3 의 top 은 lastChild 자신의 viewport 시작이라 0.
        assertThat(seamDownstream.rect.top).isEqualTo(Emu(0L))

        val seamUpstream = engine.resolveCaretPosition(
            document, paragraph.id, charOffset = 12, affinity = CursorAffinity.Upstream
        )
        assertThat(seamUpstream).isNotNull()
        assertThat(seamUpstream!!.pageId).isEqualTo(middleChildId)
        // middleChild 안 line2(자신의 viewport 두 번째 줄)의 top — line1 높이(50,000) 그대로.
        assertThat(seamUpstream.rect.top).isEqualTo(Emu(50_000L))
        assertThat(seamUpstream.rect.left).isEqualTo(Emu(4_000L))
    }

    // =============================================================
    // slice entry 부재 처분 — caret fail-loud / selection skip
    // =============================================================

    /**
     * 두 PermanentPage(`ownerClaimant`, `realOwner`)가 같은 EphemeralPage id 를 자기
     * `ephemeralPageIds` 에 등록한 (I-D4/I-D6 관계 invariant 위반 — 단일 인스턴스 `init` 은
     * 검사하지 않아 직접 구성 가능한) 손상 Document 를 만든다. `findParagraphLocation` 은
     * 실제 문단을 보유한 `realOwner` 를 통해 자식을 찾지만, `computePageTextSlice` 의
     * `document.findParentPermanentPage` 는 `document.pages` 순서상 먼저 나오는
     * `ownerClaimant` 를 부모로 오인한다 — `ownerClaimant` 는 문단이 1개뿐이라 slice 산출
     * 구간이 `paraIndex` 를 포함하지 못해 entries 가 빈 list 가 된다 (§3.1.3 `lastPara` clamp).
     *
     * 이 손상 상태에서 caret 은 entry 부재를 불변식 위반으로 보고 fail-loud, selection 은
     * 그 displayPage 를 조용히 skip 한다는 계약을 각각 pin.
     */
    private fun buildDocumentWithMismatchedSliceOwner(): Triple<Document, PermanentPage, ParagraphId> {
        val ephemeralId = PageId.generate()
        val ownerClaimant = PermanentPage(
            id = PageId.generate(),
            pageSettings = pageSettings(heightEmu = 30_000L), // < lineHeight — 무관 (owner 로 오인만 됨)
            overlays = emptyList(),
            flow = TextFlow(listOf(paragraphWith("X0"))),
            ephemeralPageIds = listOf(ephemeralId)
        )
        val y2 = paragraphWith("Y2")
        val realOwner = PermanentPage(
            id = PageId.generate(),
            // contentArea.height(30,000) < lineHeight(50,000) — 아무 것도 fit 하지 않음
            // (LayoutEngineImplDegenerateContentAreaTest 와 동일 패턴), paraIndex 2 가
            // 완전히 자식 안으로 판정되도록 함.
            pageSettings = pageSettings(heightEmu = 30_000L),
            overlays = emptyList(),
            flow = TextFlow(listOf(paragraphWith("Y0"), paragraphWith("Y1"), y2)),
            ephemeralPageIds = listOf(ephemeralId)
        )
        val ephemeralPage = EphemeralPage(
            id = ephemeralId,
            pageSettings = pageSettings(heightEmu = 30_000L),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 2, startCharInPara = 0,
                endParaIndex = 3, endCharInPara = 0
            )
        )
        // ownerClaimant 가 realOwner 보다 앞선 순서 — findParentPermanentPage 가 ownerClaimant 를 반환.
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(ownerClaimant, realOwner, ephemeralPage),
            metadata = null
        )
        return Triple(document, realOwner, y2.id)
    }

    @Test
    fun `resolveCaretPosition fails loud when the slice owner resolved by computePageTextSlice omits the paragraph`() {
        val engine = newEngine()
        val (document, _, y2Id) = buildDocumentWithMismatchedSliceOwner()

        val exception = assertThrows(IllegalStateException::class.java) {
            engine.resolveCaretPosition(document, y2Id, charOffset = 0, affinity = CursorAffinity.Downstream)
        }
        assertThat(exception.message).contains("paraIndex=2")
        assertThat(exception.message).contains("slice entry missing")
    }

    @Test
    fun `resolveSelectionBounds skips a displayPage when the slice owner it resolves omits the paragraph`() {
        val engine = newEngine()
        val (document, _, y2Id) = buildDocumentWithMismatchedSliceOwner()

        val fragments = engine.resolveSelectionBounds(
            document = document,
            startParagraphId = y2Id,
            startCharOffset = 0,
            endParagraphId = y2Id,
            endCharOffset = 1
        )

        assertThat(fragments).isEmpty()
    }
}
