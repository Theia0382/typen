package com.starpiece.docunote.ui.editor

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.starpiece.docunote.domain.handwriting.StrokeEngine
import com.starpiece.docunote.presentation.input.InputHandlerManager
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.manager.DocumentManager
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.viewmodel.*
import com.starpiece.docunote.ui.theme.DocunoteTheme
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * EditorScreen InputMode Integration Test
 *
 * Stage 8-2: EditorScreen에서 InputMode 변경 시 HandwritingCanvas 표시/숨김 검증
 *
 * 테스트 범위:
 * 1. TextInput 모드일 때 HandwritingCanvas 숨김
 * 2. HandwritingInput 모드일 때 HandwritingCanvas 표시
 * 3. 모드 전환 시 Canvas 표시/숨김 토글
 *
 * Reference: /Worklogs/202511/07/203900-DOCUNOTE-87-design-architect-Stage8-InputMode연결-및-테스트계획.md
 */
@RunWith(AndroidJUnit4::class)
class EditorScreenInputModeTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var renderingViewModel: RenderingViewModel
    private lateinit var renderingPipeline: RenderingPipeline
    private lateinit var strokeEngine: StrokeEngine
    private lateinit var inputHandlerManager: InputHandlerManager

    @Before
    fun setup() {
        // RenderingPipeline과 StrokeEngine 생성 (실제 인스턴스 사용)
        renderingPipeline = RenderingPipeline()
        strokeEngine = StrokeEngine()

        // RenderingViewModel 생성
        renderingViewModel = RenderingViewModel(
            renderingPipeline = renderingPipeline,
            strokeEngine = strokeEngine
        )

        // InputHandlerManager 생성 및 설정
        inputHandlerManager = InputHandlerManager(
            renderingViewModel = renderingViewModel
        )
        renderingViewModel.setInputHandlerManager(inputHandlerManager)
    }

    /**
     * Test 1: TextInput 모드에서 HandwritingCanvas 숨김
     */
    @Test
    fun editorScreen_inputModeTextInput_hidesHandwritingCanvas() = runBlocking {
        // Given: EditorScreen with TextInput mode (default)
        composeTestRule.setContent {
            DocunoteTheme {
                EditorScreen(
                    documentManager = DocumentManager(),
                    cursorViewModel = CursorViewModel(),
                    textInputViewModel = TextInputViewModel(),
                    formattingViewModel = FormattingViewModel(),
                    paragraphViewModel = ParagraphViewModel(),
                    renderingViewModel = renderingViewModel,
                    legacyViewModel = EditorViewModel()
                )
            }
        }

        // Wait for composition
        composeTestRule.waitForIdle()

        // Then: HandwritingCanvas should not be displayed
        composeTestRule
            .onNodeWithTag("handwriting_canvas")
            .assertDoesNotExist()
    }

    /**
     * Test 2: HandwritingInput 모드에서 HandwritingCanvas 표시
     */
    @Test
    fun editorScreen_inputModeHandwriting_showsHandwritingCanvas() = runBlocking {
        // Given: EditorScreen with TextInput mode
        composeTestRule.setContent {
            DocunoteTheme {
                EditorScreen(
                    documentManager = DocumentManager(),
                    cursorViewModel = CursorViewModel(),
                    textInputViewModel = TextInputViewModel(),
                    formattingViewModel = FormattingViewModel(),
                    paragraphViewModel = ParagraphViewModel(),
                    renderingViewModel = renderingViewModel,
                    legacyViewModel = EditorViewModel()
                )
            }
        }

        // When: InputMode is changed to HandwritingInput
        composeTestRule.runOnUiThread {
            renderingViewModel.setInputMode(InputMode.HandwritingInput)
        }

        // Wait for recomposition
        composeTestRule.waitForIdle()

        // Then: HandwritingCanvas should be displayed
        composeTestRule
            .onNodeWithTag("handwriting_canvas")
            .assertIsDisplayed()
    }

    /**
     * Test 3: InputMode 토글 시 Canvas 표시/숨김
     */
    @Test
    fun editorScreen_inputModeToggle_showsHidesCanvas() = runBlocking {
        // Given: EditorScreen with TextInput mode
        composeTestRule.setContent {
            DocunoteTheme {
                EditorScreen(
                    documentManager = DocumentManager(),
                    cursorViewModel = CursorViewModel(),
                    textInputViewModel = TextInputViewModel(),
                    formattingViewModel = FormattingViewModel(),
                    paragraphViewModel = ParagraphViewModel(),
                    renderingViewModel = renderingViewModel,
                    legacyViewModel = EditorViewModel()
                )
            }
        }

        // When: Toggle to HandwritingInput
        composeTestRule.runOnUiThread {
            renderingViewModel.setInputMode(InputMode.HandwritingInput)
        }
        composeTestRule.waitForIdle()

        // Then: Canvas is displayed
        composeTestRule
            .onNodeWithTag("handwriting_canvas")
            .assertIsDisplayed()

        // When: Toggle back to TextInput
        composeTestRule.runOnUiThread {
            renderingViewModel.setInputMode(InputMode.TextInput)
        }
        composeTestRule.waitForIdle()

        // Then: Canvas is hidden
        composeTestRule
            .onNodeWithTag("handwriting_canvas")
            .assertDoesNotExist()
    }
}
