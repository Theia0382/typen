package com.starpiece.docunote.domain.document

import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * [Paragraph.findRunAtOffset] 확장 함수 단위 테스트.
 *
 * # 검증 매트릭스
 *
 * | 시나리오 | charOffset | 기대 결과 |
 * |---------|-----------|----------|
 * | 빈 runs | 0 | null |
 * | 단일 Run, offset=0 | 0 | 첫 Run |
 * | 단일 Run, offset=중간 | 2 | 첫 Run |
 * | 단일 Run, offset=끝 | 5 (length) | 첫 Run (fallback) |
 * | 다중 Run, offset=첫 Run 내부 | 2 | Run1 |
 * | 다중 Run, offset=Run 경계 | 5 | Run1 (boundary: <= runEnd → 직전 Run) |
 * | 다중 Run, offset=두 번째 Run 내부 | 7 | Run2 |
 * | 다중 Run, offset=마지막 Run 끝 | 12 | 마지막 Run |
 * | offset > paragraphLength | 100 | 마지막 Run (안전 fallback) |
 * | 단독 zero-length Run, offset=0 | 0 | carrier |
 * | 선두 zero-length Run, offset=0 | 0 | carrier |
 *
 * @see ParagraphLookups.kt
 */
class ParagraphLookupsTest {

    // =================================================================================
    // Helper — Paragraph 생성
    // =================================================================================

