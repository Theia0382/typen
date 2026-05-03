package com.starpiece.docunote.domain.document.validation

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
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
import com.starpiece.docunote.domain.document.model.TextFlow
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * [DocumentValidator] 단위 테스트 — 관계 invariant 14 종 검증.
 *
 * spec v0.2 §5.1~§5.5 의 관계 invariant 들을 individual case 로 검증합니다:
 * - I-D2 (pages.first 이 PermanentPage)
 * - I-D3 (EphemeralPage 단일 부모)
 * - I-D4 (pages 순서 = ephemeralPageIds 순서)
 * - I-D5 (ephemeralPageIds 중복) — init 검증 후 관계 차원 재확인
 * - I-D6 (PageId / ElementId 유일)
 * - I-PP2 (ephemeralPageIds 의 PageId → 실 EphemeralPage 매칭)
 * - I-PP3 (cover 정합)
 * - I-PP4 (정렬 + gap / overlap 없음)
 * - I-EP2 (자식 pageSettings = 부모 pageSettings)
 * - I-EP4 (flowRange.endParaIndex <= 부모 paragraphs.size)
 * - I-TF1 (TextFlow 인스턴스 단일 owner)
 *
 * 모든 위반 케이스에서 [DomainInvariantViolation] throw + [DomainInvariantViolation.invariantId]
 * 가 정확한 ID 와 일치함을 검증합니다.
 *
 * # 검증 정책
 *
 * - **Happy path**: [Document.createEmpty] + 추가 EphemeralPage 가 valid 함을 검증
 * - **Individual case**: 각 invariant 별 1~3 개 위반 case + 정확한 invariantId 검증
 * - **First-fail**: 다중 위반 시 첫 위반 ID 만 throw 됨을 검증
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0. JUnit 4 + Google Truth 만 사용.
 */
class DocumentValidatorTest {

    // ============================================================
    // 헬퍼 — 테스트 fixture builder
    // ============================================================

