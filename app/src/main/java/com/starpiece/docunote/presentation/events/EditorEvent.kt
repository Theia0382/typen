package com.starpiece.docunote.presentation.events

import com.starpiece.docunote.domain.layout.model.DocumentPosition
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.document.model.Document

/**
 * Editor 이벤트 시스템의 루트 인터페이스 (DOCUNOTE-73 Phase 1 Stage 1)
 *
 * ViewModel → Activity 이벤트 전달을 위한 sealed interface 계층 구조입니다.
 * 콜백 기반 이벤트 시스템을 StateFlow 기반으로 전환하기 위해 도입되었습니다.
 *
 * Before (콜백 패턴):
 * - EditorViewModelFactory에서 15개 콜백 연결 (70줄)
 * - lateinit var viewModel 사용 → 순환 참조 우회
 * - 의존성 주입 순서 강제
 *
 * After (StateFlow 패턴):
 * - sealed interface 기반 타입 안전 이벤트
 * - SharedFlow로 이벤트 발행
 * - Activity에서 collect로 수신
 *
 * 설계 원칙:
 * - StateFlow: 지속적인 상태 (Document, CursorPosition, Format 등)
 * - SharedFlow: 일회성 이벤트 (이 파일에서 정의)
 * - Unidirectional Data Flow: ViewModel → SharedFlow → Activity
 *
 * 사용 예시:
 * ```kotlin
 * // ViewModel에서 발행
 * class CursorViewModel {
 *     private val _events = MutableSharedFlow<EditorEvent>()
 *     val events: SharedFlow<EditorEvent> = _events.asSharedFlow()
 *
 *     fun moveCursor(position: DocumentPosition) {
 *         viewModelScope.launch {
 *             _events.emit(CursorEvent.CursorPositionChanged(position))
 *         }
 *     }
 * }
 *
 * // Activity에서 수집
 * lifecycleScope.launch {
 *     cursorViewModel.events.collect { event ->
 *         when (event) {
 *             is CursorEvent.CursorPositionChanged -> { /* 처리 */ }
 *         }
 *     }
 * }
 * ```
 */
sealed interface EditorEvent

/**
 * 선택 관련 이벤트
 *
 * 선택 영역 변경, 선택 모드 전환 등을 처리합니다.
 */
sealed interface SelectionEvent : EditorEvent {
    /**
     * 선택 영역 변경
     *
     * @property start 선택 시작 위치
     * @property end 선택 종료 위치
     */
    data class SelectionChanged(
        val start: DocumentPosition,
        val end: DocumentPosition
    ) : SelectionEvent

    /**
     * 선택 모드 전환
     *
     * @property isSelecting true: 선택 모드 활성화, false: 비활성화
     */
    data class SelectionModeChanged(
        val isSelecting: Boolean
    ) : SelectionEvent
}

/**
 * 커서 관련 이벤트
 *
 * 커서 위치 변경, 커서 깜빡임 토글 등을 처리합니다.
 */
sealed interface CursorEvent : EditorEvent {
    /**
     * 커서 위치 변경
     *
     * @property position 새 커서 위치
     */
    data class CursorPositionChanged(
        val position: DocumentPosition
    ) : CursorEvent

    /**
     * 커서 가시성 토글
     *
     * 커서 깜빡임 애니메이션을 위한 이벤트입니다.
     */
    data object CursorVisibilityToggled : CursorEvent
}

/**
 * 서식 관련 이벤트
 *
 * 텍스트 서식 변경 알림을 처리합니다.
 */
sealed interface FormatEvent : EditorEvent {
    /**
     * 서식 변경
     *
     * @property format 새로운 서식
     */
    data class FormatChanged(
        val format: SimpleTextFormat
    ) : FormatEvent
}

/**
 * 단락 관련 이벤트
 *
 * 단락 정렬 변경 등을 처리합니다.
 */
sealed interface ParagraphEvent : EditorEvent {
    /**
     * 정렬 변경
     *
     * @property alignment 새로운 정렬
     */
    data class AlignmentChanged(
        val alignment: TextAlignment
    ) : ParagraphEvent
}

/**
 * 문서 관련 이벤트
 *
 * 문서 저장, 로드, 변경 등을 처리합니다.
 */
sealed interface DocumentEvent : EditorEvent {
    /**
     * 문서 저장 완료
     *
     * @property path 저장된 문서 경로
     */
    data class DocumentSaved(
        val path: String
    ) : DocumentEvent

    /**
     * 문서 로드 완료
     *
     * @property document 로드된 문서
     */
    data class DocumentLoaded(
        val document: Document
    ) : DocumentEvent

    /**
     * 문서 변경
     *
     * 문서 내용이 수정되었음을 알립니다.
     */
    data object DocumentChanged : DocumentEvent
}
