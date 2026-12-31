package com.starpiece.typen.core.layout.engine

import com.starpiece.typen.core.document.formula.FormulaFontIdentity
import com.starpiece.typen.core.document.geometry.CoordinateSystem
import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.core.layout.ILineBreaker
import com.starpiece.typen.core.layout.ITextMeasurement
import com.starpiece.typen.core.layout.LayoutConstants
import com.starpiece.typen.core.layout.model.LineInfo
import com.starpiece.typen.core.layout.model.LineSegment
import com.starpiece.typen.core.layout.model.ParagraphLineLayout
import kotlin.math.max
import com.starpiece.typen.core.document.model.ParagraphFormat

/**
 * ITextMeasurement 기반 줄 바꿈 — 문단의 줄 배치 알고리즘
 *
 * Paragraph의 Run들을 순회하면서 주어진 contentWidth 내에서
 * 줄 바꿈 위치를 결정하고 ParagraphLineLayout을 생성한다.
 *
 * 구조:
 * - ILineBreaker 인터페이스 구현 — 레이아웃 엔진이 이 seam 으로 부른다
 * - 글자 측정만 플랫폼에 맡긴다: ITextMeasurement 는 서식과 문자열만 받고, Android 구현은 typography 가 제공한다
 * - EMU 좌표계 내에서 완결적으로 동작 (DPI 파라미터 불필요)
 *
 * 알고리즘:
 * 1. Paragraph의 Run 목록을 순서대로 순회
 * 2. 각 Run의 텍스트에 대해 ITextMeasurement.breakText()로 줄 바꿈 위치 결정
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
 * - ITextMeasurement 구현체의 FontMetrics 캐싱 활용
 * - Run별 breakText() 호출 최소화
 *
 * @property textMeasurement 텍스트 측정 인터페이스 (breakText, measureTextWidth, getTextHeight, getBaselineOffset)
 * @param formulaFonts 수식 상자의 유효 판정에 쓰는 지금의 수식 폰트 정체
 *
 * @see ILineBreaker
 * @see ITextMeasurement
 * @see ParagraphLineLayout
 */
