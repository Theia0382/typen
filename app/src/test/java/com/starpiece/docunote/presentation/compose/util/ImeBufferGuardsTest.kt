package com.starpiece.docunote.presentation.compose.util

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.layout.model.CursorAffinity
import org.junit.Test

/**
 * [isExpectedEcho] / [assessImeMappingHealth] / [requiresResync] / [judgeImeValue] /
 * [compositionFormatLength] 단위 테스트.
 *
 * 전부 순수 함수 — [TextFieldValue]/[Cursor] 는 순수 값 타입이라 Compose 런타임 없이
 * JVM 에서 직접 검증한다.
 */
class ImeBufferGuardsTest {

    private val p1 = ParagraphId("p1")
    private val p2 = ParagraphId("p2")

    // ================================================================================
    // EG-1~5 — isExpectedEcho
    // ================================================================================

    @Test
    fun `EG-1 - 토큰과 일치하는 값이 도착하면 기대 에코`() {
        val old = TextFieldValue("")
        val new = TextFieldValue(text = "안녕하세요", selection = TextRange(5, 5), composition = null)

        assertThat(isExpectedEcho(old, new, expectedEcho = "안녕하세요")).isTrue()
    }

    @Test
    fun `EG-2 - 토큰이 null 이면 기대 에코 아님`() {
        val old = TextFieldValue("")
        val new = TextFieldValue(text = "안녕하세요", composition = null)

        assertThat(isExpectedEcho(old, new, expectedEcho = null)).isFalse()
    }

    @Test
    fun `EG-3 - old 가 비어 있지 않으면 기대 에코 아님`() {
        val old = TextFieldValue("가")
        val new = TextFieldValue(text = "안녕하세요", composition = null)

        assertThat(isExpectedEcho(old, new, expectedEcho = "안녕하세요")).isFalse()
    }

    @Test
    fun `EG-4 - new 의 composition 이 비널이면 기대 에코 아님`() {
        val old = TextFieldValue("")
        val new = TextFieldValue(text = "안녕하세요", composition = TextRange(4, 5))

        assertThat(isExpectedEcho(old, new, expectedEcho = "안녕하세요")).isFalse()
    }

    @Test
    fun `EG-5 - 텍스트가 상이하면 접두가 일치해도 기대 에코 아님`() {
        val old = TextFieldValue("")
        val new = TextFieldValue(text = "안녕하", composition = null)

        assertThat(isExpectedEcho(old, new, expectedEcho = "안녕하세요")).isFalse()
    }

    // ================================================================================
    // HG-1~10 — assessImeMappingHealth
    // ================================================================================

    @Test
    fun `HG-1 - 항등은 건전`() {
        val span = ImeEditSpan(prefixLength = 3, removedText = "", insertedText = "", suffixLength = 0)
        val observation = ImeModelObservation(Cursor(p1, 3), 1L, "abc", IME_PRECEDING_TEXT_WINDOW)

        assertThat(assessImeMappingHealth(span, expectation = null, observation)).isNull()
    }

    @Test
    fun `HG-2 - suffix 비0 삽입은 MID_BUFFER_EDIT`() {
        val span = ImeEditSpan(prefixLength = 1, removedText = "", insertedText = "X", suffixLength = 2)
        val observation = ImeModelObservation(Cursor(p1, 1), 1L, "abc", IME_PRECEDING_TEXT_WINDOW)

        assertThat(assessImeMappingHealth(span, expectation = null, observation))
            .isEqualTo(ImeRejectReason.MID_BUFFER_EDIT)
    }

    @Test
    fun `HG-3 - suffix 비0 치환은 MID_BUFFER_EDIT`() {
        val span = ImeEditSpan(prefixLength = 1, removedText = "b", insertedText = "X", suffixLength = 1)
        val observation = ImeModelObservation(Cursor(p1, 1), 1L, "abc", IME_PRECEDING_TEXT_WINDOW)

        assertThat(assessImeMappingHealth(span, expectation = null, observation))
            .isEqualTo(ImeRejectReason.MID_BUFFER_EDIT)
    }

