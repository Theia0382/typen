package com.starpiece.docunote.presentation.compose.screens.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.R
import com.starpiece.docunote.presentation.compose.screens.model.TextContextMenuAction

/**
 * 텍스트 selection / caret 위에 떠오르는 floating context menu.
 *
 * [AnchoredContextMenuPopup] 공용 골격 위에 `actions` 로 주입된 항목(잘라내기 / 복사 / 붙여넣기 /
 * 전체 선택 / 삭제)을 수직 스택으로 노출한다. 항목의 실행 가능 여부는 [isActionEnabled] 술어가 결정한다 — 붙여넣기 가능한
 * 텍스트 클립이 host 에 없을 때(host 술어 판정, 산식은 호출부 소관) 붙여넣기 항목을 목록에서
 * 제거하지 않고 **흐리게 표시 + 탭 무시**로 처분하는 정책(붙여넣기 항목은 언제나 노출) 때문에,
 * "노출할 항목" 과 "실행 가능한 항목" 이 분리된다. 항목을 제거하는 대신 비활성화하는 이유: 클립보드가
 * 비어 항목이 사라지고 다시 나타나는 목록 크기 변화보다, 항상 같은 자리에 있되 흐려지는 편이
 * 사용자가 다음 조작을 예측하기 쉽다.
 *
 * [SelectedElementContextMenu] 와 마찬가지로 상태를 보유하지 않으며(state hoisting) anchor
 * 위치 · 항목 목록 · 활성 술어 · callback 만 외부에서 주입받는다.
 *
 * editor Spec §24.4 — 텍스트 컨텍스트 메뉴 계약(종류별 항목 · 배치 3분할 재사용 · 표출 게이트)의
 * 구현.
 *
 * @param anchorScreenPx 상단 anchor 의 viewport-local px 좌표 (캔버스 outer Box 국소 좌표).
 * @param actions 노출할 액션 목록. 선택 영역 위에서는 잘라내기 + 복사 + 붙여넣기 + 전체 선택 +
 *   삭제, caret 위에서는 붙여넣기 + 전체 선택이 호출부가 구성하는 전형이다.
 * @param onAction 활성 상태인 액션 항목 tap 시 호출 (선택된 [TextContextMenuAction] 전달).
 *   비활성 항목은 tap 이 무시되어 호출되지 않는다. Composable 은 dispatch 를 직접 호출하지 않고
 *   본 callback 으로 상위 hub 에 위임한다.
 * @param onDismiss Popup 자체 dismiss 요청 시 호출 — 밖 tap 은 `dismissOnClickOutside = true` 인
 *   호출부에서만 발생하고, 골격은 non-focusable 이라 back 은 팝업에 배달되지 않는다. 본 호출부는
 *   `dismissOnClickOutside = false` 를 전달하므로 이 콜백은 실질적으로 발화하지 않는다 — 소거
 *   권한은 앱 상태(selection)가 전적으로 소유한다.
 * @param modifier 컨테이너 [Modifier].
 * @param anchorBottomScreenPx 하단 anchor 의 viewport-local px 좌표. null 이면 세로 flip 배치를
 *   적용하지 않고 상단 anchor 기준으로만 배치한다.
 * @param isActionEnabled 항목별 실행 가능 여부 술어. 기본값은 전 항목 활성(`{ true }`) — 클립보드
 *   상태에 따른 붙여넣기 비활성화는 호출부가 이 술어로 내려보낸다.
 */
@Composable
fun TextContextMenu(
    anchorScreenPx: Offset,
    actions: List<TextContextMenuAction>,
    onAction: (TextContextMenuAction) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    anchorBottomScreenPx: Offset? = null,
    isActionEnabled: (TextContextMenuAction) -> Boolean = { true }
) {
    AnchoredContextMenuPopup(
        anchorScreenPx = anchorScreenPx,
        anchorBottomScreenPx = anchorBottomScreenPx,
        dismissOnClickOutside = false,
        onDismiss = onDismiss,
        modifier = modifier
    ) {
        actions.forEach { action ->
            val enabled = isActionEnabled(action)
            when (action) {
                TextContextMenuAction.Cut -> CutMenuItem(
                    enabled = enabled,
                    onClick = { onAction(TextContextMenuAction.Cut) }
                )
                TextContextMenuAction.Copy -> CopyMenuItem(
                    enabled = enabled,
                    onClick = { onAction(TextContextMenuAction.Copy) }
                )
                TextContextMenuAction.Paste -> PasteMenuItem(
                    enabled = enabled,
                    onClick = { onAction(TextContextMenuAction.Paste) }
                )
                TextContextMenuAction.SelectAll -> SelectAllMenuItem(
                    enabled = enabled,
                    onClick = { onAction(TextContextMenuAction.SelectAll) }
                )
                TextContextMenuAction.Delete -> DeleteMenuItem(
                    enabled = enabled,
                    onClick = { onAction(TextContextMenuAction.Delete) }
                )
            }
        }
    }
}

/**
 * 항목 활성 여부에 따른 content color — Material 3 disabled content alpha(0.38) 를 적용한다.
 * [CopyMenuItem] / [PasteMenuItem] 내부 전용.
 */
@Composable
private fun textContextMenuItemColor(enabled: Boolean): Color =
    if (enabled) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = TEXT_CONTEXT_MENU_DISABLED_ALPHA)
    }

