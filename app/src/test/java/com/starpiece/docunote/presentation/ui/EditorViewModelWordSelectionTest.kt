package com.starpiece.docunote.presentation.ui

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
import com.starpiece.docunote.domain.editor.CursorManager
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.editor.SelectionManager
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.editor.SelectionManagerImpl
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.editor.TextEditorEngineImpl
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.handwriting.StrokeEngine
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.handwriting.StrokeEngineImpl
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.layout.PositionCalculatorImpl
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.ui.contextmenu.ContextMenuManager
import com.starpiece.docunote.BaseTest
import kotlinx.coroutines.Dispatchers
import com.starpiece.docunote.BaseTest
import kotlinx.coroutines.test.StandardTestDispatcher
import com.starpiece.docunote.BaseTest
import kotlinx.coroutines.test.resetMain
import com.starpiece.docunote.BaseTest
import kotlinx.coroutines.test.setMain
import com.starpiece.docunote.BaseTest
import org.junit.After
import com.starpiece.docunote.BaseTest
import org.junit.Before
import com.starpiece.docunote.BaseTest
import org.junit.Test
import com.starpiece.docunote.BaseTest
import org.mockito.Mockito.mock
import com.starpiece.docunote.BaseTest

/**
 * EditorViewModel의 findWordBoundaries() 메서드 단위 테스트 (DOCUNOTE-33 Phase 1)
 *
 * 검증 항목:
 * 1. 빈 문단에서 단어 경계 찾기
 * 2. 단어 중간에서 단어 경계 찾기
 * 3. 공백 위에서 단어 경계 찾기
 * 4. 문단 시작에서 단어 경계 찾기
 * 5. 문단 끝에서 단어 경계 찾기
 * 6. 한글 단어 경계 찾기
 * 7. 숫자 단어 경계 찾기
 * 8. 특수문자 위에서 단어 경계 찾기
 * 9. 언더스코어 포함 단어 경계 찾기
 * 10. 여러 공백 위에서 단어 경계 찾기
 */
class EditorViewModelWordSelectionTest : BaseTest() {

    private lateinit var viewModel: EditorViewModel
    private lateinit var document: Document
    private lateinit var section: Section
    private lateinit var textEditorEngine: TextEditorEngine
    private lateinit var layoutEngine: LayoutEngine
    private lateinit var positionCalculator: PositionCalculator
    private lateinit var cursorManager: CursorManager
    private lateinit var strokeEngine: StrokeEngine
    private lateinit var renderingPipeline: RenderingPipeline
    private lateinit var selectionManager: SelectionManager
    private lateinit var mockContextMenuManager: ContextMenuManager

    @Before
    fun setUp() {
        // Set up test dispatcher for coroutines
        Dispatchers.setMain(StandardTestDispatcher())

        // Create test document
        document = Document.createEmpty()
        section = document.sections.first()

        // Create real dependencies
        layoutEngine = LayoutEngineImpl()
        positionCalculator = PositionCalculatorImpl(document, 2.0f)
        cursorManager = CursorManager()
        textEditorEngine = TextEditorEngineImpl(document, positionCalculator, layoutEngine)
        strokeEngine = StrokeEngineImpl(document)

        // Mock dependencies that aren't needed for this test
        val mockDocumentRepository = mock(com.starpiece.docunote.domain.document.repository.DocumentRepository::class.java)
        val textRenderer = com.starpiece.docunote.presentation.rendering.TextRenderer(positionCalculator)
        val handwritingRenderer = HandwritingRenderer(160f)
        renderingPipeline = RenderingPipeline(
            positionCalculator = positionCalculator,
            textRenderer = textRenderer,
            handwritingRenderer = handwritingRenderer
        )
        selectionManager = SelectionManagerImpl(textEditorEngine)
        mockContextMenuManager = mock(ContextMenuManager::class.java)

        // Create ViewModel
        val mockDocumentManager = mock(com.starpiece.docunote.presentation.ui.editor.DocumentManager::class.java)
        viewModel = EditorViewModel(
            textEditorEngine = textEditorEngine,
            renderingPipeline = renderingPipeline,
            layoutEngine = layoutEngine,
            positionCalculator = positionCalculator,
            cursorManager = cursorManager,
            documentRepository = mockDocumentRepository,
            strokeEngine = strokeEngine,
            inputHandlerManager = null,
            selectionManager = selectionManager,
            contextMenuManager = mockContextMenuManager,
            documentManager = mockDocumentManager,  // DOCUNOTE-64 Stage 1
            cursorViewModel = mock(),  // DOCUNOTE-64 Stage 2
            textInputViewModel = mock(),  // DOCUNOTE-64 Stage 3
            formattingViewModel = mock(),  // DOCUNOTE-64 Stage 4
            paragraphViewModel = mock()  // DOCUNOTE-64 Stage 5
        )
    }

    @After
    fun tearDown() {
        // Reset Main dispatcher to the original Main dispatcher
        Dispatchers.resetMain()
        // Call BaseTest cleanup
        super.baseTearDown()
    }

    // Helper method to create test paragraph
    private fun createParagraph(text: String): Paragraph {
        val paragraph = Paragraph()
        if (text.isNotEmpty()) {
            paragraph.addElement(Run(text = text))
        }
        return paragraph
    }

    // ========================================================================
    // Test Cases
    // ========================================================================

