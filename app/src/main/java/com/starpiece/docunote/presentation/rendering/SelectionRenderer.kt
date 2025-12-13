package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.Log
import com.starpiece.docunote.domain.editor.model.Selection
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.document.model.Run

/**
 * 선택 영역 렌더러
 *
 * 책임:
 * - 선택 영역 하이라이트 렌더링 (반투명 배경)
 * - Paragraph offset 기반 좌표 계산
 *
 * Phase 2 MVP:
 * - 단순 사각형 하이라이트
 * - 단일 Paragraph 선택만 지원
 *
 * Phase 3+ 확장:
 * - 멀티 Paragraph 선택 렌더링
 * - 선택 핸들 (시작/종료) 렌더링
 * - 단어/문장 단위 선택 시각적 피드백
 *
 * 설계 문서: DOCUNOTE-33 선택 영역 구현 계획 Section 2.3.1
 *
 * @property positionCalculator 좌표 변환기
 * @property textRenderer 텍스트 메트릭 계산용
 *
 * 사용 예시:
 * ```kotlin
 * val selectionRenderer = SelectionRenderer(positionCalculator, textRenderer)
 * selection?.let { selectionRenderer.renderSelection(canvas, it) }
 * ```
 */
class SelectionRenderer(
    private val positionCalculator: PositionCalculator,
    private val textRenderer: TextRenderer
) {

    /**
     * 선택 영역 하이라이트 색상 (반투명 파란색)
     *
     * ARGB: 40% 투명도, 파란색 (#00A0FF)
     */
    private val highlightPaint = Paint().apply {
        color = 0x4000A0FF.toInt()  // 40% 투명도 파란색
        style = Paint.Style.FILL
        isAntiAlias = true
    }

    /**
     * 캐싱된 선택 영역 (성능 최적화)
     *
     * 선택 영역이 변경되지 않았으면 좌표 계산을 스킵합니다.
     */
    private var cachedSelection: Selection? = null
    private var cachedRect: RectF? = null

    /**
     * 선택 영역 렌더링
     *
     * 선택 영역을 반투명 파란색으로 하이라이트합니다.
     *
     * @param canvas Android Canvas 객체
     * @param selection 렌더링할 Selection
     * @param paragraphBaselineY Paragraph의 baseline Y 좌표 (픽셀)
     *
     * 구현 로직 (설계 문서 Section 2.3.1 참고):
     * 1. 빈 선택 영역 스킵
     * 2. `paragraph.mapToRun(startOffset/endOffset)` 호출
     * 3. PositionCalculator로 Run 위치 계산
     * 4. TextRenderer로 텍스트 너비/높이 측정
     * 5. 선택 영역 좌표 계산 (startX, endX, topY, bottomY)
     * 6. Canvas.drawRect() 렌더링
     *
     * 성능 최적화:
     * - Paint 재사용 (클래스 레벨에서 한 번만 생성)
     * - 좌표 캐싱 (선택 영역이 변경되지 않았으면 재사용)
     *
     * Phase 2 MVP:
     * - Selection.Single만 지원 (멀티는 Phase 3+)
     */
    fun renderSelection(canvas: Canvas, selection: Selection, paragraphBaselineY: Float) {
        // Phase 2 MVP: Single selection만 지원
        if (selection !is Selection.Single) {
            Log.w(TAG, "renderSelection() - Multi selection not yet supported in Phase 2")
            return
        }

        // 빈 선택 영역 스킵
        if (selection.isEmpty) {
            Log.w(TAG, "renderSelection() - skipping empty selection")
            return
        }

        // 좌표 캐싱 체크
        val rect = if (selection == cachedSelection && cachedRect != null) {
            cachedRect!!
        } else {
            calculateSelectionRect(selection, paragraphBaselineY).also {
                cachedSelection = selection
                cachedRect = it
            }
        }

        // 하이라이트 사각형 렌더링
        canvas.drawRect(rect, highlightPaint)

        Log.d(TAG, "renderSelection() - rect=[$rect], length=${selection.length}, baselineY=$paragraphBaselineY")
    }

    /**
     * 선택 영역 좌표 계산
     *
     * Paragraph offset 기반으로 선택 영역의 화면 좌표를 계산합니다.
     *
     * @param selection 계산할 Selection.Single
     * @param paragraphBaselineY Paragraph의 baseline Y 좌표 (픽셀)
     * @return 선택 영역 사각형 (픽셀 좌표)
     *
     * 계산 과정:
     * 1. Paragraph offset → (Run, Run offset) 매핑
     * 2. Paragraph 내 X 위치 계산 (Run 누적 + offset 너비)
     * 3. TextRenderer로 offset까지의 텍스트 너비 측정
     * 4. Run의 폰트 메트릭으로 높이 계산
     * 5. 최종 사각형 좌표 계산
     *
     * Phase 2 단순화:
     * - 단일 Paragraph 선택만 지원하므로 Y 좌표는 동일
     * - 멀티 Run 선택도 동일한 baseline 기준으로 렌더링
     */
    private fun calculateSelectionRect(selection: Selection.Single, paragraphBaselineY: Float): RectF {
        // 1. Paragraph offset → (Run, Run offset) 매핑
        val (startRun, startRunOffset) = selection.paragraph.mapToRun(selection.startOffset)
        val (endRun, endRunOffset) = selection.paragraph.mapToRun(selection.endOffset)

        if (startRun == null || endRun == null) {
            Log.w(TAG, "calculateSelectionRect() - invalid selection: Run not found")
            return RectF(0f, 0f, 0f, 0f)  // 빈 사각형 반환
        }

        // 2. actualDPI 가져오기 (PositionCalculator에서)
        val actualDPI = (positionCalculator as? com.starpiece.docunote.domain.layout.PositionCalculatorImpl)?.getDPI()
            ?: CoordinateSystem.DEFAULT_DPI

        // 3. 선택 시작 X 좌표 계산 (Paragraph 시작점부터 누적)
        val startX = calculateParagraphOffsetX(selection.paragraph, selection.startOffset, actualDPI)

        // 4. 선택 종료 X 좌표 계산
        val endX = calculateParagraphOffsetX(selection.paragraph, selection.endOffset, actualDPI)

        // 5. 높이 계산 (첫 Run의 폰트 메트릭 기반)
        val paint = createPaintForRun(startRun, actualDPI)
        val metrics = paint.fontMetrics
        val height = metrics.descent - metrics.ascent  // ascent(음수) ~ descent(양수)

        // 6. Y 좌표 계산 (baseline 기준)
        val topY = paragraphBaselineY + metrics.ascent  // ascent는 음수이므로 baseline 위로
        val bottomY = paragraphBaselineY + metrics.descent

        Log.d(TAG, "calculateSelectionRect() - startX=$startX, endX=$endX, topY=$topY, bottomY=$bottomY, baselineY=$paragraphBaselineY")

        return RectF(startX, topY, endX, bottomY)
    }

    /**
     * Paragraph 내 offset 위치의 X 좌표 계산
     *
     * Paragraph 시작점에서 offset까지의 모든 Run 너비를 누적하여 X 좌표를 계산합니다.
     *
     * @param paragraph 대상 Paragraph
     * @param offset Paragraph offset (문자 단위)
     * @param actualDPI 실제 화면 DPI
     * @return X 좌표 (픽셀, Paragraph 시작점 기준)
     *
     * 계산 과정:
     * 1. Paragraph의 각 Run을 순회
     * 2. offset이 속한 Run까지 모든 Run의 너비 누적
     * 3. offset이 속한 Run에서는 offset까지의 텍스트 너비만 추가
     */
    private fun calculateParagraphOffsetX(
        paragraph: com.starpiece.docunote.domain.document.model.Paragraph,
        offset: Int,
        actualDPI: Float
    ): Float {
        if (offset <= 0) {
            return 0f  // Paragraph 시작점
        }

        var currentOffset = 0
        var currentX = 0f

        for (run in paragraph.runs) {
            if (run !is Run) {
                // DrawingElement 등 다른 요소는 스킵 (Phase 2)
                continue
            }

            val runLength = run.text.length

            if (currentOffset + runLength < offset) {
                // 이 Run은 완전히 offset 이전
                val paint = createPaintForRun(run, actualDPI)
                val runWidth = paint.measureText(run.text)
                currentX += runWidth
                currentOffset += runLength
            } else {
                // offset이 이 Run 안에 있음
                val offsetInRun = offset - currentOffset
                val textBefore = run.text.substring(0, offsetInRun)
                val paint = createPaintForRun(run, actualDPI)
                val width = paint.measureText(textBefore)
                currentX += width
                break
            }
        }

        Log.d(TAG, "calculateParagraphOffsetX() - offset=$offset, resultX=$currentX")

        return currentX
    }


    /**
     * Run을 위한 Paint 생성
     *
     * TextRenderer의 createPaint()와 동일한 로직을 사용하여
     * 텍스트 너비 측정이 실제 렌더링과 일치하도록 합니다.
     *
     * @param run 대상 Run
     * @param actualDPI 실제 화면 DPI
     * @return 설정된 Paint 객체
     */
    private fun createPaintForRun(run: Run, actualDPI: Float): Paint {
        val format = run.format

        return Paint().apply {
            // 스타일 플래그 계산
            val style = when {
                format.bold && format.italic -> android.graphics.Typeface.BOLD_ITALIC
                format.bold -> android.graphics.Typeface.BOLD
                format.italic -> android.graphics.Typeface.ITALIC
                else -> android.graphics.Typeface.NORMAL
            }

            // 폰트 패밀리 및 스타일 설정
            typeface = android.graphics.Typeface.create(
                format.fontFamily.toAndroidFontFamily(),
                style
            )

            // 폰트 크기 설정 (TextRenderer와 동일한 변환 로직)
            val fontSizeInPoints = format.fontSize / 2.0f
            textSize = fontSizeInPoints * (actualDPI / 72f)

            isAntiAlias = true
        }
    }

    /**
     * 캐시 초기화
     *
     * 선택 영역이 해제되거나 변경될 때 호출하여 캐시를 초기화합니다.
     *
     * 용도:
     * - SelectionManager.clearSelection() 시
     * - Document 변경 시
     */
    fun clearCache() {
        cachedSelection = null
        cachedRect = null
        Log.d(TAG, "clearCache() - selection cache cleared")
    }

    companion object {
        private const val TAG = "SelectionRenderer"
    }
}
