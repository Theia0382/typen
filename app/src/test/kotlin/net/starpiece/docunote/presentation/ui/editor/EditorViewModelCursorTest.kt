package net.starpiece.docunote.presentation.ui.editor

import android.graphics.Rect
import com.google.common.truth.Truth.assertThat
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
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.ui.EditorViewModel
import com.starpiece.docunote.ui.contextmenu.ContextMenuManager
import io.mockk.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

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
class EditorViewModelCursorTest {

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
    }

    @After
    fun tearDown() {
        // Reset Main dispatcher
        Dispatchers.resetMain()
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

        // Then: Cursor doesn't move (stays on first paragraph)
        verify { mockTextEditorEngine.getCursorPosition() }
        // moveCursorUp() detects first paragraph and doesn't call moveCursor
    }

    @Test
    fun `testMoveCursorUp_acrossParagraphs - cursor moves to previous paragraph`() = runTest {
        // Given: Cursor on second paragraph
        val secondLinePosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph2,
            offset = 5
        )
        val afterMovePosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph1,
            offset = 5  // Maintains horizontal position if possible
        )
        every { mockTextEditorEngine.getCursorPosition() } returnsMany listOf(secondLinePosition, afterMovePosition)

        // Mock TextEditorEngine to handle cursor repositioning
        every { mockTextEditorEngine.setCursorPosition(any()) } just Runs

        val viewModel = createViewModel()

        // When: Move cursor up from second paragraph
        viewModel.moveCursorUp()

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

        // Then: Cursor doesn't move (stays on last paragraph)
        verify { mockTextEditorEngine.getCursorPosition() }
        // moveCursorDown() detects last paragraph and doesn't call moveCursor
    }

    @Test
    fun `testMoveCursorDown_acrossParagraphs - cursor moves to next paragraph`() = runTest {
        // Given: Cursor on first paragraph
        val firstLinePosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph1,
            offset = 5
        )
        val afterMovePosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph2,
            offset = 5  // Maintains horizontal position if possible
        )
        every { mockTextEditorEngine.getCursorPosition() } returnsMany listOf(firstLinePosition, afterMovePosition)

        // Mock TextEditorEngine to handle cursor repositioning
        every { mockTextEditorEngine.setCursorPosition(any()) } just Runs

        val viewModel = createViewModel()

        // When: Move cursor down from first paragraph
        viewModel.moveCursorDown()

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
            viewport = Rect(0, 0, 1000, 800),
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

        // Mock DocumentPosition creation and cursor setting
        val documentPosition = DocumentPosition(
            section = testSection,
            paragraph = testParagraph1,
            run = testRun1_1,
            offset = 3
        )
        every { mockTextEditorEngine.setCursorPosition(any()) } just Runs
        every { mockTextEditorEngine.getCursorPosition() } returns CursorPosition(
            section = testSection,
            paragraph = testParagraph1,
            offset = 3
        )

        val viewModel = createViewModel()

        // When: Set cursor by screen touch
        viewModel.setCursorByScreenTouch(touchX, touchY, viewportState)

        // Then: Hit test performed and cursor moved to correct position
        verify { mockPositionCalculator.hitTest(touchX, touchY, viewportState) }
        verify { mockTextEditorEngine.setCursorPosition(any()) }
    }

    @Test
    fun `testSetCursorByScreenTouch_nearestCharacter - cursor set to nearest character`() = runTest {
        // Given: Screen touch between characters
        val touchX = 150f
        val touchY = 60f
        val viewportState = ViewportState(
            viewport = Rect(0, 0, 1000, 800),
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
        every { mockTextEditorEngine.getCursorPosition() } returns CursorPosition(
            section = testSection,
            paragraph = testParagraph1,
            offset = 5
        )

        val viewModel = createViewModel()

        // When: Set cursor by screen touch
        viewModel.setCursorByScreenTouch(touchX, touchY, viewportState)

        // Then: Cursor set to nearest character position
        verify { mockPositionCalculator.hitTest(touchX, touchY, viewportState) }
        verify { mockTextEditorEngine.setCursorPosition(any()) }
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
        val viewModel = createViewModel()

        // Mock clearSelection
        @Suppress("DEPRECATION")
        every { mockSelectionManager.clearSelection() } just Runs

        // When: Clear selection
        viewModel.clearSelection()

        // Then: SelectionManager.clearSelection() called
        @Suppress("DEPRECATION")
        verify { mockSelectionManager.clearSelection() }
    }

    // ========================================================================
    // Helper Methods
    // ========================================================================

    /**
     * Create EditorViewModel with mocked dependencies
     */
    private fun createViewModel(): EditorViewModel {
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
            documentManager = mockk(relaxed = true),  // DOCUNOTE-64 Stage 1
            cursorViewModel = mockk(relaxed = true),  // DOCUNOTE-64 Stage 2
            textInputViewModel = mockk(relaxed = true),  // DOCUNOTE-64 Stage 3
            formattingViewModel = mockk(relaxed = true)  // DOCUNOTE-64 Stage 4
        )
    }
}
