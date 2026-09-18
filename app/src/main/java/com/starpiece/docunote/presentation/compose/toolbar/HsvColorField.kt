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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.presentation.compose.util.editableFocusClaim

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
    val maskedColor = color and 0x00FFFFFF

    // hue 는 color 에서 매번 역산하는 파생값이 아니라 사용자 입력의 1차 상태(hueState)다.
    // colorToHSV 는 무채색(sat=0 또는 value=0)에 대해 hue 를 정의할 수 없어 임의값(실측
    // 0=RED)을 반환한다 — hue 를 매번 역산으로 재계산하면 두 경로에서 사용자 의사에 반해
    // 점프·소실된다:
    //   1) SV 면 드래그로 sat/value 를 0 까지 내렸다가 회복 — 역산된 무채색 hue(RED)가
    //      다음 base 가 돼 팝업이 열린 채로 hue 가 RED 로 점프한다.
    //   2) sat/value 가 이미 무채색인 상태에서 Hue 슬라이더 자체를 조작 — 그 결과 emit 되는
    //      RGB 도 여전히 무채색이라(무채색은 hue 를 표현할 수 없다) color 왕복 역산이 방금
    //      고른 hue 를 그대로 잃고, 슬라이더가 이전 hue 로 되돌아간다(사용자 입력이 먹힌다).
    // hueState 를 1차 상태로 승격해 SV 면 배경·Hue 슬라이더 위치는 이 상태에서 파생하고,
    // Hue 슬라이더 자신의 커밋은 (emit RGB 가 무채색이라도) hueState 를 직접 갱신한다 — 위
    // 2)를 근본적으로 막는다. color prop 변경(외부 프리셋 탭 등) 은 별도로 동기화하되,
    // 무채색이면 hueState 를 그대로 둔다(위 1) 및 재오픈 초기화 수용 — remember 에 key 를
    // 두지 않아 재오픈(재마운트) 시에는 정상적으로 새 초기값에서 재정렬된다).
    var hueState by remember { mutableStateOf(rgbToHsv(maskedColor)[0]) }
    // color prop 변경 시점은 스냅샷 상태 비교가 아니라 remember 의 key 로 잡는다 — "직전
    // 동기화 색"을 스냅샷 상태로 들고 같은 컴포지션에서 읽고 되쓰면(backwards write) 그 상태를
    // 읽은 스코프가 무효화돼 외부 색 변경마다 컴포지션 패스가 한 번 더 돈다. remember 의 key
    // 슬롯은 스냅샷 상태가 아니라 무효화를 유발하지 않는다. hueState 자신은 여기서 write 한 뒤
    // 아래에서 read 하므로(read-then-write 가 아니다) 추가 패스를 만들지 않는다.
    remember(maskedColor) {
        val syncedHsv = rgbToHsv(maskedColor)
        if (syncedHsv[1] != 0f && syncedHsv[2] != 0f) {
            hueState = syncedHsv[0]
        }
        maskedColor
    }

    // sat/value 는 Hue 처럼 고립된 입력 위젯이 없다 — SV 면 드래그 한 제스처가 항상 둘을
    // 함께 커밋하므로(2D 면), hue 슬라이더류의 "위젯 자체 갱신" 보강이 불필요하다. color
    // 에서 매번 역산해도 안전하다.
    val baseSatValue = remember(color) { rgbToHsv(maskedColor) }

    var draggingHue by remember(color) { mutableStateOf<Float?>(null) }
    var draggingSat by remember(color) { mutableStateOf<Float?>(null) }
    var draggingVal by remember(color) { mutableStateOf<Float?>(null) }

    val hue = draggingHue ?: hueState
    val sat = draggingSat ?: baseSatValue[1]
    val value = draggingVal ?: baseSatValue[2]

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
                hueState = finalHue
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
 * 유효성이 결정된다. `OutlinedTextField` 선례 — `LayoutTab.kt:329,:387,:613` ·
 * `HomeTab.kt:347` · `RenameDialog.kt:64`.
 *
 * [onFocusClaimChanged] 는 편집 화면 인라인 절(`CustomColorPickerSection`)에서 focus 획득/상실
 * 신호를 편집형 claim 채널([com.starpiece.docunote.presentation.compose.util.editableFocusClaim])로
 * 올려 mm 필드와 같은 SSoT 로 합류시킨다 — 기본값(`{}`)이 있어 팝업 밖 단독 호스팅(예: 이
 * 컴포저블 자체의 계약 테스트)은 배선 없이도 그대로 동작한다. done 은 [tryCommit] 뒤
 * `clearFocus()` 로 이어져 claim 을 해제한다(mm 필드 동형).
 *
 * @param color 현재 조작색 (RGB, `0x00RRGGBB`) — 필드 초기 표시값
 * @param onColorChanged 커밋 콜백 — RGB 만 전달(alpha 미포함)
 * @param onFocusClaimChanged 편집형 양보(claim) 신호 — focus 실전이에서만 발화
 */
@Composable
internal fun HexColorField(
    color: Int,
    onColorChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onFocusClaimChanged: (Boolean) -> Unit = {},
) {
    var text by remember(color) { mutableStateOf(rgbToHexText(color)) }
    var isError by remember(color) { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current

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
            .testTag("palettePicker-hex")
            .editableFocusClaim(onFocusClaimChanged),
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
        keyboardActions = KeyboardActions(onDone = { tryCommit(); focusManager.clearFocus() }),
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
