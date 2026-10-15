package com.starpiece.docunote.domain.editor.engine

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.Cursor

// 문서 가장자리 커서 — 커서 이동(DocumentStart · DocumentEnd)과 페이지 삭제(마지막 페이지를 지운 뒤
// 문서 끝 착지)가 함께 쓴다.

/**
 * 첫 PermanentPage 의 첫 paragraph 의 charOffset == 0 으로 이동.
 *
 * Document 에 PermanentPage 가 0 개거나 첫 PermanentPage 의 paragraph 가 0 개면 null.
 */
internal fun resolveDocumentStartCursor(document: Document): Cursor? {
    val firstPermanentPage = document.pages.filterIsInstance<PermanentPage>().firstOrNull()
        ?: return null
    val firstParagraph = firstPermanentPage.flow.paragraphs.firstOrNull() ?: return null
    return Cursor(
        paragraphId = firstParagraph.id,
        charOffset = 0
    )
}

/**
 * 마지막 PermanentPage 의 마지막 paragraph 의 charOffset == paragraphLength 로 이동.
 *
 * Document 에 PermanentPage 가 0 개거나 마지막 PermanentPage 의 paragraph 가 0 개면 null.
 */
internal fun resolveDocumentEndCursor(document: Document): Cursor? {
    val lastPermanentPage = document.pages.filterIsInstance<PermanentPage>().lastOrNull()
        ?: return null
    val lastParagraph = lastPermanentPage.flow.paragraphs.lastOrNull() ?: return null
    val paragraphLength = lastParagraph.runs.sumOf { it.text.length }
    return Cursor(
        paragraphId = lastParagraph.id,
        charOffset = paragraphLength
    )
}
