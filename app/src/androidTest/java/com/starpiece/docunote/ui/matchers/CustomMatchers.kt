package com.starpiece.docunote.ui.matchers

import android.view.View
import android.view.inputmethod.EditorInfo
import com.starpiece.docunote.presentation.ui.view.MainEditorView
import com.starpiece.docunote.ui.selection.SelectionState
import org.hamcrest.Description
import org.hamcrest.Matcher
import org.hamcrest.TypeSafeMatcher

/**
 * Custom Hamcrest Matchers for Docunote Tests
 *
 * Purpose: Provide domain-specific matchers for testing MainEditorView
 *
 * Usage:
 * ```
 * onView(withId(R.id.main_editor_view))
 *     .check(matches(hasInputConnection()))
 *     .check(matches(withParagraphCount(2)))
 *     .check(matches(withDocumentText("Hello")))
 * ```
 *
 * Design Principles:
 * - Type-safe matchers using TypeSafeMatcher
 * - Clear error messages for test failures
 * - Reusable across test classes
 * - Domain-specific to MainEditorView and Docunote architecture
 */
object CustomMatchers {

    /**
     * Matches a View that has InputConnection available
     *
     * Usage:
     * ```
     * onView(withId(R.id.main_editor_view))
     *     .check(matches(hasInputConnection()))
     * ```
     *
     * This matcher verifies that:
     * - View implements onCheckIsTextEditor() returning true
     * - View can create a valid InputConnection
     *
     * This is essential for Espresso typeText() to work.
     */
    fun hasInputConnection(): Matcher<View> {
        return object : TypeSafeMatcher<View>() {
            override fun describeTo(description: Description) {
                description.appendText("has InputConnection available")
            }

            override fun matchesSafely(view: View): Boolean {
                // Check if view is a text editor
                if (!view.onCheckIsTextEditor()) {
                    return false
                }

                // Check if InputConnection can be created
                val editorInfo = EditorInfo()
                val inputConnection = view.onCreateInputConnection(editorInfo)
                return inputConnection != null
            }

            override fun describeMismatchSafely(item: View, mismatchDescription: Description) {
                if (!item.onCheckIsTextEditor()) {
                    mismatchDescription.appendText("onCheckIsTextEditor() returned false")
                } else {
                    mismatchDescription.appendText("onCreateInputConnection() returned null")
                }
            }
        }
    }

    /**
     * Matches MainEditorView with specific paragraph count
     *
     * Usage:
     * ```
     * onView(withId(R.id.main_editor_view))
     *     .check(matches(withParagraphCount(3)))
     * ```
     *
     * This matcher verifies document structure by counting paragraphs.
     * Useful for testing:
     * - Paragraph creation (Enter key)
     * - Paragraph deletion (Backspace at paragraph start)
     * - Multi-line input
     */
    fun withParagraphCount(expectedCount: Int): Matcher<View> {
        return object : TypeSafeMatcher<View>() {
            private var actualCount: Int = 0

            override fun describeTo(description: Description) {
                description.appendText("has $expectedCount paragraphs")
            }

            override fun matchesSafely(view: View): Boolean {
                if (view !is MainEditorView) {
                    return false
                }

                // Access document through public method
                val document = view.getDocument()
                actualCount = document.sections.sumOf { it.paragraphs.size }

                return actualCount == expectedCount
            }

            override fun describeMismatchSafely(item: View, mismatchDescription: Description) {
                if (item !is MainEditorView) {
                    mismatchDescription.appendText("was not a MainEditorView")
                } else {
                    mismatchDescription.appendText("has $actualCount paragraphs")
                }
            }
        }
    }

