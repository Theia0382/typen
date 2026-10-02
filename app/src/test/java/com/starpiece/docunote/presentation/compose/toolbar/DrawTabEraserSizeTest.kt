package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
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
 * [DrawTab] 지우개 크기 섹션 · 필압 반영 스위치 · 두께/크기 슬라이더의 반영 시점 — Robolectric 실 노드.
 *
 * 호스트는 [EditorScreen] 처럼 콜백으로 받은 설정을 상태에 되돌려 넣는다(슬라이더 표시가 반영 결과를 따른다).
 *
 * | ID | 시나리오 | oracle |
 * |----|---------|--------|
 * | G5-1 | 지우개(크기 15) 선택 | "크기" 라벨 · "60pt"(원 지름) · 슬라이더 노드 존재 |
 * | G5-2 | 지우개 선택 | "필압 반영" 스위치 꺼짐, 누르면 `eraserPressureEnabled = true` 전달 |
 * | G5-3 | 펜(2) · 지우개(15) 슬라이더 끌기 → 시스템 취소 | 전달 0회, 라벨이 끌기 전 값("2pt" · "60pt") |
 * | G5-4 | 펜 슬라이더를 오른쪽 끝 너머까지 끌고 손 뗌 | 마지막으로 전달된 두께 20(대조 — 횟수는 보지 않는다) |
 * | G5-5 | 펜 슬라이더 끌기 중 · 손 뗌 뒤 | 끄는 동안 전달 0회, 손 뗀 뒤 정확히 1회 |
 *
 * 기대값은 손으로 정한 리터럴이다(지우개 크기 15 → 반경 30pt → 지름 60pt).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h1280dp-land")
class DrawTabEraserSizeTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private val emitted = mutableListOf<PenConfig>()

    /** 슬라이더 실 노드 — SetProgress 액션 보유 노드는 DRAW 탭에서 유일하다. */
    private fun sliderNode() =
        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))

    private fun host(initial: PenConfig) {
        var config by mutableStateOf(initial)
        composeRule.setContent {
            DocunoteTheme {
                DrawTab(
                    currentInputMode = InputMode.TextInput,
                    currentPenConfig = config,
                    fingerAsPenEnabled = false,
                    onPenConfigChanged = {
                        emitted += it
                        config = it
                    },
                    onFingerAsPenEnabledChanged = {},
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeRule.waitForIdle()
    }

    private val eraser15 = PenConfig.default().withPenType(PenType.ERASER)

    @Test
    fun `G5-1 eraser shows a size label with the circle diameter and a slider`() {
        host(eraser15)

        composeRule.onNodeWithText("크기").performScrollTo()
        composeRule.onNodeWithText("60pt").performScrollTo()
        sliderNode().performScrollTo()
    }

    @Test
    fun `G5-2 eraser pressure switch starts off and turns pressure on`() {
        host(eraser15)

        composeRule.onNodeWithText("필압 반영").performScrollTo().assertIsOff().performClick()
        composeRule.waitForIdle()

        assertThat(emitted).isNotEmpty()
        assertThat(emitted.last().eraserPressureEnabled).isTrue()
        assertThat(emitted.last().penType).isEqualTo(PenType.ERASER)
    }

    @Test
    fun `G5-3 pen slider drag cancelled by the system applies nothing and keeps the pre-drag label`() {
        host(PenConfig.default())

        sliderNode().performScrollTo().performTouchInput {
            down(center)
            moveBy(Offset(width / 4f, 0f))
            moveBy(Offset(width / 4f, 0f))
            cancel()
        }
        composeRule.waitForIdle()

        assertThat(emitted).isEmpty()
        composeRule.onNodeWithText("2pt").assertExists()
    }

    @Test
    fun `G5-3 eraser slider drag cancelled by the system applies nothing and keeps the pre-drag label`() {
        host(eraser15)

        sliderNode().performScrollTo().performTouchInput {
            down(center)
            moveBy(Offset(width / 4f, 0f))
            moveBy(Offset(width / 4f, 0f))
            cancel()
        }
        composeRule.waitForIdle()

        assertThat(emitted).isEmpty()
        composeRule.onNodeWithText("60pt").assertExists()
    }

    @Test
    fun `G5-4 drag past the right end and release applies the maximum width last`() {
        host(PenConfig.default())

        sliderNode().performScrollTo().performTouchInput {
            down(center)
            moveTo(Offset(width * 1.5f, center.y))
            up()
        }
        composeRule.waitForIdle()

        assertThat(emitted).isNotEmpty()
        assertThat(emitted.last().baseWidth).isEqualTo(20f)
    }

    @Test
    fun `G5-5 pen width is applied once on release and not while dragging`() {
        host(PenConfig.default())

        sliderNode().performScrollTo().performTouchInput {
            down(center)
            moveBy(Offset(width / 4f, 0f))
            moveBy(Offset(width / 4f, 0f))
        }
        composeRule.waitForIdle()
        assertThat(emitted).isEmpty()

        sliderNode().performTouchInput { up() }
        composeRule.waitForIdle()
        assertThat(emitted).hasSize(1)
    }
}
