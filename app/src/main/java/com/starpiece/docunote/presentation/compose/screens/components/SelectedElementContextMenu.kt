package com.starpiece.docunote.presentation.compose.screens.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.R
import com.starpiece.docunote.presentation.compose.screens.model.SelectedElementMenuAction

/**
 * 선택 element (도형 / 이미지) 위에 떠오르는 floating context menu.
 *
 * [AnchoredContextMenuPopup] 공용 골격 위에 `actions` 로 주입된 항목을 수직 스택으로 노출한다
 * (도형은 삭제 1개, 이미지는 자르기 + 삭제 2개를 호출부가 구성한다). 상태를 보유하지 않으며
 * (state hoisting) anchor 위치 · 항목 목록 · callback 만 외부에서 주입받는다 — 표시 여부 / 신호
 * SSoT 는 호출부 (controller) 가 관리한다.
 *
 * "상단 중앙 배치"는 세 지점이 분할 소유하는 SSoT 의 합성 결과다 (배치 정책 전체를 provider
 * 단독 소유로 서술하지 않는다 — 세로 gap 은 1 이 소유한다):
 * 1. **anchor 정의** (상·하 base 점 + zoom 비례 세로 gap, page-local EMU) — 선택 element
 *    기하(bounds + transform)에서 anchor 쌍을 산출하는 presentation 헬퍼
 * 2. **좌표 산출** (page-local EMU → viewport-local px, forward 2 회) — 호출부(EditorCanvas)
 * 3. **재기준 + 배치 분기** (원점 가산 · y 정규화 · 사다리 3분기 · 가로 중앙 정렬 · 양변 clamp) —
 *    [AnchorPositionProvider]
 *
 * @param anchorScreenPx 상단 anchor 의 viewport-local px 좌표 (캔버스 outer Box 국소 좌표).
 * @param actions 노출할 액션 목록. 도형은 [SelectedElementMenuAction.Delete] 단일 항목, 이미지는
 *   [SelectedElementMenuAction.Crop] + [SelectedElementMenuAction.Delete] 를 호출부가 구성한다.
 * @param onAction 액션 항목 tap 시 호출 (선택된 [SelectedElementMenuAction] 전달). Composable 은
 *   dispatch 를 직접 호출하지 않고 본 callback 으로 상위 hub 에 위임한다.
 * @param onDismiss Popup 밖 tap / back 등 dismiss 요청 시 호출.
 * @param modifier 컨테이너 [Modifier].
 * @param anchorBottomScreenPx 하단 anchor 의 viewport-local px 좌표. null 이면 세로 flip 배치를
 *   적용하지 않고 상단 anchor 기준으로만 배치한다.
 */
@Composable
fun SelectedElementContextMenu(
    anchorScreenPx: Offset,
    actions: List<SelectedElementMenuAction>,
    onAction: (SelectedElementMenuAction) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    anchorBottomScreenPx: Offset? = null
) {
    AnchoredContextMenuPopup(
        anchorScreenPx = anchorScreenPx,
        anchorBottomScreenPx = anchorBottomScreenPx,
        onDismiss = onDismiss,
        modifier = modifier
    ) {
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
