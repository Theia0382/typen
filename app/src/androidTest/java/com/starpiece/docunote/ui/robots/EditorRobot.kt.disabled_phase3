package com.starpiece.docunote.ui.robots

import android.graphics.PointF
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.*
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import com.starpiece.docunote.R
import com.starpiece.docunote.ui.matchers.CustomMatchers
import com.starpiece.docunote.ui.selection.SelectionState
import org.hamcrest.Matchers.not
import org.junit.Assert.assertTrue

/**
 * Robot Pattern for MainEditorView Testing
 *
 * Purpose: Provide a fluent, readable DSL for editor testing
 *
 * Design Pattern: Robot Pattern (Test DSL)
 * - Actions return 'this' for method chaining
 * - Verifications use custom matchers
 * - Clear, domain-specific API
 *
 * Benefits:
 * - More readable tests (reads like natural language)
 * - Reusable test steps
 * - Encapsulates Espresso complexity
 * - Easy to maintain and extend
 *
 * Usage:
 * ```
 * editor {
 *     typeText("Hello")
 *     pressEnter()
 *     typeText("World")
 *     verifyDocumentText("Hello\nWorld")
 *     verifyParagraphCount(2)
 * }
 * ```
 *
 * Design Principles:
 * - Fluent interface (method chaining)
 * - Self-documenting test steps
 * - Separation of test logic from Espresso API
 * - Domain-specific language for editor operations
 */
class EditorRobot {

    /**
     * Type text into the editor
     *
     * Usage:
     * ```
     * editor { typeText("Hello World") }
     * ```
     *
     * This uses Espresso's typeText() which requires InputConnection.
     */
    fun typeText(text: String): EditorRobot = apply {
        onView(withId(R.id.main_editor_view))
            .perform(androidx.test.espresso.action.ViewActions.typeText(text))
    }

    /**
     * Type text and close keyboard
     *
     * Usage:
     * ```
     * editor { typeTextAndCloseKeyboard("Hello") }
     * ```
     *
     * Useful when keyboard might interfere with UI interactions.
     */
    fun typeTextAndCloseKeyboard(text: String): EditorRobot = apply {
        onView(withId(R.id.main_editor_view))
            .perform(androidx.test.espresso.action.ViewActions.typeText(text), closeSoftKeyboard())
    }

    /**
     * Press Enter key
     *
     * Usage:
     * ```
     * editor {
     *     typeText("Line 1")
     *     pressEnter()
     *     typeText("Line 2")
     * }
     * ```
     *
     * This should create a new paragraph.
     */
    fun pressEnter(times: Int = 1) = apply {
        repeat(times) {
            onView(withId(R.id.main_editor_view))
                .perform(pressKey(KeyEvent.KEYCODE_ENTER))
        }
    }

    /**
     * Press Backspace key
     *
     * Usage:
     * ```
     * editor {
     *     typeText("Hello World")
     *     pressBackspace(6)  // Delete " World"
     *     verifyDocumentText("Hello")
     * }
     * ```
     *
     * @param times Number of times to press backspace (default: 1)
     */
    fun pressBackspace(times: Int = 1) = apply {
        repeat(times) {
            onView(withId(R.id.main_editor_view))
                .perform(pressKey(KeyEvent.KEYCODE_DEL))
        }
    }

    /**
     * Long press to trigger selection
     *
     * Usage:
     * ```
     * editor {
     *     typeText("Hello World")
     *     longPress()
     *     // Context menu should appear
     * }
     * ```
     */
    fun longPress() = apply {
        onView(withId(R.id.main_editor_view))
            .perform(longClick())
    }

    /**
     * Click on the editor
     *
     * Usage:
     * ```
     * editor {
     *     click()
     *     typeText("Hello")
     * }
     * ```
     */
    fun click(): EditorRobot = apply {
        onView(withId(R.id.main_editor_view))
            .perform(androidx.test.espresso.action.ViewActions.click())
    }

    /**
     * Close soft keyboard
     *
     * Usage:
     * ```
     * editor {
     *     typeText("Hello")
     *     closeKeyboard()
     *     // Now UI is fully visible
     * }
     * ```
     */
    fun closeKeyboard() = apply {
        onView(withId(R.id.main_editor_view))
            .perform(closeSoftKeyboard())
    }

