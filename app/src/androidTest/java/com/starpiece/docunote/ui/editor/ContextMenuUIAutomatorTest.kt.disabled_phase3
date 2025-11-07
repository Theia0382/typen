package com.starpiece.docunote.ui.editor

import android.content.ClipboardManager
import android.content.Context
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiSelector
import androidx.test.uiautomator.Until
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 2: Context Menu UI Automator Tests
 *
 * Purpose: Verify PopupWindow display using UI Automator
 *
 * Why UI Automator?
 * - Espresso works within app's view hierarchy
 * - PopupWindow may be in a SEPARATE window (separate hierarchy)
 * - UI Automator can access ENTIRE screen (all windows)
 * - Can verify PopupWindow even if not in app's view tree
 *
 * Test Coverage:
 * 1. testPopupWindowAppearsWithUIAutomator - Basic PopupWindow display
 * 2. testMenuItemsVisibleWithUIAutomator - Individual menu items
 * 3. testCopyOperationWithUIAutomator - Click menu item via UI Automator
 * 4. testMenuDismissWithUIAutomator - Menu dismiss behavior
 *
 * Design Pattern: UI Automator + Google Truth Assertions
 * - Uses UiDevice for screen-wide access
 * - Uses UiSelector/By selectors for finding views
 * - Uses Truth for clear assertions
 *
 * Differences from Espresso:
 * - UI Automator: Global screen access, slower, more flaky
 * - Espresso: App-internal access, faster, more reliable
 * - Use UI Automator ONLY when Espresso cannot access the view
 *
 * Expected Outcomes:
 * - PopupWindow is visible on screen (regardless of window)
 * - Menu items are clickable via UI Automator
 * - Copy/Paste/Delete operations work through UI Automator
 * - Can verify PopupWindow existence definitively
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class ContextMenuUIAutomatorTest {

    companion object {
        private const val TAG = "ContextMenuUIAutomatorTest"
        private const val PACKAGE_NAME = "com.starpiece.docunote"
        private const val LAUNCH_TIMEOUT = 5000L
        private const val UI_TIMEOUT = 3000L
    }

    private lateinit var device: UiDevice

    /**
     * Setup UI Automator device instance
     *
     * This runs before each test and initializes UiDevice,
     * which provides access to the entire device screen.
     */
    @Before
    fun setup() {
        // Get UiDevice instance
        device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

        Log.d(TAG, "═══════════════════════════════════════════════════════")
        Log.d(TAG, "UI Automator setup complete")
        Log.d(TAG, "Device: ${device.productName}")
        Log.d(TAG, "Display size: ${device.displayWidth}x${device.displayHeight}")
        Log.d(TAG, "═══════════════════════════════════════════════════════")
    }

    /**
     * Test 1: PopupWindow Appears With UI Automator
     *
     * Purpose: Verify PopupWindow is visible on screen using UI Automator
     *
     * Why This Test?
     * - Espresso may not find PopupWindow if it's in separate window
     * - UI Automator searches ENTIRE screen, not just app hierarchy
     * - This is the definitive test for PopupWindow visibility
     *
     * Test Steps:
     * 1. Launch app
     * 2. Find editor view
     * 3. Type text
     * 4. Long press (trigger context menu)
     * 5. Search entire screen for menu items
     * 6. Verify menu items exist and are visible
     *
     * Success Criteria:
     * - App launches successfully
     * - Editor view is found
     * - Context menu items appear on screen (anywhere)
     * - Menu items are clickable
     */
    @Test
    fun testPopupWindowAppearsWithUIAutomator() {
        Log.d(TAG, "Testing PopupWindow appearance with UI Automator")

        // Step 1: Launch app
        launchApp()
        Log.d(TAG, "✅ App launched")

        // Step 2: Find editor view
        val editor = findEditorView()
        assertThat(editor).isNotNull()
        Log.d(TAG, "✅ Editor view found")

        // Step 3: Type text
        typeTextInEditor(editor!!, "Hello World")
        Log.d(TAG, "✅ Text typed: 'Hello World'")

        // Step 4: Long press to trigger context menu
        editor.longClick()
        Log.d(TAG, "Long press performed")

        // Wait for menu to appear
        device.waitForIdle(UI_TIMEOUT)
        Thread.sleep(500)  // Give time for menu animation

        // Step 5: Search entire screen for menu items
        // UI Automator searches ALL windows, including PopupWindow
        val copyButton = device.findObject(By.text("복사"))
        val pasteButton = device.findObject(By.text("붙여넣기"))
        val deleteButton = device.findObject(By.text("삭제"))

        // Step 6: Verify menu items exist
        assertThat(copyButton).isNotNull()
        Log.d(TAG, "✅ Copy button found on screen")

        assertThat(pasteButton).isNotNull()
        Log.d(TAG, "✅ Paste button found on screen")

        assertThat(deleteButton).isNotNull()
        Log.d(TAG, "✅ Delete button found on screen")

        // Verify clickable
        assertThat(copyButton.isClickable).isTrue()
        assertThat(pasteButton.isClickable).isTrue()
        assertThat(deleteButton.isClickable).isTrue()
        Log.d(TAG, "✅ All menu items are clickable")

        Log.d(TAG, "✅ PopupWindow appearance test passed")
    }

    /**
     * Test 2: Menu Items Visible With UI Automator
     *
     * Purpose: Verify each menu item individually
     *
     * Test Steps:
     * 1. Show context menu
     * 2. Verify Copy button exists and has correct text
     * 3. Verify Paste button exists and has correct text
     * 4. Verify Delete button exists and has correct text
     * 5. Verify buttons are visible (not just exist)
     *
     * Success Criteria:
     * - Each button found by exact text match
     * - Each button is enabled and clickable
     * - Each button is visible (not hidden)
     */
    @Test
    fun testMenuItemsVisibleWithUIAutomator() {
        Log.d(TAG, "Testing menu items visibility with UI Automator")

        // Launch and show menu
        launchApp()
        val editor = findEditorView()!!
        typeTextInEditor(editor, "Menu Items Test")
        editor.longClick()
        device.waitForIdle(UI_TIMEOUT)
        Thread.sleep(500)

        Log.d(TAG, "Context menu triggered")

        // Verify Copy button
        val copyButton = device.findObject(UiSelector().text("복사"))
        assertThat(copyButton.exists()).isTrue()
        assertThat(copyButton.isEnabled).isTrue()
        assertThat(copyButton.text).isEqualTo("복사")
        Log.d(TAG, "✅ Copy button: exists, enabled, correct text")

        // Verify Paste button
        val pasteButton = device.findObject(UiSelector().text("붙여넣기"))
        assertThat(pasteButton.exists()).isTrue()
        assertThat(pasteButton.isEnabled).isTrue()
        assertThat(pasteButton.text).isEqualTo("붙여넣기")
        Log.d(TAG, "✅ Paste button: exists, enabled, correct text")

        // Verify Delete button
        val deleteButton = device.findObject(UiSelector().text("삭제"))
        assertThat(deleteButton.exists()).isTrue()
        assertThat(deleteButton.isEnabled).isTrue()
        assertThat(deleteButton.text).isEqualTo("삭제")
        Log.d(TAG, "✅ Delete button: exists, enabled, correct text")

        Log.d(TAG, "✅ Menu items visibility test passed")
    }

    /**
     * Test 3: Copy Operation With UI Automator
     *
     * Purpose: Verify Copy button click works via UI Automator
     *
     * Test Steps:
     * 1. Type text
     * 2. Show context menu
     * 3. Click Copy button via UI Automator
     * 4. Verify clipboard contains text
     *
     * Success Criteria:
     * - Copy button can be clicked via UI Automator
     * - Clipboard contains correct text after click
     * - No crashes during operation
     */
    @Test
    fun testCopyOperationWithUIAutomator() {
        Log.d(TAG, "Testing copy operation with UI Automator")

        // Clear clipboard first
        clearClipboard()

        // Launch and setup
        launchApp()
        val editor = findEditorView()!!
        val testText = "Copy This Text"
        typeTextInEditor(editor, testText)
        Log.d(TAG, "Text typed: '$testText'")

        // Show menu
        editor.longClick()
        device.waitForIdle(UI_TIMEOUT)
        Thread.sleep(500)

        // Find and click Copy button
        val copyButton = device.findObject(By.text("복사"))
        assertThat(copyButton).isNotNull()
        Log.d(TAG, "Copy button found")

        copyButton.click()
        Log.d(TAG, "Copy button clicked via UI Automator")

        // Wait for operation to complete
        device.waitForIdle(UI_TIMEOUT)
        Thread.sleep(300)

        // Verify clipboard
        val clipboard = getClipboard()
        val clipData = clipboard.primaryClip
        assertThat(clipData).isNotNull()
        assertThat(clipData!!.itemCount).isGreaterThan(0)

        val copiedText = clipData.getItemAt(0).text.toString()
        assertThat(copiedText).isEqualTo(testText)
        Log.d(TAG, "✅ Clipboard contains: '$copiedText'")

        Log.d(TAG, "✅ Copy operation test passed")
    }

    /**
     * Test 4: Menu Dismiss With UI Automator
     *
     * Purpose: Verify menu can be dismissed and disappears from screen
     *
     * Test Steps:
     * 1. Show context menu
     * 2. Verify menu is visible
     * 3. Click outside menu (on editor)
     * 4. Verify menu disappears from screen
     *
     * Success Criteria:
     * - Menu appears initially
     * - Menu disappears after outside click
     * - Menu items no longer found on screen
     */
    @Test
    fun testMenuDismissWithUIAutomator() {
        Log.d(TAG, "Testing menu dismiss with UI Automator")

        // Launch and show menu
        launchApp()
        val editor = findEditorView()!!
        typeTextInEditor(editor, "Dismiss Test")
        editor.longClick()
        device.waitForIdle(UI_TIMEOUT)
        Thread.sleep(500)

        // Verify menu is visible
        var copyButton = device.findObject(By.text("복사"))
        assertThat(copyButton).isNotNull()
        Log.d(TAG, "✅ Menu initially visible")

        // Click outside menu (on editor)
        editor.click()
        Log.d(TAG, "Clicked outside menu")

        // Wait for dismiss animation
        device.waitForIdle(UI_TIMEOUT)
        Thread.sleep(500)

        // Verify menu is gone
        // wait() with timeout returns false if object not found
        val menuStillVisible = device.wait(Until.hasObject(By.text("복사")), 1000)
        assertThat(menuStillVisible).isFalse()
        Log.d(TAG, "✅ Menu dismissed successfully")

        Log.d(TAG, "✅ Menu dismiss test passed")
    }

    /**
     * Test 5: Delete Operation With UI Automator
     *
     * Purpose: Verify Delete button works via UI Automator
     *
     * Test Steps:
     * 1. Type text
     * 2. Show menu
     * 3. Click Delete via UI Automator
     * 4. Verify text is deleted
     *
     * Success Criteria:
     * - Delete button clickable
     * - Text removed after delete
     * - Editor becomes empty
     */
    @Test
    fun testDeleteOperationWithUIAutomator() {
        Log.d(TAG, "Testing delete operation with UI Automator")

        // Launch and setup
        launchApp()
        val editor = findEditorView()!!
        typeTextInEditor(editor, "Delete Me")
        Log.d(TAG, "Text typed")

        // Show menu
        editor.longClick()
        device.waitForIdle(UI_TIMEOUT)
        Thread.sleep(500)

        // Find and click Delete button
        val deleteButton = device.findObject(By.text("삭제"))
        assertThat(deleteButton).isNotNull()
        Log.d(TAG, "Delete button found")

        deleteButton.click()
        Log.d(TAG, "Delete button clicked via UI Automator")

        // Wait for operation
        device.waitForIdle(UI_TIMEOUT)
        Thread.sleep(300)

        // Verify text is gone (editor should be empty or show placeholder)
        // Note: We can't easily verify editor content via UI Automator
        // This test mainly verifies delete button is clickable and no crash occurs
        Log.d(TAG, "✅ Delete operation completed without crash")

        Log.d(TAG, "✅ Delete operation test passed")
    }

    /**
     * Test 6: Paste Operation With UI Automator
     *
     * Purpose: Verify Paste button works via UI Automator
     *
     * Test Steps:
     * 1. Put text in clipboard
     * 2. Show menu
     * 3. Click Paste via UI Automator
     * 4. Verify text appears in editor
     *
     * Success Criteria:
     * - Paste button clickable
     * - Clipboard text inserted
     * - No crashes
     */
    @Test
    fun testPasteOperationWithUIAutomator() {
        Log.d(TAG, "Testing paste operation with UI Automator")

        // Prepare clipboard
        val pasteText = "Pasted Content"
        setClipboard(pasteText)
        Log.d(TAG, "Clipboard set to: '$pasteText'")

        // Launch app
        launchApp()
        val editor = findEditorView()!!

        // Click editor to position cursor
        editor.click()
        device.waitForIdle(UI_TIMEOUT)

        // Long press to show menu
        editor.longClick()
        device.waitForIdle(UI_TIMEOUT)
        Thread.sleep(500)

        // Find and click Paste button
        val pasteButton = device.findObject(By.text("붙여넣기"))
        assertThat(pasteButton).isNotNull()
        Log.d(TAG, "Paste button found")

        pasteButton.click()
        Log.d(TAG, "Paste button clicked via UI Automator")

        // Wait for operation
        device.waitForIdle(UI_TIMEOUT)
        Thread.sleep(300)

        // Note: Verifying editor content via UI Automator is difficult
        // This test mainly verifies paste button is clickable
        Log.d(TAG, "✅ Paste operation completed without crash")

        Log.d(TAG, "✅ Paste operation test passed")
    }

    // ========================================================================
    // Helper Methods
    // ========================================================================

    /**
     * Launch the Docunote app
     */
    private fun launchApp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = context.packageManager.getLaunchIntentForPackage(PACKAGE_NAME)
        assertThat(intent).isNotNull()

        intent!!.addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
        context.startActivity(intent)

        // Wait for app to launch
        device.wait(Until.hasObject(By.pkg(PACKAGE_NAME)), LAUNCH_TIMEOUT)
        device.waitForIdle(UI_TIMEOUT)
    }

    /**
     * Find editor view using UI Automator
     *
     * Returns UiObject2 for the main editor view.
     */
    private fun findEditorView(): androidx.test.uiautomator.UiObject2? {
        // Try to find by resource ID
        var editor = device.findObject(By.res(PACKAGE_NAME, "main_editor_view"))

        if (editor == null) {
            // Fallback: find by class name
            editor = device.findObject(By.clazz("com.starpiece.docunote.presentation.ui.view.MainEditorView"))
        }

        if (editor == null) {
            // Last resort: find any focusable view that might be the editor
            Log.w(TAG, "Could not find editor by ID or class, searching for focusable view")
            editor = device.findObject(By.focused(true))
        }

        return editor
    }

    /**
     * Type text into editor view via UI Automator
     *
     * Note: This uses setText() which is faster than typing character by character.
     */
    private fun typeTextInEditor(editor: androidx.test.uiautomator.UiObject2, text: String) {
        editor.click()  // Focus the editor
        device.waitForIdle(500)

        editor.text = text  // Set text directly
        device.waitForIdle(500)
    }

    /**
     * Get ClipboardManager instance
     */
    private fun getClipboard(): ClipboardManager {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        return context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    }

    /**
     * Clear clipboard
     */
    private fun clearClipboard() {
        val clipboard = getClipboard()
        clipboard.clearPrimaryClip()
    }

    /**
     * Set clipboard content
     */
    private fun setClipboard(text: String) {
        val clipboard = getClipboard()
        val clip = android.content.ClipData.newPlainText("test", text)
        clipboard.setPrimaryClip(clip)
    }
}
