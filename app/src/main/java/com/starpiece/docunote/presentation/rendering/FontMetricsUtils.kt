package com.starpiece.docunote.presentation.rendering

import android.graphics.Paint

/**
 * FontMetrics 기반 좌표 변환 유틸리티.
 *
 * baseline 좌표와 Jetpack Compose topLeft 좌표 간 변환을 제공합니다.
 * 모든 Compose 텍스트 레이어에서 SSoT(Single Source of Truth)로 사용됩니다.
 *
 * ## 수학적 배경
 *
 * Android Canvas drawText()는 baseline Y 좌표를 사용:
 * ```
 * canvas.drawText(text, x, baselineY, paint)
 * ```
 *
 * Jetpack Compose drawText()는 topLeft Y 좌표를 사용:
 * ```
 * drawText(textLayoutResult, topLeft = Offset(x, topY))
 * ```
 *
 * ## FontMetrics 구조
 *
 * ```
 * top ────────────────  (음수, ascent + leading)
 * ascent ─────────────  (음수)
 * baseline ───────────  (0)
 * descent ────────────  (양수)
 * bottom ─────────────  (양수, descent + leading)
 * ```
 *
 * ## 변환 공식
 *
 * - baseline → Compose topLeft: `topY = baselineY + fontMetrics.top`
 * - Compose topLeft → baseline: `baselineY = topY - fontMetrics.top`
 *
 * ## 사용 예시
 *
 * ```kotlin
 * // 1. Paint에서 FontMetrics 가져오기
 * val paint = Paint().apply {
 *     textSize = 48f
 *     typeface = Typeface.create("sans-serif", Typeface.NORMAL)
 * }
 * val fontMetrics = paint.fontMetrics
 *
 * // 2. baseline Y → Compose topLeft Y 변환
 * val baselineY = 100f
 * val topY = FontMetricsUtils.baselineToComposeTopY(baselineY, fontMetrics)
 * // topY ≈ 67 (baseline 100 - |top| 33)
 *
 * // 3. Compose에서 drawText 사용
 * drawContext.canvas.nativeCanvas.drawText(
 *     "Hello",
 *     topLeft = Offset(x, topY)
 * )
 * ```
 *
 * ## 왜 fontMetrics.top을 사용하는가?
 *
 * - `fontMetrics.ascent`: 실제 문자의 최상단 (leading 제외)
 * - `fontMetrics.top`: ascent + leading (줄 간격 포함)
 * - Compose drawText()는 **전체 줄 높이의 최상단**을 topLeft로 사용
 * - 따라서 `top`을 사용해야 정확한 위치 매칭
 *
 * ## DOCUNOTE-88 디버깅 히스토리
 *
 * - **문제**: ComposingText Y 위치가 7px 아래로 어긋남
 * - **원인**: `fontMetrics.ascent` 사용 → `fontMetrics.top` 변경 필요
 * - **검증**: Noto Sans KR 48sp에서 ascent=-40, top=-47 (7px 차이)
 * - **해결**: 본 유틸리티에서 `fontMetrics.top` 사용으로 SSoT 확립
 *
 * @see ComposingTextLayer
 * @see SelectionLayer
 * @see HighlightLayer
 */
object FontMetricsUtils {

    /**
     * baseline Y 좌표를 Jetpack Compose topLeft Y 좌표로 변환합니다.
     *
     * Android Canvas의 `drawText(text, x, baselineY, paint)`에서 사용하는
     * baselineY 좌표를 Compose `drawText(textLayoutResult, topLeft)`의
     * topLeft.y 좌표로 변환합니다.
     *
     * ## 수식
     *
     * ```
     * topY = baselineY + fontMetrics.top
     * ```
     *
     * `fontMetrics.top`은 음수값이므로, 실제로는 baselineY에서 |top| 만큼 뺍니다.
     *
     * ## 예시
     *
     * ```
     * baselineY = 100f
     * fontMetrics.top = -33f
     * topY = 100 + (-33) = 67
     * ```
     *
     * @param baselineY Android Canvas baseline Y 좌표 (px)
     * @param fontMetrics Paint.fontMetrics 객체
     * @return Compose topLeft Y 좌표 (px)
     *
     * @see Paint.getFontMetrics
     * @see composeTopYToBaseline 역변환 함수
     */
    fun baselineToComposeTopY(
        baselineY: Float,
        fontMetrics: Paint.FontMetrics
    ): Float {
        // top은 음수값 (ascent + leading)
        // baselineY가 100이고 top이 -33이면 topY = 67
        return baselineY + fontMetrics.top
    }

    /**
     * Jetpack Compose topLeft Y 좌표를 baseline Y 좌표로 변환합니다.
     *
     * Compose `drawText(textLayoutResult, topLeft)`의 topLeft.y 좌표를
     * Android Canvas `drawText(text, x, baselineY, paint)`에서 사용하는
     * baselineY 좌표로 변환합니다.
     *
     * ## 수식
     *
     * ```
     * baselineY = topY - fontMetrics.top
     * ```
     *
     * `fontMetrics.top`은 음수값이므로, 실제로는 topY에 |top| 만큼 더합니다.
     *
     * ## 예시
     *
     * ```
     * topY = 67f
     * fontMetrics.top = -33f
     * baselineY = 67 - (-33) = 100
     * ```
     *
     * @param topY Compose topLeft Y 좌표 (px)
     * @param fontMetrics Paint.fontMetrics 객체
     * @return Android Canvas baseline Y 좌표 (px)
     *
     * @see Paint.getFontMetrics
     * @see baselineToComposeTopY 정변환 함수
     */
    fun composeTopYToBaseline(
        topY: Float,
        fontMetrics: Paint.FontMetrics
    ): Float {
        // top은 음수값이므로 빼면 더해지는 효과
        // topY가 67이고 top이 -33이면 baselineY = 100
        return topY - fontMetrics.top
    }
}
