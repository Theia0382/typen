package com.starpiece.typen.document.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.TextFormat
import org.junit.Test
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.model.RunSplitBoundary

/**
 * [Paragraph.splitRunsAtCharOffset] · [Paragraph.adjustForSurrogatePair] — 편집 엔진의 문단 분할과 격상의 문단 범위 추출이
 * 함께 쓰는 Run 분할 산식의 단위 테스트.
 *
 * # 검증 매트릭스
 *
 * | 항목 | 대상 |
 * |------|------|
 * | Run 가로지름 시 새 RunId 발급 | [Paragraph.splitRunsAtCharOffset] |
 * | Run 경계 정렬 시 RunId 보존 | [Paragraph.splitRunsAtCharOffset] |
 * | charOffset == 0 (좌측 빈 list — 길이 > 0 인 Run 한정) | [Paragraph.splitRunsAtCharOffset] |
 * | charOffset == totalTextLength (우측 빈 list — zero-length Run 포함 항상 성립) | [Paragraph.splitRunsAtCharOffset] |
 * | 선두 · 말미 zero-length Run 의 좌측 귀속 | [Paragraph.splitRunsAtCharOffset] |
 * | 서로게이트 쌍 한가운데 분할 — 두 경계 정책의 차이 | [Paragraph.splitRunsAtCharOffset] + [RunSplitBoundary] |
 * | 서로게이트 쌍 보정 산식 | [Paragraph.adjustForSurrogatePair] |
 */
class RunSplitTest {

    private fun runWith(
        text: String,
        format: TextFormat = TextFormat()
    ): Run = Run(id = RunId.generate(), text = text, format = format)

    // ============================================================
    // splitRunsAtCharOffset — Run 가로지름 시 새 RunId 발급
    // ============================================================

