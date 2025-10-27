package com.starpiece.docunote.ui.rules

import android.os.Looper
import android.os.StrictMode
import android.util.Log
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import java.util.concurrent.Executors

/**
 * ANR (Application Not Responding) Detection Test Rule
 *
 * Purpose: Automatically detect ANR conditions during instrumentation tests
 *
 * Detection Layers:
 * - Layer 1: StrictMode - Detects Main Thread blocking operations immediately
 * - Layer 2: WatchDog Timer - Detects 5-second timeout violations
 *
 * Design Pattern: JUnit Test Rule + Observer Pattern
 * - Runs before and after each test method
 * - Monitors Main Thread activity during test execution
 * - Fails test automatically if ANR is detected
 *
 * Benefits:
 * - Automatic ANR detection without manual verification
 * - Prevents ANR bugs from being merged into codebase
 * - Provides detailed stack traces for ANR debugging
 * - Zero test code overhead (declarative @Rule usage)
 *
 * Usage:
 * ```
 * @RunWith(AndroidJUnit4::class)
 * class MyTest {
 *
 *     @get:Rule
 *     val anrDetectorRule = ANRDetectorTestRule()
 *
 *     @Test
 *     fun testLongPress() {
 *         // Start WatchDog for critical operation
 *         anrDetectorRule.startWatchDog(timeoutMs = 5000, actionName = "Long Press")
 *
 *         // Perform operation
 *         performLongPress(x, y)
 *
 *         // Stop WatchDog (operation completed)
 *         anrDetectorRule.stopWatchDog()
 *
 *         // If ANR occurred, test will fail automatically
 *     }
 * }
 * ```
 *
 * What This Rule Does:
 * - Before test: Enables StrictMode for Main Thread blocking detection
 * - During test: Provides WatchDog timer for timeout monitoring
 * - After test: Fails test if ANR was detected, cleans up StrictMode
 *
 * Design Principles:
 * - Fail-fast: Detect ANR immediately, not after 5 seconds
 * - Comprehensive: Multiple detection layers for reliability
 * - Debugging-friendly: Provides stack traces and timing information
 * - Non-intrusive: Works with existing tests without modification
 *
 * Related:
 * - MessageQueueMonitorRule: Monitors message processing times
 * - ANRTraceMonitor: Checks system ANR logs
 */
class ANRDetectorTestRule : TestWatcher() {

    companion object {
        private const val TAG = "ANRDetectorTestRule"
    }

    /**
     * ANR detection state
     */
    private var anrDetected = false
    private var anrMessage: String? = null

    /**
     * WatchDog timer thread
     */
    private var watchDogThread: Thread? = null

