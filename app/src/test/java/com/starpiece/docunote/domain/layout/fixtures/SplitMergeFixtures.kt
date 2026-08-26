package com.starpiece.docunote.domain.layout.fixtures

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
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
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.model.RectEMU

/**
 *   — Split / Merge 시나리오 표준 fixture ( 권장 A — 별도 파일).
 *
 * # 책임 ( 정합)
 *
 * - Split atomic transaction (책임 F — spec §8) 통합 시나리오 fixture.
 * - Merge atomic transaction (책임 G — spec §9) 통합 시나리오 fixture.
 * - Split → Merge round-trip / Split → 격상 / Merge → Auto-Creation/Disposal 등 통합 시나리오
 *   fixture.
 *
 *  의 [LayoutEngineV2Fixtures] (LayoutEngine 일반 helper) +  의
 * [PromotionFixtures] (격상 영역) 와 sibling — Split / Merge 영역만 본 fixture 가 담당
 * (SRP / DRY 정합).
 *
 * # Mock 재사용 정책
 *
 * 본 fixture 는 entity 생성 helper 만 담당. Mock [com.starpiece.docunote.domain.layout.ILineBreaker]
 * / Mock [com.starpiece.docunote.domain.layout.ITextMeasurement] / [CountingLineBreaker] 는
 * `LayoutEngineV2Fixtures.kt` 의 [MockSingleLineBreaker] / [MockMultiLineBreaker] /
 * [MockTextMeasurement] / [CountingLineBreaker] 를 그대로 재사용 ( 산출 — 본 Stage
 * 영역에서 신규 mock 정의 금지).
 *
 * # 명명 정합
 *
 * 본 fixture 는 약식 변수명 (`Pa` / `Pb` / `paId` / `pbId`) 사용 0 — 도메인 명명만 사용:
 *   - `anchorPermanentPage` / `mergedPermanentPage` / `combinedAnchor`
 *   - `originalPermanentPage` / `newPermanentPage`
 *   - `splitOriginPageId` / `permanentPageId` / `splitParaIndex` / `cursorCharOffset`
 *   - `anchorPermanentPageId` / `mergedPermanentPageId`
 *
 * # 본 fixture 영역 외
 *
 * - LayoutEngine 일반 fixture — [LayoutEngineV2Fixtures]
 * - 격상 (Promotion) 영역 fixture — [PromotionFixtures]
 * - Hit Test 시나리오 fixture —  단위 테스트 영역
 * - cursor / selection query fixture —  단위 테스트 영역
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0 — Mock 도 동일.
 *
 * # 검증 매트릭스
 *
 * | 카테고리 | 시나리오 수 | 시나리오 |
 * |---------|-----------|----------|
 * | Split happy | 9 | splitGeneral / splitWithChildrenAllInOriginal / splitWithChildrenAllInNew / splitWithChildrenSplit / splitWithOverlayAbove / splitWithOverlayBelow / splitWithOverlayCrossingCenterAbove / splitWithOverlayCrossingCenterBelow / splitFromChildEphemeral |
 * | Split failure | 4 | splitNotFound / splitNotPermanentPage / splitTrivialHead / splitBoundaryViolation |
 * | Merge happy | 6 | mergeGeneral / mergeWithChildrenChain / mergeWithOverlay / mergeWithDifferentPageSettings / mergePreservesAnchorPageId / mergeRemovesMergedInstance |
 * | Merge failure | 4 | mergeAnchorNotFound / mergeNonAdjacent / mergeSamePageId / mergeAnchorIsEphemeral |
 * | 통합 ( 영역 한정) | 5 | splitThenMergeRoundTrip / mergeAutoCreationCascading / mergeAutoDisposalCascading / splitWithChildrenSplitWithOverlay / splitFromChildEphemeralFlowRange |
 * | Merge Step 6 anchor 자식 chain 경계 | 2 | mergeAnchorChildrenMergedNoChildren / mergeAnchorNoChildrenMergedHasChildren |
 *
 * **총 30 시나리오** —  / 2 자체 검증 (Split 20 + Merge 10) 과 중복 회피 (본 fixture 는
 * SplitMergeFixtures 활용 + 통합 시나리오 위주,  / 2 자체 검증과 분리).
 */
internal object SplitMergeFixtures {

    // =============================================================
    // PageSettings — Split / Merge 시나리오 전용 size 변형
    // =============================================================

