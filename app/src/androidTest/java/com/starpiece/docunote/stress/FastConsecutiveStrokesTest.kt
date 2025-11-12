package com.starpiece.docunote.stress

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.presentation.handwriting.compose.InteractiveHandwritingCanvas
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/**
 * Instrumentation Tests for Fast Consecutive Strokes (P1-2)
 *
 * Purpose:
 * - Verify system handles rapid input without dropping strokes
 * - Critical for real-world handwriting scenarios
 * - Test MVP requirement: no event loss during normal writing speed
 *
 * Test Strategy:
 * 1. Simulate 10 strokes in 2 seconds (realistic handwriting speed)
 * 2. Verify all strokes are captured in ViewModel
 * 3. Verify stroke order is preserved
 * 4. No dropped events or race conditions
 *
 * Coverage:
 * - 10 strokes in 2 seconds (5 strokes/second)
 * - Rapid input without delay (0.1s interval)
 * - State consistency after rapid input
 *
 * Priority: 🔴 CRITICAL
 * Rationale: 손글씨 입력 손실은 사용자 경험 치명타
 */
class FastConsecutiveStrokesTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    /**
     * Test Case 1: 10 strokes in 2 seconds - all captured
     *
     * Given: InteractiveHandwritingCanvas with stroke callback
     * When: User performs 10 swipe gestures in 2 seconds
     * Then: All 10 strokes are captured via callback
     * And: Order is preserved
     */
    @Test
    fun handwriting_10StrokesIn2Seconds_allCaptured() {
        // Given: Setup canvas with stroke collection
        val capturedStrokes = mutableListOf<Stroke>()

        composeTestRule.setContent {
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

        // When: Perform 10 swipe gestures in 2 seconds
        val strokeCount = 10
        val totalDurationMs = 2000
        val intervalMs = totalDurationMs / strokeCount  // 200ms per stroke

        for (i in 0 until strokeCount) {
            composeTestRule.onNodeWithTag("canvas")
                .performTouchInput {
                    swipe(
                        start = Offset(100f + i * 20f, 100f),
                        end = Offset(200f + i * 20f, 200f),
                        durationMillis = (intervalMs * 0.8).toLong()  // 80% for swipe, 20% for gap
                    )
                }
            // Small gap between strokes (20% of interval)
            Thread.sleep((intervalMs * 0.2).toLong())
        }

        // Wait for all strokes to be processed
        composeTestRule.waitUntil(timeoutMillis = 5000) {
            capturedStrokes.size == strokeCount
        }

        // Then: Verify all 10 strokes are captured
        assertEquals(
            "All 10 strokes should be captured",
            strokeCount,
            capturedStrokes.size
        )

        // Verify strokes are non-empty and valid
        capturedStrokes.forEach { stroke ->
            assertTrue(
                "Each stroke should have points",
                stroke.points.isNotEmpty()
            )
            assertTrue(
                "Each stroke should be valid",
                stroke.validate()
            )
        }

        // Verify stroke timestamps are in order (chronological)
        val timestamps = capturedStrokes.map { it.timestamp }
        assertEquals(
            "Strokes should be in chronological order",
            timestamps,
            timestamps.sorted()
        )
    }

    /**
     * Test Case 2: Rapid input without delay - no dropped events
     *
     * Given: InteractiveHandwritingCanvas with stroke callback
     * When: User performs 5 strokes rapidly (0.1s interval)
     * Then: No strokes are dropped
     * And: All events are captured successfully
     */
    @Test
    fun handwriting_rapidInput_noDroppedEvents() {
        // Given: Setup canvas with stroke collection
        val capturedStrokes = mutableListOf<Stroke>()

        composeTestRule.setContent {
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

        // When: Perform 5 rapid strokes (0.1s = 100ms interval)
        val strokeCount = 5
        val intervalMs = 100L

        for (i in 0 until strokeCount) {
            composeTestRule.onNodeWithTag("canvas")
                .performTouchInput {
                    swipe(
                        start = Offset(150f, 150f + i * 30f),
                        end = Offset(250f, 250f + i * 30f),
                        durationMillis = 50  // Very fast swipe
                    )
                }
            if (i < strokeCount - 1) {
                Thread.sleep(intervalMs)
            }
        }

        // Wait for all strokes to be processed
        composeTestRule.waitUntil(timeoutMillis = 3000) {
            capturedStrokes.size == strokeCount
        }

        // Then: Verify no dropped events
        assertEquals(
            "All strokes should be captured",
            strokeCount,
            capturedStrokes.size
        )

        // Verify all strokes have valid data
        capturedStrokes.forEachIndexed { index, stroke ->
            assertTrue(
                "Stroke $index should have points",
                stroke.points.isNotEmpty()
            )
            assertTrue(
                "Stroke $index should be valid",
                stroke.validate()
            )
        }

        // Verify no duplicate IDs
        val strokeIds = capturedStrokes.map { it.id }
        assertEquals(
            "All stroke IDs should be unique",
            strokeCount,
            strokeIds.toSet().size
        )
    }
}
