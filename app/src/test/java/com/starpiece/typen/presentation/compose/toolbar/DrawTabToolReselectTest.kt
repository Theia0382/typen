package com.starpiece.typen.presentation.compose.toolbar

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
import com.starpiece.typen.document.model.domain.stroke.HighlighterColors
import com.starpiece.typen.document.PenType
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.core.ui.theme.TypenTheme
import com.starpiece.typen.domain.handwriting.model.PenColors
import com.starpiece.typen.domain.handwriting.model.PenConfig
import com.starpiece.typen.presentation.input.InputMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.Pt

/**
 * [DrawTab] 이미 고른 도구 버튼을 다시 누를 때 — 두께(지우개는 크기 값)가 그대로 남는다.
 *
 * 호스트는 편집 화면의 결선을 그대로 재현한다: 콜백에서 [resolvePenConfigChange] 로 설정과 도구별 기억을 함께 갱신한다.
 * 다시 누르기도 펜 설정 변경 콜백은 올라온다(편집 화면이 그 경로로 이미지 배치 모드를 끝낸다).
 *
 * | ID | 시나리오 | oracle |
 * |----|---------|--------|
 * | G7-1 | 펜 8pt 에서 펜 버튼 다시 누름 | 두께 8 · 기억 8 · 콜백 1회 |
 * | G7-2 | 지우개 크기 5 에서 지우개 버튼 다시 누름 | 크기 5 · 기억 5 · 콜백 1회 |
 * | G7-3 (대조) | 펜 8pt 에서 형광펜 버튼 누름 | 형광펜 기억 두께 10 (도구 전환은 그대로) |
 * | G7-4 | 압력 펜(파랑 · 6pt) 에서 압력 펜 버튼 다시 누름 | 설정 전체 그대로(파랑 · 6) · 기억 6 · 콜백 1회 |
 * | G7-5 | 형광펜(초록 · 14pt) 에서 형광펜 버튼 다시 누름 | 설정 전체 그대로(초록 · 14) · 기억 14 · 콜백 1회 |
 *
 * 도구 버튼 넷은 각자 클릭을 결선하므로 다시 누르기를 버튼마다 잰다(G7-1 · G7-4 · G7-5 · G7-2).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h1280dp-land")
class DrawTabToolReselectTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private var penConfig by mutableStateOf(PenConfig.default())
    private var memory by mutableStateOf(PenToolMemory.default())
    private var callbackCount = 0

    /** [initial] 을 같은 도구 안 변경으로 한 번 통과시켜 설정 · 기억을 맞춘 뒤 DRAW 탭을 띄운다. */
    private fun host(initial: PenConfig) {
        val (startConfig, startMemory) = resolvePenConfigChange(penConfig.withPenType(initial.penType), initial, memory)
        penConfig = startConfig
        memory = startMemory
        composeRule.setContent {
            TypenTheme {
                DrawTab(
                    currentInputMode = InputMode.TextInput,
                    currentPenConfig = penConfig,
                    fingerAsPenEnabled = false,
                    onPenConfigChanged = { newConfig ->
                        callbackCount++
                        val (resolved, updated) = resolvePenConfigChange(penConfig, newConfig, memory)
                        penConfig = resolved
                        memory = updated
                    },
                    onFingerAsPenEnabledChanged = {},
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `G7-1 reselecting the pen keeps its width`() {
        host(PenConfig.default().withWidth(Pt(8f)))

        composeRule.onNodeWithContentDescription("일반 펜").performClick()
        composeRule.waitForIdle()

        assertThat(penConfig.penType).isEqualTo(PenType.PEN)
        assertThat(penConfig.baseWidth).isEqualTo(Pt(8f))
        assertThat(memory.widthFor(PenType.PEN)).isEqualTo(Pt(8f))
        assertThat(callbackCount).isEqualTo(1)
    }

    @Test
    fun `G7-2 reselecting the eraser keeps its size`() {
        host(PenConfig.eraser().withWidth(Pt(5f)))

        composeRule.onNodeWithContentDescription("지우개").performClick()
        composeRule.waitForIdle()

        assertThat(penConfig.penType).isEqualTo(PenType.ERASER)
        assertThat(penConfig.baseWidth).isEqualTo(Pt(5f))
        assertThat(memory.widthFor(PenType.ERASER)).isEqualTo(Pt(5f))
        assertThat(callbackCount).isEqualTo(1)
    }

    @Test
    fun `G7-3 switching to another tool still restores that tool's remembered width`() {
        host(PenConfig.default().withWidth(Pt(8f)))

        composeRule.onNodeWithContentDescription("형광펜").performClick()
        composeRule.waitForIdle()

        assertThat(penConfig.penType).isEqualTo(PenType.HIGHLIGHTER)
        assertThat(penConfig.baseWidth).isEqualTo(Pt(10f))
        assertThat(memory.widthFor(PenType.PEN)).isEqualTo(Pt(8f))
    }

    @Test
    fun `G7-4 reselecting the pressure pen keeps its whole config`() {
        val start = PenConfig.pressurePen(PenColors.BLUE).withWidth(Pt(6f))
        host(start)

        composeRule.onNodeWithContentDescription("압력 펜").performClick()
        composeRule.waitForIdle()

        assertThat(penConfig).isEqualTo(start)
        assertThat(penConfig.color).isEqualTo(PenColors.BLUE)
        assertThat(penConfig.baseWidth).isEqualTo(Pt(6f))
        assertThat(memory.widthFor(PenType.PRESSURE_PEN)).isEqualTo(Pt(6f))
        assertThat(callbackCount).isEqualTo(1)
    }

    @Test
    fun `G7-5 reselecting the highlighter keeps its whole config`() {
        val start = PenConfig.highlighter(HighlighterColors.GREEN).withWidth(Pt(14f))
        host(start)

        composeRule.onNodeWithContentDescription("형광펜").performClick()
        composeRule.waitForIdle()

        assertThat(penConfig).isEqualTo(start)
        assertThat(penConfig.color).isEqualTo(HighlighterColors.GREEN)
        assertThat(penConfig.baseWidth).isEqualTo(Pt(14f))
        assertThat(memory.widthFor(PenType.HIGHLIGHTER)).isEqualTo(Pt(14f))
        assertThat(callbackCount).isEqualTo(1)
    }
}
