package com.starpiece.docunote.presentation.view

import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.document.model.TextAlignment

/**
 * EditorView 인터페이스 (MVP Pattern)
 *
 * EditorActivity가 구현해야 할 View 책임을 정의합니다.
 * Presenter는 이 인터페이스를 통해서만 View를 조작합니다.
 *
 * Phase 1: 기본 View 메서드
 * Phase 2: 툴바, Undo/Redo, 저장 관련 메서드 추가
 *
 * MVP Pattern 장점:
 * - Activity 로직의 80%를 테스트 가능하게 만들기
 * - 비즈니스 로직과 UI 로직 완전 분리
 * - View 책임 명확화 (인터페이스로 정의)
 * - Phase 2/3 확장 시 Presenter만 수정하면 됨
 */
interface EditorView {
    /**
     * 문서 렌더링
     *
     * MainEditorView.invalidate()를 호출하여 화면을 다시 그립니다.
     */
    fun renderDocument()

    /**
     * 툴바 상태 업데이트 (Phase 2)
     *
     * 현재 커서 위치의 서식과 정렬 상태를 툴바에 반영합니다.
     *
     * @param format 현재 서식 (Bold, Italic, FontSize 등)
     * @param alignment 현재 정렬 (LEFT, CENTER, RIGHT)
     */
    fun updateToolbar(format: SimpleTextFormat, alignment: TextAlignment)

    /**
     * Undo/Redo 버튼 상태 업데이트 (Phase 2)
     *
     * Undo/Redo 가능 여부에 따라 버튼 활성화 상태를 변경합니다.
     *
     * @param canUndo Undo 가능 여부
     * @param canRedo Redo 가능 여부
     */
    fun updateUndoRedoButtons(canUndo: Boolean, canRedo: Boolean)

    /**
     * 페이지 정보 업데이트 (Phase 2)
     *
     * StatusBar에 현재 페이지와 총 페이지 수를 표시합니다.
     *
     * @param current 현재 페이지 번호
     * @param total 총 페이지 수
     */
    fun updatePageInfo(current: Int, total: Int)

    /**
     * 키보드 표시
     *
     * InvisibleIMEEditText에 포커스를 주고 소프트 키보드를 표시합니다.
     */
    fun showKeyboard()

    /**
     * 키보드 숨기기
     *
     * InvisibleIMEEditText에서 포커스를 제거하고 소프트 키보드를 숨깁니다.
     */
    fun hideKeyboard()

    /**
     * 저장 중 표시 (Phase 2)
     *
     * StatusBar에 저장 중 인디케이터를 표시합니다.
     */
    fun showSaving()

    /**
     * 에러 메시지 표시 (Phase 2)
     *
     * StatusBar 또는 Toast를 통해 에러 메시지를 사용자에게 표시합니다.
     *
     * @param message 에러 메시지
     */
    fun showError(message: String)
}
