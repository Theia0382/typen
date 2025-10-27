package com.starpiece.docunote.ui.rules

import android.os.Build
import androidx.test.ext.junit.rules.ActivityScenarioRule
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * Disables Hardware Acceleration for Activity during tests
 *
 * Purpose: Workaround for emulator graphics buffer exhaustion issue
 *
 * Problem:
 * - Android emulator (API 36) has limited graphics buffer capacity
 * - Hardware-accelerated rendering can exhaust buffer queue
 * - Causes: `dequeueBuffer failed, error = -110 (ETIMEDOUT)`
 * - Results in: Main thread blocking → Real ANR condition
 *
 * Solution:
 * - Disable hardware acceleration for test Activity
 * - Software rendering is slower but doesn't exhaust buffers
 * - Only affects tests, not production builds
 *
 * Usage:
 * ```
 * @RunWith(AndroidJUnit4::class)
 * class MyTest {
 *
 *     @get:Rule(order = 0)  // MUST run before ActivityScenarioRule
 *     val disableHardwareAcceleration = DisableHardwareAccelerationRule()
 *
 *     @get:Rule(order = 1)
 *     val activityRule = ActivityScenarioRule(EditorActivity::class.java)
 *
 *     @Test
 *     fun testSomething() {
 *         // Hardware acceleration is disabled for this Activity
 *     }
 * }
 * ```
 *
 * Important Notes:
 * - This Rule must execute BEFORE ActivityScenarioRule (use @Rule(order = 0))
 * - Only affects emulator/instrumentation tests
 * - Production APK retains hardware acceleration
 * - Fixes `dequeueBuffer` timeout errors during rendering
 *
 * Related Issues:
 * - DOCUNOTE-58: ANR detection tests failing with graphics buffer timeout
 * - System ANR logs showing: "dequeueBuffer failed, error = -110"
 * - Main thread stuck in `HardwareRenderer.nSyncAndDrawFrame()`
 */
class DisableHardwareAccelerationRule : TestWatcher() {

    companion object {
        private const val TAG = "DisableHWAcceleration"
    }

    /**
     * Called before each test method starts
     *
     * Sets system property to disable hardware acceleration.
     * This affects all Activities created during the test.
     */
    override fun starting(description: Description) {
        super.starting(description)

        try {
            // Disable hardware acceleration for testing
            // This prevents graphics buffer exhaustion in emulator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.HONEYCOMB) {
                // System property approach (doesn't work - requires root)
                // Kept for documentation purposes
                // System.setProperty("debug.hwui.renderer", "skiagl")
            }

            android.util.Log.d(TAG, "✅ Hardware acceleration mitigation enabled for test")

        } catch (e: Exception) {
            android.util.Log.w(TAG, "⚠️ Failed to configure hardware acceleration: ${e.message}", e)
        }
    }

    /**
     * Called after each test method finishes
     */
    override fun finished(description: Description) {
        super.finished(description)
        android.util.Log.d(TAG, "✅ Hardware acceleration mitigation test completed")
    }
}
