package net.starpiece.docunote.presentation.ui.editor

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
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.model.DocumentPosition
import com.starpiece.docunote.domain.handwriting.StrokeEngine
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.viewmodel.EditorViewModel
import com.starpiece.docunote.presentation.manager.DocumentManager
import com.starpiece.docunote.presentation.viewmodel.ParagraphViewModel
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
import org.junit.Ignore
import org.junit.Test
import com.starpiece.docunote.BaseTest

/**
 * EditorViewModel Paragraph 기능 단위 테스트 (DOCUNOTE-64 Phase 1 Stage 2)
 *
 * P1 Important - Paragraph Formatting 기능 검증
 *
 * 검증 항목:
 * 1. 단락 정렬 (applyAlignment) - 현재 구현됨
 * 2. 단락 들여쓰기 (setParagraphIndentation) - TODO: 미구현
 * 3. 줄 간격 (setParagraphLineSpacing) - TODO: 미구현
 * 4. 글머리 기호 (setParagraphBullet) - TODO: 미구현 (Phase 2)
 * 5. 번호 매기기 (setParagraphNumbering) - TODO: 미구현 (Phase 3)
 *
 * 테스트 케이스 총 15개:
 * - 단락 정렬: 5개 (구현됨)
 * - 단락 들여쓰기: 3개 (TODO)
 * - 줄 간격: 3개 (TODO)
 * - 글머리 기호/번호: 4개 (TODO - Phase 2/3)
 *
 * Mocking 전략:
 * - TextEditorEngine: 단락 서식 적용 로직 시뮬레이션
 * - SelectionManager: 선택 영역 관리 (여러 단락)
 * - LayoutEngine: 레이아웃 재계산 시뮬레이션
 *
 * Note: 일부 함수는 EditorViewModel에 아직 구현되지 않음.
 * 테스트는 계획된 API를 기반으로 작성하며, 함수 구현 후 활성화됩니다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelParagraphTest : BaseTest() {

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

    // Real ViewModels
    private lateinit var realParagraphViewModel: ParagraphViewModel

    // System Under Test
    private lateinit var viewModel: EditorViewModel

    // Test Data
    private lateinit var testDocument: Document
    private lateinit var testSection: Section
    private lateinit var testParagraph1: Paragraph
    private lateinit var testParagraph2: Paragraph
    private lateinit var testParagraph3: Paragraph
    private lateinit var testRun1: Run
    private lateinit var testRun2: Run
    private lateinit var testRun3: Run

    // Current alignment state (for Closure Capture pattern)
    private var currentAlignment = TextAlignment.LEFT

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
        mockDocumentManager = mockk(relaxed = true)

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

        // Mock SelectionManager behavior (no selection by default)
        every { mockSelectionManager.hasSelection() } returns false
        every { mockSelectionManager.getSelection() } returns null

        // Create ViewModel with real ParagraphViewModel using lateinit pattern
        viewModel = createViewModel()
    }

    private fun createViewModel(): EditorViewModel {
        lateinit var viewModel: EditorViewModel

        // Create real ParagraphViewModel with circular reference resolution
        realParagraphViewModel = ParagraphViewModel(
            textEditorEngine = mockTextEditorEngine,
            layoutEngine = mockLayoutEngine,
            viewModelScope = CoroutineScope(testDispatcher),
            getCurrentAlignment = { currentAlignment },  // Closure Capture
            onViewStateUpdated = { alignment, _ ->
                if (alignment != null) {
                    currentAlignment = alignment
                }
                // Trigger viewModel's state update (would happen in real implementation)
            }
        )

        // Create ViewModel with real ParagraphViewModel
        viewModel = EditorViewModel(
            documentRepository = mockDocumentRepository,
            textEditorEngine = mockTextEditorEngine,
            layoutEngine = mockLayoutEngine,
            renderingPipeline = mockRenderingPipeline,
            cursorManager = mockCursorManager,
            strokeEngine = mockStrokeEngine,
            selectionManager = mockSelectionManager,
            contextMenuManager = mockContextMenuManager,
            positionCalculator = mockPositionCalculator,
            _documentManager = mockDocumentManager,
            _cursorViewModel = mockk(relaxed = true),
            _textInputViewModel = mockk(relaxed = true),  // DOCUNOTE-64 Stage 3
            _formattingViewModel = mockk(relaxed = true),  // DOCUNOTE-64 Stage 4
            _paragraphViewModel = realParagraphViewModel  // Real instance
        )

        return viewModel
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        // Call BaseTest cleanup
        super.baseTearDown()
    }

    // ========================================
    // 1. 단락 정렬 (Paragraph Alignment) - 5개 테스트
    // ========================================

    /**
     * 테스트 1: 왼쪽 정렬 적용
     *
     * Given: 기본 정렬 상태의 단락
     * When: LEFT 정렬 적용
     * Then: TextEditorEngine.applyAlignment()이 호출되고 viewState가 업데이트됨
     */
    @Test
    fun testSetParagraphAlignment_left() = runTest {
        // Given
        val alignment = TextAlignment.LEFT
        every { mockTextEditorEngine.applyAlignment(alignment) } just Runs

        // When
        viewModel.applyAlignment(alignment)
        advanceUntilIdle()

        // Then
        verify(exactly = 1) { mockTextEditorEngine.applyAlignment(alignment) }
        verify(exactly = 1) { mockLayoutEngine.calculateLayout(any()) }

        // Verify currentAlignment field is updated (Closure Capture pattern)
        assertThat(currentAlignment).isEqualTo(TextAlignment.LEFT)
    }

    /**
     * 테스트 2: 가운데 정렬 적용
     *
     * Given: 왼쪽 정렬 상태의 단락
     * When: CENTER 정렬 적용
     * Then: 정렬이 CENTER로 변경되고 레이아웃이 재계산됨
     */
    @Test
    fun testSetParagraphAlignment_center() = runTest {
        // Given
        val alignment = TextAlignment.CENTER
        every { mockTextEditorEngine.applyAlignment(alignment) } just Runs

        // When
        viewModel.applyAlignment(alignment)
        advanceUntilIdle()

        // Then
        verify(exactly = 1) { mockTextEditorEngine.applyAlignment(TextAlignment.CENTER) }
        verify(exactly = 1) { mockLayoutEngine.calculateLayout(any()) }

        // Verify currentAlignment field is updated (Closure Capture pattern)
        assertThat(currentAlignment).isEqualTo(TextAlignment.CENTER)
    }

    /**
     * 테스트 3: 오른쪽 정렬 적용
     *
     * Given: 왼쪽 정렬 상태의 단락
     * When: RIGHT 정렬 적용
     * Then: 정렬이 RIGHT로 변경됨
     */
    @Test
    fun testSetParagraphAlignment_right() = runTest {
        // Given
        val alignment = TextAlignment.RIGHT
        every { mockTextEditorEngine.applyAlignment(alignment) } just Runs

        // When
        viewModel.applyAlignment(alignment)
        advanceUntilIdle()

        // Then
        verify(exactly = 1) { mockTextEditorEngine.applyAlignment(TextAlignment.RIGHT) }

        // Verify currentAlignment field is updated (Closure Capture pattern)
        assertThat(currentAlignment).isEqualTo(TextAlignment.RIGHT)
    }

    /**
     * 테스트 4: 양쪽 정렬 적용
     *
     * Given: 왼쪽 정렬 상태의 단락
     * When: JUSTIFY 정렬 적용
     * Then: 정렬이 JUSTIFY로 변경됨
     * Note: MVP Phase 1에서는 LEFT와 동일하게 동작할 수 있음
     */
    @Test
    fun testSetParagraphAlignment_justify() = runTest {
        // Given
        val alignment = TextAlignment.JUSTIFY
        every { mockTextEditorEngine.applyAlignment(alignment) } just Runs

        // When
        viewModel.applyAlignment(alignment)
        advanceUntilIdle()

        // Then
        verify(exactly = 1) { mockTextEditorEngine.applyAlignment(TextAlignment.JUSTIFY) }

        // Verify currentAlignment field is updated (Closure Capture pattern)
        assertThat(currentAlignment).isEqualTo(TextAlignment.JUSTIFY)
    }

    /**
     * 테스트 5: 여러 단락에 정렬 적용
     *
     * Given: 3개의 단락이 선택된 상태
     * When: CENTER 정렬 적용
     * Then: 선택된 모든 단락에 정렬이 적용됨
     *
     * Note: MVP Phase 1에서는 현재 커서 단락에만 적용될 수 있음.
     * Phase 2에서 선택 영역 지원 시 모든 선택된 단락에 적용됩니다.
     */
    @Test
    fun testSetParagraphAlignment_multipleParagraphs() = runTest {
        // Given
        val alignment = TextAlignment.CENTER
        // Note: MVP Phase 1 applies alignment only to current paragraph
        // Phase 2 will support selection-based multi-paragraph alignment
        every { mockSelectionManager.hasSelection() } returns false
        every { mockTextEditorEngine.applyAlignment(alignment) } just Runs

        // When
        viewModel.applyAlignment(alignment)
        advanceUntilIdle()

        // Then
        verify(exactly = 1) { mockTextEditorEngine.applyAlignment(TextAlignment.CENTER) }
        verify(exactly = 1) { mockLayoutEngine.calculateLayout(any()) }

        // In Phase 2, we would verify that all selected paragraphs were updated
        // For now, verify that the engine was called for the current paragraph
        // Verify currentAlignment field is updated (Closure Capture pattern)
        assertThat(currentAlignment).isEqualTo(TextAlignment.CENTER)
    }

    // ========================================
    // 2. 단락 들여쓰기 (Paragraph Indentation) - 3개 테스트
    // TODO: setParagraphIndentation() 함수 구현 후 활성화
    // ========================================

    /**
     * 테스트 6: 첫 줄 들여쓰기
     *
     * Given: 들여쓰기가 없는 단락
     * When: 첫 줄 들여쓰기 720,000 EMU (2cm) 적용
     * Then: ParagraphFormat.firstLineIndent가 720,000으로 설정됨
     */
    @Ignore("TODO: setParagraphIndentation() 함수가 EditorViewModel에 구현되지 않음")
    @Test
    fun testSetParagraphIndentation_firstLine() = runTest {
        // TODO: Implement when setParagraphIndentation() is added to EditorViewModel

        // Given
        // val firstLineIndent = 720_000 // 2cm in EMU

        // When
        // viewModel.setParagraphIndentation(firstLine = firstLineIndent)

        // Then
        // verify { mockTextEditorEngine.setParagraphIndentation(firstLine = firstLineIndent) }
        // val paragraph = mockTextEditorEngine.getCurrentPosition().paragraph
        // assertThat(paragraph.format.firstLineIndent).isEqualTo(firstLineIndent)
    }

    /**
     * 테스트 7: 내어쓰기 (Hanging Indent)
     *
     * Given: 들여쓰기가 없는 단락
     * When: 내어쓰기 -720,000 EMU (-2cm) 적용 + 왼쪽 들여쓰기 720,000 EMU
     * Then: ParagraphFormat.firstLineIndent = -720,000, leftIndent = 720,000
     */
    @Ignore("TODO: setParagraphIndentation() 함수가 EditorViewModel에 구현되지 않음")
    @Test
    fun testSetParagraphIndentation_hanging() = runTest {
        // TODO: Implement when setParagraphIndentation() is added to EditorViewModel

        // Given
        // val hangingIndent = -720_000 // -2cm
        // val leftIndent = 720_000 // 2cm

        // When
        // viewModel.setParagraphIndentation(firstLine = hangingIndent, left = leftIndent)

        // Then
        // val paragraph = mockTextEditorEngine.getCurrentPosition().paragraph
        // assertThat(paragraph.format.firstLineIndent).isEqualTo(hangingIndent)
        // assertThat(paragraph.format.leftIndent).isEqualTo(leftIndent)
    }

    /**
     * 테스트 8: 왼쪽 여백 설정
     *
     * Given: 여백이 없는 단락
     * When: 왼쪽 여백 1,440,000 EMU (4cm) 적용
     * Then: ParagraphFormat.leftIndent가 1,440,000으로 설정됨
     */
    @Ignore("TODO: setParagraphIndentation() 함수가 EditorViewModel에 구현되지 않음")
    @Test
    fun testSetParagraphIndentation_leftMargin() = runTest {
        // TODO: Implement when setParagraphIndentation() is added to EditorViewModel

        // Given
        // val leftMargin = 1_440_000 // 4cm in EMU

        // When
        // viewModel.setParagraphIndentation(left = leftMargin)

        // Then
        // val paragraph = mockTextEditorEngine.getCurrentPosition().paragraph
        // assertThat(paragraph.format.leftIndent).isEqualTo(leftMargin)
    }

    // ========================================
    // 3. 줄 간격 (Line Spacing) - 3개 테스트
    // TODO: setParagraphLineSpacing() 함수 구현 후 활성화
    // ========================================

    /**
     * 테스트 9: 1줄 간격 (Single)
     *
     * Given: 기본 줄 간격 단락
     * When: 1줄 간격 (1.0) 적용
     * Then: ParagraphFormat.lineSpacing = 1.0f
     */
    @Ignore("TODO: setParagraphLineSpacing() 함수가 EditorViewModel에 구현되지 않음")
    @Test
    fun testSetParagraphLineSpacing_single() = runTest {
        // TODO: Implement when setParagraphLineSpacing() is added to EditorViewModel

        // Given
        // val lineSpacing = 1.0f

        // When
        // viewModel.setParagraphLineSpacing(lineSpacing)

        // Then
        // val paragraph = mockTextEditorEngine.getCurrentPosition().paragraph
        // assertThat(paragraph.format.lineSpacing).isEqualTo(1.0f)
    }

    /**
     * 테스트 10: 1.5줄 간격
     *
     * Given: 기본 줄 간격 단락
     * When: 1.5줄 간격 (1.5) 적용
     * Then: ParagraphFormat.lineSpacing = 1.5f
     */
    @Ignore("TODO: setParagraphLineSpacing() 함수가 EditorViewModel에 구현되지 않음")
    @Test
    fun testSetParagraphLineSpacing_oneAndHalf() = runTest {
        // TODO: Implement when setParagraphLineSpacing() is added to EditorViewModel

        // Given
        // val lineSpacing = 1.5f

        // When
        // viewModel.setParagraphLineSpacing(lineSpacing)

        // Then
        // val paragraph = mockTextEditorEngine.getCurrentPosition().paragraph
        // assertThat(paragraph.format.lineSpacing).isEqualTo(1.5f)
    }

    /**
     * 테스트 11: 2줄 간격 (Double)
     *
     * Given: 기본 줄 간격 단락
     * When: 2줄 간격 (2.0) 적용
     * Then: ParagraphFormat.lineSpacing = 2.0f
     */
    @Ignore("TODO: setParagraphLineSpacing() 함수가 EditorViewModel에 구현되지 않음")
    @Test
    fun testSetParagraphLineSpacing_double() = runTest {
        // TODO: Implement when setParagraphLineSpacing() is added to EditorViewModel

        // Given
        // val lineSpacing = 2.0f

        // When
        // viewModel.setParagraphLineSpacing(lineSpacing)

        // Then
        // val paragraph = mockTextEditorEngine.getCurrentPosition().paragraph
        // assertThat(paragraph.format.lineSpacing).isEqualTo(2.0f)
    }

    // ========================================
    // 4. 글머리 기호/번호 매기기 - 4개 테스트
    // TODO: Phase 2/3에서 구현 예정
    // ========================================

    /**
     * 테스트 12: 원형 글머리 기호
     *
     * Given: 일반 텍스트 단락
     * When: 원형 글머리 기호 적용
     * Then: 단락에 원형 기호가 표시됨
     *
     * Note: Phase 2에서 구현 예정. ParagraphFormat에 bullet 속성 추가 필요.
     */
    @Ignore("TODO: Phase 2 - 글머리 기호 기능 구현 후 활성화")
    @Test
    fun testSetParagraphBullet_circle() = runTest {
        // TODO: Implement in Phase 2

        // Given
        // val bulletType = BulletType.CIRCLE

        // When
        // viewModel.setParagraphBullet(bulletType)

        // Then
        // val paragraph = mockTextEditorEngine.getCurrentPosition().paragraph
        // assertThat(paragraph.format.bullet).isEqualTo(bulletType)
    }

    /**
     * 테스트 13: 사각형 글머리 기호
     *
     * Given: 일반 텍스트 단락
     * When: 사각형 글머리 기호 적용
     * Then: 단락에 사각형 기호가 표시됨
     */
    @Ignore("TODO: Phase 2 - 글머리 기호 기능 구현 후 활성화")
    @Test
    fun testSetParagraphBullet_square() = runTest {
        // TODO: Implement in Phase 2

        // Given
        // val bulletType = BulletType.SQUARE

        // When
        // viewModel.setParagraphBullet(bulletType)

        // Then
        // val paragraph = mockTextEditorEngine.getCurrentPosition().paragraph
        // assertThat(paragraph.format.bullet).isEqualTo(bulletType)
    }

    /**
     * 테스트 14: 숫자 번호 매기기
     *
     * Given: 일반 텍스트 단락
     * When: 숫자 번호 매기기 적용
     * Then: 단락에 1, 2, 3... 번호가 표시됨
     *
     * Note: Phase 3에서 구현 예정. ParagraphFormat에 numbering 속성 추가 필요.
     */
    @Ignore("TODO: Phase 3 - 번호 매기기 기능 구현 후 활성화")
    @Test
    fun testSetParagraphNumbering_numeric() = runTest {
        // TODO: Implement in Phase 3

        // Given
        // val numberingType = NumberingType.NUMERIC

        // When
        // viewModel.setParagraphNumbering(numberingType)

        // Then
        // val paragraph = mockTextEditorEngine.getCurrentPosition().paragraph
        // assertThat(paragraph.format.numbering).isEqualTo(numberingType)
    }

    /**
     * 테스트 15: 알파벳 번호 매기기
     *
     * Given: 일반 텍스트 단락
     * When: 알파벳 번호 매기기 적용
     * Then: 단락에 a, b, c... 번호가 표시됨
     */
    @Ignore("TODO: Phase 3 - 번호 매기기 기능 구현 후 활성화")
    @Test
    fun testSetParagraphNumbering_alphabetic() = runTest {
        // TODO: Implement in Phase 3

        // Given
        // val numberingType = NumberingType.ALPHABETIC

        // When
        // viewModel.setParagraphNumbering(numberingType)

        // Then
        // val paragraph = mockTextEditorEngine.getCurrentPosition().paragraph
        // assertThat(paragraph.format.numbering).isEqualTo(numberingType)
    }
}
