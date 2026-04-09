package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.TextFormat

/**
 * 텍스트 측정 인터페이스 (Platform-independent)
 *
 * Clean Architecture 원칙:
 * - Domain Layer는 플랫폼 독립적이어야 함
 * - Android Framework 의존성 제거를 위한 추상화
 *
 * 책임:
 * - 텍스트 크기 측정 (폭, 높이)
 * - Platform-specific 구현은 Presentation Layer에서 제공
 *
 * 구현:
 * - AndroidTextMeasurement (presentation/layout/) - Android Paint 기반 구현
 * - MockTextMeasurement (test/) - 테스트용 Mock 구현
 *
 * 사용 예:
 * ```kotlin
 * // Presentation Layer에서 주입
 * val textMeasurement: ITextMeasurement = AndroidTextMeasurement(positionCalculator, paintPool)
 * val positionCalculator = PositionCalculatorImpl(document, screenDensity, textMeasurement)
 *
 * // Domain Layer에서 사용
 * val width = textMeasurement.measureTextWidth(run.format, run.text)
 * val height = textMeasurement.getTextHeight(run.format)
 * ```
 *
 * @see com.starpiece.docunote.presentation.layout.AndroidTextMeasurement
 * @see PositionCalculator
 */
interface ITextMeasurement {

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
    fun measureTextWidth(format: TextFormat, text: String): Float

    /**
     * 텍스트 높이 측정 (Pixel)
     *
     * TextFormat의 텍스트 높이를 픽셀 단위로 반환합니다.
     * descent - ascent = 실제 문자가 차지하는 수직 공간
     *
     * @param format TextFormat
     * @return 텍스트 높이 (픽셀)
     */
    fun getTextHeight(format: TextFormat): Float

    /**
     * 문자 단위 너비 측정 (Pixel)
     *
     * 텍스트 내 특정 범위의 너비를 측정합니다.
     * Run 내 offset 계산에 사용됩니다.
     *
     * @param format TextFormat
     * @param text 전체 텍스트
     * @param start 시작 인덱스 (inclusive)
     * @param end 종료 인덱스 (exclusive)
     * @return 텍스트 너비 (픽셀)
     */
    fun measureTextWidth(format: TextFormat, text: String, start: Int, end: Int): Float

    /**
     * 텍스트 줄 바꿈 위치 계산
     *
     * 주어진 최대 너비 내에 들어갈 수 있는 최대 문자 수를 반환한다.
     * Android Paint.breakText()의 Domain Layer 추상화.
     *
     * ILineBreaker 구현체(AndroidLineBreaker)에서 줄 바꿈 계산 시 사용한다.
     *
     * @param format TextFormat (폰트, 크기, 스타일)
     * @param text 전체 텍스트
     * @param start 시작 인덱스 (inclusive)
     * @param end 종료 인덱스 (exclusive)
     * @param maxWidthPixel 최대 너비 (픽셀)
     * @return maxWidthPixel 내에 들어가는 문자 수
     */
    fun breakText(
        format: TextFormat,
        text: String,
        start: Int,
        end: Int,
        maxWidthPixel: Float
    ): Int
}
