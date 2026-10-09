package com.starpiece.docunote.domain.layout.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.cumulativeSegmentChars
import com.starpiece.docunote.domain.layout.fixtures.segmentedLineLayout
import org.junit.Test

/**
 * [ParagraphLineLayout.lineStartCharOffset] / [ParagraphLineLayout.lineEndCaretOffset] 단위
 * 가드 — 수직 이동 wrap 경계 caret 상한(I-EE8)의 유일한 정의. 상한 자체는 클램프 없이
 * `endCharOffset` 그대로이므로("몇 번째 줄인가" 는 [ParagraphLineLayout.upstreamLineIndexOrNull] /
 * [ParagraphLineLayout.affinityForLine] 의 영역 — [ParagraphLineLayoutAffinityTest] 가 담당),
 * 이 파일은 `lineStartCharOffset`/`lineEndCaretOffset` 두 offset 값 자체의 픽스처별 리터럴만
 * pin 한다.
 *
 * # 전제 동치 오라클 — 픽스처 자기검증
 *
 * 두 메서드는 [LineInfo.endCharOffset] 계열인데, 이들을 인덱싱하는 `lineIndex` 의 공급자
 * [ParagraphLineLayout.findLineIndexForOffset] 은 segment 문자수 누적으로 라인을 고른다 —
 * `lineEndCaretOffset` 이 그 메서드의 쌍대 정의라는 주장은 `endCharOffset` 이 segment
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
    fun `lineEndCaretOffset returns 4-8-11 for 4-4-3 split, unclamped (I-EE8)`() {
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "ABCDEFGHIJK")
        val layout = segmentedLineLayout(paragraph, List(3) { 50_000L }, charSplits = listOf(4, 4, 3))

        // 말단·비말단을 가리지 않는다 — endCharOffset 그대로.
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
    fun `lineEndCaretOffset returns 0 for a single empty line`() {
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "")
        val layout = segmentedLineLayout(paragraph, listOf(50_000L), charSplits = listOf(0))

        assertThat(layout.lineEndCaretOffset(0)).isEqualTo(0)
    }

    // ==================== 1자 비말단 라인 ([1,4] 분할, 5자) ====================

    /**
     * clamp 개념 소멸(ADR-0108) — `lineEndCaretOffset(0)` 은 `endCharOffset(0)`(1) 그대로다. 이
     * 경계가 실제로 upstream 으로 그려질 수 있음의 봉인은 [ParagraphLineLayoutAffinityTest] 의
     * `upstreamLineIndexOrNull(1) == 0` 가 담당한다.
     */
    @Test
    fun `lineEndCaretOffset returns endCharOffset unclamped for a 1-char non-terminal line`() {
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "ABCDE")
        val layout = segmentedLineLayout(paragraph, List(2) { 50_000L }, charSplits = listOf(1, 4))

        assertThat(layout.lineStartCharOffset(0)).isEqualTo(0)
        assertThat(layout.lineEndCaretOffset(0)).isEqualTo(1)
    }

    // ==================== 비말단 0자 라인 ([0,4] 분할, 4자) ====================

    /**
     * clamp 개념 소멸(ADR-0108) — line 0 은 `endCharOffset == lineStart(0) == 0` 인 비말단 0자
     * 줄이라 `lineEndCaretOffset(0)` 도 그대로 0 이다(우연이 아니라 정의 그 자체). 이 0자 줄이
     * upstream 경계가 되지 못함의 봉인은 [ParagraphLineLayoutAffinityTest] 의
     * `upstreamLineIndexOrNull(0) == null` 가 담당한다.
     */
    @Test
    fun `lineEndCaretOffset returns endCharOffset unclamped for a non-terminal empty line`() {
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "ABCD")
        val layout = segmentedLineLayout(paragraph, List(2) { 50_000L }, charSplits = listOf(0, 4))

        assertThat(layout.lineEndCaretOffset(0)).isEqualTo(0)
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
