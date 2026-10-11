package com.starpiece.docunote.domain.layout.fixtures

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
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.testStroke

/**
 *   — 격상 (Promotion) 시나리오 표준 fixture ( 권장 A — 별도 파일).
 *
 * # 책임 ( 정합)
 *
 * - 격상 (Promotion) 통합 테스트 (`PromotionAndQueryIntegrationTest`) 전용 fixture.
 * - 다양한 PermanentPage + EphemeralPage + 자식 chain 시나리오 — [caseABoundaryAligned] (Case A
 *   경계 정렬) / [caseBStartSideSplit] (Case B start side split) / [caseBBothSidesSplit] (Case B
 *   양 side split) / [followingChildrenChain] (자식 chain 동반 이관) 4 종.
 * -  의 [LayoutEngineV2Fixtures] 와 분리 (SRP) — `LayoutEngineV2Fixtures` 는
 *   Auto-Creation / Auto-Disposal / Reflow 영역, `PromotionFixtures` 는 Promotion 영역.
 *
 * # Mock 재사용 정책
 *
 * 본 fixture 는 entity 생성 helper 만 담당. Mock [com.starpiece.docunote.domain.layout.ILineBreaker]
 * / Mock [com.starpiece.docunote.domain.layout.ITextMeasurement] / [CountingLineBreaker] 는
 * `LayoutEngineV2Fixtures.kt` 의 [MockSingleLineBreaker] / [MockMultiLineBreaker] /
 * [MockTextMeasurement] / [CountingLineBreaker] 를 그대로 재사용 ( 산출 — 본 Stage
 * 영역에서 신규 mock 정의 금지).
 *
 * # 본 fixture 영역 외
 *
 * - LayoutEngine 일반 fixture — [LayoutEngineV2Fixtures]
 * - Hit Test 시나리오 fixture —  단위 테스트 (`LayoutEngineImplHitTestTest`)
 * - cursor / selection query fixture —  단위 테스트 (`LayoutEngineImplCursorQueryTest`)
 * - Split / Merge fixture —  영역
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0 — Mock 도 동일.
 */
internal object PromotionFixtures {

    // =============================================================
    // PageSettings — 격상 시나리오 전용 size 변형
    // =============================================================

