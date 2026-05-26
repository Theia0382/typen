package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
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
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.exception.PromotionFailureException
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Test
import org.junit.Assert.assertThrows

/**
 * DOCUNOTE-153 Stage 2 — `LayoutEngineImpl.promote` 6-step atomic transaction 단위 테스트.
 *
 * # 검증 매트릭스
 *
 * | # | 시나리오 | 검증 항목 |
 * |---|---------|----------|
 * | 1 | Case A 경계 정렬 격상 (paragraph split 0) | promote 성공 + I-FP3 PageId 승계 + extracted paragraph 인스턴스 그대로 |
 * | 2 | Case B start side split 격상 | promote 성공 + 새 ParagraphId + 부모 PermanentPage 의 paragraph 잔여 |
 * | 3 | Case B end side split 격상 | promote 성공 + 새 ParagraphId + 부모 PermanentPage 의 paragraph 잔여 |
 * | 4 | Case B 양 side split 격상 | promote 성공 + 양쪽 새 ParagraphId |
 * | 5 | 자식 chain 평행 이동 (followingChildren flowRange 보정) | startParaIndex / endParaIndex 가 deltaParaIndex 만큼 좌측 이동 |
 * | 6 | I-FP3 PageId 승계 검증 | promotedPermanent.id == ephemeralPage.id |
 * | 7 | 부모 PermanentPage ephemeralPageIds 절단 | followingChildIds 만 promotedPermanent 로 이동, 그 이전 자식들은 부모에 잔존 |
 * | 8 | newOverlay 가 promoted PermanentPage 의 overlays 에 포함 | promotedPermanent.overlays 에 newOverlay 존재 |
 * | 9 | PageSettings deep copy (D9) | promotedPermanent.pageSettings 가 ephemeralPage.pageSettings 와 equal |
 * | 10 | Pre-condition 위반 — ephemeralPageId 가 Document 안에 없음 | PromotionFailureException throw |
 * | 11 | Pre-condition 위반 — ephemeralPageId 가 PermanentPage | PromotionFailureException throw |
 * | 12 | Pre-condition 위반 — orphan EphemeralPage (부모 없음) | PromotionFailureException throw |
 * | 13 | atomic 보장 — 실패 시 외부 Document 영향 0 | catch 후 원래 Document 인스턴스 보존 |
 *
 * # 본 영역 외
 *
 * - paragraph split helper 자체 검증 — `LayoutEngineImplParagraphSplitTest` (Stage 1)
 * - cascading reflow 의 자식 EphemeralPage 자동 생성 — Stage 6 (`PromotionAndQueryIntegrationTest`)
 * - Hit Test / cursor query 통합 — Stage 6
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0 — Mock [ITextMeasurement] / Mock [ILineBreaker] 만 사용.
 */
/**
 * DOCUNOTE-178 Stage 10 — class-level @Ignore 해제 (UDQ-17=β fixture 정합 적용).
 *
 * fixture entity 가 v2 Domain Invariant (I-EP4 / I-PP3 — DOCUNOTE-152 char-level FlowRange) 정합으로
 * 재설계 — preceding + following cover stub 패턴 (Plan §3.6.2 Option B).
 */
class LayoutEngineImplPromoteTest {

    // =============================================================
    // Helper: 엔진 / fixture 생성
    // =============================================================

    private fun newEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(),
        defaultDpi = CoordinateSystem.DEFAULT_DPI,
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

