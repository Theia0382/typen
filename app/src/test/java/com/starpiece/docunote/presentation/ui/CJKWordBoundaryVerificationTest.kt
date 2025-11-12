package com.starpiece.docunote.presentation.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * CJK 단어 경계 처리 검증 테스트 (DOCUNOTE-88 Stage 24)
 *
 * 목적:
 * - Kotlin의 Char.isLetterOrDigit()가 CJK 문자/구두점을 올바르게 처리하는지 확인
 * - 현재 EditorViewModel.isWordCharacter() 구현이 CJK에 대해 정상 작동하는지 검증
 *
 * 테스트 대상:
 * - Hangul syllables (U+AC00-U+D7AF): 단어 문자로 인식 (true)
 * - CJK punctuation (U+3000-U+303F): 비단어 문자로 인식 (false)
 * - Fullwidth forms (U+FF00-U+FFEF): 구두점은 비단어 문자로 인식 (false)
 */
class CJKWordBoundaryVerificationTest {

    /**
     * EditorViewModel.isWordCharacter() 로직 재현
     */
    private fun isWordCharacter(char: Char): Boolean {
        return char.isLetterOrDigit() || char == '_'
    }

    // ========================================================================
    // 한글 문자 (Hangul Syllables) - 단어 문자로 인식되어야 함
    // ========================================================================

    @Test
    fun `한글 문자는 단어 문자로 인식`() {
        // Given: 한글 음절
        val koreanChars = listOf(
            '가', // U+AC00 (Hangul 시작)
            '안', // U+C548
            '녕', // U+B155
            '하', // U+D558
            '세', // U+C138
            '요', // U+C694
            '힣'  // U+D7A3 (Hangul 끝)
        )

        // When & Then: 모두 true 반환
        koreanChars.forEach { char ->
            // '$char' (U+%04X) should be recognized as word character
            assertThat(isWordCharacter(char)).isTrue()
        }
    }

    // ========================================================================
    // CJK 구두점 (CJK Punctuation U+3000-U+303F) - 비단어 문자로 인식되어야 함
    // ========================================================================

    @Test
    fun `CJK 구두점은 비단어 문자로 인식`() {
        // Given: CJK 구두점
        val cjkPunctuation = mapOf(
            '　' to "U+3000 (Ideographic Space)",
            '、' to "U+3001 (Ideographic Comma)",
            '。' to "U+3002 (Ideographic Full Stop)",
            '〈' to "U+3008 (Left Angle Bracket)",
            '〉' to "U+3009 (Right Angle Bracket)",
            '《' to "U+300A (Left Double Angle Bracket)",
            '》' to "U+300B (Right Double Angle Bracket)",
            '「' to "U+300C (Left Corner Bracket)",
            '」' to "U+300D (Right Corner Bracket)",
            '『' to "U+300E (Left White Corner Bracket)",
            '』' to "U+300F (Right White Corner Bracket)"
        )

        // When & Then: 모두 false 반환
        cjkPunctuation.forEach { (char, desc) ->
            // '$char' ($desc) should NOT be recognized as word character
            assertThat(isWordCharacter(char)).isFalse()
        }
    }

    // ========================================================================
    // 전각 구두점 (Fullwidth Forms U+FF00-U+FFEF) - 비단어 문자로 인식되어야 함
    // ========================================================================

    @Test
    fun `전각 구두점은 비단어 문자로 인식`() {
        // Given: 전각 구두점
        val fullwidthPunctuation = mapOf(
            '，' to "U+FF0C (Fullwidth Comma)",
            '．' to "U+FF0E (Fullwidth Full Stop)",
            '：' to "U+FF1A (Fullwidth Colon)",
            '；' to "U+FF1B (Fullwidth Semicolon)",
            '！' to "U+FF01 (Fullwidth Exclamation Mark)",
            '？' to "U+FF1F (Fullwidth Question Mark)"
        )

        // When & Then: 모두 false 반환
        fullwidthPunctuation.forEach { (char, desc) ->
            // '$char' ($desc) should NOT be recognized as word character
            assertThat(isWordCharacter(char)).isFalse()
        }
    }