    /** 빈 PermanentPage 생성 (자식 EphemeralPage 0). */
    private fun newPermanentPage(
        id: PageId = PageId.generate(),
        pageSettings: PageSettings = PageSettings.DEFAULT,
        paragraphCount: Int = 0,
        ephemeralPageIds: List<PageId> = emptyList()
    ): PermanentPage {
        val paragraphs = (0 until paragraphCount).map {
            Paragraph(
                id = ParagraphId.generate(),
                format = ParagraphFormat(),
                runs = emptyList()
            )
        }
        return PermanentPage(
            id = id,
            pageSettings = pageSettings,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = paragraphs),
            ephemeralPageIds = ephemeralPageIds
        )
    }

    /** EphemeralPage 생성. */
    private fun newEphemeralPage(
        id: PageId = PageId.generate(),
        pageSettings: PageSettings = PageSettings.DEFAULT,
        startParaIndex: Int = 0,
        endParaIndex: Int = 0,
        startCharInPara: Int = 0,
        endCharInPara: Int = 0
    ): EphemeralPage = EphemeralPage(
        id = id,
        pageSettings = pageSettings,
        overlays = emptyList(),
        flowRange = FlowRange(
            startParaIndex = startParaIndex,
            startCharInPara = startCharInPara,
            endParaIndex = endParaIndex,
            endCharInPara = endCharInPara
        )
    )

    // ============================================================
    // Happy path
    // ============================================================

    @Test
    fun `createEmpty document passes validation`() {
        val document = Document.createEmpty()
        // 위반 없음 — 정상 반환 (Unit)
        DocumentValidator.validate(document)
    }

    @Test
    fun `permanent page with two ephemeral children covering full flow passes`() {
        val parentId = PageId.generate()
        val childAId = PageId.generate()
        val childBId = PageId.generate()
        val pageSettings = PageSettings.DEFAULT

        // 부모: paragraph 5 개
        val parent = newPermanentPage(
            id = parentId,
            pageSettings = pageSettings,
            paragraphCount = 5,
            ephemeralPageIds = listOf(childAId, childBId)
        )
        // 자식 A: [0, 3) / 자식 B: [3, 5)
        val childA = newEphemeralPage(
            id = childAId,
            pageSettings = pageSettings,
            startParaIndex = 0,
            endParaIndex = 3
        )
        val childB = newEphemeralPage(
            id = childBId,
            pageSettings = pageSettings,
            startParaIndex = 3,
            endParaIndex = 5
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, childA, childB)
        )

        DocumentValidator.validate(document)
    }

    @Test
    fun `empty document passes validation`() {
        val document = Document(
            id = DocumentId.generate(),
            pages = emptyList()
        )
        // I-D1: pages 비어있을 수 있음 — validate 통과
        DocumentValidator.validate(document)
    }

    // ============================================================
    // I-D2 — pages.first() 항상 PermanentPage
    // ============================================================

    @Test
    fun `I-D2 violation when first page is ephemeral`() {
        val ephemeral = newEphemeralPage(startParaIndex = 0, endParaIndex = 0)
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(ephemeral)
        )
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            DocumentValidator.validate(document)
        }
        assertThat(ex.invariantId).isEqualTo("I-D2")
    }

    // ============================================================
    // I-D6 — PageId / ElementId 유일
    // ============================================================

    @Test
    fun `I-D6 violation when two pages share a PageId`() {
        val sharedId = PageId.generate()
        val pageA = newPermanentPage(id = sharedId, paragraphCount = 0)
        val pageB = newPermanentPage(id = sharedId, paragraphCount = 0)
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(pageA, pageB)
        )
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            DocumentValidator.validate(document)
        }
        assertThat(ex.invariantId).isEqualTo("I-D6")
    }

    // ============================================================
    // I-PP2 — ephemeralPageIds 가 실 EphemeralPage 인스턴스에 대응
    // ============================================================

    @Test
    fun `I-PP2 violation when ephemeralPageIds references unknown PageId`() {
        val unknownChildId = PageId.generate()
        val parent = newPermanentPage(
            paragraphCount = 0,
            ephemeralPageIds = listOf(unknownChildId)  // EphemeralPage 인스턴스 부재
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parent)
        )
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            DocumentValidator.validate(document)
        }
        assertThat(ex.invariantId).isEqualTo("I-PP2")
    }

    // ============================================================
    // I-D3 — EphemeralPage 정확히 1 부모에 등록
    // ============================================================

    @Test
    fun `I-D3 violation when ephemeral page is orphan`() {
        val parent = newPermanentPage(paragraphCount = 0)
        val orphan = newEphemeralPage(startParaIndex = 0, endParaIndex = 0)
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, orphan)  // orphan 이 어느 PermanentPage 에도 등록 안 됨
        )
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            DocumentValidator.validate(document)
        }
        assertThat(ex.invariantId).isEqualTo("I-D3")
    }

    @Test
    fun `I-D3 violation when ephemeral page registered by two PermanentPages`() {
        // 두 PermanentPage 가 같은 EphemeralPage 를 ephemeralPageIds 에 등록
        val sharedChildId = PageId.generate()
        val pageSettings = PageSettings.DEFAULT
        val parentA = newPermanentPage(
            pageSettings = pageSettings,
            paragraphCount = 0,
            ephemeralPageIds = listOf(sharedChildId)
        )
        val parentB = newPermanentPage(
            pageSettings = pageSettings,
            paragraphCount = 0,
            ephemeralPageIds = listOf(sharedChildId)
        )
        val sharedChild = newEphemeralPage(
            id = sharedChildId,
            pageSettings = pageSettings,
            startParaIndex = 0,
            endParaIndex = 0
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parentA, sharedChild, parentB)
        )
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            DocumentValidator.validate(document)
        }
        // I-D3 는 PermanentPage 관계 검증 (validatePermanentPageRelations) 후 실행되므로,
        // 부모 A 의 sharedChild reference 가 valid 하고 (I-PP2 통과), 부모 B 도 valid 한 상황.
        // I-D3 가 catch.
        assertThat(ex.invariantId).isEqualTo("I-D3")
    }

    // ============================================================
    // I-D4 — Document.pages 순서 = 부모 ephemeralPageIds 순서
    // ============================================================

    @Test
    fun `I-D4 violation when pages order does not match ephemeralPageIds`() {
        val parentId = PageId.generate()
        val childAId = PageId.generate()
        val childBId = PageId.generate()
        val pageSettings = PageSettings.DEFAULT

        val parent = newPermanentPage(
            id = parentId,
            pageSettings = pageSettings,
            paragraphCount = 5,
            ephemeralPageIds = listOf(childAId, childBId)  // 순서: A → B
        )
        val childA = newEphemeralPage(
            id = childAId,
            pageSettings = pageSettings,
            startParaIndex = 0,
            endParaIndex = 3
        )
        val childB = newEphemeralPage(
            id = childBId,
            pageSettings = pageSettings,
            startParaIndex = 3,
            endParaIndex = 5
        )
        // pages 안 자식 등장 순서가 [B, A] 로 역전 (부모 ephemeralPageIds 와 불일치)
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, childB, childA)
        )
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            DocumentValidator.validate(document)
        }
        // I-PP4 가 먼저 발견될 가능성도 있음 (childB.flowRange = [3, 5), childA = [0, 3) → gap)
        // 검증 순서: validatePermanentPageRelations (I-PP4) → validateD3 → validateD4
        // 부모 의 ephemeralPageIds = [A, B] 순서로 children 인덱스화 후 I-PP4 검증.
        // children = [A, B] ([0,3) → [3,5)), gap 없음 → I-PP4 통과.
        // → I-D3 통과 (둘 다 single register).
        // → I-D4 catch.
        assertThat(ex.invariantId).isEqualTo("I-D4")
    }

    // ============================================================
    // I-D5 — ephemeralPageIds 안 PageId 중복 (관계 차원 재확인)
    // ============================================================

    @Test
    fun `I-D5 init check rejects duplicate ephemeralPageIds`() {
        // I-D5 는 PermanentPage init 에서 검증되므로 PermanentPage 생성 자체가 throw
        val duplicateId = PageId.generate()
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            newPermanentPage(
                paragraphCount = 0,
                ephemeralPageIds = listOf(duplicateId, duplicateId)
            )
        }
        assertThat(ex.invariantId).isEqualTo("I-D5")
    }

    // ============================================================
    // I-PP4 — 자식 flowRange 정렬 + gap / overlap 없음
    // ============================================================

    @Test
    fun `I-PP4 violation when sibling flowRanges have gap`() {
        val parentId = PageId.generate()
        val childAId = PageId.generate()
        val childBId = PageId.generate()
        val pageSettings = PageSettings.DEFAULT

        val parent = newPermanentPage(
            id = parentId,
            pageSettings = pageSettings,
            paragraphCount = 5,
            ephemeralPageIds = listOf(childAId, childBId)
        )
        // gap: A=[0, 2), B=[3, 5)  ← paragraph 2 가 어디에도 안 속함
        val childA = newEphemeralPage(
            id = childAId,
            pageSettings = pageSettings,
            startParaIndex = 0,
            endParaIndex = 2
        )
        val childB = newEphemeralPage(
            id = childBId,
            pageSettings = pageSettings,
            startParaIndex = 3,
            endParaIndex = 5
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, childA, childB)
        )
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            DocumentValidator.validate(document)
        }
        assertThat(ex.invariantId).isEqualTo("I-PP4")
    }

    @Test
    fun `I-PP4 violation when sibling flowRanges overlap`() {
        val parentId = PageId.generate()
        val childAId = PageId.generate()
        val childBId = PageId.generate()
        val pageSettings = PageSettings.DEFAULT

        val parent = newPermanentPage(
            id = parentId,
            pageSettings = pageSettings,
            paragraphCount = 5,
            ephemeralPageIds = listOf(childAId, childBId)
        )
        // overlap: A=[0, 3), B=[2, 5)  ← paragraph 2 가 양쪽에 속함
        val childA = newEphemeralPage(
            id = childAId,
            pageSettings = pageSettings,
            startParaIndex = 0,
            endParaIndex = 3
        )
        val childB = newEphemeralPage(
            id = childBId,
            pageSettings = pageSettings,
            startParaIndex = 2,
            endParaIndex = 5
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, childA, childB)
        )
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            DocumentValidator.validate(document)
        }
        assertThat(ex.invariantId).isEqualTo("I-PP4")
    }

    // ============================================================
    // I-PP3 — 자식 flowRange 합집합이 [0, paragraphs.size) cover
    // ============================================================

    @Test
    fun `I-PP3 violation when first child does not start at 0`() {
        val parentId = PageId.generate()
        val childId = PageId.generate()
        val pageSettings = PageSettings.DEFAULT

        val parent = newPermanentPage(
            id = parentId,
            pageSettings = pageSettings,
            paragraphCount = 5,
            ephemeralPageIds = listOf(childId)
        )
        // 첫 자식 start = 1 (≠ 0)
        val child = newEphemeralPage(
            id = childId,
            pageSettings = pageSettings,
            startParaIndex = 1,
            endParaIndex = 5
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, child)
        )
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            DocumentValidator.validate(document)
        }
        assertThat(ex.invariantId).isEqualTo("I-PP3")
    }

    @Test
    fun `I-PP3 violation when last child does not reach end`() {
        val parentId = PageId.generate()
        val childId = PageId.generate()
        val pageSettings = PageSettings.DEFAULT

        val parent = newPermanentPage(
            id = parentId,
            pageSettings = pageSettings,
            paragraphCount = 5,
            ephemeralPageIds = listOf(childId)
        )
        // 마지막 자식 end = 3 (≠ 5)
        val child = newEphemeralPage(
            id = childId,
            pageSettings = pageSettings,
            startParaIndex = 0,
            endParaIndex = 3
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, child)
        )
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            DocumentValidator.validate(document)
        }
        assertThat(ex.invariantId).isEqualTo("I-PP3")
    }

    // ============================================================
    // I-EP2 — 자식 pageSettings = 부모 pageSettings
    // ============================================================

    @Test
    fun `I-EP2 violation when child pageSettings differs from parent`() {
        val parentId = PageId.generate()
        val childId = PageId.generate()
        // 부모 = A4 default
        // 자식 = A5 (다른 PageSize)
        val parentSettings = PageSettings.DEFAULT
        val childSettings = PageSettings(
            pageSize = com.starpiece.docunote.domain.document.model.PageSize.A5
        )

        val parent = newPermanentPage(
            id = parentId,
            pageSettings = parentSettings,
            paragraphCount = 3,
            ephemeralPageIds = listOf(childId)
        )
        val child = newEphemeralPage(
            id = childId,
            pageSettings = childSettings,
            startParaIndex = 0,
            endParaIndex = 3
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, child)
        )
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            DocumentValidator.validate(document)
        }
        assertThat(ex.invariantId).isEqualTo("I-EP2")
    }

    // ============================================================
    // I-EP4 — flowRange.endParaIndex <= 부모 paragraphs.size
    // ============================================================

    @Test
    fun `I-EP4 violation when child endParaIndex exceeds parent paragraphs size`() {
        val parentId = PageId.generate()
        val childId = PageId.generate()
        val pageSettings = PageSettings.DEFAULT

        val parent = newPermanentPage(
            id = parentId,
            pageSettings = pageSettings,
            paragraphCount = 3,                    // size = 3
            ephemeralPageIds = listOf(childId)
        )
        val child = newEphemeralPage(
            id = childId,
            pageSettings = pageSettings,
            startParaIndex = 0,
            endParaIndex = 5                       // > 3
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, child)
        )
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            DocumentValidator.validate(document)
        }
        assertThat(ex.invariantId).isEqualTo("I-EP4")
    }

    // ============================================================
    // I-TF1 — TextFlow 인스턴스 단일 owner
    // ============================================================

    @Test
    fun `I-TF1 violation when two PermanentPages share a TextFlow instance`() {
        val pageSettings = PageSettings.DEFAULT
        // 같은 TextFlow 인스턴스를 두 PermanentPage 가 공유
        val sharedFlow = TextFlow(paragraphs = emptyList())

        val pageA = PermanentPage(
            id = PageId.generate(),
            pageSettings = pageSettings,
            overlays = emptyList(),
            flow = sharedFlow,
            ephemeralPageIds = emptyList()
        )
        val pageB = PermanentPage(
            id = PageId.generate(),
            pageSettings = pageSettings,
            overlays = emptyList(),
            flow = sharedFlow,                      // 동일 인스턴스 공유 — I-TF1 위반
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(pageA, pageB)
        )
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            DocumentValidator.validate(document)
        }
        assertThat(ex.invariantId).isEqualTo("I-TF1")
    }

    // ============================================================
    // first-fail 정책
    // ============================================================

    @Test
    fun `first-fail policy throws first detected invariant`() {
        // I-D2 (first 가 EphemeralPage) + I-D6 (PageId 중복) 동시 위반
        val sharedId = PageId.generate()
        val ephemeral = newEphemeralPage(id = sharedId, startParaIndex = 0, endParaIndex = 0)
        val parent = newPermanentPage(id = sharedId, paragraphCount = 0)
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(ephemeral, parent)
        )
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            DocumentValidator.validate(document)
        }
        // 검증 순서: I-D2 (validateD2FirstPagePermanent) 가 가장 먼저 실행
        assertThat(ex.invariantId).isEqualTo("I-D2")
    }
}
