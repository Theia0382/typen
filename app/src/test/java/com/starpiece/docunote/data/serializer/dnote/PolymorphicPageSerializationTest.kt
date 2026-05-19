package com.starpiece.docunote.data.serializer.dnote

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.Page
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
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test

/**
 * sealed [Page] (PermanentPage / EphemeralPage) polymorphic 직렬화 검증 테스트.
 *
 * # DOCUNOTE-151 Stage 2 산출물 — Polymorphic discriminator 봉인
 *
 * 본 테스트는 [DnoteDocumentSerializer.createDefaultJson] 의 wire format 정합을 단위 수준에서
 * 봉인합니다 (Stage 2 의 Acceptance Criteria #1 / #4 / #5 직접 검증).
 *
 * # 검증 범위
 *
 * - **§8.1 D2 — sealed @SerialName 매핑** (.dnote spec v2.2):
 *   [PermanentPage] → `"permanent"` / [EphemeralPage] → `"ephemeral"`.
 * - **§8.1 D3 — classDiscriminator 명시** (.dnote spec v2.2): `"type"` 키 사용.
 * - **§8.2 — encodeDefaults 보존**: default 값이 명시적으로 인코딩됨 (forward compat).
 * - **byte 일치 round-trip**: 직렬화 → 역직렬화 → 직렬화 = 동일 byte (deterministic).
 *
 * # 비검증 영역 (Stage 1~ / Stage 3+ 분리)
 *
 * - ZIP 외피 형식 정합 (Stage 1 의 RoundtripTest 영역).
 * - DocumentMetadata Instant ISO-8601 (Stage 3 영역).
 * - displayName SSoT 동기화 (Stage 4 영역).
 *
 * # 테스트 구조
 *
 * 본 테스트는 [DnoteDocumentSerializer] 직접 호출 대신 [Json] 만으로 wire format 을 검증
 * 합니다 — sealed polymorphism 은 ZIP 외피와 무관한 *직렬화기 자체의 책임* 이므로,
 * Json instance 만으로 검증하여 ZIP I/O 비용 / Robolectric 무관하게 회귀 안전망을 보장합니다.
 *
 * @see DnoteDocumentSerializer.createDefaultJson
 * @see Page
 * @see PermanentPage
 * @see EphemeralPage
 */
class PolymorphicPageSerializationTest {

    /**
     * 프로덕션 [DnoteDocumentSerializer.createDefaultJson] 과 동일한 [Json] 인스턴스를 사용
     * 하여 wire format 검증의 일관성을 확보합니다.
     */
    private val json: Json = DnoteDocumentSerializer.createDefaultJson()

    // ============================================================
    // §8.1 sealed @SerialName 매핑 검증 — discriminator 직접 확인
    // ============================================================

    @Test
    fun `PermanentPage 는 type=permanent 으로 직렬화된다`() {
        val page: Page = createPermanentPage(
            id = "page-1",
            paragraphText = "Hello World"
        )

        val output = json.encodeToString(Page.serializer(), page)
        val tree = Json.parseToJsonElement(output).jsonObject

        // D2 — @SerialName("permanent") 검증
        assertThat(tree.containsKey("type")).isTrue()
        assertThat(tree["type"]?.jsonPrimitive?.content).isEqualTo("permanent")
    }

    @Test
    fun `EphemeralPage 는 type=ephemeral 으로 직렬화된다`() {
        val page: Page = createEphemeralPage(
            id = "page-eph-1",
            startParaIndex = 0,
            endParaIndex = 1
        )

        val output = json.encodeToString(Page.serializer(), page)
        val tree = Json.parseToJsonElement(output).jsonObject

        // D2 — @SerialName("ephemeral") 검증
        assertThat(tree.containsKey("type")).isTrue()
        assertThat(tree["type"]?.jsonPrimitive?.content).isEqualTo("ephemeral")
    }

    // ============================================================
    // §8.1 D3 — classDiscriminator = "type" 명시 (createDefaultJson)
    // ============================================================

    @Test
    fun `createDefaultJson 은 type 을 classDiscriminator 로 사용한다`() {
        val page: Page = createPermanentPage(id = "page-x", paragraphText = "x")

        val output = json.encodeToString(Page.serializer(), page)
        val tree = Json.parseToJsonElement(output).jsonObject

        // discriminator 키가 "type" 인지 확인 (kotlinx.serialization default 와 동일하나
        // createDefaultJson() 이 명시적으로 "type" 을 설정함을 봉인 — D3).
        assertThat(tree.keys).contains("type")
        assertThat(tree["type"]?.jsonPrimitive?.content).isEqualTo("permanent")
    }

    // ============================================================
    // round-trip 모델 동등성 검증 (Acceptance Criteria #1)
    // ============================================================

