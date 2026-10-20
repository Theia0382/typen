package com.starpiece.docunote.presentation.compose.screens.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FlipToBack
import androidx.compose.material.icons.filled.FlipToFront
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import com.starpiece.docunote.R
import com.starpiece.docunote.presentation.compose.screens.model.SelectedElementMenuAction
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentCopy

/**
 * 선택 element (도형 / 이미지) 위에 떠오르는 floating context menu.
 *
 * [AnchoredContextMenuPopup] 공용 골격 위에 `actions` 로 주입된 항목을 수직 스택으로 노출한다
 * (도형은 잘라내기 · 복사 + 순서 4항목 + 삭제, 이미지는 잘라내기 · 복사 + 자르기 + 순서 4항목 + 삭제를 호출부가 구성한다 —
 * [com.starpiece.docunote.presentation.compose.screens.model.selectedElementMenuActionsFor]).
 * 항목의 실행 가능 여부는 [isActionEnabled] 술어가 결정한다 — 순서 4항목은 대상이 겹침 층 안에서
 * 그 방향으로 더 옮길 곳이 없거나([com.starpiece.docunote.domain.document.enabledReorders]) 조작
 * 중(자르기 세션 포함)이면 흐리게 표시 + 탭 무시로 처분한다([TextContextMenu] 의 "노출 항목과
 * 실행 가능 항목 분리" 정책과 동형).
 * 상태를 보유하지 않으며(state hoisting) anchor 위치 · 항목 목록 · 활성 술어 · callback 만
 * 외부에서 주입받는다 — 표시 여부 / 신호 SSoT 는 호출부 (controller) 가 관리한다.
 *
 * "상단 중앙 배치"의 3분할 SSoT(anchor 정의 · 좌표 산출 · 재기준+배치 분기)는 본 Composable 이
 * 직접 소유하지 않는다 — 이 Composable 은 anchor 좌표(1·2, 호출부가 산출한 값)를 그대로
 * [AnchoredContextMenuPopup] 에 전달만 하며, 그 골격이 3(재기준 + 배치 분기)을 [AnchorPositionProvider]
 * 로 합성한다. 분할의 전체 서술은 [AnchoredContextMenuPopup] KDoc 참조 — 텍스트 selection
 * context menu([TextContextMenu], editor Spec §24.4)도 같은 골격을 공유해 동일한 3분할을 재사용한다.
 *
 * @param anchorScreenPx 상단 anchor 의 viewport-local px 좌표 (캔버스 outer Box 국소 좌표).
 * @param actions 노출할 액션 목록 — 종류별 구성은 호출부가
 *   [com.starpiece.docunote.presentation.compose.screens.model.selectedElementMenuActionsFor] 로 정한다.
 * @param onAction 활성 상태인 액션 항목 tap 시 호출 (선택된 [SelectedElementMenuAction] 전달).
 *   비활성 항목은 tap 이 무시되어 호출되지 않는다. Composable 은 dispatch 를 직접 호출하지 않고
 *   본 callback 으로 상위 hub 에 위임한다.
 * @param onDismiss Popup 자체 dismiss 요청 시 호출 — 밖 tap 은 `dismissOnClickOutside = true` 인
 *   호출부에서만 발생하고, 골격은 non-focusable 이라 back 은 팝업에 배달되지 않는다. 본 호출부는
 *   `dismissOnClickOutside = true` 를 전달하므로 밖 tap 이 이 콜백을 발화시킨다(현행 element 동작
 *   보존).
 * @param modifier 컨테이너 [Modifier].
 * @param anchorBottomScreenPx 하단 anchor 의 viewport-local px 좌표. null 이면 세로 flip 배치를
 *   적용하지 않고 상단 anchor 기준으로만 배치한다.
 * @param isActionEnabled 항목별 실행 가능 여부 술어. 기본값은 전 항목 활성(`{ true }`) —
 *   순서 항목의 겹침 층 경계 비활성화는 호출부가 이 술어로 내려보낸다
 *   ([com.starpiece.docunote.presentation.compose.screens.model.isEnabledFor]).
 */
@Composable
fun SelectedElementContextMenu(
    anchorScreenPx: Offset,
    actions: List<SelectedElementMenuAction>,
    onAction: (SelectedElementMenuAction) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    anchorBottomScreenPx: Offset? = null,
    isActionEnabled: (SelectedElementMenuAction) -> Boolean = { true }
) {
    AnchoredContextMenuPopup(
        anchorScreenPx = anchorScreenPx,
        anchorBottomScreenPx = anchorBottomScreenPx,
        dismissOnClickOutside = true,
        onDismiss = onDismiss,
        modifier = modifier
    ) {
        val surfaceColor = MaterialTheme.colorScheme.onSurface
        val destructiveColor = MaterialTheme.colorScheme.error
        actions.forEach { action ->
            ContextMenuItem(
                spec = action.menuItemSpec(),
                baseColor = when (action) {
                    SelectedElementMenuAction.Delete -> destructiveColor
                    SelectedElementMenuAction.Cut,
                    SelectedElementMenuAction.Copy,
                    SelectedElementMenuAction.Crop,
                    SelectedElementMenuAction.BringToFront,
                    SelectedElementMenuAction.BringForward,
                    SelectedElementMenuAction.SendBackward,
                    SelectedElementMenuAction.SendToBack -> surfaceColor
                },
                enabled = isActionEnabled(action),
                onClick = { onAction(action) }
            )
        }
    }
}

