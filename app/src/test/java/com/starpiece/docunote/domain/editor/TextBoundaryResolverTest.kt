package com.starpiece.docunote.domain.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * [TextBoundaryResolver] 단위 테스트 — locale 중립 오라클 (`Locale.ROOT`).
 *
 * `wordRangeAt` 은 CJK 표의문자(한자·가나)의 사전 분절이 기기 편차 대상이라 오라클 밖이다 —
 * 라틴 단어, 한글 어절, 공백, ASCII/전각 구두점으로 한정한다. `sentenceRangeAt` 리터럴은
 * JDK `RuleBasedBreakIterator` 프로브 실측값이다 — JDK 21 · 25 에서 같은 값이다(Android ICU 는
 * 다를 수 있음 — 실기기 Q).
 */
class TextBoundaryResolverTest {

    // =================================================================================
    // "Hello World" — 라틴 단어 + 공백
    // =================================================================================

    @Test
    fun `Hello World — offset 0 — Hello 반환`() {
        assertEquals(TextUnitRange(0, 5), TextBoundaryResolver.wordRangeAt("Hello World", 0))
    }

    @Test
    fun `Hello World — offset 2 — Hello 반환`() {
        assertEquals(TextUnitRange(0, 5), TextBoundaryResolver.wordRangeAt("Hello World", 2))
    }

    @Test
    fun `Hello World — offset 5(단어 끝 경계) — 직전 단어 Hello 반환`() {
        assertEquals(TextUnitRange(0, 5), TextBoundaryResolver.wordRangeAt("Hello World", 5))
    }

    @Test
    fun `Hello World — offset 6 — World 반환`() {
        assertEquals(TextUnitRange(6, 11), TextBoundaryResolver.wordRangeAt("Hello World", 6))
    }

    @Test
    fun `Hello World — offset 11(텍스트 끝) — 직전 단어 World 반환`() {
        assertEquals(TextUnitRange(6, 11), TextBoundaryResolver.wordRangeAt("Hello World", 11))
    }

    // =================================================================================
    // "안녕 하세요" — 한글 어절 + 공백
    // =================================================================================

    @Test
    fun `안녕 하세요 — 안녕 어절 내부 offset — 안녕 반환`() {
        val text = "안녕 하세요"
        assertEquals(TextUnitRange(0, 2), TextBoundaryResolver.wordRangeAt(text, 0))
        assertEquals(TextUnitRange(0, 2), TextBoundaryResolver.wordRangeAt(text, 1))
    }

    @Test
    fun `안녕 하세요 — 하세요 어절 내부 offset — 하세요 반환`() {
        val text = "안녕 하세요"
        assertEquals(TextUnitRange(3, 6), TextBoundaryResolver.wordRangeAt(text, 3))
        assertEquals(TextUnitRange(3, 6), TextBoundaryResolver.wordRangeAt(text, 5))
    }

    // =================================================================================
    // "안녕。하세요" — 어절 경계 위 전각 구두점
    // =================================================================================

    @Test
    fun `안녕。하세요 — offset 2(구두점 시작 경계) — 직전 어절 안녕 반환`() {
        assertEquals(TextUnitRange(0, 2), TextBoundaryResolver.wordRangeAt("안녕。하세요", 2))
    }

    @Test
    fun `안녕。하세요 — offset 3(구두점 다음 어절 시작 경계) — 하세요 반환`() {
        assertEquals(TextUnitRange(3, 6), TextBoundaryResolver.wordRangeAt("안녕。하세요", 3))
    }

    // =================================================================================
    // 대조군 인접 배치 — editor Spec §24.1 4단계 isLetterOrDigit(codePointBefore) 조건 봉인
    // =================================================================================

    @Test
    fun `대조군(a) Hello offset 5(직전 문자 = letter) — Hello 반환`() {
        assertEquals(TextUnitRange(0, 5), TextBoundaryResolver.wordRangeAt("Hello", 5))
    }

    @Test
    fun `대조군(b) a  b offset 2(이중 공백 중앙, 직전 문자 = 공백) — null 반환`() {
        assertNull(TextBoundaryResolver.wordRangeAt("a  b", 2))
    }

    // =================================================================================
    // 빈 문자열 · 전각 구두점 run 위 · 서로게이트 페어
    // =================================================================================

    @Test
    fun `빈 문자열 — null 반환`() {
        assertNull(TextBoundaryResolver.wordRangeAt("", 0))
    }

    @Test
    fun `전각 구두점 run 위 — null 반환`() {
        assertNull(TextBoundaryResolver.wordRangeAt("，", 0))
    }

    @Test
    fun `서로게이트 페어 포함 문자열 — 페어를 관통하지 않고 안전하게 처리`() {
        // "A" + 😀(U+1F600, 서로게이트 페어 2 code unit) + "B" — length = 4
        val text = "A😀B"

        // 페어 직전 offset — fallback 이 성립해 직전 단어 "A" 를 반환 (페어 세그먼트는 비단어)
        assertEquals(TextUnitRange(0, 1), TextBoundaryResolver.wordRangeAt(text, 1))

        // 페어 직후 offset — "B" 반환. following()/substring() 이 페어를 관통하지 않고
        // 세그먼트 전체(index 1..3)를 온전히 다뤘음을 전제로 성립(예외 미발생)
        assertEquals(TextUnitRange(3, 4), TextBoundaryResolver.wordRangeAt(text, 3))
    }

