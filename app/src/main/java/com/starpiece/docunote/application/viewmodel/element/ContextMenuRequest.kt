package com.starpiece.docunote.application.viewmodel.element

import com.starpiece.docunote.domain.document.model.ElementId

/**
 * element context menu 요청 신호 (조작 컨트롤러에서 표시 레이어로의 단방향 신호).
 *
 * element 위 longpress 검출 시 [ElementTransformController.contextMenuRequest] StateFlow 로
 * emit 되는 value 타입입니다. context menu UI 표시 + 액션 dispatch 는 소비 측(EditorCanvas·EditorScreen)의 책임이며,
 * 본 타입은 "어느 element 에서 메뉴를 요청했는가" 만 전달합니다. 메뉴 배치 기하(anchor)는 소비측이
 * 이 id 로 선택 element SSoT(`selectedShapeElement`/`selectedImageElement`)를 조회해 그 element 의
 * bounds + transform 에서 직접 산출합니다 — 신호 자체는 기하를 싣지 않습니다.
 *
 * @property elementId context menu 대상 element 의 [ElementId].
 */
data class ContextMenuRequest(
    val elementId: ElementId
)
