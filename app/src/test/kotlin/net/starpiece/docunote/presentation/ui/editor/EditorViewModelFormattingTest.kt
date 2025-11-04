package net.starpiece.docunote.presentation.ui.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.editor.CursorManager
import com.starpiece.docunote.domain.editor.SelectionManager
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.editor.model.CursorPosition
import com.starpiece.docunote.domain.editor.model.FontSize
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.handwriting.StrokeEngine
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.viewmodel.EditorViewModel
import com.starpiece.docunote.presentation.viewmodel.FormattingViewModel
import com.starpiece.docunote.ui.contextmenu.ContextMenuManager
import io.mockk.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * EditorViewModel Formatting 기능 단위 테스트 (DOCUNOTE-64 Phase 1 Stage 1)
 *
 * P0 Critical - Text Formatting 기능 검증
 *
 * 검증 항목:
 * 1. 기본 서식 (toggleBold, toggleItalic, toggleUnderline)
 * 2. 폰트 설정 (setFontFamily, setFontSize)
 * 3. 서식 적용 (applyFormat)
 *
 * 테스트 케이스 총 13개:
 * - 기본 서식: 4개 (Bold, Italic, Underline, Bold with selection)
 * - 폰트 설정: 3개 (Family, Size, Family with selection)
 * - 스타일 적용: 2개 (Multiple formats, Preserve other formats)
 * - 서식 조합: 4개 (Bold+Italic, All formats, Sequential, Toggle off)
 *
 * Mocking 전략:
 * - TextEditorEngine: 서식 적용 로직 시뮬레이션
 * - SelectionManager: 선택 영역 관리
 * - LayoutEngine: 레이아웃 계산 시뮬레이션
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelFormattingTest : BaseTest() {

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

    // Real ViewModels
    private lateinit var realFormattingViewModel: FormattingViewModel

    // Test Data
    private lateinit var testDocument: Document
    private lateinit var testSection: Section
    private lateinit var testParagraph: Paragraph
    private lateinit var testRun: Run

    // Current format state (for Closure Capture pattern)
    private var currentFormat = SimpleTextFormat()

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

        // Create test document structure
        testDocument = Document(id = "doc-test")
        testSection = Section(id = "s1")
        testDocument.addSection(testSection)

        testParagraph = Paragraph(id = "p1")
        testSection.addParagraph(testParagraph)
        testRun = Run(id = "r1", text = "Test Text")
        testParagraph.addElement(testRun)

        // Configure mocks
        every { mockTextEditorEngine.getDocument() } returns testDocument
        every { mockTextEditorEngine.getCursorPosition() } returns CursorPosition(
            section = testSection,
            paragraph = testParagraph,
            offset = 0
        )
        every { mockSelectionManager.hasSelection() } returns false
        every { mockLayoutEngine.calculateLayout(any()) } just Runs
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        clearAllMocks()
        // Call BaseTest cleanup
        super.baseTearDown()
    }

    /**
     * Helper: EditorViewModel 인스턴스 생성
     */
    private fun createViewModel(): EditorViewModel {
        lateinit var viewModel: EditorViewModel

        // Create real FormattingViewModel with circular reference resolution
        realFormattingViewModel = FormattingViewModel(
            textEditorEngine = mockTextEditorEngine,
            selectionManager = mockSelectionManager,
            viewModelScope = CoroutineScope(testDispatcher),
            getCurrentFormat = { currentFormat },  // Closure Capture
            onViewStateUpdated = { format, _ ->
                if (format != null) {
                    currentFormat = format
                }
            },
            onRenderRequested = { /* no-op for test */ }
        )

        viewModel = EditorViewModel(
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
            _cursorViewModel = mockk(relaxed = true),  // DOCUNOTE-64 Stage 2
            _textInputViewModel = mockk(relaxed = true),  // DOCUNOTE-64 Stage 3
            _formattingViewModel = realFormattingViewModel,  // Real instance
            _paragraphViewModel = mockk(relaxed = true)  // DOCUNOTE-64 Stage 5
        )

        return viewModel
    }

    // =============================================================================
    // 기본 서식 테스트 (4개)
    // =============================================================================

    @Test
    fun testToggleBold_appliesFormatting() = runTest {
        // Given: ViewModel with default format (Bold off)
        val viewModel = createViewModel()
        assertThat(currentFormat.isBold).isFalse()

        // When: Toggle Bold
        viewModel.toggleBold()
        advanceUntilIdle()

        // Then: Bold is enabled
        assertThat(currentFormat.isBold).isTrue()

        // Verify: applyFormat was called on TextEditorEngine
        verify {
            mockTextEditorEngine.applyFormat(match {
                it.isBold == true
            })
        }
    }

    @Test
    fun testToggleItalic_appliesFormatting() = runTest {
        // Given: ViewModel with default format (Italic off)
        val viewModel = createViewModel()
        assertThat(currentFormat.isItalic).isFalse()

        // When: Toggle Italic
        viewModel.toggleItalic()
        advanceUntilIdle()

        // Then: Italic is enabled
        assertThat(currentFormat.isItalic).isTrue()

        // Verify: applyFormat was called on TextEditorEngine
        verify {
            mockTextEditorEngine.applyFormat(match {
                it.isItalic == true
            })
        }
    }

    @Test
    fun testToggleUnderline_appliesFormatting() = runTest {
        // Given: ViewModel with default format (Underline off)
        val viewModel = createViewModel()
        assertThat(currentFormat.isUnderline).isFalse()

        // When: Toggle Underline
        viewModel.toggleUnderline()
        advanceUntilIdle()

        // Then: Underline is enabled
        assertThat(currentFormat.isUnderline).isTrue()

        // Verify: applyFormat was called on TextEditorEngine
        verify {
            mockTextEditorEngine.applyFormat(match {
                it.isUnderline == true
            })
        }
    }

    @Test
    fun testToggleBold_withSelection_appliesFormatting() = runTest {
        // Given: ViewModel with selection active
        val viewModel = createViewModel()
        every { mockSelectionManager.hasSelection() } returns true

        // When: Toggle Bold
        viewModel.toggleBold()

        // Then: Bold format is applied
        val newFormat = viewModel.viewState.value.currentFormat
        assertThat(newFormat.isBold).isTrue()

        // Verify: applyFormat was called
        verify {
            mockTextEditorEngine.applyFormat(match {
                it.isBold == true
            })
        }
    }

    // =============================================================================
    // 폰트 설정 테스트 (3개)
    // =============================================================================

    @Test
    fun testSetFontFamily_changesFont() = runTest {
        // Given: ViewModel with default font (SANS_SERIF)
        val viewModel = createViewModel()
        assertThat(currentFormat.fontFamily).isEqualTo(FontFamily.SANS_SERIF)

        // When: Set font to SERIF
        viewModel.setFontFamily(FontFamily.SERIF)
        advanceUntilIdle()

        // Then: Font family is changed
        assertThat(currentFormat.fontFamily).isEqualTo(FontFamily.SERIF)

        // Verify: applyFormat was called with correct font
        verify {
            mockTextEditorEngine.applyFormat(match {
                it.fontFamily == FontFamily.SERIF
            })
        }
    }

    @Test
    fun testSetFontSize_changesSize() = runTest {
        // Given: ViewModel with default font size (NORMAL)
        val viewModel = createViewModel()
        assertThat(currentFormat.fontSize).isEqualTo(FontSize.NORMAL)

        // When: Set font size to LARGE
        viewModel.setFontSize(FontSize.LARGE)
        advanceUntilIdle()

        // Then: Font size is changed
        assertThat(currentFormat.fontSize).isEqualTo(FontSize.LARGE)

        // Verify: applyFormat was called with correct size
        verify {
            mockTextEditorEngine.applyFormat(match {
                it.fontSize == FontSize.LARGE
            })
        }
    }

    @Test
    fun testSetFontFamily_withSelection_changesFont() = runTest {
        // Given: ViewModel with selection active
        val viewModel = createViewModel()
        every { mockSelectionManager.hasSelection() } returns true

        // When: Set font to MONOSPACE
        viewModel.setFontFamily(FontFamily.MONOSPACE)

        // Then: Font family is changed
        val newFormat = viewModel.viewState.value.currentFormat
        assertThat(newFormat.fontFamily).isEqualTo(FontFamily.MONOSPACE)

        // Verify: applyFormat was called
        verify {
            mockTextEditorEngine.applyFormat(match {
                it.fontFamily == FontFamily.MONOSPACE
            })
        }
    }

    // =============================================================================
    // 스타일 적용 테스트 (2개)
    // =============================================================================

    @Test
    fun testApplyFormat_appliesMultipleFormats() = runTest {
        // Given: ViewModel with default format
        val viewModel = createViewModel()

        // When: Apply format with multiple properties
        val newFormat = SimpleTextFormat(
            isBold = true,
            isItalic = true,
            fontSize = FontSize.LARGE
        )
        viewModel.applyFormat(newFormat)

        // Then: All properties are applied
        val appliedFormat = viewModel.viewState.value.currentFormat
        assertThat(appliedFormat.isBold).isTrue()
        assertThat(appliedFormat.isItalic).isTrue()
        assertThat(appliedFormat.fontSize).isEqualTo(FontSize.LARGE)

        // Verify: applyFormat was called with exact format
        verify {
            mockTextEditorEngine.applyFormat(newFormat)
        }
    }

    @Test
    fun testApplyFormat_preservesOtherFormats() = runTest {
        // Given: ViewModel with some formatting applied
        val viewModel = createViewModel()
        viewModel.toggleBold()
        viewModel.setFontSize(FontSize.LARGE)

        // When: Apply new format that changes only font family
        val newFormat = viewModel.viewState.value.currentFormat.copy(
            fontFamily = FontFamily.SERIF
        )
        viewModel.applyFormat(newFormat)

        // Then: New format is applied, other properties preserved
        val appliedFormat = viewModel.viewState.value.currentFormat
        assertThat(appliedFormat.isBold).isTrue()  // Preserved
        assertThat(appliedFormat.fontSize).isEqualTo(FontSize.LARGE)  // Preserved
        assertThat(appliedFormat.fontFamily).isEqualTo(FontFamily.SERIF)  // Changed

        // Verify: applyFormat was called
        verify(atLeast = 3) {  // toggleBold + setFontSize + applyFormat
            mockTextEditorEngine.applyFormat(any())
        }
    }

    // =============================================================================
    // 서식 조합 테스트 (4개)
    // =============================================================================

    @Test
    fun testFormattingCombination_boldItalic() = runTest {
        // Given: ViewModel with default format
        val viewModel = createViewModel()

        // When: Apply Bold and Italic together
        viewModel.toggleBold()
        advanceUntilIdle()
        viewModel.toggleItalic()
        advanceUntilIdle()

        // Then: Both formats are active
        assertThat(currentFormat.isBold).isTrue()
        assertThat(currentFormat.isItalic).isTrue()
        assertThat(currentFormat.isUnderline).isFalse()  // Not applied

        // Verify: applyFormat was called twice
        verify(exactly = 2) {
            mockTextEditorEngine.applyFormat(any())
        }
    }

    @Test
    fun testFormattingCombination_allFormats() = runTest {
        // Given: ViewModel with default format
        val viewModel = createViewModel()

        // When: Apply all formatting options
        viewModel.toggleBold()
        viewModel.toggleItalic()
        viewModel.toggleUnderline()
        viewModel.setFontFamily(FontFamily.SERIF)
        viewModel.setFontSize(FontSize.LARGE)

        // Then: All formats are active
        val format = viewModel.viewState.value.currentFormat
        assertThat(format.isBold).isTrue()
        assertThat(format.isItalic).isTrue()
        assertThat(format.isUnderline).isTrue()
        assertThat(format.fontFamily).isEqualTo(FontFamily.SERIF)
        assertThat(format.fontSize).isEqualTo(FontSize.LARGE)

        // Verify: applyFormat was called 5 times
        verify(exactly = 5) {
            mockTextEditorEngine.applyFormat(any())
        }
    }

    @Test
    fun testFormattingCombination_sequentialApplication() = runTest {
        // Given: ViewModel with default format
        val viewModel = createViewModel()

        // When: Apply formats sequentially and verify each step
        viewModel.toggleBold()
        assertThat(viewModel.viewState.value.currentFormat.isBold).isTrue()

        viewModel.setFontSize(FontSize.SMALL)
        assertThat(viewModel.viewState.value.currentFormat.fontSize).isEqualTo(FontSize.SMALL)
        assertThat(viewModel.viewState.value.currentFormat.isBold).isTrue()  // Still bold

        viewModel.toggleItalic()
        assertThat(viewModel.viewState.value.currentFormat.isItalic).isTrue()
        assertThat(viewModel.viewState.value.currentFormat.isBold).isTrue()  // Still bold
        assertThat(viewModel.viewState.value.currentFormat.fontSize).isEqualTo(FontSize.SMALL)  // Still small

        // Then: All formats are preserved through sequential operations
        val finalFormat = viewModel.viewState.value.currentFormat
        assertThat(finalFormat.isBold).isTrue()
        assertThat(finalFormat.isItalic).isTrue()
        assertThat(finalFormat.fontSize).isEqualTo(FontSize.SMALL)
    }

    @Test
    fun testFormattingCombination_toggleOff() = runTest {
        // Given: ViewModel with Bold and Italic applied
        val viewModel = createViewModel()
        viewModel.toggleBold()
        viewModel.toggleItalic()

        // Verify initial state
        assertThat(viewModel.viewState.value.currentFormat.isBold).isTrue()
        assertThat(viewModel.viewState.value.currentFormat.isItalic).isTrue()

        // When: Toggle Bold off
        viewModel.toggleBold()

        // Then: Bold is off, Italic is still on
        val format = viewModel.viewState.value.currentFormat
        assertThat(format.isBold).isFalse()
        assertThat(format.isItalic).isTrue()

        // When: Toggle Italic off
        viewModel.toggleItalic()

        // Then: Both are off
        val finalFormat = viewModel.viewState.value.currentFormat
        assertThat(finalFormat.isBold).isFalse()
        assertThat(finalFormat.isItalic).isFalse()
    }
}
