package com.starpiece.typen.document.layout.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * [JustifyUnits.unitStarts] — 양쪽 정렬 분배 단위의 경계 규칙.
 *
 * 단위는 코드 포인트 하나에 뒤따르는 결합 코드 포인트를 붙인 것이고, 결과는 첫 단위 시작(0)을 뺀
 * 단위 시작 offset 목록이다. 기대값은 각 문자열의 char index 를 손으로 센 리터럴이다.
 */
class JustifyUnitsTest {

    @Test
    fun `precomposed hangul syllables latin and space are one unit each`() {
        // "가a b" — 가(0) a(1) 공백(2) b(3)
        assertThat(JustifyUnits().unitStarts("가a b")).containsExactly(1, 2, 3).inOrder()
    }

    @Test
    fun `empty text and a single unit have no gap`() {
        assertThat(JustifyUnits().unitStarts("")).isEmpty()
        assertThat(JustifyUnits().unitStarts("가")).isEmpty()
    }

    @Test
    fun `surrogate pair emoji is one unit`() {
        // "a😀b" — a(0) 😀(1..2, 서로게이트 쌍) b(3)
        assertThat(JustifyUnits().unitStarts("a😀b")).containsExactly(1, 3).inOrder()
    }

    @Test
    fun `combining mark attaches to the previous letter`() {
        // "éx" — e + 결합 예음(0..1) x(2)
        assertThat(JustifyUnits().unitStarts("éx")).containsExactly(2)
    }

    @Test
    fun `zwj sequence stays one unit`() {
        // 👨‍👩 = U+1F468(0..1) ZWJ(2) U+1F469(3..4), 뒤에 'a'(5)
        assertThat(JustifyUnits().unitStarts("👨‍👩a")).containsExactly(5)
    }

    @Test
    fun `variation selector attaches to the previous code point`() {
        // ☺(0) VS16(1) a(2)
        assertThat(JustifyUnits().unitStarts("☺️a")).containsExactly(2)
    }

    @Test
    fun `conjoining jamo medial and final attach to the initial`() {
        // ᄀ(0) ᅡ(1) ᆨ(2) = 조합형 "각", 뒤에 ᄂ(3) ᅡ(4) = 조합형 "나"
        assertThat(JustifyUnits().unitStarts("각나")).containsExactly(3)
    }

    @Test
    fun `skin tone modifier attaches to the previous emoji`() {
        // 👍(0..1) 🏽(2..3) b(4)
        assertThat(JustifyUnits().unitStarts("👍🏽b")).containsExactly(4)
    }

    @Test
    fun `regional indicators pair from the front into flags`() {
        // 🇰(0..1) 🇷(2..3) 🇯(4..5) 🇵(6..7) 🇺(8..9) — 앞에서부터 두 개씩: 🇰🇷 · 🇯🇵 · 🇺(홀로)
        val text = "🇰🇷🇯🇵🇺"
        assertThat(JustifyUnits().unitStarts(text)).containsExactly(4, 8).inOrder()
    }

    @Test
    fun `trailing space is its own unit`() {
        // "가나 " — 가(0) 나(1) 공백(2)
        assertThat(JustifyUnits().unitStarts("가나 ")).containsExactly(1, 2).inOrder()
    }
}