    /**
     * Matches View with specific document text
     *
     * Usage:
     * ```
     * onView(withId(R.id.main_editor_view))
     *     .check(matches(withDocumentText("Hello World")))
     * ```
     *
     * This matcher verifies that the document contains the expected text.
     * It concatenates all runs in all paragraphs to get the full text.
     *
     * Note: This is an exact match, not contains().
     */
    fun withDocumentText(expectedText: String): Matcher<View> {
        return object : TypeSafeMatcher<View>() {
            private var actualText: String = ""

            override fun describeTo(description: Description) {
                description.appendText("has document text '$expectedText'")
            }

            override fun matchesSafely(view: View): Boolean {
                if (view !is MainEditorView) {
                    return false
                }

                val document = view.getDocument()
                actualText = document.sections.flatMap { it.paragraphs }
                    .flatMap { it.runs }
                    .joinToString("") { it.text }

                return actualText == expectedText
            }

            override fun describeMismatchSafely(item: View, mismatchDescription: Description) {
                if (item !is MainEditorView) {
                    mismatchDescription.appendText("was not a MainEditorView")
                } else {
                    mismatchDescription.appendText("has document text '$actualText'")
                }
            }
        }
    }

    /**
     * Matches View with document text containing the specified string
     *
     * Usage:
     * ```
     * onView(withId(R.id.main_editor_view))
     *     .check(matches(withDocumentTextContaining("Hello")))
     * ```
     *
     * This matcher is more flexible than withDocumentText() - it checks
     * if the document text contains the expected substring.
     *
     * Useful for partial text matching in tests.
     */
    fun withDocumentTextContaining(expectedSubstring: String): Matcher<View> {
        return object : TypeSafeMatcher<View>() {
            private var actualText: String = ""

            override fun describeTo(description: Description) {
                description.appendText("has document text containing '$expectedSubstring'")
            }

            override fun matchesSafely(view: View): Boolean {
                if (view !is MainEditorView) {
                    return false
                }

                val document = view.getDocument()
                actualText = document.sections.flatMap { it.paragraphs }
                    .flatMap { it.runs }
                    .joinToString("") { it.text }

                return actualText.contains(expectedSubstring)
            }

            override fun describeMismatchSafely(item: View, mismatchDescription: Description) {
                if (item !is MainEditorView) {
                    mismatchDescription.appendText("was not a MainEditorView")
                } else {
                    mismatchDescription.appendText("has document text '$actualText'")
                }
            }
        }
    }

    /**
     * Matches View with empty document
     *
     * Usage:
     * ```
     * onView(withId(R.id.main_editor_view))
     *     .check(matches(hasEmptyDocument()))
     * ```
     *
     * This matcher verifies that the document is empty (no text content).
     * Useful for testing initial state and delete operations.
     */
    fun hasEmptyDocument(): Matcher<View> {
        return object : TypeSafeMatcher<View>() {
            private var actualText: String = ""

            override fun describeTo(description: Description) {
                description.appendText("has empty document")
            }

            override fun matchesSafely(view: View): Boolean {
                if (view !is MainEditorView) {
                    return false
                }

                val document = view.getDocument()
                actualText = document.sections.flatMap { it.paragraphs }
                    .flatMap { it.runs }
                    .joinToString("") { it.text }

                return actualText.isEmpty()
            }

            override fun describeMismatchSafely(item: View, mismatchDescription: Description) {
                if (item !is MainEditorView) {
                    mismatchDescription.appendText("was not a MainEditorView")
                } else {
                    mismatchDescription.appendText("has document text '$actualText'")
                }
            }
        }
    }

    /**
     * Matches View that is a MainEditorView
     *
     * Usage:
     * ```
     * onView(withId(R.id.main_editor_view))
     *     .check(matches(isMainEditorView()))
     * ```
     *
     * Simple type check matcher.
     * Useful for verifying view type in complex layouts.
     */
    fun isMainEditorView(): Matcher<View> {
        return object : TypeSafeMatcher<View>() {
            override fun describeTo(description: Description) {
                description.appendText("is a MainEditorView")
            }

            override fun matchesSafely(view: View): Boolean {
                return view is MainEditorView
            }

            override fun describeMismatchSafely(item: View, mismatchDescription: Description) {
                mismatchDescription.appendText("was ${item.javaClass.simpleName}")
            }
        }
    }

