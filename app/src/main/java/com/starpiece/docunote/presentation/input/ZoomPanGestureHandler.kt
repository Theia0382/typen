package com.starpiece.docunote.presentation.input

import android.util.Log
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.presentation.rendering.ViewportManager

/**
 * Zoom/Pan Gesture Handler for EditorCanvas
 *
 * Handles pinch-to-zoom and two-finger pan gestures while preserving
 * existing single-finger interactions (text selection, handwriting).
 *
 * ## Gesture Priority
 *
 * 1. **Two-finger gestures (Zoom/Pan)**:
 *    - Pinch: Zoom in/out centered on pinch centroid
 *    - Two-finger drag: Pan the document
 *    - Takes priority when 2+ pointers are detected
 *
 * 2. **Single-finger gestures (Existing behavior)**:
 *    - Stylus: Handwriting input
 *    - Touch + TextInput mode: Text selection, cursor movement
 *    - Touch + HandwritingInput mode: Finger drawing
 *
 * ## Integration with UnifiedGestureLayer
 *
 * This handler is designed to work alongside UnifiedGestureLayer:
 * - UnifiedGestureLayer handles single-finger/stylus gestures
 * - ZoomPanGestureHandler handles multi-finger gestures
 * - Both can coexist through careful pointer count checking
 *
 * ## Performance Considerations
 *
 * - Minimal allocations during gesture processing
 * - Direct ViewportManager updates (no intermediate state)
 * - Gesture events are consumed to prevent conflicts
 *
 * ## Usage Example
 *
 * ```kotlin
 * EditorCanvas(
 *     modifier = Modifier
 *         .fillMaxSize()
 *         .zoomPanGesture(
 *             viewportManager = viewportManager,
 *             onTransformChanged = { invalidate() }
 *         )
 * )
 * ```
 *
 * @see ViewportManager
 * @see com.starpiece.docunote.domain.layout.TransformState
 */
object ZoomPanGestureHandler {

    /**
     * Log tag for debugging
     */
    const val TAG = "ZoomPanGestureHandler"

    /**
     * Minimum number of fingers required for zoom/pan
     *
     * Set to 2 to preserve single-finger behavior for existing gestures.
     */
    const val MIN_POINTER_COUNT_FOR_ZOOM_PAN = 2

    /**
     * Minimum zoom change to trigger update
     *
     * Prevents excessive updates for tiny zoom changes.
     */
    const val MIN_ZOOM_CHANGE_THRESHOLD = 0.01f

    /**
     * Minimum pan distance to trigger update (pixels)
     *
     * Prevents jitter from minor finger movements.
     */
    const val MIN_PAN_DISTANCE_THRESHOLD = 1f
}

/**
 * Modifier extension for zoom/pan gesture handling
 *
 * Adds pinch-to-zoom and two-finger pan capability to any Composable.
 * This modifier should be placed BEFORE UnifiedGestureLayer in the modifier chain
 * to ensure proper gesture priority.
 *
 * ## Gesture Detection Strategy
 *
 * Uses Compose's built-in gesture calculation functions:
 * - `calculateZoom()`: Ratio of current pinch distance to previous
 * - `calculatePan()`: Translation delta between frames
 * - `calculateCentroid()`: Center point of all active pointers
 *
 * ## Transform Application
 *
 * Zoom is applied centered on the pinch centroid, so the content
 * under the user's fingers stays stationary during zoom.
 *
 * Pan is converted from screen pixels to content pixels by dividing
 * by the current scale factor.
 *
 * @param viewportManager Manager for transform state updates
 * @param enabled Whether zoom/pan gestures are enabled
 * @param onTransformChanged Callback invoked when transform changes (for rerender)
 * @return Modified Modifier with zoom/pan gesture handling
 *
 * Usage:
 * ```kotlin
 * Box(
 *     modifier = Modifier
 *         .fillMaxSize()
 *         .zoomPanGesture(viewportManager) { invalidate() }
 * )
 * ```
 */
