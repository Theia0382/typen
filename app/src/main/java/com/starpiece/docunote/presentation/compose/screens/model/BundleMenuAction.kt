package com.starpiece.docunote.presentation.compose.screens.model

/**
 * 올가미 묶음 선택 컨텍스트 메뉴의 항목 — 잘라내기 · 복사 · 삭제(editor Spec §38). 크기 조절 · 회전 · 겹침 순서는 묶음에 없다.
 */
enum class BundleMenuAction {
    /** 잘라내기 — 복사가 성공한 뒤 묶음을 지운다(Undo 하나). */
    Cut,

    /** 복사 — element 클립보드에 넣는다. */
    Copy,

    /** 삭제 — 묶음을 한 번에 지운다(Undo 하나). */
    Delete
}
