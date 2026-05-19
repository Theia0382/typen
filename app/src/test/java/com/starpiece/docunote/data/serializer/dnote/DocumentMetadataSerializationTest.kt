package com.starpiece.docunote.data.serializer.dnote

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.DocumentMetadata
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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.time.Instant

/**
 * [DocumentMetadata] Instant ISO-8601 직렬화 흐름 검증 테스트.
 *
 * # DOCUNOTE-151 Stage 3 산출물 — DocumentMetadata Instant 자동 흡수 봉인
 *
 * 본 테스트는 DOCUNOTE-150 Stage 6 산출물 ([DocumentMetadata] 의
 * `@Serializable(with = InstantIso8601Serializer::class)` 필드 매핑) 이 본 issue
 * (DOCUNOTE-151) 의 v2 직렬화 흐름에 *자연 흡수* 됨을 단위 수준에서 봉인합니다 —
 * Stage 3 의 Acceptance Criteria #1 직접 검증 + 추가 wire format / null 처리 매트릭스.
 *
 * # 검증 범위 (Stage 3 영역)
 *
 * - **AC #1** — `Instant.parse("2026-05-03T00:45:11Z")` round-trip = 동일 [Instant].
 * - **AC #2** — JSON wire format = ISO-8601 UTC string (예: `"2026-05-03T00:45:11Z"`)
 *   객체 wrapper 가 *아님* (Stage 6 의 `PrimitiveKind.STRING` descriptor 검증).
 * - **AC #3** — null timestamps 정상 처리 (kotlinx.serialization 의 nullable 자동 처리).
 * - **AC #4** — `Document.metadata = null` 시 round-trip 정상 (metadata 객체 부재 ≠ 필드만 null).
 * - **추가** — `DocumentMetadata` 가 v2 [Document] 안에 embedded 시 동일하게 동작
 *   ([DnoteDocumentSerializer.createDefaultJson] 인스턴스 사용으로 production wire format
 *   동등성 보장).
 *
 * # 비검증 영역 (Stage 4+ 분리)
 *
 * - manifest.displayName ↔ Document.metadata.displayName SSoT 동기화 (Stage 4 영역).
 * - ZIP 외피 형식 (Stage 1 의 RoundtripTest 영역).
 * - sealed Page / PageElement polymorphism (Stage 2 의 PolymorphicPageSerializationTest 영역).
 *
 * # 테스트 구조 정책
 *
 * 본 테스트는 `DnoteDocumentSerializer` 직접 호출 대신 [Json] 만으로 wire format 을 검증
 * 합니다 — Instant 직렬화는 ZIP 외피 / SHA-256 / manifest 와 무관한 *kotlinx.serialization
 * 자체 책임* 이므로, Json instance 만으로 검증하여 ZIP I/O 비용 / Robolectric 무관하게
 * 회귀 안전망을 보장합니다 (Stage 2 의 [PolymorphicPageSerializationTest] / [IdentifierInlineSerializationTest]
 * 와 동일 정책).
 *
 * @see DocumentMetadata
 * @see DnoteDocumentSerializer.createDefaultJson
 */
class DocumentMetadataSerializationTest {

    /**
     * 프로덕션 [DnoteDocumentSerializer.createDefaultJson] 과 동일한 [Json] 인스턴스 사용 —
     * wire format 동등성 보장.
     */
    private val json: Json = DnoteDocumentSerializer.createDefaultJson()

    // ============================================================
    // AC #1 — Instant round-trip 동등성 (DocumentMetadata 단독)
    // ============================================================

