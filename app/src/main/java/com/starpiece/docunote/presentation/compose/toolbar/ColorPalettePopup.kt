package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties

/** 팝업 콘텐츠 내부 여백. */
private val PopupContentPadding = 12.dp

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

/** 팝업 Column 의 실제 폭 — 콘텐츠 폭 + 좌우 패딩. */
private val PopupOuterWidth = PopupContentWidth + PopupContentPadding * 2

/**
 * 색상 선택 팝업 — material3 `DropdownMenu`(raw content) 채택.
 *
 * 앵커 상대 위치·전이 애니메이션을 자동 획득하고(KISS), `PopupProperties(focusable = false)`
 * 로 창이 IME 타깃을 가져가지 않게 한다 — 편집 화면이 IME 를 계속 소유해 스와치 탭·프리셋
 * 선택 중에도 문서 편집 세션이 끊기지 않는다. 팝업은 별도 window 라 208dp 패널 폭 측정
 * 제약 밖이다.
 *
 * **구성** ([PopupContentWidth] = 216dp 콘텐츠 폭 Column, testTag `"palettePopup-content"` 는
 * 외곽 Column 에 붙어 콘텐츠 + 좌우 패딩을 합친 [PopupOuterWidth] 를 그대로 잰다):
 * 1. 전체 팔레트 그리드 — 4열 × 48dp 슬롯, `spacedBy(8dp)`, [SwatchTagScheme.POPUP] 태그.
 *    탭 1회로 [onColorSelected] + [onDismissRequest] (1탭 커밋 — 확정 단계를 두지 않는다).
 * 2. 최근 사용 색 행 ([recentSwatches] 가 비어 있지 않을 때만, [RecentColorRow]) — 탭은
 *    [onRecentSwatchSelected] + [onDismissRequest] (그리드와 같은 1탭 커밋). 이 행의 존재
 *    여부와 무관하게 팝업 폭은 [PopupOuterWidth] 로 고정이다 — 최근 색 개수가 늘어도 팝업이
 *    넓어지지 않는다(행 자체가 좁은 슬롯으로 콘텐츠 폭 안에 들어간다).
 * 3. "사용자 지정…" 항목 — 탭하면 [onCustomPickerRequested] 를 호출한다. 커스텀 피커
 *    (Hue/SV/HEX)는 이 팝업이 아니라 호출부가 펼치는 인라인 절
 *    ([CustomColorPickerSection])에 있다 — non-focusable 창은 HEX 입력을 받을 수 없기
 *    때문이다.
 *
 * @param expanded 팝업 가시 여부 — 상태 소유자는 호출부([ColorPaletteSelector])다
 * @param onDismissRequest 외곽 탭·back 등 dismiss 요청 콜백
 * @param palette 전체 프리셋 팔레트
 * @param currentColor 현재 색 (프리셋 그리드·최근 행 선택 판정 기준)
 * @param onColorSelected 단일 커밋 콜백 — 그리드 탭은 alpha 그대로 전달
 * @param onCustomPickerRequested "사용자 지정…" 항목 탭 콜백 — 호출부가 팝업을 닫고 인라인
 *   절을 펼친다
 * @param recentSwatches 이 표면에 보일 최근 사용 색 합성 ARGB 목록 (호출부가
 *   `visibleRecentSwatches` 로 이미 필터링한 값) — 비어 있으면 행이 렌더되지 않는다
 * @param surfaceTag 최근 행 스와치의 testTag 한정자 — [RecentColorRow] 로 그대로 전달
 * @param onRecentSwatchSelected 최근 행 탭 콜백 — 합성 ARGB 값 그대로 전달
 * @param modifier `DropdownMenu` 에 전달되는 [Modifier]
 */
@Composable
internal fun ColorPalettePopup(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    palette: List<Int>,
    currentColor: Int,
    onColorSelected: (Int) -> Unit,
    onCustomPickerRequested: () -> Unit,
    recentSwatches: List<Int>,
    surfaceTag: String,
    onRecentSwatchSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = false),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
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

            if (recentSwatches.isNotEmpty()) {
                RecentColorRow(
                    swatches = recentSwatches,
                    currentColor = currentColor,
                    surfaceTag = surfaceTag,
                    onSwatchSelected = { argb ->
                        onRecentSwatchSelected(argb)
                        onDismissRequest()
                    },
                )
            }

            DropdownMenuItem(
                text = { Text("사용자 지정…") },
                onClick = onCustomPickerRequested,
                modifier = Modifier.testTag("palettePicker-custom"),
            )
        }
    }
}
