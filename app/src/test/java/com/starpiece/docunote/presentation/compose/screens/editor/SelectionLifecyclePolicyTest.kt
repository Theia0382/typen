package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.presentation.input.InputMode
import org.junit.Test

/**
 * [SelectionLifecyclePolicy] 트리거 표 가드 — 트리거마다 텍스트 선택 접기 · element 선택 해제 · 텍스트 입력 복귀 중 무엇을
 * 부르는지 기록 대역으로 잰다. 기대값은 UI 조립 Spec §12.4 표에서 수기로 옮겼다.
 *
 * | 트리거 | 조건 | 접기 | 해제 | 복귀 |
 * |---|---|---|---|---|
 * | 도형 완결 | 횟수 증가 · 도형 그리기 모드 | — | — | ● |
 * | 도형 완결 | 횟수 증가 · 다른 모드 / 같은 횟수 | — | — | — |
 * | element 선택 | 도형 또는 이미지 id 있음 | ● | — | — |
 * | element 선택 | 둘 다 없음 | — | — | — |
 * | 텍스트 선택 | 비-collapsed | — | ● | — |
 * | 텍스트 선택 | collapsed | — | — | — |
 * | element 메뉴 | 열림 / 닫힘 | ● / — | — | — |
 * | 입력 모드 | 텍스트 입력이 아닌 모드(도형 그리기) | ● | ● | — |
 * | 입력 모드 | 텍스트 입력 | ● | — | — |
 * | 배치 모드 | 진입 · 도형 그리기 모드 | ● | ● | ● |
 * | 배치 모드 | 진입 · 텍스트 입력 | ● | ● | — |
 * | 배치 모드 | 종료 | — | — | — |
 * | 툴바 탭 | — | ● | — | — |
 */
class SelectionLifecyclePolicyTest {

    private val calls = mutableListOf<String>()

    private fun policy(initialCompletedDrawings: Long = 0L) = SelectionLifecyclePolicy(
        collapseTextSelection = { calls += "collapse" },
        deselectElements = { calls += "deselect" },
        clearLassoSelection = { calls += "clearLasso" },
        switchToTextInput = { calls += "switchToText" },
        diagnostics = { "" },
        initialCompletedDrawings = initialCompletedDrawings,
    )

    private val shapeDrawing = InputMode.ShapeDrawing

    @Test
    fun `도형 완결은 횟수가 늘고 도형 그리기 모드일 때만 텍스트 입력으로 돌린다`() {
        val target = policy(initialCompletedDrawings = 2L)

        target.onCompletedDrawings(2L, shapeDrawing)
        target.onCompletedDrawings(3L, InputMode.TextInput)
        assertThat(calls).isEmpty()

        target.onCompletedDrawings(4L, shapeDrawing)
        assertThat(calls).containsExactly("switchToText")
    }

    @Test
    fun `element 선택이 성립하면 텍스트 선택을 접는다`() {
        val target = policy()

        target.onElementSelection(selectedShapeId = null, selectedImageId = null)
        assertThat(calls).isEmpty()

        target.onElementSelection(selectedShapeId = ElementId("s1"), selectedImageId = null)
        target.onElementSelection(selectedShapeId = null, selectedImageId = ElementId("i1"))
        assertThat(calls).containsExactly("collapse", "collapse")
    }

    @Test
    fun `비-collapsed 텍스트 선택이 서면 element 선택을 해제한다`() {
        val target = policy()

        target.onTextSelectionCollapsed(collapsed = true)
        assertThat(calls).isEmpty()

        target.onTextSelectionCollapsed(collapsed = false)
        assertThat(calls).containsExactly("deselect")
    }

    @Test
    fun `element 메뉴가 열리면 텍스트 선택을 접는다`() {
        val target = policy()

        target.onContextMenus(elementMenuOpen = false)
        assertThat(calls).isEmpty()

        target.onContextMenus(elementMenuOpen = true)
        assertThat(calls).containsExactly("collapse")
    }

    @Test
    fun `입력 모드 전환은 해제 대상 모드면 element 선택을 풀고 언제나 텍스트 선택을 접는다`() {
        val target = policy()

        target.onInputMode(shapeDrawing)
        assertThat(calls).containsExactly("deselect", "collapse").inOrder()

        calls.clear()
        target.onInputMode(InputMode.TextInput)
        assertThat(calls).containsExactly("collapse")
    }

    @Test
    fun `올가미 모드 진입은 단일 선택만 풀고 떠날 때는 묶음 선택과 단일 선택을 함께 푼다`() {
        val target = policy()
        target.onInputMode(InputMode.TextInput)
        calls.clear()

        target.onInputMode(InputMode.Lasso)
        assertThat(calls).containsExactly("deselect", "collapse").inOrder()

        calls.clear()
        target.onInputMode(InputMode.TextInput)
        assertThat(calls).containsExactly("clearLasso", "deselect", "collapse").inOrder()
    }

    @Test
    fun `올가미 모드가 아닌 모드 사이 전환은 묶음 선택을 건드리지 않는다`() {
        val target = policy()

        target.onInputMode(InputMode.TextInput)
        target.onInputMode(shapeDrawing)
        target.onInputMode(InputMode.TextInput)

        assertThat(calls).doesNotContain("clearLasso")
    }

    @Test
    fun `배치 모드 진입은 해제 · 접기 · 텍스트 입력 복귀를 하고 종료는 무동작이다`() {
        val target = policy()

        target.onPlacementActive(active = true, currentMode = shapeDrawing)
        assertThat(calls).containsExactly("deselect", "collapse", "switchToText").inOrder()

        calls.clear()
        target.onPlacementActive(active = true, currentMode = InputMode.TextInput)
        assertThat(calls).containsExactly("deselect", "collapse").inOrder()

        calls.clear()
        target.onPlacementActive(active = false, currentMode = shapeDrawing)
        assertThat(calls).isEmpty()
    }

    @Test
    fun `툴바 탭 전환은 텍스트 선택을 접는다`() {
        val target = policy()

        target.onToolbarTabSelected()

        assertThat(calls).containsExactly("collapse")
    }
}
