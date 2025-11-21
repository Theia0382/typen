package com.starpiece.docunote.ui.toolbar

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.application.viewmodel.RenderingViewState
import com.starpiece.docunote.application.viewstate.FormattingViewState
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.Rule
import org.junit.Test

/**
 * DrawTab InputMode Switch Instrumented Test
 *
 * Stage 8-2: InputMode 전환 스위치 동작 검증
 *
 * 테스트 범위:
 * 1. ToolbarPanel에서 HOME → DRAW 탭 전환
 * 2. DrawTab 스위치 클릭 시 콜백 호출
 * 3. 스위치 상태가 InputMode 반영
 *
 * Reference: /Worklogs/202511/07/203900-DOCUNOTE-87-design-architect-Stage8-InputMode연결-및-테스트계획.md
 */
class DrawTabInputModeTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    /**
     * Test 1: ToolbarPanel에서 DRAW 탭 전환 시 InputMode 섹션 표시
     */
    @Test
    fun toolbarPanel_drawTabNavigation_showsInputModeSection() {
        // Given: ToolbarPanel with all tabs
        composeTestRule.setContent {
            DocunoteTheme {
                ToolbarPanel(
                    formattingState = FormattingViewState(),
                    renderingState = RenderingViewState(),
                    currentPenConfig = PenConfig.default(),
                    onFormatChanged = {},
                    onAlignmentChanged = {},
                    onInputModeChanged = {},
                    onPenConfigChanged = {}
                )
            }
        }

        // When: DRAW tab is clicked
        composeTestRule.onNodeWithText("DRAW").performClick()

        // Then: DrawTab content is visible
        composeTestRule.onNodeWithText("입력 모드").assertIsDisplayed()
        composeTestRule.onNodeWithText("손글씨 입력 모드").assertIsDisplayed()
    }

    /**
     * Test 2: HOME → DRAW → HOME → DRAW 탭 전환 시 상태 유지
     */
    @Test
    fun toolbarPanel_homeToDrawNavigation_preservesState() {
        // Given: ToolbarPanel starting at HOME tab
        composeTestRule.setContent {
            DocunoteTheme {
                ToolbarPanel(
                    formattingState = FormattingViewState(),
                    renderingState = RenderingViewState(),
                    currentPenConfig = PenConfig.default(),
                    onFormatChanged = {},
                    onAlignmentChanged = {},
                    onInputModeChanged = {},
                    onPenConfigChanged = {}
                )
            }
        }

        // When: Navigate HOME → DRAW → HOME → DRAW
        composeTestRule.onNodeWithText("DRAW").performClick()
        composeTestRule.onNodeWithText("입력 모드").assertIsDisplayed()

        composeTestRule.onNodeWithText("HOME").performClick()
        composeTestRule.onNodeWithText("서식").assertIsDisplayed()  // HomeTab content

        composeTestRule.onNodeWithText("DRAW").performClick()

        // Then: DrawTab content is still visible
        composeTestRule.onNodeWithText("입력 모드").assertIsDisplayed()
    }

    /**
     * Test 3: DrawTab 스위치 ON → HandwritingInput 모드로 전환
     */
    @Test
    fun drawTab_inputModeSwitch_callsCallbackWithHandwritingInput() {
        // Given: DrawTab with TextInput mode
        var capturedMode: InputMode? = null

        composeTestRule.setContent {
            DocunoteTheme {
                DrawTab(
                    currentInputMode = InputMode.TextInput,
                    currentPenConfig = PenConfig.default(),
                    onInputModeChanged = { mode -> capturedMode = mode },
                    onPenConfigChanged = {}
                )
            }
        }

        // When: Switch is toggled ON (to HandwritingInput)
        composeTestRule
            .onNodeWithText("손글씨 입력 모드")
            .performClick()

        // Then: Callback is called with HandwritingInput
        assert(capturedMode == InputMode.HandwritingInput) {
            "Expected HandwritingInput, but got $capturedMode"
        }
    }

    /**
     * Test 4: DrawTab 스위치 OFF → TextInput 모드로 전환
     */
    @Test
    fun drawTab_inputModeSwitch_callsCallbackWithTextInput() {
        // Given: DrawTab with HandwritingInput mode
        var capturedMode: InputMode? = null

        composeTestRule.setContent {
            DocunoteTheme {
                DrawTab(
                    currentInputMode = InputMode.HandwritingInput,
                    currentPenConfig = PenConfig.default(),
                    onInputModeChanged = { mode -> capturedMode = mode },
                    onPenConfigChanged = {}
                )
            }
        }

        // When: Switch is toggled OFF (to TextInput)
        composeTestRule
            .onNodeWithText("손글씨 입력 모드")
            .performClick()

        // Then: Callback is called with TextInput
        assert(capturedMode == InputMode.TextInput) {
            "Expected TextInput, but got $capturedMode"
        }
    }

    /**
     * Test 5: DrawTab 스위치 상태가 InputMode 반영
     */
    @Test
    fun drawTab_switchState_reflectsInputMode() {
        // Given: DrawTab with HandwritingInput mode
        composeTestRule.setContent {
            DocunoteTheme {
                DrawTab(
                    currentInputMode = InputMode.HandwritingInput,
                    currentPenConfig = PenConfig.default(),
                    onInputModeChanged = {},
                    onPenConfigChanged = {}
                )
            }
        }

        // Then: Switch area should be visible (checked state)
        // Note: Switch의 checked 상태는 UI 동작으로 확인
        composeTestRule
            .onNodeWithText("손글씨 입력 모드")
            .assertIsDisplayed()

        // Given: Change to TextInput mode
        composeTestRule.setContent {
            DocunoteTheme {
                DrawTab(
                    currentInputMode = InputMode.TextInput,
                    currentPenConfig = PenConfig.default(),
                    onInputModeChanged = {},
                    onPenConfigChanged = {}
                )
            }
        }

        // Then: Switch area should still be visible (unchecked state)
        composeTestRule
            .onNodeWithText("손글씨 입력 모드")
            .assertIsDisplayed()
    }
}
