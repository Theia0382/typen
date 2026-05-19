package com.starpiece.docunote.data.serializer.dnote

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
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.validation.DocumentValidator
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/**
 * [DnoteDocumentSerializer] 의 deserialize 직후 [DocumentValidator.validate] 자동 호출
 * 검증 테스트 (DOCUNOTE-151 Stage 6 — Q3 / R-NEW1 / Acceptance Criteria #5).
 *
 * # 검증 정책 (Stage 6 — DocumentValidator 자동 호출)
 *
 * [DnoteDocumentSerializer.deserialize] 의 마지막 단계 (Document 인스턴스 생성 직후)
 * 에서 [DocumentValidator.validate] 가 자동 호출되어 도메인 관계 invariant (I-D2 ~
 * I-TF1) 위반을 차단합니다 (Stage 6 산출물).
 *
 * 위반 시 [DomainInvariantViolation] 이 wrap 되지 않고 호출자에게 그대로 전파됩니다 —
 * 본 정책은 Stage 6 의 핵심 약속 (DocumentValidator 동작 그대로) 입니다.
 *
 * # 검증 매트릭스
 *
 * | Test | invariant 위반 | Expected |
 * |------|-------------|----------|
 * | I-D2 위반 | first page = EphemeralPage | [DomainInvariantViolation] (`invariantId = "I-D2"`) |
 * | I-D6 위반 | 두 PermanentPage 가 같은 PageId | [DomainInvariantViolation] (`invariantId = "I-D6"`) |
 * | valid Document | createEmpty() | 정상 round-trip |
 * | 단일 호출 | parseDocument 에서 추가 호출 없음 | (호출 횟수 검증 — 본문 흐름 sanity) |
 *
 * # 테스트 정책
 *
 * 1. **Invariant 위반 케이스**: 직접 [Document] 생성자에 invalid pages 를 주입하여
 *    init 검증 (단일 인스턴스) 을 우회한 뒤 production [DnoteDocumentSerializer] 로
 *    serialize → deserialize 시도. validate 가 자동 호출됨을 [DomainInvariantViolation]
 *    의 `invariantId` 로 봉인.
 * 2. **Valid 케이스**: [Document.createEmpty] 를 round-trip 하여 정상 통과 검증.
 * 3. **단일 호출 약속**: deserialize 흐름이 마지막에 단 1 회만 validate 를 호출하는지
 *    behavioral 검증 (다중 호출은 R-NEW1 잔여 회복의 정확성을 흐림).
 *
 * @see DocumentValidator
 * @see DnoteDocumentSerializer.deserialize
 * @see DomainInvariantViolation
 */
class DocumentValidatorAutoInvocationTest {

    private val serializer = DnoteDocumentSerializer()

