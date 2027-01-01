package com.starpiece.typen.document.layout.domain.engine

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.OptionalEmu
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.TextMeasurement
import com.starpiece.typen.document.LineInfo
import com.starpiece.typen.document.LineSegment
import com.starpiece.typen.document.ParagraphLineLayout

/**
 * 줄 안 X 기하 — 문단 안 offset ↔ contentArea-local X(EMU)와 run 열의 폭 합. 텍스트 측정
 * 포트([TextMeasurement])를 쓰는 유일한 협력 객체다. 수식 자리의 폭은 [FormulaBoxMeasurer] 가 잰다.
 *
 * X 원점은 본문(contentArea) 왼쪽 끝이다. 줄의 가로 배치([LineInfo.startX] — 정렬 오프셋과 첫 줄
 * 들여쓰기, [LineInfo.justifyGap] — 양쪽 정렬 간격)는
 * [LineHorizontalPlacement] 가 줄 레이아웃에 실어 두고, 이 객체의 두 사상(offset → X · X → offset)이
 * 그 값을 반영한다 — 렌더러가 같은 배치로 글자를 그리므로 caret · 선택 · hit test 가 그려진 글자와
 * 같은 X 를 쓴다.
 */
internal class LineXGeometry(
    private val textMeasurement: TextMeasurement,
    private val formulaBoxes: FormulaBoxMeasurer
) {

    /**
     * line 안 contentArea-local X 좌표 → (segment, paragraph-안 absolute char offset) 역매핑.
     *
     * `TextHitTester.hitTestInLineLayout` (탭 hit-test)과 [CaretQueries.resolveVerticalNeighbor] (수직 이동 goal X 역매핑)가
     * 공유하는 X→offset 산식의 유일한 정의 — 두 소비자 모두 line index 를 먼저 정한 뒤 (탭은 Y
     * 스캔으로, 수직 이동은 이웃 line 탐색으로) 이 helper 로 X 를 char offset 으로 바꾼다.
     *
     * # 알고리즘
     *
     * 먼저 줄 시작 X 를 뺀 줄 안 X `x' = xInContent − line.startX` 를 만든다. 음수(줄 시작 왼쪽
     * 빈 곳)는 줄 시작으로 착지한다.
     *
     * **간격 없는 줄** ([LineInfo.justifyGap] == 0): [lineIndex] 줄의 segments 순회 + 누적 X 검사.
     * `x'` 가 segment 의 누적 X + widthEMU 를 초과하지 않는 첫 segment 가 hit. segment 안 char
     * offset 은 [textMeasurement.breakText] 위임으로 산출 (segment 의 Run.text 의
     * [LineSegment.startOffset] ~ [LineSegment.endOffset] 범위, 최대 폭 = segment 안 X). 두
     * fallthrough arm 은 결과가 다르다 — segments 가 비어있으면(빈 paragraph) segmentIndex 0 /
     * offset 0, X 가 모든 segment 너비 합을 초과하면 마지막 segment 의 끝으로 clamp.
     *
     * **양쪽 정렬 줄** ([LineInfo.justifyGap] > 0): 분배 단위(줄 안 `[a, b)`, 경계는 0 ·
     * [LineInfo.justifyUnitStarts] · 줄 끝)마다 왼쪽 = `advance(0..a) + gap × u`, 오른쪽 = 왼쪽 +
     * `advance(a..b)` 로 놓고, 오른쪽이 `x'` 이하인 단위 수만큼 진행한 경계가 offset 이다 —
     * 간격 없는 줄의 `breakText`(들어가는 글자 수, 내림)와 같은 의미다. segment 는 그 offset 의
     * 글자가 속한 segment(줄 끝이면 마지막 segment).
     *
     * **paragraph-안 absolute char offset 산출**: [ParagraphLineLayout.lineStartCharOffset] + 줄 안 offset.
     *
     * # EMU 직접 산술 (textMeasurement.breakText 위임)
     *
     * [textMeasurement.breakText] 의 `maxWidthEmu` 인자에 segment 안 X 좌표 (EMU) 를
     * 직접 전달. 단위 변환은 TextMeasurement 구현체 내부 책임 — Domain Layer에서는 EMU만 취급.
     *
     * # Domain Layer 순수성
     *
     * `android.*` / `androidx.*` 의존 0. [textMeasurement] 는 Domain Layer interface 위임.
     *
     * @param lineLayout paragraph 의 line layout (가로 배치가 채워진 Tier 1 캐시 산출 결과)
     * @param lineIndex 대상 줄의 0-based 인덱스 ([lineLayout].lines 안)
     * @param xInContent contentArea-local X 좌표 (EMU)
     * @return (segmentIndex, paragraph-안 absolute char offset)
     */
    fun locateXInLine(
        lineLayout: ParagraphLineLayout,
        lineIndex: Int,
        xInContent: Emu
    ): Pair<Int, Int> {
        val hitLine = lineLayout.lines[lineIndex]
        val xInLine = (xInContent - hitLine.startX).coerceAtLeast(Emu.ZERO)
        val lineStartCharOffset = lineLayout.lineStartCharOffset(lineIndex)
        if (hitLine.justifyGap > Emu.ZERO) {
            val offsetInLine = locateInJustifiedLine(hitLine, xInLine)
            return segmentIndexAt(hitLine, offsetInLine) to lineStartCharOffset + offsetInLine
        }

        var segmentCumulativeX = Emu.ZERO
        var hitSegmentIndex = 0
        var charOffsetInSegment = 0
        var foundSegment = false

        for ((segmentIdxCandidate, lineSegment) in hitLine.segments.withIndex()) {
            if (xInLine < segmentCumulativeX + lineSegment.widthEMU) {
                hitSegmentIndex = segmentIdxCandidate
                val xInSegmentEmu = (xInLine - segmentCumulativeX).coerceAtLeast(Emu.ZERO)
                charOffsetInSegment = if (lineSegment.formula != null) {
                    // 수식(1 자 원자) — 폭의 절반 기준으로 앞 / 뒤 경계에 붙인다
                    if (xInSegmentEmu >= lineSegment.widthEMU / 2) lineSegment.length else 0
                } else {
                    // segment 안 char offset 산출 — textMeasurement.breakText 위임 (EMU 직접 전달).
                    // breakText 는 Run.text[start..end) 안에서 maxWidth 안에 들어가는 char count 반환.
                    textMeasurement.breakText(
                        format = lineSegment.format,
                        text = lineSegment.runText,
                        start = lineSegment.startOffset,
                        end = lineSegment.endOffset,
                        maxWidth = xInSegmentEmu
                    ).coerceIn(0, lineSegment.length) // segment 안 fit char count (segment-local) — segment 길이로 clamp
                }
                foundSegment = true
                break
            }
            segmentCumulativeX += lineSegment.widthEMU
        }

        // segments 가 비어있거나 (빈 paragraph) X 가 모든 segment 너비 합을 초과한 경우,
        // 마지막 segment 의 끝 위치로 fallthrough.
        if (!foundSegment) {
            if (hitLine.segments.isEmpty()) {
                // 빈 paragraph  — segmentIndex = 0 / charOffsetInSegment = 0 자연 정합.
                hitSegmentIndex = 0
                charOffsetInSegment = 0
            } else {
                // X 가 line 의 모든 segment 폭 합 초과 — 마지막 segment 의 끝으로 clamp.
                hitSegmentIndex = hitLine.segments.lastIndex
                charOffsetInSegment = hitLine.segments[hitSegmentIndex].length
            }
        }

        // hit line 안 이전 segments 의 length 합.
        val charOffsetInLineBeforeHitSegment = hitLine.segments
            .take(hitSegmentIndex)
            .sumOf { it.length }
        val charOffset = lineStartCharOffset + charOffsetInLineBeforeHitSegment + charOffsetInSegment

        return hitSegmentIndex to charOffset
    }

    /**
     * 줄 안 char offset 의 contentArea-local X — `line.startX + advance(0..k) + line.justifyGap ×
     * (k 이하에서 시작하는 분배 단위 수)`.
     *
     * 단위 시작 offset 에 놓인 caret 은 그 단위 앞 간격을 넘은 자리(그 단위 글자의 왼쪽)에 선다.
     * 양쪽 정렬이 아닌 줄은 간격 항이 0 이다.
     *
     * # advance(0..k) — segment.widthEMU fast path
     *
     * - charOffsetInLine == 0 → 0 (line 시작점).
     * - charOffsetInLine 이 segment 의 끝과 정확히 일치 → 누적된 segment.widthEMU (정밀 재측정
     *   회피 — segment.widthEMU 가 line break 시점의 권위 EMU 값).
     * - charOffsetInLine 이 segment 안 중간 → measureTextWidth (EMU) 로 부분 폭 산출.
     * - charOffsetInLine == line 의 char 합 (또는 초과) → 전체 segment 폭 합 (line 끝점).
     * - segments 비어있음 (빈 paragraph / line) → 0.
     *
     * `textMeasurement.measureTextWidth` 는 내부적으로 플랫폼 측정 → EMU 변환을 수행하므로 부동
     * 소수점 round-off 가 생길 수 있어, segment 끝 boundary 에서는 권위 widthEMU 를 그대로 쓴다.
     *
     * @param line paragraph 의 한 [LineInfo]
     * @param charOffsetInLine line 안 char offset (0-based, 0 ~ line 의 char 합)
     * @return contentArea-local X (EMU)
     */
    fun xInContentAt(line: LineInfo, charOffsetInLine: Int): Emu =
        line.startX + advanceTo(line, charOffsetInLine) + line.justifyGap * gapsBefore(line, charOffsetInLine)

    /**
     * run 열의 advance 폭 합(EMU) — [textMeasurement] 에 위임하는 단순 합. 줄바꿈·wrap 을
     * 고려하지 않는다 (LayoutEngine KDoc "measureRunsWidth" 참조). 수식 Run 은 수식 상자의 advance 다.
     */
    fun measureRunsWidth(runs: List<Run>): Emu {
        // `sumOf` 는 값 타입을 감싸므로 직접 더한다
        var width = Emu.ZERO
        for (run in runs) {
            width += if (run.isFormula) formulaBoxes.measure(run).advance else textMeasurement.measureTextWidth(run.format, run.text)
        }
        return width
    }

    /** 줄 시작부터 줄 안 offset [charOffsetInLine] 까지 글자 advance 합 (EMU) — 배치(startX · 간격) 미포함. */
    private fun advanceTo(line: LineInfo, charOffsetInLine: Int): Emu {
        if (charOffsetInLine <= 0) return Emu.ZERO
        if (line.segments.isEmpty()) return Emu.ZERO

        var xOffsetEmu = Emu.ZERO
        var consumed = 0
        for (segment in line.segments) {
            val segmentLength = segment.length
            val segmentEndChar = consumed + segmentLength
            if (segmentEndChar >= charOffsetInLine) {
                val charOffsetInSegment = (charOffsetInLine - consumed).coerceIn(0, segmentLength)
                when {
                    charOffsetInSegment <= 0 -> {
                        // segment 시작점 = 누적 X 그대로
                    }
                    charOffsetInSegment == segmentLength -> {
                        // segment 끝점 — segment.widthEMU fast path (권위 EMU 값)
                        xOffsetEmu += segment.widthEMU
                    }
                    else -> {
                        // segment 안 중간 — measureTextWidth 가 EMU 직접 반환
                        xOffsetEmu += textMeasurement.measureTextWidth(
                            format = segment.format,
                            text = segment.runText,
                            start = segment.startOffset,
                            end = segment.startOffset + charOffsetInSegment
                        )
                    }
                }
                return xOffsetEmu
            }
            xOffsetEmu += segment.widthEMU
            consumed += segmentLength
        }
        // charOffsetInLine 이 line 끝점을 초과하는 경우 — 전체 segment 폭 합
        return xOffsetEmu
    }

    /** [charOffsetInLine] 이하에서 시작하는 분배 단위 수 — 그 offset 앞에 놓인 양쪽 정렬 간격의 수. */
    private fun gapsBefore(line: LineInfo, charOffsetInLine: Int): Int =
        line.justifyUnitStarts.count { it <= charOffsetInLine }

    /**
     * 양쪽 정렬 줄에서 줄 안 X [xInLine] 에 들어가는 분배 단위 수만큼 진행한 줄 안 offset.
     *
     * 텍스트 단위는 오른쪽 경계가 X 이하일 때 넘는다. 수식 단위(1 자 원자 — 그 자체로 한 단위)는 왼쪽 + 수식 폭 / 2 가
     * X 이하일 때 넘는다(절반 기준 앞 / 뒤).
     */
    private fun locateInJustifiedLine(line: LineInfo, xInLine: Emu): Int {
        val lineChars = line.segments.sumOf { it.length }
        val bounds = listOf(0) + line.justifyUnitStarts + lineChars
        var fitted = 0
        for (unit in 0 until bounds.size - 1) {
            // 단위 u 의 왼쪽 = advance(0..a) + gap × u, 오른쪽 = advance(0..b) + gap × u
            val unitLeft = advanceTo(line, bounds[unit]) + line.justifyGap * unit
            val unitRight = advanceTo(line, bounds[unit + 1]) + line.justifyGap * unit
            val formulaWidth = formulaWidthAt(line, bounds[unit], bounds[unit + 1])
            val threshold = when (formulaWidth) {
                is OptionalEmu.Some -> unitLeft + formulaWidth.value / 2
                OptionalEmu.None -> unitRight
            }
            if (threshold > xInLine) break
            fitted = unit + 1
        }
        return bounds[fitted]
    }

    /** 줄 안 `[start, end)` 가 수식 segment 하나이면 그 폭, 아니면 null. */
    private fun formulaWidthAt(line: LineInfo, start: Int, end: Int): OptionalEmu {
        if (end - start != 1) return OptionalEmu.None
        val segment = line.segments.getOrNull(segmentIndexAt(line, start)) ?: return OptionalEmu.None
        return if (segment.formula != null) OptionalEmu.Some(segment.widthEMU) else OptionalEmu.None
    }

    /** 줄 안 offset 의 글자가 속한 segment index — 줄 끝(또는 빈 줄)이면 마지막 segment(빈 줄은 0). */
    private fun segmentIndexAt(line: LineInfo, charOffsetInLine: Int): Int {
        var consumed = 0
        for ((index, segment) in line.segments.withIndex()) {
            if (charOffsetInLine < consumed + segment.length) return index
            consumed += segment.length
        }
        return line.segments.lastIndex.coerceAtLeast(0)
    }
}
