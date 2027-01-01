package com.starpiece.typen.document.layout.domain.engine

import com.starpiece.typen.document.FormulaFontIdentity
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.document.ILineBreaker
import com.starpiece.typen.document.TextMeasurement
import com.starpiece.typen.document.layout.domain.LayoutConstants
import com.starpiece.typen.document.LineInfo
import com.starpiece.typen.document.LineSegment
import com.starpiece.typen.document.ParagraphLineLayout
import kotlin.math.max
import com.starpiece.typen.document.ParagraphFormat

/**
 * TextMeasurement 기반 줄 바꿈 — 문단의 줄 배치 알고리즘
 *
 * Paragraph의 Run들을 순회하면서 주어진 contentWidth 내에서
 * 줄 바꿈 위치를 결정하고 ParagraphLineLayout을 생성한다.
 *
 * 구조:
 * - ILineBreaker 인터페이스 구현 — 레이아웃 엔진이 이 seam 으로 부른다
 * - 글자 측정만 플랫폼에 맡긴다: TextMeasurement 는 서식과 문자열만 받고, Android 구현은 typography 가 제공한다
 * - EMU 좌표계 내에서 완결적으로 동작 (DPI 파라미터 불필요)
 *
 * 알고리즘:
 * 1. Paragraph의 Run 목록을 순서대로 순회
 * 2. 각 Run의 텍스트에 대해 TextMeasurement.breakText()로 줄 바꿈 위치 결정
 * 3. 줄이 가득 차면 LineInfo를 생성하고 새 줄 시작
 * 4. 줄 높이는 해당 줄의 모든 세그먼트 중 최대 getTextHeight() 로 결정
 * 5. lineSpacing 배수를 줄 높이에 적용 — 늘어난 공간([LineInfo.leading])은 줄 박스 위쪽에 두고
 *    baseline 을 그만큼 내려 글자를 줄 박스 아래쪽에 붙인다
 * 6. 수식 Run 은 breakText 대신 [FormulaBoxMeasurer] 가 잰 상자 하나의 segment 로 놓고, 수식이 든 줄만
 *    baseline 위 · 아래 높이를 텍스트 값과 수식 상자 값의 최댓값으로 따로 모은다 — 수식이 없는 줄은 4 그대로다
 *
 * 엣지 케이스 처리:
 * - 빈 Paragraph: 첫 Run(carrier)의 서식 기반 높이 1줄 반환. carrier 가 없으면
 *   [TextFormat.DOCUMENT_DEFAULT] (12pt) 기준
 * - 단일 문자 > contentWidth: 강제 1문자 배치 (무한루프 방지)
 * - 줄보다 넓은 수식: 빈 줄이면 넘쳐도 그 줄에 혼자 둔다
 * - lineSpacing 하한: [ParagraphFormat.MIN_LINE_SPACING] 미만은 하한으로 보정
 * - contentWidthEmu 0 이하: 최소 1 EMU로 방어
 *
 * 성능 고려:
 * - MutableList 재사용으로 GC 압력 최소화
 * - TextMeasurement 구현체의 FontMetrics 캐싱 활용
 * - Run별 breakText() 호출 최소화
 *
 * @property textMeasurement 텍스트 측정 인터페이스 (breakText, measureTextWidth, getTextHeight, getBaselineOffset)
 * @param formulaFonts 수식 상자의 유효 판정에 쓰는 지금의 수식 폰트 정체
 *
 * @see ILineBreaker
 * @see TextMeasurement
 * @see ParagraphLineLayout
 */
