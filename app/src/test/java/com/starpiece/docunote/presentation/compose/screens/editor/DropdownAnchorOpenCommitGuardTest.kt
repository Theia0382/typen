package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.presentation.compose.toolbar.LayoutTabTestTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 실 [EditorScreenHost] 호스트에서 LAYOUT 탭 용지 앵커 열기가 claim 을 보유한 여백 mm 필드를
 * 실 [com.starpiece.docunote.application.viewmodel.EditorViewModel] 까지 커밋하는지 확인하는
 * hosted 가드(T45) — [MarginFocusClaimIntegrationTest] 가 editor-like 최소 트리에서 재는 같은
 * 계약을 실 ViewModel 로 재확인한다.
 *
 * claim 획득은 활성 IME 세션을 비활성화한다(editor Spec §18.8 EDITABLE_FIELD_CLAIM) — 앵커
 * 열기의 blur commit 은 이미 비활성인 세션을 다시 활성화하지 않는다(소프트 Done 경로와
 * 동형). 메뉴가 닫힌 뒤에는 claim 해제로 재획득된 IME 기본 focus 소유자가 유일한 focus 보유
 * 노드여야 한다(중복 focus 부재).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class DropdownAnchorOpenCommitGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `T45 opening page size anchor while margin field holds claim commits to the real view model`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)

        composeTestRule.onNodeWithContentDescription("레이아웃").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("좌측").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("좌측").performScrollTo().performTextReplacement("10")
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR).performScrollTo().performClick()
        composeTestRule.waitForIdle()

        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val marginsAfterCommit =
            (editorViewModel.document.value.pages.first() as PermanentPage).pageSettings.margins
        assertWithMessage(
            "앵커 열기가 claim 보유 좌측 필드를 10mm(360,000 EMU)로 commit 하지 않았다 — 실제=" +
                "$marginsAfterCommit"
        )
            .that(marginsAfterCommit.left)
            .isEqualTo(360_000L)
        PageNavigationGuardHarness.assertSessionInactive(
            composeTestRule,
            "앵커 열기의 blur commit 이 이미 비활성인 세션을 재활성화했다"
        )

        composeTestRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "CUSTOM").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onAllNodes(isFocused()).assertCountEquals(1)
        val marginsAfterMenuClose =
            (editorViewModel.document.value.pages.first() as PermanentPage).pageSettings.margins
        assertWithMessage(
            "CUSTOM 항목 클릭(값 채널 침묵) 뒤 좌측 여백이 보존되지 않았다 — 실제=$marginsAfterMenuClose"
        )
            .that(marginsAfterMenuClose.left)
            .isEqualTo(360_000L)
    }
}
