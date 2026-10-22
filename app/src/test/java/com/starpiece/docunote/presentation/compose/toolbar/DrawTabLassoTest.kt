package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.element.LassoKind
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.presentation.input.InputMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [DrawTab] 올가미 도구 — 다섯째 버튼 · 올가미 모드의 선택 표시 · 색 · 두께 대신 종류 필터.
 *
 * 호스트는 입력 모드 · 필터를 상태로 쥐고, 올가미 버튼은 모드를 올가미로, 필터 칸은 편집 화면과 같은 토글 함수
 * ([toggledLassoKinds])로 바꾼다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h1280dp-land")
class DrawTabLassoTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private var inputMode: InputMode by mutableStateOf(InputMode.TextInput)
    private var kinds: Set<LassoKind> by mutableStateOf(LassoKind.entries.toSet())
    private val penChanges = mutableListOf<PenConfig>()

    private fun host() {
        composeRule.setContent {
            DocunoteTheme {
                DrawTab(
                    currentInputMode = inputMode,
                    currentPenConfig = PenConfig.default(),
                    fingerAsPenEnabled = false,
                    onPenConfigChanged = { penChanges += it },
                    onFingerAsPenEnabledChanged = {},
                    onFocusClaimChanged = {},
                    lassoKinds = kinds,
                    onLassoToolSelected = { inputMode = InputMode.Lasso },
                    onLassoKindToggled = { kinds = toggledLassoKinds(kinds, it) },
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `the lasso button enters lasso mode and the pen buttons show unselected`() {
        host()
        composeRule.onNodeWithContentDescription("일반 펜").assertIsSelected()

        composeRule.onNodeWithContentDescription("올가미").performClick()
        composeRule.waitForIdle()

        assertThat(inputMode).isEqualTo(InputMode.Lasso)
        composeRule.onNodeWithContentDescription("올가미").assertIsSelected()
        composeRule.onNodeWithContentDescription("일반 펜").assertIsNotSelected()
    }

    @Test
    fun `in lasso mode the pen button of the current pen type still reports the pen choice`() {
        // 올가미 모드에서는 펜 버튼이 선택 표시가 아니므로, 지금 펜 종류와 같은 버튼을 눌러도 펜 선택이 나가야 올가미 모드를 떠날 수 있다.
        inputMode = InputMode.Lasso
        host()

        composeRule.onNodeWithContentDescription("일반 펜").performClick()
        composeRule.waitForIdle()

        assertThat(penChanges).containsExactly(PenConfig.default())
    }

    @Test
    fun `lasso mode shows the kind filter instead of color and width`() {
        inputMode = InputMode.Lasso
        host()

        composeRule.onNodeWithText("올가미로 고를 종류").assertExists()
        composeRule.onNodeWithText("색상").assertDoesNotExist()

        composeRule.onNodeWithText("도형").performClick()
        composeRule.waitForIdle()
        assertThat(kinds).containsExactly(LassoKind.HANDWRITING, LassoKind.IMAGE)
    }
}
