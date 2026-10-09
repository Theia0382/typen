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
import com.starpiece.docunote.domain.layout.model.PointPx
import org.junit.Test

/**
 * [PageViewport] 단위 테스트.
 *
 * # 검증 매트릭스 (PV-1 ~ PV-3)
 *
 * | ID | 시나리오 | 검증 |
 * |:-:|---|---|
 * | **PV-1** | data class equality (2 필드 모두 일치 시 equal) | `==` 연산자의 본문 정합 |
 * | **PV-2** | data class equality (단일 필드 차이 시 not equal) | [PageViewport.pageOriginContentPx] 의 hashCode / equals 반영 |
 * | **PV-3** | data class copy (필드 변경 후 신규 인스턴스 생성) | [PageViewport.pageOriginContentPx] copy 정합 |
 *
 * # 도입 배경
 *
 * `data class PageViewport(page, pageOriginContentPx)` — [page] 와 cumulative content space
 * 안 page 원점(x·y)만을 필드로 갖는다. 본 테스트는 그 equality / copy 정합을 봉인한다.
 *
 * @see PageViewport
 */
class PageViewportTest : BaseTest() {

    /**
     * PV-1: 동일 page / pageOriginContentPx 가진 두 PageViewport 는 equal.
     */
    @Test
    fun pv1_dataClassEquality_sameFields_areEqual() {
        val page = buildPermanentPage()
        val v1 = PageViewport(page = page, pageOriginContentPx = PointPx(37f, 1872f))
        val v2 = PageViewport(page = page, pageOriginContentPx = PointPx(37f, 1872f))

        assertThat(v1).isEqualTo(v2)
        assertThat(v1.hashCode()).isEqualTo(v2.hashCode())
    }

    /**
     * PV-2: pageOriginContentPx 만 다른 두 PageViewport 는 not equal — 필드의
     * equality 영향 봉인.
     */
    @Test
    fun pv2_dataClassEquality_differentPageOriginContentPx_areNotEqual() {
        val page = buildPermanentPage()
        val v1 = PageViewport(page = page, pageOriginContentPx = PointPx.ORIGIN)
        val v2 = PageViewport(page = page, pageOriginContentPx = PointPx(0f, 1872f))

        assertThat(v1).isNotEqualTo(v2)
    }

    /**
     * PV-3: data class copy — 단일 필드 변경 후 신규 인스턴스 생성.
     */
    @Test
    fun pv3_dataClassCopy_changesSingleField() {
        val page = buildPermanentPage()
        val original = PageViewport(page = page, pageOriginContentPx = PointPx.ORIGIN)

        val copied = original.copy(pageOriginContentPx = PointPx(0f, 1872f))

        assertThat(copied.page).isEqualTo(page)
        assertThat(copied.pageOriginContentPx).isEqualTo(PointPx(0f, 1872f))
        // 원본은 불변
        assertThat(original.pageOriginContentPx).isEqualTo(PointPx.ORIGIN)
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
