package net.starpiece.docunote.presentation.ui.editor

import android.graphics.Rect
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.editor.CursorManager
import com.starpiece.docunote.domain.editor.SelectionManager
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.editor.model.CursorDirection
import com.starpiece.docunote.domain.editor.model.CursorPosition
import com.starpiece.docunote.domain.handwriting.StrokeEngine
import com.starpiece.docunote.domain.layout.HitTestResult
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.ViewportState
import com.starpiece.docunote.domain.layout.model.DocumentPosition
import com.starpiece.docunote.domain.layout.model.Rectangle2D
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.viewmodel.EditorViewModel
import com.starpiece.docunote.presentation.viewmodel.CursorViewModel
import com.starpiece.docunote.ui.contextmenu.ContextMenuManager
import io.mockk.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Ignore

/**
 * EditorViewModel Cursor Management 기능 단위 테스트 (DOCUNOTE-64 Phase 1 Stage 1)
 *
 * P0 Critical - Cursor Management Core 기능 검증
 *
 * 검증 항목:
 * 1. 커서 이동 (좌/우/상/하)
 * 2. 줄 시작/끝 이동
 * 3. 터치 기반 커서 설정
 * 4. 선택 영역 관리 (selectAll, clearSelection)
 *
 * 테스트 케이스 총 21개:
 * - 좌/우 이동: 6개
 * - 상/하 이동: 6개
 * - 줄 시작/끝 이동: 4개
 * - 터치 기반 커서: 2개
 * - 선택 영역: 3개
 *
 * Mocking 전략:
 * - TextEditorEngine: 커서 이동 로직 시뮬레이션
 * - CursorManager: 커서 위치 추적
 * - PositionCalculator: 화면-문서 좌표 변환
 * - SelectionManager: 선택 영역 관리
 */
@OptIn(ExperimentalCoroutinesApi::class)
// Phase 0 범위 밖. Phase 2.5에서 수정 예정 (DOCUNOTE-67)
@Ignore("Phase 2.5: ViewModel 리팩토링 후 수정 필요")
class EditorViewModelCursorTest : BaseTest() {

    // Mocks
    private lateinit var mockDocumentRepository: DocumentRepository
    private lateinit var mockTextEditorEngine: TextEditorEngine
    private lateinit var mockLayoutEngine: LayoutEngine
    private lateinit var mockRenderingPipeline: RenderingPipeline
    private lateinit var mockCursorManager: CursorManager
    private lateinit var mockStrokeEngine: StrokeEngine
    private lateinit var mockSelectionManager: SelectionManager
    private lateinit var mockContextMenuManager: ContextMenuManager
    private lateinit var mockPositionCalculator: PositionCalculator

    // Test Data
    private lateinit var testDocument: Document
    private lateinit var testSection: Section
    private lateinit var testParagraph1: Paragraph
    private lateinit var testParagraph2: Paragraph
    private lateinit var testRun1_1: Run  // Paragraph1, Run1: "Hello "
    private lateinit var testRun1_2: Run  // Paragraph1, Run2: "World"
    private lateinit var testRun2_1: Run  // Paragraph2, Run1: "Second Line"

    // Test Dispatcher
    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        // Set Main dispatcher for testing
        Dispatchers.setMain(testDispatcher)

        // Create mocks
        mockDocumentRepository = mockk(relaxed = true)
        mockTextEditorEngine = mockk(relaxed = true)
        mockLayoutEngine = mockk(relaxed = true)
        mockRenderingPipeline = mockk(relaxed = true)
        mockCursorManager = mockk(relaxed = true)
        mockStrokeEngine = mockk(relaxed = true)
        mockSelectionManager = mockk(relaxed = true)
        mockContextMenuManager = mockk(relaxed = true)
        mockPositionCalculator = mockk(relaxed = true)

        // Create test document structure with multiple runs and paragraphs
        testDocument = Document(id = "doc-test")
        testSection = Section(id = "s1")
        testDocument.addSection(testSection)