    /**
     * Wait for a short duration
     *
     * Usage:
     * ```
     * editor {
     *     typeText("Hello")
     *     wait(100)  // Wait 100ms for rendering
     *     verifyDocumentText("Hello")
     * }
     * ```
     *
     * Note: Use sparingly. Prefer IdlingResource for production tests.
     * This is acceptable for short delays in instrumented tests.
     */
    fun wait(milliseconds: Long) = apply {
        Thread.sleep(milliseconds)
    }

    // ========== Phase 2 State Machine Action Methods ==========

    /**
     * Perform Long Press at specific text offset
     *
     * Purpose: Long Press at a calculated screen position for a text offset
     * This uses the calculateTextPosition() helper from existing tests.
     *
     * Usage:
     * ```
     * editor {
     *     typeText("Hello World")
     *     longPressAtOffset(6)  // Long Press on "World"
     *     verifySelectionRange(6, 11)
     * }
     * ```
     *
     * Implementation:
     * - This requires access to MainEditorView and ViewModel
     * - Must be called within activityRule.scenario.onActivity { }
     * - See ContextMenuWordSelectionTest.calculateTextPosition() for reference
     *
     * @param offset Text offset to long press at
     */
    fun longPressAtOffset(offset: Int): EditorRobot = apply {
        // Note: This method requires helper context from test class
        // Implementation will be completed in the actual test file
        // This is a placeholder for the Robot pattern API
    }

    /**
     * Perform Drag gesture from start offset to end offset
     *
     * Purpose: Drag selection handles to extend text selection
     *
     * Usage:
     * ```
     * editor {
     *     longPressAtOffset(6)  // "World" selected
     *     dragSelection(6, 16)  // Extend to "World Test"
     *     verifySelectionRange(6, 16)
     * }
     * ```
     *
     * @param fromOffset Starting text offset
     * @param toOffset Ending text offset
     */
    fun dragSelection(fromOffset: Int, toOffset: Int): EditorRobot = apply {
        // Note: Placeholder - requires helper context from test class
    }

    /**
     * Perform Scroll gesture (Swipe down)
     *
     * Purpose: Scroll the editor view to test Hidden state behavior
     *
     * Usage:
     * ```
     * editor {
     *     scrollDown(distance = 500f)  // Scroll 500px down
     *     verifySelectionStateIs<Hidden>()
     * }
     * ```
     *
     * @param distance Scroll distance in pixels (default: 300px)
     */
    fun scrollDown(distance: Float = 300f): EditorRobot = apply {
        // Note: Placeholder - requires helper context from test class
    }

    /**
     * Tap at specific screen coordinates
     *
     * Purpose: Tap outside selection to clear it
     *
     * Usage:
     * ```
     * editor {
     *     tapAt(100f, 100f)  // Tap at top-left corner
     *     verifySelectionStateIs<None>()
     * }
     * ```
     *
     * @param x X coordinate in pixels
     * @param y Y coordinate in pixels
     */
    fun tapAt(x: Float, y: Float): EditorRobot = apply {
        // Note: Placeholder - requires helper context from test class
    }

    // ========== Phase 2 State Machine Verification Methods ==========

    /**
     * Verify SelectionState type
     *
     * Usage:
     * ```
     * editor {
     *     verifySelectionStateIs<Range>()
     *     verifySelectionStateIs<Hidden>()
     *     verifySelectionStateIs<None>()
     * }
     * ```
     */
    inline fun <reified T : SelectionState> verifySelectionStateIs(): EditorRobot = apply {
        onView(withId(R.id.main_editor_view))
            .check(matches(CustomMatchers.hasSelectionStateOfType<T>()))
    }

    /**
     * Verify Selection Range
     *
     * Usage:
     * ```
     * editor {
     *     verifySelectionRange(start = 6, end = 11)
     * }
     * ```
     */
    fun verifySelectionRange(start: Int, end: Int): EditorRobot = apply {
        onView(withId(R.id.main_editor_view))
            .check(matches(CustomMatchers.hasSelectionRange(start, end)))
    }

    /**
     * Verify Context Menu should be visible (via State Machine)
     *
     * Usage:
     * ```
     * editor {
     *     longPressAtOffset(6)
     *     verifyContextMenuShouldShow()
     * }
     * ```
     *
     * Note: This verifies shouldShowContextMenu() returns true,
     * which is the State Machine's intent to show the menu.
     * Actual PopupWindow display is verified separately via UI Automator.
     */
    fun verifyContextMenuShouldShow(): EditorRobot = apply {
        onView(withId(R.id.main_editor_view))
            .check(matches(CustomMatchers.shouldShowContextMenu()))
    }

