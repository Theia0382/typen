package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.document.model.textLength

/**
 * [changedTextRange] 가 산출하는 문자 범위 — after 문서 모델 좌표(문단 id + UTF-16 오프셋)
 * 두 지점과, 그 구간에서 사라진 (문자, 서식) 조각.
 *
 * @property removedRuns [startParagraphId]/[endParagraphId] 구간에서 사라진 before 측
 *   (문자, 서식) 조각 — run 경계에서 자른 목록. run 전체를 덮는 조각은 원 [Run] 인스턴스,
 *   일부만 덮는 조각은 원 run 의 id·서식을 승계한 새 [Run]. 문단 구분자는 싣지 않는다.
 */
internal data class TextChangeRange(
    val startParagraphId: ParagraphId,
    val startCharOffset: Int,
    val endParagraphId: ParagraphId,
    val endCharOffset: Int,
    val removedRuns: List<Run>
)

/**
 * 한 페이지의 before·after 문단 목록에서 **실제로 바뀐 문자 범위 하나**를 낸다.
 *
 * 문단 목록을 앞·뒤에서 "같은 문단" 이 이어지는 만큼 걷어(같은 id 이고, 같은 인스턴스이거나
 * 내용 — [Paragraph.format] 과 (문자, [TextFormat]) 열, 0 자 문단은 그 열 대신 서식 carrier —
 * 가 같음) 남은 구간만 비교 대상으로 삼는다. 남은 구간을 문단 구분자 토큰을 사이에 둔 한 열로
 * 펼쳐 (문자, 서식) 공통 앞·뒤를 다시 걷어 실제 변경 폭을 좁힌다 — 문단 id 로 앞·뒤 문단만
 * 부분 절단하는 방식은 문단 중간에 새 문단이 여럿 끼어드는 편집(예: 여러 줄 붙여넣기)에서
 * 절단면을 못 찾는다.
 *
 * 남은 구간이 after 쪽에 문단을 하나도 남기지 않으면(문단째 삭제) 삭제 지점 — 공통 앞 바로
 * 다음 after 문단의 시작, 그런 문단이 없으면 마지막 문단의 끝 — 을 한 점으로 낸다. 이 갈래는
 * 문자 열 비교를 거치지 않고 before 구간 전체를 그대로 사라진 조각으로 삼는다.
 *
 * 문단 분할·병합처럼 문자는 하나도 안 바뀌고 문단 구분만 늘거나 줄면, 한 열 비교가 그
 * 구분자 하나만을 변경 폭으로 좁혀 시작·끝이 서로 다른 문단에 걸치는(또는 한 점으로 접히는)
 * 범위를 낸다 — 별도 규칙을 두지 않는다.
 *
 * 같은 id 로 양쪽에 남아있는 문단 쌍 중 [Paragraph.format] 또는 0 자 문단의 서식 carrier 가
 * 다른 문단은, 문자 비교가 그 문단을 건드리지 않았어도(문단 서식은 문단 단위 속성이라 글자
 * 자체는 바뀌지 않을 수 있다) 범위를 그 문단 전체로 넓힌다.
 *
 * 경계는 코드 포인트 경계로 스냅한다 — 서로게이트 쌍을 반으로 자르지 않는다.
 *
 * `android.*` / `androidx.*` 의존 0 — 두 인자만으로 결정되는 순수 함수다.
 *
 * @param beforeParagraphs 대상 페이지의 되돌림 직전 문단 목록(다른 페이지로 옮겨 간 문단은
 *   호출자가 미리 제외한다)
 * @param afterParagraphs 대상 페이지의 되돌림 직후 문단 목록(다른 페이지에서 옮겨 온 문단은
 *   호출자가 미리 제외한다)
 * @return 산출된 [TextChangeRange], 두 목록의 내용이 완전히 같으면(변경 없음) `null`
 */
