package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage

/**
 * [orderSelectionByDocumentPosition] 의 결과 — start (앞쪽) / end (뒤쪽) cursor pair.
 */
internal data class OrderedSelection(val start: Cursor, val end: Cursor)

/**
 * editor Spec §13.1 / §10 — selection 의 anchor / focus 를 Document 안 paragraph 순서로 정렬.
 *
 * **AC4 핵심 — paragraph 순서 SSoT**: Document.pages 안 PermanentPage.flow.paragraphs 의
 * paragraph index 누적 (`absoluteParagraphIndex`) 으로 cross-paragraph / cross-PermanentPage
 * 비교를 안전 수행. cross-PermanentPage selection 이 정책상 차단되지만 `CursorPolicy` 가
 * `crossPermanentSelectionAllowed = true` 인 경우 호출 가능하므로 본 helper 도 cross 케이스를
 * 처리합니다.
 *
 * `EditorEngineImpl.querySelectionBounds` / `SelectionText.extract`(editor Spec §24.2) 의 정렬
 * 전처리와, 화면이 조립한 `LayoutEngine` 으로 선택 기하를 질의하는 presentation 소비자
 * (editor Spec §24.3) 가 공유하는 단일 정렬 SSoT — 소비자가 여럿이라 top-level 함수로
 * 승격되었다.
 */
internal fun orderSelectionByDocumentPosition(
    document: Document,
    selection: Selection
): OrderedSelection {
    val anchorIndex = absoluteParagraphIndex(document, selection.anchor.paragraphId)
    val focusIndex = absoluteParagraphIndex(document, selection.focus.paragraphId)
    val anchorBeforeFocus = when {
        anchorIndex == null || focusIndex == null -> true  // fallback — anchor 우선.
        anchorIndex != focusIndex -> anchorIndex < focusIndex
        else -> selection.anchor.charOffset <= selection.focus.charOffset
    }
    return if (anchorBeforeFocus) OrderedSelection(selection.anchor, selection.focus)
    else OrderedSelection(selection.focus, selection.anchor)
}

/**
 * Document 안 paragraph 의 절대 index — Document.pages 안 모든 PermanentPage 의
 * flow.paragraphs 를 평탄화 후 0-based index.
 *
 * cross-PermanentPage selection 정렬 / 정렬 비교용. paragraph 가 어떤 PermanentPage 에도
 * 속하지 않으면 null.
 */
internal fun absoluteParagraphIndex(
    document: Document,
    paragraphId: ParagraphId
): Int? {
    var accumulator = 0
    for (page in document.pages) {
        if (page is PermanentPage) {
            val localIndex = page.flow.paragraphs.indexOfFirst { it.id == paragraphId }
            if (localIndex >= 0) return accumulator + localIndex
            accumulator += page.flow.paragraphs.size
        }
    }
    return null
}