    @Test
    fun `DocumentMetadata 는 Instant 를 라운드트립 후 동일하게 보존한다`() {
        val createdAt = Instant.parse("2026-05-03T00:45:11Z")
        val modifiedAt = Instant.parse("2026-05-03T18:30:00Z")
        val original = DocumentMetadata(
            displayName = "회의 노트 2026-05-03",
            createdAt = createdAt,
            modifiedAt = modifiedAt
        )

        val encoded = json.encodeToString(DocumentMetadata.serializer(), original)
        val decoded = json.decodeFromString(DocumentMetadata.serializer(), encoded)

        // round-trip 후 동일 Instant (epoch second + nano 단위 동일성)
        assertThat(decoded.createdAt).isEqualTo(createdAt)
        assertThat(decoded.modifiedAt).isEqualTo(modifiedAt)
        assertThat(decoded.displayName).isEqualTo("회의 노트 2026-05-03")
        // data class 자동 equals 검증 — 모델 동등성
        assertThat(decoded).isEqualTo(original)
    }

    @Test
    fun `DocumentMetadata 는 라운드트립 후 byte 일치한다`() {
        val original = DocumentMetadata(
            displayName = "Round-trip Doc",
            createdAt = Instant.parse("2026-05-03T00:45:11Z"),
            modifiedAt = Instant.parse("2026-05-03T18:30:00Z")
        )

        val firstEncoding = json.encodeToString(DocumentMetadata.serializer(), original)
        val decoded = json.decodeFromString(DocumentMetadata.serializer(), firstEncoding)
        val secondEncoding = json.encodeToString(DocumentMetadata.serializer(), decoded)

        // round-trip = 직렬화 → 역직렬화 → 직렬화 = 동일 byte (deterministic)
        assertThat(secondEncoding).isEqualTo(firstEncoding)
    }

    // ============================================================
    // AC #2 — JSON wire format = ISO-8601 UTC string snapshot
    // ============================================================

    @Test
    fun `Instant 는 ISO-8601 UTC string 으로 wire format 직렬화된다`() {
        val createdAt = Instant.parse("2026-05-03T00:45:11Z")
        val metadata = DocumentMetadata(
            displayName = null,
            createdAt = createdAt,
            modifiedAt = null
        )

        val encoded = json.encodeToString(DocumentMetadata.serializer(), metadata)
        val tree = Json.parseToJsonElement(encoded).jsonObject

        // wire format = ISO-8601 UTC string (예: "2026-05-03T00:45:11Z")
        // 객체 wrapper 가 아닌 raw string (PrimitiveKind.STRING descriptor 봉인)
        val createdAtElement = tree["createdAt"]
        assertThat(createdAtElement).isInstanceOf(JsonPrimitive::class.java)
        assertThat((createdAtElement as JsonPrimitive).isString).isTrue()
        assertThat(createdAtElement.content).isEqualTo("2026-05-03T00:45:11Z")
    }

    @Test
    fun `Instant 는 nano-second 정밀도를 ISO-8601 형식으로 보존한다`() {
        // Instant.toString() 은 nano-second precision 을 ISO-8601 fractional second 로 출력
        val withNanos = Instant.parse("2026-05-03T00:45:11.123456789Z")
        val metadata = DocumentMetadata(createdAt = withNanos)

        val encoded = json.encodeToString(DocumentMetadata.serializer(), metadata)
        val tree = Json.parseToJsonElement(encoded).jsonObject
        val createdAtString = tree["createdAt"]?.jsonPrimitive?.content

        // ISO-8601 fractional second 보존 — Instant.toString() 의 자연 출력
        assertThat(createdAtString).isEqualTo("2026-05-03T00:45:11.123456789Z")

        // 역직렬화 후 동일 Instant 보존
        val decoded = json.decodeFromString(DocumentMetadata.serializer(), encoded)
        assertThat(decoded.createdAt).isEqualTo(withNanos)
    }

    // ============================================================
    // AC #3 — null timestamps 처리 매트릭스 (kotlinx.serialization 의 default 동작)
    // ============================================================

