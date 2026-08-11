package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.handwriting.model.PenColors
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.presentation.input.InputMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [DrawTab] 펜 타입 Segmented 클릭 → [resolvePenConfigChange] 배선까지 이어지는 D13
 * (도구별 색 기억) 배선 레벨 가드 — 순수 함수 자체는 [PenTypeColorMemory] 계열 테스트가
 * 담당하고, 여기서는 UI 클릭이 그 함수를 거쳐 실제로 기억색을 복원하는지를 검증한다.
 *
 * 호출부([EditorScreen])의 `onPenConfigChanged` 배선을 그대로 재현한다: 콜백에서
 * [resolvePenConfigChange] 를 호출해 [penConfig]/[colorMemory] state 를 갱신한다
 * (선례 [InsertTabSliderCommitTest]).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h1280dp-land")
class DrawTabColorMemoryWiringTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    /**
     * PEN(검정) 상태에서 PRESSURE_PEN 으로 전환하면, 사전에 기억된 PRESSURE_PEN 의 색
     * (보라 — 팔레트 기본값과 상이한 독립 리터럴)으로 복원된 [PenConfig] 가 최종 적용된다.
     */
    @Test
    fun `penType segment click restores remembered color via resolvePenConfigChange wiring`() {
        var penConfig by mutableStateOf(PenConfig.default())
        var colorMemory by mutableStateOf(
            PenTypeColorMemory.default().remembering(PenType.PRESSURE_PEN, PenColors.PURPLE)
        )

        composeRule.setContent {
            DocunoteTheme {
                DrawTab(
                    currentInputMode = InputMode.HandwritingInput,
                    currentPenConfig = penConfig,
                    fingerAsPenEnabled = true,
                    onInputModeChanged = {},
                    onPenConfigChanged = { newConfig ->
                        val (resolvedConfig, updatedMemory) =
                            resolvePenConfigChange(penConfig, newConfig, colorMemory)
                        penConfig = resolvedConfig
                        colorMemory = updatedMemory
                    },
                    onFingerAsPenEnabledChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("압력 펜").performClick()
        composeRule.waitForIdle()

        assertThat(penConfig.penType).isEqualTo(PenType.PRESSURE_PEN)
        assertThat(penConfig.color).isEqualTo(PenColors.PURPLE)
    }
}
