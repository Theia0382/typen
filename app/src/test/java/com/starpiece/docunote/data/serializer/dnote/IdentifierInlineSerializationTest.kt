package com.starpiece.docunote.data.serializer.dnote

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.RunId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test

/**
 * 5종 식별자 [@JvmInline] [value class] inline 직렬화 검증 테스트.
 *
 * # DOCUNOTE-151 Stage 2 산출물 — value class inline 봉인
 *
 * 본 테스트는 5종 식별자 ([DocumentId] / [PageId] / [ElementId] / [ParagraphId] / [RunId])
 * 의 wire format 이 raw `String` 으로 inline 직렬화됨을 단위 수준에서 봉인합니다
 * (Stage 2 의 Acceptance Criteria #3 직접 검증).
 *
 * # 검증 범위
 *
 * - **§6.9 식별자 (.dnote spec v2.2)**: `@JvmInline @Serializable value class` 가 underlying
 *   `String` 으로 inline 직렬화 → JSON wire format = string raw (객체 wrapper 가 아님).
 * - **invariant 검증**: JSON 직렬화 결과는 `"page-uuid-1"` 형태 (예) 이며,
 *   `{"raw": "page-uuid-1"}` 객체 형태가 *아님*.
 * - **byte 일치 round-trip**: 직렬화 → 역직렬화 → 직렬화 = 동일 byte.
 *
 * # @JvmInline + @Serializable 정책
 *
 * Kotlin 의 `@JvmInline value class` 는 단일 underlying 필드 (이 경우 `String`) 의 wrapper
 * 이며, `@Serializable` 어노테이션이 부착되면 kotlinx.serialization 이 underlying 필드를
 * 그대로 인코딩합니다 (Kotlin 1.6+ 공식 지원). 이는 `data class` 와 다른 wire format
 * 거동이며, 본 테스트가 두 형태를 명시적으로 구분합니다.
 *
 * # 5종 식별자 SSoT
 *
 * - [DocumentId] — Document 식별자 (앱 전역 유일 — 라이브러리 항목 단위)
 * - [PageId] — Page 식별자 (Document 안 유일 — I-D6, PermanentPage / EphemeralPage 공통)
 * - [ElementId] — PageElement 식별자 (Document 안 유일 — I-D6)
 * - [ParagraphId] — Paragraph 식별자 (TextFlow 안 유일 — I-TF3)
 * - [RunId] — Run 식별자 (Paragraph 안 유일 — I-PA2)
 *
 * @see DocumentId
 * @see PageId
 * @see ElementId
 * @see ParagraphId
 * @see RunId
 * @see DnoteDocumentSerializer.createDefaultJson
 */
class IdentifierInlineSerializationTest {

    /**
     * 프로덕션 [DnoteDocumentSerializer.createDefaultJson] 과 동일한 [Json] 인스턴스를 사용.
     */
    private val json: Json = DnoteDocumentSerializer.createDefaultJson()

    // ============================================================
    // §6.9 raw 필드는 inline 직렬화 — JSON 은 객체가 아닌 string
    // ============================================================

    @Test
    fun `DocumentId 는 raw string 으로 inline 직렬화된다`() {
        val id = DocumentId("doc-uuid-abc-123")

        val encoded = json.encodeToString(DocumentId.serializer(), id)
        val parsed = Json.parseToJsonElement(encoded)

        // wire format = string raw (객체 wrapper 아님)
        assertThat(encoded).isEqualTo("\"doc-uuid-abc-123\"")
        assertThat(parsed).isInstanceOf(JsonPrimitive::class.java)
        assertThat((parsed as JsonPrimitive).content).isEqualTo("doc-uuid-abc-123")
        // 객체 형태가 아님을 확인
        assertThat(encoded).doesNotContain("\"raw\"")
        assertThat(encoded).doesNotContain("{")
    }

    @Test
    fun `PageId 는 raw string 으로 inline 직렬화된다`() {
        val id = PageId("page-uuid-1")

        val encoded = json.encodeToString(PageId.serializer(), id)
        val parsed = Json.parseToJsonElement(encoded)

        assertThat(encoded).isEqualTo("\"page-uuid-1\"")
        assertThat(parsed).isInstanceOf(JsonPrimitive::class.java)
        assertThat((parsed as JsonPrimitive).content).isEqualTo("page-uuid-1")
    }

    @Test
    fun `ElementId 는 raw string 으로 inline 직렬화된다`() {
        val id = ElementId("elem-uuid-xyz")

        val encoded = json.encodeToString(ElementId.serializer(), id)
        val parsed = Json.parseToJsonElement(encoded)

        assertThat(encoded).isEqualTo("\"elem-uuid-xyz\"")
        assertThat(parsed).isInstanceOf(JsonPrimitive::class.java)
        assertThat((parsed as JsonPrimitive).content).isEqualTo("elem-uuid-xyz")
    }

    @Test
    fun `ParagraphId 는 raw string 으로 inline 직렬화된다`() {
        val id = ParagraphId("para-uuid-p1")

        val encoded = json.encodeToString(ParagraphId.serializer(), id)
        val parsed = Json.parseToJsonElement(encoded)

        assertThat(encoded).isEqualTo("\"para-uuid-p1\"")
        assertThat(parsed).isInstanceOf(JsonPrimitive::class.java)
        assertThat((parsed as JsonPrimitive).content).isEqualTo("para-uuid-p1")
    }

    @Test
    fun `RunId 는 raw string 으로 inline 직렬화된다`() {
        val id = RunId("run-uuid-r1")

        val encoded = json.encodeToString(RunId.serializer(), id)
        val parsed = Json.parseToJsonElement(encoded)

        assertThat(encoded).isEqualTo("\"run-uuid-r1\"")
        assertThat(parsed).isInstanceOf(JsonPrimitive::class.java)
        assertThat((parsed as JsonPrimitive).content).isEqualTo("run-uuid-r1")
    }

