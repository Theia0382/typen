package com.starpiece.docunote.ui.rules

import android.util.Log
import com.starpiece.docunote.presentation.ui.view.MainEditorView
import com.starpiece.docunote.ui.selection.SelectionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * Test Rule for observing SelectionState changes
 *
 * Purpose: Automatically collect StateFlow updates during tests
 *
 * Usage:
 * ```
 * @get:Rule
 * val selectionStateRule = SelectionStateTestRule()
 *
 * @Test
 * fun testStateTransition() {
 *     editor {
 *         longPressAtOffset(6)
 *     }
 *
 *     // Access state history
 *     val states = selectionStateRule.stateHistory
 *     assertThat(states).hasSize(2)  // None → Range
 *     assertThat(states[1]).isInstanceOf<SelectionState.Range>()
 * }
 * ```
 */
class SelectionStateTestRule : TestWatcher() {

    companion object {
        private const val TAG = "SelectionStateRule"
    }

    /**
     * History of SelectionState changes during the test
     */
    val stateHistory = mutableListOf<SelectionState>()

    /**
     * Reference to ViewModel for polling (CRITICAL FIX Phase 3.3)
     *
     * Instead of creating a duplicate collector (which causes scope conflicts),
     * we store the ViewModel reference and poll its StateFlow value directly.
     */
    private var viewModelRef: com.starpiece.docunote.presentation.ui.EditorViewModel? = null

    override fun starting(description: Description) {
        Log.d(TAG, "Starting SelectionState observation for: ${description.methodName}")
        stateHistory.clear()
    }

    /**
     * Start observing StateFlow from MainEditorView
     *
     * CRITICAL FIX (Phase 3.3):
     * - EditorActivity already collects selectionStateFlow in observeViewModel()
     * - Test Rule should NOT create duplicate collectors (causes scope conflicts)
     * - Instead, directly poll ViewModel's StateFlow value
     *
     * CRITICAL FIX (DOCUNOTE-58 Phase 3.4):
     * - Added null safety check for editorView.viewModel
     * - Prevents crash when observeStateFlow() is called before ViewModel initialization
     * - Gracefully handles uninitialized lateinit property
     *
     * Call this from test after activity is created:
     * ```
     * activityRule.scenario.onActivity { activity ->
     *     val editorView = activity.findViewById<MainEditorView>(R.id.main_editor_view)
     *     selectionStateRule.observeStateFlow(editorView)
     * }
     * ```
     */
    fun observeStateFlow(editorView: MainEditorView) {
        // CRITICAL FIX Phase 3.4: Check if ViewModel is null before accessing
        val vm = editorView.viewModel
        if (vm == null) {
            Log.w(TAG, "⚠️ MainEditorView.viewModel is null. Skipping observation.")
            return
        }

        // CRITICAL FIX: Do NOT create duplicate collector
        // EditorActivity.observeViewModel() already collects this StateFlow
        // Just store reference for polling in waitForState()
        viewModelRef = vm
        Log.d(TAG, "StateFlow observation initialized (polling mode)")

        // Store initial state (safe to access now)
        try {
            vm.selectionStateFlow.value.let { initialState ->
                stateHistory.add(initialState)
                Log.d(TAG, "Initial state recorded: $initialState")
            }
        } catch (e: Exception) {
            Log.w(TAG, "⚠️ Failed to access initial state: ${e.message}")
        }
    }

    override fun finished(description: Description) {
        // No need to cancel Job (we're not using CoroutineScope anymore)
        viewModelRef = null  // Clear reference
        Log.d(TAG, "Finished SelectionState observation. Total states: ${stateHistory.size}")
        Log.d(TAG, "State history: ${stateHistory.joinToString(" → ")}")
    }

    /**
     * Wait for specific state transition
     *
     * CRITICAL FIX (Phase 3.4):
     * - Poll ViewModel's StateFlow value directly (not stateHistory)
     * - stateHistory is only updated when observeStateFlow() is called
     * - StateFlow changes during test execution don't automatically add to history
     *
     * Usage:
     * ```
     * selectionStateRule.waitForState<Range>(timeout = 1000)
     * ```
     */
    inline fun <reified T : SelectionState> waitForState(timeout: Long = 2000): T? {
        return waitForStateInternal(timeout) { it is T } as? T
    }

    /**
     * Internal implementation for waitForState
     *
     * Separated from inline function to avoid accessing private properties
     */
    @PublishedApi
    internal fun waitForStateInternal(
        timeout: Long,
        predicate: (SelectionState) -> Boolean
    ): SelectionState? {
        val startTime = System.currentTimeMillis()
        val vm = viewModelRef ?: return null

        while (System.currentTimeMillis() - startTime < timeout) {
            // Poll ViewModel's current StateFlow value
            val currentState = vm.selectionStateFlow.value

            // Add to history if state changed
            if (stateHistory.lastOrNull() != currentState) {
                stateHistory.add(currentState)
                Log.d(TAG, "State transition detected: $currentState")
            }

            // Check if current state matches predicate
            if (predicate(currentState)) {
                return currentState
            }

            Thread.sleep(50)
        }

        return null
    }
}