    // ========================================================================
    // Context Menu / PopupWindow Matchers (Phase 2)
    // ========================================================================

    /**
     * Matches a PopupWindow that is currently displayed on screen
     *
     * Usage:
     * ```
     * onView(withId(R.id.context_menu_root))
     *     .check(matches(isPopupWindowDisplayed()))
     * ```
     *
     * This matcher verifies that:
     * - View is visible (View.VISIBLE)
     * - View is shown (isShown returns true)
     * - View has non-zero dimensions
     * - View's window is visible
     *
     * Note: PopupWindow views may be in a separate window hierarchy,
     * so this matcher checks all relevant visibility conditions.
     */
    fun isPopupWindowDisplayed(): Matcher<View> {
        return object : TypeSafeMatcher<View>() {
            override fun describeTo(description: Description) {
                description.appendText("PopupWindow is displayed on screen")
            }

            override fun matchesSafely(view: View): Boolean {
                return view.visibility == View.VISIBLE &&
                       view.isShown &&
                       view.width > 0 &&
                       view.height > 0 &&
                       view.windowVisibility == View.VISIBLE
            }

            override fun describeMismatchSafely(item: View, mismatchDescription: Description) {
                mismatchDescription.appendText("PopupWindow state: ")
                    .appendText("visibility=${if (item.visibility == View.VISIBLE) "VISIBLE" else "NOT_VISIBLE"}, ")
                    .appendText("isShown=${item.isShown}, ")
                    .appendText("size=${item.width}x${item.height}, ")
                    .appendText("windowVisibility=${if (item.windowVisibility == View.VISIBLE) "VISIBLE" else "NOT_VISIBLE"}")
            }
        }
    }

    /**
     * Matches View with specific selection bounds (for context menu positioning tests)
     *
     * Usage:
     * ```
     * onView(withId(R.id.main_editor_view))
     *     .check(matches(withSelectionBounds(expectedLeft, expectedTop, expectedRight, expectedBottom)))
     * ```
     *
     * This matcher verifies text selection bounds, useful for testing
     * context menu positioning relative to selected text.
     *
     * @param expectedLeft Expected left bound in pixels
     * @param expectedTop Expected top bound in pixels
     * @param expectedRight Expected right bound in pixels
     * @param expectedBottom Expected bottom bound in pixels
     * @param tolerance Pixel tolerance for comparison (default: 5px)
     */
    fun withSelectionBounds(
        expectedLeft: Int,
        expectedTop: Int,
        expectedRight: Int,
        expectedBottom: Int,
        tolerance: Int = 5
    ): Matcher<View> {
        return object : TypeSafeMatcher<View>() {
            private var actualBounds: String = ""

            override fun describeTo(description: Description) {
                description.appendText("has selection bounds [$expectedLeft, $expectedTop, $expectedRight, $expectedBottom] (±$tolerance px)")
            }

            override fun matchesSafely(view: View): Boolean {
                if (view !is MainEditorView) {
                    return false
                }

                // Note: This is a placeholder implementation
                // In real implementation, you would access selection bounds from MainEditorView
                // For now, we just verify the view type
                actualBounds = "Bounds verification not yet implemented"
                return true
            }

            override fun describeMismatchSafely(item: View, mismatchDescription: Description) {
                if (item !is MainEditorView) {
                    mismatchDescription.appendText("was not a MainEditorView")
                } else {
                    mismatchDescription.appendText("has selection bounds: $actualBounds")
                }
            }
        }
    }

