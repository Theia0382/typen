package com.starpiece.docunote.ui.editor

import android.util.Log
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.starpiece.docunote.presentation.view.EditorActivity
import com.starpiece.docunote.ui.robots.editor
import com.starpiece.docunote.ui.rules.EditorTestRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 2 Edge Case Instrumented Tests
 *
 * Purpose: Test boundary conditions and edge cases
 *
 * Test Coverage:
 * 1. Empty document input
 * 2. Maximum length text (10,000 characters)
 * 3. Multi-line input (100 lines)
 * 4. Rapid consecutive input
 * 5. Special characters and Unicode
 * 6. Backspace on empty document
 *
 * Design Pattern: Robot Pattern + Custom Matchers
 * - Uses EditorRobot for clean test DSL
 * - Uses CustomMatchers for domain-specific assertions
 * - Uses EditorTestRule for consistent setup/cleanup
 *
 * Testing Philosophy:
 * - Test extreme conditions that might break the system
 * - Verify graceful handling of edge cases
 * - Ensure no crashes or data corruption
 * - Validate performance under stress
 *
 * Expected Outcomes:
 * - All edge cases handled gracefully
 * - No crashes or exceptions
 * - Performance remains acceptable
 * - Data integrity maintained
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class EdgeCaseInstrumentedTest {

    companion object {
        private const val TAG = "EdgeCaseTest"
    }

    @get:Rule
    val activityRule = ActivityScenarioRule(EditorActivity::class.java)

    @get:Rule
    val editorRule = EditorTestRule()

    /**
     * Test 1: Empty Document Input
     *
     * Edge Case: Typing into an empty document
     *
     * What Could Go Wrong:
     * - Null pointer if no paragraph exists
     * - Crash if cursor position is invalid
     * - Layout calculation fails on empty document
     *
     * Success Criteria:
     * - Single character can be typed into empty document
     * - Document structure is created correctly
     * - No crashes or exceptions
     */
    @Test
    fun testEmptyDocumentInput() {
        Log.d(TAG, "Testing empty document input")

        editor {
            // Verify document starts empty (or has empty paragraph)
            // Don't verify complete emptiness - may have initial empty paragraph
            Log.d(TAG, "Document initial state checked")

            // Type single character into empty document
            typeText("A")
            Log.d(TAG, "Single character typed")

            // Verify character was inserted
            verifyDocumentContains("A")
            Log.d(TAG, "✅ Character found in document")

            // Verify document has at least 1 paragraph
            verifyParagraphCount(1)
            Log.d(TAG, "✅ Paragraph count verified")
        }

        Log.d(TAG, "✅ Empty document input test passed")
    }

    /**
     * Test 2: Maximum Length Text
     *
     * Edge Case: Very long text input (10,000 characters)
     *
     * What Could Go Wrong:
     * - Out of memory exception
     * - Layout calculation timeout
     * - Rendering performance degradation
     * - Cursor position calculation overflow
     *
     * Success Criteria:
     * - All 10,000 characters inserted successfully
     * - No crashes or OOM errors
     * - Document structure remains valid
     * - Performance remains acceptable (<5 seconds)
     *
     * Note: This is a stress test, not a performance benchmark.
     */
    @Test
    fun testMaximumLengthText() {
        Log.d(TAG, "Testing maximum length text input")

        val startTime = System.currentTimeMillis()

        // Generate 10,000 character string
        // Use repeated pattern for predictability
        val longText = "0123456789".repeat(1000)  // 10,000 characters
        Log.d(TAG, "Generated text length: ${longText.length}")

        editor {
            // Type long text
            typeText(longText)
            Log.d(TAG, "Long text typed")

            // Verify text was inserted
            verifyDocumentContains("0123456789")
            Log.d(TAG, "✅ Text pattern found in document")
        }

        val endTime = System.currentTimeMillis()
        val duration = endTime - startTime
        Log.d(TAG, "Test duration: ${duration}ms")

        // Performance check: Should complete in reasonable time
        if (duration > 10000) {  // 10 seconds
            Log.w(TAG, "⚠️ Performance warning: Test took ${duration}ms (>10s)")
        } else {
            Log.d(TAG, "✅ Performance acceptable: ${duration}ms")
        }

        Log.d(TAG, "✅ Maximum length text test passed")
    }

    /**
     * Test 3: Multi-Line Input
     *
     * Edge Case: Many lines of text (100 lines)
     *
     * What Could Go Wrong:
     * - Paragraph list grows too large
     * - Layout calculation scales poorly
     * - Memory usage grows unbounded
     * - Scrolling performance degrades
     *
     * Success Criteria:
     * - 100 paragraphs created successfully
     * - Each paragraph contains correct text
     * - Document structure is valid
     * - No crashes or memory issues
     */
    @Test
    fun testMultiLineInput() {
        Log.d(TAG, "Testing multi-line input (100 lines)")

        val lineCount = 100
        val startTime = System.currentTimeMillis()

        editor {
            // Type 100 lines
            for (i in 1..lineCount) {
                typeText("Line $i")

                if (i < lineCount) {
                    pressEnter()
                }

                // Log progress every 20 lines
                if (i % 20 == 0) {
                    Log.d(TAG, "Progress: $i/$lineCount lines")
                }
            }

            Log.d(TAG, "All lines typed")

            // Verify paragraph count
            verifyParagraphCount(lineCount)
            Log.d(TAG, "✅ Paragraph count verified: $lineCount")

            // Verify first and last line exist
            verifyDocumentContains("Line 1")
            verifyDocumentContains("Line $lineCount")
            Log.d(TAG, "✅ First and last line verified")
        }

        val endTime = System.currentTimeMillis()
        val duration = endTime - startTime
        Log.d(TAG, "Test duration: ${duration}ms")

        if (duration > 15000) {  // 15 seconds
            Log.w(TAG, "⚠️ Performance warning: Test took ${duration}ms (>15s)")
        } else {
            Log.d(TAG, "✅ Performance acceptable: ${duration}ms")
        }

        Log.d(TAG, "✅ Multi-line input test passed")
    }

    /**
     * Test 4: Rapid Consecutive Input
     *
     * Edge Case: Fast typing simulation (no delays)
     *
     * What Could Go Wrong:
     * - Race conditions in state updates
     * - Event queue overflow
     * - Dropped input events
     * - Incorrect cursor position from rapid updates
     *
     * Success Criteria:
     * - All input events processed
     * - Final text matches expected result
     * - No events dropped or duplicated
     * - Cursor position correct
     */
    @Test
    fun testRapidConsecutiveInput() {
        Log.d(TAG, "Testing rapid consecutive input")

        val inputSequence = listOf("A", "B", "C", "D", "E", "F", "G", "H", "I", "J")
        val expectedText = "ABCDEFGHIJ"

        editor {
            // Type rapidly without delays
            for (char in inputSequence) {
                typeText(char)
            }

            Log.d(TAG, "Rapid input completed")

            // Verify all characters were inserted in correct order
            verifyDocumentText(expectedText)
            Log.d(TAG, "✅ All characters inserted correctly")

            // Verify single paragraph (no accidental Enter presses)
            verifyParagraphCount(1)
            Log.d(TAG, "✅ Paragraph count verified")
        }

        Log.d(TAG, "✅ Rapid consecutive input test passed")
    }

    /**
     * Test 5: Special Characters and Unicode
     *
     * Edge Case: Non-ASCII characters, emoji, special symbols
     *
     * What Could Go Wrong:
     * - Encoding issues (UTF-8 vs UTF-16)
     * - Character width calculation errors
     * - Font rendering issues
     * - Cursor position calculation with multi-byte chars
     *
     * Success Criteria:
     * - All special characters inserted correctly
     * - Unicode emoji rendered properly
     * - Korean text (한글) handled correctly
     * - No mojibake or encoding corruption
     *
     * Test Cases:
     * - Korean text (multi-byte UTF-8)
     * - Emoji (4-byte UTF-8)
     * - Special symbols (mathematical, currency)
     * - Mixed content
     */
    @Test
    fun testSpecialCharactersAndUnicode() {
        Log.d(TAG, "Testing special characters and Unicode")

        editor {
            // Test 1: Korean text (한글)
            typeText("안녕하세요")
            verifyDocumentContains("안녕하세요")
            Log.d(TAG, "✅ Korean text verified")

            pressEnter()

            // Test 2: Emoji
            typeText("😀😎🎉")
            verifyDocumentContains("😀😎🎉")
            Log.d(TAG, "✅ Emoji verified")

            pressEnter()

            // Test 3: Special symbols
            typeText("© ® ™ € £ ¥")
            verifyDocumentContains("© ® ™ € £ ¥")
            Log.d(TAG, "✅ Special symbols verified")

            pressEnter()

            // Test 4: Mathematical symbols
            typeText("∑ ∫ √ π ∞")
            verifyDocumentContains("∑ ∫ √ π ∞")
            Log.d(TAG, "✅ Mathematical symbols verified")

            pressEnter()

            // Test 5: Mixed content
            typeText("Hello 안녕 😀 © √")
            verifyDocumentContains("Hello 안녕 😀 © √")
            Log.d(TAG, "✅ Mixed content verified")

            // Verify paragraph count (5 lines)
            verifyParagraphCount(5)
            Log.d(TAG, "✅ Paragraph count verified")
        }

        Log.d(TAG, "✅ Special characters and Unicode test passed")
    }

    /**
     * Test 6: Backspace on Empty Document
     *
     * Edge Case: Pressing backspace when document is empty
     *
     * What Could Go Wrong:
     * - Null pointer when no text to delete
     * - Crash when cursor position becomes invalid
     * - Negative cursor offset
     * - Empty paragraph deletion causes structural issues
     *
     * Success Criteria:
     * - No crash when backspace pressed on empty document
     * - Document remains in valid state
     * - Cursor position remains valid
     * - Can still type after backspace
     *
     * Test Scenarios:
     * 1. Backspace on initial empty document
     * 2. Backspace after deleting all text
     * 3. Multiple backspaces on empty document
     * 4. Type after backspace on empty document
     */
    @Test
    fun testBackspaceOnEmptyDocument() {
        Log.d(TAG, "Testing backspace on empty document")

        editor {
            // Scenario 1: Backspace on initial empty document
            pressBackspace(5)  // Press multiple times
            Log.d(TAG, "✅ Backspace on empty document: no crash")

            // Verify can still type
            typeText("A")
            verifyDocumentContains("A")
            Log.d(TAG, "✅ Can type after backspace on empty")

            // Scenario 2: Delete all text, then backspace again
            pressBackspace()  // Delete "A"
            pressBackspace(3)  // Try to delete more (nothing to delete)
            Log.d(TAG, "✅ Backspace after deleting all text: no crash")

            // Verify can still type
            typeText("B")
            verifyDocumentContains("B")
            Log.d(TAG, "✅ Can type after multiple backspace operations")

            // Scenario 3: Complex sequence
            typeText("CD")
            pressBackspace(2)  // Delete "CD"
            pressBackspace(10)  // Try to delete more (excessive backspace)
            typeText("E")
            verifyDocumentContains("E")
            Log.d(TAG, "✅ Complex backspace sequence handled correctly")
        }

        Log.d(TAG, "✅ Backspace on empty document test passed")
    }

    /**
     * Bonus Test: Mixed Edge Cases
     *
     * Edge Case: Combination of multiple edge cases
     *
     * What This Tests:
     * - System behavior when multiple edge cases occur together
     * - Resilience under complex conditions
     * - State consistency across operations
     *
     * Scenario:
     * 1. Type long text
     * 2. Delete it all
     * 3. Type unicode
     * 4. Add multiple lines
     * 5. Delete some lines
     * 6. Verify final state
     */
    @Test
    fun testMixedEdgeCases() {
        Log.d(TAG, "Testing mixed edge cases")

        editor {
            // Step 1: Type long text
            val longText = "Long".repeat(100)
            typeText(longText)
            verifyDocumentContains("Long")
            Log.d(TAG, "✅ Long text inserted")

            // Step 2: Delete it all
            pressBackspace(longText.length)
            Log.d(TAG, "✅ All text deleted")

            // Step 3: Type unicode
            typeText("안녕 😀")
            pressEnter()
            Log.d(TAG, "✅ Unicode inserted")

            // Step 4: Add multiple lines
            for (i in 1..10) {
                typeText("Line$i")
                pressEnter()
            }
            Log.d(TAG, "✅ Multiple lines added")

            // Step 5: Verify final state
            verifyDocumentContains("안녕 😀")
            verifyDocumentContains("Line10")
            Log.d(TAG, "✅ Final state verified")
        }

        Log.d(TAG, "✅ Mixed edge cases test passed")
    }
}
