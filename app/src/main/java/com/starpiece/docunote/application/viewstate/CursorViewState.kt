package com.starpiece.docunote.application.viewstate

import com.starpiece.docunote.domain.layout.model.DocumentPosition
import com.starpiece.docunote.presentation.compose.selection.SelectionState

/**
 * 커서 및 선택 영역 상태
 *
 * CursorViewModel이 관리하는 상태 클래스입니다.
 *
 * @property cursorPosition 현재 커서 위치
 * @property selectionState 현재 선택 영역 상태
 */
data class CursorViewState(
    val cursorPosition: DocumentPosition? = null,
    val selectionState: SelectionState? = null
)
