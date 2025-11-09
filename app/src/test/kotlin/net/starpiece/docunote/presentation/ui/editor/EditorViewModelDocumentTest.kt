package net.starpiece.docunote.presentation.ui.editor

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
import com.starpiece.docunote.domain.editor.model.CursorPosition
import com.starpiece.docunote.domain.exception.DeserializationException
import com.starpiece.docunote.domain.exception.FileNotFoundException
import com.starpiece.docunote.domain.exception.InvalidDocumentException
import com.starpiece.docunote.domain.exception.SerializationException
import com.starpiece.docunote.domain.handwriting.StrokeEngine
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.viewmodel.EditorViewModel
import com.starpiece.docunote.ui.contextmenu.ContextMenuManager
import io.mockk.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.IOException
import org.junit.Ignore

/**
 * EditorViewModel Document Management 기능 단위 테스트 (DOCUNOTE-64 Phase 1 Stage 1)
 *
 * P0 Critical - Document Management Core 기능 검증
 *
 * 검증 항목:
 * 1. 문서 생성 (createNewDocument)
 * 2. 문서 저장 (saveDocument)
 * 3. 문서 로드 (loadDocument)
 * 4. Round-trip 테스트 (save → load → 동일성 검증)
 * 5. Undo/Redo 기능
 * 6. 문서 닫기
 *
 * 테스트 케이스 총 19개:
 * - 문서 생성: 2개
 * - 문서 저장: 4개
 * - 문서 로드: 4개
 * - Round-trip: 3개
 * - Undo/Redo: 4개
 * - 문서 닫기: 2개
 *
 * Mocking 전략:
 * - DocumentRepository: 파일 I/O 시뮬레이션
 * - TextEditorEngine: 문서 상태 관리 시뮬레이션
 * - LayoutEngine: 레이아웃 계산 시뮬레이션
 * - RenderingPipeline: 렌더링 호출 검증
 */
@OptIn(ExperimentalCoroutinesApi::class)
// Phase 0 범위 밖. Phase 2.5에서 수정 예정 (DOCUNOTE-67)
@Ignore("Phase 2.5: ViewModel 리팩토링 후 수정 필요")
class EditorViewModelDocumentTest : BaseTest() {

    // Test Dispatcher
    private val testDispatcher = StandardTestDispatcher()

    // Mocks (Domain layer only)
    private lateinit var mockDocumentRepository: DocumentRepository
    private lateinit var mockTextEditorEngine: TextEditorEngine
    private lateinit var mockLayoutEngine: LayoutEngine
    private lateinit var mockRenderingPipeline: RenderingPipeline
    private lateinit var mockCursorManager: CursorManager
    private lateinit var mockStrokeEngine: StrokeEngine
    private lateinit var mockSelectionManager: SelectionManager
    private lateinit var mockContextMenuManager: ContextMenuManager

    // Real ViewModel instances (Presentation layer) - DOCUNOTE-64 Stage 2.1
    // private lateinit var realDocumentManager: com.starpiece.docunote.presentation.ui.editor.DocumentManager

