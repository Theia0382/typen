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
 * [pdfPageSizePt] 순수 함수 단위 가드 — PDF 페이지 박스는 페이지 실효 치수를 정수 point 로 **반올림**(가장 가까운 정수,
 * 정확히 .5 는 올림)한 값이다.
 *
 * 기대값은 [PageSizePreset][com.starpiece.docunote.domain.layout.model.PageSizePreset] 의 실측 EMU 와 가로 · 정사각
 * 표본을 12,700(`EMU_PER_PT`)으로 **손으로 나눠 반올림한 독립 리터럴**이다 — 구현의 환산 함수를 다시 불러 기대값을
 * 유도하지 않는다(재유도는 구현이 잘못돼도 항상 통과하는 복제 오라클이다).
 *
 * | 표본 | EMU (폭 × 높이) | 실효 치수 (pt) | 박스 |
 * |---|---|---|---|
 * | A4 | 7,560,000 × 10,692,000 | 595.2756 × 841.8898 | 595 × 842 |
 * | A5 | 5,328,000 × 7,560,000 | 419.5276 × 595.2756 | 420 × 595 |
 * | B5 | 6,336,000 × 9,000,000 | 498.8976 × 708.6614 | 499 × 709 |
 * | 가로 A4 | 10,692,000 × 7,560,000 | 841.8898 × 595.2756 | 842 × 595 |
 * | 정사각 200 mm | 7,200,000 × 7,200,000 | 566.9291 × 566.9291 | 567 × 567 |
 * | Letter | 7,772,400 × 10,058,400 | 612 × 792 (정확) | 612 × 792 |
 * | 가로 Legal | 12,801,600 × 7,772,400 | 1008 × 612 (정확) | 1008 × 612 |
 *
 * 산식 예: 10,692,000 = 12,700 × 841 + 11,300 → 소수부 0.8898 ≥ 0.5 → 842. 5,328,000 = 12,700 × 419 + 6,700 → 0.5276 →
 * 420. 7,560,000 = 12,700 × 595 + 3,500 → 0.2756 → 595.
 *
 * 소수부가 0.5 이상인 변(A4 높이 · A5 폭 · B5 양변 · 정사각)은 버림이었다면 1 작은 값이 나온다 — 반올림 규칙의 판별 표본이다.
 * Letter · Legal 은 point 가 정수라 버림 · 반올림이 같은 값을 내는 대조 표본이다.
 */
class PdfExporterPageSizeTest {

    @Test
    fun a4PermanentPageYields595By842Points() {
        val page = permanentPageWithSize(widthEmu = 7_560_000L, heightEmu = 10_692_000L)

        val (widthPt, heightPt) = pdfPageSizePt(page)

        assertThat(widthPt).isEqualTo(595)
        assertThat(heightPt).isEqualTo(842)
    }

    @Test
    fun a5PermanentPageYields420By595Points() {
        val page = permanentPageWithSize(widthEmu = 5_328_000L, heightEmu = 7_560_000L)

        val (widthPt, heightPt) = pdfPageSizePt(page)

        assertThat(widthPt).isEqualTo(420)
        assertThat(heightPt).isEqualTo(595)
    }

    @Test
    fun b5PermanentPageYields499By709Points() {
        val page = permanentPageWithSize(widthEmu = 6_336_000L, heightEmu = 9_000_000L)

        val (widthPt, heightPt) = pdfPageSizePt(page)

        assertThat(widthPt).isEqualTo(499)
        assertThat(heightPt).isEqualTo(709)
    }

    /** 대조 — point 가 정수인 용지는 버림 · 반올림이 같다. */
    @Test
    fun letterPermanentPageYields612By792Points() {
        val page = permanentPageWithSize(widthEmu = 7_772_400L, heightEmu = 10_058_400L)

        val (widthPt, heightPt) = pdfPageSizePt(page)

        assertThat(widthPt).isEqualTo(612)
        assertThat(heightPt).isEqualTo(792)
    }

    /**
     * 가로 페이지 — `pageSize` 는 [PageSettings] 가 저장하는 실효 치수라 `widthEmu > heightEmu` 로 이미 전치돼 있다. 별도
     * swap 없이 그 원값을 반올림한 결과가 기대값이다(A4 세로 표본의 전치).
     */
    @Test
    fun wideA4PermanentPageYields842By595Points() {
        val page = permanentPageWithSize(widthEmu = 10_692_000L, heightEmu = 7_560_000L)

        val (widthPt, heightPt) = pdfPageSizePt(page)

        assertThat(widthPt).isEqualTo(842)
        assertThat(heightPt).isEqualTo(595)
    }

    /** 대조 — 정수 point 인 가로 Legal. */
    @Test
    fun wideLegalPermanentPageYields1008By612Points() {
        val page = permanentPageWithSize(widthEmu = 12_801_600L, heightEmu = 7_772_400L)

        val (widthPt, heightPt) = pdfPageSizePt(page)

        assertThat(widthPt).isEqualTo(1008)
        assertThat(heightPt).isEqualTo(612)
    }

    /**
     * 정사각 페이지 — `isWide == false`(폭 == 높이는 가로가 아니다)지만 [pdfPageSizePt] 는 방향 파생과 무관하게 `pageSize`
     * 원값만 본다. 7,200,000 / 12,700 = 566.9291 → 567 (양축 동일값).
     */
    @Test
    fun squarePermanentPageYields567By567Points() {
        val page = permanentPageWithSize(widthEmu = 7_200_000L, heightEmu = 7_200_000L)

        val (widthPt, heightPt) = pdfPageSizePt(page)

        assertThat(widthPt).isEqualTo(567)
        assertThat(heightPt).isEqualTo(567)
    }

    /**
     * [EphemeralPage] 는 [PermanentPage] 와 마찬가지로 [pdfPageSizePt] 가 `page.pageSettings` 만 읽는 sealed
     * [com.starpiece.docunote.domain.document.model.Page] 다형 경로를 탄다 — 부모가 A5 인 EphemeralPage(부모 페이지 설정의
     * 사본)도 A5 와 같은 (420, 595) 를 산출해야 한다.
     */
    @Test
    fun ephemeralPageWithA5ParentPageSettingsYields420By595Points() {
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

        assertThat(widthPt).isEqualTo(420)
        assertThat(heightPt).isEqualTo(595)
    }

    /**
     * 박스 point 가 `Int` 의 끝인 치수는 그대로 통과한다 — 아래 넘침 테스트의 대조. 2,147,483,647 pt × 12,700 =
     * 27,273,042,316,900 EMU.
     */
    @Test
    fun pageBoxPointKeepsTheLastIntPoint() {
        assertThat(PdfFormat.pageBoxPoint(27_273_042_316_900L)).isEqualTo(2_147_483_647)
    }

    /**
     * 박스 point 가 `Int` 를 넘는 치수(위 치수 + 12,700 EMU = 2,147,483,648 pt)는 잘린 박스를 내지 않고 실패한다.
     */
    @Test(expected = ArithmeticException::class)
    fun pageBoxPointFailsInsteadOfTruncatingBeyondIntRange() {
        PdfFormat.pageBoxPoint(27_273_042_329_600L)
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
