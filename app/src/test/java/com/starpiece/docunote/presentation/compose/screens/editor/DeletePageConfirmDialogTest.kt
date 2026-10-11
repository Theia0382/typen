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
 * | DPCD-1 | `targetPageNumber = 3` | 번호를 실은 본문 문면 전체(세 줄)가 리터럴 그대로 표시 |
 * | DPCD-3 | "삭제" 클릭 | onConfirm 1회, onDismiss 0회 |
 * | DPCD-4 | "취소" 클릭 | onDismiss 1회, onConfirm 0회 |
 *
 * # 환경
 *
 * Robolectric `RobolectricTestRunner` + 전역 SDK(`robolectric.properties`) — 골격은
 * [com.starpiece.docunote.presentation.compose.screens.library.dialogs.DeleteConfirmDialogTest]
 * 와 동형이다. Theme: [DocunoteTheme].
 *
 * @see DeletePageConfirmDialog
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class DeletePageConfirmDialogTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /**
     * DPCD-1: `targetPageNumber = 3` 이면 본문 문면 전체가 리터럴 그대로 표시된다 — 조사 · 줄바꿈 ·
     * 뒤 두 문장까지 비교한다(부분 일치는 문면이 어긋나도 통과한다).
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
            .onNodeWithText(
                "3 페이지를 삭제하시겠습니까?\n페이지에 표시된 텍스트와 그림이 함께 삭제됩니다.\n이 작업은 Undo 로만 되돌릴 수 있습니다.",
                substring = false
            )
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
