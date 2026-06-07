package com.starpiece.docunote.presentation.compose.screens.model

/**
 * 선택 element (도형 / 이미지) context menu 가 노출하는 액션 모델.
 *
 * 선택된 element 위 long-press 로 떠오르는 context menu 의 항목 1종을 표현한다. 현재 범위는
 * 삭제 (delete) 단일 액션이며, 복제 (duplicate) · 스타일 (style) 은 본 메뉴에 포함하지 않는다.
 *
 * 텍스트 편집용 `ContextMenuAction` (Cut/Copy/Paste/ApplyFormat) 과는 별개의 신규 모델로,
 * 양자는 서로 다른 도메인 (선택 element vs 텍스트 selection) 을 다루므로 재활용하지 않는다
 * (SRP — 단일 책임).
 */
enum class SelectedElementMenuAction {

    /** 선택 element 삭제 — owner page 의 overlay 에서 제거 + 선택 해제. */
    Delete
}
