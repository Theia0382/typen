package com.starpiece.docunote.domain.editor

import java.text.BreakIterator
import java.util.Locale

/**
 * 문단 텍스트 안의 한 텍스트 단위(단어 / 문장 / 문단) 범위 — char offset(반개구간
 * `[start, endExclusive)`).
 */
internal data class TextUnitRange(val start: Int, val endExclusive: Int)

/**
 * [offset] 이 속한 단어 / 문장 경계, 또는 문단 전체 범위를 구하는 산식 — 지점 기반 텍스트
 * 선택(`SelectWordAt` / `SelectTextUnitAt`)의 SSoT.
 *
 * `java.text.BreakIterator`(AOSP `Editor.selectCurrentWord` / `WordIterator` 와 동형인
 * 관례)에 위임한다. 경계 판정을 자체 구현하지 않고 JDK 표준에 위임함으로써 로케일
 * tailoring·서로게이트 페어 처리를 재발명하지 않는다(Domain Layer `android.*` 의존 0).
 *
 * # wordRangeAt 알고리즘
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
 * ## 단어성 판정
 *
 * 세그먼트 문자열의 코드포인트 중 하나라도 [Character.isLetterOrDigit] 이면 단어로 본다.
 * JDK `java.text.BreakIterator` 는 ICU 의 세그먼트 종류(`getRuleStatus`)를 노출하지 않으므로
 * 세그먼트 내용으로 판정한다(서로게이트 페어 안전 — `codePoints()` 사용).
 *
 * # sentenceRangeAt 알고리즘
 *
 * 1. `text` 가 비어 있으면 `null`. `offset` 은 `[0, text.length]` 로 clamp.
 * 2. `BreakIterator.getSentenceInstance(Locale.ROOT)` 로 `offset` 을 감싸는 원시 세그먼트
 *    `[rawStart, rawEnd)` 를 구한다 — `offset == text.length` 이면 직전 세그먼트.
 * 3. `rawEnd` 에서 후행 공백([Character.isWhitespace])을 trim 한 `trimmedEnd` 를 구한다.
 * 4. `trimmedEnd <= rawStart` 면(trim 후 빈 범위) `null`, 아니면 `[rawStart, trimmedEnd)`.
 *
 * 단어와 달리 단어성 검사를 두지 않는다 — 구두점만의 세그먼트도 문장으로 본다. 귀속(어느
 * 세그먼트에 속하는가)은 trim **전** 원시 세그먼트로 판정하므로, 문장 사이 공백 위의
 * `offset` 은 그 공백을 후행으로 둔 앞 문장에 귀속된다. JDK 의 `RuleBasedBreakIterator` 는
 * 약어("Dr.")를 인식하지 않아 각 종결 부호 뒤에서 분절한다 — 이 오분절은 채록된 대가로
 * 수용한다.
 *
 * # paragraphRange
 *
 * `BreakIterator` 없이 `text` 전체 `[0, text.length)`. 빈 문자열이면 `null`.
 *
 * # 기기 편차
 *
 * Android 의 `java.text.BreakIterator` 는 ICU 백엔드, 순수 JVM(단위 테스트)은
 * `RuleBasedBreakIterator` 라 한자·가나처럼 사전 분절이 필요한 스크립트, 그리고 문장
 * 종결부호 뒤 분절 규칙에서 두 구현이 갈릴 수 있다. `Locale.ROOT` 고정은 이 편차를 줄이되
 * 없애지 못한다 — 선택은 영속 상태가 아니므로 `.dnote` 저장 결과에는 영향이 없다.
 *
 * 산식의 규범은 editor Spec §24.10 / §24.1(단어 공용 게이트는 §24.1), 채택 근거는 ADR-0073 / ADR-0116.
 */
internal object TextBoundaryResolver {

    fun wordRangeAt(text: String, offset: Int): TextUnitRange? {
        if (text.isEmpty()) return null
        val clamped = offset.coerceIn(0, text.length)

        val iterator = BreakIterator.getWordInstance(Locale.ROOT)
        iterator.setText(text)

        if (clamped < text.length) {
            val start = if (iterator.isBoundary(clamped)) clamped else iterator.preceding(clamped)
            val end = iterator.following(clamped)
            if (isWordSegment(text, start, end)) {
                return TextUnitRange(start, end)
            }
            return precedingWordFallback(iterator, text, clamped, segmentStart = start)
        }

        return precedingWordFallback(iterator, text, clamped, segmentStart = clamped)
    }

    fun sentenceRangeAt(text: String, offset: Int): TextUnitRange? {
        if (text.isEmpty()) return null
        val clamped = offset.coerceIn(0, text.length)

        val iterator = BreakIterator.getSentenceInstance(Locale.ROOT)
        iterator.setText(text)

        val rawStart: Int
        val rawEnd: Int
        if (clamped < text.length) {
            rawStart = if (iterator.isBoundary(clamped)) clamped else iterator.preceding(clamped)
            rawEnd = iterator.following(clamped)
        } else {
            rawEnd = clamped
            rawStart = iterator.preceding(clamped)
        }
        if (rawStart == BreakIterator.DONE || rawEnd == BreakIterator.DONE) return null

        var trimmedEnd = rawEnd
        while (trimmedEnd > rawStart && Character.isWhitespace(text[trimmedEnd - 1])) {
            trimmedEnd--
        }
        if (trimmedEnd <= rawStart) return null
        return TextUnitRange(rawStart, trimmedEnd)
    }

    fun paragraphRange(text: String): TextUnitRange? {
        if (text.isEmpty()) return null
        return TextUnitRange(0, text.length)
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
    ): TextUnitRange? {
        if (segmentStart <= 0) return null
        if (!Character.isLetterOrDigit(text.codePointBefore(offset))) return null

        val fallbackEnd = segmentStart
        val fallbackStart = iterator.preceding(fallbackEnd)
        if (fallbackStart == BreakIterator.DONE) return null
        return if (isWordSegment(text, fallbackStart, fallbackEnd)) {
            TextUnitRange(fallbackStart, fallbackEnd)
        } else {
            null
        }
    }

    private fun isWordSegment(text: String, start: Int, end: Int): Boolean =
        start < end && text.substring(start, end).codePoints().anyMatch(Character::isLetterOrDigit)
}
