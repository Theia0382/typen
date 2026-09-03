package com.starpiece.docunote.presentation.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.createMockTextMeasurement
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.fixtures.cumulativeSegmentChars
import org.junit.Test

/**
 * `ParagraphLineLayout.caretOffsetAtLineEnd`/`lineStartCharOffset` 성립 전제
 * (`endCharOffset == Σ segment 문자수`) 가 실 [AndroidLineBreaker] 산출에서 성립함을 검증한다.
 *
 * [com.starpiece.docunote.domain.layout.model.ParagraphLineLayoutLineBoundsTest] 의 전제
 * 동치 오라클은 `segmentedLineLayout`(테스트 픽스처, `endCharOffset` 을 요청값 그대로 세팅)을
 * 소비해 그 동치가 픽스처 구성상 항진이다 — 실 줄바꿈 구현이 같은 동치를 실제로 지키는지는
 * 별도로 증명해야 한다. 본 클래스가 그 증명을 `createMockTextMeasurement()`(글자당 100,000
 * EMU) 로 조립한 실 [AndroidLineBreaker] 로 담당한다.
 *
 * 두 케이스 모두 `contentWidthEmu = 400,000` → 줄당 4자(400,000 / 100,000)로 11자 문단이
 * 4/4/3 으로 갈린다. 판별력은 손으로 유도한 독립 리터럴(`lines.size == 3` ·
 * `[4, 8, 11]`)에만 있다 — 동치 단언 축(`endCharOffset == Σ segment 문자수`) 자체는
 * [AndroidLineBreaker] 의 `finishLine` 누적 산식과 형태가 같아 그것만으로는 항진에 가깝다.
 *
 * 세 번째 케이스(`firstLineIndent >= contentWidth`)는 다른 축을 겨눈다 — [AndroidLineBreaker]
 * 는 `firstLineIndent` 를 clamp 하지 않아, indent 가 폭을 다 먹으면 line 0 이 `segments` 빈
 * 채로 완결되는 비말단 0자 줄이 실제로 산출됨을 봉인한다.
 *
 * @see com.starpiece.docunote.domain.layout.model.ParagraphLineLayoutLineBoundsTest
 * @see com.starpiece.docunote.domain.layout.model.ParagraphLineLayout.caretOffsetAtLineEnd
 */
class AndroidLineBreakerEndCharOffsetPremiseTest : BaseTest() {

    @Test
    fun `단일 run 11자 문단은 4-4-3 로 갈리고 line 마다 endCharOffset 이 segment 문자수 누적과 같다`() {
        // Given: "ABCDEFGHIJK" 단일 Run, contentWidthEmu = 400,000(줄당 4자).
        val paragraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(Run(id = RunId.generate(), text = "ABCDEFGHIJK", format = TextFormat()))
        )
        val lineBreaker = AndroidLineBreaker(createMockTextMeasurement())

        // When
        val layout = lineBreaker.calculateLineLayout(paragraph, contentWidthEmu = 400_000L)

        // Then: 손으로 유도한 4/4/3 분할 — 독립 리터럴.
        assertThat(layout.lines).hasSize(3)
        assertThat(layout.lines.map { it.endCharOffset }).containsExactly(4, 8, 11).inOrder()

        // 전제: 각 line 의 endCharOffset 이 그 line 까지 segment 문자수 누적과 같다.
        for (lineIndex in layout.lines.indices) {
            assertThat(layout.lines[lineIndex].endCharOffset)
                .isEqualTo(layout.cumulativeSegmentChars(lineIndex))
        }
    }

    @Test
    fun `2개 run 이 line 안에서 갈리는 11자 문단도 같은 4-4-3 분할과 전제를 만족한다`() {
        // Given: "ABCDE" + "FGHIJK" 두 Run(합계 11자), contentWidthEmu = 400,000.
        // line 1(offset 4-8)이 run0 의 마지막 1자("E")와 run1 의 첫 3자("FGH")로 갈려
        // segments.size == 2 인 line 을 만든다.
        val paragraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(
                Run(id = RunId.generate(), text = "ABCDE", format = TextFormat()),
                Run(id = RunId.generate(), text = "FGHIJK", format = TextFormat())
            )
        )
        val lineBreaker = AndroidLineBreaker(createMockTextMeasurement())

        // When
        val layout = lineBreaker.calculateLineLayout(paragraph, contentWidthEmu = 400_000L)

        // Then: run 경계와 무관하게 같은 4/4/3 분할 — 독립 리터럴.
        assertThat(layout.lines).hasSize(3)
        assertThat(layout.lines.map { it.endCharOffset }).containsExactly(4, 8, 11).inOrder()

        // run 경계가 line 안에 떨어져 다중 segment 를 낳는 형상 — 누적 산식이 segment 경계가
        // run 경계와 다를 때도 성립함을 검증.
        assertThat(layout.lines[1].segments).hasSize(2)

        for (lineIndex in layout.lines.indices) {
            assertThat(layout.lines[lineIndex].endCharOffset)
                .isEqualTo(layout.cumulativeSegmentChars(lineIndex))
        }
    }

    /**
     * `firstLineIndentEmu = 400,000` == `contentWidthEmu` 이면 첫 줄에 남는 폭이 0 이 되어,
     * [AndroidLineBreaker.calculateLineLayout] 의 첫 while 진입이 즉시 `finishLine(segments =
     * emptyList())` 를 태운다 — line 0 이 `segments` 빈 채로 완결되는 비말단 0자 줄이다. 이후
     * 줄부터는 `firstLineIndent` 가 미적용(폭 400,000 그대로)이라 11자가 4/4/3 으로 갈려 총 4개
     * line 이 나온다.
     *
     * 기대 리터럴은 실 산식(줄당 4자 = 400,000 / 100,000, `finishLine` 의 누적 `endCharOffset`)을
     * 손으로 추적한 값이다 — line 0 은 `segments` 비고 `endCharOffset == 0`, 이어지는 3개
     * line 이 [4, 8, 11].
     */
    @Test
    fun `firstLineIndent 가 contentWidth 를 다 먹으면 line 0 이 비말단 0자 줄로 완결된다`() {
        // Given: "ABCDEFGHIJK" 단일 Run, firstLineIndent == contentWidthEmu = 400,000.
        val paragraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(firstLineIndent = 400_000L),
            runs = listOf(Run(id = RunId.generate(), text = "ABCDEFGHIJK", format = TextFormat()))
        )
        val lineBreaker = AndroidLineBreaker(createMockTextMeasurement())

        // When
        val layout = lineBreaker.calculateLineLayout(paragraph, contentWidthEmu = 400_000L)

        // Then: line 0 은 비말단 0자 줄, 이어지는 3개 line 이 4/4/3 — 독립 리터럴.
        assertThat(layout.lines).hasSize(4)
        assertThat(layout.lines[0].segments).isEmpty()
        assertThat(layout.lines[0].endCharOffset).isEqualTo(0)
        assertThat(layout.lines.map { it.endCharOffset }).containsExactly(0, 4, 8, 11).inOrder()

        for (lineIndex in layout.lines.indices) {
            assertThat(layout.lines[lineIndex].endCharOffset)
                .isEqualTo(layout.cumulativeSegmentChars(lineIndex))
        }
    }
}
