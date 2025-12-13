package com.starpiece.docunote.domain.editor.model

import com.starpiece.docunote.domain.document.model.Paragraph

/**
 * 선택 영역 sealed interface (Paragraph offset 기반)
 *
 * Phase 2 MVP:
 * - Single: 단일 Paragraph 내 선택
 * - Multi: 여러 Paragraph에 걸친 선택 (Phase 3+)
 *
 * 공통 특징:
 * - Paragraph offset 기반 (Run 경계 무관)
 * - 불변 객체 (immutable)
 *
 * 설계 문서: DOCUNOTE-35 멀티 Paragraph 선택 영역 구현
 *
 * 사용 예시:
 * ```kotlin
 * val paragraph = Paragraph()
 * paragraph.addElement(Run(text = "Hello World"))
 *
 * // Single selection
 * val selection = Selection.Single(paragraph, startOffset = 0, endOffset = 5)
 * println(selection.getSelectedText()) // "Hello"
 * println(selection.length) // 5
 * println(selection.isEmpty) // false
 * ```
 */
sealed interface Selection {
    /**
     * 단일 Paragraph 내 선택
     *
     * Phase 2 MVP에서 기본 사용 케이스입니다.
     *
     * 불변 조건 (Invariants):
     * - 0 <= startOffset <= endOffset <= paragraph.getTextLength()
     * - startOffset == endOffset → 빈 선택 영역 (isEmpty == true)
     *
     * @property paragraph 선택 영역이 속한 Paragraph
     * @property startOffset 선택 시작 offset (0-based, inclusive)
     * @property endOffset 선택 종료 offset (0-based, exclusive)
     */
    data class Single(
        val paragraph: Paragraph,
        val startOffset: Int,
        val endOffset: Int
    ) : Selection {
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

        val length: Int get() = endOffset - startOffset
        val isEmpty: Boolean get() = length == 0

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
         * val selection = Selection.Single(paragraph, 6, 11)
         * println(selection.getSelectedText()) // "World"
         * ```
         */
        fun getSelectedText(): String {
            if (isEmpty) return ""

            val text = paragraph.getText()
            return text.substring(startOffset, endOffset)
        }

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
         * val selection = Selection.Single(paragraph, 2, 7)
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
         * @return 정규화된 Selection.Single (startOffset <= endOffset 보장)
         *
         * 예시:
         * ```kotlin
         * val selection = Selection.Single(paragraph, 5, 2) // 역방향 선택
         * val normalized = selection.normalize()
         * println(normalized.startOffset) // 2
         * println(normalized.endOffset) // 5
         * ```
         */
        fun normalize(): Single {
            return if (startOffset > endOffset) {
                Single(paragraph, endOffset, startOffset)
            } else {
                this
            }
        }
    }

    /**
     * 여러 Paragraph에 걸친 선택
     *
     * Phase 3+에서 지원됩니다.
     * startParagraph와 endParagraph 사이의 모든 Paragraph를 선택합니다.
     *
     * 불변 조건 (Invariants):
     * - startParagraph != endParagraph (Single을 사용하세요)
     * - 0 <= startOffset <= startParagraph.getTextLength()
     * - 0 <= endOffset <= endParagraph.getTextLength()
     *
     * @property startParagraph 선택 시작 Paragraph
     * @property startOffset 선택 시작 offset (startParagraph 기준)
     * @property endParagraph 선택 종료 Paragraph
     * @property endOffset 선택 종료 offset (endParagraph 기준)
     * @property documentParagraphs 문서의 모든 Paragraph (순서 확인용)
     */
    data class Multi(
        val startParagraph: Paragraph,
        val startOffset: Int,
        val endParagraph: Paragraph,
        val endOffset: Int,
        private val documentParagraphs: List<Paragraph>
    ) : Selection {
        init {
            require(startOffset >= 0) { "startOffset must be non-negative" }
            require(endOffset >= 0) { "endOffset must be non-negative" }
            require(startParagraph != endParagraph) {
                "Multi selection requires different paragraphs"
            }
            require(startOffset <= startParagraph.getTextLength()) {
                "startOffset exceeds startParagraph text length"
            }
            require(endOffset <= endParagraph.getTextLength()) {
                "endOffset exceeds endParagraph text length"
            }
        }

        /**
         * 선택된 모든 Paragraph 반환 (시작~끝 사이 모든 Paragraph 포함)
         *
         * @return 선택된 Paragraph 목록 (빈 리스트면 잘못된 상태)
         */
        fun getSelectedParagraphs(): List<Paragraph> {
            val startIndex = documentParagraphs.indexOf(startParagraph)
            val endIndex = documentParagraphs.indexOf(endParagraph)
            if (startIndex == -1 || endIndex == -1) return emptyList()

            val (fromIndex, toIndex) = if (startIndex <= endIndex) {
                startIndex to endIndex
            } else {
                endIndex to startIndex
            }
            return documentParagraphs.subList(fromIndex, toIndex + 1)
        }

        /**
         * 선택된 텍스트 반환 (모든 Paragraph의 선택 텍스트 연결)
         *
         * @return 선택된 모든 텍스트 (줄바꿈으로 구분)
         */
        fun getSelectedText(): String {
            val paragraphs = getSelectedParagraphs()
            if (paragraphs.isEmpty()) return ""

            return buildString {
                paragraphs.forEachIndexed { index, paragraph ->
                    val text = paragraph.getText()
                    when {
                        paragraphs.size == 1 -> {
                            // Single paragraph case (shouldn't happen in Multi)
                            append(text.substring(startOffset, endOffset))
                        }
                        index == 0 -> {
                            // First paragraph: from startOffset to end
                            val effectiveStart = if (paragraph == startParagraph) startOffset else 0
                            append(text.substring(effectiveStart))
                        }
                        index == paragraphs.lastIndex -> {
                            // Last paragraph: from start to endOffset
                            append("\n")
                            val effectiveEnd = if (paragraph == endParagraph) endOffset else text.length
                            append(text.substring(0, effectiveEnd))
                        }
                        else -> {
                            // Middle paragraphs: full text
                            append("\n")
                            append(text)
                        }
                    }
                }
            }
        }
    }
}
