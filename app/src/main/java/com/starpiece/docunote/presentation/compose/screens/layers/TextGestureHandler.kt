package com.starpiece.docunote.presentation.compose.screens.layers

import android.util.Log
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.presentation.rendering.ViewportManager
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Text gesture handler
 *
 * Handles text-related gestures such as Tap, LongPress, and Drag.
 * Called from UnifiedGestureLayer and delivers gesture detection results via callbacks.
 *
 * ## Gesture Processing Flow
 *
 * 1. **2-Finger Detection** (Highest Priority)
 *    - Checked at the top of every event loop iteration
 *    - Immediately enters zoom/pan mode when 2+ fingers detected
 *    - Never waits for long press timeout
 *
 * 2. **Tap Detection** (Quick press and release)
 *    - Pointer released before longPressTimeout
 *    - onTap callback invoked
 *    - Cursor movement handled by parent composable
 *
 * 3. **Long Press Detection** (Hold for ~500ms)
 *    - Timeout expires without release or movement
 *    - onLongPress callback invoked
 *    - Word selection handled by parent composable
 *
 * 4. **Long Press + Drag** (Movement after Long Press)
 *    - After Long Press, track pointer movement in loop
 *    - onDragStart for first movement, onDrag for subsequent
 *    - Selection expansion handled by parent composable
 *
 * 5. **Drag End** (Pointer release)
 *    - change.pressed becomes false
 *    - onDragEnd callback invoked
 *    - Context menu display handled by parent composable
 *
 * ## Implementation History
 *
 * - Stage 12: Initial implementation
 *   - awaitLongPressOrCancellation() based gesture branching
 *   - Tap/Long Press detection
 *   - Drag event loop handling
 *
 * - Stage 10: ViewportManager integration
 *   - viewportManager parameter added
 *   - 2-finger zoom/pan detection in drag loop (nested loop)
 *
 * - Stage 14: Custom event loop (Current)
 *   - Replaced awaitLongPressOrCancellation() with custom timeout loop
 *   - withTimeoutOrNull() based unified event loop
 *   - 2-finger detection at top of loop (immediate priority)
 *   - Tap/LongPress/Drag state machine
 *   - Fixed: 2-finger detection now works from initial touch
 *
 * ## Important Notes
 *
 * - This handler can only be called within AwaitPointerEventScope
 * - Stylus/eraser are pre-filtered in UnifiedGestureLayer
 * - Only processes touch input
 * - All change events should be consume()d by parent
 *
 * @see UnifiedGestureLayer
 */
object TextGestureHandler {

