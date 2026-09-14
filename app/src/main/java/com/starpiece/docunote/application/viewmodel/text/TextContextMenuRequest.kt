package com.starpiece.docunote.application.viewmodel.text

/**
 * 텍스트 컨텍스트 메뉴 요청 신호 — 종류만 싣고 기하는 싣지 않는다.
 *
 * 메뉴 배치 기하(anchor)는 소비측이 표시 시점에 별도로 산출한다 (element context menu 신호
 * [com.starpiece.docunote.application.viewmodel.element.ContextMenuRequest] 와 동형 원칙).
 *
 * editor Spec §24.4 — 종류별 항목 계약의 입력 식별자.
 */
sealed interface TextContextMenuRequest {

    /** 비-collapsed 선택 위 메뉴 — 잘라내기·복사·붙여넣기·전체 선택·삭제 항목을 갖는다(editor Spec §24.4). */
    data object Selection : TextContextMenuRequest

    /** 영-길이 범위(단어 부재) — caret 위 붙여넣기·전체 선택 메뉴(editor Spec §24.4). */
    data object Caret : TextContextMenuRequest
}