    @Test
    fun `HG-4 - 제거 + 기대 일치 + 접미 일치는 건전`() {
        val span = ImeEditSpan(prefixLength = 2, removedText = "c", insertedText = "", suffixLength = 0)
        val cursor = Cursor(p1, 3)
        val expectation = ImeModelExpectation(cursor, 1L)
        val observation = ImeModelObservation(cursor, 1L, "abc", IME_PRECEDING_TEXT_WINDOW)

        assertThat(assessImeMappingHealth(span, expectation, observation)).isNull()
    }

    @Test
    fun `HG-5 - 제거 + 기대 일치 + 접미 불일치(문단 선두)는 PRECEDING_TEXT_MISMATCH`() {
        val span = ImeEditSpan(prefixLength = 0, removedText = "c", insertedText = "", suffixLength = 0)
        val cursor = Cursor(p1, 0)
        val expectation = ImeModelExpectation(cursor, 1L)
        val observation = ImeModelObservation(cursor, 1L, "", IME_PRECEDING_TEXT_WINDOW)

        assertThat(assessImeMappingHealth(span, expectation, observation))
            .isEqualTo(ImeRejectReason.PRECEDING_TEXT_MISMATCH)
    }

    @Test
    fun `HG-6 - 제거 + 기대 불일치(cursor)는 OUT_OF_BAND_REMOVAL`() {
        val span = ImeEditSpan(prefixLength = 2, removedText = "c", insertedText = "", suffixLength = 0)
        val expectation = ImeModelExpectation(Cursor(p1, 3), 1L)
        val observation = ImeModelObservation(Cursor(p2, 0), 1L, "abc", IME_PRECEDING_TEXT_WINDOW)

        assertThat(assessImeMappingHealth(span, expectation, observation))
            .isEqualTo(ImeRejectReason.OUT_OF_BAND_REMOVAL)
    }

    /**
     * 논리 위치 전용 비교 — 커서 대조는 [Cursor.samePositionAs] 라 affinity 만 다른 커서는
     * OUT_OF_BAND_REMOVAL 을 내지 않는다(같은 논리 위치 — 다른 조건(접미 일치)이 성립하면
     * 건전).
     */
    @Test
    fun `HG-6b - 제거 + 기대 커서가 affinity 만 다르면 OUT_OF_BAND_REMOVAL 아님(samePositionAs)`() {
        val span = ImeEditSpan(prefixLength = 2, removedText = "c", insertedText = "", suffixLength = 0)
        val expectation = ImeModelExpectation(Cursor(p1, 3, CursorAffinity.Upstream), 1L)
        val observation =
            ImeModelObservation(Cursor(p1, 3, CursorAffinity.Downstream), 1L, "abc", IME_PRECEDING_TEXT_WINDOW)

        assertThat(assessImeMappingHealth(span, expectation, observation)).isNull()
    }

    /** vacuous 차단 leg — 같은 affinity 라도 charOffset 이 다르면(논리 위치 자체가 다름)
     * 여전히 OUT_OF_BAND_REMOVAL 이다. HG-6b 가 "affinity 만" 무감함을 정확히 겨눈 것이지
     * 대조 술어가 통째로 무력화된 게 아님을 확인한다. */
    @Test
    fun `HG-6c - 제거 + 기대 커서가 charOffset 도 다르면 여전히 OUT_OF_BAND_REMOVAL`() {
        val span = ImeEditSpan(prefixLength = 2, removedText = "c", insertedText = "", suffixLength = 0)
        val expectation = ImeModelExpectation(Cursor(p1, 3, CursorAffinity.Upstream), 1L)
        val observation =
            ImeModelObservation(Cursor(p1, 4, CursorAffinity.Upstream), 1L, "abc", IME_PRECEDING_TEXT_WINDOW)

        assertThat(assessImeMappingHealth(span, expectation, observation))
            .isEqualTo(ImeRejectReason.OUT_OF_BAND_REMOVAL)
    }

