package com.starpiece.docunote.presentation.compose.screens

import com.starpiece.docunote.application.viewmodel.text.TextContextMenuRequest
import com.starpiece.docunote.presentation.compose.screens.model.TextContextMenuAction

/**
 * [TextContextMenuRequest] 종류에 대응하는 텍스트 context menu 노출 항목을 산출한다.
 *
 * [TextContextMenuRequest.Selection] 은 복사 + 붙여넣기, [TextContextMenuRequest.Caret] 은
 * 붙여넣기 단독이며, 두 경우 모두 클립보드 상태와 무관하게 붙여넣기 항목을 목록에서 제거하지
 * 않는다 — 클립보드가 비어 있을 때의 처분은 [isTextContextMenuActionEnabled] 가 별도로 산출하는
 * 활성 여부로 표현된다("노출 = 실동작" 원칙이 "활성 항목 = 실동작" 으로 정밀화된 형태이며, 이
 * 정밀화에 따라 [TextContextMenuRequest.Caret] 메뉴는 클립보드 상태와 무관하게 항상 표출된다).
 *
 * editor Spec §24.4 — 종류별 항목 계약의 구현.
 */
internal fun resolveTextContextMenuActions(kind: TextContextMenuRequest): List<TextContextMenuAction> =
    when (kind) {
        TextContextMenuRequest.Selection ->
            listOf(TextContextMenuAction.Copy, TextContextMenuAction.Paste)
        TextContextMenuRequest.Caret ->
            listOf(TextContextMenuAction.Paste)
    }

/**
 * 텍스트 context menu 항목별 실행 가능 여부 — 복사는 항상 활성이고, 붙여넣기는 [canPaste] 를
 * 그대로 반영한다.
 *
 * 이 값이 [com.starpiece.docunote.presentation.compose.screens.components.TextContextMenu] 의
 * `isActionEnabled` 술어로 전달되어, 클립보드에 텍스트 MIME 타입 데이터가 없을 때 붙여넣기
 * 항목을 흐리게 표시 + tap 무시로 처분한다(항목 제거가 아니다).
 *
 * editor Spec §24.4 — "종류별 항목과 활성 여부" 조항의 활성 술어 산출부.
 */
internal fun isTextContextMenuActionEnabled(
    action: TextContextMenuAction,
    canPaste: Boolean
): Boolean = when (action) {
    TextContextMenuAction.Copy -> true
    TextContextMenuAction.Paste -> canPaste
}
