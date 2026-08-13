package com.starpiece.docunote.presentation.compose.screens.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.starpiece.docunote.R
import com.starpiece.docunote.presentation.compose.screens.model.SelectedElementMenuAction
import kotlin.math.roundToInt

/**
 * 선택 element (도형 / 이미지) 위에 떠오르는 floating context menu.
 *
 * [androidx.compose.ui.window.Popup] 기반의 floating 메뉴로, 단일 액션 (삭제) 항목을 노출한다.
 * 상태를 보유하지 않으며 (state hoisting) anchor 위치와 callback 만 외부에서 주입받는다 —
 * 표시 여부 / 신호 SSoT 는 호출부 (controller) 가 관리한다.
 *
 * anchor 좌표 변환 (page-local EMU -> viewport-local px) 은 호출부가 수행하며, 본 Composable 은
 * 이미 viewport-local pixel 로 환산된 [anchorScreenPx] 만 받아 Popup 위치로 사용한다 (메뉴 내부
 * 수동 좌표 산식 0).
 *
 * @param anchorScreenPx 메뉴를 띄울 viewport-local px anchor (캔버스 outer Box 국소 좌표).
 * @param actions 노출할 액션 목록. 도형은 [SelectedElementMenuAction.Delete] 단일 항목, 이미지는
 *   [SelectedElementMenuAction.Crop] + [SelectedElementMenuAction.Delete] 를 호출부가 구성한다.
 * @param onAction 액션 항목 tap 시 호출 (선택된 [SelectedElementMenuAction] 전달). Composable 은
 *   dispatch 를 직접 호출하지 않고 본 callback 으로 상위 hub 에 위임한다.
 * @param onDismiss Popup 밖 tap / back 등 dismiss 요청 시 호출.
 * @param modifier 컨테이너 [Modifier].
 */
@Composable
fun SelectedElementContextMenu(
    anchorScreenPx: Offset,
    actions: List<SelectedElementMenuAction>,
    onAction: (SelectedElementMenuAction) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val positionProvider = remember(anchorScreenPx) {
        AnchorPositionProvider(anchorScreenPx)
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
            // 다중 항목 (자르기 + 삭제) 을 수직 스택으로 배치한다 — Column 없이 Surface 에 직접
            // emit 하면 항목이 동일 위치에 겹쳐 히트 판정이 마지막 항목으로 쏠린다.
            Column {
                actions.forEach { action ->
                    when (action) {
                        SelectedElementMenuAction.Crop -> CropMenuItem(
                            onClick = { onAction(SelectedElementMenuAction.Crop) }
                        )
                        SelectedElementMenuAction.Delete -> DeleteMenuItem(
                            onClick = { onAction(SelectedElementMenuAction.Delete) }
                        )
                    }
                }
            }
        }
    }
}

/**
 * 자르기 메뉴 항목 (아이콘 + 라벨). [SelectedElementContextMenu] 내부 전용. 이미지 crop 편집
 * 진입의 보조 경로다.
 */
@Composable
private fun CropMenuItem(onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Icon(
            imageVector = Icons.Filled.Crop,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = stringResource(id = R.string.menu_crop),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}

/**
 * 삭제 메뉴 항목 (아이콘 + 라벨). [SelectedElementContextMenu] 내부 전용.
 */
@Composable
private fun DeleteMenuItem(onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Icon(
            imageVector = Icons.Filled.Delete,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error
        )
        Text(
            text = stringResource(id = R.string.menu_delete),
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}

/**
 * [anchorScreenPx] 를 Popup 좌상단 기준점으로 사용하는 [PopupPositionProvider].
 *
 * anchor 는 호출부가 산출한 viewport-local px([anchorScreenPx])를 변환 없이 window 좌표로 그대로
 * 소비한다 — [anchorBounds] 는 사용하지 않는다. 이 때문에 원점 오차(세로 = 밴드 [상태바 인셋 +
 * AppBar 64dp], 가로 = start systemBars 인셋 + 썸네일 패널 폭)가 존재한다 (좌표 산식 자체는 본
 * Composable 범위 밖).
 */
private class AnchorPositionProvider(
    private val anchorScreenPx: Offset
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset = IntOffset(
        x = anchorScreenPx.x.roundToInt(),
        y = anchorScreenPx.y.roundToInt()
    )
}
