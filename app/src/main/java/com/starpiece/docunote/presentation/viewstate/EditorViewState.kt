package com.starpiece.docunote.presentation.viewstate

import com.starpiece.docunote.domain.layout.model.DocumentPosition
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.document.model.TextAlignment

/**
 * EditorActivity UI 상태 통합
 *
 * 개별 StateFlow → 단일 ViewState로 통합하여
 * observeViewModel() 복잡도를 감소시킵니다.
 *
 * Phase 1: 기본 상태만 (렌더링, 서식, 커서)
 * Phase 2: Undo/Redo, 페이지, 줌, 저장 상태 추가 예정
 * Phase 3: 선택 영역, 통계 추가 예정
 */
data class EditorViewState(
    // 렌더링
    val renderVersion: Int = 0,

    // 텍스트 서식
    val currentFormat: SimpleTextFormat = SimpleTextFormat(),
    val currentAlignment: TextAlignment = TextAlignment.LEFT,

    // 커서 및 선택
    val cursorPosition: DocumentPosition? = null,
    val selectionState: SelectionState? = null,

    // DOCUNOTE-88 Stage 56: Composing Anchor Position
    /**
     * 한글 조합 시작 시점의 cursorPosition을 저장하여 ComposingTextLayer 렌더링 위치 고정
     *
     * Lifecycle:
     * - null: 조합 중이 아님
     * - non-null: 조합 시작 시점의 cursorPosition (조합이 끝날 때까지 유지)
     *
     * Purpose:
     * - X 문제 해결: ComposingText가 항상 Paragraph 맨 앞에서 렌더링되는 문제 방지
     * - 조합 진행 중 cursorPosition이 변경되어도 렌더링 위치는 anchor 기준으로 고정
     */
    val composingAnchorPosition: DocumentPosition? = null,

    // 한글 조합 중인 텍스트
    val composingText: String = "",

    // 스타일러스 전용 모드 (Phase 2)
    // - true: 스타일러스만 인식, 터치 무시
    // - false: 스타일러스 + 터치 모두 인식
    val stylusOnlyMode: Boolean = true,

    // Undo/Redo (Phase 2)
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,

    // 페이지 (Phase 2)
    val currentPage: Int = 1,
    val totalPages: Int = 1,

    // 줌 (Phase 2)
    val zoomLevel: Float = 1.0f,

    // 문서 상태
    val documentModified: Boolean = false,
    val savingState: SavingState = SavingState.Idle

    // Phase 3에서 추가될 상태들:
    // val statistics: DocumentStatistics? = null
) {
    /**
     * 선택 영역 상태 (Phase 3)
     */
    data class SelectionState(
        val start: DocumentPosition,
        val end: DocumentPosition
    )

    /**
     * 저장 상태
     */
    sealed class SavingState {
        object Idle : SavingState()
        object Saving : SavingState()
        data class Error(val message: String) : SavingState()
    }
}
