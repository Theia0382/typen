package com.starpiece.docunote.presentation.layout

import android.graphics.Paint
import android.util.Log
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.ITextMeasurement

/**
 * Android Paint 기반 텍스트 측정 구현
 *
 * Clean Architecture:
 * - Presentation Layer (Android Framework 의존성 허용)
 * - ITextMeasurement 인터페이스 구현
 * - Domain Layer의 PositionCalculator에 주입
 *
 * 책임:
 * - android.graphics.Paint를 사용한 실제 텍스트 측정
 * - PaintPool을 통한 Paint 재사용으로 성능 최적화
 *
 * Phase 6 Iteration 2: 순환 의존성 제거
 * - DPI 값을 직접 주입받음 (PositionCalculator 의존성 제거)
 * - 명확한 의존성 그래프: dpi → paintPool → textMeasurement → positionCalculator
 *
 * 사용 예:
 * ```kotlin
 * val dpi = screenDensity * 160f
 * val paintPool = PaintPool(dpi)
 * val textMeasurement: ITextMeasurement = AndroidTextMeasurement(paintPool)
 * val positionCalculator = PositionCalculatorImpl(document, screenDensity, textMeasurement)
 * ```
 *
 * @property paintPool Paint 객체 풀
 * @see ITextMeasurement
 * @see PaintPool
 */
class AndroidTextMeasurement(
    private val paintPool: PaintPool
) : ITextMeasurement {

    override fun measureTextWidth(format: TextFormat, text: String): Float {
        if (text.isEmpty()) return 0f
        val paint = paintPool.acquirePaint(format)
        val width = paint.measureText(text)

        if (BuildConfig.DEBUG) {
            Log.d("TextMeasurement", """
                ===== measureTextWidth 호출 (전체 텍스트) =====
                format.fontSize: ${format.fontSize}
                format.fontFamily: ${format.fontFamily}
                format.bold: ${format.bold}
                format.italic: ${format.italic}
                text: '$text'
                text.length: ${text.length}
                paint.textSize: ${paint.textSize}
                paint.typeface: ${paint.typeface}
                결과 (width): $width
                ========================================
            """.trimIndent())
        }

        return width
    }

    override fun getTextHeight(format: TextFormat): Float {
        // DOCUNOTE-43: FontMetricCache 사용
        val metrics = paintPool.getFontMetrics(format)
        return metrics.descent - metrics.ascent
    }

    override fun measureTextWidth(format: TextFormat, text: String, start: Int, end: Int): Float {
        if (text.isEmpty() || start >= end) return 0f
        val paint = paintPool.acquirePaint(format)
        val width = paint.measureText(text, start, end)

        if (BuildConfig.DEBUG) {
            Log.d("TextMeasurement", """
                ===== measureTextWidth 호출 (부분 텍스트) =====
                format.fontSize: ${format.fontSize}
                format.fontFamily: ${format.fontFamily}
                format.bold: ${format.bold}
                format.italic: ${format.italic}
                text: '$text'
                start: $start, end: $end
                substring: '${text.substring(start, end)}'
                substring.length: ${text.substring(start, end).length}
                paint.textSize: ${paint.textSize}
                paint.typeface: ${paint.typeface}
                결과 (width): $width
                ========================================
            """.trimIndent())
        }

        return width
    }

    /**
     * 텍스트 줄 바꿈 위치 계산 (DOCUNOTE-115 Stage 1)
     *
     * Android Paint.breakText()를 사용하여 주어진 최대 너비 내에
     * 들어갈 수 있는 최대 문자 수를 반환한다.
     *
     * @param format TextFormat (폰트, 크기, 스타일)
     * @param text 전체 텍스트
     * @param start 시작 인덱스 (inclusive)
     * @param end 종료 인덱스 (exclusive)
     * @param maxWidthPixel 최대 너비 (픽셀)
     * @return maxWidthPixel 내에 들어가는 문자 수
     */
    override fun breakText(
        format: TextFormat,
        text: String,
        start: Int,
        end: Int,
        maxWidthPixel: Float
    ): Int {
        if (text.isEmpty() || start >= end || maxWidthPixel <= 0f) return 0
        val paint = paintPool.acquirePaint(format)
        val measuredWidth = FloatArray(1)
        val count = paint.breakText(text, start, end, true, maxWidthPixel, measuredWidth)

        if (BuildConfig.DEBUG) {
            Log.d("TextMeasurement", """
                ===== breakText 호출 =====
                format.fontSize: ${format.fontSize}
                text: '${text.substring(start, end)}'
                start: $start, end: $end
                maxWidthPixel: $maxWidthPixel
                결과 (count): $count
                결과 (measuredWidth): ${measuredWidth[0]}
                ========================================
            """.trimIndent())
        }

        return count
    }
}
