package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.docunote.domain.layout.exception.SplitFailureException
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 단위 테스트 — EditorEngineImpl 의 §8.4 SplitPageAtCursor 본문.
 *
 * # 검증 영역
 *
 * - **S-1** paragraph 끝 cursor (`charOffset == paragraphLength`) → splitParaIndex = paraIndex + 1.
 * - **S-2** paragraph 시작 cursor (`charOffset == 0`) → splitParaIndex = paraIndex.
 * - **S-3** paragraph 중간 cursor → splitParagraphAtCharOffset 선행 + splitParaIndex 보정.
 * - **S-4** EphemeralPage cursor → anchor(paragraph 소유 PermanentPage) 재해석 (D1=B / ADR-0031).
 * - **S-5** Trivial head split (paraIndex 0 + charOffset 0) → NoOp outcome.
 * - **S-6** Trivial tail split (paraIndex == size - 1 + charOffset == length) → NoOp outcome.
 * - **S-7** LayoutEngine.split 호출 인자 검증 (5-tuple 정확성 — AC1).
 * - **S-8** SplitFailureException catch → SplitFailed outcome + Document / cursor / selection 무변동

 * - **S-9** 분할 후 cursor → newPermanentPage 첫 paragraph charOffset 0 + selection 해제 (D2 = A).
 * - **S-10** splitOriginPageId 는 `resolveCaretPosition` 권위 산출값 — `cursor.pageId` 를 그대로
 *   전달하지 않는다 (stub 축 판별 leg, ADR-0031).
 *
 * # 테스트 가정
 *
 * - [StubLayoutEngine] 의 split 시뮬레이션은 paragraph 분배 + 새 PermanentPage 삽입의 *형태*
 *   만 시뮬레이션. overlay 분배 / 자식 Ephemeral 분배 / cascading reflow 는 시뮬레이션 0
 * (LayoutEngine 통합 테스트 영역).
 *
 * @see EditorEngineImpl
 * @see <a href="/Docs/Specs/editor/docunote-editor-spec">Editor Spec §8.4</a>
 */
class EditorEngineImplSplitPageTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine)
    }

    // =================================================================================
    // S-1 — paragraph 끝 cursor → splitParaIndex = paraIndex + 1
    // =================================================================================

    /**
     * paragraph 끝 cursor (`charOffset == paragraphLength`) 에서 SplitPageAtCursor 실행 시,
     * paragraph 자체 split 은 발생하지 않으며 LayoutEngine.split 의 splitParaIndex 인자는
     * `cursorParaIndexInAnchor + 1` 이어야 한다.
     */
    @Test
    fun `splitPageAtCursor at paragraph end should pass splitParaIndex paraIndex plus 1`() {
        // 단일 PermanentPage + paragraph 3 개 (Trivial 차단 회피 — middle paragraph cursor).
        val builder = EditorEngineFixtures.singlePagePhraseDocument(
            listOf("Alpha", "Beta", "Gamma")
        )
        // cursor : paragraph index 1 ("Beta"), charOffset 4 (== "Beta".length).
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 1, charOffset = 4)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.SplitPageAtCursor
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        // LayoutEngine.split 호출 1 회 + splitParaIndex == 1 + 1 == 2.
        assertEquals(1, stubLayoutEngine.splitCalls.size)
        val splitCall = stubLayoutEngine.splitCalls.single()
        assertEquals(2, splitCall.splitParaIndex)
        // paragraph 자체 split 미발생 — anchor.flow.paragraphs.size 는 입력과 동일 (3).
        // (StubLayoutEngine 호출 시 document 인자에서 검증)
        val anchorAtSplit = splitCall.document.pages
            .filterIsInstance<PermanentPage>()
            .first { it.id == splitCall.permanentPageId }
        assertEquals(3, anchorAtSplit.flow.paragraphs.size)
    }

    // =================================================================================
    // S-2 — paragraph 시작 cursor → splitParaIndex = paraIndex
    // =================================================================================

    /**
     * paragraph 시작 cursor (`charOffset == 0`) 에서 SplitPageAtCursor 실행 시, paragraph 자체
     * split 은 발생하지 않으며 LayoutEngine.split 의 splitParaIndex 인자는
     * `cursorParaIndexInAnchor` 이어야 한다.
     */
    @Test
    fun `splitPageAtCursor at paragraph start should pass splitParaIndex equals paraIndex`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(
            listOf("Alpha", "Beta", "Gamma")
        )
        // cursor : paragraph index 1 ("Beta"), charOffset 0.
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 1, charOffset = 0)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.SplitPageAtCursor
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(1, stubLayoutEngine.splitCalls.size)
        val splitCall = stubLayoutEngine.splitCalls.single()
        // splitParaIndex == 1 (paragraph index 그대로).
        assertEquals(1, splitCall.splitParaIndex)
        // paragraph 자체 split 미발생 — anchor.flow.paragraphs.size 는 입력과 동일 (3).
        val anchorAtSplit = splitCall.document.pages
            .filterIsInstance<PermanentPage>()
            .first { it.id == splitCall.permanentPageId }
        assertEquals(3, anchorAtSplit.flow.paragraphs.size)
    }

    // =================================================================================
    // S-3 — paragraph 중간 cursor → splitParagraphAtCharOffset 선행 + splitParaIndex 보정
    // =================================================================================

    /**
     * paragraph 중간 cursor (`0 < charOffset < paragraphLength`) 에서 SplitPageAtCursor 실행 시,
     * paragraph 자체 split (helper 재사용) 이 선행되어야 한다 — anchor 의
     * flow.paragraphs 가 입력보다 1 개 증가하며 leftPart 는 원본 ParagraphId 승계, rightPart 는
     * 신규 ParagraphId. splitParaIndex 는 `cursorParaIndexInAnchor + 1` (rightPart 위치).
     */
    @Test
    fun `splitPageAtCursor at paragraph middle should split paragraph first`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(
            listOf("Alpha", "Beta", "Gamma")
        )
        val originalMiddleParagraphId = builder.paragraphIds[1]
        // cursor : paragraph index 1 ("Beta"), charOffset 2 (Run 중간).
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 1, charOffset = 2)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.SplitPageAtCursor
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(1, stubLayoutEngine.splitCalls.size)
        val splitCall = stubLayoutEngine.splitCalls.single()

        // splitParaIndex == 1 + 1 == 2 (paragraph 자체 split 후 rightPart 위치).
        assertEquals(2, splitCall.splitParaIndex)

        // alignedDocument 의 anchor.flow.paragraphs.size 는 4 (paragraph 1 개 증가).
        val anchorAtSplit = splitCall.document.pages
            .filterIsInstance<PermanentPage>()
            .first { it.id == splitCall.permanentPageId }
        assertEquals(4, anchorAtSplit.flow.paragraphs.size)

        // leftPart 는 원본 ParagraphId 승계 ("Be").
        val leftPart = anchorAtSplit.flow.paragraphs[1]
        assertEquals(originalMiddleParagraphId, leftPart.id)
        assertEquals("Be", leftPart.runs.joinToString("") { it.text })

        // rightPart 는 신규 ParagraphId ("ta").
        val rightPart = anchorAtSplit.flow.paragraphs[2]
        assertNotEquals(originalMiddleParagraphId, rightPart.id)
        assertEquals("ta", rightPart.runs.joinToString("") { it.text })

        // ParagraphFormat 보존.
        assertEquals(leftPart.format, rightPart.format)
    }

    // =================================================================================
    // S-4 — EphemeralPage cursor → anchor(paragraph 소유 PermanentPage) 재해석 (D1=B / ADR-0031)
    // =================================================================================

    /**
     * cursor.pageId 가 EphemeralPage 인 경우, executeSplitPageAtCursor 는 anchor(paragraph 소유
     * PermanentPage)를 `Document.findOwningPermanentPage` 로 재해석하여 LayoutEngine.split 의
     * permanentPageId 인자가 부모 PermanentPage 의 PageId 가 되어야 한다. splitOriginPageId 는
     * `resolveCaretPosition` 권위 산출값이어야 한다 — 본 leg 는 stub 이 그 산출값을 자식
     * EphemeralPage 로 각인해 "권위 재해석이 자식 페이지를 지목한다" 는 의도를 검증한다.
     *
     * 본 leg 의 fixture 는 `cursor.pageId` 와 `stubCaretPosition.pageId` 를 둘 다 자식
     * EphemeralPage 로 두므로, `splitOriginPageId` 가 실제로 어느 소스에서 왔는지
     * (`cursor.pageId` 그대로 전달 vs `resolveCaretPosition` 권위 산출)는 이 leg 만으로
     * 판별하지 못한다 — 그 판별은 두 값이 갈리는 fixture 를 쓰는 S-10 전담이다.
     */
    @Test
    fun `splitPageAtCursor with EphemeralPage cursor should resolve to parent PermanentPage`() {
        val scenario = EditorEngineFixtures.ephemeralPageScenarioDocument()
        // cursor : ephemeralPageId 안 paragraph 1 ("World"), charOffset 0.
        // EphemeralPage 의 flowRange 는 paragraph index 1 만 viewport — paragraph index 1 의
        // ParagraphId 는 paragraphIds[1].
        val cursor = Cursor(
            pageId = scenario.ephemeralPageId,
            paragraphId = scenario.paragraphIds[1],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)
        // resolveCaretPosition 권위 산출 — 실제 표시 페이지는 자식 EphemeralPage 라는 각인.
        stubLayoutEngine.stubCaretPosition = CaretPosition(
            pageId = scenario.ephemeralPageId,
            rect = RectEMU(left = 0L, top = 0L, right = 1_000L, bottom = 1_000L),
            baselineOffsetEmu = 800L
        )

        val result = engine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.SplitPageAtCursor
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(1, stubLayoutEngine.splitCalls.size)
        val splitCall = stubLayoutEngine.splitCalls.single()
        // permanentPageId 는 부모 PermanentPage — paragraph 소유권 재해석 (D1=B 정합).
        assertEquals(scenario.parentPermanentPageId, splitCall.permanentPageId)
        // splitOriginPageId 는 resolveCaretPosition 권위 산출값(자식 EphemeralPage) 이어야 한다.
        assertEquals(scenario.ephemeralPageId, splitCall.splitOriginPageId)
        // splitParaIndex == 1 (paragraph index 그대로 — paragraph 시작 cursor).
        assertEquals(1, splitCall.splitParaIndex)
    }

    // =================================================================================
    // S-5 — Trivial head split (paraIndex 0 + charOffset 0) → NoOp outcome
    // =================================================================================

    /**
     * cursor 가 anchor PermanentPage 의 첫 paragraph 의 charOffset 0 인 경우, splitParaIndex 는
     * 0 으로 산출되며 trivial split (head — 빈 전반부) 이 차단되어 NoOp outcome 으로 즉시 반환.
     * Document / cursor / selection 모두 입력과 동일 인스턴스 반환.
     */
    @Test
    fun `splitPageAtCursor at head trivial split should yield NoOp outcome`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(
            listOf("Alpha", "Beta", "Gamma")
        )
        // cursor : paragraph index 0 ("Alpha"), charOffset 0 — trivial head split.
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.SplitPageAtCursor
        )

        assertTrue(
            "outcome must be NoOp for trivial head split (was: ${result.outcome})",
            result.outcome is ExecutionOutcome.NoOp
        )
        // LayoutEngine.split 미호출.
        assertEquals(0, stubLayoutEngine.splitCalls.size)
        // Document / cursor / selection 무변동 (입력 그대로 반환).
        assertSame(builder.document, result.document)
        assertSame(cursor, result.cursor)
        assertSame(selection, result.selection)
    }

    // =================================================================================
    // S-6 — Trivial tail split (paraIndex == size - 1 + charOffset == length) → NoOp outcome
    // =================================================================================

    /**
     * cursor 가 anchor PermanentPage 의 마지막 paragraph 의 charOffset == paragraphLength 인
     * 경우, splitParaIndex 는 `size` 로 산출되며 trivial split (tail — 빈 후반부) 이 차단되어
     * NoOp outcome 으로 즉시 반환. Document / cursor / selection 모두 입력과 동일 인스턴스 반환.
     */
    @Test
    fun `splitPageAtCursor at tail trivial split should yield NoOp outcome`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(
            listOf("Alpha", "Beta", "Gamma")
        )
        // cursor : paragraph index 2 ("Gamma"), charOffset 5 (== "Gamma".length) — trivial tail.
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 2, charOffset = 5)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.SplitPageAtCursor
        )

        assertTrue(
            "outcome must be NoOp for trivial tail split (was: ${result.outcome})",
            result.outcome is ExecutionOutcome.NoOp
        )
        assertEquals(0, stubLayoutEngine.splitCalls.size)
        assertSame(builder.document, result.document)
        assertSame(cursor, result.cursor)
        assertSame(selection, result.selection)
    }

    // =================================================================================
    // S-7 — LayoutEngine.split 호출 인자 검증 (5-tuple 정확성 — AC1)
    // =================================================================================

    /**
     * LayoutEngine.split 호출 시 5-tuple 인자 (permanentPageId / splitParaIndex /
     * splitOriginPageId / cursorCharOffset) 가 모두 정확히 전달되어야 한다.
     */
    @Test
    fun `splitPageAtCursor should call LayoutEngine split with all five arguments correctly`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(
            listOf("Alpha", "Beta", "Gamma")
        )
        val anchorPageId = builder.permanentPageIds[0]
        // cursor : paragraph index 1 ("Beta"), charOffset 4 (== length, paragraph 끝).
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 1, charOffset = 4)
        val selection = Selection.collapsed(cursor)

        engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.SplitPageAtCursor
        )

        assertEquals(1, stubLayoutEngine.splitCalls.size)
        val splitCall = stubLayoutEngine.splitCalls.single()
        // 1. permanentPageId — anchor PermanentPage.
        assertEquals(anchorPageId, splitCall.permanentPageId)
        // 2. splitParaIndex — paragraph 끝 cursor 이므로 cursorParaIndexInAnchor + 1.
        assertEquals(2, splitCall.splitParaIndex)
        // 3. splitOriginPageId — resolveCaretPosition 권위 산출값 (stub 의 stubCaretPosition
        //    기본값이 null 이므로 방침 ⓒ 폴백 = anchor.id, ADR-0031). cursor.pageId 를
        //    passthrough 하는 계약이 아니다 — 판별은 S-10 이 담당한다.
        assertEquals(anchorPageId, splitCall.splitOriginPageId)
        // 4. cursorCharOffset — 경계 분할 정규형 인코딩(방침 ⓚ, ADR-0033): 문단 끝 anchor-origin
        //    은 cursor.charOffset(=4) 대신 0 을 전달한다.
        assertEquals(0, splitCall.cursorCharOffset)
        // 5. document — 정렬된 alignedDocument (paragraph 끝이므로 입력 그대로 통과).
        assertNotNull(splitCall.document)
    }

    // =================================================================================
    // S-8 — SplitFailureException catch → SplitFailed outcome + 무변동
    // =================================================================================

    /**
     * LayoutEngine.split 호출 시 SplitFailureException 이 throw 되면 EditorEngineImpl 은 이를
     * catch 하여 SplitFailed outcome 으로 반환하고 Document / cursor / selection 은 입력 그대로
     * 보존되어야 한다 (atomic 보수적 보장).
     */
    @Test
    fun `splitPageAtCursor should yield SplitFailed outcome on SplitFailureException`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(
            listOf("Alpha", "Beta", "Gamma")
        )
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 1, charOffset = 4)
        val selection = Selection.collapsed(cursor)

        // failure path 시뮬레이션 활성화.
        stubLayoutEngine.shouldFailSplit = true

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.SplitPageAtCursor
        )

        assertTrue(
            "outcome must be SplitFailed (was: ${result.outcome})",
            result.outcome is ExecutionOutcome.SplitFailed
        )
        val splitFailedOutcome = result.outcome as ExecutionOutcome.SplitFailed
        assertTrue(
            "cause must be SplitFailureException",
            splitFailedOutcome.cause is SplitFailureException
        )
        // Document / cursor / selection 무변동 (입력 그대로 반환).
        assertSame(builder.document, result.document)
        assertSame(cursor, result.cursor)
        assertSame(selection, result.selection)
    }

    // =================================================================================
    // S-9 — 분할 후 cursor → newPermanentPage 첫 paragraph charOffset 0 + selection 해제 (D2 = A)
    // =================================================================================

    /**
     * 분할 성공 후 cursor 는 새 PermanentPage P' 의 첫 paragraph 의 charOffset 0 으로 이동하며
     * (D2 = A 정합), selection 은 cursor 위치로 collapsed (cross-PermanentPage 차단 정합 —
     * §6.3 / §8.4.3).
     */
    @Test
    fun `splitPageAtCursor success should move cursor to new PermanentPage first paragraph charOffset 0`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(
            listOf("Alpha", "Beta", "Gamma")
        )
        val anchorPageId = builder.permanentPageIds[0]
        // cursor : paragraph index 1 ("Beta"), charOffset 4 (== length, paragraph 끝).
        // splitParaIndex == 2 → anchor 에는 ["Alpha", "Beta"] 잔존, 새 P' 에는 ["Gamma"] 이동.
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 1, charOffset = 4)
        // selection 은 활성 (anchor != focus) 으로 설정 — 해제 검증용.
        val anchorCursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection = Selection(anchor = anchorCursor, focus = cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.SplitPageAtCursor
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        // 분할 결과 — Document.pages.size 는 1 → 2 (anchor + 새 P').
        assertEquals(2, result.document.pages.size)
        val anchorAfter = result.document.pages[0] as PermanentPage
        val newPermanentPage = result.document.pages[1] as PermanentPage
        // anchor PageId 보존 (I-FP3).
        assertEquals(anchorPageId, anchorAfter.id)
        // 새 P' 의 PageId 는 anchor 와 다름 (PageId.generate 신규).
        assertNotEquals(anchorPageId, newPermanentPage.id)

        // cursor — 새 P' 의 첫 paragraph 의 charOffset 0 (D2 = A).
        val firstParagraphInNewPermanent = newPermanentPage.flow.paragraphs.first()
        assertEquals(newPermanentPage.id, result.cursor.pageId)
        assertEquals(firstParagraphInNewPermanent.id, result.cursor.paragraphId)
        assertEquals(0, result.cursor.charOffset)

        // selection 해제 — Selection.collapsed(newCursor) (cross-PermanentPage 차단 정합).
        assertTrue(
            "Selection must be collapsed after split (cross-PermanentPage 차단 정합)",
            result.selection.isCollapsed
        )
        assertEquals(result.cursor, result.selection.anchor)
        assertEquals(result.cursor, result.selection.focus)
    }

    // =================================================================================
    // S-10 — stub 축 판별: splitOriginPageId 는 resolveCaretPosition 권위 산출값이어야
    //        하며 cursor.pageId 를 그대로 전달해서는 안 된다.
    // =================================================================================

    /**
     * cursor.pageId 는 parent PermanentPage 를 가리키지만, [StubLayoutEngine.stubCaretPosition]
     * 은 그 paragraph 의 실제 표시 페이지가 자식 EphemeralPage 임을 다른 리터럴로 각인한다.
     * `LayoutEngine.split` 의 splitOriginPageId 인자는 그 권위 산출값(자식 EphemeralPage id)
     * 이어야 하며, cursor.pageId(parent) 를 그대로 전달해서는 안 된다.
     */
    @Test
    fun `splitPageAtCursor S-10 splitOriginPageId must come from resolveCaretPosition authority not cursor pageId`() {
        val scenario = EditorEngineFixtures.ephemeralPageScenarioDocument()
        // cursor.pageId 는 parent PermanentPage — 실제 표시 페이지(자식)와 다른 리터럴이어야
        //   판별력이 성립한다.
        val cursor = Cursor(
            pageId = scenario.parentPermanentPageId,
            paragraphId = scenario.paragraphIds[1],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)
        // 권위 산출 — 실제 표시 페이지는 자식 EphemeralPage 라는 시뮬레이션.
        stubLayoutEngine.stubCaretPosition = CaretPosition(
            pageId = scenario.ephemeralPageId,
            rect = RectEMU(left = 0L, top = 0L, right = 1_000L, bottom = 1_000L),
            baselineOffsetEmu = 800L
        )

        engine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.SplitPageAtCursor
        )

        assertEquals(1, stubLayoutEngine.splitCalls.size)
        val splitCall = stubLayoutEngine.splitCalls.single()
        assertEquals(
            "permanentPageId 는 paragraph 소유 PermanentPage(anchor) 여야 한다",
            scenario.parentPermanentPageId, splitCall.permanentPageId
        )
        assertEquals(
            "splitOriginPageId 는 resolveCaretPosition 권위 산출값(자식 EphemeralPage) 이어야 " +
                "한다 — cursor.pageId(parent) 를 그대로 신뢰하지 않는다",
            scenario.ephemeralPageId, splitCall.splitOriginPageId
        )
        assertNotEquals(scenario.parentPermanentPageId, splitCall.splitOriginPageId)
    }
}
