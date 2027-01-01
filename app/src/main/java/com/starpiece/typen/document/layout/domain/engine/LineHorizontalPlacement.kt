package com.starpiece.typen.document.layout.domain.engine

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.TextAlignment
import com.starpiece.typen.document.layout.domain.JustifyUnits
import com.starpiece.typen.document.LineInfo
import com.starpiece.typen.document.ParagraphLineLayout

/**
 * 줄 가로 배치 — 문단 정렬과 첫 줄 들여쓰기로 줄마다의 시작 X 와 양쪽 정렬 간격을 정하는 산식의
 * 단일 정의.
 *
 * 줄바꿈기가 낸 [ParagraphLineLayout] 에 [LineInfo.startX] · [LineInfo.justifyGap] ·
 * [LineInfo.justifyUnitStarts] 를 채워 돌려준다. [PageLayoutMetrics.getOrComputeLineLayout] 이 줄바꿈
 * 직후 한 번 부르고 그 결과를 줄 레이아웃 캐시에 넣으므로, 렌더러와 레이아웃 질의(caret · 선택 ·
 * hit test · 상하 이웃 · 적중 게이트)가 같은 배치를 받는다.
 *
 * # 산식 (줄 `i`, 문단의 마지막 줄 여부 `last`)
 *
 * ```
 * indent(i) = i == 0 이면 firstLineIndent, 아니면 0
 * slack     = max(0, contentWidth − indent(i) − line.width)
 * LEFT    → startX = indent(i)
 * CENTER  → startX = indent(i) + slack / 2
 * RIGHT   → startX = indent(i) + slack
 * JUSTIFY → startX = indent(i), 비말단 줄이면 justifyGap = slack / 간격 수 (분배 단위는 [JustifyUnits])
 * ```
 *
 * - 정렬 기준 폭은 본문 폭이다(첫 줄은 들여쓰기를 뺀 가용 폭). 문단의 가장 긴 줄 폭이 아니다.
 * - 줄 끝 공백도 [LineInfo.width] 에 들어 있어 정렬 폭에 포함되고 양쪽 정렬 분배 단위도 된다.
 * - 본문보다 넓은 줄(강제 1문자)은 slack 을 0 으로 접어 들여쓰기 위치에서 시작한다.
 * - 양쪽 정렬의 마지막 줄 · 단위가 하나뿐인 줄 · 간격이 0 이 되는 줄은 왼쪽 정렬과 같다.
 * - 간격은 정수 나눗셈이며 나머지(간격 수 EMU 미만)는 버린다 — 결정론적 정수 산술.
 */
internal class LineHorizontalPlacement(private val justifyUnits: JustifyUnits) {

    /**
     * [layout] 의 줄마다 가로 배치를 채운 레이아웃을 돌려준다. 줄 분할 · 높이 · segment 는 바꾸지 않는다.
     *
     * @param layout 줄바꿈기가 낸 줄 레이아웃
     * @param format 문단 서식 — 정렬 · 첫 줄 들여쓰기를 읽는다
     * @param contentWidthEmu 줄바꿈에 쓴 본문 폭 (EMU) — 0 이하여도 slack 하한 0 이 줄 시작을 들여쓰기 위치로 접는다
     * @return 배치 필드를 채운 줄 레이아웃
     */
    fun place(layout: ParagraphLineLayout, format: ParagraphFormat, contentWidthEmu: Emu): ParagraphLineLayout {
        val lastIndex = layout.lines.lastIndex
        val placedLines = layout.lines.mapIndexed { index, line ->
            placeLine(line, format, contentWidthEmu, isFirst = index == 0, isLast = index == lastIndex)
        }
        return layout.copy(lines = placedLines)
    }

    private fun placeLine(
        line: LineInfo,
        format: ParagraphFormat,
        contentWidthEmu: Emu,
        isFirst: Boolean,
        isLast: Boolean
    ): LineInfo {
        val indent = if (isFirst) format.firstLineIndent else Emu.ZERO
        val slack = (contentWidthEmu - indent - line.width).coerceAtLeast(Emu.ZERO)
        return when (format.alignment) {
            TextAlignment.LEFT -> line.copy(startX = indent, justifyGap = Emu.ZERO, justifyUnitStarts = emptyList())
            TextAlignment.CENTER -> line.copy(startX = indent + slack / 2, justifyGap = Emu.ZERO, justifyUnitStarts = emptyList())
            TextAlignment.RIGHT -> line.copy(startX = indent + slack, justifyGap = Emu.ZERO, justifyUnitStarts = emptyList())
            TextAlignment.JUSTIFY -> {
                val starts = if (isLast) emptyList() else justifyUnits.unitStarts(lineText(line))
                val gap = if (starts.isEmpty()) Emu.ZERO else slack / starts.size
                line.copy(
                    startX = indent,
                    justifyGap = gap,
                    justifyUnitStarts = if (gap.value == 0L) emptyList() else starts
                )
            }
        }
    }

    private fun lineText(line: LineInfo): String = buildString {
        for (segment in line.segments) append(segment.runText, segment.startOffset, segment.endOffset)
    }
}
