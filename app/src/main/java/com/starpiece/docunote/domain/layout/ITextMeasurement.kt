package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.model.FormulaBox

/**
 * 텍스트 측정 인터페이스 (Platform-independent)
 *
 * Clean Architecture 원칙:
 * - Domain Layer는 플랫폼 독립적이어야 함
 * - Android Framework 의존성 제거를 위한 추상화
 *
 * 책임:
 * - 텍스트 크기 측정 (폭, 높이) — EMU (English Metric Unit) 반환
 * - 텍스트 baseline offset 산출 (line top 기준)
 * - 인라인 수식 자리의 상자 산출 ([measureFormula] — 산식은 [FormulaBoxes])
 * - Platform-specific 구현은 Presentation Layer에서 제공
 *
 * 구현:
 * - AndroidTextMeasurement (presentation/layout/) - Android Paint 기반 구현
 * - MockTextMeasurement (test/) - 테스트용 Mock 구현
 *
 * 사용 예:
 * ```kotlin
 * // Presentation Layer에서 주입 — 측정 전용 풀(정준 DPI)과 수식 폰트 정체를 받는다
 * val textMeasurement: ITextMeasurement = AndroidTextMeasurement(paintPool, formulaFonts)
 * val lineBreaker: ILineBreaker = AndroidLineBreaker(textMeasurement)
 *
 * // Domain Layer에서 사용
 * val width = textMeasurement.measureTextWidth(run.format, run.text)   // EMU
 * val height = textMeasurement.getTextHeight(run.format)               // EMU
 * val baseline = textMeasurement.getBaselineOffset(run.format)         // EMU
 * ```
 *
 * @see com.starpiece.docunote.presentation.layout.AndroidTextMeasurement
 * @see ILineBreaker
 */
interface ITextMeasurement {

    /**
     * 텍스트 너비 측정 (EMU)
     *
     * 특정 텍스트 문자열의 너비를 EMU 단위로 반환합니다.
     * TextFormat의 서식(폰트, 크기, Bold, Italic)을 반영합니다.
     *
     * @param format TextFormat
     * @param text 측정할 텍스트
     * @return 텍스트 너비 (EMU)
     */
    fun measureTextWidth(format: TextFormat, text: String): Long

    /**
     * 텍스트 높이 측정 (EMU)
     *
     * TextFormat의 텍스트 높이를 EMU 단위로 반환합니다.
     * descent - ascent = 실제 문자가 차지하는 수직 공간
     *
     * @param format TextFormat
     * @return 텍스트 높이 (EMU)
     */
    fun getTextHeight(format: TextFormat): Long

    /**
     * 문자 단위 너비 측정 (EMU)
     *
     * 텍스트 내 특정 범위의 너비를 측정합니다.
     * Run 내 offset 계산에 사용됩니다.
     *
     * @param format TextFormat
     * @param text 전체 텍스트
     * @param start 시작 인덱스 (inclusive)
     * @param end 종료 인덱스 (exclusive)
     * @return 텍스트 너비 (EMU)
     */
    fun measureTextWidth(format: TextFormat, text: String, start: Int, end: Int): Long

    /**
     * Baseline 오프셋 측정 (EMU)
     *
     * line top 에서 baseline 까지의 거리를 EMU 단위로 반환합니다.
     * Android Paint.FontMetrics.ascent 의 절대값에 해당합니다.
     *
     * @param format TextFormat (폰트, 크기, 스타일)
     * @return baseline 오프셋 (EMU, 양수)
     */
    fun getBaselineOffset(format: TextFormat): Long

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
     * @param maxWidthEmu 최대 너비 (EMU)
     * @return maxWidthEmu 내에 들어가는 문자 수
     */
    fun breakText(
        format: TextFormat,
        text: String,
        start: Int,
        end: Int,
        maxWidthEmu: Long
    ): Int

    /**
     * 인라인 수식 Run [run] 한 자리의 상자 (EMU)
     *
     * 유효한 저장 조판 결과면 그 크기와 결과, 결과가 없거나 무효면 자리 표지 크기(결과 null)다. 산식은 [FormulaBoxes.measure]
     * 한 곳이고 구현은 그 함수에 위임한다 — 구현이 정하는 것은 유효 판정에 쓰는 지금의 폰트 digest 뿐이다. 조판 엔진을
     * 부르지 않는다(ADR-0282).
     *
     * @param run 수식 Run (`run.isFormula`)
     * @return 수식 상자
     */
    fun measureFormula(run: Run): FormulaBox
}
