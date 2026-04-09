package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.layout.model.LineInfo
import com.starpiece.docunote.domain.layout.model.LineSegment
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import kotlin.math.max

/**
 * ILineBreaker 테스트용 Mock 구현
 *
 * DOCUNOTE-115 Stage 8: 통합 테스트에서 사용하는 결정적(deterministic) LineBreaker.
 *
 * 설계 원칙:
 * - Android Framework 의존성 없음 (Paint, Canvas 미사용)
 * - 고정된 문자당 너비(charWidthEMU)로 줄 바꿈 결정
 * - 테스트에서 줄 바꿈 결과를 예측 가능하게 제어
 *
 * 줄 바꿈 알고리즘:
 * 1. 각 Run을 순회하면서 charWidthEMU * 문자 수로 너비 계산
 * 2. 현재 줄의 누적 너비 + 다음 문자 너비 > contentWidthEMU이면 줄 바꿈
 * 3. 줄 높이는 고정값(lineHeightEMU) 사용
 *
 * 사용 예:
 * ```kotlin
 * // 문자당 100 EMU, 줄 높이 200 EMU
 * val lineBreaker = MockLineBreaker(charWidthEMU = 100, lineHeightEMU = 200)
 * val layoutEngine = LayoutEngineImpl(lineBreaker = lineBreaker)
 * ```
 *
 * @property charWidthEMU 문자당 너비 (EMU, 기본값: 100_000)
 * @property lineHeightEMU 줄 높이 (EMU, 기본값: 200_000)
 * @property baselineRatio baseline 위치 비율 (줄 높이 대비, 기본값: 0.8)
 */
class MockLineBreaker(
    private val charWidthEMU: Int = 100_000,
    private val lineHeightEMU: Int = 200_000,
    private val baselineRatio: Float = 0.8f
) : ILineBreaker {

    /**
     * Paragraph의 줄 바꿈 레이아웃 계산 (결정적 Mock)
     *
     * 문자당 고정 너비를 기준으로 줄 바꿈을 수행한다.
     * dpi 파라미터는 무시한다 (EMU 직접 계산).
     *
     * @param paragraph 줄 바꿈할 Paragraph
     * @param contentWidthEMU 콘텐츠 영역 너비 (EMU)
     * @param dpi 무시됨 (Mock에서는 EMU 직접 계산)
     * @return 줄 바꿈 결과 (ParagraphLineLayout)
     */
    override fun calculateLineLayout(
        paragraph: Paragraph,
        contentWidthEMU: Int,
        dpi: Float
    ): ParagraphLineLayout {
        val runs = paragraph.runs

        // 빈 Paragraph: 기본 높이의 빈 줄 1개
        if (runs.isEmpty() || runs.all { it.text.isEmpty() }) {
            val emptyLine = LineInfo(
                lineIndex = 0,
                segments = emptyList(),
                lineHeight = lineHeightEMU,
                baselineOffset = (lineHeightEMU * baselineRatio).toInt(),
                width = 0
            )
            return ParagraphLineLayout(
                paragraphId = paragraph.id,
                lines = listOf(emptyLine),
                totalHeight = lineHeightEMU
            )
        }

        val safeContentWidth = max(contentWidthEMU, charWidthEMU) // 최소 1문자 폭 보장
        val lines = mutableListOf<LineInfo>()
        val currentSegments = mutableListOf<LineSegment>()
        var currentLineWidth = 0
        var lineIndex = 0

        for (run in runs) {
            if (run.text.isEmpty()) continue

            var runOffset = 0
            while (runOffset < run.text.length) {
                val remainingWidth = safeContentWidth - currentLineWidth

                // 현재 줄에 남은 공간이 없으면 줄 마무리
                if (remainingWidth < charWidthEMU && currentSegments.isNotEmpty()) {
                    lines.add(createLineInfo(lineIndex, currentSegments.toList(), currentLineWidth))
                    currentSegments.clear()
                    currentLineWidth = 0
                    lineIndex++
                    continue
                }

                // 남은 공간에 들어가는 문자 수 계산
                val maxCharsInLine = max(1, remainingWidth / charWidthEMU)
                val availableChars = run.text.length - runOffset
                val charsToPlace = minOf(maxCharsInLine, availableChars)

                val segmentWidth = charsToPlace * charWidthEMU
                currentSegments.add(
                    LineSegment(
                        run = run,
                        startOffset = runOffset,
                        endOffset = runOffset + charsToPlace,
                        widthEMU = segmentWidth
                    )
                )
                currentLineWidth += segmentWidth
                runOffset += charsToPlace

                // 줄이 가득 찼으면 마무리
                if (currentLineWidth >= safeContentWidth && runOffset < run.text.length) {
                    lines.add(createLineInfo(lineIndex, currentSegments.toList(), currentLineWidth))
                    currentSegments.clear()
                    currentLineWidth = 0
                    lineIndex++
                }
            }
        }

        // 마지막 줄 마무리
        if (currentSegments.isNotEmpty() || lines.isEmpty()) {
            lines.add(createLineInfo(lineIndex, currentSegments.toList(), currentLineWidth))
        }

        val totalHeight = lines.sumOf { it.lineHeight }

        return ParagraphLineLayout(
            paragraphId = paragraph.id,
            lines = lines.toList(),
            totalHeight = totalHeight
        )
    }

    /**
     * LineInfo 생성 헬퍼
     */
    private fun createLineInfo(lineIndex: Int, segments: List<LineSegment>, width: Int): LineInfo {
        return LineInfo(
            lineIndex = lineIndex,
            segments = segments,
            lineHeight = lineHeightEMU,
            baselineOffset = (lineHeightEMU * baselineRatio).toInt(),
            width = width
        )
    }
}
