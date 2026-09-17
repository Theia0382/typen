package com.starpiece.docunote.domain.layout.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.cumulativeSegmentChars
import com.starpiece.docunote.domain.layout.fixtures.segmentedLineLayout
import org.junit.Test

/**
 * [ParagraphLineLayout.lineStartCharOffset] / [ParagraphLineLayout.caretOffsetAtLineEnd] 단위
 * 가드 — 수직 이동 wrap 경계 caret 상한(D5)의 유일한 정의.
 *
 * # 전제 동치 오라클 — 픽스처 자기검증
 *
 * 두 메서드는 [LineInfo.endCharOffset] 계열인데, 이들을 인덱싱하는 `lineIndex` 의 공급자
 * [ParagraphLineLayout.findLineIndexForOffset] 은 segment 문자수 누적으로 라인을 고른다 —
 * `caretOffsetAtLineEnd` 가 그 메서드의 쌍대 정의라는 주장은 `endCharOffset` 이 segment
 * 문자수 누적과 동치일 때만 참이다. [segmentedLineLayout] 은 요청받은 `end` 를
 * `endCharOffset` 에 그대로 세팅해 이 동치가 픽스처 구성상 항진이다 — 아래 두 전제 테스트는
 * 그 구성이 실제로 항진임을 스스로 확인하는 픽스처 자기검증이며, 실 줄바꿈 격자에서 이
 * 전제가 성립함의 증명은 [com.starpiece.docunote.presentation.layout.AndroidLineBreakerEndCharOffsetPremiseTest]
 * 가 담당한다.
 */
class ParagraphLineLayoutLineBoundsTest {

    // ==================== 4/4/3 분할 (11자 "ABCDEFGHIJK") ====================

    @Test
    fun `lineStartCharOffset returns 0-4-8 for 4-4-3 split`() {
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "ABCDEFGHIJK")
        val layout = segmentedLineLayout(paragraph, List(3) { 50_000L }, charSplits = listOf(4, 4, 3))

        assertThat(layout.lineStartCharOffset(0)).isEqualTo(0)
        assertThat(layout.lineStartCharOffset(1)).isEqualTo(4)
        assertThat(layout.lineStartCharOffset(2)).isEqualTo(8)
    }

    @Test
    fun `caretOffsetAtLineEnd returns 3-7-11 for 4-4-3 split (non-terminal minus 1, terminal exact)`() {
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "ABCDEFGHIJK")
        val layout = segmentedLineLayout(paragraph, List(3) { 50_000L }, charSplits = listOf(4, 4, 3))

        assertThat(layout.caretOffsetAtLineEnd(0)).isEqualTo(3)
        assertThat(layout.caretOffsetAtLineEnd(1)).isEqualTo(7)
        assertThat(layout.caretOffsetAtLineEnd(2)).isEqualTo(11)
    }

    @Test
    fun `lineEndCaretOffset returns 4-8-11 for 4-4-3 split, unclamped and coexisting with caretOffsetAtLineEnd`() {
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "ABCDEFGHIJK")
        val layout = segmentedLineLayout(paragraph, List(3) { 50_000L }, charSplits = listOf(4, 4, 3))

        // 신 메서드는 endCharOffset 그대로라 구 caretOffsetAtLineEnd(3/7/11, 위 테스트)와 값이
        // 다르다 — 같은 픽스처에서 두 메서드가 공존하며 각자의 계약을 지킨다.
        assertThat(layout.lineEndCaretOffset(0)).isEqualTo(4)
        assertThat(layout.lineEndCaretOffset(1)).isEqualTo(8)
        assertThat(layout.lineEndCaretOffset(2)).isEqualTo(11)
    }

    @Test
    fun `4-4-3 split satisfies endCharOffset-equals-cumulative-segment-chars premise`() {
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "ABCDEFGHIJK")
        val layout = segmentedLineLayout(paragraph, List(3) { 50_000L }, charSplits = listOf(4, 4, 3))

        for (lineIndex in layout.lines.indices) {
            assertThat(layout.lines[lineIndex].endCharOffset)
                .isEqualTo(layout.cumulativeSegmentChars(lineIndex))
        }
    }

    // ==================== 빈 단일 라인 ====================

    @Test
    fun `caretOffsetAtLineEnd returns 0 for a single empty line`() {
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "")
        val layout = segmentedLineLayout(paragraph, listOf(50_000L), charSplits = listOf(0))

        assertThat(layout.caretOffsetAtLineEnd(0)).isEqualTo(0)
    }

    // ==================== 1자 비말단 라인 ([1,4] 분할, 5자) ====================

    @Test
    fun `caretOffsetAtLineEnd clamps to lineStart for a 1-char non-terminal line`() {
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "ABCDE")
        val layout = segmentedLineLayout(paragraph, List(2) { 50_000L }, charSplits = listOf(1, 4))

        // 하한 clamp 없으면 endCharOffset(1) - 1 = 0 이라 우연히 같은 값이 나온다 — 별도 케이스로
        // lineStart(0) 도 0 임을 명시해 "clamp 가 작동했다"가 아니라 "값이 우연히 같다"를 배제한다.
        assertThat(layout.lineStartCharOffset(0)).isEqualTo(0)
        assertThat(layout.caretOffsetAtLineEnd(0)).isEqualTo(0)
    }

    // ==================== 비말단 0자 라인 ([0,4] 분할, 4자) ====================

    @Test
    fun `caretOffsetAtLineEnd clamps to lineStart for a non-terminal empty line`() {
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "ABCD")
        val layout = segmentedLineLayout(paragraph, List(2) { 50_000L }, charSplits = listOf(0, 4))

        // line 0 은 endCharOffset == lineStart(0) == 0 인 비말단 0자 줄 — 하한 clamp 가 실제로
        // 구속되는 유일한 형상이다. clamp 없으면 endCharOffset(0) - 1 = -1 이 나온다.
        assertThat(layout.caretOffsetAtLineEnd(0)).isEqualTo(0)
    }

    // ==================== 전제 동치 오라클 — 두 번째 비균등 분할 ([1,4]) ====================

    @Test
    fun `1-4 split satisfies endCharOffset-equals-cumulative-segment-chars premise`() {
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "ABCDE")
        val layout = segmentedLineLayout(paragraph, List(2) { 50_000L }, charSplits = listOf(1, 4))

        for (lineIndex in layout.lines.indices) {
            assertThat(layout.lines[lineIndex].endCharOffset)
                .isEqualTo(layout.cumulativeSegmentChars(lineIndex))
        }
    }

    // ==================== T55 — ParagraphLineLayout.maxLineWidth (D18=B 게이트 x 성분 원천) ====================

    private fun lineOfWidth(width: Long): LineInfo = LineInfo(
        lineIndex = 0,
        segments = emptyList(),
        lineHeight = 50_000L,
        baselineOffset = 0L,
        width = width,
        endCharOffset = 0
    )

    @Test
    fun `maxLineWidth returns the maximum width among three lines`() {
        val layout = ParagraphLineLayout(
            paragraphId = "p1",
            lines = listOf(lineOfWidth(1_000L), lineOfWidth(5_000L), lineOfWidth(2_000L)),
            totalHeight = 150_000L
        )

        assertThat(layout.maxLineWidth).isEqualTo(5_000L)
    }

    @Test
    fun `maxLineWidth returns 0 when lines is empty`() {
        val layout = ParagraphLineLayout(paragraphId = "p1", lines = emptyList(), totalHeight = 0L)

        assertThat(layout.maxLineWidth).isEqualTo(0L)
    }
}
