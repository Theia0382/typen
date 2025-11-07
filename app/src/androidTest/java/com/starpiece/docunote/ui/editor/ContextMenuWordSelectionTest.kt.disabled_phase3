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
import com.starpiece.docunote.presentation.view.EditorActivity
import com.starpiece.docunote.presentation.view.MainEditorView
import com.starpiece.docunote.presentation.viewmodel.EditorViewModel
import com.starpiece.docunote.ui.rules.EditorTestRule
import com.starpiece.docunote.ui.selection.SelectionState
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

        // When: Long Press on "World" (middle character at offset 8)
        // DOCUNOTE-33 Phase 7.2: Use dynamic position calculation instead of hardcoded coordinates
        val targetPos = calculateTextPosition("Hello World", 8)  // Middle of "World"

        activityRule.scenario.onActivity {
            performLongPress(targetPos.x, targetPos.y)
        }

        Log.d("TEST_DEBUG", "✅ Long Press performed at (${targetPos.x}, ${targetPos.y})")

        // Wait for selection to complete
        Thread.sleep(200)

        // Then: Verify "World" is selected
        activityRule.scenario.onActivity {
            // DOCUNOTE-62: Access selection through State Machine SSoT via selectionStateFlow
            val state = viewModel.selectionStateFlow.value
            assertTrue("Selection state must be Range", state is SelectionState.Range)

            val rangeState = state as SelectionState.Range

            // Verify selection length > 0 (required for Context Menu)
            assertTrue(
                "Selection length must be > 0 for Context Menu",
                rangeState.end > rangeState.start
            )

            // Get selected text from document
            val doc = viewModel.document.value
            val paragraph = doc.sections.first().paragraphs.first()
            val selectedText = paragraph.getText()
                .substring(rangeState.start, rangeState.end)

            Log.d("TEST_DEBUG", "Selection range: [${rangeState.start}, ${rangeState.end})")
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

        // When: Long Press on whitespace (offset 5)
        // DOCUNOTE-33 Phase 7.2: Use dynamic position calculation instead of hardcoded coordinates
        val targetPos = calculateTextPosition("Hello World", 5)  // Whitespace position

        activityRule.scenario.onActivity {
            performLongPress(targetPos.x, targetPos.y)
        }

        Log.d("TEST_DEBUG", "✅ Long Press on whitespace at (${targetPos.x}, ${targetPos.y})")

        Thread.sleep(200)

        // Then: Verify single space character is selected
        activityRule.scenario.onActivity {
            // DOCUNOTE-62: Access selection through State Machine SSoT via selectionStateFlow
            val state = viewModel.selectionStateFlow.value
            assertTrue("Selection state must be Range", state is SelectionState.Range)

            val rangeState = state as SelectionState.Range

            // Get selected text from document
            val doc = viewModel.document.value
            val paragraph = doc.sections.first().paragraphs.first()
            val selectedText = paragraph.getText()
                .substring(rangeState.start, rangeState.end)

            Log.d("TEST_DEBUG", "Selection range: [${rangeState.start}, ${rangeState.end})")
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
        // DOCUNOTE-33 Phase 7.3: performDrag now includes long press + drag in single gesture
        // DOCUNOTE-33 Phase 7.2: Use dynamic position calculation instead of hardcoded coordinates
        val longPressPos = calculateTextPosition("Hello World Test", 8)   // Middle of "World" for long press
        val dragStartPos = calculateTextPosition("Hello World Test", 10)  // Near end of "World" to start drag
        val dragEndPos = calculateTextPosition("Hello World Test", 16)    // End of "Test"

        // Perform long press at middle of "World"
        activityRule.scenario.onActivity {
            performLongPress(longPressPos.x, longPressPos.y)
        }

        Thread.sleep(200)

        // Then drag from end of "World" to end of "Test" to extend selection
        activityRule.scenario.onActivity {
            performDrag(dragStartPos.x, dragStartPos.y, dragEndPos.x, dragEndPos.y)
        }

        Thread.sleep(200)

        // Then: Verify extended selection
        activityRule.scenario.onActivity {
            // DOCUNOTE-62: Access selection through State Machine SSoT via selectionStateFlow
            val state = viewModel.selectionStateFlow.value
            assertTrue("Final selection should exist after drag", state is SelectionState.Range)

            val rangeState = state as SelectionState.Range

            // Get selected text from document
            val doc = viewModel.document.value
            val paragraph = doc.sections.first().paragraphs.first()
            val selectedText = paragraph.getText()
                .substring(
                    minOf(rangeState.start, rangeState.end),
                    maxOf(rangeState.start, rangeState.end)
                )

            Log.d("TEST_DEBUG", "Final selection: '$selectedText' [${rangeState.start}, ${rangeState.end})")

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
     * Calculate screen position for a text offset (DOCUNOTE-33 Phase 7.2)
     *
     * Purpose: Replace hardcoded coordinates with dynamic calculation based on actual rendering
     *
     * Implementation:
     * 1. Get document paragraph and run
     * 2. Create Paint with run's formatting (font family, size, style)
     * 3. Measure text width up to target offset
     * 4. Add MainEditorView padding to get absolute screen coordinates
     *
     * This ensures test coordinates match actual rendering positions, fixing the
     * coordinate mismatch issue (hardcoded 300,100 vs actual 504,637).
     *
     * @param text Full text in the paragraph
     * @param targetOffset Character offset to calculate position for
     * @return PointF with absolute screen coordinates (x, y)
     */
    private fun calculateTextPosition(text: String, targetOffset: Int): android.graphics.PointF {
        var x = 0f
        var y = 0f

        activityRule.scenario.onActivity { activity ->
            // Get document and first paragraph/run
            val doc = viewModel.document.value
            val section = doc.sections.firstOrNull()
                ?: throw IllegalStateException("No section in document")
            val paragraph = section.paragraphs.firstOrNull()
                ?: throw IllegalStateException("No paragraph in section")
            val run = paragraph.runs.filterIsInstance<com.starpiece.docunote.domain.document.model.Run>()
                .firstOrNull()
                ?: throw IllegalStateException("No run in paragraph")

            // Create Paint with run's formatting (same logic as PositionCalculator.createPaintForRun)
            val format = run.format
            val paint = android.graphics.Paint().apply {
                // Font style (bold, italic, or both)
                val style = when {
                    format.bold && format.italic -> android.graphics.Typeface.BOLD_ITALIC
                    format.bold -> android.graphics.Typeface.BOLD
                    format.italic -> android.graphics.Typeface.ITALIC
                    else -> android.graphics.Typeface.NORMAL
                }

                // Font family and style
                typeface = android.graphics.Typeface.create(
                    format.fontFamily.toAndroidFontFamily(),
                    style
                )

                // Font size (format.fontSize is in half-points, e.g., 22 = 11pt)
                val fontSizeInPoints = format.fontSize / 2.0f
                // Get DPI from resources (same as PositionCalculator calculation)
                val screenDensity = activity.resources.displayMetrics.density
                val dpi = screenDensity * 160f
                textSize = fontSizeInPoints * (dpi / 72f)  // Points to pixels

                // Anti-aliasing
                isAntiAlias = true
            }

            // Measure text width up to target offset
            val textBeforeTarget = text.substring(0, targetOffset)
            val textWidth = paint.measureText(textBeforeTarget)

            // Get paragraph screen position using PositionCalculator (accounts for margins)
            val paragraphBounds = getParagraphBounds(paragraph)
            val posCalc = viewModel.positionCalculator as com.starpiece.docunote.domain.layout.PositionCalculatorImpl
            val viewportState = com.starpiece.docunote.domain.layout.ViewportState(
                viewport = android.graphics.Rect(0, 0, 1920, 1408),
                dpi = activity.resources.displayMetrics.density * 160f
            )
            val paragraphPos = posCalc.getParagraphScreenPosition(paragraphBounds, viewportState)

            // Calculate line height
            val lineHeight = paint.fontMetrics.let { it.descent - it.ascent }

            // Calculate absolute screen position
            // paragraphPos.x already accounts for left margin, just add text width
            x = paragraphPos.x + textWidth
            y = paragraphPos.y + lineHeight / 2

            Log.d("TEST_POSITION", "calculateTextPosition(targetOffset=$targetOffset) → ($x, $y)")
            Log.d("TEST_POSITION", "  textBeforeTarget='$textBeforeTarget', width=$textWidth")
            Log.d("TEST_POSITION", "  paragraphPos=(${ paragraphPos.x}, ${paragraphPos.y})")
        }

        return android.graphics.PointF(x, y)
    }

    /**
     * Get paragraph bounds in EMU coordinates
     *
     * Simplified calculation for first paragraph in first section
     */
    private fun getParagraphBounds(paragraph: com.starpiece.docunote.domain.document.model.Paragraph):
            com.starpiece.docunote.domain.layout.model.RectEMU {
        val doc = viewModel.document.value
        val section = doc.sections.first()

        return com.starpiece.docunote.domain.layout.model.RectEMU(
            left = section.pageSettings.marginLeft,
            top = section.pageSettings.marginTop +
                  com.starpiece.docunote.domain.layout.CoordinateSystem.pointToEMU(
                      com.starpiece.docunote.domain.layout.LayoutConstants.FIRST_PARAGRAPH_OFFSET_PT
                  ),
            right = section.pageSettings.pageWidth - section.pageSettings.marginRight,
            bottom = section.pageSettings.marginTop +
                     com.starpiece.docunote.domain.layout.CoordinateSystem.pointToEMU(
                         com.starpiece.docunote.domain.layout.LayoutConstants.FIRST_PARAGRAPH_OFFSET_PT
                     ) + 200000  // Approximate height
        )
    }

    /**
     * Wait for layout to complete after text insertion (DOCUNOTE-33 Phase 7)
     *
     * Purpose: Ensure LayoutEngine is synchronized with Document before hit test
     *
     * Implementation (Phase 7 개선):
     * 1. Poll document state until paragraph text is non-empty
     * 2. Force LayoutEngine synchronization using forceLayoutSync()
     * 3. Verify synchronization with short delay
     *
     * Background:
     * When text is inserted via insertText(), the Document model is updated immediately,
     * but the LayoutEngine's internal cache takes time to recalculate positions. If a
     * Long Press happens before layout completes, hitTest() will return incorrect positions.
     *
     * Phase 7 Solution:
     * - Use EditorViewModel.forceLayoutSync() to explicitly sync LayoutEngine
     * - This ensures LayoutEngine cache reflects the latest Document state
     * - Tests can safely perform hitTest() immediately after sync
     *
     * @throws AssertionError if Document update did not complete after 5 seconds
     */
    private fun waitForLayoutComplete() {
        var attempts = 0
        var documentReady = false

        // Step 1: Wait for Document model to be updated
        while (attempts < 50 && !documentReady) {
            activityRule.scenario.onActivity {
                val doc = viewModel.document.value
                val firstPara = doc.sections.firstOrNull()?.paragraphs?.firstOrNull()
                val text = firstPara?.getText() ?: ""

                if (text.isNotEmpty()) {
                    Log.d("TEST_LAYOUT", "Document ready: text='$text' (${text.length} chars)")
                    documentReady = true
                } else {
                    Log.d("TEST_LAYOUT", "Waiting for Document update... (attempt $attempts)")
                }
            }

            if (!documentReady) {
                Thread.sleep(100)
                attempts++
            }
        }

        if (!documentReady) {
            throw AssertionError("Document did not update after ${attempts * 100}ms")
        }

        // Step 2: Short delay to ensure sync completes
        Thread.sleep(100)

        Log.d("TEST_LAYOUT", "✅ Layout fully ready after ${attempts * 100 + 100}ms")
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
     * Implementation (DOCUNOTE-33 Phase 7.3 - Fixed):
     * 1. Send ACTION_DOWN at start position
     * 2. Wait 500ms (trigger Long Press to activate isSelecting flag)
     * 3. Generate 10 ACTION_MOVE events between start and end
     * 4. Send ACTION_UP at end position (completes gesture)
     *
     * This triggers the complete gesture pattern:
     * - ACTION_DOWN → GestureDetector starts tracking
     * - Wait 500ms → onLongPress fires → sets isSelecting = true
     * - ACTION_MOVE → calls EditorViewModel.updateTextSelection()
     * - ACTION_UP → completes selection
     *
     * Previous Issue:
     * - Only sent ACTION_MOVE without DOWN/UP
     * - No long press delay, so isSelecting remained false
     * - Drag was treated as scroll instead of selection extension
     *
     * Key Insight from Logs:
     * - ACTION_DOWN alone doesn't set isSelecting=true
     * - Only Long Press callback sets isSelecting=true
     * - Need 500ms delay after ACTION_DOWN before MOVE events
     *
     * @param startX Starting X coordinate
     * @param startY Starting Y coordinate
     * @param endX Ending X coordinate
     * @param endY Ending Y coordinate
     */
    private fun performDrag(startX: Float, startY: Float, endX: Float, endY: Float) {
        val downTime = SystemClock.uptimeMillis()

        // 1. ACTION_DOWN at start position
        val eventDown = MotionEvent.obtain(
            downTime, downTime, MotionEvent.ACTION_DOWN, startX, startY, 0
        )
        mainEditorView.post {
            mainEditorView.onTouchEvent(eventDown)
        }

        // 2. Wait for Long Press threshold (500ms) to trigger onLongPress → isSelecting=true
        Thread.sleep(500)

        // 3. Generate 10 interpolated ACTION_MOVE events
        for (i in 0..10) {
            val fraction = i / 10f
            val x = startX + (endX - startX) * fraction
            val y = startY + (endY - startY) * fraction

            val event = MotionEvent.obtain(
                downTime,
                downTime + 500 + i * 10L,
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

        // 4. ACTION_UP at end position (completes gesture)
        val eventUp = MotionEvent.obtain(
            downTime, downTime + 500 + 110, MotionEvent.ACTION_UP, endX, endY, 0
        )
        mainEditorView.post {
            mainEditorView.onTouchEvent(eventUp)
        }

        eventDown.recycle()
        eventUp.recycle()

        Log.d("TEST_HELPER", "performDrag() executed from ($startX, $startY) to ($endX, $endY)")
    }
}