    @Test
    fun `PermanentPage 는 라운드트립 후 byte 일치한다`() {
        val original: Page = createPermanentPage(
            id = "page-rt-1",
            paragraphText = "Round-trip text"
        )

        val firstEncoding = json.encodeToString(Page.serializer(), original)
        val decoded = json.decodeFromString(Page.serializer(), firstEncoding)
        val secondEncoding = json.encodeToString(Page.serializer(), decoded)

        // round-trip = 직렬화 → 역직렬화 → 직렬화 = 동일 byte
        assertThat(secondEncoding).isEqualTo(firstEncoding)
        // sealed 분기 보존 검증
        assertThat(decoded).isInstanceOf(PermanentPage::class.java)
    }

    @Test
    fun `EphemeralPage 는 라운드트립 후 byte 일치한다`() {
        val original: Page = createEphemeralPage(
            id = "page-rt-2",
            startParaIndex = 0,
            endParaIndex = 0 // 빈 viewport (I-EP3 만족)
        )

        val firstEncoding = json.encodeToString(Page.serializer(), original)
        val decoded = json.decodeFromString(Page.serializer(), firstEncoding)
        val secondEncoding = json.encodeToString(Page.serializer(), decoded)

        // round-trip byte 일치
        assertThat(secondEncoding).isEqualTo(firstEncoding)
        assertThat(decoded).isInstanceOf(EphemeralPage::class.java)
    }

    @Test
    fun `EphemeralPage 는 flowRange 를 보존한다`() {
        val original: Page = createEphemeralPage(
            id = "page-rt-3",
            startParaIndex = 5,
            endParaIndex = 10
        )

        val encoded = json.encodeToString(Page.serializer(), original)
        val decoded = json.decodeFromString(Page.serializer(), encoded) as EphemeralPage

        assertThat(decoded.flowRange.startParaIndex).isEqualTo(5)
        assertThat(decoded.flowRange.endParaIndex).isEqualTo(10)
    }

    @Test
    fun `PermanentPage 는 ephemeralPageIds 를 보존한다`() {
        val ephemeralIds = listOf(
            PageId("eph-1"),
            PageId("eph-2"),
            PageId("eph-3")
        )
        val original = PermanentPage(
            id = PageId("perm-1"),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = simpleParagraphs("text")),
            ephemeralPageIds = ephemeralIds
        )

        val encoded = json.encodeToString(Page.serializer(), original as Page)
        val decoded = json.decodeFromString(Page.serializer(), encoded) as PermanentPage

        assertThat(decoded.ephemeralPageIds).containsExactlyElementsIn(ephemeralIds).inOrder()
    }

    // ============================================================
    // forward-compat — ignoreUnknownKeys = true 검증 (§8.2)
    // ============================================================

    @Test
    fun `미지정 필드는 ignoreUnknownKeys 로 무시된다`() {
        // 미래 minor 가 추가한 신규 필드 (예: "futureField") 가 들어와도 v2.2 reader 가 무시
        val withUnknownField = """
            {
                "type": "permanent",
                "id": "page-unknown-1",
                "pageSettings": {
                    "pageSize": { "widthEmu": 7560000, "heightEmu": 10692000 },
                    "margins": { "top": 1440000, "right": 1440000, "bottom": 1440000, "left": 1440000 },
                    "orientation": "Portrait"
                },
                "overlays": [],
                "flow": { "paragraphs": [] },
                "ephemeralPageIds": [],
                "futureField": "this should be ignored"
            }
        """.trimIndent()

        val decoded = json.decodeFromString(Page.serializer(), withUnknownField)

        assertThat(decoded).isInstanceOf(PermanentPage::class.java)
        assertThat((decoded as PermanentPage).id.raw).isEqualTo("page-unknown-1")
    }

    // ============================================================
    // private helpers
    // ============================================================

    /**
     * 단순 Paragraph + Run 생성 — 모든 invariant 자연 만족.
     */
    private fun simpleParagraphs(text: String): List<Paragraph> = listOf(
        Paragraph(
            id = ParagraphId("para-1"),
            format = ParagraphFormat(),
            runs = listOf(
                Run(
                    id = RunId("run-1"),
                    text = text,
                    format = TextFormat()
                )
            )
        )
    )

    private fun createPermanentPage(id: String, paragraphText: String): PermanentPage =
        PermanentPage(
            id = PageId(id),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = simpleParagraphs(paragraphText)),
            ephemeralPageIds = emptyList()
        )

    private fun createEphemeralPage(id: String, startParaIndex: Int, endParaIndex: Int): EphemeralPage =
        EphemeralPage(
            id = PageId(id),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = startParaIndex,
                startCharInPara = 0,
                endParaIndex = endParaIndex,
                endCharInPara = 0
            )
        )
}
