package com.starpiece.docunote.domain.editor.engine

import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.document.model.isBlockFormula
import com.starpiece.docunote.domain.document.model.textLength

/**
 * 두 문단을 앞 문단(head) + 뒤 문단(tail) 으로 이을 때의 처분 — [BlockFormulaParagraphs.joinOf] 의 결과.
 *
 * Backspace · Delete 의 문단 병합과 범위 삭제의 앞 · 뒤 잔여 접합이 같은 처분을 쓴다(ADR-0288).
 */
internal enum class BlockJoin {
    /** 둘 다 블록 수식 문단이 아니다 — 기존 병합(head 의 id · 서식). */
    MERGE,

    /** head 가 블록 수식 문단이고 tail 이 비었다 — tail 을 지우고 head 를 그대로 둔다. */
    KEEP_HEAD,

    /** tail 이 블록 수식 문단이고 head 가 비었다 — head 를 지우고 tail 을 그대로(id · 서식) 둔다. */
    KEEP_TAIL,

    /** 이으면 블록 수식과 다른 내용이 한 문단에 섞이는 그 밖의 경우(I-PA4) — 잇지 않는다. */
    SEPARATE,
}

/**
 * 블록 수식 문단 규칙의 판정 — 블록 수식 문단의 서식 · 거기서 갈라져 나온 문단의 서식 · 두 문단 잇기의 처분(ADR-0288).
 *
 * 블록 수식 문단은 표시 형식이 블록인 수식 Run 하나만 담은 문단이다(I-PA4 — [isBlockFormula]). 문단을 만들거나 잇는 편집
 * 경로(넣기 · 입력 · 문단 나누기 · 한 글자 삭제 · 문단 병합 · 범위 접합)가 이 판정을 쓰고, 처분을 따로 적지 않는다. 상태가
 * 없다.
 */
internal object BlockFormulaParagraphs {

    /**
     * 블록 수식 문단의 문단 서식 — 넣은 자리 문단 서식 [host] 에서 정렬만 가운데, 첫 줄 들여쓰기만 0 으로 바꾼다.
     *
     * 줄 간격 · 좌우 들여쓰기 · 문단 앞뒤 간격은 그대로 이어 둘레 본문과 같게 둔다. 첫 줄 들여쓰기는 가운데 정렬의 기준점을
     * 밀어 수식이 가운데에서 벗어나므로 0 이다.
     */
    fun blockFormat(host: ParagraphFormat): ParagraphFormat =
        host.copy(alignment = TextAlignment.CENTER, firstLineIndent = 0L)

    /**
     * 블록 수식 문단에서 갈라져 나왔거나 수식을 잃어 블록이 아니게 된 문단의 서식.
     *
     * [paragraphs] 의 [index] 자리 문단을 뺀 이웃 가운데 앞쪽으로 가장 가까운 블록 수식 문단이 아닌 문단의 서식, 없으면 뒤쪽으로
     * 가장 가까운 것, 둘 다 없으면 `ParagraphFormat()` 이다. [paragraphs] 는 한 흐름(owner PermanentPage 의 TextFlow)의
     * 문단 목록이다 — 흐름 경계를 넘어 찾지 않는다.
     *
     * @param index [paragraphs] 안 대상 문단의 인덱스
     */
    fun neighborFormat(paragraphs: List<Paragraph>, index: Int): ParagraphFormat {
        for (i in index - 1 downTo 0) {
            if (!paragraphs[i].isBlockFormula()) return paragraphs[i].format
        }
        for (i in index + 1 until paragraphs.size) {
            if (!paragraphs[i].isBlockFormula()) return paragraphs[i].format
        }
        return ParagraphFormat()
    }

    /**
     * [head] + [tail] 잇기의 처분.
     *
     * | head 블록 | tail 블록 | head 빔 | tail 빔 | 처분 |
     * |---|---|---|---|---|
     * | 아님 | 아님 | · | · | [BlockJoin.MERGE] |
     * | 블록 | · | · | 빔 | [BlockJoin.KEEP_HEAD] |
     * | · | 블록 | 빔 | · | [BlockJoin.KEEP_TAIL] |
     * | 그 밖 | | | | [BlockJoin.SEPARATE] |
     *
     * 위에서부터 첫 일치. 블록 수식 문단은 글자 길이 1 이라 블록이면서 빈 문단은 없다.
     */
    fun joinOf(head: Paragraph, tail: Paragraph): BlockJoin {
        val headBlock = head.isBlockFormula()
        val tailBlock = tail.isBlockFormula()
        return when {
            !headBlock && !tailBlock -> BlockJoin.MERGE
            headBlock && tail.textLength() == 0 -> BlockJoin.KEEP_HEAD
            tailBlock && head.textLength() == 0 -> BlockJoin.KEEP_TAIL
            else -> BlockJoin.SEPARATE
        }
    }
}