internal fun changedTextRange(
    beforeParagraphs: List<Paragraph>,
    afterParagraphs: List<Paragraph>
): TextChangeRange? {
    var pre = 0
    val maxPre = minOf(beforeParagraphs.size, afterParagraphs.size)
    while (pre < maxPre && isSameParagraph(beforeParagraphs[pre], afterParagraphs[pre])) pre++

    var suf = 0
    val maxSuf = maxPre - pre
    while (
        suf < maxSuf &&
        isSameParagraph(
            beforeParagraphs[beforeParagraphs.size - 1 - suf],
            afterParagraphs[afterParagraphs.size - 1 - suf]
        )
    ) {
        suf++
    }

    val beforeRange = beforeParagraphs.subList(pre, beforeParagraphs.size - suf)
    val afterRange = afterParagraphs.subList(pre, afterParagraphs.size - suf)

    if (beforeRange.isEmpty() && afterRange.isEmpty()) return null // 내용 동치 — 대상 없음.

    if (afterRange.isEmpty()) {
        // 순수 삭제 — 변경 구간이 after 에 문단을 하나도 남기지 않는다. 자리는 삭제 지점이다:
        // 공통 앞 바로 다음 after 문단의 시작, 그런 문단이 없으면(지운 문단 뒤에 남은 문단이
        // 없음) 마지막 문단의 끝. 사라진 조각은 before 구간 전체.
        val following = afterParagraphs.getOrNull(pre)
        val (slotId, slotOffset) = if (following != null) {
            following.id to 0
        } else {
            val last = afterParagraphs.lastOrNull() ?: return null
            last.id to last.textLength()
        }
        return TextChangeRange(
            startParagraphId = slotId,
            startCharOffset = slotOffset,
            endParagraphId = slotId,
            endCharOffset = slotOffset,
            removedRuns = beforeRange.flatMap { it.runs }
        )
    }

    val beforeColumn = ParagraphColumn(beforeRange)
    val afterColumn = ParagraphColumn(afterRange)

    var prefix = 0
    val maxPrefix = minOf(beforeColumn.tokens.size, afterColumn.tokens.size)
    while (prefix < maxPrefix && beforeColumn.tokens[prefix] == afterColumn.tokens[prefix]) prefix++

    var suffix = 0
    val maxSuffix = maxPrefix - prefix
    while (
        suffix < maxSuffix &&
        beforeColumn.tokens[beforeColumn.tokens.size - 1 - suffix] == afterColumn.tokens[afterColumn.tokens.size - 1 - suffix]
    ) {
        suffix++
    }

    var afterStart = prefix
    var afterEnd = afterColumn.tokens.size - suffix
    val beforeStart = prefix
    val beforeEnd = beforeColumn.tokens.size - suffix

    // 단락 서식 합집합 — 문자 비교가 건드리지 않은 문단이라도 ParagraphFormat/carrier 가
    // 다른 같은 id 쌍은 그 문단 전체를 범위에 합친다.
    val beforeById = beforeRange.associateBy { it.id }
    for (afterParagraph in afterRange) {
        val beforeParagraph = beforeById[afterParagraph.id] ?: continue
        if (!paragraphFormatDiffers(beforeParagraph, afterParagraph)) continue
        val span = afterColumn.paragraphSpan(afterParagraph.id) ?: continue
        afterStart = minOf(afterStart, span.first)
        afterEnd = maxOf(afterEnd, span.last)
    }

    val (startParagraphId, startCharOffset) = afterColumn.positionToModel(afterStart)
    val (endParagraphId, endCharOffset) = afterColumn.positionToModel(afterEnd)

    return TextChangeRange(
        startParagraphId = startParagraphId,
        startCharOffset = startCharOffset,
        endParagraphId = endParagraphId,
        endCharOffset = endCharOffset,
        removedRuns = extractRemovedRuns(beforeColumn, beforeRange, beforeStart, beforeEnd)
    )
}

/**
 * "같은 문단" — 같은 [Paragraph.id] 이고, 그 위에 같은 인스턴스이거나 내용([Paragraph.format]
 * 과 (문자, 서식) 열, 0 자 문단은 서식 carrier)이 같음. id 가 다르면 내용이 같아도 같은
 * 문단이 아니다 — 문단 분할은 우측 조각에 새 id 를 발급한다.
 */
private fun isSameParagraph(before: Paragraph, after: Paragraph): Boolean {
    if (before.id != after.id) return false
    if (before === after) return true
    if (before.format != after.format) return false
    val beforeTokens = before.codepointTokens()
    val afterTokens = after.codepointTokens()
    if (beforeTokens.isEmpty() && afterTokens.isEmpty()) {
        return carrierFormat(before) == carrierFormat(after)
    }
    return beforeTokens == afterTokens
}

/**
 * [Paragraph.format] 이 다르거나, 두 문단이 모두 0 자이고 서식 carrier 가 다르면 `true` —
 * 문자 자체는 그대로라도 강조 범위를 그 문단 전체로 넓혀야 하는 신호.
 */
private fun paragraphFormatDiffers(before: Paragraph, after: Paragraph): Boolean {
    if (before.format != after.format) return true
    val beforeEmpty = before.textLength() == 0
    val afterEmpty = after.textLength() == 0
    return beforeEmpty && afterEmpty && carrierFormat(before) != carrierFormat(after)
}

/** 0 자 문단의 유일 run 서식 — 빈 문단의 문자 서식 carrier(문단당 최대 1 개, 없으면 `null`). */
private fun carrierFormat(paragraph: Paragraph): TextFormat? = paragraph.runs.firstOrNull()?.format

/** [Paragraph] 를 (코드 포인트 문자열, 서식) 목록으로 펼친다 — 서로게이트 쌍을 나누지 않는다. */
private fun Paragraph.codepointTokens(): List<Pair<String, TextFormat>> {
    val result = mutableListOf<Pair<String, TextFormat>>()
    for (run in runs) {
        var i = 0
        while (i < run.text.length) {
            val codePoint = run.text.codePointAt(i)
            val charCount = Character.charCount(codePoint)
            result += run.text.substring(i, i + charCount) to run.format
            i += charCount
        }
    }
    return result
}

/** [changedTextRange] 의 한 열 비교에 쓰는 토큰 — 문자(코드 포인트) 또는 문단 구분자. */
private sealed interface ColumnToken {
    data class Ch(val text: String, val format: TextFormat) : ColumnToken
    data object Sep : ColumnToken
}

