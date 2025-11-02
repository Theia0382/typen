package com.starpiece.docunote.presentation.ui.viewstate

/**
 * 문서 전체 상태
 *
 * DocumentManager가 관리하는 상태 클래스입니다.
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
