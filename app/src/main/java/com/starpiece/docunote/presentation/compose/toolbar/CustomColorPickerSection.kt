package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * 색상 팔레트 팝업 밖 인라인 커스텀 피커 절 — [HsvColorField](Hue 슬라이더 + SV 면)와
 * [HexColorField] 를 한 데 묶는다. 팝업([ColorPalettePopup])은 non-focusable 창이라 HEX 입력을
 * 지원할 수 없으므로, 편집 화면 콘텐츠 트리 안(이 절)으로 옮겨 focus 를 정상적으로 받는다.
 *
 * **수명** — [pickerRgb] 는 이 절이 화면에 떠 있는 구간 한정 임시 UI 상태다. [currentColor] 를
 * key 로 재정렬되므로, 절을 접었다 다시 펼치거나 외부에서 색이 바뀌면(팔레트 프리셋 클릭 등)
 * 조작 중이던 값이 폐기되고 새 base 에서 다시 시작한다(팝업 시절과 동일 의미론).
 *
 * **커밋** — 표면 알파 합성 산식 [composeSurfaceColor] 로 합성해 [onColorSelected] 를
 * 호출한다(미리보기 칩도 같은 산식). commit 후에도 절은 유지된다(연속 미세조정 허용 — commit 이
 * 절을 닫지 않는다). 색상 코드 필드는 유효 6자리가 되는 순간 commit 하고, 색 고르기 면은 제스처
 * 종료마다 commit 한다 — 두 표면 모두 확정 키 없이 조작 단위 종료 = commit 1회다.
 *
 * **열기/닫기** — 이 컴포저블 자신은 가시성을 소유하지 않는다(호출부
 * [ColorPaletteSelector] 가 `customPickerVisible` 로 제어). 사용자가 절을 닫는 수단은 헤더의
 * 접기 버튼([onCollapse] 호출)뿐이고, 호출부가 이 컴포저블 호출 자체를 그만두면(탭 전환·표면
 * 조건 해제·편집 화면 이탈) 절도 함께 사라진다 — 두 경우 모두 아래 최근 사용 색 기록의 "절
 * 닫힘" 이다.
 *
 * **최근 사용 색 기록** — 이 절이 열려 있는 동안의 마지막 커밋값 1건을 [onRecentColorRecorded]
 * 로 기록한다(커밋이 한 번도 없었으면 기록하지 않는다). 기록 지점은 두 곳이다:
 * 1. 이 컴포저블이 컴포지션을 떠날 때(`onDispose`) — 접기 버튼, 탭 전환, 표면 조건 해제(예:
 *    도형 채우기 해제) 등 호출부가 이 컴포저블 호출 자체를 그만두는 모든 경로가 결국 이
 *    한 사건으로 수렴한다. 트리거를 개별로 열거하지 않고 컴포저블 자신의 이탈 하나로 닫는
 *    이유는, 트리거를 늘릴 때마다 새 게이트가 기록을 누락할 수 있기 때문이다.
 * 2. 화면이 일시정지될 때(`ON_PAUSE`, 절은 열린 채 유지) — 절이 닫히지 않고 앱만 백그라운드로
 *    간 사이 프로세스가 회수되면 위 1) 의 `onDispose` 가 오지 않으므로, 그 이전에 미리
 *    기록해 둔다(전경 상태에서의 프로세스 강제 종료는 생명주기 신호 자체가 없어 이 방어선의
 *    범위 밖이다).
 *
 * 두 경로 모두 같은 값을 중복 기록할 수 있으나(예: `ON_PAUSE` 뒤 곧바로 접기), 기록 소비측이
 * 최신 값을 맨 앞으로 옮기는 정책이라 목록 결과에는 영향이 없다. 대기값은 [currentColor] 를
 * key 로 재키잉되지 않는다 — 이 절이 열린 채로 커밋 후 다른 프리셋을 눌러 [currentColor] 가
 * 바뀌어도(피커 base 만 재정렬될 뿐) 이미 커밋한 값의 기록 대기는 유지돼야 하기 때문이다.
 *
 * @param currentColor 절이 (재)펼쳐질 때의 기준색 — 피커 초기값
 * @param customAlpha 커밋 RGB 에 합성할 alpha
 * @param onColorSelected 단일 커밋 콜백
 * @param onFocusClaimChanged HEX 필드의 편집형 양보(claim) 신호 — [HexColorField] 로 그대로 관통
 * @param onRecentColorRecorded 절이 열려 있던 동안의 마지막 커밋 RGB 를 절 이탈·일시정지
 *   시점에 전달하는 콜백 (커밋이 없었으면 호출되지 않는다)
 * @param onCollapse 절 헤더의 접기 버튼 콜백
 * @param modifier [Modifier]
 */
@Composable
internal fun CustomColorPickerSection(
    currentColor: Int,
    customAlpha: Int,
    onColorSelected: (Int) -> Unit,
    onFocusClaimChanged: (Boolean) -> Unit,
    onRecentColorRecorded: (Int) -> Unit,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var pickerRgb by remember(currentColor) { mutableStateOf(currentColor and 0x00FFFFFF) }
    // 절 개방 동안의 마지막 커밋 RGB — currentColor 재키잉에 휩쓸리지 않도록 키 없이 remember.
    var pendingRecentColor by remember { mutableStateOf<Int?>(null) }
    val latestOnRecentColorRecorded by rememberUpdatedState(onRecentColorRecorded)

    fun commitFromPicker(rgb: Int) {
        pickerRgb = rgb
        pendingRecentColor = rgb
        onColorSelected(composeSurfaceColor(customAlpha, rgb))
    }

    // 컴포지션 이탈(접기·탭 전환·표면 조건 해제 등 전부가 이 한 사건으로 수렴) — 대기값이
    // 있으면 그 시점 기록한다.
    DisposableEffect(Unit) {
        onDispose {
            pendingRecentColor?.let(latestOnRecentColorRecorded)
        }
    }

    // 절이 열린 채 화면·앱이 일시정지되면(ON_PAUSE) 선기록한다 — AutoSaveEffect 의 생명주기
    // flush 와 같은 관용구.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                pendingRecentColor?.let(latestOnRecentColorRecorded)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("palettePicker-section"),
        verticalArrangement = Arrangement.spacedBy(ToolbarDimens.SwatchGridGap),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "사용자 지정 색",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            IconButton(onClick = onCollapse) {
                Icon(imageVector = Icons.Default.Close, contentDescription = "사용자 지정 색 닫기")
            }
        }
        SwatchVisual(
            color = composeSurfaceColor(customAlpha, pickerRgb),
            diameter = ToolbarDimens.SwatchVisualDiameter,
            drawOutline = true,
            // 미리보기 칩은 색-파생이 아닌 고정 의미 태그를 쓴다(1노드 1태그).
            modifier = Modifier.testTag("palettePicker-preview"),
            tag = null,
        )
        HsvColorField(
            color = pickerRgb,
            onColorChanged = ::commitFromPicker,
        )
        HexColorField(
            color = pickerRgb,
            onColorChanged = ::commitFromPicker,
            onFocusClaimChanged = onFocusClaimChanged,
        )
    }
}
