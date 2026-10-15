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
import com.starpiece.docunote.testStroke

/**
 *   — `LayoutEngineImpl.promote` 6-step atomic transaction 단위 테스트.
 *
 * # 검증 매트릭스
 *
 * | # | 시나리오 | 검증 항목 |
 * |---|---------|----------|
 * | 1 | Case A 경계 정렬 격상 (paragraph split 0) | promote 성공 + I-FP3 PageId 승계 + extracted paragraph 인스턴스 그대로 |
 * | 2 | Case B start side split 격상 | promote 성공 + 새 ParagraphId + 부모 PermanentPage 의 paragraph 잔여 |
 * | 3 | 격상은 E 의 원 end 경계에서 split 을 일으키지 않는다 (음성 계약) | 원 end 문단이 인스턴스 그대로 promoted 에 잔존 + 부모에 꼬리 조각 무생성 |
 * | 4 | Case B 는 시작 경계만 분할된다 (음성 계약) | 시작 경계 새 ParagraphId 1 개 + end 경계 무분할 |
 * | 5 | 중간 자식 격상 — 원 시각 슬롯 보존 + 후행 형제 자연 병합 | pages 리터럴 배열 + promoted 인덱스 불변 + promoted.flow 가 꼬리 문단 전량 보유 |
 * | 6 | I-FP3 PageId 승계 검증 | promotedPermanent.id == ephemeralPage.id |
 * | 7 | 부모 PermanentPage 는 격상 대상 이후 형제를 전량 잃는다 (동반 이관, 소유자 축) | 부모 ephemeralPageIds = preceding 단독 + 후행 형제는 promoted 에 흡수 |
 * | 8 | newOverlay 가 promoted PermanentPage 의 overlays 에 포함 | promotedPermanent.overlays 에 newOverlay 존재 |
 * | 9 | PageSettings deep copy (D9) | promotedPermanent.pageSettings 가 ephemeralPage.pageSettings 와 equal |
 * | 10 | Pre-condition 위반 — ephemeralPageId 가 Document 안에 없음 | PromotionFailureException throw |
 * | 11 | Pre-condition 위반 — ephemeralPageId 가 PermanentPage | PromotionFailureException throw |
 * | 12 | Pre-condition 위반 — orphan EphemeralPage (부모 없음) | PromotionFailureException throw |
 * | 13 | atomic 보장 — 실패 시 외부 Document 영향 0 | catch 후 원래 Document 인스턴스 보존 |
 * | 14 | staged Document 의 DocumentValidator 검증 통과 | promote 산출 Document 가 전 불변식 통과 |
 * | 15 | cascading reflow 호출 범위 | promotedPermanent 에 대해서만 재유도 (UDQ-3) |
 * | 16 | `newOverlay = null` 격상 (overlay 선택화) | promoted.overlays 빈 / I-FP3 id 승계 / 부모 chain 절단 / precedingChild flowRange 재정렬 |
 *
 * # 본 영역 외
 *
 * - paragraph split helper 자체 검증 — `ParagraphRangeSplitterTest`
 * - Step 2 자식 번역 산식(평행 이동 + char 원점 보정) 자체 검증 —
 *   `LayoutEngineImplPromotedChildTranslationTest` (internal helper 직접 호출)
 * - 실물 오버플로 문서에서의 슬롯 보존·자식 생존 분기 — `LayoutEngineImplPromoteSlotPreservationTest`
 * - cascading reflow 의 자식 EphemeralPage 자동 생성 —  (`PromotionAndQueryIntegrationTest`)
 * - Hit Test / cursor query 통합
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0 — Mock [ITextMeasurement] / Mock [ILineBreaker] 만 사용.
 */
class LayoutEngineImplPromoteTest {

    // =============================================================
    // Helper: 엔진 / fixture 생성
    // =============================================================