fun Modifier.zoomPanGesture(
    viewportManager: ViewportManager,
    enabled: Boolean = true,
    onTransformChanged: () -> Unit = {}
): Modifier {
    if (!enabled) return this

    return this.pointerInput("zoom_pan_gesture") {
        awaitEachGesture {
            // Wait for first pointer down
            val down = awaitFirstDown(requireUnconsumed = false)

            // Track if we're in zoom/pan mode
            var isZoomPanActive = false
            var lastCentroid = down.position

            // Process pointer events
            while (true) {
                val event = awaitPointerEvent()

                // Count active touch pointers (exclude stylus/eraser for zoom/pan)
                val touchPointers = event.changes.filter {
                    it.pressed && (it.type == PointerType.Touch || it.type == PointerType.Mouse)
                }
                val pointerCount = touchPointers.size

                // Check for gesture end
                val allPointersUp = event.changes.all { !it.pressed }
                if (allPointersUp) {
                    if (isZoomPanActive) {
                        if (BuildConfig.DEBUG) {
                            Log.d(ZoomPanGestureHandler.TAG, "Zoom/pan gesture ended")
                        }
                        onTransformChanged()
                    }
                    break
                }

                // Only handle zoom/pan with 2+ touch pointers
                if (pointerCount >= ZoomPanGestureHandler.MIN_POINTER_COUNT_FOR_ZOOM_PAN) {
                    // Activate zoom/pan mode
                    if (!isZoomPanActive) {
                        isZoomPanActive = true
                        // Initialize tracking with current state
                        lastCentroid = event.calculateCentroid(useCurrent = true)
                        if (BuildConfig.DEBUG) {
                            Log.d(
                                ZoomPanGestureHandler.TAG,
                                "Zoom/pan gesture started with $pointerCount pointers at $lastCentroid"
                            )
                        }
                    }

                    // Calculate zoom factor
                    val zoomChange = event.calculateZoom()

                    // Calculate pan delta
                    val panChange = event.calculatePan()

                    // Calculate centroid for zoom pivot
                    val centroid = event.calculateCentroid(useCurrent = true)

                    // Apply zoom if significant change
                    val zoomDelta = kotlin.math.abs(zoomChange - 1f)
                    if (zoomDelta > ZoomPanGestureHandler.MIN_ZOOM_CHANGE_THRESHOLD) {
                        if (BuildConfig.DEBUG) {
                            Log.d(
                                ZoomPanGestureHandler.TAG,
                                "Applying zoom: factor=$zoomChange at centroid=$centroid"
                            )
                        }
                        viewportManager.zoom(
                            factor = zoomChange,
                            pivotX = centroid.x,
                            pivotY = centroid.y
                        )
                        onTransformChanged()
                    }

                    // Apply pan if significant movement
                    val panDistance = kotlin.math.sqrt(
                        panChange.x * panChange.x + panChange.y * panChange.y
                    )
                    if (panDistance > ZoomPanGestureHandler.MIN_PAN_DISTANCE_THRESHOLD) {
                        // Convert pan from screen space to content space
                        val currentScale = viewportManager.getCurrentTransform().scale
                        val contentPanX = panChange.x / currentScale
                        val contentPanY = panChange.y / currentScale

                        if (BuildConfig.DEBUG) {
                            Log.d(
                                ZoomPanGestureHandler.TAG,
                                "Applying pan: screen=($panChange), content=($contentPanX, $contentPanY)"
                            )
                        }

                        // Pan in opposite direction (drag right = content moves left = offset increases)
                        viewportManager.pan(deltaX = -contentPanX, deltaY = -contentPanY)
                        onTransformChanged()
                    }

                    // Update tracking state
                    lastCentroid = centroid

                    // Consume all pointer events to prevent conflicts
                    event.changes.forEach { it.consume() }
                } else if (isZoomPanActive && pointerCount == 1) {
                    // Transition from multi-finger to single-finger
                    // End zoom/pan mode, but don't consume - let other handlers process
                    if (BuildConfig.DEBUG) {
                        Log.d(
                            ZoomPanGestureHandler.TAG,
                            "Transitioning from zoom/pan to single-finger mode"
                        )
                    }
                    isZoomPanActive = false
                    onTransformChanged()
                    // Don't consume, allow UnifiedGestureLayer to handle
                }
                // If pointerCount < 2 and not previously active, do nothing
                // This allows single-finger gestures to pass through
            }
        }
    }
}

/**
 * Extension function to check if a gesture is a potential zoom/pan gesture
 *
 * @return true if multiple touch pointers are active
 */
fun isMultiTouchGesture(pointerCount: Int): Boolean {
    return pointerCount >= ZoomPanGestureHandler.MIN_POINTER_COUNT_FOR_ZOOM_PAN
}

/**
 * Constants for zoom/pan configuration
 */
object ZoomPanConstants {
    /**
     * Default animation duration for zoom reset (milliseconds)
     */
    const val RESET_ANIMATION_DURATION_MS = 300L

    /**
     * Double-tap zoom target scale
     */
    const val DOUBLE_TAP_ZOOM_SCALE = 2.0f

    /**
     * Threshold for zoom to snap to 100% when close
     */
    const val SNAP_TO_IDENTITY_THRESHOLD = 0.05f
}