/**
 * 잘라내기 메뉴 항목 (아이콘 + 라벨). [TextContextMenu] 내부 전용.
 *
 * @param enabled false 면 흐리게 표시되고 tap 이 무시된다([TextButton] 의 `enabled` 가 클릭
 *   처리를 차단 — 별도 no-op 래핑 불필요). 선택 영역 메뉴 갈래는 항상 비-collapsed 선택을
 *   전제하므로 실제로는 항상 활성으로 호출된다.
 */
@Composable
private fun CutMenuItem(enabled: Boolean, onClick: () -> Unit) {
    val color = textContextMenuItemColor(enabled)
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.testTag(TextContextMenuTestTags.CUT_ITEM)
    ) {
        Icon(
            imageVector = Icons.Filled.ContentCut,
            contentDescription = null,
            tint = color
        )
        Text(
            text = stringResource(id = R.string.menu_cut),
            color = color,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}

/**
 * 복사 메뉴 항목 (아이콘 + 라벨). [TextContextMenu] 내부 전용.
 *
 * @param enabled false 면 흐리게 표시되고 tap 이 무시된다([TextButton] 의 `enabled` 가 클릭
 *   처리를 차단 — 별도 no-op 래핑 불필요).
 */
@Composable
private fun CopyMenuItem(enabled: Boolean, onClick: () -> Unit) {
    val color = textContextMenuItemColor(enabled)
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.testTag(TextContextMenuTestTags.COPY_ITEM)
    ) {
        Icon(
            imageVector = Icons.Filled.ContentCopy,
            contentDescription = null,
            tint = color
        )
        Text(
            text = stringResource(id = R.string.menu_copy),
            color = color,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}

/**
 * 붙여넣기 메뉴 항목 (아이콘 + 라벨). [TextContextMenu] 내부 전용.
 *
 * @param enabled false 면 흐리게 표시되고 tap 이 무시된다([TextButton] 의 `enabled` 가 클릭
 *   처리를 차단 — 별도 no-op 래핑 불필요). 붙여넣기 가능한 텍스트 클립이 host 에 없을 때(host
 *   술어 판정) 호출부가 `false` 를 내려보낸다.
 */
@Composable
private fun PasteMenuItem(enabled: Boolean, onClick: () -> Unit) {
    val color = textContextMenuItemColor(enabled)
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.testTag(TextContextMenuTestTags.PASTE_ITEM)
    ) {
        Icon(
            imageVector = Icons.Filled.ContentPaste,
            contentDescription = null,
            tint = color
        )
        Text(
            text = stringResource(id = R.string.menu_paste),
            color = color,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}

/**
 * 전체 선택 메뉴 항목 (아이콘 + 라벨). [TextContextMenu] 내부 전용.
 *
 * 선택 시작점(collapsed 면 커서)의 표시 페이지 텍스트 전체를 선택한다(editor Spec §24.8).
 *
 * @param enabled false 면 흐리게 표시되고 tap 이 무시된다([TextButton] 의 `enabled` 가 클릭
 *   처리를 차단 — 별도 no-op 래핑 불필요). 표시 페이지에 선택할 텍스트가 없거나 이미 전부
 *   선택돼 있으면 호출부가 `false` 를 내려보낸다.
 */
@Composable
private fun SelectAllMenuItem(enabled: Boolean, onClick: () -> Unit) {
    val color = textContextMenuItemColor(enabled)
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.testTag(TextContextMenuTestTags.SELECT_ALL_ITEM)
    ) {
        Icon(
            imageVector = Icons.Filled.SelectAll,
            contentDescription = null,
            tint = color
        )
        Text(
            text = stringResource(id = R.string.menu_select_all),
            color = color,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}

/**
 * 삭제 메뉴 항목 (아이콘 + 라벨). [TextContextMenu] 내부 전용.
 *
 * @param enabled false 면 흐리게 표시되고 tap 이 무시된다([TextButton] 의 `enabled` 가 클릭
 *   처리를 차단 — 별도 no-op 래핑 불필요). 선택 영역 메뉴 갈래는 항상 비-collapsed 선택을
 *   전제하므로 실제로는 항상 활성으로 호출된다.
 */
@Composable
private fun DeleteMenuItem(enabled: Boolean, onClick: () -> Unit) {
    val color = textContextMenuItemColor(enabled)
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.testTag(TextContextMenuTestTags.DELETE_ITEM)
    ) {
        Icon(
            imageVector = Icons.Filled.Delete,
            contentDescription = null,
            tint = color
        )
        Text(
            text = stringResource(id = R.string.menu_delete),
            color = color,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}

/** Material 3 disabled content 의 표준 alpha 값. */
private const val TEXT_CONTEXT_MENU_DISABLED_ALPHA = 0.38f

/**
 * [TextContextMenu] 항목 노드 조회용 test tag.
 */
object TextContextMenuTestTags {
    /**
     * 잘라내기 메뉴 항목([CutMenuItem]) 태그.
     */
    const val CUT_ITEM: String = "text_context_menu_cut"

    /**
     * 복사 메뉴 항목([CopyMenuItem]) 태그.
     */
    const val COPY_ITEM: String = "text_context_menu_copy"

    /**
     * 붙여넣기 메뉴 항목([PasteMenuItem]) 태그.
     */
    const val PASTE_ITEM: String = "text_context_menu_paste"

    /**
     * 전체 선택 메뉴 항목([SelectAllMenuItem]) 태그.
     */
    const val SELECT_ALL_ITEM: String = "text_context_menu_select_all"

    /**
     * 삭제 메뉴 항목([DeleteMenuItem]) 태그.
     */
    const val DELETE_ITEM: String = "text_context_menu_delete"
}
