package com.starpiece.typen.application.viewmodel

import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.CursorTarget
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngine
import com.starpiece.typen.domain.editor.EditorResult
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.MOVE_CURSOR_TARGET_UNRESOLVABLE_REASON
import com.starpiece.typen.domain.editor.MoveDirection
import com.starpiece.typen.domain.editor.MoveGranularity
import com.starpiece.typen.domain.editor.Selection
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.document.Emu

/**
 * [EditorViewModel] 의 `verticalGoal` 슬롯 — `dispatch` Phase 2 주입 / Phase 5 갱신 계약을
 * mockk [EditorEngine] 위에서 격리 검증한다(T-P3).
 *
 * # 검증 전략
 *
 * [EditorEngine] 을 mockk 로 대역해 dispatch 마다 어떤 [EditorCommand] 가 [EditorEngine.execute]
 * 로 전달됐는지(`goalXInContent` 필드 값)를 직접 관찰한다 — VM 이 슬롯을 소유·재작성하는
 * 계약만을 겨눈 화이트박스 검증이며, 실 [com.starpiece.typen.document.layout.domain.LayoutEngineImpl]
 * 관통 시나리오(goal X 열 보존의 실제 산출값)는
 * [EditorViewModelVerticalGoalIntegrationTest](T-V2) 소관으로 분리한다.
 *
 * # 시나리오 ⓐ~ⓔ
 *
 * ⓐ 첫 Down — 슬롯이 비어있어 `goalXInContent == null` 로 전달, 결과 goalX 10,000 → 슬롯 설정.
 * ⓑ 둘째 Down(document·cursor 동일) — 슬롯의 goalX 10,000 이 주입.
 * ⓒ 사이에 [EditorViewModel.setDocument] — document 인스턴스가 바뀌어 슬롯 무효화 → 미주입.
 * ⓓ 사이에 mock 이 다른 cursor 를 돌린 Left — cursor 값 불일치로 슬롯 무효화 → 미주입.
 * ⓔ NoOp(goalX null) 결과는 슬롯을 건드리지 않는다 — 직전 유효 슬롯이 그대로 유지된다.
 *
 * # `ExtendSelection` 동형 (ADR-0087 — `injectGoalX` 가 `MoveCursor`/`ExtendSelection` 을
 * 명령 종류 보존으로 주입)
 *
 * 아래 4 개 테스트가 위 ⓐ~ⓔ 를 `EditorCommand.ExtendSelection`(Shift+방향키) 위에서 재현한다
 * — ⓓⓔ 는 `MoveCursor` 쪽과 동일한 형태(사이의 비수직 Left 가 슬롯을 무효화(ⓓ) / NoOp 은
 * 슬롯을 보존(ⓔ))로 각각 분리 재현한다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelVerticalGoalTest {

    private lateinit var editorEngine: EditorEngine
    private lateinit var initialDocument: Document
    private lateinit var initialCursor: Cursor
    private lateinit var initialSelection: Selection
    private lateinit var viewModel: EditorViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())

        editorEngine = mockk(relaxed = false)
        every { editorEngine.canUndo } returns false
        every { editorEngine.canRedo } returns false

        initialDocument = Document.createEmpty()
        val firstPage = initialDocument.pages.first() as PermanentPage
        val firstParagraph = firstPage.flow.paragraphs.first()
        initialCursor = Cursor(paragraphId = firstParagraph.id, charOffset = 0)
        initialSelection = Selection.collapsed(initialCursor)

        viewModel = EditorViewModel(editorEngine = editorEngine, initialDocument = initialDocument, initialBodies = TestBodies.store)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun moveCursor(direction: MoveDirection, granularity: MoveGranularity = MoveGranularity.Line) =
        EditorCommand.MoveCursor(CursorTarget.Direction(direction = direction, granularity = granularity))

    private fun extendSelection(direction: MoveDirection, granularity: MoveGranularity = MoveGranularity.Line) =
        EditorCommand.ExtendSelection(CursorTarget.Direction(direction = direction, granularity = granularity))

    /** 전달된 [EditorCommand] 가 `goalXInContent` 값 [expected] 를 실은 `MoveCursor(Direction)` 인지 판별. */
    private fun carriesGoalX(expected: Emu?): (EditorCommand) -> Boolean = { command ->
        command is EditorCommand.MoveCursor &&
            command.target is CursorTarget.Direction &&
            (command.target as CursorTarget.Direction).goalXInContent == expected
    }

    /** 전달된 [EditorCommand] 가 `goalXInContent` 값 [expected] 를 실은 `ExtendSelection(Direction)` 인지 판별. */
    private fun carriesGoalXExtend(expected: Emu?): (EditorCommand) -> Boolean = { command ->
        command is EditorCommand.ExtendSelection &&
            command.target is CursorTarget.Direction &&
            (command.target as CursorTarget.Direction).goalXInContent == expected
    }

    // =================================================================================
    // ⓐⓑ — 첫 Down 은 미주입, 슬롯 설정 후 둘째 Down 은 주입
    // =================================================================================

    @Test
    fun `ⓐⓑ 첫 Down 은 goal X null 로 전달되고 결과 goal X 가 슬롯에 저장돼 둘째 Down 에 주입된다`() = runTest {
        val afterFirstDown = initialCursor.copy(charOffset = 5)
        every {
            editorEngine.execute(initialDocument, initialCursor, initialSelection, match(carriesGoalX(null)))
        } returns EditorResult(
            document = initialDocument,
            cursor = afterFirstDown,
            selection = Selection.collapsed(afterFirstDown),
            outcome = ExecutionOutcome.Success,
            goalXInContent = Emu(10_000L)
        )

        viewModel.dispatch(moveCursor(MoveDirection.Down))

        verify(exactly = 1) {
            editorEngine.execute(initialDocument, initialCursor, initialSelection, match(carriesGoalX(null)))
        }
        assertEquals(afterFirstDown, viewModel.cursor.value)

        val afterSecondDown = afterFirstDown.copy(charOffset = 9)
        every {
            editorEngine.execute(
                initialDocument,
                afterFirstDown,
                Selection.collapsed(afterFirstDown),
                match(carriesGoalX(Emu(10_000L)))
            )
        } returns EditorResult(
            document = initialDocument,
            cursor = afterSecondDown,
            selection = Selection.collapsed(afterSecondDown),
            outcome = ExecutionOutcome.Success,
            goalXInContent = Emu(10_000L)
        )

        viewModel.dispatch(moveCursor(MoveDirection.Down))

        verify(exactly = 1) {
            editorEngine.execute(
                initialDocument,
                afterFirstDown,
                Selection.collapsed(afterFirstDown),
                match(carriesGoalX(Emu(10_000L)))
            )
        }
        assertEquals(afterSecondDown, viewModel.cursor.value)
    }

    // =================================================================================
    // ⓒ — 사이의 setDocument 가 슬롯을 무효화 (document 인스턴스 축)
    // =================================================================================

    @Test
    fun `ⓒ 사이의 setDocument 는 document 인스턴스를 바꿔 슬롯을 무효화한다`() = runTest {
        val afterFirstDown = initialCursor.copy(charOffset = 5)
        every {
            editorEngine.execute(initialDocument, initialCursor, initialSelection, match(carriesGoalX(null)))
        } returns EditorResult(
            document = initialDocument,
            cursor = afterFirstDown,
            selection = Selection.collapsed(afterFirstDown),
            outcome = ExecutionOutcome.Success,
            goalXInContent = Emu(10_000L)
        )
        viewModel.dispatch(moveCursor(MoveDirection.Down))

        val newDocument = Document.createEmpty()
        val newFirstPage = newDocument.pages.first() as PermanentPage
        val newCursor = Cursor(paragraphId = newFirstPage.flow.paragraphs.first().id, charOffset = 0)
        val newSelection = Selection.collapsed(newCursor)
        every { editorEngine.canUndo } returns false
        every { editorEngine.canRedo } returns false
        viewModel.setDocument(newDocument, newCursor, newSelection)

        every {
            editorEngine.execute(newDocument, newCursor, newSelection, match(carriesGoalX(null)))
        } returns EditorResult(
            document = newDocument,
            cursor = newCursor.copy(charOffset = 3),
            selection = Selection.collapsed(newCursor.copy(charOffset = 3)),
            outcome = ExecutionOutcome.Success,
            goalXInContent = Emu(4_000L)
        )

        viewModel.dispatch(moveCursor(MoveDirection.Down))

        verify(exactly = 1) {
            editorEngine.execute(newDocument, newCursor, newSelection, match(carriesGoalX(null)))
        }
    }

    // =================================================================================
    // ⓓ — 사이의 Left(다른 cursor 로 귀결) 가 슬롯을 무효화 (cursor 값 축)
    // =================================================================================

    @Test
    fun `ⓓ 사이의 Left 가 다른 cursor 로 귀결하면 슬롯을 무효화한다`() = runTest {
        val afterDown = initialCursor.copy(charOffset = 5)
        every {
            editorEngine.execute(initialDocument, initialCursor, initialSelection, match(carriesGoalX(null)))
        } returns EditorResult(
            document = initialDocument,
            cursor = afterDown,
            selection = Selection.collapsed(afterDown),
            outcome = ExecutionOutcome.Success,
            goalXInContent = Emu(10_000L)
        )
        viewModel.dispatch(moveCursor(MoveDirection.Down))

        val afterLeft = initialCursor.copy(charOffset = 4)
        val leftCommand = EditorCommand.MoveCursor(
            CursorTarget.Direction(MoveDirection.Left, MoveGranularity.Character)
        )
        every {
            editorEngine.execute(initialDocument, afterDown, Selection.collapsed(afterDown), leftCommand)
        } returns EditorResult(
            document = initialDocument,
            cursor = afterLeft,
            selection = Selection.collapsed(afterLeft),
            outcome = ExecutionOutcome.Success
            // goalXInContent 기본 null — Left 는 수직 이동이 아니다.
        )
        viewModel.dispatch(leftCommand)
        assertEquals(afterLeft, viewModel.cursor.value)

        every {
            editorEngine.execute(initialDocument, afterLeft, Selection.collapsed(afterLeft), match(carriesGoalX(null)))
        } returns EditorResult(
            document = initialDocument,
            cursor = afterLeft.copy(charOffset = 0),
            selection = Selection.collapsed(afterLeft.copy(charOffset = 0)),
            outcome = ExecutionOutcome.Success,
            goalXInContent = Emu(4_000L)
        )

        viewModel.dispatch(moveCursor(MoveDirection.Up))

        verify(exactly = 1) {
            editorEngine.execute(initialDocument, afterLeft, Selection.collapsed(afterLeft), match(carriesGoalX(null)))
        }
    }

    // =================================================================================
    // ⓔ — NoOp(goalX null) 결과는 슬롯을 건드리지 않는다
    // =================================================================================

    @Test
    fun `ⓔ NoOp goal X null 결과는 직전 유효 슬롯을 그대로 보존한다`() = runTest {
        val afterDown = initialCursor.copy(charOffset = 5)
        every {
            editorEngine.execute(initialDocument, initialCursor, initialSelection, match(carriesGoalX(null)))
        } returns EditorResult(
            document = initialDocument,
            cursor = afterDown,
            selection = Selection.collapsed(afterDown),
            outcome = ExecutionOutcome.Success,
            goalXInContent = Emu(10_000L)
        )
        viewModel.dispatch(moveCursor(MoveDirection.Down))

        // 슬롯이 유효하므로 이 NoOp 호출도 goalXInContent == 10_000L 을 실어 전달된다 — 문서 /
        // cursor 는 결과에서 변화 없음(NoOp), goalXInContent 도 null 로 되돌아온다.
        every {
            editorEngine.execute(initialDocument, afterDown, Selection.collapsed(afterDown), match(carriesGoalX(Emu(10_000L))))
        } returns EditorResult(
            document = initialDocument,
            cursor = afterDown,
            selection = Selection.collapsed(afterDown),
            outcome = ExecutionOutcome.NoOp(MOVE_CURSOR_TARGET_UNRESOLVABLE_REASON)
            // goalXInContent 기본 null.
        )
        viewModel.dispatch(moveCursor(MoveDirection.Down))
        assertEquals(afterDown, viewModel.cursor.value)

        // 슬롯이 여전히 (initialDocument, afterDown, 10_000L) 이므로 다음 Down 은 그대로 주입된다.
        val afterSecondDown = afterDown.copy(charOffset = 9)
        every {
            editorEngine.execute(initialDocument, afterDown, Selection.collapsed(afterDown), match(carriesGoalX(Emu(10_000L))))
        } returns EditorResult(
            document = initialDocument,
            cursor = afterSecondDown,
            selection = Selection.collapsed(afterSecondDown),
            outcome = ExecutionOutcome.Success,
            goalXInContent = Emu(10_000L)
        )

        viewModel.dispatch(moveCursor(MoveDirection.Down))

        verify(exactly = 2) {
            editorEngine.execute(initialDocument, afterDown, Selection.collapsed(afterDown), match(carriesGoalX(Emu(10_000L))))
        }
        assertEquals(afterSecondDown, viewModel.cursor.value)
    }

    // =================================================================================
    // ExtendSelection 동형 ⓐⓑ — 첫 Shift+Down 은 미주입, 슬롯 설정 후 둘째 Shift+Down 은 주입
    // =================================================================================

    @Test
    fun `ExtendSelection ⓐⓑ 첫 Shift+Down 은 goal X null 로 전달되고 결과 goal X 가 슬롯에 저장돼 둘째 Shift+Down 에 주입된다`() = runTest {
        val anchor = initialCursor
        val afterFirstDown = initialCursor.copy(charOffset = 5)
        val selectionAfterFirstDown = Selection(anchor = anchor, focus = afterFirstDown)
        every {
            editorEngine.execute(initialDocument, initialCursor, initialSelection, match(carriesGoalXExtend(null)))
        } returns EditorResult(
            document = initialDocument,
            cursor = afterFirstDown,
            selection = selectionAfterFirstDown,
            outcome = ExecutionOutcome.Success,
            goalXInContent = Emu(10_000L)
        )

        viewModel.dispatch(extendSelection(MoveDirection.Down))

        verify(exactly = 1) {
            editorEngine.execute(initialDocument, initialCursor, initialSelection, match(carriesGoalXExtend(null)))
        }
        assertEquals(afterFirstDown, viewModel.cursor.value)
        assertEquals(selectionAfterFirstDown, viewModel.selection.value)

        val afterSecondDown = afterFirstDown.copy(charOffset = 9)
        val selectionAfterSecondDown = Selection(anchor = anchor, focus = afterSecondDown)
        every {
            editorEngine.execute(
                initialDocument,
                afterFirstDown,
                selectionAfterFirstDown,
                match(carriesGoalXExtend(Emu(10_000L)))
            )
        } returns EditorResult(
            document = initialDocument,
            cursor = afterSecondDown,
            selection = selectionAfterSecondDown,
            outcome = ExecutionOutcome.Success,
            goalXInContent = Emu(10_000L)
        )

        viewModel.dispatch(extendSelection(MoveDirection.Down))

        verify(exactly = 1) {
            editorEngine.execute(
                initialDocument,
                afterFirstDown,
                selectionAfterFirstDown,
                match(carriesGoalXExtend(Emu(10_000L)))
            )
        }
        assertEquals(afterSecondDown, viewModel.cursor.value)
        assertEquals(selectionAfterSecondDown, viewModel.selection.value)
    }

    // =================================================================================
    // ExtendSelection 동형 ⓒ — 사이의 setDocument 가 슬롯을 무효화 (document 인스턴스 축)
    // =================================================================================

    @Test
    fun `ExtendSelection ⓒ 사이의 setDocument 는 document 인스턴스를 바꿔 슬롯을 무효화한다`() = runTest {
        val anchor = initialCursor
        val afterFirstDown = initialCursor.copy(charOffset = 5)
        val selectionAfterFirstDown = Selection(anchor = anchor, focus = afterFirstDown)
        every {
            editorEngine.execute(initialDocument, initialCursor, initialSelection, match(carriesGoalXExtend(null)))
        } returns EditorResult(
            document = initialDocument,
            cursor = afterFirstDown,
            selection = selectionAfterFirstDown,
            outcome = ExecutionOutcome.Success,
            goalXInContent = Emu(10_000L)
        )
        viewModel.dispatch(extendSelection(MoveDirection.Down))

        val newDocument = Document.createEmpty()
        val newFirstPage = newDocument.pages.first() as PermanentPage
        val newCursor = Cursor(paragraphId = newFirstPage.flow.paragraphs.first().id, charOffset = 0)
        val newSelection = Selection.collapsed(newCursor)
        every { editorEngine.canUndo } returns false
        every { editorEngine.canRedo } returns false
        viewModel.setDocument(newDocument, newCursor, newSelection)

        every {
            editorEngine.execute(newDocument, newCursor, newSelection, match(carriesGoalXExtend(null)))
        } returns EditorResult(
            document = newDocument,
            cursor = newCursor.copy(charOffset = 3),
            selection = Selection(anchor = newCursor, focus = newCursor.copy(charOffset = 3)),
            outcome = ExecutionOutcome.Success,
            goalXInContent = Emu(4_000L)
        )

        viewModel.dispatch(extendSelection(MoveDirection.Down))

        verify(exactly = 1) {
            editorEngine.execute(newDocument, newCursor, newSelection, match(carriesGoalXExtend(null)))
        }
    }

    // =================================================================================
    // ExtendSelection 동형 ⓓ — 사이의 비수직 ExtendSelection(Left) 이 다른 focus 로 귀결하면
    // 슬롯을 무효화한다
    // =================================================================================

    @Test
    fun `ExtendSelection ⓓ 사이의 Left 가 다른 focus 로 귀결하면 슬롯을 무효화한다`() = runTest {
        val anchor = initialCursor
        val afterFirstDown = initialCursor.copy(charOffset = 5)
        val selectionAfterFirstDown = Selection(anchor = anchor, focus = afterFirstDown)
        every {
            editorEngine.execute(initialDocument, initialCursor, initialSelection, match(carriesGoalXExtend(null)))
        } returns EditorResult(
            document = initialDocument,
            cursor = afterFirstDown,
            selection = selectionAfterFirstDown,
            outcome = ExecutionOutcome.Success,
            goalXInContent = Emu(10_000L)
        )
        viewModel.dispatch(extendSelection(MoveDirection.Down))

        val afterLeft = afterFirstDown.copy(charOffset = 4)
        val selectionAfterLeft = Selection(anchor = anchor, focus = afterLeft)
        val leftCommand = EditorCommand.ExtendSelection(
            CursorTarget.Direction(MoveDirection.Left, MoveGranularity.Character)
        )
        every {
            editorEngine.execute(initialDocument, afterFirstDown, selectionAfterFirstDown, leftCommand)
        } returns EditorResult(
            document = initialDocument,
            cursor = afterLeft,
            selection = selectionAfterLeft,
            outcome = ExecutionOutcome.Success
            // goalXInContent 기본 null — Left 는 수직 이동이 아니다.
        )
        viewModel.dispatch(leftCommand)
        assertEquals(afterLeft, viewModel.cursor.value)

        every {
            editorEngine.execute(initialDocument, afterLeft, selectionAfterLeft, match(carriesGoalXExtend(null)))
        } returns EditorResult(
            document = initialDocument,
            cursor = afterLeft.copy(charOffset = 0),
            selection = Selection(anchor = anchor, focus = afterLeft.copy(charOffset = 0)),
            outcome = ExecutionOutcome.Success,
            goalXInContent = Emu(4_000L)
        )

        viewModel.dispatch(extendSelection(MoveDirection.Up))

        verify(exactly = 1) {
            editorEngine.execute(initialDocument, afterLeft, selectionAfterLeft, match(carriesGoalXExtend(null)))
        }
    }

    // =================================================================================
    // ExtendSelection 동형 ⓔ — NoOp(goalX null) 결과는 슬롯을 건드리지 않는다
    // =================================================================================

    @Test
    fun `ExtendSelection ⓔ NoOp goal X null 결과는 직전 유효 슬롯을 그대로 보존한다`() = runTest {
        val anchor = initialCursor
        val afterFirstDown = initialCursor.copy(charOffset = 5)
        val selectionAfterFirstDown = Selection(anchor = anchor, focus = afterFirstDown)
        every {
            editorEngine.execute(initialDocument, initialCursor, initialSelection, match(carriesGoalXExtend(null)))
        } returns EditorResult(
            document = initialDocument,
            cursor = afterFirstDown,
            selection = selectionAfterFirstDown,
            outcome = ExecutionOutcome.Success,
            goalXInContent = Emu(10_000L)
        )
        viewModel.dispatch(extendSelection(MoveDirection.Down))

        // 슬롯이 유효하므로 이 NoOp 호출도 goalXInContent == 10_000L 을 실어 전달된다 — document /
        // cursor / selection 은 결과에서 변화 없음(NoOp), goalXInContent 도 null 로 되돌아온다.
        every {
            editorEngine.execute(
                initialDocument,
                afterFirstDown,
                selectionAfterFirstDown,
                match(carriesGoalXExtend(Emu(10_000L)))
            )
        } returns EditorResult(
            document = initialDocument,
            cursor = afterFirstDown,
            selection = selectionAfterFirstDown,
            outcome = ExecutionOutcome.NoOp(MOVE_CURSOR_TARGET_UNRESOLVABLE_REASON)
            // goalXInContent 기본 null — 슬롯은 이 결과로 지워지지 않는다.
        )
        viewModel.dispatch(extendSelection(MoveDirection.Down))
        assertEquals(afterFirstDown, viewModel.cursor.value)

        // 슬롯이 여전히 (initialDocument, afterFirstDown, 10_000L) 이므로 다음 Shift+Down 은
        // 그대로 주입된다.
        val afterSecondDown = afterFirstDown.copy(charOffset = 9)
        val selectionAfterSecondDown = Selection(anchor = anchor, focus = afterSecondDown)
        every {
            editorEngine.execute(
                initialDocument,
                afterFirstDown,
                selectionAfterFirstDown,
                match(carriesGoalXExtend(Emu(10_000L)))
            )
        } returns EditorResult(
            document = initialDocument,
            cursor = afterSecondDown,
            selection = selectionAfterSecondDown,
            outcome = ExecutionOutcome.Success,
            goalXInContent = Emu(10_000L)
        )

        viewModel.dispatch(extendSelection(MoveDirection.Down))

        verify(exactly = 2) {
            editorEngine.execute(
                initialDocument,
                afterFirstDown,
                selectionAfterFirstDown,
                match(carriesGoalXExtend(Emu(10_000L)))
            )
        }
        assertEquals(afterSecondDown, viewModel.cursor.value)
    }

    // =================================================================================
    // ExtendSelection 비수직 방향(Right) — 유효 슬롯이 있어도 injectGoalX 가 재작성하지 않는다
    // =================================================================================

    @Test
    fun `ExtendSelection Right 는 유효 슬롯이 있어도 goal X 를 주입하지 않고 명령을 그대로 전달한다`() = runTest {
        val afterDown = initialCursor.copy(charOffset = 5)
        every {
            editorEngine.execute(initialDocument, initialCursor, initialSelection, match(carriesGoalX(null)))
        } returns EditorResult(
            document = initialDocument,
            cursor = afterDown,
            selection = Selection.collapsed(afterDown),
            outcome = ExecutionOutcome.Success,
            goalXInContent = Emu(10_000L)
        )
        viewModel.dispatch(moveCursor(MoveDirection.Down))

        // 슬롯이 (initialDocument, afterDown, 10_000L) 로 유효하지만, Right 는 isVerticalMove()
        // 가 false 라 injectGoalX 의 ExtendSelection 갈래가 `?: command` 로 원본 명령을 그대로
        // 반환한다 — goalXInContent 가 주입되지 않은 원본 인스턴스와 정확 일치해야 execute 호출이
        // stub 에 매치된다.
        val rightCommand = extendSelection(MoveDirection.Right, MoveGranularity.Character)
        val focusAfterRight = afterDown.copy(charOffset = 6)
        every {
            editorEngine.execute(initialDocument, afterDown, Selection.collapsed(afterDown), rightCommand)
        } returns EditorResult(
            document = initialDocument,
            cursor = focusAfterRight,
            selection = Selection(anchor = afterDown, focus = focusAfterRight),
            outcome = ExecutionOutcome.Success
            // goalXInContent 기본 null — Right 는 수직 이동이 아니다.
        )

        viewModel.dispatch(rightCommand)

        verify(exactly = 1) {
            editorEngine.execute(initialDocument, afterDown, Selection.collapsed(afterDown), rightCommand)
        }
        assertEquals(focusAfterRight, viewModel.cursor.value)
    }

    // =================================================================================
    // 비대상 명령(InsertText) — 유효 슬롯이 있어도 injectGoalX 를 거치지 않는다
    // =================================================================================

    @Test
    fun `유효 슬롯이 있어도 InsertText 는 injectGoalX 대상이 아니므로 명령이 재작성되지 않는다`() = runTest {
        val afterDown = initialCursor.copy(charOffset = 5)
        every {
            editorEngine.execute(initialDocument, initialCursor, initialSelection, match(carriesGoalX(null)))
        } returns EditorResult(
            document = initialDocument,
            cursor = afterDown,
            selection = Selection.collapsed(afterDown),
            outcome = ExecutionOutcome.Success,
            goalXInContent = Emu(10_000L)
        )
        viewModel.dispatch(moveCursor(MoveDirection.Down))

        // 슬롯이 (initialDocument, afterDown, 10_000L) 로 유효해 validGoalX 가 non-null 이 되고
        // injectGoalX(pendingFormatApplied, 10_000L) 가 호출되지만, InsertText 는 injectGoalX 의
        // `else -> command` 갈래를 타 원본과 동일한 명령이 그대로 전달돼야 한다.
        val insertCommand = EditorCommand.InsertText(text = "a")
        val afterInsert = afterDown.copy(charOffset = 6)
        every {
            editorEngine.execute(initialDocument, afterDown, Selection.collapsed(afterDown), insertCommand)
        } returns EditorResult(
            document = initialDocument,
            cursor = afterInsert,
            selection = Selection.collapsed(afterInsert),
            outcome = ExecutionOutcome.Success
            // goalXInContent 기본 null — InsertText 는 수직 이동 명령이 아니다.
        )

        viewModel.dispatch(insertCommand)

        verify(exactly = 1) {
            editorEngine.execute(initialDocument, afterDown, Selection.collapsed(afterDown), insertCommand)
        }
        assertEquals(afterInsert, viewModel.cursor.value)
    }
}
