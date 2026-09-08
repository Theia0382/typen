package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.presentation.compose.screens.layers.SelectionLayerTestTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T-P8 — 텍스트 selection 하이라이트가 InputMode 전환(P17-②)으로 실제 소거되는지 실
 * [EditorScreenHost] 호스팅으로 확인한다("탭 전환(사전) → long-press 하이라이트 재현 → 도형
 * 타입 선택 → 하이라이트 소거"). 탭 전환을 하이라이트 성립보다 앞에 두는 것은 D14(툴바 탭
 * 전환 자체가 selection 을 collapse) 때문이다 — 성립 뒤에 탭을 클릭하면 이 가드가 재는
 * 것이 P17-② 인지 D14 인지 구분되지 않는다.
 *
 * # 대체 — long-press 제스처 · 텍스트 context menu 표출은 범위 밖
 *
 * 1. long-press 포인터 타이밍이 실제로 `SelectWordAt` 을 dispatch 하는 경로는
 *    [com.starpiece.docunote.presentation.compose.screens.layers.TextLongPressExecuteGuardTest]/
 *    [com.starpiece.docunote.presentation.compose.screens.layers.SelectWordAtDispatchTest] 가
 *    이미 검증했다. 본 가드는 그 결과 상태(비-collapsed selection)를
 *    `EditorCommand.ExtendSelection(Direction(Right, Character))` 5 회 직접 dispatch 로 재현해
 *    setup 하고(`MoveGranularity.Word` 는 방향키 경로에서 아직 미지원 — `resolveRightDirectionalCursor`
 *    KDoc "향후 보강 영역", Character 단위 반복은 실제 Shift+→ 키보드 경로와 동일 production
 *    경로다), **성립한 하이라이트가 InputMode 전환으로 실제로 사라지는지**(EditorScreen 결선,
 *    P17-②)에 집중한다.
 * 2. `ExtendSelection` 은 [com.starpiece.docunote.domain.editor.ExecutionOutcome.Success] 로
 *    귀결되며, 신호는 selection 파생이므로 `ExtendSelection` 으로도
 *    `TextContextMenuRequest.Selection` 이 선다 — 파생 규칙 자체는
 *    [com.starpiece.docunote.application.viewmodel.text.TextContextMenuControllerTest] /
 *    [com.starpiece.docunote.application.viewmodel.EditorViewModelTextSelectionTest] 가, 메뉴
 *    종단은 [TextContextMenuEndToEndGuardTest] 가 실 [EditorScreenHost] +
 *    `LocalTextClipboardHost` fake 호스팅으로 봉인한다. 본 가드의 성립은
 *    [SelectionLayerTestTags.SELECTION_CANVAS] 노드 존재로 확인하고(:77), 소거는 실
 *    `EditorViewModel` 의 `selection.isCollapsed` 로 잰다.
 *
 * @see PageNavigationGuardHarness
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class TextSelectionHighlightLifecycleGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `selection highlight disappears when input mode leaves TextInput`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        // 탭 전환 — InsertTab 진입을 selection 성립보다 앞에 둔다(D14 로 이 클릭 자체가
        //   collapse 를 유발하므로, 이 뒤에서 재는 것을 P17-② 단독 효과로 만든다).
        composeTestRule.onNodeWithContentDescription("삽입").performClick()
        composeTestRule.waitForIdle()

        // long-press 가 이미 만들었을 상태 재현 — 단어("page1", 5자) selection 성립(비-collapsed).
        repeat(5) {
            editorViewModel.dispatch(
                EditorCommand.ExtendSelection(CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character))
            )
        }
        composeTestRule.waitForIdle()

        assertWithMessage("사전조건 — 단어 selection 이 성립해야 한다(비-collapsed)")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()
        composeTestRule.onNodeWithTag(SelectionLayerTestTags.SELECTION_CANVAS).assertExists()

        // 도형 타입 선택 — 같은(INSERT) 탭 안에서의 InputMode.ShapeDrawing 진입(P17-②).
        composeTestRule.onNodeWithText("직선").performClick()
        composeTestRule.waitForIdle()

        assertWithMessage("InputMode 가 ShapeDrawing 으로 전환된 후 selection 이 collapse 되어야 한다(P17-②)")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
    }
}
