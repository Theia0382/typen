package com.starpiece.docunote.domain.editor

import java.text.BreakIterator
import java.util.Locale

/**
 * 문단 텍스트 안의 한 단어 범위 — char offset(반개구간 `[start, endExclusive)`).
 */
internal data class WordRange(val start: Int, val endExclusive: Int)

/**
 * [offset] 이 속한 단어의 경계를 구하는 산식 — long-press 단어 선택(`SelectWordAt`)의 SSoT.
 *
 * `java.text.BreakIterator.getWordInstance`(AOSP `Editor.selectCurrentWord` / `WordIterator`
 * 와 동형인 관례)에 위임한다. 단어 경계 판정을 자체 구현하지 않고 JDK 표준에 위임함으로써
 * 로케일 tailoring·서로게이트 페어 처리를 재발명하지 않는다(Domain Layer `android.*` 의존 0).
 *
 * # 알고리즘
 *
 * 1. `text` 가 비어 있으면 `null`. `offset` 은 `[0, text.length]` 로 clamp.
 * 2. `Locale.ROOT` 로 고정한 `BreakIterator` 에 `text` 를 싣는다 — 기기 locale 별 tailoring
 *    편차를 배제한다.
 * 3. **포함 세그먼트** (`offset < text.length`): `offset` 을 감싸는 세그먼트
 *    `[start, end)` 를 구해 단어(3항 판정)면 그대로 반환한다.
 * 4. **직전 세그먼트 fallback**: 포함 세그먼트가 단어가 아니거나 `offset == text.length` 일
 *    때, `offset` 직전 문자가 letter/digit 일 때만 그 직전 세그먼트를 검사해 단어면
 *    반환한다. 이 조건이 없으면 이중 공백 한가운데 같은 순수 공백 지점도 그 앞의 단어를
 *    돌려주는 오판정이 생긴다 — 직전 문자가 letter/digit 일 때만(단어 뒤 공백·구두점
 *    세그먼트 위를 눌러 offset 이 그 세그먼트 시작에 놓인 경우) fallback 을 적용한다.
 * 5. 둘 다 아니면 `null` (해당 지점에 단어가 없음).
 *
 * # 단어성 판정
 *
 * 세그먼트 문자열의 코드포인트 중 하나라도 [Character.isLetterOrDigit] 이면 단어로 본다.
 * JDK `java.text.BreakIterator` 는 ICU 의 세그먼트 종류(`getRuleStatus`)를 노출하지 않으므로
 * 세그먼트 내용으로 판정한다(서로게이트 페어 안전 — `codePoints()` 사용).
 *
 * # 기기 편차
 *
 * Android 의 `java.text.BreakIterator` 는 ICU 백엔드, 순수 JVM(단위 테스트)은
 * `RuleBasedBreakIterator` 라 한자·가나처럼 사전 분절이 필요한 스크립트에서 두 구현이 갈릴
 * 수 있다. `Locale.ROOT` 고정은 이 편차를 줄이되 없애지 못한다 — 선택은 영속 상태가 아니므로
 * `.dnote` 저장 결과에는 영향이 없다.
 *
 * 산식의 규범은 editor Spec §24.1, 채택 근거는 ADR-0073.
 */
internal object WordBoundaryResolver {

    fun wordRangeAt(text: String, offset: Int): WordRange? {
        if (text.isEmpty()) return null
        val clamped = offset.coerceIn(0, text.length)

        val iterator = BreakIterator.getWordInstance(Locale.ROOT)
        iterator.setText(text)

        if (clamped < text.length) {
            val start = if (iterator.isBoundary(clamped)) clamped else iterator.preceding(clamped)
            val end = iterator.following(clamped)
            if (isWordSegment(text, start, end)) {
                return WordRange(start, end)
            }
            return precedingWordFallback(iterator, text, clamped, segmentStart = start)
        }

        return precedingWordFallback(iterator, text, clamped, segmentStart = clamped)
    }

    /**
     * 포함 세그먼트가 단어가 아니거나 텍스트 끝일 때, [segmentStart] 직전의 세그먼트를
     * 검사한다. [offset] 의 직전 문자가 letter/digit 일 때만 적용한다(알고리즘 4단계).
     */
    private fun precedingWordFallback(
        iterator: BreakIterator,
        text: String,
        offset: Int,
        segmentStart: Int
    ): WordRange? {
        if (segmentStart <= 0) return null
        if (!Character.isLetterOrDigit(text.codePointBefore(offset))) return null

        val fallbackEnd = segmentStart
        val fallbackStart = iterator.preceding(fallbackEnd)
        if (fallbackStart == BreakIterator.DONE) return null
        return if (isWordSegment(text, fallbackStart, fallbackEnd)) {
            WordRange(fallbackStart, fallbackEnd)
        } else {
            null
        }
    }

    private fun isWordSegment(text: String, start: Int, end: Int): Boolean =
        start < end && text.substring(start, end).codePoints().anyMatch(Character::isLetterOrDigit)
}
