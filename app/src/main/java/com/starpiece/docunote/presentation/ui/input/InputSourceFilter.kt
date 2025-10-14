package com.starpiece.docunote.presentation.ui.input

import android.view.MotionEvent

/**
 * 입력 소스 필터
 *
 * MotionEvent의 툴 타입을 판정하고 필터링합니다.
 *
 * MVP Phase 2:
 * - 스타일러스/터치 구분
 * - 입력 허용 여부 판정
 *
 * Phase 3+:
 * - 지우개 감지 (TOOL_TYPE_ERASER)
 * - 마우스 입력 처리 (TOOL_TYPE_MOUSE)
 * - 멀티터치 제스처 감지
 *
 * 사용 예:
 * ```kotlin
 * if (InputSourceFilter.shouldAcceptInput(event, stylusOnlyMode)) {
 *     // 입력 처리
 * } else {
 *     // 입력 무시
 * }
 * ```
 */
object InputSourceFilter {

    private const val TAG = "InputSourceFilter"

    /**
     * 스타일러스 입력인지 확인
     *
     * @param event MotionEvent
     * @return true: 스타일러스, false: 기타
     */
    fun isStylus(event: MotionEvent): Boolean {
        val toolType = event.getToolType(0)
        return when (toolType) {
            MotionEvent.TOOL_TYPE_STYLUS -> true
            MotionEvent.TOOL_TYPE_ERASER -> true  // Phase 3+: 지우개도 스타일러스로 취급
            else -> false
        }
    }

    /**
     * 터치 입력인지 확인
     *
     * @param event MotionEvent
     * @return true: 손가락 터치, false: 기타
     */
    fun isTouch(event: MotionEvent): Boolean {
        return event.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER
    }

    /**
     * 마우스 입력인지 확인 (Phase 3+)
     *
     * @param event MotionEvent
     * @return true: 마우스, false: 기타
     */
    fun isMouse(event: MotionEvent): Boolean {
        return event.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE
    }

    /**
     * 입력 허용 여부 판정
     *
     * 스타일러스 전용 모드에서는 스타일러스만 허용하고,
     * 혼합 모드에서는 모든 입력을 허용합니다.
     *
     * @param event MotionEvent
     * @param stylusOnlyMode 스타일러스 전용 모드 여부
     * @return true: 입력 허용, false: 입력 무시
     */
    fun shouldAcceptInput(event: MotionEvent, stylusOnlyMode: Boolean): Boolean {
        if (!stylusOnlyMode) {
            // 혼합 모드: 스타일러스 + 터치 모두 허용
            return isStylus(event) || isTouch(event)
        }

        // 스타일러스 전용 모드: 스타일러스만 허용
        return isStylus(event)
    }

    /**
     * 툴 타입 문자열 반환 (디버깅용)
     *
     * @param event MotionEvent
     * @return 툴 타입 문자열
     */
    fun getToolTypeString(event: MotionEvent): String {
        return when (event.getToolType(0)) {
            MotionEvent.TOOL_TYPE_STYLUS -> "STYLUS"
            MotionEvent.TOOL_TYPE_FINGER -> "FINGER"
            MotionEvent.TOOL_TYPE_ERASER -> "ERASER"
            MotionEvent.TOOL_TYPE_MOUSE -> "MOUSE"
            MotionEvent.TOOL_TYPE_UNKNOWN -> "UNKNOWN"
            else -> "OTHER(${event.getToolType(0)})"
        }
    }
}
