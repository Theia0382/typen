package com.starpiece.docunote.domain.editor.model

import com.starpiece.docunote.domain.model.FontSizePresets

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
 *
 * 향후 추가 예정:
 * - Color (색상)
 *
 * - fontSize가 FontSize enum에서 Float 타입으로 변경됨
 * - FontSizePresets를 통해 표준 크기 프리셋 제공
 * - half-points 변환은 FontSizePresets.toHalfPoints() 사용
 *
 * @property isBold 굵게 여부
 * @property isItalic 기울임 여부
 * @property isUnderline 밑줄 여부
 * @property isStrikethrough 취소선 여부
 * @property fontSize 폰트 크기 (포인트, Float)
 * @property fontFamily 폰트 패밀리
 *
 * 사용 예시:
 * ```kotlin
 * val format = SimpleTextFormat(
 *     isBold = true,
 *     isItalic = false,
 *     isUnderline = false,
 *     isStrikethrough = false,
 *     fontSize = 14f,  // 14pt
 *     fontFamily = FontFamily.SANS_SERIF
 * )
 * textEditorEngine.applyFormat(format)
 * ```
 */
data class SimpleTextFormat(
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isUnderline: Boolean = false,
    val isStrikethrough: Boolean = false,
    val fontSize: Float = FontSizePresets.DEFAULT,
    val fontFamily: com.starpiece.docunote.domain.document.model.FontFamily = com.starpiece.docunote.domain.document.model.FontFamily.SANS_SERIF,
    val color: Int = 0xFF000000.toInt()  // ARGB: 검정색
) {
    /**
     * 서식 병합
     *
     * 현재 서식에 새 서식을 덮어씁니다.
     *
     * @param other 새로 적용할 서식
     * @return 병합된 서식
     */
    fun merge(other: SimpleTextFormat): SimpleTextFormat {
        return other // MVP: 단순히 새 서식으로 덮어쓰기
    }

    /**
     * TextFormat으로 변환
     *
     * domain.document.model.TextFormat으로 변환합니다.
     *
     * @return TextFormat 객체
     */
    fun toTextFormat(): com.starpiece.docunote.domain.document.model.TextFormat {
        return com.starpiece.docunote.domain.document.model.TextFormat(
            fontFamily = fontFamily,
            bold = isBold,
            italic = isItalic,
            underline = isUnderline,
            strikethrough = isStrikethrough,
            fontSize = FontSizePresets.toHalfPoints(fontSize),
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
        fun fromTextFormat(textFormat: com.starpiece.docunote.domain.document.model.TextFormat): SimpleTextFormat {
            return SimpleTextFormat(
                fontFamily = textFormat.fontFamily,
                isBold = textFormat.bold,
                isItalic = textFormat.italic,
                isUnderline = textFormat.underline,
                isStrikethrough = textFormat.strikethrough,
                fontSize = FontSizePresets.fromHalfPoints(textFormat.fontSize),
                color = textFormat.color
            )
        }
    }
}

/**
 * 삭제 방향
 *
 * Backspace와 Delete 키의 동작 방향을 구분합니다.
 */
enum class DeleteDirection {
    /**
     * 이전 문자 삭제 (Backspace 키)
     *
     * 커서 왼쪽 문자를 삭제하고 커서를 왼쪽으로 이동합니다.
     */
    BACKWARD,

    /**
     * 다음 문자 삭제 (Delete 키)
     *
     * 커서 오른쪽 문자를 삭제하고 커서는 그대로 유지합니다.
     */
    FORWARD
}

/**
 * 커서 이동 방향
 *
 * 화살표 키의 동작 방향을 정의합니다.
 */
enum class CursorDirection {
    /**
     * 왼쪽 (이전 문자)
     *
     * MVP: 지원
     */
    LEFT,

    /**
     * 오른쪽 (다음 문자)
     *
     * MVP: 지원
     */
    RIGHT,

    /**
     * 위 (이전 줄)
     *
     * 현재 미지원 (향후 구현)
     */
    UP,

    /**
     * 아래 (다음 줄)
     *
     * 현재 미지원 (향후 구현)
     */
    DOWN
}
