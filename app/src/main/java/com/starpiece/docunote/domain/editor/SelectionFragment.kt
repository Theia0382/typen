package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.flowSegmentsBetween
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.isBlockFormula
import com.starpiece.docunote.domain.document.model.textLength
import com.starpiece.docunote.domain.editor.fragment.FlowFragment
import com.starpiece.docunote.domain.editor.fragment.FragmentParagraph
import com.starpiece.docunote.domain.editor.fragment.FragmentPiece

/**
 * selection 범위의 흐름 조각 추출 — 순수 함수(Editor 명령 dispatch 밖).
 *
 * [com.starpiece.docunote.domain.editor.EditorEngineImpl.extractSelectedFragment] 의 본문 위임 대상. [start] 는 [end] 보다
 * 앞선 Document 순서로 정렬된 상태로 전달됨을 가정한다(`orderSelectionByDocumentPosition` 이후 호출).
 *
 * editor Spec §24.2 — 선택 조각 추출 계약의 구현.
 */
internal object SelectionFragment {

    /**
     * [start]~[end] 범위의 [FlowFragment].
     *
     * [Document.flowSegmentsBetween] 으로 범위를 흐름(PermanentPage)별 구간으로 나눈 뒤, 구간마다 그 안의 문단을 차례로
     * 조각 문단 하나씩으로 옮긴다. 흐름 경계는 문단 경계 하나다(ADR-0134 5항) — 두 owner 가 같으면 구간이 1개라 흐름 경계가
     * 끼지 않고, 문단이 0개인 흐름은 구간을 만들지 않아 문단도 보태지 않는다.
     *
     * 구간이 빈 범위(시작 = 끝)면 그 구간의 기여는 빈 줄 하나다 — 흐름 경계만 덮은 선택(앞 흐름 마지막 문단 끝 ~ 다음 흐름
     * 첫 문단 머리)은 양쪽 구간이 모두 비어 빈 줄 둘이 되고, 평문은 `"\n"` 하나다(ADR-0134 6항).
     *
     * 각 문단 조각은 그 문단 텍스트 길이로 charOffset 을 clamp 한 `[s, e)` 다 — LayoutEngine 의 selection rect 클램프
     * 계약(범위 밖 offset 방어)과 동형이다. 문단 조각은 [paragraphSlice] 가 만든다.
     *
     * 시작/끝 문단이 어느 PermanentPage 에도 속하지 않거나 두 점이 Document 순서상 역순이면 null.
     */
    fun extract(document: Document, start: Cursor, end: Cursor): FlowFragment? {
        val segments = document.flowSegmentsBetween(
            startParagraphId = start.paragraphId,
            startCharOffset = start.charOffset,
            endParagraphId = end.paragraphId,
            endCharOffset = end.charOffset
        ) ?: return null

        val paragraphs = segments.flatMap { segment ->
            (segment.startParaIndex..segment.endParaIndex).flatMap { paraIndex ->
                val paragraph = segment.owner.flow.paragraphs[paraIndex]
                val length = paragraph.textLength()
                val sliceStart = if (paraIndex == segment.startParaIndex) segment.startCharOffset.coerceIn(0, length) else 0
                val sliceEnd = if (paraIndex == segment.endParaIndex) segment.endCharOffset.coerceIn(0, length) else length
                paragraphSlice(paragraph, sliceStart, sliceEnd)
            }
        }
        return FlowFragment(paragraphs)
    }

    /**
     * [paragraph] 의 `[start, end)` 조각 — 보통 조각 문단 하나다.
     *
     * - 블록 수식 문단: 수식 글자를 덮으면(`start == 0 && end == 1`) 그 수식, 경계만 덮으면(`start == end`) 빈 줄
     * - 그 밖: Run 을 차례로 잘라 텍스트는 이웃끼리 하나로 잇고, 수식 Run 은 그 수식 조각과 Run 서식을 담은 인라인 수식으로.
     *   문서 모델은 텍스트 Run 안의 `'\n'` 을 막지 않으므로(가져온 문서 등) 텍스트 안의 `'\n'` 에서 조각 문단을 나눈다 — 평문은
     *   그 글자를 그대로 낸 것과 같고, 붙여넣기는 평문 붙여넣기처럼 그 자리에서 문단을 나눈다
     */
    private fun paragraphSlice(paragraph: Paragraph, start: Int, end: Int): List<FragmentParagraph> {
        if (paragraph.isBlockFormula()) {
            val run = paragraph.runs.single()
            val formula = run.formula ?: error("block formula paragraph without formula (paragraph=${paragraph.id})")
            val slice = if (start < end) FragmentParagraph.BlockFormula(formula, run.format) else FragmentParagraph.Inline(emptyList())
            return listOf(slice)
        }

        val lines = mutableListOf<FragmentParagraph>()
        val pieces = mutableListOf<FragmentPiece>()
        val text = StringBuilder()
        fun flushText() {
            if (text.isNotEmpty()) {
                pieces += FragmentPiece.Text(text.toString())
                text.clear()
            }
        }
        fun breakLine() {
            flushText()
            lines += FragmentParagraph.Inline(pieces.toList())
            pieces.clear()
        }

        var runStart = 0
        for (run in paragraph.runs) {
            val runEnd = runStart + run.text.length
            val from = maxOf(start, runStart)
            val to = minOf(end, runEnd)
            if (from < to) {
                val formula = run.formula
                if (formula != null) {
                    flushText()
                    pieces += FragmentPiece.Formula(formula, run.format)
                } else {
                    for (index in from - runStart until to - runStart) {
                        val char = run.text[index]
                        if (char == '\n') breakLine() else text.append(char)
                    }
                }
            }
            runStart = runEnd
        }
        breakLine()
        return lines
    }
}
