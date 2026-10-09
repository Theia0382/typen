package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/** 카드 콘텐츠 내부 여백 — 그리드 카드와 커스텀 색 편집 카드([CustomColorPickerPopup])가 공유한다. */
internal val PopupContentPadding = 12.dp

/** 전체 팔레트 그리드 열 수 — 그리드 행 분할([ColorPalettePopup])과 [PopupContentWidth] 산식이 공유한다. */
private const val PopupGridColumns = 4

/**
 * 팝업 **콘텐츠** 폭 — 4×[ToolbarDimens.SwatchTouchSlot] + 3×[ToolbarDimens.SwatchGridGap] = 216dp.
 *
 * 그리드 4열이 클램프 없이 들어가야 하는 폭이다. `Modifier.size`/`width` 는 incoming constraints
 * 가 이기는(= 초과분을 클램프하는) 의미론이므로, 이 값을 바깥 폭으로 잡고 안쪽에 패딩을 주면
 * 4번째 열이 `216 − 2×패딩 − 3×(48+8)` 로 눌린다. 패딩은 반드시 이 폭 **바깥**에 더한다
 * ([PopupOuterWidth]).
 */
private val PopupContentWidth =
    ToolbarDimens.SwatchTouchSlot * PopupGridColumns + ToolbarDimens.SwatchGridGap * (PopupGridColumns - 1)

/**
 * 카드 콘텐츠 Column 의 실제 폭 — 콘텐츠 폭 + 좌우 패딩. 커스텀 색 편집 카드
 * ([CustomColorPickerPopup])도 같은 폭을 써서, 한 창 안에서 카드를 바꿔도 같은 자리 · 같은 폭이다.
 */
internal val PopupOuterWidth = PopupContentWidth + PopupContentPadding * 2

/**
 * 색상 선택 카드 콘텐츠 — 스와치 그리드([ColorButton]) + 최근 사용 색 행([RecentColorRow],
 * 있을 때만) + "사용자 지정…" 항목을 담는다. 창 성질(focus·dim·바깥 탭 닫기·`Back`·`Esc`·
 * 일시정지 닫힘·배치)은 이 컴포저블이 아니라 호출부가 감싸는 [PaletteModalWindow] 가 전담한다
 * — 이 컴포저블 자신은 창을 만들지 않는 카드 콘텐츠일 뿐이다.
 *
 * **구성** ([PopupContentWidth] = 216dp 콘텐츠 폭 Column, testTag `"palettePopup-content"` 는
 * 외곽 Column 에 붙어 콘텐츠 + 좌우 패딩을 합친 [PopupOuterWidth] 를 그대로 잰다):
 * 1. 전체 팔레트 그리드 — 4열 × 48dp 슬롯, `spacedBy(8dp)`, [SwatchTagScheme.POPUP] 태그.
 *    탭 1회로 [onColorSelected] 호출(1탭 커밋 — 확정 단계를 두지 않는다). 닫힘은 호출부가
 *    이 콜백 안에서 [PaletteModalWindow] 의 `onDismissRequest` 를 함께 부른다.
 * 2. 최근 사용 색 행 ([recentSwatches] 가 비어 있지 않을 때만, [RecentColorRow]) — 탭은
 *    [onRecentSwatchSelected] (그리드와 같은 1탭 커밋, 닫힘도 호출부 책임). 이 행의 존재
 *    여부와 무관하게 카드 폭은 [PopupOuterWidth] 로 고정이다 — 최근 색 개수가 늘어도 카드가
 *    넓어지지 않는다(행 자체가 좁은 슬롯으로 콘텐츠 폭 안에 들어간다).
 * 3. "사용자 지정…" 항목 — 탭하면 [onCustomPickerRequested] 를 호출한다. 호출부가 같은 창
 *    안에서 이 카드를 [CustomColorPickerPopup] 로 교체한다(창 추가·제거 없음).
 * 4. "스포이드" 항목 ([onEyedropperRequested] 가 있을 때만, 선행 아이콘 `Icons.Filled.Colorize`) —
 *    탭하면 [onEyedropperRequested] 를 호출한다. 호출부가 같은 창 안에서 이 카드를 [EyedropperCard]
 *    로 교체한다.
 *
 * @param palette 전체 프리셋 팔레트
 * @param currentColor 현재 색 (프리셋 그리드·최근 행 선택 판정 기준). `null` 이면 혼합(현재 색 없음) —
 *   어느 스와치도 선택 표시하지 않는다
 * @param onColorSelected 단일 커밋 콜백 — 그리드 탭은 alpha 그대로 전달
 * @param onCustomPickerRequested "사용자 지정…" 항목 탭 콜백 — 호출부가 같은 창 안에서 카드를
 *   교체한다
 * @param recentSwatches 이 표면에 보일 최근 사용 색 합성 ARGB 목록 (호출부가
 *   `visibleRecentSwatches` 로 이미 필터링한 값) — 비어 있으면 행이 렌더되지 않는다
 * @param surfaceTag 최근 행 스와치의 testTag 한정자 — [RecentColorRow] 로 그대로 전달
 * @param onRecentSwatchSelected 최근 행 탭 콜백 — 합성 ARGB 값 그대로 전달
 * @param modifier [Modifier]
 * @param onEyedropperRequested "스포이드" 항목 탭 콜백 — null 이면 항목을 그리지 않는다
 */
@Composable
internal fun ColorPalettePopup(
    palette: List<Int>,
    currentColor: Int?,
    onColorSelected: (Int) -> Unit,
    onCustomPickerRequested: () -> Unit,
    recentSwatches: List<Int>,
    surfaceTag: String,
    onRecentSwatchSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onEyedropperRequested: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .testTag("palettePopup-content")
            .width(PopupOuterWidth)
            .padding(PopupContentPadding),
        verticalArrangement = Arrangement.spacedBy(ToolbarDimens.SwatchGridGap),
    ) {
        Column(
            modifier = Modifier.selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(ToolbarDimens.SwatchGridGap),
        ) {
            palette.chunked(PopupGridColumns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(ToolbarDimens.SwatchGridGap)) {
                    row.forEach { swatchColor ->
                        ColorButton(
                            color = swatchColor,
                            selected = swatchColor == currentColor,
                            onClick = { onColorSelected(swatchColor) },
                            tagScheme = SwatchTagScheme.POPUP,
                        )
                    }
                }
            }
        }

        if (recentSwatches.isNotEmpty()) {
            RecentColorRow(
                swatches = recentSwatches,
                currentColor = currentColor,
                surfaceTag = surfaceTag,
                onSwatchSelected = onRecentSwatchSelected,
            )
        }

        DropdownMenuItem(
            text = { Text("사용자 지정…") },
            onClick = onCustomPickerRequested,
            modifier = Modifier.testTag("palettePicker-custom"),
        )

        if (onEyedropperRequested != null) {
            DropdownMenuItem(
                text = { Text("스포이드") },
                onClick = onEyedropperRequested,
                leadingIcon = { Icon(imageVector = Icons.Filled.Colorize, contentDescription = null) },
                modifier = Modifier.testTag("palettePicker-eyedropper"),
            )
        }
    }
}
