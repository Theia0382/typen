package com.starpiece.typen.document.storage.adapter.typen.serializer

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.TypenDocumentSerializer
import kotlinx.serialization.json.Json
import org.junit.Test

/**
 * [PageSettings] wire 마이그레이션 단위 테스트(T5~T8 + followup 회귀 가드 1건 — 전치 전
 * heightEmu 기준 I-P2 위반이 하드 실패가 아니라 전치 후 `clampedTo` 로 흡수됨을 재는
 * 케이스) — 구세대(wire 2.6 이하) `orientation`
 * 키를 흡수해 실효 치수로 정규화하는 `PageSettings.Serializer` · `PageSettings.fromWire`(`internal`)를
 * 컨테이너(sealed [Page]) 경로로 봉인한다.
 *
 * [json] 은 프로덕션 [TypenDocumentSerializer.createDefaultJson] 과 동일 인스턴스다
 * (`PolymorphicPageSerializationTest` 와 동일 경로) — sealed polymorphic decode
 * (classDiscriminator="type") 를 지나야 [PageSettings] 가 실제로 어느 [Json] 을 타는지가
 * 프로덕션과 정확히 같다.
 *
 * 오라클은 전부 수기 산출 독립 리터럴이다.
 */
class PageSettingsSerializerTest {

    private val json: Json = TypenDocumentSerializer.createDefaultJson()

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
            .isEqualTo(PageSize(widthEmu = Emu(10_692_000L), heightEmu = Emu(7_560_000L)))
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
            .isEqualTo(PageSize(widthEmu = Emu(7_560_000L), heightEmu = Emu(5_328_000L)))
        assertWithMessage(
            "전치 후 높이(5,328,000)에서 상하 100mm(3,600,000×2) 는 위반해 " +
                "(5,328,000-1)/2=2,663,999 로 cap 되어야 하고 예외가 없어야 한다 — " +
                "실제=${decoded.pageSettings.margins}"
        )
            .that(decoded.pageSettings.margins)
            .isEqualTo(
                PageMargins(left = Emu(1_440_000L), top = Emu(2_663_999L), right = Emu(1_440_000L), bottom = Emu(2_663_999L))
            )
    }

    // ===== followup — batch 3 fromWire 비항등 경로 회귀 오라클 (전치 전 I-P2 위반) =====

    /**
     * batch 3 이전의 `fromWire` 는 `PageSettings(pageSize = pageSize, margins = margins)
     * .withPageSize(target)` 로, 전치 전 원본 치수로 먼저 인스턴스를 생성했다 — 그 시점의
     * `init` 이 원본(세로) `heightEmu` 기준 I-P2 를 검사하므로, 원본 기준으로 이미 위반인
     * margins 는 전치를 보기도 전에 [DomainInvariantViolation] 을 던져 로드가 하드 실패했다.
     *
     * 본 fixture 는 그 원본 위반 조건을 정확히 겨눈다 — A5 세로(5,328,000 × 7,560,000)에
     * 상하 margin 각 4,000,000 은 합 8,000,000 로 **원본** heightEmu(7,560,000) 를 이미
     * 넘는다(T6 의 3,600,000×2=7,200,000 은 원본 기준 위반이 아니어서 이 회귀를 겨누지
     * 못한다). batch 3 이후 `fromWire` 는 전치 전 인스턴스를 거치지 않고 target(전치 후
     * 7,560,000 × 5,328,000)과 그 target 에 [PageMargins.clampedTo] 로 clamp 한 margins 를
     * 묶어 단일 생성하므로, 이 fixture 도 예외 없이 로드되고 clamp 결과가 target 기준 I-P2
     * 를 만족해야 한다.
     */
    @Test
    fun `fromWire pre-transpose I-P2 violation is absorbed by post-transpose clamp instead of hard failing`() {
        val pageJson = permanentPageJson(
            widthEmu = 5_328_000L, heightEmu = 7_560_000L,
            left = 1_440_000L, top = 4_000_000L, right = 1_440_000L, bottom = 4_000_000L,
            orientation = "Landscape"
        )

        val decoded = decodePermanentPage(pageJson)

        assertWithMessage(
            "A5 는 전치되어 (7,560,000, 5,328,000) 이어야 한다 — 실제=${decoded.pageSettings.pageSize}"
        )
            .that(decoded.pageSettings.pageSize)
            .isEqualTo(PageSize(widthEmu = Emu(7_560_000L), heightEmu = Emu(5_328_000L)))
        assertWithMessage(
            "전치 후 높이(5,328,000)에서 상하 8,000,000(4,000,000×2) 는 위반해 " +
                "(5,328,000-1)/2=2,663,999 로 cap 되어야 하고 예외가 없어야 한다 — " +
                "실제=${decoded.pageSettings.margins}"
        )
            .that(decoded.pageSettings.margins)
            .isEqualTo(
                PageMargins(left = Emu(1_440_000L), top = Emu(2_663_999L), right = Emu(1_440_000L), bottom = Emu(2_663_999L))
            )

        val margins = decoded.pageSettings.margins
        val pageSize = decoded.pageSettings.pageSize
        assertWithMessage(
            "로드 결과는 I-P2(strict less) 를 만족해야 한다 — " +
                "vertical=${margins.top + margins.bottom} vs heightEmu=${pageSize.heightEmu}, " +
                "horizontal=${margins.left + margins.right} vs widthEmu=${pageSize.widthEmu}"
        )
            .that(
                margins.top + margins.bottom < pageSize.heightEmu &&
                    margins.left + margins.right < pageSize.widthEmu
            )
            .isTrue()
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
            .isEqualTo(PageSize(widthEmu = Emu(10_692_000L), heightEmu = Emu(7_560_000L)))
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
