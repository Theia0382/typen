package com.starpiece.docunote.presentation.compose.toolbar

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Color as AndroidColor
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextRange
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
 * [HsvColorField]/[HexColorField] 커스텀 피커 계약 — 제스처당 1회 emit + HEX 파싱/에러.
 *
 * 계약 항목: SV 면 드래그 중 emit 0 · gesture 종료 시 1회 commit(`palettePicker-sv`) · Hue
 * 슬라이더 동일 의미론(`palettePicker-hue`) · 시스템 터치 취소로 끝난 SV 면 · Hue 끌기는 commit 0 에
 * 끌기 전 값(SV 면 thumb 위치 · Hue 표시값)으로 복귀하고 SV 면은 이어진 tap 을 새 제스처로 1회 commit ·
 * HEX 유효 입력 1회 commit(`palettePicker-hex`) ·
 * HEX 무효 입력은 commit 없이 에러 표시만 · HEX 칸 라벨 위 여백·높이의 참조 외곽선 필드 동등
 * (글꼴 배율 1배·2배).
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
     * SV 면을 끄는 도중 시스템이 터치를 취소하면 그 색을 적용하지 않고, 미리보기(thumb)는 끌기 전 위치로
     * 돌아온다. 이어서 같은 면을 tap 하면 그 tap 위치의 색으로 정확히 1회 적용된다 — 취소가 제스처를 끝내므로
     * 다음 tap 의 down 이 새 제스처로 들어온다.
     *
     * 끌기 전 thumb 중심은 base 색 RED(0xCC0000 = HSV 0° · 1.0 · 0.8)의 위치다: 면 기준 x = 폭 208 dp × 채도 1.0,
     * y = 높이 160 dp × (1 − 명도 0.8) = 32 dp.
     */
    @Test
    fun `SV면 드래그 중 시스템 취소면 적용하지 않고 thumb 은 끌기 전으로, 이어진 tap 은 그 위치 색으로 1회 적용`() {
        val emitted = mutableListOf<Int>()
        setHsvField(color = PenColors.RED) { emitted += it }

        composeRule.onNodeWithTag("palettePicker-sv").performTouchInput {
            down(topLeft)
            moveTo(center)
        }
        composeRule.waitForIdle()
        // 취소 전 — 미리보기 thumb 이 면 중앙으로 옮겨져 있다.
        val field = svFieldBounds()
        assertThatThumbCenter(expectedX = field.width / 2f, expectedY = field.height / 2f)

        composeRule.onNodeWithTag("palettePicker-sv").performTouchInput { cancel() }
        composeRule.waitForIdle()

        assertThat(emitted).isEmpty()
        val density = composeRule.density
        assertThatThumbCenter(
            expectedX = with(density) { 208.dp.toPx() },
            expectedY = with(density) { 32.dp.toPx() }
        )

        // 이어진 tap — 면의 (폭 1/4, 높이 3/4) 지점: 채도 0.25 · 명도 0.25, hue 는 base(0°) 유지.
        composeRule.onNodeWithTag("palettePicker-sv").performTouchInput {
            click(Offset(width * 0.25f, height * 0.75f))
        }
        composeRule.waitForIdle()

        assertThat(emitted).hasSize(1)
        val hsv = hsvOf(emitted[0])
        assertWithMessage("hue 는 base(RED=0°) 유지").that(hsv[0]).isWithin(1.0f).of(0f)
        assertWithMessage("sat = tap x / 폭").that(hsv[1]).isWithin(0.03f).of(0.25f)
        assertWithMessage("value = 1 − tap y / 높이").that(hsv[2]).isWithin(0.03f).of(0.25f)
    }

    /** SV 면 노드의 루트 기준 사각형(px). */
    private fun svFieldBounds() =
        composeRule.onNodeWithTag("palettePicker-sv").fetchSemanticsNode().boundsInRoot

    /** thumb 중심을 SV 면 좌상단 기준 px 로 단언한다(±1 px). */
    private fun assertThatThumbCenter(expectedX: Float, expectedY: Float) {
        val field = svFieldBounds()
        val thumb = composeRule.onNodeWithTag("palettePicker-sv-thumb", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertWithMessage("thumb 중심 x").that(thumb.center.x - field.left).isWithin(1f).of(expectedX)
        assertWithMessage("thumb 중심 y").that(thumb.center.y - field.top).isWithin(1f).of(expectedY)
    }

    /**
     * Hue 슬라이더는 drag 중 emit 0, release 시점에 정확히 1회 commit 한다.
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
     * Hue 슬라이더를 끄는 도중 시스템이 터치를 취소하면 커밋하지 않고, 슬라이더 표시값은 끌기 전 hue(base
     * RED = 0°)로 돌아온다. Material 슬라이더는 취소에서도 `onValueChangeFinished` 를 부르므로, 커밋 여부는
     * 슬라이더 바깥의 취소 관찰로 가른다.
     */
    @Test
    fun `Hue 슬라이더 드래그 중 시스템 취소면 커밋 0 · 표시값은 끌기 전 0도`() {
        val emitted = mutableListOf<Int>()
        setHsvField(color = PenColors.RED) { emitted += it }

        composeRule.onNodeWithTag("palettePicker-hue").performTouchInput {
            down(center)
            moveBy(Offset(width / 4f, 0f))
        }
        composeRule.waitForIdle()
        // 취소 전 — 표시값이 끈 위치(중앙 오른쪽, 180° 초과)로 옮겨져 있다.
        assertThat(hueProgress()).isGreaterThan(180f)

        composeRule.onNodeWithTag("palettePicker-hue").performTouchInput { cancel() }
        composeRule.waitForIdle()

        assertThat(emitted).isEmpty()
        assertThat(hueProgress()).isWithin(0.5f).of(0f)
    }

    /** hue 슬라이더의 현재 표시값(진행 semantics). */
    private fun hueProgress(): Float =
        composeRule.onNodeWithTag("palettePicker-hue").fetchSemanticsNode()
            .config[SemanticsProperties.ProgressBarRangeInfo].current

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

    /**
     * 무채색(sat=0·value=0, BLACK) 상태에서 Hue 슬라이더를 조작해도 hue 가 반영·유지돼야
     * 한다(사용자 명세). Hue 슬라이더 커밋이 emit 하는 RGB 는 value=0 이라 hue 를 표현할 수
     * 없다(무채색은 hue 정보 자체를 인코딩하지 못한다) — RGB 왕복 역산만으로 hue 상태를
     * 갱신하면 방금 고른 hue 가 다음 recomposition 에서 소실되고 슬라이더가 이전 위치로
     * 되돌아간다(사용자 입력이 먹힌다).
     *
     * 관찰 오라클: 무채색에서는 emit RGB 자체가 항상 검정이라 hue 선택을 직접 읽을 수 없다
     * — Hue 를 고른 뒤 SV 면에서 채도·명도를 올리는 두 번째 커밋을 수행해, 그 결과 색의
     * hue 가 슬라이더에서 고른 값을 반영하는지로 판정한다.
     */
    @Test
    fun `무채색 상태에서 Hue 슬라이더 조작이 hue를 반영하고 유지한다`() {
        var liveColor by mutableStateOf(PenColors.BLACK and 0x00FFFFFF)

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

        // 무채색 상태에서 Hue 슬라이더를 중앙(180°)에서 우측으로 더 드래그한다 —
        // 목표 hue ≈ 180° + 0.2×360° = 252°. Slider 는 커스텀 SvField 와 달리 자체
        // 터치 타깃 처리를 하므로, 검증된 다른 Hue 테스트와 동일하게 `down(center)` 기준
        // 드래그를 쓴다(`down(topLeft)` 는 Slider 트랙 판정에서 값이 반영되지 않는다).
        composeRule.onNodeWithTag("palettePicker-hue").performTouchInput {
            down(center)
            moveBy(Offset(width * 0.2f, 0f))
            up()
        }
        composeRule.waitForIdle()

        assertWithMessage(
            "value=0 커밋은 RGB 를 항상 검정으로 만든다(정상 — hue 는 무채색 RGB 에 인코딩되지 않는다)"
        ).that(liveColor and 0x00FFFFFF).isEqualTo(0)

        // SV 면에서 채도·명도를 모두 올려 방금 고른 hue 가 살아있는지 드러낸다.
        composeRule.onNodeWithTag("palettePicker-sv").performTouchInput {
            down(topLeft)
            moveTo(Offset(width * 0.9f, height * 0.1f))
            up()
        }
        composeRule.waitForIdle()

        // 허용폭 30°는 Slider 드래그 좌표→값 사상의 근사 오차를 흡수하기 위함이다 — 결함
        // 재현 시 관측값은 정확히 0°(RED, 초기 무채색의 역산 hue)였으므로, 목표(≈252°)
        // 부근 30° 이내라는 조건만으로도 "hue 가 반영·유지됐는지"와 "무채색으로 되돌아갔는지"
        // 를 명확히 가른다(오라클이 우연히 통과할 폭이 아니다 — 0° 는 이 폭 밖이다).
        val finalHsv = hsvOf(liveColor)
        assertWithMessage(
            "무채색 상태에서 고른 Hue(≈252°)가 유지되지 않았다 — 최종 hue=${finalHsv[0]}"
        ).that(finalHsv[0]).isWithin(30f).of(252f)
    }

    /**
     * hue 상태의 수명은 **팝업 세션**이다 — 팝업을 닫으면 이 컴포저블이 컴포지션에서 이탈하고,
     * 다시 열면 key 없는 `remember` 가 현재 `color` 기준으로 재초기화된다(사용자 명세 3항 —
     * 재오픈 시 hue 초기화 수용).
     *
     * 이 축을 고정해 두는 이유는 "열려 있는 동안 점프 금지"(위 두 테스트)와 짝을 이루기
     * 때문이다 — hue 상태를 상위로 호이스팅해 팝업 수명을 넘겨 살리는 변경은 이 테스트가
     * RED 로 잡는다. 반대로 재오픈 초기화만 보고 hue 를 매번 역산으로 되돌리는 변경은 위 두
     * 테스트가 잡는다.
     */
    @Test
    fun `재오픈하면 hue 가 현재 color 로부터 재초기화된다`() {
        var liveColor by mutableStateOf(PenColors.BLACK and 0x00FFFFFF)
        var expanded by mutableStateOf(true)

        composeRule.setContent {
            DocunoteTheme {
                if (expanded) {
                    HsvColorField(
                        color = liveColor,
                        onColorChanged = { liveColor = it },
                        modifier = Modifier.width(208.dp),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // 세션 1 — 무채색 상태에서 hue 를 고른다(emit RGB 는 검정이라 hue 는 상태에만 남는다).
        composeRule.onNodeWithTag("palettePicker-hue").performTouchInput {
            down(center)
            moveBy(Offset(width * 0.2f, 0f))
            up()
        }
        composeRule.waitForIdle()
        assertThat(liveColor and 0x00FFFFFF).isEqualTo(0)

        // 팝업 닫기 → 다시 열기 (컴포지션 이탈·재진입).
        composeRule.runOnIdle { expanded = false }
        composeRule.waitForIdle()
        composeRule.runOnIdle { expanded = true }
        composeRule.waitForIdle()

        // 세션 2 — 채도·명도만 올린다. 세션 1 의 hue 가 살아있으면 그 hue 가, 규정대로
        // 재초기화됐으면 검정의 역산 hue(0°)가 드러난다.
        composeRule.onNodeWithTag("palettePicker-sv").performTouchInput {
            down(topLeft)
            moveTo(Offset(width * 0.9f, height * 0.1f))
            up()
        }
        composeRule.waitForIdle()

        assertWithMessage(
            "재오픈 후 hue 가 이전 세션 값을 물고 있다 — hue 상태가 팝업 수명을 넘겨 살아있다"
        ).that(hsvOf(liveColor)[0]).isWithin(1f).of(0f)
    }

    /**
     * 유효 6자리는 입력 즉시 commit 되므로(T40), done 은 이미 commit 된 값을 재commit하지
     * 않는다 — 값 멱등 게이트(`parsed != synced[0]`)의 pin. done 이 재commit 하면 `emitted`
     * 가 `[x, x]` 로 이 단언이 RED 가 된다.
     */
    @Test
    fun `HEX 6자리 입력 후 done은 재커밋하지 않는다(멱등)`() {
        val emitted = mutableListOf<Int>()
        setHexField(color = PenColors.BLACK) { emitted += it }

        composeRule.onNodeWithTag("palettePicker-hex").performTextClearance()
        composeRule.onNodeWithTag("palettePicker-hex").performTextInput("1976D2")
        composeRule.onNodeWithTag("palettePicker-hex").performImeAction()
        composeRule.waitForIdle()

        assertThat(emitted).containsExactly(0x001976D2)
    }

    /**
     * T40(즉시 반영) — 유효 6자리가 되는 순간(6번째 문자) commit 이 발화하고, 그 전
     * 문자들은 commit 하지 않는다. 필터 탈락 문자("Z")·done 은 재commit 없음(값 멱등).
     * 6자 초과 편집(caret 중간 삽입)의 거부는 별도 leg
     * [HEX 꽉 찬 필드의 caret 중간 삽입은 절사 없이 거부된다] 가 독립적으로 잰다 — 한 테스트에
     * 두면 6번째 문자 단언이 먼저 RED 를 내 중간 삽입 축의 실패가 관측되지 않는다.
     *
     * seed 는 [PenColors.BLACK](0x000000)로 입력 리터럴(0x1976D2)과 달라야 값 멱등
     * 게이트(`parsed != synced[0]`)가 첫 commit 을 막지 않는다(비공허 전제).
     */
    @Test
    fun `HEX 문자 단위 입력은 6번째 문자에서만 즉시 커밋한다`() {
        val emitted = mutableListOf<Int>()
        setHexField(color = PenColors.BLACK) { emitted += it }

        composeRule.onNodeWithTag("palettePicker-hex").performTextClearance()

        for (ch in "1976D") {
            composeRule.onNodeWithTag("palettePicker-hex").performTextInput(ch.toString())
            composeRule.waitForIdle()
            assertWithMessage("6자리 미만 입력에서 commit 이 발화했다(문자 '$ch' 까지)")
                .that(emitted).isEmpty()
        }

        composeRule.onNodeWithTag("palettePicker-hex").performTextInput("2")
        composeRule.waitForIdle()
        assertWithMessage("6번째 문자(\"2\") 입력 순간 정확히 1회 commit 해야 한다")
            .that(emitted).containsExactly(0x001976D2)

        // 필터 탈락 문자 — 텍스트·commit 모두 무변화(값 멱등 게이트).
        composeRule.onNodeWithTag("palettePicker-hex").performTextInput("Z")
        composeRule.waitForIdle()
        assertWithMessage("필터 탈락 문자 입력이 재commit 을 냈다")
            .that(emitted).hasSize(1)

        // done — 이미 유효 6자리이므로 재commit 하지 않는다.
        composeRule.onNodeWithTag("palettePicker-hex").performImeAction()
        composeRule.waitForIdle()
        assertWithMessage("done 이 이미 commit 된 값을 재commit했다")
            .that(emitted).hasSize(1)
    }

    /**
     * T40 중간 삽입 leg — 꽉 찬 6자리 필드의 caret 을 텍스트 중간(`TextRange(2)`)에 두고 한
     * 문자를 넣으면 절사가 아니라 거부되어 텍스트·commit 모두 무변화다. 절사 구현이면 `"19A76D"`
     * 라는 치지 않은 6자리가 필드에 남고(즉시 commit 까지 발화) 이 단언이 RED 가 된다.
     *
     * selection 착지를 먼저 단언해 leg 를 자기 증명형으로 둔다 — 착지가 실패하면 "A" 가 끝에
     * 붙어 7자 거부가 되어 절사·거부 두 구현 모두 `"1976D2"` 로 GREEN 인 공허 leg 가 된다.
     */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `HEX 꽉 찬 필드의 caret 중간 삽입은 절사 없이 거부된다`() {
        val emitted = mutableListOf<Int>()
        setHexField(color = PenColors.BLACK) { emitted += it }

        composeRule.onNodeWithTag("palettePicker-hex").performTextClearance()
        composeRule.onNodeWithTag("palettePicker-hex").performTextInput("1976D2")
        composeRule.waitForIdle()
        assertWithMessage("사전조건 — 6자리 입력이 1회 commit 돼야 한다")
            .that(emitted).containsExactly(0x001976D2)

        composeRule.onNodeWithTag("palettePicker-hex")
            .performTextInputSelection(TextRange(2))
        composeRule.waitForIdle()
        assertWithMessage("사전조건 — caret 이 텍스트 중간(2)에 착지하지 않았다")
            .that(
                composeRule.onNodeWithTag("palettePicker-hex").fetchSemanticsNode()
                    .config.getOrNull(SemanticsProperties.TextSelectionRange)
            ).isEqualTo(TextRange(2))

        composeRule.onNodeWithTag("palettePicker-hex").performTextInput("A")
        composeRule.waitForIdle()

        assertWithMessage("6자 초과 편집이 절사돼 뜻하지 않은 값으로 필드가 바뀌었다")
            .that(
                composeRule.onNodeWithTag("palettePicker-hex").fetchSemanticsNode()
                    .config.getOrNull(SemanticsProperties.EditableText)?.text
            ).isEqualTo("1976D2")
        assertWithMessage("6자 초과 편집 거부 상황에서 commit 이 발화했다")
            .that(emitted).hasSize(1)
    }

    /**
     * T41(i)(caret 무튐 방지) — 문자 단위 6키 정상 경로에서 텍스트가 입력값 그대로이고 caret 이
     * 텍스트 끝(`TextRange(6)`)에 있다(caret 대조군 — `liveColor` 단언 없음, 즉시 반영 축은 T40
     * 이 본다). caret 은 semantics `TextSelectionRange` 로 직접 판독한다.
     *
     * `color` prop 은 실 호출부([CustomColorPickerPopup] 의 `pickerRgb`)와 동일하게 이
     * 컴포저블 자신의 [onColorChanged] 로 되먹임되는 로컬 state 로 배선한다 — 고정 `color`
     * 로는 commit 에 의한 `LaunchedEffect(color)` 재동기 재실행이 전혀 트리거되지 않아 caret
     * 보존을 확인할 수 없다.
     */
    @Test
    fun `HEX 문자 단위 입력 뒤 caret이 텍스트 끝에 유지된다`() {
        var liveColor by mutableStateOf(PenColors.BLACK and 0x00FFFFFF)
        composeRule.setContent {
            DocunoteTheme {
                HexColorField(
                    color = liveColor,
                    onColorChanged = { liveColor = it },
                    modifier = Modifier.width(208.dp),
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("palettePicker-hex").performTextClearance()
        for (ch in "1976D2") {
            composeRule.onNodeWithTag("palettePicker-hex").performTextInput(ch.toString())
            composeRule.waitForIdle()
        }

        val node = composeRule.onNodeWithTag("palettePicker-hex").fetchSemanticsNode()
        assertWithMessage("문자 단위 입력 뒤 텍스트가 입력값과 달라졌다 — caret 이 튀며 값이 소실됐다")
            .that(node.config.getOrNull(SemanticsProperties.EditableText)?.text).isEqualTo("1976D2")
        assertWithMessage("문자 단위 6키 뒤 caret 이 텍스트 끝(6)에 있지 않다")
            .that(node.config.getOrNull(SemanticsProperties.TextSelectionRange))
            .isEqualTo(TextRange(6))
    }

    /**
     * 6번째 문자로 확정된 직후, 그 확정이 부른 재구성(`color` prop 변경 → `LaunchedEffect(color)`
     * 재실행)이 오기 전에 들어온 후속 편집은 재동기로 되돌아가지 않는다 — 자기 발 확정은 발화
     * 직전 `synced` 에 먼저 기록되므로 재동기에서 제외된다. 클록을 잡아(`autoAdvance = false`)
     * "6번째 문자 확정 → 프레임 없이 곧장 전체 삭제 → 클록 재개" 순서를 강제한다. 확정 관찰은
     * 프레임과 무관하게 돌고 재동기 효과는 다음 프레임의 재구성 뒤에야 돌기 때문에 그 사이 창이
     * 열린다. `synced` 제외가 없으면 재구성 뒤 재동기가 지운 칸을 확정값 `264653` 으로 되돌린다.
     */
    @Test
    fun `6번째 문자 확정 직후 프레임 전에 지운 칸은 확정 재동기로 되돌아가지 않는다`() {
        val emitted = mutableListOf<Int>()
        var liveColor by mutableStateOf(PenColors.BLACK and 0x00FFFFFF)
        composeRule.setContent {
            DocunoteTheme {
                HexColorField(
                    color = liveColor,
                    onColorChanged = {
                        emitted += it
                        liveColor = it
                    },
                    modifier = Modifier.width(208.dp),
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("palettePicker-hex").performTextClearance()
        composeRule.onNodeWithTag("palettePicker-hex").performTextInput("26465")
        composeRule.waitForIdle()

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithTag("palettePicker-hex").performTextInput("3")
        // 노드 조회의 유휴 동기화는 클록을 진행시키지 않는다 — 확정 관찰자는 돌고 재구성은 남는다.
        val beforeClear = composeRule.onNodeWithTag("palettePicker-hex").fetchSemanticsNode()
        assertWithMessage("전제 실패 — 클록을 잡은 채 6번째 문자가 칸에 반영되지 않았다")
            .that(beforeClear.config.getOrNull(SemanticsProperties.EditableText)?.text).isEqualTo("264653")
        assertWithMessage("전제 실패 — 클록을 잡은 채 6번째 문자가 확정되지 않았다(경쟁 창이 열리지 않음)")
            .that(emitted).containsExactly(0x00264653)
        composeRule.onNodeWithTag("palettePicker-hex").performTextClearance()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        val node = composeRule.onNodeWithTag("palettePicker-hex").fetchSemanticsNode()
        assertWithMessage("확정 직후 프레임 전에 지운 칸이 재동기로 확정값에 되돌아갔다")
            .that(node.config.getOrNull(SemanticsProperties.EditableText)?.text).isEqualTo("")
        assertWithMessage("지운 칸은 확정을 발화하지 않는다 — 실제 emitted=$emitted")
            .that(emitted).containsExactly(0x00264653)
    }

    /**
     * 필터(소문자 16진 → 대문자 치환 · 비16진 문자 삭제) 뒤에 길이를 판정해야 한다 — 붙여넣은 7자
     * (`"#2a9d8f"`)는 원시 길이만 보면 6 자 초과라 거부 대상이지만, 필터가 `#` 을 먼저 없애면
     * 남는 6자는 정상 입력이다. 길이 판정이 필터보다 먼저 오면(내장 `maxLength` 채택 등) 원시
     * 7자에서 편집 전체가 거부돼 텍스트가 비어 있는 채로 남는다.
     */
    @Test
    fun `HEX 필드는 필터 뒤 길이를 판정해 접두 문자가 섞인 6자리 붙여넣기를 받아들인다`() {
        val emitted = mutableListOf<Int>()
        setHexField(color = PenColors.BLACK) { emitted += it }

        composeRule.onNodeWithTag("palettePicker-hex").performTextClearance()
        composeRule.onNodeWithTag("palettePicker-hex").performTextInput("#2a9d8f")
        composeRule.waitForIdle()

        val node = composeRule.onNodeWithTag("palettePicker-hex").fetchSemanticsNode()
        assertWithMessage(
            "필터가 '#' 을 제거한 뒤 6자리가 남는 입력이 텍스트에 반영되지 않았다 — 길이 판정이" +
                " 필터보다 먼저 실행됐을 가능성이 있다"
        ).that(node.config.getOrNull(SemanticsProperties.EditableText)?.text).isEqualTo("2A9D8F")
        assertWithMessage("필터 뒤 6자리가 되는 입력은 확정돼야 한다")
            .that(emitted).containsExactly(0x002A9D8F)
    }

    /**
     * 외부 색 변경(HSV 커밋 · 편집 카드 재열기 등)의 재동기 쓰기(`LaunchedEffect(color)` 안에서
     * 상태 텍스트를 교체)는 텍스트만 갱신하고 확정 콜백을 되울리지 않는다 — 재동기는 `synced` 를
     * 먼저 새 색으로 맞추므로, 교체된 텍스트를 본 확정 관찰자는 그 값을 새 확정으로 보지 않는다.
     * 이어서 칸에 직접 입력한 6자리는 평소대로 확정된다(재동기 경로와 자기 발 확정 경로가 서로
     * 남의 발화를 삼키지 않는다).
     */
    @Test
    fun `외부 색 변경의 재동기는 텍스트만 바꾸고 확정을 되울리지 않는다`() {
        val emitted = mutableListOf<Int>()
        var hostColor by mutableStateOf(PenColors.BLACK and 0x00FFFFFF)
        composeRule.setContent {
            DocunoteTheme {
                HexColorField(
                    color = hostColor,
                    onColorChanged = { emitted += it },
                    modifier = Modifier.width(208.dp),
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle { hostColor = 0x2A9D8F }
        composeRule.waitForIdle()

        val afterResync = composeRule.onNodeWithTag("palettePicker-hex").fetchSemanticsNode()
        assertWithMessage("외부 색 변경 뒤 텍스트가 새 색으로 재동기되지 않았다")
            .that(afterResync.config.getOrNull(SemanticsProperties.EditableText)?.text).isEqualTo("2A9D8F")
        assertWithMessage("외부 색 변경의 재동기 쓰기가 확정을 되울렸다 — 실제 emitted=$emitted")
            .that(emitted).isEmpty()

        composeRule.onNodeWithTag("palettePicker-hex").performTextClearance()
        composeRule.onNodeWithTag("palettePicker-hex").performTextInput("264653")
        composeRule.waitForIdle()

        assertWithMessage("재동기 뒤 칸 직접 입력이 확정을 발화하지 않았다")
            .that(emitted).containsExactly(0x00264653)
    }

    /**
     * 붙여넣기 직후 다음 재구성이 오기 전에 IME 편집 명령이 도착해도 붙여넣기 **전** 값이
     * 되울리지 않는다. 텍스트 메뉴의 붙여넣기와 하드웨어 Ctrl+V 는 같은 필드 붙여넣기 함수를
     * 탄다 — 이 leg 는 그 함수를 필드의 붙여넣기 의미 동작으로 부르고, 같은 UI 스레드 차례 안에서
     * (재구성 전) 활성 입력 세션의 [InputConnection] 에 조합 확정 명령을 곧바로 보낸다.
     * 값 문자열 기반 필드는 IME 명령을 재구성 때에야 재설정되는 별도 버퍼에 적용하므로 이 순서에서
     * 붙여넣기 전 텍스트(`000000`)를 새 편집으로 다시 올려, 확정이 `[2A9D8F, 000000]` 두 건이 되고
     * 칸이 `000000` 으로 되돌아간다. 상태 기반 필드는 IME 명령이 현재 상태를 직접 편집하므로
     * 붙여넣은 값 한 건만 확정된다. (Robolectric 의 키 문자 사상은 Ctrl 을 무시해 Ctrl+V 키가
     * 문자 `v` 입력으로 처리되므로, 키 경로 대신 의미 동작으로 같은 붙여넣기 함수에 닿는다.)
     */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `HEX 붙여넣기 직후 재구성 전에 온 IME 편집 명령이 붙여넣기 전 값을 되울리지 않는다`() {
        val emitted = mutableListOf<Int>()
        setHexField(color = PenColors.BLACK) { emitted += it }

        val hex = composeRule.onNodeWithTag("palettePicker-hex")
        hex.performClick()
        hex.performTextInputSelection(TextRange(0, 6))
        composeRule.waitForIdle()

        val hostView = (hex.fetchSemanticsNode().root as ViewRootForTest).view
        hostView.context.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("hex", "2A9D8F"))
        val inputConnection = hostView.onCreateInputConnection(EditorInfo())
        assertWithMessage("전제 실패 — 칸 focus 뒤 활성 입력 세션의 InputConnection 이 없다")
            .that(inputConnection).isNotNull()
        val paste = hex.fetchSemanticsNode().config.getOrNull(SemanticsActions.PasteText)?.action
        assertWithMessage("전제 실패 — 칸에 붙여넣기 의미 동작이 없다").that(paste).isNotNull()

        composeRule.runOnUiThread {
            paste!!.invoke()
            inputConnection!!.finishComposingText()
        }
        composeRule.waitForIdle()

        assertWithMessage("붙여넣기 뒤 IME 명령이 붙여넣기 전 값을 새 확정으로 되울렸다 — 실제 emitted=$emitted")
            .that(emitted).containsExactly(0x002A9D8F)
        val node = hex.fetchSemanticsNode()
        assertWithMessage("붙여넣기 뒤 IME 명령이 칸을 붙여넣기 전 값으로 되돌렸다")
            .that(node.config.getOrNull(SemanticsProperties.EditableText)?.text).isEqualTo("2A9D8F")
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

    /**
     * [HexColorField] 의 라벨 위 여백·래퍼 높이가 참조 Material 3 외곽선 필드의 실측 실노드와
     * 같은지를 판정한다 — 값·라벨·접두·한 줄·폭·테마 구성을 칸과 맞춘 고정 참조 노드를 나란히
     * 세우고, 여백·라벨 배치 산식을 테스트에서 다시 유도하지 않은 채 라이브러리 노드를 오라클로
     * 쓴다. 사용자 가시 동작이 바뀌지 않는 내부 구현 수단 교체를 지키는 보존용 leg라 — 교체
     * 전후 어느 구현이든 이 leg 는 그린이어야 한다. 여백 수단 자체의 구조 규약(dp 로 바꾸는
     * 변환 호출은 콘텐츠 캔버스 노드 바인딩 관문에서만 쓴다)은 이 leg 가 아니라 그 호출을 소스
     * 전역에서 세는 구조 게이트가 지킨다.
     *
     * 병합 트리에서는 칸도 참조 필드도 라벨 글자가 자신의 병합 노드로 흡수돼 텍스트로 직접
     * 찾을 수 없다 — 그래서 병합 해제 트리에서 각 래퍼를 조상 조건으로 걸어 "HEX" 라벨 노드를
     * 가려낸다(래퍼당 정확히 하나가 걸려야 하며, 그렇지 않으면 노드 조회 자체가 실패한다).
     *
     * 글꼴 배율은 메서드 단위 [Config.fontScale] 로 주입한다 — 이러면 [LocalDensity] 가 실제
     * 앱 실행 경로와 같은 밀도 구현을 그대로 타서, 참조 노드와 칸 노드가 서로 다른 경로로도 같은
     * 값에 이르는지를 실제로 대조한다. 양쪽에 같은 합성 밀도 인스턴스를 직접 주입하면 두 경로가
     * 애초에 같은 구현을 타 버려 이 대조력을 잃는다 — 그래서 주입은 배율 설정을 통해서만 하고,
     * 포착한 배율이 설정값과 다르면(배율이 실제로 반영되지 않았으면) leg 를 약화하지 않고
     * 그 사실을 그대로 실패로 드러낸다.
     *
     * 좌표는 조상 클립을 적용하지 않는 위치로 읽는다 — 라벨이 래퍼 위쪽 경계를 살짝 벗어나는
     * 변형에서도 클립된 좌표를 쓰면 그 벗어난 정도가 가려져 판정이 공허해질 수 있다.
     *
     * @param expectedFontScale 이 호출을 감싼 [Config.fontScale] 설정값 — 실제로 포착한
     *   배율과 대조해, 배율이 구성대로 반영됐는지를 두 기하 판정보다 먼저 확인한다.
     */
    private fun assertHexFieldLabelGeometryMatchesReference(expectedFontScale: Float) {
        var capturedFontScale = 0f
        composeRule.setContent {
            DocunoteTheme {
                capturedFontScale = LocalDensity.current.fontScale
                Column(Modifier.padding(top = 48.dp)) {
                    Box(Modifier.testTag("hexEq-ref")) {
                        OutlinedTextField(
                            value = "000000",
                            onValueChange = {},
                            modifier = Modifier.width(208.dp),
                            label = { Text("HEX") },
                            prefix = { Text("#") },
                            singleLine = true,
                        )
                    }
                    Box(Modifier.testTag("hexEq-field")) {
                        HexColorField(
                            color = PenColors.BLACK,
                            onColorChanged = {},
                            modifier = Modifier.width(208.dp),
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        assertWithMessage(
            "전제 실패 — 포착한 fontScale($capturedFontScale)이 설정값($expectedFontScale)과 다르다" +
                " — 글꼴 배율이 구성대로 반영되지 않았다"
        ).that(capturedFontScale).isEqualTo(expectedFontScale)

        val refWrapper = composeRule.onNode(hasTestTag("hexEq-ref"), useUnmergedTree = true)
            .fetchSemanticsNode()
        val refLabel = composeRule.onNode(
            hasText("HEX") and hasAnyAncestor(hasTestTag("hexEq-ref")),
            useUnmergedTree = true,
        ).fetchSemanticsNode()
        val fieldWrapper = composeRule.onNode(hasTestTag("hexEq-field"), useUnmergedTree = true)
            .fetchSemanticsNode()
        val fieldLabel = composeRule.onNode(
            hasText("HEX") and hasAnyAncestor(hasTestTag("hexEq-field")),
            useUnmergedTree = true,
        ).fetchSemanticsNode()

        // 두 판정을 단언하기 전에 네 값을 모두 먼저 재둔다 — 라벨 위쪽 판정이 먼저 RED 여도
        // 래퍼 높이 판정의 예측값을 그 실패 메시지에서 함께 읽을 수 있게 한다.
        val refLabelTop = refLabel.positionInRoot.y - refWrapper.positionInRoot.y
        val fieldLabelTop = fieldLabel.positionInRoot.y - fieldWrapper.positionInRoot.y
        val refHeight = refWrapper.size.height
        val fieldHeight = fieldWrapper.size.height
        val geometryReport = "포착 fontScale=$capturedFontScale — 참조 라벨 위쪽=$refLabelTop ·" +
            " 칸 라벨 위쪽=$fieldLabelTop(차이=${fieldLabelTop - refLabelTop}), 참조 래퍼 높이=" +
            "$refHeight · 칸 래퍼 높이=$fieldHeight(차이=${fieldHeight - refHeight})"

        assertWithMessage("HEX 칸 라벨 위쪽이 참조 외곽선 필드와 다르다 — $geometryReport")
            .that(fieldLabelTop).isEqualTo(refLabelTop)
        assertWithMessage("HEX 칸 래퍼 높이가 참조 외곽선 필드와 다르다 — $geometryReport")
            .that(fieldHeight).isEqualTo(refHeight)
    }

    /** 기본 글꼴 배율에서 [assertHexFieldLabelGeometryMatchesReference] 를 확인한다. */
    @Config(fontScale = 1.0f)
    @Test
    fun `HEX 칸 라벨 위 여백과 높이는 글꼴 배율 1배에서 참조 외곽선 필드와 같다`() {
        assertHexFieldLabelGeometryMatchesReference(expectedFontScale = 1.0f)
    }

    /**
     * 글꼴 배율 2배에서 [assertHexFieldLabelGeometryMatchesReference] 를 확인한다 — 여백을
     * 배율에 무감한 절대 길이로 고정하는 회귀는 기본 배율에서는 드러나지 않고 이 배율에서만
     * 드러난다.
     */
    @Config(fontScale = 2.0f)
    @Test
    fun `HEX 칸 라벨 위 여백과 높이는 글꼴 배율 2배에서 참조 외곽선 필드와 같다`() {
        assertHexFieldLabelGeometryMatchesReference(expectedFontScale = 2.0f)
    }
}
