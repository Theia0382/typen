package com.starpiece.docunote.domain.editor.integration

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.CursorPolicy
import com.starpiece.docunote.domain.editor.DefaultUndoStack
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngineImpl
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.fixtures.SplitMergeFixtures
import org.junit.Before
import org.junit.Test

/**
 * `EditorEngineImpl.execute(MergeAdjacentPages)` 를 실 [LayoutEngineImpl] 로 경유하는 통합 가드.
 *
 * # 책임
 *
 * [PageSplitMergeIntegrationTest] / [EditorEngineImplMergeAdjacentPagesTest] 는 모두
 * `StubLayoutEngine` 으로 배선되어 있어 staged validation (I-PP3/I-PP4 등 [DocumentValidator]
 * invariant) 을 실제로 통과시키지 못한다 — stub 의 merge 시뮬레이션은 결합 *형태* 만 흉내낼 뿐
 * cascading reflow 나 invariant 검증을 수행하지 않는다. 본 테스트는 anchor 가 자식
 * EphemeralPage 를 보유한 채 merge 되는 경계(Step 6 anchor 마지막 자식 end 확장 arm 이 없으면
 * staged validation 이 [MergeFailureException] 으로 실패하는 경계)를 [EditorEngineImpl] +
 * 실 [LayoutEngineImpl] 조합으로 재현하여, Editor 레이어까지 결선된 상태에서 그 경계가
 * 실제로 해소됨을 증거한다.
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` import 0 — 실 [LayoutEngineImpl] + Mock [MockTextMeasurement] /
 * [MockSingleLineBreaker] 만 사용.
 */
class EditorEngineImplRealLayoutEngineMergeIntegrationTest {

    private lateinit var layoutEngine: LayoutEngineImpl
    private lateinit var undoStack: DefaultUndoStack
    private lateinit var editorEngine: EditorEngineImpl

