package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.findOwningPermanentPage
import com.starpiece.docunote.domain.document.findRunAtOffset
import com.starpiece.docunote.domain.document.flowSegmentsBetween
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.document.model.textLength

/**
 * 선택 서식을 산출하는 순수 함수 모음.
 *
 * - [insertionBase] — 삽입 · 재입력의 base 서식. 선택 대체 프롤로그(editor Spec §4.1.4 참조),
 *   collapsed pending format 소비, 선택 중 새 페이지 첫 문단의 서식 원천(참고: editor Spec §20.3)
 *   세 소비처가 공유하는 base 산식 유일 소유자. 아래 [summarize] 도 보이는 글자가 없는 범위의
 *   균일 값으로 이 산식을 쓴다.
 * - [summarize] — 선택 범위의 필드별 서식 요약. 툴바 서식 표시(editor Spec §11.4.3)가 소비한다.
 * - [summarizeParagraphs] — 선택 범위 문단들의 정렬 · 줄 간격 요약. 툴바의 문단 서식 표시가 소비한다.
 *
 * `SelectionText` / `PageTextSelection` 과 같은 위치 · 가시성(`internal object`) — Domain
 * Layer 순수성 유지(`android.*` 의존 0), [Document] 모델만 읽는다.
 *
 * editor Spec §4.1.4 · §11.4.3.
 */
internal object SelectionFormat {

    /**
     * [selection] 의 삽입 base 서식.
     *
     * - **collapsed**: F(커서 문단, [Cursor.charOffset]) — [findRunAtOffset] 의 경계 규약(직전
     *   Run)을 그대로 따른다(editor Spec §20.2 승계 기준).
     * - **비-collapsed**: Document 순서로 정렬한 start 문단에서 `start.charOffset` 이 속하는
     *   **길이 > 0 인 첫 Run**(선택 첫 문자를 포함하는 Run — 전방 경계)의 format. 시작 문단에
     *   그 offset 이후 문자가 없으면(빈 문단 · 문단 끝에서 시작하는 다단락 선택)
     *   F(start 문단, start.charOffset) 로 폴백한다(zero-length carrier 포함) — 경계에서 앞
     *   Run(평문)이 아니라 선택이 실제로 덮는 첫 문자의 서식을 낸다.
     * - start 문단이 어느 PermanentPage 에도 해상되지 않으면 `null`.
     *
     * 비-collapsed 갈래는 반드시 **삭제 전** Document 에서 호출해야 한다 — 삭제 후 접합
     * 문단에서 F(joinPoint) 를 취하면 head 좌측 조각(선택 앞 문자)의 서식이 되어 값이
     * 달라진다.
     */
    fun insertionBase(document: Document, selection: Selection): TextFormat? {
        val point = if (selection.isCollapsed) {
            selection.anchor
        } else {
            orderSelectionByDocumentPosition(document, selection).start
        }
        val (owner, index) = document.findOwningPermanentPage(point.paragraphId) ?: return null
        val paragraph = owner.flow.paragraphs[index]
        if (selection.isCollapsed) return paragraph.findRunAtOffset(point.charOffset)?.format
        return paragraph.forwardRunAt(point.charOffset)?.format
            ?: paragraph.findRunAtOffset(point.charOffset)?.format
    }

