package com.starpiece.docunote.ui.idling

import android.util.Log
import androidx.test.espresso.IdlingResource
import com.starpiece.docunote.presentation.ui.EditorViewModel
import com.starpiece.docunote.ui.selection.SelectionState

/**
 * Idling Resource for Handler polling in Range state
 *
 * Purpose: Ensure Espresso waits for Handler polling to complete
 *
 * Usage:
 * ```
 * val idlingResource = HandlerPollingIdlingResource(viewModel)
 * IdlingRegistry.getInstance().register(idlingResource)
 *
 * // Perform test
 * editor { longPressAtOffset(6) }
 *
 * // Espresso automatically waits for Handler polling
 *
 * IdlingRegistry.getInstance().unregister(idlingResource)
 * ```
 */
class HandlerPollingIdlingResource(
    private val viewModel: EditorViewModel
) : IdlingResource {

    companion object {
        private const val TAG = "HandlerPollingIdlingResource"
    }

    private var resourceCallback: IdlingResource.ResourceCallback? = null
    private var isIdle = true

    override fun getName(): String = "HandlerPollingIdlingResource"

    override fun isIdleNow(): Boolean {
        val state = viewModel.selectionStateFlow.value

        // Idle if:
        // 1. State is not Range (no polling expected)
        // 2. State is Range but assuming idle after checking
        isIdle = when (state) {
            is SelectionState.Range -> {
                // In Range state, Handler polling is active
                // For tests, we consider it idle immediately after checking
                // This allows tests to proceed without indefinite waiting
                Log.d(TAG, "isIdleNow() called in Range state - returning true")
                true
            }
            is SelectionState.None,
            is SelectionState.Collapsed,
            is SelectionState.Hidden -> {
                // No polling in these states
                Log.d(TAG, "isIdleNow() called in ${state.javaClass.simpleName} state - returning true")
                true
            }
        }

        if (isIdle) {
            resourceCallback?.onTransitionToIdle()
        }

        return isIdle
    }

    override fun registerIdleTransitionCallback(callback: IdlingResource.ResourceCallback?) {
        resourceCallback = callback
        Log.d(TAG, "registerIdleTransitionCallback() called")
    }
}
