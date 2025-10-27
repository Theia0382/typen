package com.starpiece.docunote.domain.layout

import android.graphics.Paint
import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.model.FontSize
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat

/**
 * 텍스트 측정 유틸리티 (DOCUNOTE-65 Phase 1)
 *
 * 책임:
 * - 텍스트 크기 측정 (폭, 높이, ascent)
 * - Paint 객체 생성 및 관리
 * - EMU ↔ Pixel 변환 통합
 *
 * Clean Architecture 위치:
 * - Domain Layer (도메인 규칙)
 * - Presentation과 Domain에서 모두 사용 가능
 *
 * Phase 1 구현:
 * - Paint 캐싱 없음 (매번 생성)
 * - 기본 측정 메서드만 제공
 * - Run, TextFormat, SimpleTextFormat 모두 지원
 *
 * Phase 2+ 개선:
 * - Paint 풀링 (LRU Cache)
 * - 측정 결과 캐싱
 * - 성능 최적화
 *
 * 사용 예시:
 * ```kotlin
 * val textMeasurement = TextMeasurement(positionCalculator)
 *
 * // Pixel 단위 측정
 * val heightPx = textMeasurement.measureHeightPixel(run)
 * val widthPx = textMeasurement.measureWidthPixel(run)
 *
 * // EMU 단위 측정
 * val size = textMeasurement.measureText(run)
 * val heightEMU = textMeasurement.measureHeight(run)
 * ```
 *
 * @property positionCalculator DPI 조회용 (EMU 변환에 사용)
 * @see com.starpiece.docunote.presentation.rendering.TextRenderer
 * @see PositionCalculator
 * @see CoordinateSystem
 */