    // ========================================================================
    // 혼합 텍스트 단어 경계 시뮬레이션
    // ========================================================================

    @Test
    fun `한글과 CJK 구두점 혼합 텍스트에서 단어 경계 찾기`() {
        // Given: "안녕。하세요"
        val text = "안녕。하세요"

        // When: 각 문자 분류
        val classifications = text.map { char ->
            char to isWordCharacter(char)
        }

        // Then: 한글은 true, 。는 false
        assertThat(classifications).isEqualTo(listOf(
            '안' to true,
            '녕' to true,
            '。' to false,
            '하' to true,
            '세' to true,
            '요' to true
        ))
    }

    @Test
    fun `한글과 전각 쉼표 혼합 텍스트에서 단어 경계 찾기`() {
        // Given: "안녕，하세요"
        val text = "안녕，하세요"

        // When: 각 문자 분류
        val wordBoundaries = mutableListOf<Pair<Int, Int>>()
        var start = -1

        for (i in text.indices) {
            if (isWordCharacter(text[i])) {
                if (start == -1) start = i
            } else {
                if (start != -1) {
                    wordBoundaries.add(start to i)
                    start = -1
                }
            }
        }
        if (start != -1) {
            wordBoundaries.add(start to text.length)
        }

        // Then: "안녕" (0-2), "하세요" (3-6) 두 개의 단어 경계
        assertThat(wordBoundaries).containsExactly(
            0 to 2,  // "안녕"
            3 to 6   // "하세요"
        ).inOrder()
    }

    // ========================================================================
    // 영문/한글 혼합
    // ========================================================================

    @Test
    fun `영문과 한글 혼합 텍스트에서 단어 경계 찾기`() {
        // Given: "Hello안녕World"
        val text = "Hello안녕World"

        // When: 모든 문자가 단어 문자인지 확인
        val allWordChars = text.all { isWordCharacter(it) }

        // Then: 모두 단어 문자 (공백 없음)
        assertThat(allWordChars).isTrue()
    }

    @Test
    fun `공백으로 구분된 영문한글 혼합 텍스트`() {
        // Given: "Hello 안녕 World"
        val text = "Hello 안녕 World"

        // When: 단어 경계 찾기
        val wordBoundaries = mutableListOf<Pair<Int, Int>>()
        var start = -1

        for (i in text.indices) {
            if (isWordCharacter(text[i])) {
                if (start == -1) start = i
            } else {
                if (start != -1) {
                    wordBoundaries.add(start to i)
                    start = -1
                }
            }
        }
        if (start != -1) {
            wordBoundaries.add(start to text.length)
        }

        // Then: "Hello" (0-5), "안녕" (6-8), "World" (9-14) 세 개의 단어
        assertThat(wordBoundaries).containsExactly(
            0 to 5,   // "Hello"
            6 to 8,   // "안녕"
            9 to 14   // "World"
        ).inOrder()
    }

    // ========================================================================
    // Unicode 카테고리 직접 검증
    // ========================================================================

    @Test
    fun `Unicode 카테고리 검증 - 한글은 Letter`() {
        val char = '가'
        assertThat(char.isLetter()).isTrue()
        assertThat(char.isLetterOrDigit()).isTrue()
    }

    @Test
    fun `Unicode 카테고리 검증 - CJK 구두점은 Punctuation`() {
        val char = '。'
        assertThat(char.isLetter()).isFalse()
        assertThat(char.isDigit()).isFalse()
        assertThat(char.isLetterOrDigit()).isFalse()
        // Note: Kotlin doesn't have isPunctuation(), but we verified it's NOT letter/digit
    }

    @Test
    fun `Unicode 카테고리 검증 - CJK 공백은 Separator`() {
        val char = '　' // U+3000
        assertThat(char.isLetter()).isFalse()
        assertThat(char.isDigit()).isFalse()
        assertThat(char.isLetterOrDigit()).isFalse()
        assertThat(char.isWhitespace()).isTrue()
    }
}
