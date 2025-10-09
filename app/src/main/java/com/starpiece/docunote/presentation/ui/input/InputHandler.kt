package com.starpiece.docunote.presentation.ui.input

import android.view.KeyEvent
import android.view.MotionEvent

/**
 * 입력 핸들러 인터페이스 (Strategy Pattern)
 *
 * 각 입력 모드(텍스트, 손글씨, 도형)의 입력 처리 전략을 정의합니다.
 */
interface InputHandler {
    /**
     * 터치 이벤트 처리
     * @return true if consumed
     */
    fun onTouchEvent(event: MotionEvent): Boolean

    /**
     * 키 이벤트 처리
     * @return true if consumed
     */
    fun onKeyEvent(event: KeyEvent): Boolean

    /**
     * 활성화 (모드 전환 시)
     */
    fun activate()

    /**
     * 비활성화 (모드 전환 시)
     */
    fun deactivate()

    /**
     * 현재 모드
     */
    val mode: InputMode
}
