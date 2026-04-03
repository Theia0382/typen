package com.starpiece.docunote.presentation.compose.editor.model

/**
 * 선택된 요소(도형/이미지)의 드래그 조작 모드
 *
 * TextInput 모드에서 요소가 선택된 상태의 드래그를 분류합니다.
 * 드래그 시작점이 핸들 위인지, 요소 본체 위인지, 또는 요소 외부인지에 따라
 * 다른 조작 모드로 전환됩니다.
 *
 * 이전에 ShapeDragMode / ImageDragMode 두 개의 동일한 enum이 있었으나
 * DOCUNOTE-114 Stage 4에서 하나로 통합되었습니다.
 *
 * @see com.starpiece.docunote.presentation.compose.editor.ElementDragHandler
 * @see com.starpiece.docunote.presentation.compose.editor.EditorCanvas
 */
enum class ElementDragMode {
    /** 요소 조작 없음 (기본 텍스트 선택 동작 또는 다음 핸들러로 폴백) */
    NONE,
    /** 요소 본체 드래그 — move 콜백 호출 */
    MOVE,
    /** 리사이즈 핸들 드래그 — resize 콜백 호출 */
    RESIZE,
    /** 회전 핸들 드래그 — rotate 콜백 호출 */
    ROTATE
}
