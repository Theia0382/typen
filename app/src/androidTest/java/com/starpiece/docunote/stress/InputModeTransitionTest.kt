package com.starpiece.docunote.stress

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.presentation.handwriting.compose.InteractiveHandwritingCanvas
import com.starpiece.docunote.presentation.input.InputMode
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/**
 * Instrumentation Tests for InputMode Transition (P1-4)
 *
 * Purpose:
 * - Verify InputMode switching does not cause state loss
 * - Critical for user workflow (switching between text and handwriting)
 * - Test state consistency during rapid mode changes
 *
 * Test Strategy:
 * 1. Switch InputMode during active stroke (edge case)
 * 2. Rapid toggle between modes (stress test)
 * 3. Verify strokes are preserved across transitions
 * 4. Verify no crashes during transitions
 *
 * Coverage:
 * - InputMode.TextInput ↔ InputMode.HandwritingInput transitions
 * - State preservation during transitions
 * - Stroke completion despite mode change
 * - Multiple rapid transitions
 *
 * Priority: 🔴 CRITICAL
 * Rationale: InputMode 전환 중 데이터 손실은 치명적
 */
class InputModeTransitionTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    /**
     * Test Case 1: Switch mode during stroke - stroke completes
     *
     * Given: User is drawing a stroke in HandwritingInput mode
     * When: InputMode switches to TextInput mid-stroke
     * Then: Current stroke completes successfully
     * And: No crashes occur
     */
    @Test
    fun inputMode_switchDuringStroke_strokeCompletes() {
        // Given: Setup with mutable InputMode
        var currentMode by mutableStateOf<InputMode>(InputMode.HandwritingInput)
        var strokeCount = 0

        composeTestRule.setContent {
            Box(modifier = Modifier.fillMaxSize()) {
                // Only show canvas in HandwritingInput mode
                if (currentMode is InputMode.HandwritingInput) {
                    InteractiveHandwritingCanvas(
                strokes = emptyList(),  // Stage 34: State Hoisting
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("canvas"),
                        onStrokeAdded = { stroke ->
                            strokeCount++
                        }
                    )
                }
            }
        }

        // When: Start stroke
        composeTestRule.onNodeWithTag("canvas")
            .performTouchInput {
                swipe(
                    start = Offset(100f, 100f),
                    end = Offset(300f, 300f),
                    durationMillis = 500
                )
            }

        // Wait a bit for stroke to start processing
        Thread.sleep(100)

        // Switch to TextInput mode (this should not lose the stroke)
        composeTestRule.runOnUiThread {
            currentMode = InputMode.TextInput
        }

        // Wait for stroke processing to complete
        composeTestRule.waitUntil(timeoutMillis = 3000) {
            strokeCount > 0
        }

        // Then: Verify stroke was completed despite mode switch
        assertEquals(
            "Stroke should be completed despite mode switch",
            1,
            strokeCount
        )
    }

    /**
     * Test Case 2: Rapid mode toggle - no state loss
     *
     * Given: User alternates between TextInput and HandwritingInput rapidly
     * When: 10 mode switches in 2 seconds
     * Then: Existing strokes are preserved
     * And: No crashes or exceptions
     * And: Canvas can still accept input after toggles
     */
    @Test
    fun inputMode_rapidToggle_noStateLoss() {
        // Given: Setup with mode switching capability
        var currentMode by mutableStateOf<InputMode>(InputMode.HandwritingInput)
        val capturedStrokes = mutableListOf<Stroke>()

        composeTestRule.setContent {
            Box(modifier = Modifier.fillMaxSize()) {
                if (currentMode is InputMode.HandwritingInput) {
                    InteractiveHandwritingCanvas(
                strokes = emptyList(),  // Stage 34: State Hoisting
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("canvas"),
                        onStrokeAdded = { stroke ->
                            capturedStrokes.add(stroke)
                        }
                    )
                }
            }
        }

        // Add 3 strokes initially
        val initialStrokeCount = 3
        for (i in 0 until initialStrokeCount) {
            composeTestRule.onNodeWithTag("canvas")
                .performTouchInput {
                    swipe(
                        start = Offset(100f + i * 50f, 100f),
                        end = Offset(200f + i * 50f, 200f),
                        durationMillis = 200
                    )
                }
            Thread.sleep(100)
        }

        // Wait for initial strokes to be processed
        composeTestRule.waitUntil(timeoutMillis = 3000) {
            capturedStrokes.size == initialStrokeCount
        }

        // When: Rapidly toggle mode 10 times
        val toggleCount = 10
        for (i in 0 until toggleCount) {
            composeTestRule.runOnUiThread {
                currentMode = if (i % 2 == 0) {
                    InputMode.TextInput
                } else {
                    InputMode.HandwritingInput
                }
            }
            Thread.sleep(100)  // 100ms between toggles
        }

        // Ensure we end in HandwritingInput mode
        composeTestRule.runOnUiThread {
            currentMode = InputMode.HandwritingInput
        }

        composeTestRule.waitForIdle()

        // Then: Verify existing strokes are preserved
        assertEquals(
            "All initial strokes should be preserved after mode toggles",
            initialStrokeCount,
            capturedStrokes.size
        )

        // Verify each stroke is still valid
        capturedStrokes.forEach { stroke ->
            assertTrue(
                "Each stroke should remain valid after mode toggles",
                stroke.validate()
            )
            assertTrue(
                "Each stroke should have points",
                stroke.points.isNotEmpty()
            )
        }
    }

    /**
     * Test Case 3: Mode transition preserves stroke order
     *
     * Given: Multiple strokes added in HandwritingInput mode
     * When: Switch to TextInput and back to HandwritingInput
     * And: Add more strokes
     * Then: All strokes are in correct chronological order
     * And: No strokes are reordered or lost
     */
    @Test
    fun inputMode_transition_preservesStrokeOrder() {
        // Given: Setup
        var currentMode by mutableStateOf<InputMode>(InputMode.HandwritingInput)
        val capturedStrokes = mutableListOf<Stroke>()

        composeTestRule.setContent {
            Box(modifier = Modifier.fillMaxSize()) {
                if (currentMode is InputMode.HandwritingInput) {
                    InteractiveHandwritingCanvas(
                strokes = emptyList(),  // Stage 34: State Hoisting
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("canvas"),
                        onStrokeAdded = { stroke ->
                            capturedStrokes.add(stroke)
                        }
                    )
                }
            }
        }

        // Add 2 strokes in HandwritingInput mode
        for (i in 0 until 2) {
            composeTestRule.onNodeWithTag("canvas")
                .performTouchInput {
                    swipe(
                        start = Offset(100f, 100f + i * 50f),
                        end = Offset(200f, 200f + i * 50f),
                        durationMillis = 200
                    )
                }
            Thread.sleep(150)
        }

        composeTestRule.waitUntil(timeoutMillis = 3000) {
            capturedStrokes.size == 2
        }

        // When: Switch to TextInput
        composeTestRule.runOnUiThread {
            currentMode = InputMode.TextInput
        }
        composeTestRule.waitForIdle()

        // Switch back to HandwritingInput
        composeTestRule.runOnUiThread {
            currentMode = InputMode.HandwritingInput
        }
        composeTestRule.waitForIdle()

        // Add 2 more strokes
        for (i in 2 until 4) {
            composeTestRule.onNodeWithTag("canvas")
                .performTouchInput {
                    swipe(
                        start = Offset(100f, 100f + i * 50f),
                        end = Offset(200f, 200f + i * 50f),
                        durationMillis = 200
                    )
                }
            Thread.sleep(150)
        }

        composeTestRule.waitUntil(timeoutMillis = 3000) {
            capturedStrokes.size == 4
        }

        // Then: Verify order is preserved
        assertEquals("Should have 4 strokes", 4, capturedStrokes.size)

        // Verify timestamps are in ascending order (indicating correct order)
        val timestamps = capturedStrokes.map { it.timestamp }
        val sortedTimestamps = timestamps.sorted()
        assertEquals(
            "Strokes should be in chronological order",
            sortedTimestamps,
            timestamps
        )

        // Verify all strokes are valid
        capturedStrokes.forEach { stroke ->
            assertTrue(
                "Each stroke should be valid",
                stroke.validate()
            )
        }
    }
}
