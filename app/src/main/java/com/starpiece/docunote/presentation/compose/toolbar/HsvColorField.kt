package com.starpiece.docunote.presentation.compose.toolbar

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

/** SV 2D 면 높이 (폭은 호출부 `fillMaxWidth()`). */
private val SvFieldHeight = 160.dp

/** SV 면 위치 지시자(thumb) 지름. */
private val SvThumbDiameter = 20.dp

/** HSV → RGB(alpha 제외) 변환 — 정방향은 ui-graphics `Color.hsv` (2.2.4 — 자체 산식 미신설). */
private fun hsvToRgb(hue: Float, sat: Float, value: Float): Int =
    Color.hsv(hue.coerceIn(0f, 360f), sat.coerceIn(0f, 1f), value.coerceIn(0f, 1f))
        .toArgb() and 0x00FFFFFF

/** RGB(alpha 무시) → HSV 배열 — 역방향은 플랫폼 `android.graphics.Color.colorToHSV`. */
private fun rgbToHsv(rgb: Int): FloatArray {
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(rgb, hsv)
    return hsv
}

/**
 * 커스텀 색상 피커 — Hue 슬라이더 + SV 2D 면 (UDQ-2=A).
 *
 * 제스처당 1회 [onColorChanged] commit (P13) — 드래그 중에는 로컬 상태만 갱신하고, 제스처가
 * 끝나는 시점(Hue 슬라이더 `onValueChangeFinished` / SV 면 pointer-up)에 단 한 번 emit 한다.
 * `remember(color)` 로 로컬 드래그 상태 key 를 잡아, 외부에서 [color] 가 바뀌면(팔레트 프리셋
 * 클릭 등) 진행 중이던 stale 드래그를 폐기하고 새 base 로 재정렬한다 — `InsertTab.kt` 의
 * 선 두께 Slider 선례(`remember(currentShapeStyle)`)와 동일 의미론.
 *
 * SV 면은 백색→hue 가로 그라디언트(채도) 위에 투명→흑 세로 그라디언트(명도)를 겹쳐 그린다.
 * `detectDragGestures` 대신 `awaitEachGesture` + `awaitFirstDown`/`awaitPointerEvent` 수동
 * 조합을 쓴다 — 표준 `detectDragGestures` 는 touch-slop 이동이 없는 순수 탭에서
 * `onDragStart` 자체가 발화하지 않아 "탭 한 번으로 특정 좌표를 찍는" 입력을 놓친다. 본 구현은
 * down 즉시 1회 로컬 반영 + 이후 매 move 반영 + pointer-up 에서 단 1회 commit 으로 탭과
 * 드래그를 동일 의미론으로 통합한다.
 *
 * @param color 현재 조작색 (RGB, `0x00RRGGBB` — alpha 는 호출부가 합성한다)
 * @param onColorChanged 커밋 콜백 — RGB 만 전달(alpha 미포함)
 */
@Composable
internal fun HsvColorField(
    color: Int,
    onColorChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // colorToHSV 는 무채색(sat=0 또는 value=0)에 대해 hue 를 정의할 수 없어 임의값(실측 0=RED)을
    // 반환한다. color 가 바뀔 때마다 baseHsv 를 그 값으로 그대로 재계산하면, SV 면 드래그로
    // sat/value 를 0 까지 내렸다가 회복하는 것만으로 hue 가 팝업이 열려 있는 채로 RED 로
    // 점프한다(사용자 명세 — 재오픈 시 hue 초기화는 별개로 수용, 열려 있는 중의 점프는
    // 수용 불가). lastValidHue 는 이 컴포저블 마운트(팝업 세션) 동안 마지막으로 유효했던
    // (무채색이 아니었던) hue 를 추적해, 무채색 경유 시에도 그 값을 base 로 유지한다 —
    // remember 에 key 를 두지 않아 재오픈(재마운트) 시에는 정상적으로 새 초기값으로 재정렬된다.
    var lastValidHue by remember { mutableStateOf(rgbToHsv(color and 0x00FFFFFF)[0]) }
    val baseHsv = remember(color) {
        val hsv = rgbToHsv(color and 0x00FFFFFF)
        if (hsv[1] == 0f || hsv[2] == 0f) hsv[0] = lastValidHue
        hsv
    }
    if (baseHsv[1] != 0f && baseHsv[2] != 0f) {
        lastValidHue = baseHsv[0]
    }

    var draggingHue by remember(color) { mutableStateOf<Float?>(null) }
    var draggingSat by remember(color) { mutableStateOf<Float?>(null) }
    var draggingVal by remember(color) { mutableStateOf<Float?>(null) }

    val hue = draggingHue ?: baseHsv[0]
    val sat = draggingSat ?: baseHsv[1]
    val value = draggingVal ?: baseHsv[2]

    Column(modifier = modifier) {
        SvField(
            hue = hue,
            sat = sat,
            value = value,
            onDrag = { s, v ->
                draggingSat = s
                draggingVal = v
            },
            onGestureEnd = {
                val finalSat = draggingSat ?: sat
                val finalVal = draggingVal ?: value
                onColorChanged(hsvToRgb(hue, finalSat, finalVal))
                draggingSat = null
                draggingVal = null
            }
        )
        Slider(
            value = hue,
            onValueChange = { draggingHue = it },
            onValueChangeFinished = {
                val finalHue = draggingHue ?: hue
                onColorChanged(hsvToRgb(finalHue, sat, value))
                draggingHue = null
            },
            valueRange = 0f..360f,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("palettePicker-hue")
        )
    }
}

