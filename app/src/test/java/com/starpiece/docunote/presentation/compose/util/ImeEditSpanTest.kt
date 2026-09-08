package com.starpiece.docunote.presentation.compose.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * [computeImeEditSpan] / [ImeEditSpan.toImeTextDiff] 단위 테스트.
 *
 * # 검증 영역
 * - suffix-stripping 알고리즘이 위치 정보(prefix/removed/inserted/suffix)를 정확히 보존하는가
 *   (ES-1~9, 9개 시나리오 1:1).
 * - [ImeEditSpan.toImeTextDiff] 가 [ImeTextDiff] 4 분기와 같은 sealed 값을 산출하는가.
 *
 * ES-8 은 삽입이면서 접미(suffix)가 0 이 아닌 케이스를 별도로 못박는다 — [ImeBufferGuards] 의
 * `MID_BUFFER_EDIT` 판정이 삭제·삽입·치환 어느 축이든 접미 비0 을 잡는다는 계약의 회귀 봉인이다.
 */
class ImeEditSpanTest {

    // ES-1 — 삽입 끝
    @Test
    fun `ES-1 - 삽입이 버퍼 끝에서 일어나면 prefix 는 old 전체, suffix 는 0`() {
        val span = computeImeEditSpan("abc", "abcd")

        assertThat(span).isEqualTo(ImeEditSpan(prefixLength = 3, removedText = "", insertedText = "d", suffixLength = 0))
        assertThat(span.toImeTextDiff()).isEqualTo(ImeTextDiff.InsertText("d"))
    }

    // ES-2 — 삽입 중간
    @Test
    fun `ES-2 - 삽입이 버퍼 중간에서 일어나면 suffix 가 남는다`() {
        val span = computeImeEditSpan("abc", "aXbc")

        assertThat(span).isEqualTo(ImeEditSpan(prefixLength = 1, removedText = "", insertedText = "X", suffixLength = 2))
        assertThat(span.toImeTextDiff()).isEqualTo(ImeTextDiff.InsertText("X"))
    }

    // ES-3 — 삭제 끝
    @Test
    fun `ES-3 - 삭제가 버퍼 끝에서 일어나면 suffix 는 0`() {
        val span = computeImeEditSpan("abcd", "abc")

        assertThat(span).isEqualTo(ImeEditSpan(prefixLength = 3, removedText = "d", insertedText = "", suffixLength = 0))
        assertThat(span.toImeTextDiff()).isEqualTo(ImeTextDiff.DeleteBackward(1))
    }

    // ES-4 — 삭제 중간
    @Test
    fun `ES-4 - 삭제가 버퍼 중간에서 일어나면 suffix 가 남는다`() {
        val span = computeImeEditSpan("abc", "ac")

        assertThat(span).isEqualTo(ImeEditSpan(prefixLength = 1, removedText = "b", insertedText = "", suffixLength = 1))
        assertThat(span.toImeTextDiff()).isEqualTo(ImeTextDiff.DeleteBackward(1))
    }

    // ES-5 — 치환 끝
    @Test
    fun `ES-5 - 치환이 버퍼 끝에서 일어나면 suffix 는 0`() {
        val span = computeImeEditSpan("abc", "abX")

        assertThat(span).isEqualTo(ImeEditSpan(prefixLength = 2, removedText = "c", insertedText = "X", suffixLength = 0))
        assertThat(span.toImeTextDiff()).isEqualTo(ImeTextDiff.Replace(removedCount = 1, insertedText = "X"))
    }

    // ES-6 — 치환 중간
    @Test
    fun `ES-6 - 치환이 버퍼 중간에서 일어나면 suffix 가 남는다`() {
        val span = computeImeEditSpan("abc", "aXc")

        assertThat(span).isEqualTo(ImeEditSpan(prefixLength = 1, removedText = "b", insertedText = "X", suffixLength = 1))
        assertThat(span.toImeTextDiff()).isEqualTo(ImeTextDiff.Replace(removedCount = 1, insertedText = "X"))
    }

    // ES-7 — 항등
    @Test
    fun `ES-7 - 항등 입력은 prefixLength 가 전체 길이이고 removed·inserted 는 빈 문자열`() {
        val span = computeImeEditSpan("abc", "abc")

        assertThat(span).isEqualTo(ImeEditSpan(prefixLength = 3, removedText = "", insertedText = "", suffixLength = 0))
        assertThat(span.toImeTextDiff()).isEqualTo(ImeTextDiff.NoChange)
    }

    // ES-8 — "abc" → "abXc" (suffix 1, 삽입)
    @Test
    fun `ES-8 - abc 에서 abXc 로의 변경은 suffix 1 을 가진 삽입`() {
        val span = computeImeEditSpan("abc", "abXc")

        assertThat(span).isEqualTo(ImeEditSpan(prefixLength = 2, removedText = "", insertedText = "X", suffixLength = 1))
        assertThat(span.toImeTextDiff()).isEqualTo(ImeTextDiff.InsertText("X"))
    }

    // ES-9 — "" → "\n"
    @Test
    fun `ES-9 - 빈 문자열에서 개행 삽입은 prefix 0 suffix 0`() {
        val span = computeImeEditSpan("", "\n")

        assertThat(span).isEqualTo(ImeEditSpan(prefixLength = 0, removedText = "", insertedText = "\n", suffixLength = 0))
        assertThat(span.toImeTextDiff()).isEqualTo(ImeTextDiff.InsertText("\n"))
    }
}
