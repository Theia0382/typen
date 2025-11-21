package com.starpiece.docunote.presentation.viewmodel

/**
 * 단어의 경계를 나타내는 데이터 클래스
 *
 * EditorViewModel에서 ParagraphViewModel으로 마이그레이션된 클래스입니다.
 * 선택된 단어의 시작과 끝 오프셋을 저장합니다.
 *
 * @param start 단어의 시작 오프셋 (포함)
 * @param end 단어의 끝 오프셋 (제외)
 */
data class WordBounds(
    val start: Int,
    val end: Int
) {
    /**
     * 빈 선택인지 확인합니다.
     */
    fun isEmpty(): Boolean = start == end

    /**
     * 선택 영역의 길이를 반환합니다.
     */
    fun length(): Int = end - start

    /**
     * 지정된 오프셋이 이 단어 경계에 포함되는지 확인합니다.
     *
     * @param offset 확인할 오프셋
     * @return 포함되면 true, 아니면 false
     */
    fun contains(offset: Int): Boolean = offset >= start && offset < end
}
