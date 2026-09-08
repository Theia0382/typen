package com.starpiece.docunote.domain.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * [WordBoundaryResolver.wordRangeAt] 단위 테스트 — locale 중립 오라클 (`Locale.ROOT`).
 *
 * CJK 표의문자(한자·가나)의 사전 분절은 기기 편차 대상이라 오라클 밖이다 — 라틴 단어,
 * 한글 어절, 공백, ASCII/전각 구두점으로 한정한다.
 */
class WordBoundaryResolverTest {

    // =================================================================================
    // "Hello World" — 라틴 단어 + 공백
    // =================================================================================

    @Test
    fun `Hello World — offset 0 — Hello 반환`() {
        assertEquals(WordRange(0, 5), WordBoundaryResolver.wordRangeAt("Hello World", 0))
    }

    @Test
    fun `Hello World — offset 2 — Hello 반환`() {
        assertEquals(WordRange(0, 5), WordBoundaryResolver.wordRangeAt("Hello World", 2))
    }

    @Test
    fun `Hello World — offset 5(단어 끝 경계) — 직전 단어 Hello 반환`() {
        assertEquals(WordRange(0, 5), WordBoundaryResolver.wordRangeAt("Hello World", 5))
    }

    @Test
    fun `Hello World — offset 6 — World 반환`() {
        assertEquals(WordRange(6, 11), WordBoundaryResolver.wordRangeAt("Hello World", 6))
    }

    @Test
    fun `Hello World — offset 11(텍스트 끝) — 직전 단어 World 반환`() {
        assertEquals(WordRange(6, 11), WordBoundaryResolver.wordRangeAt("Hello World", 11))
    }

    // =================================================================================
    // "안녕 하세요" — 한글 어절 + 공백
    // =================================================================================

    @Test
    fun `안녕 하세요 — 안녕 어절 내부 offset — 안녕 반환`() {
        val text = "안녕 하세요"
        assertEquals(WordRange(0, 2), WordBoundaryResolver.wordRangeAt(text, 0))
        assertEquals(WordRange(0, 2), WordBoundaryResolver.wordRangeAt(text, 1))
    }

    @Test
    fun `안녕 하세요 — 하세요 어절 내부 offset — 하세요 반환`() {
        val text = "안녕 하세요"
        assertEquals(WordRange(3, 6), WordBoundaryResolver.wordRangeAt(text, 3))
        assertEquals(WordRange(3, 6), WordBoundaryResolver.wordRangeAt(text, 5))
    }

    // =================================================================================
    // "안녕。하세요" — 어절 경계 위 전각 구두점
    // =================================================================================

    @Test
    fun `안녕。하세요 — offset 2(구두점 시작 경계) — 직전 어절 안녕 반환`() {
        assertEquals(WordRange(0, 2), WordBoundaryResolver.wordRangeAt("안녕。하세요", 2))
    }

    @Test
    fun `안녕。하세요 — offset 3(구두점 다음 어절 시작 경계) — 하세요 반환`() {
        assertEquals(WordRange(3, 6), WordBoundaryResolver.wordRangeAt("안녕。하세요", 3))
    }

    // =================================================================================
    // 대조군 인접 배치 — editor Spec §24.1 4단계 isLetterOrDigit(codePointBefore) 조건 봉인
    // =================================================================================

    @Test
    fun `대조군(a) Hello offset 5(직전 문자 = letter) — Hello 반환`() {
        assertEquals(WordRange(0, 5), WordBoundaryResolver.wordRangeAt("Hello", 5))
    }

    @Test
    fun `대조군(b) a  b offset 2(이중 공백 중앙, 직전 문자 = 공백) — null 반환`() {
        assertNull(WordBoundaryResolver.wordRangeAt("a  b", 2))
    }

    // =================================================================================
    // 빈 문자열 · 전각 구두점 run 위 · 서로게이트 페어
    // =================================================================================

    @Test
    fun `빈 문자열 — null 반환`() {
        assertNull(WordBoundaryResolver.wordRangeAt("", 0))
    }

    @Test
    fun `전각 구두점 run 위 — null 반환`() {
        assertNull(WordBoundaryResolver.wordRangeAt("，", 0))
    }

    @Test
    fun `서로게이트 페어 포함 문자열 — 페어를 관통하지 않고 안전하게 처리`() {
        // "A" + 😀(U+1F600, 서로게이트 페어 2 code unit) + "B" — length = 4
        val text = "A😀B"

        // 페어 직전 offset — fallback 이 성립해 직전 단어 "A" 를 반환 (페어 세그먼트는 비단어)
        assertEquals(WordRange(0, 1), WordBoundaryResolver.wordRangeAt(text, 1))

        // 페어 직후 offset — "B" 반환. following()/substring() 이 페어를 관통하지 않고
        // 세그먼트 전체(index 1..3)를 온전히 다뤘음을 전제로 성립(예외 미발생)
        assertEquals(WordRange(3, 4), WordBoundaryResolver.wordRangeAt(text, 3))
    }
}