    @Test
    fun `빈 문단에서 단어 경계 찾기`() {
        // Given: 빈 문단
        val paragraph = createParagraph("")

        // When: findWordBoundaries 호출
        val bounds = viewModel.findWordBoundaries(paragraph, 0)

        // Then: (0, 0) 반환
        assertThat(bounds.start).isEqualTo(0)
        assertThat(bounds.end).isEqualTo(0)
        assertThat(bounds.isEmpty()).isTrue()
    }

    @Test
    fun `단어 중간에서 단어 경계 찾기`() {
        // Given: "Hello" at offset 2
        val paragraph = createParagraph("Hello")

        // When
        val bounds = viewModel.findWordBoundaries(paragraph, 2)

        // Then: 전체 단어 선택
        assertThat(bounds.start).isEqualTo(0)
        assertThat(bounds.end).isEqualTo(5)
        assertThat(bounds.length()).isEqualTo(5)
    }

    @Test
    fun `공백 위에서 단어 경계 찾기`() {
        // Given: "Hello World" at offset 5 (space)
        val paragraph = createParagraph("Hello World")

        // When
        val bounds = viewModel.findWordBoundaries(paragraph, 5)

        // Then: 공백 하나 선택
        assertThat(bounds.start).isEqualTo(5)
        assertThat(bounds.end).isEqualTo(6)
    }

    @Test
    fun `문단 시작에서 단어 경계 찾기`() {
        // Given: "Hello" at offset 0
        val paragraph = createParagraph("Hello")

        // When
        val bounds = viewModel.findWordBoundaries(paragraph, 0)

        // Then: 첫 단어 전체 선택
        assertThat(bounds.start).isEqualTo(0)
        assertThat(bounds.end).isEqualTo(5)
    }

    @Test
    fun `문단 끝에서 단어 경계 찾기`() {
        // Given: "Hello" at offset 5 (end)
        val paragraph = createParagraph("Hello")

        // When: offset이 length와 같음 (out of bounds)
        // Note: offset 5 is at the end, which is out of bounds for a 5-character string
        val bounds = viewModel.findWordBoundaries(paragraph, 5)

        // Then: 마지막 문자 하나 선택 (bounds는 clamped)
        assertThat(bounds.start).isLessThan(bounds.end)
        // The implementation should handle this gracefully
    }

    @Test
    fun `한글 단어 경계 찾기`() {
        // Given: "안녕하세요" at offset 2
        val paragraph = createParagraph("안녕하세요")

        // When
        val bounds = viewModel.findWordBoundaries(paragraph, 2)

        // Then: 전체 한글 단어 선택 (isLetterOrDigit supports Korean)
        assertThat(bounds.start).isEqualTo(0)
        assertThat(bounds.end).isEqualTo(5)
    }

    @Test
    fun `숫자 단어 경계 찾기`() {
        // Given: "123" at offset 1
        val paragraph = createParagraph("123")

        // When
        val bounds = viewModel.findWordBoundaries(paragraph, 1)

        // Then: 전체 숫자 선택
        assertThat(bounds.start).isEqualTo(0)
        assertThat(bounds.end).isEqualTo(3)
    }

    @Test
    fun `특수문자 위에서 단어 경계 찾기`() {
        // Given: "test!" at offset 4 (!)
        val paragraph = createParagraph("test!")

        // When
        val bounds = viewModel.findWordBoundaries(paragraph, 4)

        // Then: 특수문자 하나만 선택
        assertThat(bounds.start).isEqualTo(4)
        assertThat(bounds.end).isEqualTo(5)
    }

    @Test
    fun `언더스코어 포함 단어 경계 찾기`() {
        // Given: "hello_world" at offset 6
        val paragraph = createParagraph("hello_world")

        // When
        val bounds = viewModel.findWordBoundaries(paragraph, 6)

        // Then: 언더스코어 포함 전체 단어 선택
        assertThat(bounds.start).isEqualTo(0)
        assertThat(bounds.end).isEqualTo(11)
    }

    @Test
    fun `여러 공백 위에서 단어 경계 찾기`() {
        // Given: "Hello   World" at offset 6 (middle space)
        val paragraph = createParagraph("Hello   World")

        // When
        val bounds = viewModel.findWordBoundaries(paragraph, 6)

        // Then: 공백 하나만 선택
        assertThat(bounds.start).isEqualTo(6)
        assertThat(bounds.end).isEqualTo(7)
    }

    @Test
    fun `offset이 범위 밖일 때 안전하게 처리`() {
        // Given: "Hello" with invalid offset
        val paragraph = createParagraph("Hello")

        // When: negative offset
        val boundsNegative = viewModel.findWordBoundaries(paragraph, -1)

        // Then: 안전하게 처리 (빈 선택 반환)
        assertThat(boundsNegative.start).isEqualTo(0)
        assertThat(boundsNegative.end).isEqualTo(0)
    }

    @Test
    fun `두 단어 사이에서 경계 찾기`() {
        // Given: "Hello World" at offset 7 (W)
        val paragraph = createParagraph("Hello World")

        // When
        val bounds = viewModel.findWordBoundaries(paragraph, 7)

        // Then: "World" 전체 선택
        assertThat(bounds.start).isEqualTo(6)
        assertThat(bounds.end).isEqualTo(11)
    }
}