    /**
     * 큰 PageSettings — single line 모든 paragraph fit. cascading reflow 가 자식 EphemeralPage
     * 자동 생성하지 않도록.
     *
     * `MockSingleLineBreaker` 의 lineHeight = 50,000 EMU. 본 settings 의 height =
     * 1,000,000 EMU 로 모든 paragraph 가 단일 PermanentPage fit 영역 안.
     *
     * heightEmu 가 너무 크지 않도록 1,000,000 으로 잡음 — Merge 의 `deltaY` 평행 이동 후 좌표가
     * `MAX_EMU_COORDINATE` (100,000,000) 안에 들어가게 보장.
     */
    fun largePageSettings(): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = 10_000_000L, heightEmu = 1_000_000L),
        margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
    )

    /**
     * 작은 PageSettings — paragraph 한 페이지 초과 시나리오 유발 (자식 EphemeralPage chain 자동
     * 생성 검증용). height = 100,000 EMU → 2 line / page (lineHeight = 50,000 EMU).
     *
     *  통합 시나리오 (Auto-Creation cascading) 영역에서만 사용.
     */
    fun smallPageSettings(): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = 10_000_000L, heightEmu = 100_000L),
        margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
    )

    // =============================================================
    // Run / Paragraph 단순 helper (PromotionFixtures 패턴 재사용)
    // =============================================================

    /** Run 생성 helper — fixture 의 단순화된 단일-Run paragraph 패턴. */
    fun runOf(text: String, format: TextFormat = TextFormat()): Run = Run(
        id = RunId.generate(),
        text = text,
        format = format
    )

    /** Paragraph 생성 helper — 단일 [Run] 보유 (fixture 표준 패턴). */
    fun paragraphOf(
        text: String,
        format: ParagraphFormat = ParagraphFormat()
    ): Paragraph = Paragraph(
        id = ParagraphId.generate(),
        format = format,
        runs = listOf(runOf(text))
    )

    /**
     * StrokeElement overlay 생성 helper — 인자 bounds 로 다양한 위치 / 크기 stroke 생성.
     */
    fun overlayAt(
        bounds: RectEMU,
        id: ElementId = ElementId.generate(),
        zOrder: Int = 0
    ): StrokeElement = StrokeElement(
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
    // SECTION A — Split 표준 fixture
    // =============================================================

    /**
     * Split fixture #1 — 일반 (5 paragraphs, splitParaIndex = 2, 자식 0, overlay 0).
     *
     * # 구조
     *
     * - originalPermanentPage : paragraphs = ["P0", "P1", "P2", "P3", "P4"]
     * - 자식 0 / overlay 0
     *
     * # Split 결과 예상
     *
     * - originalPermanentPage.flow.paragraphs = ["P0", "P1"] (인스턴스 그대로)
     * - newPermanentPage.flow.paragraphs = ["P2", "P3", "P4"] (인스턴스 그대로)
     * - originalPermanentPage.id 보존 / newPermanentPage.id 신규 (I-D6)
     */
    fun splitGeneral(): SplitTestCase {
        val paragraphs = (0..4).map { paragraphOf("P$it") }
        val originalPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(originalPermanentPage),
            metadata = null
        )
        return SplitTestCase(
            description = "splitGeneral — 5 paragraphs, splitParaIndex=2, 자식 0, overlay 0",
            document = document,
            permanentPageId = originalPermanentPage.id,
            splitParaIndex = 2,
            splitOriginPageId = originalPermanentPage.id,
            cursorCharOffset = 0,
            expectedOriginalParagraphs = paragraphs.subList(0, 2).map { it.id },
            expectedNewParagraphs = paragraphs.subList(2, 5).map { it.id },
            expectedOriginalChildIds = emptyList(),
            expectedNewChildIds = emptyList(),
            expectedOriginalOverlayIds = emptyList(),
            expectedNewOverlayIds = emptyList(),
            expectedNewOverlayDeltaY = 0
        )
    }

    /**
     * Split fixture #2 — 자식 분배 패턴 (한 자식 original 잔존, 다른 자식 new 이동).
     *
     * # 구성
     *
     * - paragraphs : 4 개 ["P0", "P1", "P2", "P3"]
     * - splitParaIndex = 2
     * - 자식 2 : `targetChild` (0, 0, 2, 0) + `coverChild` (2, 0, 4, 0)
     * - I-PP3 cover ✓ (자식 2 가 (0,0)~(4,0) 합집합)
     * - distribute 결과: targetChild end=2<=splitParaIndex=2 → original 잔존,
     *   coverChild start=2>=splitParaIndex=2 → new 이동
     *
     * # Split 결과 예상
     *
     * - originalPermanentPage.ephemeralPageIds = [targetChild]
     * - newPermanentPage.ephemeralPageIds = [coverChild (flowRange (0,0,2,0) 평행 이동)]
     */
    fun splitWithChildrenAllInOriginal(): SplitTestCase {
        val paragraphs = (0..3).map { paragraphOf("P$it") }
        val targetChildId = PageId.generate()
        val coverChildId = PageId.generate()
        val originalPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = listOf(targetChildId, coverChildId)
        )
        val targetChild = EphemeralPage(
            id = targetChildId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 0, startCharInPara = 0,
                endParaIndex = 2, endCharInPara = 0
            )
        )
        val coverChild = EphemeralPage(
            id = coverChildId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 2, startCharInPara = 0,
                endParaIndex = 4, endCharInPara = 0
            )
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(originalPermanentPage, targetChild, coverChild),
            metadata = null
        )
        return SplitTestCase(
            description = "splitWithChildrenAllInOriginal — targetChild end=2<=splitParaIndex=2 → original 잔존 (coverChild new 이동)",
            document = document,
            permanentPageId = originalPermanentPage.id,
            splitParaIndex = 2,
            splitOriginPageId = originalPermanentPage.id,
            cursorCharOffset = 0,
            expectedOriginalParagraphs = paragraphs.subList(0, 2).map { it.id },
            expectedNewParagraphs = paragraphs.subList(2, 4).map { it.id },
            expectedOriginalChildIds = listOf(targetChildId),
            expectedNewChildIds = listOf(coverChildId),
            expectedOriginalOverlayIds = emptyList(),
            expectedNewOverlayIds = emptyList(),
            expectedNewOverlayDeltaY = 0
        )
    }

    /**
     * Split fixture #3 — 자식 EphemeralPage `targetChild` 가 newPermanentPage 이동
     * (startParaIndex >= splitParaIndex, flowRange paragraph index 평행 이동).
     *
     * invariant I-PP3 정합으로 자식 2 개 분배:
     * - `coverChild` : I-PP3 cover 보강용 stub. flowRange = (0, 0, 2, 0). split 후
     *   coverChild end=2<=splitParaIndex=2 → original 잔존.
     * - `targetChild` : 본 시나리오의 검증 대상. flowRange = (2, 0, 4, 0). split 후
     *   newPermanentPage 이동 + flowRange (0, 0, 2, 0) 평행 이동.
     *
     * # Split 결과 예상
     *
     * - originalPermanentPage.ephemeralPageIds = [coverChild]
     * - newPermanentPage.ephemeralPageIds = [targetChild (flowRange (0, 0, 2, 0))]
     */
    fun splitWithChildrenAllInNew(): SplitTestCase {
        val paragraphs = (0..3).map { paragraphOf("P$it") }
        val coverChildId = PageId.generate()
        val targetChildId = PageId.generate()
        val originalPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = listOf(coverChildId, targetChildId)
        )
        val coverChild = EphemeralPage(
            id = coverChildId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 0, startCharInPara = 0,
                endParaIndex = 2, endCharInPara = 0
            )
        )
        val targetChild = EphemeralPage(
            id = targetChildId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 2, startCharInPara = 0,
                endParaIndex = 4, endCharInPara = 0
            )
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(originalPermanentPage, coverChild, targetChild),
            metadata = null
        )
        return SplitTestCase(
            description = "splitWithChildrenAllInNew — targetChild start=2>=splitParaIndex=2 → new 이동 (coverChild original 잔존)",
            document = document,
            permanentPageId = originalPermanentPage.id,
            splitParaIndex = 2,
            splitOriginPageId = originalPermanentPage.id,
            cursorCharOffset = 0,
            expectedOriginalParagraphs = paragraphs.subList(0, 2).map { it.id },
            expectedNewParagraphs = paragraphs.subList(2, 4).map { it.id },
            expectedOriginalChildIds = listOf(coverChildId),
            expectedNewChildIds = listOf(targetChildId),
            expectedOriginalOverlayIds = emptyList(),
            expectedNewOverlayIds = emptyList(),
            expectedNewOverlayDeltaY = 0
        )
    }

    /**
     * Split fixture #3 변형 — smallPageSettings 자식 chain 보존 변형.
     *
     * # 구조
     *
     * - **pageSettings = smallPageSettings()** (heightEmu = 100,000, lineHeight = 50,000 → 2 line / page)
     * - paragraphs 6 개 ["P0" ~ "P5"], splitParaIndex = 2 (2 + 4 분배)
     * - coverChild : flowRange = (0, 0, 2, 0) — originalPermanentPage 잔존 영역 (I-PP3 cover)
     * - targetChild : flowRange = (2, 0, 6, 0) — newPermanentPage 이동 영역
     * - I-PP3 cover: (0,0)~(6,0) = parent paragraphs 전체. I-PP4 adjacency: (2,0)==(2,0).
     *
     * # Split cursor 정합
     *
     * - splitParaIndex = 2 → cursor paragraph = P1 (index 1) → PermanentPage fit 영역 (2 line/page,
     *   index 0~1) 안 → queryCursorPageLocalPosition 이 parent pageId 로 정상 해석.
     *
     * # Split 결과 예상 (smallPageSettings cascading reflow)
     *
     * - originalPermanentPage.flow.paragraphs = ["P0", "P1"]
     * - newPermanentPage.flow.paragraphs = ["P2", "P3", "P4", "P5"]
     * - smallPageSettings 환경: newPermanentPage 에 4 paragraphs, 2 line/page fit → 2 paragraph
     *   overflow → cascading reflow (autoCreate) 가 EphemeralPage chain 자동 생성 →
     *   newPermanentPage.ephemeralPageIds.isNotEmpty()
     * - split Step 3/6 의 자식 분배가 targetChild 를 new 측에 배분하므로 newPermanentPage 의
     *   재사용 pool = [targetChildId] 다 — autoCreate 는 인자 페이지의 기존 자식 chain id 를
     *   순번 재사용하므로 new 측 첫 자식 id 는 targetChild id 를 그대로 재사용한다 (chain 이
     *   늘면 증가분만 신규 발급). 소비 테스트는 child ID 를 본문에서 동적으로 조회해 검증한다
     *
     * # 사용 site
     *
     * - [com.starpiece.docunote.domain.layout.integration.LayoutEngineSplitMergeIntegrationTest]
     *   Scenario 1 — split → cascading reflow 후 child 존재 → promote 통합 흐름 검증
     */
    fun splitWithChildrenAllInNewSmallPage(): SplitTestCase {
        val paragraphs = (0..5).map { paragraphOf("P$it") }
        val coverChildId = PageId.generate()
        val targetChildId = PageId.generate()
        val originalPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = smallPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = listOf(coverChildId, targetChildId)
        )
        val coverChild = EphemeralPage(
            id = coverChildId,
            pageSettings = smallPageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 0, startCharInPara = 0,
                endParaIndex = 2, endCharInPara = 0
            )
        )
        val targetChild = EphemeralPage(
            id = targetChildId,
            pageSettings = smallPageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 2, startCharInPara = 0,
                endParaIndex = 6, endCharInPara = 0
            )
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(originalPermanentPage, coverChild, targetChild),
            metadata = null
        )
        return SplitTestCase(
            description = "splitWithChildrenAllInNewSmallPage — smallPageSettings (height=100K), 6 paragraphs, splitParaIndex=2, overflow 보장",
            document = document,
            permanentPageId = originalPermanentPage.id,
            splitParaIndex = 2,
            splitOriginPageId = originalPermanentPage.id,
            cursorCharOffset = 0,
            expectedOriginalParagraphs = paragraphs.subList(0, 2).map { it.id },
            expectedNewParagraphs = paragraphs.subList(2, 6).map { it.id },
            expectedOriginalChildIds = listOf(coverChildId),
            expectedNewChildIds = listOf(targetChildId),
            expectedOriginalOverlayIds = emptyList(),
            expectedNewOverlayIds = emptyList(),
            expectedNewOverlayDeltaY = 0
        )
    }

    /**
     * Split fixture #4 — 자식 EphemeralPage 분배 (일부 originalPermanentPage 잔존 + 일부
     * newPermanentPage 이동).
     *
     * invariant I-PP3 ((0,0)~(4,0) cover) + I-PP4 (인접 자식 gap/overlap 0) 정합:
     * - childOriginal : flowRange = (0, 0, 2, 0) — end=2<=splitParaIndex=2 → original 잔존
     * - childNew : flowRange = (2, 0, 4, 0) — start=2>=splitParaIndex=2 → new 이동
     * - 자식 2 cover: (0,0) → (4,0), I-PP4 adjacency ((2,0) == (2,0)) ✓
     *
     * # Split 결과 예상
     *
     * - originalPermanentPage.ephemeralPageIds = [childOriginal]
     * - newPermanentPage.ephemeralPageIds = [childNew] (flowRange 평행 이동: (0, 0, 2, 0))
     */
    fun splitWithChildrenSplit(): SplitTestCase {
        val paragraphs = (0..3).map { paragraphOf("P$it") }
        val childOriginalId = PageId.generate()
        val childNewId = PageId.generate()
        val originalPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = listOf(childOriginalId, childNewId)
        )
        val childOriginal = EphemeralPage(
            id = childOriginalId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 0, startCharInPara = 0,
                endParaIndex = 2, endCharInPara = 0
            )
        )
        val childNew = EphemeralPage(
            id = childNewId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 2, startCharInPara = 0,
                endParaIndex = 4, endCharInPara = 0
            )
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(originalPermanentPage, childOriginal, childNew),
            metadata = null
        )
        return SplitTestCase(
            description = "splitWithChildrenSplit — children 분배 (1 originalPermanent + 1 newPermanent, I-PP3/I-PP4 정합)",
            document = document,
            permanentPageId = originalPermanentPage.id,
            splitParaIndex = 2,
            splitOriginPageId = originalPermanentPage.id,
            cursorCharOffset = 0,
            expectedOriginalParagraphs = paragraphs.subList(0, 2).map { it.id },
            expectedNewParagraphs = paragraphs.subList(2, 4).map { it.id },
            expectedOriginalChildIds = listOf(childOriginalId),
            expectedNewChildIds = listOf(childNewId),
            expectedOriginalOverlayIds = emptyList(),
            expectedNewOverlayIds = emptyList(),
            expectedNewOverlayDeltaY = 0
        )
    }

    /**
     * Split fixture #5 — overlay 분할선 위 (`bounds.bottom <= splitLineY` → originalPermanentPage 잔존).
     *
     * # 구조
     *
     * - originalPermanentPage : paragraphs = ["P0", "P1", "P2", "P3"], overlays = [aboveOverlay]
     * - aboveOverlay : bounds = (left=100, top=10000, right=200, bottom=20000)
     *
     * splitLineY (= MockSingleLineBreaker 의 paragraph 1 끝 Y = 50,000 EMU) 위 → originalPermanentPage 잔존.
     *
     * # Split 결과 예상
     *
     * - originalPermanentPage.overlays = [aboveOverlay] (좌표 변경 0)
     * - newPermanentPage.overlays = []
     */
    fun splitWithOverlayAbove(): SplitTestCase {
        val paragraphs = (0..3).map { paragraphOf("P$it") }
        val aboveOverlay = overlayAt(RectEMU(left = 100, top = 10_000, right = 200, bottom = 20_000))
        val originalPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = listOf(aboveOverlay),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(originalPermanentPage),
            metadata = null
        )
        return SplitTestCase(
            description = "splitWithOverlayAbove — bounds.bottom=20000 <= splitLineY=50000",
            document = document,
            permanentPageId = originalPermanentPage.id,
            splitParaIndex = 2,
            splitOriginPageId = originalPermanentPage.id,
            cursorCharOffset = 0,
            expectedOriginalParagraphs = paragraphs.subList(0, 2).map { it.id },
            expectedNewParagraphs = paragraphs.subList(2, 4).map { it.id },
            expectedOriginalChildIds = emptyList(),
            expectedNewChildIds = emptyList(),
            expectedOriginalOverlayIds = listOf(aboveOverlay.id),
            expectedNewOverlayIds = emptyList(),
            expectedNewOverlayDeltaY = 0
        )
    }

    /**
     * Split fixture #6 — overlay 분할선 아래 (`bounds.top >= splitLineY` → newPermanentPage 이동).
     *
     * # 구조
     *
     * - originalPermanentPage : paragraphs = ["P0", "P1", "P2", "P3"], overlays = [belowOverlay]
     * - belowOverlay : bounds = (left=100, top=60000, right=200, bottom=70000)
     *
     * splitLineY = 50,000. belowOverlay.bounds.top = 60,000 >= 50,000 → newPermanentPage 이동.
     *
     * # Split 결과 예상
     *
     * - originalPermanentPage.overlays = []
     * - newPermanentPage.overlays = [belowOverlay 평행 이동] (bounds.top = 10000, bottom = 20000)
     */
    fun splitWithOverlayBelow(): SplitTestCase {
        val paragraphs = (0..3).map { paragraphOf("P$it") }
        val belowOverlay = overlayAt(RectEMU(left = 100, top = 60_000, right = 200, bottom = 70_000))
        val originalPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = listOf(belowOverlay),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(originalPermanentPage),
            metadata = null
        )
        return SplitTestCase(
            description = "splitWithOverlayBelow — bounds.top=60000 >= splitLineY=50000",
            document = document,
            permanentPageId = originalPermanentPage.id,
            splitParaIndex = 2,
            splitOriginPageId = originalPermanentPage.id,
            cursorCharOffset = 0,
            expectedOriginalParagraphs = paragraphs.subList(0, 2).map { it.id },
            expectedNewParagraphs = paragraphs.subList(2, 4).map { it.id },
            expectedOriginalChildIds = emptyList(),
            expectedNewChildIds = emptyList(),
            expectedOriginalOverlayIds = emptyList(),
            expectedNewOverlayIds = listOf(belowOverlay.id),
            expectedNewOverlayDeltaY = -50_000
        )
    }

    /**
     * Split fixture #7 — overlay 분할선 교차 + centerY < splitLineY (D3 — originalPermanentPage 잔존).
     *
     * # 구조
     *
     * - overlay : bounds = (left=100, top=20000, right=200, bottom=60000) → centerY = 40,000 < splitLineY=50,000
     */
    fun splitWithOverlayCrossingCenterAbove(): SplitTestCase {
        val paragraphs = (0..3).map { paragraphOf("P$it") }
        val crossingOverlay = overlayAt(RectEMU(left = 100, top = 20_000, right = 200, bottom = 60_000))
        val originalPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = listOf(crossingOverlay),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(originalPermanentPage),
            metadata = null
        )
        return SplitTestCase(
            description = "splitWithOverlayCrossingCenterAbove — centerY=40000 < splitLineY=50000 (D3)",
            document = document,
            permanentPageId = originalPermanentPage.id,
            splitParaIndex = 2,
            splitOriginPageId = originalPermanentPage.id,
            cursorCharOffset = 0,
            expectedOriginalParagraphs = paragraphs.subList(0, 2).map { it.id },
            expectedNewParagraphs = paragraphs.subList(2, 4).map { it.id },
            expectedOriginalChildIds = emptyList(),
            expectedNewChildIds = emptyList(),
            expectedOriginalOverlayIds = listOf(crossingOverlay.id),
            expectedNewOverlayIds = emptyList(),
            expectedNewOverlayDeltaY = 0
        )
    }

    /**
     * Split fixture #8 — overlay 분할선 교차 + centerY >= splitLineY (D3 — newPermanentPage 이동).
     *
     * # 구조
     *
     * - overlay : bounds = (left=100, top=40000, right=200, bottom=80000) → centerY = 60,000 >= splitLineY=50,000
     */
    fun splitWithOverlayCrossingCenterBelow(): SplitTestCase {
        val paragraphs = (0..3).map { paragraphOf("P$it") }
        val crossingOverlay = overlayAt(RectEMU(left = 100, top = 40_000, right = 200, bottom = 80_000))
        val originalPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = listOf(crossingOverlay),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(originalPermanentPage),
            metadata = null
        )
        return SplitTestCase(
            description = "splitWithOverlayCrossingCenterBelow — centerY=60000 >= splitLineY=50000 (D3)",
            document = document,
            permanentPageId = originalPermanentPage.id,
            splitParaIndex = 2,
            splitOriginPageId = originalPermanentPage.id,
            cursorCharOffset = 0,
            expectedOriginalParagraphs = paragraphs.subList(0, 2).map { it.id },
            expectedNewParagraphs = paragraphs.subList(2, 4).map { it.id },
            expectedOriginalChildIds = emptyList(),
            expectedNewChildIds = emptyList(),
            expectedOriginalOverlayIds = emptyList(),
            expectedNewOverlayIds = listOf(crossingOverlay.id),
            expectedNewOverlayDeltaY = -50_000  // bounds 평행 이동량 (top 40000 → -10000)
        )
    }

    /**
     * Split fixture #9 — splitOriginPageId 가 자식 EphemeralPage (cursor 가 자식 viewport 안).
     *
     * - originalPermanentPage : paragraphs = ["P0", "P1", "P2", "P3"]
     * - coverChild : flowRange = (0, 0, 2, 0) — originalPermanent 잔존 영역 (I-PP3 cover 보강)
     * - childOnNewSide : flowRange = (2, 0, 4, 0) — newPermanentPage 이동 영역
     * - splitOriginPageId = childOnNewSide.id (cursor 가 자식 안에 위치 — Case B)
     *
     * # Split 결과 예상
     *
     * - originalPermanentPage.flow.paragraphs = ["P0", "P1"]
     * - newPermanentPage.flow.paragraphs = ["P2", "P3"]
     * - childOnNewSide 가 newPermanentPage 측 (flowRange (0, 0, 2, 0))
     * - coverChild 가 originalPermanentPage 측 (flowRange (0, 0, 2, 0))
     */
    fun splitFromChildEphemeral(): SplitTestCase {
        val paragraphs = (0..3).map { paragraphOf("P$it") }
        val coverChildId = PageId.generate()
        val childOnNewSideId = PageId.generate()
        val originalPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = listOf(coverChildId, childOnNewSideId)
        )
        val coverChild = EphemeralPage(
            id = coverChildId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(0, 0, 2, 0)
        )
        val childOnNewSide = EphemeralPage(
            id = childOnNewSideId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(2, 0, 4, 0)
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(originalPermanentPage, coverChild, childOnNewSide),
            metadata = null
        )
        return SplitTestCase(
            description = "splitFromChildEphemeral — splitOriginPageId = child EphemeralPage (Case B, I-PP3 정합)",
            document = document,
            permanentPageId = originalPermanentPage.id,
            splitParaIndex = 2,
            splitOriginPageId = childOnNewSideId,
            cursorCharOffset = 0,
            expectedOriginalParagraphs = paragraphs.subList(0, 2).map { it.id },
            expectedNewParagraphs = paragraphs.subList(2, 4).map { it.id },
            expectedOriginalChildIds = listOf(coverChildId),
            expectedNewChildIds = listOf(childOnNewSideId),
            expectedOriginalOverlayIds = emptyList(),
            expectedNewOverlayIds = emptyList(),
            expectedNewOverlayDeltaY = 0
        )
    }

    /**
     * Split fixture #9 변형 — paragraph instance share 시나리오.
     *
     * 자식 EphemeralPage 가 parent.flow.paragraphs 의 인스턴스를 viewport share 로 cover 할 때,
     * cursor 표시 영역은 parent PermanentPage 도 동등 cover 한다 → splitOriginPageId = parent.id.
     *
     * # 본 fixture 차이점 (vs [splitFromChildEphemeral])
     *
     * - **splitOriginPageId = originalPermanentPage.id** (parent PermanentPage, current path)
     * - 나머지 구조 ([originalPermanentPage] + coverChild + childOnNewSide / paragraphs / flowRange)
     *   는 동일
     *
     * # Split 결과 예상 (largePageSettings)
     *
     * - originalPermanentPage.flow.paragraphs = ["P0", "P1"]
     * - newPermanentPage.flow.paragraphs = ["P2", "P3"]
     * - cascading reflow largePageSettings 환경: 모든 paragraph fit → autoCreate 자식 chain 없음
     *   → newPermanentPage.ephemeralPageIds.isEmpty
     *
     * # 사용 site
     *
     * - [com.starpiece.docunote.domain.layout.LayoutEngineSplitTest] Happy #9
     *   (splitFromChildEphemeral handles Case B)
     */
    fun splitFromChildEphemeralWithSharedParagraphs(): SplitTestCase {
        val paragraphs = (0..3).map { paragraphOf("P$it") }
        val coverChildId = PageId.generate()
        val childOnNewSideId = PageId.generate()
        val originalPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = listOf(coverChildId, childOnNewSideId)
        )
        val coverChild = EphemeralPage(
            id = coverChildId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(0, 0, 2, 0)
        )
        val childOnNewSide = EphemeralPage(
            id = childOnNewSideId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(2, 0, 4, 0)
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(originalPermanentPage, coverChild, childOnNewSide),
            metadata = null
        )
        return SplitTestCase(
            description = "splitFromChildEphemeralWithSharedParagraphs — splitOriginPageId = parent (paragraph instance share 정합)",
            document = document,
            permanentPageId = originalPermanentPage.id,
            splitParaIndex = 2,
            splitOriginPageId = originalPermanentPage.id,
            cursorCharOffset = 0,
            expectedOriginalParagraphs = paragraphs.subList(0, 2).map { it.id },
            expectedNewParagraphs = paragraphs.subList(2, 4).map { it.id },
            expectedOriginalChildIds = listOf(coverChildId),
            expectedNewChildIds = listOf(childOnNewSideId),
            expectedOriginalOverlayIds = emptyList(),
            expectedNewOverlayIds = emptyList(),
            expectedNewOverlayDeltaY = 0
        )
    }

    // =============================================================
    // SECTION B — Split failure fixture (Pre-condition / Step 3 위반)
    // =============================================================

    /**
     * Split failure #1 — permanentPageId 가 Document 안에 없음 (Pre-condition 위반).
     *
     * # 구조
     *
     * - originalPermanentPage : paragraphs = ["P0", "P1", "P2", "P3"]
     * - permanentPageId = nonexistent ID → throw [com.starpiece.docunote.domain.layout.exception.SplitFailureException]
     */
    fun splitNotFound(): SplitTestCase {
        val paragraphs = (0..3).map { paragraphOf("P$it") }
        val originalPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(originalPermanentPage),
            metadata = null
        )
        val nonexistentId = PageId.generate()
        return SplitTestCase(
            description = "splitNotFound — permanentPageId not in Document.pages",
            document = document,
            permanentPageId = nonexistentId,
            splitParaIndex = 2,
            splitOriginPageId = nonexistentId,
            cursorCharOffset = 0,
            expectedOriginalParagraphs = emptyList(),
            expectedNewParagraphs = emptyList(),
            expectedOriginalChildIds = emptyList(),
            expectedNewChildIds = emptyList(),
            expectedOriginalOverlayIds = emptyList(),
            expectedNewOverlayIds = emptyList(),
            expectedNewOverlayDeltaY = 0
        )
    }

    /**
     * Split failure #2 — permanentPageId 가 EphemeralPage (Pre-condition 위반).
     *
     * 자식 ephemeral 이 flowRange (0,0,4,0) 으로 full cover — I-PP3 정합.
     */
    fun splitNotPermanentPage(): SplitTestCase {
        val paragraphs = (0..3).map { paragraphOf("P$it") }
        val ephemeralId = PageId.generate()
        val originalPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = listOf(ephemeralId)
        )
        val ephemeral = EphemeralPage(
            id = ephemeralId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(0, 0, 4, 0)
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(originalPermanentPage, ephemeral),
            metadata = null
        )
        return SplitTestCase(
            description = "splitNotPermanentPage — permanentPageId is EphemeralPage",
            document = document,
            permanentPageId = ephemeralId,
            splitParaIndex = 1,
            splitOriginPageId = ephemeralId,
            cursorCharOffset = 0,
            expectedOriginalParagraphs = emptyList(),
            expectedNewParagraphs = emptyList(),
            expectedOriginalChildIds = emptyList(),
            expectedNewChildIds = emptyList(),
            expectedOriginalOverlayIds = emptyList(),
            expectedNewOverlayIds = emptyList(),
            expectedNewOverlayDeltaY = 0
        )
    }

    /**
     * Split failure #3 — splitParaIndex == 0 (trivial head split, Pre-condition 위반).
     */
    fun splitTrivialHead(): SplitTestCase {
        val paragraphs = (0..3).map { paragraphOf("P$it") }
        val originalPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(originalPermanentPage),
            metadata = null
        )
        return SplitTestCase(
            description = "splitTrivialHead — splitParaIndex=0 (trivial)",
            document = document,
            permanentPageId = originalPermanentPage.id,
            splitParaIndex = 0,
            splitOriginPageId = originalPermanentPage.id,
            cursorCharOffset = 0,
            expectedOriginalParagraphs = emptyList(),
            expectedNewParagraphs = emptyList(),
            expectedOriginalChildIds = emptyList(),
            expectedNewChildIds = emptyList(),
            expectedOriginalOverlayIds = emptyList(),
            expectedNewOverlayIds = emptyList(),
            expectedNewOverlayDeltaY = 0
        )
    }

    /**
     * Split failure #4 — paragraph 경계 위반 (D2 / Step 3 — 자식 flowRange 가 splitParaIndex
     * 가로지름).
     *
     * # 구조
     *
     * - originalPermanentPage : paragraphs = ["P0", "P1", "P2", "P3"], ephemeralPageIds = [straddlingChild]
     * - straddlingChild : flowRange = (1, 0, 3, 0) → splitParaIndex=2 가로지름
     * - throw [com.starpiece.docunote.domain.layout.exception.SplitFailureException]
     */
    fun splitBoundaryViolation(): SplitTestCase {
        val paragraphs = (0..3).map { paragraphOf("P$it") }
        val straddlingChildId = PageId.generate()
        val originalPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = listOf(straddlingChildId)
        )
        val straddlingChild = EphemeralPage(
            id = straddlingChildId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 1, startCharInPara = 0,
                endParaIndex = 3, endCharInPara = 0
            )
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(originalPermanentPage, straddlingChild),
            metadata = null
        )
        return SplitTestCase(
            description = "splitBoundaryViolation — child flowRange straddles splitParaIndex (D2)",
            document = document,
            permanentPageId = originalPermanentPage.id,
            splitParaIndex = 2,
            splitOriginPageId = originalPermanentPage.id,
            cursorCharOffset = 0,
            expectedOriginalParagraphs = emptyList(),
            expectedNewParagraphs = emptyList(),
            expectedOriginalChildIds = emptyList(),
            expectedNewChildIds = emptyList(),
            expectedOriginalOverlayIds = emptyList(),
            expectedNewOverlayIds = emptyList(),
            expectedNewOverlayDeltaY = 0
        )
    }

    // =============================================================
    // SECTION C — Merge 표준 fixture
    // =============================================================

    /**
     * Merge fixture #1 — 일반 (anchor 3 paragraphs + merged 2 paragraphs, 자식 0, overlay 0).
     *
     * # 구조
     *
     * - anchorPermanentPage : paragraphs = ["A0", "A1", "A2"]
     * - mergedPermanentPage : paragraphs = ["M0", "M1"]
     * - 두 PermanentPage 가 인접 (사이에 다른 PermanentPage 없음)
     *
     * # Merge 결과 예상
     *
     * - combinedAnchor.flow.paragraphs = ["A0", "A1", "A2", "M0", "M1"] (5 paragraphs)
     * - combinedAnchor.id == anchorPermanentPage.id (D11)
     * - mergedPermanentPage 인스턴스 제거
     */
    fun mergeGeneral(): MergeTestCase {
        val anchorParagraphs = (0..2).map { paragraphOf("A$it") }
        val mergedParagraphs = (0..1).map { paragraphOf("M$it") }
        val anchorPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(anchorParagraphs),
            ephemeralPageIds = emptyList()
        )
        val mergedPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(mergedParagraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(anchorPermanentPage, mergedPermanentPage),
            metadata = null
        )
        return MergeTestCase(
            description = "mergeGeneral — anchor 3 paragraphs + merged 2 paragraphs, 자식 0",
            document = document,
            anchorPermanentPageId = anchorPermanentPage.id,
            mergedPermanentPageId = mergedPermanentPage.id,
            expectedCombinedParagraphs = anchorParagraphs.map { it.id } + mergedParagraphs.map { it.id },
            expectedCombinedEphemeralPageIds = emptyList(),
            expectedDeltaY = anchorPermanentPage.pageSettings.pageSize.heightEmu,
            expectedCombinedPageSettings = anchorPermanentPage.pageSettings,
            expectedCombinedOverlayIds = emptyList(),
            expectedMergedOverlayDeltaY = anchorPermanentPage.pageSettings.pageSize.heightEmu
        )
    }

    /**
     * Merge fixture #2 — 자식 EphemeralPage chain 결합 (anchor 자식 + merged 자식, 순서 보존).
     *
     * - anchorPermanentPage : paragraphs = ["A0", "A1", "A2"], ephemeralPageIds = [anchorChild]
     * - anchorChild : flowRange = (1, 0, 3, 0) — 첫 자식 start=(1,0) > (0,0) (anchor 자신이 A0 를
     *   직접 표시하고 anchorChild 가 A1~A2 를 이어받는 형태). 이 fixture 가 보장하는 것은
     *   **"첫 자식 start > (0,0)" 이라는 구조 조건 + 병합 후 chain 생존 조건** 두 가지이며,
     *   `smallPageSettings()` (2 line/page) 의 fit 산술과 정확히 정합하는 Auto-Creation 산출물
     *   (그 경우 첫 자식 start 는 (2,0) 이어야 한다) 은 아니다 — staged 검증과 Step 6 gap 재현은
     *   fit 산술에 의존하지 않으므로 이 shape 로 충분하다
     * - mergedPermanentPage : paragraphs = ["M0", "M1"], ephemeralPageIds = [mergedChild]
     * - mergedChild : flowRange = (1, 0, 2, 0) — 마찬가지로 merged 자신이 M0 를 직접 표시
     * - pageSettings 전량 smallPageSettings() (2 line/page) — 병합 후 결합 paragraphs (5개) 가
     *   anchor 자체 fit 영역을 초과해 cascading reflow 가 자식 chain 을 반드시 재생성한다
     *   (largePageSettings 였던 이전 형태는 Auto-Disposal 이 chain 을 전량 해제해 사후 단언이
     *   빈 컬렉션 위에서 공허하게 통과했다)
     *
     * Document.pages = [anchor, anchorChild, merged, mergedChild] (인접 — 자식 chain 정렬)
     *
     * # Merge 결과 예상
     *
     * - combinedAnchor.ephemeralPageIds = [anchorChild, mergedChild] (cascading reflow 전 staged
     *   결과). anchor 자체가 결합 flow 의 첫 2 paragraph(A0,A1) 만 직접 수용하고 나머지
     *   3 paragraph(A2,M0,M1) 가 정확히 2 개 자식 페이지로 재분배되므로, id 재사용 pool
     *   (anchor.ephemeralPageIds + merged.ephemeralPageIds) 이 정확히 소진되어 cascading reflow
     *   후 최종 chain 도 동일하게 [anchorChild, mergedChild] 로 수렴한다 (신규 id 발급 0).
     */
    fun mergeWithChildrenChain(): MergeTestCase {
        val anchorParagraphs = (0..2).map { paragraphOf("A$it") }
        val mergedParagraphs = (0..1).map { paragraphOf("M$it") }
        val anchorChildId = PageId.generate()
        val mergedChildId = PageId.generate()
        val pageSettings = smallPageSettings()
        val anchorPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = pageSettings,
            overlays = emptyList(),
            flow = TextFlow(anchorParagraphs),
            ephemeralPageIds = listOf(anchorChildId)
        )
        val anchorChild = EphemeralPage(
            id = anchorChildId,
            pageSettings = pageSettings,
            overlays = emptyList(),
            flowRange = FlowRange(startParaIndex = 1, startCharInPara = 0, endParaIndex = 3, endCharInPara = 0)
        )
        val mergedPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = pageSettings,
            overlays = emptyList(),
            flow = TextFlow(mergedParagraphs),
            ephemeralPageIds = listOf(mergedChildId)
        )
        val mergedChild = EphemeralPage(
            id = mergedChildId,
            pageSettings = pageSettings,
            overlays = emptyList(),
            flowRange = FlowRange(startParaIndex = 1, startCharInPara = 0, endParaIndex = 2, endCharInPara = 0)
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(anchorPermanentPage, anchorChild, mergedPermanentPage, mergedChild),
            metadata = null
        )
        // deltaY = anchor.pageSize.heightEmu + anchorChild.pageSize.heightEmu (Step 1, 페이지 누적)
        val expectedDeltaY = anchorPermanentPage.pageSettings.pageSize.heightEmu +
            anchorChild.pageSettings.pageSize.heightEmu
        return MergeTestCase(
            description = "mergeWithChildrenChain — anchor 자식 1(첫 자식 start>(0,0)) + merged 자식 " +
                "1(첫 자식 start>(0,0)) 결합, smallPageSettings (병합 후 자식 chain 생존)",
            document = document,
            anchorPermanentPageId = anchorPermanentPage.id,
            mergedPermanentPageId = mergedPermanentPage.id,
            expectedCombinedParagraphs = anchorParagraphs.map { it.id } + mergedParagraphs.map { it.id },
            expectedCombinedEphemeralPageIds = listOf(anchorChildId, mergedChildId),
            expectedDeltaY = expectedDeltaY,
            expectedCombinedPageSettings = pageSettings,
            expectedCombinedOverlayIds = emptyList(),
            expectedMergedOverlayDeltaY = expectedDeltaY
        )
    }

    /**
     * Merge fixture #3 — overlay 평행 이동 (D6 —  산출 PageElement.translatedY 활용).
     *
     * # 구조
     *
     * - anchorPermanentPage : overlays = [anchorOverlay (top=5000, bottom=15000)]
     * - mergedPermanentPage : overlays = [mergedOverlay (top=10000, bottom=20000)]
     *
     * # Merge 결과 예상
     *
     * - combinedAnchor.overlays = [anchorOverlay (좌표 보존), translatedMergedOverlay (top=10000+deltaY)]
     */
    fun mergeWithOverlay(): MergeTestCase {
        val anchorParagraphs = (0..1).map { paragraphOf("A$it") }
        val mergedParagraphs = listOf(paragraphOf("M0"))
        val anchorOverlay = overlayAt(RectEMU(left = 100, top = 5_000, right = 200, bottom = 15_000))
        val mergedOverlay = overlayAt(RectEMU(left = 300, top = 10_000, right = 400, bottom = 20_000))
        val anchorPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = listOf(anchorOverlay),
            flow = TextFlow(anchorParagraphs),
            ephemeralPageIds = emptyList()
        )
        val mergedPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = listOf(mergedOverlay),
            flow = TextFlow(mergedParagraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(anchorPermanentPage, mergedPermanentPage),
            metadata = null
        )
        val expectedDeltaY = anchorPermanentPage.pageSettings.pageSize.heightEmu
        return MergeTestCase(
            description = "mergeWithOverlay — overlay 평행 이동 (D6 + )",
            document = document,
            anchorPermanentPageId = anchorPermanentPage.id,
            mergedPermanentPageId = mergedPermanentPage.id,
            expectedCombinedParagraphs = anchorParagraphs.map { it.id } + mergedParagraphs.map { it.id },
            expectedCombinedEphemeralPageIds = emptyList(),
            expectedDeltaY = expectedDeltaY,
            expectedCombinedPageSettings = anchorPermanentPage.pageSettings,
            expectedCombinedOverlayIds = listOf(anchorOverlay.id, mergedOverlay.id),
            expectedMergedOverlayDeltaY = expectedDeltaY
        )
    }

    /**
     * Merge fixture #4 — PageSettings 충돌 (D11 — anchor 우선).
     *
     * # 구조
     *
     * - anchorPermanentPage.pageSettings = largePageSettings()
     * - mergedPermanentPage.pageSettings = 서로 다른 PageSettings (A5 + margins)
     *
     * # Merge 결과 예상
     *
     * - combinedAnchor.pageSettings == anchorPermanentPage.pageSettings (D11)
     * - merged.pageSettings 는 유실 (combinedAnchor 와 not-equal)
     */
    fun mergeWithDifferentPageSettings(): MergeTestCase {
        val anchorParagraphs = listOf(paragraphOf("A0"))
        val mergedParagraphs = listOf(paragraphOf("M0"))
        val anchorPageSettings = largePageSettings()
        val mergedPageSettings = PageSettings(
            pageSize = PageSize(widthEmu = 5_328_000L, heightEmu = 7_560_000L),  // A5
            margins = PageMargins(top = 100L, right = 100L, bottom = 100L, left = 100L)
        )
        val anchorPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = anchorPageSettings,
            overlays = emptyList(),
            flow = TextFlow(anchorParagraphs),
            ephemeralPageIds = emptyList()
        )
        val mergedPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = mergedPageSettings,
            overlays = emptyList(),
            flow = TextFlow(mergedParagraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(anchorPermanentPage, mergedPermanentPage),
            metadata = null
        )
        return MergeTestCase(
            description = "mergeWithDifferentPageSettings — D11 anchor 우선 검증",
            document = document,
            anchorPermanentPageId = anchorPermanentPage.id,
            mergedPermanentPageId = mergedPermanentPage.id,
            expectedCombinedParagraphs = anchorParagraphs.map { it.id } + mergedParagraphs.map { it.id },
            expectedCombinedEphemeralPageIds = emptyList(),
            expectedDeltaY = anchorPageSettings.pageSize.heightEmu,
            expectedCombinedPageSettings = anchorPageSettings,
            expectedCombinedOverlayIds = emptyList(),
            expectedMergedOverlayDeltaY = anchorPageSettings.pageSize.heightEmu
        )
    }

    /**
     * Merge fixture #5 — anchor PageId 보존 (D11) — 자체 검증 시나리오와 중복되지 않게 단순
     * paragraph 4+4 구조로 anchor.id == combinedAnchor.id 만 명확 검증.
     */
    fun mergePreservesAnchorPageId(): MergeTestCase {
        val anchorParagraphs = (0..3).map { paragraphOf("A$it") }
        val mergedParagraphs = (0..3).map { paragraphOf("M$it") }
        val anchorPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(anchorParagraphs),
            ephemeralPageIds = emptyList()
        )
        val mergedPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(mergedParagraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(anchorPermanentPage, mergedPermanentPage),
            metadata = null
        )
        return MergeTestCase(
            description = "mergePreservesAnchorPageId — combinedAnchor.id == anchor.id (D11)",
            document = document,
            anchorPermanentPageId = anchorPermanentPage.id,
            mergedPermanentPageId = mergedPermanentPage.id,
            expectedCombinedParagraphs = anchorParagraphs.map { it.id } + mergedParagraphs.map { it.id },
            expectedCombinedEphemeralPageIds = emptyList(),
            expectedDeltaY = anchorPermanentPage.pageSettings.pageSize.heightEmu,
            expectedCombinedPageSettings = anchorPermanentPage.pageSettings,
            expectedCombinedOverlayIds = emptyList(),
            expectedMergedOverlayDeltaY = anchorPermanentPage.pageSettings.pageSize.heightEmu
        )
    }

    /**
     * Merge fixture #6 — merged 인스턴스 제거 (Step 6 검증).
     *
     * 단순 anchor + merged 2 PermanentPage — Merge 후 mergedPermanentPage.id 가 result Document.pages
     * 안에 없음 검증.
     */
    fun mergeRemovesMergedInstance(): MergeTestCase {
        val anchorParagraphs = listOf(paragraphOf("A0"))
        val mergedParagraphs = listOf(paragraphOf("M0"))
        val anchorPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(anchorParagraphs),
            ephemeralPageIds = emptyList()
        )
        val mergedPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(mergedParagraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(anchorPermanentPage, mergedPermanentPage),
            metadata = null
        )
        return MergeTestCase(
            description = "mergeRemovesMergedInstance — merged.id removed from result Document.pages",
            document = document,
            anchorPermanentPageId = anchorPermanentPage.id,
            mergedPermanentPageId = mergedPermanentPage.id,
            expectedCombinedParagraphs = anchorParagraphs.map { it.id } + mergedParagraphs.map { it.id },
            expectedCombinedEphemeralPageIds = emptyList(),
            expectedDeltaY = anchorPermanentPage.pageSettings.pageSize.heightEmu,
            expectedCombinedPageSettings = anchorPermanentPage.pageSettings,
            expectedCombinedOverlayIds = emptyList(),
            expectedMergedOverlayDeltaY = anchorPermanentPage.pageSettings.pageSize.heightEmu
        )
    }

    // =============================================================
    // SECTION D — Merge failure fixture (Pre-condition 위반)
    // =============================================================

    /**
     * Merge failure #1 — anchor PageId 가 Document 안에 없음.
     */
    fun mergeAnchorNotFound(): MergeTestCase {
        val anchorParagraphs = listOf(paragraphOf("A0"))
        val mergedParagraphs = listOf(paragraphOf("M0"))
        val anchorPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(anchorParagraphs),
            ephemeralPageIds = emptyList()
        )
        val mergedPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(mergedParagraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(anchorPermanentPage, mergedPermanentPage),
            metadata = null
        )
        val nonexistentAnchorId = PageId.generate()
        return MergeTestCase(
            description = "mergeAnchorNotFound — anchor PageId not in Document.pages",
            document = document,
            anchorPermanentPageId = nonexistentAnchorId,
            mergedPermanentPageId = mergedPermanentPage.id,
            expectedCombinedParagraphs = emptyList(),
            expectedCombinedEphemeralPageIds = emptyList(),
            expectedDeltaY = 0L,
            expectedCombinedPageSettings = anchorPermanentPage.pageSettings,
            expectedCombinedOverlayIds = emptyList(),
            expectedMergedOverlayDeltaY = 0L
        )
    }

    /**
     * Merge failure #2 — anchor 와 merged 가 비인접 (사이에 다른 PermanentPage 가 있음).
     *
     * # 구조
     *
     * - Document.pages = [anchor, middle, merged]
     */
    fun mergeNonAdjacent(): MergeTestCase {
        val anchorParagraphs = listOf(paragraphOf("A0"))
        val middleParagraphs = listOf(paragraphOf("Mid0"))
        val mergedParagraphs = listOf(paragraphOf("M0"))
        val anchorPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(anchorParagraphs),
            ephemeralPageIds = emptyList()
        )
        val middlePermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(middleParagraphs),
            ephemeralPageIds = emptyList()
        )
        val mergedPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(mergedParagraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(anchorPermanentPage, middlePermanentPage, mergedPermanentPage),
            metadata = null
        )
        return MergeTestCase(
            description = "mergeNonAdjacent — middle PermanentPage exists between anchor and merged",
            document = document,
            anchorPermanentPageId = anchorPermanentPage.id,
            mergedPermanentPageId = mergedPermanentPage.id,
            expectedCombinedParagraphs = emptyList(),
            expectedCombinedEphemeralPageIds = emptyList(),
            expectedDeltaY = 0L,
            expectedCombinedPageSettings = anchorPermanentPage.pageSettings,
            expectedCombinedOverlayIds = emptyList(),
            expectedMergedOverlayDeltaY = 0L
        )
    }

    /**
     * Merge failure #3 — anchor PageId == merged PageId (동일 PageId Pre-condition 위반).
     */
    fun mergeSamePageId(): MergeTestCase {
        val anchorParagraphs = listOf(paragraphOf("A0"))
        val mergedParagraphs = listOf(paragraphOf("M0"))
        val anchorPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(anchorParagraphs),
            ephemeralPageIds = emptyList()
        )
        val mergedPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(mergedParagraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(anchorPermanentPage, mergedPermanentPage),
            metadata = null
        )
        return MergeTestCase(
            description = "mergeSamePageId — anchor.id == merged.id (Pre-condition 위반)",
            document = document,
            anchorPermanentPageId = anchorPermanentPage.id,
            mergedPermanentPageId = anchorPermanentPage.id,                   // 동일 PageId
            expectedCombinedParagraphs = emptyList(),
            expectedCombinedEphemeralPageIds = emptyList(),
            expectedDeltaY = 0L,
            expectedCombinedPageSettings = anchorPermanentPage.pageSettings,
            expectedCombinedOverlayIds = emptyList(),
            expectedMergedOverlayDeltaY = 0L
        )
    }

    /**
     * Merge failure #4 — anchor 가 EphemeralPage (Pre-condition 위반).
     */
    fun mergeAnchorIsEphemeral(): MergeTestCase {
        val parentParagraphs = (0..1).map { paragraphOf("P$it") }
        val mergedParagraphs = listOf(paragraphOf("M0"))
        val parentPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(parentParagraphs),
            ephemeralPageIds = emptyList()
        )
        val ephemeralAsAnchor = EphemeralPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(0, 0, 1, 0)
        )
        val mergedPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(mergedParagraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parentPermanentPage, ephemeralAsAnchor, mergedPermanentPage),
            metadata = null
        )
        return MergeTestCase(
            description = "mergeAnchorIsEphemeral — anchor PageId is EphemeralPage (Pre-condition 위반)",
            document = document,
            anchorPermanentPageId = ephemeralAsAnchor.id,                     // EphemeralPage 시도
            mergedPermanentPageId = mergedPermanentPage.id,
            expectedCombinedParagraphs = emptyList(),
            expectedCombinedEphemeralPageIds = emptyList(),
            expectedDeltaY = 0L,
            expectedCombinedPageSettings = parentPermanentPage.pageSettings,
            expectedCombinedOverlayIds = emptyList(),
            expectedMergedOverlayDeltaY = 0L
        )
    }

    // =============================================================
    // SECTION E — 통합 시나리오 fixture ( 한정 — 5 시나리오)
    //
    // 통합 테스트 본문 ( 영역) 의 본격 작성과 중복 회피 — 본 Stage 는 fixture 만 보유.
    // =============================================================

    /**
     * 통합 #1 — Split → Merge round-trip (Investigation OQ3-B).
     *
     * # 시나리오
     *
     * 1. 5 paragraph PermanentPage 를 splitParaIndex=2 로 split → original (2) + new (3)
     * 2. 결과 Document 에서 anchor=originalPermanentPage.id, merged=newPermanentPage.id 로 merge
     * 3. 결과 Document 가 원본의 paragraph id 순서를 보존하는지 검증
     *
     * # 본 fixture 보유 정보
     *
     * - 원본 Document (Split 입력)
     * - splitParaIndex / splitOriginPageId
     * - 원본 paragraph id 순서 (Split → Merge 후 검증용)
     */
    fun splitThenMergeRoundTrip(): SplitTestCase = splitGeneral()

    /**
     * 통합 #2 — Merge → cascading reflow Auto-Creation (paragraph 늘어나면 자식 자동 생성).
     *
     * # 시나리오
     *
     * - anchor / merged 모두 smallPageSettings (height=100,000 → 2 line / page)
     * - merge 후 paragraphs 가 늘어나 anchor 자체 fit 영역 초과 → 자식 EphemeralPage 자동 생성
     *
     * # 본 fixture 보유 정보
     *
     * - 원본 Document (Merge 입력) — 자식 EphemeralPage 자동 생성 트리거 가능한 PageSettings
     */
    fun mergeAutoCreationCascading(): MergeTestCase {
        // smallPageSettings — height=100_000, lineHeight=50_000 → 2 line / page (즉 2 paragraph fit)
        val anchorParagraphs = (0..1).map { paragraphOf("A$it") }   // 2 paragraphs (anchor 자체 fit)
        val mergedParagraphs = (0..1).map { paragraphOf("M$it") }   // 2 paragraphs (merged 자체 fit)
        val pageSettings = smallPageSettings()
        val anchorPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = pageSettings,
            overlays = emptyList(),
            flow = TextFlow(anchorParagraphs),
            ephemeralPageIds = emptyList()
        )
        val mergedPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = pageSettings,
            overlays = emptyList(),
            flow = TextFlow(mergedParagraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(anchorPermanentPage, mergedPermanentPage),
            metadata = null
        )
        return MergeTestCase(
            description = "mergeAutoCreationCascading — smallPageSettings, merge 후 4 paragraphs > 2 line fit",
            document = document,
            anchorPermanentPageId = anchorPermanentPage.id,
            mergedPermanentPageId = mergedPermanentPage.id,
            expectedCombinedParagraphs = anchorParagraphs.map { it.id } + mergedParagraphs.map { it.id },
            expectedCombinedEphemeralPageIds = emptyList(),                   // staged 결과 — 최종은 cascading 결과
            expectedDeltaY = pageSettings.pageSize.heightEmu,
            expectedCombinedPageSettings = pageSettings,
            expectedCombinedOverlayIds = emptyList(),
            expectedMergedOverlayDeltaY = pageSettings.pageSize.heightEmu
        )
    }

    /**
     * 통합 #3 — Merge → cascading reflow Auto-Disposal (빈 char range 자식 자동 제거).
     *
     * # 시나리오
     *
     * - anchor : paragraphs=["A0"], 자식 0
     * - merged : paragraphs=["M0"], 자식 0
     * - merge 후 combinedAnchor.paragraphs = ["A0", "M0"] (largePageSettings — 모두 fit)
     * - 자식 EphemeralPage 가 없으므로 Auto-Disposal 자체는 트리거 안 됨, 본 시나리오는
     *   안정성 확인 (cascading reflow 가 자식 0 케이스도 안전 동작) 시나리오
     */
    fun mergeAutoDisposalCascading(): MergeTestCase = mergeGeneral()

    /**
     * 통합 #4 — Split with children + overlay 동시 시나리오 (자식 + overlay 동시 분배).
     *
     * - originalPermanentPage : paragraphs = ["P0", "P1", "P2", "P3"], ephemeralPageIds =
     *   [coverChild, child]
     * - coverChild : flowRange = (0, 0, 2, 0) — I-PP3 cover 보강 (original 잔존 영역)
     * - child : flowRange = (2, 0, 4, 0) → newPermanentPage 측
     * - overlays = [aboveOverlay, belowOverlay] (각각 originalPermanentPage / newPermanentPage 측)
     *
     * # Split 결과 예상
     *
     * - originalPermanentPage : ephemeralPageIds = [coverChild], overlays = [aboveOverlay]
     * - newPermanentPage : ephemeralPageIds = [child], overlays = [belowOverlay 평행 이동]
     */
    fun splitWithChildrenSplitWithOverlay(): SplitTestCase {
        val paragraphs = (0..3).map { paragraphOf("P$it") }
        val coverChildId = PageId.generate()
        val childId = PageId.generate()
        val aboveOverlay = overlayAt(RectEMU(left = 100, top = 5_000, right = 200, bottom = 15_000))
        val belowOverlay = overlayAt(RectEMU(left = 300, top = 60_000, right = 400, bottom = 80_000))
        val originalPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = listOf(aboveOverlay, belowOverlay),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = listOf(coverChildId, childId)
        )
        val coverChild = EphemeralPage(
            id = coverChildId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(0, 0, 2, 0)
        )
        val child = EphemeralPage(
            id = childId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(2, 0, 4, 0)
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(originalPermanentPage, coverChild, child),
            metadata = null
        )
        return SplitTestCase(
            description = "splitWithChildrenSplitWithOverlay — child + coverChild + 2 overlay 동시 분배 (I-PP3 정합)",
            document = document,
            permanentPageId = originalPermanentPage.id,
            splitParaIndex = 2,
            splitOriginPageId = originalPermanentPage.id,
            cursorCharOffset = 0,
            expectedOriginalParagraphs = paragraphs.subList(0, 2).map { it.id },
            expectedNewParagraphs = paragraphs.subList(2, 4).map { it.id },
            expectedOriginalChildIds = listOf(coverChildId),
            expectedNewChildIds = listOf(childId),
            expectedOriginalOverlayIds = listOf(aboveOverlay.id),
            expectedNewOverlayIds = listOf(belowOverlay.id),
            expectedNewOverlayDeltaY = -50_000
        )
    }

    /**
     * 통합 #5 — splitOriginPageId = parent + child flowRange 의 평행 이동 검증
     * (paragraph instance share 정합 path).
     *
     * # 시나리오
     *
     * - originalPermanentPage : paragraphs = ["P0", "P1", "P2", "P3"], ephemeralPageIds =
     *   [coverChild, child]
     * - coverChild : flowRange = (0, 0, 2, 0) — originalPermanentPage 잔존 영역
     * - child : flowRange = (2, 0, 4, 0) → newPermanentPage 측 (평행 이동 (0, 0, 2, 0))
     * - splitOriginPageId = originalPermanentPage.id (paragraph instance share)
     *
     * # 본 fixture 영역
     *
     * [splitFromChildEphemeralWithSharedParagraphs] alias — Step 1
     * [LayoutEngineImpl.queryCursorPageLocalPosition] pageId match 통과 영역 + child flowRange
     * 평행 이동 검증 영역 통합.
     */
    fun splitFromChildEphemeralFlowRange(): SplitTestCase = splitFromChildEphemeralWithSharedParagraphs()

    // =============================================================
    // SECTION F — Merge Step 6 anchor 자식 chain 경계 fixture (anchor 마지막 자식의 flowRange
    // 가 결합 후 결합 flow 끝까지 확장돼야 하는 두 경우 + 확장이 불필요한 대조군).
    // =============================================================

    /**
     * Merge 경우 B — anchor 자식 보유 ∧ merged 무자식.
     *
     * - anchorPermanentPage : paragraphs = ["A0", "A1", "A2"], ephemeralPageIds = [anchorChild]
     * - anchorChild : flowRange = (1, 0, 3, 0) — 첫 자식 start=(1,0) > (0,0)
     * - mergedPermanentPage : paragraphs = ["M0", "M1"], ephemeralPageIds = [] (자식 없음)
     * - pageSettings 전량 smallPageSettings() (자식 chain 생존)
     *
     * anchor 마지막(유일) 자식의 flowRange.end 가 anchor 자신의 paragraphs.size(=3) 에서
     * 멈춰 있으면, 결합 후 parentParagraphsSize(=5) 에 못 미쳐 last-child cover 검사를 위반한다
     * (merged 의 paragraphs 전체가 어떤 자식에도 속하지 않는 gap 이 되므로).
     */
    fun mergeAnchorChildrenMergedNoChildren(): MergeTestCase {
        val anchorParagraphs = (0..2).map { paragraphOf("A$it") }
        val mergedParagraphs = (0..1).map { paragraphOf("M$it") }
        val anchorChildId = PageId.generate()
        val pageSettings = smallPageSettings()
        val anchorPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = pageSettings,
            overlays = emptyList(),
            flow = TextFlow(anchorParagraphs),
            ephemeralPageIds = listOf(anchorChildId)
        )
        val anchorChild = EphemeralPage(
            id = anchorChildId,
            pageSettings = pageSettings,
            overlays = emptyList(),
            flowRange = FlowRange(startParaIndex = 1, startCharInPara = 0, endParaIndex = 3, endCharInPara = 0)
        )
        val mergedPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = pageSettings,
            overlays = emptyList(),
            flow = TextFlow(mergedParagraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(anchorPermanentPage, anchorChild, mergedPermanentPage),
            metadata = null
        )
        val expectedDeltaY = pageSettings.pageSize.heightEmu + anchorChild.pageSettings.pageSize.heightEmu
        return MergeTestCase(
            description = "mergeAnchorChildrenMergedNoChildren — anchor 자식 1(첫 자식 start>(0,0)) " +
                "+ merged 자식 0, smallPageSettings (자식 chain 생존)",
            document = document,
            anchorPermanentPageId = anchorPermanentPage.id,
            mergedPermanentPageId = mergedPermanentPage.id,
            expectedCombinedParagraphs = anchorParagraphs.map { it.id } + mergedParagraphs.map { it.id },
            // 사후 chain 의 **선두 prefix** 만 담는다 — smallPageSettings 아래 결합 flow(5 단락)
            // 가 anchor fit(2 line) 을 넘어 Auto-Creation 이 pool 초과분 신규 id 1 개를 더 붙이므로
            // 사후 chain 은 2 원소다. 이 필드를 containsExactly 오라클로 쓰지 말 것.
            expectedCombinedEphemeralPageIds = listOf(anchorChildId),
            expectedDeltaY = expectedDeltaY,
            expectedCombinedPageSettings = pageSettings,
            expectedCombinedOverlayIds = emptyList(),
            expectedMergedOverlayDeltaY = expectedDeltaY
        )
    }

    /**
     * Merge 대조군 — anchor 무자식 ∧ merged 자식 보유.
     *
     * - anchorPermanentPage : paragraphs = ["A0", "A1"], ephemeralPageIds = [] (자식 없음)
     * - mergedPermanentPage : paragraphs = ["M0", "M1"], ephemeralPageIds = [mergedChild]
     * - mergedChild : flowRange = (1, 0, 2, 0) — 첫 자식 start=(1,0) > (0,0)
     * - pageSettings 전량 largePageSettings() — anchor 에 자식이 없으므로 Step 6 의 anchor
     *   마지막 자식 end 확장 arm 이 애초에 개입하지 않는 대조군이다. merged 측 자식만 존재하고
     *   그 자식은 Step 6 의 기존 arm(자식 pageSettings 교체 + flowRange 평행 이동)으로 이미
     *   정상 처리되므로, 이 경우는 anchor 측 수리와 무관하게 이미 staged validation 을 통과한다.
     */
    fun mergeAnchorNoChildrenMergedHasChildren(): MergeTestCase {
        val anchorParagraphs = (0..1).map { paragraphOf("A$it") }
        val mergedParagraphs = (0..1).map { paragraphOf("M$it") }
        val mergedChildId = PageId.generate()
        val pageSettings = largePageSettings()
        val anchorPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = pageSettings,
            overlays = emptyList(),
            flow = TextFlow(anchorParagraphs),
            ephemeralPageIds = emptyList()
        )
        val mergedPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = pageSettings,
            overlays = emptyList(),
            flow = TextFlow(mergedParagraphs),
            ephemeralPageIds = listOf(mergedChildId)
        )
        val mergedChild = EphemeralPage(
            id = mergedChildId,
            pageSettings = pageSettings,
            overlays = emptyList(),
            flowRange = FlowRange(startParaIndex = 1, startCharInPara = 0, endParaIndex = 2, endCharInPara = 0)
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(anchorPermanentPage, mergedPermanentPage, mergedChild),
            metadata = null
        )
        return MergeTestCase(
            description = "mergeAnchorNoChildrenMergedHasChildren — anchor 자식 0 + merged 자식 " +
                "1(첫 자식 start>(0,0)), largePageSettings (병합 후 흡수 — Auto-Disposal 안전 동작)",
            document = document,
            anchorPermanentPageId = anchorPermanentPage.id,
            mergedPermanentPageId = mergedPermanentPage.id,
            expectedCombinedParagraphs = anchorParagraphs.map { it.id } + mergedParagraphs.map { it.id },
            // staged 단계의 평행 이동 대상 id — largePageSettings 라 Step 9 cascading reflow 의
            // Auto-Disposal 이 이 자식을 해제하므로 **사후 chain 은 빈 리스트**다 (대조군 가드가
            // 그 빈 상태를 직접 단언한다). 이 필드를 사후 chain 기대값으로 소비하지 말 것.
            expectedCombinedEphemeralPageIds = emptyList(),
            expectedDeltaY = pageSettings.pageSize.heightEmu,
            expectedCombinedPageSettings = pageSettings,
            expectedCombinedOverlayIds = emptyList(),
            expectedMergedOverlayDeltaY = pageSettings.pageSize.heightEmu
        )
    }
}