    // =================================================================================
    // G7 — sentenceRangeAt : "안녕하세요. 반갑습니다! 잘 지내셨나요? 네" (한글 4문장)
    // =================================================================================

    @Test
    fun `한글 4문장 — offset 8(반갑습니다 안쪽) — 반갑습니다 문장 반환`() {
        val text = "안녕하세요. 반갑습니다! 잘 지내셨나요? 네"
        assertEquals(TextUnitRange(7, 13), TextBoundaryResolver.sentenceRangeAt(text, 8))
    }

    @Test
    fun `한글 4문장 — offset 6(문장 사이 공백 위) — 앞 문장 안녕하세요 반환`() {
        val text = "안녕하세요. 반갑습니다! 잘 지내셨나요? 네"
        assertEquals(TextUnitRange(0, 6), TextBoundaryResolver.sentenceRangeAt(text, 6))
    }

    @Test
    fun `한글 4문장 — offset 0 — 안녕하세요 문장 반환`() {
        val text = "안녕하세요. 반갑습니다! 잘 지내셨나요? 네"
        assertEquals(TextUnitRange(0, 6), TextBoundaryResolver.sentenceRangeAt(text, 0))
    }

    @Test
    fun `한글 4문장 — offset 텍스트 끝 — 직전 문장 네 반환`() {
        val text = "안녕하세요. 반갑습니다! 잘 지내셨나요? 네"
        assertEquals(TextUnitRange(23, 24), TextBoundaryResolver.sentenceRangeAt(text, text.length))
    }

    // =================================================================================
    // G7 — sentenceRangeAt : "Hello world. Foo bar!  Baz? Qux" (이중 공백)
    // =================================================================================

    @Test
    fun `이중 공백 문장열 — offset 0 — Hello world 문장 반환`() {
        val text = "Hello world. Foo bar!  Baz? Qux"
        assertEquals(TextUnitRange(0, 12), TextBoundaryResolver.sentenceRangeAt(text, 0))
    }

    @Test
    fun `이중 공백 문장열 — offset 14(Foo 안쪽) — Foo bar 문장 반환`() {
        val text = "Hello world. Foo bar!  Baz? Qux"
        assertEquals(TextUnitRange(13, 21), TextBoundaryResolver.sentenceRangeAt(text, 14))
    }

    @Test
    fun `이중 공백 문장열 — offset 21(이중 공백 첫 칸) — Foo bar 문장 반환`() {
        val text = "Hello world. Foo bar!  Baz? Qux"
        assertEquals(TextUnitRange(13, 21), TextBoundaryResolver.sentenceRangeAt(text, 21))
    }

    @Test
    fun `이중 공백 문장열 — offset 텍스트 끝 — 직전 문장 Qux 반환`() {
        val text = "Hello world. Foo bar!  Baz? Qux"
        assertEquals(TextUnitRange(28, 31), TextBoundaryResolver.sentenceRangeAt(text, text.length))
    }

    // =================================================================================
    // G7 — sentenceRangeAt : 대조군·경계값
    // =================================================================================

    @Test
    fun `약어 오분절 대조군 — Dr Smith went home offset 5 — Smith went home 문장 반환`() {
        // JDK RuleBasedBreakIterator 는 "Dr." 를 약어로 인식하지 않고 종결부호+공백마다
        // 분절한다 — 이 오분절은 채록된 대가로 수용한다(클래스 KDoc).
        val text = "Dr. Smith went home. He slept."
        assertEquals(TextUnitRange(4, 20), TextBoundaryResolver.sentenceRangeAt(text, 5))
    }

    @Test
    fun `종결부호 없는 단일 문장 — abc def offset 3 — 전체 반환`() {
        assertEquals(TextUnitRange(0, 7), TextBoundaryResolver.sentenceRangeAt("abc def", 3))
    }

    @Test
    fun `종결부호 뒤 공백 없음(CJK) — 끝다음문장 offset 2 — 분절 없이 전체 반환`() {
        // 종결부호 뒤 공백이 없으면 JDK 규칙은 분절하지 않는다 — Android ICU 는 다를 수
        // 있다(실기기 Q).
        assertEquals(TextUnitRange(0, 6), TextBoundaryResolver.sentenceRangeAt("끝.다음문장", 2))
    }

    @Test
    fun `sentenceRangeAt 빈 문자열 — null 반환`() {
        assertNull(TextBoundaryResolver.sentenceRangeAt("", 0))
    }

    @Test
    fun `sentenceRangeAt 공백만 — trim 후 빈 범위라 null 반환`() {
        assertNull(TextBoundaryResolver.sentenceRangeAt("   ", 0))
    }

    // =================================================================================
    // paragraphRange — 문단 전체 범위
    // =================================================================================

    @Test
    fun `paragraphRange — 비어있지 않은 문단 — 전체 범위 반환`() {
        assertEquals(TextUnitRange(0, 11), TextBoundaryResolver.paragraphRange("Hello World"))
    }

    @Test
    fun `paragraphRange — 빈 문단 — null 반환`() {
        assertNull(TextBoundaryResolver.paragraphRange(""))
    }
}
