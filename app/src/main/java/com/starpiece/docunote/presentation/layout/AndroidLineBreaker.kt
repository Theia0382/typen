package com.starpiece.docunote.presentation.layout

import android.util.Log
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.ILineBreaker
import com.starpiece.docunote.domain.layout.ITextMeasurement
import com.starpiece.docunote.domain.layout.LayoutConstants
import com.starpiece.docunote.domain.layout.model.LineInfo
import com.starpiece.docunote.domain.layout.model.LineSegment
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import kotlin.math.max

/**
 * ITextMeasurement 기반 줄 바꿈 구현체
 *
 * Paragraph의 Run들을 순회하면서 주어진 contentWidth 내에서
 * 줄 바꿈 위치를 결정하고 ParagraphLineLayout을 생성한다.
 *
 * Clean Architecture:
 * - Presentation Layer (ITextMeasurement 구현체가 Android Framework 의존)
 * - ILineBreaker 인터페이스 구현 (Domain Layer에 정의)
 * - ITextMeasurement를 통해 측정 수행 (추상화 유지)
 * - EMU 좌표계 내에서 완결적으로 동작 (DPI 파라미터 불필요)
 *
 * 알고리즘:
 * 1. Paragraph의 Run 목록을 순서대로 순회
 * 2. 각 Run의 텍스트에 대해 ITextMeasurement.breakText()로 줄 바꿈 위치 결정
 * 3. 줄이 가득 차면 LineInfo를 생성하고 새 줄 시작
 * 4. 줄 높이는 해당 줄의 모든 세그먼트 중 최대 getTextHeight() 로 결정
 * 5. lineSpacing 배수를 줄 높이에 적용
 *
 * 엣지 케이스 처리:
 * - 빈 Paragraph: TextFormat() default font 기반 높이 1줄 반환
 * - 단일 문자 > contentWidth: 강제 1문자 배치 (무한루프 방지)
 * - lineSpacing 0 이하: 최소 0.5로 보정
 * - contentWidthEmu 0 이하: 최소 1 EMU로 방어
 *
 * 성능 고려:
 * - MutableList 재사용으로 GC 압력 최소화
 * - ITextMeasurement 구현체의 FontMetrics 캐싱 활용
 * - Run별 breakText() 호출 최소화
 *
 * @property textMeasurement 텍스트 측정 인터페이스 (breakText, measureTextWidth, getTextHeight, getBaselineOffset)
 *
 * @see ILineBreaker
 * @see ITextMeasurement
 * @see ParagraphLineLayout
 */
