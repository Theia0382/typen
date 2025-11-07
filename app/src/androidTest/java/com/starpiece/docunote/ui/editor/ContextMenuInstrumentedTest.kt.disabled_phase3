package com.starpiece.docunote.ui.editor

import android.content.ClipboardManager
import android.content.Context
import android.util.Log
import android.view.View
import android.view.ViewGroup
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.*
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.starpiece.docunote.R
import com.starpiece.docunote.presentation.view.EditorActivity
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 1 Instrumented Tests for Context Menu
 *
 * Purpose: Verify Context Menu ACTUALLY displays on screen
 *
 * THIS IS THE TEST LAYER THAT WAS MISSING!
 * - Unit tests verified logic ✅
 * - ADB tests verified input ✅
 * - Instrumented tests verify UI rendering ❌ ← WE ARE ADDING THIS NOW
 *
 * Expected Result: Tests should FAIL initially
 * → This failure will tell us EXACTLY what's wrong with Context Menu
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class ContextMenuInstrumentedTest {

    @get:Rule
    val activityRule = ActivityScenarioRule(EditorActivity::class.java)

    private lateinit var clipboard: ClipboardManager

    @Before
    fun setup() {
        // Get clipboard manager for later tests
        clipboard = InstrumentationRegistry.getInstrumentation()
            .targetContext
            .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

        // Clear clipboard
        clipboard.clearPrimaryClip()

        Log.d("TEST_SETUP", "Test setup complete")
    }

    /**
     * Test 1: Verify Context Menu appears when text is selected
     *
     * THIS IS THE TEST THAT WOULD HAVE CAUGHT THE BUG!
     *
     * If this FAILS, it means Context Menu is NOT showing on screen.
     * The failure message will tell us exactly what's missing.
     */
    @Test
    fun testContextMenuAppearsOnTextSelection() {
        Log.d("TEST_START", "testContextMenuAppearsOnTextSelection")

        // 1. Type text into editor
        onView(withId(R.id.main_editor_view))
            .perform(typeText("Hello World Test"))

        Log.d("TEST_DEBUG", "✅ Text typed successfully")

        // 2. Long press to start selection
        onView(withId(R.id.main_editor_view))
            .perform(longClick())

        Log.d("TEST_DEBUG", "✅ Long click performed")

        // 3. Verify "복사" menu item is displayed
        // If this FAILS, it means Context Menu is NOT showing!
        try {
            onView(withText("복사"))
                .check(matches(isDisplayed()))

            Log.d("TEST_SUCCESS", "✅ Context Menu '복사' button found and displayed!")
        } catch (e: Exception) {
            Log.e("TEST_FAILURE", "❌ Context Menu NOT FOUND!")
            Log.e("TEST_FAILURE", "Error: ${e.message}")

            // Log view hierarchy for debugging
            logViewHierarchy()

            throw e
        }

        // 4. Verify other menu items
        onView(withText("붙여넣기"))
            .check(matches(isDisplayed()))

        onView(withText("삭제"))
            .check(matches(isDisplayed()))

        Log.d("TEST_SUCCESS", "✅ All Context Menu items displayed correctly")
    }

    /**
     * Test 2: Verify Copy action works
     *
     * This tests the FUNCTIONALITY, not just display.
     * Even if menu shows, does Copy actually work?
     */
    @Test
    fun testCopyActionWorks() {
        Log.d("TEST_START", "testCopyActionWorks")

        // 1. Type text
        onView(withId(R.id.main_editor_view))
            .perform(typeText("Test Copy"))

        // 2. Select text (long press)
        onView(withId(R.id.main_editor_view))
            .perform(longClick())

        // 3. Click "복사" button
        try {
            onView(withText("복사"))
                .perform(click())

            Log.d("TEST_DEBUG", "✅ Copy button clicked")
        } catch (e: Exception) {
            Log.e("TEST_FAILURE", "❌ Could not click Copy button: ${e.message}")
            logViewHierarchy()
            throw e
        }

        // 4. Menu should dismiss after click
        // (We can verify clipboard in more advanced tests)
        Log.d("TEST_SUCCESS", "✅ Copy action executed without crash")
    }

    /**
     * Test 3: Debug test - WHY is Context Menu not appearing?
     *
     * This test logs EVERYTHING to help diagnose the problem.
     */
    @Test
    fun debugContextMenuIssue() {
        Log.d("TEST_DEBUG", "=== DEBUG TEST START ===")

        // Step 1: Type text
        onView(withId(R.id.main_editor_view))
            .perform(typeText("Debug Test"))

        Log.d("TEST_DEBUG", "✅ Text typed successfully")

        // Step 2: Perform long click
        onView(withId(R.id.main_editor_view))
            .perform(longClick())

        Log.d("TEST_DEBUG", "✅ Long click performed")

        // Step 3: Wait a moment for menu to appear
        Thread.sleep(500)

        // Step 4: Log entire view hierarchy
        logViewHierarchy()

        // Step 5: Try to find menu with detailed logging
        try {
            onView(withText("복사"))
                .check(matches(isDisplayed()))

            Log.d("TEST_DEBUG", "✅✅✅ Context menu FOUND and DISPLAYED! ✅✅✅")
        } catch (e: Exception) {
            Log.e("TEST_DEBUG", "❌❌❌ Context menu NOT FOUND! ❌❌❌")
            Log.e("TEST_DEBUG", "Error type: ${e.javaClass.simpleName}")
            Log.e("TEST_DEBUG", "Error message: ${e.message}")

            // This is expected to fail - that's the point of this test
            // The failure tells us what's wrong
            throw e
        }
    }

    /**
     * Helper: Log entire view hierarchy for debugging
     */
    private fun logViewHierarchy() {
        onView(isRoot()).check { view, noViewFoundException ->
            if (view != null) {
                val hierarchy = dumpViewHierarchy(view)
                Log.d("TEST_HIERARCHY", "View hierarchy:\n$hierarchy")

                // Check if any PopupWindow-related views exist
                val hasPopup = hierarchy.contains("PopupWindow") ||
                               hierarchy.contains("context_menu") ||
                               hierarchy.contains("복사")

                Log.d("TEST_HIERARCHY", "Has popup in hierarchy: $hasPopup")
            } else {
                Log.e("TEST_HIERARCHY", "Root view is null!")
            }
        }
    }

    /**
     * Helper: Recursively dump view hierarchy
     */
    private fun dumpViewHierarchy(view: View, indent: Int = 0): String {
        val sb = StringBuilder()
        val indentStr = "  ".repeat(indent)

        sb.append("$indentStr${view.javaClass.simpleName}")
        sb.append(" [id=${view.id}, ")
        sb.append("visible=${view.visibility == View.VISIBLE}, ")
        sb.append("shown=${view.isShown}, ")
        sb.append("size=${view.width}x${view.height}")

        // If it's a TextView, show text
        if (view is android.widget.TextView) {
            sb.append(", text='${view.text}'")
        }

        sb.append("]\n")

        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                sb.append(dumpViewHierarchy(view.getChildAt(i), indent + 1))
            }
        }

        return sb.toString()
    }
}
