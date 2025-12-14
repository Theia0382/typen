package com.starpiece.docunote.presentation.compose.selection

/**
 * Selection Handle 타입
 *
 * 선택 영역의 시작과 끝에 표시되는 핸들을 구분합니다.
 *
 * ## 용도
 * - START: 선택 영역의 시작 위치 핸들
 * - END: 선택 영역의 끝 위치 핸들
 *
 * ## 사용처
 * - SelectionHandleCalculator: 핸들 위치 계산
 * - UnifiedGestureLayer: 핸들 터치 감지 및 드래그 처리
 * - ParagraphViewModel: 핸들별 선택 영역 업데이트
 *
 * @see SelectionHandleCalculator
 */
enum class HandleType {
    /**
     * 시작 핸들 - 선택 영역의 시작 위치 (좌측)
     *
     * 위치: selectionState.bounds.left, bounds.bottom + HANDLE_OFFSET
     */
    START,

    /**
     * 끝 핸들 - 선택 영역의 끝 위치 (우측)
     *
     * 위치: selectionState.bounds.right, bounds.bottom + HANDLE_OFFSET
     */
    END
}
