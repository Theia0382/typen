package com.starpiece.docunote.presentation.compose.screens.editor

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
 * [DeletePageConfirmDialog] Compose UI 단위 테스트.
 *
 * # 검증 시나리오
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | DPCD-1 | `targetPageNumber = 3` | "3 페이지" 를 포함하는 본문 노드 표시 |
 * | DPCD-2 | `targetPageNumber = null` | "이 페이지" 로 낙하한 본문 노드 표시 |
 * | DPCD-3 | "삭제" 클릭 | onConfirm 1회, onDismiss 0회 |
 * | DPCD-4 | "취소" 클릭 | onDismiss 1회, onConfirm 0회 |
 *
 * # 환경
 *
 * Robolectric `RobolectricTestRunner` + `@Config(sdk = [33])` — 골격은
 * [com.starpiece.docunote.presentation.compose.screens.library.dialogs.DeleteConfirmDialogTest]
 * 와 동형이다. Theme: [DocunoteTheme].
 *
 * @see DeletePageConfirmDialog
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class DeletePageConfirmDialogTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /**
     * DPCD-1: `targetPageNumber = 3` 이면 "3 페이지" 를 포함하는 본문이 표시된다.
     */
    @Test
    fun DPCD1_numberedTargetDisplayed() {
        composeTestRule.setContent {
            DocunoteTheme {
                DeletePageConfirmDialog(
                    targetPageNumber = 3,
                    onConfirm = {},
                    onDismiss = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithText("3 페이지", substring = true)
            .assertIsDisplayed()
    }

    /**
     * DPCD-2: `targetPageNumber = null` 이면 "이 페이지" 로 낙하한 본문이 표시된다.
     */
    @Test
    fun DPCD2_nullTargetFallsBackToGenericWording() {
        composeTestRule.setContent {
            DocunoteTheme {
                DeletePageConfirmDialog(
                    targetPageNumber = null,
                    onConfirm = {},
                    onDismiss = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithText("이 페이지", substring = true)
            .assertIsDisplayed()
    }

    /**
     * DPCD-3: "삭제" 버튼 클릭 → onConfirm 1회, onDismiss 0회.
     */
    @Test
    fun DPCD3_confirmClickInvokesOnConfirm() {
        var confirmCount = 0
        var dismissCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                DeletePageConfirmDialog(
                    targetPageNumber = 1,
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
     * DPCD-4: "취소" 버튼 클릭 → onDismiss 1회, onConfirm 0회.
     */
    @Test
    fun DPCD4_cancelClickInvokesOnDismissOnly() {
        var confirmCount = 0
        var dismissCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                DeletePageConfirmDialog(
                    targetPageNumber = 1,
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
