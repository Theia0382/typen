package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId

/**
 * "표시 페이지가 담는 텍스트 전체" 를 [Selection] 으로 산출하는 순수 함수 모음 — 전체 선택
 * ([EditorCommand.SelectPageText])의 범위 SSoT.
 *
 * editor Spec §24.8.
 *
 * STUB — [rangeOf] / [isFullySelected] 본문 미구현(guard-first RED 측정용 스텁, 이 커밋에서는
 * 항상 no-selectable-text 로 귀결시킨다). [anchorPoint] 도 selection 정렬을 하지 않고 [cursor]
 * 를 그대로 돌린다.
 */
internal object PageTextSelection {

    fun anchorPoint(document: Document, cursor: Cursor, selection: Selection): Cursor = cursor

    fun rangeOf(document: Document, pageId: PageId): Selection? = null

    fun isFullySelected(document: Document, selection: Selection, range: Selection): Boolean = false
}
