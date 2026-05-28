package com.starpiece.docunote.application.viewstate

import com.starpiece.docunote.domain.layout.model.DocumentPosition
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.document.model.TextAlignment

/**
 * EditorActivity UI 상태 통합
 *
 * 개별 StateFlow → 단일 ViewState로 통합하여
 * observeViewModel() 복잡도를 감소시킵니다.
 *
 * 기본 상태 (렌더링, 서식, 커서) + 확장 상태 (Undo/Redo, 페이지, 줌, 저장)
 */
data class EditorViewState(
    // 렌더링
    val renderVersion: Int = 0,

    // 텍스트 서식
    val currentFormat: SimpleTextFormat = SimpleTextFormat(),
    val currentAlignment: TextAlignment = TextAlignment.LEFT,

    // 커서
    val cursorPosition: DocumentPosition? = null,

    // 한글 조합 중인 텍스트
    val composingText: String = "",

    // 스타일러스 전용 모드
    // - true: 스타일러스만 인식, 터치 무시
    // - false: 스타일러스 + 터치 모두 인식
    val stylusOnlyMode: Boolean = true,

    // Undo/Redo
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,

    // 페이지
    val currentPage: Int = 1,
    val totalPages: Int = 1,

    // 줌
    val zoomLevel: Float = 1.0f,

    // 문서 상태
    val documentModified: Boolean = false,
    val savingState: SavingState = SavingState.Idle

    // 향후 추가 예정:
    // val statistics: DocumentStatistics? = null
) {
    /**
     * 저장 상태
     */
    sealed class SavingState {
        object Idle : SavingState()
        object Saving : SavingState()
        data class Error(val message: String) : SavingState()
    }
}
