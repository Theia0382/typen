package com.starpiece.docunote.presentation.layout

import android.util.Log
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.ILineBreaker
import com.starpiece.docunote.domain.layout.ITextMeasurement
import com.starpiece.docunote.domain.layout.LayoutConstants
import com.starpiece.docunote.domain.layout.model.LineInfo
import com.starpiece.docunote.domain.layout.model.LineSegment
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import kotlin.math.abs
import kotlin.math.max

/**
 * Android Paint.breakText() 기반 줄 바꿈 구현체
 *
 * Paragraph의 Run들을 순회하면서 주어진 contentWidth 내에서
 * 줄 바꿈 위치를 결정하고 ParagraphLineLayout을 생성한다.
 *
 * Clean Architecture:
 * - Presentation Layer (Android Framework 의존성 허용)
 * - ILineBreaker 인터페이스 구현 (Domain Layer에 정의)
 * - ITextMeasurement를 통해 Paint.breakText() 사용 (추상화 유지)
 *
 * 알고리즘:
 * 1. Paragraph의 Run 목록을 순서대로 순회
 * 2. 각 Run의 텍스트에 대해 ITextMeasurement.breakText()로 줄 바꿈 위치 결정
 * 3. 줄이 가득 차면 LineInfo를 생성하고 새 줄 시작
 * 4. 줄 높이는 해당 줄의 모든 세그먼트 중 최대 ascent + 최대 descent로 결정
 * 5. lineSpacing 배수를 줄 높이에 적용
 *
 * 엣지 케이스 처리:
 * - 빈 Paragraph: 기본 높이 1줄 반환
 * - 단일 문자 > contentWidth: 강제 1문자 배치 (무한루프 방지)
 * - lineSpacing 0 이하: 최소 0.5로 보정
 * - contentWidthEMU 0 이하: 최소 1 EMU로 방어
 *
 * 성능 고려:
 * - MutableList 재사용으로 GC 압력 최소화
 * - PaintPool의 FontMetrics 캐싱 활용
 * - Run별 breakText() 호출 최소화
 *
 * @property textMeasurement 텍스트 측정 인터페이스 (breakText, measureTextWidth)
 * @property paintPool Paint 객체 풀 (FontMetrics 조회용)
 *
 * @see ILineBreaker
 * @see ITextMeasurement
 * @see PaintPool
 * @see ParagraphLineLayout
 */