/**
 * 선택 element 메뉴 액션의 표시 어휘.
 *
 * - 잘라내기 · 복사 — element 클립보드 경로다. 항상 활성이다
 * - 자르기 — 이미지 crop 편집 진입의 보조 경로다. [SelectedElementMenuAction.isEnabledFor] 상 항상 활성이다
 * - 맨 앞으로 · 앞으로 — 대상이 이미 겹침 층의 맨 위(합성 순서상 마지막)일 때 호출부가 비활성으로 내려보낸다
 * - 뒤로 · 맨 뒤로 — 대상이 이미 겹침 층의 맨 아래(합성 순서상 처음)일 때 호출부가 비활성으로 내려보낸다
 * - 삭제 — [SelectedElementMenuAction.isEnabledFor] 상 항상 활성이며, 파괴적 동작이라 `error` 색으로 그린다
 */
private fun SelectedElementMenuAction.menuItemSpec(): ContextMenuItemSpec = when (this) {
    SelectedElementMenuAction.Cut ->
        ContextMenuItemSpec(Icons.Filled.ContentCut, R.string.menu_cut, SelectedElementContextMenuTestTags.CUT_ITEM)
    SelectedElementMenuAction.Copy ->
        ContextMenuItemSpec(Icons.Filled.ContentCopy, R.string.menu_copy, SelectedElementContextMenuTestTags.COPY_ITEM)
    SelectedElementMenuAction.Crop ->
        ContextMenuItemSpec(Icons.Filled.Crop, R.string.menu_crop, SelectedElementContextMenuTestTags.CROP_ITEM)
    SelectedElementMenuAction.BringToFront ->
        ContextMenuItemSpec(Icons.Filled.FlipToFront, R.string.menu_bring_to_front, SelectedElementContextMenuTestTags.BRING_TO_FRONT_ITEM)
    SelectedElementMenuAction.BringForward ->
        ContextMenuItemSpec(Icons.Filled.KeyboardArrowUp, R.string.menu_bring_forward, SelectedElementContextMenuTestTags.BRING_FORWARD_ITEM)
    SelectedElementMenuAction.SendBackward ->
        ContextMenuItemSpec(Icons.Filled.KeyboardArrowDown, R.string.menu_send_backward, SelectedElementContextMenuTestTags.SEND_BACKWARD_ITEM)
    SelectedElementMenuAction.SendToBack ->
        ContextMenuItemSpec(Icons.Filled.FlipToBack, R.string.menu_send_to_back, SelectedElementContextMenuTestTags.SEND_TO_BACK_ITEM)
    SelectedElementMenuAction.Delete ->
        ContextMenuItemSpec(Icons.Filled.Delete, R.string.menu_delete, SelectedElementContextMenuTestTags.DELETE_ITEM)
}

/**
 * [SelectedElementContextMenu] 항목 노드 조회용 test tag.
 */
object SelectedElementContextMenuTestTags {
    /** 잘라내기 메뉴 항목([SelectedElementMenuAction.Cut]) 태그. */
    const val CUT_ITEM: String = "selected_element_menu_cut"

    /** 복사 메뉴 항목([SelectedElementMenuAction.Copy]) 태그. */
    const val COPY_ITEM: String = "selected_element_menu_copy"

    /** 자르기 메뉴 항목([SelectedElementMenuAction.Crop]) 태그. */
    const val CROP_ITEM: String = "selected_element_menu_crop"

    /** "맨 앞으로" 메뉴 항목([SelectedElementMenuAction.BringToFront]) 태그. */
    const val BRING_TO_FRONT_ITEM: String = "selected_element_menu_bring_to_front"

    /** "앞으로" 메뉴 항목([SelectedElementMenuAction.BringForward]) 태그. */
    const val BRING_FORWARD_ITEM: String = "selected_element_menu_bring_forward"

    /** "뒤로" 메뉴 항목([SelectedElementMenuAction.SendBackward]) 태그. */
    const val SEND_BACKWARD_ITEM: String = "selected_element_menu_send_backward"

    /** "맨 뒤로" 메뉴 항목([SelectedElementMenuAction.SendToBack]) 태그. */
    const val SEND_TO_BACK_ITEM: String = "selected_element_menu_send_to_back"

    /** 삭제 메뉴 항목([SelectedElementMenuAction.Delete]) 태그. */
    const val DELETE_ITEM: String = "selected_element_menu_delete"
}