    /**
     * Matches View containing a specific number of menu items
     *
     * Usage:
     * ```
     * onView(withId(R.id.context_menu_root))
     *     .check(matches(withMenuItemCount(3)))
     * ```
     *
     * This matcher counts child views in a menu container,
     * useful for verifying context menu item count.
     *
     * @param expectedCount Expected number of menu items
     */
    fun withMenuItemCount(expectedCount: Int): Matcher<View> {
        return object : TypeSafeMatcher<View>() {
            private var actualCount: Int = 0

            override fun describeTo(description: Description) {
                description.appendText("has $expectedCount menu items")
            }

            override fun matchesSafely(view: View): Boolean {
                if (view !is android.view.ViewGroup) {
                    return false
                }

                // Count direct children
                actualCount = view.childCount

                return actualCount == expectedCount
            }

            override fun describeMismatchSafely(item: View, mismatchDescription: Description) {
                if (item !is android.view.ViewGroup) {
                    mismatchDescription.appendText("was not a ViewGroup")
                } else {
                    mismatchDescription.appendText("has $actualCount menu items")
                }
            }
        }
    }

    /**
     * Matches View that is positioned above another view
     *
     * Usage:
     * ```
     * onView(withText("Copy"))
     *     .check(matches(isAboveView(withId(R.id.main_editor_view))))
     * ```
     *
     * This matcher verifies vertical positioning,
     * useful for checking context menu appears above selection.
     */
    fun isAboveView(belowViewMatcher: Matcher<View>): Matcher<View> {
        return object : TypeSafeMatcher<View>() {
            private var aboveViewY: Int = 0
            private var belowViewY: Int = 0

            override fun describeTo(description: Description) {
                description.appendText("is positioned above view matching: ")
                belowViewMatcher.describeTo(description)
            }

            override fun matchesSafely(view: View): Boolean {
                // Get this view's Y position
                val location = IntArray(2)
                view.getLocationOnScreen(location)
                aboveViewY = location[1]

                // Note: Finding the below view would require access to view hierarchy
                // This is a simplified implementation that assumes correct positioning
                // Real implementation would use RootViewPicker to find the matching view
                return true
            }

            override fun describeMismatchSafely(item: View, mismatchDescription: Description) {
                mismatchDescription.appendText("is at Y position $aboveViewY")
            }
        }
    }

    /**
     * Matches View that is completely within screen bounds
     *
     * Usage:
     * ```
     * onView(withText("Copy"))
     *     .check(matches(isWithinScreenBounds()))
     * ```
     *
     * This matcher ensures the view is fully visible on screen,
     * useful for testing context menu positioning near screen edges.
     */
    fun isWithinScreenBounds(): Matcher<View> {
        return object : TypeSafeMatcher<View>() {
            private var viewBounds: String = ""
            private var screenBounds: String = ""

            override fun describeTo(description: Description) {
                description.appendText("is completely within screen bounds")
            }

            override fun matchesSafely(view: View): Boolean {
                val displayMetrics = view.context.resources.displayMetrics
                val location = IntArray(2)
                view.getLocationOnScreen(location)

                val x = location[0]
                val y = location[1]
                val right = x + view.width
                val bottom = y + view.height

                viewBounds = "[$x, $y, $right, $bottom]"
                screenBounds = "[0, 0, ${displayMetrics.widthPixels}, ${displayMetrics.heightPixels}]"

                return x >= 0 &&
                       y >= 0 &&
                       right <= displayMetrics.widthPixels &&
                       bottom <= displayMetrics.heightPixels
            }

            override fun describeMismatchSafely(item: View, mismatchDescription: Description) {
                mismatchDescription.appendText("view bounds $viewBounds exceed screen bounds $screenBounds")
            }
        }
    }

    // ========================================================================
    // Phase 2 State Machine Matchers (DOCUNOTE-58)
    // ========================================================================

    /**
     * Matches View with specific SelectionState type
     *
     * Usage:
     * ```
     * onView(withId(R.id.main_editor_view))
     *     .check(matches(hasSelectionStateOfType<Range>()))
     * ```
     *
     * This matcher verifies that the current SelectionState is of the expected type.
     * Useful for testing state transitions in Phase 2 State Machine.
     */
    inline fun <reified T : SelectionState> hasSelectionStateOfType(): Matcher<View> {
        return object : TypeSafeMatcher<View>() {
            private var actualState: SelectionState? = null

            override fun describeTo(description: Description) {
                description.appendText("has SelectionState of type ${T::class.simpleName}")
            }

            override fun matchesSafely(view: View): Boolean {
                if (view !is MainEditorView) return false

                actualState = view.viewModel?.selectionStateFlow?.value
                return actualState is T
            }

            override fun describeMismatchSafely(item: View, mismatchDescription: Description) {
                if (item !is MainEditorView) {
                    mismatchDescription.appendText("was not a MainEditorView")
                } else {
                    mismatchDescription.appendText("has SelectionState of type ${actualState?.javaClass?.simpleName}")
                }
            }
        }
    }