class LineBreaker(
    private val textMeasurement: ITextMeasurement,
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
        private const val MIN_CONTENT_WIDTH_EMU = 1L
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
        contentWidthEmu: Long
    ): ParagraphLineLayout {
        // 방어적 처리: contentWidthEmu 최소값 보장
        val safeContentWidthEmu = max(contentWidthEmu, MIN_CONTENT_WIDTH_EMU)

        // lineSpacing 보정: 하한(ParagraphFormat.MIN_LINE_SPACING) 미만이면 하한
        val lineSpacing = max(paragraph.format.lineSpacing, ParagraphFormat.MIN_LINE_SPACING)

        // firstLineIndent (이미 EMU Long)
        val firstLineIndentEmu = paragraph.format.firstLineIndent

        val runs = paragraph.runs

        // 빈 Paragraph 처리: 첫 Run(carrier) 서식 기반 높이의 빈 줄 1개 반환
        // (carrier 부재 시 TextFormat.DOCUMENT_DEFAULT)
        if (runs.isEmpty() || runs.all { it.text.isEmpty() }) {
            return createEmptyParagraphLayout(paragraph, lineSpacing)
        }

        val lines = mutableListOf<LineInfo>()
        val currentLineSegments = mutableListOf<LineSegment>()
        var currentLineWidthEmu = 0L
        var currentLineMaxHeight = 0L           // EMU — max(getTextHeight(format))
        var currentLineMaxBaselineOffset = 0L   // EMU — max(getBaselineOffset(format))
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
            currentLineWidthEmu = 0L
            currentLineMaxHeight = 0L
            currentLineMaxBaselineOffset = 0L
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
                currentLineMaxHeight = max(currentLineMaxHeight, textMeasurement.getTextHeight(run.format))
                currentLineMaxBaselineOffset = max(currentLineMaxBaselineOffset, textMeasurement.getBaselineOffset(run.format))
                currentLineFormula = FormulaExtent(
                    ascent = max(currentLineFormula?.ascent ?: 0L, box.ascent),
                    descent = max(currentLineFormula?.descent ?: 0L, box.descent)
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
                if (availableWidthEmu - currentLineWidthEmu <= 0L) {
                    closeLine()
                }
                val remainingWidthEmu = availableWidthEmu - currentLineWidthEmu

                // ITextMeasurement.breakText()로 들어가는 문자 수 계산 (EMU 기반)
                var charCount = textMeasurement.breakText(
                    format = run.format,
                    text = run.text,
                    start = runOffset,
                    end = run.text.length,
                    maxWidthEmu = remainingWidthEmu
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
                currentLineMaxHeight = max(currentLineMaxHeight, textMeasurement.getTextHeight(run.format))
                currentLineMaxBaselineOffset = max(currentLineMaxBaselineOffset, textMeasurement.getBaselineOffset(run.format))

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

        // totalHeight 계산
        val totalHeight = lines.sumOf { it.lineHeight }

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
        maxHeight: Long,
        maxBaselineOffset: Long,
        formula: FormulaExtent?,
        lineSpacing: Float
    ) {
        // raw 높이 · baseline 위 높이(top). 수식 없는 줄은 지금 산식 그대로다 — maxHeight 가 0 인 경우(세그먼트 없는 빈 줄 등)
        // 기본 높이, maxBaselineOffset 이 0 인 경우 높이 비율. 수식이 든 줄은 baseline 위 · 아래를 따로 모은다 — 텍스트 쪽
        // 위 · 아래는 지금 산식의 값(baseline 최댓값 · 높이 최댓값 − baseline 최댓값)이라 수식이 그 안에 들면 텍스트 줄과 같다.
        val rawLineHeightEmu: Long
        val topEmu: Long
        if (formula == null) {
            rawLineHeightEmu = if (maxHeight > 0L) maxHeight else CoordinateSystem.pointToEMU(LayoutConstants.DEFAULT_LINE_HEIGHT_PT)
            topEmu = if (maxBaselineOffset > 0L) {
                maxBaselineOffset
            } else {
                (rawLineHeightEmu * LayoutConstants.BASELINE_OFFSET_RATIO).toLong()
            }
        } else {
            topEmu = max(maxBaselineOffset, formula.ascent)
            val bottomEmu = max((maxHeight - maxBaselineOffset).coerceAtLeast(0L), formula.descent)
            rawLineHeightEmu = topEmu + bottomEmu
        }

        // lineSpacing 적용 — 늘어난 공간은 줄 박스 위쪽(leading)
        val lineHeightEmu = (rawLineHeightEmu * lineSpacing).toLong()
        val leadingEmu = (lineHeightEmu - rawLineHeightEmu).coerceAtLeast(0L)

        // baseline offset (EMU, 줄 top 기준 — leading 만큼 내려 글자를 줄 박스 아래쪽에 붙인다)
        val baselineOffsetEmu: Long = leadingEmu + topEmu

        // 줄 실제 너비 (EMU)
        val lineWidthEmu: Long = segments.sumOf { it.widthEMU }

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
        val safeRawHeightEmu = if (rawHeightEmu > 0L) rawHeightEmu
            else CoordinateSystem.pointToEMU(LayoutConstants.DEFAULT_LINE_HEIGHT_PT)
        val safeBaselineEmu = if (baselineOffsetEmuMeasured > 0L) baselineOffsetEmuMeasured
            else (safeRawHeightEmu * LayoutConstants.BASELINE_OFFSET_RATIO).toLong()

        val lineHeightEmu = (safeRawHeightEmu * lineSpacing).toLong()
        val leadingEmu = (lineHeightEmu - safeRawHeightEmu).coerceAtLeast(0L)

        val emptyLine = LineInfo(
            lineIndex = 0,
            segments = emptyList(),
            lineHeight = lineHeightEmu,
            baselineOffset = safeBaselineEmu + leadingEmu,
            width = 0L,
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
    private data class FormulaExtent(val ascent: Long, val descent: Long)
}
