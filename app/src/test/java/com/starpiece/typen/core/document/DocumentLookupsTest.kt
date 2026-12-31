package com.starpiece.typen.core.document

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.geometry.ElementTransform
import com.starpiece.typen.core.document.geometry.PointEMU
import com.starpiece.typen.core.document.geometry.RectEMU
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.ElementId
import com.starpiece.typen.core.document.model.EphemeralPage
import com.starpiece.typen.core.document.model.FlowRange
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.PageSettings
import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.document.model.ParagraphFormat
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.RunId
import com.starpiece.typen.core.document.model.ShapeElement
import com.starpiece.typen.core.document.model.TextFlow
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.core.document.shape.ShapeGeometry
import com.starpiece.typen.core.document.shape.ShapeStyle
import com.starpiece.typen.core.document.shape.ShapeType
import org.junit.Test
import com.starpiece.typen.core.document.model.Page

/**
 * 문서 조회 멤버([com.starpiece.typen.core.document.model.Document] 의 findPage · pageNumberOf 등) 단위 테스트.
 *
 * 검증 항목 ( Acceptance):
 * - [Document.findPage] : happy / not-found
 * - [Document.findParentPermanentPage] : PermanentPage 자기 자신 / EphemeralPage 부모 / orphan / 없음
 * - [Document.findParagraph] : happy / not-found
 * - [Document.findOwningPermanentPage] : happy (index 정확성) / not-found
 * - [Document.findOwnerPageId] : overlay 소유 page / 다중 page 중 정확한 owner / not-found / EphemeralPage 무매칭
 * - [Document.findNextNonEmptyFlowPermanentPage] / [Document.findPreviousNonEmptyFlowPermanentPage] : 연속된 빈 flow
 *   PermanentPage 2 장 건너뛰기 (양방향)
 *
 * 픽스처 전략: 도메인 인스턴스 직접 생성 (별도 fixture 빌더 도입 없음 — lookup extension
 * 의 단순 동작 검증 영역). overlay 검증은 [ShapeElement] 를 사용한다 (도메인 [PageElement]
 * 구현체).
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

    // === pageNumberOf ===

    @Test
    fun `pageNumberOf - 첫 페이지는 1`() {
        assertThat(document.pageNumberOf(firstPermanentPage.id)).isEqualTo(1)
    }

    @Test
    fun `pageNumberOf - 중간 EphemeralPage 는 평탄 순서로 2`() {
        assertThat(document.pageNumberOf(ephemeralPageId)).isEqualTo(2)
    }

    @Test
    fun `pageNumberOf - 마지막 페이지는 pages 크기`() {
        assertThat(document.pageNumberOf(secondPermanentPage.id)).isEqualTo(3)
    }

    @Test
    fun `pageNumberOf - Document 안에 없는 PageId 면 null 반환`() {
        assertThat(document.pageNumberOf(PageId("page-not-in-document"))).isNull()
    }

    @Test
    fun `pageNumberOf - 페이지 목록 수신자와 문서 수신자가 같은 값을 산출`() {
        // 산식이 실제로 한 곳(Page.pageNumberOf)에 있음을 등가로 확인(replica 아님).
        assertThat(Page.pageNumberOf(document.pages, ephemeralPageId))
            .isEqualTo(document.pageNumberOf(ephemeralPageId))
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

    // === findNextPermanentPage / findPreviousPermanentPage ===

    @Test
    fun `findNextPermanentPage - EphemeralPage 개재 시에도 인접 PermanentPage 반환`() {
        val result = document.findNextPermanentPage(firstPermanentPage.id)

        assertThat(result).isSameInstanceAs(secondPermanentPage)
    }

    @Test
    fun `findNextPermanentPage - 마지막 PermanentPage 면 null 반환`() {
        val result = document.findNextPermanentPage(secondPermanentPage.id)

        assertThat(result).isNull()
    }

    @Test
    fun `findNextPermanentPage - Document 안에 없는 PageId 면 null 반환`() {
        val result = document.findNextPermanentPage(PageId("page-not-in-document"))

        assertThat(result).isNull()
    }

    @Test
    fun `findPreviousPermanentPage - EphemeralPage 개재 시에도 인접 PermanentPage 반환`() {
        val result = document.findPreviousPermanentPage(secondPermanentPage.id)

        assertThat(result).isSameInstanceAs(firstPermanentPage)
    }

    @Test
    fun `findPreviousPermanentPage - 첫 PermanentPage 면 null 반환`() {
        val result = document.findPreviousPermanentPage(firstPermanentPage.id)

        assertThat(result).isNull()
    }

    @Test
    fun `findPreviousPermanentPage - Document 안에 없는 PageId 면 null 반환`() {
        val result = document.findPreviousPermanentPage(PageId("page-not-in-document"))

        assertThat(result).isNull()
    }

    // === findNextNonEmptyFlowPermanentPage / findPreviousNonEmptyFlowPermanentPage ===

    private val nonEmptyPageBeforeGap = PermanentPage(
        id = PageId("page-permanent-before-gap"),
        pageSettings = PageSettings.DEFAULT,
        overlays = emptyList(),
        flow = TextFlow(paragraphs = listOf(paragraphAlpha)),
        ephemeralPageIds = emptyList()
    )

    private val emptyFlowPageOne = PermanentPage(
        id = PageId("page-permanent-empty-1"),
        pageSettings = PageSettings.DEFAULT,
        overlays = emptyList(),
        flow = TextFlow(paragraphs = emptyList()),
        ephemeralPageIds = emptyList()
    )

    private val emptyFlowPageTwo = PermanentPage(
        id = PageId("page-permanent-empty-2"),
        pageSettings = PageSettings.DEFAULT,
        overlays = emptyList(),
        flow = TextFlow(paragraphs = emptyList()),
        ephemeralPageIds = emptyList()
    )

    private val nonEmptyPageAfterGap = PermanentPage(
        id = PageId("page-permanent-after-gap"),
        pageSettings = PageSettings.DEFAULT,
        overlays = emptyList(),
        flow = TextFlow(paragraphs = listOf(paragraphCharlie)),
        ephemeralPageIds = emptyList()
    )

    private val documentWithConsecutiveEmptyFlowPages = Document(
        id = DocumentId("doc-empty-flow-skip"),
        pages = listOf(nonEmptyPageBeforeGap, emptyFlowPageOne, emptyFlowPageTwo, nonEmptyPageAfterGap),
        metadata = null
    )

    @Test
    fun `findNextNonEmptyFlowPermanentPage - 연속된 빈 flow PermanentPage 2 장을 건너뛴다`() {
        val result = documentWithConsecutiveEmptyFlowPages.findNextNonEmptyFlowPermanentPage(nonEmptyPageBeforeGap.id)

        assertThat(result).isSameInstanceAs(nonEmptyPageAfterGap)
    }

    @Test
    fun `findPreviousNonEmptyFlowPermanentPage - 연속된 빈 flow PermanentPage 2 장을 건너뛴다`() {
        val result = documentWithConsecutiveEmptyFlowPages.findPreviousNonEmptyFlowPermanentPage(nonEmptyPageAfterGap.id)

        assertThat(result).isSameInstanceAs(nonEmptyPageBeforeGap)
    }

    // === canDeletePage (T19 경계) ===

    /**
     * 유일 남은 PermanentPage 가 자식 EphemeralPage 도 0 개면 `pages.size == 1` — D1(d) 삭제
     * 차단 대상.
     */
    @Test
    fun `canDeletePage - 무자식 PermanentPage 1 개뿐이면 false`() {
        val loneDocument = Document(
            id = DocumentId("doc-lone"),
            pages = listOf(secondPermanentPage),
            metadata = null
        )

        assertThat(loneDocument.canDeletePage()).isFalse()
    }

    /**
     * PermanentPage 가 1 개뿐이어도 자식 EphemeralPage 를 보유하면 `pages.size > 1` — 삭제
     * 가능 (첫 자식이 격상 승계하므로 PermanentPage 개수가 아니라 `pages.size` 전체로
     * 판정해야 함을 봉인).
     */
    @Test
    fun `canDeletePage - PermanentPage 1 개 + 자식 EphemeralPage 1 개 보유면 true`() {
        val soleParentWithChildDocument = Document(
            id = DocumentId("doc-sole-parent-with-child"),
            pages = listOf(firstPermanentPage, ephemeralChildPage),
            metadata = null
        )

        assertThat(soleParentWithChildDocument.canDeletePage()).isTrue()
    }

    /** PermanentPage 가 2 개 이상이면 자식 유무와 무관하게 true (일반 다중 page 시나리오). */
    @Test
    fun `canDeletePage - PermanentPage 2 개 이상이면 true`() {
        assertThat(document.canDeletePage()).isTrue()
    }

    // === isPageContentEmpty (UDQ-2=C 확인 다이얼로그 게이팅 술어) ===

    /** 텍스트도 overlay 도 없는 PermanentPage — 파괴될 콘텐츠 0, 무마찰 즉시 삭제 대상. */
    @Test
    fun `isPageContentEmpty - 텍스트와 overlay 가 모두 없는 PermanentPage 는 true`() {
        val emptyPage = PermanentPage(
            id = PageId("page-empty"),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(
                paragraphs = listOf(
                    Paragraph(
                        id = ParagraphId("para-empty"),
                        format = ParagraphFormat(),
                        runs = listOf(Run(id = RunId("run-empty"), text = "", format = TextFormat()))
                    )
                )
            ),
            ephemeralPageIds = emptyList()
        )
        val doc = Document(
            id = DocumentId("doc-empty-page"),
            pages = listOf(emptyPage, secondPermanentPage),
            metadata = null
        )

        assertThat(doc.isPageContentEmpty(emptyPage.id)).isTrue()
    }

    /** 텍스트를 보유한 PermanentPage — 삭제 시 파괴될 콘텐츠가 있으므로 false. */
    @Test
    fun `isPageContentEmpty - 텍스트를 보유한 PermanentPage 는 false`() {
        assertThat(document.isPageContentEmpty(firstPermanentPage.id)).isFalse()
    }

    /**
     * 텍스트가 비어도 overlay 를 보유하면 false — overlay 는 삭제로 함께 파괴되는 콘텐츠다
     * (판정이 텍스트 축만 보면 손글씨·도형만 있는 페이지가 무경고로 사라진다).
     */
    @Test
    fun `isPageContentEmpty - 텍스트가 비어도 overlay 를 보유하면 false`() {
        val overlayOnlyPage = permanentPageWithOverlays(
            PageId("page-overlay-only"),
            listOf(shapeElementAt(ElementId("element-overlay-only"), 0, 0, 100, 100))
        )
        val doc = Document(
            id = DocumentId("doc-overlay-only"),
            pages = listOf(overlayOnlyPage, secondPermanentPage),
            metadata = null
        )

        assertThat(doc.isPageContentEmpty(overlayOnlyPage.id)).isFalse()
    }

    /**
     * EphemeralPage 는 정의상 owner flow 의 비어있지 않은 표시 슬라이스이고 그 삭제가 owner
     * flow 를 영구 파괴하므로 항상 false — UDQ-2=C 의 "EphemeralPage 삭제는 정의상 항상
     * 다이얼로그" 규정.
     */
    @Test
    fun `isPageContentEmpty - EphemeralPage 는 항상 false`() {
        assertThat(document.isPageContentEmpty(ephemeralPageId)).isFalse()
    }

    /** 미존재 PageId — 파괴 연산 UX 안전망의 보수적 기본값(false). */
    @Test
    fun `isPageContentEmpty - 미존재 PageId 는 보수적으로 false`() {
        assertThat(document.isPageContentEmpty(PageId("page-absent"))).isFalse()
    }

    // === findOwnerPageId ===

    @Test
    fun `findOwnerPageId - overlay 를 보유한 page 의 PageId 반환`() {
        val overlay = shapeElementAt(ElementId("element-owned"), 0, 0, 100, 100)
        val ownerPage = permanentPageWithOverlays(PageId("page-owner"), listOf(overlay))
        val ownerDocument = Document(
            id = DocumentId("doc-owner"),
            pages = listOf(ownerPage),
            metadata = null
        )

        val result = ownerDocument.findOwnerPageId(overlay.id)

        assertThat(result).isEqualTo(ownerPage.id)
    }

    @Test
    fun `findOwnerPageId - 다중 page 중 overlay 를 보유한 정확한 owner page 식별`() {
        val targetOverlay = shapeElementAt(ElementId("element-on-second"), 0, 0, 50, 50)
        val firstPage = permanentPageWithOverlays(PageId("page-first"), emptyList())
        val secondPage = permanentPageWithOverlays(PageId("page-second"), listOf(targetOverlay))
        val multiPageDocument = Document(
            id = DocumentId("doc-multi"),
            pages = listOf(firstPage, secondPage),
            metadata = null
        )

        val result = multiPageDocument.findOwnerPageId(targetOverlay.id)

        assertThat(result).isEqualTo(secondPage.id)
    }

    @Test
    fun `findOwnerPageId - Document 안 어떤 overlay 에도 없는 ElementId 면 null 반환`() {
        val overlay = shapeElementAt(ElementId("element-present"), 0, 0, 80, 80)
        val ownerPage = permanentPageWithOverlays(PageId("page-with-overlay"), listOf(overlay))
        val ownerDocument = Document(
            id = DocumentId("doc-absent"),
            pages = listOf(ownerPage),
            metadata = null
        )

        val result = ownerDocument.findOwnerPageId(ElementId("element-not-in-document"))

        assertThat(result).isNull()
    }

    @Test
    fun `findOwnerPageId - EphemeralPage 는 overlays empty 로 매칭되지 않음`() {
        // EphemeralPage 는 I-EP1 (overlays 항상 empty) 로 overlay owner 가 될 수 없다.
        // PermanentPage 가 owner 이고 EphemeralPage 가 동일 Document 안에 공존해도 PermanentPage 만 hit.
        val overlay = shapeElementAt(ElementId("element-on-permanent"), 0, 0, 60, 60)
        val ownerPermanentPage = permanentPageWithOverlays(PageId("page-permanent-owner"), listOf(overlay))
        val coexistingEphemeralPage = EphemeralPage(
            id = PageId("page-ephemeral-coexist"),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flowRange = FlowRange(0, 0, 1, 0)
        )
        val mixedDocument = Document(
            id = DocumentId("doc-mixed"),
            pages = listOf(ownerPermanentPage, coexistingEphemeralPage),
            metadata = null
        )

        val result = mixedDocument.findOwnerPageId(overlay.id)

        assertThat(result).isEqualTo(ownerPermanentPage.id)
    }

    // === findOwnerPageId fixture helpers ===

    /**
     * I-PE1 (bounds 양수) + I-SE1 (bounds ≈ geometry.calculateBounds) 을 만족하는 RECTANGLE
     * [ShapeElement] 를 생성한다 — overlay owner lookup 검증 전용 (geometry = 좌상단/우하단 두 꼭짓점).
     */
    private fun shapeElementAt(
        id: ElementId,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int
    ): ShapeElement = ShapeElement(
        id = id,
        bounds = RectEMU(left.toLong(), top.toLong(), right.toLong(), bottom.toLong()),
        zOrder = 0,
        shapeType = ShapeType.RECTANGLE,
        geometry = ShapeGeometry(
            vertices = listOf(
                PointEMU(left.toLong(), top.toLong()),
                PointEMU(right.toLong(), bottom.toLong())
            )
        ),
        style = ShapeStyle.DEFAULT,
        transform = ElementTransform.IDENTITY
    )

    /**
     * 지정 [overlays] 를 보유한 단일 [PermanentPage] 를 생성한다 (flow 는 빈 [TextFlow]).
     */
    private fun permanentPageWithOverlays(
        pageId: PageId,
        overlays: List<ShapeElement>
    ): PermanentPage = PermanentPage(
        id = pageId,
        pageSettings = PageSettings.DEFAULT,
        overlays = overlays,
        flow = TextFlow(paragraphs = emptyList()),
        ephemeralPageIds = emptyList()
    )
}
