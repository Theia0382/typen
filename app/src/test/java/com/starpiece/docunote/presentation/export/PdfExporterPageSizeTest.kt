package com.starpiece.docunote.presentation.export

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import org.junit.Test

/**
 * [pdfPageSizePt] 순수 함수 단위 가드 (267 T13).
 *
 * 기대값은 [PageSizePreset][com.starpiece.docunote.domain.layout.model.PageSizePreset] 의
 * 실측 EMU (A4 = 7,560,000×10,692,000 / A5 = 5,328,000×7,560,000 /
 * LETTER = 7,772,400×10,058,400) 및 wide A4(10,692,000×7,560,000) / wide LEGAL
 * (12,801,600×7,772,400) / 정사각(7,200,000×7,200,000, 실효 치수 — isWide 파생과 무관하게
 * 원값을 그대로 소비) 을 12,700 (`EMU_PER_PT`) 로 **손으로 나눈 버림 결과**의 **독립
 * 리터럴**이다 — `PdfFormat.emuToPoint` 를 다시 호출해 기대값을 유도하지 않는다
 * (재유도는 replica 오라클이라 구현이 잘못돼도 항상 GREEN 인 false-green 이 된다).
 *
 * A4 세로 10,692,000 / 12,700 = 841.88... → 버림 841 (명목 PDF pt 842 와 1pt 차, Int 버림
 * 나눗셈 때문이다). A5 가로 5,328,000 / 12,700 = 419.53... → 버림 419 (명목 420 과 1pt 차).
 * 이 값들은 기존 `PdfExporterInstrumentedTest.kt:277-278,285-286` 이 이미 봉인한 리터럴과
 * 일치한다. wide A4 폭 10,692,000 / 12,700 = 841.88... → 841, 높이 7,560,000 / 12,700 =
 * 595.27... → 595 (전치 관계로 위 A4 세로 리터럴을 교차 확인). wide LEGAL 폭 12,801,600 /
 * 12,700 = 1008.0(정확) → 1008, 높이 7,772,400 / 12,700 = 612.0(정확) → 612. 정사각 7,200,000
 * / 12,700 = 566.92... → 566(양축 동일).
 */
class PdfExporterPageSizeTest {

    @Test
    fun a4PermanentPageYields595By841Points() {
        val page = permanentPageWithSize(widthEmu = 7_560_000L, heightEmu = 10_692_000L)

        val (widthPt, heightPt) = pdfPageSizePt(page)

        assertThat(widthPt).isEqualTo(595)
        assertThat(heightPt).isEqualTo(841)
    }

    @Test
    fun a5PermanentPageYields419By595Points() {
        val page = permanentPageWithSize(widthEmu = 5_328_000L, heightEmu = 7_560_000L)

        val (widthPt, heightPt) = pdfPageSizePt(page)

        assertThat(widthPt).isEqualTo(419)
        assertThat(heightPt).isEqualTo(595)
    }

    @Test
    fun letterPermanentPageYields612By792Points() {
        val page = permanentPageWithSize(widthEmu = 7_772_400L, heightEmu = 10_058_400L)

        val (widthPt, heightPt) = pdfPageSizePt(page)

        assertThat(widthPt).isEqualTo(612)
        assertThat(heightPt).isEqualTo(792)
    }

    /**
     * 가로(wide) 페이지 — `pageSize` 는 [PageSettings] 가 저장하는 실효 치수이므로
     * `widthEmu > heightEmu` 로 이미 전치돼 있다. 별도 swap 없이 그 원값을 그대로 12,700 으로
     * 나눈 버림 결과가 기대값이다(T20 — 손 산출: A4 wide 10,692,000/12,700 = 841.88...→841,
     * 7,560,000/12,700 = 595.27...→595 / LEGAL wide 12,801,600/12,700 = 1008.0(정확),
     * 7,772,400/12,700 = 612.0(정확)).
     */
    @Test
    fun wideA4PermanentPageYields841By595Points() {
        val page = permanentPageWithSize(widthEmu = 10_692_000L, heightEmu = 7_560_000L)

        val (widthPt, heightPt) = pdfPageSizePt(page)

        assertThat(widthPt).isEqualTo(841)
        assertThat(heightPt).isEqualTo(595)
    }

    @Test
    fun wideLegalPermanentPageYields1008By612Points() {
        val page = permanentPageWithSize(widthEmu = 12_801_600L, heightEmu = 7_772_400L)

        val (widthPt, heightPt) = pdfPageSizePt(page)

        assertThat(widthPt).isEqualTo(1008)
        assertThat(heightPt).isEqualTo(612)
    }

    /**
     * 정사각 페이지(T39 ⓐ) — `isWide == false`(w == h 는 wide 아님, P14) 이지만 `pdfPageSizePt`
     * 는 방향 파생과 무관하게 `pageSize` 원값만 본다. 7,200,000 / 12,700 = 566.92...→566
     * (양축 동일값).
     */
    @Test
    fun squarePermanentPageYields566By566Points() {
        val page = permanentPageWithSize(widthEmu = 7_200_000L, heightEmu = 7_200_000L)

        val (widthPt, heightPt) = pdfPageSizePt(page)

        assertThat(widthPt).isEqualTo(566)
        assertThat(heightPt).isEqualTo(566)
    }

    /**
     * [EphemeralPage] 는 [PermanentPage] 와 마찬가지로 [pdfPageSizePt] 가 `page.pageSettings`
     * 만 읽는 sealed [com.starpiece.docunote.domain.document.model.Page] 다형 경로를 탄다 —
     * 부모가 A5 인 EphemeralPage(I-EP2 사본)도 A5 와 동일한 (419, 595) 를 산출해야 한다.
     */
    @Test
    fun ephemeralPageWithA5ParentPageSettingsYields419By595Points() {
        val a5Settings = PageSettings(
            pageSize = PageSize(widthEmu = 5_328_000L, heightEmu = 7_560_000L)
        )
        val page = EphemeralPage(
            id = PageId.generate(),
            pageSettings = a5Settings,
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 0,
                startCharInPara = 0,
                endParaIndex = 0,
                endCharInPara = 0
            )
        )

        val (widthPt, heightPt) = pdfPageSizePt(page)

        assertThat(widthPt).isEqualTo(419)
        assertThat(heightPt).isEqualTo(595)
    }

    private fun permanentPageWithSize(widthEmu: Long, heightEmu: Long): PermanentPage {
        val run = Run(id = RunId.generate(), text = "x", format = TextFormat())
        val paragraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(run)
        )
        val flow = TextFlow(paragraphs = listOf(paragraph))
        return PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(pageSize = PageSize(widthEmu = widthEmu, heightEmu = heightEmu)),
            overlays = emptyList(),
            flow = flow,
            ephemeralPageIds = emptyList()
        )
    }
}
