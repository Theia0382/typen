package com.starpiece.docunote.data.serializer.dnote

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.version.DnoteFormatVersion
import com.starpiece.docunote.domain.exception.UnsupportedFormatVersionException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * [DnoteDocumentSerializer] schemaVersion / formatVersion **loose 검증** 테스트
 * (DOCUNOTE-151 Stage 6 — D10 / Acceptance Criteria #1, #2).
 *
 * # 검증 정책 (Loose, Major 일치 — D10)
 *
 * .dnote spec v2.3 §8.2~§8.3 의 호환성 정책을 봉인합니다 (DOCUNOTE-152 Iter 1 Stage 4
 * 에서 reader CURRENT 2.1 → 2.3 minor bump — Loose Major 정책 동일):
 *
 * - reader v2.3 + file v1.x (major = 1) → [UnsupportedFormatVersionException]
 * - reader v2.3 + file v2.99 (major = 2, minor = 99) → 정상 로드 (loose)
 * - reader v2.3 + file v3.0 (major = 3) → [UnsupportedFormatVersionException]
 *
 * 검증의 단일 진실 공급원은 `manifest.formatVersion` 입니다. `document.json` 의
 * `schemaVersion` 필드 (informational) 는 별도 검증을 수행하지 않으며
 * `ignoreUnknownKeys = true` 로 자동 흡수됩니다 — 본 정책은 별도 [ForwardCompatTest]
 * 에서 봉인.
 *
 * # 검증 매트릭스 (Acceptance Criteria 매핑)
 *
 * | Test | reader | file (formatVersion) | Expected |
 * |------|--------|----------------------|----------|
 * | major=1 거부 | v2.3 | "1.0" | [UnsupportedFormatVersionException] |
 * | major=1 minor 차이 거부 | v2.3 | "1.99" | [UnsupportedFormatVersionException] |
 * | 같은 major loose | v2.3 | "2.0" | 정상 로드 |
 * | minor=99 loose | v2.3 | "2.99" | 정상 로드 |
 * | major=3 거부 | v2.3 | "3.0" | [UnsupportedFormatVersionException] |
 * | major=3 minor 차이 거부 | v2.3 | "3.7" | [UnsupportedFormatVersionException] |
 *
 * # 테스트 정책
 *
 * production [DnoteDocumentSerializer] 가 valid v2 .dnote 를 직렬화한 뒤,
 * manifest.json 의 `formatVersion` 필드만 rewrite 한 ZIP 을 deserialize 시도하여
 * 정책을 검증합니다 (다른 entry 와 체크섬은 변경하지 않음).
 *
 * @see DnoteDocumentSerializer
 * @see DnoteFormatVersion
 * @see UnsupportedFormatVersionException
 */
class SchemaVersionLooseTest {

    private val serializer = DnoteDocumentSerializer()

    /** manifest.json rewrite 용 Json (정렬 무관, encodeDefaults 보존). */
    private val rebuildJson = Json {
        prettyPrint = false
        encodeDefaults = true
    }

    // ============================================================
    // 헬퍼: ZIP entry 추출 / 재구성 / formatVersion rewrite
    // ============================================================

    private data class EntryRaw(
        val name: String,
        val method: Int,
        val content: ByteArray,
    )

    private fun buildSampleDnote(): ByteArray {
        val out = ByteArrayOutputStream()
        serializer.serialize(Document.createEmpty(), out)
        return out.toByteArray()
    }

    private fun readAllRawEntries(zipBytes: ByteArray): List<EntryRaw> {
        val out = mutableListOf<EntryRaw>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zin ->
            var e = zin.nextEntry
            while (e != null) {
                out += EntryRaw(e.name, e.method, zin.readBytes())
                zin.closeEntry()
                e = zin.nextEntry
            }
        }
        return out
    }

    private fun rebuildZip(entries: List<EntryRaw>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zout ->
            entries.forEach { raw ->
                val entry = ZipEntry(raw.name).apply {
                    method = raw.method
                    if (raw.method == ZipEntry.STORED) {
                        size = raw.content.size.toLong()
                        compressedSize = raw.content.size.toLong()
                        crc = CRC32().apply { update(raw.content) }.value
                    }
                }
                zout.putNextEntry(entry)
                zout.write(raw.content)
                zout.closeEntry()
            }
            zout.finish()
        }
        return baos.toByteArray()
    }

    /**
     * 정상 .dnote 의 manifest.formatVersion 만 [versionString] 으로 교체합니다.
     * 다른 필드 / parts / 체크섬 은 그대로 유지 (V*Test 패턴 일치).
     */
    private fun rewriteFormatVersion(
        originalZipBytes: ByteArray,
        versionString: String,
    ): ByteArray {
        val entries = readAllRawEntries(originalZipBytes).map { raw ->
            if (raw.name == DnoteFormat.MANIFEST_ENTRY_NAME) {
                val original = rebuildJson.parseToJsonElement(
                    raw.content.toString(Charsets.UTF_8),
                ).jsonObject
                val transformed: JsonObject = buildJsonObject {
                    original.entries.forEach { (k, v) ->
                        if (k == "formatVersion") put("formatVersion", JsonPrimitive(versionString))
                        else put(k, v)
                    }
                }
                raw.copy(
                    content = rebuildJson.encodeToString(JsonObject.serializer(), transformed)
                        .toByteArray(Charsets.UTF_8),
                )
            } else {
                raw
            }
        }
        return rebuildZip(entries)
    }

    // ============================================================
    // major = 1 거부 (v2.3 reader 가 v1.x 파일 거부)
    // ============================================================

    @Test
    fun `v2_3 reader 가 v1_0 파일 (major=1) 로드 시 UnsupportedFormatVersionException`() {
        // Given: 정상 v2 .dnote 의 formatVersion 만 1.0 으로 rewrite
        val original = buildSampleDnote()
        val tampered = rewriteFormatVersion(original, "1.0")

        // When
        val ex = runCatching {
            serializer.deserialize(ByteArrayInputStream(tampered))
        }.exceptionOrNull()

        // Then — Major 불일치 (reader = 2, file = 1) → 거부
        assertThat(ex).isInstanceOf(UnsupportedFormatVersionException::class.java)
        val versionEx = ex as UnsupportedFormatVersionException
        assertThat(versionEx.requiredMajor).isEqualTo(DnoteFormatVersion.CURRENT.major)
        assertThat(versionEx.actualVersion).isEqualTo(DnoteFormatVersion(1, 0))
    }

    @Test
    fun `v2_3 reader 가 v1_99 파일 (major=1, minor=99) 로드 시 UnsupportedFormatVersionException`() {
        // Given: file minor 가 매우 커도 major 가 다르면 거부 (Loose policy 의 strict 면)
        val original = buildSampleDnote()
        val tampered = rewriteFormatVersion(original, "1.99")

        // When
        val ex = runCatching {
            serializer.deserialize(ByteArrayInputStream(tampered))
        }.exceptionOrNull()

        // Then
        assertThat(ex).isInstanceOf(UnsupportedFormatVersionException::class.java)
        val versionEx = ex as UnsupportedFormatVersionException
        assertThat(versionEx.actualVersion).isEqualTo(DnoteFormatVersion(1, 99))
    }

    // ============================================================
    // 같은 major loose 통과 (v2.x 영역 안)
    // ============================================================

    @Test
    fun `v2_3 reader 가 v2_0 파일 (major=2, minor=0) 로드 시 정상 (loose)`() {
        // Given: 같은 major 안에서 minor 가 작아도 정상 로드
        val original = buildSampleDnote()
        val tampered = rewriteFormatVersion(original, "2.0")

        // When
        val restored = serializer.deserialize(ByteArrayInputStream(tampered))

        // Then — loose: 같은 major → 정상 로드
        assertThat(restored.pages).hasSize(1)
    }

    @Test
    fun `v2_3 reader 가 v2_99 파일 (major=2, minor=99) 로드 시 정상 (loose)`() {
        // Given: 같은 major 안에서 minor 가 매우 커도 정상 로드 (forward compat)
        val original = buildSampleDnote()
        val tampered = rewriteFormatVersion(original, "2.99")

        // When
        val restored = serializer.deserialize(ByteArrayInputStream(tampered))

        // Then — loose: 같은 major → 정상 로드 (Acceptance Criteria #2)
        assertThat(restored.pages).hasSize(1)
    }

    // ============================================================
    // major = 3 거부 (v2.3 reader 가 미래 v3.x 파일 거부)
    // ============================================================

    @Test
    fun `v2_3 reader 가 v3_0 파일 (major=3) 로드 시 UnsupportedFormatVersionException`() {
        // Given: 미래 v3 형식은 v2 reader 가 거부 (breaking change)
        val original = buildSampleDnote()
        val tampered = rewriteFormatVersion(original, "3.0")

        // When
        val ex = runCatching {
            serializer.deserialize(ByteArrayInputStream(tampered))
        }.exceptionOrNull()

        // Then
        assertThat(ex).isInstanceOf(UnsupportedFormatVersionException::class.java)
        val versionEx = ex as UnsupportedFormatVersionException
        assertThat(versionEx.requiredMajor).isEqualTo(DnoteFormatVersion.CURRENT.major)
        assertThat(versionEx.actualVersion).isEqualTo(DnoteFormatVersion(3, 0))
    }

    @Test
    fun `v2_3 reader 가 v3_7 파일 (major=3, minor=7) 로드 시 UnsupportedFormatVersionException`() {
        // Given: major 차이는 minor 와 무관하게 거부
        val original = buildSampleDnote()
        val tampered = rewriteFormatVersion(original, "3.7")

        // When
        val ex = runCatching {
            serializer.deserialize(ByteArrayInputStream(tampered))
        }.exceptionOrNull()

        // Then
        assertThat(ex).isInstanceOf(UnsupportedFormatVersionException::class.java)
        val versionEx = ex as UnsupportedFormatVersionException
        assertThat(versionEx.actualVersion).isEqualTo(DnoteFormatVersion(3, 7))
    }

    // ============================================================
    // 현재 reader version 안정성 검증 (회귀 가드)
    // ============================================================

    @Test
    fun `DnoteFormatVersion_CURRENT 가 v2_4 임을 확인 (회귀 가드)`() {
        // 본 테스트의 매트릭스는 reader = v2.x 가정 위에서 설계됨 (Loose Major 정책 — minor
        // 변동은 본 매트릭스 영향 없음). 매트릭스 자체는 minor 무관 (v2.x reader 가 v1.x /
        // v3.x 거부 + v2.x loose 흡수) 이므로 minor bump 마다 매트릭스 재설계 불필요.
        // 단, 회귀 가드 값은 CURRENT 와 정합 유지.
        // (DOCUNOTE-152 Iter 1 Stage 4 — DnoteFormatVersion 2.1 → 2.3 minor bump,
        //  D9: char-level FlowRange 4 필드 wire format 도입)
        // (DOCUNOTE-163 Phase 5 Stage 15 — DnoteFormatVersion 2.3 → 2.4 minor bump,
        //  RectEMU / PointEMU wire format Int → Long 표기 정합)
        assertThat(DnoteFormatVersion.CURRENT).isEqualTo(DnoteFormatVersion(2, 4))
    }
}