    @Test
    fun `HG-7 - 제거 + 기대 불일치(version)는 OUT_OF_BAND_REMOVAL`() {
        val span = ImeEditSpan(prefixLength = 2, removedText = "c", insertedText = "", suffixLength = 0)
        val cursor = Cursor(p1, 3)
        val expectation = ImeModelExpectation(cursor, 1L)
        val observation = ImeModelObservation(cursor, 2L, "abc", IME_PRECEDING_TEXT_WINDOW)

        assertThat(assessImeMappingHealth(span, expectation, observation))
            .isEqualTo(ImeRejectReason.OUT_OF_BAND_REMOVAL)
    }

    @Test
    fun `HG-8 - 순수 삽입 + 기대 불일치는 건전(D7)`() {
        val span = ImeEditSpan(prefixLength = 3, removedText = "", insertedText = "ㄱ", suffixLength = 0)
        val expectation = ImeModelExpectation(Cursor(p1, 3), 1L)
        val observation = ImeModelObservation(Cursor(p2, 0), 5L, "abc", IME_PRECEDING_TEXT_WINDOW)

        assertThat(assessImeMappingHealth(span, expectation, observation)).isNull()
    }

    @Test
    fun `HG-9 - 제거 길이가 창 상한을 넘으면 WINDOW_EXCEEDED`() {
        val removed = "a".repeat(IME_PRECEDING_TEXT_WINDOW + 1)
        val span = ImeEditSpan(prefixLength = 0, removedText = removed, insertedText = "", suffixLength = 0)
        val cursor = Cursor(p1, removed.length)
        val expectation = ImeModelExpectation(cursor, 1L)
        val observation = ImeModelObservation(cursor, 1L, removed, IME_PRECEDING_TEXT_WINDOW)

        assertThat(assessImeMappingHealth(span, expectation, observation))
            .isEqualTo(ImeRejectReason.WINDOW_EXCEEDED)
    }

    @Test
    fun `HG-9b - 조회 창 자체가 상한 미만이면 WINDOW_EXCEEDED`() {
        val span = ImeEditSpan(prefixLength = 2, removedText = "c", insertedText = "", suffixLength = 0)
        val cursor = Cursor(p1, 3)
        val expectation = ImeModelExpectation(cursor, 1L)
        val observation = ImeModelObservation(cursor, 1L, "abc", windowChars = IME_PRECEDING_TEXT_WINDOW - 1)

        assertThat(assessImeMappingHealth(span, expectation, observation))
            .isEqualTo(ImeRejectReason.WINDOW_EXCEEDED)
    }

    @Test
    fun `HG-10 - textBeforeCursor 가 null 이면 CURSOR_UNRESOLVED`() {
        val span = ImeEditSpan(prefixLength = 2, removedText = "c", insertedText = "", suffixLength = 0)
        val cursor = Cursor(p1, 3)
        val expectation = ImeModelExpectation(cursor, 1L)
        val observation = ImeModelObservation(
            cursor = cursor,
            documentVersion = 1L,
            textBeforeCursor = null,
            windowChars = IME_PRECEDING_TEXT_WINDOW,
        )

        assertThat(assessImeMappingHealth(span, expectation, observation))
            .isEqualTo(ImeRejectReason.CURSOR_UNRESOLVED)
    }

    // ================================================================================
    // RQ-1'~7 — requiresResync(전면 치환 — 버퍼↔모델 tail 정합, ADR-0092)
    // ================================================================================

    @Test
    fun `RQ-1' - 버퍼가 모델 tail 의 접미면 재동기 불필요`() {
        val after = ImeModelObservation(Cursor(p1, 4), 2L, "abcd", IME_PRECEDING_TEXT_WINDOW)

        assertThat(requiresResync(after, bufferText = "abcd")).isFalse()
    }

    @Test
    fun `RQ-2' - 개행으로 새 문단이 열려 tail 이 버퍼 접미를 벗어나면 재동기 필요`() {
        val after = ImeModelObservation(Cursor(p2, 0), 2L, "", IME_PRECEDING_TEXT_WINDOW)

        assertThat(requiresResync(after, bufferText = "안녕하세요\n")).isTrue()
    }

