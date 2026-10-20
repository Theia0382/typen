package com.starpiece.docunote.domain.editor.engine

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFormat
import org.junit.Test

/**
 * [ParagraphRunEdits.splitAt] 의 분할 위치 규칙 — 편집 엔진의 문단 분할은 공용 Run 분할을 코드 유닛
 * 경계 정책으로 부른다.
 *
 * 편집 엔진의 문자 단위 연산(커서 좌우 이동 · 한 글자 삭제)이 UTF-16 코드 유닛 한 칸 단위라, 문단
 * 분할도 받은 offset 그대로 가른다 — 서로게이트 쌍 한가운데 offset 이면 쌍이 두 문단으로 갈린다.
 * 쌍을 보존하는 쪽은 격상의 문단 범위 추출이다(`ParagraphRangeSplitterTest`).
 */
class ParagraphRunEditsTest {

    private fun paragraphOf(text: String): Paragraph = Paragraph(
        id = ParagraphId.generate(),
        format = ParagraphFormat(),
        runs = listOf(Run(id = RunId.generate(), text = text, format = TextFormat()))
    )

    @Test
    fun `splitAt cuts at the exact code unit offset even inside a surrogate pair`() {
        // "a😀b" = a · \uD83D · \uDE00 · b — offset 2 는 쌍 한가운데다.
        val paragraph = paragraphOf("a😀b")

        val (left, right) = ParagraphRunEdits.splitAt(paragraph, 2)

        assertThat(left.runs.map { it.text }).containsExactly("a\uD83D")
        assertThat(right.runs.map { it.text }).containsExactly("\uDE00b")
        assertThat(left.id).isEqualTo(paragraph.id)
        assertThat(right.id).isNotEqualTo(paragraph.id)
    }

    @Test
    fun `splitAt outside a surrogate pair keeps the pair on one side`() {
        val paragraph = paragraphOf("a😀b")

        val (left, right) = ParagraphRunEdits.splitAt(paragraph, 3)

        assertThat(left.runs.map { it.text }).containsExactly("a😀")
        assertThat(right.runs.map { it.text }).containsExactly("b")
    }
}
