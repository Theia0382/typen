package com.starpiece.docunote.domain.editor

/**
 * selection 의 두 끝(anchor / focus) 을 Document 순서(시작 / 끝)로 가리키는 축.
 *
 * `PageTextSelection` 이 유지하는 anchor / focus 는 사용자가 선택을 만든 방향(드래그
 * 시작점 / 진행점)을 담지만, 핸들 조작이나 escalation 은 "Document 순서 시작점을 잡았는가
 * 끝점을 잡았는가" 만 알면 된다. [SelectionEdge] 는 그 Document 순서 축이며, anchor / focus
 * 중 어느 쪽이 그 끝에 해당하는지는 매 시점 `Selection` 을 정렬(`orderSelectionByDocumentPosition`)
 * 해야만 알 수 있다.
 *
 * 제스처 엔진의 `HitTarget.SelectionHandle` 과 도메인 명령 `EditorCommand.AlignSelectionFocus`
 * 가 공유하는 타입이다 — 엔진은 이미 domain 타입만 참조하는 관례(`GrabBase`)를 따른다.
 */
enum class SelectionEdge {
    /** Document 순서 시작점(정렬 결과의 앞쪽 cursor). */
    Start,

    /** Document 순서 끝점(정렬 결과의 뒤쪽 cursor). */
    End
}