    /**
     * [selection] 범위의 필드별 서식 요약 — 툴바 서식 표시의 원천(editor Spec §11.4.3,
     * ADR-0187).
     *
     * 범위는 서식 적용 명령과 같은 정의를 쓴다: anchor / focus 를 Document 순서로 정렬하고
     * ([orderSelectionByDocumentPositionOrNull]) 흐름별 구간으로 나눈다([flowSegmentsBetween] —
     * 흐름 횡단 선택 포함, ADR-0134). 그 범위와 겹치는 Run 중 **길이 > 0 인 Run 만** 센다 —
     * 겹침은 Run `[runStart, runEnd)` 와 문단 안 범위 `[rangeStart, rangeEnd)` 의 반열림 교차다.
     * 빈 문단 carrier 등 길이 0 Run 은 보이는 글자가 없어 세지 않는다(서식 적용은 carrier 에도
     * 패치를 적용하지만 표시는 보이는 글자만 따른다).
     *
     * 센 Run 들의 서식이 필드마다 모두 같으면 그 값, 하나라도 다르면 `null`(혼합)이다. 인라인 수식 Run 은
     * 글자 크기 · 색만 수식에 쓰므로 그 두 필드에만 센다 — 글꼴 · 굵게 · 기울임 · 밑줄 · 취소선은 텍스트 Run 으로만
     * 모으고, 범위의 보이는 글자가 수식뿐일 때만 수식 Run 들의 값으로 낸다.
     * [TextFormatSummary.leading] 은 범위의 첫 보이는 글자(Document 순서)의 서식이다. 일곱 필드가
     * 모두 혼합이 되면 뒤 Run 은 결과를 바꿀 수 없으므로 순회를 멈춘다.
     *
     * 범위에 보이는 글자가 하나도 없으면(문단 경계만 덮은 선택 등) [insertionBase] — 그 선택
     * 위에 타이핑하면 들어갈 서식 — 를 일곱 필드의 균일 값이자 `leading` 으로 쓴다.
     *
     * @return 요약. [selection] 이 collapsed 이거나, 끝점이 어느 PermanentPage 에도 해상되지
     *   않으면(또는 [insertionBase] 폴백이 해상되지 않으면) `null` — 호출자는 커서 기준 표시로
     *   폴백한다.
     */
    fun summarize(document: Document, selection: Selection): TextFormatSummary? {
        if (selection.isCollapsed) return null
        val ordered = orderSelectionByDocumentPositionOrNull(document, selection) ?: return null
        val segments = document.flowSegmentsBetween(
            startParagraphId = ordered.start.paragraphId,
            startCharOffset = ordered.start.charOffset,
            endParagraphId = ordered.end.paragraphId,
            endCharOffset = ordered.end.charOffset
        ) ?: return null

        val accumulator = SummaryAccumulator()
        scan@ for (segment in segments) {
            val paragraphs = segment.owner.flow.paragraphs
            for (paraIndex in segment.startParaIndex..segment.endParaIndex) {
                val paragraph = paragraphs[paraIndex]
                val rangeStart = if (paraIndex == segment.startParaIndex) segment.startCharOffset else 0
                val rangeEnd = if (paraIndex == segment.endParaIndex) {
                    segment.endCharOffset
                } else {
                    paragraph.textLength()
                }
                var runStart = 0
                for (run in paragraph.runs) {
                    val runEnd = runStart + run.text.length
                    if (run.text.isNotEmpty() && runStart < rangeEnd && rangeStart < runEnd) {
                        accumulator.add(run.format, isFormula = run.isFormula)
                        if (accumulator.allMixed) break@scan
                    }
                    runStart = runEnd
                }
            }
        }
        accumulator.result()?.let { return it }

        val base = insertionBase(document, selection) ?: return null
        return SummaryAccumulator().apply { add(base, isFormula = false) }.result()
    }

    /**
     * [selection] 이 덮는 문단들의 정렬 · 줄 간격 요약 — 툴바 문단 서식 표시의 원천.
     *
     * 대상 문단은 문단 서식 적용과 같은 정의([paragraphFormatTargets] — 끝 char offset 이 0 이어도 끝
     * 문단 포함)다. 필드마다 대상 문단이 모두 같은 값이면 그 값, 하나라도 다르면 `null`(혼합) — 글자
     * 서식 요약([summarize])의 혼합 규칙과 같다. 글자가 없는 빈 문단도 문단 서식을 가지므로 센다.
     *
     * @return 요약. [selection] 이 collapsed 이거나 끝점이 해상되지 않으면 `null` — 호출자는 커서 문단
     *   값으로 폴백한다.
     */
    fun summarizeParagraphs(document: Document, selection: Selection): ParagraphFormatSummary? {
        if (selection.isCollapsed) return null
        val targets = (paragraphFormatTargets(document, selection) as? ParagraphFormatTargets.Resolved)?.targets
            ?: return null
        var alignment: TextAlignment? = null
        var lineSpacing: Float? = null
        var first = true
        for (target in targets) {
            for (paraIndex in target.paraIndices) {
                val format = target.owner.flow.paragraphs[paraIndex].format
                if (first) {
                    alignment = format.alignment
                    lineSpacing = format.lineSpacing
                    first = false
                } else {
                    if (alignment != format.alignment) alignment = null
                    if (lineSpacing != format.lineSpacing) lineSpacing = null
                }
            }
        }
        if (first) return null
        return ParagraphFormatSummary(alignment = alignment, lineSpacing = lineSpacing)
    }

    /**
     * [summarize] 의 필드별 누적기 — 첫 서식이 초기값이자 `leading`, 이후 다른 값이 오면 그
     * 필드는 혼합(`null`)으로 굳는다.
     *
     * 수식 Run 은 글자 크기 · 색만 수식에 쓰므로(ADR-0281) 그 둘만 보이는 글자 전체로 모으고, 글꼴 · 굵게 · 기울임 · 밑줄 ·
     * 취소선은 텍스트 Run 으로만 모은다. 범위의 보이는 글자가 수식뿐이면 그 다섯 필드는 수식 Run 들의 값으로 낸다(빈 집계를
     * 내지 않는다).
     */
    private class SummaryAccumulator {
        private var leading: TextFormat? = null
        private var fontSize: Int? = null
        private var color: Int? = null
        private val text = OtherFields()
        private val formula = OtherFields()

        val allMixed: Boolean
            get() = leading != null && fontSize == null && color == null && text.allMixed

