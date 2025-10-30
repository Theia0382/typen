package com.starpiece.docunote.presentation.ui

import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.editor.SelectionManager
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.editor.model.Selection
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.layout.HitTestResult
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.layout.ViewportState
import com.starpiece.docunote.BaseTest
import io.mockk.*
import com.starpiece.docunote.BaseTest
import kotlinx.coroutines.Dispatchers
import com.starpiece.docunote.BaseTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import com.starpiece.docunote.BaseTest
import kotlinx.coroutines.test.StandardTestDispatcher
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
import org.junit.Rule
import com.starpiece.docunote.BaseTest
import org.junit.Test
import com.starpiece.docunote.BaseTest

/**
 * EditorViewModel.updateSelection() Phase 1 수정 테스트
 *
 * DOCUNOTE-33 - Context Menu 미표시 문제 해결
 * Phase 1: 좌표 불변 시 선택 유지 로직 검증
 *
 * 테스트 범위:
 * - 좌표 불변 시 선택 유지
 * - 좌표 변경 시 선택 재계산
 * - Paragraph 변경 시 선택 재계산
 * - Offset 변경 시 선택 재계산
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelUpdateSelectionTest : BaseTest() {

    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    private val testDispatcher = StandardTestDispatcher()

    private lateinit var viewModel: EditorViewModel
    private lateinit var textEditorEngine: TextEditorEngine
    private lateinit var selectionManager: SelectionManager
    private lateinit var positionCalculator: PositionCalculator
    private lateinit var viewportState: ViewportState
    private lateinit var renderingPipeline: com.starpiece.docunote.presentation.rendering.RenderingPipeline
    private lateinit var layoutEngine: com.starpiece.docunote.domain.layout.LayoutEngine
    private lateinit var cursorManager: com.starpiece.docunote.domain.editor.CursorManager
    private lateinit var documentRepository: com.starpiece.docunote.domain.document.repository.DocumentRepository
    private lateinit var strokeEngine: com.starpiece.docunote.domain.handwriting.StrokeEngine
    private lateinit var contextMenuManager: com.starpiece.docunote.ui.contextmenu.ContextMenuManager

    private lateinit var paragraph0: Paragraph
    private lateinit var paragraph1: Paragraph
    private lateinit var section: Section

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)

        // Setup test paragraphs
        section = Section()

        paragraph0 = Paragraph()
        paragraph0.addElement(Run(text = "Hello World"))
        paragraph0.parentSection = section

        paragraph1 = Paragraph()
        paragraph1.addElement(Run(text = "Second paragraph"))
        paragraph1.parentSection = section

        // Mock dependencies
        textEditorEngine = mockk(relaxed = true)
        selectionManager = mockk(relaxed = true)
        positionCalculator = mockk(relaxed = true)
        viewportState = mockk(relaxed = true)
        renderingPipeline = mockk(relaxed = true)
        layoutEngine = mockk(relaxed = true)
        cursorManager = mockk(relaxed = true)
        documentRepository = mockk(relaxed = true)
        strokeEngine = mockk(relaxed = true)
        contextMenuManager = mockk(relaxed = true)

        // Mock cursorManager.getCursorPosition() to return valid position
        every { textEditorEngine.getCursorPosition() } returns com.starpiece.docunote.domain.editor.model.CursorPosition(
            section = section,
            paragraph = paragraph0,
            offset = 0
        )

        // Create ViewModel with all required dependencies
        val mockDocumentManager = mockk<com.starpiece.docunote.presentation.ui.editor.DocumentManager>(relaxed = true)
        viewModel = EditorViewModel(
            textEditorEngine = textEditorEngine,
            renderingPipeline = renderingPipeline,
            layoutEngine = layoutEngine,
            positionCalculator = positionCalculator,
            cursorManager = cursorManager,
            documentRepository = documentRepository,
            strokeEngine = strokeEngine,
            inputHandlerManager = null,
            selectionManager = selectionManager,
            contextMenuManager = contextMenuManager,
            documentManager = mockDocumentManager,  // DOCUNOTE-64 Stage 1
            cursorViewModel = mockk(relaxed = true),  // DOCUNOTE-64 Stage 2
            textInputViewModel = mockk(relaxed = true),  // DOCUNOTE-64 Stage 3
            formattingViewModel = mockk(relaxed = true),  // DOCUNOTE-64 Stage 4
            paragraphViewModel = mockk(relaxed = true)  // DOCUNOTE-64 Stage 5
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        // Call BaseTest cleanup
        super.baseTearDown()
    }

    /**
     * Test Case 1: 좌표 불변 시 선택 유지
     *
     * Given: Word Selection이 [0, 5) 범위로 설정됨
     * When: 동일한 좌표(paragraph=0, offset=0)로 updateSelection 호출
     * Then: selectionManager.setSelection()이 호출되지 않음 (선택 유지)
     */
    @Test
    fun `updateSelection should preserve selection when position unchanged`() = runTest {
        // Given
        val initialSelection = Selection(
            paragraph = paragraph0,
            startOffset = 0,
            endOffset = 5
        )
        every { selectionManager.getSelection() } returns initialSelection

        val hitTestResult = HitTestResult.Success(
            paragraph = paragraph0,
            run = paragraph0.runs[0],
            localOffset = 0,
            section = section
        )
        every { positionCalculator.hitTest(400f, 800f, viewportState) } returns hitTestResult

        // When: 동일한 좌표로 updateSelection 호출
        viewModel.updateSelection(
            screenX = 400f,
            screenY = 800f,
            positionCalculator = positionCalculator,
            viewportState = viewportState
        )

        testDispatcher.scheduler.advanceUntilIdle()

        // Then: setSelection()이 호출되지 않음 (좌표 불변으로 조기 반환)
        verify(exactly = 0) { selectionManager.setSelection(any(), any(), any()) }
    }

    /**
     * Test Case 2: 좌표 변경 시 선택 재계산
     *
     * Given: Word Selection이 [0, 5) 범위로 설정됨
     * When: 다른 offset(offset=7)로 updateSelection 호출
     * Then: selectionManager.setSelection()이 새 offset으로 호출됨
     */
    @Test
    fun `updateSelection should recalculate selection when position changed`() = runTest {
        // Given
        val initialSelection = Selection(
            paragraph = paragraph0,
            startOffset = 0,
            endOffset = 5
        )
        every { selectionManager.getSelection() } returns initialSelection

        val hitTestResult = HitTestResult.Success(
            paragraph = paragraph0,
            run = paragraph0.runs[0],
            localOffset = 7,  // 변경된 offset
            section = section
        )
        every { positionCalculator.hitTest(500f, 800f, viewportState) } returns hitTestResult

        // When: 다른 좌표로 updateSelection 호출
        viewModel.updateSelection(
            screenX = 500f,
            screenY = 800f,
            positionCalculator = positionCalculator,
            viewportState = viewportState
        )

        testDispatcher.scheduler.advanceUntilIdle()

        // Then: setSelection()이 새 endOffset으로 호출됨
        verify(exactly = 1) {
            selectionManager.setSelection(
                paragraph = paragraph0,
                startOffset = 0,
                endOffset = 7
            )
        }
    }

    /**
     * Test Case 3: Paragraph 변경 시 선택 재계산 (Phase 2 제약으로 실패)
     *
     * Given: Word Selection이 paragraph0에 설정됨
     * When: 다른 Paragraph(paragraph1)로 updateSelection 호출
     * Then: Phase 2 제약으로 인해 선택 업데이트 안 됨
     */
    @Test
    fun `updateSelection should not update when paragraph changed due to Phase 2 constraint`() = runTest {
        // Given
        val initialSelection = Selection(
            paragraph = paragraph0,
            startOffset = 0,
            endOffset = 5
        )
        every { selectionManager.getSelection() } returns initialSelection

        val hitTestResult = HitTestResult.Success(
            paragraph = paragraph1,  // 다른 Paragraph
            run = paragraph1.runs[0],
            localOffset = 0,
            section = section
        )
        every { positionCalculator.hitTest(400f, 1000f, viewportState) } returns hitTestResult

        // When: 다른 Paragraph로 이동
        viewModel.updateSelection(
            screenX = 400f,
            screenY = 1000f,
            positionCalculator = positionCalculator,
            viewportState = viewportState
        )

        testDispatcher.scheduler.advanceUntilIdle()

        // Then: Phase 2 제약으로 선택 업데이트 안 됨
        verify(exactly = 0) { selectionManager.setSelection(any(), any(), any()) }
    }

    /**
     * Test Case 4: Offset 변경 시 선택 재계산
     *
     * Given: Word Selection이 [0, 5) 범위로 설정됨
     * When: 동일 Paragraph 내에서 다른 offset(offset=3)로 updateSelection 호출
     * Then: selectionManager.setSelection()이 새 endOffset으로 호출됨
     */
    @Test
    fun `updateSelection should recalculate when offset changed within same paragraph`() = runTest {
        // Given
        val initialSelection = Selection(
            paragraph = paragraph0,
            startOffset = 0,
            endOffset = 5
        )
        every { selectionManager.getSelection() } returns initialSelection

        val hitTestResult = HitTestResult.Success(
            paragraph = paragraph0,
            run = paragraph0.runs[0],
            localOffset = 3,  // 다른 offset
            section = section
        )
        every { positionCalculator.hitTest(450f, 800f, viewportState) } returns hitTestResult

        // When: 동일 Paragraph 내에서 다른 offset으로 이동
        viewModel.updateSelection(
            screenX = 450f,
            screenY = 800f,
            positionCalculator = positionCalculator,
            viewportState = viewportState
        )

        testDispatcher.scheduler.advanceUntilIdle()

        // Then: setSelection()이 새 endOffset으로 호출됨
        verify(exactly = 1) {
            selectionManager.setSelection(
                paragraph = paragraph0,
                startOffset = 0,
                endOffset = 3
            )
        }
    }
}
