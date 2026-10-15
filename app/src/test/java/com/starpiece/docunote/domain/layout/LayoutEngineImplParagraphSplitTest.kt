package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.engine.ParagraphRangeSplitter
import com.starpiece.docunote.domain.layout.engine.ParagraphSplitInfo
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import org.junit.Test

/**
 * [ParagraphRangeSplitter] — paragraph split helper 단위 테스트.
 *
 * # 검증 매트릭스
 *
 * | 항목 | 검증 helper |
 * |------|-------------|
 * | Case A 경계 정렬 (split 0) | [ParagraphRangeSplitter.extractCharRangeWithParagraphSplit] |
 * | Case B 다중 paragraph + start side split | [ParagraphRangeSplitter.extractCharRangeWithParagraphSplit] |
 * | Case B 다중 paragraph + end side split | [ParagraphRangeSplitter.extractCharRangeWithParagraphSplit] |
 * | Case B 다중 paragraph + start/end side 동시 split | [ParagraphRangeSplitter.extractCharRangeWithParagraphSplit] |
 * | Case B 단일 paragraph 안 분할 (3-way) | [ParagraphRangeSplitter.extractCharRangeWithParagraphSplit] |
 * | Run 가로지름 시 새 RunId 발급 (D2) | [ParagraphRangeSplitter.splitRunsAtCharOffset] |
 * | Run 경계 정렬 시 RunId 보존  | [ParagraphRangeSplitter.splitRunsAtCharOffset] |
 * | charOffset == 0 (좌측 빈 list — 길이 > 0 인 Run 한정) | [ParagraphRangeSplitter.splitRunsAtCharOffset] |
 * | charOffset == totalTextLength (우측 빈 list — zero-length Run 포함 항상 성립) | [ParagraphRangeSplitter.splitRunsAtCharOffset] |
 * | 선두 zero-length Run + charOffset == 0 (좌측 귀속) | [ParagraphRangeSplitter.splitRunsAtCharOffset] |
 * | 말미 zero-length Run + charOffset == totalTextLength (좌측 귀속) | [ParagraphRangeSplitter.splitRunsAtCharOffset] |
 * | ParagraphFormat 인스턴스 그대로 복제  | [ParagraphRangeSplitter.extractCharRangeWithParagraphSplit] |
 * | surrogate pair 안전 후퇴  | [ParagraphRangeSplitter.adjustForSurrogatePair] |
 * | surrogate pair 비대상 splitChar 그대로 | [ParagraphRangeSplitter.adjustForSurrogatePair] |
 * | splitChar boundary (0, length) 그대로 | [ParagraphRangeSplitter.adjustForSurrogatePair] |
 *
 * # 본 영역 외
 *
 * - promote 본문 통합은 본 테스트 밖 (`PromotionAndQueryIntegrationTest`)
 * - I-FP3 invariant 검증은 본 테스트 밖
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0 — Mock [ITextMeasurement] / Mock [ILineBreaker] 만 사용.
 */
class LayoutEngineImplParagraphSplitTest {