    @Test
    fun `null timestamps 는 encodeDefaults 정책에 따라 명시적으로 인코딩된다`() {
        // createDefaultJson 은 encodeDefaults = true → 모든 default 가 명시적으로 출력됨.
        // null 도 default 값이지만 명시적으로 "null" 로 인코딩됨 (forward compat).
        val metadata = DocumentMetadata(
            displayName = null,
            createdAt = null,
            modifiedAt = null
        )

        val encoded = json.encodeToString(DocumentMetadata.serializer(), metadata)
        val tree = Json.parseToJsonElement(encoded).jsonObject

        // encodeDefaults = true 정책 — null 필드도 명시적으로 직렬화 (키 부재 ≠ 키 + null)
        assertThat(tree).containsKey("displayName")
        assertThat(tree).containsKey("createdAt")
        assertThat(tree).containsKey("modifiedAt")
        // 각 필드는 JsonNull 로 인코딩됨
        assertThat(tree["displayName"]).isEqualTo(JsonNull)
        assertThat(tree["createdAt"]).isEqualTo(JsonNull)
        assertThat(tree["modifiedAt"]).isEqualTo(JsonNull)
    }

    @Test
    fun `null timestamps 라운드트립 후 null 보존한다`() {
        val original = DocumentMetadata(
            displayName = null,
            createdAt = null,
            modifiedAt = null
        )

        val encoded = json.encodeToString(DocumentMetadata.serializer(), original)
        val decoded = json.decodeFromString(DocumentMetadata.serializer(), encoded)

        assertThat(decoded.displayName).isNull()
        assertThat(decoded.createdAt).isNull()
        assertThat(decoded.modifiedAt).isNull()
        assertThat(decoded).isEqualTo(original)
    }

    @Test
    fun `displayName 만 설정하고 timestamps 는 null 일 때 round-trip 정상`() {
        val original = DocumentMetadata(
            displayName = "Untitled",
            createdAt = null,
            modifiedAt = null
        )

        val encoded = json.encodeToString(DocumentMetadata.serializer(), original)
        val decoded = json.decodeFromString(DocumentMetadata.serializer(), encoded)

        assertThat(decoded.displayName).isEqualTo("Untitled")
        assertThat(decoded.createdAt).isNull()
        assertThat(decoded.modifiedAt).isNull()
    }

    @Test
    fun `timestamps 만 설정하고 displayName 은 null 일 때 round-trip 정상`() {
        val createdAt = Instant.parse("2026-05-03T00:45:11Z")
        val modifiedAt = Instant.parse("2026-05-03T01:00:00Z")
        val original = DocumentMetadata(
            displayName = null,
            createdAt = createdAt,
            modifiedAt = modifiedAt
        )

        val encoded = json.encodeToString(DocumentMetadata.serializer(), original)
        val decoded = json.decodeFromString(DocumentMetadata.serializer(), encoded)

        assertThat(decoded.displayName).isNull()
        assertThat(decoded.createdAt).isEqualTo(createdAt)
        assertThat(decoded.modifiedAt).isEqualTo(modifiedAt)
    }

    // ============================================================
    // AC #4 — Document.metadata = null 일 때 round-trip 정상
    // ============================================================

    @Test
    fun `Document metadata 가 null 일 때 라운드트립 정상 동작한다`() {
        val original = createDocument(metadata = null)

        val encoded = json.encodeToString(Document.serializer(), original)
        val decoded = json.decodeFromString(Document.serializer(), encoded)

        // metadata 자체가 null 로 보존
        assertThat(decoded.metadata).isNull()
        assertThat(decoded.id).isEqualTo(original.id)
    }

    @Test
    fun `Document metadata 가 null 일 때 wire format 에 명시적 null 포함된다`() {
        val original = createDocument(metadata = null)

        val encoded = json.encodeToString(Document.serializer(), original)
        val tree = Json.parseToJsonElement(encoded).jsonObject

        // encodeDefaults = true 정책 — Document.metadata default = null 도 명시적 인코딩.
        // (Document.metadata 자체가 nullable 이므로, null 일 때도 키는 존재하고 값은 JsonNull)
        assertThat(tree).containsKey("metadata")
        assertThat(tree["metadata"]).isEqualTo(JsonNull)
    }

