package com.starpiece.typen.presentation.compose.screens.editor

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.application.autosave.SavingState
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.layout.PageFlowAxis
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [EditorAppBar] 더보기 메뉴의 "회전 90° 맞춤" 체크 항목 — 켬이면 체크 표시("켜짐"), 누르면 메뉴가 닫히고 반대 값으로 콜백 1회.
 * 문구는 리터럴이다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class EditorAppBarRotationSnapMenuTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val changes = mutableListOf<Boolean>()

    private fun show(rotationSnapEnabled: Boolean) {
        composeTestRule.setContent {
            MaterialTheme {
                EditorAppBar(
                    displayName = "문서",
                    savingState = SavingState.Idle,
                    canUndo = false,
                    canRedo = false,
                    onUndo = {},
                    onRedo = {},
                    onNavigateUp = {},
                    onPdfExport = {},
                    saveFailureMessage = null,
                    manualSaveEnabled = false,
                    onManualSave = {},
                    pageFlowAxis = PageFlowAxis.VERTICAL,
                    defaultPageFlowAxis = PageFlowAxis.VERTICAL,
                    onPageFlowAxisSelected = {},
                    onSetPageFlowAxisAsDefault = {},
                    rotationSnapEnabled = rotationSnapEnabled,
                    onRotationSnapEnabledChange = { changes += it },
                )
            }
        }
        composeTestRule.onNodeWithContentDescription("더보기").performClick()
    }

    @Test
    fun enabled_showsCheckAndTurnsOff() {
        show(rotationSnapEnabled = true)
        assertThat(composeTestRule.onAllNodesWithContentDescription("켜짐").fetchSemanticsNodes()).hasSize(1)

        composeTestRule.onNodeWithText("회전 90° 맞춤").performClick()

        assertThat(changes).containsExactly(false)
        composeTestRule.onNodeWithText("회전 90° 맞춤").assertDoesNotExist()
    }

    @Test
    fun disabled_showsNoCheckAndTurnsOn() {
        show(rotationSnapEnabled = false)
        assertThat(composeTestRule.onAllNodesWithContentDescription("켜짐").fetchSemanticsNodes()).isEmpty()

        composeTestRule.onNodeWithText("회전 90° 맞춤").performClick()

        assertThat(changes).containsExactly(true)
    }
}
