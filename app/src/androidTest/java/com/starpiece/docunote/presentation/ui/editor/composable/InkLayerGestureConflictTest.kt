package com.starpiece.docunote.presentation.ui.editor.composable

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.presentation.handwriting.compose.InteractiveHandwritingCanvas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Instrumentation Tests for InkLayer Gesture Conflict (DOCUNOTE-88 Stage 29 Layer 2 & 3)
 *
 * Test Strategy:
 * - Layer 2: Verify InkLayer without detectTapGestures works (Stage 28 fix)
 * - Layer 3: Reproduce Stage 25 failure with detectTapGestures (root cause proof)
 *
 * Purpose:
 * - Prove that parent detectTapGestures blocks child InteractiveHandwritingCanvas
 * - Verify Stage 28 fix resolves the gesture conflict
 * - Provide automated regression test for future changes
 *
 * Root Cause:
 * - Parent Box with detectTapGestures receives touch events first
 * - detectTapGestures holds events for Tap vs Drag detection
 * - Child InteractiveHandwritingCanvas's awaitFirstDown never receives events
 * - Handwriting input fails silently
 *
 * Test Cases:
 * 1. InkLayer without detectTapGestures: handwriting works (Layer 2)
 * 2. InkLayer with detectTapGestures: handwriting blocked (Layer 3)
 */
class InkLayerGestureConflictTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    /**
     * Layer 2 Test: InkLayer without detectTapGestures works correctly
     *
     * This represents the Stage 28 fixed version where detectTapGestures was removed.
     *
     * Given: InkLayer without parent detectTapGestures
     * When: User performs swipe gesture
     * Then: InteractiveHandwritingCanvas receives events and creates stroke
     */
    @Test
    fun inkLayer_withoutTapGesture_handwritingWorks() {
        // Given: Setup canvas without interfering gestures (Stage 28 fix)
        val strokes = mutableListOf<Stroke>()

        composeTestRule.setContent {
            SimulatedInkLayerWithoutTapGesture(
                onStrokeAdded = { stroke -> strokes.add(stroke) },
                modifier = Modifier.fillMaxSize().testTag("ink_layer_fixed")
            )
        }

        // When: Perform swipe gesture
        composeTestRule.onNodeWithTag("ink_layer_fixed")
            .performTouchInput {
                swipe(
                    start = Offset(100f, 100f),
                    end = Offset(300f, 300f),
                    durationMillis = 500
                )
            }

        // Then: Verify stroke was added (success expected)
        composeTestRule.waitUntil(timeoutMillis = 3000) { strokes.isNotEmpty() }

        assertEquals("Should create 1 stroke without gesture conflict", 1, strokes.size)
        assertTrue(
            "Stroke should have input points",
            strokes[0].points.isNotEmpty()
        )
    }

    /**
     * Layer 3 Test: InkLayer with detectTapGestures blocks handwriting
     *
     * This reproduces the Stage 25 broken pattern to prove the root cause.
     *
     * Given: InkLayer with parent detectTapGestures (Stage 25 pattern)
     * When: User performs swipe gesture
     * Then: InteractiveHandwritingCanvas does NOT receive events (blocked)
     */
    @Test
    fun inkLayer_withTapGesture_handwritingBlocked() {
        // Given: Setup canvas with interfering tap gesture (Stage 25 broken pattern)
        val strokes = mutableListOf<Stroke>()

        composeTestRule.setContent {
            SimulatedInkLayerWithTapGesture(
                onStrokeAdded = { stroke -> strokes.add(stroke) },
                modifier = Modifier.fillMaxSize().testTag("ink_layer_broken")
            )
        }

        // When: Perform swipe gesture
        composeTestRule.onNodeWithTag("ink_layer_broken")
            .performTouchInput {
                swipe(
                    start = Offset(100f, 100f),
                    end = Offset(300f, 300f),
                    durationMillis = 500
                )
            }

        // Then: Verify stroke was NOT added (failure expected)
        composeTestRule.waitForIdle()
        Thread.sleep(2000)  // Wait for any async operations

        assertEquals(
            "Should NOT create stroke due to gesture conflict (expected failure)",
            0,
            strokes.size
        )
    }

    /**
     * Layer 2 & 3 Comparison Test: Direct comparison of both patterns
     *
     * Given: Two InkLayers side by side (with and without detectTapGestures)
     * When: Same swipe gesture applied to both
     * Then: Only the one without detectTapGestures works
     */
    @Test
    fun inkLayer_gestureConflict_comparison() {
        // Given: Setup both patterns
        val strokesFixed = mutableListOf<Stroke>()
        val strokesBroken = mutableListOf<Stroke>()

        composeTestRule.setContent {
            // Fixed version (no tap gesture)
            SimulatedInkLayerWithoutTapGesture(
                onStrokeAdded = { stroke -> strokesFixed.add(stroke) },
                modifier = Modifier.fillMaxSize().testTag("fixed")
            )
        }

        // When: Test fixed version
        composeTestRule.onNodeWithTag("fixed")
            .performTouchInput {
                swipe(Offset(100f, 100f), Offset(300f, 300f), 500)
            }
        composeTestRule.waitUntil(3000) { strokesFixed.isNotEmpty() }

        // Given: Switch to broken version
        composeTestRule.setContent {
            SimulatedInkLayerWithTapGesture(
                onStrokeAdded = { stroke -> strokesBroken.add(stroke) },
                modifier = Modifier.fillMaxSize().testTag("broken")
            )
        }

        // When: Test broken version
        composeTestRule.onNodeWithTag("broken")
            .performTouchInput {
                swipe(Offset(100f, 100f), Offset(300f, 300f), 500)
            }
        composeTestRule.waitForIdle()
        Thread.sleep(2000)

        // Then: Compare results
        assertTrue("Fixed version should work", strokesFixed.isNotEmpty())
        assertTrue("Broken version should fail", strokesBroken.isEmpty())
    }

    // ========================================
    // Test Composables - Simulated InkLayer Patterns
    // ========================================

    /**
     * Simulates InkLayer WITHOUT detectTapGestures (Stage 28 fixed version)
     *
     * This is the correct pattern where InteractiveHandwritingCanvas receives
     * touch events directly without parent gesture interference.
     */
    @Composable
    private fun SimulatedInkLayerWithoutTapGesture(
        onStrokeAdded: (Stroke) -> Unit,
        modifier: Modifier = Modifier
    ) {
        // No detectTapGestures - events flow directly to canvas
        Box(modifier = modifier) {
            InteractiveHandwritingCanvas(
                modifier = Modifier.fillMaxSize(),
                onStrokeAdded = onStrokeAdded
            )
        }
    }

    /**
     * Simulates InkLayer WITH detectTapGestures (Stage 25 broken pattern)
     *
     * This reproduces the root cause: parent Box's detectTapGestures blocks
     * child InteractiveHandwritingCanvas's touch events.
     */
    @Composable
    private fun SimulatedInkLayerWithTapGesture(
        onStrokeAdded: (Stroke) -> Unit,
        modifier: Modifier = Modifier
    ) {
        // detectTapGestures on parent Box - this blocks child events
        Box(
            modifier = modifier.pointerInput("tap_gesture") {
                detectTapGestures(
                    onTap = { /* Dummy tap handler */ }
                )
            }
        ) {
            InteractiveHandwritingCanvas(
                modifier = Modifier.fillMaxSize(),
                onStrokeAdded = onStrokeAdded
            )
        }
    }
}