@Composable
private fun SvField(
    hue: Float,
    sat: Float,
    value: Float,
    onDrag: (sat: Float, value: Float) -> Unit,
    onGestureEnd: () -> Unit,
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(SvFieldHeight)
            .background(Brush.horizontalGradient(listOf(Color.White, Color.hsv(hue, 1f, 1f))))
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
            .testTag("palettePicker-sv")
            .pointerInput(hue) {
                awaitEachGesture {
                    // 노드 크기는 제스처마다 다시 읽는다 — 폰트 스케일·팝업 폭 변화로 면이
                    // 리사이즈돼도 좌표 사상이 stale 해지지 않게 한다. 0 방어는 s/v 의 NaN
                    // (Color.hsv 요구 범위 위반) 을 막는다.
                    val fieldWidth = size.width.toFloat().coerceAtLeast(1f)
                    val fieldHeight = size.height.toFloat().coerceAtLeast(1f)
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val pointerId = down.id

                    fun report(x: Float, y: Float) {
                        val s = (x / fieldWidth).coerceIn(0f, 1f)
                        val v = 1f - (y / fieldHeight).coerceIn(0f, 1f)
                        onDrag(s, v)
                    }
                    report(down.position.x, down.position.y)

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                        // changedToUp() 은 !isConsumed 를 함께 검사한다 — consume() 보다 먼저
                        // 판정해야 한다(순서 반대 시 up 판정이 항상 false 로 무너진다).
                        val isUp = change.changedToUp()
                        change.consume()
                        report(change.position.x, change.position.y)
                        if (isUp) break
                    }
                    onGestureEnd()
                }
            }
    ) {
        val thumbX = maxWidth * sat
        val thumbY = maxHeight * (1f - value)
        Box(
            modifier = Modifier
                .offset(x = thumbX - SvThumbDiameter / 2, y = thumbY - SvThumbDiameter / 2)
                .size(SvThumbDiameter)
                .clip(CircleShape)
                .border(2.dp, if (value > 0.5f) Color.Black else Color.White, CircleShape)
        )
    }
}

/**
 * HEX 입력 필드 — 6자리 `RRGGBB` + 선행 `#` 표시.
 *
 * IME done 에서 파싱 성공 시 [onColorChanged] 1회 commit, 실패 시 에러 표시만(재commit 없음).
 * 입력 중 문자는 hex 아님을 즉시 걸러내(0-9/A-F, 6자리 상한) done 시점에는 길이 체크만으로
 * 유효성이 결정된다. `OutlinedTextField` 선례 — `LayoutTab.kt:242,:293,:423` ·
 * `HomeTab.kt:343` · `RenameDialog.kt:64`.
 *
 * @param color 현재 조작색 (RGB, `0x00RRGGBB`) — 필드 초기 표시값
 * @param onColorChanged 커밋 콜백 — RGB 만 전달(alpha 미포함)
 */
@Composable
internal fun HexColorField(
    color: Int,
    onColorChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var text by remember(color) { mutableStateOf(rgbToHexText(color)) }
    var isError by remember(color) { mutableStateOf(false) }

    fun tryCommit() {
        val parsed = text.toRgbOrNull()
        if (parsed != null) {
            isError = false
            onColorChanged(parsed)
        } else {
            isError = true
        }
    }

    OutlinedTextField(
        value = text,
        onValueChange = { newValue ->
            text = newValue.uppercase().filter { it in '0'..'9' || it in 'A'..'F' }.take(6)
            isError = false
        },
        modifier = modifier
            .fillMaxWidth()
            .testTag("palettePicker-hex"),
        label = { Text("HEX") },
        prefix = { Text("#") },
        singleLine = true,
        isError = isError,
        supportingText = if (isError) {
            { Text("6자리 RRGGBB 형식이 아닙니다") }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { tryCommit() }),
    )
}

/** RGB(alpha 무시) → 6자리 대문자 hex 텍스트 (선행 `#` 은 UI prefix 로 별도 표시). */
private fun rgbToHexText(color: Int): String =
    (color and 0x00FFFFFF).toString(16).uppercase().padStart(6, '0')

/** 6자리 hex 텍스트 → RGB(`0x00RRGGBB`). 길이가 6이 아니면 `null` (문자 유효성은 입력단 필터가 보증). */
private fun String.toRgbOrNull(): Int? {
    if (length != 6) return null
    return toLong(16).toInt() and 0x00FFFFFF
}
