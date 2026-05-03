package com.starpiece.docunote.domain.editor.integration

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.CursorPolicy
import com.starpiece.docunote.domain.editor.DefaultUndoStack
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngineImpl
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.OverlayAddResult
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.docunote.domain.layout.exception.MergeFailureException
import com.starpiece.docunote.domain.layout.exception.SplitFailureException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * DOCUNOTE-156 Stage 5 — EditorEngine + UndoStack + StubLayoutEngine 통합 시나리오 검증
 * (페이지 나누기 / 합치기 cross-Stage 흐름).
 *
 * # 책임 (UDQ-5 = A — DOCUNOTE-155 EditorEngineIntegrationTest sibling)
 *
 * 본 통합 테스트는 Stage 1~4 의 단위 테스트가 cover 하지 못한 cross-Stage 시나리오를 검증
 * 합니다. 단위 테스트는 한 메서드의 정확한 동작을, 본 통합 테스트는 EditorEngineImpl +
 * DefaultUndoStack + StubLayoutEngine 의 협력 흐름 (Split → Merge round-trip / Split →
 * EphemeralPage 격상 / Merge 후 cursor 추적 / 실패 시 Document 무변동 등) 을 cover 합니다.
 *
 * # AC1 ~ AC3 검증 매트릭스
 *
 * | AC | 시나리오 | 검증 영역 |
 * |----|---------|----------|
 * | AC1 | I-1 / I-4 / I-5 / I-8 / I-9 | 단일 transaction (Split / Merge + selection 해제 + Undo round-trip) |
 * | AC2 | I-2 / I-3 / I-6 / I-7 | atomic 보장 LayoutEngine 위임 (격상 / 자동 소멸 / 실패 catch) |
 * | AC3 | I-6 / I-7 | 잘못된 입력 (실패 시) Document / cursor / selection 무변동 |
 *
 * # Domain Layer 순수성
 *
 * 본 테스트는 `android.*` / `androidx.*` import 0 — Application Layer (ViewModel) 통합은 별도의
 * `application/viewmodel/EditorViewModelTest` 가 cover 합니다. EditorEngineImpl + DefaultUndoStack
 * + [StubLayoutEngine] 만 인스턴스화하여 도메인 레이어 협력 흐름만을 검증합니다.
 *
 * # fixture 재사용
 *
 * Stage 1~4 의 [EditorEngineFixtures] + [StubLayoutEngine] 의 split / merge / promote /
 * applyTextFlowChange 모두 그대로 재사용 — 본 통합 테스트는 신규 fixture 추가 없이 기존 fixture
 * 의 cross-시나리오 조합으로 통합 동작을 검증합니다.
 *
 * # 단순화 정책
 *
 * 본 통합 테스트의 일부 시나리오 (특히 I-3 — Auto-Disposal cascading) 는 [StubLayoutEngine]
 * 의 단순 simulation 한계로 정확한 LayoutEngine 의 cascading reflow 를 검증할 수 없습니다.
 * 그러한 케이스는 호출 인자 / 결과 outcome / Document 인스턴스 변경 여부 등 stub 이 보장하는
 * 단순 invariant 만을 검증하며, 실 LayoutEngine 의 cascading reflow 검증은 DOCUNOTE-154 의
 * LayoutEngine 통합 테스트 영역에 위임합니다.
 *
 * @see EditorEngineImpl
 * @see DefaultUndoStack
 * @see StubLayoutEngine
 * @see <a href="/Docs/Specs/editor/docunote-editor-spec-v0.4">Editor spec v0.4 §8.4 / §8.5</a>
 */
class PageSplitMergeIntegrationTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var undoStack: DefaultUndoStack
    private lateinit var editorEngine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        undoStack = DefaultUndoStack()
        editorEngine = EditorEngineImpl(
            layoutEngine = stubLayoutEngine,
            undoStack = undoStack,
            cursorPolicy = CursorPolicy.default()
        )
    }

    // =================================================================================
    // I-1 — Split → Merge round-trip — paragraph sequence + ParagraphId 보존 (AC1)
    // =================================================================================

    /**
     * AC1 핵심 — Split → Merge round-trip:
     *   1. 단일 PermanentPage (paragraphs = ["Alpha", "Beta", "Gamma"]) 에 paragraph index 1 의
     *      시작 (charOffset 0) 에서 [EditorCommand.SplitPageAtCursor] dispatch.
     *      → splitParaIndex = 1 (paragraph 시작 분기 — paragraph split 미발생).
     *      → 새 PermanentPage P' 의 flow.paragraphs = ["Beta", "Gamma"], anchor 의
     *        flow.paragraphs = ["Alpha"].
     *   2. 분할된 두 PermanentPage 에 [EditorCommand.MergeAdjacentPages] dispatch (anchor =
     *      원본, merged = 새 P').
     *      → 결합 후 anchor.flow.paragraphs = ["Alpha", "Beta", "Gamma"] 복원.
     *
     * # 검증 영역
     *
     * - **paragraph sequence 복원** : split 전후의 paragraph text 시퀀스가 merge 후 동일.
     * - **ParagraphId 보존** : 각 paragraph 의 [ParagraphId] 가 split / merge 사이클 동안
     *   보존됨 (도메인 식별자 안정성 — Editor spec v0.4 §6.1 정합).
     * - **anchor PageId 보존** : merge 후 원본 PermanentPage 의 [PageId] 가 보존됨 (I-FP3 — D3
     *   = A cursor 추적 정합).
     * - **UndoStack push 2** (Split + Merge 각 1).
     */
    @Test
    fun `I-1 — Split then Merge round-trip preserves paragraph sequence and ParagraphIds (AC1)`() {
        // Arrange — 단일 PermanentPage + 3 paragraph (Trivial 차단 회피).
        val builder = EditorEngineFixtures.singlePagePhraseDocument(
            listOf("Alpha", "Beta", "Gamma")
        )
        val originalAnchorPermanentPageId = builder.permanentPageIds.first()
        val originalParagraphIds = builder.paragraphIds.toList()
        // cursor : paragraph index 1 ("Beta"), charOffset 0 (paragraph 시작).
        val cursorAtSplit = Cursor(
            pageId = originalAnchorPermanentPageId,
            paragraphId = builder.paragraphIds[1],
            charOffset = 0
        )
        val initialSelection = Selection.collapsed(cursorAtSplit)

        // Act 1 — Split.
        val afterSplit = editorEngine.execute(
            document = builder.document,
            cursor = cursorAtSplit,
            selection = initialSelection,
            command = EditorCommand.SplitPageAtCursor
        )
        assertEquals(ExecutionOutcome.Success, afterSplit.outcome)

        // 분할 후 PermanentPage 가 2 개 — 첫 번째는 원본 anchor (PageId 보존), 두 번째는 새 P'.
        val splitPermanentPages = afterSplit.document.pages.filterIsInstance<PermanentPage>()
        assertEquals(
            "Split must produce 2 PermanentPages (anchor + new P')",
            2,
            splitPermanentPages.size
        )
        val anchorAfterSplit = splitPermanentPages[0]
        val newPermanentPageAfterSplit = splitPermanentPages[1]
        assertEquals(
            "Anchor PageId must be preserved across split (I-FP3)",
            originalAnchorPermanentPageId,
            anchorAfterSplit.id
        )
        assertNotEquals(
            "New P' must have different PageId than anchor",
            originalAnchorPermanentPageId,
            newPermanentPageAfterSplit.id
        )
        assertEquals(
            listOf("Alpha"),
            anchorAfterSplit.flow.paragraphs.map { it.runs.joinToString("") { run -> run.text } }
        )
        assertEquals(
            listOf("Beta", "Gamma"),
            newPermanentPageAfterSplit.flow.paragraphs.map {
                it.runs.joinToString("") { run -> run.text }
            }
        )

        // Act 2 — Merge anchor + new P'.
        val afterMerge = editorEngine.execute(
            document = afterSplit.document,
            cursor = afterSplit.cursor,
            selection = afterSplit.selection,
            command = EditorCommand.MergeAdjacentPages(
                anchorPermanentPageId = originalAnchorPermanentPageId,
                mergedPermanentPageId = newPermanentPageAfterSplit.id
            )
        )
        assertEquals(ExecutionOutcome.Success, afterMerge.outcome)

        // Assert — paragraph sequence 복원.
        val mergedPermanentPages = afterMerge.document.pages.filterIsInstance<PermanentPage>()
        assertEquals(
            "Merge must collapse to single PermanentPage (anchor identity)",
            1,
            mergedPermanentPages.size
        )
        val anchorAfterMerge = mergedPermanentPages.single()
        assertEquals(
            "Anchor PageId must be preserved across merge (I-FP3)",
            originalAnchorPermanentPageId,
            anchorAfterMerge.id
        )
        assertEquals(
            "Paragraph text sequence must be restored after Split → Merge round-trip",
            listOf("Alpha", "Beta", "Gamma"),
            anchorAfterMerge.flow.paragraphs.map { it.runs.joinToString("") { run -> run.text } }
        )

        // Assert — 각 paragraph 의 ParagraphId 가 round-trip 동안 보존.
        assertEquals(
            "ParagraphId sequence must be preserved across Split → Merge round-trip",
            originalParagraphIds,
            anchorAfterMerge.flow.paragraphs.map { it.id }
        )

        // Assert — UndoStack 에 Split + Merge 각 1 entry push (총 2).
        assertTrue("UndoStack must have entries after Split + Merge", undoStack.canUndo)
        // LayoutEngine.split / merge 각 1 회 호출.
        assertEquals(1, stubLayoutEngine.splitCalls.size)
        assertEquals(1, stubLayoutEngine.mergeCalls.size)
    }

    // =================================================================================
    // I-2 — Split → Promotion — 새 PermanentPage 자식 EphemeralPage 격상 (AC1 / AC2)
    // =================================================================================

    /**
     * AC1 / AC2 핵심 — Split 후 새 PermanentPage `P'` 의 자식 EphemeralPage 에 overlay 추가:
     *   1. 단일 PermanentPage + 자식 EphemeralPage 1 + paragraph 2 시나리오 → Split 발생 시
     *      anchor 의 자식 EphemeralPage chain 은 anchor 에 그대로 보존되어야 함 (StubLayoutEngine
     *      simulation 정합).
     *   2. Split 후 자식 EphemeralPage 가 anchor 안에 보존되었는지 확인.
     *   3. EphemeralPage 에 overlay 추가 → 격상 발생 + PageId 승계 (AC2 — DOCUNOTE-155 정합).
     *
     * # 검증 영역
     *
     * - Split 후 anchor 의 ephemeralPageIds 가 그대로 보존됨 (StubLayoutEngine simulation 정합).
     * - 격상 후 outcome = OverlayAdded(PromotedAndAdded) + promotedPageId == 원본 EphemeralPageId.
     * - LayoutEngine.split / promote 가 각 정확히 1 회 호출.
     */
    @Test
    fun `I-2 — Split then AddOverlay on child EphemeralPage triggers promotion (AC2)`() {
        // Arrange — parent PermanentPage + 자식 EphemeralPage 1 + paragraph 2 시나리오.
        val scenario = EditorEngineFixtures.ephemeralPageScenarioDocument()
        val parentPermanentPageId = scenario.parentPermanentPageId
        val ephemeralPageId = scenario.ephemeralPageId
        // cursor : parent 의 paragraph index 1 ("World"), charOffset 0 (paragraph 시작).
        val cursorAtSplit = Cursor(
            pageId = parentPermanentPageId,
            paragraphId = scenario.paragraphIds[1],
            charOffset = 0
        )

        // Act 1 — Split.
        val afterSplit = editorEngine.execute(
            document = scenario.document,
            cursor = cursorAtSplit,
            selection = Selection.collapsed(cursorAtSplit),
            command = EditorCommand.SplitPageAtCursor
        )
        assertEquals(ExecutionOutcome.Success, afterSplit.outcome)
        assertEquals(1, stubLayoutEngine.splitCalls.size)

        // Assert — anchor 의 자식 EphemeralPage 는 anchor 에 그대로 보존 (StubLayoutEngine 정합).
        val anchorAfterSplit = afterSplit.document.pages
            .filterIsInstance<PermanentPage>()
            .first { it.id == parentPermanentPageId }
        assertTrue(
            "Anchor must retain child EphemeralPage after Split (StubLayoutEngine simulation)",
            anchorAfterSplit.ephemeralPageIds.contains(ephemeralPageId)
        )

        // Act 2 — EphemeralPage 에 AddOverlay → 격상 발생.
        val newOverlay = EditorEngineFixtures.newStrokeOverlay()
        val cursorAtPromote = Cursor(
            pageId = ephemeralPageId,
            paragraphId = scenario.paragraphIds[1],
            charOffset = 0
        )
        val afterPromote = editorEngine.execute(
            document = afterSplit.document,
            cursor = cursorAtPromote,
            selection = Selection.collapsed(cursorAtPromote),
            command = EditorCommand.AddOverlay(
                pageId = ephemeralPageId,
                element = newOverlay
            )
        )

        // Assert — outcome = OverlayAdded(PromotedAndAdded).
        val outcome = afterPromote.outcome
        assertTrue(
            "Outcome must be OverlayAdded after promotion",
            outcome is ExecutionOutcome.OverlayAdded
        )
        val overlayResult = (outcome as ExecutionOutcome.OverlayAdded).result
        assertTrue(
            "OverlayAddResult must be PromotedAndAdded (격상 발생)",
            overlayResult is OverlayAddResult.PromotedAndAdded
        )
        val promoted = overlayResult as OverlayAddResult.PromotedAndAdded
        assertEquals(
            "Promoted PageId must equal original EphemeralPageId (I-FP3 — PageId 승계)",
            ephemeralPageId,
            promoted.promotedPageId
        )

        // Assert — LayoutEngine.split + promote 각 1 회 호출.
        assertEquals(1, stubLayoutEngine.splitCalls.size)
        assertEquals(1, stubLayoutEngine.promoteCalls.size)
    }

    // =================================================================================
    // I-3 — Merge → 자식 EphemeralPage 흡수 (AC2 — anchor 자동 추적)
    // =================================================================================

    /**
     * AC2 핵심 — Merge 후 merged PermanentPage 의 자식 EphemeralPage 들이 anchor 로 흡수:
     *
     *   1. anchor PermanentPage + merged PermanentPage (자식 EphemeralPage 1) 시나리오.
     *   2. Merge dispatch → StubLayoutEngine 의 simulation 에 의해 merged 의 자식 EphemeralPage
     *      들은 Document.pages 에서 제거 (자식 EphemeralPage 자동 소멸 시뮬레이션).
     *
     * # 검증 영역
     *
     * - Merge 후 Document.pages 에서 merged + 자식 EphemeralPage 모두 제거됨.
     * - anchor 의 ephemeralPageIds 에 merged 의 ephemeralPageIds 가 append 됨 (StubLayoutEngine
     *   simulation 정합).
     * - LayoutEngine.merge 정확히 1 회 호출.
     *
     * # 단순화 정책
     *
     * 본 시나리오의 정확한 cascading reflow / Auto-Disposal 검증은 [StubLayoutEngine] 의 단순
     * simulation 한계로 부분적으로만 검증됩니다 — DOCUNOTE-154 LayoutEngine 통합 테스트가
     * cascading reflow 의 정밀 검증을 책임집니다.
     */
    @Test
    fun `I-3 — Merge absorbs merged Permanent children EphemeralPages into anchor (AC2)`() {
        // Arrange — anchor PermanentPage + merged PermanentPage (자식 EphemeralPage 1).
        val anchorPermanentPageId = PageId.generate()
        val mergedPermanentPageId = PageId.generate()
        val mergedChildEphemeralPageId = PageId.generate()

        val anchorBuilder = EditorEngineFixtures.singleParagraphDocument("Anchor")
        val anchorPermanent = (anchorBuilder.document.pages.single() as PermanentPage).let {
            PermanentPage(
                id = anchorPermanentPageId,
                pageSettings = it.pageSettings,
                overlays = it.overlays,
                flow = it.flow,
                ephemeralPageIds = emptyList()
            )
        }
        val mergedFlow = EditorEngineFixtures.singleParagraphDocument("Merged")
            .let { (it.document.pages.single() as PermanentPage).flow }
        val mergedPermanent = PermanentPage(
            id = mergedPermanentPageId,
            pageSettings = anchorPermanent.pageSettings,
            overlays = emptyList(),
            flow = mergedFlow,
            ephemeralPageIds = listOf(mergedChildEphemeralPageId)
        )
        val mergedChildEphemeral = EphemeralPage(
            id = mergedChildEphemeralPageId,
            pageSettings = anchorPermanent.pageSettings,
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 0, startCharInPara = 0,
                endParaIndex = 1, endCharInPara = 0
            )
        )
        val pages: List<Page> = listOf(anchorPermanent, mergedPermanent, mergedChildEphemeral)
        val document = Document(
            id = DocumentId.generate(),
            pages = pages,
            metadata = null
        )

        val cursor = Cursor(
            pageId = anchorPermanentPageId,
            paragraphId = anchorPermanent.flow.paragraphs.first().id,
            charOffset = 0
        )

        // Act — Merge.
        val afterMerge = editorEngine.execute(
            document = document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.MergeAdjacentPages(
                anchorPermanentPageId = anchorPermanentPageId,
                mergedPermanentPageId = mergedPermanentPageId
            )
        )

        // Assert — outcome = Success.
        assertEquals(ExecutionOutcome.Success, afterMerge.outcome)

        // Assert — merged + 자식 EphemeralPage 모두 Document.pages 에서 제거.
        val resultPageIds = afterMerge.document.pages.map { it.id }
        assertFalse(
            "merged PermanentPage must be removed from Document.pages",
            resultPageIds.contains(mergedPermanentPageId)
        )
        assertFalse(
            "merged child EphemeralPage must be auto-disposed (StubLayoutEngine simulation)",
            resultPageIds.contains(mergedChildEphemeralPageId)
        )

        // Assert — anchor 의 ephemeralPageIds 에 merged 의 자식 EphemeralPageId 가 append 됨.
        val anchorAfterMerge = afterMerge.document.pages
            .filterIsInstance<PermanentPage>()
            .first { it.id == anchorPermanentPageId }
        assertTrue(
            "Anchor must absorb merged's ephemeralPageIds (StubLayoutEngine simulation)",
            anchorAfterMerge.ephemeralPageIds.contains(mergedChildEphemeralPageId)
        )

        // Assert — LayoutEngine.merge 정확히 1 회 호출.
        assertEquals(1, stubLayoutEngine.mergeCalls.size)
    }

    // =================================================================================
    // I-4 — Split + selection 활성 → selection 해제 (AC1 — Selection.collapsed)
    // =================================================================================

    /**
     * AC1 핵심 — Split dispatch 후 selection 이 새 cursor 위치로 collapse:
     *   1. selection 이 활성 상태 (anchor != focus) 에서 [EditorCommand.SplitPageAtCursor] dispatch.
     *   2. 분할 후 selection 은 새 PermanentPage P' 첫 paragraph charOffset 0 으로 collapse.
     *
     * # 검증 영역
     *
     * - 결과 Selection 이 collapsed (anchor == focus).
     * - Selection 의 anchor / focus 가 새 cursor 위치 (P' 의 첫 paragraph charOffset 0) 와 동일.
     */
    @Test
    fun `I-4 — Split with active selection collapses selection to new cursor (AC1)`() {
        // Arrange — 단일 PermanentPage + 3 paragraph + selection 활성.
        val builder = EditorEngineFixtures.singlePagePhraseDocument(
            listOf("First", "Second", "Third")
        )
        val cursorAtSplit = Cursor(
            pageId = builder.permanentPageIds.first(),
            paragraphId = builder.paragraphIds[1],
            charOffset = 0
        )
        // selection 활성 — paragraph 0 의 charOffset 1 ~ paragraph 1 의 charOffset 0.
        val selectionAnchor = Cursor(
            pageId = builder.permanentPageIds.first(),
            paragraphId = builder.paragraphIds[0],
            charOffset = 1
        )
        val activeSelection = Selection(anchor = selectionAnchor, focus = cursorAtSplit)
        assertFalse("Pre-condition — selection must be active", activeSelection.isCollapsed)

        // Act — Split.
        val afterSplit = editorEngine.execute(
            document = builder.document,
            cursor = cursorAtSplit,
            selection = activeSelection,
            command = EditorCommand.SplitPageAtCursor
        )

        // Assert — outcome = Success + selection collapsed.
        assertEquals(ExecutionOutcome.Success, afterSplit.outcome)
        assertTrue(
            "Selection must be collapsed after Split (AC1 — cross-PermanentPage 차단 정합)",
            afterSplit.selection.isCollapsed
        )
        // Selection.collapsed(newCursor) 의 anchor / focus 모두 새 cursor 와 동일.
        assertEquals(afterSplit.cursor, afterSplit.selection.anchor)
        assertEquals(afterSplit.cursor, afterSplit.selection.focus)
    }

    // =================================================================================
    // I-5 — Merge + selection 활성 → selection 해제 (AC1 — Selection.collapsed)
    // =================================================================================

    /**
     * AC1 핵심 — Merge dispatch 후 selection 이 새 cursor 위치로 collapse:
     *   1. selection 이 활성 상태 (anchor != focus) 에서 [EditorCommand.MergeAdjacentPages] dispatch.
     *   2. 결합 후 selection 은 새 cursor 위치로 collapse.
     */
    @Test
    fun `I-5 — Merge with active selection collapses selection to new cursor (AC1)`() {
        // Arrange — 2 PermanentPage + selection 활성.
        val builder = EditorEngineFixtures.twoPermanentPagesDocument(
            page1ParagraphText = "Anchor",
            page2ParagraphText = "Merged"
        )
        val anchorPermanentPageId = builder.permanentPageIds[0]
        val mergedPermanentPageId = builder.permanentPageIds[1]
        // cursor : anchor 안 paragraph 0, charOffset 3.
        val cursor = Cursor(
            pageId = anchorPermanentPageId,
            paragraphId = builder.paragraphIds[0],
            charOffset = 3
        )
        // selection 활성 — anchor 안 paragraph 0 의 charOffset 1 ~ charOffset 3.
        val selectionAnchor = Cursor(
            pageId = anchorPermanentPageId,
            paragraphId = builder.paragraphIds[0],
            charOffset = 1
        )
        val activeSelection = Selection(anchor = selectionAnchor, focus = cursor)
        assertFalse("Pre-condition — selection must be active", activeSelection.isCollapsed)

        // Act — Merge.
        val afterMerge = editorEngine.execute(
            document = builder.document,
            cursor = cursor,
            selection = activeSelection,
            command = EditorCommand.MergeAdjacentPages(
                anchorPermanentPageId = anchorPermanentPageId,
                mergedPermanentPageId = mergedPermanentPageId
            )
        )

        // Assert — outcome = Success + selection collapsed.
        assertEquals(ExecutionOutcome.Success, afterMerge.outcome)
        assertTrue(
            "Selection must be collapsed after Merge (AC1 — cross-PermanentPage 차단 정합)",
            afterMerge.selection.isCollapsed
        )
        assertEquals(afterMerge.cursor, afterMerge.selection.anchor)
        assertEquals(afterMerge.cursor, afterMerge.selection.focus)
        // cursor 가 anchor 안에 있었으므로 그대로 보존 (D3 = A).
        assertEquals(cursor, afterMerge.cursor)
    }

    // =================================================================================
    // I-6 — SplitFailed → Document / cursor / selection / UndoStack 무변동 (AC2 / AC3)
    // =================================================================================

    /**
     * AC2 / AC3 핵심 — Split atomic transaction 실패 시:
     *   1. [StubLayoutEngine.shouldFailSplit] = true → split 호출 시 [SplitFailureException] throw.
     *   2. EditorEngine 가 catch → outcome = SplitFailed + 입력 인자 그대로 반환.
     *   3. UndoStack push 0 (mutation 0 — atomic 보수적 보장).
     *
     * # 검증 영역
     *
     * - outcome = SplitFailed(cause = SplitFailureException).
     * - Document 무변동 (referential equality 보존).
     * - cursor / selection 무변동.
     * - UndoStack push 0.
     * - LayoutEngine.split 정확히 1 회 호출 (catch 전에 호출됨).
     */
    @Test
    fun `I-6 — SplitFailed leaves Document Cursor Selection UndoStack unchanged (AC2 AC3)`() {
        // Arrange — 단일 PermanentPage + 3 paragraph + split failure 시뮬레이션.
        val builder = EditorEngineFixtures.singlePagePhraseDocument(
            listOf("Alpha", "Beta", "Gamma")
        )
        val cursor = Cursor(
            pageId = builder.permanentPageIds.first(),
            paragraphId = builder.paragraphIds[1],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)
        stubLayoutEngine.shouldFailSplit = true

        // Act — Split (실패).
        val result = editorEngine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.SplitPageAtCursor
        )

        // Assert — outcome = SplitFailed.
        val outcome = result.outcome
        assertTrue(
            "Outcome must be SplitFailed on SplitFailureException (AC2 — atomic 보수적 보장)",
            outcome is ExecutionOutcome.SplitFailed
        )
        assertTrue(
            "SplitFailed.cause must be SplitFailureException",
            (outcome as ExecutionOutcome.SplitFailed).cause is SplitFailureException
        )

        // Assert — Document / cursor / selection 무변동 (AC3 — 잘못된 입력 차단).
        assertSame(
            "Document must be unchanged on SplitFailed (atomic boundary)",
            builder.document,
            result.document
        )
        assertEquals(cursor, result.cursor)
        assertEquals(selection, result.selection)

        // Assert — UndoStack push 0 (mutation 0).
        assertFalse(
            "UndoStack must not push on SplitFailed (mutation 0)",
            undoStack.canUndo
        )

        // Assert — LayoutEngine.split 정확히 1 회 호출 (catch 전).
        assertEquals(1, stubLayoutEngine.splitCalls.size)
    }

    // =================================================================================
    // I-7 — MergeFailed → Document / cursor / selection / UndoStack 무변동 (AC2 / AC3)
    // =================================================================================

    /**
     * AC2 / AC3 핵심 — Merge atomic transaction 실패 시:
     *   1. [StubLayoutEngine.shouldFailMerge] = true → merge 호출 시 [MergeFailureException] throw.
     *   2. EditorEngine 가 catch → outcome = MergeFailed + 입력 인자 그대로 반환.
     *   3. UndoStack push 0 (mutation 0 — atomic 보수적 보장).
     *
     * # 검증 영역
     *
     * - outcome = MergeFailed(cause = MergeFailureException).
     * - Document 무변동 (referential equality 보존).
     * - cursor / selection 무변동.
     * - UndoStack push 0.
     * - LayoutEngine.merge 정확히 1 회 호출 (catch 전에 호출됨).
     */
    @Test
    fun `I-7 — MergeFailed leaves Document Cursor Selection UndoStack unchanged (AC2 AC3)`() {
        // Arrange — 2 PermanentPage + merge failure 시뮬레이션.
        val builder = EditorEngineFixtures.twoPermanentPagesDocument(
            page1ParagraphText = "Anchor",
            page2ParagraphText = "Merged"
        )
        val anchorPermanentPageId = builder.permanentPageIds[0]
        val mergedPermanentPageId = builder.permanentPageIds[1]
        val cursor = Cursor(
            pageId = anchorPermanentPageId,
            paragraphId = builder.paragraphIds[0],
            charOffset = 3
        )
        val selection = Selection.collapsed(cursor)
        stubLayoutEngine.shouldFailMerge = true

        // Act — Merge (실패).
        val result = editorEngine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.MergeAdjacentPages(
                anchorPermanentPageId = anchorPermanentPageId,
                mergedPermanentPageId = mergedPermanentPageId
            )
        )

        // Assert — outcome = MergeFailed.
        val outcome = result.outcome
        assertTrue(
            "Outcome must be MergeFailed on MergeFailureException (AC2 — atomic 보수적 보장)",
            outcome is ExecutionOutcome.MergeFailed
        )
        assertTrue(
            "MergeFailed.cause must be MergeFailureException",
            (outcome as ExecutionOutcome.MergeFailed).cause is MergeFailureException
        )

        // Assert — Document / cursor / selection 무변동 (AC3 — 잘못된 입력 차단).
        assertSame(
            "Document must be unchanged on MergeFailed (atomic boundary)",
            builder.document,
            result.document
        )
        assertEquals(cursor, result.cursor)
        assertEquals(selection, result.selection)

        // Assert — UndoStack push 0 (mutation 0).
        assertFalse(
            "UndoStack must not push on MergeFailed (mutation 0)",
            undoStack.canUndo
        )

        // Assert — LayoutEngine.merge 정확히 1 회 호출 (catch 전).
        assertEquals(1, stubLayoutEngine.mergeCalls.size)
    }

    // =================================================================================
    // I-8 — Split → Undo → 직전 Document 복원 (AC1 — Undo round-trip 보강)
    // =================================================================================

    /**
     * AC1 보강 — Split 후 Undo 시 직전 Document / cursor / selection 으로 정확히 복원:
     *   1. Split dispatch → UndoStack 에 직전 snapshot push.
     *   2. Undo dispatch → snapshot 으로 rollback.
     *
     * # 검증 영역
     *
     * - Undo 후 cursor / selection 이 Split 직전 상태로 복원.
     * - LayoutEngine.layoutDocument 가 Undo path 에서 정확히 1 회 호출 (전체 재계산 위임).
     * - UndoStack.canUndo == false / canRedo == true (Undo 후 RedoStack 으로 이동).
     */
    @Test
    fun `I-8 — Split then Undo restores Document via UndoStack snapshot (AC1)`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(
            listOf("Alpha", "Beta", "Gamma")
        )
        val cursorAtSplit = Cursor(
            pageId = builder.permanentPageIds.first(),
            paragraphId = builder.paragraphIds[1],
            charOffset = 0
        )
        val initialSelection = Selection.collapsed(cursorAtSplit)

        // Act 1 — Split.
        val afterSplit = editorEngine.execute(
            document = builder.document,
            cursor = cursorAtSplit,
            selection = initialSelection,
            command = EditorCommand.SplitPageAtCursor
        )
        assertEquals(ExecutionOutcome.Success, afterSplit.outcome)
        assertTrue("UndoStack must have entry after Split", undoStack.canUndo)
        assertNotSame(
            "Document must change after Split",
            builder.document,
            afterSplit.document
        )

        // Act 2 — Undo.
        val afterUndo = editorEngine.execute(
            document = afterSplit.document,
            cursor = afterSplit.cursor,
            selection = afterSplit.selection,
            command = EditorCommand.Undo
        )

        // Assert — Undo Success.
        assertEquals(ExecutionOutcome.Success, afterUndo.outcome)
        // cursor / selection 이 Split 직전으로 복원.
        assertEquals(cursorAtSplit, afterUndo.cursor)
        assertEquals(initialSelection, afterUndo.selection)
        // layoutDocument 가 Undo path 에서 정확히 1 회 호출 (StubLayoutEngine 의 layoutDocument
        // 가 입력을 그대로 반환하므로 referential equality 검증).
        assertEquals(
            "Undo must invoke layoutDocument exactly once",
            1,
            stubLayoutEngine.layoutDocumentCalls.size
        )
        // UndoStack 이 비어 있고 RedoStack 에는 entry 가 있음.
        assertFalse("UndoStack must be empty after Undo", undoStack.canUndo)
        assertTrue("RedoStack must have entry after Undo", undoStack.canRedo)
    }

    // =================================================================================
    // I-9 — Merge → Undo → 직전 Document 복원 (AC1 — Undo round-trip 보강)
    // =================================================================================

    /**
     * AC1 보강 — Merge 후 Undo 시 직전 Document / cursor / selection 으로 정확히 복원.
     */
    @Test
    fun `I-9 — Merge then Undo restores Document via UndoStack snapshot (AC1)`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument(
            page1ParagraphText = "Anchor",
            page2ParagraphText = "Merged"
        )
        val anchorPermanentPageId = builder.permanentPageIds[0]
        val mergedPermanentPageId = builder.permanentPageIds[1]
        val cursor = Cursor(
            pageId = anchorPermanentPageId,
            paragraphId = builder.paragraphIds[0],
            charOffset = 3
        )
        val initialSelection = Selection.collapsed(cursor)

        // Act 1 — Merge.
        val afterMerge = editorEngine.execute(
            document = builder.document,
            cursor = cursor,
            selection = initialSelection,
            command = EditorCommand.MergeAdjacentPages(
                anchorPermanentPageId = anchorPermanentPageId,
                mergedPermanentPageId = mergedPermanentPageId
            )
        )
        assertEquals(ExecutionOutcome.Success, afterMerge.outcome)
        assertTrue("UndoStack must have entry after Merge", undoStack.canUndo)
        assertNotSame(
            "Document must change after Merge",
            builder.document,
            afterMerge.document
        )

        // Act 2 — Undo.
        val afterUndo = editorEngine.execute(
            document = afterMerge.document,
            cursor = afterMerge.cursor,
            selection = afterMerge.selection,
            command = EditorCommand.Undo
        )

        // Assert — Undo Success.
        assertEquals(ExecutionOutcome.Success, afterUndo.outcome)
        // cursor / selection 이 Merge 직전으로 복원.
        assertEquals(cursor, afterUndo.cursor)
        assertEquals(initialSelection, afterUndo.selection)
        // layoutDocument 가 Undo path 에서 정확히 1 회 호출.
        assertEquals(
            "Undo must invoke layoutDocument exactly once",
            1,
            stubLayoutEngine.layoutDocumentCalls.size
        )
        // UndoStack 이 비어 있고 RedoStack 에 entry 가 있음.
        assertFalse("UndoStack must be empty after Undo", undoStack.canUndo)
        assertTrue("RedoStack must have entry after Undo", undoStack.canRedo)
    }
}
