package com.starpiece.docunote.presentation.layout

import android.util.Log
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.ITextMeasurement
import kotlin.math.abs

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
 * - 내부 Paint 측정 결과를 CoordinateSystem을 통해 EMU (Long) 로 변환하여 반환
 *
 * 순환 의존성 제거:
 * - DPI 값을 직접 주입받음 (PositionCalculator 의존성 제거)
 * - 명확한 의존성 그래프: dpi → paintPool → textMeasurement → positionCalculator
 *
 * 사용 예:
 * ```kotlin
 * val dpi = DpiConstants.densityToDpi(screenDensity)
 * val paintPool = PaintPool(dpi)
 * val textMeasurement: ITextMeasurement = AndroidTextMeasurement(paintPool, dpi)
 * val positionCalculator = PositionCalculatorImpl(document, screenDensity, textMeasurement)
 * ```
 *
 * @property paintPool Paint 객체 풀
 * @property dpi 매체 DPI (화면 densityDpi / PDF·썸네일 targetDPI = 72f). Paint 측정값 → EMU 변환에 사용
 * @see ITextMeasurement
 * @see PaintPool
 */
class AndroidTextMeasurement(
    private val paintPool: PaintPool,
    private val dpi: Float
) : ITextMeasurement {

    override fun measureTextWidth(format: TextFormat, text: String): Long {
        if (text.isEmpty()) return 0L
        val paint = paintPool.acquirePaint(format)
        val widthPixel = paint.measureText(text)
        val widthEmu = CoordinateSystem.pixelToEMU(widthPixel, dpi)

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
                결과 (widthPixel): $widthPixel
                결과 (widthEMU): $widthEmu
                ========================================
            """.trimIndent())
        }

        return widthEmu
    }

    override fun getTextHeight(format: TextFormat): Long {
        val metrics = paintPool.getFontMetrics(format)
        val heightPixel = metrics.descent - metrics.ascent
        return CoordinateSystem.pixelToEMU(heightPixel, dpi)
    }

    override fun measureTextWidth(format: TextFormat, text: String, start: Int, end: Int): Long {
        if (text.isEmpty() || start >= end) return 0L
        val paint = paintPool.acquirePaint(format)
        val widthPixel = paint.measureText(text, start, end)
        val widthEmu = CoordinateSystem.pixelToEMU(widthPixel, dpi)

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
                결과 (widthPixel): $widthPixel
                결과 (widthEMU): $widthEmu
                ========================================
            """.trimIndent())
        }

        return widthEmu
    }

    /**
     * Baseline 오프셋 측정 (EMU)
     *
     * line top 에서 baseline 까지의 거리를 EMU 단위로 반환합니다.
     * Android Paint.FontMetrics.ascent 는 baseline 위 거리를 음수로 표현하므로
     * 절대값을 적용합니다.
     *
     * @param format TextFormat (폰트, 크기, 스타일)
     * @return baseline 오프셋 (EMU, 양수)
     */
    override fun getBaselineOffset(format: TextFormat): Long {
        val metrics = paintPool.getFontMetrics(format)
        val ascentPixel = abs(metrics.ascent)
        return CoordinateSystem.pixelToEMU(ascentPixel, dpi)
    }

    /**
     * 텍스트 줄 바꿈 위치 계산
     *
     * 입력 maxWidthEmu (EMU) 를 CoordinateSystem을 통해 Paint 단위로 변환 후
     * Android Paint.breakText() 에 전달한다. 반환값 (char count) 은 단위 무관 그대로 반환.
     *
     * @param format TextFormat (폰트, 크기, 스타일)
     * @param text 전체 텍스트
     * @param start 시작 인덱스 (inclusive)
     * @param end 종료 인덱스 (exclusive)
     * @param maxWidthEmu 최대 너비 (EMU)
     * @return maxWidthEmu 내에 들어가는 문자 수
     */
    override fun breakText(
        format: TextFormat,
        text: String,
        start: Int,
        end: Int,
        maxWidthEmu: Long
    ): Int {
        if (text.isEmpty() || start >= end || maxWidthEmu <= 0L) return 0
        val paint = paintPool.acquirePaint(format)
        val maxWidthPixel = CoordinateSystem.emuToPixel(maxWidthEmu, dpi)
        val measuredWidth = FloatArray(1)
        val count = paint.breakText(text, start, end, true, maxWidthPixel, measuredWidth)

        if (BuildConfig.DEBUG) {
            Log.d("TextMeasurement", """
                ===== breakText 호출 =====
                format.fontSize: ${format.fontSize}
                text: '${text.substring(start, end)}'
                start: $start, end: $end
                maxWidthEmu: $maxWidthEmu
                maxWidthPixel: $maxWidthPixel
                결과 (count): $count
                결과 (measuredWidthPx): ${measuredWidth[0]}
                ========================================
            """.trimIndent())
        }

        return count
    }
}
