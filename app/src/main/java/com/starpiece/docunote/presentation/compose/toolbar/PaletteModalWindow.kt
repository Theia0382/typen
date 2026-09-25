package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize

/**
 * 색상 팔레트의 두 팝업(스와치 그리드·커스텀 색 편집기)이 공유하는 창 골격 — 시그니처 스텁.
 *
 * 아직 창을 만들지 않고 [content] 를 그대로 인라인 호출한다 — 가드 RED 관측용 자리다.
 */
@Composable
internal fun PaletteModalWindow(
    onDismissRequest: () -> Unit,
    onFocusClaimChanged: (Boolean) -> Unit,
    content: @Composable () -> Unit,
) {
    content()
}

/**
 * 카드(스와치 그리드·커스텀 색 편집기)를 앵커에 붙여 배치할 오프셋을 구하는 순수 함수 —
 * 시그니처 스텁.
 *
 * @param anchor 앵커 사각형(콘텐츠 좌표, px)
 * @param card 카드 크기(px)
 * @param container 배치 가능 영역 크기(px)
 * @param verticalMarginPx 세로 여백(px)
 */
internal fun placePaletteCard(
    anchor: IntRect,
    card: IntSize,
    container: IntSize,
    verticalMarginPx: Int,
): IntOffset = IntOffset.Zero
