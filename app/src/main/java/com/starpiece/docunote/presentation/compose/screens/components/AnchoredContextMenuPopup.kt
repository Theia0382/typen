package com.starpiece.docunote.presentation.compose.screens.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

/**
 * anchor 기반 floating context menu 의 항목-불가지 골격.
 *
 * [Popup] + [AnchorPositionProvider](배치) + [Surface](Material 3 카드 표면) + [Column](항목 수직
 * 스택)을 합성한 공용 골격으로, 항목 렌더는 [content] slot 으로 호출부에 위임한다 — 선택
 * element(도형 / 이미지) context menu 와 텍스트 selection context menu 가 배치·표면 정책을
 * 중복 정의하지 않고 이 골격을 공유한다(DRY).
 *
 * 상태를 보유하지 않으며(state hoisting) anchor 위치 · callback 만 외부에서 주입받는다 — 표시
 * 여부 / 신호 SSoT 는 호출부(controller)가 관리한다.
 *
 * @param anchorScreenPx 상단 anchor 의 viewport-local px 좌표 (캔버스 outer Box 국소 좌표).
 * @param anchorBottomScreenPx 하단 anchor 의 viewport-local px 좌표. null 이면 세로 flip 배치를
 *   적용하지 않고 상단 anchor 기준으로만 배치한다.
 * @param onDismiss Popup 밖 tap / back 등 dismiss 요청 시 호출.
 * @param modifier 카드 표면([Surface])에 적용할 [Modifier].
 * @param content 카드 내부에 수직 스택으로 렌더할 항목들([ColumnScope] 안에서 emit).
 */
@Composable
internal fun AnchoredContextMenuPopup(
    anchorScreenPx: Offset,
    anchorBottomScreenPx: Offset?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val positionProvider = remember(anchorScreenPx, anchorBottomScreenPx) {
        AnchorPositionProvider(anchorScreenPx, anchorBottomScreenPx)
    }

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        Surface(
            modifier = modifier,
            shape = MaterialTheme.shapes.medium,
            tonalElevation = 3.dp,
            shadowElevation = 6.dp,
            color = MaterialTheme.colorScheme.surface
        ) {
            // 다중 항목을 수직 스택으로 배치한다 — Column 없이 Surface 에 직접 emit 하면 항목이
            // 동일 위치에 겹쳐 히트 판정이 마지막 항목으로 쏠린다.
            Column(content = content)
        }
    }
}