class TextMeasurement(
    private val positionCalculator: PositionCalculator
) {

    // ===== Phase 1: 기본 측정 메서드 (Pixel 단위) =====

    /**
     * 텍스트 높이 측정 (Pixel)
     *
     * TextFormat의 텍스트 높이를 픽셀 단위로 반환합니다.
     * descent - ascent = 실제 문자가 차지하는 수직 공간
     *
     * @param format TextFormat
     * @return 텍스트 높이 (픽셀)
     */
    fun measureHeightPixel(format: TextFormat): Float {
        val paint = createPaint(format)
        val metrics = paint.fontMetrics
        return metrics.descent - metrics.ascent
    }

    /**
     * 텍스트 높이 측정 (Pixel) - Run 오버로드
     *
     * Run의 텍스트 높이를 픽셀 단위로 반환합니다.
     *
     * @param run Run
     * @return 텍스트 높이 (픽셀)
     */
    fun measureHeightPixel(run: Run): Float {
        return measureHeightPixel(run.format)
    }

    /**
     * 텍스트 높이 측정 (Pixel) - SimpleTextFormat 오버로드
     *
     * SimpleTextFormat의 텍스트 높이를 픽셀 단위로 반환합니다.
     *
     * @param format SimpleTextFormat
     * @return 텍스트 높이 (픽셀)
     */
    fun measureHeightPixel(format: SimpleTextFormat): Float {
        val textFormat = simpleFormatToTextFormat(format)
        return measureHeightPixel(textFormat)
    }

    /**
     * 텍스트 ascent 측정 (Pixel)
     *
     * TextFormat의 ascent를 픽셀 단위로 반환합니다.
     * ascent는 baseline에서 문자 상단까지의 거리 (음수)
     *
     * @param format TextFormat
     * @return 텍스트 ascent (픽셀, 음수)
     */
    fun measureAscentPixel(format: TextFormat): Float {
        val paint = createPaint(format)
        return paint.fontMetrics.ascent
    }

    /**
     * 텍스트 ascent 측정 (Pixel) - Run 오버로드
     *
     * Run의 ascent를 픽셀 단위로 반환합니다.
     *
     * @param run Run
     * @return 텍스트 ascent (픽셀, 음수)
     */
    fun measureAscentPixel(run: Run): Float {
        return measureAscentPixel(run.format)
    }

    /**
     * 텍스트 ascent 측정 (Pixel) - SimpleTextFormat 오버로드
     *
     * SimpleTextFormat의 ascent를 픽셀 단위로 반환합니다.
     *
     * @param format SimpleTextFormat
     * @return 텍스트 ascent (픽셀, 음수)
     */
    fun measureAscentPixel(format: SimpleTextFormat): Float {
        val textFormat = simpleFormatToTextFormat(format)
        return measureAscentPixel(textFormat)
    }

    /**
     * 텍스트 너비 측정 (Pixel)
     *
     * 특정 텍스트 문자열의 너비를 픽셀 단위로 반환합니다.
     * TextFormat의 서식(폰트, 크기, Bold, Italic)을 반영합니다.
     *
     * @param format TextFormat
     * @param text 측정할 텍스트
     * @return 텍스트 너비 (픽셀)
     */
    fun measureWidthPixel(format: TextFormat, text: String): Float {
        if (text.isEmpty()) return 0f
        val paint = createPaint(format)
        return paint.measureText(text)
    }

    /**
     * 텍스트 너비 측정 (Pixel) - Run 오버로드
     *
     * Run의 텍스트 너비를 픽셀 단위로 반환합니다.
     *
     * @param run Run
     * @param text 측정할 텍스트 (기본값: run.text)
     * @return 텍스트 너비 (픽셀)
     */
    fun measureWidthPixel(run: Run, text: String = run.text): Float {
        return measureWidthPixel(run.format, text)
    }

    // ===== Phase 1: EMU 단위 측정 메서드 =====

    /**
     * 텍스트 크기 측정 (EMU)
     *
     * TextFormat의 텍스트 폭과 높이를 EMU 단위로 반환합니다.
     * LayoutEngine에서 정확한 레이아웃 계산 시 사용됩니다.
     *
     * @param format TextFormat
     * @param text 측정할 텍스트
     * @return 텍스트 크기 (EMU 단위)
     */
    fun measureText(format: TextFormat, text: String): SizeEMU {
        if (text.isEmpty()) return SizeEMU(0, 0)

        val paint = createPaint(format)
        val dpi = getDPI()

        // 너비 측정 (픽셀)
        val widthPixel = paint.measureText(text)

        // 높이 측정 (픽셀)
        val heightPixel = paint.fontMetrics.let { metrics ->
            metrics.descent - metrics.ascent
        }

        // 픽셀 → EMU 변환
        val widthEMU = CoordinateSystem.pixelToEMU(widthPixel, dpi)
        val heightEMU = CoordinateSystem.pixelToEMU(heightPixel, dpi)

        return SizeEMU(widthEMU, heightEMU)
    }

    /**
     * 텍스트 크기 측정 (EMU) - Run 오버로드
     *
     * Run의 텍스트 크기를 EMU 단위로 반환합니다.
     *
     * @param run Run
     * @return 텍스트 크기 (EMU 단위)
     */
    fun measureText(run: Run): SizeEMU {
        return measureText(run.format, run.text)
    }

    /**
     * 텍스트 높이 측정 (EMU)
     *
     * TextFormat의 텍스트 높이를 EMU 단위로 반환합니다.
     *
     * @param format TextFormat
     * @return 텍스트 높이 (EMU)
     */
    fun measureHeight(format: TextFormat): Int {
        val paint = createPaint(format)
        val dpi = getDPI()
        val heightPixel = paint.fontMetrics.let { metrics ->
            metrics.descent - metrics.ascent
        }
        return CoordinateSystem.pixelToEMU(heightPixel, dpi)
    }

    /**
     * 텍스트 높이 측정 (EMU) - Run 오버로드
     *
     * Run의 텍스트 높이를 EMU 단위로 반환합니다.
     *
     * @param run Run
     * @return 텍스트 높이 (EMU)
     */
    fun measureHeight(run: Run): Int {
        return measureHeight(run.format)
    }

    /**
     * 텍스트 너비 측정 (EMU)
     *
     * 특정 텍스트의 너비를 EMU 단위로 반환합니다.
     *
     * @param format TextFormat
     * @param text 측정할 텍스트
     * @return 텍스트 너비 (EMU)
     */
    fun measureWidth(format: TextFormat, text: String): Int {
        if (text.isEmpty()) return 0
        val paint = createPaint(format)
        val dpi = getDPI()
        val widthPixel = paint.measureText(text)
        return CoordinateSystem.pixelToEMU(widthPixel, dpi)
    }

    /**
     * 텍스트 너비 측정 (EMU) - Run 오버로드
     *
     * Run의 텍스트 너비를 EMU 단위로 반환합니다.
     *
     * @param run Run
     * @return 텍스트 너비 (EMU)
     */
    fun measureWidth(run: Run): Int {
        return measureWidth(run.format, run.text)
    }

    // ===== Private Helper Methods =====

    /**
     * TextFormat을 Android Paint 객체로 변환
     *
     * TextFormat의 서식 정보를 Canvas 렌더링에 사용할 Paint 객체로 변환합니다.
     *
     * Phase 1: 매번 새 Paint 객체 생성
     * Phase 2+: Paint 풀링 (LRU Cache)
     *
     * 참고:
     * - TextRenderer 클래스에도 동일한 메서드가 존재합니다.
     * - 이것은 의도적 중복으로, 각 레이어의 독립성을 유지하기 위함입니다.
     * - TextMeasurement (Domain) vs TextRenderer (Presentation)
     *
     * @param format 텍스트 서식
     * @return 설정된 Paint 객체
     * @see com.starpiece.docunote.presentation.rendering.TextRenderer.createPaint
     */
    private fun createPaint(format: TextFormat): Paint {
        return Paint().apply {
            // 폰트 스타일 계산
            val style = when {
                format.bold && format.italic -> android.graphics.Typeface.BOLD_ITALIC
                format.bold -> android.graphics.Typeface.BOLD
                format.italic -> android.graphics.Typeface.ITALIC
                else -> android.graphics.Typeface.NORMAL
            }

            // Typeface 설정
            typeface = android.graphics.Typeface.create(
                format.fontFamily.toAndroidFontFamily(),
                style
            )

            // 폰트 크기 설정
            val fontSizeInPoints = format.fontSize / 2.0f
            val dpi = getDPI()
            textSize = fontSizeInPoints * (dpi / CoordinateSystem.POINTS_PER_INCH)

            // 색상 및 렌더링 설정
            color = format.color
            isAntiAlias = true
            isUnderlineText = format.underline
        }
    }

    /**
     * SimpleTextFormat을 TextFormat으로 변환
     *
     * Presentation 레이어의 간소화된 서식 모델을 Domain 레이어의 완전한 서식 모델로 변환합니다.
     *
     * 변환 매핑:
     * - FontSize.SMALL (12pt) → fontSize = 24 (half-points)
     * - FontSize.NORMAL (14pt) → fontSize = 28 (half-points)
     * - FontSize.LARGE (18pt) → fontSize = 36 (half-points)
     * - fontFamily, bold, italic, underline은 직접 매핑
     * - color는 TextFormat의 기본값 사용 (Black)
     *
     * @param format SimpleTextFormat (Presentation 레이어의 서식)
     * @return TextFormat (Domain 레이어의 서식)
     * @see com.starpiece.docunote.domain.editor.model.SimpleTextFormat
     * @see TextFormat
     */
    private fun simpleFormatToTextFormat(format: SimpleTextFormat): TextFormat {
        return TextFormat(
            fontFamily = format.fontFamily,
            fontSize = when (format.fontSize) {
                FontSize.SMALL -> 24   // 12pt
                FontSize.NORMAL -> 28  // 14pt
                FontSize.LARGE -> 36   // 18pt
            },
            bold = format.isBold,
            italic = format.isItalic,
            underline = format.isUnderline
        )
    }

    /**
     * 현재 화면 DPI 반환
     *
     * PositionCalculator로부터 DPI 값을 조회합니다.
     *
     * @return 화면 DPI
     */
    private fun getDPI(): Float {
        return (positionCalculator as? PositionCalculatorImpl)?.getDPI()
            ?: CoordinateSystem.DEFAULT_DPI
    }
}

