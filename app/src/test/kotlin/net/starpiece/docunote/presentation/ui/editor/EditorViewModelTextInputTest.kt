package net.starpiece.docunote.presentation.ui.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.editor.CursorManager
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.editor.SelectionManager
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.editor.model.CursorPosition
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.editor.model.DeleteDirection
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.handwriting.StrokeEngine
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.ui.EditorViewModel
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.ui.editor.DocumentManager
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.ui.contextmenu.ContextMenuManager
import com.starpiece.docunote.BaseTest
import io.mockk.*
import com.starpiece.docunote.BaseTest
import kotlinx.coroutines.Dispatchers
import com.starpiece.docunote.BaseTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import com.starpiece.docunote.BaseTest
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import com.starpiece.docunote.BaseTest
import kotlinx.coroutines.test.resetMain
import com.starpiece.docunote.BaseTest
import kotlinx.coroutines.test.runTest
import com.starpiece.docunote.BaseTest
import kotlinx.coroutines.test.setMain
import com.starpiece.docunote.BaseTest
import org.junit.After
import com.starpiece.docunote.BaseTest
import org.junit.Before
import com.starpiece.docunote.BaseTest
import org.junit.Test
import com.starpiece.docunote.BaseTest

/**
 * EditorViewModel Text Input 기능 단위 테스트 (DOCUNOTE-64 Phase 1 Stage 1)
 *
 * P0 Critical - Text Input Core 기능 검증
 *
 * 검증 항목:
 * 1. 텍스트 삽입 (insertText)
 * 2. Enter 키 처리 (createNewParagraph)
 * 3. 백스페이스 (deleteBackward)
 *
 * 테스트 케이스 총 15개:
 * - 텍스트 삽입: 7개
 * - Enter 키 처리: 4개
 * - 백스페이스: 4개
 *
 * Mocking 전략:
 * - TextEditorEngine: 텍스트 삽입/삭제 로직 시뮬레이션
 * - SelectionManager: 선택 영역 관리
 * - LayoutEngine: 레이아웃 계산 시뮬레이션
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelTextInputTest : BaseTest() {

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
    private lateinit var mockDocumentManager: DocumentManager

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
        mockDocumentManager = mockk(relaxed = true)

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
        every { mockLayoutEngine.calculateLayout(any()) } just Runs
    }

    @After
    fun tearDown() {
        // Reset Main dispatcher
        Dispatchers.resetMain()
        // Call BaseTest cleanup
        super.baseTearDown()
    }

    // ========================================================================
    // Test Group 1: Text Insertion (7 tests)
    // ========================================================================

    @Test
    fun `testInsertText_emptyRun - inserts text into empty run`() = runTest {
        // Given: Empty paragraph with empty run
        val emptyParagraph = Paragraph(id = "p-empty")
        testSection.addParagraph(emptyParagraph)
        val emptyRun = Run(id = "r-empty", text = "")
        emptyParagraph.addElement(emptyRun)

        val cursorPosition = CursorPosition(
            section = testSection,
            paragraph = emptyParagraph,
            offset = 0
        )
        every { mockTextEditorEngine.getCursorPosition() } returns cursorPosition
        every { mockTextEditorEngine.insertText(any()) } just Runs

        val viewModel = createViewModel()

        // When: Insert text into empty run
        viewModel.insertText("A")

        // Then: Verify insertText was called
        verify { mockTextEditorEngine.insertText("A") }
        verify { mockLayoutEngine.calculateLayout(testDocument) }
    }

    @Test
    fun `testInsertText_middleOfRun - inserts text in middle of run`() = runTest {
        // Given: Cursor in middle of "Hello " ("Hel|lo ")
        val cursorPosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph1,
            offset = 3  // "Hel|lo "
        )
        every { mockTextEditorEngine.getCursorPosition() } returns cursorPosition
        every { mockTextEditorEngine.insertText(any()) } just Runs

        val viewModel = createViewModel()

        // When: Insert text in middle
        viewModel.insertText("X")

        // Then: Verify insertText was called
        verify { mockTextEditorEngine.insertText("X") }
        verify { mockLayoutEngine.calculateLayout(testDocument) }
    }

    @Test
    fun `testInsertText_atRunBoundary - inserts text at run boundary`() = runTest {
        // Given: Cursor at boundary between runs ("Hello |World")
        val cursorPosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph1,
            offset = 6  // "Hello |World"
        )
        every { mockTextEditorEngine.getCursorPosition() } returns cursorPosition
        every { mockTextEditorEngine.insertText(any()) } just Runs

        val viewModel = createViewModel()

        // When: Insert text at boundary
        viewModel.insertText("X")

        // Then: Verify insertText was called
        verify { mockTextEditorEngine.insertText("X") }
        verify { mockLayoutEngine.calculateLayout(testDocument) }
    }

    @Test
    fun `testInsertText_withSelection - replaces selection with text`() = runTest {
        // Given: Selection exists (will be replaced by insertion)
        every { mockSelectionManager.hasSelection() } returns true
        val cursorPosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph1,
            offset = 3
        )
        every { mockTextEditorEngine.getCursorPosition() } returns cursorPosition
        every { mockTextEditorEngine.insertText(any()) } just Runs

        val viewModel = createViewModel()

        // When: Insert text with selection
        viewModel.insertText("X")

        // Then: Verify insertText was called (TextEditorEngine handles selection replacement)
        verify { mockTextEditorEngine.insertText("X") }
        verify { mockLayoutEngine.calculateLayout(testDocument) }
    }

    @Test
    fun `testInsertText_preservesFormatting - maintains text format`() = runTest {
        // Given: Run with bold formatting (TextFormat is immutable data class)
        testRun1_1.format = testRun1_1.format.copy(bold = true)
        val cursorPosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph1,
            offset = 3
        )
        every { mockTextEditorEngine.getCursorPosition() } returns cursorPosition
        every { mockTextEditorEngine.insertText(any()) } just Runs

        val viewModel = createViewModel()

        // When: Insert text (should preserve formatting)
        viewModel.insertText("X")

        // Then: Verify insertText was called
        // (TextEditorEngine is responsible for preserving formatting)
        verify { mockTextEditorEngine.insertText("X") }
        verify { mockLayoutEngine.calculateLayout(testDocument) }
    }

    @Test
    fun `testInsertText_multipleCharacters - inserts multiple characters`() = runTest {
        // Given: Cursor at start of paragraph
        val cursorPosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph1,
            offset = 0
        )
        every { mockTextEditorEngine.getCursorPosition() } returns cursorPosition
        every { mockTextEditorEngine.insertText(any()) } just Runs

        val viewModel = createViewModel()

        // When: Insert multiple characters
        viewModel.insertText("ABC")

        // Then: Verify insertText was called with multiple characters
        verify { mockTextEditorEngine.insertText("ABC") }
        verify { mockLayoutEngine.calculateLayout(testDocument) }
    }

    @Test
    fun `testInsertText_specialCharacters - handles special characters`() = runTest {
        // Given: Cursor at start of paragraph
        val cursorPosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph1,
            offset = 0
        )
        every { mockTextEditorEngine.getCursorPosition() } returns cursorPosition
        every { mockTextEditorEngine.insertText(any()) } just Runs

        val viewModel = createViewModel()

        // When: Insert special characters (emoji, punctuation, etc.)
        viewModel.insertText("!@#$%")

        // Then: Verify insertText was called
        verify { mockTextEditorEngine.insertText("!@#$%") }
        verify { mockLayoutEngine.calculateLayout(testDocument) }
    }

    // ========================================================================
    // Test Group 2: Enter Key Handling (4 tests)
    // ========================================================================

    @Test
    fun `testHandleEnterKey_createsParagraph - creates new paragraph`() = runTest {
        // Given: Cursor at end of paragraph
        val cursorPosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph1,
            offset = 11  // After "Hello World"
        )
        every { mockTextEditorEngine.getCursorPosition() } returns cursorPosition
        every { mockTextEditorEngine.createNewParagraph() } just Runs

        val viewModel = createViewModel()

        // When: Press Enter (insertText with "\n")
        viewModel.insertText("\n")

        // Then: Verify createNewParagraph was called
        verify { mockTextEditorEngine.createNewParagraph() }
        verify { mockLayoutEngine.calculateLayout(testDocument) }
    }

    @Test
    fun `testHandleEnterKey_splitsRun - splits run at cursor position`() = runTest {
        // Given: Cursor in middle of run ("Hel|lo ")
        val cursorPosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph1,
            offset = 3
        )
        every { mockTextEditorEngine.getCursorPosition() } returns cursorPosition
        every { mockTextEditorEngine.createNewParagraph() } just Runs

        val viewModel = createViewModel()

        // When: Press Enter in middle of run
        viewModel.insertText("\n")

        // Then: Verify createNewParagraph was called
        // (TextEditorEngine handles run splitting)
        verify { mockTextEditorEngine.createNewParagraph() }
        verify { mockLayoutEngine.calculateLayout(testDocument) }
    }

    @Test
    fun `testHandleEnterKey_atParagraphEnd - creates new paragraph at end`() = runTest {
        // Given: Cursor at end of paragraph
        val cursorPosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph1,
            offset = 11  // After "Hello World"
        )
        every { mockTextEditorEngine.getCursorPosition() } returns cursorPosition
        every { mockTextEditorEngine.createNewParagraph() } just Runs

        val viewModel = createViewModel()

        // When: Press Enter at paragraph end
        viewModel.insertText("\n")

        // Then: Verify createNewParagraph was called
        verify { mockTextEditorEngine.createNewParagraph() }
        verify { mockLayoutEngine.calculateLayout(testDocument) }
    }

    @Test
    fun `testHandleEnterKey_preservesFormatting - inherits formatting in new paragraph`() = runTest {
        // Given: Cursor in formatted run (TextFormat is immutable data class)
        testRun1_1.format = testRun1_1.format.copy(bold = true, italic = true)
        val cursorPosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph1,
            offset = 3
        )
        every { mockTextEditorEngine.getCursorPosition() } returns cursorPosition
        every { mockTextEditorEngine.createNewParagraph() } just Runs

        val viewModel = createViewModel()

        // When: Press Enter in formatted run
        viewModel.insertText("\n")

        // Then: Verify createNewParagraph was called
        // (TextEditorEngine handles formatting inheritance)
        verify { mockTextEditorEngine.createNewParagraph() }
        verify { mockLayoutEngine.calculateLayout(testDocument) }
    }

    // ========================================================================
    // Test Group 3: Backspace (4 tests)
    // ========================================================================

    @Test
    fun `testDeleteBackward_withinRun - deletes character within run`() = runTest {
        // Given: Cursor in middle of run ("Hel|lo ")
        val cursorPosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph1,
            offset = 3
        )
        every { mockTextEditorEngine.getCursorPosition() } returns cursorPosition
        every { mockTextEditorEngine.deleteText(DeleteDirection.BACKWARD) } just Runs

        val viewModel = createViewModel()

        // When: Delete backward
        viewModel.deleteText(DeleteDirection.BACKWARD)

        // Then: Verify deleteText was called
        verify { mockTextEditorEngine.deleteText(DeleteDirection.BACKWARD) }
        verify { mockLayoutEngine.calculateLayout(testDocument) }
    }

    @Test
    fun `testDeleteBackward_acrossRuns - deletes across run boundary`() = runTest {
        // Given: Cursor at start of second run ("Hello |World")
        val cursorPosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph1,
            offset = 6  // Start of "World"
        )
        every { mockTextEditorEngine.getCursorPosition() } returns cursorPosition
        every { mockTextEditorEngine.deleteText(DeleteDirection.BACKWARD) } just Runs

        val viewModel = createViewModel()

        // When: Delete backward at run boundary
        viewModel.deleteText(DeleteDirection.BACKWARD)

        // Then: Verify deleteText was called
        // (TextEditorEngine handles cross-run deletion)
        verify { mockTextEditorEngine.deleteText(DeleteDirection.BACKWARD) }
        verify { mockLayoutEngine.calculateLayout(testDocument) }
    }

    @Test
    fun `testDeleteBackward_mergeParagraphs - merges paragraphs when at start`() = runTest {
        // Given: Cursor at start of second paragraph ("|Second Line")
        val cursorPosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph2,
            offset = 0
        )
        every { mockTextEditorEngine.getCursorPosition() } returns cursorPosition
        every { mockTextEditorEngine.deleteText(DeleteDirection.BACKWARD) } just Runs

        val viewModel = createViewModel()

        // When: Delete backward at paragraph start
        viewModel.deleteText(DeleteDirection.BACKWARD)

        // Then: Verify deleteText was called
        // (TextEditorEngine handles paragraph merging)
        verify { mockTextEditorEngine.deleteText(DeleteDirection.BACKWARD) }
        verify { mockLayoutEngine.calculateLayout(testDocument) }
    }

    @Test
    fun `testDeleteBackward_withSelection - deletes selection`() = runTest {
        // Given: Selection exists
        every { mockSelectionManager.hasSelection() } returns true
        val cursorPosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph1,
            offset = 3
        )
        every { mockTextEditorEngine.getCursorPosition() } returns cursorPosition
        every { mockTextEditorEngine.deleteText(DeleteDirection.BACKWARD) } just Runs

        val viewModel = createViewModel()

        // When: Delete backward with selection
        viewModel.deleteText(DeleteDirection.BACKWARD)

        // Then: Verify deleteText was called
        // (TextEditorEngine handles selection deletion)
        verify { mockTextEditorEngine.deleteText(DeleteDirection.BACKWARD) }
        verify { mockLayoutEngine.calculateLayout(testDocument) }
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
            contextMenuManager = mockContextMenuManager
,
            documentManager = mockk(relaxed = true),  // DOCUNOTE-64 Stage 1
            cursorViewModel = mockk(relaxed = true),  // DOCUNOTE-64 Stage 2
            textInputViewModel = mockk(relaxed = true),  // DOCUNOTE-64 Stage 3
            formattingViewModel = mockk(relaxed = true),  // DOCUNOTE-64 Stage 4
            paragraphViewModel = mockk(relaxed = true)  // DOCUNOTE-64 Stage 5
        )
    }
}
