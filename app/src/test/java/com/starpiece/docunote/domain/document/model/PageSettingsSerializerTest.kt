package com.starpiece.docunote.domain.document.model

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import kotlinx.serialization.json.Json
import org.junit.Test

/**
 * [PageSettings] wire 마이그레이션 단위 테스트(T5~T8) — 구세대(wire 2.6 이하) `orientation`
 * 키를 흡수해 실효 치수로 정규화하는 [PageSettingsSerializer]/[PageSettings.fromWire] 를
 * 컨테이너(sealed [Page]) 경로로 봉인한다.
 *
 * [json] 은 프로덕션 [DnoteDocumentSerializer.createDefaultJson] 과 동일 인스턴스다
 * (`PolymorphicPageSerializationTest` 와 동일 경로) — sealed polymorphic decode
 * (classDiscriminator="type") 를 지나야 [PageSettings] 가 실제로 어느 [Json] 을 타는지가
 * 프로덕션과 정확히 같다.
 *
 * 오라클은 전부 수기 산출 독립 리터럴이다.
 */
class PageSettingsSerializerTest {

    private val json: Json = DnoteDocumentSerializer.createDefaultJson()

    /**
     * `permanent` 타입 [Page] JSON — `orientation` 은 [orientation] 이 null 이면 키 자체를
     * 생략한다(부재 케이스, T7).
     */
    private fun permanentPageJson(
        widthEmu: Long,
        heightEmu: Long,
        left: Long,
        top: Long,
        right: Long,
        bottom: Long,
        orientation: String?
    ): String {
        val orientationEntry = orientation?.let { "\"orientation\": \"$it\"," } ?: ""
        return """
        {
          "type": "permanent",
          "id": "page-1",
          "pageSettings": {
            $orientationEntry
            "pageSize": { "widthEmu": $widthEmu, "heightEmu": $heightEmu },
            "margins": { "left": $left, "top": $top, "right": $right, "bottom": $bottom }
          },
          "overlays": [],
          "flow": { "paragraphs": [] },
          "ephemeralPageIds": []
        }
        """.trimIndent()
    }

    private fun decodePermanentPage(pageJson: String): PermanentPage =
        json.decodeFromString(Page.serializer(), pageJson) as PermanentPage

    // ===== T5 — A4 + Landscape → 전치 =====

    @Test
    fun `T5 A4 with legacy Landscape orientation key transposes to wide pageSize`() {
        val pageJson = permanentPageJson(
            widthEmu = 7_560_000L, heightEmu = 10_692_000L,
            left = 1_440_000L, top = 1_440_000L, right = 1_440_000L, bottom = 1_440_000L,
            orientation = "Landscape"
        )

        val decoded = decodePermanentPage(pageJson)

        assertWithMessage(
            "구세대 orientation=Landscape 키는 A4 pageSize 를 전치해야 한다 — " +
                "실제=${decoded.pageSettings.pageSize}"
        )
            .that(decoded.pageSettings.pageSize)
            .isEqualTo(PageSize(widthEmu = 10_692_000L, heightEmu = 7_560_000L))
        assertWithMessage("40mm 사방 margins 는 위반이 없어 항등이어야 한다 — 실제=${decoded.pageSettings.margins}")
            .that(decoded.pageSettings.margins)
            .isEqualTo(PageMargins.DEFAULT_40MM)
    }

    // ===== T6 — A5 + 상하 100mm + Landscape → 전치 + clamp =====