    @Before
    fun setUp() {
        layoutEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(),
            cacheConfig = LayoutCacheConfig.default()
        )
        undoStack = DefaultUndoStack()
        editorEngine = EditorEngineImpl(
            layoutEngine = layoutEngine,
            undoStack = undoStack,
            cursorPolicy = CursorPolicy.default()
        )
    }

    /**
     * 자식 chain 을 보유한 anchor 의 결과 [PermanentPage] 에서 자식 chain 이 char-level 로
     * 인접(I-PP4)하고 마지막 자식의 end 가 결합 flow 끝까지 도달(I-PP3)하는지 검증하는
     * helper — [com.starpiece.docunote.domain.layout.LayoutEngineMergeAnchorChildGapGuardTest]
     * 의 동일 helper 와 assertion 형태를 공유한다 (DRY 목적의 재사용은 별도 파일 간 불가하므로
     * 이 통합 테스트 안에서 로컬 재정의).
     */
    private fun assertChainCoverContinuous(document: Document, combinedAnchor: PermanentPage) {
        val children = combinedAnchor.ephemeralPageIds.map { id ->
            document.pages.first { it.id == id } as EphemeralPage
        }
        for (i in 1 until children.size) {
            val prevEnd = children[i - 1].flowRange
            val currStart = children[i].flowRange
            assertThat(prevEnd.endParaIndex).isEqualTo(currStart.startParaIndex)
            assertThat(prevEnd.endCharInPara).isEqualTo(currStart.startCharInPara)
        }
        val lastChild = children.last()
        assertThat(lastChild.flowRange.endParaIndex).isEqualTo(combinedAnchor.flow.paragraphs.size)
        assertThat(lastChild.flowRange.endCharInPara).isEqualTo(0)
    }

    // =================================================================================
    // T7 — 실엔진(LayoutEngineImpl) 경유 merge 통합 — StubLayoutEngine 아닌 staged validation
    // 실경유
    // =================================================================================

    /**
     * anchor 가 자식 EphemeralPage 를 보유한 채 merge 되는 경계를 실 [LayoutEngineImpl] 로
     * 경유시켜, `EditorCommand.MergeAdjacentPages` dispatch 가 staged validation 을 실제로
     * 통과하고 [ExecutionOutcome.Success] 로 귀결됨을 검증한다 (Step 6 수리가 없으면
     * anchor 마지막 자식의 flowRange.end 가 결합 flow 끝까지 확장되지 않아 I-PP4 gap 으로
     * [MergeFailureException] → [ExecutionOutcome.MergeFailed] 로 귀결된다).
     */
    @Test
    fun `T7 - MergeAdjacentPages through real LayoutEngineImpl succeeds staged validation when anchor has children`() {
        val testCase = SplitMergeFixtures.mergeWithChildrenChain()
        val anchorPermanentPage =
            testCase.document.pages.first { it.id == testCase.anchorPermanentPageId } as PermanentPage
        val cursor = Cursor(
            pageId = anchorPermanentPage.id,
            paragraphId = anchorPermanentPage.flow.paragraphs.first().id,
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        val result = editorEngine.execute(
            document = testCase.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.MergeAdjacentPages(
                anchorPermanentPageId = testCase.anchorPermanentPageId,
                mergedPermanentPageId = testCase.mergedPermanentPageId
            )
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        // cursor 가 anchor 안에 있었으므로 그대로 보존 (D3 = A).
        assertThat(result.cursor).isEqualTo(cursor)

        val combinedAnchor =
            result.document.pages.first { it.id == testCase.anchorPermanentPageId } as PermanentPage
        // non-vacuity 선행 단언 — 자식 chain 이 실제로 생존.
        assertThat(combinedAnchor.ephemeralPageIds).isNotEmpty()
        assertThat(combinedAnchor.ephemeralPageIds)
            .containsExactlyElementsIn(testCase.expectedCombinedEphemeralPageIds).inOrder()

        assertChainCoverContinuous(result.document, combinedAnchor)
    }

    // =================================================================================
    // T8 — 실엔진 merge 성공 → Undo 왕복 — 페이지 수·chain·pageId·flowRange 복원
    // =================================================================================

    /**
     * 실 [LayoutEngineImpl] 로 merge 성공 후 `EditorCommand.Undo` dispatch 시, 페이지
     * 수·chain(자식 id 순서)·pageId 전량·EphemeralPage flowRange 가 병합 직전 상태로
     * 복원되는지 검증한다.
     *
     * [EditorEngineImpl.undo] 는 항상 `layoutEngine.layoutDocument(snapshot.document)` 로 전체
     * 재계산을 위임하므로(spec §10), "병합 직전 상태" 의 정확한 기준값은 원본 hand-crafted
     * fixture 그대로가 아니라 그 fixture 를 [LayoutEngineImpl.layoutDocument] 로 한 번
     * 정규화한 결과다 — Undo 가 실제로 재현하는 것은 그 정규화 고정점이다. 정규화 후에도
     * anchor/merged 의 [com.starpiece.docunote.domain.document.model.PageId] 와 paragraph
     * 내용은 변경되지 않으므로(오직 각 PermanentPage 의 자식 chain 만 재계산) `testCase` 의
     * id 참조는 그대로 유효하다.
     */
    @Test
    fun `T8 - Merge through real LayoutEngineImpl then Undo restores page count chain pageId and flowRange`() {
        val testCase = SplitMergeFixtures.mergeWithChildrenChain()

        // Undo 가 실제로 복원할 기준점 — layoutDocument 정규화 고정점.
        val canonicalDocument = layoutEngine.layoutDocument(testCase.document)
        val canonicalAnchor =
            canonicalDocument.pages.first { it.id == testCase.anchorPermanentPageId } as PermanentPage
        val canonicalMerged =
            canonicalDocument.pages.first { it.id == testCase.mergedPermanentPageId } as PermanentPage
        val canonicalPageIds = canonicalDocument.pages.map { it.id }.toSet()
        val canonicalFlowRangesByPageId = canonicalDocument.pages
            .filterIsInstance<EphemeralPage>()
            .associate { it.id to it.flowRange }
        // non-vacuity 선행 단언 — 정규화 후에도 anchor 가 자식 chain 을 실제로 보유해야
        // (관측: mockSingleLineBreaker + smallPageSettings 아래 정규화는 anchor 자식 1개를
        // 생존시키고 merged 자식은 소멸시킨다) 아래 chain/flowRange 복원 단언이 빈 컬렉션
        // 위에서 공허하게 통과하지 않는다.
        assertThat(canonicalAnchor.ephemeralPageIds).isNotEmpty()
        assertThat(canonicalFlowRangesByPageId).isNotEmpty()

        val cursor = Cursor(
            pageId = canonicalAnchor.id,
            paragraphId = canonicalAnchor.flow.paragraphs.first().id,
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        // Act 1 — Merge (정규화 고정점을 입력으로 사용).
        val afterMerge = editorEngine.execute(
            document = canonicalDocument,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.MergeAdjacentPages(
                anchorPermanentPageId = testCase.anchorPermanentPageId,
                mergedPermanentPageId = testCase.mergedPermanentPageId
            )
        )
        assertThat(afterMerge.outcome).isEqualTo(ExecutionOutcome.Success)
        // 병합 직후 merged PermanentPage 인스턴스는 제거된다 (non-vacuity 선행 단언 — Undo 가
        // 아무것도 안 해도 우연히 통과하지 않도록). 총 페이지 수는 흡수분이 anchor 의 자식
        // chain 재산출로 상쇄되어 net 불변일 수 있으므로(saturated absorption — 회귀 봉인은
        // 별도 가드 소관) 카운트 자체를 non-vacuity 근거로 쓰지 않는다.
        assertThat(afterMerge.document.pages.any { it.id == testCase.mergedPermanentPageId }).isFalse()

        // Act 2 — Undo.
        val afterUndo = editorEngine.execute(
            document = afterMerge.document,
            cursor = afterMerge.cursor,
            selection = afterMerge.selection,
            command = EditorCommand.Undo
        )

        assertThat(afterUndo.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(afterUndo.cursor).isEqualTo(cursor)
        assertThat(afterUndo.selection).isEqualTo(selection)

        // 페이지 수 복원.
        assertThat(afterUndo.document.pages.size).isEqualTo(canonicalDocument.pages.size)

        // pageId 전량 복원 (anchor / merged / 양측 자식 chain).
        assertThat(afterUndo.document.pages.map { it.id }.toSet()).isEqualTo(canonicalPageIds)

        // chain 복원 — anchor / merged 각자의 자식 id 순서가 병합 직전 그대로.
        val restoredAnchor =
            afterUndo.document.pages.first { it.id == testCase.anchorPermanentPageId } as PermanentPage
        val restoredMerged =
            afterUndo.document.pages.first { it.id == testCase.mergedPermanentPageId } as PermanentPage
        assertThat(restoredAnchor.ephemeralPageIds).isEqualTo(canonicalAnchor.ephemeralPageIds)
        assertThat(restoredMerged.ephemeralPageIds).isEqualTo(canonicalMerged.ephemeralPageIds)

        // flowRange 복원 — 모든 EphemeralPage 의 flowRange 가 병합 직전 값 그대로.
        val restoredFlowRangesByPageId = afterUndo.document.pages
            .filterIsInstance<EphemeralPage>()
            .associate { it.id to it.flowRange }
        assertThat(restoredFlowRangesByPageId).isEqualTo(canonicalFlowRangesByPageId)
    }
}