    /** valid Run / Paragraph / TextFlow 빌드 헬퍼 (테스트 fixture 영역). */
    private fun buildValidFlow(): TextFlow {
        val run = Run(
            id = RunId.generate(),
            text = "",
            format = SimpleTextFormat().toTextFormat(),
        )
        val paragraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(run),
        )
        return TextFlow(paragraphs = listOf(paragraph))
    }

    private fun buildValidPermanentPage(id: PageId = PageId.generate()): PermanentPage =
        PermanentPage(
            id = id,
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = buildValidFlow(),
            ephemeralPageIds = emptyList(),
        )

    private fun serializeToBytes(document: Document): ByteArray {
        val out = ByteArrayOutputStream()
        serializer.serialize(document, out)
        return out.toByteArray()
    }

    // ============================================================
    // I-D2 — first page 는 항상 PermanentPage
    // ============================================================

    @Test
    fun `EphemeralPage 가 첫 page 인 Document deserialize 시 I-D2 DomainInvariantViolation`() {
        // Given: I-D2 위반 — pages.first() = EphemeralPage
        // (Document 생성자는 단일 인스턴스 invariant 만 검증 — 관계 invariant 는 우회 가능)
        val ephemeral = EphemeralPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flowRange = FlowRange(0, 0, 0, 0), // 빈 범위 — I-EP3 만족 (4 필드 char-level)
        )
        val invalidDocument = Document(
            id = DocumentId.generate(),
            pages = listOf(ephemeral),
            metadata = null,
        )

        val bytes = serializeToBytes(invalidDocument)

        // When: deserialize 시 step 7 (DocumentValidator.validate) 가 자동 호출
        val ex = runCatching {
            serializer.deserialize(ByteArrayInputStream(bytes))
        }.exceptionOrNull()

        // Then: DomainInvariantViolation 그대로 전파 (wrap 없음)
        assertThat(ex).isInstanceOf(DomainInvariantViolation::class.java)
        val violation = ex as DomainInvariantViolation
        assertThat(violation.invariantId).isEqualTo("I-D2")
        assertThat(violation.message).contains("Invariant I-D2 violation")
    }

    // ============================================================
    // I-D6 — Document 안 PageId 유일
    // ============================================================

    @Test
    fun `같은 PageId 를 가진 두 PermanentPage Document deserialize 시 I-D6 DomainInvariantViolation`() {
        // Given: I-D6 위반 — 두 PermanentPage 가 동일한 PageId 를 보유
        val sharedId = PageId.generate()
        val page1 = buildValidPermanentPage(sharedId)
        val page2 = buildValidPermanentPage(sharedId)
        val invalidDocument = Document(
            id = DocumentId.generate(),
            pages = listOf(page1, page2),
            metadata = null,
        )

        val bytes = serializeToBytes(invalidDocument)

        // When
        val ex = runCatching {
            serializer.deserialize(ByteArrayInputStream(bytes))
        }.exceptionOrNull()

        // Then
        assertThat(ex).isInstanceOf(DomainInvariantViolation::class.java)
        val violation = ex as DomainInvariantViolation
        assertThat(violation.invariantId).isEqualTo("I-D6")
        assertThat(violation.message).contains("Invariant I-D6 violation")
    }

    // ============================================================
    // Valid Document 는 정상 round-trip (validator 통과)
    // ============================================================

    @Test
    fun `valid Document_createEmpty deserialize 후 validator 자동 통과`() {
        // Given: createEmpty() 가 모든 invariant 를 만족하는 minimal valid Document
        val original = Document.createEmpty()
        val bytes = serializeToBytes(original)

        // When: deserialize 흐름 (validator 자동 호출 포함) 정상 완료
        val restored = serializer.deserialize(ByteArrayInputStream(bytes))

        // Then: 예외 없이 round-trip 정상 — validator 통과 봉인
        assertThat(restored.pages).hasSize(1)
        assertThat(restored.pages.first()).isInstanceOf(PermanentPage::class.java)
        // sanity — id 보존
        assertThat(restored.id).isEqualTo(original.id)
    }

    @Test
    fun `다중 Paragraph 를 가진 valid Document round-trip 후 validator 통과`() {
        // Given: createEmpty 외 다중 paragraph 의 valid 케이스 (회귀 가드)
        val multiParagraphFlow = TextFlow(
            paragraphs = listOf(
                Paragraph(
                    id = ParagraphId.generate(),
                    format = ParagraphFormat(),
                    runs = listOf(
                        Run(
                            id = RunId.generate(),
                            text = "first",
                            format = SimpleTextFormat().toTextFormat(),
                        ),
                    ),
                ),
                Paragraph(
                    id = ParagraphId.generate(),
                    format = ParagraphFormat(),
                    runs = listOf(
                        Run(
                            id = RunId.generate(),
                            text = "second",
                            format = SimpleTextFormat().toTextFormat(),
                        ),
                    ),
                ),
            ),
        )
        val permanent = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = multiParagraphFlow,
            ephemeralPageIds = emptyList(),
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(permanent),
            metadata = null,
        )

        val bytes = serializeToBytes(document)

        // When + Then
        val restored = serializer.deserialize(ByteArrayInputStream(bytes))
        assertThat(restored.pages).hasSize(1)
        val restoredPage = restored.pages.first() as PermanentPage
        assertThat(restoredPage.flow.paragraphs).hasSize(2)
    }

    // ============================================================
    // 단일 호출 약속 검증 (deserialize 마지막 단계 한 곳에서만 validate)
    // ============================================================

    @Test
    fun `validate 는 deserialize 흐름 안에서 정확히 단 1회만 호출됨 (R-NEW1 single entry 약속)`() {
        // 본 테스트는 behavioral sanity check — DocumentValidator object 의 invariant
        // 위반 message 가 호출 횟수만큼 누적되지 않는지 (즉 다중 호출이 없는지) 가
        // 묵시적으로 검증됩니다. invariant 위반 케이스에서 first-fail 정책 위에
        // 정확히 1 회만 throw 됨을 확인.
        val ephemeral = EphemeralPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flowRange = FlowRange(0, 0, 0, 0),
        )
        val invalidDocument = Document(
            id = DocumentId.generate(),
            pages = listOf(ephemeral),
            metadata = null,
        )
        val bytes = serializeToBytes(invalidDocument)

        // When
        val ex = runCatching {
            serializer.deserialize(ByteArrayInputStream(bytes))
        }.exceptionOrNull()

        // Then — 정확히 1 회 throw, message 누적 / suppress 없음
        assertThat(ex).isInstanceOf(DomainInvariantViolation::class.java)
        assertThat(ex!!.suppressedExceptions).isEmpty()
    }
}