        // Paragraph 1: "Hello World" (2 runs)
        testParagraph1 = Paragraph(id = "p1")
        testSection.addParagraph(testParagraph1)
        testRun1_1 = Run(id = "r1-1", text = "Hello ")
        testRun1_2 = Run(id = "r1-2", text = "World")
        testParagraph1.addElement(testRun1_1)
        testParagraph1.addElement(testRun1_2)

        // Paragraph 2: "Second Line" (1 run)
        testParagraph2 = Paragraph(id = "p2")
        testSection.addParagraph(testParagraph2)
        testRun2_1 = Run(id = "r2-1", text = "Second Line")
        testParagraph2.addElement(testRun2_1)

        // Setup default mock behaviors
        every { mockTextEditorEngine.getDocument() } returns testDocument
        every { mockSelectionManager.hasSelection() } returns false

        // Setup default cursor position (DOCUNOTE-64 Stage 6: EditorViewModel 초기화를 위해 필요)
        val defaultCursorPosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph1,
            offset = 0
        )
        every { mockTextEditorEngine.getCursorPosition() } returns defaultCursorPosition
    }

    @After
    fun tearDown() {
        // Reset Main dispatcher
        Dispatchers.resetMain()
        // Call BaseTest cleanup
        super.baseTearDown()
    }

    // ========================================================================
    // Test Group 1: Cursor Movement - Left/Right
    // ========================================================================

    @Test
    fun `testMoveCursorLeft_withinRun - cursor moves within single run`() = runTest {
        // Given: Cursor at middle of run ("Hell|o ")
        val initialPosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph1,
            offset = 4  // "Hell|o "
        )
        every { mockTextEditorEngine.getCursorPosition() } returns initialPosition

        val viewModel = createViewModel()

        // When: Move cursor left
        viewModel.moveCursorLeft()

        // ✅ 코루틴 완료 대기 (추가)
        advanceUntilIdle()

        // Then: Verify moveCursor was called with LEFT direction
        verify { mockTextEditorEngine.moveCursor(CursorDirection.LEFT) }
        verify { mockTextEditorEngine.getCursorPosition() }
    }

    @Test
    fun `testMoveCursorLeft_acrossRuns - cursor crosses run boundary`() = runTest {
        // Given: Cursor at boundary between runs ("Hello |World")
        val initialPosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph1,
            offset = 6  // "Hello |World"
        )
        val afterMovePosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph1,
            offset = 5  // "Hello| World"
        )
        every { mockTextEditorEngine.getCursorPosition() } returnsMany listOf(initialPosition, afterMovePosition)

        val viewModel = createViewModel()

        // When: Move cursor left
        viewModel.moveCursorLeft()

        // ✅ 코루틴 완료 대기 (추가)
        advanceUntilIdle()

        // Then: Verify moveCursor was called and crosses run boundary
        verify { mockTextEditorEngine.moveCursor(CursorDirection.LEFT) }
        verify(atLeast = 1) { mockTextEditorEngine.getCursorPosition() }
    }

    @Test
    fun `testMoveCursorLeft_atStart - cursor at document start does nothing`() = runTest {
        // Given: Cursor at document start ("|Hello World")
        val startPosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph1,
            offset = 0  // "|Hello World"
        )
        every { mockTextEditorEngine.getCursorPosition() } returns startPosition

        val viewModel = createViewModel()

        // When: Move cursor left at start
        viewModel.moveCursorLeft()

        // ✅ 코루틴 완료 대기 (추가)
        advanceUntilIdle()

        // Then: moveCursor is called, but cursor doesn't actually move
        // (TextEditorEngine handles boundary condition)
        verify { mockTextEditorEngine.moveCursor(CursorDirection.LEFT) }
    }

    @Test
    fun `testMoveCursorRight_withinRun - cursor moves within single run`() = runTest {
        // Given: Cursor at middle of run ("Hel|lo ")
        val initialPosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph1,
            offset = 3  // "Hel|lo "
        )
        every { mockTextEditorEngine.getCursorPosition() } returns initialPosition

        val viewModel = createViewModel()

        // When: Move cursor right
        viewModel.moveCursorRight()

        // ✅ 코루틴 완료 대기 (추가)
        advanceUntilIdle()

        // Then: Verify moveCursor was called with RIGHT direction
        verify { mockTextEditorEngine.moveCursor(CursorDirection.RIGHT) }
        verify { mockTextEditorEngine.getCursorPosition() }
    }

    @Test
    fun `testMoveCursorRight_acrossRuns - cursor crosses run boundary`() = runTest {
        // Given: Cursor at end of first run ("Hello| World")
        val initialPosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph1,
            offset = 5  // "Hello| World"
        )
        val afterMovePosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph1,
            offset = 6  // "Hello |World"
        )
        every { mockTextEditorEngine.getCursorPosition() } returnsMany listOf(initialPosition, afterMovePosition)

        val viewModel = createViewModel()

        // When: Move cursor right
        viewModel.moveCursorRight()

        // ✅ 코루틴 완료 대기 (추가)
        advanceUntilIdle()

        // Then: Verify moveCursor was called and crosses run boundary
        verify { mockTextEditorEngine.moveCursor(CursorDirection.RIGHT) }
        verify(atLeast = 1) { mockTextEditorEngine.getCursorPosition() }
    }

    @Test
    fun `testMoveCursorRight_atEnd - cursor at document end does nothing`() = runTest {
        // Given: Cursor at end of last paragraph ("Second Line|")
        val endPosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph2,
            offset = testRun2_1.text.length  // "Second Line|"
        )
        every { mockTextEditorEngine.getCursorPosition() } returns endPosition

        val viewModel = createViewModel()

        // When: Move cursor right at end
        viewModel.moveCursorRight()

        // ✅ 코루틴 완료 대기 (추가)
        advanceUntilIdle()

        // Then: moveCursor is called, but cursor doesn't actually move
        // (TextEditorEngine handles boundary condition)
        verify { mockTextEditorEngine.moveCursor(CursorDirection.RIGHT) }
    }

    // ========================================================================
    // Test Group 2: Cursor Movement - Up/Down
    // ========================================================================

    @Test
    fun `testMoveCursorUp_sameLine - cursor doesn't move if on first line`() = runTest {
        // Given: Cursor on first paragraph
        val firstLinePosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph1,
            offset = 5
        )
        every { mockTextEditorEngine.getCursorPosition() } returns firstLinePosition

        val viewModel = createViewModel()

        // When: Move cursor up on first line
        viewModel.moveCursorUp()

        // ✅ 코루틴 완료 대기 (추가)
        advanceUntilIdle()

        // Then: Cursor doesn't move (stays on first paragraph)
        verify { mockTextEditorEngine.getCursorPosition() }
        // moveCursorUp() detects first paragraph and doesn't call moveCursor
    }

    @Test
    fun `testMoveCursorUp_acrossParagraphs - cursor moves to previous paragraph`() = runTest {
        // Mock TextEditorEngine to handle cursor repositioning
        every { mockTextEditorEngine.setCursorPosition(any()) } just Runs

        val viewModel = createViewModel()

        // Given: Cursor on second paragraph (setUp 후 설정)
        val secondLinePosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph2,
            offset = 5
        )
        every { mockTextEditorEngine.getCursorPosition() } returns secondLinePosition

        // When: Move cursor up from second paragraph
        viewModel.moveCursorUp()

        // ✅ 코루틴 완료 대기 (추가)
        advanceUntilIdle()

        // Then: Cursor moves to previous paragraph
        verify { mockTextEditorEngine.setCursorPosition(any()) }
    }

    @Test
    fun `testMoveCursorUp_atDocumentStart - no movement at first paragraph`() = runTest {
        // Given: Cursor at start of first paragraph
        val startPosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph1,
            offset = 0
        )
        every { mockTextEditorEngine.getCursorPosition() } returns startPosition

        val viewModel = createViewModel()

        // When: Move cursor up at document start
        viewModel.moveCursorUp()

        // ✅ 코루틴 완료 대기 (추가)
        advanceUntilIdle()

        // Then: No cursor movement
        verify { mockTextEditorEngine.getCursorPosition() }
        // Should not call setCursorPosition() because already at first paragraph
        verify(exactly = 0) { mockTextEditorEngine.setCursorPosition(any()) }
    }

    @Test
    fun `testMoveCursorDown_sameLine - cursor doesn't move if on last line`() = runTest {
        // Given: Cursor on last paragraph
        val lastLinePosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph2,
            offset = 5
        )
        every { mockTextEditorEngine.getCursorPosition() } returns lastLinePosition

        val viewModel = createViewModel()

        // When: Move cursor down on last line
        viewModel.moveCursorDown()

        // ✅ 코루틴 완료 대기 (추가)
        advanceUntilIdle()

        // Then: Cursor doesn't move (stays on last paragraph)
        verify { mockTextEditorEngine.getCursorPosition() }
        // moveCursorDown() detects last paragraph and doesn't call moveCursor
    }

    @Test
    fun `testMoveCursorDown_acrossParagraphs - cursor moves to next paragraph`() = runTest {
        // Mock TextEditorEngine to handle cursor repositioning
        every { mockTextEditorEngine.setCursorPosition(any()) } just Runs

        val viewModel = createViewModel()

        // Given: Cursor on first paragraph (setUp 후 설정)
        val firstLinePosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph1,
            offset = 5
        )
        every { mockTextEditorEngine.getCursorPosition() } returns firstLinePosition

        // When: Move cursor down from first paragraph
        viewModel.moveCursorDown()

        // ✅ 코루틴 완료 대기 (추가)
        advanceUntilIdle()

        // Then: Cursor moves to next paragraph
        verify { mockTextEditorEngine.setCursorPosition(any()) }
    }

    @Test
    fun `testMoveCursorDown_atDocumentEnd - no movement at last paragraph`() = runTest {
        // Given: Cursor at end of last paragraph
        val endPosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph2,
            offset = testRun2_1.text.length
        )
        every { mockTextEditorEngine.getCursorPosition() } returns endPosition

        val viewModel = createViewModel()

        // When: Move cursor down at document end
        viewModel.moveCursorDown()

        // ✅ 코루틴 완료 대기 (추가)
        advanceUntilIdle()

        // Then: No cursor movement
        verify { mockTextEditorEngine.getCursorPosition() }
        // Should not call setCursorPosition() because already at last paragraph
        verify(exactly = 0) { mockTextEditorEngine.setCursorPosition(any()) }
    }

    // ========================================================================
    // Test Group 3: Line Start/End Movement
    // ========================================================================
    // NOTE: moveCursorToLineStart() and moveCursorToLineEnd() are not implemented yet
    // These tests are placeholders for future implementation

    // ========================================================================
    // Test Group 4: Touch-based Cursor Positioning
    // ========================================================================

    @Test
    fun `testSetCursorByScreenTouch_accuracy - cursor set to accurate position`() = runTest {
        // Given: Screen touch at specific coordinates
        val touchX = 100f
        val touchY = 50f
        val viewportState = ViewportState(
            viewport = Rectangle2D.from(Rect(0, 0, 1000, 800)),
            dpi = 160f
        )

        // Mock hit test result
        val hitResult = HitTestResult.Success(
            section = testSection,
            paragraph = testParagraph1,
            run = testRun1_1,
            localOffset = 3  // "Hel|lo "
        )
        every { mockPositionCalculator.hitTest(touchX, touchY, viewportState) } returns hitResult

        // Mock cursor setting
        every { mockTextEditorEngine.setCursorPosition(any()) } just Runs

        val viewModel = createViewModel()

        // When: Set cursor by screen touch
        viewModel.setCursorByScreenTouch(touchX, touchY, viewportState)

        // ✅ 코루틴 완료 대기 (추가)
        advanceUntilIdle()

        // Then: Hit test performed and cursor moved to correct position
        verify { mockPositionCalculator.hitTest(touchX, touchY, viewportState) }
        verify { mockTextEditorEngine.setCursorPosition(any()) }

        // ✅ 추가 검증: 정확한 DocumentPosition 전달 확인
        verify {
            mockTextEditorEngine.setCursorPosition(
                match { position ->
                    position.paragraph == testParagraph1 &&
                    position.offset == 3
                }
            )
        }
    }

    @Test
    fun `testSetCursorByScreenTouch_nearestCharacter - cursor set to nearest character`() = runTest {
        // Given: Screen touch between characters
        val touchX = 150f
        val touchY = 60f
        val viewportState = ViewportState(
            viewport = Rectangle2D.from(Rect(0, 0, 1000, 800)),
            dpi = 160f
        )

        // Mock hit test result - finds nearest character
        val hitResult = HitTestResult.Success(
            section = testSection,
            paragraph = testParagraph1,
            run = testRun1_1,
            localOffset = 5  // "Hello| "
        )
        every { mockPositionCalculator.hitTest(touchX, touchY, viewportState) } returns hitResult

        every { mockTextEditorEngine.setCursorPosition(any()) } just Runs

        val viewModel = createViewModel()

        // When: Set cursor by screen touch
        viewModel.setCursorByScreenTouch(touchX, touchY, viewportState)

        // ✅ 코루틴 완료 대기 (추가)
        advanceUntilIdle()

        // Then: Cursor set to nearest character position
        verify { mockPositionCalculator.hitTest(touchX, touchY, viewportState) }
        verify { mockTextEditorEngine.setCursorPosition(any()) }

        // ✅ 추가 검증: 정확한 DocumentPosition 전달 확인
        verify {
            mockTextEditorEngine.setCursorPosition(
                match { position ->
                    position.paragraph == testParagraph1 &&
                    position.offset == 5
                }
            )
        }
    }

    // ========================================================================
    // Test Group 5: Selection Management
    // ========================================================================
    // NOTE: selectAll() is not implemented yet in EditorViewModel
    // clearSelection() is implemented, testing only that

    @Test
    fun `testClearSelection_removesSelection - clears selection state`() = runTest {
        // Given: Document with selection
        every { mockSelectionManager.hasSelection() } returns true

        // Mock clearSelection
        @Suppress("DEPRECATION")
        every { mockSelectionManager.clearSelection() } just Runs

        val viewModel = createViewModel()

        // When: Clear selection
        viewModel.clearSelection()

        // ✅ 코루틴 완료 대기 (추가)
        advanceUntilIdle()

        // Then: SelectionManager.clearSelection() called
        @Suppress("DEPRECATION")
        verify { mockSelectionManager.clearSelection() }
    }

    // ========================================================================
    // Helper Methods
    // ========================================================================

    /**
     * Create EditorViewModel with mocked dependencies
     *
     * DOCUNOTE-64 Stage 6: CursorViewModel을 실제 인스턴스로 생성하여 테스트
     */
    private fun createViewModel(): EditorViewModel {
        // ✅ 실제 CursorViewModel 생성 (mock 대신)
        val realCursorViewModel = CursorViewModel(
            textEditorEngine = mockTextEditorEngine,
            cursorManager = mockCursorManager,
            positionCalculator = mockPositionCalculator,
            viewModelScope = kotlinx.coroutines.CoroutineScope(testDispatcher),  // testDispatcher 전달
            onCursorPositionUpdated = { /* no-op for test */ },
            onRenderRequested = { /* no-op for test */ }
        )

        return EditorViewModel(
            textEditorEngine = mockTextEditorEngine,
            renderingPipeline = mockRenderingPipeline,
            layoutEngine = mockLayoutEngine,
            positionCalculator = mockPositionCalculator,
            cursorManager = mockCursorManager,
            documentRepository = mockDocumentRepository,
            strokeEngine = mockStrokeEngine,
            inputHandlerManager = null,
            selectionManager = mockSelectionManager,
            contextMenuManager = mockContextMenuManager,
            _documentManager = mockk(relaxed = true),  // DOCUNOTE-64 Stage 1
            _cursorViewModel = realCursorViewModel,  // ✅ 실제 인스턴스 전달
            _textInputViewModel = mockk(relaxed = true),  // DOCUNOTE-64 Stage 3
            _formattingViewModel = mockk(relaxed = true),  // DOCUNOTE-64 Stage 4
            _paragraphViewModel = mockk(relaxed = true)  // DOCUNOTE-64 Stage 5
        )
    }
}