    private fun newEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(),
        cacheConfig = LayoutCacheConfig.default()
    )

    private fun runWith(
        text: String,
        format: TextFormat = TextFormat()
    ): Run = Run(id = RunId.generate(), text = text, format = format)

    private fun paragraphWith(
        runs: List<Run>,
        format: ParagraphFormat = ParagraphFormat()
    ): Paragraph = Paragraph(
        id = ParagraphId.generate(),
        format = format,
        runs = runs
    )

    // ============================================================
    // Case A — 경계 정렬 (split 0)
    // ============================================================

    @Test
    fun `Case A boundary-aligned flowRange yields paragraph instances unchanged`() {
        val engine = newEngine()
        val paragraphs = listOf(
            paragraphWith(listOf(runWith("Para0"))),
            paragraphWith(listOf(runWith("Para1"))),
            paragraphWith(listOf(runWith("Para2"))),
            paragraphWith(listOf(runWith("Para3")))
        )
        // flowRange : [paragraph 1, paragraph 3) — 경계 정렬 (startCharInPara=0, endCharInPara=0)
        val flowRange = FlowRange(
            startParaIndex = 1, startCharInPara = 0,
            endParaIndex = 3, endCharInPara = 0
        )

        val (extractedParagraphs, paragraphsForUpdatedPermanent, splitInfo) =
            ParagraphRangeSplitter.extractCharRangeWithParagraphSplit(paragraphs, flowRange)

        // extracted = paragraphs[1..3) — 인스턴스 그대로 (RunId / ParagraphId 보존)
        assertThat(extractedParagraphs).hasSize(2)
        assertThat(extractedParagraphs[0]).isSameInstanceAs(paragraphs[1])
        assertThat(extractedParagraphs[1]).isSameInstanceAs(paragraphs[2])

        // forP = paragraphs[0] + paragraphs[3]
        assertThat(paragraphsForUpdatedPermanent).hasSize(2)
        assertThat(paragraphsForUpdatedPermanent[0]).isSameInstanceAs(paragraphs[0])
        assertThat(paragraphsForUpdatedPermanent[1]).isSameInstanceAs(paragraphs[3])

        // split 0 — empty splitInfo
        assertThat(splitInfo.originalParagraphIds).isEmpty()
        assertThat(splitInfo.splitMappings).isEmpty()
    }

    @Test
    fun `Case A flowRange to entire textFlow yields all paragraphs as extracted`() {
        val engine = newEngine()
        val paragraphs = listOf(
            paragraphWith(listOf(runWith("A"))),
            paragraphWith(listOf(runWith("B")))
        )
        // flowRange : [0, paragraphs.size) — TextFlow 전체
        val flowRange = FlowRange(
            startParaIndex = 0, startCharInPara = 0,
            endParaIndex = paragraphs.size, endCharInPara = 0
        )

        val (extractedParagraphs, paragraphsForUpdatedPermanent, splitInfo) =
            ParagraphRangeSplitter.extractCharRangeWithParagraphSplit(paragraphs, flowRange)

        assertThat(extractedParagraphs).hasSize(2)
        assertThat(extractedParagraphs[0]).isSameInstanceAs(paragraphs[0])
        assertThat(extractedParagraphs[1]).isSameInstanceAs(paragraphs[1])
        assertThat(paragraphsForUpdatedPermanent).isEmpty()
        assertThat(splitInfo.originalParagraphIds).isEmpty()
    }

    // ============================================================
    // Case B — paragraph split (start side only)
    // ============================================================

    @Test
    fun `Case B start side split issues new ParagraphId and preserves format instance`() {
        val engine = newEngine()
        val sharedFormat = ParagraphFormat()
        val startParagraph = paragraphWith(
            runs = listOf(runWith("HelloWorld")),     // textLength = 10
            format = sharedFormat
        )
        val paragraphs = listOf(
            paragraphWith(listOf(runWith("Before"))),
            startParagraph,
            paragraphWith(listOf(runWith("After")))
        )
        // start side split at char 5 of paragraph 1, end at paragraph boundary
        val flowRange = FlowRange(
            startParaIndex = 1, startCharInPara = 5,
            endParaIndex = 3, endCharInPara = 0
        )

        val (extractedParagraphs, paragraphsForUpdatedPermanent, splitInfo) =
            ParagraphRangeSplitter.extractCharRangeWithParagraphSplit(paragraphs, flowRange)

        // extracted: startSide right (chars 5..10 of original) + paragraphs[2]
        assertThat(extractedParagraphs).hasSize(2)
        // 첫 paragraph 의 ParagraphId 는 새로 발급 (split)
        assertThat(extractedParagraphs[0].id).isNotEqualTo(startParagraph.id)
        // text = "World" (chars 5..10)
        assertThat(extractedParagraphs[0].runs.sumOf { it.text.length }).isEqualTo(5)
        assertThat(extractedParagraphs[0].runs.joinToString("") { it.text }).isEqualTo("World")
        // ParagraphFormat instance 보존
        assertThat(extractedParagraphs[0].format).isSameInstanceAs(sharedFormat)
        // 두 번째 paragraph 는 instance 그대로
        assertThat(extractedParagraphs[1]).isSameInstanceAs(paragraphs[2])

        // forP: paragraphs[0] + startSide left (chars 0..5 of original) — paragraphs[2] 는 extracted 로 갔음
        assertThat(paragraphsForUpdatedPermanent).hasSize(2)
        assertThat(paragraphsForUpdatedPermanent[0]).isSameInstanceAs(paragraphs[0])
        assertThat(paragraphsForUpdatedPermanent[1].id).isNotEqualTo(startParagraph.id)
        assertThat(paragraphsForUpdatedPermanent[1].runs.joinToString("") { it.text })
            .isEqualTo("Hello")
        assertThat(paragraphsForUpdatedPermanent[1].format).isSameInstanceAs(sharedFormat)

        // splitInfo 검증
        assertThat(splitInfo.originalParagraphIds).containsExactly(startParagraph.id)
        assertThat(splitInfo.splitMappings).hasSize(1)
        val mapped = splitInfo.splitMappings[startParagraph.id]
        assertThat(mapped).isNotNull()
        assertThat(mapped!!).hasSize(2)  // startSideLeft + startSideRight
    }

    // ============================================================
    // Case B — paragraph split (end side only)
    // ============================================================

    @Test
    fun `Case B end side split issues new ParagraphId for end paragraph only`() {
        val engine = newEngine()
        val endParagraph = paragraphWith(listOf(runWith("LongTextHere")))   // textLength = 12
        val paragraphs = listOf(
            paragraphWith(listOf(runWith("Para0"))),
            paragraphWith(listOf(runWith("Para1"))),
            endParagraph
        )
        // start at paragraph boundary, end side split at char 8 of paragraph 2
        val flowRange = FlowRange(
            startParaIndex = 1, startCharInPara = 0,
            endParaIndex = 2, endCharInPara = 8
        )

        val (extractedParagraphs, paragraphsForUpdatedPermanent, splitInfo) =
            ParagraphRangeSplitter.extractCharRangeWithParagraphSplit(paragraphs, flowRange)

        // extracted: paragraphs[1] (그대로) + endSide left (chars 0..8 of original)
        assertThat(extractedParagraphs).hasSize(2)
        assertThat(extractedParagraphs[0]).isSameInstanceAs(paragraphs[1])
        assertThat(extractedParagraphs[1].id).isNotEqualTo(endParagraph.id)
        assertThat(extractedParagraphs[1].runs.joinToString("") { it.text }).isEqualTo("LongText")

        // forP: paragraphs[0] + endSide right (chars 8..12 of original)
        assertThat(paragraphsForUpdatedPermanent).hasSize(2)
        assertThat(paragraphsForUpdatedPermanent[0]).isSameInstanceAs(paragraphs[0])
        assertThat(paragraphsForUpdatedPermanent[1].id).isNotEqualTo(endParagraph.id)
        assertThat(paragraphsForUpdatedPermanent[1].runs.joinToString("") { it.text })
            .isEqualTo("Here")

        assertThat(splitInfo.originalParagraphIds).containsExactly(endParagraph.id)
    }

    // ============================================================
    // Case B — paragraph split (start + end side both)
    // ============================================================

    @Test
    fun `Case B start and end side split issues new ParagraphId for both`() {
        val engine = newEngine()
        val startParagraph = paragraphWith(listOf(runWith("StartParaText")))    // length 13
        val endParagraph = paragraphWith(listOf(runWith("EndParaText")))        // length 11
        val paragraphs = listOf(
            paragraphWith(listOf(runWith("Pre"))),
            startParagraph,
            paragraphWith(listOf(runWith("Mid"))),
            endParagraph,
            paragraphWith(listOf(runWith("Post")))
        )
        // start at char 5 of para 1, end at char 7 of para 3
        val flowRange = FlowRange(
            startParaIndex = 1, startCharInPara = 5,
            endParaIndex = 3, endCharInPara = 7
        )

        val (extractedParagraphs, paragraphsForUpdatedPermanent, splitInfo) =
            ParagraphRangeSplitter.extractCharRangeWithParagraphSplit(paragraphs, flowRange)

        // extracted = [startRight, mid, endLeft]
        assertThat(extractedParagraphs).hasSize(3)
        assertThat(extractedParagraphs[0].runs.joinToString("") { it.text }).isEqualTo("ParaText")
        assertThat(extractedParagraphs[1]).isSameInstanceAs(paragraphs[2])  // mid 그대로
        assertThat(extractedParagraphs[2].runs.joinToString("") { it.text }).isEqualTo("EndPara")

        // forP = [Pre, startLeft, endRight, Post]
        assertThat(paragraphsForUpdatedPermanent).hasSize(4)
        assertThat(paragraphsForUpdatedPermanent[0]).isSameInstanceAs(paragraphs[0])
        assertThat(paragraphsForUpdatedPermanent[1].runs.joinToString("") { it.text })
            .isEqualTo("Start")
        assertThat(paragraphsForUpdatedPermanent[2].runs.joinToString("") { it.text })
            .isEqualTo("Text")
        assertThat(paragraphsForUpdatedPermanent[3]).isSameInstanceAs(paragraphs[4])

        // splitInfo: 두 원본 paragraph 모두 split 됨
        assertThat(splitInfo.originalParagraphIds)
            .containsExactly(startParagraph.id, endParagraph.id).inOrder()
    }

    // ============================================================
    // Case B — single paragraph 3-way split (startParaIndex == endParaIndex)
    // ============================================================

    @Test
    fun `Case B single paragraph 3-way split yields three new ParagraphIds`() {
        val engine = newEngine()
        val originalParagraph = paragraphWith(listOf(runWith("AlphaBetaGamma")))   // 14 chars
        val paragraphs = listOf(
            paragraphWith(listOf(runWith("Pre"))),
            originalParagraph,
            paragraphWith(listOf(runWith("Post")))
        )
        // 동일 paragraph (index 1) 안에서 char 5..9 추출 ("Beta")
        val flowRange = FlowRange(
            startParaIndex = 1, startCharInPara = 5,
            endParaIndex = 1, endCharInPara = 9
        )

        val (extractedParagraphs, paragraphsForUpdatedPermanent, splitInfo) =
            ParagraphRangeSplitter.extractCharRangeWithParagraphSplit(paragraphs, flowRange)

        // extracted = [middle (Beta)]
        assertThat(extractedParagraphs).hasSize(1)
        assertThat(extractedParagraphs[0].runs.joinToString("") { it.text }).isEqualTo("Beta")
        assertThat(extractedParagraphs[0].id).isNotEqualTo(originalParagraph.id)

        // forP = [Pre, left (Alpha), right (Gamma), Post]
        assertThat(paragraphsForUpdatedPermanent).hasSize(4)
        assertThat(paragraphsForUpdatedPermanent[0]).isSameInstanceAs(paragraphs[0])
        assertThat(paragraphsForUpdatedPermanent[1].runs.joinToString("") { it.text })
            .isEqualTo("Alpha")
        assertThat(paragraphsForUpdatedPermanent[2].runs.joinToString("") { it.text })
            .isEqualTo("Gamma")
        assertThat(paragraphsForUpdatedPermanent[3]).isSameInstanceAs(paragraphs[2])

        // 3 새 ParagraphId 발급 — 모두 서로 다름 + originalParagraph 와 다름
        val leftId = paragraphsForUpdatedPermanent[1].id
        val middleId = extractedParagraphs[0].id
        val rightId = paragraphsForUpdatedPermanent[2].id
        assertThat(leftId).isNotEqualTo(middleId)
        assertThat(middleId).isNotEqualTo(rightId)
        assertThat(leftId).isNotEqualTo(rightId)
        assertThat(setOf(leftId, middleId, rightId)).doesNotContain(originalParagraph.id)

        // splitInfo: 1 원본 → 3 신규
        assertThat(splitInfo.originalParagraphIds).containsExactly(originalParagraph.id)
        val mapped = splitInfo.splitMappings[originalParagraph.id]
        assertThat(mapped).hasSize(3)
    }

    // ============================================================
    // splitRunsAtCharOffset — Run 가로지름 시 새 RunId 발급 (D2)
    // ============================================================

    @Test
    fun `splitRunsAtCharOffset issues new RunId when split crosses Run`() {
        val engine = newEngine()
        val firstRun = runWith("Hello")        // length 5
        val secondRun = runWith("World")       // length 5
        val runs = listOf(firstRun, secondRun)
        // charOffset = 7 → Hello + Wo / rld
        val (leftRuns, rightRuns) = ParagraphRangeSplitter.splitRunsAtCharOffset(runs, 7)

        assertThat(leftRuns).hasSize(2)
        // 첫 Run 은 완전히 좌측 — RunId 보존
        assertThat(leftRuns[0]).isSameInstanceAs(firstRun)
        // 두 번째 Run 의 좌측 split — 새 RunId 발급
        assertThat(leftRuns[1].id).isNotEqualTo(secondRun.id)
        assertThat(leftRuns[1].text).isEqualTo("Wo")

        assertThat(rightRuns).hasSize(1)
        // 두 번째 Run 의 우측 split — 새 RunId 발급
        assertThat(rightRuns[0].id).isNotEqualTo(secondRun.id)
        assertThat(rightRuns[0].text).isEqualTo("rld")

        // 좌 / 우 split 의 RunId 는 서로 다름
        assertThat(leftRuns[1].id).isNotEqualTo(rightRuns[0].id)
    }

    // ============================================================
    // splitRunsAtCharOffset —  — Run 경계 정렬 시 RunId 보존
    // ============================================================

    @Test
    fun `splitRunsAtCharOffset preserves RunId when charOffset aligns with Run boundary`() {
        val engine = newEngine()
        val firstRun = runWith("Hello")        // length 5
        val secondRun = runWith("World")       // length 5
        val runs = listOf(firstRun, secondRun)
        // charOffset = 5 → 첫 Run 끝 + 두 번째 Run 시작 (정확히 boundary)
        val (leftRuns, rightRuns) = ParagraphRangeSplitter.splitRunsAtCharOffset(runs, 5)

        assertThat(leftRuns).hasSize(1)
        assertThat(leftRuns[0]).isSameInstanceAs(firstRun)         // RunId 보존

        assertThat(rightRuns).hasSize(1)
        assertThat(rightRuns[0]).isSameInstanceAs(secondRun)       // RunId 보존
    }

    @Test
    fun `splitRunsAtCharOffset with charOffset 0 yields empty left and full right`() {
        val engine = newEngine()
        val firstRun = runWith("Hello")
        val secondRun = runWith("World")
        val runs = listOf(firstRun, secondRun)
        val (leftRuns, rightRuns) = ParagraphRangeSplitter.splitRunsAtCharOffset(runs, 0)

        assertThat(leftRuns).isEmpty()
        assertThat(rightRuns).hasSize(2)
        assertThat(rightRuns[0]).isSameInstanceAs(firstRun)        // RunId 보존
        assertThat(rightRuns[1]).isSameInstanceAs(secondRun)       // RunId 보존
    }

    @Test
    fun `splitRunsAtCharOffset with charOffset equal to total length yields full left and empty right`() {
        val engine = newEngine()
        val firstRun = runWith("Hello")
        val secondRun = runWith("World")
        val runs = listOf(firstRun, secondRun)
        val (leftRuns, rightRuns) = ParagraphRangeSplitter.splitRunsAtCharOffset(runs, 10)   // totalLength

        assertThat(leftRuns).hasSize(2)
        assertThat(leftRuns[0]).isSameInstanceAs(firstRun)
        assertThat(leftRuns[1]).isSameInstanceAs(secondRun)
        assertThat(rightRuns).isEmpty()
    }

    // ============================================================
    // splitRunsAtCharOffset — zero-length Run 귀속 pinning (D3)
    //
    // 선두 / 말미 zero-length Run 이 첫 arm `runEnd <= charOffset` 로 좌측에 귀속됨을
    // 값으로 고정한다 — KDoc 의 "charOffset == 0 → 좌측 빈 list" 서술이 zero-length Run
    // 앞에서는 성립하지 않는다는 사실(kt:1513 인근)의 회귀 가드.
    // ============================================================

    @Test
    fun `splitRunsAtCharOffset assigns leading zero-length Run to left at charOffset 0`() {
        val engine = newEngine()
        val emptyRun = runWith("")
        val helloRun = runWith("Hello")
        val runs = listOf(emptyRun, helloRun)
        val (leftRuns, rightRuns) = ParagraphRangeSplitter.splitRunsAtCharOffset(runs, 0)

        assertThat(leftRuns).hasSize(1)
        assertThat(leftRuns[0]).isSameInstanceAs(emptyRun)
        assertThat(rightRuns).hasSize(1)
        assertThat(rightRuns[0]).isSameInstanceAs(helloRun)
    }

    @Test
    fun `splitRunsAtCharOffset assigns trailing zero-length Run to left at charOffset equal to total length`() {
        val engine = newEngine()
        val helloRun = runWith("Hello")
        val emptyRun = runWith("")
        val runs = listOf(helloRun, emptyRun)
        val (leftRuns, rightRuns) = ParagraphRangeSplitter.splitRunsAtCharOffset(runs, 5)

        assertThat(leftRuns).hasSize(2)
        assertThat(leftRuns[0]).isSameInstanceAs(helloRun)
        assertThat(leftRuns[1]).isSameInstanceAs(emptyRun)
        assertThat(rightRuns).isEmpty()
    }

    @Test
    fun `splitRunsAtCharOffset preserves Run format on split`() {
        val engine = newEngine()
        val customFormat = TextFormat(bold = true)
        val originalRun = Run(id = RunId.generate(), text = "Hello", format = customFormat)
        val (leftRuns, rightRuns) = ParagraphRangeSplitter.splitRunsAtCharOffset(listOf(originalRun), 3)

        assertThat(leftRuns).hasSize(1)
        assertThat(rightRuns).hasSize(1)
        // format instance 보존 (immutable share)
        assertThat(leftRuns[0].format).isSameInstanceAs(customFormat)
        assertThat(rightRuns[0].format).isSameInstanceAs(customFormat)
    }

    // ============================================================
    // adjustForSurrogatePair
    // ============================================================

    @Test
    fun `adjustForSurrogatePair recedes when split lands inside surrogate pair`() {
        val engine = newEngine()
        // U+1F600 (GRINNING FACE) = high surrogate U+D83D + low surrogate U+DE00
        // text = "A😀B" — surrogate pair at index 1..2 (high) + 2..3 (low)
        // splitChar = 2 → 사이가 surrogate pair 한 가운데 → splitChar - 1 = 1 후퇴
        val text = "A😀B"
        assertThat(text.length).isEqualTo(4)        // A + high + low + B
        val adjusted = ParagraphRangeSplitter.adjustForSurrogatePair(text, 2)
        assertThat(adjusted).isEqualTo(1)
    }

    @Test
    fun `adjustForSurrogatePair returns splitChar unchanged for non-surrogate boundary`() {
        val engine = newEngine()
        val text = "Hello"
        assertThat(ParagraphRangeSplitter.adjustForSurrogatePair(text, 3)).isEqualTo(3)
    }

    @Test
    fun `adjustForSurrogatePair returns splitChar unchanged at boundaries`() {
        val engine = newEngine()
        val text = "A😀B"
        // splitChar = 0 → boundary, 그대로
        assertThat(ParagraphRangeSplitter.adjustForSurrogatePair(text, 0)).isEqualTo(0)
        // splitChar = text.length (4) → boundary, 그대로
        assertThat(ParagraphRangeSplitter.adjustForSurrogatePair(text, 4)).isEqualTo(4)
    }

    @Test
    fun `adjustForSurrogatePair returns splitChar unchanged when only adjacent char is surrogate`() {
        val engine = newEngine()
        // text 의 앞 char 가 high surrogate 인데 다음 char 가 low surrogate 가 아닌 경우 (orphan high)
        // 본 helper 의 검사는 (text[splitChar-1].isHighSurrogate && text[splitChar].isLowSurrogate)
        // 둘 다 만족해야 후퇴 — 하나만 만족하면 그대로.
        // 실제로 valid String 에서는 발생 안 함. 단, helper 동작 사양 자체를 검증.
        val text = "A\uD83DB"        // high surrogate + 일반 char
        assertThat(ParagraphRangeSplitter.adjustForSurrogatePair(text, 2)).isEqualTo(2)
    }

    // ============================================================
    // ParagraphSplitInfo.empty()
    // ============================================================

    @Test
    fun `ParagraphSplitInfo empty has empty fields`() {
        val empty = ParagraphSplitInfo.empty()
        assertThat(empty.originalParagraphIds).isEmpty()
        assertThat(empty.splitMappings).isEmpty()
    }
}