    @Test
    fun `RQ-3 - textBeforeCursor 가 null(커서 미해상)이면 재동기 필요`() {
        val after = ImeModelObservation(Cursor(p1, 0), 1L, null, IME_PRECEDING_TEXT_WINDOW)

        assertThat(requiresResync(after, bufferText = "가")).isTrue()
    }

    @Test
    fun `RQ-4 - 빈 버퍼는 재동기 불필요(항등)`() {
        val after = ImeModelObservation(Cursor(p1, 0), 1L, null, IME_PRECEDING_TEXT_WINDOW - 1)

        assertThat(requiresResync(after, bufferText = "")).isFalse()
    }

    @Test
    fun `RQ-5 - 65자 버퍼가 64자 창 tail 과 정합(창 정규화)이면 재동기 불필요`() {
        val tail = "b".repeat(IME_PRECEDING_TEXT_WINDOW)
        val buffer = "a" + tail
        val after = ImeModelObservation(Cursor(p1, buffer.length), 1L, tail, IME_PRECEDING_TEXT_WINDOW)

        assertThat(requiresResync(after, bufferText = buffer)).isFalse()
    }

    @Test
    fun `RQ-6 - 우연한 접미 일치는 재동기 생략(수용 잔여)`() {
        val after = ImeModelObservation(Cursor(p1, 3), 2L, "가나다", IME_PRECEDING_TEXT_WINDOW)

        assertThat(requiresResync(after, bufferText = "다")).isFalse()
    }

    @Test
    fun `RQ-7 - 조회 창 자체가 상한 미만이면 재동기 필요`() {
        val after = ImeModelObservation(Cursor(p1, 3), 1L, "abc", windowChars = 0)

        assertThat(requiresResync(after, bufferText = "가")).isTrue()
    }

    // ================================================================================
    // VJ-1~3 — judgeImeValue 합성
    // ================================================================================

    @Test
    fun `VJ-1 - 기대 에코가 건전성 판정보다 우선`() {
        val old = TextFieldValue("")
        // 토큰이 살아 있으면 건전성 판정으로 내려가지 않고 SuppressEcho 로 즉시 종결한다(토큰이
        // null 이면 Dispatch — VJ-3 이 그 경로를 검증한다).
        val new = TextFieldValue(text = "안녕하세요", selection = TextRange(5, 5), composition = null)
        val observation = ImeModelObservation(Cursor(p2, 0), 5L, "", IME_PRECEDING_TEXT_WINDOW)

        val verdict = judgeImeValue(
            oldValue = old,
            newValue = new,
            expectedEcho = "안녕하세요",
            expectation = ImeModelExpectation(Cursor(p1, 0), 1L),
            observation = observation,
        )

        assertThat(verdict).isEqualTo(ImeValueVerdict.SuppressEcho)
    }

    @Test
    fun `VJ-2 - 건전성 위반은 Reject`() {
        val old = TextFieldValue(text = "안녕하세요", composition = null)
        val new = TextFieldValue(text = "안녕ㄱ하세요", composition = TextRange(2, 3))

        val verdict = judgeImeValue(
            oldValue = old,
            newValue = new,
            expectedEcho = null,
            expectation = null,
            observation = ImeModelObservation(Cursor(p1, 5), 1L, "안녕하세요", IME_PRECEDING_TEXT_WINDOW),
        )

        val expectedSpan = ImeEditSpan(prefixLength = 2, removedText = "", insertedText = "ㄱ", suffixLength = 3)
        assertThat(verdict).isEqualTo(ImeValueVerdict.Reject(ImeRejectReason.MID_BUFFER_EDIT, expectedSpan))
    }

