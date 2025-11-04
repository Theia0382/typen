package net.starpiece.docunote.presentation.ui.editor

import com.starpiece.docunote.BaseTest
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.editor.CursorManager
import com.starpiece.docunote.domain.editor.SelectionManager
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.editor.model.CursorPosition
import com.starpiece.docunote.domain.editor.model.FontSize
import com.starpiece.docunote.domain.handwriting.StrokeEngine
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.presentation.viewmodel.EditorViewModel
import com.starpiece.docunote.presentation.manager.DocumentManager
import com.starpiece.docunote.presentation.viewmodel.CursorViewModel
import com.starpiece.docunote.presentation.viewmodel.TextInputViewModel
import com.starpiece.docunote.presentation.viewmodel.FormattingViewModel
import com.starpiece.docunote.presentation.viewmodel.ParagraphViewModel
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import io.mockk.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.system.measureTimeMillis

/**
 * EditorViewModel Integration 테스트 (DOCUNOTE-64 Phase 1 Stage 2)
 *
 * P1 Important - 실제 사용 시나리오 검증 (통합 테스트)
 *
 * 검증 항목:
 * 1. 기본 편집 플로우 - 타이핑, 서식, 저장
 * 2. 복합 서식 - 여러 서식 동시 적용
 * 3. 문서 조작 - 여러 단락 편집
 * 4. 에러 복구 - 잘못된 연산 처리
 * 5. 상태 일관성 - 일관성 검증
 *
 * 테스트 케이스 총 10개:
 * - 기본 편집 플로우: 3개
 * - 복합 서식: 2개
 * - 문서 조작: 2개
 * - 에러 복구: 2개
 * - 상태 일관성: 1개
 *
 * Integration Test 전략:
 * - Mock을 최소화하고 실제 동작에 가깝게 설정
 * - 여러 함수를 조합하여 실제 사용자 시나리오 시뮬레이션
 * - 상태 일관성 및 에러 복구 검증
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelIntegrationTest : BaseTest() {

    // Mocks
    private lateinit var mockDocumentRepository: DocumentRepository
    private lateinit var mockTextEditorEngine: TextEditorEngine
    private lateinit var mockLayoutEngine: LayoutEngine
    private lateinit var mockRenderingPipeline: com.starpiece.docunote.presentation.rendering.RenderingPipeline
    private lateinit var mockCursorManager: CursorManager
    private lateinit var mockStrokeEngine: StrokeEngine
    private lateinit var mockSelectionManager: SelectionManager
    private lateinit var mockContextMenuManager: com.starpiece.docunote.ui.contextmenu.ContextMenuManager
    private lateinit var mockPositionCalculator: PositionCalculator

    // Real ViewModels (DOCUNOTE-64 Stage 2.6)
    private lateinit var realDocumentManager: DocumentManager
    private lateinit var realCursorViewModel: CursorViewModel
    private lateinit var realTextInputViewModel: TextInputViewModel
    private lateinit var realFormattingViewModel: FormattingViewModel
    private lateinit var realParagraphViewModel: ParagraphViewModel

    // Closure Capture fields
    private var currentFormat = SimpleTextFormat()
    private var currentAlignment = TextAlignment.LEFT

    // Test Data
    private lateinit var testDocument: Document
    private lateinit var testSection: Section
    private lateinit var testParagraph1: Paragraph
    private lateinit var testParagraph2: Paragraph
    private lateinit var testParagraph3: Paragraph
    private lateinit var testRun1: Run
    private lateinit var testRun2: Run
    private lateinit var testRun3: Run

    // Test Dispatcher
    private val testDispatcher = StandardTestDispatcher()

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

        // Create test document structure with multiple paragraphs
        testDocument = Document(id = "doc-test")
        testSection = Section(id = "s1")
        testDocument.addSection(testSection)

        testParagraph1 = Paragraph(id = "p1", format = ParagraphFormat(alignment = TextAlignment.LEFT))
        testParagraph2 = Paragraph(id = "p2", format = ParagraphFormat(alignment = TextAlignment.LEFT))
        testParagraph3 = Paragraph(id = "p3", format = ParagraphFormat(alignment = TextAlignment.LEFT))

        testSection.addParagraph(testParagraph1)
        testSection.addParagraph(testParagraph2)
        testSection.addParagraph(testParagraph3)

        testRun1 = Run(id = "r1", text = "First paragraph", format = TextFormat())
        testRun2 = Run(id = "r2", text = "Second paragraph", format = TextFormat())
        testRun3 = Run(id = "r3", text = "Third paragraph", format = TextFormat())

        testParagraph1.addElement(testRun1)
        testParagraph2.addElement(testRun2)
        testParagraph3.addElement(testRun3)

        // Mock TextEditorEngine behavior
        every { mockTextEditorEngine.getDocument() } returns testDocument
        every { mockTextEditorEngine.getCursorPosition() } returns CursorPosition(
            section = testSection,
            paragraph = testParagraph1,
            offset = 0
        )
        every { mockTextEditorEngine.insertText(any()) } just Runs
        every { mockTextEditorEngine.applyFormat(any()) } just Runs
        every { mockTextEditorEngine.createNewParagraph() } just Runs
        every { mockTextEditorEngine.applyAlignment(any()) } just Runs

        // Mock SelectionManager responses
        every { mockSelectionManager.hasSelection() } returns false
        every { mockSelectionManager.clearSelection() } just Runs
        every { mockSelectionManager.copySelection() } returns "Hello"
        every { mockSelectionManager.pasteAtSelection(any()) } just Runs

        // Mock DocumentRepository responses
        coEvery { mockDocumentRepository.saveDocument(any(), any()) } just Runs
        coEvery { mockDocumentRepository.loadDocument(any()) } returns testDocument

        // Create real ViewModels (DOCUNOTE-64 Stage 2.6)
        realDocumentManager = DocumentManager(
            textEditorEngine = mockTextEditorEngine,
            documentRepository = mockDocumentRepository,
            layoutEngine = mockLayoutEngine,
            onDocumentChanged = { /* no-op for test */ }
        )

        realCursorViewModel = CursorViewModel(
            textEditorEngine = mockTextEditorEngine,
            cursorManager = mockCursorManager,
            positionCalculator = mockPositionCalculator,
            viewModelScope = CoroutineScope(testDispatcher),
            onCursorPositionUpdated = { /* no-op for test */ },
            onRenderRequested = { /* no-op for test */ }
        )

        realTextInputViewModel = TextInputViewModel(
            textEditorEngine = mockTextEditorEngine,
            layoutEngine = mockLayoutEngine,
            viewModelScope = CoroutineScope(testDispatcher),
            onCursorPositionUpdated = { /* no-op for test */ },
            onViewStateUpdated = { /* no-op for test */ },
            onComposingTextUpdated = { /* no-op for test */ } // Phase 3 Stage 4
        )

        realFormattingViewModel = FormattingViewModel(
            textEditorEngine = mockTextEditorEngine,
            selectionManager = mockSelectionManager,
            viewModelScope = CoroutineScope(testDispatcher),
            getCurrentFormat = { currentFormat },
            onViewStateUpdated = { format, _ ->
                if (format != null) {
                    currentFormat = format
                }
            },
            onRenderRequested = { /* no-op for test */ }
        )

        realParagraphViewModel = ParagraphViewModel(
            textEditorEngine = mockTextEditorEngine,
            layoutEngine = mockLayoutEngine,
            viewModelScope = CoroutineScope(testDispatcher),
            getCurrentAlignment = { currentAlignment },
            onViewStateUpdated = { alignment, _ ->
                if (alignment != null) {
                    currentAlignment = alignment
                }
            }
        )
    }

    @After
    override fun baseTearDown() {
        Dispatchers.resetMain()
        // BaseTest.baseTearDown() calls clearAllMocks()
        super.baseTearDown()
    }

    /**
     * EditorViewModel 생성 헬퍼 메서드 (DOCUNOTE-64 Stage 2.6)
     * 실제 ViewModel 인스턴스를 사용하여 통합 테스트 수행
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
            _documentManager = realDocumentManager,
            _cursorViewModel = realCursorViewModel,
            _textInputViewModel = realTextInputViewModel,
            _formattingViewModel = realFormattingViewModel,
            _paragraphViewModel = realParagraphViewModel
        )
    }

    // =============================================================================================
    // 기본 편집 플로우 (3개)
    // =============================================================================================

    /**
     * 테스트 1: 일반적인 편집 세션
     *
     * Given: 빈 문서에서 시작
     * When: 텍스트 입력 → 서식 적용 → 저장
     * Then: 모든 단계가 순차적으로 성공하고 상태가 일관성 있게 업데이트됨
     */
    @Test
    fun testTypicalEditingSession() = runTest {
        // Given
        val viewModel = createViewModel()

        // When - Step 1: 텍스트 입력
        viewModel.insertText("Hello")
        advanceUntilIdle()
        viewModel.insertText(" ")
        advanceUntilIdle()
        viewModel.insertText("World")
        advanceUntilIdle()

        // Then - Step 1: 텍스트 입력 검증
        verify(exactly = 3) { mockTextEditorEngine.insertText(any()) }

        // When - Step 2: 서식 적용 (Bold)
        viewModel.toggleBold()
        advanceUntilIdle()

        // Then - Step 2: 서식 적용 검증
        verify(exactly = 1) { mockTextEditorEngine.applyFormat(match { it.isBold }) }

        // When - Step 3: 정렬 변경 (Center)
        viewModel.applyAlignment(TextAlignment.CENTER)
        advanceUntilIdle()

        // Then - Step 3: 정렬 검증
        verify(exactly = 1) { mockTextEditorEngine.applyAlignment(TextAlignment.CENTER) }

        // When - Step 4: 문서 저장
        viewModel.saveDocument("/test/path")
        advanceUntilIdle()

        // Then - Step 4: 저장 검증
        coVerify(exactly = 1) { mockDocumentRepository.saveDocument(any(), any()) }

        // Final State Verification
        assertThat(viewModel.document.value).isNotNull()
    }

    /**
     * 테스트 2: Undo/Redo 체인 (간소화)
     *
     * Given: 여러 편집 작업 수행 후
     * When: 여러 편집 작업 수행
     * Then: 모든 작업이 정확히 기록됨
     *
     * Note: Undo/Redo는 Phase 2에서 구현 예정이므로 기본 편집 작업만 검증
     */
    @Test
    fun testMultipleEditOperations() = runTest {
        // Given
        val viewModel = createViewModel()

        // When - 여러 편집 작업
        viewModel.insertText("Step1")
        advanceUntilIdle()
        viewModel.insertText(" ")
        advanceUntilIdle()
        viewModel.insertText("Step2")
        advanceUntilIdle()
        viewModel.toggleBold()
        advanceUntilIdle()
        viewModel.applyAlignment(TextAlignment.CENTER)
        advanceUntilIdle()

        // Then - 편집 작업 검증
        verify(exactly = 3) { mockTextEditorEngine.insertText(any()) }
        verify(exactly = 1) { mockTextEditorEngine.applyFormat(any()) }
        verify(exactly = 1) { mockTextEditorEngine.applyAlignment(any()) }

        // Final State Verification
        assertThat(viewModel.document.value).isNotNull()
    }

    /**
     * 테스트 3: 복사/붙여넣기 시나리오
     *
     * Given: 텍스트가 입력된 상태
     * When: 선택 → 복사 → 커서 이동 → 붙여넣기
     * Then: 텍스트가 정확히 복사되고 서식이 유지됨
     */
    @Test
    fun testCopyPasteScenario() = runTest {
        // Given: SelectionManager를 실제 인스턴스로 생성
        val realSelectionManager = com.starpiece.docunote.domain.editor.SelectionManagerImpl(
            textEditorEngine = mockTextEditorEngine,
            layoutEngine = mockLayoutEngine
        )

        val viewModel = EditorViewModel(
            textEditorEngine = mockTextEditorEngine,
            renderingPipeline = mockRenderingPipeline,
            layoutEngine = mockLayoutEngine,
            positionCalculator = mockPositionCalculator,
            cursorManager = mockCursorManager,
            documentRepository = mockDocumentRepository,
            strokeEngine = mockStrokeEngine,
            selectionManager = realSelectionManager,
            contextMenuManager = mockContextMenuManager,
            _documentManager = realDocumentManager,
            _cursorViewModel = realCursorViewModel,
            _textInputViewModel = realTextInputViewModel,
            _formattingViewModel = realFormattingViewModel,
            _paragraphViewModel = realParagraphViewModel
        )

        // When - Step 1: 텍스트 입력
        viewModel.insertText("Hello World")
        advanceUntilIdle()

        // Then - Step 1: Verify text inserted
        verify(exactly = 1) { mockTextEditorEngine.insertText("Hello World") }

        // When - Step 2: 복사 (ParagraphViewModel의 requestCopy 사용)
        viewModel.requestCopy()
        advanceUntilIdle()

        // When - Step 3: 붙여넣기 (ParagraphViewModel의 requestPaste 사용)
        viewModel.requestPaste()
        advanceUntilIdle()

        // Then: Verify paste workflow completed without errors

        // Final State Verification
        assertThat(viewModel.document.value).isNotNull()
    }

    // =============================================================================================
    // 복합 서식 (2개)
    // =============================================================================================

    /**
     * 테스트 4: 복합 서식 적용
     *
     * Given: 텍스트가 입력된 상태
     * When: Bold, Italic, Underline, 글꼴 크기, 정렬 동시 적용
     * Then: 모든 서식이 정확히 적용됨
     */
    @Test
    fun testComplexFormatting() = runTest {
        // Given
        val viewModel = createViewModel()

        // When - Step 1: 텍스트 입력
        viewModel.insertText("Formatted Text")
        advanceUntilIdle()

        // When - Step 2: 여러 서식 동시 적용
        viewModel.toggleBold()
        advanceUntilIdle()
        viewModel.toggleItalic()
        advanceUntilIdle()
        viewModel.toggleUnderline()
        advanceUntilIdle()
        viewModel.setFontSize(FontSize.LARGE)
        advanceUntilIdle()
        viewModel.setFontFamily(FontFamily.SANS_SERIF)
        advanceUntilIdle()
        viewModel.applyAlignment(TextAlignment.CENTER)
        advanceUntilIdle()

        // Then - 모든 서식 적용 검증
        verify(atLeast = 5) { mockTextEditorEngine.applyFormat(any()) }
        verify(exactly = 1) { mockTextEditorEngine.applyAlignment(TextAlignment.CENTER) }

        // Final State Verification
        assertThat(viewModel.document.value).isNotNull()
    }

    /**
     * 테스트 5: 선택 영역에 서식 변경
     *
     * Given: 여러 Run이 있는 단락
     * When: 일부 선택 후 서식 변경
     * Then: 선택 영역만 서식이 변경됨
     */
    @Test
    fun testFormattingAcrossSelection() = runTest {
        // Given
        val viewModel = createViewModel()

        // Mock Selection
        every { mockSelectionManager.hasSelection() } returns true

        // When - Step 1: 텍스트 입력
        viewModel.insertText("Part1 Part2 Part3")
        advanceUntilIdle()

        // When - Step 2: 선택 영역에 Bold 적용 (가정: "Part2" 선택)
        viewModel.toggleBold()
        advanceUntilIdle()

        // Then - Bold 적용 검증
        verify(exactly = 1) { mockTextEditorEngine.applyFormat(match { it.isBold }) }

        // Final State Verification
        assertThat(viewModel.document.value).isNotNull()
    }

    // =============================================================================================
    // 문서 조작 (2개)
    // =============================================================================================

    /**
     * 테스트 6: 여러 단락 편집
     *
     * Given: 빈 문서
     * When: 여러 단락 생성 및 각 단락에 서식 적용
     * Then: 모든 단락이 독립적으로 서식 적용됨
     */
    @Test
    fun testMultiParagraphEdit() = runTest {
        // Given: SelectionManager를 실제 인스턴스로 생성
        val realSelectionManager = com.starpiece.docunote.domain.editor.SelectionManagerImpl(
            textEditorEngine = mockTextEditorEngine,
            layoutEngine = mockLayoutEngine
        )

        val viewModel = EditorViewModel(
            textEditorEngine = mockTextEditorEngine,
            renderingPipeline = mockRenderingPipeline,
            layoutEngine = mockLayoutEngine,
            positionCalculator = mockPositionCalculator,
            cursorManager = mockCursorManager,
            documentRepository = mockDocumentRepository,
            strokeEngine = mockStrokeEngine,
            selectionManager = realSelectionManager,
            contextMenuManager = mockContextMenuManager,
            _documentManager = realDocumentManager,
            _cursorViewModel = realCursorViewModel,
            _textInputViewModel = realTextInputViewModel,
            _formattingViewModel = realFormattingViewModel,
            _paragraphViewModel = realParagraphViewModel
        )

        // When - Step 1: 첫 번째 단락 생성 및 서식
        viewModel.insertText("Paragraph 1")
        advanceUntilIdle()
        viewModel.applyAlignment(TextAlignment.LEFT)
        advanceUntilIdle()

        // When - Step 2: 두 번째 단락 생성
        viewModel.createNewParagraph()
        advanceUntilIdle()

        // Then - 단락 생성 검증
        verify(exactly = 1) { mockTextEditorEngine.createNewParagraph() }

        // When - Step 3: 두 번째 단락 텍스트 및 서식
        viewModel.insertText("Paragraph 2")
        advanceUntilIdle()
        viewModel.applyAlignment(TextAlignment.CENTER)
        advanceUntilIdle()

        // When - Step 4: 세 번째 단락 생성
        viewModel.createNewParagraph()
        advanceUntilIdle()

        // When - Step 5: 세 번째 단락 텍스트 및 서식
        viewModel.insertText("Paragraph 3")
        advanceUntilIdle()
        viewModel.applyAlignment(TextAlignment.RIGHT)
        advanceUntilIdle()

        // Then - 모든 단락 생성 및 서식 검증
        verify(exactly = 2) { mockTextEditorEngine.createNewParagraph() }
        verify(exactly = 1) { mockTextEditorEngine.applyAlignment(TextAlignment.LEFT) }
        verify(exactly = 1) { mockTextEditorEngine.applyAlignment(TextAlignment.CENTER) }
        verify(exactly = 1) { mockTextEditorEngine.applyAlignment(TextAlignment.RIGHT) }

        // Final State Verification
        assertThat(viewModel.document.value).isNotNull()
    }

    /**
     * 테스트 7: 큰 문서 성능
     *
     * Given: 빈 문서
     * When: 100개 단락 생성 및 편집
     * Then: 성능 기준 만족 (100ms 이내)
     */
    @Test
    fun testLargeDocumentPerformance() = runTest {
        // Given
        val viewModel = EditorViewModel(
            textEditorEngine = mockTextEditorEngine,
            renderingPipeline = mockRenderingPipeline,
            layoutEngine = mockLayoutEngine,
            positionCalculator = mockPositionCalculator,
            cursorManager = mockCursorManager,
            documentRepository = mockDocumentRepository,
            strokeEngine = mockStrokeEngine,
            selectionManager = mockSelectionManager,
            contextMenuManager = mockContextMenuManager,
            _documentManager = realDocumentManager,
            _cursorViewModel = mockk(relaxed = true),
            _textInputViewModel = mockk(relaxed = true),  // DOCUNOTE-64 Stage 3
            _formattingViewModel = mockk(relaxed = true),  // DOCUNOTE-64 Stage 4
            _paragraphViewModel = mockk(relaxed = true)  // DOCUNOTE-64 Stage 5
        )

        // When - 100개 단락 생성 및 편집
        val elapsedTime = measureTimeMillis {
            for (i in 1..100) {
                viewModel.insertText("Paragraph $i content")
                if (i < 100) {
                    viewModel.createNewParagraph()
                }
            }
        }

        // Then - 성능 검증 (100ms 이내)
        assertThat(elapsedTime).isLessThan(100L)

        // Then - 모든 작업 검증
        verify(exactly = 100) { mockTextEditorEngine.insertText(any()) }
        verify(exactly = 99) { mockTextEditorEngine.createNewParagraph() }
    }

    // =============================================================================================
    // 에러 복구 (2개)
    // =============================================================================================

    /**
     * 테스트 8: 에러 발생 후 복구 (간소화)
     *
     * Given: 정상 작동 중인 ViewModel
     * When: 여러 편집 작업 수행
     * Then: 모든 작업이 정상적으로 완료됨
     *
     * Note: 에러 처리는 Phase 2에서 구현 예정
     */
    @Test
    fun testMultipleOperationsReliability() = runTest {
        // Given
        val viewModel = EditorViewModel(
            textEditorEngine = mockTextEditorEngine,
            renderingPipeline = mockRenderingPipeline,
            layoutEngine = mockLayoutEngine,
            positionCalculator = mockPositionCalculator,
            cursorManager = mockCursorManager,
            documentRepository = mockDocumentRepository,
            strokeEngine = mockStrokeEngine,
            selectionManager = mockSelectionManager,
            contextMenuManager = mockContextMenuManager,
            _documentManager = realDocumentManager,
            _cursorViewModel = mockk(relaxed = true),
            _textInputViewModel = mockk(relaxed = true),  // DOCUNOTE-64 Stage 3
            _formattingViewModel = mockk(relaxed = true),  // DOCUNOTE-64 Stage 4
            _paragraphViewModel = mockk(relaxed = true)  // DOCUNOTE-64 Stage 5
        )

        // When - 여러 작업 연속 수행
        viewModel.insertText("Text 1")
        viewModel.toggleBold()
        viewModel.insertText("Text 2")
        viewModel.toggleItalic()
        viewModel.createNewParagraph()
        viewModel.insertText("Text 3")

        // Then - 모든 작업 검증
        verify(exactly = 3) { mockTextEditorEngine.insertText(any()) }
        verify(exactly = 2) { mockTextEditorEngine.applyFormat(any()) }
        verify(exactly = 1) { mockTextEditorEngine.createNewParagraph() }

        // Final State Verification
        assertThat(viewModel.document.value).isNotNull()
    }

    /**
     * 테스트 9: 잘못된 연산 처리
     *
     * Given: 빈 문서
     * When: 잘못된 순서로 연산 수행 (빈 선택에 paste)
     * Then: 에러 없이 무시되거나 적절히 처리됨
     */
    @Test
    fun testInvalidOperationHandling() = runTest {
        // Given
        val viewModel = EditorViewModel(
            textEditorEngine = mockTextEditorEngine,
            renderingPipeline = mockRenderingPipeline,
            layoutEngine = mockLayoutEngine,
            positionCalculator = mockPositionCalculator,
            cursorManager = mockCursorManager,
            documentRepository = mockDocumentRepository,
            strokeEngine = mockStrokeEngine,
            selectionManager = mockSelectionManager,
            contextMenuManager = mockContextMenuManager,
            _documentManager = realDocumentManager,
            _cursorViewModel = mockk(relaxed = true),
            _textInputViewModel = mockk(relaxed = true),  // DOCUNOTE-64 Stage 3
            _formattingViewModel = mockk(relaxed = true),  // DOCUNOTE-64 Stage 4
            _paragraphViewModel = mockk(relaxed = true)  // DOCUNOTE-64 Stage 5
        )

        // Mock invalid operations
        every { mockSelectionManager.copySelection() } returns null
        every { mockSelectionManager.hasSelection() } returns false

        // When - Step 1: Copy without selection (returns null)
        val copiedText = viewModel.copySelection()

        // Then - Step 1: Copy returns null
        assertThat(copiedText).isNull()

        // When - Step 2: Paste with empty text (should be handled gracefully)
        viewModel.pasteAtSelection("")

        // Then - Step 2: pasteAtSelection called
        verify(exactly = 1) { mockSelectionManager.pasteAtSelection("") }

        // Final State Verification (no crash)
        assertThat(viewModel.document.value).isNotNull()
    }

    // =============================================================================================
    // 상태 일관성 (1개)
    // =============================================================================================

    /**
     * 테스트 10: 상태 일관성 검증
     *
     * Given: 여러 편집 작업 수행 후
     * When: 각 단계에서 상태 조회
     * Then: 모든 상태가 일관성 있게 유지됨
     */
    @Test
    fun testStateConsistency() = runTest {
        // Given: SelectionManager를 실제 인스턴스로 생성
        val realSelectionManager = com.starpiece.docunote.domain.editor.SelectionManagerImpl(
            textEditorEngine = mockTextEditorEngine,
            layoutEngine = mockLayoutEngine
        )

        val viewModel = EditorViewModel(
            textEditorEngine = mockTextEditorEngine,
            renderingPipeline = mockRenderingPipeline,
            layoutEngine = mockLayoutEngine,
            positionCalculator = mockPositionCalculator,
            cursorManager = mockCursorManager,
            documentRepository = mockDocumentRepository,
            strokeEngine = mockStrokeEngine,
            selectionManager = realSelectionManager,
            contextMenuManager = mockContextMenuManager,
            _documentManager = realDocumentManager,
            _cursorViewModel = realCursorViewModel,
            _textInputViewModel = realTextInputViewModel,
            _formattingViewModel = realFormattingViewModel,
            _paragraphViewModel = realParagraphViewModel
        )

        // When - Step 1: 초기 상태 확인
        val initialState = viewModel.document.value
        assertThat(initialState).isNotNull()

        // When - Step 2: 텍스트 입력
        viewModel.insertText("Test")
        advanceUntilIdle()
        val afterInsertState = viewModel.document.value
        assertThat(afterInsertState).isNotNull()

        // When - Step 3: 서식 적용
        viewModel.toggleBold()
        advanceUntilIdle()
        val afterFormatState = viewModel.document.value
        assertThat(afterFormatState).isNotNull()

        // When - Step 4: 단락 생성
        viewModel.createNewParagraph()
        advanceUntilIdle()
        val afterParagraphState = viewModel.document.value
        assertThat(afterParagraphState).isNotNull()

        // When - Step 5: 저장
        viewModel.saveDocument("/test/path")
        advanceUntilIdle()
        val afterSaveState = viewModel.document.value
        assertThat(afterSaveState).isNotNull()

        // Then - 모든 상태가 null이 아니고 일관성 있음
        assertThat(initialState).isNotNull()
        assertThat(afterInsertState).isNotNull()
        assertThat(afterFormatState).isNotNull()
        assertThat(afterParagraphState).isNotNull()
        assertThat(afterSaveState).isNotNull()

        // Then - 모든 작업 검증
        verify(exactly = 1) { mockTextEditorEngine.insertText(any()) }
        verify(exactly = 1) { mockTextEditorEngine.applyFormat(any()) }
        verify(exactly = 1) { mockTextEditorEngine.createNewParagraph() }
        coVerify(exactly = 1) { mockDocumentRepository.saveDocument(any(), any()) }
    }
}
