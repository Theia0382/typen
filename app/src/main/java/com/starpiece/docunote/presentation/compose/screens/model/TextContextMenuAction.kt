package com.starpiece.docunote.presentation.compose.screens.model

/**
 * 텍스트 selection / caret 위 long-press 로 떠오르는 context menu 가 노출하는 액션 모델.
 *
 * 선택 element(도형 / 이미지) context menu 용 [SelectedElementMenuAction] 과는 별개의 모델로,
 * 양자는 서로 다른 도메인(텍스트 selection vs 선택 element)을 다루므로 재활용하지 않는다
 * (SRP — 단일 책임, [SelectedElementMenuAction] 의 동일 명문 참조).
 *
 * editor Spec §24.4 — 종류별 항목 계약이 나열하는 액션 모델.
 */
enum class TextContextMenuAction {

    /** 선택된 텍스트를 시스템 클립보드로 복사. */
    Copy,

    /** 클립보드 내용을 현재 커서 위치(또는 선택 영역)에 붙여넣기. */
    Paste
}