/**
 * 문단 목록을 문단 구분자로 이은 한 열로 펼치고, 그 열의 토큰 위치(gap position — 토큰을
 * `k` 개 지난 자리)를 (문단 id, UTF-16 오프셋) 으로 되돌려 사상한다.
 */
private class ParagraphColumn(paragraphs: List<Paragraph>) {

    val tokens: List<ColumnToken>
    private val paragraphInfos: List<ParagraphInfo>

    init {
        val tokenAcc = mutableListOf<ColumnToken>()
        val infoAcc = mutableListOf<ParagraphInfo>()
        paragraphs.forEachIndexed { index, paragraph ->
            if (index > 0) tokenAcc += ColumnToken.Sep
            val codepoints = paragraph.codepointTokens()
            infoAcc += ParagraphInfo(paragraph.id, tokenAcc.size, codepoints)
            codepoints.forEach { (text, format) -> tokenAcc += ColumnToken.Ch(text, format) }
        }
        tokens = tokenAcc
        paragraphInfos = infoAcc
    }

    /**
     * 토큰 위치 [position] 을 그 자리를 품은 문단의 (id, UTF-16 오프셋) 으로 사상한다. 문단
     * 사이 구분자 토큰 자체는 위치가 될 수 없다 — 구분자 바로 앞은 앞 문단의 끝, 바로 뒤는
     * 다음 문단의 0 이 되도록 각 문단이 자신의 처음~끝 자리(양끝 포함)를 배타적으로 품는다.
     */
    fun positionToModel(position: Int): Pair<ParagraphId, Int> {
        val info = paragraphInfos.first { position in it.tokenStart..it.tokenEnd }
        val charOffset = info.codepoints.take(position - info.tokenStart).sumOf { it.first.length }
        return info.id to charOffset
    }

    /** [paragraphId] 문단이 차지하는 토큰 위치 범위(그 문단의 처음부터 끝까지, 양끝 포함). */
    fun paragraphSpan(paragraphId: ParagraphId): IntRange? =
        paragraphInfos.find { it.id == paragraphId }?.let { it.tokenStart..it.tokenEnd }

    /**
     * 토큰 인덱스 범위 [[start], [end]) 와 겹치는 각 문단의 몫을 (문단 id, 문단 안 시작
     * UTF-16 오프셋, 끝 오프셋) 으로 낸다 — [extractRemovedRuns] 의 run 경계 절단 입력.
     */
    fun charRangesInModel(start: Int, end: Int): List<Triple<ParagraphId, Int, Int>> {
        val result = mutableListOf<Triple<ParagraphId, Int, Int>>()
        for (info in paragraphInfos) {
            val overlapStart = maxOf(start, info.tokenStart)
            val overlapEnd = minOf(end, info.tokenEnd)
            if (overlapStart >= overlapEnd) continue
            val charStart = info.codepoints.take(overlapStart - info.tokenStart).sumOf { it.first.length }
            val charEnd = info.codepoints.take(overlapEnd - info.tokenStart).sumOf { it.first.length }
            result += Triple(info.id, charStart, charEnd)
        }
        return result
    }

    private class ParagraphInfo(
        val id: ParagraphId,
        val tokenStart: Int,
        val codepoints: List<Pair<String, TextFormat>>
    ) {
        val tokenEnd: Int = tokenStart + codepoints.size
    }
}

/** [beforeColumn] 의 토큰 범위 [[start], [end]) 를 문단별 run 경계로 잘라 사라진 조각을 만든다. */
private fun extractRemovedRuns(
    beforeColumn: ParagraphColumn,
    beforeRange: List<Paragraph>,
    start: Int,
    end: Int
): List<Run> {
    if (start >= end) return emptyList()
    val byId = beforeRange.associateBy { it.id }
    return beforeColumn.charRangesInModel(start, end).flatMap { (paragraphId, charStart, charEnd) ->
        sliceRuns(byId.getValue(paragraphId), charStart, charEnd)
    }
}

/**
 * [paragraph] 의 UTF-16 오프셋 [[charStart], [charEnd]) 를 run 경계에서 잘라낸다 — run
 * 전체를 덮는 조각은 원 인스턴스, 일부만 덮는 조각은 원 run 의 id·서식을 승계한 새 [Run].
 */
private fun sliceRuns(paragraph: Paragraph, charStart: Int, charEnd: Int): List<Run> {
    if (charStart >= charEnd) return emptyList()
    val result = mutableListOf<Run>()
    var cursor = 0
    for (run in paragraph.runs) {
        val runStart = cursor
        val runEnd = cursor + run.text.length
        cursor = runEnd
        val overlapStart = maxOf(charStart, runStart)
        val overlapEnd = minOf(charEnd, runEnd)
        if (overlapStart >= overlapEnd) continue
        result += if (overlapStart == runStart && overlapEnd == runEnd) {
            run
        } else {
            Run(
                id = run.id,
                text = run.text.substring(overlapStart - runStart, overlapEnd - runStart),
                format = run.format
            )
        }
    }
    return result
}
