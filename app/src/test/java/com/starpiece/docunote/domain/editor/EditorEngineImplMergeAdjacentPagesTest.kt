package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.docunote.domain.layout.exception.MergeFailureException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * DOCUNOTE-156 Stage 3 단위 테스트 — EditorEngineImpl 의 §8.5 MergeAdjacentPages 본문.
 *
 * # 검증 영역
 *
 * - **M-1** cursor 가 anchor 안 → 그대로 유지 (paragraphId / charOffset / pageId 보존, D3 = A).
 * - **M-2** cursor 가 merged 안 → anchor.id + paragraphId / charOffset 보존 (D3 = A).
 * - **M-3** cursor 가 다른 PermanentPage 안 → 그대로 (D3 = A).
 * - **M-4** LayoutEngine.merge 호출 인자 검증 (3-tuple 정확성 — AC1).
 * - **M-5** MergeFailureException catch → MergeFailed outcome + Document / cursor / selection
 *   무변동 (UDQ-2 = A).
 * - **M-6** anchorPageId 가 EphemeralPage / 없음 → NoOp outcome.
 * - **M-7** mergedPageId 가 EphemeralPage / 없음 → NoOp outcome.
 * - **M-8** selection 해제 (Selection.collapsed(newCursor) — D3 = A).
 * - **M-9** cursor 가 merged 안의 자식 EphemeralPage → 자동 anchor 추적
 *   (cursor.pageId in merged.ephemeralPageIds).
 *
 * # 테스트 가정
 *
 * - [StubLayoutEngine] 의 merge 시뮬레이션은 anchor.flow.paragraphs ++ merged.flow.paragraphs
 *   결합 + ephemeralPageIds / overlays 결합 + merged 인스턴스 제거의 *형태* 만 시뮬레이션.
 *   paragraph Y 좌표 평행 이동 / cascading reflow 는 시뮬레이션 0 (DOCUNOTE-154 LayoutEngine
 *   통합 테스트 영역).
 *
 * @see EditorEngineImpl
 * @see <a href="/Docs/Specs/editor/docunote-editor-spec-v0.4">Editor spec v0.4 §8.5</a>
 */
class EditorEngineImplMergeAdjacentPagesTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine)
    }

    // =================================================================================
    // M-1 — cursor 가 anchor 안 → 그대로 유지 (paragraphId / charOffset / pageId 보존)
    // =================================================================================

    /**
     * cursor 가 anchor PermanentPage 안에 있을 때 MergeAdjacentPages 실행 시, cursor 의
     * pageId / paragraphId / charOffset 모두 그대로 보존되어야 한다 (D3 = A).
     */
    @Test
    fun `mergeAdjacentPages with cursor in anchor should preserve cursor identity`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument(
            page1ParagraphText = "Anchor",
            page2ParagraphText = "Merged"
        )
        val anchorPermanentPageId = builder.permanentPageIds[0]
        val mergedPermanentPageId = builder.permanentPageIds[1]
        // cursor : anchor 의 paragraph 0 ("Anchor"), charOffset 3.
        val cursor = Cursor(
            pageId = anchorPermanentPageId,
            paragraphId = builder.paragraphIds[0],
            charOffset = 3
        )
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.MergeAdjacentPages(
                anchorPermanentPageId = anchorPermanentPageId,
                mergedPermanentPageId = mergedPermanentPageId
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        // cursor 보존 — pageId / paragraphId / charOffset 모두 그대로.
        assertEquals(anchorPermanentPageId, result.cursor.pageId)
        assertEquals(builder.paragraphIds[0], result.cursor.paragraphId)
        assertEquals(3, result.cursor.charOffset)
    }

    // =================================================================================
    // M-2 — cursor 가 merged 안 → anchor.id 추적 + paragraphId / charOffset 보존 (D3 = A)
    // =================================================================================

    /**
     * cursor 가 merged PermanentPage 안에 있을 때 MergeAdjacentPages 실행 시, cursor 의 pageId
     * 는 anchor.id 로 갱신되며 paragraphId / charOffset 은 보존되어야 한다 (D3 = A —
     * merged 의 paragraphs 가 anchor.flow.paragraphs 끝에 append 되므로 동일 paragraphId 로
     * 자동 추적).
     */
    @Test
    fun `mergeAdjacentPages with cursor in merged should retarget pageId to anchor`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument(
            page1ParagraphText = "Anchor",
            page2ParagraphText = "Merged"
        )
        val anchorPermanentPageId = builder.permanentPageIds[0]
        val mergedPermanentPageId = builder.permanentPageIds[1]
        // cursor : merged 의 paragraph 1 ("Merged"), charOffset 4.
        val cursor = Cursor(
            pageId = mergedPermanentPageId,
            paragraphId = builder.paragraphIds[1],
            charOffset = 4
        )
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.MergeAdjacentPages(
                anchorPermanentPageId = anchorPermanentPageId,
                mergedPermanentPageId = mergedPermanentPageId
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        // cursor — pageId 는 anchor 로 갱신, paragraphId / charOffset 은 보존.
        assertEquals(anchorPermanentPageId, result.cursor.pageId)
        assertEquals(builder.paragraphIds[1], result.cursor.paragraphId)
        assertEquals(4, result.cursor.charOffset)
    }

    // =================================================================================
    // M-3 — cursor 가 다른 PermanentPage 안 → 그대로 (D3 = A)
    // =================================================================================

    /**
     * cursor 가 anchor / merged 둘 다 아닌 다른 PermanentPage 안에 있을 때 MergeAdjacentPages
     * 실행 시, cursor 는 영향 없이 그대로 보존되어야 한다 (D3 = A).
     */
    @Test
    fun `mergeAdjacentPages with cursor in unrelated permanent page should preserve cursor`() {
        // 3 개 PermanentPage Document — anchor / merged / unrelated.
        val anchorPermanentPageId = PageId.generate()
        val mergedPermanentPageId = PageId.generate()
        val unrelatedPermanentPageId = PageId.generate()
        val anchorParagraphId = ParagraphId.generate()
        val mergedParagraphId = ParagraphId.generate()
        val unrelatedParagraphId = ParagraphId.generate()

        val anchorPermanentPage = PermanentPage(
            id = anchorPermanentPageId,
            pageSettings = defaultPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(
                paragraphs = listOf(
                    Paragraph(
                        id = anchorParagraphId,
                        format = ParagraphFormat(),
                        runs = listOf(Run(id = RunId.generate(), text = "Anchor", format = TextFormat()))
                    )
                )
            ),
            ephemeralPageIds = emptyList()
        )
        val mergedPermanentPage = PermanentPage(
            id = mergedPermanentPageId,
            pageSettings = defaultPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(
                paragraphs = listOf(
                    Paragraph(
                        id = mergedParagraphId,
                        format = ParagraphFormat(),
                        runs = listOf(Run(id = RunId.generate(), text = "Merged", format = TextFormat()))
                    )
                )
            ),
            ephemeralPageIds = emptyList()
        )
        val unrelatedPermanentPage = PermanentPage(
            id = unrelatedPermanentPageId,
            pageSettings = defaultPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(
                paragraphs = listOf(
                    Paragraph(
                        id = unrelatedParagraphId,
                        format = ParagraphFormat(),
                        runs = listOf(Run(id = RunId.generate(), text = "Other", format = TextFormat()))
                    )
                )
            ),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(anchorPermanentPage, mergedPermanentPage, unrelatedPermanentPage),
            metadata = null
        )
        // cursor : unrelated 의 paragraph, charOffset 2.
        val cursor = Cursor(
            pageId = unrelatedPermanentPageId,
            paragraphId = unrelatedParagraphId,
            charOffset = 2
        )
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.MergeAdjacentPages(
                anchorPermanentPageId = anchorPermanentPageId,
                mergedPermanentPageId = mergedPermanentPageId
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        // cursor 그대로 — referential equality 까지 보존.
        assertSame(cursor, result.cursor)
        assertEquals(unrelatedPermanentPageId, result.cursor.pageId)
        assertEquals(unrelatedParagraphId, result.cursor.paragraphId)
        assertEquals(2, result.cursor.charOffset)
    }

    // =================================================================================
    // M-4 — LayoutEngine.merge 호출 인자 검증 (3-tuple 정확성 — AC1)
    // =================================================================================

    /**
     * LayoutEngine.merge 호출 시 3-tuple 인자 (document / anchorPermanentPageId /
     * mergedPermanentPageId) 가 모두 정확히 전달되어야 한다.
     */
    @Test
    fun `mergeAdjacentPages should call LayoutEngine merge with all three arguments correctly`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument(
            page1ParagraphText = "Anchor",
            page2ParagraphText = "Merged"
        )
        val anchorPermanentPageId = builder.permanentPageIds[0]
        val mergedPermanentPageId = builder.permanentPageIds[1]
        val cursor = Cursor(
            pageId = anchorPermanentPageId,
            paragraphId = builder.paragraphIds[0],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.MergeAdjacentPages(
                anchorPermanentPageId = anchorPermanentPageId,
                mergedPermanentPageId = mergedPermanentPageId
            )
        )

        assertEquals(1, stubLayoutEngine.mergeCalls.size)
        val mergeCall = stubLayoutEngine.mergeCalls.single()
        // 1. document — 입력 인스턴스 그대로 (paragraph 정렬 없음).
        assertSame(builder.document, mergeCall.document)
        // 2. anchorPermanentPageId — anchor PermanentPage.
        assertEquals(anchorPermanentPageId, mergeCall.anchorPermanentPageId)
        // 3. mergedPermanentPageId — merged PermanentPage.
        assertEquals(mergedPermanentPageId, mergeCall.mergedPermanentPageId)
    }

    // =================================================================================
    // M-5 — MergeFailureException catch → MergeFailed outcome + 무변동 (UDQ-2 = A)
    // =================================================================================

    /**
     * LayoutEngine.merge 호출 시 MergeFailureException 이 throw 되면 EditorEngineImpl 은 이를
     * catch 하여 MergeFailed outcome 으로 반환하고 Document / cursor / selection 은 입력 그대로
     * 보존되어야 한다 (UDQ-2 = A — atomic 보수적 보장).
     */
    @Test
    fun `mergeAdjacentPages should yield MergeFailed outcome on MergeFailureException`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument(
            page1ParagraphText = "Anchor",
            page2ParagraphText = "Merged"
        )
        val anchorPermanentPageId = builder.permanentPageIds[0]
        val mergedPermanentPageId = builder.permanentPageIds[1]
        val cursor = Cursor(
            pageId = anchorPermanentPageId,
            paragraphId = builder.paragraphIds[0],
            charOffset = 1
        )
        val selection = Selection.collapsed(cursor)

        // failure path 시뮬레이션 활성화.
        stubLayoutEngine.shouldFailMerge = true

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.MergeAdjacentPages(
                anchorPermanentPageId = anchorPermanentPageId,
                mergedPermanentPageId = mergedPermanentPageId
            )
        )

        assertTrue(
            "outcome must be MergeFailed (was: ${result.outcome})",
            result.outcome is ExecutionOutcome.MergeFailed
        )
        val mergeFailedOutcome = result.outcome as ExecutionOutcome.MergeFailed
        assertTrue(
            "cause must be MergeFailureException",
            mergeFailedOutcome.cause is MergeFailureException
        )
        // Document / cursor / selection 무변동 (입력 그대로 반환 — UDQ-2 = A).
        assertSame(builder.document, result.document)
        assertSame(cursor, result.cursor)
        assertSame(selection, result.selection)
    }

    // =================================================================================
    // M-6 — anchorPageId 가 EphemeralPage / 없음 → NoOp outcome (D4 = C 단순 안전망)
    // =================================================================================

    /**
     * anchorPermanentPageId 가 Document 안에서 PermanentPage 가 아닌 경우 (EphemeralPage 거나
     * 존재하지 않음), Editor 는 LayoutEngine.merge 를 호출하지 않고 즉시 NoOp outcome 으로
     * 반환해야 한다 (D4 = C 단순 안전망).
     */
    @Test
    fun `mergeAdjacentPages with anchor not permanent page should yield NoOp outcome`() {
        val scenario = EditorEngineFixtures.ephemeralPageScenarioDocument()
        // anchorPermanentPageId = EphemeralPage 의 PageId (PermanentPage 아님).
        val anchorPermanentPageId = scenario.ephemeralPageId
        val mergedPermanentPageId = scenario.parentPermanentPageId
        val cursor = Cursor(
            pageId = scenario.parentPermanentPageId,
            paragraphId = scenario.paragraphIds[0],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.MergeAdjacentPages(
                anchorPermanentPageId = anchorPermanentPageId,
                mergedPermanentPageId = mergedPermanentPageId
            )
        )

        assertTrue(
            "outcome must be NoOp when anchor is not PermanentPage (was: ${result.outcome})",
            result.outcome is ExecutionOutcome.NoOp
        )
        // LayoutEngine.merge 미호출.
        assertEquals(0, stubLayoutEngine.mergeCalls.size)
        // Document / cursor / selection 무변동.
        assertSame(scenario.document, result.document)
        assertSame(cursor, result.cursor)
        assertSame(selection, result.selection)
    }

    // =================================================================================
    // M-7 — mergedPageId 가 EphemeralPage / 없음 → NoOp outcome (D4 = C 단순 안전망)
    // =================================================================================

    /**
     * mergedPermanentPageId 가 Document 안에서 PermanentPage 가 아닌 경우 (EphemeralPage 거나
     * 존재하지 않음), Editor 는 LayoutEngine.merge 를 호출하지 않고 즉시 NoOp outcome 으로
     * 반환해야 한다 (D4 = C 단순 안전망).
     */
    @Test
    fun `mergeAdjacentPages with merged not permanent page should yield NoOp outcome`() {
        val scenario = EditorEngineFixtures.ephemeralPageScenarioDocument()
        // mergedPermanentPageId = EphemeralPage 의 PageId (PermanentPage 아님).
        val anchorPermanentPageId = scenario.parentPermanentPageId
        val mergedPermanentPageId = scenario.ephemeralPageId
        val cursor = Cursor(
            pageId = scenario.parentPermanentPageId,
            paragraphId = scenario.paragraphIds[0],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.MergeAdjacentPages(
                anchorPermanentPageId = anchorPermanentPageId,
                mergedPermanentPageId = mergedPermanentPageId
            )
        )

        assertTrue(
            "outcome must be NoOp when merged is not PermanentPage (was: ${result.outcome})",
            result.outcome is ExecutionOutcome.NoOp
        )
        assertEquals(0, stubLayoutEngine.mergeCalls.size)
        assertSame(scenario.document, result.document)
        assertSame(cursor, result.cursor)
        assertSame(selection, result.selection)
    }

    // =================================================================================
    // M-8 — selection 해제 (Selection.collapsed(newCursor) — D3 = A)
    // =================================================================================

    /**
     * MergeAdjacentPages 성공 후 selection 은 새 cursor 위치로 collapsed 되어야 한다
     * (D3 = A 정합, cross-PermanentPage 차단 — §6.3 / §8.5).
     */
    @Test
    fun `mergeAdjacentPages success should collapse selection to new cursor`() {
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
        // selection 활성 (anchor != focus) — 해제 검증용.
        val selectionAnchor = Cursor(
            pageId = anchorPermanentPageId,
            paragraphId = builder.paragraphIds[0],
            charOffset = 0
        )
        val selection = Selection(anchor = selectionAnchor, focus = cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.MergeAdjacentPages(
                anchorPermanentPageId = anchorPermanentPageId,
                mergedPermanentPageId = mergedPermanentPageId
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        // selection 해제 — collapsed(newCursor).
        assertTrue(
            "Selection must be collapsed after merge (cross-PermanentPage 차단 정합)",
            result.selection.isCollapsed
        )
        assertEquals(result.cursor, result.selection.anchor)
        assertEquals(result.cursor, result.selection.focus)
    }

    // =================================================================================
    // M-9 — cursor 가 merged 안의 자식 EphemeralPage → 자동 anchor 추적
    // =================================================================================

    /**
     * cursor 가 merged PermanentPage 의 자식 EphemeralPage 안에 있을 때
     * (`cursor.pageId in merged.ephemeralPageIds`) MergeAdjacentPages 실행 시, cursor 의
     * pageId 는 anchor.id 로 갱신되어야 한다 (D3 = A — `isCursorWithinPermanent` 가
     * EphemeralPage 자식까지 동일 PermanentPage 의 영역으로 인식).
     */
    @Test
    fun `mergeAdjacentPages with cursor in merged child ephemeral page should retarget to anchor`() {
        // anchor PermanentPage + merged PermanentPage (자식 EphemeralPage 1 개) Document 구성.
        val anchorPermanentPageId = PageId.generate()
        val mergedPermanentPageId = PageId.generate()
        val mergedChildEphemeralPageId = PageId.generate()
        val anchorParagraphId = ParagraphId.generate()
        val mergedParagraphId = ParagraphId.generate()

        val anchorPermanentPage = PermanentPage(
            id = anchorPermanentPageId,
            pageSettings = defaultPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(
                paragraphs = listOf(
                    Paragraph(
                        id = anchorParagraphId,
                        format = ParagraphFormat(),
                        runs = listOf(Run(id = RunId.generate(), text = "Anchor", format = TextFormat()))
                    )
                )
            ),
            ephemeralPageIds = emptyList()
        )
        val mergedPermanentPage = PermanentPage(
            id = mergedPermanentPageId,
            pageSettings = defaultPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(
                paragraphs = listOf(
                    Paragraph(
                        id = mergedParagraphId,
                        format = ParagraphFormat(),
                        runs = listOf(Run(id = RunId.generate(), text = "Merged", format = TextFormat()))
                    )
                )
            ),
            ephemeralPageIds = listOf(mergedChildEphemeralPageId)
        )
        val mergedChildEphemeralPage = EphemeralPage(
            id = mergedChildEphemeralPageId,
            pageSettings = defaultPageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 0, startCharInPara = 0,
                endParaIndex = 1, endCharInPara = 0
            )
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(anchorPermanentPage, mergedPermanentPage, mergedChildEphemeralPage),
            metadata = null
        )
        // cursor : merged 의 자식 EphemeralPage 안 paragraph, charOffset 2.
        val cursor = Cursor(
            pageId = mergedChildEphemeralPageId,
            paragraphId = mergedParagraphId,
            charOffset = 2
        )
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.MergeAdjacentPages(
                anchorPermanentPageId = anchorPermanentPageId,
                mergedPermanentPageId = mergedPermanentPageId
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        // cursor — pageId 는 anchor 로 갱신, paragraphId / charOffset 은 보존.
        assertEquals(anchorPermanentPageId, result.cursor.pageId)
        assertEquals(mergedParagraphId, result.cursor.paragraphId)
        assertEquals(2, result.cursor.charOffset)
        // LayoutEngine.merge 호출됨.
        assertEquals(1, stubLayoutEngine.mergeCalls.size)
        // merge call 의 인자 검증 (cursor 가 자식 EphemeralPage 라도 anchor / merged 인자는
        // 그대로 전달).
        val mergeCall = stubLayoutEngine.mergeCalls.single()
        assertEquals(anchorPermanentPageId, mergeCall.anchorPermanentPageId)
        assertEquals(mergedPermanentPageId, mergeCall.mergedPermanentPageId)
        assertNotNull(mergeCall.document)
    }

    // =================================================================================
    // 헬퍼 — PageSettings default (fixture 의 [EditorEngineFixtures.defaultPageSettings] 와 동일)
    // =================================================================================

    private fun defaultPageSettings(): PageSettings = PageSettings()
}
