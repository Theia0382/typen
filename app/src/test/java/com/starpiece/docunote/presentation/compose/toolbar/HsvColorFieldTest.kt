package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.handwriting.model.PenColors
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [HsvColorField]/[HexColorField] 커스텀 피커 계약 (Stage 4, UDQ-2=A) — P13 제스처당 1회
 * emit + HEX 파싱/에러.
 *
 * 계약 항목: SV 면 드래그 중 emit 0 · gesture 종료 시 1회 commit(`palettePicker-sv`) · Hue
 * 슬라이더 동일 의미론(`palettePicker-hue`) · HEX 유효 입력 1회 commit(`palettePicker-hex`) ·
 * HEX 무효 입력은 commit 없이 에러 표시만.
 *
 * # guard-first RED (Stage 4 Step1)
 *
 * [HsvColorField]/[HexColorField] 가 빈 스텁(아무 노드도 emit 하지 않음)인 시점에 본 스위트를
 * 실행하면 `onNodeWithTag(...)` 조회 전건이 노드 부재로 **단언 실패**(RED) 한다 — 컴파일은
 * 성공한다(스텁 시그니처가 이미 최종 계약과 동일하므로).
 *
 * @see HsvColorField
 * @see HexColorField
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h800dp-land")
class HsvColorFieldTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private fun setHsvField(
        color: Int = PenColors.BLACK,
        onColorChanged: (Int) -> Unit = {},
    ) {
        composeRule.setContent {
            DocunoteTheme {
                HsvColorField(
                    color = color,
                    onColorChanged = onColorChanged,
                    modifier = Modifier.width(208.dp),
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun setHexField(
        color: Int = PenColors.BLACK,
        onColorChanged: (Int) -> Unit = {},
    ) {
        composeRule.setContent {
            DocunoteTheme {
                HexColorField(
                    color = color,
                    onColorChanged = onColorChanged,
                    modifier = Modifier.width(208.dp),
                )
            }
        }
        composeRule.waitForIdle()
    }

    /**
     * SV 면은 드래그 중 로컬 갱신만 하고(emit 0), pointer-up(gesture 종료) 시점에 정확히
     * 1회 commit 한다 — Hue 슬라이더 `onValueChangeFinished` 와 동일 의미론의 수동 구현.
     */
    @Test
    fun `SV면 드래그 중 emit 0 pointer-up에서 1회 커밋`() {
        val emitted = mutableListOf<Int>()
        setHsvField(color = PenColors.RED) { emitted += it }

        composeRule.onNodeWithTag("palettePicker-sv").performTouchInput {
            down(topLeft)
            moveTo(center)
        }
        composeRule.waitForIdle()
        assertThat(emitted).isEmpty()

        composeRule.onNodeWithTag("palettePicker-sv").performTouchInput { up() }
        composeRule.waitForIdle()

        assertThat(emitted).hasSize(1)
    }

    /** Hue 슬라이더는 drag 중 emit 0, release 시점에 정확히 1회 commit 한다(P13). */
    @Test
    fun `Hue 슬라이더 드래그 중 emit 0 release에서 1회 커밋`() {
        val emitted = mutableListOf<Int>()
        setHsvField(color = PenColors.RED) { emitted += it }

        composeRule.onNodeWithTag("palettePicker-hue").performTouchInput {
            down(center)
            moveBy(Offset(width / 4f, 0f))
        }
        composeRule.waitForIdle()
        assertThat(emitted).isEmpty()

        composeRule.onNodeWithTag("palettePicker-hue").performTouchInput { up() }
        composeRule.waitForIdle()

        assertThat(emitted).hasSize(1)
    }

    /** 유효한 6자리 HEX 입력 후 IME done 은 파싱된 RGB 를 정확히 1회 commit 한다. */
    @Test
    fun `HEX 6자리 입력 후 done은 파싱된 RGB를 1회 커밋한다`() {
        val emitted = mutableListOf<Int>()
        setHexField(color = PenColors.BLACK) { emitted += it }

        composeRule.onNodeWithTag("palettePicker-hex").performTextClearance()
        composeRule.onNodeWithTag("palettePicker-hex").performTextInput("1976D2")
        composeRule.onNodeWithTag("palettePicker-hex").performImeAction()
        composeRule.waitForIdle()

        assertThat(emitted).containsExactly(0x001976D2)
    }

    /** 무효 HEX(길이 부족) 입력 후 done 은 commit 없이 에러 안내만 표시한다. */
    @Test
    fun `잘못된 HEX는 커밋 없이 에러만 표시한다`() {
        val emitted = mutableListOf<Int>()
        setHexField(color = PenColors.BLACK) { emitted += it }

        composeRule.onNodeWithTag("palettePicker-hex").performTextClearance()
        composeRule.onNodeWithTag("palettePicker-hex").performTextInput("12")
        composeRule.onNodeWithTag("palettePicker-hex").performImeAction()
        composeRule.waitForIdle()

        assertThat(emitted).isEmpty()
        composeRule.onNodeWithText("6자리 RRGGBB 형식이 아닙니다").assertExists()
    }
}
