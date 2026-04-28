package com.starpiece.docunote.presentation.compose.screens.library.dialogs

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [DeleteConfirmDialog] Compose UI 단위 테스트 (DOCUNOTE-137 Stage 2, Planning §6.2.5).
 *
 * # 검증 시나리오
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | DCD-1 | 표시 | "문서 삭제" 제목 + displayName 포함 본문 |
 * | DCD-2 | "삭제" 클릭 | onConfirm 1회 |
 * | DCD-3 | "취소" 클릭 | onDismiss 1회, onConfirm 0회 |
 *
 * # 환경
 *
 * Robolectric `RobolectricTestRunner` + `@Config(sdk = [33])`. Theme: [DocunoteTheme].
 *
 * @see DeleteConfirmDialog
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class DeleteConfirmDialogTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /**
     * DCD-1: "문서 삭제" 제목 + displayName 본문에 포함되어 표시.
     */
    @Test
    fun DCD1_titleAndDisplayNameDisplayed() {
        composeTestRule.setContent {
            DocunoteTheme {
                DeleteConfirmDialog(
                    displayName = "회의록 2026-04",
                    onConfirm = {},
                    onDismiss = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithText("문서 삭제")
            .assertIsDisplayed()

        // 본문에 displayName 이 포함되어야 함
        composeTestRule
            .onNodeWithText("회의록 2026-04", substring = true)
            .assertIsDisplayed()
    }

    /**
     * DCD-2: "삭제" 버튼 클릭 → onConfirm 1회.
     */
    @Test
    fun DCD2_confirmClickInvokesOnConfirm() {
        var confirmCount = 0
        var dismissCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                DeleteConfirmDialog(
                    displayName = "doc",
                    onConfirm = { confirmCount++ },
                    onDismiss = { dismissCount++ },
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithText("삭제")
            .performClick()

        composeTestRule.waitForIdle()

        assertThat(confirmCount).isEqualTo(1)
        assertThat(dismissCount).isEqualTo(0)
    }

    /**
     * DCD-3: "취소" 버튼 클릭 → onDismiss 1회, onConfirm 0회.
     */
    @Test
    fun DCD3_cancelClickInvokesOnDismissOnly() {
        var confirmCount = 0
        var dismissCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                DeleteConfirmDialog(
                    displayName = "doc",
                    onConfirm = { confirmCount++ },
                    onDismiss = { dismissCount++ },
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithText("취소")
            .performClick()

        composeTestRule.waitForIdle()

        assertThat(confirmCount).isEqualTo(0)
        assertThat(dismissCount).isEqualTo(1)
    }
}
