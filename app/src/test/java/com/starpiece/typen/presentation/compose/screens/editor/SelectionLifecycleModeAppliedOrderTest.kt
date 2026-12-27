package com.starpiece.typen.presentation.compose.screens.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.presentation.input.InputMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [SelectionLifecycleEffects] 의 입력 모드 효과 — 정책의 모드 전환 처분(element 선택 해제)이 끝난 **뒤** 에 모드 반영 콜백이
 * 불린다. 붙여넣기 결과 선택은 이 콜백에서 적용되므로, 텍스트 입력 → 올가미 전환의 진입 해제가 같은 프레임에 만든 선택을 푸는
 * 일이 없다.
 *
 * 오라클은 실 정책과 실 효과 열이 남긴 호출 기록의 순서다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class SelectionLifecycleModeAppliedOrderTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `mode applied callback runs after the policy deselects on entering lasso`() {
        val calls = mutableListOf<String>()
        val policy = SelectionLifecyclePolicy(
            collapseTextSelection = { calls += "collapse" },
            deselectElements = { calls += "deselect" },
            clearLassoSelection = { calls += "clearLasso" },
            switchToTextInput = {},
            diagnostics = { "" },
            initialCompletedDrawings = 0L,
        )
        var mode: InputMode by mutableStateOf(InputMode.TextInput)
        composeRule.setContent {
            SelectionLifecycleEffects(
                policy = policy,
                selectedShapeId = null,
                selectedImageId = null,
                selectionCollapsed = true,
                elementMenuRequest = null,
                textMenuRequest = null,
                inputMode = mode,
                placementActive = false,
                onInputModeApplied = { calls += "applied:${it.displayNameForTest()}" },
            )
        }
        composeRule.waitForIdle()
        calls.clear()

        mode = InputMode.Lasso
        composeRule.waitForIdle()

        assertThat(calls).containsExactly("deselect", "collapse", "applied:Lasso").inOrder()
    }

    private fun InputMode.displayNameForTest(): String = when (this) {
        InputMode.TextInput -> "TextInput"
        InputMode.ShapeDrawing -> "ShapeDrawing"
        InputMode.Lasso -> "Lasso"
    }
}