/**
 * Split 시나리오 결과 컨테이너 — fixture builder 가 반환하는 표준 형식.
 *
 * # 의도
 *
 * 단위 테스트가 Split 전후 비교에 필요한 entity 들 + 예상 분배 결과를 단일 객체로 보유.
 *
 * @property description 시나리오 설명 (디버깅용 — 테스트 실패 시 출력)
 * @property document Split 입력 Document (DocumentValidator 통과 가정 — invariant 정합 fixture)
 * @property permanentPageId 분할 대상 PermanentPage 의 PageId
 * @property splitParaIndex 분할 위치 paragraph 인덱스
 * @property splitOriginPageId cursor 가 위치한 페이지 PageId (PermanentPage 자체 또는 자식 EphemeralPage)
 * @property cursorCharOffset cursor 의 paragraph 안 char offset
 * @property expectedOriginalParagraphs originalPermanentPage 측에 잔존하는 paragraph 의 ParagraphId 순서
 * @property expectedNewParagraphs newPermanentPage 측으로 이동하는 paragraph 의 ParagraphId 순서
 * @property expectedOriginalChildIds originalPermanentPage 측에 잔존하는 자식 EphemeralPage 의 PageId
 * @property expectedNewChildIds newPermanentPage 측으로 이동하는 자식 EphemeralPage 의 PageId
 * @property expectedOriginalOverlayIds originalPermanentPage 측에 잔존하는 overlay 의 ElementId
 * @property expectedNewOverlayIds newPermanentPage 측으로 이동하는 overlay 의 ElementId
 * @property expectedNewOverlayDeltaY newPermanentPage 측 overlay 의 Y 평행 이동량 (음수 — top 감소)
 */
