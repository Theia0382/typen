package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.flowSegmentsBetween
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
     * [start]~[end] 범위의 plain text.
     *
     * [Document.flowSegmentsBetween] 으로 범위를 흐름(PermanentPage)별 구간으로 나눈 뒤,
     * 구간마다 그 안의 문단들을 `"\n"` 으로 이어 붙이고, 구간과 구간 사이도 `"\n"` 으로 잇는다
     * — 흐름 경계는 줄바꿈 1자다(ADR-0134 5항). 두 owner 가 같으면 구간이 1개라 흐름 경계가
     * 끼지 않는다. 문단이 0개인 흐름은 구간을 만들지 않으므로 줄바꿈도 보태지 않는다.
     *
     * 구간이 빈 범위(시작 = 끝)면 그 구간의 기여는 빈 문자열이다 — 흐름 경계만 덮은 선택
     * (앞 흐름 마지막 문단 끝 ~ 다음 흐름 첫 문단 머리)은 양쪽 구간이 모두 비어 결과가
     * 구간 join 의 `"\n"` 하나다(ADR-0134 6항).
     *
     * 각 문단 조각은 그 문단 plain text 길이로 charOffset 을 clamp 한 뒤 substring 한다 —
     * LayoutEngine 의 selection rect 클램프 계약(범위 밖 offset 방어)과 동형이다.
     *
     * 시작/끝 문단이 어느 PermanentPage 에도 속하지 않거나 두 점이 Document 순서상 역순이면
     * `""`.
     */
    fun extract(document: Document, start: Cursor, end: Cursor): String {
        val segments = document.flowSegmentsBetween(
            startParagraphId = start.paragraphId,
            startCharOffset = start.charOffset,
            endParagraphId = end.paragraphId,
            endCharOffset = end.charOffset
        ) ?: return ""

        return segments.joinToString("\n") { segment ->
            (segment.startParaIndex..segment.endParaIndex).joinToString("\n") { paraIndex ->
                val paragraph = segment.owner.flow.paragraphs[paraIndex]
                val text = paragraph.plainText()
                val sliceStart = if (paraIndex == segment.startParaIndex) {
                    segment.startCharOffset.coerceIn(0, text.length)
                } else {
                    0
                }
                val sliceEnd = if (paraIndex == segment.endParaIndex) {
                    segment.endCharOffset.coerceIn(0, text.length)
                } else {
                    text.length
                }
                text.substring(sliceStart, sliceEnd)
            }
        }
    }
}
