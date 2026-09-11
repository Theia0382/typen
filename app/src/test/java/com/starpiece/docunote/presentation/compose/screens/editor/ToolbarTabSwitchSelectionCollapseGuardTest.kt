package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.presentation.compose.screens.components.TextContextMenuTestTags
import com.starpiece.docunote.presentation.compose.screens.layers.SelectionLayerTestTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * D14 — 툴바 탭 전환이 활성 텍스트 selection 을 실제로 소거하는지, 실
 * [PageNavigationGuardHarness] 호스팅 + 실 [EditorViewModel] 오라클로 확인한다.
 *
 * ## G2 — 4탭 순회(왕복 포함)
 *
 * 탭 전환은 어느 탭 사이든(D14 "전 탭·방향 불문") 소거 트리거이므로, 두 탭만 재면 네
 * `Tab(onClick)` 중 일부만 결선하는 부분 결선이 통과할 수 있다 — 홈에서 출발해 그리기 →
 * 삽입 → 레이아웃 → 홈으로 순회해 4 개 전환 전부를 확인한다("왕복 포함" — 마지막 전환이
 * 출발 지점으로 되돌아온다).
 *
 * 전환마다 [EditorCommand.ExtendSelection] 5 회로 선택을 재성립하고, **탭 클릭 직전** 에
 * 사전조건([SelectionLayerTestTags.SELECTION_CANVAS] · [TextContextMenuTestTags.COPY_ITEM]
 * 존재 + `isCollapsed` false)을 단언한다 — 사후 부재 단독 단언은 선택이 애초에 성립하지
 * 않은 경우(선택 실패·하네스 호스팅 차이·selection 파생 미반영)에도 통과하는 공허 오라클이라
 * 배제한다.
 *
 * ## G2-b — 재탭은 전환이 아니다
 *
 * 같은 탭을 다시 클릭하는 것은 인덱스 전이가 아니므로 소거 트리거가 아니다 — HOME 위에서
 * 선택을 세운 뒤 "홈" 을 재클릭해도 선택이 유지돼야 한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class ToolbarTabSwitchSelectionCollapseGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /**
     * cursor 를 문단 시작으로 되돌린 뒤(재호출 안전성 — 직전 collapse 가 cursor 를 선택
     * 시작(문단 시작)에 두므로 되돌림은 멱등이지만, 확장 기점을 명시해 하니스가 착지 규칙에
     * 의존하지 않게 한다) "page1"(5자) 전체를 문자 단위로 확장한다 — 실제 Home + Shift+→
     * 반복과 동형.
     */
    private fun establishSelection(editorViewModel: EditorViewModel) {
        editorViewModel.dispatch(
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.ParagraphStart, MoveGranularity.Character))
        )
        repeat(5) {
            editorViewModel.dispatch(
                EditorCommand.ExtendSelection(CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character))
            )
        }
    }

    private fun assertSelectionEstablished(editorViewModel: EditorViewModel, label: String) {
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건($label) — 단어 selection 이 성립해야 한다(비-collapsed)")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()
        composeTestRule.onNodeWithTag(SelectionLayerTestTags.SELECTION_CANVAS).assertExists()
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertExists()
    }

    @Test
    fun `tab switch collapses active text selection across all four tabs`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val firstParagraphId = (editorViewModel.document.value.pages.first() as PermanentPage).flow.paragraphs.first().id

        val circuit = listOf("그리기", "삽입", "레이아웃", "홈")
        for (tabLabel in circuit) {
            establishSelection(editorViewModel)
            assertSelectionEstablished(editorViewModel, tabLabel)

            composeTestRule.onNodeWithContentDescription(tabLabel).performClick()
            composeTestRule.waitForIdle()

            assertWithMessage("\"$tabLabel\" 전환 후 selection 이 collapse 되어야 한다(editor Spec §24.5 툴바 탭 전환 행)")
                .that(editorViewModel.selection.value.isCollapsed).isTrue()
            assertWithMessage("\"$tabLabel\" 전환 후 cursor 가 선택의 Document 순서 시작점(문단 시작)에 착지해야 한다")
                .that(editorViewModel.cursor.value).isEqualTo(Cursor(firstParagraphId, 0))
            composeTestRule.onNodeWithTag(SelectionLayerTestTags.SELECTION_CANVAS).assertDoesNotExist()
            composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertDoesNotExist()
        }
    }

    @Test
    fun `re-tapping the same tab does not collapse active text selection`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        establishSelection(editorViewModel)
        assertSelectionEstablished(editorViewModel, "홈 재탭")

        composeTestRule.onNodeWithContentDescription("홈").performClick()
        composeTestRule.waitForIdle()

        assertWithMessage("같은 탭 재클릭은 전이가 아니므로 selection 이 유지돼야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()
    }
}
