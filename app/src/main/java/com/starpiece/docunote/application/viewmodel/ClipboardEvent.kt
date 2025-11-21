package com.starpiece.docunote.presentation.viewmodel

/**
 * Clipboard 이벤트 (DOCUNOTE-64 Stage 8-1)
 *
 * EditorViewModel에서 ParagraphViewModel으로 마이그레이션된 sealed class입니다.
 * Clipboard 작업을 Activity로 요청하는 이벤트입니다.
 *
 * Clean Architecture 준수:
 * - ViewModel은 Clipboard 관리 불가 (Android 의존성)
 * - Activity가 ClipboardManager를 통해 실제 Clipboard 작업 수행
 * - ViewModel은 이벤트만 발행
 */
sealed class ClipboardEvent {
    /**
     * 복사 요청
     *
     * Activity에서 이 이벤트를 받으면 ClipboardManager.setPrimaryClip()을 호출합니다.
     */
    object Copy : ClipboardEvent()

    /**
     * 붙여넣기 요청
     *
     * Activity에서 이 이벤트를 받으면 ClipboardManager.getPrimaryClip()을 호출합니다.
     */
    object Paste : ClipboardEvent()

    /**
     * 선택 영역 삭제 요청
     *
     * Activity에서 이 이벤트를 받으면 Toast를 표시합니다.
     * 실제 삭제는 ViewModel에서 이미 수행되었습니다.
     */
    object Delete : ClipboardEvent()
}
