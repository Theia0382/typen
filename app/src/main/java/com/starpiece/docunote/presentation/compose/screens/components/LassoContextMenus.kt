package com.starpiece.docunote.presentation.compose.screens.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import com.starpiece.docunote.R
import com.starpiece.docunote.presentation.compose.screens.model.BundleMenuAction

/**
 * 올가미 묶음 선택 위에 떠오르는 컨텍스트 메뉴 — 잘라내기 · 복사 · 삭제([BundleMenuAction]). [AnchoredContextMenuPopup] 골격을
 * 선택 element 메뉴와 같이 쓴다(상단 anchor 기본, 공간이 없으면 하단 anchor 로 뒤집는다). 밖을 누르면 닫힌다.
 *
 * @param anchorScreenPx 상단 anchor(viewport-local px).
 * @param anchorBottomScreenPx 하단 anchor(viewport-local px).
 * @param onAction 항목 실행.
 * @param onDismiss 밖 누름 닫기.
 */
@Composable
fun BundleContextMenu(
    anchorScreenPx: Offset,
    anchorBottomScreenPx: Offset?,
    onAction: (BundleMenuAction) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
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
        BundleMenuAction.entries.forEach { action ->
            ContextMenuItem(
                spec = action.menuItemSpec(),
                baseColor = when (action) {
                    BundleMenuAction.Delete -> destructiveColor
                    BundleMenuAction.Cut, BundleMenuAction.Copy -> surfaceColor
                },
                enabled = true,
                onClick = { onAction(action) }
            )
        }
    }
}

/**
 * 올가미 모드 손가락 길게 누르기의 붙여넣기 메뉴 — 항목 "붙여넣기" 하나, 누른 점 위에 뜬다. 밖을 누르면 닫힌다.
 *
 * @param anchorScreenPx 누른 점(viewport-local px).
 * @param onPaste 붙여넣기.
 * @param onDismiss 밖 누름 닫기.
 */
@Composable
fun LassoPasteMenu(
    anchorScreenPx: Offset,
    onPaste: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnchoredContextMenuPopup(
        anchorScreenPx = anchorScreenPx,
        anchorBottomScreenPx = anchorScreenPx,
        dismissOnClickOutside = true,
        onDismiss = onDismiss,
        modifier = modifier
    ) {
        ContextMenuItem(
            spec = ContextMenuItemSpec(Icons.Filled.ContentPaste, R.string.menu_paste, LassoContextMenuTestTags.PASTE_ITEM),
            baseColor = MaterialTheme.colorScheme.onSurface,
            enabled = true,
            onClick = onPaste
        )
    }
}

private fun BundleMenuAction.menuItemSpec(): ContextMenuItemSpec = when (this) {
    BundleMenuAction.Cut -> ContextMenuItemSpec(Icons.Filled.ContentCut, R.string.menu_cut, LassoContextMenuTestTags.CUT_ITEM)
    BundleMenuAction.Copy -> ContextMenuItemSpec(Icons.Filled.ContentCopy, R.string.menu_copy, LassoContextMenuTestTags.COPY_ITEM)
    BundleMenuAction.Delete -> ContextMenuItemSpec(Icons.Filled.Delete, R.string.menu_delete, LassoContextMenuTestTags.DELETE_ITEM)
}

/** [BundleContextMenu] · [LassoPasteMenu] 항목 노드 조회용 test tag. */
object LassoContextMenuTestTags {
    /** 묶음 잘라내기. */
    const val CUT_ITEM: String = "lasso_menu_cut"

    /** 묶음 복사. */
    const val COPY_ITEM: String = "lasso_menu_copy"

    /** 묶음 삭제. */
    const val DELETE_ITEM: String = "lasso_menu_delete"

    /** 올가미 붙여넣기. */
    const val PASTE_ITEM: String = "lasso_menu_paste"
}
