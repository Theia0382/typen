package com.starpiece.typen.domain.editor.model

import com.starpiece.typen.core.document.model.TextFormat


/**
 * 간소화된 텍스트 서식
 *
 * MVP에서는 최소한의 서식만 지원합니다:
 * - Bold (굵게)
 * - Italic (기울임)
 * - Underline (밑줄)
 * - Strikethrough (취소선)
 * - Font Size (폰트 크기: Float 포인트 값)
 * - Font Family (폰트 패밀리: Sans Serif/Serif/Monospace)
 * - Color (색상: ARGB Int)
 *
 * - fontSize는 Float 포인트 값
 * - TextFormat 의 글자 크기 프리셋(TextFormat.fontSizePresets)으로 표준 크기 제공
 * - half-points 변환은 TextFormat.fontSizeToHalfPoints() 사용
 *
 * @property isBold 굵게 여부
 * @property isItalic 기울임 여부
 * @property isUnderline 밑줄 여부
 * @property isStrikethrough 취소선 여부
 * @property fontSize 폰트 크기 (포인트, Float)
 * @property fontFamily 폰트 패밀리
 * @property color 텍스트 색상 (ARGB Int)
 *
 * 현재 쓰임 — 테스트 픽스처가 포인트 단위로 Run 서식을 만들 때 쓴다(`SimpleTextFormat().toTextFormat()`).
 * 툴바 서식 표시는 이 타입을 쓰지 않는다(필드별 혼합을 표현하는
 * [com.starpiece.typen.application.viewstate.FormattingViewState] 가 따로 있다).
 *
 * 사용 예시 — 포인트 단위로 쓴 서식을 문서 모델 서식으로 옮기고 되돌린다:
 * ```kotlin
 * val runFormat: TextFormat = SimpleTextFormat(isBold = true, fontSize = 14f).toTextFormat()
 * val restored: SimpleTextFormat = SimpleTextFormat.fromTextFormat(runFormat)
 * ```
 */
data class SimpleTextFormat(
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isUnderline: Boolean = false,
    val isStrikethrough: Boolean = false,
    val fontSize: Float = TextFormat.DEFAULT_FONT_SIZE,
    val fontFamily: com.starpiece.typen.core.document.model.FontFamily = com.starpiece.typen.core.document.model.FontFamily.SANS_SERIF,
    val color: Int = 0xFF000000.toInt()  // ARGB: 검정색
) {
    /**
     * TextFormat으로 변환
     *
     * core.document.model.TextFormat으로 변환합니다.
     *
     * @return TextFormat 객체
     */
    fun toTextFormat(): com.starpiece.typen.core.document.model.TextFormat {
        return com.starpiece.typen.core.document.model.TextFormat(
            fontFamily = fontFamily,
            bold = isBold,
            italic = isItalic,
            underline = isUnderline,
            strikethrough = isStrikethrough,
            fontSize = TextFormat.fontSizeToHalfPoints(fontSize),
            color = color
        )
    }

    companion object {
        /**
         * TextFormat으로부터 생성
         *
         * @param textFormat 변환할 TextFormat
         * @return SimpleTextFormat 객체
         */
        fun fromTextFormat(textFormat: com.starpiece.typen.core.document.model.TextFormat): SimpleTextFormat {
            return SimpleTextFormat(
                fontFamily = textFormat.fontFamily,
                isBold = textFormat.bold,
                isItalic = textFormat.italic,
                isUnderline = textFormat.underline,
                isStrikethrough = textFormat.strikethrough,
                fontSize = TextFormat.fontSizeFromHalfPoints(textFormat.fontSize),
                color = textFormat.color
            )
        }
    }
}