class AndroidLineBreaker(
    private val textMeasurement: ITextMeasurement,
    private val paintPool: PaintPool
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
         * contentWidthEMU 최소값
         *
         * 0 이하의 contentWidth는 레이아웃 계산이 불가능하므로
         * 최소 1 EMU를 보장한다.
         */
        private const val MIN_CONTENT_WIDTH_EMU = 1
    }

    /**
     * Paragraph의 줄 바꿈 레이아웃 계산
     *
     * Paragraph의 모든 Run을 순회하면서 contentWidthEMU 내에서
     * 줄 바꿈을 계산하고, 각 줄의 높이와 baseline을 결정한다.
     *
     * @param paragraph 줄 바꿈할 Paragraph
     * @param contentWidthEMU 콘텐츠 영역 너비 (EMU, 여백 제외)
     * @param dpi 화면 DPI (EMU-Pixel 변환용)
     * @return 줄 바꿈 결과 (ParagraphLineLayout)
     */
    override fun calculateLineLayout(
        paragraph: Paragraph,
        contentWidthEMU: Int,
        dpi: Float
    ): ParagraphLineLayout {
        // 방어적 처리: contentWidthEMU 최소값 보장
        // NOTE: contentWidthEMU(Int) → emuToPixel(Long) 호환을 위한 .toLong() 잠정 narrow 변환.
        //       DOCUNOTE-163 Phase 2 Stage 8 (Planning §4.1 Stage 8) — ILineBreaker.calculateLineLayout
        //       시그니처의 contentWidthEMU: Int 보존 (LineLayout API Long 격상은 DOCUNOTE-175 영역).
        val safeContentWidthEMU = max(contentWidthEMU, MIN_CONTENT_WIDTH_EMU)
        val contentWidthPixel = CoordinateSystem.emuToPixel(safeContentWidthEMU.toLong(), dpi)

        // lineSpacing 보정: 0 이하이면 최소 0.5
        val lineSpacing = max(paragraph.format.lineSpacing, MIN_LINE_SPACING)

        // firstLineIndent를 Pixel로 변환
        // NOTE: firstLineIndent(Int) → emuToPixel(Long) 호환을 위한 .toLong() 잠정 narrow 변환.
        //       DOCUNOTE-163 Phase 3 Stage 10 (TextFormat.ParagraphFormat indent Long 격상, DEF-27 a)
        //       완료 시점에 자연 해소. 비교 literal `!= 0` 는 firstLineIndent(Int) 정합.
        val firstLineIndentPixel = if (paragraph.format.firstLineIndent != 0) {
            CoordinateSystem.emuToPixel(paragraph.format.firstLineIndent.toLong(), dpi)
        } else {
            0f
        }

        val runs = paragraph.runs

        // 빈 Paragraph 처리: 기본 높이의 빈 줄 1개 반환
        // DOCUNOTE-158 Stage 5: v2 ParagraphId → String 정합 (paragraph.id.raw).
        // [ParagraphLineLayout.paragraphId] 는 String 타입이므로 v2 typed value class 의 raw 로 위임.
        if (runs.isEmpty() || runs.all { it.text.isEmpty() }) {
            return createEmptyParagraphLayout(paragraph.id.raw, lineSpacing, dpi)
        }

        val lines = mutableListOf<LineInfo>()
        val currentLineSegments = mutableListOf<LineSegment>()
        var currentLineWidthPixel = 0f
        var currentLineMaxAscent = 0f
        var currentLineMaxDescent = 0f
        var lineIndex = 0

        // 첫 줄에 firstLineIndent 적용
        var availableWidthPixel = contentWidthPixel - firstLineIndentPixel

        for (run in runs) {
            // 빈 Run 스킵
            if (run.text.isEmpty()) {
                continue
            }

            var runOffset = 0

            while (runOffset < run.text.length) {
                var remainingWidthPixel = availableWidthPixel - currentLineWidthPixel

                // 현재 줄에 남은 공간이 없으면 줄 마무리
                if (remainingWidthPixel <= 0f) {
                    finishLine(
                        lines = lines,
                        segments = currentLineSegments,
                        lineIndex = lineIndex,
                        maxAscent = currentLineMaxAscent,
                        maxDescent = currentLineMaxDescent,
                        lineSpacing = lineSpacing,
                        dpi = dpi
                    )
                    lineIndex++
                    // 두 번째 줄부터는 firstLineIndent 미적용
                    availableWidthPixel = contentWidthPixel
                    currentLineWidthPixel = 0f
                    currentLineMaxAscent = 0f
                    currentLineMaxDescent = 0f
                    remainingWidthPixel = availableWidthPixel
                }

                // Paint.breakText()로 들어가는 문자 수 계산
                var charCount = textMeasurement.breakText(
                    format = run.format,
                    text = run.text,
                    start = runOffset,
                    end = run.text.length,
                    maxWidthPixel = remainingWidthPixel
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
                            maxAscent = currentLineMaxAscent,
                            maxDescent = currentLineMaxDescent,
                            lineSpacing = lineSpacing,
                            dpi = dpi
                        )
                        lineIndex++
                        availableWidthPixel = contentWidthPixel
                        currentLineWidthPixel = 0f
                        currentLineMaxAscent = 0f
                        currentLineMaxDescent = 0f
                        continue
                    }
                }

                // 세그먼트 생성
                val segmentStart = runOffset
                val segmentEnd = runOffset + charCount

                // 세그먼트 너비 측정
                // NOTE: pixelToEMU(Long) 반환 → LineSegment.widthEMU(Int) 호환을 위한 .toInt() 잠정 narrow 변환.
                //       DOCUNOTE-175 영역 (LineLayout API Long 격상 — LineSegment.widthEMU / LineInfo.lineHeight /
                //       LineInfo.baselineOffset / LineInfo.width) 완료 시점에 자연 해소.
                val segmentWidthPixel = textMeasurement.measureTextWidth(
                    run.format, run.text, segmentStart, segmentEnd
                )
                val segmentWidthEMU = CoordinateSystem.pixelToEMU(segmentWidthPixel, dpi).toInt()

                // FontMetrics 갱신 (줄 높이 계산용)
                val fontMetrics = paintPool.getFontMetrics(run.format)
                currentLineMaxAscent = max(currentLineMaxAscent, abs(fontMetrics.ascent))
                currentLineMaxDescent = max(currentLineMaxDescent, fontMetrics.descent)

                val segment = LineSegment(
                    run = run,
                    startOffset = segmentStart,
                    endOffset = segmentEnd,
                    widthEMU = segmentWidthEMU
                )
                currentLineSegments.add(segment)
                currentLineWidthPixel += segmentWidthPixel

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
                maxAscent = currentLineMaxAscent,
                maxDescent = currentLineMaxDescent,
                lineSpacing = lineSpacing,
                dpi = dpi
            )
        }

        // totalHeight 계산
        val totalHeight = lines.sumOf { it.lineHeight }

        if (BuildConfig.DEBUG) {
            Log.d(TAG, """
                ===== calculateLineLayout 완료 =====
                paragraphId: ${paragraph.id}
                runs: ${runs.size}
                contentWidthEMU: $safeContentWidthEMU
                contentWidthPixel: $contentWidthPixel
                lineSpacing: $lineSpacing
                firstLineIndentPixel: $firstLineIndentPixel
                lineCount: ${lines.size}
                totalHeight: $totalHeight EMU
                ===================================
            """.trimIndent())
        }

        // DOCUNOTE-158 Stage 5: v2 ParagraphId → String 정합 (paragraph.id.raw).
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
     * - rawLineHeight = maxAscent + maxDescent (줄에서 가장 큰 폰트 기준)
     * - rawLineHeightEMU로 변환 후 lineSpacing 배수 적용
     *
     * baseline 계산:
     * - baselineOffset = maxAscent (줄 상단에서 baseline까지의 거리)
     *
     * @param lines 줄 목록 (여기에 새 줄이 추가됨)
     * @param segments 현재 줄의 세그먼트 목록 (마무리 후 clear됨)
     * @param lineIndex 현재 줄 인덱스
     * @param maxAscent 현재 줄의 최대 ascent (pixel, 양수)
     * @param maxDescent 현재 줄의 최대 descent (pixel, 양수)
     * @param lineSpacing 줄 간격 배수
     * @param dpi 화면 DPI
     */
    private fun finishLine(
        lines: MutableList<LineInfo>,
        segments: MutableList<LineSegment>,
        lineIndex: Int,
        maxAscent: Float,
        maxDescent: Float,
        lineSpacing: Float,
        dpi: Float
    ) {
        // lineHeight 계산 (EMU)
        // NOTE: pixelToEMU(Long) / pointToEMU(Long) 반환 → LineInfo.lineHeight/baselineOffset(Int) 호환을 위한 .toInt() 잠정 narrow 변환.
        //       DOCUNOTE-175 영역 (LineLayout API Long 격상 — LineInfo.lineHeight / LineInfo.baselineOffset)
        //       완료 시점에 자연 해소.
        val rawLineHeightPixel = maxAscent + maxDescent

        // ascent/descent가 둘 다 0인 경우 (세그먼트 없는 빈 줄 등) 기본 높이 사용
        val rawLineHeightEMU: Int = if (rawLineHeightPixel > 0f) {
            CoordinateSystem.pixelToEMU(rawLineHeightPixel, dpi).toInt()
        } else {
            CoordinateSystem.pointToEMU(LayoutConstants.DEFAULT_LINE_HEIGHT_PT).toInt()
        }

        // lineSpacing 적용
        val lineHeightEMU = (rawLineHeightEMU * lineSpacing).toInt()

        // baseline offset (EMU, 줄 top 기준)
        // lineSpacing이 적용된 줄 높이 내에서 baseline 위치:
        // baseline은 ascent 위치에 있음 (줄 상단에서 ascent만큼 내려간 곳)
        //
        // DOCUNOTE-146 Stage 9 (D9): magic 0.8f 을 LayoutConstants.BASELINE_OFFSET_RATIO 로 위임.
        // LayoutEngineImpl 와 동일 SSoT (Double 0.8) 사용으로 baseline 비율 정책의 100% 산술 동등성 보장.
        // Float (0.8f) → Double (0.8) 정밀도 통일 — 일반 production EMU 범위 (~6.35M EMU = 500pt 이하)
        // 에서는 Int 결과 동일, 이론적으로 EMU ≥ 5,242,881 영역에서 ±1 EMU sub-pixel 차이 가능.
        // (AndroidLineBreakerBaselineRatioTest 정밀도 회귀 격리 검증)
        val baselineOffsetEMU: Int = if (maxAscent > 0f) {
            CoordinateSystem.pixelToEMU(maxAscent, dpi).toInt()
        } else {
            (rawLineHeightEMU * LayoutConstants.BASELINE_OFFSET_RATIO).toInt()
        }

        // 줄 실제 너비 (EMU)
        val lineWidthEMU = segments.sumOf { it.widthEMU }

        // DOCUNOTE-152 Iter 2 Stage 1 (DI3): paragraph-안 누적 char offset 산출.
        // 첫 line: 0 + 현재 line segments 길이 합산
        // 후속 line: 직전 line.endCharOffset + 현재 line segments 길이 합산
        // (산출 비용: O(N) 1-pass — segment.endOffset - segment.startOffset 합산만 추가)
        val previousEndCharOffset = if (lines.isEmpty()) 0 else lines.last().endCharOffset
        val lineCharCount = segments.sumOf { it.endOffset - it.startOffset }
        val endCharOffsetForLine = previousEndCharOffset + lineCharCount

        val line = LineInfo(
            lineIndex = lineIndex,
            segments = segments.toList(),
            lineHeight = lineHeightEMU,
            baselineOffset = baselineOffsetEMU,
            width = lineWidthEMU,
            endCharOffset = endCharOffsetForLine
        )
        lines.add(line)

        if (BuildConfig.DEBUG) {
            Log.d(TAG, """
                ===== finishLine =====
                lineIndex: $lineIndex
                segmentCount: ${segments.size}
                maxAscent: $maxAscent px
                maxDescent: $maxDescent px
                rawLineHeightPixel: $rawLineHeightPixel
                rawLineHeightEMU: $rawLineHeightEMU
                lineHeightEMU (lineSpacing=$lineSpacing): $lineHeightEMU
                baselineOffsetEMU: $baselineOffsetEMU
                lineWidthEMU: $lineWidthEMU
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
     * 기본 줄 높이의 빈 줄 1개를 반환한다.
     *
     * 기본 높이: LayoutConstants.DEFAULT_LINE_HEIGHT_PT를 EMU로 변환
     * 기본 baseline: 높이의 80% (타이포그래피 관례)
     *
     * @param paragraphId Paragraph UUID
     * @param lineSpacing 줄 간격 배수
     * @param dpi 화면 DPI (사용되지 않지만 일관성을 위해 전달)
     * @return 빈 줄 1개의 ParagraphLineLayout
     */
    private fun createEmptyParagraphLayout(
        paragraphId: String,
        lineSpacing: Float,
        @Suppress("UNUSED_PARAMETER") dpi: Float
    ): ParagraphLineLayout {
        val rawHeightEMU = CoordinateSystem.pointToEMU(LayoutConstants.DEFAULT_LINE_HEIGHT_PT)
        val lineHeightEMU = (rawHeightEMU * lineSpacing).toInt()
        // DOCUNOTE-146 Stage 9 (D9): magic 0.8f 을 LayoutConstants.BASELINE_OFFSET_RATIO 로 위임.
        // LayoutEngineImpl#createSingleLineLayout 와 동일 SSoT (Double 0.8) 사용 — 빈 Paragraph baseline
        // 의 100% 산술 동등성 보장. 본 위치는 가장 자주 호출되는 fallback 경로 (Run 없는 빈 단락).
        // (AndroidLineBreakerBaselineRatioTest 정밀도 회귀 격리 검증)
        val baselineOffsetEMU = (rawHeightEMU * LayoutConstants.BASELINE_OFFSET_RATIO).toInt()

        // DOCUNOTE-152 Iter 2 Stage 1 (DI3): 빈 paragraph 의 단일 빈 line 은 endCharOffset = 0
        // (segments 0 → char 누적 0). spec v0.3 §3.4 정합 — empty paragraph fit 영역 boundary 자명.
        val emptyLine = LineInfo(
            lineIndex = 0,
            segments = emptyList(),
            lineHeight = lineHeightEMU,
            baselineOffset = baselineOffsetEMU,
            width = 0,
            endCharOffset = 0
        )

        if (BuildConfig.DEBUG) {
            Log.d(TAG, """
                ===== createEmptyParagraphLayout =====
                paragraphId: $paragraphId
                rawHeightEMU: $rawHeightEMU
                lineHeightEMU (lineSpacing=$lineSpacing): $lineHeightEMU
                baselineOffsetEMU: $baselineOffsetEMU
                ======================================
            """.trimIndent())
        }

        return ParagraphLineLayout(
            paragraphId = paragraphId,
            lines = listOf(emptyLine),
            totalHeight = lineHeightEMU
        )
    }
}
