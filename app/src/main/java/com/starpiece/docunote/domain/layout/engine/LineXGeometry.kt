package com.starpiece.docunote.domain.layout.engine

import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.layout.ILineBreaker
import com.starpiece.docunote.domain.layout.ITextMeasurement
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout

/**
 * 줄 안 X 기하 — 문단 안 offset ↔ 줄 안 X(contentArea-local EMU)와 run 열의 폭 합. 텍스트 측정
 * 포트([ITextMeasurement])를 쓰는 유일한 협력 객체다.
 *
 * X 원점은 본문(contentArea) 왼쪽 끝이다 — 문단 정렬 오프셋을 반영하지 않는다. 정렬을 레이아웃 질의에
 * 반영할 때 offset → X · X → offset 두 사상이 이 객체에 모여 있다.
 */
internal class LineXGeometry(private val textMeasurement: ITextMeasurement) {

    /**
     * line 안 contentArea-local X 좌표 → (segment, paragraph-안 absolute char offset) 역매핑.
     *
     * `TextHitTester.hitTestInLineLayout` (탭 hit-test)과 [CaretQueries.resolveVerticalNeighbor] (수직 이동 goal X 역매핑)가
     * 공유하는 X→offset 산식의 유일한 정의 — 두 소비자 모두 line index 를 먼저 정한 뒤 (탭은 Y
     * 스캔으로, 수직 이동은 이웃 line 탐색으로) 이 helper 로 X 를 char offset 으로 바꾼다.
     *
     * # 알고리즘 (2-step)
     *
     * **segment / charOffsetInSegment 결정**: [lineIndex] 줄의 segments 순회 + 누적 X 검사.
     * `xInContent` 가 segment 의 누적 X + widthEMU 를 초과하지 않는 첫 segment 가 hit. segment 안
     * char offset 은 [textMeasurement.breakText] 위임으로 산출 (segment 의 Run.text 의
     * [LineSegment.startOffset] ~ [LineSegment.endOffset] 범위, 최대 폭 = xInSeg EMU). 두 fallthrough
     * arm 은 결과가 다르다 — segments 가 비어있으면(빈 paragraph) segmentIndex 0 / offset 0, X 가
     * 모든 segment 너비 합을 초과하면 마지막 segment 의 끝으로 clamp.
     *
     * **paragraph-안 absolute char offset 산출**: [ParagraphLineLayout.lineStartCharOffset] +
     * hit line 안 이전 segments 의 length 합 + segment 안 char offset.
     *
     * # EMU 직접 산술 (textMeasurement.breakText 위임)
     *
     * [textMeasurement.breakText] 의 `maxWidthEmu` 인자에 segment 안 X 좌표 (xInSeg, EMU) 를
     * 직접 전달. 단위 변환은 ITextMeasurement 구현체 내부 책임 — Domain Layer에서는 EMU만 취급.
     *
     * # Domain Layer 순수성
     *
     * `android.*` / `androidx.*` 의존 0. [textMeasurement] 는 Domain Layer interface 위임.
     *
     * @param lineLayout paragraph 의 line layout (Tier 1 캐시 hit / miss 산출 결과)
     * @param lineIndex 대상 줄의 0-based 인덱스 ([lineLayout].lines 안)
     * @param xInContent contentArea-local X 좌표 (EMU)
     * @return (segmentIndex, paragraph-안 absolute char offset)
     */
    fun locateXInLine(
        lineLayout: ParagraphLineLayout,
        lineIndex: Int,
        xInContent: Long
    ): Pair<Int, Int> {
        val hitLine = lineLayout.lines[lineIndex]

        var segmentCumulativeX = 0L
        var hitSegmentIndex = 0
        var charOffsetInSegment = 0
        var foundSegment = false

        for ((segmentIdxCandidate, lineSegment) in hitLine.segments.withIndex()) {
            if (xInContent < segmentCumulativeX + lineSegment.widthEMU) {
                hitSegmentIndex = segmentIdxCandidate
                // segment 안 char offset 산출 — textMeasurement.breakText 위임 (EMU 직접 전달)
                val xInSegmentEmu = (xInContent - segmentCumulativeX).coerceAtLeast(0L)
                // breakText 는 Run.text[start..end) 안에서 maxWidthEmu 안에 들어가는 char count 반환.
                // start = lineSegment.startOffset (LineSegment.startOffset — Run.text 안 0-based offset),
                // end = lineSegment.endOffset.
                val segmentRunText = lineSegment.run.text
                val segmentStartInRun = lineSegment.startOffset
                val segmentEndInRun = lineSegment.endOffset
                val charsFitWithinXInSegment = textMeasurement.breakText(
                    format = lineSegment.run.format,
                    text = segmentRunText,
                    start = segmentStartInRun,
                    end = segmentEndInRun,
                    maxWidthEmu = xInSegmentEmu
                )
                // breakText 반환값은 segment 안 fit char count (segment-local) — 그대로 사용.
                // 단, segment 의 length (= segmentEndInRun - segmentStartInRun) 를 초과하면 clamp.
                charOffsetInSegment = charsFitWithinXInSegment.coerceIn(0, lineSegment.length)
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

        // paragraph-안 absolute char offset 산출.
        val lineStartCharOffset = lineLayout.lineStartCharOffset(lineIndex)
        // hit line 안 이전 segments 의 length 합.
        val charOffsetInLineBeforeHitSegment = hitLine.segments
            .take(hitSegmentIndex)
            .sumOf { it.length }
        val charOffset = lineStartCharOffset + charOffsetInLineBeforeHitSegment + charOffsetInSegment

        return hitSegmentIndex to charOffset
    }

    /**
     * line 안 char offset 의 X 위치 산출 (line 의 segment 누적 X + 부분 폭).
     *
     * # 책임
     *
     * line 의 segments 를 순회하면서 charOffsetInLine 이 속한 segment 까지의 누적 widthEMU + segment
     * 안 부분 폭 ([textMeasurement.measureTextWidth] 위임, EMU 반환) 합산.
     *
     * # boundary 케이스 (segment.widthEMU fast path)
     *
     * - charOffsetInLine == 0 → 0 반환 (line 시작점).
     * - charOffsetInLine 이 segment 의 끝과 정확히 일치 → 누적된 segment.widthEMU 반환 (정밀
     *   재측정 회피 — segment.widthEMU 가 line break 시점의 권위 EMU 값).
     * - charOffsetInLine 이 segment 안 중간 → measureTextWidth (EMU) 로 부분 폭 산출.
     * - charOffsetInLine == line 의 char 합 (또는 초과) → 전체 line.width 반환 (line 끝점).
     * - segments 비어있음 (빈 paragraph / line) → 0 반환.
     *
     * # segment.widthEMU vs measureTextWidth fast path 사유
     *
     * `LineSegment.widthEMU` 는 [ILineBreaker] 가 line break 시점에 산출하여 보유한 권위 EMU 값.
     * `textMeasurement.measureTextWidth` 는 내부적으로 플랫폼 측정 → EMU 변환을 수행하므로 부동
     * 소수점 round-off 가 발생할 수 있음 (line break 시점의 segment.widthEMU 와 미세 차이). segment 끝
     * boundary 케이스 (charOffsetInLine == 누적 + segmentLength) 에서 fast path 적용으로 권위
     * widthEMU 정합 보장.
     *
     * @param line paragraph 의 한 [LineInfo]
     * @param charOffsetInLine line 안 char offset (0-based, 0 ~ line 의 char 합)
     * @return line 의 시작점 기준 X 위치 (EMU)
     */
    fun computeXOffsetInLine(
        line: com.starpiece.docunote.domain.layout.model.LineInfo,
        charOffsetInLine: Int
    ): Long {
        if (charOffsetInLine <= 0) return 0L
        if (line.segments.isEmpty()) return 0L

        var xOffsetEmu = 0L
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
                        // segment 안 중간 — measureTextWidth 가 EMU Long 직접 반환
                        val partialWidthEmu = textMeasurement.measureTextWidth(
                            format = segment.run.format,
                            text = segment.run.text,
                            start = segment.startOffset,
                            end = segment.startOffset + charOffsetInSegment
                        )
                        xOffsetEmu += partialWidthEmu
                    }
                }
                return xOffsetEmu
            }
            xOffsetEmu += segment.widthEMU
            consumed += segmentLength
        }
        // charOffsetInLine 이 line 끝점을 초과하는 경우 — 전체 line.width 반환
        return xOffsetEmu
    }

    /**
     * run 열의 advance 폭 합(EMU) — [textMeasurement] 에 위임하는 단순 합. 줄바꿈·wrap 을
     * 고려하지 않는다 (LayoutEngine KDoc "measureRunsWidth" 참조).
     */
    fun measureRunsWidth(runs: List<Run>): Long =
        runs.sumOf { textMeasurement.measureTextWidth(it.format, it.text) }
}
