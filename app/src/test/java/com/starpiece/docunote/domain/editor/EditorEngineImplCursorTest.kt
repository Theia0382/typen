package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.SelectionFragment
import com.starpiece.docunote.domain.layout.model.TextHitResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 단위 테스트 — EditorEngineImpl 의 §6 cursor / selection 위치 보존
 * + §11.1 MoveCursor / ExtendSelection + §3.3 / §10 / §11 query 메서드 위임.
 *
 * # 검증 영역 (AC4 핵심 — identifier-based lookup)
 *
 * - **queryCaretScreenPosition** — [com.starpiece.docunote.domain.layout.LayoutEngine.resolveCaretPosition]
 *   호출 (paragraphId / charOffset 전달) — AC4 핵심.
 * - **querySelectionBounds** — collapsed 시 emptyList / non-collapsed 시 LayoutEngine.resolveSelectionBounds
 *   호출 (정렬된 start / end 전달).
 * - **resolveCursorAtPoint** — LayoutEngine.hitTestText 호출 + null 처리 + Cursor 매핑.
 * - **MoveCursor** — Coordinate / Direction (Character Left / Right / DocumentStart / DocumentEnd
 *   / ParagraphStart / ParagraphEnd) 단위 이동.
 * - **ExtendSelection** — anchor 보존 / focus 이동 / cross-PermanentPage clamp (§6.3).
 *
 * # AC4 핵심 — identifier-based lookup
 *
 * Editor 의 query 메서드는 모두 [com.starpiece.docunote.domain.editor.Cursor.paragraphId] /
 * [com.starpiece.docunote.domain.editor.Cursor.charOffset] 를 SSoT 식별자로 LayoutEngine 에
 * 위임합니다. [Cursor] 는 페이지 정체를 보유하지 않으며, query 결과 [CaretPosition.pageId] 가
 * 표시 페이지의 유일 권위입니다 (ADR-0031, ADR-0037).
 */
class EditorEngineImplCursorTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine)
    }

    // =================================================================================
    // queryCaretScreenPosition — AC4 핵심 (identifier-based lookup)
    // =================================================================================

    /**
     * AC4 핵심 — queryCaretScreenPosition 은 LayoutEngine.resolveCaretPosition 에 정확히
     * (paragraphId, charOffset) 를 전달해야 합니다 (PageId 는 query 결과의 권위 응답).
     */
    @Test
    fun `queryCaretScreenPosition delegates to LayoutEngine resolveCaretPosition with paragraphId and charOffset`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 3)
        val expectedCaretPosition = CaretPosition(
            pageId = builder.permanentPageIds.first(),
            rect = RectEMU(left = 100, top = 200, right = 110, bottom = 220),
            baselineOffsetEmu = 18
        )
        stubLayoutEngine.stubCaretPosition = expectedCaretPosition

        val result = engine.queryCaretScreenPosition(builder.document, cursor)

        assertEquals(expectedCaretPosition, result)
        assertEquals(1, stubLayoutEngine.resolveCaretPositionCalls.size)
        val recordedCall = stubLayoutEngine.resolveCaretPositionCalls.first()
        assertEquals(builder.paragraphIds[0], recordedCall.paragraphId)
        assertEquals(3, recordedCall.charOffset)
    }

    /**
     * paragraph 가 Document 에서 제거된 시뮬레이션 (stub 이 null 반환) → null 반환.
     */
    @Test
    fun `queryCaretScreenPosition returns null when LayoutEngine cannot resolve paragraph`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        stubLayoutEngine.stubCaretPosition = null

        val result = engine.queryCaretScreenPosition(builder.document, cursor)

        assertNull(result)
        assertEquals(1, stubLayoutEngine.resolveCaretPositionCalls.size)
    }

    // =================================================================================
    // querySelectionBounds — AC4 핵심
    // =================================================================================

    /**
     * collapsed selection — emptyList 반환, LayoutEngine 호출 0.
     */
    @Test
    fun `querySelectionBounds returns empty list when selection is collapsed`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 2)
        val selection = Selection.collapsed(cursor)

        val result = engine.querySelectionBounds(builder.document, selection)

        assertTrue("Result must be empty list for collapsed selection", result.isEmpty())
        assertEquals(0, stubLayoutEngine.resolveSelectionBoundsCalls.size)
    }

    /**
     * AC4 핵심 — querySelectionBounds 은 LayoutEngine.resolveSelectionBounds 에 정렬된 start /
     * end 의 (paragraphId, charOffset) pair 를 전달.
     */
    @Test
    fun `querySelectionBounds delegates to LayoutEngine resolveSelectionBounds with ordered start and end`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("Hello", "World"))
        val anchor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 2)
        val focus = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 1, charOffset = 4)
        val selection = Selection(anchor = anchor, focus = focus)
        val expectedFragment = SelectionFragment(
            pageId = builder.permanentPageIds.first(),
            rects = listOf(RectEMU(left = 100, top = 200, right = 300, bottom = 220))
        )
        stubLayoutEngine.stubSelectionBounds = listOf(expectedFragment)

        val result = engine.querySelectionBounds(builder.document, selection)

        assertEquals(1, result.size)
        assertEquals(expectedFragment, result.first())
        assertEquals(1, stubLayoutEngine.resolveSelectionBoundsCalls.size)
        val recordedCall = stubLayoutEngine.resolveSelectionBoundsCalls.first()
        assertEquals(builder.paragraphIds[0], recordedCall.startParagraphId)
        assertEquals(2, recordedCall.startCharOffset)
        assertEquals(builder.paragraphIds[1], recordedCall.endParagraphId)
        assertEquals(4, recordedCall.endCharOffset)
    }

    /**
     * anchor / focus 가 역방향 (focus < anchor) 일 때 — orderSelectionByDocumentPosition 이
     * 정렬하여 LayoutEngine 에는 (start, end) 순서로 전달되어야 함.
     */
    @Test
    fun `querySelectionBounds passes ordered start and end when anchor follows focus`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("Hello", "World"))
        // anchor 는 paragraph 1 의 끝 (뒤), focus 는 paragraph 0 의 시작 (앞).
        val anchor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 1, charOffset = 5)
        val focus = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection = Selection(anchor = anchor, focus = focus)
        stubLayoutEngine.stubSelectionBounds = emptyList()

        engine.querySelectionBounds(builder.document, selection)

        val recordedCall = stubLayoutEngine.resolveSelectionBoundsCalls.first()
        // start 는 paragraph 0 의 charOffset == 0 (앞), end 는 paragraph 1 의 charOffset == 5 (뒤).
        assertEquals(builder.paragraphIds[0], recordedCall.startParagraphId)
        assertEquals(0, recordedCall.startCharOffset)
        assertEquals(builder.paragraphIds[1], recordedCall.endParagraphId)
        assertEquals(5, recordedCall.endCharOffset)
    }

    // =================================================================================
    // resolveCursorAtPoint — AC4 핵심
    // =================================================================================

    /**
     * AC4 핵심 — resolveCursorAtPoint 은 LayoutEngine.hitTestText 결과의 paragraphId / charOffset
     * 를 SSoT 로 사용하여 Cursor 를 생성. PageId 는 입력 인자로부터 보존.
     */
    @Test
    fun `resolveCursorAtPoint delegates to LayoutEngine hitTestText and maps to Cursor`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val targetPageId = builder.permanentPageIds.first()
        val targetParagraphId = builder.paragraphIds.first()
        val pointPageLocal = PointEMU(x = 250, y = 100)
        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = targetParagraphId,
            paragraphIndex = 0,
            lineIndex = 0,
            segmentIndex = 0,
            charOffset = 6
        )

        val resolvedCursor = engine.resolveCursorAtPoint(
            document = builder.document,
            pageId = targetPageId,
            pointPageLocal = pointPageLocal
        )

        assertNotNull(resolvedCursor)
        // paragraphId 단언이 fixture 상 소유 페이지(targetPageId 1 개뿐)를 유일 확정하므로
        // pageId 에코 단언은 중복 — Cursor 는 페이지 정체를 보유하지 않는다(ADR-0037).
        assertEquals(targetParagraphId, resolvedCursor!!.paragraphId)
        assertEquals(6, resolvedCursor.charOffset)
        assertEquals(1, stubLayoutEngine.hitTestTextCalls.size)
        val recordedCall = stubLayoutEngine.hitTestTextCalls.first()
        assertEquals(targetPageId, recordedCall.pageId)
        assertEquals(pointPageLocal, recordedCall.pointPageLocal)
    }

    /**
     * hit test 가 빈 영역 클릭 시뮬레이션 (null 반환) → resolveCursorAtPoint 도 null.
     */
    @Test
    fun `resolveCursorAtPoint returns null when LayoutEngine hitTestText returns null`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val targetPageId = builder.permanentPageIds.first()
        stubLayoutEngine.stubTextHitResult = null

        val resolvedCursor = engine.resolveCursorAtPoint(
            document = builder.document,
            pageId = targetPageId,
            pointPageLocal = PointEMU(x = 9999, y = 9999)
        )

        assertNull(resolvedCursor)
        assertEquals(1, stubLayoutEngine.hitTestTextCalls.size)
    }

    // =================================================================================
    // MoveCursor — Coordinate / Direction (Character / DocumentStart / DocumentEnd / ParagraphStart / ParagraphEnd)
    // =================================================================================

    /**
     * MoveCursor (Coordinate) — resolveCursorAtPoint 위임 + selection collapse.
     */
    @Test
    fun `moveCursor with Coordinate target delegates to hitTestText and collapses selection`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val originalCursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val originalSelection = Selection.collapsed(originalCursor)
        val targetPageId = builder.permanentPageIds.first()
        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = builder.paragraphIds.first(),
            paragraphIndex = 0,
            lineIndex = 0,
            segmentIndex = 0,
            charOffset = 4
        )

        val result = engine.execute(
            document = builder.document,
            cursor = originalCursor,
            selection = originalSelection,
            command = EditorCommand.MoveCursor(
                target = CursorTarget.Coordinate(
                    pageId = targetPageId,
                    pointPageLocal = PointEMU(x = 200, y = 100)
                )
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(4, result.cursor.charOffset)
        // paragraphId 단언이 fixture 상 소유 페이지(단일 paragraph 문서)를 유일 확정하므로
        // pageId 에코 단언은 중복 — Cursor 는 페이지 정체를 보유하지 않는다(ADR-0037).
        assertEquals(builder.paragraphIds.first(), result.cursor.paragraphId)
        assertTrue("Selection must be collapsed after MoveCursor", result.selection.isCollapsed)
        // Document 무변동 — referential identity 보존.
        assertSame(builder.document, result.document)
    }

    /**
     * MoveCursor (Direction Left + Character) — paragraph 안 charOffset 1 감소.
     */
    @Test
    fun `moveCursor with Direction Left Character decrements charOffset within paragraph`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 3)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.MoveCursor(
                target = CursorTarget.Direction(
                    direction = MoveDirection.Left,
                    granularity = MoveGranularity.Character
                )
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(2, result.cursor.charOffset)
        assertEquals(builder.paragraphIds[0], result.cursor.paragraphId)
    }

    /**
     * MoveCursor (Direction Right + Character) — paragraph 끝에서 다음 paragraph 시작으로 이동.
     */
    @Test
    fun `moveCursor with Direction Right Character moves to next paragraph at end of current`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("Hello", "World"))
        // cursor 는 paragraph 0 의 끝 (charOffset == 5).
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.MoveCursor(
                target = CursorTarget.Direction(
                    direction = MoveDirection.Right,
                    granularity = MoveGranularity.Character
                )
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(builder.paragraphIds[1], result.cursor.paragraphId)
        assertEquals(0, result.cursor.charOffset)
    }

    /**
     * MoveCursor (DocumentStart) — 첫 PermanentPage 의 첫 paragraph 의 charOffset == 0.
     */
    @Test
    fun `moveCursor with DocumentStart moves to first PermanentPage first paragraph`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument("Page1", "Page2")
        // cursor 는 page2 의 paragraph 의 끝.
        val cursor = Cursor(
            paragraphId = builder.paragraphIds[1],
            charOffset = 5
        )
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.MoveCursor(
                target = CursorTarget.Direction(
                    direction = MoveDirection.DocumentStart,
                    granularity = MoveGranularity.Character
                )
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        // paragraphId 단언이 fixture 상 소유 페이지(page1, builder.permanentPageIds[0])를
        // 유일 확정하므로 pageId 에코 단언은 중복 — Cursor 는 페이지 정체를 보유하지
        // 않는다(ADR-0037).
        assertEquals(builder.paragraphIds[0], result.cursor.paragraphId)
        assertEquals(0, result.cursor.charOffset)
    }

    /**
     * MoveCursor (DocumentEnd) — 마지막 PermanentPage 의 마지막 paragraph 의 charOffset == paragraphLength.
     */
    @Test
    fun `moveCursor with DocumentEnd moves to last PermanentPage last paragraph end`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument("Page1", "Page2")
        val cursor = Cursor(
            paragraphId = builder.paragraphIds[0],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.MoveCursor(
                target = CursorTarget.Direction(
                    direction = MoveDirection.DocumentEnd,
                    granularity = MoveGranularity.Character
                )
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        // paragraphId 단언이 fixture 상 소유 페이지(page2, builder.permanentPageIds[1])를
        // 유일 확정하므로 pageId 에코 단언은 중복 — Cursor 는 페이지 정체를 보유하지
        // 않는다(ADR-0037).
        assertEquals(builder.paragraphIds[1], result.cursor.paragraphId)
        assertEquals(5, result.cursor.charOffset)  // "Page2".length
    }

    /**
     * MoveCursor (ParagraphStart) — 현재 paragraph 의 charOffset == 0.
     */
    @Test
    fun `moveCursor with ParagraphStart moves to start of current paragraph`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 7)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.MoveCursor(
                target = CursorTarget.Direction(
                    direction = MoveDirection.ParagraphStart,
                    granularity = MoveGranularity.Character
                )
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(builder.paragraphIds[0], result.cursor.paragraphId)
        assertEquals(0, result.cursor.charOffset)
    }

    /**
     * MoveCursor (ParagraphEnd) — 현재 paragraph 의 charOffset == paragraphLength.
     */
    @Test
    fun `moveCursor with ParagraphEnd moves to end of current paragraph`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 3)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.MoveCursor(
                target = CursorTarget.Direction(
                    direction = MoveDirection.ParagraphEnd,
                    granularity = MoveGranularity.Character
                )
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(builder.paragraphIds[0], result.cursor.paragraphId)
        assertEquals(11, result.cursor.charOffset)  // "Hello World".length
    }

    /**
     * MoveCursor (Direction Up) — [StubLayoutEngine.locateVisualLine] 이 시각 라인을 해상하지
     * 못하면(null 고정 반환) `resolveVerticalCursor` 가 그 즉시 NoOp 으로 강등된다. stub 위에서는
     * Up/Down 성공 경로를 증명할 수 없다는 사실 자체를 [locateVisualLineCalls] 호출 발생으로
     * 확인한다 — 성공 경로 가드는 실 `LayoutEngineImpl` 통합 테스트
     * (`EditorEngineImplRealLayoutEngineVerticalMoveIntegrationTest`) 가 담당한다.
     */
    @Test
    fun `moveCursor with Direction Up degrades to NoOp when LayoutEngine cannot locate the visual line (stub null)`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 3)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.MoveCursor(
                target = CursorTarget.Direction(
                    direction = MoveDirection.Up,
                    granularity = MoveGranularity.Line
                )
            )
        )

        assertTrue(
            "Outcome must be NoOp when LayoutEngine.locateVisualLine cannot resolve the current position",
            result.outcome is ExecutionOutcome.NoOp
        )
        assertEquals(cursor, result.cursor)
        assertEquals(1, stubLayoutEngine.locateVisualLineCalls.size)
    }

    // =================================================================================
    // ExtendSelection — anchor 보존 / focus 이동 / cross-PermanentPage clamp (§6.3)
    // =================================================================================

    /**
     * ExtendSelection (Coordinate) — anchor 보존 + focus 이동 + selection 비collapsed.
     */
    @Test
    fun `extendSelection with Coordinate target preserves anchor and moves focus`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val anchor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 2)
        val focus = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection = Selection(anchor = anchor, focus = focus)
        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = builder.paragraphIds.first(),
            paragraphIndex = 0,
            lineIndex = 0,
            segmentIndex = 0,
            charOffset = 8
        )

        val result = engine.execute(
            document = builder.document,
            cursor = focus,
            selection = selection,
            command = EditorCommand.ExtendSelection(
                target = CursorTarget.Coordinate(
                    pageId = builder.permanentPageIds.first(),
                    pointPageLocal = PointEMU(x = 400, y = 100)
                )
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        // anchor 보존.
        assertEquals(anchor, result.selection.anchor)
        // focus 이동 — charOffset == 8.
        assertEquals(8, result.selection.focus.charOffset)
        assertEquals(builder.paragraphIds.first(), result.selection.focus.paragraphId)
    }

    /**
     * AC4 정합 — ExtendSelection 이 cross-PermanentPage 로 확장될 때 §6.3 clamp 정책 적용 +
     * SelectionClamped outcome 반환.
     */
    @Test
    fun `extendSelection with cross-PermanentPage focus clamps to anchor owner permanent page`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument("Page1Text", "Page2Text")
        // anchor 는 page1 의 paragraph, focus 는 page1 안에서 시작.
        val anchor = Cursor(
            paragraphId = builder.paragraphIds[0],
            charOffset = 2
        )
        val initialFocus = Cursor(
            paragraphId = builder.paragraphIds[0],
            charOffset = 5
        )
        val selection = Selection(anchor = anchor, focus = initialFocus)
        // tentative target 은 page2 의 paragraph (cross-PermanentPage) — Coordinate 로 시뮬레이션.
        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = builder.paragraphIds[1],
            paragraphIndex = 0,
            lineIndex = 0,
            segmentIndex = 0,
            charOffset = 3
        )

        val result = engine.execute(
            document = builder.document,
            cursor = initialFocus,
            selection = selection,
            command = EditorCommand.ExtendSelection(
                target = CursorTarget.Coordinate(
                    pageId = builder.permanentPageIds[1],
                    pointPageLocal = PointEMU(x = 100, y = 100)
                )
            )
        )

        assertTrue(
            "Outcome must be SelectionClamped for cross-PermanentPage focus",
            result.outcome is ExecutionOutcome.SelectionClamped
        )
        // anchor 보존.
        assertEquals(anchor, result.selection.anchor)
        // focus clamp — anchor 의 owner PermanentPage (page1) 의 마지막 paragraph 의 끝
        // (page1 의 paragraph 0 의 charOffset == "Page1Text".length == 9). page2 가 anchor 보다
        // 뒤이므로 clamp 는 anchor owner 의 끝으로.
        // paragraphId 단언이 clamp 대상 paragraph(page1 의 유일 paragraph)를 유일 확정하므로
        // pageId 에코 단언은 중복 — Cursor 는 페이지 정체를 보유하지 않는다(ADR-0037).
        assertEquals(builder.paragraphIds[0], result.selection.focus.paragraphId)
        assertEquals(9, result.selection.focus.charOffset)
    }

    /**
     * 단일 PermanentPage 안 ExtendSelection 정상 동작 — clamp 없이 Success.
     */
    @Test
    fun `extendSelection within single PermanentPage returns Success without clamp`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("Hello", "World"))
        val anchor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val initialFocus = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 2)
        val selection = Selection(anchor = anchor, focus = initialFocus)
        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = builder.paragraphIds[1],
            paragraphIndex = 1,
            lineIndex = 0,
            segmentIndex = 0,
            charOffset = 3
        )

        val result = engine.execute(
            document = builder.document,
            cursor = initialFocus,
            selection = selection,
            command = EditorCommand.ExtendSelection(
                target = CursorTarget.Coordinate(
                    pageId = builder.permanentPageIds.first(),
                    pointPageLocal = PointEMU(x = 200, y = 100)
                )
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(anchor, result.selection.anchor)
        assertEquals(builder.paragraphIds[1], result.selection.focus.paragraphId)
        assertEquals(3, result.selection.focus.charOffset)
    }
}