    /**
     * 매우 큰 PageSettings — single line 모든 paragraph fit. cascading reflow 가 자식
     * EphemeralPage 자동 생성하지 않도록.
     *
     * `MockSingleLineBreaker` 의 lineHeight = 50,000 EMU. 본 settings 의 height =
     * 100,000,000 EMU 로 모든 paragraph 가 단일 PermanentPage fit 영역 안.
     */
    fun largePageSettings(): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = 10_000_000L, heightEmu = 100_000_000L),
        margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
    )

    /**
     * 작은 PageSettings — paragraph 한 페이지 초과 시나리오 유발 (자식 EphemeralPage chain
     * 자동 생성 검증용). height = 100,000 EMU → 2 line / page (lineHeight = 50,000 EMU).
     */
    fun smallPageSettings(): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = 10_000_000L, heightEmu = 100_000L),
        margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
    )

    // =============================================================
    // Run / Paragraph / TextFlow / Page — 단순 helper (LayoutEngineV2Fixtures 보조)
    // =============================================================

    /** Run 생성 helper — 격상 fixture 의 단순화된 단일-Run paragraph 패턴. */
    fun runOf(text: String, format: TextFormat = TextFormat()): Run = Run(
        id = RunId.generate(),
        text = text,
        format = format
    )

    /** Paragraph 생성 helper — 단일 [Run] 보유 (격상 fixture 표준 패턴). */
    fun paragraphOf(
        text: String,
        format: ParagraphFormat = ParagraphFormat()
    ): Paragraph = Paragraph(
        id = ParagraphId.generate(),
        format = format,
        runs = listOf(runOf(text))
    )

    /** Paragraph 생성 helper — 다중 Run 보유 (Run 단위 split 시나리오). */
    fun paragraphOfRuns(
        vararg runs: Run,
        format: ParagraphFormat = ParagraphFormat()
    ): Paragraph = Paragraph(
        id = ParagraphId.generate(),
        format = format,
        runs = runs.toList()
    )

    /**
     * 격상 트리거 element — StrokeElement (Promotion 시 가장 흔한 newOverlay 케이스).
     * bounds 를 인자로 받아 다양한 위치 / 크기의 stroke 생성 가능.
     */
    fun newStrokeOverlay(
        id: ElementId = ElementId.generate(),
        bounds: RectEMU = RectEMU(left = 100, top = 100, right = 200, bottom = 200),
        zOrder: Int = 0
    ): PageElement = testStroke(
        id = id,
        bounds = bounds,
        zOrder = zOrder,
        penType = PenType.PEN,
        color = 0xFF000000.toInt(),
        baseWidth = 2.0f,
        points = listOf(
            StrokePoint(x = bounds.left, y = bounds.top, pressure = 0.5f, timestamp = 0L),
            StrokePoint(x = bounds.right, y = bounds.bottom, pressure = 0.5f, timestamp = 1L)
        )
    )

    // =============================================================
    // Promotion 표준 fixture — Case A / Case B 시나리오
    // =============================================================

    /**
     * Promotion fixture — Case A 경계 정렬 (paragraph split 0).
     *
     * #   정정 (=β — I-PP3/I-PP4 cover + adjacency)
     *
     * - parent PermanentPage : paragraphs = ["Para0", "Para1", "Para2", "Para3"], ephemeralPageIds
     *   = [precedingChild, targetEphemeralPage]
     * - precedingChild : flowRange = (0, 0, 2, 0) — I-PP3 cover 보강 (target 앞)
     * - targetEphemeralPage (격상 대상) : flowRange = (2, 0, 4, 0) → paragraphs[2..4) = ["Para2", "Para3"]
     *   (마지막 — followingChildren 없음)
     *
     * # 격상 결과 (예상)
     *
     * - promotedPermanent.flow.paragraphs = ["Para2", "Para3"] (인스턴스 그대로)
     * - promotedPermanent.ephemeralPageIds = [] (followingChildren 없음)
     * - 부모 PermanentPage.flow.paragraphs = ["Para0", "Para1"] (인스턴스 그대로)
     * - 부모 PermanentPage.ephemeralPageIds = [precedingChild (flowRange 그대로 (0,0,2,0))]
     * - I-FP3: PageId 승계 (ephemeralPage.id == promotedPermanent.id)
     * - 격상 후 parent.size=2, precedingChild.end=2 == parent.size ✓ I-EP4 정합
     *
     * 격상 대상의 flowRange 가 이미 부모 flow 끝에서 종료(`endParaIndex == parent.flow.paragraphs.size`)
     * 하고 후행 자식이 없으므로, promote 의 추출 범위 `[E.start, flow 끝)` 은 이 fixture 에서
     * 격상 대상의 flowRange 와 정확히 같다 — 동반 이관 대상이 0 인 대조군 fixture 다.
     */
    fun caseABoundaryAligned(): PromotionScenario {
        val parentParagraphs = listOf(
            paragraphOf("Para0"),
            paragraphOf("Para1"),
            paragraphOf("Para2"),
            paragraphOf("Para3")
        )
        val precedingChildId = PageId.generate()
        val ephemeralPageId = PageId.generate()
        val parentPermanent = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(parentParagraphs),
            ephemeralPageIds = listOf(precedingChildId, ephemeralPageId)
        )
        val precedingChild = EphemeralPage(
            id = precedingChildId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(0, 0, 2, 0)
        )
        val ephemeralPage = EphemeralPage(
            id = ephemeralPageId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 2, startCharInPara = 0,
                endParaIndex = 4, endCharInPara = 0
            )
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parentPermanent, precedingChild, ephemeralPage),
            metadata = null
        )
        return PromotionScenario(
            document = document,
            parentPermanent = parentPermanent,
            ephemeralPage = ephemeralPage,
            extractedParagraphs = parentParagraphs.subList(2, 4)
        )
    }

    /**
     * Promotion fixture — Case B start side split (paragraph 가운데에서 시작).
     *
     * #   정정 (=β — I-PP3/I-PP4 cover + adjacency)
     *
     * - parent PermanentPage : paragraphs = ["Para0", "Hello"]
     * - precedingChild : flowRange = (0, 0, 1, 2) — Para0 + Hello 의 char 0~2 ("He") cover
     * - 자식 EphemeralPage (target) : flowRange = (1, 2, 2, 0) → "llo" (Hello 의 char 2 부터 끝)
     *
     * # 격상 결과 (예상)
     *
     * - promotedPermanent.flow.paragraphs = [새 ParagraphId 의 "llo" paragraph]
     * - 부모 PermanentPage.flow.paragraphs = ["Para0" 인스턴스, 새 ParagraphId 의 "He" paragraph]
     *
     * 격상 대상의 flowRange 가 이미 부모 flow 끝에서 종료하고 후행 자식이 없으므로, promote 의
     * 추출 범위 `[E.start, flow 끝)` 은 이 fixture 에서 격상 대상의 flowRange 와 정확히 같다 —
     * 동반 이관 대상이 0 인 대조군 fixture 다.
     */
    fun caseBStartSideSplit(): PromotionScenario {
        val parentParagraphs = listOf(
            paragraphOf("Para0"),
            paragraphOf("Hello")
        )
        val precedingChildId = PageId.generate()
        val ephemeralPageId = PageId.generate()
        val parentPermanent = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(parentParagraphs),
            ephemeralPageIds = listOf(precedingChildId, ephemeralPageId)
        )
        val precedingChild = EphemeralPage(
            id = precedingChildId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(0, 0, 1, 2)
        )
        val ephemeralPage = EphemeralPage(
            id = ephemeralPageId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 1, startCharInPara = 2,
                endParaIndex = 2, endCharInPara = 0
            )
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parentPermanent, precedingChild, ephemeralPage),
            metadata = null
        )
        return PromotionScenario(
            document = document,
            parentPermanent = parentPermanent,
            ephemeralPage = ephemeralPage,
            extractedParagraphs = emptyList()  // 새 paragraph (split 결과) — 인스턴스 비교 불가
        )
    }

    /**
     * Promotion fixture — Case B 양 side split (paragraph 가운데 추출).
     *
     * #   정정 (=β — I-PP3/I-PP4 cover + adjacency)
     *
     * - parent PermanentPage : paragraphs = ["Hello", "Para1", "World"]
     * - precedingChild : flowRange = (0, 0, 0, 2) — "Hello" 의 char 0~2 ("He") cover
     * - 자식 EphemeralPage (target) : flowRange = (0, 2, 2, 3) → "llo" + "Para1" + "Wor"
     * - followingChild : flowRange = (2, 3, 3, 0) — "World" 의 char 3~5 ("ld") cover
     *
     * # 격상 결과 (예상)
     *
     * 격상 대상 뒤에 후행 자식이 있어 추출 범위 `[E.start, flow 끝)` 이 실질적으로 작동한다 —
     * 대상 end 경계(char 3)에서는 분할하지 않고 "World" paragraph 전체를 통째로 흡수한다:
     *
     * - promotedPermanent.flow.paragraphs = [새 "llo", "Para1" 인스턴스, "World" 인스턴스 그대로
     *   (시작 경계만 분할 — end 경계 분할 없음)]
     * - promotedPermanent.ephemeralPageIds = [] — 본 fixture 는 [largePageSettings] 를 쓰므로
     *   promoted 의 넓힌 flow(3 paragraph)가 자체 fit 영역을 넘지 않아 후행 자식은 별도 페이지로
     *   재유도되지 않는다(자연 병합 — 콘텐츠는 이미 promoted.flow 가 직접 보유)
     * - 부모 PermanentPage.flow.paragraphs = [새 "He"] 단독 (꼬리 "ld" 잔존 paragraph 는 소멸 —
     *   후행 자식이 흡수하던 그 문자열은 이제 promoted.flow 의 "World" 안에 있다)
     * - 부모 PermanentPage.ephemeralPageIds = [precedingChild] 단독
     */
    fun caseBBothSidesSplit(): PromotionScenario {
        val parentParagraphs = listOf(
            paragraphOf("Hello"),
            paragraphOf("Para1"),
            paragraphOf("World")
        )
        val precedingChildId = PageId.generate()
        val ephemeralPageId = PageId.generate()
        val followingChildId = PageId.generate()
        val parentPermanent = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(parentParagraphs),
            ephemeralPageIds = listOf(precedingChildId, ephemeralPageId, followingChildId)
        )
        val precedingChild = EphemeralPage(
            id = precedingChildId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(0, 0, 0, 2)
        )
        val ephemeralPage = EphemeralPage(
            id = ephemeralPageId,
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
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parentPermanent, precedingChild, ephemeralPage, followingChild),
            metadata = null
        )
        return PromotionScenario(
            document = document,
            parentPermanent = parentPermanent,
            ephemeralPage = ephemeralPage,
            // 추출 범위 확장으로 end 경계 분할이 사라졌다 — "Para1" 에 더해 "World" 도 인스턴스
            // 그대로 promoted 로 넘어간다 (시작 경계의 "llo" 만 새 ParagraphId).
            extractedParagraphs = parentParagraphs.subList(1, 3)
        )
    }

    /**
     * Promotion fixture — 자식 chain 동반 이관(followingChildren 귀속 검증용).
     *
     * # 구성 (=β — I-PP3 마지막 자식 end 검사 + I-PP4 인접 연속)
     *
     * - parent PermanentPage : paragraphs = ["P0" ~ "P5"]
     * - parent.ephemeralPageIds : [precedingChild, child0Id (격상 대상), child1Id, child2Id]
     * - precedingChild flowRange : (0, 0, 1, 0) — P0 cover
     * - child0(격상 대상) flowRange : (1, 0, 3, 0) — P1, P2 cover
     * - child1 flowRange : (3, 0, 5, 0) — P3, P4 cover
     * - child2 flowRange : (5, 0, 6, 0) — P5 cover
     *
     * # 격상 결과 (예상)
     *
     * 격상 대상 뒤에 후행 자식(child1 / child2)이 있으므로, 추출 범위를 `[E.start, flow 끝)`
     * 으로 넓히는 확장 산식이 실질적으로 작동한다 — promotedPermanent.flow 는 P1~P5 전량(경계
     * 정렬이라 split 없이 5 개 인스턴스 그대로)을 흡수한다:
     *
     * - promotedPermanent.flow.paragraphs = ["P1".."P5"] 인스턴스 그대로 (5 개)
     * - promotedPermanent.ephemeralPageIds = [] — 본 fixture 는 [largePageSettings] 를 쓰므로
     *   넓힌 flow(5 paragraph)가 자체 fit 영역을 넘지 않아 child1 / child2 는 별도 페이지로
     *   재유도되지 않는다(자연 병합 — 콘텐츠는 이미 promoted.flow 가 직접 보유)
     * - 부모 PermanentPage.flow.paragraphs = ["P0"] 단독
     * - 부모 PermanentPage.ephemeralPageIds = [precedingChild] 단독
     */
    fun followingChildrenChain(): PromotionScenario {
        val parentParagraphs = (0..5).map { paragraphOf("P$it") }
        val precedingChildId = PageId.generate()
        val targetEphemeralPageId = PageId.generate()
        val followingChild1Id = PageId.generate()
        val followingChild2Id = PageId.generate()
        val parentPermanent = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(parentParagraphs),
            ephemeralPageIds = listOf(precedingChildId, targetEphemeralPageId, followingChild1Id, followingChild2Id)
        )
        val precedingChild = EphemeralPage(
            id = precedingChildId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(0, 0, 1, 0)
        )
        val targetEphemeralPage = EphemeralPage(
            id = targetEphemeralPageId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(1, 0, 3, 0)
        )
        val followingChild1 = EphemeralPage(
            id = followingChild1Id,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(3, 0, 5, 0)
        )
        val followingChild2 = EphemeralPage(
            id = followingChild2Id,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(5, 0, 6, 0)
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parentPermanent, precedingChild, targetEphemeralPage, followingChild1, followingChild2),
            metadata = null
        )
        return PromotionScenario(
            document = document,
            parentPermanent = parentPermanent,
            ephemeralPage = targetEphemeralPage,
            // 추출 범위 `[E.start, flow 끝)` — 경계 정렬이라 split 없이 P1~P5 5 개가 인스턴스
            // 그대로 promoted 로 넘어간다 (KDoc "격상 결과" 와 동일 값).
            extractedParagraphs = parentParagraphs.subList(1, 6)
        )
    }
}

