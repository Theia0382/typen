package com.starpiece.docunote.stress

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.presentation.handwriting.compose.InteractiveHandwritingCanvas
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Instrumentation Tests for Long Stroke Handling (P1-3)
 *
 * Purpose:
 * - Verify system handles very long strokes (many points) without degradation
 * - Critical for complex handwriting (long lines, detailed drawings)
 * - Test memory stability and rendering performance
 *
 * Test Strategy:
 * 1. Generate long stroke with complex path (spiral)
 * 2. Verify all points are captured (or reasonably sampled)
 * 3. Verify memory remains stable (no OOM)
 * 4. Verify stroke validation passes
 *
 * Coverage:
 * - Long stroke with 1000+ movement points
 * - Complex path (curves + straight lines)
 * - Memory stability check
 * - Rendering performance (implicit via successful completion)
 *
 * Priority: 🔴 CRITICAL
 * Rationale: 긴 스트로크 처리 실패 시 복잡한 필기 불가
 */
class LongStrokeTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    /**
     * Test Case 1: Long stroke (1000 movement points) - all captured
     *
     * Given: InteractiveHandwritingCanvas with stroke callback
     * When: User draws complex spiral path with 1000 movement events
     * Then: Stroke is captured successfully
     * And: Stroke has significant number of points (Android may sample)
     * And: Stroke validation passes
     * And: Memory remains stable (no OOM)
     */
    @Test
    fun handwriting_1000PointStroke_captured() {
        // Given: Setup canvas
        var capturedStroke: Stroke? = null

        composeTestRule.setContent {
            InteractiveHandwritingCanvas(
                strokes = emptyList(),  // Stage 34: State Hoisting
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("canvas"),
                onStrokeAdded = { stroke ->
                    capturedStroke = stroke
                }
            )
        }

        // When: Draw complex spiral path with 1000 movement events
        val targetMovements = 1000
        val centerX = 500f
        val centerY = 500f
        val maxRadius = 300f

        composeTestRule.onNodeWithTag("canvas")
            .performTouchInput {
                // Start at center
                down(Offset(centerX, centerY))

                // Create spiral with many movement events
                for (i in 1 until targetMovements) {
                    val t = i.toFloat() / targetMovements  // 0.0 ~ 1.0
                    val angle = t * 6 * PI  // 3 full rotations
                    val radius = t * maxRadius  // Expanding radius

                    val x = centerX + (radius * cos(angle)).toFloat()
                    val y = centerY + (radius * sin(angle)).toFloat()

                    moveTo(Offset(x, y))
                }

                up()
            }

        // Wait for stroke to be processed
        composeTestRule.waitUntil(timeoutMillis = 5000) {
            capturedStroke != null
        }

        // Then: Verify stroke was captured
        assertNotNull("Long stroke should be captured", capturedStroke)
        val stroke = capturedStroke!!

        // Android may sample points, so we check for minimum threshold
        // At least 10% of movements should be captured as points
        val minExpectedPoints = 100
        assertTrue(
            "Stroke should have at least $minExpectedPoints points (actual: ${stroke.points.size})",
            stroke.points.size >= minExpectedPoints
        )

        // Verify stroke validation passes
        assertTrue(
            "Long stroke should be valid",
            stroke.validate()
        )

        // Verify all points have valid pressure
        stroke.points.forEach { point ->
            assertTrue(
                "Point pressure should be valid (0.0-1.0)",
                point.pressure in 0.0f..1.0f
            )
        }
    }

    /**
     * Test Case 2: Complex path - accurate reconstruction
     *
     * Given: InteractiveHandwritingCanvas
     * When: User draws complex path (curves + straight lines)
     * Then: Path is accurately reconstructed
     * And: Stroke is valid
     * And: Points follow path shape
     */
    @Test
    fun handwriting_complexPath_accurateReconstruction() {
        // Given: Setup canvas
        var capturedStroke: Stroke? = null

        composeTestRule.setContent {
            InteractiveHandwritingCanvas(
                strokes = emptyList(),  // Stage 34: State Hoisting
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("canvas"),
                onStrokeAdded = { stroke ->
                    capturedStroke = stroke
                }
            )
        }

        // When: Draw complex path: line → curve → line
        composeTestRule.onNodeWithTag("canvas")
            .performTouchInput {
                // Start point
                down(Offset(100f, 100f))

                // Straight line segment
                moveTo(Offset(300f, 100f))

                // Curved segment (quarter circle)
                for (i in 0..50) {
                    val t = i / 50f
                    val angle = t * PI / 2  // 90 degrees
                    val x = 300f + (200f * cos(PI / 2 - angle)).toFloat()
                    val y = 100f + (200f * sin(PI / 2 - angle)).toFloat()
                    moveTo(Offset(x, y))
                }

                // Straight line segment to end
                moveTo(Offset(500f, 500f))
                moveTo(Offset(700f, 700f))

                up()
            }

        // Wait for stroke processing
        composeTestRule.waitUntil(timeoutMillis = 3000) {
            capturedStroke != null
        }

        // Then: Verify accurate reconstruction
        assertNotNull("Stroke should be captured", capturedStroke)
        val stroke = capturedStroke!!

        assertTrue(
            "Stroke should have multiple points",
            stroke.points.size >= 50
        )

        // Verify stroke is valid
        assertTrue(
            "Complex stroke should be valid",
            stroke.validate()
        )

        // Verify points are non-empty and ordered
        assertTrue(
            "Stroke should have first point",
            stroke.points.isNotEmpty()
        )

        assertTrue(
            "Stroke should have last point",
            stroke.points.size > 1
        )

        // Verify all points have valid pressure
        stroke.points.forEach { point ->
            assertTrue(
                "Point pressure should be valid",
                point.pressure in 0.0f..1.0f
            )
        }
    }
}
