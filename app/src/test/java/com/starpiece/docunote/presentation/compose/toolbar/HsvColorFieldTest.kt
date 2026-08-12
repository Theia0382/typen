package com.starpiece.docunote.presentation.compose.toolbar

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import com.google.common.truth.Truth.assertWithMessage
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

    /** 커밋된 RGB 를 HSV 3성분으로 되읽는다 — 좌표→색 사상의 값 오라클. */
    private fun hsvOf(rgb: Int): FloatArray =
        FloatArray(3).also { AndroidColor.colorToHSV(rgb, it) }

    /**
     * SV 면은 드래그 중 로컬 갱신만 하고(emit 0), pointer-up(gesture 종료) 시점에 정확히
     * 1회 commit 한다 — Hue 슬라이더 `onValueChangeFinished` 와 동일 의미론의 수동 구현.
     *
     * 횟수만 단언하면 좌표→HSV 사상이 통째로 잘못돼도(항상 base 색 재emit, s/v 축 뒤바뀜)
     * GREEN 이다. 면의 정중앙에서 손을 떼므로 sat·value 는 각각 0.5 이고(가로=채도,
     * 세로 반전=명도), hue 는 조작 대상이 아니라 base(RED = 0°) 를 유지해야 한다.
     */
    @Test
    fun `SV면 드래그 중 emit 0 pointer-up에서 중앙 좌표를 1회 커밋`() {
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
        val hsv = hsvOf(emitted[0])
        assertWithMessage("hue 는 SV 면 조작 대상이 아니다 — base(RED=0°) 유지")
            .that(hsv[0]).isWithin(1.0f).of(0f)
        assertWithMessage("sat = 중앙 x / 폭").that(hsv[1]).isWithin(0.03f).of(0.5f)
        assertWithMessage("value = 1 − 중앙 y / 높이").that(hsv[2]).isWithin(0.03f).of(0.5f)
    }

    /**
     * Hue 슬라이더는 drag 중 emit 0, release 시점에 정확히 1회 commit 한다(P13).
     *
     * 값 축도 함께 본다 — 중앙(≈180°)에서 오른쪽으로 이동했으므로 hue 는 base(RED=0°)에서
     * 실제로 이동해 180° 를 넘어야 하고, sat·value 는 조작 대상이 아니라 base(1.0/0.8) 를
     * 유지해야 한다.
     */
    @Test
    fun `Hue 슬라이더 드래그 중 emit 0 release에서 1회 커밋`() {
        val emitted = mutableListOf<Int>()
        val baseHsv = hsvOf(PenColors.RED and 0x00FFFFFF)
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
        val hsv = hsvOf(emitted[0])
        assertWithMessage("hue 가 중앙(180°) 우측으로 이동했다").that(hsv[0]).isGreaterThan(180f)
        assertWithMessage("sat 는 Hue 조작 대상이 아니다").that(hsv[1]).isWithin(0.03f).of(baseHsv[1])
        assertWithMessage("value 는 Hue 조작 대상이 아니다").that(hsv[2]).isWithin(0.03f).of(baseHsv[2])
    }

    /**
     * 팝업이 열려 있는 동안(재오픈 없이) SV 면 드래그로 채도를 0(무채색)까지 내렸다가 다시
     * 올려도 hue 는 base 를 유지해야 한다(사용자 명세 — 재오픈 시 hue 초기화는 별개로 수용,
     * 열려 있는 중의 점프는 수용 불가).
     *
     * `color` prop 은 실 호출부([ColorPalettePopup] 의 `pickerRgb`)와 동일하게, 이 컴포저블
     * 자신의 [onColorChanged] 로 되먹임되는 로컬 state 로 배선한다 — 고정 `color` 로는 두
     * 번째 제스처가 첫 번째 커밋 결과를 전혀 보지 못해 회귀를 재현할 수 없다.
     *
     * `android.graphics.Color.colorToHSV` 는 무채색(sat=0)에 대해 임의 hue(실측 0 = RED)를
     * 반환한다 — 이 값을 그대로 다음 base 로 삼으면 채도를 회복한 두 번째 커밋의 hue 가
     * BLUE(≈210°)에서 RED(0°) 로 점프한다.
     */
    @Test
    fun `SV면에서 채도를 0으로 내렸다 올려도 hue가 유지된다`() {
        var liveColor by mutableStateOf(PenColors.BLUE and 0x00FFFFFF)
        val baseHue = hsvOf(PenColors.BLUE and 0x00FFFFFF)[0]

        composeRule.setContent {
            DocunoteTheme {
                HsvColorField(
                    color = liveColor,
                    onColorChanged = { liveColor = it },
                    modifier = Modifier.width(208.dp),
                )
            }
        }
        composeRule.waitForIdle()

        // 좌측 끝(x=0)으로 드래그해 sat=0(무채색)을 커밋한다.
        composeRule.onNodeWithTag("palettePicker-sv").performTouchInput {
            down(center)
            moveTo(Offset(0f, center.y))
            up()
        }
        composeRule.waitForIdle()
        val afterAchromatic = hsvOf(liveColor)
        assertWithMessage("sat 0 커밋 직후에도 sat 값 자체는 0 이어야 한다(정상 반영)")
            .that(afterAchromatic[1]).isWithin(0.03f).of(0f)

        // 우측으로 드래그해 채도를 회복한다 — hue 가 base(BLUE) 를 유지해야 한다.
        composeRule.onNodeWithTag("palettePicker-sv").performTouchInput {
            down(Offset(0f, center.y))
            moveTo(Offset(width * 0.9f, center.y))
            up()
        }
        composeRule.waitForIdle()
        val afterRecover = hsvOf(liveColor)
        assertWithMessage(
            "채도를 회복한 뒤 hue 가 base(BLUE≈$baseHue°)에서 벗어났다 — 무채색 경유로 hue 상태가 소실됐다"
        ).that(afterRecover[0]).isWithin(10f).of(baseHue)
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
