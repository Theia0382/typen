package com.starpiece.docunote.domain.editor.model

import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.model.FontSizePresets

// DOCUNOTE-155 Stage 10 (D8 = B): v1 `Selection as SelectionModel` import 폐기.
// v1 `domain/editor/model/Selection.kt` 가 폐기되었으며, 본 파일의 [EditorState.selection]
// 필드 또한 폐기됩니다 (호환 wrapper 미도입 — D8 = B 정합).

/**
 * 커서 위치 정보 (Paragraph 기반) — v1 잔존 entity (DOCUNOTE-155 Stage 10).
 *
 * # Stage 10 — DOCUNOTE-155 변경 사항 (D8 = B)
 *
 * - Domain Model v0.4 (Page-First) 적용으로 v1 의 [com.starpiece.docunote.domain.document.model.Section]
 *   클래스가 폐기되었습니다. 이에 따라 본 entity 의 `section: Section` 필드 또한 폐기됩니다
 *   (호환 wrapper 미도입 — D8 = B 정합).
 * - v1 `Paragraph.getTextLength()` helper 가 폐기되었으므로 본 entity 의 호출도
 *   `paragraph.runs.sumOf { it.text.length }` (textLength 동일 의미) 로 대체됩니다.
 * - 본 entity 는 v2 EditorEngine / EditorEngineImpl / EditorViewModel 와 무관하며,
 *   다른 Layer (Handwriting / Image / Shape / Compose) 의 v1 호출자가 마이그레이션 완료될 때까지
 *   잔존합니다. 후속 issue: DOCUNOTE-156 (Handwriting) / DOCUNOTE-157 (Image / Shape) /
 *   DOCUNOTE-158 (Rendering / Compose).
 *
 * # 기존 의미 (v1 잔존)
 *
 * 텍스트 편집 중 현재 커서의 위치를 나타냅니다.
 *
 * @property paragraph 커서가 위치한 Paragraph
 * @property offset Paragraph 전체 텍스트의 오프셋 (0 ~ paragraph.runs.sumOf { it.text.length })
 */
data class CursorPosition(
    val paragraph: Paragraph,
    val offset: Int  // Paragraph 기준 절대 오프셋
) {
    /**
     * 커서 위치 유효성 검증
     *
     * offset이 Paragraph 텍스트 길이 범위 내에 있는지 확인합니다.
     * 끝점(length)은 유효합니다 (커서가 텍스트 끝에 있을 수 있음).
     *
     * @return 유효하면 true, 그렇지 않으면 false
     */
    fun isValid(): Boolean {
        return offset >= 0 && offset <= paragraph.runs.sumOf { it.text.length }
    }

    /**
     * Paragraph 시작점 여부
     */
    fun isAtParagraphStart(): Boolean = offset == 0

    /**
     * Paragraph 끝점 여부
     */
    fun isAtParagraphEnd(): Boolean = offset == paragraph.runs.sumOf { it.text.length }
}

/**
 * 편집기 상태 — v1 잔존 entity (DOCUNOTE-155 Stage 10).
 *
 * # Stage 10 — DOCUNOTE-155 변경 사항 (D8 = B)
 *
 * v1 `selection: SelectionModel?` 필드가 폐기되었습니다 (v1 `domain/editor/model/Selection.kt`
 * 폐기). v2 selection 은 [com.starpiece.docunote.domain.editor.Selection] (anchor / focus
 * 두 [com.starpiece.docunote.domain.editor.Cursor] 표현) 으로 [EditorEngine] /
 * [EditorViewModel] 가 직접 관리합니다.
 *
 * 본 entity 는 v2 EditorViewModel 와 무관하며, 다른 Layer (Compose Layer / TextLayer) 의
 * v1 호출자가 마이그레이션 완료될 때까지 잔존합니다 (DOCUNOTE-158).
 *
 * @property cursorPosition 현재 커서 위치
 * @property currentFormat 다음 입력에 적용될 서식
 */
data class EditorState(
    val cursorPosition: CursorPosition,
    val currentFormat: SimpleTextFormat = SimpleTextFormat()
)

/**
 * 간소화된 텍스트 서식 (MVP Phase 1)
 *
 * MVP에서는 최소한의 서식만 지원합니다:
 * - Bold (굵게)
 * - Italic (기울임)
 * - Underline (밑줄)
 * - Strikethrough (취소선)
 * - Font Size (폰트 크기: Float 포인트 값, DOCUNOTE-39)
 * - Font Family (폰트 패밀리: Sans Serif/Serif/Monospace)
 *
 * Phase 2 추가:
 * - Color (색상)
 *
 * DOCUNOTE-39 변경사항:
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
    val fontSize: Float = FontSizePresets.DEFAULT,  // DOCUNOTE-39: Float 타입으로 변경
    val fontFamily: com.starpiece.docunote.domain.document.model.FontFamily = com.starpiece.docunote.domain.document.model.FontFamily.SANS_SERIF,
    val color: Int = 0xFF000000.toInt()  // ARGB: 검정색 (DOCUNOTE-36)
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
            fontSize = FontSizePresets.toHalfPoints(fontSize),  // DOCUNOTE-39: FontSizePresets 사용
            color = color  // DOCUNOTE-36: TextColor 지원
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
                fontSize = FontSizePresets.fromHalfPoints(textFormat.fontSize),  // DOCUNOTE-39: FontSizePresets 사용
                color = textFormat.color  // DOCUNOTE-36: TextColor 지원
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
     * MVP: 미지원 (Phase 2에서 구현)
     */
    UP,

    /**
     * 아래 (다음 줄)
     *
     * MVP: 미지원 (Phase 2에서 구현)
     */
    DOWN
}
