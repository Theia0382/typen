package com.starpiece.docunote.application.viewmodel.element

import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.layout.model.PointEMU

/**
 * element context menu 요청 신호 (E3 → E4 단방향 신호).
 *
 * element 위 longpress 검출 시 [ElementTransformController.contextMenuRequest] StateFlow 로
 * emit 되는 value 타입입니다. context menu UI 표시 + 액션 dispatch 는 별도 영역(E4)의 책임
 * 이며, 본 타입은 "어느 element 의 어느 anchor 에서 메뉴를 요청했는가" 만 전달합니다.
 *
 * @property elementId context menu 대상 element 의 [ElementId].
 * @property anchor 메뉴 anchor 위치 (Page-local EMU) — Popup 위치 결정 source.
 */
data class ContextMenuRequest(
    val elementId: ElementId,
    val anchor: PointEMU
)