    private fun newEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(),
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
    private fun newStrokeOverlay(id: ElementId = ElementId.generate()): PageElement = testStroke(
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
     * I-PP3/I-PP4 cover 구성:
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
        val resultDocument = engine.promote(originalDocument, originalEphemeralPageId, newOverlay).document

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
        //   — I-PP3/I-PP4 정합: precedingChild (0,0,1,2) cover 보강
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
        val resultDocument = engine.promote(originalDocument, ephemeralId, newOverlay).document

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
    // Test 3 — 격상은 E 의 원 end 경계에서 split 을 발생시키지 않는다 (음성 계약)
    // =============================================================

    /**
     * 격상 추출 범위가 `[E.start, flow 끝)` 으로 넓혀지므로, 격상 대상의 원래 end 경계
     * (`endCharInPara > 0`)에서의 char-level split 은 더 이상 발생하지 않는다 — 그 경계를
     * 넘어서는 후행 콘텐츠까지 promoted 로 통째로 흡수되기 때문이다(end-side split 소멸은
     * EphemeralPage 렌더가 원래 끝 문단을 통째로 그리던 표시와 정합하는 개선이다). helper
     * 층위의 end-side split 커버리지는 `ParagraphRangeSplitterTest` 가 별도로 보유하므로
     * (`Case B end side split issues new ParagraphId for end paragraph only`) 이 재작성으로 인한
     * 커버리지 손실은 없다.
     */
    @Test
    fun `Case B end side promotion does not split at the original end boundary`() {
        val engine = newEngine()
        // paragraphs: ["P0", "P1", "Hello"] — ephemeralFlowRange: (1, 0) ~ (2, 3) → "P1" + "Hel"
        //   — I-PP3/I-PP4 정합: precedingChild (0,0,1,0) + followingChild (2,3,3,0)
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
        val resultDocument = engine.promote(originalDocument, ephemeralId, newOverlay).document

        // 격상 결과 — end 경계에서 split 되지 않으므로 "Hello" 가 원 인스턴스 그대로 promoted 말미에 온다.
        val promotedPermanent = resultDocument.pages.first { it.id == ephemeralId } as PermanentPage
        assertThat(promotedPermanent.flow.paragraphs).hasSize(2)
        assertThat(promotedPermanent.flow.paragraphs[0]).isSameInstanceAs(parentParagraphs[1])  // P1 인스턴스 보존
        assertThat(promotedPermanent.flow.paragraphs.last()).isSameInstanceAs(originalP2)  // "Hello" 원 인스턴스 그대로 (split 0)

        // 부모 — "P0" 단독 (end 경계 잔여 paragraph 없음)
        val updatedParent = resultDocument.pages.first { it.id == parent.id } as PermanentPage
        assertThat(updatedParent.flow.paragraphs).hasSize(1)
        assertThat(updatedParent.flow.paragraphs[0]).isSameInstanceAs(parentParagraphs[0])

        // 후행 형제("lo" 잔여를 cover 하던 followingChild)는 promoted 의 넓힌 flow 에 자연
        // 병합되어 문서에서 소멸한다 (largePageSettings — 재유도 오버플로 없음, 분기 결정론 고정).
        assertThat(resultDocument.pages.none { it.id == followingChildId }).isTrue()
        assertThat(promotedPermanent.ephemeralPageIds).isEmpty()
    }

    // =============================================================
    // Test 4 — Case B 는 시작 경계만 분할되고 end 경계는 무분할 (음성 계약)
    // =============================================================

    /**
     * 격상 추출 범위가 `[E.start, flow 끝)` 으로 넓혀지므로, 시작 경계(char 2)의 split 은
     * 그대로 발생하지만 원래의 end 경계(char 3)에서의 split 은 더 이상 발생하지 않는다 —
     * 그 경계를 넘어서는 "World" 전체가 promoted 로 통째로 흡수된다. helper 층위의 both-side
     * split 커버리지는 `ParagraphRangeSplitterTest` 가 별도로 보유한다
     * (`Case B start and end side split issues new ParagraphId for both`).
     */
    @Test
    fun `Case B start-side split promotion leaves the end boundary unsplit`() {
        val engine = newEngine()
        // paragraphs: ["Hello", "P1", "World"] — ephemeralFlowRange: (0, 2) ~ (2, 3) → "llo" + "P1" + "Wor"
        //   — I-PP3/I-PP4 정합: precedingChild (0,0,0,2) + followingChild (2,3,3,0)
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
        val resultDocument = engine.promote(originalDocument, ephemeralId, newOverlay).document

        // 격상 결과: 새 paragraph ("llo") + P1 인스턴스 + "World" 원 인스턴스 그대로 (end 경계 무분할)
        val promotedPermanent = resultDocument.pages.first { it.id == ephemeralId } as PermanentPage
        assertThat(promotedPermanent.flow.paragraphs).hasSize(3)
        assertThat(promotedPermanent.flow.paragraphs[0].id).isNotEqualTo(originalP0.id)
        assertThat(promotedPermanent.flow.paragraphs[0].runs.sumOf { it.text.length }).isEqualTo(3)  // "llo"
        assertThat(promotedPermanent.flow.paragraphs[1]).isSameInstanceAs(originalP1)               // P1 보존
        assertThat(promotedPermanent.flow.paragraphs[2]).isSameInstanceAs(originalP2)               // "World" 원 인스턴스 그대로 (split 0)

        // 부모: 새 paragraph ("He" — start side 잔여) 단독 — end 경계 잔여 paragraph 없음.
        val updatedParent = resultDocument.pages.first { it.id == parent.id } as PermanentPage
        assertThat(updatedParent.flow.paragraphs).hasSize(1)
        assertThat(updatedParent.flow.paragraphs[0].id).isNotEqualTo(originalP0.id)
        assertThat(updatedParent.flow.paragraphs[0].runs.sumOf { it.text.length }).isEqualTo(2)  // "He"

        // 후행 형제는 promoted 의 넓힌 flow 에 자연 병합되어 문서에서 소멸한다.
        assertThat(resultDocument.pages.none { it.id == followingChildId }).isTrue()
        assertThat(promotedPermanent.ephemeralPageIds).isEmpty()
    }

    // =============================================================
    // Test 5 — 중간 자식 격상: 원 시각 슬롯 보존 + 후행 형제 전량 자연 병합
    // =============================================================

    /**
     * 추출 범위가 `[E.start, flow 끝)` 으로 넓혀지므로 child1 / child2 도 promoted 로 동반
     * 이관된다. `largePageSettings` 를 쓰므로 promoted 의 넓힌 flow(P1~P5, 5 paragraph)가
     * 자체 fit 영역을 넘지 않아 Step 7 재유도는 빈 chain 을 산출한다 — child1 / child2 는
     * 콘텐츠가 이미 promoted.flow 에 흡수된 채 문서에서 소멸한다(자연 병합 분기, §0-1 — 실측
     * 확정, `NoSuchElementException` 으로 관측).
     */
    @Test
    fun `Promoting a middle Auto-Creation child preserves its visual slot and absorbs following siblings`() {
        val engine = newEngine()
        // paragraphs: ["P0", "P1", "P2", "P3", "P4", "P5"]
        // parent.ephemeralPageIds: [precedingChild, child0 (격상 대상), child1, child2]
        // precedingChild flowRange: (0, 0) ~ (1, 0) → P0 cover
        // child0 flowRange: (1, 0) ~ (3, 0) → P1, P2 (격상 대상)
        // child1 flowRange: (3, 0) ~ (5, 0) → P3, P4 (parent 인덱스 기준)
        // child2 flowRange: (5, 0) ~ (6, 0) → P5 (parent 인덱스 기준)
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
        val slotBefore = originalDocument.pages.indexOfFirst { it.id == child0Id }

        val resultDocument = engine.promote(originalDocument, child0Id, newStrokeOverlay()).document

        // 슬롯 보존 리터럴 배열 — promoted 가 격상 전 child0 의 위치를 유지한다. child1 / child2
        // 는 자연 병합으로 문서에서 소멸하므로 pages 는 [parent, precedingChild, promoted] 3 개.
        assertThat(resultDocument.pages.map { it.id }).containsExactly(
            parent.id, precedingChildId, child0Id
        ).inOrder()
        assertThat(resultDocument.pages.indexOfFirst { it.id == child0Id }).isEqualTo(slotBefore)

        // promoted — P1~P5 전량을 인스턴스 그대로 보유 (경계 정렬, split 0), 자식 chain 은 빈다.
        val promotedPermanent = resultDocument.pages.first { it.id == child0Id } as PermanentPage
        assertThat(promotedPermanent.ephemeralPageIds).isEmpty()
        assertThat(promotedPermanent.flow.paragraphs.map { it.runs.first().text })
            .containsExactly("P1", "P2", "P3", "P4", "P5")
            .inOrder()

        // child1 / child2 는 문서에서 완전히 소멸한다 (자연 병합).
        assertThat(resultDocument.pages.none { it.id == child1Id }).isTrue()
        assertThat(resultDocument.pages.none { it.id == child2Id }).isTrue()

        // 부모는 precedingChild 만 잔존한다 (중간 자식 격상 leg 겸용).
        val updatedParent = resultDocument.pages.first { it.id == parent.id } as PermanentPage
        assertThat(updatedParent.ephemeralPageIds).containsExactly(precedingChildId)
        assertThat(updatedParent.flow.paragraphs.map { it.runs.first().text }).containsExactly("P0")

        com.starpiece.docunote.domain.document.validation.DocumentValidator.validate(resultDocument)
    }

    // =============================================================
    // Test 6 — I-FP3 PageId 승계 자체 검증
    // =============================================================

    @Test
    fun `Promotion preserves PageId via I-FP3 invariant`() {
        val engine = newEngine()
        val originalDocument = fixtureCaseABoundaryAligned()
        val originalEphemeralId = (originalDocument.pages.filterIsInstance<EphemeralPage>().last()).id

        val resultDocument = engine.promote(originalDocument, originalEphemeralId, newStrokeOverlay()).document

        // I-FP3: 동일 PageId 가 staged Document 안에 존재
        assertThat(resultDocument.pages.any { it.id == originalEphemeralId }).isTrue()

        // 인스턴스는 새 PermanentPage (EphemeralPage 가 아님)
        val promotedPage = resultDocument.pages.first { it.id == originalEphemeralId }
        assertThat(promotedPage).isInstanceOf(PermanentPage::class.java)
    }

    // =============================================================
    // Test 7 — 부모 PermanentPage 는 격상 대상 이후 형제를 전량 잃는다 (동반 이관, 소유자 축)
    // =============================================================

    /**
     * followingChild 의 번역 flowRange 리터럴 `(1,0,3,0)` 은 "parent 잔존 + 좌측 평행 이동"
     * 모델과 "promoted 로 동반 이관 + 번역" 모델 양쪽에서 우연히 같은 값이 나온다 — id 조회
     * 단언만으로는 두 모델을 구분하지 못한다(우연 일치 함정). 본 테스트는 **소유자 축**
     * (followingChild 가 최종적으로 어디에 속하는가)을 명시 단언해 그 함정을 차단한다.
     */
    @Test
    fun `Parent PermanentPage loses all children after promotion — following sibling is carried to promoted`() {
        val engine = newEngine()
        // 도메인 I-PP3 (마지막 자식 end 검사) 정합 — followingChild 의 flowRange 가
        // parent.paragraphs.size(=4) 까지 정확히 cover 해야 함. followingChild (2,0,4,0) — P2, P3 cover.
        val parentParagraphs = (0..3).map { paragraphWith("P$it") }
        val precedingChildId = PageId.generate()  // 격상 대상 직전 자식 (잔존)
        val targetChildId = PageId.generate()      // 격상 대상
        val followingChildId = PageId.generate()   // 격상 대상 직후 자식 (동반 이관)

        val parent = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(parentParagraphs),
            ephemeralPageIds = listOf(precedingChildId, targetChildId, followingChildId)
        )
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
            flowRange = FlowRange(2, 0, 4, 0)  // P2, P3 cover
        )
        val originalDocument = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, precedingChild, targetChild, followingChild),
            metadata = null
        )

        val resultDocument = engine.promote(originalDocument, targetChildId, newStrokeOverlay()).document

        // 부모: precedingChild 만 잔존 — 격상 대상과 후행 형제 모두 절단.
        val updatedParent = resultDocument.pages.first { it.id == parent.id } as PermanentPage
        assertThat(updatedParent.ephemeralPageIds).containsExactly(precedingChildId)

        // 소유자 축 — followingChild 는 promoted 의 넓힌 flow(largePageSettings, 3 paragraph)에
        // 자연 병합되어 문서에서 소멸한다 (분기 결정론 고정).
        assertThat(resultDocument.pages.none { it.id == followingChildId }).isTrue()
        val promotedPermanent = resultDocument.pages.first { it.id == targetChildId } as PermanentPage
        assertThat(promotedPermanent.ephemeralPageIds).isEmpty()
        assertThat(promotedPermanent.flow.paragraphs.map { it.runs.first().text })
            .containsExactly("P1", "P2", "P3")
            .inOrder()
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

        val resultDocument = engine.promote(originalDocument, ephemeralId, newOverlay).document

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

        val resultDocument = engine.promote(originalDocument, ephemeralBefore.id, newStrokeOverlay()).document

        val promotedPermanent = resultDocument.pages.first { it.id == ephemeralBefore.id } as PermanentPage
        assertThat(promotedPermanent.pageSettings).isEqualTo(originalPageSettings)
    }

    // =============================================================
    // Test 10 — Pre-condition 위반 — ephemeralPageId 가 Document 안에 없음
    // =============================================================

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
        val resultDocument = engine.promote(originalDocument, ephemeralId, newStrokeOverlay()).document

        // 추가로 외부에서 한 번 더 호출하여 검증 통과 확인
        com.starpiece.docunote.domain.document.validation.DocumentValidator.validate(resultDocument)
        // throw 없이 통과하면 성공
        assertThat(resultDocument.pages.size).isAtLeast(1)
    }

    // =============================================================
    // Test 15 — cascading reflow 호출 검증 ( — promotedPermanent 만)
    // =============================================================

    @Test
    fun `Promotion triggers cascading reflow only for promotedPermanent (UDQ-3)`() {
        val engine = newEngine()
        // 매우 작은 PageSettings — promotedPermanent 가 단일 paragraph 도 fit 못 하는 경우를
        // 시뮬레이션하기에는 MockSingleLineBreaker 의 single line 동작상 직접 검증 어려움.
        // 본 테스트는  결정 정합 — applyTextFlowChange 가 promotedPermanent 만 reflow 함을
        // result Document 의 PageId set 변화로 간접 검증.
        val originalDocument = fixtureCaseABoundaryAligned()
        val ephemeralId = (originalDocument.pages.filterIsInstance<EphemeralPage>().last()).id
        val parentPageId = (originalDocument.pages[0] as PermanentPage).id

        val resultDocument = engine.promote(originalDocument, ephemeralId, newStrokeOverlay()).document

        // 결과 Document 의 page 수 — 격상 전 (parent + ephemeral = 2 개) → 격상 후 (parent + promoted = 2 개)
        // 단, promotedPermanent 의 cascading reflow 가 작은 page 인 경우 자식 EphemeralPage 추가 가능.
        // largePageSettings() 는 충분히 커서 추가 자식 생성되지 않음 → 정확히 2 개 PermanentPage.
        assertThat(resultDocument.pages.filter { it.id == parentPageId }).hasSize(1)
        assertThat(resultDocument.pages.filter { it.id == ephemeralId }).hasSize(1)
        // ephemeralId 위치는 PermanentPage 로 변환됨 (I-FP3)
        assertThat(resultDocument.pages.first { it.id == ephemeralId }).isInstanceOf(PermanentPage::class.java)
    }

    // =============================================================
    // Test 16 — newOverlay = null (overlay 선택화, DOCUNOTE-256 D1(b) 재사용 형태)
    // =============================================================

    /**
     * `newOverlay` nullable 화 이후 null 인자로 호출한 격상 — overlay 트리거 없이 순수 구조
     * 격상만 요구하는 호출(DeletePage 의 자식 승계 경로가 재사용할 형태)을 단위 검증한다.
     * Case B start side split fixture 를 재사용해 precedingChild flowRange 재정렬까지 함께
     * 검증한다 (split 이 없는 Case A 는 재정렬 로직 자체가 진입하지 않으므로 부적합).
     */
    @Test
    fun `Promotion with null newOverlay leaves promoted overlays empty and recalibrates preceding child`() {
        val engine = newEngine()
        // paragraphs: ["P0", "Hello"] — precedingChild (0,0,1,2) cover "P0" + "He"
        // ephemeralFlowRange: (1, 2) ~ (2, 0) → "llo" 추출 (격상 대상)
        val parentParagraphs = listOf(
            paragraphWith("P0"),
            paragraphWith("Hello")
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

        val resultDocument = engine.promote(originalDocument, ephemeralId, newOverlay = null).document

        // promoted.overlays 빈 — newOverlay 부재가 그대로 반영됨 (listOfNotNull(null) == emptyList).
        val promotedPermanent = resultDocument.pages.first { it.id == ephemeralId } as PermanentPage
        assertThat(promotedPermanent.overlays).isEmpty()

        // I-FP3 — PageId 승계 (인스턴스는 PermanentPage 로 전환).
        assertThat(promotedPermanent.id).isEqualTo(ephemeralId)

        // 부모 chain 절단 — 격상 대상은 더 이상 부모의 ephemeralPageIds 에 없다.
        val updatedParent = resultDocument.pages.first { it.id == parent.id } as PermanentPage
        assertThat(updatedParent.ephemeralPageIds).doesNotContain(ephemeralId)
        assertThat(updatedParent.ephemeralPageIds).containsExactly(precedingChildId)

        // precedingChild flowRange 재정렬 — split 으로 새 "He" paragraph(길이 2) 가 endCharInPara(2)
        // 와 정확히 일치하므로 경계 정렬 정규화 (1,2) → (2,0) 이 일어난다 (recalibrateChildFlowRange).
        val recalibratedPrecedingChild = resultDocument.pages.first { it.id == precedingChildId } as EphemeralPage
        assertThat(recalibratedPrecedingChild.flowRange).isEqualTo(FlowRange(0, 0, 2, 0))
    }
}
