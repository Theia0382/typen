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
     * Job for StateFlow collection
     */
    private var collectionJob: Job? = null

    override fun starting(description: Description) {
        Log.d(TAG, "Starting SelectionState observation for: ${description.methodName}")
        stateHistory.clear()
    }

    /**
     * Start observing StateFlow from MainEditorView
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
        collectionJob = CoroutineScope(Dispatchers.Main).launch {
            editorView.viewModel?.selectionStateFlow?.collect { state ->
                Log.d(TAG, "State changed: $state")
                stateHistory.add(state)
            }
        }
    }

    override fun finished(description: Description) {
        collectionJob?.cancel()
        Log.d(TAG, "Finished SelectionState observation. Total states: ${stateHistory.size}")
        Log.d(TAG, "State history: ${stateHistory.joinToString(" → ")}")
    }

    /**
     * Wait for specific state transition
     *
     * Usage:
     * ```
     * selectionStateRule.waitForState<Range>(timeout = 1000)
     * ```
     */
    inline fun <reified T : SelectionState> waitForState(timeout: Long = 2000): T? {
        val startTime = System.currentTimeMillis()

        while (System.currentTimeMillis() - startTime < timeout) {
            val lastState = stateHistory.lastOrNull()
            if (lastState is T) {
                return lastState
            }
            Thread.sleep(50)
        }

        return null
    }
}