    @Test
    fun `splitRunsAtCharOffset issues new RunId when split crosses Run`() {
        val firstRun = runWith("Hello")        // length 5
        val secondRun = runWith("World")       // length 5
        val runs = listOf(firstRun, secondRun)
        // charOffset = 7 → Hello + Wo / rld
        val (leftRuns, rightRuns) = Paragraph.splitRunsAtCharOffset(runs, 7, RunSplitBoundary.SurrogatePairSafe)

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
    // splitRunsAtCharOffset — Run 경계 정렬 시 RunId 보존
    // ============================================================

    @Test
    fun `splitRunsAtCharOffset preserves RunId when charOffset aligns with Run boundary`() {
        val firstRun = runWith("Hello")        // length 5
        val secondRun = runWith("World")       // length 5
        val runs = listOf(firstRun, secondRun)
        // charOffset = 5 → 첫 Run 끝 + 두 번째 Run 시작 (정확히 boundary)
        val (leftRuns, rightRuns) = Paragraph.splitRunsAtCharOffset(runs, 5, RunSplitBoundary.SurrogatePairSafe)

        assertThat(leftRuns).hasSize(1)
        assertThat(leftRuns[0]).isSameInstanceAs(firstRun)         // RunId 보존

        assertThat(rightRuns).hasSize(1)
        assertThat(rightRuns[0]).isSameInstanceAs(secondRun)       // RunId 보존
    }

    @Test
    fun `splitRunsAtCharOffset with charOffset 0 yields empty left and full right`() {
        val firstRun = runWith("Hello")
        val secondRun = runWith("World")
        val runs = listOf(firstRun, secondRun)
        val (leftRuns, rightRuns) = Paragraph.splitRunsAtCharOffset(runs, 0, RunSplitBoundary.SurrogatePairSafe)

        assertThat(leftRuns).isEmpty()
        assertThat(rightRuns).hasSize(2)
        assertThat(rightRuns[0]).isSameInstanceAs(firstRun)        // RunId 보존
        assertThat(rightRuns[1]).isSameInstanceAs(secondRun)       // RunId 보존
    }

    @Test
    fun `splitRunsAtCharOffset with charOffset equal to total length yields full left and empty right`() {
        val firstRun = runWith("Hello")
        val secondRun = runWith("World")
        val runs = listOf(firstRun, secondRun)
        val (leftRuns, rightRuns) = Paragraph.splitRunsAtCharOffset(runs, 10, RunSplitBoundary.SurrogatePairSafe)   // totalLength

        assertThat(leftRuns).hasSize(2)
        assertThat(leftRuns[0]).isSameInstanceAs(firstRun)
        assertThat(leftRuns[1]).isSameInstanceAs(secondRun)
        assertThat(rightRuns).isEmpty()
    }

    // ============================================================
    // splitRunsAtCharOffset — zero-length Run 귀속 pinning
    //
    // 선두 / 말미 zero-length Run 이 첫 arm `runEnd <= charOffset` 로 좌측에 귀속됨을
    // 값으로 고정한다 — "charOffset == 0 → 좌측 빈 list" 는 zero-length Run 앞에서는
    // 성립하지 않는다는 사실의 회귀 가드.
    // ============================================================

    @Test
    fun `splitRunsAtCharOffset assigns leading zero-length Run to left at charOffset 0`() {
        val emptyRun = runWith("")
        val helloRun = runWith("Hello")
        val runs = listOf(emptyRun, helloRun)
        val (leftRuns, rightRuns) = Paragraph.splitRunsAtCharOffset(runs, 0, RunSplitBoundary.SurrogatePairSafe)

        assertThat(leftRuns).hasSize(1)
        assertThat(leftRuns[0]).isSameInstanceAs(emptyRun)
        assertThat(rightRuns).hasSize(1)
        assertThat(rightRuns[0]).isSameInstanceAs(helloRun)
    }

    @Test
    fun `splitRunsAtCharOffset assigns trailing zero-length Run to left at charOffset equal to total length`() {
        val helloRun = runWith("Hello")
        val emptyRun = runWith("")
        val runs = listOf(helloRun, emptyRun)
        val (leftRuns, rightRuns) = Paragraph.splitRunsAtCharOffset(runs, 5, RunSplitBoundary.SurrogatePairSafe)

        assertThat(leftRuns).hasSize(2)
        assertThat(leftRuns[0]).isSameInstanceAs(helloRun)
        assertThat(leftRuns[1]).isSameInstanceAs(emptyRun)
        assertThat(rightRuns).isEmpty()
    }

    @Test
    fun `splitRunsAtCharOffset preserves Run format on split`() {
        val customFormat = TextFormat(bold = true)
        val originalRun = Run(id = RunId.generate(), text = "Hello", format = customFormat)
        val (leftRuns, rightRuns) = Paragraph.splitRunsAtCharOffset(listOf(originalRun), 3, RunSplitBoundary.SurrogatePairSafe)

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
        // U+1F600 (GRINNING FACE) = high surrogate U+D83D + low surrogate U+DE00
        // text = "A😀B" — surrogate pair at index 1..2 (high) + 2..3 (low)
        // splitChar = 2 → 사이가 surrogate pair 한 가운데 → splitChar - 1 = 1 후퇴
        val text = "A😀B"
        assertThat(text.length).isEqualTo(4)        // A + high + low + B
        val adjusted = Paragraph.adjustForSurrogatePair(text, 2)
        assertThat(adjusted).isEqualTo(1)
    }

    @Test
    fun `adjustForSurrogatePair returns splitChar unchanged for non-surrogate boundary`() {
        val text = "Hello"
        assertThat(Paragraph.adjustForSurrogatePair(text, 3)).isEqualTo(3)
    }

    @Test
    fun `adjustForSurrogatePair returns splitChar unchanged at boundaries`() {
        val text = "A😀B"
        // splitChar = 0 → boundary, 그대로
        assertThat(Paragraph.adjustForSurrogatePair(text, 0)).isEqualTo(0)
        // splitChar = text.length (4) → boundary, 그대로
        assertThat(Paragraph.adjustForSurrogatePair(text, 4)).isEqualTo(4)
    }

    @Test
    fun `adjustForSurrogatePair returns splitChar unchanged when only adjacent char is surrogate`() {
        // text 의 앞 char 가 high surrogate 인데 다음 char 가 low surrogate 가 아닌 경우 (orphan high)
        // 본 helper 의 검사는 (text[splitChar-1].isHighSurrogate && text[splitChar].isLowSurrogate)
        // 둘 다 만족해야 후퇴 — 하나만 만족하면 그대로.
        // 실제로 valid String 에서는 발생 안 함. 단, helper 동작 사양 자체를 검증.
        val text = "A\uD83DB"        // high surrogate + 일반 char
        assertThat(Paragraph.adjustForSurrogatePair(text, 2)).isEqualTo(2)
    }

    // ============================================================
    // 경계 정책 — 서로게이트 쌍 한가운데 분할
    //
    // "a😀b" 는 코드 유닛 a · \uD83D · \uDE00 · b 네 개다. offset 2 는 쌍 한가운데다.
    // 격상의 문단 범위 추출(SurrogatePairSafe)은 쌍을 보존하고, 편집 엔진(CodeUnit)은 받은 offset
    // 그대로 가른다 — 편집 엔진의 문자 단위 연산이 코드 유닛 한 칸 단위이기 때문이다.
    // ============================================================

    @Test
    fun `SurrogatePairSafe keeps a surrogate pair whole when the offset lands inside it`() {
        val run = runWith("a\uD83D\uDE00b")
        val (leftRuns, rightRuns) = Paragraph.splitRunsAtCharOffset(listOf(run), 2, RunSplitBoundary.SurrogatePairSafe)

        assertThat(leftRuns.map { it.text }).containsExactly("a")
        assertThat(rightRuns.map { it.text }).containsExactly("\uD83D\uDE00b")
    }

    @Test
    fun `CodeUnit splits at the exact offset even inside a surrogate pair`() {
        val run = runWith("a\uD83D\uDE00b")
        val (leftRuns, rightRuns) = Paragraph.splitRunsAtCharOffset(listOf(run), 2, RunSplitBoundary.CodeUnit)

        assertThat(leftRuns.map { it.text }).containsExactly("a\uD83D")
        assertThat(rightRuns.map { it.text }).containsExactly("\uDE00b")
    }

    @Test
    fun `both boundaries agree when the offset does not land inside a surrogate pair`() {
        val text = "a\uD83D\uDE00b"
        for (offset in listOf(1, 3)) {
            val safe = Paragraph.splitRunsAtCharOffset(listOf(runWith(text)), offset, RunSplitBoundary.SurrogatePairSafe)
            val codeUnit = Paragraph.splitRunsAtCharOffset(listOf(runWith(text)), offset, RunSplitBoundary.CodeUnit)

            assertThat(safe.first.map { it.text }).isEqualTo(codeUnit.first.map { it.text })
            assertThat(safe.second.map { it.text }).isEqualTo(codeUnit.second.map { it.text })
        }
        val (left1, right1) = Paragraph.splitRunsAtCharOffset(listOf(runWith(text)), 1, RunSplitBoundary.CodeUnit)
        assertThat(left1.map { it.text }).containsExactly("a")
        assertThat(right1.map { it.text }).containsExactly("\uD83D\uDE00b")
        val (left3, right3) = Paragraph.splitRunsAtCharOffset(listOf(runWith(text)), 3, RunSplitBoundary.CodeUnit)
        assertThat(left3.map { it.text }).containsExactly("a\uD83D\uDE00")
        assertThat(right3.map { it.text }).containsExactly("b")
    }
}