    /**
     * Called before each test method starts
     *
     * Setup Operations:
     * 1. Enable StrictMode for Main Thread blocking detection
     * 2. Configure custom penalty listener for ANR detection
     * 3. Log test start
     *
     * StrictMode Configuration:
     * - detectAll(): Detect all thread policy violations
     * - penaltyListener(): Custom handler for violations
     * - Runs on separate executor to avoid blocking Main Thread
     */
    override fun starting(description: Description) {
        super.starting(description)

        Log.d(TAG, "═══════════════════════════════════════════════════════")
        Log.d(TAG, "Starting ANR detection for: ${description.methodName}")
        Log.d(TAG, "═══════════════════════════════════════════════════════")

        // Reset ANR detection state
        anrDetected = false
        anrMessage = null

        try {
            // Enable StrictMode for Main Thread blocking detection
            // Relaxed policy: Only detect Network and Custom slow calls
            // DiskRead/Write are excluded to avoid false positives from resource loading
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectCustomSlowCalls()  // Detect custom slow calls
                    .detectNetwork()          // Detect network on main thread
                    // .detectDiskReads()     // Excluded: Resource loading is legitimate
                    // .detectDiskWrites()    // Excluded: SharedPreferences is legitimate
                    .penaltyListener(Executors.newSingleThreadExecutor()) { violation ->
                        // Main Thread violation detected
                        handleStrictModeViolation(violation)
                    }
                    .build()
            )

            Log.d(TAG, "✅ StrictMode enabled for ANR detection (relaxed policy)")

        } catch (e: Exception) {
            Log.w(TAG, "⚠️ Failed to enable StrictMode: ${e.message}", e)
            // Continue without StrictMode - WatchDog will still work
        }
    }

    /**
     * Called after each test method finishes (success or failure)
     *
     * Cleanup Operations:
     * 1. Stop WatchDog timer if still running
     * 2. Disable StrictMode
     * 3. Fail test if ANR was detected
     * 4. Log test result
     *
     * This ALWAYS runs, even if test fails.
     * Ensures clean state for next test.
     */
    override fun finished(description: Description) {
        super.finished(description)

        try {
            // Stop WatchDog timer
            stopWatchDog()

            // Disable StrictMode
            StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.LAX)

            Log.d(TAG, "✅ StrictMode disabled")

        } catch (e: Exception) {
            Log.w(TAG, "⚠️ Failed to disable StrictMode: ${e.message}", e)
        }

        // Fail test if ANR was detected
        if (anrDetected) {
            Log.e(TAG, "❌❌❌ ANR DETECTED - TEST FAILED ❌❌❌")
            Log.e(TAG, "ANR Message: $anrMessage")
            throw AssertionError("ANR detected during test: $anrMessage")
        }

        Log.d(TAG, "✅ ANR detection completed (ANR detected = $anrDetected)")
        Log.d(TAG, "Finished ANR detection for: ${description.methodName}")
        Log.d(TAG, "═══════════════════════════════════════════════════════")
    }

    /**
     * Start WatchDog timer for timeout monitoring
     *
     * Purpose: Detect if Main Thread is blocked for too long
     *
     * How it works:
     * 1. Starts background timer thread
     * 2. If timer expires (timeout reached), marks ANR as detected
     * 3. Dumps Main Thread stack trace for debugging
     * 4. Call stopWatchDog() to cancel timer when operation completes
     *
     * Thread Safety:
     * - WatchDog runs on separate thread
     * - Safe to call from Main Thread
     * - Only one WatchDog active at a time (previous one is stopped)
     *
     * @param timeoutMs Timeout in milliseconds (default: 5000ms = Android ANR threshold)
     * @param actionName Action name for logging (e.g., "Long Press", "Context Menu")
     *
     * Usage:
     * ```
     * anrDetectorRule.startWatchDog(5000, "Long Press")
     * performLongPress(x, y)  // Operation to monitor
     * anrDetectorRule.stopWatchDog()  // Cancel timer if completed
     * ```
     */
    fun startWatchDog(timeoutMs: Long = 5000, actionName: String = "Unknown Action") {
        // Stop previous WatchDog if still running
        stopWatchDog()

        Log.d(TAG, "🐕 Starting WatchDog: timeout=${timeoutMs}ms, action='$actionName'")

        watchDogThread = Thread {
            try {
                // Wait for timeout
                Thread.sleep(timeoutMs)

                // Timeout expired - ANR detected!
                anrDetected = true
                anrMessage = "WatchDog timeout after ${timeoutMs}ms for '$actionName'"

                Log.e(TAG, "❌ ANR DETECTED: $anrMessage")
                Log.e(TAG, "Main Thread stack trace:")

                // Dump Main Thread stack trace for debugging
                dumpMainThreadStackTrace()

            } catch (e: InterruptedException) {
                // Normal termination (WatchDog cancelled)
                Log.d(TAG, "🐕 WatchDog cancelled for '$actionName' (no ANR)")
            } catch (e: Exception) {
                Log.e(TAG, "❌ WatchDog error: ${e.message}", e)
            }
        }.apply {
            name = "ANR-WatchDog-$actionName"
            isDaemon = true
            start()
        }
    }

    /**
     * Stop WatchDog timer
     *
     * Purpose: Cancel timeout monitoring when operation completes successfully
     *
     * How it works:
     * 1. Interrupts WatchDog thread
     * 2. Waits up to 100ms for thread to finish
     * 3. Cleans up thread reference
     *
     * Thread Safety:
     * - Safe to call multiple times
     * - Safe to call even if WatchDog wasn't started
     * - Safe to call from Main Thread
     *
     * Usage:
     * Always call this after monitored operation completes:
     * ```
     * anrDetectorRule.startWatchDog(5000, "My Operation")
     * try {
     *     performOperation()
     * } finally {
     *     anrDetectorRule.stopWatchDog()  // Always stop, even on exception
     * }
     * ```
     */
    fun stopWatchDog() {
        watchDogThread?.let { thread ->
            try {
                if (thread.isAlive) {
                    thread.interrupt()
                    thread.join(100)  // Wait up to 100ms for thread to finish
                    Log.d(TAG, "🐕 WatchDog stopped")
                }
            } catch (e: Exception) {
                Log.w(TAG, "⚠️ Failed to stop WatchDog: ${e.message}", e)
            }
        }

        watchDogThread = null
    }

    /**
     * Handle StrictMode violation
     *
     * Purpose: Process Main Thread blocking violations from StrictMode
     *
     * Detection Logic (Relaxed Policy):
     * - Network operations (actual ANR risk)
     * - Custom slow operations (actual ANR risk)
     * - DiskRead/DiskWrite violations are logged but NOT counted as ANR
     *   (they are legitimate for resource loading and SharedPreferences)
     *
     * @param violation The detected violation
     */
    private fun handleStrictModeViolation(violation: Throwable) {
        try {
            val message = violation.message ?: violation.toString()

            // Only Network and SlowCall violations are counted as ANRs
            if (message.contains("Network", ignoreCase = true) ||
                message.contains("SlowCall", ignoreCase = true)) {

                anrDetected = true
                anrMessage = "StrictMode violation: $message"

                Log.e(TAG, "❌ ANR DETECTED (StrictMode): $anrMessage")
                Log.e(TAG, "Violation details:", violation)
            } else {
                // DiskRead/DiskWrite are warnings only (not ANRs)
                Log.w(TAG, "⚠️ StrictMode warning (not ANR): $message")
                Log.d(TAG, "  → DiskRead/Write violations are expected during resource loading")
            }

        } catch (e: Exception) {
            Log.e(TAG, "❌ Error handling StrictMode violation: ${e.message}", e)
        }
    }

    /**
     * Dump Main Thread stack trace
     *
     * Purpose: Provide debugging information when ANR is detected
     *
     * Output:
     * - Full stack trace of Main Thread
     * - Method names, class names, line numbers
     * - Helps identify where Main Thread is blocked
     */
    private fun dumpMainThreadStackTrace() {
        try {
            val mainThread = Looper.getMainLooper().thread
            val stackTrace = mainThread.stackTrace

            Log.e(TAG, "Main Thread: ${mainThread.name} (ID: ${mainThread.id})")
            Log.e(TAG, "State: ${mainThread.state}")
            Log.e(TAG, "Stack trace (${stackTrace.size} frames):")

            stackTrace.forEachIndexed { index, element ->
                Log.e(TAG, "  #$index: at $element")
            }

        } catch (e: Exception) {
            Log.e(TAG, "❌ Failed to dump stack trace: ${e.message}", e)
        }
    }
}
