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
 * 셀렉터가 소유하고 [CustomColorPickerSection] 이 등록하는, 값을 보관하지 않는 재선택 통로.
 *
 * 팔레트에서 색을 다시 고르는 순간을 열린 절에 동기로 알린다 — 커밋이 호스트의 현재색을
 * 바꾸면 다음 컴포지션에서 피커 기준값이 그 새 색으로 다시 잡히므로, 커밋이 끝난 뒤에
 * 판정하면 방금까지 화면에 떠 있던 확정값을 더 이상 알 수 없다. 그래서 통지는 커밋보다
 * 먼저 온다.
 *
 * 리스너는 한 번에 하나만 유지한다(셀렉터당 절은 최대 하나) — [detach] 는 넘겨받은 참조가
 * 현재 등록된 리스너와 **같을 때만** 해제해, 등록·해제 순서가 어긋나도 다른 절의 리스너를
 * 실수로 지우지 않는다. 등록된 리스너가 없을 때 [notifyReselected] 는 아무 일도 하지 않는다
 * (절이 닫혀 있으면 폐기할 대기값도 없으므로 정합이다).
 */
internal class PaletteReselectionRelay {
    private var listener: ((Int) -> Unit)? = null

    /** 팔레트에서 [argb] 를 골랐음을 등록된 리스너에 동기로 알린다(RGB 로 정규화). */
    fun notifyReselected(argb: Int) {
        listener?.invoke(argb and 0x00FFFFFF)
    }

    /** [listener] 를 등록한다 — 셀렉터당 절은 최대 하나이므로 이전 리스너를 덮어쓴다. */
    fun attach(listener: (Int) -> Unit) {
        this.listener = listener
    }

    /** [listener] 가 현재 등록된 리스너와 참조가 같을 때만 해제한다. */
    fun detach(listener: (Int) -> Unit) {
        if (this.listener === listener) {
            this.listener = null
        }
    }
}

/**
 * 색상 팔레트 팝업 밖 인라인 커스텀 피커 절 — [HsvColorField](Hue 슬라이더 + SV 면)와
 * [HexColorField] 를 한 데 묶는다. 팝업([ColorPalettePopup])은 non-focusable 창이라 HEX 입력을
 * 지원할 수 없으므로, 편집 화면 콘텐츠 트리 안(이 절)으로 옮겨 focus 를 정상적으로 받는다.
 *
 * **수명** — [pickerRgb] 는 이 절이 화면에 떠 있는 구간 한정 임시 UI 상태다. [currentColor] 를
 * key 로 재정렬되므로, 절을 접었다 다시 펼치거나 외부에서 색이 바뀌면(팔레트 프리셋 클릭 등)
 * 조작 중이던 값이 폐기되고 새 base 에서 다시 시작한다(팝업 시절과 동일 의미론). 이는 피커가
 * 보이는 값의 재정렬이며, 기록 대기값은 이 재정렬로 바뀌지 않는다(대기값의 폐기는 아래 "재선택
 * 폐기" 조건에서만 일어난다).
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
 * 최신 값을 맨 앞으로 옮기는 정책이라 목록 결과에는 영향이 없다.
 *
 * **재선택 폐기** — [reselectionRelay] 로 통지되는 팔레트 재선택(인라인 프리셋·팝업 그리드·
 * 최근 사용 색 행)이, 이 절이 방금 확정한 값을 아직 보여주고 있는 동안 그 값과 **다른** RGB 를
 * 고르면, 대기값을 비워 두 기록 지점 모두 그 값을 더 이상 기록하지 않는다(같은 RGB 를 고르면
 * 비우지 않는다). 대기값은 [currentColor] 를 key 로 재키잉되지 않는다 — 이 절이 열린 채로
 * 커밋하면 그 값이 [onColorSelected] 를 거쳐 [currentColor] 로 되먹여지는데, 대기값이 매번 새로
 * 만들어지면 자기 커밋의 되먹임만으로 방금 쓴 대기값이 사라지기 때문이다(재키잉 없는 대기값이
 * 이 되먹임을 견딘다). 이 절은 색이 바뀐 이유(대상 전환·펜 종류 전환·실행 취소·서식 의도 해제·
 * 대상 삭제 등)를 구별할 수 없으므로, 팔레트 재선택이 아닌 다른 경로로 [currentColor] 가
 * 바뀌었을 때는 대기값을 그대로 둔다 — 그 결과 화면에서 이미 사라진 확정값이 절이 닫힐 때
 * 기록될 수 있다.
 *
 * @param currentColor 절이 (재)펼쳐질 때의 기준색 — 피커 초기값
 * @param customAlpha 커밋 RGB 에 합성할 alpha
 * @param onColorSelected 단일 커밋 콜백
 * @param onFocusClaimChanged HEX 필드의 편집형 양보(claim) 신호 — [HexColorField] 로 그대로 관통
 * @param onRecentColorRecorded 절이 열려 있던 동안의 마지막 커밋 RGB — 팔레트 재선택으로
 *   대기에서 빠지지 않았다면 — 를 절 이탈·일시정지 시점에 전달하는 콜백 (커밋이 없었거나
 *   재선택으로 폐기됐으면 호출되지 않는다)
 * @param reselectionRelay 셀렉터가 소유하고 이 절이 리스너를 등록하는 재선택 통로 — 절은
 *   등록·해제만 하고 소유하지 않는다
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
    reselectionRelay: PaletteReselectionRelay,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 상태 객체를 이름으로 들고 있는 이유는 재선택 리스너(첫 컴포지션에서 한 번만 등록)가,
    // currentColor 가 바뀔 때마다 새로 만들어지는 이 객체의 첫 인스턴스가 아니라 "현재"
    // 인스턴스를 읽게 하기 위함이다(아래 홀더 경유).
    val pickerRgbState = remember(currentColor) { mutableStateOf(currentColor and 0x00FFFFFF) }
    var pickerRgb by pickerRgbState
    // 재선택 리스너가 재구성 없이 최신 pickerRgb 값을 직접 읽기 위한 홀더.
    val latestPickerRgbState by rememberUpdatedState(pickerRgbState)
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

    // 팔레트 재선택 통지 — 대기값이 있고, 지금 피커가 그 값을 보여 주고 있으며, 고른 RGB 가
    // 다르면 대기값을 비운다(플래그가 아니라 값 자체를 비워, 다음 커밋이 새 대기값을 쓸 수
    // 있게 한다).
    DisposableEffect(reselectionRelay) {
        val listener: (Int) -> Unit = { chosenRgb ->
            val pending = pendingRecentColor
            if (pending != null && latestPickerRgbState.value == pending && chosenRgb != pending) {
                pendingRecentColor = null
            }
        }
        reselectionRelay.attach(listener)
        onDispose { reselectionRelay.detach(listener) }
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
