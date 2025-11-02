package com.starpiece.docunote.presentation.ui.viewstate

/**
 * 텍스트 입력 상태
 *
 * TextInputViewModel이 관리하는 상태 클래스입니다.
 *
 * @property composingText Composing 텍스트 (한글 입력 중)
 */
data class TextInputViewState(
    val composingText: String = ""
)
