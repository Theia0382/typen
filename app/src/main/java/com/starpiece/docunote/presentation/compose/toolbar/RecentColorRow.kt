package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * 최근 사용 색 행 전용 터치 슬롯 — 팝업 콘텐츠 폭(216dp, [ToolbarDimens.SwatchTouchSlot] 4열 +
 * [ToolbarDimens.SwatchGridGap] 3칸)을 그대로 유지한 채 6개를 한 행에 배치하기 위해, 그리드·
 * 인라인이 공유하는 48dp 슬롯 대신 쓰는 예외 치수다 (216dp / 6 = 36dp, 간격 0 — [ColorButton]
 * 의 터치 슬롯 파라미터화로 성립).
 */
private val RecentSwatchTouchSlot = 36.dp

/** 최근 사용 색 행 전용 시각 원 지름 — 36dp 슬롯 안에서 outline 여백을 남기는 크기. */
private val RecentSwatchVisualDiameter = 28.dp

/** 최근 사용 색 행 스와치 사이 간격 — 슬롯 자체가 폭 216dp 를 흡수하므로 추가 간격을 두지 않는다. */
private val RecentSwatchGap = 0.dp

/**
 * 팔레트 팝업 표면에 노출할 색을 표면 알파로 합성한다 — 커스텀 피커의 커밋값·미리보기 칩과
 * 최근 사용 색 행의 표시·중복 필터·탭 커밋이 공유하는 단일 합성 산식이다.
 *
 * @param customAlpha 이 표면이 쓰는 alpha (형광펜류는 반투명, 그 외 불투명)
 * @param rgb 24bit RGB (`0x00RRGGBB` — 상위 8bit 는 무시한다)
 * @return `(customAlpha shl 24) or (rgb and 0x00FFFFFF)`
 */
internal fun composeSurfaceColor(customAlpha: Int, rgb: Int): Int =
    (customAlpha shl 24) or (rgb and 0x00FFFFFF)

/**
 * 앱 전역 최근 사용 색 목록(RGB)을 한 표면의 팔레트 팝업에 보일 합성 스와치 목록으로 바꾼다.
 *
 * 저장은 표면 무관 RGB 목록 하나이지만 표시는 표면마다 다르다 — 각 항목을 이 표면의
 * [customAlpha] 로 합성한 뒤, 그 합성값이 이미 이 표면의 [palette] 안에 있으면 제외한다(같은
 * 색이 그리드와 최근 행에 동시에 뜨지 않게 한다). 순서는 [recentRgb] 의 순서(최신 우선)를
 * 그대로 보존하고, 개수 상한은 이 함수의 관심사가 아니다(호출부가 이미 상한이 걸린 목록을
 * 넘긴다).
 *
 * @param recentRgb 최근 사용 RGB 목록 (최신 우선, 24bit)
 * @param palette 이 표면의 전체 프리셋 팔레트 (합성 ARGB 값)
 * @param customAlpha 이 표면이 쓰는 alpha
 * @return 이 표면에 보일 합성 ARGB 목록 (순서 보존, 표면 팔레트 중복 제외)
 */
internal fun visibleRecentSwatches(
    recentRgb: List<Int>,
    palette: List<Int>,
    customAlpha: Int,
): List<Int> {
    val paletteSet = palette.toSet()
    return recentRgb
        .map { composeSurfaceColor(customAlpha, it) }
        .filter { it !in paletteSet }
}

/**
 * 팔레트 팝업의 전체 그리드와 "사용자 지정…" 항목 사이에 놓이는 최근 사용 색 행.
 *
 * [swatches] 가 비어 있을 때 이 컴포저블 자체를 호출하지 않는 것은 호출부
 * ([ColorPalettePopup])의 계약이다 — 행도 라벨도 없다.
 *
 * 슬롯은 그리드·인라인이 공유하는 48dp 가 아니라 36dp 다 — 팝업 콘텐츠 폭(216dp)을 그대로
 * 유지한 채 6개를 한 행에 넣기 위한 예외([ColorButton] 의 터치 슬롯 파라미터화로 성립). 간격은
 * 0(슬롯 자체가 폭을 흡수), 시각 원은 28dp.
 *
 * @param swatches 이 표면에 보일 합성 ARGB 목록 ([visibleRecentSwatches] 산출값, 순서 보존)
 * @param currentColor 현재 색 — 합성값이 정확히 일치하는 스와치만 선택 표시. `null`(혼합)이면 선택 표시 없음
 * @param surfaceTag 태그 한정자 — 같은 색이 다른 표면의 최근 행에도 뜰 수 있어 testTag 충돌을
 *   막는다 ([SwatchTagScheme.RECENT] 참조)
 * @param onSwatchSelected 탭 콜백 — 합성 ARGB 값 그대로 전달한다 (커밋·목록 갱신은 호출부 책임)
 */
@Composable
internal fun RecentColorRow(
    swatches: List<Int>,
    currentColor: Int?,
    surfaceTag: String,
    onSwatchSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(ToolbarDimens.SwatchGridGap),
    ) {
        Text(
            text = "최근 사용 색",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(RecentSwatchGap),
        ) {
            swatches.forEach { swatch ->
                ColorButton(
                    color = swatch,
                    selected = swatch == currentColor,
                    onClick = { onSwatchSelected(swatch) },
                    touchSlot = RecentSwatchTouchSlot,
                    visualDiameter = RecentSwatchVisualDiameter,
                    tagScheme = SwatchTagScheme.RECENT,
                    tagQualifier = surfaceTag,
                )
            }
        }
    }
}
