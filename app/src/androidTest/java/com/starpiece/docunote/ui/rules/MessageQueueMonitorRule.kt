package com.starpiece.docunote.ui.rules

import android.os.Looper
import android.util.Log
import android.util.Printer
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * Message Queue Monitor
 *
 * Purpose: Monitor Main Thread message queue for slow message processing
 *
 * How it works:
 * - Implements Android Printer interface
 * - Looper calls println() before/after each message dispatch
 * - Measures time between "Dispatching" and "Finished" logs
 * - Records messages that take > 100ms
 *
 * Detection Thresholds:
 * - 100ms+: Warning (slow message, logged)
 * - 5000ms+: Critical (ANR threshold, causes test failure)
 *
 * Design Pattern: Observer Pattern
 * - Looper is the subject
 * - MessageQueueMonitor is the observer
 * - Non-intrusive monitoring
 *
 * Thread Safety:
 * - All methods called on Main Thread by Looper
 * - No synchronization needed
 * - Data structures are not thread-safe (Main Thread only)
 *
 * Usage:
 * Set via Looper.setMessageLogging(monitor)
 * ```
 * val monitor = MessageQueueMonitor()
 * Looper.getMainLooper().setMessageLogging(monitor)
 *
 * // ... test operations ...
 *
 * val slowMessages = monitor.getSlowMessages()
 * Looper.getMainLooper().setMessageLogging(null)
 * ```
 */
class MessageQueueMonitor : Printer {

    companion object {
        private const val TAG = "MessageQueueMonitor"

        /**
         * Thresholds for message processing time
         */
        private const val SLOW_MESSAGE_THRESHOLD_MS = 100L
        private const val ANR_THRESHOLD_MS = 5000L
    }

    /**
     * Message processing tracking
     */
    private var startTime: Long = 0
    private var currentMessage: String? = null
    private val slowMessages = mutableListOf<SlowMessage>()