class LineBreaker(
    private val textMeasurement: TextMeasurement,
    formulaFonts: FormulaFontIdentity
) : ILineBreaker {

    /** 수식 Run 한 자리의 상자 — 산식은 [FormulaBoxMeasurer] 한 곳이다. */
    private val formulaBoxes = FormulaBoxMeasurer(formulaFonts, textMeasurement)

    companion object {
        /**
         * contentWidthEmu 최소값
         *
         * 0 이하의 contentWidth는 레이아웃 계산이 불가능하므로
         * 최소 1 EMU를 보장한다.
         */
        private val MIN_CONTENT_WIDTH_EMU = Emu(1L)
    }

    /**
     * Paragraph의 줄 바꿈 레이아웃 계산
     *
     * Paragraph의 모든 Run을 순회하면서 contentWidthEmu 내에서
     * 줄 바꿈을 계산하고, 각 줄의 높이와 baseline을 결정한다.
     *
     * @param paragraph 줄 바꿈할 Paragraph
     * @param contentWidthEmu 콘텐츠 영역 너비 (EMU, 여백 제외)
     * @return 줄 바꿈 결과 (ParagraphLineLayout)
     */
    override fun calculateLineLayout(
        paragraph: Paragraph,
        contentWidthEmu: Emu
    ): ParagraphLineLayout {
        // 방어적 처리: contentWidthEmu 최소값 보장
        val safeContentWidthEmu = Emu.max(contentWidthEmu, MIN_CONTENT_WIDTH_EMU)

        // lineSpacing 보정: 하한(ParagraphFormat.MIN_LINE_SPACING) 미만이면 하한
        val lineSpacing = max(paragraph.format.lineSpacing, ParagraphFormat.MIN_LINE_SPACING)

        // firstLineIndent (EMU)
        val firstLineIndentEmu = paragraph.format.firstLineIndent

        val runs = paragraph.runs

        // 빈 Paragraph 처리: 첫 Run(carrier) 서식 기반 높이의 빈 줄 1개 반환
        // (carrier 부재 시 TextFormat.DOCUMENT_DEFAULT)
        if (runs.isEmpty() || runs.all { it.text.isEmpty() }) {
            return createEmptyParagraphLayout(paragraph, lineSpacing)
        }

        val lines = mutableListOf<LineInfo>()
        val currentLineSegments = mutableListOf<LineSegment>()
        var currentLineWidthEmu = Emu.ZERO
        var currentLineMaxHeight = Emu.ZERO           // max(getTextHeight(format))
        var currentLineMaxBaselineOffset = Emu.ZERO   // max(getBaselineOffset(format))
        var currentLineFormula: FormulaExtent? = null  // 수식이 든 줄의 수식 ascent · descent 최댓값 — 수식 없는 줄은 null
        var lineIndex = 0

        // 첫 줄에 firstLineIndent 적용
        var availableWidthEmu = safeContentWidthEmu - firstLineIndentEmu

        /** 현재 줄을 마무리하고 다음 줄 상태로 되돌린다 — 두 번째 줄부터는 firstLineIndent 미적용. */
        fun closeLine() {
            finishLine(
                lines = lines,
                segments = currentLineSegments,
                lineIndex = lineIndex,
                maxHeight = currentLineMaxHeight,
                maxBaselineOffset = currentLineMaxBaselineOffset,
                formula = currentLineFormula,
                lineSpacing = lineSpacing
            )
            lineIndex++
            availableWidthEmu = safeContentWidthEmu
            currentLineWidthEmu = Emu.ZERO
            currentLineMaxHeight = Emu.ZERO
            currentLineMaxBaselineOffset = Emu.ZERO
            currentLineFormula = null
        }

        for (run in runs) {
            // 빈 Run 스킵
            if (run.text.isEmpty()) {
                continue
            }

            // 수식(1 자 원자) — breakText 대신 수식 상자의 advance 로 한 segment. 넘치면 줄을 넘기되, 빈 줄이면
            // 넘쳐도 그 줄에 둔다(텍스트의 강제 1 자와 같은 처분). 수식 Run 서식의 텍스트 높이도 그 줄 텍스트 최댓값에 든다 —
            // 수식만 든 줄도 같은 크기 텍스트 줄 이상이다.
            if (run.isFormula) {
                val box = formulaBoxes.measure(run)
                if (currentLineSegments.isNotEmpty() && box.advance > availableWidthEmu - currentLineWidthEmu) {
                    closeLine()
                }
                currentLineMaxHeight = Emu.max(currentLineMaxHeight, textMeasurement.getTextHeight(run.format))
                currentLineMaxBaselineOffset = Emu.max(currentLineMaxBaselineOffset, textMeasurement.getBaselineOffset(run.format))
                // 앞선 수식이 없으면 0 에서 시작한다 — `?.` 로 꺼내면 값 타입이 감싸지므로 분기로 쓴다
                val previousFormula = currentLineFormula
                currentLineFormula = FormulaExtent(
                    ascent = Emu.max(if (previousFormula == null) Emu.ZERO else previousFormula.ascent, box.ascent),
                    descent = Emu.max(if (previousFormula == null) Emu.ZERO else previousFormula.descent, box.descent)
                )
                currentLineSegments.add(
                    LineSegment(
                        runId = run.id,
                        format = run.format,
                        runText = run.text,
                        startOffset = 0,
                        endOffset = run.text.length,
                        widthEMU = box.advance,
                        formula = box,
                        formulaPiece = run.formula
                    )
                )
                currentLineWidthEmu += box.advance
                continue
            }

            var runOffset = 0

            while (runOffset < run.text.length) {
                // 현재 줄에 남은 공간이 없으면 줄 마무리
                if (availableWidthEmu - currentLineWidthEmu <= Emu.ZERO) {
                    closeLine()
                }
                val remainingWidthEmu = availableWidthEmu - currentLineWidthEmu

                // TextMeasurement.breakText()로 들어가는 문자 수 계산 (EMU 기반)
                var charCount = textMeasurement.breakText(
                    format = run.format,
                    text = run.text,
                    start = runOffset,
                    end = run.text.length,
                    maxWidth = remainingWidthEmu
                )

                if (charCount == 0) {
                    if (currentLineSegments.isEmpty()) {
                        // 첫 문자도 안 들어감 -> 강제로 1문자 넣기 (무한루프 방지)
                        charCount = 1
                    } else {
                        // 줄 마무리 후 재시도 (현재 Run의 다음 부분을 새 줄에서 처리)
                        closeLine()
                        continue
                    }
                }

                // 세그먼트 생성
                val segmentStart = runOffset
                val segmentEnd = runOffset + charCount

                // 세그먼트 너비 측정 (EMU 직접 반환)
                val segmentWidthEmu = textMeasurement.measureTextWidth(
                    run.format, run.text, segmentStart, segmentEnd
                )

                // 텍스트 높이/baseline 갱신 (EMU 직접 반환)
                currentLineMaxHeight = Emu.max(currentLineMaxHeight, textMeasurement.getTextHeight(run.format))
                currentLineMaxBaselineOffset = Emu.max(currentLineMaxBaselineOffset, textMeasurement.getBaselineOffset(run.format))

                val segment = LineSegment(
                    runId = run.id,
                    format = run.format,
                    runText = run.text,
                    startOffset = segmentStart,
                    endOffset = segmentEnd,
                    widthEMU = segmentWidthEmu
                )
                currentLineSegments.add(segment)
                currentLineWidthEmu += segmentWidthEmu

                // 다음 처리 준비
                runOffset = segmentEnd
            }
        }

        // 마지막 줄 마무리
        // 남은 세그먼트가 있거나, 아직 줄이 하나도 없으면 마무리
        if (currentLineSegments.isNotEmpty() || lines.isEmpty()) {
            closeLine()
        }

        // totalHeight 계산 — 줄 높이의 합 (`sumOf` 는 값 타입을 감싸므로 직접 더한다)
        var totalHeight = Emu.ZERO
        for (line in lines) totalHeight += line.lineHeight

        return ParagraphLineLayout(
            paragraphId = paragraph.id.raw,
            lines = lines.toList(),
            totalHeight = totalHeight
        )
    }

    /**
     * 현재 줄을 마무리하고 lines에 추가한다.
     *
     * 줄 높이 계산:
     * - rawLineHeightEmu = maxHeight (줄에서 가장 큰 getTextHeight 기준)
     * - 수식이 든 줄: top = max(maxBaselineOffset, 수식 ascent 최댓값), bottom = max(maxHeight − maxBaselineOffset,
     *   수식 descent 최댓값), rawLineHeightEmu = top + bottom — 수식이 텍스트 박스 안에 들면 텍스트 줄과 같다
     * - lineSpacing 배수 적용
     *
     * 늘어난 공간 · baseline 계산:
     * - leading = max(0, lineHeight − rawLineHeight) — 줄 간격 배수로 늘어난 공간, 줄 박스 위쪽에 둔다
     *   (줄 간격 1.0 이하이면 0)
     * - baselineOffset = maxBaselineOffset (줄에서 가장 큰 getBaselineOffset 기준 — 수식이 든 줄은 top) + leading
     *
     * @param lines 줄 목록 (여기에 새 줄이 추가됨)
     * @param segments 현재 줄의 세그먼트 목록 (마무리 후 clear됨)
     * @param lineIndex 현재 줄 인덱스
     * @param maxHeight 현재 줄의 최대 텍스트 높이 (EMU)
     * @param maxBaselineOffset 현재 줄의 최대 baseline 오프셋 (EMU)
     * @param formula 현재 줄의 수식 ascent · descent 최댓값 — 수식 없는 줄은 null(지금 산식 그대로)
     * @param lineSpacing 줄 간격 배수
     */
    private fun finishLine(
        lines: MutableList<LineInfo>,
        segments: MutableList<LineSegment>,
        lineIndex: Int,
        maxHeight: Emu,
        maxBaselineOffset: Emu,
        formula: FormulaExtent?,
        lineSpacing: Float
    ) {
        // raw 높이 · baseline 위 높이(top). 수식 없는 줄은 지금 산식 그대로다 — maxHeight 가 0 인 경우(세그먼트 없는 빈 줄 등)
        // 기본 높이, maxBaselineOffset 이 0 인 경우 높이 비율. 수식이 든 줄은 baseline 위 · 아래를 따로 모은다 — 텍스트 쪽
        // 위 · 아래는 지금 산식의 값(baseline 최댓값 · 높이 최댓값 − baseline 최댓값)이라 수식이 그 안에 들면 텍스트 줄과 같다.
        val rawLineHeightEmu: Emu
        val topEmu: Emu
        if (formula == null) {
            rawLineHeightEmu = if (maxHeight > Emu.ZERO) maxHeight else LayoutConstants.DEFAULT_LINE_HEIGHT_PT.toEmu()
            topEmu = if (maxBaselineOffset > Emu.ZERO) {
                maxBaselineOffset
            } else {
                Emu((rawLineHeightEmu.value * LayoutConstants.BASELINE_OFFSET_RATIO).toLong())
            }
        } else {
            topEmu = Emu.max(maxBaselineOffset, formula.ascent)
            val bottomEmu = Emu.max((maxHeight - maxBaselineOffset).coerceAtLeast(Emu.ZERO), formula.descent)
            rawLineHeightEmu = topEmu + bottomEmu
        }

        // lineSpacing 적용 — 늘어난 공간은 줄 박스 위쪽(leading)
        val lineHeightEmu = Emu((rawLineHeightEmu.value * lineSpacing).toLong())
        val leadingEmu = (lineHeightEmu - rawLineHeightEmu).coerceAtLeast(Emu.ZERO)

        // baseline offset (EMU, 줄 top 기준 — leading 만큼 내려 글자를 줄 박스 아래쪽에 붙인다)
        val baselineOffsetEmu: Emu = leadingEmu + topEmu

        // 줄 실제 너비 (EMU) — segment 폭의 합 (`sumOf` 는 값 타입을 감싸므로 직접 더한다)
        var lineWidthEmu = Emu.ZERO
        for (segment in segments) lineWidthEmu += segment.widthEMU

        // paragraph 안 누적 char offset 산출
        val previousEndCharOffset = if (lines.isEmpty()) 0 else lines.last().endCharOffset
        val lineCharCount = segments.sumOf { it.endOffset - it.startOffset }
        val endCharOffsetForLine = previousEndCharOffset + lineCharCount

        val line = LineInfo(
            lineIndex = lineIndex,
            segments = segments.toList(),
            lineHeight = lineHeightEmu,
            baselineOffset = baselineOffsetEmu,
            width = lineWidthEmu,
            endCharOffset = endCharOffsetForLine,
            leading = leadingEmu
        )
        lines.add(line)

        // 상태 초기화
        segments.clear()
    }

    /**
     * 빈 Paragraph의 레이아웃 생성
     *
     * Run이 없거나 모든 Run의 텍스트가 비어있는 경우,
     * 첫 Run(carrier)의 서식 기반 높이의 빈 줄 1개를 반환한다.
     *
     * 첫 Run 이 있으면 그 서식(carrier — zero-length 라도 서식은 유효)을, 없으면
     * [TextFormat.DOCUMENT_DEFAULT] (12pt) 를 기준으로 getTextHeight/getBaselineOffset 을
     * 호출하여 실제 font metric 반영. 측정 결과가 0인 경우 (Mock 등) LayoutConstants fallback
     * 사용.
     *
     * @param paragraph Paragraph (id 접근용)
     * @param lineSpacing 줄 간격 배수
     * @return 빈 줄 1개의 ParagraphLineLayout
     */
    private fun createEmptyParagraphLayout(
        paragraph: Paragraph,
        lineSpacing: Float
    ): ParagraphLineLayout {
        // 첫 Run(carrier)의 서식으로 측정 — carrier 가 없는 legacy 빈 문단은 문서 기본 서식으로
        // 낙하한다 ([calculateLineLayout] 빈 문단 분기상 도달하는 빈 문단의 Run 은 carrier 1개뿐이거나 0개).
        val measureFormat = paragraph.runs.firstOrNull()?.format ?: TextFormat.DOCUMENT_DEFAULT
        val rawHeightEmu = textMeasurement.getTextHeight(measureFormat)
        val baselineOffsetEmuMeasured = textMeasurement.getBaselineOffset(measureFormat)

        // rawHeight가 0인 경우 (Mock 등) fallback
        val safeRawHeightEmu = if (rawHeightEmu > Emu.ZERO) rawHeightEmu
            else LayoutConstants.DEFAULT_LINE_HEIGHT_PT.toEmu()
        val safeBaselineEmu = if (baselineOffsetEmuMeasured > Emu.ZERO) baselineOffsetEmuMeasured
            else Emu((safeRawHeightEmu.value * LayoutConstants.BASELINE_OFFSET_RATIO).toLong())

        val lineHeightEmu = Emu((safeRawHeightEmu.value * lineSpacing).toLong())
        val leadingEmu = (lineHeightEmu - safeRawHeightEmu).coerceAtLeast(Emu.ZERO)

        val emptyLine = LineInfo(
            lineIndex = 0,
            segments = emptyList(),
            lineHeight = lineHeightEmu,
            baselineOffset = safeBaselineEmu + leadingEmu,
            width = Emu.ZERO,
            endCharOffset = 0,
            leading = leadingEmu
        )

        return ParagraphLineLayout(
            paragraphId = paragraph.id.raw,
            lines = listOf(emptyLine),
            totalHeight = lineHeightEmu
        )
    }

    /** 수식이 든 줄의 수식 baseline 위 · 아래 최댓값 (EMU). */
    private data class FormulaExtent(val ascent: Emu, val descent: Emu)
}
