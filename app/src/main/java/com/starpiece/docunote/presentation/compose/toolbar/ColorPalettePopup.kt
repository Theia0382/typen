package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties

/** 팝업 콘텐츠 내부 여백. */
private val PopupContentPadding = 12.dp

/**
 * 팝업 **콘텐츠** 폭 — 4×[ToolbarDimens.SwatchTouchSlot] + 3×[ToolbarDimens.SwatchGridGap] = 216dp.
 *
 * 그리드 4열이 클램프 없이 들어가야 하는 폭이다. `Modifier.size`/`width` 는 incoming constraints
 * 가 이기는(= 초과분을 클램프하는) 의미론이므로, 이 값을 바깥 폭으로 잡고 안쪽에 패딩을 주면
 * 4번째 열이 `216 − 2×패딩 − 3×(48+8)` 로 눌린다. 패딩은 반드시 이 폭 **바깥**에 더한다
 * ([PopupOuterWidth]).
 */
private val PopupContentWidth = ToolbarDimens.SwatchTouchSlot * 4 + ToolbarDimens.SwatchGridGap * 3

/** 팝업 Column 의 실제 폭 — 콘텐츠 폭 + 좌우 패딩. */
private val PopupOuterWidth = PopupContentWidth + PopupContentPadding * 2

/**
 * 색상 선택 팝업 — material3 `DropdownMenu`(raw content) 채택 (§2.2.3).
 *
 * 앵커 상대 위치·전이 애니메이션을 자동 획득하고(KISS), `PopupProperties(focusable = true)`
 * 로 HEX 입력을 지원한다. 팝업은 별도 window 라 208dp 패널 폭 측정 제약 밖이다.
 *
 * **구성** ([PopupContentWidth] = 216dp 콘텐츠 폭 Column):
 * 1. 전체 팔레트 그리드 — 4열 × 48dp 슬롯, `spacedBy(8dp)`, [SwatchTagScheme.POPUP] 태그.
 *    탭 1회로 [onColorSelected] + [onDismissRequest] (1탭 커밋 — P13).
 * 2. (D12 확장점) — DOCUNOTE-241 "최근 사용 색" 행이 얹힐 위치. 별도 API 선구현 없음
 *    (YAGNI) — Column 절 삽입만으로 확장 가능한 평면 구조.
 * 3. 커스텀 피커 — 현재 조작색 미리보기 칩 + [HsvColorField] + [HexColorField]. 커밋 시
 *    `(customAlpha shl 24) or rgb` 로 합성한다(P12) — commit 후에도 팝업은 유지된다(연속
 *    미세조정 허용, dismiss 는 외곽 탭/back).
 *
 * 커스텀 절의 `pickerRgb` 는 팝업 개방 구간 한정 임시 UI 상태다 — 도메인·커밋 상태가 아니며
 * [currentColor] 를 key 로 재정렬된다(외부에서 색이 바뀌면 조작 중이던 값을 폐기).
 *
 * @param expanded 팝업 가시 여부 — 상태 소유자는 호출부([ColorPaletteSelector])다
 * @param onDismissRequest 외곽 탭·back 등 dismiss 요청 콜백
 * @param palette 전체 프리셋 팔레트
 * @param currentColor 현재 색 (프리셋 그리드 선택 판정 기준 + 커스텀 피커 초기값)
 * @param onColorSelected 단일 커밋 콜백 — 그리드 탭은 alpha 그대로, 커스텀 피커는 [customAlpha] 합성
 * @param customAlpha 커스텀 피커 산출 RGB 에 합성할 alpha (HIGHLIGHTER 표면 0x80)
 * @param modifier `DropdownMenu` 에 전달되는 [Modifier]
 */
@Composable
internal fun ColorPalettePopup(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    palette: List<Int>,
    currentColor: Int,
    onColorSelected: (Int) -> Unit,
    customAlpha: Int,
    modifier: Modifier = Modifier,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = true),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .width(PopupOuterWidth)
                .padding(PopupContentPadding),
            verticalArrangement = Arrangement.spacedBy(ToolbarDimens.SwatchGridGap),
        ) {
            Column(
                modifier = Modifier.selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(ToolbarDimens.SwatchGridGap),
            ) {
                palette.chunked(4).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(ToolbarDimens.SwatchGridGap)) {
                        row.forEach { swatchColor ->
                            ColorButton(
                                color = swatchColor,
                                selected = swatchColor == currentColor,
                                onClick = {
                                    onColorSelected(swatchColor)
                                    onDismissRequest()
                                },
                                tagScheme = SwatchTagScheme.POPUP,
                            )
                        }
                    }
                }
            }

            // D12 확장점 — 최근 사용 색 행이 여기 삽입될 수 있다 (DOCUNOTE-241, 선구현 0).

            var pickerRgb by remember(currentColor) { mutableStateOf(currentColor and 0x00FFFFFF) }

            fun commitFromPicker(rgb: Int) {
                pickerRgb = rgb
                onColorSelected((customAlpha shl 24) or rgb)
            }

            Column(verticalArrangement = Arrangement.spacedBy(ToolbarDimens.SwatchGridGap)) {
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
                )
            }
        }
    }
}
