package com.starpiece.docunote.domain.editor.model

import com.starpiece.docunote.domain.document.model.Paragraph

/**
 * 선택 영역 (Paragraph offset 기반)
 *
 * Phase 2 MVP:
 * - 단일 Paragraph 내 선택만 지원
 * - Paragraph offset 기반 (Run 경계 무관)
 * - 불변 객체 (immutable)
 *
 * Phase 3+ 확장:
 * - 멀티 Paragraph 선택 지원
 * - 선택 영역 타입 (텍스트, 이미지, 도형 등)
 *
 * 설계 문서: DOCUNOTE-33 선택 영역 구현 계획 Section 2.1.1
 *
 * @property paragraph 선택 영역이 속한 Paragraph
 * @property startOffset 선택 시작 offset (0-based, inclusive)
 * @property endOffset 선택 종료 offset (0-based, exclusive)
 *
 * 불변 조건 (Invariants):
 * - 0 <= startOffset <= endOffset <= paragraph.getTextLength()
 * - startOffset == endOffset → 빈 선택 영역 (isEmpty() == true)
 *
 * 사용 예시:
 * ```kotlin
 * val paragraph = Paragraph()
 * paragraph.addElement(Run(text = "Hello World"))
 *
 * val selection = Selection(paragraph, startOffset = 0, endOffset = 5)
 * println(selection.getSelectedText()) // "Hello"
 * println(selection.length()) // 5
 * println(selection.isEmpty()) // false
 * ```
 */
data class Selection(
    val paragraph: Paragraph,
    val startOffset: Int,
    val endOffset: Int
) {
    init {
        require(startOffset >= 0) {
            "startOffset must be non-negative: $startOffset"
        }
        require(endOffset >= startOffset) {
            "endOffset ($endOffset) must be >= startOffset ($startOffset)"
        }
        require(endOffset <= paragraph.getTextLength()) {
            "endOffset ($endOffset) exceeds paragraph text length (${paragraph.getTextLength()})"
        }
    }

    /**
     * 선택된 텍스트 추출
     *
     * Paragraph offset 기반이므로 Run 경계를 신경 쓸 필요 없이
     * 단순히 substring 연산으로 텍스트를 추출합니다.
     *
     * @return 선택 영역의 텍스트 (빈 선택 시 빈 문자열)
     *
     * 예시:
     * ```kotlin
     * val selection = Selection(paragraph, 6, 11)
     * println(selection.getSelectedText()) // "World"
     * ```
     */
    fun getSelectedText(): String {
        if (isEmpty()) return ""

        val text = paragraph.getText()
        return text.substring(startOffset, endOffset)
    }

    /**
     * 빈 선택 영역 여부
     *
     * startOffset과 endOffset이 같으면 빈 선택 영역입니다.
     * 커서만 있고 실제 선택된 텍스트가 없는 상태입니다.
     *
     * @return startOffset == endOffset이면 true
     *
     * 예시:
     * ```kotlin
     * val selection = Selection(paragraph, 5, 5)
     * println(selection.isEmpty()) // true
     * ```
     */
    fun isEmpty(): Boolean = startOffset == endOffset

    /**
     * 선택 영역 길이
     *
     * 선택된 문자 수를 반환합니다.
     *
     * @return 선택된 문자 수
     *
     * 예시:
     * ```kotlin
     * val selection = Selection(paragraph, 0, 5)
     * println(selection.length()) // 5
     * ```
     */
    fun length(): Int = endOffset - startOffset

    /**
     * 특정 offset이 선택 영역에 포함되는지 확인
     *
     * [startOffset, endOffset) 범위를 확인합니다.
     * endOffset은 exclusive이므로 포함되지 않습니다.
     *
     * @param offset Paragraph offset
     * @return offset이 [startOffset, endOffset) 범위에 있으면 true
     *
     * 예시:
     * ```kotlin
     * val selection = Selection(paragraph, 2, 7)
     * println(selection.contains(2)) // true
     * println(selection.contains(5)) // true
     * println(selection.contains(7)) // false (exclusive)
     * ```
     */
    fun contains(offset: Int): Boolean {
        return offset in startOffset until endOffset
    }

    /**
     * 선택 영역 정규화
     *
     * startOffset > endOffset인 경우 교환하여 정규화합니다.
     * 사용자가 역방향으로 드래그한 경우를 처리합니다.
     *
     * @return 정규화된 Selection (startOffset <= endOffset 보장)
     *
     * 예시:
     * ```kotlin
     * val selection = Selection(paragraph, 5, 2) // 역방향 선택
     * val normalized = selection.normalize()
     * println(normalized.startOffset) // 2
     * println(normalized.endOffset) // 5
     * ```
     */
    fun normalize(): Selection {
        return if (startOffset > endOffset) {
            Selection(paragraph, endOffset, startOffset)
        } else {
            this
        }
    }

}