/**
 * EMU 단위 크기
 *
 * 텍스트 또는 요소의 크기를 EMU (English Metric Units) 단위로 표현합니다.
 * EMU는 Office Open XML 표준에서 사용하는 측정 단위로, 1 inch = 914,400 EMU입니다.
 *
 * 이 클래스는 문서 좌표계 (EMU)와 화면 좌표계 (Pixel) 간의 변환을 지원합니다.
 *
 * 참고:
 * - 동일한 SizeEMU 클래스가 TextRenderer에도 정의되어 있습니다.
 * - 이것은 의도적 중복으로, 각 패키지의 독립성을 유지하기 위함입니다.
 * - Domain 레이어 (com.starpiece.docunote.domain.layout)
 * - Presentation 레이어 (com.starpiece.docunote.presentation.rendering)
 *
 * 사용 예시:
 * ```kotlin
 * val size = textMeasurement.measureText(run)  // SizeEMU 반환
 * val (widthPx, heightPx) = size.toPixel(dpi)  // 픽셀로 변환
 * ```
 *
 * @property width 너비 (EMU)
 * @property height 높이 (EMU)
 * @see CoordinateSystem
 * @see com.starpiece.docunote.presentation.rendering.SizeEMU
 */
data class SizeEMU(
    val width: Int,
    val height: Int
) {
    /**
     * 비어있는 크기인지 확인
     *
     * @return 너비 또는 높이가 0 이하이면 true
     */
    fun isEmpty(): Boolean = width <= 0 || height <= 0

    /**
     * EMU 크기를 픽셀 크기로 변환
     *
     * @param dpi 화면 DPI
     * @return 픽셀 단위 (widthPixel, heightPixel)
     */
    fun toPixel(dpi: Float): Pair<Float, Float> {
        val widthPixel = CoordinateSystem.emuToPixel(width, dpi)
        val heightPixel = CoordinateSystem.emuToPixel(height, dpi)
        return Pair(widthPixel, heightPixel)
    }
}
