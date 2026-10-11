package com.starpiece.docunote.application.library

import com.starpiece.docunote.domain.library.model.LibraryItem

/**
 * Library 화면의 목록 상태.
 */
sealed interface LibraryUiState {

    /** 첫 로드(인덱스 로드 · 자가 복구)가 끝나지 않았다 — 빈 라이브러리와 구분한다. */
    data object Loading : LibraryUiState

    /**
     * 첫 로드가 끝난 목록.
     *
     * @property items 항목 수정 시각 내림차순("최근 수정 우선"), 같은 값끼리는 목록 순서를 유지한다. 비어 있으면 빈 라이브러리다
     */
    data class Ready(val items: List<LibraryItem>) : LibraryUiState
}

/**
 * 내보내기 선택기를 연 항목과 선택기에 넘긴 제안 파일 이름 — 선택기 결과가 올 때 내보낼 항목을 찾고, 실제 저장 이름과 견줘
 * 이름 충돌을 알린다.
 */
data class PendingExport(val itemId: String, val suggestedName: String)
