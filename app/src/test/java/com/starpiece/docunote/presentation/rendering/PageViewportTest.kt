package com.starpiece.docunote.presentation.rendering

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Test

/**
 * [PageViewport] 단위 테스트 (DOCUNOTE-158 Iteration 3 Stage 1 — D_ITER3-2 = A).
 *
 * # 검증 매트릭스 (PV-1 ~ PV-3)
 *
 * | ID | 시나리오 | 검증 |
 * |:-:|---|---|
 * | **PV-1** | data class equality (3 필드 모두 일치 시 equal) | `==` 연산자의 본문 정합 |
 * | **PV-2** | data class equality (단일 필드 차이 시 not equal) | 각 필드의 hashCode / equals 반영 |
 * | **PV-3** | data class copy (필드 변경 후 신규 인스턴스 생성) | Iteration 3 신규 필드 [PageViewport.pageTopContentPx] copy 정합 |
 *
 * # 도입 배경
 *
 * Iteration 2 Stage 1 에서 `data class PageViewport(page, pageLocalClip)` 으로 신설되었고,
 * Iteration 3 Stage 1 (D_ITER3-2 = A) 에서 `pageTopContentPx: Float` primary constructor 필드
 * 가 추가되었다. 본 테스트는 data class 시그니처 격상 후의 equality / copy 정합을 봉인한다.
 *
 * @see PageViewport
 */
class PageViewportTest : BaseTest() {

    /**
     * PV-1: 동일 page / pageLocalClip / pageTopContentPx 가진 두 PageViewport 는 equal.
     */
    @Test
    fun pv1_dataClassEquality_sameFields_areEqual() {
        val page = buildPermanentPage()
        val clip = RectEMU(left = 0, top = 0, right = 100, bottom = 200)
        val v1 = PageViewport(page = page, pageLocalClip = clip, pageTopContentPx = 1872f)
        val v2 = PageViewport(page = page, pageLocalClip = clip, pageTopContentPx = 1872f)

        assertThat(v1).isEqualTo(v2)
        assertThat(v1.hashCode()).isEqualTo(v2.hashCode())
    }

    /**
     * PV-2: pageTopContentPx 만 다른 두 PageViewport 는 not equal — Iteration 3 신규 필드의
     * equality 영향 봉인.
     */
    @Test
    fun pv2_dataClassEquality_differentPageTopContentPx_areNotEqual() {
        val page = buildPermanentPage()
        val clip = RectEMU(left = 0, top = 0, right = 100, bottom = 200)
        val v1 = PageViewport(page = page, pageLocalClip = clip, pageTopContentPx = 0f)
        val v2 = PageViewport(page = page, pageLocalClip = clip, pageTopContentPx = 1872f)

        assertThat(v1).isNotEqualTo(v2)
    }

    /**
     * PV-3: data class copy — 단일 필드 변경 후 신규 인스턴스 생성.
     */
    @Test
    fun pv3_dataClassCopy_changesSingleField() {
        val page = buildPermanentPage()
        val clip = RectEMU(left = 0, top = 0, right = 100, bottom = 200)
        val original = PageViewport(page = page, pageLocalClip = clip, pageTopContentPx = 0f)

        val copied = original.copy(pageTopContentPx = 1872f)

        assertThat(copied.page).isEqualTo(page)
        assertThat(copied.pageLocalClip).isEqualTo(clip)
        assertThat(copied.pageTopContentPx).isEqualTo(1872f)
        // 원본은 불변
        assertThat(original.pageTopContentPx).isEqualTo(0f)
    }

    // ==================== Test fixtures ====================

    /** 빈 paragraph 1 개 보유한 PermanentPage 빌드 helper. */
    private fun buildPermanentPage(): PermanentPage {
        val run = Run(id = RunId.generate(), text = "", format = TextFormat())
        val paragraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(run)
        )
        return PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph))
        )
    }
}
