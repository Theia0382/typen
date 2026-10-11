package com.starpiece.docunote.presentation.compose.screens

import com.starpiece.docunote.application.viewmodel.element.ContextMenuRequest
import com.starpiece.docunote.application.viewmodel.text.TextContextMenuRequest
import com.starpiece.docunote.presentation.compose.screens.model.TextContextMenuAction

/**
 * [TextContextMenuRequest] 종류에 대응하는 텍스트 context menu 노출 항목을 산출한다.
 *
 * [TextContextMenuRequest.Selection] 은 잘라내기 + 복사 + 붙여넣기 + 전체 선택 + 삭제
 * (AOSP Editor 순서 Cut→Copy→Paste→Select all 을 따르고 비표준 항목 삭제는 말미에 유지),
 * [TextContextMenuRequest.Caret] 은 붙여넣기 + 전체 선택이며, 두 경우 모두 클립보드 상태와
 * 무관하게 붙여넣기 항목을 목록에서 제거하지 않는다 — 클립보드가 비어 있을 때의 처분은
 * [isTextContextMenuActionEnabled] 가 별도로 산출하는 활성 여부로 표현된다("노출 = 실동작"
 * 원칙이 "활성 항목 = 실동작" 으로 정밀화된 형태이며, 이 정밀화에 따라
 * [TextContextMenuRequest.Caret] 메뉴는 클립보드 상태와 무관하게 항상 표출된다). 전체 선택은
 * 선택이 없어도 표시 페이지 텍스트를 세울 수 있으므로 [TextContextMenuRequest.Caret] 갈래에도
 * 노출된다(editor Spec §24.8).
 *
 * editor Spec §24.4 — 종류별 항목 계약의 구현.
 */
internal fun resolveTextContextMenuActions(kind: TextContextMenuRequest): List<TextContextMenuAction> =
    when (kind) {
        TextContextMenuRequest.Selection ->
            listOf(
                TextContextMenuAction.Cut,
                TextContextMenuAction.Copy,
                TextContextMenuAction.Paste,
                TextContextMenuAction.SelectAll,
                TextContextMenuAction.Delete
            )
        TextContextMenuRequest.Caret ->
            listOf(TextContextMenuAction.Paste, TextContextMenuAction.SelectAll)
    }

/**
 * 텍스트 context menu 항목별 실행 가능 여부 — 잘라내기 · 복사 · 삭제는 항상 활성이고, 붙여넣기는
 * [canPaste], 전체 선택은 [canSelectAll] 을 그대로 반영한다.
 *
 * 이 값이 [com.starpiece.docunote.presentation.compose.screens.components.TextContextMenu] 의
 * `isActionEnabled` 술어로 전달되어, host 술어(판정 산식의 소유자는
 * [com.starpiece.docunote.presentation.compose.screens.editor.SystemTextClipboardHost.canPaste])가 false 일 때
 * 붙여넣기 항목을, [canSelectAll] 이 false 일 때(도메인 술어 산식의 소유자는
 * [com.starpiece.docunote.domain.editor.EditorEngine.canSelectPageText])는 전체 선택 항목을
 * 흐리게 표시 + tap 무시로 처분한다(항목 제거가 아니다). 잘라내기 · 삭제는
 * [TextContextMenuRequest.Selection] 갈래에서만 노출되고 그 갈래는 항상 비-collapsed 선택을
 * 전제하므로("활성 항목 = 실동작" 원칙이 그대로 성립), 두 항목은 클립보드 상태와 무관하게 항상
 * 활성이다.
 *
 * editor Spec §24.4 — "종류별 항목과 활성 여부" 조항의 활성 술어 산출부.
 */
internal fun isTextContextMenuActionEnabled(
    action: TextContextMenuAction,
    canPaste: Boolean,
    canSelectAll: Boolean
): Boolean = when (action) {
    TextContextMenuAction.Cut -> true
    TextContextMenuAction.Copy -> true
    TextContextMenuAction.Paste -> canPaste
    TextContextMenuAction.SelectAll -> canSelectAll
    TextContextMenuAction.Delete -> true
}

/**
 * 텍스트 context menu 렌더용 신호 — 선택 element context menu 신호가 non-null 인 동안 텍스트
 * 신호를 `null` 로 하향해, 화면에 텍스트 메뉴와 element 메뉴 Popup 이 동시에 표출되는 상태를
 * 배제한다(element 우선).
 *
 * element 우선은 새 정책이 아니다 — element 선택 전이 시 텍스트 selection·메뉴를 소거하는
 * [EditorScreen] 의 effect 와 element hit 를 텍스트보다 먼저 판정하는 `EditorInputLayer` 의
 * 히트 사다리가 이미 같은 방향이며, 이 함수는 그 방향을 렌더 판정에서 구조화한 것이다.
 *
 * [com.starpiece.docunote.presentation.compose.screens.model.resolveSelectedElementDeleteTarget]
 * 과 같은 형태로, 두 신호를 함께 받아 판정을 함수 안에 완결한다 — Compose 에 의존하지 않는 순수
 * 함수라 JVM 단위 테스트가 Compose host 없이 직접 도달할 수 있다(SRP — 판정 분리, 테스트
 * 가능성).
 *
 * 이 하향은 **렌더 판정 1곳**에만 놓인다 — 항목 산출([resolveTextContextMenuActions]), 활성
 * 술어([isTextContextMenuActionEnabled]), back 소비 판정은 모두 원 신호([textRequest])를 그대로
 * 본다.
 *
 * editor Spec §24.4 표출 게이트 6번 — 화면 hub 상호배제의 구현.
 *
 * @param textRequest 텍스트 context menu 원 신호.
 * @param elementRequest 선택 element context menu 통합 신호(도형 / 이미지 병합값).
 * @return [elementRequest] 가 non-null 이면 항상 `null`, 아니면 [textRequest] 그대로.
 */
internal fun resolveRenderedTextContextMenuRequest(
    textRequest: TextContextMenuRequest?,
    elementRequest: ContextMenuRequest?
): TextContextMenuRequest? = if (elementRequest != null) null else textRequest
