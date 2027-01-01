package com.starpiece.typen.document.layout.domain.engine

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.document.layout.domain.testing.createMockTextMeasurement
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts

/**
 * `LineBreaker.createEmptyParagraphLayout` 의 carrier 서식 측정 가드 (guard-first).
 *
 * # 검증 영역
 *
 * 빈 문단(runs 없음 또는 모든 Run 텍스트가 빈 문자열)의 줄 높이·baseline 측정이, 첫 Run(carrier)
 * 이 있으면 그 서식을 기준으로, 없으면 [TextFormat.DOCUMENT_DEFAULT] (12pt) 를 기준으로
 * 이뤄지는지를 실 [LineBreaker] + `createMockTextMeasurement()` (format 민감 측정) 로
 * 검증한다.
 *
 * 오라클은 `createMockTextMeasurement()` 의 공표된 측정 법칙(`getTextHeight` =
 * `fontSize * 1.2f * Emu.PER_PT / 2`, `getBaselineOffset` = 그 값의 80%)으로 산출한 독립
 * 리터럴이다 — `LineBreaker` 자체의 산식을 재유도하지 않는다.
 *
 * @see com.starpiece.typen.document.layout.domain.testing.createMockTextMeasurement
 */
class LineBreakerEmptyParagraphFormatTest : BaseTest() {

    @Test
    fun `G18 - carrier 24pt 빈 문단의 calculateLineLayout 은 carrier 서식 기준 EMU 로 측정한다`() {
        // Given: 첫(유일) Run 이 zero-length carrier — 서식은 48 half-points = 24pt.
        val carrierFormat = TextFormat(fontSize = 48)
        val paragraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(Run(id = RunId.generate(), text = "", format = carrierFormat))
        )
        val lineBreaker = LineBreaker(createMockTextMeasurement(), TestFormulaFonts)

        // When
        val layout = lineBreaker.calculateLineLayout(paragraph, contentWidthEmu = Emu(1_000_000L))

        // Then: 24pt(48 half-points) 기준 측정 — 11pt(bare TextFormat()) 기준(167,640 / 134,112)이
        // 아니다.
        assertThat(layout.lines).hasSize(1)
        val line = layout.lines.single()
        assertThat(line.lineHeight.value).isEqualTo(365_760L)
        assertThat(line.baselineOffset.value).isEqualTo(292_608L)
        assertThat(layout.totalHeight.value).isEqualTo(365_760L)
    }

    @Test
    fun `G19 - 무 carrier 빈 문단은 DOCUMENT_DEFAULT 12pt 기준으로 측정한다`() {
        // Given: runs 가 완전히 비어있는 legacy 무 carrier 문단.
        val paragraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = emptyList()
        )
        val lineBreaker = LineBreaker(createMockTextMeasurement(), TestFormulaFonts)

        // When
        val layout = lineBreaker.calculateLineLayout(paragraph, contentWidthEmu = Emu(1_000_000L))

        // Then: DOCUMENT_DEFAULT(24 half-points = 12pt) 기준 측정 — 11pt(bare TextFormat())
        // 기준(167,640 / 134,112)이 아니다.
        assertThat(layout.lines).hasSize(1)
        val line = layout.lines.single()
        assertThat(line.lineHeight.value).isEqualTo(182_880L)
        assertThat(line.baselineOffset.value).isEqualTo(146_304L)
        assertThat(layout.totalHeight.value).isEqualTo(182_880L)
    }
}
