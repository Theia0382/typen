package com.starpiece.docunote.presentation.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * [sanitizeForFileName] 단위 테스트.
 *
 * # 시나리오
 *
 * | ID | 입력 | 기대 출력 |
 * |---|---|---|
 * | DNS-1 | "회의록 2026-04-28" (정상) | "회의록 2026-04-28" |
 * | DNS-2 | `"a/b\c:d*e?f\"g<h>i|j"` | "a_b_c_d_e_f_g_h_i_j" |
 * | DNS-3 | "" | "untitled" |
 * | DNS-4 | "   " (공백만) | "untitled" |
 * | DNS-5 | "  hello  " (trim) | "hello" |
 * | DNS-6 | "a\u0000b" (NUL) | "a_b" |
 *
 * @see sanitizeForFileName
 */
class DisplayNameSanitizerTest {

    @Test
    fun DNS1_normalKoreanNamePreserved() {
        assertThat(sanitizeForFileName("회의록 2026-04-28")).isEqualTo("회의록 2026-04-28")
    }

    @Test
    fun DNS2_allInvalidCharsReplacedWithUnderscore() {
        // /, \, :, *, ?, ", <, >, | 모두 _ 로 치환
        val input = "a/b\\c:d*e?f\"g<h>i|j"
        assertThat(sanitizeForFileName(input)).isEqualTo("a_b_c_d_e_f_g_h_i_j")
    }

    @Test
    fun DNS3_emptyStringFallsBackToUntitled() {
        assertThat(sanitizeForFileName("")).isEqualTo("untitled")
    }

    @Test
    fun DNS4_blankWhitespaceFallsBackToUntitled() {
        assertThat(sanitizeForFileName("   ")).isEqualTo("untitled")
    }

    @Test
    fun DNS5_leadingTrailingWhitespaceTrimmed() {
        assertThat(sanitizeForFileName("  hello  ")).isEqualTo("hello")
    }

    @Test
    fun DNS6_nulCharReplacedWithUnderscore() {
        // \u0000 (NUL) 은 OS 파일명에 부적합 — _ 로 치환
        assertThat(sanitizeForFileName("a\u0000b")).isEqualTo("a_b")
    }
}