    @Test
    fun `T6 A5 with 100mm vertical margins and legacy Landscape clamps after transpose`() {
        val pageJson = permanentPageJson(
            widthEmu = 5_328_000L, heightEmu = 7_560_000L,
            left = 1_440_000L, top = 3_600_000L, right = 1_440_000L, bottom = 3_600_000L,
            orientation = "Landscape"
        )

        val decoded = decodePermanentPage(pageJson)

        assertWithMessage("A5 는 전치되어 (7,560,000, 5,328,000) 이어야 한다 — 실제=${decoded.pageSettings.pageSize}")
            .that(decoded.pageSettings.pageSize)
            .isEqualTo(PageSize(widthEmu = 7_560_000L, heightEmu = 5_328_000L))
        assertWithMessage(
            "전치 후 높이(5,328,000)에서 상하 100mm(3,600,000×2) 는 위반해 " +
                "(5,328,000-1)/2=2,663,999 로 cap 되어야 하고 예외가 없어야 한다 — " +
                "실제=${decoded.pageSettings.margins}"
        )
            .that(decoded.pageSettings.margins)
            .isEqualTo(
                PageMargins(left = 1_440_000L, top = 2_663_999L, right = 1_440_000L, bottom = 2_663_999L)
            )
    }

    // ===== T7 — 멱등 4종 (봉인) =====

    @Test
    fun `T7a legacy Landscape on an already-wide pageSize is identity`() {
        val pageJson = permanentPageJson(
            widthEmu = 10_692_000L, heightEmu = 7_560_000L,
            left = 1_440_000L, top = 1_440_000L, right = 1_440_000L, bottom = 1_440_000L,
            orientation = "Landscape"
        )

        val decoded = decodePermanentPage(pageJson)

        assertThat(decoded.pageSettings.pageSize)
            .isEqualTo(PageSize(widthEmu = 10_692_000L, heightEmu = 7_560_000L))
        assertThat(decoded.pageSettings.margins).isEqualTo(PageMargins.DEFAULT_40MM)
    }

    @Test
    fun `T7b legacy Portrait orientation key is identity`() {
        val pageJson = permanentPageJson(
            widthEmu = 7_560_000L, heightEmu = 10_692_000L,
            left = 1_440_000L, top = 1_440_000L, right = 1_440_000L, bottom = 1_440_000L,
            orientation = "Portrait"
        )

        val decoded = decodePermanentPage(pageJson)

        assertThat(decoded.pageSettings.pageSize).isEqualTo(PageSize.A4)
        assertThat(decoded.pageSettings.margins).isEqualTo(PageMargins.DEFAULT_40MM)
    }

    @Test
    fun `T7c absent orientation key is identity`() {
        val pageJson = permanentPageJson(
            widthEmu = 7_560_000L, heightEmu = 10_692_000L,
            left = 1_440_000L, top = 1_440_000L, right = 1_440_000L, bottom = 1_440_000L,
            orientation = null
        )

        val decoded = decodePermanentPage(pageJson)

        assertThat(decoded.pageSettings.pageSize).isEqualTo(PageSize.A4)
        assertThat(decoded.pageSettings.margins).isEqualTo(PageMargins.DEFAULT_40MM)
    }

    @Test
    fun `T7d unrecognized orientation value is identity`() {
        val pageJson = permanentPageJson(
            widthEmu = 7_560_000L, heightEmu = 10_692_000L,
            left = 1_440_000L, top = 1_440_000L, right = 1_440_000L, bottom = 1_440_000L,
            orientation = "Diagonal"
        )

        val decoded = decodePermanentPage(pageJson)

        assertThat(decoded.pageSettings.pageSize).isEqualTo(PageSize.A4)
        assertThat(decoded.pageSettings.margins).isEqualTo(PageMargins.DEFAULT_40MM)
    }

    // ===== T8 — writer 는 orientation 키를 기록하지 않는다 =====

    @Test
    fun `T8 encoding DEFAULT PageSettings never emits an orientation key`() {
        val encoded = json.encodeToString(PageSettings.serializer(), PageSettings.DEFAULT)

        assertWithMessage("encodeDefaults=true 아래에서도 orientation 키가 새면 안 된다 — 실제=$encoded")
            .that(encoded)
            .doesNotContain("orientation")
        assertThat(encoded).contains("pageSize")
        assertThat(encoded).contains("margins")
    }
}
