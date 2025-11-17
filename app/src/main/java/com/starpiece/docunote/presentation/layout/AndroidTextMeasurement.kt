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
 * val textMeasurement: ITextMeasurement = AndroidTextMeasurement(dpi, paintPool)
 * val positionCalculator = PositionCalculatorImpl(document, screenDensity, textMeasurement)
 * ```
 *
 * @property dpi 화면 DPI (현재 미사용, 향후 확장 대비)
 * @property paintPool Paint 객체 풀
 * @see ITextMeasurement
 * @see PaintPool
 */
class AndroidTextMeasurement(
    private val dpi: Float,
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
        val paint = paintPool.acquirePaint(format)
        val metrics = paint.fontMetrics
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
}
