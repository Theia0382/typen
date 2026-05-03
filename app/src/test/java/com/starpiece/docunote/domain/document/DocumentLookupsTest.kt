package com.starpiece.docunote.domain.document

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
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
import org.junit.Test

/**
 * [DocumentLookups] 단위 테스트.
 *
 * 검증 항목 (DOCUNOTE-155 Stage 0 Acceptance):
 * - [findPage] : happy / not-found
 * - [requirePage] : happy / IllegalStateException 분기
 * - [findParentPermanentPage] : PermanentPage 자기 자신 / EphemeralPage 부모 / orphan / 없음
 * - [findParagraph] : happy / not-found
 * - [findOwningPermanentPage] : happy (index 정확성) / not-found
 *
 * 픽스처 전략: 도메인 인스턴스 직접 생성 (별도 fixture 빌더 도입 없음 — 5 lookup extension
 * 의 단순 동작 검증 영역).
 */
class DocumentLookupsTest {

    // === Fixture ===

    private val paragraphAlpha = Paragraph(
        id = ParagraphId("para-alpha"),
        format = ParagraphFormat(),
        runs = listOf(Run(id = RunId("run-alpha"), text = "alpha", format = TextFormat()))
    )

    private val paragraphBravo = Paragraph(
        id = ParagraphId("para-bravo"),
        format = ParagraphFormat(),
        runs = listOf(Run(id = RunId("run-bravo"), text = "bravo", format = TextFormat()))
    )

    private val paragraphCharlie = Paragraph(
        id = ParagraphId("para-charlie"),
        format = ParagraphFormat(),
        runs = listOf(Run(id = RunId("run-charlie"), text = "charlie", format = TextFormat()))
    )

    private val ephemeralPageId = PageId("page-ephemeral-child")

    private val firstPermanentPage = PermanentPage(
        id = PageId("page-permanent-first"),
        pageSettings = PageSettings.DEFAULT,
        overlays = emptyList(),
        flow = TextFlow(paragraphs = listOf(paragraphAlpha, paragraphBravo)),
        ephemeralPageIds = listOf(ephemeralPageId)
    )

    private val ephemeralChildPage = EphemeralPage(
        id = ephemeralPageId,
        pageSettings = PageSettings.DEFAULT,
        overlays = emptyList(),
        flowRange = FlowRange(
            startParaIndex = 1,
            startCharInPara = 0,
            endParaIndex = 2,
            endCharInPara = 0
        )
    )

    private val secondPermanentPage = PermanentPage(
        id = PageId("page-permanent-second"),
        pageSettings = PageSettings.DEFAULT,
        overlays = emptyList(),
        flow = TextFlow(paragraphs = listOf(paragraphCharlie)),
        ephemeralPageIds = emptyList()
    )

    private val document = Document(
        id = DocumentId("doc-test"),
        pages = listOf(firstPermanentPage, ephemeralChildPage, secondPermanentPage),
        metadata = null
    )

    // === findPage ===

    @Test
    fun `findPage - PermanentPage 매칭 시 인스턴스 반환`() {
        val result = document.findPage(firstPermanentPage.id)

        assertThat(result).isSameInstanceAs(firstPermanentPage)
    }

    @Test
    fun `findPage - EphemeralPage 매칭 시 인스턴스 반환`() {
        val result = document.findPage(ephemeralPageId)

        assertThat(result).isSameInstanceAs(ephemeralChildPage)
    }

    @Test
    fun `findPage - Document 안에 없는 PageId 면 null 반환`() {
        val result = document.findPage(PageId("page-not-in-document"))

        assertThat(result).isNull()
    }

    // === requirePage ===

    @Test
    fun `requirePage - 매칭 시 인스턴스 반환`() {
        val result = document.requirePage(secondPermanentPage.id)

        assertThat(result).isSameInstanceAs(secondPermanentPage)
    }

    @Test(expected = IllegalStateException::class)
    fun `requirePage - 매칭 실패 시 IllegalStateException throw`() {
        document.requirePage(PageId("page-not-in-document"))
    }

