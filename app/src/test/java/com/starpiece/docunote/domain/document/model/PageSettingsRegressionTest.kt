package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.domain.layout.model.MarginPreset
import com.starpiece.docunote.domain.layout.model.PageSizePreset
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * PageSettings 회귀 테스트 (DOCUNOTE-99 Stage 1, D12 옵션 B)
 *
 * 검증 범위:
 * - **PS-1**: A4 EMU 기본값 (`pageWidth = 7,560,000`, `pageHeight = 10,692,000`)
 * - **PS-2**: PageSizePreset.A4 / A5 EMU 동기 보정
 * - **PS-3**: 기존 .dnote (구 EMU) 로드 시 manifest 값 보존 (호환성 정책 §12.3)
 * - **PS-4**: 새 문서 생성 시 보정된 기본값 사용
 *
 * 호환성 정책 (§12.3):
 * `encodeDefaults = true` 로 인해 기존 .dnote 파일은 11,906,000 / 16,838,000 을 명시적으로
 * 직렬화한 상태이므로, 로드 시 그대로 보존된다 (default 적용 안 됨).
 * 새로 생성하는 Document → 보정된 7,560,000 / 10,692,000 EMU 적용.
 *
 * @see PageSettings
 * @see PageSizePreset
 */
class PageSettingsRegressionTest : BaseTest() {

    /**
     * **PS-1**: A4 EMU 기본값 검증
     *
     * DOCUNOTE-99 Stage 1 보정값:
     * - pageWidth  = 7,560,000  (210mm × 36,000)
     * - pageHeight = 10,692,000 (297mm × 36,000)
     */
    @Test
    fun `PS-1 PageSettings default has corrected ISO 216 A4 EMU`() {
        val settings = PageSettings()

        assertEquals(
            "PS-1: pageWidth must equal ISO 216 A4 (210mm = 7,560,000 EMU)",
            7_560_000,
            settings.pageWidth
        )
        assertEquals(
            "PS-1: pageHeight must equal ISO 216 A4 (297mm = 10,692,000 EMU)",
            10_692_000,
            settings.pageHeight
        )
    }

    /**
     * **PS-1 보강**: 보정 전 (v0.x) EMU 값과 명확히 다름을 확인
     *
     * 회귀 방지: 추후 누군가 기본값을 11,906,000 으로 되돌리는 것을 차단.
     */
    @Test
    fun `PS-1 PageSettings default must NOT use legacy v0_x EMU`() {
        val settings = PageSettings()

        assertNotEquals(
            "PS-1: legacy 11,906,000 EMU must be replaced with ISO 216 (7,560,000)",
            11_906_000,
            settings.pageWidth
        )
        assertNotEquals(
            "PS-1: legacy 16,838,000 EMU must be replaced with ISO 216 (10,692,000)",
            16_838_000,
            settings.pageHeight
        )
    }

    /**
     * **PS-2**: PageSettings 의 default preset 이 PageSizePreset.A4 와 EMU 일치
     *
     * 두 SSoT (PageSettings 기본값 vs PageSizePreset.A4) 의 정합성 검증.
     */
    @Test
    fun `PS-2 PageSettings default EMU matches PageSizePreset_A4`() {
        val settings = PageSettings()

        assertEquals(
            "PS-2: PageSettings.pageWidth must equal PageSizePreset.A4.widthEMU",
            PageSizePreset.A4.widthEMU,
            settings.pageWidth
        )
        assertEquals(
            "PS-2: PageSettings.pageHeight must equal PageSizePreset.A4.heightEMU",
            PageSizePreset.A4.heightEMU,
            settings.pageHeight
        )
    }

    /**
     * **PS-3**: 기존 .dnote (구 EMU 11,906,000 명시) 역직렬화 시 manifest 값 보존
     *
     * 호환성 정책 (§12.3): `encodeDefaults = true` 로 인해 기존 파일은 명시적으로
     * 11,906,000 을 인코딩한 상태이므로 default 가 적용되지 않고 그대로 로드되어야 함.
     */
    @Test
    fun `PS-3 legacy dnote with explicit 11_906_000 EMU is preserved on load`() {
        val json = DnoteDocumentSerializer.createDefaultJson()

        // 구 EMU 값을 명시적으로 인코딩한 JSON
        val legacyJson = """
            {
              "pageWidth": 11906000,
              "pageHeight": 16838000,
              "marginTop": 1440000,
              "marginBottom": 1440000,
              "marginLeft": 1440000,
              "marginRight": 1440000,
              "orientation": "PORTRAIT",
              "preset": "A4",
              "marginPreset": "NORMAL"
            }
        """.trimIndent()

        val loaded = json.decodeFromString<PageSettings>(legacyJson)

        assertEquals(
            "PS-3: legacy pageWidth 11_906_000 must be preserved (compatibility §12.3)",
            11_906_000,
            loaded.pageWidth
        )
        assertEquals(
            "PS-3: legacy pageHeight 16_838_000 must be preserved (compatibility §12.3)",
            16_838_000,
            loaded.pageHeight
        )
    }

    /**
     * **PS-4**: 새 문서 생성 시 (default constructor) 보정된 기본값 적용
     *
     * 새로 생성된 PageSettings 를 직렬화 → 역직렬화 했을 때 보정된 값이 보존되어야 함.
     */
    @Test
    fun `PS-4 newly created PageSettings uses corrected EMU after roundtrip`() {
        val json = DnoteDocumentSerializer.createDefaultJson()

        val original = PageSettings()
        val encoded = json.encodeToString(original)
        val decoded = json.decodeFromString<PageSettings>(encoded)

        assertEquals(
            "PS-4: new PageSettings → roundtrip → pageWidth must remain 7,560,000",
            7_560_000,
            decoded.pageWidth
        )
        assertEquals(
            "PS-4: new PageSettings → roundtrip → pageHeight must remain 10,692,000",
            10_692_000,
            decoded.pageHeight
        )
        assertEquals(
            "PS-4: PageSettings full equality must hold across roundtrip",
            original,
            decoded
        )
    }

    /**
     * **PS-4 보강**: encodeDefaults=true 동작 확인 — 새 PageSettings 직렬화 시 보정된 값이
     * JSON 텍스트에 명시적으로 포함되어야 함 (이후 로드 시 호환성 보장).
     */
    @Test
    fun `PS-4 corrected EMU appears explicitly in serialized JSON`() {
        val json = DnoteDocumentSerializer.createDefaultJson()
        val encoded = json.encodeToString(PageSettings())

        assert(encoded.contains("7560000")) {
            "PS-4: serialized JSON must contain 7,560,000 explicitly (encodeDefaults=true). Got: $encoded"
        }
        assert(encoded.contains("10692000")) {
            "PS-4: serialized JSON must contain 10,692,000 explicitly (encodeDefaults=true). Got: $encoded"
        }
    }

    /**
     * **PS-4 추가**: 기본 marginPreset / orientation / preset 보정 후에도 일관성
     */
    @Test
    fun `PS-4 default margin and orientation remain consistent after EMU correction`() {
        val settings = PageSettings()

        assertEquals(PageOrientation.PORTRAIT, settings.orientation)
        assertEquals(PageSizePreset.A4, settings.preset)
        assertEquals(MarginPreset.NORMAL, settings.marginPreset)
    }
}