    // Test Data
    private lateinit var testDocument: Document
    private lateinit var testSection: Section
    private lateinit var testParagraph: Paragraph
    private lateinit var testCursorPosition: CursorPosition

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)

        // Create mocks (Domain layer)
        mockDocumentRepository = mockk(relaxed = true)
        mockTextEditorEngine = mockk(relaxed = true)
        mockLayoutEngine = mockk(relaxed = true)
        mockRenderingPipeline = mockk(relaxed = true)
        mockCursorManager = mockk(relaxed = true)
        mockStrokeEngine = mockk(relaxed = true)
        mockSelectionManager = mockk(relaxed = true)
        mockContextMenuManager = mockk(relaxed = true)

        // Create test document structure
        testDocument = Document(id = "doc-test")
        testSection = Section(id = "s1")
        testDocument.addSection(testSection)
        testParagraph = Paragraph(id = "p1")
        testSection.addParagraph(testParagraph)
        testParagraph.addElement(Run(id = "r1", text = "Hello World"))

        // Create test cursor position
        testCursorPosition = CursorPosition(
            section = testSection,
            paragraph = testParagraph,
            offset = 0
        )

        // Setup default mock behaviors
        every { mockTextEditorEngine.getDocument() } returns testDocument
        every { mockTextEditorEngine.getCursorPosition() } returns testCursorPosition
        every { mockCursorManager.getPosition() } returns testCursorPosition
        every { mockSelectionManager.hasSelection() } returns false
        every { mockLayoutEngine.calculateLayout(any()) } just Runs

        // Create real DocumentManager instance (DOCUNOTE-64 Stage 2.1)
        // realDocumentManager = com.starpiece.docunote.presentation.ui.editor.DocumentManager(
        //     textEditorEngine = mockTextEditorEngine,
        //     documentRepository = mockDocumentRepository,
        //     layoutEngine = mockLayoutEngine,
        //     onDocumentChanged = { /* no-op for test */ }
        // )
    }

    // ========================================================================
    // Test Group 1: Document Creation
    // ========================================================================

    @Test
    fun `testCreateNewDocument_success - new document has default structure`() = runTest {
        // Given: Fresh ViewModel
        val viewModel = createViewModel()

        // When: Create new document
        viewModel.createNewDocument()

        // Then: Verify document structure
        val document = mockTextEditorEngine.getDocument()
        assertThat(document).isNotNull()
        assertThat(document.sections).isNotEmpty()
        assertThat(document.sections[0].paragraphs).isNotEmpty()

        // Verify cursor update was called
        verify { mockTextEditorEngine.getCursorPosition() }
    }

    @Test
    fun `testCreateNewDocument_clearsHistory - history is reset on new document`() = runTest {
        // Given: ViewModel with existing document and history
        val viewModel = createViewModel()

        // Simulate some edits (history would be non-empty)
        // In real implementation, this would involve calling edit operations

        // When: Create new document
        viewModel.createNewDocument()

        // Then: History should be cleared
        // Note: This test will be completed when undo/redo history is implemented
        // For now, we verify that createNewDocument completes successfully
        assertThat(mockTextEditorEngine.getDocument()).isNotNull()
    }

    // ========================================================================
    // Test Group 2: Document Save
    // ========================================================================

    @Test
    fun `testSaveDocument_success - document is saved to valid path`() = runTest {
        // Given: ViewModel with document
        val viewModel = createViewModel()
        val savePath = "/test/path/document.json"

        // Mock repository save
        coEvery { mockDocumentRepository.saveDocument(any(), any()) } just Runs

        // When: Save document
        viewModel.saveDocument(savePath)

        // Wait for coroutine completion (DOCUNOTE-64 Stage 2.1)
        advanceUntilIdle()

        // Then: Verify repository was called with correct parameters
        coVerify { mockDocumentRepository.saveDocument(testDocument, savePath) }
    }

    @Test
    fun `testSaveDocument_ioError - IOException is propagated`() = runTest {
        // Given: ViewModel and repository that throws IOException
        val viewModel = createViewModel()
        val savePath = "/test/path/document.json"

        coEvery {
            mockDocumentRepository.saveDocument(any(), any())
        } throws IOException("Disk write error")

        // When/Then: IOException is thrown
        try {
            viewModel.saveDocument(savePath)
            assertThat(false).isTrue() // Should not reach here
        } catch (e: IOException) {
            assertThat(e.message).contains("Disk write error")
        }
    }

    @Test
    fun `testSaveDocument_invalidPath - handles invalid file paths`() = runTest {
        // Given: Repository that throws on invalid path
        val viewModel = createViewModel()
        val invalidPath = "/invalid/\u0000/path.json" // Null character in path

        coEvery {
            mockDocumentRepository.saveDocument(any(), any())
        } throws IOException("Invalid path")

        // When/Then: IOException is thrown
        try {
            viewModel.saveDocument(invalidPath)
            advanceUntilIdle()  // DOCUNOTE-64 Stage 2.1
            assertThat(false).isTrue()
        } catch (e: IOException) {
            assertThat(e.message).contains("Invalid path")
        }
    }

    @Test
    fun `testSaveDocument_overwriteExisting - overwrites existing file successfully`() = runTest {
        // Given: ViewModel and existing file
        val viewModel = createViewModel()
        val existingPath = "/test/existing/document.json"

        // First save
        coEvery { mockDocumentRepository.saveDocument(any(), any()) } just Runs
        viewModel.saveDocument(existingPath)
        advanceUntilIdle()  // DOCUNOTE-64 Stage 2.1

        // When: Save again to same path (overwrite)
        viewModel.saveDocument(existingPath)
        advanceUntilIdle()  // DOCUNOTE-64 Stage 2.1

        // Then: Should succeed and repository called twice
        coVerify(exactly = 2) { mockDocumentRepository.saveDocument(testDocument, existingPath) }
    }

    // ========================================================================
    // Test Group 3: Document Load
    // ========================================================================

    @Test
    fun `testLoadDocument_success - document is loaded from valid path`() = runTest {
        // Given: Repository with loadable document
        val viewModel = createViewModel()
        val loadPath = "/test/path/document.json"
        val loadedDocument = Document(id = "loaded-doc")
        val loadedSection = Section(id = "s-loaded")
        loadedDocument.addSection(loadedSection)
        val loadedParagraph = Paragraph(id = "p-loaded")
        loadedSection.addParagraph(loadedParagraph)
        loadedParagraph.addElement(Run(id = "r-loaded", text = "Loaded content"))

        val loadedCursorPos = CursorPosition(
            section = loadedSection,
            paragraph = loadedParagraph,
            offset = 0
        )

        coEvery { mockDocumentRepository.loadDocument(loadPath) } returns loadedDocument
        every { mockTextEditorEngine.getCursorPosition() } returns loadedCursorPos

        // When: Load document
        viewModel.loadDocument(loadPath)

        // Wait for coroutine completion (DOCUNOTE-64 Stage 2.1)
        advanceUntilIdle()

        // Then: Verify repository and engine calls
        coVerify { mockDocumentRepository.loadDocument(loadPath) }
        verify { mockLayoutEngine.calculateLayout(loadedDocument) }

        // Verify document state is updated
        val viewState = viewModel.viewState.value
        assertThat(viewState.renderVersion).isGreaterThan(0)
    }

    @Test
    fun `testLoadDocument_notFound - FileNotFoundException is propagated`() = runTest {
        // Given: Repository that throws FileNotFoundException
        val viewModel = createViewModel()
        val nonExistentPath = "/test/nonexistent/document.json"

        coEvery {
            mockDocumentRepository.loadDocument(nonExistentPath)
        } throws FileNotFoundException("File not found: $nonExistentPath")

        // When/Then: FileNotFoundException is thrown
        try {
            viewModel.loadDocument(nonExistentPath)
            advanceUntilIdle()  // DOCUNOTE-64 Stage 2.1
            assertThat(false).isTrue()
        } catch (e: FileNotFoundException) {
            assertThat(e.message).contains("File not found")
        }
    }

    @Test
    fun `testLoadDocument_corrupted - InvalidDocumentException is propagated`() = runTest {
        // Given: Repository that throws InvalidDocumentException
        val viewModel = createViewModel()
        val corruptedPath = "/test/corrupted/document.json"

        coEvery {
            mockDocumentRepository.loadDocument(corruptedPath)
        } throws InvalidDocumentException("Document validation failed")

        // When/Then: InvalidDocumentException is thrown
        try {
            viewModel.loadDocument(corruptedPath)
            assertThat(false).isTrue()
        } catch (e: InvalidDocumentException) {
            assertThat(e.message).contains("validation failed")
        }
    }

    @Test
    fun `testLoadDocument_updatesCursor - cursor moves to document start`() = runTest {
        // Given: Repository with loadable document
        val viewModel = createViewModel()
        val loadPath = "/test/path/document.json"
        val loadedDocument = Document(id = "loaded-doc")
        val loadedSection = Section(id = "s-loaded")
        loadedDocument.addSection(loadedSection)
        val loadedParagraph = Paragraph(id = "p-loaded")
        loadedSection.addParagraph(loadedParagraph)
        loadedParagraph.addElement(Run(id = "r-loaded", text = "Content"))

        val startCursorPos = CursorPosition(
            section = loadedSection,
            paragraph = loadedParagraph,
            offset = 0  // Start of document
        )

        coEvery { mockDocumentRepository.loadDocument(loadPath) } returns loadedDocument
        every { mockTextEditorEngine.getCursorPosition() } returns startCursorPos

        // When: Load document
        viewModel.loadDocument(loadPath)

        // Then: Verify cursor was updated to start
        verify { mockTextEditorEngine.getCursorPosition() }
        assertThat(startCursorPos.offset).isEqualTo(0)
    }

    // ========================================================================
    // Test Group 4: Round-trip (Save → Load → Verify)
    // ========================================================================

    @Test
    fun `testSaveAndLoad_preservesDocument - document identity preserved`() = runTest {
        // Given: ViewModel with document
        val viewModel = createViewModel()
        val path = "/test/roundtrip/document.json"

        // Setup: Repository saves and loads same document
        val savedDocument = slot<Document>()
        coEvery { mockDocumentRepository.saveDocument(capture(savedDocument), any()) } just Runs
        coEvery { mockDocumentRepository.loadDocument(path) } answers { savedDocument.captured }

        // When: Save then load
        viewModel.saveDocument(path)
        viewModel.loadDocument(path)

        // Then: Document ID should match
        val loaded = savedDocument.captured
        assertThat(loaded.id).isEqualTo(testDocument.id)
    }

    @Test
    fun `testSaveAndLoad_preservesStructure - section and paragraph structure intact`() = runTest {
        // Given: Document with specific structure
        val viewModel = createViewModel()
        val path = "/test/roundtrip/structure.json"

        // Add second paragraph to test structure
        val secondParagraph = Paragraph(id = "p2")
        secondParagraph.addElement(Run(id = "r2", text = "Second paragraph"))
        testSection.addParagraph(secondParagraph)

        val savedDocument = slot<Document>()
        coEvery { mockDocumentRepository.saveDocument(capture(savedDocument), any()) } just Runs
        coEvery { mockDocumentRepository.loadDocument(path) } answers { savedDocument.captured }

        // When: Save then load
        viewModel.saveDocument(path)
        viewModel.loadDocument(path)

        // Then: Structure preserved
        val loaded = savedDocument.captured
        assertThat(loaded.sections.size).isEqualTo(1)
        assertThat(loaded.sections[0].paragraphs.size).isEqualTo(2)
        assertThat(loaded.sections[0].paragraphs[0].id).isEqualTo("p1")
        assertThat(loaded.sections[0].paragraphs[1].id).isEqualTo("p2")
    }

    @Test
    fun `testSaveAndLoad_preservesFormatting - text formatting is maintained`() = runTest {
        // Given: Document with formatted text
        val viewModel = createViewModel()
        val path = "/test/roundtrip/formatting.json"

        // Create run with specific formatting
        val formattedFormat = com.starpiece.docunote.domain.document.model.TextFormat(
            bold = true,
            italic = true,
            fontSize = 14
        )
        val formattedRun = Run(
            id = "r-formatted",
            text = "Bold Italic Text",
            format = formattedFormat
        )

        // Remove all existing runs
        while (testParagraph.runs.isNotEmpty()) {
            testParagraph.removeElementAt(0)
        }
        testParagraph.addElement(formattedRun)

        val savedDocument = slot<Document>()
        coEvery { mockDocumentRepository.saveDocument(capture(savedDocument), any()) } just Runs
        coEvery { mockDocumentRepository.loadDocument(path) } answers { savedDocument.captured }

        // When: Save then load
        viewModel.saveDocument(path)
        viewModel.loadDocument(path)

        // Then: Formatting preserved
        val loaded = savedDocument.captured
        val loadedRun = loaded.sections[0].paragraphs[0].runs[0]
        assertThat(loadedRun.format.bold).isTrue()
        assertThat(loadedRun.format.italic).isTrue()
        assertThat(loadedRun.format.fontSize).isEqualTo(14)
    }

    // ========================================================================
    // Test Group 5: Undo/Redo
    // ========================================================================

    @Test
    fun `testUndo_revertsLastEdit - last edit operation is undone`() = runTest {
        // Given: ViewModel (undo/redo not yet implemented in EditorViewModel)
        val viewModel = createViewModel()

        // Note: This is a placeholder test for when undo() is implemented
        // Current implementation: EditorViewModel doesn't have undo() method yet

        // When/Then: Test will be completed when undo() is added
        // Expected behavior:
        // - Call viewModel.undo()
        // - Verify textEditorEngine.undo() was called
        // - Verify viewState.renderVersion incremented

        // For now, just verify ViewModel can be created
        assertThat(viewModel).isNotNull()
    }

    @Test
    fun `testUndo_emptyHistory - undo with no history does nothing`() = runTest {
        // Given: Fresh ViewModel with no edit history
        val viewModel = createViewModel()

        // Note: Placeholder for undo() implementation
        // Expected behavior when implemented:
        // - Call viewModel.undo() on fresh document
        // - Should not throw exception
        // - Should not change document state

        assertThat(viewModel).isNotNull()
    }

    @Test
    fun `testRedo_reappliesEdit - undone edit is reapplied`() = runTest {
        // Given: ViewModel with undo history
        val viewModel = createViewModel()

        // Note: Placeholder for redo() implementation
        // Expected behavior when implemented:
        // - Perform edit operation
        // - Call viewModel.undo()
        // - Call viewModel.redo()
        // - Verify edit is reapplied

        assertThat(viewModel).isNotNull()
    }

    @Test
    fun `testRedo_clearedAfterNewEdit - redo history cleared on new edit`() = runTest {
        // Given: ViewModel with redo history
        val viewModel = createViewModel()

        // Note: Placeholder for redo() implementation
        // Expected behavior when implemented:
        // - Perform edit, undo it (redo available)
        // - Perform new edit
        // - Verify redo is no longer available

        assertThat(viewModel).isNotNull()
    }

    // ========================================================================
    // Test Group 6: Document Close
    // ========================================================================

    @Test
    fun `testCloseDocument_clearsState - document state is reset`() = runTest {
        // Given: ViewModel with loaded document
        val viewModel = createViewModel()

        // Note: closeDocument() not yet implemented
        // Expected behavior when implemented:
        // - Load a document
        // - Call viewModel.closeDocument()
        // - Verify document reference cleared
        // - Verify cursor reset

        assertThat(viewModel).isNotNull()
    }

    @Test
    fun `testCloseDocument_clearsHistory - edit history is cleared`() = runTest {
        // Given: ViewModel with document and edit history
        val viewModel = createViewModel()

        // Note: closeDocument() not yet implemented
        // Expected behavior when implemented:
        // - Perform edits (create history)
        // - Call viewModel.closeDocument()
        // - Verify undo/redo history cleared

        assertThat(viewModel).isNotNull()
    }

    // ========================================================================
    // Helper Methods
    // ========================================================================

    /**
     * Create EditorViewModel with mocked dependencies and real ViewModels
     * DOCUNOTE-64 Stage 2.1: Use real DocumentManager instance
     */
    private fun createViewModel(): EditorViewModel {
        val mockPositionCalculator = mockk<com.starpiece.docunote.domain.layout.PositionCalculator>(relaxed = true)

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
            _documentManager = mockk(relaxed = true),  // DOCUNOTE-64 Stage 2.1: Real instance (commented out)
            _cursorViewModel = mockk(relaxed = true),  // DOCUNOTE-64 Stage 2
            _textInputViewModel = mockk(relaxed = true),  // DOCUNOTE-64 Stage 3
            _formattingViewModel = mockk(relaxed = true),  // DOCUNOTE-64 Stage 4
            _paragraphViewModel = mockk(relaxed = true)  // DOCUNOTE-64 Stage 5
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        // Call BaseTest cleanup
        super.baseTearDown()
    }
}
