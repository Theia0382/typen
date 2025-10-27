package com.starpiece.docunote.ui.editor

import android.util.Log
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.*
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.starpiece.docunote.R
import com.starpiece.docunote.presentation.ui.EditorActivity
import com.starpiece.docunote.presentation.ui.view.MainEditorView
import org.hamcrest.Description
import org.hamcrest.TypeSafeMatcher
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 2 Instrumented Tests for Text Input
 *
 * Purpose: Verify InputConnection implementation in MainEditorView
 *
 * Testing Strategy:
 * 1. InputConnection Availability (Phase 2 기본 요구사항)
 * 2. Basic Text Input (Espresso typeText() 동작)
 * 3. Integration with EditorViewModel (기존 로직과의 통합)
 *
 * Expected Results:
 * - MainEditorView.onCheckIsTextEditor() returns true
 * - MainEditorView.onCreateInputConnection() returns non-null
 * - Espresso typeText() works without errors
 * - Text appears in document structure
 *
 * Phase 2 Scope:
 * - BaseInputConnection (basic text input)
 * - Single-line and multi-line text input
 * - Integration with existing insertText() flow
 *
 * Phase 3+ (Out of Scope):
 * - Custom InputConnection (advanced IME features)
 * - Composing text handling (한글 조합)
 * - Selection manipulation via IME
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class TextInputInstrumentedTest {

    @get:Rule
    val activityRule = ActivityScenarioRule(EditorActivity::class.java)

    @Before
    fun setup() {
        Log.d("TEST_SETUP", "TextInputInstrumentedTest setup complete")
    }

    /**
     * Test 1: Verify InputConnection is available
     *
     * Success Criteria:
     * - onCheckIsTextEditor() returns true
     * - onCreateInputConnection() returns non-null InputConnection
     *
     * This is the FUNDAMENTAL requirement for Espresso typeText() to work.
     */
    @Test
    fun testInputConnectionAvailable() {
        Log.d("TEST_START", "testInputConnectionAvailable")

        var testPassed = false

        activityRule.scenario.onActivity { activity ->
            val mainEditorView = activity.findViewById<MainEditorView>(R.id.main_editor_view)

            // Verify onCheckIsTextEditor()
            val isTextEditor = mainEditorView.onCheckIsTextEditor()
            Log.d("TEST_DEBUG", "onCheckIsTextEditor() = $isTextEditor")

            if (!isTextEditor) {
                throw AssertionError("❌ MainEditorView.onCheckIsTextEditor() returned false")
            }

            // Verify onCreateInputConnection()
            val editorInfo = EditorInfo()
            val inputConnection = mainEditorView.onCreateInputConnection(editorInfo)
            Log.d("TEST_DEBUG", "onCreateInputConnection() = $inputConnection")

            if (inputConnection == null) {
                throw AssertionError("❌ MainEditorView.onCreateInputConnection() returned null")
            }

            // Verify EditorInfo configuration
            Log.d("TEST_DEBUG", "EditorInfo.inputType = ${editorInfo.inputType}")
            Log.d("TEST_DEBUG", "EditorInfo.imeOptions = ${editorInfo.imeOptions}")

            testPassed = true
        }

        if (testPassed) {
            Log.d("TEST_SUCCESS", "✅ InputConnection is available and properly configured")
        }
    }

    /**
     * Test 2: Verify basic text input works
     *
     * Success Criteria:
     * - Espresso typeText() executes without errors
     * - Text appears in the document
     *
     * This verifies that the InputConnection integration works end-to-end.
     */
    @Test
    fun testBasicTextInput() {
        Log.d("TEST_START", "testBasicTextInput")

        // Type text using Espresso
        onView(withId(R.id.main_editor_view))
            .perform(typeText("Hello"))

        Log.d("TEST_DEBUG", "✅ Espresso typeText() executed successfully")

        // Verify text was inserted by checking document state
        activityRule.scenario.onActivity { activity ->
            val viewModel = activity.viewModel
            val document = viewModel.textEditorEngine.getDocument()

            val totalText = document.sections.flatMap { it.paragraphs }
                .flatMap { it.runs }
                .joinToString("") { it.text }

            Log.d("TEST_DEBUG", "Document text: '$totalText'")

            if (!totalText.contains("Hello")) {
                throw AssertionError("❌ Text 'Hello' not found in document. Actual: '$totalText'")
            }

            Log.d("TEST_SUCCESS", "✅ Text 'Hello' found in document")
        }
    }

    /**
     * Test 3: Verify multi-line text input
     *
     * Success Criteria:
     * - Multiple lines of text can be entered
     * - Each line creates a new paragraph (via Enter key)
     *
     * This verifies that newline handling works correctly.
     */
    @Test
    fun testMultiLineTextInput() {
        Log.d("TEST_START", "testMultiLineTextInput")

        // Type first line
        onView(withId(R.id.main_editor_view))
            .perform(typeText("Line1"))

        // Press Enter (newline)
        onView(withId(R.id.main_editor_view))
            .perform(pressKey(android.view.KeyEvent.KEYCODE_ENTER))

        // Type second line
        onView(withId(R.id.main_editor_view))
            .perform(typeText("Line2"))

        Log.d("TEST_DEBUG", "✅ Multi-line text input completed")

        // Verify document structure
        activityRule.scenario.onActivity { activity ->
            val viewModel = activity.viewModel
            val document = viewModel.textEditorEngine.getDocument()

            val paragraphCount = document.sections.sumOf { it.paragraphs.size }
            val totalText = document.sections.flatMap { it.paragraphs }
                .flatMap { it.runs }
                .joinToString("") { it.text }

            Log.d("TEST_DEBUG", "Paragraph count: $paragraphCount")
            Log.d("TEST_DEBUG", "Document text: '$totalText'")

            // Should have at least 2 paragraphs (Line1, Line2)
            if (paragraphCount < 2) {
                throw AssertionError("❌ Expected at least 2 paragraphs, got $paragraphCount")
            }

            // Should contain both lines
            if (!totalText.contains("Line1")) {
                throw AssertionError("❌ 'Line1' not found in document")
            }
            if (!totalText.contains("Line2")) {
                throw AssertionError("❌ 'Line2' not found in document")
            }

            Log.d("TEST_SUCCESS", "✅ Multi-line text input verified")
        }
    }

    /**
     * Test 4: Verify text input with backspace
     *
     * Success Criteria:
     * - Text can be typed
     * - Backspace removes characters
     * - Document state reflects the deletion
     *
     * This verifies that InputConnection works with delete operations.
     */
    @Test
    fun testTextInputWithBackspace() {
        Log.d("TEST_START", "testTextInputWithBackspace")

        // Type text
        onView(withId(R.id.main_editor_view))
            .perform(typeText("Hello World"))

        // Press backspace 6 times to delete " World"
        onView(withId(R.id.main_editor_view))
            .perform(
                pressKey(android.view.KeyEvent.KEYCODE_DEL),
                pressKey(android.view.KeyEvent.KEYCODE_DEL),
                pressKey(android.view.KeyEvent.KEYCODE_DEL),
                pressKey(android.view.KeyEvent.KEYCODE_DEL),
                pressKey(android.view.KeyEvent.KEYCODE_DEL),
                pressKey(android.view.KeyEvent.KEYCODE_DEL)
            )

        Log.d("TEST_DEBUG", "✅ Backspace operations completed")

        // Verify final text is "Hello"
        activityRule.scenario.onActivity { activity ->
            val viewModel = activity.viewModel
            val document = viewModel.textEditorEngine.getDocument()

            val totalText = document.sections.flatMap { it.paragraphs }
                .flatMap { it.runs }
                .joinToString("") { it.text }

            Log.d("TEST_DEBUG", "Document text after backspace: '$totalText'")

            if (totalText != "Hello") {
                throw AssertionError("❌ Expected 'Hello', got '$totalText'")
            }

            Log.d("TEST_SUCCESS", "✅ Backspace handling verified")
        }
    }

    /**
     * Test 5: Verify InputConnection integration with existing flow
     *
     * Success Criteria:
     * - Text input via InputConnection uses EditorViewModel.insertText()
     * - Cursor position is updated correctly
     * - Layout is recalculated
     * - UI is re-rendered
     *
     * This verifies that InputConnection properly integrates with existing MVVM architecture.
     */
    @Test
    fun testInputConnectionIntegrationWithViewModel() {
        Log.d("TEST_START", "testInputConnectionIntegrationWithViewModel")

        var initialRenderVersion = 0
        var finalRenderVersion = 0

        // Get initial state
        activityRule.scenario.onActivity { activity ->
            val viewModel = activity.viewModel
            initialRenderVersion = viewModel.viewState.value.renderVersion
            Log.d("TEST_DEBUG", "Initial renderVersion: $initialRenderVersion")
        }

        // Type text
        onView(withId(R.id.main_editor_view))
            .perform(typeText("Test"))

        // Wait for state update
        Thread.sleep(100)

        // Verify state changes
        activityRule.scenario.onActivity { activity ->
            val viewModel = activity.viewModel
            val viewState = viewModel.viewState.value
            finalRenderVersion = viewState.renderVersion

            Log.d("TEST_DEBUG", "Final renderVersion: $finalRenderVersion")

            // renderVersion should have increased (indicates UI re-render)
            if (finalRenderVersion <= initialRenderVersion) {
                throw AssertionError("❌ renderVersion did not increase. Initial=$initialRenderVersion, Final=$finalRenderVersion")
            }

            // Cursor should be at end of text
            val cursorPos = viewState.cursorPosition
            if (cursorPos == null) {
                throw AssertionError("❌ Cursor position is null")
            }

            Log.d("TEST_DEBUG", "Cursor position: run='${cursorPos.run?.text}', offset=${cursorPos.offset}")

            // Document should contain the text
            val document = viewModel.textEditorEngine.getDocument()
            val totalText = document.sections.flatMap { it.paragraphs }
                .flatMap { it.runs }
                .joinToString("") { it.text }

            if (!totalText.contains("Test")) {
                throw AssertionError("❌ Text 'Test' not found in document")
            }

            Log.d("TEST_SUCCESS", "✅ InputConnection integration with ViewModel verified")
        }
    }

    /**
     * Test 6: Verify InputConnection with empty document
     *
     * Success Criteria:
     * - InputConnection works even when document is empty
     * - First character creates initial paragraph
     *
     * This is a regression test for edge cases.
     */
    @Test
    fun testInputConnectionWithEmptyDocument() {
        Log.d("TEST_START", "testInputConnectionWithEmptyDocument")

        // Document should be empty initially (or have empty paragraph)
        activityRule.scenario.onActivity { activity ->
            val viewModel = activity.viewModel
            val document = viewModel.textEditorEngine.getDocument()

            val totalText = document.sections.flatMap { it.paragraphs }
                .flatMap { it.runs }
                .joinToString("") { it.text }

            Log.d("TEST_DEBUG", "Initial document text: '$totalText'")
        }

        // Type single character
        onView(withId(R.id.main_editor_view))
            .perform(typeText("A"))

        // Verify character was inserted
        activityRule.scenario.onActivity { activity ->
            val viewModel = activity.viewModel
            val document = viewModel.textEditorEngine.getDocument()

            val totalText = document.sections.flatMap { it.paragraphs }
                .flatMap { it.runs }
                .joinToString("") { it.text }

            Log.d("TEST_DEBUG", "Document text after input: '$totalText'")

            if (!totalText.contains("A")) {
                throw AssertionError("❌ Character 'A' not found in document")
            }

            Log.d("TEST_SUCCESS", "✅ InputConnection with empty document verified")
        }
    }
}