    @Test
    fun `Document metadata 가 null 인 wire format 을 역직렬화하면 metadata 가 null 이다`() {
        // forward compat — 외부 wire format 이 metadata = null 또는 metadata 키 부재 일 때
        // 모두 정상 역직렬화 (kotlinx.serialization 의 nullable + ignoreUnknownKeys 자연 흡수)
        val original = createDocument(metadata = null)
        val encoded = json.encodeToString(Document.serializer(), original)

        val decoded = json.decodeFromString(Document.serializer(), encoded)
        assertThat(decoded.metadata).isNull()
    }

    // ============================================================
    // 추가 — DocumentMetadata 가 v2 Document 안 embedded 시 자연 흡수
    // ============================================================

    @Test
    fun `Document 안 embedded DocumentMetadata 가 라운드트립 후 동일하다`() {
        val createdAt = Instant.parse("2026-05-03T00:45:11Z")
        val modifiedAt = Instant.parse("2026-05-03T18:30:00Z")
        val metadata = DocumentMetadata(
            displayName = "통합 Round-trip 검증 Doc",
            createdAt = createdAt,
            modifiedAt = modifiedAt
        )
        val original = createDocument(metadata = metadata)

        val firstEncoding = json.encodeToString(Document.serializer(), original)
        val decoded = json.decodeFromString(Document.serializer(), firstEncoding)
        val secondEncoding = json.encodeToString(Document.serializer(), decoded)

        // byte 일치 round-trip — Stage 2 의 polymorphism + Stage 3 의 Instant 가 함께
        // 자연 흡수됨을 봉인
        assertThat(secondEncoding).isEqualTo(firstEncoding)

        // metadata 모델 동등성 — Document 외피 안에서도 Instant 정밀도 보존
        assertThat(decoded.metadata).isNotNull()
        assertThat(decoded.metadata?.displayName).isEqualTo("통합 Round-trip 검증 Doc")
        assertThat(decoded.metadata?.createdAt).isEqualTo(createdAt)
        assertThat(decoded.metadata?.modifiedAt).isEqualTo(modifiedAt)
    }

    @Test
    fun `Document metadata 안 createdAt 는 ISO-8601 UTC string 으로 wire format 직렬화된다`() {
        // AC #2 의 Document 외피 버전 — embedded 시에도 Stage 6 의 KSerializer 가 그대로 동작
        val createdAt = Instant.parse("2026-05-03T00:45:11Z")
        val metadata = DocumentMetadata(
            displayName = null,
            createdAt = createdAt,
            modifiedAt = null
        )
        val original = createDocument(metadata = metadata)

        val encoded = json.encodeToString(Document.serializer(), original)
        val tree = Json.parseToJsonElement(encoded).jsonObject

        // metadata 객체 추출 → createdAt wire format 검증
        val metadataTree = tree["metadata"] as JsonObject
        val createdAtElement = metadataTree["createdAt"] as JsonPrimitive
        assertThat(createdAtElement.isString).isTrue()
        assertThat(createdAtElement.content).isEqualTo("2026-05-03T00:45:11Z")
    }

    // ============================================================
    // private helpers
    // ============================================================

    /**
     * 단순 1-page Document 생성 — DocumentMetadata 검증 외 invariant 자연 만족.
     */
    private fun createDocument(metadata: DocumentMetadata?): Document {
        val run = Run(
            id = RunId("run-meta-1"),
            text = "metadata test",
            format = TextFormat()
        )
        val paragraph = Paragraph(
            id = ParagraphId("para-meta-1"),
            format = ParagraphFormat(),
            runs = listOf(run)
        )
        val page = PermanentPage(
            id = PageId("page-meta-1"),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        return Document(
            id = DocumentId("doc-meta-1"),
            pages = listOf(page),
            metadata = metadata
        )
    }
}
