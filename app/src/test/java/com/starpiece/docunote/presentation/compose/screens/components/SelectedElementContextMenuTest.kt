package com.starpiece.docunote.presentation.compose.screens.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.screens.model.SelectedElementMenuAction
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * TC-5 — [SelectedElementContextMenu] 표시 · 액션 · 닫힘 라이프사이클 UI 검증.
 *
 * | ID | 시나리오 | 검증 |
 * |----|---------|------|
 * | SCM-1 | actions = [Delete] 전달 | 삭제 항목 노출 |
 * | SCM-2 | 삭제 항목 tap | onAction(Delete) 1회 |
 * | SCM-3 | 범위 불변식 | 복제 / 스타일 항목 부재 |
 *
 * 외부 tap / back dismiss 의 onDismiss 결선은 Stage 4 닫기 트리거 통합에서 보강한다.
 *
 * # 테스트 환경
 *
 * Robolectric `RobolectricTestRunner` + `@Config(sdk = [33])` + Theme [DocunoteTheme].
 *
 * @see SelectedElementContextMenu
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class SelectedElementContextMenuTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private val deleteLabel = "삭제"

    /**
     * SCM-1 — actions = [Delete] 전달 시 삭제 항목이 표시된다.
     */
    @Test
    fun `menu shows delete item when actions contain Delete`() {
        composeRule.setContent {
            DocunoteTheme {
                SelectedElementContextMenu(
                    anchorScreenPx = Offset(100f, 100f),
                    actions = listOf(SelectedElementMenuAction.Delete),
                    onAction = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText(deleteLabel).assertIsDisplayed()
    }

    /**
     * SCM-2 — 삭제 항목 tap 시 onAction(Delete) 가 정확히 1회 호출된다.
     */
    @Test
    fun `tapping delete item invokes onAction with Delete`() {
        var actioned: SelectedElementMenuAction? = null
        var actionCount = 0

        composeRule.setContent {
            DocunoteTheme {
                SelectedElementContextMenu(
                    anchorScreenPx = Offset(100f, 100f),
                    actions = listOf(SelectedElementMenuAction.Delete),
                    onAction = {
                        actioned = it
                        actionCount++
                    },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText(deleteLabel).performClick()

        assertThat(actioned).isEqualTo(SelectedElementMenuAction.Delete)
        assertThat(actionCount).isEqualTo(1)
    }

    /**
     * SCM-3 — 범위 불변식: 복제 / 스타일 항목이 노출되지 않는다 (삭제 1종만).
     */
    @Test
    fun `menu does not expose duplicate or style items`() {
        composeRule.setContent {
            DocunoteTheme {
                SelectedElementContextMenu(
                    anchorScreenPx = Offset(100f, 100f),
                    actions = listOf(SelectedElementMenuAction.Delete),
                    onAction = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText("복제").assertDoesNotExist()
        composeRule.onNodeWithText("스타일").assertDoesNotExist()
    }
}
