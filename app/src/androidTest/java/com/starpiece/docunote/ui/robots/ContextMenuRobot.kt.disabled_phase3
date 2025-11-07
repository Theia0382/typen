package com.starpiece.docunote.ui.robots

import android.content.ClipboardManager
import android.content.Context
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.*
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.R
import com.starpiece.docunote.ui.matchers.CustomMatchers

/**
 * Robot Pattern for Context Menu Testing
 *
 * Purpose: Provide fluent DSL for context menu operations and verifications
 *
 * Design Pattern: Robot Pattern (Test DSL)
 * - Actions return 'this' for method chaining
 * - Verifications use custom matchers
 * - Clear, domain-specific API for context menu testing
 *
 * Benefits:
 * - Highly readable tests for context menu scenarios
 * - Reusable context menu test steps
 * - Encapsulates Espresso + UI Automator complexity
 * - Separates context menu logic from generic editor operations
 *
 * Usage:
 * ```
 * contextMenu {
 *     selectText("Hello World")
 *     verifyMenuShown()
 *     clickCopy()
 *     verifyTextCopied("Hello World")
 *     clickPaste()
 *     verifyDocumentContains("Hello World")
 * }
 * ```
 *
 * Context Menu Operations:
 * - Text selection (trigger menu)
 * - Menu visibility verification
 * - Menu item interaction (Copy, Paste, Delete)
 * - Clipboard operations
 * - Menu dismiss operations
 *
 * Integration with EditorRobot:
 * - Can be combined with EditorRobot for complex scenarios
 * - Shares same view IDs and infrastructure
 * - Focuses specifically on context menu behavior
 */
class ContextMenuRobot {

    /**
     * Select text by long press (triggers context menu)
     *
     * Usage:
     * ```
     * contextMenu {
     *     typeText("Hello World")
     *     selectText()  // Long press to show menu
     *     verifyMenuShown()
     * }
     * ```
     *
     * This simulates user long press on editor to trigger text selection
     * and context menu display.
     */
    fun selectText() = apply {
        onView(withId(R.id.main_editor_view))
            .perform(longClick())
    }

    /**
     * Type text into editor (helper for setup)
     *
     * Usage:
     * ```
     * contextMenu {
     *     typeText("Test")
     *     selectText()
     * }
     * ```
     */
    fun typeText(text: String): ContextMenuRobot = apply {
        onView(withId(R.id.main_editor_view))
            .perform(androidx.test.espresso.action.ViewActions.typeText(text))
    }

    /**
     * Type text and then select it (convenience method)
     *
     * Usage:
     * ```
     * contextMenu {
     *     typeAndSelectText("Hello World")
     *     verifyMenuShown()
     * }
     * ```
     *
     * This combines typing and selection into one fluent operation.
     */
    fun typeAndSelectText(text: String) = apply {
        typeText(text)
        selectText()
    }

    /**
     * Click outside editor to dismiss menu
     *
     * Usage:
     * ```
     * contextMenu {
     *     selectText()
     *     verifyMenuShown()
     *     clickOutside()
     *     verifyMenuDismissed()
     * }
     * ```
     */
    fun clickOutside() = apply {
        onView(withId(R.id.main_editor_view))
            .perform(click())
    }

    /**
     * Click Copy menu item
     *
     * Usage:
     * ```
     * contextMenu {
     *     typeAndSelectText("Copy Me")
     *     clickCopy()
     *     verifyTextCopied("Copy Me")
     * }
     * ```
     *
     * Note: If context menu is not shown, this will fail.
     * Always call selectText() or verifyMenuShown() first.
     */
    fun clickCopy() = apply {
        onView(withText("복사"))
            .perform(click())
    }

    /**
     * Click Paste menu item
     *
     * Usage:
     * ```
     * contextMenu {
     *     putTextInClipboard("Paste Me")
     *     clickPaste()
     *     verifyDocumentContains("Paste Me")
     * }
     * ```
     */
    fun clickPaste() = apply {
        onView(withText("붙여넣기"))
            .perform(click())
    }

    /**
     * Click Delete menu item
     *
     * Usage:
     * ```
     * contextMenu {
     *     typeAndSelectText("Delete Me")
     *     clickDelete()
     *     verifyDocumentIsEmpty()
     * }
     * ```
     */
    fun clickDelete() = apply {
        onView(withText("삭제"))
            .perform(click())
    }

    /**
     * Put text in clipboard (helper for paste testing)
     *
     * Usage:
     * ```
     * contextMenu {
     *     putTextInClipboard("Test Data")
     *     clickPaste()
     *     verifyDocumentContains("Test Data")
     * }
     * ```
     *
     * This directly sets clipboard content without UI interaction.
     */
    fun putTextInClipboard(text: String) = apply {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = android.content.ClipData.newPlainText("test", text)
        clipboard.setPrimaryClip(clip)
    }

    /**
     * Clear clipboard (helper for test isolation)
     *
     * Usage:
     * ```
     * contextMenu {
     *     clearClipboard()
     *     // Now clipboard is empty
     * }
     * ```
     */
    fun clearClipboard() = apply {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.clearPrimaryClip()
    }

