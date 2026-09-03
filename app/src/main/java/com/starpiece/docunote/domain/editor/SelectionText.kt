package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.findOwningPermanentPage
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.plainText

/**
 * selection 범위의 plain text 추출 — 순수 함수(Editor 명령 dispatch 밖).
 *
 * [com.starpiece.docunote.domain.editor.EditorEngineImpl.extractSelectedText] 의 본문 위임
 * 대상. [start] 는 [end] 보다 앞선 Document 순서로 정렬된 상태로 전달됨을 가정한다
 * (`orderSelectionByDocumentPosition` 이후 호출).
 *
 * editor Spec §24.2 — 선택 텍스트 추출 계약의 구현.
 */
internal object SelectionText {

    /**
     * [start]~[end] 범위의 plain text. 같은 paragraph 면 그 substring, 다른 paragraph 면
     * 같은 owner PermanentPage 안 문단들을 `"\n"` 으로 join(첫 문단은 [start.charOffset]
     * 부터, 마지막 문단은 [end.charOffset] 까지, 중간은 전체).
     *
     * 두 소유 PermanentPage 가 서로 다른 경우는 `CursorPolicy.crossPermanentSelectionAllowed
     * = false` 로 그런 selection 생성 자체가 차단되어 도달하지 않으므로 `""` 를 반환한다
     * (도달 불가 경로에 순회 로직을 두지 않는다).
     *
     * charOffset 은 각 문단 plain text 길이로 clamp 한 뒤 substring 한다 — LayoutEngine 의
     * selection rect 클램프 계약(범위 밖 offset 방어)과 동형이다.
     */
    fun extract(document: Document, start: Cursor, end: Cursor): String {
        val (startOwner, startIndex) = document.findOwningPermanentPage(start.paragraphId) ?: return ""
        val (endOwner, endIndex) = document.findOwningPermanentPage(end.paragraphId) ?: return ""

        if (start.paragraphId == end.paragraphId) {
            val paragraph = startOwner.flow.paragraphs[startIndex]
            val text = paragraph.plainText()
            val startOffset = start.charOffset.coerceIn(0, text.length)
            val endOffset = end.charOffset.coerceIn(0, text.length)
            return text.substring(startOffset, endOffset)
        }

        if (startOwner.id != endOwner.id) return ""

        val builder = StringBuilder()
        for (index in startIndex..endIndex) {
            val paragraph = startOwner.flow.paragraphs[index]
            val text = paragraph.plainText()
            val slice = when (index) {
                startIndex -> text.substring(start.charOffset.coerceIn(0, text.length))
                endIndex -> text.substring(0, end.charOffset.coerceIn(0, text.length))
                else -> text
            }
            if (index > startIndex) builder.append('\n')
            builder.append(slice)
        }
        return builder.toString()
    }
}
