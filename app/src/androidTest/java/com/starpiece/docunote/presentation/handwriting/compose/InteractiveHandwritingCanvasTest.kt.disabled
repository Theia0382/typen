package com.starpiece.docunote.presentation.handwriting.compose

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.starpiece.docunote.domain.handwriting.model.Stroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Instrumentation Tests for InteractiveHandwritingCanvas (DOCUNOTE-88 Stage 29 Layer 1)
 *
 * Test Strategy:
 * - Layer 1: Verify InteractiveHandwritingCanvas works correctly in isolation
 * - No parent Box, no gesture modifiers that could interfere
 * - Direct testing of canvas touch input and stroke generation
 *
 * Purpose:
 * - Establish baseline: Canvas itself works correctly
 * - Isolate canvas behavior from InkLayer integration issues
 * - Verify onStrokeAdded callback mechanism
 *
 * Test Cases:
 * 1. Single stroke input creates stroke
 * 2. Multiple strokes are all captured
 * 3. Stroke properties are preserved (non-empty points)
 */
class InteractiveHandwritingCanvasTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    /**
     * Test Case 1: Single swipe gesture creates stroke
     *
     * Given: InteractiveHandwritingCanvas is rendered
     * When: User performs swipe gesture
     * Then: onStrokeAdded callback is invoked with valid stroke
     */
    @Test
    fun interactiveCanvas_swipeGesture_createsStroke() {
        // Given: Setup canvas with callback verification
        var strokeAdded = false
        var capturedStroke: Stroke? = null

        composeTestRule.setContent {
            InteractiveHandwritingCanvas(
                strokes = emptyList(),  // Stage 34: State Hoisting
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("canvas"),
                onStrokeAdded = { stroke ->
                    strokeAdded = true
                    capturedStroke = stroke
                }
            )
        }

        // When: Perform swipe gesture
        composeTestRule.onNodeWithTag("canvas")
            .performTouchInput {
                swipe(
                    start = Offset(100f, 100f),
                    end = Offset(300f, 300f),
                    durationMillis = 500
                )
            }

        // Then: Verify stroke was added
        composeTestRule.waitUntil(timeoutMillis = 3000) { strokeAdded }

        assertTrue("Stroke should be added after swipe gesture", strokeAdded)
        assertNotNull("Captured stroke should not be null", capturedStroke)
        assertTrue(
            "Stroke should have input points",
            capturedStroke!!.points.isNotEmpty()
        )
    }

    /**
     * Test Case 2: Multiple swipes create multiple strokes
     *
     * Given: InteractiveHandwritingCanvas is rendered
     * When: User performs multiple swipe gestures
     * Then: All strokes are captured via onStrokeAdded callback
     */
    @Test
    fun interactiveCanvas_multipleStrokes_allCaptured() {
        // Given: Setup canvas with stroke collection
        val strokes = mutableListOf<Stroke>()

        composeTestRule.setContent {
            InteractiveHandwritingCanvas(
                strokes = emptyList(),  // Stage 34: State Hoisting
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("canvas"),
                onStrokeAdded = { stroke ->
                    strokes.add(stroke)
                }
            )
        }

        // When: Perform first stroke
        composeTestRule.onNodeWithTag("canvas")
            .performTouchInput {
                swipe(
                    start = Offset(100f, 100f),
                    end = Offset(200f, 200f),
                    durationMillis = 300
                )
            }

        // Wait for first stroke
        composeTestRule.waitUntil(timeoutMillis = 2000) { strokes.size >= 1 }

        // When: Perform second stroke
        composeTestRule.onNodeWithTag("canvas")
            .performTouchInput {
                swipe(
                    start = Offset(250f, 250f),
                    end = Offset(350f, 350f),
                    durationMillis = 300
                )
            }

        // Then: Verify both strokes captured
        composeTestRule.waitUntil(timeoutMillis = 2000) { strokes.size >= 2 }

        assertEquals("Should capture 2 strokes", 2, strokes.size)
        assertTrue(
            "All strokes should have input points",
            strokes.all { it.points.isNotEmpty() }
        )
    }

    /**
     * Test Case 3: Stroke IDs are unique
     *
     * Given: InteractiveHandwritingCanvas is rendered
     * When: User performs multiple strokes
     * Then: Each stroke has a unique ID
     */
    @Test
    fun interactiveCanvas_multipleStrokes_uniqueIds() {
        // Given: Setup canvas with stroke collection
        val strokes = mutableListOf<Stroke>()

        composeTestRule.setContent {
            InteractiveHandwritingCanvas(
                strokes = emptyList(),  // Stage 34: State Hoisting
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("canvas"),
                onStrokeAdded = { stroke ->
                    strokes.add(stroke)
                }
            )
        }

        // When: Perform three strokes
        repeat(3) { index ->
            composeTestRule.onNodeWithTag("canvas")
                .performTouchInput {
                    val startOffset = 100f + index * 100f
                    swipe(
                        start = Offset(startOffset, startOffset),
                        end = Offset(startOffset + 100f, startOffset + 100f),
                        durationMillis = 300
                    )
                }

            // Wait for stroke to be added
            composeTestRule.waitUntil(timeoutMillis = 2000) { strokes.size >= index + 1 }
        }

        // Then: Verify unique IDs
        assertEquals("Should capture 3 strokes", 3, strokes.size)
        val uniqueIds = strokes.map { it.id }.toSet()
        assertEquals("All stroke IDs should be unique", 3, uniqueIds.size)
    }
}
