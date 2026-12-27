package com.starpiece.typen.presentation.compose.screens.editor

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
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
 * [EditorAppBar] 더보기 메뉴의 페이지 넘김 항목 — 라디오 두 줄("페이지 넘김: 상하" / "페이지 넘김: 좌우", 지금 방향에
 * 체크) + "지금 방향을 기본값으로"(지금 방향 ≠ 기본값일 때만 활성). 문구는 리터럴이다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class EditorAppBarPageFlowMenuTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val selected = mutableListOf<PageFlowAxis>()
    private var setAsDefaultCount = 0

    private fun show(axis: PageFlowAxis, default: PageFlowAxis) {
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
                    pageFlowAxis = axis,
                    defaultPageFlowAxis = default,
                    onPageFlowAxisSelected = { selected += it },
                    onSetPageFlowAxisAsDefault = { setAsDefaultCount++ },
                    rotationSnapEnabled = true,
                    onRotationSnapEnabledChange = {},
                )
            }
        }
        composeTestRule.onNodeWithContentDescription("더보기").performClick()
    }

    /** 지금 상하 = 기본 상하 — 두 방향 줄이 있고 체크는 하나, 기본값 항목은 비활성. 좌우 줄을 누르면 좌우가 선택된다. */
    @Test
    fun verticalEqualsDefault_showsRadioAndDisabledDefaultItem() {
        show(PageFlowAxis.VERTICAL, PageFlowAxis.VERTICAL)
        composeTestRule.onNodeWithText("페이지 넘김: 상하").assertExists()
        composeTestRule.onNodeWithText("PDF로 내보내기").assertExists()
        assertThat(composeTestRule.onAllNodesWithContentDescription("선택됨").fetchSemanticsNodes()).hasSize(1)
        composeTestRule.onNodeWithText("지금 방향을 기본값으로").assertIsNotEnabled()

        composeTestRule.onNodeWithText("페이지 넘김: 좌우").performClick()
        assertThat(selected).containsExactly(PageFlowAxis.HORIZONTAL)
    }

    /** 지금 방향 줄을 다시 누르면 아무 것도 고르지 않는다(메뉴만 닫힘). */
    @Test
    fun tappingCurrentAxis_selectsNothing() {
        show(PageFlowAxis.HORIZONTAL, PageFlowAxis.VERTICAL)
        composeTestRule.onNodeWithText("페이지 넘김: 좌우").performClick()
        assertThat(selected).isEmpty()
    }

    /** 지금 좌우 ≠ 기본 상하 — 기본값 항목이 활성이고 누르면 콜백 1회. */
    @Test
    fun axisDiffersFromDefault_enablesDefaultItem() {
        show(PageFlowAxis.HORIZONTAL, PageFlowAxis.VERTICAL)
        composeTestRule.onNodeWithText("지금 방향을 기본값으로").assertIsEnabled().performClick()
        assertThat(setAsDefaultCount).isEqualTo(1)
        assertThat(selected).isEmpty()
    }
}
