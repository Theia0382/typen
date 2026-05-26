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

/**
 * DOCUNOTE-153 Stage 6 — 격상 (Promotion) 시나리오 표준 fixture (UDQ-8 권장 A — 별도 파일).
 *
 * # 책임 (UDQ-8 정합)
 *
 * - 격상 (Promotion) 통합 테스트 (`PromotionAndQueryIntegrationTest`) 전용 fixture.
 * - 다양한 PermanentPage + EphemeralPage + 자식 chain 시나리오 (Case A 경계 정렬, Case B
 *   start side split, Case B end side split, Case B 양 side split, multi-paragraph
 *   char-level slicing, FlowRange 위 paragraph split 시나리오).
 * - DOCUNOTE-152 의 [LayoutEngineV2Fixtures] 와 분리 (SRP) — `LayoutEngineV2Fixtures` 는
 *   Auto-Creation / Auto-Disposal / Reflow 영역, `PromotionFixtures` 는 Promotion 영역.
 *
 * # Mock 재사용 정책
 *
 * 본 fixture 는 entity 생성 helper 만 담당. Mock [com.starpiece.docunote.domain.layout.ILineBreaker]
 * / Mock [com.starpiece.docunote.domain.layout.ITextMeasurement] / [CountingLineBreaker] 는
 * `LayoutEngineV2Fixtures.kt` 의 [MockSingleLineBreaker] / [MockMultiLineBreaker] /
 * [MockTextMeasurement] / [CountingLineBreaker] 를 그대로 재사용 (DOCUNOTE-152 산출 — 본 Stage
 * 영역에서 신규 mock 정의 금지).
 *
 * # 본 fixture 영역 외
 *
 * - LayoutEngine v2 일반 fixture — [LayoutEngineV2Fixtures] (DOCUNOTE-152)
 * - Hit Test 시나리오 fixture — Stage 3 단위 테스트 (`LayoutEngineImplHitTestTest`)
 * - cursor / selection query fixture — Stage 4 단위 테스트 (`LayoutEngineImplCursorQueryTest`)
 * - Split / Merge fixture — DOCUNOTE-154 영역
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
    ): PageElement = StrokeElement(
        id = id,
        bounds = bounds,
        zOrder = zOrder,
        penType = PenType.PEN,
        color = 0xFF000000.toInt(),
        baseWidth = 2.0f,
        // NOTE: RectEMU.left/top/right/bottom(Long) → StrokePoint(Int) 호환을 위한 .toInt() 임시 변환 (164 영역에서 자연 해소).
        points = listOf(
            StrokePoint(x = bounds.left.toInt(), y = bounds.top.toInt(), pressure = 0.5f, timestamp = 0L),
            StrokePoint(x = bounds.right.toInt(), y = bounds.bottom.toInt(), pressure = 0.5f, timestamp = 1L)
        )
    )

    // =============================================================
    // Promotion 표준 fixture — Case A / Case B 시나리오
    // =============================================================

    /**
     * Promotion fixture — Case A 경계 정렬 (paragraph split 0).
     *
     * # DOCUNOTE-178 Stage 10 정정 (UDQ-17=β — I-PP3/I-PP4 fully-cover + adjacency)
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
     * # DOCUNOTE-178 Stage 10 정정 (UDQ-17=β — I-PP3/I-PP4 fully-cover + adjacency)
     *
     * - parent PermanentPage : paragraphs = ["Para0", "Hello"]
     * - precedingChild : flowRange = (0, 0, 1, 2) — Para0 + Hello 의 char 0~2 ("He") cover
     * - 자식 EphemeralPage (target) : flowRange = (1, 2, 2, 0) → "llo" (Hello 의 char 2 부터 끝)
     *
     * # 격상 결과 (예상)
     *
     * - promotedPermanent.flow.paragraphs = [새 ParagraphId 의 "llo" paragraph]
     * - 부모 PermanentPage.flow.paragraphs = ["Para0" 인스턴스, 새 ParagraphId 의 "He" paragraph]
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
     * Promotion fixture — Case B end side split (paragraph 가운데에서 종료).
     *
     * # DOCUNOTE-178 Stage 10 정정 (UDQ-17=β — I-PP3/I-PP4 fully-cover + adjacency)
     *
     * - parent PermanentPage : paragraphs = ["Para0", "Para1", "Hello"]
     * - precedingChild : flowRange = (0, 0, 1, 0) — Para0 cover
     * - 자식 EphemeralPage (target) : flowRange = (1, 0, 2, 3) → "Para1" + "Hel"
     * - followingChild : flowRange = (2, 3, 3, 0) — "Hello" 의 char 3~5 ("lo") cover, I-PP3 종료
     *
     * # 격상 결과 (예상)
     *
     * - promotedPermanent.flow.paragraphs = ["Para1" 인스턴스, 새 ParagraphId 의 "Hel" paragraph]
     * - 부모 PermanentPage.flow.paragraphs = ["Para0" 인스턴스, 새 ParagraphId 의 "lo" paragraph]
     */
    fun caseBEndSideSplit(): PromotionScenario {
        val parentParagraphs = listOf(
            paragraphOf("Para0"),
            paragraphOf("Para1"),
            paragraphOf("Hello")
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
            flowRange = FlowRange(0, 0, 1, 0)
        )
        val ephemeralPage = EphemeralPage(
            id = ephemeralPageId,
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
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parentPermanent, precedingChild, ephemeralPage, followingChild),
            metadata = null
        )
        return PromotionScenario(
            document = document,
            parentPermanent = parentPermanent,
            ephemeralPage = ephemeralPage,
            extractedParagraphs = listOf(parentParagraphs[1])  // P1 만 인스턴스 그대로
        )
    }

    /**
     * Promotion fixture — Case B 양 side split (paragraph 가운데 추출).
     *
     * # DOCUNOTE-178 Stage 10 정정 (UDQ-17=β — I-PP3/I-PP4 fully-cover + adjacency)
     *
     * - parent PermanentPage : paragraphs = ["Hello", "Para1", "World"]
     * - precedingChild : flowRange = (0, 0, 0, 2) — "Hello" 의 char 0~2 ("He") cover
     * - 자식 EphemeralPage (target) : flowRange = (0, 2, 2, 3) → "llo" + "Para1" + "Wor"
     * - followingChild : flowRange = (2, 3, 3, 0) — "World" 의 char 3~5 ("ld") cover
     *
     * # 격상 결과 (예상)
     *
     * - promotedPermanent.flow.paragraphs = [새 "llo", "Para1" 인스턴스, 새 "Wor"]
     * - 부모 PermanentPage.flow.paragraphs = [새 "He", 새 "ld"]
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
            extractedParagraphs = listOf(parentParagraphs[1])  // 가운데 P1 만 인스턴스 그대로
        )
    }

    /**
     * Promotion fixture — multi-paragraph (10 paragraphs) char-level slicing 검증용.
     *
     * # DOCUNOTE-178 Stage 10 정정 (UDQ-17=β — I-PP3/I-PP4 fully-cover + adjacency)
     *
     * - parent PermanentPage : 10 개 paragraph ("Para0" ~ "Para9")
     * - precedingChild : flowRange = (0, 0, 3, 2) — Para0~Para2 + Para3 의 char 0~2 ("Pa") cover
     * - 자식 EphemeralPage (target) : flowRange = (3, 2, 7, 3) → Para3 의 char 2 부터 ~ Para7 의
     *   char 3 까지
     * - followingChild : flowRange = (7, 3, 10, 0) — Para7 의 char 3~5 ("a7") + Para8~Para9 cover
     *
     * # 활용
     *
     * 격상 후 cursor query / selection bounds 의 paragraphIndex 보정 검증 — char-level
     * slicing 이 paragraph 단위 boundary 를 정확히 처리하는지 확인.
     *
     * # 격상 결과 (예상)
     *
     * - promotedPermanent.flow.paragraphs : 5 개 paragraph
     *   - [0] = 새 "ra3" (start side split, "Para3" 의 char 2 부터)
     *   - [1] = "Para4" 인스턴스
     *   - [2] = "Para5" 인스턴스
     *   - [3] = "Para6" 인스턴스
     *   - [4] = 새 "Par" (end side split, "Para7" 의 char 0~3)
     * - 부모 PermanentPage.flow.paragraphs : 7 개
     *   - [0~3] = "Para0" ~ "Para3" (subset — start side 는 새 "Pa" — char 0~2)
     *   - 정확한 분포는 implementation 영역
     */
    fun multiParagraphCharLevelSlice(): PromotionScenario {
        val parentParagraphs = (0..9).map { paragraphOf("Para$it") }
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
            flowRange = FlowRange(0, 0, 3, 2)
        )
        val ephemeralPage = EphemeralPage(
            id = ephemeralPageId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 3, startCharInPara = 2,
                endParaIndex = 7, endCharInPara = 3
            )
        )
        val followingChild = EphemeralPage(
            id = followingChildId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(7, 3, 10, 0)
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
            // 가운데 paragraph (Para4~Para6) 만 인스턴스 그대로 — 끝 paragraph 는 split 으로 새 ParagraphId
            extractedParagraphs = parentParagraphs.subList(4, 7)
        )
    }

    /**
     * Promotion fixture — 자식 chain 평행 이동 (followingChildren flowRange 보정 검증용).
     *
     * # DOCUNOTE-178 Stage 10 정정 (UDQ-17=β — I-PP3/I-PP4 fully-cover + adjacency)
     *
     * - parent PermanentPage : paragraphs = ["P0" ~ "P5"]
     * - parent.ephemeralPageIds : [precedingChild, child0Id (격상 대상), child1Id, child2Id]
     * - precedingChild flowRange : (0, 0, 1, 0) — P0 cover (I-PP3 첫 자식)
     * - child0 flowRange : (1, 0, 3, 0) → P1, P2 추출 → deltaParaIndex = 1 (격상 후
     *   promotedPermanent 안 paraIndex 0 부터 시작)
     * - child1 flowRange : (3, 0, 5, 0) → 격상 후 promotedPermanent 안 (2, 0, 4, 0)
     * - child2 flowRange : (5, 0, 6, 0) → 격상 후 promotedPermanent 안 (4, 0, 5, 0)
     *
     * # 격상 결과 (예상)
     *
     * - promotedPermanent.ephemeralPageIds = [child1Id, child2Id]
     * - 평행 이동 검증 : translatedChild1.flowRange = (2, 0, 4, 0), translatedChild2.flowRange = (4, 0, 5, 0)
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
            extractedParagraphs = parentParagraphs.subList(1, 3)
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
 *                               들 (split 영역의 새 ParagraphId paragraph 는 포함 안 함). Case B
 *                               양쪽 split 일 때 가운데 paragraph 만 보유.
 */
internal data class PromotionScenario(
    val document: Document,
    val parentPermanent: PermanentPage,
    val ephemeralPage: EphemeralPage,
    val extractedParagraphs: List<Paragraph>
)