    @Test
    fun `VJ-3 - 건전한 삽입은 Dispatch, commands 는 toEditorCommands 와 동일`() {
        val old = TextFieldValue(text = "", composition = null)
        val new = TextFieldValue(text = "ㄱ", composition = TextRange(0, 1))

        val verdict = judgeImeValue(
            oldValue = old,
            newValue = new,
            expectedEcho = null,
            expectation = null,
            observation = ImeModelObservation(Cursor(p1, 0), 1L, "", IME_PRECEDING_TEXT_WINDOW),
        )

        val expectedSpan = ImeEditSpan(prefixLength = 0, removedText = "", insertedText = "ㄱ", suffixLength = 0)
        assertThat(verdict).isEqualTo(
            ImeValueVerdict.Dispatch(expectedSpan, listOf(EditorCommand.InsertText("ㄱ")))
        )
    }

    // ================================================================================
    // B1~B5 — compositionFormatLength (조합 중 툴바 서식의 조합 구간 판정)
    // ================================================================================

    private fun observationAt(offset: Int, version: Long, textBeforeCursor: String?) =
        ImeModelObservation(Cursor(p1, offset), version, textBeforeCursor, IME_PRECEDING_TEXT_WINDOW)

    @Test
    fun `B1 - 조합 구간이 없으면 null`() {
        val buffer = TextFieldValue(text = "abc", composition = null)
        val observation = observationAt(3, 5L, "abc")

        assertThat(compositionFormatLength(buffer, observation.toExpectation(), observation)).isNull()
    }

    @Test
    fun `B2 - 조합 구간이 버퍼 끝에 붙어 있지 않거나 비어 있으면 null`() {
        val buffer = TextFieldValue(text = "abcd", composition = TextRange(1, 2))
        val observation = observationAt(4, 5L, "abcd")

        assertThat(compositionFormatLength(buffer, observation.toExpectation(), observation)).isNull()

        // 버퍼 끝의 빈 조합 구간 — 길이 0 을 돌려주면 호출자가 0자 서식 적용을 보내고 true 를 받아
        // 서식 변경이 조합 구간에도 대기 서식에도 닿지 않는다.
        val emptyAtEnd = TextFieldValue(text = "abcd", composition = TextRange(4, 4))
        assertThat(compositionFormatLength(emptyAtEnd, observation.toExpectation(), observation)).isNull()
    }

    @Test
    fun `B3 - 모델 커서 직전 텍스트가 버퍼로 끝나지 않으면 null`() {
        val buffer = TextFieldValue(text = "abcㄱ", composition = TextRange(3, 4))
        val observation = observationAt(4, 5L, "wxyz")

        assertThat(compositionFormatLength(buffer, observation.toExpectation(), observation)).isNull()
    }

    @Test
    fun `B4 - 직전 기대 상태와 관측의 커서 또는 문서 세대가 다르면 null`() {
        val buffer = TextFieldValue(text = "abcㄱ", composition = TextRange(3, 4))
        val observation = observationAt(4, 5L, "abcㄱ")

        assertThat(
            compositionFormatLength(buffer, ImeModelExpectation(Cursor(p1, 3), 5L), observation)
        ).isNull()
        assertThat(
            compositionFormatLength(buffer, ImeModelExpectation(Cursor(p1, 4), 4L), observation)
        ).isNull()
    }

    @Test
    fun `B5 - 전 조건이 성립하면 조합 구간 길이`() {
        val hangul = TextFieldValue(text = "abcㄱ", composition = TextRange(3, 4))
        val hangulObservation = observationAt(4, 5L, "abcㄱ")
        assertThat(compositionFormatLength(hangul, hangulObservation.toExpectation(), hangulObservation)).isEqualTo(1)

        val englishWord = TextFieldValue(text = "hel", composition = TextRange(0, 3))
        val englishObservation = observationAt(3, 5L, "hel")
        assertThat(compositionFormatLength(englishWord, englishObservation.toExpectation(), englishObservation))
            .isEqualTo(3)

        // 기대 상태가 아직 없으면(재기준선 부재) 기대 대조는 면제된다 — assessImeMappingHealth ④ 와 같다.
        assertThat(compositionFormatLength(hangul, null, hangulObservation)).isEqualTo(1)
    }
}
