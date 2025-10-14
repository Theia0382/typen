package com.starpiece.docunote.domain.editor.model

import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section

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
 * 텍스트 선택 영역
 *
 * 드래그나 Shift+화살표로 선택한 텍스트 범위를 나타냅니다.
 *
 * MVP Phase 1: 미구현 (선택 기능 없음)
 * Phase 2: 선택 영역 지원
 *
 * @property start 선택 시작 위치
 * @property end 선택 끝 위치
 *
 * 사용 예시:
 * ```kotlin
 * // Phase 2에서 사용
 * val selection = Selection(
 *     start = CursorPosition(...),
 *     end = CursorPosition(...)
 * )
 * if (!selection.isEmpty()) {
 *     // 선택된 텍스트 처리
 * }
 * ```
 */
data class Selection(
    val start: CursorPosition,
    val end: CursorPosition
) {
    /**
     * 선택 영역이 비어있는지 확인
     *
     * start와 end가 같은 위치이면 빈 선택입니다.
     *
     * @return 비어있으면 true
     */
    fun isEmpty(): Boolean {
        return start == end
    }

    /**
     * 선택 영역의 Run 목록 가져오기
     *
     * Phase 2에서 구현: start부터 end까지 걸쳐있는 모든 Run 반환
     *
     * @return 선택 영역의 Run 목록
     */
    fun getRuns(): List<Run> {
        // MVP: 미구현
        // Phase 2: start.run부터 end.run까지 순회하여 반환
        return emptyList()
    }

    /**
     * 선택 영역의 텍스트 추출
     *
     * Phase 2에서 구현: 선택된 모든 텍스트를 연결하여 반환
     *
     * @return 선택된 텍스트
     */
    fun getText(): String {
        // MVP: 미구현
        // Phase 2: start.offset부터 end.offset까지 텍스트 추출
        return ""
    }
}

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
 * @property selection 선택 영역 (MVP: 항상 null)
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
    val selection: Selection? = null, // MVP: 항상 null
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
 * - Font Size (폰트 크기: Small/Normal/Large)
 * - Font Family (폰트 패밀리: Sans Serif/Serif/Monospace)
 *
 * Phase 2 추가:
 * - Color (색상)
 *
 * @property isBold 굵게 여부
 * @property isItalic 기울임 여부
 * @property isUnderline 밑줄 여부
 * @property fontSize 폰트 크기
 * @property fontFamily 폰트 패밀리
 *
 * 사용 예시:
 * ```kotlin
 * val format = SimpleTextFormat(
 *     isBold = true,
 *     isItalic = false,
 *     isUnderline = false,
 *     fontSize = FontSize.NORMAL,
 *     fontFamily = FontFamily.SANS_SERIF
 * )
 * textEditorEngine.applyFormat(format)
 * ```
 */
data class SimpleTextFormat(
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isUnderline: Boolean = false,
    val fontSize: FontSize = FontSize.NORMAL,
    val fontFamily: com.starpiece.docunote.domain.document.model.FontFamily = com.starpiece.docunote.domain.document.model.FontFamily.SANS_SERIF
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
            fontSize = (fontSize.toPoints() * 2).toInt() // half-points 변환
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
                fontSize = FontSize.fromPoints(textFormat.fontSize / 2.0f)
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
 */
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
