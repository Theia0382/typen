package com.starpiece.docunote.presentation.ui.viewstate

import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.document.model.TextAlignment

/**
 * 텍스트 서식 상태
 *
 * FormattingViewModel이 관리하는 상태 클래스입니다.
 *
 * @property currentFormat 현재 텍스트 서식
 * @property currentAlignment 현재 텍스트 정렬
 */
data class FormattingViewState(
    val currentFormat: SimpleTextFormat = SimpleTextFormat(),
    val currentAlignment: TextAlignment = TextAlignment.LEFT
)