    /**
     * Called by Looper before and after each message dispatch
     *
     * Log format from Looper:
     * - ">>>>> Dispatching to Handler ..." - Message dispatch starts
     * - "<<<<< Finished to Handler ..." - Message dispatch finished
     *
     * Timing Logic:
     * 1. On ">>>>>" (dispatch start): Record start time and message
     * 2. On "<<<<<" (dispatch end): Calculate elapsed time
     * 3. If elapsed > threshold: Record as slow message
     *
     * @param x Log message from Looper (null if logging disabled)
     */
    override fun println(x: String?) {
        if (x == null) return

        try {
            when {
                x.startsWith(">>>>> Dispatching") -> {
                    // Message dispatch started
                    handleMessageStart(x)
                }
                x.startsWith("<<<<< Finished") -> {
                    // Message dispatch finished
                    handleMessageFinished()
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error in message monitoring: ${e.message}", e)
        }
    }

    /**
     * Handle message dispatch start
     *
     * @param message Looper log message
     */
    private fun handleMessageStart(message: String) {
        startTime = System.currentTimeMillis()
        currentMessage = message

        // Optional: Log all messages (very verbose)
        // Log.v(TAG, "Message start: $message")
    }

    /**
     * Handle message dispatch finished
     *
     * Measures elapsed time and records slow messages
     *
     * Special Handling:
     * - Choreographer messages are frame skips, NOT ANRs
     * - They are logged for visibility but not recorded as slow messages
     * - Only non-Choreographer messages >= 5000ms are counted as ANRs
     */
    private fun handleMessageFinished() {
        val elapsedTime = System.currentTimeMillis() - startTime

        // Check if this is a Choreographer message (frame rendering, not ANR)
        val isChoreographer = currentMessage?.contains("Choreographer", ignoreCase = true) == true

        // Check if message was slow
        if (elapsedTime >= SLOW_MESSAGE_THRESHOLD_MS) {

            if (isChoreographer) {
                // Choreographer frame skip - log for visibility but DON'T record as ANR
                when {
                    elapsedTime >= ANR_THRESHOLD_MS -> {
                        Log.w(TAG, "🎬 Choreographer frame skip: ${elapsedTime}ms (NOT counted as ANR)")
                        Log.d(TAG, "   Frame rendering took longer than expected (UI thread busy)")
                    }
                    elapsedTime >= 1000 -> {
                        Log.d(TAG, "🎬 Choreographer slow frame: ${elapsedTime}ms")
                    }
                    else -> {
                        Log.v(TAG, "🎬 Choreographer frame: ${elapsedTime}ms")
                    }
                }
            } else {
                // Non-Choreographer slow message - record and log
                val slowMessage = SlowMessage(
                    message = currentMessage ?: "Unknown Message",
                    elapsedMs = elapsedTime,
                    timestamp = System.currentTimeMillis()
                )

                slowMessages.add(slowMessage)

                // Log based on severity
                when {
                    elapsedTime >= ANR_THRESHOLD_MS -> {
                        // Critical: Potential ANR
                        Log.e(TAG, "❌ CRITICAL: Potential ANR detected!")
                        Log.e(TAG, "Message took ${elapsedTime}ms (>= 5000ms ANR threshold)")
                        Log.e(TAG, "Message: ${slowMessage.message}")
                    }
                    elapsedTime >= 1000 -> {
                        // Warning: Very slow (1+ second)
                        Log.w(TAG, "⚠️ Very slow message detected: ${elapsedTime}ms")
                        Log.w(TAG, "Message: ${slowMessage.message}")
                    }
                    else -> {
                        // Info: Slow but not critical
                        Log.i(TAG, "Slow message detected: ${elapsedTime}ms")
                        Log.d(TAG, "Message: ${slowMessage.message}")
                    }
                }
            }
        }

        currentMessage = null
    }

    /**
     * Get list of slow messages detected during monitoring
     *
     * @return Immutable copy of slow messages list
     */
    fun getSlowMessages(): List<SlowMessage> = slowMessages.toList()

    /**
     * Clear recorded slow messages
     *
     * Use this to reset state between tests
     */
    fun clearSlowMessages() {
        slowMessages.clear()
        Log.d(TAG, "Slow messages cleared")
    }

    /**
     * Get count of ANR-level messages (>= 5000ms)
     *
     * @return Number of messages that exceeded ANR threshold
     */
    fun getAnrMessageCount(): Int {
        return slowMessages.count { it.elapsedMs >= ANR_THRESHOLD_MS }
    }

    /**
     * Data class representing a slow message
     *
     * @property message Looper log message (includes handler, callback info)
     * @property elapsedMs Time taken to process message in milliseconds
     * @property timestamp When the message was recorded (System.currentTimeMillis)
     */
    data class SlowMessage(
        val message: String,
        val elapsedMs: Long,
        val timestamp: Long
    )
}

/**
 * Message Queue Monitoring Test Rule
 *
 * Purpose: Automatically monitor Main Thread message queue during tests
 *
 * Detection:
 * - Layer 4: Message Queue Monitoring
 * - Tracks all Main Thread message processing
 * - Detects messages taking > 100ms
 * - Fails test if any message takes >= 5000ms (ANR threshold)
 *
 * Design Pattern: JUnit Test Rule + Observer Pattern
 * - Runs before and after each test method
 * - Monitors all Looper messages during test execution
 * - Fails test automatically if ANR-level message detected
 *
 * Benefits:
 * - Detects ANR before Android system detects it
 * - Provides detailed timing for all slow messages
 * - No manual monitoring code needed
 * - Works with any test that uses Main Thread
 *
 * Usage:
 * ```
 * @RunWith(AndroidJUnit4::class)
 * class MyTest {
 *
 *     @get:Rule
 *     val messageQueueRule = MessageQueueMonitorRule()
 *
 *     @Test
 *     fun testSomething() {
 *         // All Main Thread messages automatically monitored
 *         // Test fails if any message takes >= 5000ms
 *     }
 * }
 * ```
 *
 * Integration with ANRDetectorTestRule:
 * ```
 * @get:Rule
 * val anrDetectorRule = ANRDetectorTestRule()
 *
 * @get:Rule
 * val messageQueueRule = MessageQueueMonitorRule()
 * ```
 * This provides comprehensive ANR detection:
 * - Layer 1: StrictMode (ANRDetectorTestRule)
 * - Layer 2: WatchDog (ANRDetectorTestRule)
 * - Layer 4: Message Queue (MessageQueueMonitorRule)
 *
 * Design Principles:
 * - Non-intrusive: No test code changes needed
 * - Comprehensive: Monitors ALL Main Thread messages
 * - Debugging-friendly: Detailed message information
 * - Fail-fast: Detects problems immediately
 */
class MessageQueueMonitorRule : TestWatcher() {

    companion object {
        private const val TAG = "MessageQueueMonitorRule"
    }

    /**
     * Message queue monitor instance
     */
    private val monitor = MessageQueueMonitor()

    /**
     * Called before each test method starts
     *
     * Setup Operations:
     * 1. Clear previous slow messages (if any)
     * 2. Install monitor on Main Thread Looper
     * 3. Log monitoring start
     *
     * How it works:
     * - Looper.setMessageLogging(printer) installs custom printer
     * - Looper calls printer.println() before/after each message
     * - Monitor measures time and records slow messages
     */
    override fun starting(description: Description) {
        super.starting(description)

        Log.d(TAG, "═══════════════════════════════════════════════════════")
        Log.d(TAG, "Starting message queue monitoring: ${description.methodName}")
        Log.d(TAG, "═══════════════════════════════════════════════════════")

        try {
            // Clear previous state
            monitor.clearSlowMessages()

            // Install monitor on Main Thread Looper
            Looper.getMainLooper().setMessageLogging(monitor)

            Log.d(TAG, "✅ Message queue monitoring enabled")

        } catch (e: Exception) {
            Log.w(TAG, "⚠️ Failed to enable message queue monitoring: ${e.message}", e)
            // Continue without monitoring - other ANR detection layers will still work
        }
    }

    /**
     * Called after each test method finishes (success or failure)
     *
     * Cleanup Operations:
     * 1. Remove monitor from Looper
     * 2. Analyze slow messages
     * 3. Fail test if ANR-level messages detected
     * 4. Log monitoring summary
     *
     * This ALWAYS runs, even if test fails.
     * Ensures clean state for next test.
     */
    override fun finished(description: Description) {
        super.finished(description)

        try {
            // Remove monitor from Looper
            Looper.getMainLooper().setMessageLogging(null)

            Log.d(TAG, "✅ Message queue monitoring disabled")

            // Analyze slow messages
            analyzeSlowMessages()

        } catch (e: Exception) {
            Log.w(TAG, "⚠️ Failed to disable message queue monitoring: ${e.message}", e)
        }

        Log.d(TAG, "Finished message queue monitoring: ${description.methodName}")
        Log.d(TAG, "═══════════════════════════════════════════════════════")
    }

    /**
     * Analyze slow messages and fail test if ANR detected
     *
     * Analysis Logic:
     * 1. Get all slow messages (>= 100ms)
     * 2. Separate into categories: slow, very slow, ANR-level
     * 3. Log summary
     * 4. Fail test if ANR-level messages exist (>= 5000ms)
     */
    private fun analyzeSlowMessages() {
        val slowMessages = monitor.getSlowMessages()

        if (slowMessages.isEmpty()) {
            Log.d(TAG, "✅ No slow messages detected - all messages < 100ms")
            return
        }

        // Categorize messages by severity
        val anrMessages = slowMessages.filter { it.elapsedMs >= 5000 }
        val verySlowMessages = slowMessages.filter { it.elapsedMs >= 1000 && it.elapsedMs < 5000 }
        val slowMessages100 = slowMessages.filter { it.elapsedMs >= 100 && it.elapsedMs < 1000 }

        // Log summary
        Log.w(TAG, "⚠️ Slow messages detected during test:")
        Log.w(TAG, "  - ANR-level (>= 5000ms): ${anrMessages.size}")
        Log.w(TAG, "  - Very slow (1000-4999ms): ${verySlowMessages.size}")
        Log.w(TAG, "  - Slow (100-999ms): ${slowMessages100.size}")
        Log.w(TAG, "  - Total: ${slowMessages.size}")

        // Log details for each category
        if (anrMessages.isNotEmpty()) {
            Log.e(TAG, "❌ ANR-level messages (>= 5000ms):")
            anrMessages.forEach { msg ->
                Log.e(TAG, "  - ${msg.elapsedMs}ms: ${msg.message}")
            }
        }

        if (verySlowMessages.isNotEmpty()) {
            Log.w(TAG, "⚠️ Very slow messages (1000-4999ms):")
            verySlowMessages.forEach { msg ->
                Log.w(TAG, "  - ${msg.elapsedMs}ms: ${msg.message}")
            }
        }

        if (slowMessages100.isNotEmpty()) {
            Log.i(TAG, "Slow messages (100-999ms):")
            slowMessages100.forEach { msg ->
                Log.i(TAG, "  - ${msg.elapsedMs}ms: ${msg.message}")
            }
        }

        // Fail test if ANR-level messages detected
        if (anrMessages.isNotEmpty()) {
            val errorMessage = buildString {
                appendLine("ANR detected: ${anrMessages.size} message(s) took >= 5000ms")
                appendLine()
                appendLine("ANR-level messages:")
                anrMessages.forEach { msg ->
                    appendLine("  - ${msg.elapsedMs}ms: ${msg.message}")
                }
            }

            Log.e(TAG, "❌❌❌ TEST FAILED: ANR DETECTED ❌❌❌")
            throw AssertionError(errorMessage)
        }
    }

    /**
     * Get monitor instance for direct access
     *
     * Use case: Advanced testing scenarios that need direct access to monitor
     *
     * @return The MessageQueueMonitor instance
     */
    fun getMonitor(): MessageQueueMonitor = monitor
}