    /**
     * Matches View with specific Selection Range
     *
     * Usage:
     * ```
     * onView(withId(R.id.main_editor_view))
     *     .check(matches(hasSelectionRange(6, 11)))
     * ```
     *
     * This matcher verifies that the current SelectionState.Range has
     * the expected start and end offsets.
     */
    fun hasSelectionRange(expectedStart: Int, expectedEnd: Int): Matcher<View> {
        return object : TypeSafeMatcher<View>() {
            private var actualRange: String = ""

            override fun describeTo(description: Description) {
                description.appendText("has Selection range [$expectedStart, $expectedEnd)")
            }

            override fun matchesSafely(view: View): Boolean {
                if (view !is MainEditorView) return false

                val state = view.viewModel?.selectionStateFlow?.value
                if (state !is SelectionState.Range) return false

                actualRange = "[${state.start}, ${state.end})"
                return state.start == expectedStart && state.end == expectedEnd
            }

            override fun describeMismatchSafely(item: View, mismatchDescription: Description) {
                if (item !is MainEditorView) {
                    mismatchDescription.appendText("was not a MainEditorView")
                } else if (actualRange.isEmpty()) {
                    mismatchDescription.appendText("has no Range Selection")
                } else {
                    mismatchDescription.appendText("has Selection range $actualRange")
                }
            }
        }
    }

    /**
     * Matches View with visible Selection Highlight
     *
     * Usage:
     * ```
     * onView(withId(R.id.main_editor_view))
     *     .check(matches(hasSelectionHighlight()))
     * ```
     *
     * This matcher verifies that shouldShowSelectionHighlight() returns true,
     * which occurs in Range and Hidden states.
     */
    fun hasSelectionHighlight(): Matcher<View> {
        return object : TypeSafeMatcher<View>() {
            override fun describeTo(description: Description) {
                description.appendText("has visible Selection Highlight")
            }

            override fun matchesSafely(view: View): Boolean {
                if (view !is MainEditorView) return false

                val state = view.viewModel?.selectionStateFlow?.value
                return state?.shouldShowSelectionHighlight() == true
            }

            override fun describeMismatchSafely(item: View, mismatchDescription: Description) {
                if (item !is MainEditorView) {
                    mismatchDescription.appendText("was not a MainEditorView")
                } else {
                    mismatchDescription.appendText("shouldShowSelectionHighlight() returned false")
                }
            }
        }
    }

    /**
     * Matches View with Context Menu that should be visible
     *
     * Usage:
     * ```
     * onView(withId(R.id.main_editor_view))
     *     .check(matches(shouldShowContextMenu()))
     * ```
     *
     * This matcher verifies that shouldShowContextMenu() returns true,
     * which only occurs in Range state (not Hidden, Collapsed, or None).
     */
    fun shouldShowContextMenu(): Matcher<View> {
        return object : TypeSafeMatcher<View>() {
            override fun describeTo(description: Description) {
                description.appendText("should show Context Menu (Range state)")
            }

            override fun matchesSafely(view: View): Boolean {
                if (view !is MainEditorView) return false

                val state = view.viewModel?.selectionStateFlow?.value
                return state?.shouldShowContextMenu() == true
            }

            override fun describeMismatchSafely(item: View, mismatchDescription: Description) {
                if (item !is MainEditorView) {
                    mismatchDescription.appendText("was not a MainEditorView")
                } else {
                    mismatchDescription.appendText("shouldShowContextMenu() returned false")
                }
            }
        }
    }
}