/**
 * Promotion 시나리오 결과 컨테이너 — fixture builder 가 반환하는 표준 형식.
 *
 * # 의도
 *
 * 통합 테스트가 격상 전후 비교에 필요한 entity 들을 단일 객체로 보유.
 *
 * @property document 격상 전 Document (DocumentValidator 통과 보장 — invariant 정합 fixture).
 * @property parentPermanent 부모 PermanentPage (격상 대상 EphemeralPage 의 부모).
 * @property ephemeralPage 격상 대상 EphemeralPage (PageId 가 격상 후 promotedPermanent.id 와 동일 — I-FP3).
 * @property extractedParagraphs 격상 결과 promotedPermanent 에 인스턴스 그대로 보존되는 paragraph
 *                               들 (split 영역의 새 ParagraphId paragraph 는 포함 안 함). promote 는
 *                               추출 범위를 `[E.start, parent.flow 끝)` 으로 넓히므로 시작 경계만
 *                               분할된다 — Case B 라도 격상 대상 이후의 문단은 끝까지 인스턴스
 *                               그대로 보존된다.
 */
internal data class PromotionScenario(
    val document: Document,
    val parentPermanent: PermanentPage,
    val ephemeralPage: EphemeralPage,
    val extractedParagraphs: List<Paragraph>
)
