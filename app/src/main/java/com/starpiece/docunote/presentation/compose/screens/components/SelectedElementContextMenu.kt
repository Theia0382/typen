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
 * "상단 중앙 배치"의 3분할 SSoT(anchor 정의 · 좌표 산출 · 재기준+배치 분기)는 본 Composable 이
 * 직접 소유하지 않는다 — 이 Composable 은 anchor 좌표(1·2, 호출부가 산출한 값)를 그대로
 * [AnchoredContextMenuPopup] 에 전달만 하며, 그 골격이 3(재기준 + 배치 분기)을 [AnchorPositionProvider]
 * 로 합성한다. 분할의 전체 서술은 [AnchoredContextMenuPopup] KDoc 참조 — 텍스트 selection
 * context menu([TextContextMenu], editor Spec §24.4)도 같은 골격을 공유해 동일한 3분할을 재사용한다.
 *
 * @param anchorScreenPx 상단 anchor 의 viewport-local px 좌표 (캔버스 outer Box 국소 좌표).
 * @param actions 노출할 액션 목록. 도형은 [SelectedElementMenuAction.Delete] 단일 항목, 이미지는
 *   [SelectedElementMenuAction.Crop] + [SelectedElementMenuAction.Delete] 를 호출부가 구성한다.
 * @param onAction 액션 항목 tap 시 호출 (선택된 [SelectedElementMenuAction] 전달). Composable 은
 *   dispatch 를 직접 호출하지 않고 본 callback 으로 상위 hub 에 위임한다.
 * @param onDismiss Popup 자체 dismiss 요청 시 호출 — 밖 tap 은 `dismissOnClickOutside = true` 인
 *   호출부에서만 발생하고, 골격은 non-focusable 이라 back 은 팝업에 배달되지 않는다. 본 호출부는
 *   `dismissOnClickOutside = true` 를 전달하므로 밖 tap 이 이 콜백을 발화시킨다(현행 element 동작
 *   보존).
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
        dismissOnClickOutside = true,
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
