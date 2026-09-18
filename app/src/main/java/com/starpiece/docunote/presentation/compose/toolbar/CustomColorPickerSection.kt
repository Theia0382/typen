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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/**
 * 색상 팔레트 팝업 밖 인라인 커스텀 피커 절 — [HsvColorField](Hue 슬라이더 + SV 면)와
 * [HexColorField] 를 한 데 묶는다. 팝업([ColorPalettePopup])은 non-focusable 창이라 HEX 입력을
 * 지원할 수 없으므로, 편집 화면 콘텐츠 트리 안(이 절)으로 옮겨 focus 를 정상적으로 받는다.
 *
 * **수명** — [pickerRgb] 는 이 절이 화면에 떠 있는 구간 한정 임시 UI 상태다. [currentColor] 를
 * key 로 재정렬되므로, 절을 접었다 다시 펼치거나 외부에서 색이 바뀌면(팔레트 프리셋 클릭 등)
 * 조작 중이던 값이 폐기되고 새 base 에서 다시 시작한다(팝업 시절과 동일 의미론).
 *
 * **커밋** — `(customAlpha shl 24) or rgb` 로 합성해 [onColorSelected] 를 호출한다. commit
 * 후에도 절은 유지된다(연속 미세조정 허용, 닫기는 헤더의 접기 버튼 전용). 색상 코드 필드는
 * 유효 6자리가 되는 순간 commit 하고, 색 고르기 면은 제스처 종료마다 commit 한다 — 두 표면
 * 모두 확정 키 없이 조작 단위 종료 = commit 1회다.
 *
 * **열기/닫기** — 이 컴포저블 자신은 가시성을 소유하지 않는다(호출부
 * [ColorPaletteSelector] 가 `customPickerVisible` 로 제어). 헤더의 접기 버튼이 [onCollapse] 를
 * 호출할 뿐이다.
 *
 * @param currentColor 절이 (재)펼쳐질 때의 기준색 — 피커 초기값
 * @param customAlpha 커밋 RGB 에 합성할 alpha
 * @param onColorSelected 단일 커밋 콜백
 * @param onFocusClaimChanged HEX 필드의 편집형 양보(claim) 신호 — [HexColorField] 로 그대로 관통
 * @param onCollapse 절 헤더의 접기 버튼 콜백
 * @param modifier [Modifier]
 */
@Composable
internal fun CustomColorPickerSection(
    currentColor: Int,
    customAlpha: Int,
    onColorSelected: (Int) -> Unit,
    onFocusClaimChanged: (Boolean) -> Unit,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var pickerRgb by remember(currentColor) { mutableStateOf(currentColor and 0x00FFFFFF) }

    fun commitFromPicker(rgb: Int) {
        pickerRgb = rgb
        onColorSelected((customAlpha shl 24) or rgb)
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
            color = (customAlpha shl 24) or pickerRgb,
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