class AndroidLineBreaker(
    private val textMeasurement: ITextMeasurement
) : ILineBreaker {

    companion object {
        private const val TAG = "AndroidLineBreaker"

        /**
         * lineSpacing 최소값
         *
         * lineSpacing이 0이면 줄이 겹치므로 최소 0.5로 보정한다.
         */
        private const val MIN_LINE_SPACING = 0.5f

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

        // lineSpacing 보정: 0 이하이면 최소 0.5
        val lineSpacing = max(paragraph.format.lineSpacing, MIN_LINE_SPACING)

        // firstLineIndent (이미 EMU Long)
        val firstLineIndentEmu = paragraph.format.firstLineIndent

        val runs = paragraph.runs

        // 빈 Paragraph 처리: paragraph.format 의 default font 기반 높이의 빈 줄 1개 반환
        if (runs.isEmpty() || runs.all { it.text.isEmpty() }) {
            return createEmptyParagraphLayout(paragraph, lineSpacing)
        }

        val lines = mutableListOf<LineInfo>()
        val currentLineSegments = mutableListOf<LineSegment>()
        var currentLineWidthEmu = 0L
        var currentLineMaxHeight = 0L           // EMU — max(getTextHeight(format))
        var currentLineMaxBaselineOffset = 0L   // EMU — max(getBaselineOffset(format))
        var lineIndex = 0

        // 첫 줄에 firstLineIndent 적용
        var availableWidthEmu = safeContentWidthEmu - firstLineIndentEmu

        for (run in runs) {
            // 빈 Run 스킵
            if (run.text.isEmpty()) {
                continue
            }

            var runOffset = 0

            while (runOffset < run.text.length) {
                var remainingWidthEmu = availableWidthEmu - currentLineWidthEmu

                // 현재 줄에 남은 공간이 없으면 줄 마무리
                if (remainingWidthEmu <= 0L) {
                    finishLine(
                        lines = lines,
                        segments = currentLineSegments,
                        lineIndex = lineIndex,
                        maxHeight = currentLineMaxHeight,
                        maxBaselineOffset = currentLineMaxBaselineOffset,
                        lineSpacing = lineSpacing
                    )
                    lineIndex++
                    // 두 번째 줄부터는 firstLineIndent 미적용
                    availableWidthEmu = safeContentWidthEmu
                    currentLineWidthEmu = 0L
                    currentLineMaxHeight = 0L
                    currentLineMaxBaselineOffset = 0L
                    remainingWidthEmu = availableWidthEmu
                }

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
                        finishLine(
                            lines = lines,
                            segments = currentLineSegments,
                            lineIndex = lineIndex,
                            maxHeight = currentLineMaxHeight,
                            maxBaselineOffset = currentLineMaxBaselineOffset,
                            lineSpacing = lineSpacing
                        )
                        lineIndex++
                        availableWidthEmu = safeContentWidthEmu
                        currentLineWidthEmu = 0L
                        currentLineMaxHeight = 0L
                        currentLineMaxBaselineOffset = 0L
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
                    run = run,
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
            finishLine(
                lines = lines,
                segments = currentLineSegments,
                lineIndex = lineIndex,
                maxHeight = currentLineMaxHeight,
                maxBaselineOffset = currentLineMaxBaselineOffset,
                lineSpacing = lineSpacing
            )
        }

        // totalHeight 계산
        val totalHeight = lines.sumOf { it.lineHeight }

        if (BuildConfig.DEBUG) {
            Log.d(TAG, """
                ===== calculateLineLayout 완료 =====
                paragraphId: ${paragraph.id}
                runs: ${runs.size}
                contentWidthEmu: $safeContentWidthEmu
                lineSpacing: $lineSpacing
                firstLineIndentEmu: $firstLineIndentEmu
                lineCount: ${lines.size}
                totalHeight: $totalHeight EMU
                ===================================
            """.trimIndent())
        }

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
     * - lineSpacing 배수 적용
     *
     * baseline 계산:
     * - baselineOffset = maxBaselineOffset (줄에서 가장 큰 getBaselineOffset 기준)
     *
     * @param lines 줄 목록 (여기에 새 줄이 추가됨)
     * @param segments 현재 줄의 세그먼트 목록 (마무리 후 clear됨)
     * @param lineIndex 현재 줄 인덱스
     * @param maxHeight 현재 줄의 최대 텍스트 높이 (EMU)
     * @param maxBaselineOffset 현재 줄의 최대 baseline 오프셋 (EMU)
     * @param lineSpacing 줄 간격 배수
     */
    private fun finishLine(
        lines: MutableList<LineInfo>,
        segments: MutableList<LineSegment>,
        lineIndex: Int,
        maxHeight: Long,
        maxBaselineOffset: Long,
        lineSpacing: Float
    ) {
        // maxHeight가 0인 경우 (세그먼트 없는 빈 줄 등) 기본 높이 사용
        val rawLineHeightEmu: Long = if (maxHeight > 0L) {
            maxHeight
        } else {
            CoordinateSystem.pointToEMU(LayoutConstants.DEFAULT_LINE_HEIGHT_PT)
        }

        // lineSpacing 적용
        val lineHeightEmu = (rawLineHeightEmu * lineSpacing).toLong()

        // baseline offset (EMU, 줄 top 기준)
        val baselineOffsetEmu: Long = if (maxBaselineOffset > 0L) {
            maxBaselineOffset
        } else {
            (rawLineHeightEmu * LayoutConstants.BASELINE_OFFSET_RATIO).toLong()
        }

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
            endCharOffset = endCharOffsetForLine
        )
        lines.add(line)

        if (BuildConfig.DEBUG) {
            Log.d(TAG, """
                ===== finishLine =====
                lineIndex: $lineIndex
                segmentCount: ${segments.size}
                maxHeight: $maxHeight EMU
                maxBaselineOffset: $maxBaselineOffset EMU
                rawLineHeightEmu: $rawLineHeightEmu
                lineHeightEmu (lineSpacing=$lineSpacing): $lineHeightEmu
                baselineOffsetEmu: $baselineOffsetEmu
                lineWidthEmu: $lineWidthEmu
                ======================
            """.trimIndent())
        }

        // 상태 초기화
        segments.clear()
    }

    /**
     * 빈 Paragraph의 레이아웃 생성
     *
     * Run이 없거나 모든 Run의 텍스트가 비어있는 경우,
     * TextFormat default font 기반 높이의 빈 줄 1개를 반환한다.
     *
     * TextFormat() (default 생성자 = SANS_SERIF, 11pt, Regular) 기준으로
     * getTextHeight/getBaselineOffset 을 호출하여 실제 font metric 반영.
     * 측정 결과가 0인 경우 (Mock 등) LayoutConstants fallback 사용.
     *
     * @param paragraph Paragraph (id 접근용)
     * @param lineSpacing 줄 간격 배수
     * @return 빈 줄 1개의 ParagraphLineLayout
     */
    private fun createEmptyParagraphLayout(
        paragraph: Paragraph,
        lineSpacing: Float
    ): ParagraphLineLayout {
        // paragraph.format 의 default font 으로 측정
        val defaultFormat = TextFormat()
        val rawHeightEmu = textMeasurement.getTextHeight(defaultFormat)
        val baselineOffsetEmuMeasured = textMeasurement.getBaselineOffset(defaultFormat)

        // rawHeight가 0인 경우 (Mock 등) fallback
        val safeRawHeightEmu = if (rawHeightEmu > 0L) rawHeightEmu
            else CoordinateSystem.pointToEMU(LayoutConstants.DEFAULT_LINE_HEIGHT_PT)
        val safeBaselineEmu = if (baselineOffsetEmuMeasured > 0L) baselineOffsetEmuMeasured
            else (safeRawHeightEmu * LayoutConstants.BASELINE_OFFSET_RATIO).toLong()

        val lineHeightEmu = (safeRawHeightEmu * lineSpacing).toLong()

        val emptyLine = LineInfo(
            lineIndex = 0,
            segments = emptyList(),
            lineHeight = lineHeightEmu,
            baselineOffset = safeBaselineEmu,
            width = 0L,
            endCharOffset = 0
        )

        if (BuildConfig.DEBUG) {
            Log.d(TAG, """
                ===== createEmptyParagraphLayout =====
                paragraphId: ${paragraph.id}
                rawHeightEmu: $safeRawHeightEmu
                lineHeightEmu (lineSpacing=$lineSpacing): $lineHeightEmu
                baselineOffsetEmu: $safeBaselineEmu
                ======================================
            """.trimIndent())
        }

        return ParagraphLineLayout(
            paragraphId = paragraph.id.raw,
            lines = listOf(emptyLine),
            totalHeight = lineHeightEmu
        )
    }
}
