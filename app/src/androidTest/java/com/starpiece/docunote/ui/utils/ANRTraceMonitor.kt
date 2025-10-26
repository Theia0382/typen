package com.starpiece.docunote.ui.utils

import android.util.Log
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * ANR Trace Monitor
 *
 * Purpose: Monitor system logs for actual ANR events
 *
 * Detection Method:
 * - Layer 5: ANR Trace (System Logs)
 * - Checks logcat for ANR-related messages
 * - Confirms if Android system actually detected ANR
 * - Provides final verification layer
 *
 * How it works:
 * 1. Executes `logcat -d -t 10 *:E` to read recent error logs
 * 2. Searches for ANR keywords ("ANR in", "Application Not Responding", etc.)
 * 3. Returns detected ANR traces or NotDetected
 *
 * Design Pattern: Strategy Pattern
 * - Different detection strategies encapsulated
 * - Sealed class result type for type-safe handling
 * - Composable with other ANR detection methods
 *
 * Limitations:
 * - Requires logcat read permission (granted to debuggable apps)
 * - Only detects ANRs that Android system logged
 * - May have slight delay (system needs time to log ANR)
 * - Best used as confirmation layer, not primary detection
 *
 * Usage:
 * ```
 * val monitor = ANRTraceMonitor()
 *
 * // After test operation
 * when (val result = monitor.checkANRTrace()) {
 *     is ANRTraceResult.NotDetected -> {
 *         // No ANR in system logs
 *     }
 *     is ANRTraceResult.Detected -> {
 *         // ANR found! Handle traces
 *         fail("ANR detected: ${result.traces}")
 *     }
 *     is ANRTraceResult.Error -> {
 *         // Monitoring failed, log warning
 *     }
 * }
 * ```
 *
 * Integration with Other Detection Layers:
 * - Layer 1: StrictMode (ANRDetectorTestRule) - Immediate detection
 * - Layer 2: WatchDog (ANRDetectorTestRule) - Timeout detection
 * - Layer 4: Message Queue (MessageQueueMonitorRule) - Message timing
 * - Layer 5: ANR Trace (This class) - System confirmation
 *
 * Design Principles:
 * - Fail-safe: Returns Error instead of throwing exceptions
 * - Non-blocking: Quick log scan, no long waits
 * - Informative: Returns actual log lines for debugging
 * - Composable: Works alongside other detection methods
 */
class ANRTraceMonitor {

    companion object {
        private const val TAG = "ANRTraceMonitor"

        /**
         * Logcat command configuration
         */
        private const val LOGCAT_TIME_WINDOW_SECONDS = 10
        private const val LOGCAT_LEVEL = "*:E"  // Error level only

        /**
         * ANR detection keywords
         */
        private val ANR_KEYWORDS = listOf(
            "ANR in",
            "Application Not Responding",
            "Input dispatching timed out",
            "executing service",
            "Broadcast of Intent"
        )
    }

    /**
     * Check system logs for ANR traces
     *
     * Process:
     * 1. Execute logcat command to read recent error logs
     * 2. Parse output line by line
     * 3. Search for ANR-related keywords
     * 4. Return detected traces or NotDetected
     *
     * Performance:
     * - Fast: Only reads last 10 seconds of error logs
     * - Efficient: Filters by error level only
     * - Non-blocking: Returns immediately after scan
     *
     * Error Handling:
     * - Catches all exceptions
     * - Returns Error result instead of throwing
     * - Logs error details for debugging
     *
     * @return ANRTraceResult (Detected, NotDetected, or Error)
     */
    fun checkANRTrace(): ANRTraceResult {
        Log.d(TAG, "Starting ANR trace check (last ${LOGCAT_TIME_WINDOW_SECONDS}s)")

        try {
            // Execute logcat command
            val command = buildLogcatCommand()
            val process = Runtime.getRuntime().exec(command)

            // Read output
            val traces = readLogcatOutput(process)

            // Wait for command completion (with timeout)
            val exitCode = waitForProcessCompletion(process)

            if (exitCode != 0) {
                Log.w(TAG, "⚠️ Logcat command exited with code $exitCode")
            }

            // Analyze traces
            return analyzeTraces(traces)

        } catch (e: Exception) {
            val errorMessage = "Failed to check ANR trace: ${e.message}"
            Log.e(TAG, "❌ $errorMessage", e)
            return ANRTraceResult.Error(errorMessage)
        }
    }

