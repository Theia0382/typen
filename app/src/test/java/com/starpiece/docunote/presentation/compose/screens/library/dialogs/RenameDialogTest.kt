package com.starpiece.docunote.presentation.compose.screens.library.dialogs

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [RenameDialog] Compose UI 단위 테스트 (DOCUNOTE-137 Stage 2, Planning §6.2.4).
 *
 * # 검증 시나리오
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | RD-1 | 초기 표시 | initialName 이 OutlinedTextField value, "확인" 비활성 (변경 없음) |
 * | RD-2 | 동일 이름 입력 유지 | "확인" 비활성 |
 * | RD-3 | 빈 문자열 입력 | "확인" 비활성 + supportingText "이름을 입력해 주세요" |
 * | RD-4 | 새 이름 입력 → "확인" | onConfirm("새 이름") 1회 |
 * | RD-5 | "취소" | onDismiss 1회, onConfirm 0회 |
 *
 * # 환경
 *
 * Robolectric `RobolectricTestRunner` + `@Config(sdk = [33])`. Theme: [DocunoteTheme].
 *
 * @see RenameDialog
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class RenameDialogTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /**
     * RD-1: 초기 표시 — initialName 이 텍스트 필드 값으로 표시되고 "확인" 비활성 (unchanged).
     */
    @Test
    fun RD1_initialDisplayShowsNameAndConfirmDisabled() {
        composeTestRule.setContent {
            DocunoteTheme {
                RenameDialog(
                    initialName = "기존 이름",
                    onConfirm = {},
                    onDismiss = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        // initialName 이 OutlinedTextField value 로 표시
        composeTestRule
            .onNodeWithText("기존 이름")
            .assertIsDisplayed()

        // "확인" 비활성 (initial = unchanged)
        composeTestRule
            .onNodeWithText("확인")
            .assertIsNotEnabled()
    }

    /**
     * RD-2: 입력을 지웠다가 같은 이름으로 다시 입력 → "확인" 여전히 비활성.
     */
    @Test
    fun RD2_sameNameKeepsConfirmDisabled() {
        composeTestRule.setContent {
            DocunoteTheme {
                RenameDialog(
                    initialName = "기존 이름",
                    onConfirm = {},
                    onDismiss = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        // 텍스트를 지우고 동일 이름으로 다시 입력
        composeTestRule.onNodeWithText("기존 이름").performTextClearance()
        composeTestRule.onNodeWithText("새 이름").performTextInput("기존 이름")
        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithText("확인")
            .assertIsNotEnabled()
    }

    /**
     * RD-3: 빈 문자열 입력 → "확인" 비활성 + supportingText 노출.
     */
    @Test
    fun RD3_blankInputDisablesConfirmAndShowsSupportingText() {
        composeTestRule.setContent {
            DocunoteTheme {
                RenameDialog(
                    initialName = "기존 이름",
                    onConfirm = {},
                    onDismiss = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("기존 이름").performTextClearance()
        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithText("이름을 입력해 주세요")
            .assertIsDisplayed()

        composeTestRule
            .onNodeWithText("확인")
            .assertIsNotEnabled()
    }

    /**
     * RD-4: 새 이름 입력 → "확인" 활성 → 클릭 시 onConfirm 1회 호출.
     */
    @Test
    fun RD4_newNameClickConfirmInvokesOnConfirmOnce() {
        val captured = mutableListOf<String>()

        composeTestRule.setContent {
            DocunoteTheme {
                RenameDialog(
                    initialName = "기존 이름",
                    onConfirm = { captured.add(it) },
                    onDismiss = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("기존 이름").performTextClearance()
        composeTestRule.onNodeWithText("새 이름").performTextInput("변경된 이름")
        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithText("확인")
            .assertIsEnabled()

        composeTestRule
            .onNodeWithText("확인")
            .performClick()

        composeTestRule.waitForIdle()

        assertThat(captured).containsExactly("변경된 이름")
    }

    /**
     * RD-5: "취소" 클릭 → onDismiss 1회, onConfirm 0회.
     */
    @Test
    fun RD5_cancelInvokesOnDismissOnly() {
        var dismissCount = 0
        var confirmCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                RenameDialog(
                    initialName = "기존 이름",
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

        assertThat(dismissCount).isEqualTo(1)
        assertThat(confirmCount).isEqualTo(0)
    }
}
