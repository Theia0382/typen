package com.starpiece.docunote.application.viewstate

/**
 * 문서 전체 상태
 *
 * 문서 수준의 편집/저장 상태를 표현하는 ViewState 클래스입니다.
 *
 * @property canUndo Undo 가능 여부
 * @property canRedo Redo 가능 여부
 * @property currentPage 현재 페이지 번호 (1-based)
 * @property totalPages 전체 페이지 수
 * @property zoomLevel 줌 레벨 (1.0 = 100%)
 * @property documentModified 문서 수정 여부
 * @property savingState 문서 저장 상태
 */
data class DocumentViewState(
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val currentPage: Int = 1,
    val totalPages: Int = 1,
    val zoomLevel: Float = 1.0f,
    val documentModified: Boolean = false,
    val savingState: SavingState = SavingState.Idle
)

/**
 * 문서 저장 상태
 */
sealed class SavingState {
    object Idle : SavingState()
    object Saving : SavingState()
    data class Error(val message: String) : SavingState()
}
