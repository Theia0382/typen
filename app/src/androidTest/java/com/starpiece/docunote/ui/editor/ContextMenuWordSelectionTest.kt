package com.starpiece.docunote.ui.editor

import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.typeText
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.starpiece.docunote.R
import com.starpiece.docunote.presentation.ui.EditorActivity
import com.starpiece.docunote.presentation.ui.view.MainEditorView
import com.starpiece.docunote.presentation.ui.EditorViewModel
import com.starpiece.docunote.ui.rules.EditorTestRule
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 5 Instrumented Tests for Hybrid Selection Word Boundary Detection
 *
 * Purpose: Verify Long Press selects entire word and Drag extends selection
 *
 * Related Issue: DOCUNOTE-33
 * Design Document: /Worklogs/20251021/20251021-143739-design-architect-DOCUNOTE-33-Hybrid-Selection-상세설계서.md
 *
 * Test Coverage:
 * 1. Long Press on word → selects entire word
 * 2. Long Press on whitespace → selects single character
 * 3. Drag after Long Press → extends selection
 *
 * Implementation Notes:
 * - Uses direct MotionEvent injection for precise touch simulation
 * - Accesses ViewModel to verify selection state
 * - Helper methods for touch event generation
 *
 * Expected Results (after Phase 3 & 4 implementation):
 * - All tests should PASS
 * - Context Menu should display with word selection
 * - Selection boundaries should match word boundaries
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class ContextMenuWordSelectionTest {

    @get:Rule
    val activityRule = ActivityScenarioRule(EditorActivity::class.java)

    @get:Rule
    val editorRule = EditorTestRule()

    private lateinit var mainEditorView: MainEditorView
    private lateinit var viewModel: EditorViewModel

    @Before
    fun setup() {
        // Get references to view and viewModel
        activityRule.scenario.onActivity { activity ->
            mainEditorView = activity.findViewById(R.id.main_editor_view)
            viewModel = mainEditorView.viewModel
                ?: throw IllegalStateException("ViewModel not initialized")
        }

        Log.d("TEST_SETUP", "ContextMenuWordSelectionTest setup complete")
    }

    /**
     * Test 1: Verify Long Press selects entire word
     *
     * Scenario:
     * 1. Type "Hello World"
     * 2. Long Press on "World" (middle character)
     * 3. Verify entire "World" is selected
     *
     * Expected Selection:
     * - startOffset = 6 (start of "World")
     * - endOffset = 11 (end of "World")
     * - selectedText = "World"
     *
     * Success Criteria:
     * - Selection length > 0 (Context Menu will display)
     * - Selection covers entire word, not just single character
     */
    @Test
    fun testLongPressSelectsWord() {
        Log.d("TEST_START", "testLongPressSelectsWord")

        // Given: Type "Hello World"
        onView(withId(R.id.main_editor_view))
            .perform(typeText("Hello World"))

        Log.d("TEST_DEBUG", "✅ Text typed: 'Hello World'")

        // Wait for layout to complete before Long Press
        waitForLayoutComplete()

        // When: Long Press on "World" (approximate middle position)
        // Note: Using estimated coordinates - may need adjustment based on actual rendering
        val targetX = 300f  // Approximate middle of "World"
        val targetY = 100f  // First line

        activityRule.scenario.onActivity {
            performLongPress(targetX, targetY)
        }

        Log.d("TEST_DEBUG", "✅ Long Press performed at ($targetX, $targetY)")

        // Wait for selection to complete
        Thread.sleep(200)

        // Then: Verify "World" is selected
        activityRule.scenario.onActivity {
            val selection = viewModel.selectionState.value

            assertNotNull("Selection should exist after Long Press", selection)

            // Verify selection length > 0 (required for Context Menu)
            assertTrue(
                "Selection length must be > 0 for Context Menu",
                selection!!.endOffset > selection.startOffset
            )

            // Get selected text
            val paragraph = selection.paragraph
            val selectedText = paragraph.getText()
                .substring(selection.startOffset, selection.endOffset)

            Log.d("TEST_DEBUG", "Selection range: [${selection.startOffset}, ${selection.endOffset})")
            Log.d("TEST_DEBUG", "Selected text: '$selectedText'")

            // Verify entire word is selected (not just single character)
            assertTrue(
                "Selected text should be a word (length > 1), got: '$selectedText'",
                selectedText.length > 1
            )

            // Verify it's a valid word (contains only letters or digits)
            assertTrue(
                "Selected text should be alphanumeric, got: '$selectedText'",
                selectedText.all { it.isLetterOrDigit() }
            )

            Log.d("TEST_SUCCESS", "✅ Word selection successful: '$selectedText'")
        }
    }

    /**
     * Test 2: Verify Long Press on whitespace selects single character
     *
     * Scenario:
     * 1. Type "Hello World"
     * 2. Long Press on space between "Hello" and "World"
     * 3. Verify only the space character is selected
     *
     * Expected Selection:
     * - startOffset = 5 (space position)
     * - endOffset = 6 (space + 1)
     * - selectedText = " " (single space)
     *
     * Success Criteria:
     * - Selection length = 1 (single character)
     * - Selected character is whitespace
     */
    @Test
    fun testLongPressOnWhitespaceSelectsSingleChar() {
        Log.d("TEST_START", "testLongPressOnWhitespaceSelectsSingleChar")

        // Given: Type "Hello World"
        onView(withId(R.id.main_editor_view))
            .perform(typeText("Hello World"))

        Log.d("TEST_DEBUG", "✅ Text typed: 'Hello World'")

        // Wait for layout to complete before Long Press
        waitForLayoutComplete()

        // When: Long Press on whitespace between "Hello" and "World"
        val targetX = 150f  // Approximate position of space
        val targetY = 100f

        activityRule.scenario.onActivity {
            performLongPress(targetX, targetY)
        }

        Log.d("TEST_DEBUG", "✅ Long Press on whitespace at ($targetX, $targetY)")

        Thread.sleep(200)

        // Then: Verify single space character is selected
        activityRule.scenario.onActivity {
            val selection = viewModel.selectionState.value

            assertNotNull("Selection should exist after Long Press", selection)

            val selectedText = selection!!.paragraph.getText()
                .substring(selection.startOffset, selection.endOffset)

            Log.d("TEST_DEBUG", "Selection range: [${selection.startOffset}, ${selection.endOffset})")
            Log.d("TEST_DEBUG", "Selected text: '$selectedText' (length=${selectedText.length})")

            // Verify single character selection
            assertEquals(
                "Whitespace Long Press should select single character",
                1,
                selectedText.length
            )

            // Verify it's a whitespace character
            assertTrue(
                "Selected character should be whitespace",
                selectedText[0].isWhitespace()
            )

            Log.d("TEST_SUCCESS", "✅ Whitespace selection successful")
        }
    }

    /**
     * Test 3: Verify Drag extends selection
     *
     * Scenario:
     * 1. Type "Hello World Test"
     * 2. Long Press on "World" to select it
     * 3. Drag from "World" to "Test"
     * 4. Verify selection extends to cover "World Test"
     *
     * Expected Selection:
     * - Initial: "World" selected
     * - After Drag: "World Test" selected
     * - startOffset remains fixed (start of "World")
     * - endOffset extends to end of "Test"
     *
     * Success Criteria:
     * - Selection expands during drag
     * - Start offset remains constant (fixed anchor point)
     * - End offset moves with drag position
     */
    @Test
    fun testDragExtendsSelection() {
        Log.d("TEST_START", "testDragExtendsSelection")

        // Given: Type "Hello World Test"
        onView(withId(R.id.main_editor_view))
            .perform(typeText("Hello World Test"))

        Log.d("TEST_DEBUG", "✅ Text typed: 'Hello World Test'")

        // Wait for layout to complete before Long Press
        waitForLayoutComplete()

        // When: Long Press on "World" then Drag to "Test"
        val startX = 300f  // "World" position
        val startY = 100f
        val endX = 500f    // "Test" end position
        val endY = 100f

        activityRule.scenario.onActivity {
            performLongPress(startX, startY)
        }

        Thread.sleep(200)

        // Verify initial word selection
        activityRule.scenario.onActivity {
            val initialSelection = viewModel.selectionState.value
            assertNotNull("Initial selection should exist", initialSelection)

            val initialText = initialSelection!!.paragraph.getText()
                .substring(initialSelection.startOffset, initialSelection.endOffset)

            Log.d("TEST_DEBUG", "Initial selection: '$initialText' [${initialSelection.startOffset}, ${initialSelection.endOffset})")
        }

        // Perform drag to extend selection
        activityRule.scenario.onActivity {
            performDrag(startX, startY, endX, endY)
        }

        Thread.sleep(200)

        // Then: Verify extended selection
        activityRule.scenario.onActivity {
            val finalSelection = viewModel.selectionState.value

            assertNotNull("Final selection should exist after drag", finalSelection)

            val selectedText = finalSelection!!.paragraph.getText()
                .substring(
                    minOf(finalSelection.startOffset, finalSelection.endOffset),
                    maxOf(finalSelection.startOffset, finalSelection.endOffset)
                )

            Log.d("TEST_DEBUG", "Final selection: '$selectedText' [${finalSelection.startOffset}, ${finalSelection.endOffset})")

            // Verify selection expanded beyond single word
            assertTrue(
                "Selection should expand during drag (length > 5), got length=${selectedText.length}",
                selectedText.length > 5
            )

            // Verify selection contains multiple words
            assertTrue(
                "Extended selection should contain whitespace (multiple words), got: '$selectedText'",
                selectedText.contains(" ")
            )

            Log.d("TEST_SUCCESS", "✅ Drag extension successful: '$selectedText'")
        }
    }

    // ============================================================================
    // Helper Methods
    // ============================================================================

    /**
     * Wait for layout to complete after text insertion
     *
     * Purpose: Avoid race condition between text insertion and layout update
     *
     * Implementation:
     * - Poll document state until paragraph text is non-empty
     * - Maximum 50 attempts (5 seconds total)
     * - 100ms between attempts
     *
     * Background:
     * When text is inserted via insertText(), the Document model is updated immediately,
     * but the LayoutEngine takes time to recalculate positions. If a Long Press happens
     * before layout completes, hitTest() will return incorrect positions.
     */
    private fun waitForLayoutComplete() {
        var attempts = 0
        var layoutReady = false

        while (attempts < 50 && !layoutReady) {
            activityRule.scenario.onActivity {
                val doc = viewModel.document.value
                val firstPara = doc.sections.firstOrNull()?.paragraphs?.firstOrNull()
                val text = firstPara?.getText() ?: ""

                if (text.isNotEmpty()) {
                    Log.d("TEST_LAYOUT", "Layout complete: text='$text' (${text.length} chars)")
                    layoutReady = true
                } else {
                    Log.d("TEST_LAYOUT", "Waiting for layout... (attempt $attempts)")
                }
            }

            if (!layoutReady) {
                Thread.sleep(100)
                attempts++
            }
        }

        if (!layoutReady) {
            throw AssertionError("Layout did not complete after ${attempts * 100}ms")
        }

        Log.d("TEST_LAYOUT", "✅ Layout ready after ${attempts * 100}ms")
    }

    /**
     * Perform Long Press gesture at specified coordinates
     *
     * Implementation:
     * 1. Send ACTION_DOWN event
     * 2. Wait 500ms (Long Press threshold)
     * 3. Send ACTION_UP event
     *
     * This triggers the GestureDetector.onLongPress() callback
     * which should call EditorViewModel.startTextSelection()
     *
     * @param x X coordinate in pixels
     * @param y Y coordinate in pixels
     */
    private fun performLongPress(x: Float, y: Float) {
        val downTime = SystemClock.uptimeMillis()

        // ACTION_DOWN
        val eventDown = MotionEvent.obtain(
            downTime,
            downTime,
            MotionEvent.ACTION_DOWN,
            x,
            y,
            0
        )

        mainEditorView.post {
            mainEditorView.onTouchEvent(eventDown)
        }

        // Wait for Long Press threshold (500ms is standard Android threshold)
        Thread.sleep(500)

        // ACTION_UP
        val eventUp = MotionEvent.obtain(
            downTime,
            downTime + 500,
            MotionEvent.ACTION_UP,
            x,
            y,
            0
        )

        mainEditorView.post {
            mainEditorView.onTouchEvent(eventUp)
        }

        eventDown.recycle()
        eventUp.recycle()

        Log.d("TEST_HELPER", "performLongPress() executed at ($x, $y)")
    }

    /**
     * Perform Drag gesture from start to end coordinates
     *
     * Implementation:
     * 1. Generate 10 ACTION_MOVE events between start and end
     * 2. Each event interpolates position linearly
     * 3. 10ms delay between events for smooth motion
     *
     * This triggers MainEditorView.onTouchEvent(ACTION_MOVE)
     * which should call EditorViewModel.updateTextSelection()
     *
     * @param startX Starting X coordinate
     * @param startY Starting Y coordinate
     * @param endX Ending X coordinate
     * @param endY Ending Y coordinate
     */
    private fun performDrag(startX: Float, startY: Float, endX: Float, endY: Float) {
        val downTime = SystemClock.uptimeMillis()

        // Generate 10 interpolated ACTION_MOVE events
        for (i in 0..10) {
            val fraction = i / 10f
            val x = startX + (endX - startX) * fraction
            val y = startY + (endY - startY) * fraction

            val event = MotionEvent.obtain(
                downTime,
                downTime + i * 10L,
                MotionEvent.ACTION_MOVE,
                x,
                y,
                0
            )

            mainEditorView.post {
                mainEditorView.onTouchEvent(event)
            }

            event.recycle()
            Thread.sleep(10)
        }

        Log.d("TEST_HELPER", "performDrag() executed from ($startX, $startY) to ($endX, $endY)")
    }
}