internal data class SplitTestCase(
    val description: String,
    val document: Document,
    val permanentPageId: PageId,
    val splitParaIndex: Int,
    val splitOriginPageId: PageId,
    val cursorCharOffset: Int,
    val expectedOriginalParagraphs: List<ParagraphId>,
    val expectedNewParagraphs: List<ParagraphId>,
    val expectedOriginalChildIds: List<PageId>,
    val expectedNewChildIds: List<PageId>,
    val expectedOriginalOverlayIds: List<ElementId>,
    val expectedNewOverlayIds: List<ElementId>,
    val expectedNewOverlayDeltaY: Int
)

/**
 * Merge 시나리오 결과 컨테이너 — fixture builder 가 반환하는 표준 형식.
 *
 * # 의도
 *
 * 단위 테스트가 Merge 전후 비교에 필요한 entity 들 + 예상 결합 결과를 단일 객체로 보유.
 *
 * @property description 시나리오 설명 (디버깅용 — 테스트 실패 시 출력)
 * @property document Merge 입력 Document (DocumentValidator 통과 가정 — invariant 정합 fixture)
 * @property anchorPermanentPageId 결합 후 잔존하는 anchor PermanentPage 의 PageId
 * @property mergedPermanentPageId 결합 후 제거되는 merged PermanentPage 의 PageId
 * @property expectedCombinedParagraphs combinedAnchor.flow.paragraphs 의 ParagraphId 순서
 *                                       (anchor.paragraphs + merged.paragraphs)
 * @property expectedCombinedEphemeralPageIds combinedAnchor.ephemeralPageIds 의 staged 시점
 *                                              순서 (cascading reflow 전 — anchor.children + merged.children)
 * @property expectedDeltaY Step 1 의 cumulative content height (Long, anchor 좌상단 기준 EMU)
 * @property expectedCombinedPageSettings combinedAnchor.pageSettings (D11 — anchor 우선)
 * @property expectedCombinedOverlayIds combinedAnchor.overlays 의 ElementId 순서
 *                                       (anchor.overlays + translatedMergedOverlays)
 * @property expectedMergedOverlayDeltaY merged 측 overlay 의 Y 평행 이동량 (양수 — top 증가)
 */
internal data class MergeTestCase(
    val description: String,
    val document: Document,
    val anchorPermanentPageId: PageId,
    val mergedPermanentPageId: PageId,
    val expectedCombinedParagraphs: List<ParagraphId>,
    val expectedCombinedEphemeralPageIds: List<PageId>,
    val expectedDeltaY: Long,
    val expectedCombinedPageSettings: PageSettings,
    val expectedCombinedOverlayIds: List<ElementId>,
    val expectedMergedOverlayDeltaY: Long
)