    /**
     * Handle text gestures (Tap, LongPress, Drag) with custom event loop
     *
     * Uses withTimeoutOrNull() based custom event loop instead of awaitLongPressOrCancellation():
     * - Timeout (null event): Long Press detected -> onLongPress + Drag loop
     * - Pointer released before timeout: Tap detected -> onTap
     * - 2-finger detected anytime: Immediate zoom/pan mode (highest priority)
     *
     * Stage 14 Changes:
     * - Custom event loop with withTimeoutOrNull() for timeout management
     * - 2-finger detection at top of loop (immediate, never blocks)
     * - Unified state machine for Tap/LongPress/Drag
     * - onDragStart callback added for initial drag position
     *
     * @param down Pointer down event
     * @param onTap Tap detection callback (initial position passed)
     * @param onLongPress Long Press detection callback (long press position passed)
     * @param onDragStart Drag start callback (start position passed)
     * @param onDrag Drag movement callback (current position passed)
     * @param onDragEnd Drag end callback (pointer release detected)
     * @param viewportManager Viewport manager (for 2-finger zoom/pan, null to disable)
     * @param onTransformChanged Transform change callback (request re-render)
     */
    suspend fun AwaitPointerEventScope.handleTextGestures(
        down: PointerInputChange,
        onTap: (Offset) -> Unit,
        onLongPress: (Offset) -> Unit,
        onDragStart: (Offset) -> Unit = {},
        onDrag: (Offset) -> Unit,
        onDragEnd: () -> Unit,
        viewportManager: ViewportManager? = null,
        onTransformChanged: () -> Unit = {}
    ) {
        val longPressTimeout = viewConfiguration.longPressTimeoutMillis
        val startTime = System.currentTimeMillis()
        var isLongPressDetected = false
        var isDragging = false
        var isZoomPanActivated = false  // Stage 27: 2-finger zoom/pan 활성화 플래그

        if (BuildConfig.DEBUG) {
            Log.d("TextGestureHandler", "[Stage 14] Custom event loop started, timeout=${longPressTimeout}ms")
        }

        while (true) {
            // Calculate remaining time until long press
            val elapsedTime = System.currentTimeMillis() - startTime
            val remainingTimeout = longPressTimeout - elapsedTime

            // Wait for next event with timeout (only before long press detected)
            val event = if (remainingTimeout > 0 && !isLongPressDetected) {
                withTimeoutOrNull(remainingTimeout) { awaitPointerEvent() }
            } else {
                awaitPointerEvent()
            }

            // === PRIORITY 1: 2-finger detection (immediate, never blocks) ===
            if (event != null && event.changes.size >= 2 && viewportManager != null) {
                // Stage 27: 2-finger 감지 시 플래그 설정 (이후 Tap/LongPress 방지)
                isZoomPanActivated = true

                // End any ongoing drag before entering zoom/pan mode
                if (isDragging) {
                    onDragEnd()
                    isDragging = false
                }

                if (BuildConfig.DEBUG) {
                    Log.d("TextGestureHandler", "[Stage 27] 2-finger detected, isZoomPanActivated=true")
                }

                // Calculate and apply zoom/pan
                val zoomChange = event.calculateZoom()
                val panChange = event.calculatePan()
                val centroid = event.calculateCentroid(useCurrent = true)

                // Apply zoom (only above threshold)
                if (kotlin.math.abs(zoomChange - 1f) > 0.01f) {
                    viewportManager.zoom(zoomChange, centroid.x, centroid.y)
                }

                // Apply pan
                val panDistance = kotlin.math.sqrt(panChange.x * panChange.x + panChange.y * panChange.y)
                if (panDistance > 1f) {
                    val scale = viewportManager.transformState.value.scale
                    viewportManager.pan(-panChange.x / scale, -panChange.y / scale)
                }

                onTransformChanged()
                event.changes.forEach { it.consume() }
                continue // Stay in 2-finger mode (loop continues)
            }

            // === PRIORITY 2: Timeout = Long Press ===
            // Stage 27: zoom/pan 활성화 시 Long Press 방지
            if (event == null && !isLongPressDetected && !isZoomPanActivated) {
                isLongPressDetected = true
                if (BuildConfig.DEBUG) {
                    Log.d("TextGestureHandler", "[Stage 14] Long press detected at: ${down.position}")
                }
                onLongPress(down.position)
                continue // Wait for drag or release
            }

            val change = event?.changes?.firstOrNull()

            // === PRIORITY 3: Pointer released before long press = Tap ===
            // Stage 27: zoom/pan 활성화 시 Tap 방지
            if (change != null && !change.pressed && !isLongPressDetected && !isZoomPanActivated) {
                if (BuildConfig.DEBUG) {
                    Log.d("TextGestureHandler", "[Stage 14] Tap detected at: ${down.position}")
                }
                onTap(down.position)
                break
            }

            // === PRIORITY 4: Drag handling (after long press) ===
            if (change != null && change.pressed && isLongPressDetected) {
                val position = change.position
                if (!isDragging) {
                    if (BuildConfig.DEBUG) {
                        Log.d("TextGestureHandler", "[Stage 14] Drag started at: $position")
                    }
                    onDragStart(position)
                    isDragging = true
                } else {
                    if (BuildConfig.DEBUG) {
                        Log.d("TextGestureHandler", "[Stage 14] Drag in progress at: $position")
                    }
                    onDrag(position)
                }
                change.consume()
            }

            // === PRIORITY 5: Drag end ===
            if (change != null && !change.pressed && isDragging) {
                if (BuildConfig.DEBUG) {
                    Log.d("TextGestureHandler", "[Stage 14] Drag ended")
                }
                onDragEnd()
                break
            }

            // === PRIORITY 6: All pointers released = exit ===
            if (event?.changes?.none { it.pressed } == true) {
                // Stage 26: Long Press 후 드래그 없이 릴리스 시에도 onDragEnd 호출
                // (Context Menu 표시를 위해)
                if (isLongPressDetected && !isDragging) {
                    if (BuildConfig.DEBUG) {
                        Log.d("TextGestureHandler", "[Stage 26] Long press released without drag, calling onDragEnd")
                    }
                    onDragEnd()
                }
                if (BuildConfig.DEBUG) {
                    Log.d("TextGestureHandler", "[Stage 14] All pointers released, exiting loop")
                }
                break
            }
        }
    }
}
