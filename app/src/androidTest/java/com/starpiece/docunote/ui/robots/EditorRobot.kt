package com.starpiece.docunote.ui.robots

import android.view.KeyEvent
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.*
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.withId
import com.starpiece.docunote.R
import com.starpiece.docunote.ui.matchers.CustomMatchers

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
