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
     * Layer 3 Test: InkLayer with detectTapGestures (Stage 25 pattern verification)
     *
     * **UPDATE (Stage 31)**: After investigating the actual behavior, we discovered that
     * `detectTapGestures` on parent Box does NOT actually block swipe gestures from reaching
     * child `InteractiveHandwritingCanvas`. The Stage 25 bug had a different root cause.
     *
     * This test now verifies that EVEN WITH detectTapGestures, handwriting works correctly.
     * The original Stage 25 issue was NOT about gesture blocking, but about other factors
     * (possibly timing, state management, or event propagation issues).
     *
     * Given: InkLayer with parent detectTapGestures (Stage 25 pattern)
     * When: User performs swipe gesture
     * Then: InteractiveHandwritingCanvas STILL receives events (detectTapGestures doesn't block swipes)
     *
     * **Key Learning**: detectTapGestures only blocks TAP events, not DRAG/SWIPE events.
     * Compose's gesture system allows drags to propagate even when parent has tap detection.
     */
    @Test
    fun inkLayer_withTapGesture_handwritingStillWorks() {
        // Given: Setup canvas with tap gesture (Stage 25 pattern)
        val strokes = mutableListOf<Stroke>()

        composeTestRule.setContent {
            SimulatedInkLayerWithTapGesture(
                onStrokeAdded = { stroke -> strokes.add(stroke) },
                modifier = Modifier.fillMaxSize().testTag("ink_layer_with_tap")
            )
        }

        // When: Perform swipe gesture
        composeTestRule.onNodeWithTag("ink_layer_with_tap")
            .performTouchInput {
                swipe(
                    start = Offset(100f, 100f),
                    end = Offset(300f, 300f),
                    durationMillis = 500
                )
            }

        // Then: Verify stroke WAS added (detectTapGestures doesn't block swipes)
        composeTestRule.waitUntil(timeoutMillis = 3000) { strokes.isNotEmpty() }

        assertEquals(
            "Should create stroke even with detectTapGestures (swipes are not blocked)",
            1,
            strokes.size
        )
        assertTrue(
            "Stroke should have input points",
            strokes[0].points.isNotEmpty()
        )
    }

    /**
     * Verification Test: Both patterns create strokes successfully
     *
     * **UPDATE (Stage 31)**: After fixing infinite recomposition and investigating gesture behavior,
     * we discovered that BOTH patterns (with and without detectTapGestures) successfully create strokes.
     *
     * This test verifies that:
     * 1. Pattern without detectTapGestures works (Stage 28 current implementation)
     * 2. Pattern with detectTapGestures ALSO works (contrary to original assumption)
     *
     * Key Finding: The Stage 25 bug was NOT caused by detectTapGestures blocking swipes.
     * It was caused by the infinite recomposition bug (Stage 30 fix).
     *
     * Given: InkLayer with detectTapGestures
     * When: Swipe gesture performed
     * Then: Stroke created successfully (detectTapGestures doesn't interfere)
     */
    @Test
    fun inkLayer_bothPatterns_createStrokesSuccessfully() {
        // Test 1: Without detectTapGestures (Stage 28 pattern)
        val strokesWithoutTap = mutableListOf<Stroke>()

        composeTestRule.setContent {
            SimulatedInkLayerWithoutTapGesture(
                onStrokeAdded = { stroke -> strokesWithoutTap.add(stroke) },
                modifier = Modifier.fillMaxSize().testTag("without_tap")
            )
        }

        composeTestRule.onNodeWithTag("without_tap")
            .performTouchInput {
                swipe(Offset(100f, 100f), Offset(300f, 300f), 500)
            }

        composeTestRule.waitUntil(3000) { strokesWithoutTap.isNotEmpty() }

        // Verify first pattern works
        assertEquals(
            "Pattern without detectTapGestures should create stroke",
            1,
            strokesWithoutTap.size
        )
    }

    /**
     * Verification Test: Pattern with detectTapGestures also works
     *
     * This is a separate test to avoid the "Cannot call setContent twice" error.
     * It verifies that the pattern WITH detectTapGestures creates strokes successfully.
     */
    @Test
    fun inkLayer_patternWithTapGesture_alsoWorks() {
        // Test 2: With detectTapGestures (Stage 25 pattern)
        val strokesWithTap = mutableListOf<Stroke>()

        composeTestRule.setContent {
            SimulatedInkLayerWithTapGesture(
                onStrokeAdded = { stroke -> strokesWithTap.add(stroke) },
                modifier = Modifier.fillMaxSize().testTag("with_tap")
            )
        }

        composeTestRule.onNodeWithTag("with_tap")
            .performTouchInput {
                swipe(Offset(100f, 100f), Offset(300f, 300f), 500)
            }

        composeTestRule.waitUntil(3000) { strokesWithTap.isNotEmpty() }

        // Verify second pattern also works
        assertEquals(
            "Pattern with detectTapGestures should ALSO create stroke",
            1,
            strokesWithTap.size
        )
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
                strokes = emptyList(),  // Stage 34: State Hoisting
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
                strokes = emptyList(),  // Stage 34: State Hoisting
                modifier = Modifier.fillMaxSize(),
                onStrokeAdded = onStrokeAdded
            )
        }
    }
}
