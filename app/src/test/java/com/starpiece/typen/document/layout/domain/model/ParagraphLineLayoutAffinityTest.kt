package com.starpiece.typen.document.layout.domain.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.CursorAffinity
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.segmentedLineLayout
import org.junit.Test

/**
 * [ParagraphLineLayout.upstreamLineIndexOrNull] / [ParagraphLineLayout.resolveLineIndex] /
 * [ParagraphLineLayout.affinityForLine] / [ParagraphLineLayout.lineEndCaretOffset] 순수 단위
 * 가드 — wrap 경계 [CursorAffinity] 정규화·사상·압축·상한 SSoT.
 *
 * 오라클은 픽스처 char 분할에서 수기로 유도한 리터럴이다. `4/4/3` = "ABCDEFGHIJK" 11자를
 * 4·4·3 문자로 나눈 줄 3개(endCharOffset 4/8/11) — [findLineIndexForOffset] 은 이 offset 들을
 * 항상 다음 줄로 사상하므로(Downstream 원시), [upstreamLineIndexOrNull] 이 그 앞 줄을 답해야
 * [CursorAffinity.Upstream] 이 뜻을 가진다.
 */
class ParagraphLineLayoutAffinityTest {

    // ==================== 4/4/3 분할 (11자 "ABCDEFGHIJK") ====================

    @Test
    fun `upstreamLineIndexOrNull returns the previous non-terminal line at each line-end boundary`() {
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "ABCDEFGHIJK")
        val layout = segmentedLineLayout(paragraph, List(3) { 50_000L }, charSplits = listOf(4, 4, 3))

        assertThat(layout.upstreamLineIndexOrNull(4)).isEqualTo(0)
        assertThat(layout.upstreamLineIndexOrNull(8)).isEqualTo(1)
    }

    @Test
    fun `upstreamLineIndexOrNull returns null at the terminal offset`() {
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "ABCDEFGHIJK")
        val layout = segmentedLineLayout(paragraph, List(3) { 50_000L }, charSplits = listOf(4, 4, 3))

        assertThat(layout.upstreamLineIndexOrNull(11)).isNull()
    }

    @Test
    fun `upstreamLineIndexOrNull returns null for an offset inside a line`() {
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "ABCDEFGHIJK")
        val layout = segmentedLineLayout(paragraph, List(3) { 50_000L }, charSplits = listOf(4, 4, 3))

        assertThat(layout.upstreamLineIndexOrNull(5)).isNull()
    }

    @Test
    fun `upstreamLineIndexOrNull returns null at the paragraph's first offset`() {
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "ABCDEFGHIJK")
        val layout = segmentedLineLayout(paragraph, List(3) { 50_000L }, charSplits = listOf(4, 4, 3))

        assertThat(layout.upstreamLineIndexOrNull(0)).isNull()
    }

    @Test
    fun `findLineIndexForOffset is unchanged for the same fixture (adjacent safety leg)`() {
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "ABCDEFGHIJK")
        val layout = segmentedLineLayout(paragraph, List(3) { 50_000L }, charSplits = listOf(4, 4, 3))

        assertThat(layout.findLineIndexForOffset(0)).isEqualTo(0)
        assertThat(layout.findLineIndexForOffset(4)).isEqualTo(1)
        assertThat(layout.findLineIndexForOffset(5)).isEqualTo(1)
        assertThat(layout.findLineIndexForOffset(8)).isEqualTo(2)
        assertThat(layout.findLineIndexForOffset(11)).isEqualTo(2)
    }

    @Test
    fun `resolveLineIndex picks the previous line for Upstream and the mapped line for Downstream`() {
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "ABCDEFGHIJK")
        val layout = segmentedLineLayout(paragraph, List(3) { 50_000L }, charSplits = listOf(4, 4, 3))

        assertThat(layout.resolveLineIndex(4, CursorAffinity.Upstream)).isEqualTo(0)
        assertThat(layout.resolveLineIndex(4, CursorAffinity.Downstream)).isEqualTo(1)
    }

    @Test
    fun `resolveLineIndex falls back to the Downstream mapping for an invalid Upstream request`() {
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "ABCDEFGHIJK")
        val layout = segmentedLineLayout(paragraph, List(3) { 50_000L }, charSplits = listOf(4, 4, 3))

        // offset 5 는 line 1 내부라 upstreamLineIndexOrNull 이 null — Upstream 요청도 line 1 의
        // Downstream 원시 사상으로 접힌다.
        assertThat(layout.resolveLineIndex(5, CursorAffinity.Upstream)).isEqualTo(1)
    }

    @Test
    fun `affinityForLine compresses a line-offset pair back into the matching affinity`() {
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "ABCDEFGHIJK")
        val layout = segmentedLineLayout(paragraph, List(3) { 50_000L }, charSplits = listOf(4, 4, 3))

        assertThat(layout.affinityForLine(0, 4)).isEqualTo(CursorAffinity.Upstream)
        assertThat(layout.affinityForLine(1, 4)).isEqualTo(CursorAffinity.Downstream)
        // line 2 는 말단이라 upstream 정의역 밖 — 말단 압축은 항상 Downstream.
        assertThat(layout.affinityForLine(2, 11)).isEqualTo(CursorAffinity.Downstream)
    }

    @Test
    fun `lineEndCaretOffset returns endCharOffset without a non-terminal clamp`() {
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "ABCDEFGHIJK")
        val layout = segmentedLineLayout(paragraph, List(3) { 50_000L }, charSplits = listOf(4, 4, 3))

        assertThat(layout.lineEndCaretOffset(0)).isEqualTo(4)
        assertThat(layout.lineEndCaretOffset(1)).isEqualTo(8)
        assertThat(layout.lineEndCaretOffset(2)).isEqualTo(11)
    }

    // ==================== [4,0,3] 분할 — 비말단 0자 줄 건너뛰기 (7자 "ABCDEFG") ====================

    @Test
    fun `upstreamLineIndexOrNull skips a non-terminal empty line`() {
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "ABCDEFG")
        val layout = segmentedLineLayout(paragraph, List(3) { 50_000L }, charSplits = listOf(4, 0, 3))

        // line 1 은 0자 줄(endCharOffset == lineStart == 4) — offset 4 의 upstream 은 line 1 이
        // 아니라 그 앞 line 0.
        assertThat(layout.upstreamLineIndexOrNull(4)).isEqualTo(0)
    }

    // ==================== [0,4] 분할 — 문단 첫 offset 은 upstream 정의역 밖 (4자 "ABCD") ====================

    @Test
    fun `upstreamLineIndexOrNull returns null when the only preceding line is empty`() {
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "ABCD")
        val layout = segmentedLineLayout(paragraph, List(2) { 50_000L }, charSplits = listOf(0, 4))

        // line 0 은 0자 줄이라 거슬러 올라갈 곳이 없다 — offset 0 은 문단의 첫 offset이므로
        // upstream 정의역 밖.
        assertThat(layout.upstreamLineIndexOrNull(0)).isNull()
    }

    // ==================== [1,4] 분할 — 1자 비말단 줄도 upstream 경계로 인정 (5자 "ABCDE") ====================

    @Test
    fun `upstreamLineIndexOrNull recognizes a 1-char non-terminal line as an upstream boundary`() {
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "ABCDE")
        val layout = segmentedLineLayout(paragraph, List(2) { 50_000L }, charSplits = listOf(1, 4))

        assertThat(layout.upstreamLineIndexOrNull(1)).isEqualTo(0)
    }
}