        fun add(format: TextFormat, isFormula: Boolean) {
            if (leading == null) {
                leading = format
                fontSize = format.fontSize
                color = format.color
            } else {
                if (fontSize != format.fontSize) fontSize = null
                if (color != format.color) color = null
            }
            (if (isFormula) formula else text).add(format)
        }

        fun result(): TextFormatSummary? {
            val first = leading ?: return null
            val other = if (text.started) text else formula
            return TextFormatSummary(
                fontFamily = other.fontFamily,
                fontSize = fontSize,
                bold = other.bold,
                italic = other.italic,
                underline = other.underline,
                strikethrough = other.strikethrough,
                color = color,
                leading = first
            )
        }
    }

    /** [SummaryAccumulator] 의 글자 크기 · 색 밖 다섯 필드 — 첫 값이 초기값, 다른 값이 오면 혼합(`null`). */
    private class OtherFields {
        var started = false
            private set
        var fontFamily: FontFamily? = null
            private set
        var bold: Boolean? = null
            private set
        var italic: Boolean? = null
            private set
        var underline: Boolean? = null
            private set
        var strikethrough: Boolean? = null
            private set

        val allMixed: Boolean
            get() = started && fontFamily == null && bold == null && italic == null && underline == null && strikethrough == null

        fun add(format: TextFormat) {
            if (!started) {
                started = true
                fontFamily = format.fontFamily
                bold = format.bold
                italic = format.italic
                underline = format.underline
                strikethrough = format.strikethrough
                return
            }
            if (fontFamily != format.fontFamily) fontFamily = null
            if (bold != format.bold) bold = null
            if (italic != format.italic) italic = null
            if (underline != format.underline) underline = null
            if (strikethrough != format.strikethrough) strikethrough = null
        }
    }

    /**
     * [charOffset] 을 **포함하는**(경계에서는 다음 Run, zero-length carrier 는 건너뜀) 첫
     * [Run].
     *
     * [findRunAtOffset] 이 경계에서 직전 Run 을 돌리는 것과 달리, 본 함수는 그 위치에서
     * 시작하거나 그 위치를 내부에 담은 길이 > 0 인 Run 을 찾는다 — 선택 첫 문자의 소유 Run
     * 은 항상 전방이다. 해당 위치 이후 실 문자가 없으면(문단 끝 · 전량 carrier) `null`.
     */
    private fun Paragraph.forwardRunAt(charOffset: Int): Run? {
        var cumulative = 0
        for (run in runs) {
            val runEnd = cumulative + run.text.length
            if (run.text.isNotEmpty() && charOffset in cumulative until runEnd) return run
            cumulative = runEnd
        }
        return null
    }
}

/**
 * 선택 범위의 필드별 서식 요약 — [SelectionFormat.summarize] 의 반환값.
 *
 * 각 서식 필드는 범위 안 보이는 글자들의 값이 모두 같으면 그 값, 섞였으면 `null`(혼합)이다. 인라인 수식은
 * 글자 크기 · 색에만 들고, 나머지 다섯 필드는 범위에 텍스트 글자가 있으면 텍스트 글자들의 값이다.
 * 툴바가 혼합을 어떻게 보이는지(굵게 등은 꺼짐 · 글자 크기는 빈 칸 · 글자 색은 "정해진 색
 * 없음")는 표시 쪽 규칙이다(ADR-0187).
 *
 * @property fontFamily 글꼴 패밀리, 혼합이면 `null`.
 * @property fontSize 글자 크기(half-points — [TextFormat.fontSize] 와 같은 단위), 혼합이면 `null`.
 * @property bold 굵게, 혼합이면 `null`.
 * @property italic 기울임, 혼합이면 `null`.
 * @property underline 밑줄, 혼합이면 `null`.
 * @property strikethrough 취소선, 혼합이면 `null`.
 * @property color 글자 색(ARGB), 혼합이면 `null`.
 * @property leading 범위의 첫 보이는 글자(Document 순서)의 서식 — 혼합 색의 사용자 지정 편집
 *   시작값 등 대표값이 필요한 곳이 쓴다. 보이는 글자가 없는 범위면 [SelectionFormat.insertionBase].
 */
internal data class TextFormatSummary(
    val fontFamily: FontFamily?,
    val fontSize: Int?,
    val bold: Boolean?,
    val italic: Boolean?,
    val underline: Boolean?,
    val strikethrough: Boolean?,
    val color: Int?,
    val leading: TextFormat
)

/**
 * [SelectionFormat.summarizeParagraphs] 의 결과 — 선택 범위 문단들의 정렬 · 줄 간격. `null` 필드는 혼합.
 *
 * @property alignment 대상 문단이 모두 같은 정렬이면 그 값, 섞이면 `null`
 * @property lineSpacing 대상 문단이 모두 같은 줄 간격(배수)이면 그 값, 섞이면 `null`
 */
internal data class ParagraphFormatSummary(
    val alignment: TextAlignment?,
    val lineSpacing: Float?
)
