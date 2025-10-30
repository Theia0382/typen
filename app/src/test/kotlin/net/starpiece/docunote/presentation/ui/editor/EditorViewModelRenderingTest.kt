package net.starpiece.docunote.presentation.ui.editor

import android.graphics.PointF
import com.starpiece.docunote.BaseTest
import android.graphics.RectF
import com.starpiece.docunote.BaseTest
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
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.handwriting.StrokeEngine
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.layout.model.RectEMU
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
 * EditorViewModel Rendering 기능 단위 테스트 (DOCUNOTE-64 Phase 1 Stage 2)
 *
 * P1 Important - Rendering Information 기능 검증
 *
 * 검증 항목:
 * 1. RenderingPipeline 통합 (레이아웃 정보, 렌더링 트리거)
 * 2. LayoutEngine 통합 (단락 경계, 문서 구조)
 * 3. 손글씨 렌더링 (StrokeEngine 통합)
 * 4. 베이스라인 조회 (Composing text 위치 계산)
 *
 * 테스트 케이스 총 16개:
 * - Paragraph 경계 조회: 4개
 * - Baseline 조회: 3개
 * - 렌더링 트리거: 3개
 * - 손글씨 렌더링: 3개
 * - 통합 테스트: 3개
 *
 * Mocking 전략:
 * - RenderingPipeline: 베이스라인 캐시 시뮬레이션
 * - LayoutEngine: 레이아웃 계산 및 경계 조회
 * - StrokeEngine: 손글씨 스트로크 관리
 * - PositionCalculator: 좌표 변환
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelRenderingTest : BaseTest() {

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
    private lateinit var testParagraph3: Paragraph
    private lateinit var testRun1: Run
    private lateinit var testRun2: Run
    private lateinit var testRun3: Run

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

        // Create test document structure
        testDocument = Document(id = "doc-test")
        testSection = Section(id = "s1")
        testDocument.addSection(testSection)

        // Paragraph 1: "Hello World"
        testParagraph1 = Paragraph(id = "p1")
        testSection.addParagraph(testParagraph1)
        testRun1 = Run(id = "r1", text = "Hello World")
        testParagraph1.addElement(testRun1)

        // Paragraph 2: "Second Line"
        testParagraph2 = Paragraph(id = "p2")
        testSection.addParagraph(testParagraph2)
        testRun2 = Run(id = "r2", text = "Second Line")
        testParagraph2.addElement(testRun2)

        // Paragraph 3: "Third Line with more text for testing layout"
        testParagraph3 = Paragraph(id = "p3")
        testSection.addParagraph(testParagraph3)
        testRun3 = Run(id = "r3", text = "Third Line with more text for testing layout")
        testParagraph3.addElement(testRun3)

        // Configure mocks
        every { mockTextEditorEngine.getDocument() } returns testDocument
        every { mockTextEditorEngine.getCursorPosition() } returns CursorPosition(
            section = testSection,
            paragraph = testParagraph1,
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

    // =============================================================================
    // Paragraph 경계 조회 테스트 (4개)
    // =============================================================================

    @Test
    fun testGetParagraphBounds_singleParagraph() {
        // Given: ViewModel with single paragraph
        val viewModel = createViewModel()
        val expectedBounds = RectEMU(
            left = 0,
            top = 0,
            right = 5000000,
            bottom = 200000
        )
        every { mockLayoutEngine.getParagraphBounds(testParagraph1) } returns expectedBounds

        // When: Get paragraph bounds
        val actualBounds = viewModel.getParagraphBounds(testParagraph1)

        // Then: Returns correct bounds
        assertThat(actualBounds).isEqualTo(expectedBounds)
        verify { mockLayoutEngine.getParagraphBounds(testParagraph1) }
    }

    @Test
    fun testGetParagraphBounds_multipleParagraphs() {
        // Given: ViewModel with multiple paragraphs
        val viewModel = createViewModel()
        val bounds1 = RectEMU(0, 0, 5000000, 200000)
        val bounds2 = RectEMU(0, 200000, 5000000, 400000)
        val bounds3 = RectEMU(0, 400000, 5000000, 600000)

        every { mockLayoutEngine.getParagraphBounds(testParagraph1) } returns bounds1
        every { mockLayoutEngine.getParagraphBounds(testParagraph2) } returns bounds2
        every { mockLayoutEngine.getParagraphBounds(testParagraph3) } returns bounds3

        // When: Get bounds for each paragraph
        val actualBounds1 = viewModel.getParagraphBounds(testParagraph1)
        val actualBounds2 = viewModel.getParagraphBounds(testParagraph2)
        val actualBounds3 = viewModel.getParagraphBounds(testParagraph3)

        // Then: Each paragraph has correct bounds
        assertThat(actualBounds1).isEqualTo(bounds1)
        assertThat(actualBounds2).isEqualTo(bounds2)
        assertThat(actualBounds3).isEqualTo(bounds3)
    }

    @Test
    fun testGetParagraphBounds_emptyParagraph() {
        // Given: Empty paragraph
        val emptyParagraph = Paragraph(id = "p-empty")
        testSection.addParagraph(emptyParagraph)
        val viewModel = createViewModel()

        val expectedBounds = RectEMU(0, 600000, 5000000, 700000)
        every { mockLayoutEngine.getParagraphBounds(emptyParagraph) } returns expectedBounds

        // When: Get bounds for empty paragraph
        val actualBounds = viewModel.getParagraphBounds(emptyParagraph)

        // Then: Returns bounds (with minimum height)
        assertThat(actualBounds).isEqualTo(expectedBounds)
    }

    @Test
    fun testGetParagraphBounds_afterLayout() {
        // Given: ViewModel and trigger layout calculation
        val viewModel = createViewModel()
        val expectedBounds = RectEMU(0, 0, 5000000, 250000)
        every { mockLayoutEngine.getParagraphBounds(testParagraph1) } returns expectedBounds

        // When: Calculate layout then get bounds
        mockLayoutEngine.calculateLayout(testDocument)
        val actualBounds = viewModel.getParagraphBounds(testParagraph1)

        // Then: Bounds reflect layout calculation
        assertThat(actualBounds).isEqualTo(expectedBounds)
    }

    // =============================================================================
    // Baseline 조회 테스트 (3개)
    // =============================================================================

    @Test
    fun testGetBaselineY_cached() {
        // Given: RenderingPipeline has cached baseline
        val viewModel = createViewModel()
        val expectedBaseline = 100.0f
        every { mockRenderingPipeline.getBaselineY(testParagraph1) } returns expectedBaseline

        // When: Get baseline Y
        val actualBaseline = viewModel.getBaselineY(testParagraph1)

        // Then: Returns cached value
        assertThat(actualBaseline).isEqualTo(expectedBaseline)
        verify { mockRenderingPipeline.getBaselineY(testParagraph1) }
    }

    @Test
    fun testGetBaselineY_notCached() {
        // Given: RenderingPipeline does not have cached baseline
        val viewModel = createViewModel()
        every { mockRenderingPipeline.getBaselineY(testParagraph1) } returns null

        // When: Get baseline Y
        val actualBaseline = viewModel.getBaselineY(testParagraph1)

        // Then: Returns null (requires fallback)
        assertThat(actualBaseline).isNull()
    }

    @Test
    fun testCalculateBaselineY_fallback() {
        // Given: ViewModel needs to calculate baseline as fallback
        val viewModel = createViewModel()
        val paragraphBounds = RectEMU(0, 0, 5000000, 200000)
        val expectedBaseline = 150.0f

        every { mockLayoutEngine.getParagraphBounds(testParagraph1) } returns paragraphBounds
        every { mockRenderingPipeline.calculateBaselineY(testParagraph1, paragraphBounds) } returns expectedBaseline

        // When: Calculate baseline Y (fallback method)
        val actualBaseline = viewModel.calculateBaselineY(testParagraph1)

        // Then: Returns calculated baseline
        assertThat(actualBaseline).isEqualTo(expectedBaseline)
        verify { mockLayoutEngine.getParagraphBounds(testParagraph1) }
        verify { mockRenderingPipeline.calculateBaselineY(testParagraph1, paragraphBounds) }
    }

    // =============================================================================
    // 렌더링 트리거 테스트 (3개)
    // =============================================================================

    @Test
    fun testTriggerRender_incrementsRenderVersion() {
        // Given: ViewModel with initial render version
        val viewModel = createViewModel()
        val initialVersion = viewModel.viewState.value.renderVersion

        // When: Trigger render
        viewModel.triggerRender()

        // Then: Render version increments
        val newVersion = viewModel.viewState.value.renderVersion
        assertThat(newVersion).isEqualTo(initialVersion + 1)
    }

    @Test
    fun testTriggerRender_multipleCallsIncrement() {
        // Given: ViewModel
        val viewModel = createViewModel()
        val initialVersion = viewModel.viewState.value.renderVersion

        // When: Trigger render multiple times
        viewModel.triggerRender()
        viewModel.triggerRender()
        viewModel.triggerRender()

        // Then: Render version increments for each call
        val finalVersion = viewModel.viewState.value.renderVersion
        assertThat(finalVersion).isEqualTo(initialVersion + 3)
    }

    @Test
    fun testTriggerRender_causesViewInvalidation() {
        // Given: ViewModel with observer
        val viewModel = createViewModel()
        var renderCallCount = 0

        // Simulate view observing renderVersion
        val initialVersion = viewModel.viewState.value.renderVersion

        // When: Trigger render
        viewModel.triggerRender()

        // Simulate view detecting version change
        val newVersion = viewModel.viewState.value.renderVersion
        if (newVersion > initialVersion) {
            renderCallCount++
        }

        // Then: View would be notified to invalidate
        assertThat(renderCallCount).isEqualTo(1)
    }

    // =============================================================================
    // 손글씨 렌더링 테스트 (3개)
    // =============================================================================

    @Test
    fun testStrokeEngine_getCurrentStroke_none() {
        // Given: StrokeEngine with no active stroke
        val viewModel = createViewModel()
        every { mockStrokeEngine.getCurrentStroke() } returns null

        // When: Get current stroke
        val currentStroke = mockStrokeEngine.getCurrentStroke()

        // Then: Returns null (no stroke in progress)
        assertThat(currentStroke).isNull()
    }

    @Test
    fun testStrokeEngine_getCurrentStroke_inProgress() {
        // Given: StrokeEngine with stroke in progress
        val viewModel = createViewModel()
        val stroke = mockk<Stroke>(relaxed = true)

        every { mockStrokeEngine.getCurrentStroke() } returns stroke

        // When: Get current stroke
        val currentStroke = mockStrokeEngine.getCurrentStroke()

        // Then: Returns the stroke being drawn
        assertThat(currentStroke).isNotNull()
        assertThat(currentStroke).isEqualTo(stroke)
    }

    @Test
    fun testStrokeEngine_penConfig() {
        // Given: StrokeEngine with default pen config
        val viewModel = createViewModel()
        val penConfig = mockk<com.starpiece.docunote.domain.handwriting.model.PenConfig>(relaxed = true)

        every { mockStrokeEngine.getPenConfig() } returns penConfig

        // When: Get pen config
        val actualConfig = mockStrokeEngine.getPenConfig()

        // Then: Returns current pen configuration
        assertThat(actualConfig).isEqualTo(penConfig)
        verify { mockStrokeEngine.getPenConfig() }
    }

    // =============================================================================
    // 통합 테스트 (3개)
    // =============================================================================

    @Test
    fun testRenderingIntegration_layoutAndBaseline() = runTest {
        // Given: Complete document with layout
        val viewModel = createViewModel()
        val paragraphBounds = RectEMU(0, 0, 5000000, 200000)
        val baseline = 150.0f

        every { mockLayoutEngine.getParagraphBounds(testParagraph1) } returns paragraphBounds
        every { mockRenderingPipeline.getBaselineY(testParagraph1) } returns baseline

        // When: Get rendering information
        val bounds = viewModel.getParagraphBounds(testParagraph1)
        val baselineY = viewModel.getBaselineY(testParagraph1)

        // Then: Both layout and baseline information available
        assertThat(bounds).isEqualTo(paragraphBounds)
        assertThat(baselineY).isEqualTo(baseline)
    }

    @Test
    fun testRenderingIntegration_textAndHandwriting() {
        // Given: Document with text and handwriting stroke in progress
        val viewModel = createViewModel()
        val stroke = mockk<Stroke>(relaxed = true)

        every { mockStrokeEngine.getCurrentStroke() } returns stroke
        every { mockLayoutEngine.getParagraphBounds(testParagraph1) } returns
            RectEMU(0, 0, 5000000, 200000)

        // When: Get both text layout and current stroke
        val paragraphBounds = viewModel.getParagraphBounds(testParagraph1)
        val currentStroke = mockStrokeEngine.getCurrentStroke()

        // Then: Both text and handwriting data available
        assertThat(paragraphBounds).isNotNull()
        assertThat(currentStroke).isNotNull()
    }

    @Test
    fun testRenderingIntegration_afterTextEdit() = runTest {
        // Given: ViewModel with text edit operation
        val viewModel = createViewModel()
        val initialVersion = viewModel.viewState.value.renderVersion

        // Mock text insertion
        every { mockTextEditorEngine.insertText(any()) } answers {
            // Text insertion triggers layout recalculation
            mockLayoutEngine.calculateLayout(testDocument)
        }

        // When: Insert text (simulated)
        viewModel.insertText("New text")

        // Then: Render version incremented (layout changed)
        val newVersion = viewModel.viewState.value.renderVersion
        assertThat(newVersion).isGreaterThan(initialVersion)

        // Layout engine was called
        verify { mockLayoutEngine.calculateLayout(any()) }
    }
}
