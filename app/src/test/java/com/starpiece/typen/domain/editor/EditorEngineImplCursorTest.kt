package com.starpiece.typen.domain.editor

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.TextHitResult
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation

/**
 * 단위 테스트 — EditorEngineImpl 의 §6 cursor / selection 위치 보존 + §11.1 MoveCursor / ExtendSelection.
 *
 * # 검증 영역
 *
 * - **좌표 → 커서** — `MoveCursor(CursorTarget.Coordinate)` 가 LayoutEngine.hitTestText 결과의
 *   paragraphId / charOffset 으로 커서를 놓는지, 히트가 없으면 커서를 그대로 두고 NoOp 으로 보고하는지.
 * - **MoveCursor** — Coordinate / Direction (Character Left / Right / DocumentStart / DocumentEnd
 *   / ParagraphStart / ParagraphEnd) 단위 이동.
 * - **ExtendSelection** — anchor 보존 / focus 이동, PermanentPage 경계를 넘어도 clamp 없이
 *   `Success` (ADR-0134).
 *
 * # 식별자 기반 lookup
 *
 * 커서는 [com.starpiece.typen.domain.editor.Cursor.paragraphId] /
 * [com.starpiece.typen.domain.editor.Cursor.charOffset] 만 SSoT 식별자로 갖고 페이지 정체를
 * 보유하지 않는다 — 표시 페이지는 소비 시점에 LayoutEngine 질의 결과의 pageId 가 권위다
 * (ADR-0031, ADR-0037).
 */
class EditorEngineImplCursorTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine, pageTranslation = DefaultElementPageTranslation())
    }

    // =================================================================================
    // 좌표 → 커서 (MoveCursor Coordinate)
    // =================================================================================

    /**
     * 좌표 커서 이동은 LayoutEngine.hitTestText 결과의 paragraphId / charOffset 을 SSoT 로 사용하여
     * 커서를 놓는다. PageId 는 hit test 입력일 뿐 결과 커서는 페이지 정체를 보유하지 않는다.
     */
    @Test
    fun `coordinate cursor move maps the LayoutEngine hitTestText result to the cursor`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val targetPageId = builder.permanentPageIds.first()
        val targetParagraphId = builder.paragraphIds.first()
        val pointPageLocal = PointEMU(x = Emu(250), y = Emu(100))
        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = targetParagraphId,
            paragraphIndex = 0,
            lineIndex = 0,
            segmentIndex = 0,
            charOffset = 6
        )
        val startCursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)

        val resolvedCursor = engine.execute(
            builder.document,
            startCursor,
            Selection.collapsed(startCursor),
            EditorCommand.MoveCursor(CursorTarget.Coordinate(targetPageId, pointPageLocal))
        ).cursor

        assertNotNull(resolvedCursor)
        // paragraphId 단언이 fixture 상 소유 페이지(targetPageId 1 개뿐)를 유일 확정하므로
        // pageId 에코 단언은 중복 — Cursor 는 페이지 정체를 보유하지 않는다(ADR-0037).
        assertEquals(targetParagraphId, resolvedCursor.paragraphId)
        assertEquals(6, resolvedCursor.charOffset)
        assertEquals(1, stubLayoutEngine.hitTestTextCalls.size)
        val recordedCall = stubLayoutEngine.hitTestTextCalls.first()
        assertEquals(targetPageId, recordedCall.pageId)
        assertEquals(pointPageLocal, recordedCall.pointPageLocal)
    }

    /**
     * hit test 가 빈 영역 클릭 시뮬레이션 (null 반환) → 커서는 그대로이고 outcome 은 좌표 미해상 NoOp.
     */
    @Test
    fun `coordinate cursor move keeps the cursor when LayoutEngine hitTestText returns null`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val targetPageId = builder.permanentPageIds.first()
        stubLayoutEngine.stubTextHitResult = null
        val startCursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 2)

        val result = engine.execute(
            builder.document,
            startCursor,
            Selection.collapsed(startCursor),
            EditorCommand.MoveCursor(CursorTarget.Coordinate(targetPageId, PointEMU(x = Emu(9999), y = Emu(9999))))
        )

        assertEquals(ExecutionOutcome.NoOp(MOVE_CURSOR_COORDINATE_UNRESOLVABLE_REASON), result.outcome)
        assertEquals(startCursor, result.cursor)
        assertEquals(1, stubLayoutEngine.hitTestTextCalls.size)
    }

    // =================================================================================
    // MoveCursor — Coordinate / Direction (Character / DocumentStart / DocumentEnd / ParagraphStart / ParagraphEnd)
    // =================================================================================

    /**
     * MoveCursor (Coordinate) — hitTestText 해상 + selection collapse.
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
                    pointPageLocal = PointEMU(x = Emu(200), y = Emu(100))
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
    // ExtendSelection — anchor 보존 / focus 이동, 흐름 횡단 확장 (ADR-0134)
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
                    pointPageLocal = PointEMU(x = Emu(400), y = Emu(100))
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
     * ExtendSelection 이 PermanentPage 경계를 넘어 확장될 때 clamp 없이 `Success` +
     * focus 가 실제 hit 지점(page2)으로 이동한다(ADR-0134).
     */
    @Test
    fun `extendSelection with cross-PermanentPage focus extends into the hit page without clamping`() {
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
        // target 은 page2 의 paragraph (cross-PermanentPage) — Coordinate 로 시뮬레이션.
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
                    pointPageLocal = PointEMU(x = Emu(100), y = Emu(100))
                )
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        // anchor 보존.
        assertEquals(anchor, result.selection.anchor)
        // focus 는 clamp 없이 hit 결과(page2 의 paragraph, charOffset 3) 그대로.
        assertEquals(builder.paragraphIds[1], result.selection.focus.paragraphId)
        assertEquals(3, result.selection.focus.charOffset)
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
                    pointPageLocal = PointEMU(x = Emu(200), y = Emu(100))
                )
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(anchor, result.selection.anchor)
        assertEquals(builder.paragraphIds[1], result.selection.focus.paragraphId)
        assertEquals(3, result.selection.focus.charOffset)
    }
}
