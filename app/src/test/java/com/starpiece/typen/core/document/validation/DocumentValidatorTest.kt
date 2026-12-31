package com.starpiece.typen.core.document.validation

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.exception.DomainInvariantViolation
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.ElementId
import com.starpiece.typen.core.document.model.EphemeralPage
import com.starpiece.typen.core.document.model.FlowRange
import com.starpiece.typen.core.document.model.ImageElement
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.PageSettings
import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.document.model.ParagraphFormat
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.RunId
import com.starpiece.typen.core.document.model.TextFlow
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.core.document.image.ImageCrop
import com.starpiece.typen.core.document.image.ImageStyle
import com.starpiece.typen.core.document.geometry.RectEMU
import org.junit.Assert.assertThrows
import org.junit.Test
import com.starpiece.typen.core.document.testing.testMedia
import com.starpiece.typen.core.document.testing.testImage

/**
 * [DocumentValidator] 단위 테스트 — 관계 invariant 17 종 검증 (Domain Model spec).
 *
 * spec §5.1~§5.5 의 관계 invariant 들을 individual case 로 검증합니다:
 * - I-D2 (pages.first 이 PermanentPage)
 * - I-D3 (EphemeralPage 단일 부모)
 * - I-D4 (pages 순서 = ephemeralPageIds 순서)
 * - I-D5 (ephemeralPageIds 중복) — init 검증 후 관계 차원 재확인
 * - I-D6 (PageId / ElementId 유일)
 * - I-D7 (Document 안 ParagraphId 유일)
 * - I-D8 (Document 안 RunId 유일)
 * - I-PP2 (ephemeralPageIds 의 PageId → 실 EphemeralPage 매칭)
 * - I-PP3 (cover 정합)
 * - I-PP4 (char-level 정렬 + gap / overlap 없음)
 * - I-EP2 (자식 pageSettings = 부모 pageSettings)
 * - I-EP4 (flowRange 의 char range 가 부모 paragraphs 안 유효 — char-level)
 * - I-TF1 (TextFlow 인스턴스 단일 owner)
 * - I-TF4 (Paragraph 인스턴스 단일 owner — IdentityHashMap)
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

    /**
     * 명시 paragraph list 를 갖는 PermanentPage 생성. char-level 테스트 (I-D7 / I-D8 / I-TF4
     * / I-EP4 char-level / I-PP4 char-level) 에 사용됩니다.
     */
    private fun newPermanentPageWithParagraphs(
        id: PageId = PageId.generate(),
        pageSettings: PageSettings = PageSettings.DEFAULT,
        paragraphs: List<Paragraph>,
        ephemeralPageIds: List<PageId> = emptyList()
    ): PermanentPage = PermanentPage(
        id = id,
        pageSettings = pageSettings,
        overlays = emptyList(),
        flow = TextFlow(paragraphs = paragraphs),
        ephemeralPageIds = ephemeralPageIds
    )

    /** Run 생성 헬퍼 (textLength 검증용 — char-level invariant 테스트). */
    private fun newRun(
        text: String,
        id: RunId = RunId.generate()
    ): Run = Run(id = id, text = text, format = TextFormat())

    /** 단일 Run 을 가진 Paragraph 생성 헬퍼. */
    private fun newParagraph(
        id: ParagraphId = ParagraphId.generate(),
        text: String = ""
    ): Paragraph = Paragraph(
        id = id,
        format = ParagraphFormat(),
        runs = if (text.isEmpty()) emptyList() else listOf(newRun(text))
    )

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
        DocumentValidator.create().validate(document)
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

        DocumentValidator.create().validate(document)
    }

    @Test
    fun `empty document passes validation`() {
        val document = Document(
            id = DocumentId.generate(),
            pages = emptyList()
        )
        // I-D1: pages 비어있을 수 있음 — validate 통과
        DocumentValidator.create().validate(document)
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
            DocumentValidator.create().validate(document)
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
            DocumentValidator.create().validate(document)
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
            DocumentValidator.create().validate(document)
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
            DocumentValidator.create().validate(document)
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
            DocumentValidator.create().validate(document)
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
            DocumentValidator.create().validate(document)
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
            DocumentValidator.create().validate(document)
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
            DocumentValidator.create().validate(document)
        }
        assertThat(ex.invariantId).isEqualTo("I-PP4")
    }

    // ============================================================
    // I-PP3 — 부모 직접 표시 구간 ∪ 자식 flowRange 합집합이 [(0,0), (paragraphs.size, 0)) 전체를
    // cover (합집합 모델 — 첫 자식 start 는 부모의 fit 경계에서 시작, 마지막 자식 end 검사로
    // cover 를 확인한다. Auto-Creation 산출물의 첫 자식 start 는 (0,0) 이 아닌 것이 정상이다 —
    // ADR-0023)
    // ============================================================

    @Test
    fun `permanent page with single child starting at fit boundary (non-zero) passes`() {
        val parentId = PageId.generate()
        val childId = PageId.generate()
        val pageSettings = PageSettings.DEFAULT

        val parent = newPermanentPage(
            id = parentId,
            pageSettings = pageSettings,
            paragraphCount = 5,
            ephemeralPageIds = listOf(childId)
        )
        // 첫(유일) 자식 start = (1, 0) — 부모가 paragraph 0 를 직접 표시하고, 자식이 그 fit
        // 경계(paragraph 1)에서 시작해 마지막 paragraph 까지 이어받는 정상 오버플로 형태.
        // 합집합 모델에서는 이 형태가 위반이 아니다 (strict 모델에서만 위반이었다 — ADR-0023).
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
        DocumentValidator.create().validate(document)
    }

    @Test
    fun `I-PP3 union model — first child start outside valid range is detected via I-EP4 (implication fixed)`() {
        val parentId = PageId.generate()
        val childId = PageId.generate()
        val pageSettings = PageSettings.DEFAULT

        val parent = newPermanentPage(
            id = parentId,
            pageSettings = pageSettings,
            paragraphCount = 3,
            ephemeralPageIds = listOf(childId)
        )
        // 첫(유일) 자식 start = (5, 0) — parent.paragraphs.size(3) 를 초과한 유효 구간
        // [(0,0), (size,0)] 밖 입력. I-PP3 은 합집합 모델(ADR-0023)이라 첫 자식 start 를 직접
        // 검사하지 않는다 — 그 유효 구간은 I-EP3(사전순) + I-EP4(범위) + I-PP4(인접 연속) +
        // I-PP3(last end) 의 결합이 함의한다. 본 케이스는 그 함의가 조용히 깨지지 않음을
        // 고정한다 (셋 중 하나로 반드시 검출되며, 여기서는 I-EP4 가 잡는다).
        val child = newEphemeralPage(
            id = childId,
            pageSettings = pageSettings,
            startParaIndex = 5,
            endParaIndex = 5
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, child)
        )
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            DocumentValidator.create().validate(document)
        }
        assertThat(ex.invariantId).isEqualTo("I-EP4")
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
            DocumentValidator.create().validate(document)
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
            pageSize = com.starpiece.typen.core.document.model.PageSize.A5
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
            DocumentValidator.create().validate(document)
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
            DocumentValidator.create().validate(document)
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
            DocumentValidator.create().validate(document)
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
            DocumentValidator.create().validate(document)
        }
        // 검증 순서: I-D2 (validateD2FirstPagePermanent) 가 가장 먼저 실행
        assertThat(ex.invariantId).isEqualTo("I-D2")
    }

    // ============================================================
    // I-D7 — Document 안 ParagraphId 유일
    // ============================================================

    @Test
    fun `I-D7 violation when two PermanentPages share a ParagraphId`() {
        // 두 PermanentPage 의 flow.paragraphs 가 같은 ParagraphId 보유 (다른 인스턴스)
        val sharedParagraphId = ParagraphId.generate()
        val pageA = newPermanentPageWithParagraphs(
            paragraphs = listOf(newParagraph(id = sharedParagraphId, text = "hello"))
        )
        val pageB = newPermanentPageWithParagraphs(
            paragraphs = listOf(newParagraph(id = sharedParagraphId, text = "world"))
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(pageA, pageB)
        )
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            DocumentValidator.create().validate(document)
        }
        assertThat(ex.invariantId).isEqualTo("I-D7")
    }

    @Test
    fun `I-D7 passes when all ParagraphIds are unique`() {
        val pageA = newPermanentPageWithParagraphs(
            paragraphs = listOf(
                newParagraph(text = "a1"),
                newParagraph(text = "a2")
            )
        )
        val pageB = newPermanentPageWithParagraphs(
            paragraphs = listOf(newParagraph(text = "b1"))
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(pageA, pageB)
        )
        // 위반 없음 — 통과
        DocumentValidator.create().validate(document)
    }

    // ============================================================
    // I-D8 — Document 안 RunId 유일
    // ============================================================

    @Test
    fun `I-D8 violation when two paragraphs share a RunId`() {
        // 두 paragraph 가 같은 RunId 보유 (같은 PermanentPage 안 다른 paragraph)
        val sharedRunId = RunId.generate()
        val paragraphA = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(Run(id = sharedRunId, text = "hello", format = TextFormat()))
        )
        val paragraphB = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(Run(id = sharedRunId, text = "world", format = TextFormat()))
        )
        val page = newPermanentPageWithParagraphs(
            paragraphs = listOf(paragraphA, paragraphB)
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page)
        )
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            DocumentValidator.create().validate(document)
        }
        assertThat(ex.invariantId).isEqualTo("I-D8")
    }

    @Test
    fun `I-D8 violation when two PermanentPages share a RunId across paragraphs`() {
        val sharedRunId = RunId.generate()
        val pageA = newPermanentPageWithParagraphs(
            paragraphs = listOf(
                Paragraph(
                    id = ParagraphId.generate(),
                    format = ParagraphFormat(),
                    runs = listOf(Run(id = sharedRunId, text = "a", format = TextFormat()))
                )
            )
        )
        val pageB = newPermanentPageWithParagraphs(
            paragraphs = listOf(
                Paragraph(
                    id = ParagraphId.generate(),
                    format = ParagraphFormat(),
                    runs = listOf(Run(id = sharedRunId, text = "b", format = TextFormat()))
                )
            )
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(pageA, pageB)
        )
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            DocumentValidator.create().validate(document)
        }
        assertThat(ex.invariantId).isEqualTo("I-D8")
    }

    @Test
    fun `I-D8 passes when all RunIds are unique`() {
        val page = newPermanentPageWithParagraphs(
            paragraphs = listOf(
                newParagraph(text = "first"),
                newParagraph(text = "second")
            )
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page)
        )
        // 위반 없음 — 통과
        DocumentValidator.create().validate(document)
    }

    // ============================================================
    // I-TF4 — Paragraph 인스턴스 단일 owner (IdentityHashMap)
    // ============================================================

    @Test
    fun `I-TF4 violation surfaces as I-D7 when shared instance has same ParagraphId (natural first-detect)`() {
        // 동일 Paragraph 인스턴스를 두 PermanentPage 의 TextFlow 가 share — instance 가
        // 단일 ParagraphId 를 보유하므로 (Paragraph.id 는 val), 동일 인스턴스 share 는
        // 자연스럽게 ParagraphId 중복 = I-D7 위반으로 첫 detect 됩니다 (validate() 호출 순서
        // 정합 — I-D7 가 I-TF4 보다 먼저 실행).
        //
        // I-TF4 는 instance identity 기반 defensive double-check 로 정의됨 (spec §5.5).
        // 직접 invocation 검증은 본 테스트 다음 case (`I-TF4 directly catches shared
        // instance via reflection`) 에서 수행.
        val sharedParagraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(newRun(text = "shared"))
        )
        val pageA = newPermanentPageWithParagraphs(
            paragraphs = listOf(sharedParagraph)
        )
        val pageB = newPermanentPageWithParagraphs(
            paragraphs = listOf(sharedParagraph)
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(pageA, pageB)
        )
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            DocumentValidator.create().validate(document)
        }
        // I-D7 가 먼저 catch — 동일 인스턴스 share 의 자연 첫-detect
        assertThat(ex.invariantId).isEqualTo("I-D7")
    }

    @Test
    fun `I-TF4 directly catches shared Paragraph instance via reflection`() {
        // I-TF4 은 instance identity 기반 invariant 의 defensive double-check 로,
        // 공개 validate() 경로에서는 I-D7 가 먼저 catch 합니다. 본 테스트는 reflection
        // 으로 validateTF4ParagraphSingleOwner 만 직접 호출해 I-TF4 logic 자체가
        // 정확히 동일 인스턴스 share 를 detect + invariantId="I-TF4" 를 throw 함을 검증.
        val sharedParagraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = emptyList()
        )
        val pageA = newPermanentPageWithParagraphs(paragraphs = listOf(sharedParagraph))
        val pageB = newPermanentPageWithParagraphs(paragraphs = listOf(sharedParagraph))
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(pageA, pageB)
        )

        // Reflection: private fun validateTF4ParagraphSingleOwner(document: Document)
        val validator = DocumentValidator.create()
        val method = validator.javaClass
            .getDeclaredMethod("validateTF4ParagraphSingleOwner", Document::class.java)
        method.isAccessible = true

        val cause = assertThrows(java.lang.reflect.InvocationTargetException::class.java) {
            method.invoke(validator, document)
        }.targetException as DomainInvariantViolation
        assertThat(cause.invariantId).isEqualTo("I-TF4")
    }

    @Test
    fun `I-TF4 violation when same Paragraph instance appears twice within one TextFlow`() {
        // 동일 Paragraph 인스턴스가 한 TextFlow 안에 두 번 등장 — I-TF3 가 먼저 catch
        // (TextFlow.init 에서 ParagraphId 중복 검출). 따라서 본 케이스는 TextFlow 생성
        // 자체가 throw 됨을 검증 (I-TF3 가 자연 첫-detect, I-TF4 는 도달 안 함).
        val sharedParagraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = emptyList()
        )
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            TextFlow(paragraphs = listOf(sharedParagraph, sharedParagraph))
        }
        assertThat(ex.invariantId).isEqualTo("I-TF3")
    }

    @Test
    fun `I-TF4 passes when all Paragraph instances are distinct`() {
        // 다른 인스턴스 + 다른 ParagraphId → I-TF4 / I-D7 모두 통과
        val pageA = newPermanentPageWithParagraphs(
            paragraphs = listOf(newParagraph(text = "a"))
        )
        val pageB = newPermanentPageWithParagraphs(
            paragraphs = listOf(newParagraph(text = "b"))
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(pageA, pageB)
        )
        // 위반 없음 — 통과
        DocumentValidator.create().validate(document)
    }

    // ============================================================
    // I-EP4 char-level — endCharInPara 검증
    // ============================================================

    @Test
    fun `I-EP4 violation when endCharInPara exceeds parent paragraph textLength`() {
        val parentId = PageId.generate()
        val childId = PageId.generate()
        val pageSettings = PageSettings.DEFAULT
        // 부모 paragraph: text = "hello" (textLength = 5)
        val parent = newPermanentPageWithParagraphs(
            id = parentId,
            pageSettings = pageSettings,
            paragraphs = listOf(newParagraph(text = "hello")),
            ephemeralPageIds = listOf(childId)
        )
        // 자식: endCharInPara = 6 > textLength = 5 (within paragraph index 0)
        val child = newEphemeralPage(
            id = childId,
            pageSettings = pageSettings,
            startParaIndex = 0,
            startCharInPara = 0,
            endParaIndex = 0,
            endCharInPara = 6
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, child)
        )
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            DocumentValidator.create().validate(document)
        }
        assertThat(ex.invariantId).isEqualTo("I-EP4")
    }

    @Test
    fun `I-EP4 passes when endCharInPara equals parent paragraph textLength`() {
        // 부모: paragraph 2 개 ("hello"=5 / "world"=5).
        // 자식 A=(0,0)→(0,5) (paragraph 0 의 char range 분할 — endCharInPara == textLength),
        // 자식 B=(0,5)→(2,0) (paragraph 0 잔여 + paragraph 1 전체 cover).
        // 본 케이스는 I-EP4 의 boundary case (endCharInPara == textLength) 가 valid 함을 검증.
        val parentId = PageId.generate()
        val childAId = PageId.generate()
        val childBId = PageId.generate()
        val pageSettings = PageSettings.DEFAULT
        val parent = newPermanentPageWithParagraphs(
            id = parentId,
            pageSettings = pageSettings,
            paragraphs = listOf(
                newParagraph(text = "hello"),  // textLength = 5
                newParagraph(text = "world")
            ),
            ephemeralPageIds = listOf(childAId, childBId)
        )
        val childA = newEphemeralPage(
            id = childAId,
            pageSettings = pageSettings,
            startParaIndex = 0, startCharInPara = 0,
            endParaIndex = 0, endCharInPara = 5    // == textLength of paragraph 0 (valid)
        )
        val childB = newEphemeralPage(
            id = childBId,
            pageSettings = pageSettings,
            startParaIndex = 0, startCharInPara = 5,
            endParaIndex = 2, endCharInPara = 0    // parent.paragraphs.size 도달
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, childA, childB)
        )
        // 위반 없음 — 통과 (I-EP4 / I-PP4 / I-PP3 모두 valid)
        DocumentValidator.create().validate(document)
    }

    @Test
    fun `I-EP4 passes when endParaIndex equals paragraphs size and endCharInPara is 0`() {
        val parentId = PageId.generate()
        val childId = PageId.generate()
        val pageSettings = PageSettings.DEFAULT
        val parent = newPermanentPageWithParagraphs(
            id = parentId,
            pageSettings = pageSettings,
            paragraphs = listOf(newParagraph(text = "hello")),
            ephemeralPageIds = listOf(childId)
        )
        // 자식: endParaIndex == 1 == paragraphs.size, endCharInPara == 0 (valid)
        val child = newEphemeralPage(
            id = childId,
            pageSettings = pageSettings,
            startParaIndex = 0,
            startCharInPara = 0,
            endParaIndex = 1,
            endCharInPara = 0
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, child)
        )
        // 위반 없음 — 통과
        DocumentValidator.create().validate(document)
    }

    @Test
    fun `I-EP4 violation when endParaIndex equals paragraphs size and endCharInPara is non-zero`() {
        val parentId = PageId.generate()
        val childId = PageId.generate()
        val pageSettings = PageSettings.DEFAULT
        val parent = newPermanentPageWithParagraphs(
            id = parentId,
            pageSettings = pageSettings,
            paragraphs = listOf(newParagraph(text = "hello")),
            ephemeralPageIds = listOf(childId)
        )
        // 자식: endParaIndex == 1 == paragraphs.size, endCharInPara == 3 (위반)
        val child = newEphemeralPage(
            id = childId,
            pageSettings = pageSettings,
            startParaIndex = 0,
            startCharInPara = 0,
            endParaIndex = 1,
            endCharInPara = 3    // 위반 — endParaIndex == size 일 때는 0 강제
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, child)
        )
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            DocumentValidator.create().validate(document)
        }
        assertThat(ex.invariantId).isEqualTo("I-EP4")
    }

    // ============================================================
    // I-PP4 char-level — char-level 정렬
    // ============================================================

    @Test
    fun `I-PP4 passes when sibling flowRanges align at char-level`() {
        val parentId = PageId.generate()
        val childAId = PageId.generate()
        val childBId = PageId.generate()
        val pageSettings = PageSettings.DEFAULT
        // 부모 paragraph: "hello world" (textLength = 11)
        val parent = newPermanentPageWithParagraphs(
            id = parentId,
            pageSettings = pageSettings,
            paragraphs = listOf(newParagraph(text = "hello world")),
            ephemeralPageIds = listOf(childAId, childBId)
        )
        // 자식 A: (0, 0) → (0, 5) ("hello")
        // 자식 B: (0, 5) → (1, 0) (" world" 부터 paragraph 끝)
        // 인접 char-level 일치: A.end == B.start ((0, 5) == (0, 5)) — 통과
        val childA = newEphemeralPage(
            id = childAId,
            pageSettings = pageSettings,
            startParaIndex = 0, startCharInPara = 0,
            endParaIndex = 0, endCharInPara = 5
        )
        val childB = newEphemeralPage(
            id = childBId,
            pageSettings = pageSettings,
            startParaIndex = 0, startCharInPara = 5,
            endParaIndex = 1, endCharInPara = 0
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, childA, childB)
        )
        // 위반 없음 — 통과
        DocumentValidator.create().validate(document)
    }

    @Test
    fun `I-PP4 violation when sibling flowRanges have char-level gap`() {
        val parentId = PageId.generate()
        val childAId = PageId.generate()
        val childBId = PageId.generate()
        val pageSettings = PageSettings.DEFAULT
        val parent = newPermanentPageWithParagraphs(
            id = parentId,
            pageSettings = pageSettings,
            paragraphs = listOf(newParagraph(text = "hello world")),
            ephemeralPageIds = listOf(childAId, childBId)
        )
        // 자식 A: (0, 0) → (0, 5)
        // 자식 B: (0, 7) → (1, 0)  ← char-level gap (5 != 7)
        val childA = newEphemeralPage(
            id = childAId,
            pageSettings = pageSettings,
            startParaIndex = 0, startCharInPara = 0,
            endParaIndex = 0, endCharInPara = 5
        )
        val childB = newEphemeralPage(
            id = childBId,
            pageSettings = pageSettings,
            startParaIndex = 0, startCharInPara = 7,
            endParaIndex = 1, endCharInPara = 0
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, childA, childB)
        )
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            DocumentValidator.create().validate(document)
        }
        assertThat(ex.invariantId).isEqualTo("I-PP4")
    }

    @Test
    fun `I-PP4 violation when sibling flowRanges have char-level overlap`() {
        val parentId = PageId.generate()
        val childAId = PageId.generate()
        val childBId = PageId.generate()
        val pageSettings = PageSettings.DEFAULT
        val parent = newPermanentPageWithParagraphs(
            id = parentId,
            pageSettings = pageSettings,
            paragraphs = listOf(newParagraph(text = "hello world")),
            ephemeralPageIds = listOf(childAId, childBId)
        )
        // 자식 A: (0, 0) → (0, 7)
        // 자식 B: (0, 5) → (1, 0)  ← char-level overlap (5 < 7)
        val childA = newEphemeralPage(
            id = childAId,
            pageSettings = pageSettings,
            startParaIndex = 0, startCharInPara = 0,
            endParaIndex = 0, endCharInPara = 7
        )
        val childB = newEphemeralPage(
            id = childBId,
            pageSettings = pageSettings,
            startParaIndex = 0, startCharInPara = 5,
            endParaIndex = 1, endCharInPara = 0
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, childA, childB)
        )
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            DocumentValidator.create().validate(document)
        }
        assertThat(ex.invariantId).isEqualTo("I-PP4")
    }

    // ============================================================
    // adviseImageCrop — 비-throw crop advisory (D7=C)
    // ============================================================

    /** 단일 ImageElement overlay (주어진 crop) 를 가진 valid Document 생성. */
    /** crop 이 [crop] 이고 crop rect 가 [bounds](기본 1 인치 정사각 — 덮임 허용 오차 1e-5 + 2 / 914,400)인 이미지 하나의 문서. */
    private fun documentWithImageCrop(
        crop: ImageCrop?,
        elementId: ElementId = ElementId.generate(),
        bounds: RectEMU = RectEMU(left = 0, top = 0, right = 914_400, bottom = 914_400)
    ): Document {
        val image = testImage(
            id = elementId,
            bounds = bounds,
            zOrder = 0,
            media = testMedia("media/test.png"),
            mimeType = "image/png",
            style = if (crop == null) ImageStyle.DEFAULT else ImageStyle(crop = crop)
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = listOf(image),
            flow = TextFlow(paragraphs = listOf(newParagraph())),
            ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf(page))
    }

    @Test
    fun `adviseImageCrop returns empty for no crop`() {
        val document = documentWithImageCrop(crop = null)

        assertThat(DocumentValidator.create().adviseImageCrop(document)).isEmpty()
    }

    @Test
    fun `adviseImageCrop returns empty for contract-satisfying crop`() {
        val document = documentWithImageCrop(
            crop = ImageCrop(left = 0.1f, top = 0.2f, right = 0.9f, bottom = 0.8f)
        )

        assertThat(DocumentValidator.create().adviseImageCrop(document)).isEmpty()
    }

    @Test
    fun `adviseImageCrop does not throw on malformed crop and reports it`() {
        // TL (0.9, -0.5) 가 source 밖 — init 은 non-throwing 이라 흡수됨
        val malformed = ImageCrop(left = 0.9f, top = -0.5f, right = 0.1f, bottom = 0.5f)
        val elementId = ElementId.generate()
        val document = documentWithImageCrop(crop = malformed, elementId = elementId)

        val advisories = DocumentValidator.create().adviseImageCrop(document)

        assertThat(advisories).hasSize(1)
        assertThat(advisories.first().elementId).isEqualTo(elementId)
        assertThat(advisories.first().crop).isEqualTo(malformed)
        assertThat(advisories.first().message).contains("TL corner outside source")
        assertThat(advisories.first().message).contains("TR corner outside source")
    }

    @Test
    fun `adviseImageCrop returns empty for boundary full-rect crop`() {
        // (0,0,1,1) 은 네 꼭짓점이 [0,1]² 경계 위 → advisory 미보고.
        val document = documentWithImageCrop(
            crop = ImageCrop(left = 0f, top = 0f, right = 1f, bottom = 1f)
        )

        assertThat(DocumentValidator.create().adviseImageCrop(document)).isEmpty()
    }

    @Test
    fun `adviseImageCrop accepts reversed order as source turned 180 degrees`() {
        // 4.0 계약 — 꼭짓점이 방향을 담는다. source 가 180° 돈 무-crop 은 TL = (1,1), TR = (0,1), BL = (1,0).
        // 3.x 계약(left < right · top < bottom)이었다면 x · y 위반이던 값이다.
        val document = documentWithImageCrop(
            crop = ImageCrop(left = 1f, top = 1f, right = 0f, bottom = 0f)
        )

        assertThat(DocumentValidator.create().adviseImageCrop(document)).isEmpty()
    }

    @Test
    fun `adviseImageCrop accepts tilted parallelogram inside source`() {
        // 45° 기운 정사각 crop — TL (0.5,0) · TR (1,0.5) · BL (0,0.5) · BR (0.5,1), 모두 [0,1]² 안.
        val document = documentWithImageCrop(
            crop = ImageCrop(
                left = 0.5f, top = 0f, right = 1f, bottom = 0.5f,
                topRightDy = 0.5f, bottomLeftDx = -0.5f
            )
        )

        assertThat(DocumentValidator.create().adviseImageCrop(document)).isEmpty()
    }

    @Test
    fun `adviseImageCrop accepts equal left and right when the offsets form the edges`() {
        // source 가 90° 돈 crop — TL (0.21875, 1) · TR (0.21875, 0) · BL (0.78125, 1) · BR (0.78125, 0).
        // left == right · top == bottom 이지만 변 벡터 (0, −1) · (0.5625, 0) 은 길이와 넓이가 0 이 아니다.
        val document = documentWithImageCrop(
            crop = ImageCrop(
                left = 0.21875f, top = 1f, right = 0.21875f, bottom = 1f,
                topRightDy = -1f, bottomLeftDx = 0.5625f
            )
        )

        assertThat(DocumentValidator.create().adviseImageCrop(document)).isEmpty()
    }

    @Test
    fun `adviseImageCrop reports only the tilted corner that leaves the source`() {
        // TL (0.2, 0.2) · TR (0.8, 1.05) · BL (0.1, 0.8) · BR = TR + BL − TL = (0.7, 1.65) — TR · BR 만 밖.
        val document = documentWithImageCrop(
            crop = ImageCrop(
                left = 0.2f, top = 0.2f, right = 0.8f, bottom = 0.8f,
                topRightDy = 0.85f, bottomLeftDx = -0.1f
            )
        )

        val advisories = DocumentValidator.create().adviseImageCrop(document)

        assertThat(advisories).hasSize(1)
        assertThat(advisories.first().message).contains("TR corner outside source")
        assertThat(advisories.first().message).contains("BR corner outside source")
        assertThat(advisories.first().message).doesNotContain("TL corner")
        assertThat(advisories.first().message).doesNotContain("BL corner")
    }

    @Test
    fun `adviseImageCrop reports zero-width (left==right) as degenerate edge`() {
        // 오프셋 0 에서 left == right — x 변 벡터 길이 0 (3.x 계약의 strict left<right 등호 경계와 같은 판정).
        val document = documentWithImageCrop(
            crop = ImageCrop(left = 0.5f, top = 0.2f, right = 0.5f, bottom = 0.8f)
        )

        val advisories = DocumentValidator.create().adviseImageCrop(document)

        assertThat(advisories).hasSize(1)
        assertThat(advisories.first().message).contains("degenerate edge")
    }

    @Test
    fun `adviseImageCrop reports parallel edges as degenerate area`() {
        // x 변 (0.5, 0.5) · y 변 (0.25, 0.25) — 평행, 넓이 0(이진 정확값). 꼭짓점 (0,0) (0.5,0.5) (0.25,0.25) (0.75,0.75) 는 모두 안.
        val document = documentWithImageCrop(
            crop = ImageCrop(
                left = 0f, top = 0f, right = 0.5f, bottom = 0.25f,
                topRightDy = 0.5f, bottomLeftDx = 0.25f
            )
        )

        val advisories = DocumentValidator.create().adviseImageCrop(document)

        assertThat(advisories).hasSize(1)
        assertThat(advisories.first().message).contains("degenerate area")
    }

    @Test
    fun `adviseImageCrop tolerates float noise on the derived BR corner but not a real overflow`() {
        // 오프셋 topRightDy 가 TR · BR 의 y 를 함께 민다 — BR = (1, 1 + topRightDy). 1 인치 crop rect 의 허용 오차
        // 1e-5 + 2 / 914,400 ≈ 1.22e-5 안의 잡음(5e-7)은 덮임으로 보고, 2e-5 넘침은 보고한다.
        val noise = documentWithImageCrop(
            crop = ImageCrop(left = 0f, top = 0f, right = 1f, bottom = 1f, topRightDy = 5e-7f)
        )
        val overflow = documentWithImageCrop(
            crop = ImageCrop(left = 0f, top = 0f, right = 1f, bottom = 1f, topRightDy = 2e-5f)
        )

        assertThat(DocumentValidator.create().adviseImageCrop(noise)).isEmpty()
        val advisories = DocumentValidator.create().adviseImageCrop(overflow)
        assertThat(advisories).hasSize(1)
        assertThat(advisories.first().message).contains("BR corner outside source")
        assertThat(advisories.first().message).doesNotContain("TR corner")
    }

    @Test
    fun `adviseImageCrop tolerance grows for a small crop rect so EMU rounding noise is not reported`() {
        // crop rect 10,000 EMU 정사각 — 허용 오차 1e-5 + 2 / 10,000 = 2.1e-4. 정수 EMU 반올림 잡음(이 크기에서 실측 최대
        // 8.4e-5)은 덮고, 1e-3 넘침은 보고한다. 같은 8.4e-5 잡음이 1 인치 crop rect(허용 오차 ≈ 1.22e-5)에서는 보고된다.
        val small = RectEMU(left = 0, top = 0, right = 10_000, bottom = 10_000)
        val noiseOnSmall = documentWithImageCrop(
            crop = ImageCrop(left = 0f, top = 0f, right = 1f, bottom = 1f, topRightDy = 8.4e-5f),
            bounds = small
        )
        val overflowOnSmall = documentWithImageCrop(
            crop = ImageCrop(left = 0f, top = 0f, right = 1f, bottom = 1f, topRightDy = 1e-3f),
            bounds = small
        )
        val noiseOnInch = documentWithImageCrop(
            crop = ImageCrop(left = 0f, top = 0f, right = 1f, bottom = 1f, topRightDy = 8.4e-5f)
        )

        assertThat(DocumentValidator.create().adviseImageCrop(noiseOnSmall)).isEmpty()
        assertThat(DocumentValidator.create().adviseImageCrop(overflowOnSmall)).hasSize(1)
        assertThat(DocumentValidator.create().adviseImageCrop(noiseOnInch)).hasSize(1)
    }

    @Test
    fun `adviseImageCrop reports non-finite value`() {
        val document = documentWithImageCrop(
            crop = ImageCrop(left = 0.1f, top = 0.1f, right = 0.9f, bottom = 0.9f, topRightDy = Float.NaN)
        )

        val advisories = DocumentValidator.create().adviseImageCrop(document)

        assertThat(advisories).hasSize(1)
        assertThat(advisories.first().message).contains("non-finite")
    }

    @Test
    fun `adviseImageCrop does not affect throwing validate path`() {
        // malformed crop 을 담은 Document 도 validate() 는 crop 을 검사하지 않으므로 통과.
        val document = documentWithImageCrop(
            crop = ImageCrop(left = 1.5f, top = 0f, right = 2.0f, bottom = 1f)
        )

        // throw 없이 정상 반환 (Loose 호환 보존 — crop 은 validate 경로 밖).
        DocumentValidator.create().validate(document)
    }
}