    // ============================================================
    // round-trip byte 일치 (Acceptance Criteria #3)
    // ============================================================

    @Test
    fun `DocumentId 는 라운드트립 후 byte 일치한다`() {
        val original = DocumentId("doc-rt-1")

        val first = json.encodeToString(DocumentId.serializer(), original)
        val decoded = json.decodeFromString(DocumentId.serializer(), first)
        val second = json.encodeToString(DocumentId.serializer(), decoded)

        assertThat(second).isEqualTo(first)
        assertThat(decoded).isEqualTo(original)
        assertThat(decoded.raw).isEqualTo("doc-rt-1")
    }

    @Test
    fun `PageId 는 라운드트립 후 byte 일치한다`() {
        val original = PageId("page-rt-1")

        val first = json.encodeToString(PageId.serializer(), original)
        val decoded = json.decodeFromString(PageId.serializer(), first)
        val second = json.encodeToString(PageId.serializer(), decoded)

        assertThat(second).isEqualTo(first)
        assertThat(decoded).isEqualTo(original)
    }

    @Test
    fun `ElementId 는 라운드트립 후 byte 일치한다`() {
        val original = ElementId("elem-rt-1")

        val first = json.encodeToString(ElementId.serializer(), original)
        val decoded = json.decodeFromString(ElementId.serializer(), first)
        val second = json.encodeToString(ElementId.serializer(), decoded)

        assertThat(second).isEqualTo(first)
        assertThat(decoded).isEqualTo(original)
    }

    @Test
    fun `ParagraphId 는 라운드트립 후 byte 일치한다`() {
        val original = ParagraphId("para-rt-1")

        val first = json.encodeToString(ParagraphId.serializer(), original)
        val decoded = json.decodeFromString(ParagraphId.serializer(), first)
        val second = json.encodeToString(ParagraphId.serializer(), decoded)

        assertThat(second).isEqualTo(first)
        assertThat(decoded).isEqualTo(original)
    }

    @Test
    fun `RunId 는 라운드트립 후 byte 일치한다`() {
        val original = RunId("run-rt-1")

        val first = json.encodeToString(RunId.serializer(), original)
        val decoded = json.decodeFromString(RunId.serializer(), first)
        val second = json.encodeToString(RunId.serializer(), decoded)

        assertThat(second).isEqualTo(first)
        assertThat(decoded).isEqualTo(original)
    }

    // ============================================================
    // 객체 안 nested 식별자 — id 가 inline 으로 들어가는지 검증
    // ============================================================

    @Test
    fun `중첩 객체 안의 PageId 는 raw string 으로 직렬화된다`() {
        // PageId 가 다른 객체의 필드로 사용될 때, JSON 안에서 raw string 으로 등장하는지 검증
        val container = TestContainer(name = "test", pageId = PageId("page-nested-1"))

        val encoded = json.encodeToString(TestContainer.serializer(), container)
        val tree = Json.parseToJsonElement(encoded).jsonObject

        // pageId 필드는 객체가 아닌 string 으로 직렬화
        val pageIdElement = tree["pageId"]
        assertThat(pageIdElement).isInstanceOf(JsonPrimitive::class.java)
        assertThat(pageIdElement?.jsonPrimitive?.content).isEqualTo("page-nested-1")
    }

    @Test
    fun `중첩 객체 안의 5종 식별자 모두 raw string 으로 직렬화된다`() {
        // 5종 식별자가 한 객체에 모두 들어있는 시나리오 — 각 필드가 모두 string 으로 inline
        val allIds = AllIdentifiersContainer(
            documentId = DocumentId("doc-1"),
            pageId = PageId("page-2"),
            elementId = ElementId("elem-3"),
            paragraphId = ParagraphId("para-4"),
            runId = RunId("run-5")
        )

        val encoded = json.encodeToString(AllIdentifiersContainer.serializer(), allIds)
        val tree = Json.parseToJsonElement(encoded).jsonObject

        assertThat(tree["documentId"]?.jsonPrimitive?.content).isEqualTo("doc-1")
        assertThat(tree["pageId"]?.jsonPrimitive?.content).isEqualTo("page-2")
        assertThat(tree["elementId"]?.jsonPrimitive?.content).isEqualTo("elem-3")
        assertThat(tree["paragraphId"]?.jsonPrimitive?.content).isEqualTo("para-4")
        assertThat(tree["runId"]?.jsonPrimitive?.content).isEqualTo("run-5")

        // 모든 필드가 객체가 아닌 primitive 임을 확인
        assertThat(tree["documentId"]).isInstanceOf(JsonPrimitive::class.java)
        assertThat(tree["pageId"]).isInstanceOf(JsonPrimitive::class.java)
        assertThat(tree["elementId"]).isInstanceOf(JsonPrimitive::class.java)
        assertThat(tree["paragraphId"]).isInstanceOf(JsonPrimitive::class.java)
        assertThat(tree["runId"]).isInstanceOf(JsonPrimitive::class.java)
    }

    // ============================================================
    // 테스트 전용 Serializable wrapper
    // ============================================================

    @kotlinx.serialization.Serializable
    private data class TestContainer(
        val name: String,
        val pageId: PageId
    )

    @kotlinx.serialization.Serializable
    private data class AllIdentifiersContainer(
        val documentId: DocumentId,
        val pageId: PageId,
        val elementId: ElementId,
        val paragraphId: ParagraphId,
        val runId: RunId
    )
}
