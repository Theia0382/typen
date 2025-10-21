package com.starpiece.docunote.ui.rules

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * Test Rule for Clipboard Management
 *
 * Purpose: Provide consistent clipboard setup and cleanup for tests
 *
 * Design Pattern: JUnit Test Rule (TestWatcher)
 * - Runs before and after each test method
 * - Handles clipboard clear/restore operations
 * - Provides test isolation for clipboard-dependent tests
 *
 * Benefits:
 * - Prevents clipboard interference between tests
 * - Ensures clean clipboard state for each test
 * - Optionally preserves original clipboard content
 * - Clear logging for debugging clipboard issues
 *
 * Usage:
 * ```
 * @RunWith(AndroidJUnit4::class)
 * class ContextMenuTest {
 *
 *     @get:Rule
 *     val clipboardRule = ClipboardRule()
 *
 *     @Test
 *     fun testCopyOperation() {
 *         // Test starts with empty clipboard
 *         // Clipboard cleared after test
 *     }
 * }
 * ```
 *
 * Use Cases:
 * 1. Context menu copy/paste tests
 * 2. Clipboard-dependent operations
 * 3. Tests requiring clean clipboard state
 * 4. Tests that should not affect other tests' clipboard
 *
 * Design Principles:
 * - Minimal side effects
 * - Fail-safe cleanup (always runs)
 * - Clear logging for debugging
 * - Optional clipboard preservation
 */
class ClipboardRule(
    /**
     * Whether to preserve clipboard content before test
     * and restore it after test completes.
     *
     * Default: false (don't preserve)
     *
     * Set to true if tests need to verify clipboard wasn't modified:
     * ```
     * @get:Rule
     * val clipboardRule = ClipboardRule(preserveClipboard = true)
     * ```
     */
    private val preserveClipboard: Boolean = false
) : TestWatcher() {

    companion object {
        private const val TAG = "ClipboardRule"
    }

    /**
     * Saved clipboard content (if preserveClipboard = true)
     */
    private var savedClipData: ClipData? = null

    /**
     * Called before each test method starts
     *
     * Setup Operations:
     * 1. Save current clipboard content (if preserve enabled)
     * 2. Clear clipboard
     * 3. Log clipboard state
     *
     * This ensures each test starts with empty clipboard.
     */
    override fun starting(description: Description) {
        Log.d(TAG, "─────────────────────────────────────────────────────────")
        Log.d(TAG, "Starting clipboard setup for: ${description.methodName}")

        try {
            val clipboard = getClipboard()

            // Save current clipboard if preservation enabled
            if (preserveClipboard) {
                savedClipData = clipboard.primaryClip
                Log.d(TAG, "Clipboard content saved: ${getClipboardSummary(savedClipData)}")
            }

            // Clear clipboard for test
            clipboard.clearPrimaryClip()
            Log.d(TAG, "✅ Clipboard cleared")

        } catch (e: Exception) {
            Log.e(TAG, "⚠️ Failed to setup clipboard: ${e.message}", e)
            // Don't fail test, clipboard operations are best-effort
        }

        Log.d(TAG, "Clipboard setup complete")
    }

    /**
     * Called after each test method finishes (success or failure)
     *
     * Cleanup Operations:
     * 1. Restore clipboard content (if preservation enabled)
     * 2. Otherwise, clear clipboard
     * 3. Log final state
     *
     * This ALWAYS runs, even if test fails.
     * Ensures clean state for next test.
     */
    override fun finished(description: Description) {
        try {
            val clipboard = getClipboard()
            val clipDataToRestore = savedClipData

            if (preserveClipboard && clipDataToRestore != null) {
                // Restore original clipboard content
                clipboard.setPrimaryClip(clipDataToRestore)
                Log.d(TAG, "✅ Clipboard content restored: ${getClipboardSummary(clipDataToRestore)}")
            } else {
                // Clear clipboard for next test
                clipboard.clearPrimaryClip()
                Log.d(TAG, "✅ Clipboard cleared for next test")
            }

        } catch (e: Exception) {
            Log.e(TAG, "⚠️ Failed to cleanup clipboard: ${e.message}", e)
            // Don't fail test, clipboard operations are best-effort
        }

        Log.d(TAG, "Clipboard cleanup complete for: ${description.methodName}")
        Log.d(TAG, "─────────────────────────────────────────────────────────")
    }

    /**
     * Called when test succeeds
     *
     * Logs success for debugging.
     */
    override fun succeeded(description: Description) {
        Log.d(TAG, "✅ TEST PASSED (clipboard state clean): ${description.methodName}")
    }

    /**
     * Called when test fails
     *
     * Logs failure and clipboard state for debugging.
     */
    override fun failed(e: Throwable?, description: Description) {
        Log.e(TAG, "❌ TEST FAILED: ${description.methodName}")
        Log.e(TAG, "Failure reason: ${e?.message}")

        // Log current clipboard state for debugging
        try {
            val clipboard = getClipboard()
            val currentClip = clipboard.primaryClip
            Log.d(TAG, "Clipboard state at failure: ${getClipboardSummary(currentClip)}")
        } catch (ex: Exception) {
            Log.e(TAG, "Failed to retrieve clipboard state: ${ex.message}")
        }

        // Log stack trace for debugging
        if (e != null) {
            Log.e(TAG, "Stack trace:", e)
        }
    }

    /**
     * Get ClipboardManager instance
     */
    private fun getClipboard(): ClipboardManager {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        return context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    }

    /**
     * Get human-readable summary of ClipData
     *
     * Useful for logging clipboard content without exposing sensitive data.
     */
    private fun getClipboardSummary(clipData: ClipData?): String {
        if (clipData == null) {
            return "[empty]"
        }

        val itemCount = clipData.itemCount
        if (itemCount == 0) {
            return "[no items]"
        }

        val firstItem = clipData.getItemAt(0)
        val text = firstItem.text?.toString() ?: "[null]"
        val preview = if (text.length > 30) {
            "${text.substring(0, 30)}..."
        } else {
            text
        }

        return "[${itemCount} item(s), first: '$preview']"
    }
}