    // === findParentPermanentPage ===

    @Test
    fun `findParentPermanentPage - PermanentPage PageId 입력 시 자기 자신 반환`() {
        val result = document.findParentPermanentPage(firstPermanentPage.id)

        assertThat(result).isSameInstanceAs(firstPermanentPage)
    }

    @Test
    fun `findParentPermanentPage - EphemeralPage PageId 입력 시 부모 PermanentPage 반환`() {
        val result = document.findParentPermanentPage(ephemeralPageId)

        assertThat(result).isSameInstanceAs(firstPermanentPage)
    }

    @Test
    fun `findParentPermanentPage - Document 안에 없는 PageId 면 null 반환`() {
        val result = document.findParentPermanentPage(PageId("page-not-in-document"))

        assertThat(result).isNull()
    }

    @Test
    fun `findParentPermanentPage - orphan EphemeralPage 면 null 반환`() {
        // orphan EphemeralPage : Document.pages 에 등장하나 어떤 PermanentPage 의
        // ephemeralPageIds 에서도 참조되지 않는 케이스. 일반 Document 는 DocumentValidator
        // 에 의해 차단되지만, lookup helper 단독 동작 검증 차원에서 직접 구성한다.
        val orphanEphemeralId = PageId("page-orphan-ephemeral")
        val orphanEphemeralPage = EphemeralPage(
            id = orphanEphemeralId,
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flowRange = FlowRange(0, 0, 1, 0)
        )
        // 부모 reference 없는 single-PermanentPage (어떤 ephemeralPageIds 도 보유 안 함) +
        // orphan EphemeralPage 만 포함하는 Document — DocumentValidator 미통과지만 lookup
        // 입력 검증 영역에서 결과 검증 가능.
        val orphanIsolatedDocument = Document(
            id = DocumentId("doc-orphan"),
            pages = listOf(secondPermanentPage, orphanEphemeralPage),
            metadata = null
        )

        val result = orphanIsolatedDocument.findParentPermanentPage(orphanEphemeralId)

        assertThat(result).isNull()
    }

    // === findParagraph ===

    @Test
    fun `findParagraph - 매칭 시 인스턴스 반환`() {
        val result = document.findParagraph(paragraphBravo.id)

        assertThat(result).isSameInstanceAs(paragraphBravo)
    }

    @Test
    fun `findParagraph - 다른 PermanentPage 안 paragraph 도 검색됨`() {
        val result = document.findParagraph(paragraphCharlie.id)

        assertThat(result).isSameInstanceAs(paragraphCharlie)
    }

    @Test
    fun `findParagraph - Document 안에 없는 ParagraphId 면 null 반환`() {
        val result = document.findParagraph(ParagraphId("paragraph-not-in-document"))

        assertThat(result).isNull()
    }

    // === findOwningPermanentPage ===

    @Test
    fun `findOwningPermanentPage - 매칭 시 owner PermanentPage 와 paragraph index 반환`() {
        val result = document.findOwningPermanentPage(paragraphBravo.id)

        assertThat(result).isNotNull()
        val (ownerPermanentPage, paragraphIndex) = result!!
        assertThat(ownerPermanentPage).isSameInstanceAs(firstPermanentPage)
        assertThat(paragraphIndex).isEqualTo(1)
    }

    @Test
    fun `findOwningPermanentPage - 첫 PermanentPage 첫 paragraph 의 index 는 0`() {
        val result = document.findOwningPermanentPage(paragraphAlpha.id)

        assertThat(result).isNotNull()
        val (ownerPermanentPage, paragraphIndex) = result!!
        assertThat(ownerPermanentPage).isSameInstanceAs(firstPermanentPage)
        assertThat(paragraphIndex).isEqualTo(0)
    }

    @Test
    fun `findOwningPermanentPage - Document 안에 없는 ParagraphId 면 null 반환`() {
        val result = document.findOwningPermanentPage(ParagraphId("paragraph-not-in-document"))

        assertThat(result).isNull()
    }
}
