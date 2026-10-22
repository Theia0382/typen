package com.starpiece.docunote.presentation.compose.screens.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.screens.model.BundleMenuAction
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 올가미 메뉴 — 묶음 메뉴는 잘라내기 · 복사 · 삭제 세 항목을 그 순서로 보이고 누른 항목을 그대로 넘긴다. 붙여넣기 메뉴는
 * "붙여넣기" 하나다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class LassoContextMenusTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `bundle menu shows cut copy delete and forwards each tap`() {
        val actions = mutableListOf<BundleMenuAction>()
        composeRule.setContent {
            DocunoteTheme {
                BundleContextMenu(
                    anchorScreenPx = Offset(100f, 100f),
                    anchorBottomScreenPx = Offset(100f, 300f),
                    onAction = { actions += it },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText("잘라내기").assertExists()
        composeRule.onNodeWithText("복사").assertExists()
        composeRule.onNodeWithText("삭제").assertExists()
        composeRule.onNodeWithTag(LassoContextMenuTestTags.CUT_ITEM).performClick()
        composeRule.onNodeWithTag(LassoContextMenuTestTags.COPY_ITEM).performClick()
        composeRule.onNodeWithTag(LassoContextMenuTestTags.DELETE_ITEM).performClick()

        assertThat(actions).containsExactly(BundleMenuAction.Cut, BundleMenuAction.Copy, BundleMenuAction.Delete).inOrder()
    }

    @Test
    fun `paste menu has a single paste item`() {
        var pasted = 0
        composeRule.setContent {
            DocunoteTheme {
                LassoPasteMenu(anchorScreenPx = Offset(100f, 100f), onPaste = { pasted++ }, onDismiss = {})
            }
        }

        composeRule.onNodeWithText("붙여넣기").assertExists()
        composeRule.onNodeWithText("잘라내기").assertDoesNotExist()
        composeRule.onNodeWithTag(LassoContextMenuTestTags.PASTE_ITEM).performClick()

        assertThat(pasted).isEqualTo(1)
    }
}