/**
 * Extended Clipboard Rule with custom validation
 *
 * Purpose: For tests that need to validate clipboard state
 *
 * Usage:
 * ```
 * @get:Rule
 * val clipboardRule = ClipboardRule.withValidation { clipData ->
 *     // Custom validation logic
 *     assertThat(clipData).isNotNull()
 * }
 * ```
 */
class ValidatingClipboardRule(
    private val validator: ((ClipData?) -> Unit)? = null
) : TestWatcher() {

    companion object {
        private const val TAG = "ValidatingClipboardRule"

        /**
         * Factory method for creating rule with custom validation
         */
        fun withValidation(validate: (ClipData?) -> Unit): ValidatingClipboardRule {
            return ValidatingClipboardRule(validate)
        }
    }

    override fun starting(description: Description) {
        Log.d(TAG, "Starting clipboard validation for: ${description.methodName}")

        try {
            val clipboard = getClipboard()
            clipboard.clearPrimaryClip()
            Log.d(TAG, "✅ Clipboard cleared")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to clear clipboard: ${e.message}", e)
        }
    }

    override fun finished(description: Description) {
        try {
            val clipboard = getClipboard()
            val clipData = clipboard.primaryClip

            // Run custom validation if provided
            validator?.invoke(clipData)

            // Clear clipboard
            clipboard.clearPrimaryClip()
            Log.d(TAG, "✅ Clipboard validation complete and cleared")

        } catch (e: Exception) {
            Log.e(TAG, "Clipboard validation failed: ${e.message}", e)
            throw e  // Fail test if validation fails
        }
    }

    override fun succeeded(description: Description) {
        Log.d(TAG, "✅ TEST PASSED (with clipboard validation): ${description.methodName}")
    }

    override fun failed(e: Throwable?, description: Description) {
        Log.e(TAG, "❌ TEST FAILED: ${description.methodName}")
        Log.e(TAG, "Failure: ${e?.message}", e)
    }

    private fun getClipboard(): ClipboardManager {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        return context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    }
}
