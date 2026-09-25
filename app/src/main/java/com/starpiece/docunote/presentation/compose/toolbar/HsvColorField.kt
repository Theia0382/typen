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

/** HSV → RGB(alpha 제외) 변환 — 정방향은 ui-graphics `Color.hsv` 에 위임한다(자체 산식을 두지 않는다). */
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
 * 커스텀 색상 피커 — Hue 슬라이더 + SV 2D 면.
 *
 * 제스처당 1회 [onColorChanged] commit — 드래그 중에는 로컬 상태만 갱신하고, 제스처가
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
 * 유효 6자리가 되는 순간 [onColorChanged] 를 즉시 commit 한다(HSV 면·슬라이더의 "제스처 종료 =
 * commit" 과 같은 축 — 여기서는 "6번째 문자 입력 = commit"). 값 멱등 게이트(파싱값이 직전
 * commit 과 같으면 재emit 하지 않음)가 필터 탈락 문자 입력·같은 값 재타이핑을 걸러낸다. 6자를
 * 넘는 편집(중간 삽입 포함)은 절사하지 않고 **거부**한다 — 필드 상태를 그대로 두어 사용자가
 * 치지 않은 6자리가 뜻하지 않게 commit 되는 것을 막는다(`MmTextField` 의 초과 입력 거부 규약과
 * 동형). 8자리 ARGB(`FF1976D2`)를 통째로 붙여넣는 것도 같은 규칙으로 **통째 거부**되며 이는
 * 의도된 거동이다 — 절사였다면 앞 6자 `FF1976` 이라는 엉뚱한 색이 즉시 commit 된다. Done 은
 * 이제 commit 하지 않는다 — 유효 6자리는 이미 commit 되어 있고 부분 입력은 값이 아니므로, Done
 * 은 부분 입력 오류만 표시하고 focus 를 해제한다. Done · blur 뒤에도 부분 입력 텍스트는 그대로
 * 존치되며(복원하지 않는다), 다음 외부 색 변경의 재동기 때 그 색의 텍스트로 대체된다.
 * `OutlinedTextField` 선례 — `LayoutTab.kt` 의 `PageSizeDropdown`·`MarginPresetDropdown`·
 * `MmTextField`, `HomeTab.kt` 의 `FontSizeDropdown`, `RenameDialog.kt`.
 *
 * **재동기와 자기 발 commit 제외** — `synced` 는 이 필드와 마지막으로 동기된 RGB 를 담는
 * 비스냅샷 홀더다(`remember` 슬롯 read-then-write 회피 — [HsvColorField] 의 `hueState` 동기
 * 블록과 같은 이유). 외부 색 변경(프리셋 탭·HSV commit·절 재펼침)이 오면 `color` 가
 * `synced` 와 달라져 `remember(color)` 가 텍스트를 재동기하지만, 자기 발 commit 은 emit 하기
 * 직전 `synced` 에 먼저 기록되므로 그 재동기에서 제외된다 — commit 직후 같은 프레임에 들어온
 * 후속 편집이 재키잉으로 되돌아가지 않는다. 이 제외 규칙은 JVM 자동 가드 없이 이 설계 근거로만
 * 방어된다 — Robolectric 은 연속된 semantics text action 사이에서 재구성을 이미 flush 해 두어
 * "commit 직후 프레임 없이 들어온 후속 편집" 이라는 경쟁 윈도우를 테스트로 열 수 없다(게이트를
 * 뺀 재키잉 형으로 바꿔 실행해도 GREEN 이라 판정면이 되지 못한다). 실기기에서는 6번째 문자
 * 직후의 Backspace 연타가 이 축의 관측 수단이다.
 *
 * [onFocusClaimChanged] 는 편집 화면 인라인 절(`CustomColorPickerSection`)에서 focus 획득/상실
 * 신호를 편집형 claim 채널([com.starpiece.docunote.presentation.compose.util.editableFocusClaim])로
 * 올려 mm 필드와 같은 SSoT 로 합류시킨다 — 기본값(`{}`)이 있어 팝업 밖 단독 호스팅(예: 이
 * 컴포저블 자체의 계약 테스트)은 배선 없이도 그대로 동작한다. claim 관용구를 mm 필드와
 * 공유하되 확정 시점은 다르다 — 이 필드는 유효 6자리가 되는 순간 확정하며 blur 로 확정하지
 * 않는다.
 *
 * @param color 현재 조작색 (RGB, `0x00RRGGBB`) — 필드 초기 표시값 및 외부 재동기 기준
 * @param onColorChanged 커밋 콜백 — RGB 만 전달(alpha 미포함), 유효 6자리 도달 순간마다 발화
 * @param onFocusClaimChanged 편집형 양보(claim) 신호 — focus 실전이에서만 발화
 */
@Composable
internal fun HexColorField(
    color: Int,
    onColorChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onFocusClaimChanged: (Boolean) -> Unit = {},
) {
    var text by remember { mutableStateOf(rgbToHexText(color)) }
    var isError by remember { mutableStateOf(false) }
    // 마지막으로 이 필드와 동기된 RGB — 자기 발 commit 과 외부 색 변경 양쪽이 쓴다.
    val synced = remember { intArrayOf(color and 0x00FFFFFF) }
    // 외부 색 변경(프리셋 탭·HSV commit·절 재펼침)에만 텍스트를 재동기한다 — 자기 발 commit 은
    // synced 에 먼저 기록되므로 여기서 걸러져, commit 직후 프레임에 들어온 후속 편집이
    // 되돌아가지 않는다.
    remember(color) {
        val rgb = color and 0x00FFFFFF
        if (rgb != synced[0]) {
            synced[0] = rgb
            text = rgbToHexText(rgb)
            isError = false
        }
        rgb
    }
    val focusManager = LocalFocusManager.current

    OutlinedTextField(
        value = text,
        onValueChange = { newValue ->
            val filtered = newValue.uppercase().filter { it in '0'..'9' || it in 'A'..'F' }
            // 6자를 넘는 편집은 절사하지 않고 거부한다(필드 무변경) — 절사는 caret 중간
            // 삽입에서 사용자가 치지 않은 6자리를 만들어 그 값을 commit 하게 된다.
            if (filtered.length <= 6) {
                text = filtered
                isError = false
                val parsed = filtered.toRgbOrNull()
                if (parsed != null && parsed != synced[0]) {
                    synced[0] = parsed
                    onColorChanged(parsed)
                }
            }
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
        keyboardActions = KeyboardActions(onDone = {
            if (text.length != 6) isError = true
            focusManager.clearFocus()
        }),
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