    /**
     * Build logcat command
     *
     * Command format:
     * logcat -d -t <time> <filter>
     *
     * Flags:
     * - `-d`: Dump logs and exit (don't follow)
     * - `-t <seconds>`: Show last N seconds of logs
     * - `*:E`: Show only error-level logs
     *
     * @return Command array for Runtime.exec()
     */
    private fun buildLogcatCommand(): Array<String> {
        return arrayOf(
            "logcat",
            "-d",  // Dump and exit
            "-t", LOGCAT_TIME_WINDOW_SECONDS.toString(),  // Last N seconds
            LOGCAT_LEVEL  // Error level only
        )
    }

    /**
     * Read logcat output from process
     *
     * @param process The logcat process
     * @return List of log lines
     */
    private fun readLogcatOutput(process: Process): List<String> {
        val reader = BufferedReader(InputStreamReader(process.inputStream))
        val lines = mutableListOf<String>()

        try {
            reader.useLines { sequence ->
                sequence.forEach { line ->
                    lines.add(line)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "⚠️ Error reading logcat output: ${e.message}", e)
        }

        Log.d(TAG, "Read ${lines.size} lines from logcat")
        return lines
    }

    /**
     * Wait for process completion with timeout
     *
     * @param process The process to wait for
     * @return Exit code (0 = success)
     */
    private fun waitForProcessCompletion(process: Process): Int {
        try {
            // Wait up to 5 seconds for logcat to complete
            val completed = process.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)

            if (!completed) {
                Log.w(TAG, "⚠️ Logcat command timed out, destroying process")
                process.destroy()
                return -1
            }

            return process.exitValue()

        } catch (e: InterruptedException) {
            Log.w(TAG, "⚠️ Interrupted while waiting for logcat", e)
            process.destroy()
            return -1
        }
    }

    /**
     * Analyze log traces for ANR keywords
     *
     * Detection Logic:
     * - Check each line for ANR keywords
     * - Case-insensitive matching
     * - Collect all matching lines
     *
     * @param traces Log lines to analyze
     * @return ANRTraceResult (Detected or NotDetected)
     */
    private fun analyzeTraces(traces: List<String>): ANRTraceResult {
        val anrLines = mutableListOf<String>()

        // Search for ANR keywords in each line
        traces.forEach { line ->
            if (containsANRKeyword(line)) {
                anrLines.add(line)
                Log.w(TAG, "⚠️ ANR keyword found: $line")
            }
        }

        return if (anrLines.isNotEmpty()) {
            Log.e(TAG, "❌ ANR detected in system logs (${anrLines.size} lines)")
            ANRTraceResult.Detected(anrLines)
        } else {
            Log.d(TAG, "✅ No ANR detected in system logs")
            ANRTraceResult.NotDetected
        }
    }

    /**
     * Check if log line contains ANR keyword
     *
     * @param line Log line to check
     * @return true if ANR keyword found
     */
    private fun containsANRKeyword(line: String): Boolean {
        return ANR_KEYWORDS.any { keyword ->
            line.contains(keyword, ignoreCase = true)
        }
    }

    /**
     * ANR Trace Result
     *
     * Sealed class hierarchy for type-safe result handling
     *
     * Why sealed class?
     * - Exhaustive when() checks
     * - Type-safe result handling
     * - Clear API contract
     * - No null checks needed
     */
    sealed class ANRTraceResult {

        /**
         * No ANR detected in system logs
         *
         * This is the expected result for tests that should not cause ANR.
         */
        object NotDetected : ANRTraceResult() {
            override fun toString(): String = "NotDetected"
        }

        /**
         * ANR detected in system logs
         *
         * This means Android system actually logged an ANR event.
         * Tests should fail when this result is returned.
         *
         * @property traces List of log lines containing ANR keywords
         */
        data class Detected(val traces: List<String>) : ANRTraceResult() {
            override fun toString(): String {
                return buildString {
                    appendLine("ANR Detected (${traces.size} traces):")
                    traces.forEach { trace ->
                        appendLine("  - $trace")
                    }
                }
            }
        }

        /**
         * Error occurred while checking ANR traces
         *
         * This means the monitoring itself failed, not that ANR was detected.
         * Tests should log warning but may continue (other layers still work).
         *
         * @property message Error description
         */
        data class Error(val message: String) : ANRTraceResult() {
            override fun toString(): String = "Error: $message"
        }
    }
}
