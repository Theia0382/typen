package com.starpiece.docunote.domain.layout.engine

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFormat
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
 * | ParagraphFormat 인스턴스 그대로 복제  | [ParagraphRangeSplitter.extractCharRangeWithParagraphSplit] |
 *
 * # 본 영역 외
 *
 * - promote 본문 통합은 본 테스트 밖 (`PromotionAndQueryIntegrationTest`)
 * - I-FP3 invariant 검증은 본 테스트 밖
 * - Run 분할 산식 자체(RunId 보존 · zero-length Run 귀속 · 서로게이트 쌍 보정)는 공용 함수의
 *   `RunSplitTest`(domain/document) 가 맡는다
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0 — 측정 · 줄바꿈 없이 순수 객체 [ParagraphRangeSplitter] 만 호출한다.
 */
class ParagraphRangeSplitterTest {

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
    // Case B — 경계가 서로게이트 쌍 한가운데일 때
    //
    // "a😀b" 는 코드 유닛 a · \uD83D · \uDE00 · b 네 개다. 문단 범위 추출은 Run 을 가를 때 쌍을
    // 보존하는 경계 정책으로 공용 Run 분할을 부른다 — 쌍 한가운데 경계는 쌍 앞으로 당겨진다.
    // ============================================================

    @Test
    fun `Case B start and end side splits keep a surrogate pair whole`() {
        val paragraphs = listOf(
            paragraphWith(listOf(runWith("a😀b"))),
            paragraphWith(listOf(runWith("c😀d")))
        )
        // start · end 모두 쌍 한가운데(offset 2)
        val flowRange = FlowRange(
            startParaIndex = 0, startCharInPara = 2,
            endParaIndex = 1, endCharInPara = 2
        )

        val (extractedParagraphs, paragraphsForUpdatedPermanent, _) =
            ParagraphRangeSplitter.extractCharRangeWithParagraphSplit(paragraphs, flowRange)

        assertThat(extractedParagraphs.map { p -> p.runs.joinToString("") { it.text } })
            .containsExactly("😀b", "c").inOrder()
        assertThat(paragraphsForUpdatedPermanent.map { p -> p.runs.joinToString("") { it.text } })
            .containsExactly("a", "😀d").inOrder()
    }

    @Test
    fun `Case B single paragraph 3-way split keeps a surrogate pair whole at either cut`() {
        // 첫 분할(offset 2)이 쌍 한가운데 — 두 번째 분할(가운데 길이 2)은 당겨진 우측의 쌍 뒤 경계다.
        val firstCutInside = listOf(paragraphWith(listOf(runWith("a😀bc"))))
        val (firstExtracted, firstRest, _) = ParagraphRangeSplitter.extractCharRangeWithParagraphSplit(
            firstCutInside,
            FlowRange(startParaIndex = 0, startCharInPara = 2, endParaIndex = 0, endCharInPara = 4)
        )
        assertThat(firstExtracted.map { p -> p.runs.joinToString("") { it.text } })
            .containsExactly("😀")
        assertThat(firstRest.map { p -> p.runs.joinToString("") { it.text } })
            .containsExactly("a", "bc").inOrder()

        // 첫 분할(offset 1)은 쌍 밖 — 두 번째 분할(가운데 길이 2)이 쌍 한가운데다.
        val secondCutInside = listOf(paragraphWith(listOf(runWith("ab😀c"))))
        val (secondExtracted, secondRest, _) = ParagraphRangeSplitter.extractCharRangeWithParagraphSplit(
            secondCutInside,
            FlowRange(startParaIndex = 0, startCharInPara = 1, endParaIndex = 0, endCharInPara = 3)
        )
        assertThat(secondExtracted.map { p -> p.runs.joinToString("") { it.text } })
            .containsExactly("b")
        assertThat(secondRest.map { p -> p.runs.joinToString("") { it.text } })
            .containsExactly("a", "😀c").inOrder()
    }

    // ============================================================
    // Case B — paragraph split (end side only)
    // ============================================================

    @Test
    fun `Case B end side split issues new ParagraphId for end paragraph only`() {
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
    // ParagraphSplitInfo.empty()
    // ============================================================

    @Test
    fun `ParagraphSplitInfo empty has empty fields`() {
        val empty = ParagraphSplitInfo.empty()
        assertThat(empty.originalParagraphIds).isEmpty()
        assertThat(empty.splitMappings).isEmpty()
    }
}