    /**
     * Verify context menu is shown
     *
     * Usage:
     * ```
     * contextMenu {
     *     selectText()
     *     verifyMenuShown()
     * }
     * ```
     *
     * This checks for all three menu items: Copy, Paste, Delete
     */
    fun verifyMenuShown() = apply {
        onView(withText("복사"))
            .check(matches(isDisplayed()))

        onView(withText("붙여넣기"))
            .check(matches(isDisplayed()))

        onView(withText("삭제"))
            .check(matches(isDisplayed()))
    }

    /**
     * Verify context menu is dismissed (not visible)
     *
     * Usage:
     * ```
     * contextMenu {
     *     selectText()
     *     clickOutside()
     *     verifyMenuDismissed()
     * }
     * ```
     */
    fun verifyMenuDismissed() = apply {
        onView(withText("복사"))
            .check(matches(org.hamcrest.Matchers.not(isDisplayed())))
    }

    /**
     * Verify Copy menu item is shown
     *
     * Usage:
     * ```
     * contextMenu {
     *     selectText()
     *     verifyCopyButtonShown()
     * }
     * ```
     */
    fun verifyCopyButtonShown() = apply {
        onView(withText("복사"))
            .check(matches(isDisplayed()))
    }

    /**
     * Verify Paste menu item is shown
     */
    fun verifyPasteButtonShown() = apply {
        onView(withText("붙여넣기"))
            .check(matches(isDisplayed()))
    }

    /**
     * Verify Delete menu item is shown
     */
    fun verifyDeleteButtonShown() = apply {
        onView(withText("삭제"))
            .check(matches(isDisplayed()))
    }

    /**
     * Verify text was copied to clipboard
     *
     * Usage:
     * ```
     * contextMenu {
     *     typeAndSelectText("Hello")
     *     clickCopy()
     *     verifyTextCopied("Hello")
     * }
     * ```
     *
     * @param expectedText Expected text in clipboard
     */
    fun verifyTextCopied(expectedText: String) = apply {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

        val clipData = clipboard.primaryClip
        assertThat(clipData).isNotNull()
        assertThat(clipData!!.itemCount).isGreaterThan(0)

        val actualText = clipData.getItemAt(0).text.toString()
        assertThat(actualText).isEqualTo(expectedText)
    }

    /**
     * Verify clipboard is empty
     *
     * Usage:
     * ```
     * contextMenu {
     *     clearClipboard()
     *     verifyClipboardEmpty()
     * }
     * ```
     */
    fun verifyClipboardEmpty() = apply {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

        val clipData = clipboard.primaryClip
        if (clipData != null && clipData.itemCount > 0) {
            val text = clipData.getItemAt(0).text?.toString() ?: ""
            assertThat(text).isEmpty()
        }
    }

    /**
     * Verify document contains text
     *
     * Usage:
     * ```
     * contextMenu {
     *     typeText("Hello")
     *     verifyDocumentContains("Hello")
     * }
     * ```
     */
    fun verifyDocumentContains(expectedText: String) = apply {
        onView(withId(R.id.main_editor_view))
            .check(matches(CustomMatchers.withDocumentTextContaining(expectedText)))
    }

    /**
     * Verify document text (exact match)
     *
     * Usage:
     * ```
     * contextMenu {
     *     typeText("Test")
     *     verifyDocumentText("Test")
     * }
     * ```
     */
    fun verifyDocumentText(expectedText: String) = apply {
        onView(withId(R.id.main_editor_view))
            .check(matches(CustomMatchers.withDocumentText(expectedText)))
    }

    /**
     * Verify document is empty
     *
     * Usage:
     * ```
     * contextMenu {
     *     typeAndSelectText("Delete Me")
     *     clickDelete()
     *     verifyDocumentIsEmpty()
     * }
     * ```
     */
    fun verifyDocumentIsEmpty() = apply {
        onView(withId(R.id.main_editor_view))
            .check(matches(CustomMatchers.hasEmptyDocument()))
    }

    /**
     * Verify menu is positioned within screen bounds
     *
     * Usage:
     * ```
     * contextMenu {
     *     selectText()
     *     verifyMenuWithinScreenBounds()
     * }
     * ```
     */
    fun verifyMenuWithinScreenBounds() = apply {
        // Verify at least one menu item is within bounds
        onView(withText("복사"))
            .check(matches(CustomMatchers.isWithinScreenBounds()))
    }

    /**
     * Wait for a short duration (use sparingly)
     *
     * Usage:
     * ```
     * contextMenu {
     *     selectText()
     *     wait(100)  // Wait for menu animation
     *     verifyMenuShown()
     * }
     * ```
     *
     * Note: Prefer IdlingResource for production tests.
     * This is acceptable for short delays in instrumented tests.
     */
    fun wait(milliseconds: Long) = apply {
        Thread.sleep(milliseconds)
    }
}

/**
 * DSL function for creating ContextMenuRobot
 *
 * Usage:
 * ```
 * @Test
 * fun testContextMenuCopy() {
 *     contextMenu {
 *         typeAndSelectText("Copy Me")
 *         verifyMenuShown()
 *         clickCopy()
 *         verifyTextCopied("Copy Me")
 *     }
 * }
 * ```
 *
 * This provides a clean, fluent API for context menu testing.
 */
fun contextMenu(func: ContextMenuRobot.() -> Unit) = ContextMenuRobot().apply(func)
