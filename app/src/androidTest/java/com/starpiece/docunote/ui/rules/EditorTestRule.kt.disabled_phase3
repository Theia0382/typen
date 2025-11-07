package com.starpiece.docunote.ui.rules

import android.content.ClipboardManager
import android.content.Context
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * Test Rule for MainEditorView Testing
 *
 * Purpose: Provide consistent setup and teardown for editor tests
 *
 * Design Pattern: JUnit Test Rule
 * - Runs before and after each test method
 * - Handles common setup/cleanup operations
 * - Provides test isolation
 *
 * Benefits:
 * - Consistent test environment
 * - Reduced boilerplate in test methods
 * - Proper cleanup prevents test interference
 * - Clear separation of concerns
 *
 * Usage:
 * ```
 * @RunWith(AndroidJUnit4::class)
 * class MyEditorTest {
 *
 *     @get:Rule
 *     val editorRule = EditorTestRule()
 *
 *     @Test
 *     fun testSomething() {
 *         // Test runs with clean clipboard and editor state
 *     }
 * }
 * ```
 *
 * What This Rule Does:
 * - Before each test: Clears clipboard, logs test start
 * - After each test: Clears clipboard, logs test result
 * - On test failure: Logs failure details
 *
 * Design Principles:
 * - Minimal side effects
 * - Fail-safe cleanup (always runs)
 * - Clear logging for debugging
 * - Stateless (no instance variables shared between tests)
 */
class EditorTestRule : TestWatcher() {

    companion object {
        private const val TAG = "EditorTestRule"
    }

    /**
     * Called before each test method starts
     *
     * Setup Operations:
     * 1. Clear clipboard (prevents test interference)
     * 2. Log test start (for debugging)
     *
     * Note: We don't reset editor state here because:
     * - ActivityScenarioRule creates fresh activity for each test
     * - Fresh activity means fresh ViewModel and fresh Document
     * - No need to manually reset state
     */
    override fun starting(description: Description) {
        Log.d(TAG, "═══════════════════════════════════════════════════════")
        Log.d(TAG, "Starting test: ${description.methodName}")
        Log.d(TAG, "═══════════════════════════════════════════════════════")

        // Clear clipboard to prevent interference from previous tests
        clearClipboard()

        Log.d(TAG, "✅ Test setup complete")
    }

    /**
     * Called after each test method finishes (success or failure)
     *
     * Cleanup Operations:
     * 1. Clear clipboard (cleanup test artifacts)
     * 2. Log test completion
     *
     * This ALWAYS runs, even if test fails.
     * Ensures clean state for next test.
     */
    override fun finished(description: Description) {
        // Clear clipboard to clean up test artifacts
        clearClipboard()

        Log.d(TAG, "✅ Test cleanup complete")
        Log.d(TAG, "Finished test: ${description.methodName}")
        Log.d(TAG, "═══════════════════════════════════════════════════════")
    }

    /**
     * Called when test succeeds
     *
     * Logs success for debugging and test reports.
     */
    override fun succeeded(description: Description) {
        Log.d(TAG, "✅✅✅ TEST PASSED: ${description.methodName} ✅✅✅")
    }

    /**
     * Called when test fails
     *
     * Logs failure details for debugging.
     * Includes exception information if available.
     */
    override fun failed(e: Throwable?, description: Description) {
        Log.e(TAG, "❌❌❌ TEST FAILED: ${description.methodName} ❌❌❌")
        Log.e(TAG, "Failure reason: ${e?.message}")
        Log.e(TAG, "Exception type: ${e?.javaClass?.simpleName}")

        // Log stack trace for debugging
        if (e != null) {
            Log.e(TAG, "Stack trace:", e)
        }
    }

    /**
     * Clear clipboard to prevent test interference
     *
     * Why this is important:
     * - Clipboard is shared across all tests
     * - A test that copies text can affect the next test
     * - Clearing ensures isolated test environment
     *
     * Note: clearPrimaryClip() is safe to call even if clipboard is empty.
     */
    private fun clearClipboard() {
        try {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.clearPrimaryClip()
            Log.d(TAG, "Clipboard cleared")
        } catch (e: Exception) {
            Log.w(TAG, "Failed to clear clipboard: ${e.message}")
            // Don't fail test if clipboard clear fails
            // This is a nice-to-have, not essential
        }
    }
}

/**
 * Extended Test Rule with custom reset logic
 *
 * Purpose: For tests that need additional setup/cleanup beyond clipboard
 *
 * Usage:
 * ```
 * @get:Rule
 * val editorRule = EditorTestRule.withCustomReset {
 *     // Custom reset logic here
 *     // e.g., reset shared preferences, clear database, etc.
 * }
 * ```
 *
 * Design Pattern: Builder Pattern
 * - Allows customization of rule behavior
 * - Maintains backward compatibility
 * - Clear API for extension
 */
class ExtendedEditorTestRule(
    private val customReset: (() -> Unit)? = null
) : TestWatcher() {

    companion object {
        private const val TAG = "ExtendedEditorRule"

        /**
         * Factory method for creating rule with custom reset
         */
        fun withCustomReset(resetAction: () -> Unit): ExtendedEditorTestRule {
            return ExtendedEditorTestRule(resetAction)
        }
    }

    override fun starting(description: Description) {
        Log.d(TAG, "Starting test: ${description.methodName}")

        // Standard clipboard clear
        clearClipboard()

        // Custom reset if provided
        customReset?.invoke()

        Log.d(TAG, "✅ Test setup complete (with custom reset)")
    }

    override fun finished(description: Description) {
        // Standard clipboard clear
        clearClipboard()

        // Custom reset if provided
        customReset?.invoke()

        Log.d(TAG, "✅ Test cleanup complete (with custom reset)")
    }

    override fun succeeded(description: Description) {
        Log.d(TAG, "✅ TEST PASSED: ${description.methodName}")
    }

    override fun failed(e: Throwable?, description: Description) {
        Log.e(TAG, "❌ TEST FAILED: ${description.methodName}")
        Log.e(TAG, "Failure: ${e?.message}", e)
    }

    private fun clearClipboard() {
        try {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.clearPrimaryClip()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to clear clipboard: ${e.message}")
        }
    }
}