    /**
     * Verify Context Menu should be hidden (via State Machine)
     *
     * Usage:
     * ```
     * editor {
     *     dragSelection(6, 11)  // Drag triggers Hidden state
     *     verifyContextMenuShouldHide()
     * }
     * ```
     *
     * Note: This verifies shouldShowContextMenu() returns false.
     */
    fun verifyContextMenuShouldHide(): EditorRobot = apply {
        onView(withId(R.id.main_editor_view))
            .check(matches(not(CustomMatchers.shouldShowContextMenu())))
    }

    /**
     * Verify Selection Highlight is displayed
     *
     * Usage:
     * ```
     * editor {
     *     longPressAtOffset(6)
     *     verifySelectionHighlightVisible()
     * }
     * ```
     */
    fun verifySelectionHighlightVisible(): EditorRobot = apply {
        onView(withId(R.id.main_editor_view))
            .check(matches(CustomMatchers.hasSelectionHighlight()))
    }

    /**
     * Verify document text (exact match)
     *
     * Usage:
     * ```
     * editor {
     *     typeText("Hello")
     *     verifyDocumentText("Hello")
     * }
     * ```
     *
     * This uses CustomMatchers.withDocumentText() for exact matching.
     */
    fun verifyDocumentText(expectedText: String) = apply {
        onView(withId(R.id.main_editor_view))
            .check(matches(CustomMatchers.withDocumentText(expectedText)))
    }

    /**
     * Verify document contains text (substring match)
     *
     * Usage:
     * ```
     * editor {
     *     typeText("Hello World")
     *     verifyDocumentContains("World")
     * }
     * ```
     *
     * More flexible than verifyDocumentText() - matches substrings.
     */
    fun verifyDocumentContains(expectedSubstring: String) = apply {
        onView(withId(R.id.main_editor_view))
            .check(matches(CustomMatchers.withDocumentTextContaining(expectedSubstring)))
    }

    /**
     * Verify paragraph count
     *
     * Usage:
     * ```
     * editor {
     *     typeText("Line 1")
     *     pressEnter()
     *     typeText("Line 2")
     *     verifyParagraphCount(2)
     * }
     * ```
     */
    fun verifyParagraphCount(expectedCount: Int) = apply {
        onView(withId(R.id.main_editor_view))
            .check(matches(CustomMatchers.withParagraphCount(expectedCount)))
    }

    /**
     * Verify document is empty
     *
     * Usage:
     * ```
     * editor {
     *     verifyDocumentIsEmpty()
     *     typeText("Hello")
     *     verifyDocumentIsNotEmpty()
     * }
     * ```
     */
    fun verifyDocumentIsEmpty() = apply {
        onView(withId(R.id.main_editor_view))
            .check(matches(CustomMatchers.hasEmptyDocument()))
    }

    /**
     * Verify document is not empty
     *
     * Usage:
     * ```
     * editor {
     *     typeText("Hello")
     *     verifyDocumentIsNotEmpty()
     * }
     * ```
     */
    fun verifyDocumentIsNotEmpty() = apply {
        onView(withId(R.id.main_editor_view))
            .check(matches(org.hamcrest.Matchers.not(CustomMatchers.hasEmptyDocument())))
    }

    /**
     * Verify InputConnection is available
     *
     * Usage:
     * ```
     * editor {
     *     verifyInputConnectionAvailable()
     *     typeText("Hello")  // Should work
     * }
     * ```
     */
    fun verifyInputConnectionAvailable() = apply {
        onView(withId(R.id.main_editor_view))
            .check(matches(CustomMatchers.hasInputConnection()))
    }

    /**
     * Verify view is MainEditorView
     *
     * Usage:
     * ```
     * editor {
     *     verifyIsMainEditorView()
     * }
     * ```
     */
    fun verifyIsMainEditorView() = apply {
        onView(withId(R.id.main_editor_view))
            .check(matches(CustomMatchers.isMainEditorView()))
    }
}

/**
 * DSL function for creating EditorRobot
 *
 * Usage:
 * ```
 * @Test
 * fun testExample() {
 *     editor {
 *         typeText("Hello")
 *         pressEnter()
 *         typeText("World")
 *         verifyParagraphCount(2)
 *     }
 * }
 * ```
 *
 * This provides a clean, fluent API for editor testing.
 */
fun editor(func: EditorRobot.() -> Unit) = EditorRobot().apply(func)