    private fun createParagraph(vararg runTexts: String): Paragraph {
        return Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = runTexts.map { text ->
                Run(id = RunId.generate(), text = text, format = TextFormat())
            }
        )
    }

    private fun createParagraphWithFormat(vararg runPairs: Pair<String, TextFormat>): Paragraph {
        return Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = runPairs.map { (text, format) ->
                Run(id = RunId.generate(), text = text, format = format)
            }
        )
    }

    // =================================================================================
    // 빈 runs
    // =================================================================================

    @Test
    fun `빈 runs — null 반환`() {
        val paragraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = emptyList()
        )

        assertNull(
            "findRunAtOffset on empty runs must return null",
            paragraph.findRunAtOffset(0)
        )
    }

    @Test
    fun `빈 runs — charOffset 양수 — null 반환`() {
        val paragraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = emptyList()
        )

        assertNull(paragraph.findRunAtOffset(5))
    }

    // =================================================================================
    // 단일 Run
    // =================================================================================

    @Test
    fun `단일 Run — charOffset 0 — 첫 Run 반환`() {
        val paragraph = createParagraph("Hello")
        val result = paragraph.findRunAtOffset(0)

        assertNotNull(result)
        assertEquals("Hello", result!!.text)
    }

    @Test
    fun `단일 Run — charOffset 중간 — 첫 Run 반환`() {
        val paragraph = createParagraph("Hello")
        val result = paragraph.findRunAtOffset(2)

        assertNotNull(result)
        assertEquals("Hello", result!!.text)
    }

    @Test
    fun `단일 Run — charOffset == length (paragraph 끝) — 첫 Run 반환 (boundary)`() {
        val paragraph = createParagraph("Hello") // length = 5
        val result = paragraph.findRunAtOffset(5)

        assertNotNull(result)
        assertEquals("Hello", result!!.text)
    }

    // =================================================================================
    // 다중 Run — offset 이 첫 Run 내부
    // =================================================================================

    @Test
    fun `다중 Run — offset 첫 Run 내부 — 첫 Run 반환`() {
        // Run1: "Hello" (0..4), Run2: " World" (5..10)
        val paragraph = createParagraph("Hello", " World")
        val result = paragraph.findRunAtOffset(2)

        assertNotNull(result)
        assertEquals("Hello", result!!.text)
    }

    // =================================================================================
    // 다중 Run — offset 이 Run 경계 (boundary policy)
    // =================================================================================

    @Test
    fun `다중 Run — offset == Run1 끝 (boundary) — Run1 반환`() {
        // Run1: "Hello" (cumulative 0..5), Run2: " World" (cumulative 5..11)
        // charOffset=5 → Run1 의 runEnd == 5, charOffset <= runEnd → Run1 반환
        val paragraph = createParagraph("Hello", " World")
        val run1 = paragraph.runs[0]

        val result = paragraph.findRunAtOffset(5)

        assertNotNull(result)
        assertSame(
            "charOffset at Run boundary must return the preceding Run (boundary policy)",
            run1,
            result
        )
    }

    // =================================================================================
    // 다중 Run — offset 이 두 번째 Run 내부
    // =================================================================================

    @Test
    fun `다중 Run — offset 두 번째 Run 내부 — 두 번째 Run 반환`() {
        // Run1: "Hello" (0..4), Run2: " World" (5..10)
        // charOffset=7 → Run2 내부
        val paragraph = createParagraph("Hello", " World")
        val run2 = paragraph.runs[1]

        val result = paragraph.findRunAtOffset(7)

        assertNotNull(result)
        assertSame(run2, result)
    }

    // =================================================================================
    // 다중 Run — offset == paragraphLength (마지막 Run 끝)
    // =================================================================================

    @Test
    fun `다중 Run — offset == paragraphLength — 마지막 Run 반환`() {
        // Run1: "Hello" (5), Run2: " World" (6) → total = 11
        val paragraph = createParagraph("Hello", " World")
        val lastRun = paragraph.runs.last()

        val result = paragraph.findRunAtOffset(11)

        assertNotNull(result)
        assertSame(lastRun, result)
    }

    // =================================================================================
    // offset > paragraphLength (안전 fallback)
    // =================================================================================

    @Test
    fun `offset 초과 — 마지막 Run 반환 (안전 fallback)`() {
        val paragraph = createParagraph("Hello") // length = 5
        val result = paragraph.findRunAtOffset(100)

        assertNotNull("Out-of-range offset must return last Run (defensive fallback)", result)
        assertEquals("Hello", result!!.text)
    }

    @Test
    fun `다중 Run — offset 초과 — 마지막 Run 반환 (안전 fallback)`() {
        val paragraph = createParagraph("Hello", " World") // total length = 11
        val lastRun = paragraph.runs.last()

        val result = paragraph.findRunAtOffset(999)

        assertNotNull(result)
        assertSame(
            "Out-of-range offset on multi-run paragraph must return last Run",
            lastRun,
            result
        )
    }

    // =================================================================================
    // 3 Run 시나리오
    // =================================================================================

    @Test
    fun `3 Run — 각 Run 내부 offset 검증`() {
        // Run1: "AB" (0..1), Run2: "CD" (2..3), Run3: "EF" (4..5)
        val paragraph = createParagraph("AB", "CD", "EF")

        // offset 0 → Run1
        assertEquals("AB", paragraph.findRunAtOffset(0)!!.text)

        // offset 1 → Run1
        assertEquals("AB", paragraph.findRunAtOffset(1)!!.text)

        // offset 2 → Run1 (boundary: runEnd of Run1 == 2, charOffset <= 2 → Run1)
        assertEquals("AB", paragraph.findRunAtOffset(2)!!.text)

        // offset 3 → Run2 (runEnd of Run1 == 2 < 3, runEnd of Run2 == 4 >= 3 → Run2)
        assertEquals("CD", paragraph.findRunAtOffset(3)!!.text)

        // offset 4 → Run2 (boundary: runEnd of Run2 == 4, charOffset <= 4 → Run2)
        assertEquals("CD", paragraph.findRunAtOffset(4)!!.text)

        // offset 5 → Run3 (runEnd of Run2 == 4 < 5, runEnd of Run3 == 6 >= 5 → Run3)
        assertEquals("EF", paragraph.findRunAtOffset(5)!!.text)

        // offset 6 → Run3 (paragraphLength)
        assertEquals("EF", paragraph.findRunAtOffset(6)!!.text)
    }

    // =================================================================================
    // format 보존 검증
    // =================================================================================

    @Test
    fun `findRunAtOffset 은 Run 의 format 을 보존하여 반환`() {
        val boldFormat = TextFormat(bold = true)
        val italicFormat = TextFormat(italic = true)

        val paragraph = createParagraphWithFormat(
            "Hello" to boldFormat,
            "World" to italicFormat
        )

        // offset 2 → Run1 (bold)
        val run1 = paragraph.findRunAtOffset(2)
        assertNotNull(run1)
        assertEquals(boldFormat, run1!!.format)

        // offset 7 → Run2 (italic)
        val run2 = paragraph.findRunAtOffset(7)
        assertNotNull(run2)
        assertEquals(italicFormat, run2!!.format)
    }

    // =================================================================================
    // G25 — zero-length Run (carrier) 형상에서 findRunAtOffset(0) 이 carrier 를 반환 (AC1(v) 보조)
    // =================================================================================

    @Test
    fun `G25 - zero-length Run 단독 문단 — findRunAtOffset(0) 이 carrier 를 반환`() {
        val carrierFormat = TextFormat(bold = true, fontSize = 96)
        val paragraph = createParagraphWithFormat("" to carrierFormat)

        val result = paragraph.findRunAtOffset(0)

        assertNotNull(result)
        assertEquals("", result!!.text)
        assertEquals(carrierFormat, result.format)
    }

    @Test
    fun `G25 - 선두 zero-length Run 형상 — findRunAtOffset(0) 이 carrier 를 반환하고 뒤 Run 은 무시한다`() {
        val carrierFormat = TextFormat(bold = true, fontSize = 96)
        val trailingFormat = TextFormat(italic = true, fontSize = 60)
        val paragraph = createParagraphWithFormat("" to carrierFormat, "CD" to trailingFormat)

        val result = paragraph.findRunAtOffset(0)

        assertNotNull(result)
        assertEquals("", result!!.text)
        assertEquals(carrierFormat, result.format)
    }

    // =================================================================================
    // plainText — Run 시퀀스를 이어붙인 문단 전체 텍스트 (T-D2)
    // =================================================================================

    @Test
    fun `plainText — Run 3개 — 순서대로 이어붙인 문자열 반환`() {
        val paragraph = createParagraph("Hello", " ", "World")

        assertEquals("Hello World", paragraph.plainText())
    }

    @Test
    fun `plainText — 빈 run carrier 단독 — 빈 문자열 반환`() {
        val paragraph = createParagraphWithFormat("" to TextFormat(bold = true))

        assertEquals("", paragraph.plainText())
    }

    @Test
    fun `plainText — 빈 문단(runs 없음) — 빈 문자열 반환`() {
        val paragraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = emptyList()
        )

        assertEquals("", paragraph.plainText())
    }

    // =================================================================================
    // T41 — findRunIndexAtOffset 계약(경계 정책의 유일 정의처) 과 findRunAtOffset 등가(ADR-0095, editor Spec §20.6)
    // =================================================================================

    @Test
    fun `T41 - 빈 runs — findRunIndexAtOffset null 반환`() {
        val paragraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = emptyList()
        )

        assertNull(paragraph.findRunIndexAtOffset(0))
        assertNull(paragraph.findRunIndexAtOffset(5))
    }

    @Test
    fun `T41 - charOffset 0 — 첫 Run 의 index 0 반환`() {
        val paragraph = createParagraph("AB", "CD")

        assertEquals(0, paragraph.findRunIndexAtOffset(0))
    }

    @Test
    fun `T41 - Run 경계(2 Run) — 직전 Run 의 index 반환`() {
        // Run0 "AB" (0..2), Run1 "CD" (2..4) — charOffset=2 는 경계.
        val paragraph = createParagraph("AB", "CD")

        assertEquals("boundary must land on the preceding Run's index", 0, paragraph.findRunIndexAtOffset(2))
    }

    @Test
    fun `T41 - Run 경계(3 Run 중간) — 직전 Run 의 index 반환`() {
        // Run0 "AB" (0..2), Run1 "CD" (2..4), Run2 "EF" (4..6) — charOffset=4 는 Run1/Run2 경계.
        val paragraph = createParagraph("AB", "CD", "EF")

        assertEquals("middle boundary must land on the preceding (index 1) Run", 1, paragraph.findRunIndexAtOffset(4))
    }

    @Test
    fun `T41 - charOffset 길이 초과 — 마지막 Run 의 index(lastIndex) 반환`() {
        val paragraph = createParagraph("AB", "CD")

        assertEquals(paragraph.runs.lastIndex, paragraph.findRunIndexAtOffset(999))
    }

    @Test
    fun `T41 - findRunAtOffset 은 모든 offset 에서 findRunIndexAtOffset 이 가리키는 Run 과 같다`() {
        val paragraph = createParagraph("AB", "CD", "EF")

        for (offset in 0..paragraph.plainText().length + 3) {
            val index = paragraph.findRunIndexAtOffset(offset)
            val byIndex = index?.let { paragraph.runs[it] }
            assertSame(
                "findRunAtOffset($offset) must equal runs[findRunIndexAtOffset($offset)]",
                byIndex,
                paragraph.findRunAtOffset(offset)
            )
        }
    }

    @Test
    fun `T41 - 빈 runs — findRunAtOffset 도 null`() {
        val paragraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = emptyList()
        )

        assertEquals(paragraph.findRunIndexAtOffset(0), null)
        assertNull(paragraph.findRunAtOffset(0))
    }
}
