package com.starpiece.docunote.domain.editor.model

import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.model.FontSizePresets
import com.starpiece.docunote.domain.editor.model.Selection as SelectionModel

/**
 * 커서 위치 정보 (Paragraph 기반)
 *
 * Phase 1.5 변경 사항:
 * - Run 필드 제거 → Run은 내부 저장 구조일 뿐, 커서는 Paragraph 전체 텍스트 기준
 * - offset 의미 변경 → Run 내 offset → Paragraph 전체 offset
 *
 * 업계 표준 부합:
 * - MS Word: Character Position (CP) - 문서 전체 절대 오프셋
 * - Google Docs: Absolute Index - 단일 텍스트 버퍼 인덱스
 *
 * 텍스트 편집 중 현재 커서의 위치를 나타냅니다.
 * Document → Section → Paragraph 계층 구조를 반영하며,
 * Run은 내부 구현 세부사항으로 숨겨집니다.
 *
 * Phase 2 추가:
 * - 선택 영역 지원 (start, end 위치)
 * - 줄 단위 커서 이동 정보
 *
 * @property section 커서가 위치한 Section
 * @property paragraph 커서가 위치한 Paragraph
 * @property offset Paragraph 전체 텍스트의 오프셋 (0 ~ paragraph.getTextLength())
 *
 * 사용 예시:
 * ```kotlin
 * // "Hello World" (Run1: "Hello ", Run2: "World")
 * val cursorPosition = CursorPosition(
 *     section = document.sections.first(),
 *     paragraph = document.sections.first().paragraphs.first(),
 *     offset = 6 // "Hello |World" (| 는 커서, Paragraph 전체 기준)
 * )
 * ```
 */
data class CursorPosition(
    val section: Section,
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
        return offset >= 0 && offset <= paragraph.getTextLength()
    }

    /**
     * Paragraph 시작점 여부
     */
    fun isAtParagraphStart(): Boolean = offset == 0

    /**
     * Paragraph 끝점 여부
     */
    fun isAtParagraphEnd(): Boolean = offset == paragraph.getTextLength()
}

/**
 * NOTE: Selection 클래스는 Phase 2 구현으로 이동되었습니다.
 * 새로운 Paragraph offset 기반 Selection은 com.starpiece.docunote.domain.editor.model.Selection 참조
 */

/**
 * 편집기 상태
 *
 * TextEditorEngine의 현재 상태를 저장합니다.
 * 커서 위치, 선택 영역, 현재 서식 등을 포함합니다.
 *
 * MVP Phase 1:
 * - 커서 위치만 관리
 * - 선택 영역 없음
 * - 다음 입력에 적용될 서식 관리
 *
 * Phase 2 추가:
 * - 선택 영역 지원
 * - Undo/Redo 히스토리
 *
 * @property cursorPosition 현재 커서 위치
 * @property selection 선택 영역 (MVP: 항상 null, Phase 2: Paragraph offset 기반 Selection)
 * @property currentFormat 다음 입력에 적용될 서식
 *
 * 사용 예시:
 * ```kotlin
 * val state = EditorState(
 *     cursorPosition = CursorPosition(...),
 *     selection = null, // MVP: 선택 없음
 *     currentFormat = SimpleTextFormat(isBold = true)
 * )
 * ```
 */
data class EditorState(
    val cursorPosition: CursorPosition,
    val selection: SelectionModel? = null, // Phase 2: Paragraph offset 기반 Selection
    val currentFormat: SimpleTextFormat = SimpleTextFormat()
) {
    /**
     * 선택 영역이 있는지 확인
     *
     * MVP: 항상 false
     * Phase 2: selection != null && !selection.isEmpty()
     *
     * @return 선택 영역이 있으면 true
     */
    fun hasSelection(): Boolean {
        return selection != null && !selection.isEmpty()
    }
}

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
 * 폰트 크기 (MVP: 3가지만)
 *
 * MVP Phase 1에서는 Small/Normal/Large 3가지만 지원합니다.
 *
 * Phase 2: 더 세밀한 크기 옵션 추가 (8pt, 10pt, 12pt, 14pt, 16pt, 18pt, 24pt, 36pt)
 *
 * @deprecated DOCUNOTE-39에서 Float 타입으로 대체됨. FontSizePresets 사용 권장.
 * Stage 3에서 완전 제거 예정.
 * @see com.starpiece.docunote.domain.model.FontSizePresets
 */
@Deprecated(
    message = "DOCUNOTE-39: Float 타입으로 대체됨. FontSizePresets 사용 권장.",
    replaceWith = ReplaceWith("FontSizePresets", "com.starpiece.docunote.domain.model.FontSizePresets")
)
enum class FontSize {
    SMALL,   // 12pt
    NORMAL,  // 14pt
    LARGE;   // 18pt

    /**
     * 포인트 단위 크기 반환
     *
     * @return 폰트 크기 (pt)
     */
    fun toPoints(): Float {
        return when (this) {
            SMALL -> 12f
            NORMAL -> 14f
            LARGE -> 18f
        }
    }

    companion object {
        /**
         * 포인트 값으로 가장 가까운 FontSize 찾기
         *
         * @param points 폰트 크기 (pt)
         * @return 가장 가까운 FontSize
         */
        fun fromPoints(points: Float): FontSize {
            return when {
                points <= 13f -> SMALL
                points <= 16f -> NORMAL
                else -> LARGE
            }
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