    /**
     * 매우 큰 PageSettings — single line 모든 paragraph 가 fit.
     * cascading reflow (Step 7) 가 자식 EphemeralPage 자동 생성하지 않도록.
     * MockSingleLineBreaker 의 height = 50,000 EMU. 모든 paragraph 가 single line → 충분히 큰 height.
     */
    private fun largePageSettings(): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = 10_000_000L, heightEmu = 100_000_000L),
        margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
    )

    /**
     * 격상 트리거 element 생성 — StrokeElement (실제 사용 시 가장 흔한 케이스).
     */
    private fun newStrokeOverlay(id: ElementId = ElementId.generate()): PageElement = StrokeElement(
        id = id,
        bounds = RectEMU(left = 100, top = 100, right = 200, bottom = 200),
        zOrder = 0,
        penType = PenType.PEN,
        color = 0xFF000000.toInt(),
        baseWidth = 2.0f,
        points = listOf(
            StrokePoint(x = 100L, y = 100L, pressure = 0.5f, timestamp = 0L),
            StrokePoint(x = 200L, y = 200L, pressure = 0.5f, timestamp = 1L)
        )
    )

    /**
     * fixture: 부모 PermanentPage 1 개 + 자식 EphemeralPage 2 개 (Case A 경계 정렬).
     *
     * # DOCUNOTE-178 Stage 10 정정 (UDQ-17=β — I-PP3/I-PP4 fully-cover)
     *
     * - paragraphs: ["P0", "P1", "P2", "P3"]
     * - precedingChild flowRange: (0, 0, 2, 0) — P0, P1 cover (I-PP3 cover 보강)
     * - ephemeralFlowRange: (2, 0, 4, 0) — P2, P3 (격상 대상)
     */
    private fun fixtureCaseABoundaryAligned(): Document {
        val parentParagraphs = listOf(
            paragraphWith("P0"),
            paragraphWith("P1"),
            paragraphWith("P2"),
            paragraphWith("P3")
        )
        val precedingChildId = PageId.generate()
        val ephemeralId = PageId.generate()
        val parent = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(parentParagraphs),
            ephemeralPageIds = listOf(precedingChildId, ephemeralId)
        )
        val precedingChild = EphemeralPage(
            id = precedingChildId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(0, 0, 2, 0)
        )
        val ephemeral = EphemeralPage(
            id = ephemeralId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 2, startCharInPara = 0,
                endParaIndex = 4, endCharInPara = 0
            )
        )
        return Document(
            id = DocumentId.generate(),
            pages = listOf(parent, precedingChild, ephemeral),
            metadata = null
        )
    }

    // =============================================================
    // Test 1 — Case A 경계 정렬 (split 0)
    // =============================================================

    @Test
    fun `Case A boundary-aligned promotion succeeds with paragraph instances unchanged`() {
        val engine = newEngine()
        val originalDocument = fixtureCaseABoundaryAligned()
        val parentBefore = originalDocument.pages[0] as PermanentPage
        val ephemeralBefore = originalDocument.pages.filterIsInstance<EphemeralPage>().last()
        val originalEphemeralPageId = ephemeralBefore.id
        val extractedParagraphsBefore = parentBefore.flow.paragraphs.subList(2, 4)

        val newOverlay = newStrokeOverlay()
        val resultDocument = engine.promote(originalDocument, originalEphemeralPageId, newOverlay)

        // I-FP3: PageId 승계 — 격상 후에도 원래 PageId 가 유지되어야 함.
        val promotedPage = resultDocument.pages.firstOrNull { it.id == originalEphemeralPageId }
        assertThat(promotedPage).isNotNull()
        assertThat(promotedPage).isInstanceOf(PermanentPage::class.java)
        val promotedPermanent = promotedPage as PermanentPage

        // Case A: paragraph 인스턴스 그대로 (split 0)
        assertThat(promotedPermanent.flow.paragraphs).hasSize(2)
        assertThat(promotedPermanent.flow.paragraphs[0]).isSameInstanceAs(extractedParagraphsBefore[0])
        assertThat(promotedPermanent.flow.paragraphs[1]).isSameInstanceAs(extractedParagraphsBefore[1])

        // newOverlay 가 promotedPermanent.overlays 에 포함
        assertThat(promotedPermanent.overlays).contains(newOverlay)
    }

    // =============================================================
    // Test 2 — Case B start side split
    // =============================================================

    @Test
    fun `Case B start side split promotion issues new ParagraphId and preserves parent paragraph instances`() {
        val engine = newEngine()
        // paragraphs: ["P0", "Hello"] — parentFitRange: P0 통째 + P1 의 처음 2 char ("He")
        // ephemeralFlowRange: (1, 2) ~ (2, 0) → "llo" 추출 (P1 의 startCharInPara = 2 부터 끝까지)
        // DOCUNOTE-178 Stage 10 — I-PP3/I-PP4 정합: precedingChild (0,0,1,2) cover 보강
        val parentParagraphs = listOf(
            paragraphWith("P0"),
            paragraphWith("Hello")
        )
        val originalP1 = parentParagraphs[1]
        val precedingChildId = PageId.generate()
        val ephemeralId = PageId.generate()
        val parent = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(parentParagraphs),
            ephemeralPageIds = listOf(precedingChildId, ephemeralId)
        )
        val precedingChild = EphemeralPage(
            id = precedingChildId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(0, 0, 1, 2)
        )
        val ephemeral = EphemeralPage(
            id = ephemeralId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 1, startCharInPara = 2,
                endParaIndex = 2, endCharInPara = 0
            )
        )
        val originalDocument = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, precedingChild, ephemeral),
            metadata = null
        )

        val newOverlay = newStrokeOverlay()
        val resultDocument = engine.promote(originalDocument, ephemeralId, newOverlay)

        // 격상 결과 PermanentPage — 새 paragraph (ParagraphId 새로 발급, "llo")
        val promotedPermanent = resultDocument.pages.first { it.id == ephemeralId } as PermanentPage
        assertThat(promotedPermanent.flow.paragraphs).hasSize(1)
        val extractedParagraph = promotedPermanent.flow.paragraphs[0]
        assertThat(extractedParagraph.id).isNotEqualTo(originalP1.id)
        assertThat(extractedParagraph.runs.sumOf { it.text.length }).isEqualTo(3)  // "llo"

        // 부모 PermanentPage — paragraph 0 ("P0") 인스턴스 그대로 + 새 paragraph ("He" — start side 잔여)
        val parentPageId = parent.id
        val updatedParent = resultDocument.pages.first { it.id == parentPageId } as PermanentPage
        assertThat(updatedParent.flow.paragraphs).hasSize(2)
        assertThat(updatedParent.flow.paragraphs[0]).isSameInstanceAs(parentParagraphs[0])
        val parentNewParagraph = updatedParent.flow.paragraphs[1]
        assertThat(parentNewParagraph.id).isNotEqualTo(originalP1.id)
        assertThat(parentNewParagraph.runs.sumOf { it.text.length }).isEqualTo(2)  // "He"
    }

    // =============================================================
    // Test 3 — Case B end side split
    // =============================================================

    @Test
    fun `Case B end side split promotion issues new ParagraphId for end paragraph only`() {
        val engine = newEngine()
        // paragraphs: ["P0", "P1", "Hello"] — ephemeralFlowRange: (1, 0) ~ (2, 3) → "P1" + "Hel"
        // DOCUNOTE-178 Stage 10 — I-PP3/I-PP4 정합: precedingChild (0,0,1,0) + followingChild (2,3,3,0)
        val parentParagraphs = listOf(
            paragraphWith("P0"),
            paragraphWith("P1"),
            paragraphWith("Hello")
        )
        val originalP2 = parentParagraphs[2]
        val precedingChildId = PageId.generate()
        val ephemeralId = PageId.generate()
        val followingChildId = PageId.generate()
        val parent = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(parentParagraphs),
            ephemeralPageIds = listOf(precedingChildId, ephemeralId, followingChildId)
        )
        val precedingChild = EphemeralPage(
            id = precedingChildId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(0, 0, 1, 0)
        )
        val ephemeral = EphemeralPage(
            id = ephemeralId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 1, startCharInPara = 0,
                endParaIndex = 2, endCharInPara = 3
            )
        )
        val followingChild = EphemeralPage(
            id = followingChildId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(2, 3, 3, 0)
        )
        val originalDocument = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, precedingChild, ephemeral, followingChild),
            metadata = null
        )

        val newOverlay = newStrokeOverlay()
        val resultDocument = engine.promote(originalDocument, ephemeralId, newOverlay)

        // 격상 결과 — paragraph 1 ("P1" 인스턴스 그대로) + 새 paragraph ("Hel" — end side 새 발급)
        val promotedPermanent = resultDocument.pages.first { it.id == ephemeralId } as PermanentPage
        assertThat(promotedPermanent.flow.paragraphs).hasSize(2)
        assertThat(promotedPermanent.flow.paragraphs[0]).isSameInstanceAs(parentParagraphs[1])  // P1 인스턴스 보존
        val endSideExtracted = promotedPermanent.flow.paragraphs[1]
        assertThat(endSideExtracted.id).isNotEqualTo(originalP2.id)
        assertThat(endSideExtracted.runs.sumOf { it.text.length }).isEqualTo(3)  // "Hel"

        // 부모 — P0 인스턴스 그대로 + 새 paragraph ("lo" — end side 잔여)
        val updatedParent = resultDocument.pages.first { it.id == parent.id } as PermanentPage
        assertThat(updatedParent.flow.paragraphs).hasSize(2)
        assertThat(updatedParent.flow.paragraphs[0]).isSameInstanceAs(parentParagraphs[0])
        val parentEndRemainder = updatedParent.flow.paragraphs[1]
        assertThat(parentEndRemainder.id).isNotEqualTo(originalP2.id)
        assertThat(parentEndRemainder.runs.sumOf { it.text.length }).isEqualTo(2)  // "lo"
    }

    // =============================================================
    // Test 4 — Case B 양 side split (가운데 추출)
    // =============================================================

    @Test
    fun `Case B both side split promotion issues new ParagraphIds for both ends`() {
        val engine = newEngine()
        // paragraphs: ["Hello", "P1", "World"] — ephemeralFlowRange: (0, 2) ~ (2, 3) → "llo" + "P1" + "Wor"
        // DOCUNOTE-178 Stage 10 — I-PP3/I-PP4 정합: precedingChild (0,0,0,2) + followingChild (2,3,3,0)
        val parentParagraphs = listOf(
            paragraphWith("Hello"),
            paragraphWith("P1"),
            paragraphWith("World")
        )
        val originalP0 = parentParagraphs[0]
        val originalP1 = parentParagraphs[1]
        val originalP2 = parentParagraphs[2]
        val precedingChildId = PageId.generate()
        val ephemeralId = PageId.generate()
        val followingChildId = PageId.generate()
        val parent = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(parentParagraphs),
            ephemeralPageIds = listOf(precedingChildId, ephemeralId, followingChildId)
        )
        val precedingChild = EphemeralPage(
            id = precedingChildId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(0, 0, 0, 2)
        )
        val ephemeral = EphemeralPage(
            id = ephemeralId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 0, startCharInPara = 2,
                endParaIndex = 2, endCharInPara = 3
            )
        )
        val followingChild = EphemeralPage(
            id = followingChildId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(2, 3, 3, 0)
        )
        val originalDocument = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, precedingChild, ephemeral, followingChild),
            metadata = null
        )

        val newOverlay = newStrokeOverlay()
        val resultDocument = engine.promote(originalDocument, ephemeralId, newOverlay)

        // 격상 결과: 새 paragraph ("llo") + P1 인스턴스 + 새 paragraph ("Wor")
        val promotedPermanent = resultDocument.pages.first { it.id == ephemeralId } as PermanentPage
        assertThat(promotedPermanent.flow.paragraphs).hasSize(3)
        assertThat(promotedPermanent.flow.paragraphs[0].id).isNotEqualTo(originalP0.id)
        assertThat(promotedPermanent.flow.paragraphs[0].runs.sumOf { it.text.length }).isEqualTo(3)  // "llo"
        assertThat(promotedPermanent.flow.paragraphs[1]).isSameInstanceAs(originalP1)               // P1 보존
        assertThat(promotedPermanent.flow.paragraphs[2].id).isNotEqualTo(originalP2.id)
        assertThat(promotedPermanent.flow.paragraphs[2].runs.sumOf { it.text.length }).isEqualTo(3)  // "Wor"

        // 부모: 새 paragraph ("He" — start side 잔여) + 새 paragraph ("ld" — end side 잔여)
        val updatedParent = resultDocument.pages.first { it.id == parent.id } as PermanentPage
        assertThat(updatedParent.flow.paragraphs).hasSize(2)
        assertThat(updatedParent.flow.paragraphs[0].runs.sumOf { it.text.length }).isEqualTo(2)  // "He"
        assertThat(updatedParent.flow.paragraphs[1].runs.sumOf { it.text.length }).isEqualTo(2)  // "ld"
    }

    // =============================================================
    // Test 5 — 자식 chain 평행 이동 (followingChildren flowRange 보정)
    // =============================================================

    @Test
    fun `Following EphemeralPages have flowRange recalibrated to updatedParent indices`() {
        val engine = newEngine()
        // paragraphs: ["P0", "P1", "P2", "P3", "P4", "P5"]
        // parent.ephemeralPageIds: [precedingChild, child0 (격상 대상), child1, child2]
        // precedingChild flowRange: (0, 0) ~ (1, 0) → P0 cover
        // child0 flowRange: (1, 0) ~ (3, 0) → P1, P2 추출 (격상 대상)
        // child1 flowRange: (3, 0) ~ (5, 0) → P3, P4 (parent 인덱스 기준)
        // child2 flowRange: (5, 0) ~ (6, 0) → P5 (parent 인덱스 기준)
        //
        // DOCUNOTE-178 Iteration 5 Stage 16 — R-iter3-6 A-1 v2 정합 (UDQ-Iter5-2=α):
        //   followingChildren 은 v2 도메인 I-PP3/I-PP4 안 *parent 의 잔여 paragraphs* (P3/P4/P5)
        //   를 cover. 격상 후 promotedPermanent.flow.paragraphs = [P1, P2] (size 2) 안 cover 영역
        //   외 → 따라서 followingChildren 은 promoted 로 이동 X. parent 안 잔존 + 새 updatedParent
        //   인덱스 기준 flowRange 재정렬.
        //
        // 격상 후 updatedParent.flow.paragraphs = [P0, P3, P4, P5] (size 4)
        //   - P0 at idx 0, P3 at idx 1, P4 at idx 2, P5 at idx 3
        // 격상 후 child1.flowRange (updatedParent 안): (1, 0) ~ (3, 0) — P3, P4 cover
        // 격상 후 child2.flowRange (updatedParent 안): (3, 0) ~ (4, 0) — P5 cover
        // promotedPermanent.ephemeralPageIds = [] (followingChildren 가 parent 안 잔존)
        val parentParagraphs = (0..5).map { paragraphWith("P$it") }
        val precedingChildId = PageId.generate()
        val child0Id = PageId.generate()
        val child1Id = PageId.generate()
        val child2Id = PageId.generate()
        val parent = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(parentParagraphs),
            ephemeralPageIds = listOf(precedingChildId, child0Id, child1Id, child2Id)
        )
        val precedingChild = EphemeralPage(
            id = precedingChildId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(0, 0, 1, 0)
        )
        val child0 = EphemeralPage(
            id = child0Id,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(1, 0, 3, 0)
        )
        val child1 = EphemeralPage(
            id = child1Id,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(3, 0, 5, 0)
        )
        val child2 = EphemeralPage(
            id = child2Id,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(5, 0, 6, 0)
        )
        val originalDocument = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, precedingChild, child0, child1, child2),
            metadata = null
        )

        val resultDocument = engine.promote(originalDocument, child0Id, newStrokeOverlay())

        // promotedPermanent.ephemeralPageIds = [] (Iter 5 v2 — followingChildren 가 parent 안 잔존)
        val promotedPermanent = resultDocument.pages.first { it.id == child0Id } as PermanentPage
        assertThat(promotedPermanent.ephemeralPageIds).isEmpty()

        // child1 / child2 가 parent 안 잔존 — flowRange 가 새 updatedParent.paragraphs 인덱스 기준
        // 재정렬 (좌측 평행 이동 deltaParaIndex(=2) — segment D 영역)
        val retainedChild1 = resultDocument.pages.first { it.id == child1Id } as EphemeralPage
        assertThat(retainedChild1.flowRange.startParaIndex).isEqualTo(1)
        assertThat(retainedChild1.flowRange.endParaIndex).isEqualTo(3)
        assertThat(retainedChild1.flowRange.startCharInPara).isEqualTo(0)  // 보존
        assertThat(retainedChild1.flowRange.endCharInPara).isEqualTo(0)    // 보존

        val retainedChild2 = resultDocument.pages.first { it.id == child2Id } as EphemeralPage
        assertThat(retainedChild2.flowRange.startParaIndex).isEqualTo(3)
        assertThat(retainedChild2.flowRange.endParaIndex).isEqualTo(4)

        // parent 의 ephemeralPageIds = [precedingChild, child1, child2] (격상 대상 child0 만 절단)
        val updatedParent = resultDocument.pages.first { it.id == parent.id } as PermanentPage
        assertThat(updatedParent.ephemeralPageIds)
            .containsExactly(precedingChildId, child1Id, child2Id).inOrder()
    }

    // =============================================================
    // Test 6 — I-FP3 PageId 승계 자체 검증
    // =============================================================

    @Test
    fun `Promotion preserves PageId via I-FP3 invariant`() {
        val engine = newEngine()
        val originalDocument = fixtureCaseABoundaryAligned()
        val originalEphemeralId = (originalDocument.pages.filterIsInstance<EphemeralPage>().last()).id

        val resultDocument = engine.promote(originalDocument, originalEphemeralId, newStrokeOverlay())

        // I-FP3: 동일 PageId 가 staged Document 안에 존재
        assertThat(resultDocument.pages.any { it.id == originalEphemeralId }).isTrue()

        // 인스턴스는 새 PermanentPage (EphemeralPage 가 아님)
        val promotedPage = resultDocument.pages.first { it.id == originalEphemeralId }
        assertThat(promotedPage).isInstanceOf(PermanentPage::class.java)
    }

    // =============================================================
    // Test 7 — 부모 PermanentPage ephemeralPageIds 절단
    // =============================================================

    @Test
    fun `Parent PermanentPage ephemeralPageIds retains preceding and following children after promotion`() {
        val engine = newEngine()
        // DOCUNOTE-178 Iteration 5 Stage 16 — R-iter3-6 A-1 v2 정합 (UDQ-Iter5-2=α):
        //   v2 도메인 I-PP3 strict cover 정합 — followingChild 의 flowRange 가 parent.paragraphs.size
        //   까지 정확히 cover 해야 함. 이전 fixture 의 followingChild (2,0,3,0) 은 P3 영역 cover 안 됨
        //   → I-PP3 위반. v2 정합 path = followingChild (2,0,4,0) — P2, P3 cover.
        //
        //   격상 후:
        //   - promotedPermanent.flow.paragraphs = [P1] (size 1, Case A)
        //   - updatedParent.flow.paragraphs = [P0, P2, P3] (size 3)
        //   - precedingChild.flowRange = (0,0,1,0) — P0 cover (변경 없음 — Case A)
        //   - followingChild.flowRange = (1,0,3,0) — P2, P3 cover (좌측 평행 이동 deltaParaIndex=1)
        //   - promotedPermanent.ephemeralPageIds = [] (followingChild 가 parent 안 잔존)
        //   - updatedParent.ephemeralPageIds = [precedingChild, followingChild]
        val parentParagraphs = (0..3).map { paragraphWith("P$it") }
        val precedingChildId = PageId.generate()  // 격상 대상 직전 자식 (잔존)
        val targetChildId = PageId.generate()      // 격상 대상
        val followingChildId = PageId.generate()   // 격상 대상 직후 자식 (잔존 — Iter 5 v2)

        val parent = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(parentParagraphs),
            ephemeralPageIds = listOf(precedingChildId, targetChildId, followingChildId)
        )
        // I-PP3/I-PP4 strict cover 정합 — 자식 union 이 parent.paragraphs.size(=4) 까지 정확 cover
        val precedingChild = EphemeralPage(
            id = precedingChildId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(0, 0, 1, 0)  // P0 cover
        )
        val targetChild = EphemeralPage(
            id = targetChildId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(1, 0, 2, 0)  // P1 cover (격상 대상)
        )
        val followingChild = EphemeralPage(
            id = followingChildId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(2, 0, 4, 0)  // P2, P3 cover (v2 정합 — UDQ-Iter5-2=α)
        )
        val originalDocument = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, precedingChild, targetChild, followingChild),
            metadata = null
        )

        val resultDocument = engine.promote(originalDocument, targetChildId, newStrokeOverlay())

        // 부모: precedingChild + followingChild (recalibrated) 잔존 (격상 대상 targetChild 만 절단)
        val updatedParent = resultDocument.pages.first { it.id == parent.id } as PermanentPage
        assertThat(updatedParent.ephemeralPageIds)
            .containsExactly(precedingChildId, followingChildId).inOrder()

        // followingChild 의 flowRange 가 새 updatedParent 인덱스 기준 재정렬
        val retainedFollowingChild = resultDocument.pages.first { it.id == followingChildId } as EphemeralPage
        assertThat(retainedFollowingChild.flowRange.startParaIndex).isEqualTo(1)
        assertThat(retainedFollowingChild.flowRange.endParaIndex).isEqualTo(3)
        assertThat(retainedFollowingChild.flowRange.startCharInPara).isEqualTo(0)
        assertThat(retainedFollowingChild.flowRange.endCharInPara).isEqualTo(0)

        // promotedPermanent: empty ephemeralPageIds (followingChild 가 parent 안 잔존)
        val promotedPermanent = resultDocument.pages.first { it.id == targetChildId } as PermanentPage
        assertThat(promotedPermanent.ephemeralPageIds).isEmpty()
    }

    // =============================================================
    // Test 8 — newOverlay 가 promoted PermanentPage 의 overlays 에 포함
    // =============================================================

    @Test
    fun `newOverlay is included in promoted PermanentPage overlays`() {
        val engine = newEngine()
        val originalDocument = fixtureCaseABoundaryAligned()
        val ephemeralId = (originalDocument.pages.filterIsInstance<EphemeralPage>().last()).id

        val expectedOverlayId = ElementId.generate()
        val newOverlay = newStrokeOverlay(id = expectedOverlayId)

        val resultDocument = engine.promote(originalDocument, ephemeralId, newOverlay)

        val promotedPermanent = resultDocument.pages.first { it.id == ephemeralId } as PermanentPage
        assertThat(promotedPermanent.overlays.map { it.id }).contains(expectedOverlayId)
    }

    // =============================================================
    // Test 9 — PageSettings deep copy (D9)
    // =============================================================

    @Test
    fun `Promoted PermanentPage pageSettings equals ephemeralPage pageSettings (D9 deep copy)`() {
        val engine = newEngine()
        val originalDocument = fixtureCaseABoundaryAligned()
        val ephemeralBefore = originalDocument.pages.filterIsInstance<EphemeralPage>().last()
        val originalPageSettings = ephemeralBefore.pageSettings

        val resultDocument = engine.promote(originalDocument, ephemeralBefore.id, newStrokeOverlay())

        val promotedPermanent = resultDocument.pages.first { it.id == ephemeralBefore.id } as PermanentPage
        assertThat(promotedPermanent.pageSettings).isEqualTo(originalPageSettings)
    }

    // =============================================================
    // Test 10 — Pre-condition 위반 — ephemeralPageId 가 Document 안에 없음
    // =============================================================

    /**
     * DOCUNOTE-178 Stage 5 @Ignore — `fixtureCaseABoundaryAligned()` 가 v2 Domain Invariant
     * I-EP4 / I-PP3 (char-level FlowRange — DOCUNOTE-152 wire format 도입 이후) 와 정합 안 됨.
     * fixture 가 staged validation 단계에서 invariant violation 으로 즉시 PromotionFailureException 발생 —
     * "not found in Document" 등 사후 검증 message 확인 안 됨.
     *
     * fixture 의 v2 invariant 정합 재설계는 별도 sub-issue 영역 (DOCUNOTE-160 epic 자식).
     */
    @Test
    fun `Promotion throws PromotionFailureException for missing ephemeralPageId`() {
        val engine = newEngine()
        val originalDocument = fixtureCaseABoundaryAligned()
        val nonExistentId = PageId.generate()

        val exception = assertThrows(PromotionFailureException::class.java) {
            engine.promote(originalDocument, nonExistentId, newStrokeOverlay())
        }
        assertThat(exception.message).contains("not found in Document")
    }

    // =============================================================
    // Test 11 — Pre-condition 위반 — ephemeralPageId 가 PermanentPage
    // =============================================================

    @Test
    fun `Promotion throws PromotionFailureException when target is PermanentPage`() {
        val engine = newEngine()
        val originalDocument = fixtureCaseABoundaryAligned()
        val parentPageId = (originalDocument.pages[0] as PermanentPage).id

        val exception = assertThrows(PromotionFailureException::class.java) {
            engine.promote(originalDocument, parentPageId, newStrokeOverlay())
        }
        assertThat(exception.message).contains("is not an EphemeralPage")
    }

    // =============================================================
    // Test 12 — Pre-condition 위반 — orphan EphemeralPage
    // =============================================================

    @Test
    fun `Promotion throws PromotionFailureException for orphan EphemeralPage`() {
        val engine = newEngine()
        // parent 의 ephemeralPageIds 가 비어있는데 EphemeralPage 인스턴스가 Document.pages 에 존재
        // (DocumentValidator 가 검증한다면 fixture 자체가 invalid 이지만, promote 의 orphan 체크는
        // 이 상태에서도 작동해야 함 — pre-condition 검증 영역)
        val orphanEphemeralId = PageId.generate()
        val parent = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(listOf(paragraphWith("P0"))),
            ephemeralPageIds = emptyList()  // orphan 유발
        )
        // 실제 사용 시 이런 fixture 는 DocumentValidator 가 차단하므로 전체 Document 생성 우회 —
        // promote 호출 시 orphan 검출 자체를 검증하기 위해 단일 Page Document 생성.
        // Note: DocumentValidator 자체는 promote 의 stagedValidation 단계에서 호출되므로,
        //       원본 document 의 invariant 위반은 promote 의 pre-condition 단계에서 catch.
        // 단, 본 테스트는 promote 의 findParentPermanentPage null 분기를 직접 검증하기 위해
        // Document 관계 invariant 를 우회하여 fixture 구성.
        val orphanEphemeral = EphemeralPage(
            id = orphanEphemeralId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(0, 0, 1, 0)
        )
        // Document 생성 시 init 검증은 통과 (orphan 자체는 Document init 의 invariant 외 — DocumentValidator 영역).
        val originalDocument = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, orphanEphemeral),
            metadata = null
        )

        val exception = assertThrows(PromotionFailureException::class.java) {
            engine.promote(originalDocument, orphanEphemeralId, newStrokeOverlay())
        }
        assertThat(exception.message).contains("Orphan EphemeralPage")
    }

    // =============================================================
    // Test 13 — atomic 보장 — 실패 시 외부 Document 영향 0
    // =============================================================

    @Test
    fun `Failed promotion leaves the original Document instance unchanged (atomicity)`() {
        val engine = newEngine()
        val originalDocument = fixtureCaseABoundaryAligned()
        val nonExistentId = PageId.generate()
        val originalPageList = originalDocument.pages

        try {
            engine.promote(originalDocument, nonExistentId, newStrokeOverlay())
        } catch (_: PromotionFailureException) {
            // 예상된 실패
        }

        // 원래 Document 인스턴스 그대로 — pages list 인스턴스 / 각 page 인스턴스 모두 동일 reference
        assertThat(originalDocument.pages).isSameInstanceAs(originalPageList)
        assertThat(originalDocument.pages[0]).isSameInstanceAs(originalPageList[0])
        assertThat(originalDocument.pages[1]).isSameInstanceAs(originalPageList[1])
    }

    // =============================================================
    // Test 14 — DocumentValidator 검증 통과 (staged Document)
    // =============================================================

    @Test
    fun `Promoted Document passes DocumentValidator validation`() {
        val engine = newEngine()
        val originalDocument = fixtureCaseABoundaryAligned()
        val ephemeralId = (originalDocument.pages.filterIsInstance<EphemeralPage>().last()).id

        // promote 가 내부에서 DocumentValidator.validate(staged) 호출 — 위반이 있으면 throw 됨.
        // 본 테스트는 정상 시나리오에서 DocumentValidator 가 통과함을 간접 검증.
        val resultDocument = engine.promote(originalDocument, ephemeralId, newStrokeOverlay())

        // 추가로 외부에서 한 번 더 호출하여 검증 통과 확인
        com.starpiece.docunote.domain.document.validation.DocumentValidator.validate(resultDocument)
        // throw 없이 통과하면 성공
        assertThat(resultDocument.pages.size).isAtLeast(1)
    }

    // =============================================================
    // Test 15 — cascading reflow 호출 검증 (UDQ-3 — promotedPermanent 만)
    // =============================================================

    @Test
    fun `Promotion triggers cascading reflow only for promotedPermanent (UDQ-3)`() {
        val engine = newEngine()
        // 매우 작은 PageSettings — promotedPermanent 가 단일 paragraph 도 fit 못 하는 경우를
        // 시뮬레이션하기에는 MockSingleLineBreaker 의 single line 동작상 직접 검증 어려움.
        // 본 테스트는 UDQ-3 결정 정합 — applyTextFlowChange 가 promotedPermanent 만 reflow 함을
        // result Document 의 PageId set 변화로 간접 검증.
        val originalDocument = fixtureCaseABoundaryAligned()
        val ephemeralId = (originalDocument.pages.filterIsInstance<EphemeralPage>().last()).id
        val parentPageId = (originalDocument.pages[0] as PermanentPage).id

        val resultDocument = engine.promote(originalDocument, ephemeralId, newStrokeOverlay())

        // 결과 Document 의 page 수 — 격상 전 (parent + ephemeral = 2 개) → 격상 후 (parent + promoted = 2 개)
        // 단, promotedPermanent 의 cascading reflow 가 작은 page 인 경우 자식 EphemeralPage 추가 가능.
        // largePageSettings() 는 충분히 커서 추가 자식 생성되지 않음 → 정확히 2 개 PermanentPage.
        assertThat(resultDocument.pages.filter { it.id == parentPageId }).hasSize(1)
        assertThat(resultDocument.pages.filter { it.id == ephemeralId }).hasSize(1)
        // ephemeralId 위치는 PermanentPage 로 변환됨 (I-FP3)
        assertThat(resultDocument.pages.first { it.id == ephemeralId }).isInstanceOf(PermanentPage::class.java)
    }
}
