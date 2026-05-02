package com.starpiece.docunote.data.serializer.dnote

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.version.DnoteFormatVersion
import com.starpiece.docunote.domain.exception.CorruptedContainerException
import com.starpiece.docunote.domain.exception.UnsupportedFormatVersionException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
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
 * [DnoteDocumentSerializer] 형식 버전 호환성 테스트 (Planning §5.3, V1~V6).
 *
 * 호환성 정책 (Loose, [com.starpiece.docunote.domain.document.version.DnoteFormatVersion.isCompatibleWith]):
 *  reader.major == file.major 일 때만 호환.
 *
 * 테스트 ID 매핑 (Planning §5.3):
 * - V1: reader 1.0, file 1.0 → 정상
 * - V2: reader 1.0, file 1.5 (더 큰 Minor) → 정상 (Loose)
 * - V3: reader 1.0, file 1.0 (file 이 reader 보다 minor 가 작거나 같은 케이스)
 *       — 현재 reader.minor=0 이므로 더 작은 minor 가 없음.
 *         같은 Major 내 minor 차이 시나리오(0 vs N) 가 통과함을 V2 와 함께 검증.
 *         V3 은 V2 의 보완 케이스로 file=1.99 를 검증.
 * - V4: reader 1.0, file 2.0 (더 큰 Major) → UnsupportedFormatVersionException
 * - V5: 예외 프로퍼티 검증 (requiredMajor / actualVersion 가 정확)
 * - V6: manifest formatVersion 형식 오류 ("v1.0", "1") → CorruptedContainerException
 *       (DnoteFormatVersionSerializer 내부에서 SerializationException 으로 wrap → parseManifest 에서 wrap)
 */
class DnoteDocumentSerializerVersionTest {

    private val serializer = DnoteDocumentSerializer()

    /**
     * 인덴테이션 없는 Json (manifest 재작성용). 정렬 순서는 무관.
     */
    private val rebuildJson = Json {
        prettyPrint = false
        encodeDefaults = true
    }

    // ============================================================
    // 헬퍼
    // ============================================================

    private fun buildSampleDocument(): Document {
        val document = Document()
        val section = Section()
        val paragraph = Paragraph()
        paragraph.addElement(Run(text = "version test"))
        section.addParagraph(paragraph)
        document.addSection(section)
        return document
    }

    private data class EntryRaw(
        val name: String,
        val method: Int,
        val content: ByteArray
    )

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
     * 정상 .dnote 의 manifest.json 에서 [transform] 으로 변경된 새 ZIP 을 생성합니다.
     */
    private fun rewriteManifest(
        originalZipBytes: ByteArray,
        transform: (JsonObject) -> JsonObject
    ): ByteArray {
        val entries = readAllRawEntries(originalZipBytes).map { raw ->
            if (raw.name == DnoteFormat.MANIFEST_ENTRY_NAME) {
                val original = rebuildJson.parseToJsonElement(
                    raw.content.toString(Charsets.UTF_8)
                ).jsonObject
                val transformed = transform(original)
                raw.copy(
                    content = rebuildJson.encodeToString(JsonObject.serializer(), transformed)
                        .toByteArray(Charsets.UTF_8)
                )
            } else raw
        }
        return rebuildZip(entries)
    }

    /** manifest 의 formatVersion 만 [versionString] 으로 교체. */
    private fun rewriteFormatVersion(
        originalZipBytes: ByteArray,
        versionString: String
    ): ByteArray = rewriteManifest(originalZipBytes) { manifest ->
        buildJsonObject {
            manifest.entries.forEach { (k, v) ->
                if (k == "formatVersion") put("formatVersion", JsonPrimitive(versionString))
                else put(k, v)
            }
        }
    }

    /**
     * manifest 에 알 수 없는 part 를 1 개 추가합니다 (V6 보조 케이스).
     */
    private fun appendUnknownPart(
        originalZipBytes: ByteArray,
        partName: String
    ): ByteArray = rewriteManifest(originalZipBytes) { manifest ->
        val newPart = buildJsonObject {
            put("name", JsonPrimitive(partName))
            put("type", JsonPrimitive("application/octet-stream"))
            put("required", JsonPrimitive(false))
            // 임의의 sha256 (64 hex). 실제 entry 가 없으면 verifyChecksums 가
            // required=false 라 통과 (Loose).
            put(
                "checksum",
                JsonPrimitive(
                    "sha256:" + "0".repeat(DnoteFormat.CHECKSUM_HEX_LENGTH)
                )
            )
        }
        val updatedParts = buildJsonArray {
            manifest["parts"]?.jsonArray?.forEach { add(it) }
            add(newPart)
        }
        buildJsonObject {
            manifest.entries.forEach { (k, v) ->
                if (k == "parts") put("parts", updatedParts)
                else put(k, v)
            }
        }
    }

    private fun serializeToBytes(document: Document): ByteArray {
        val baos = ByteArrayOutputStream()
        serializer.serialize(document, baos)
        return baos.toByteArray()
    }

    // ============================================================
    // V1: 정상 (1.0)
    // ============================================================

    @Test
    fun `V1 - reader 와 file 형식 버전이 동일하면 정상 로드`() {
        val zip = serializeToBytes(buildSampleDocument())

        val restored = serializer.deserialize(ByteArrayInputStream(zip))

        assertThat(restored.sections[0].paragraphs[0].elements[0])
            .isInstanceOf(Run::class.java)
    }

    // ============================================================
    // V2: file 의 minor 가 reader 보다 큼 (Loose)
    // ============================================================

    @Test
    fun `V2 - file minor 가 reader 보다 커도 같은 major 면 정상 로드 (Loose)`() {
        // Given: 정상 .dnote 의 formatVersion 만 1.5 로 교체
        val original = serializeToBytes(buildSampleDocument())
        val tampered = rewriteFormatVersion(original, "1.5")

        // When
        val restored = serializer.deserialize(ByteArrayInputStream(tampered))

        // Then
        assertThat(restored.sections[0].paragraphs[0].elements[0])
            .isInstanceOf(Run::class.java)
    }

    // ============================================================
    // V3: 같은 major 내 매우 큰 minor 보완 케이스
    // ============================================================

    @Test
    fun `V3 - 같은 major 내 minor 99 도 정상 로드 (Loose)`() {
        // Given: formatVersion 1.99
        val original = serializeToBytes(buildSampleDocument())
        val tampered = rewriteFormatVersion(original, "1.99")

        // When
        val restored = serializer.deserialize(ByteArrayInputStream(tampered))

        // Then
        assertThat(restored.sections[0].paragraphs[0].elements[0])
            .isInstanceOf(Run::class.java)
    }

    // ============================================================
    // V4: 더 큰 Major → UnsupportedFormatVersionException
    // ============================================================

    @Test
    fun `V4 - file major 가 reader 와 다르면 UnsupportedFormatVersionException`() {
        // Given: formatVersion 2.0 (reader = 1.0)
        val original = serializeToBytes(buildSampleDocument())
        val tampered = rewriteFormatVersion(original, "2.0")

        // When
        val ex = runCatching { serializer.deserialize(ByteArrayInputStream(tampered)) }
            .exceptionOrNull()

        // Then
        assertThat(ex).isInstanceOf(UnsupportedFormatVersionException::class.java)
    }

    // ============================================================
    // V5: 예외 프로퍼티 검증
    // ============================================================

    @Test
    fun `V5 - UnsupportedFormatVersionException 의 requiredMajor 와 actualVersion 이 정확`() {
        // Given: formatVersion 3.7
        val original = serializeToBytes(buildSampleDocument())
        val tampered = rewriteFormatVersion(original, "3.7")

        // When
        val ex = runCatching { serializer.deserialize(ByteArrayInputStream(tampered)) }
            .exceptionOrNull() as UnsupportedFormatVersionException

        // Then
        assertThat(ex.requiredMajor).isEqualTo(DnoteFormatVersion.CURRENT.major)
        assertThat(ex.actualVersion).isEqualTo(DnoteFormatVersion(3, 7))
    }

    // ============================================================
    // V6: 잘못된 formatVersion 형식
    // ============================================================

    @Test
    fun `V6 - manifest 의 formatVersion 형식 오류는 CorruptedContainerException`() {
        // Given: formatVersion = "v1.0" (DnoteFormatVersion.parse 가 거부)
        val original = serializeToBytes(buildSampleDocument())
        val tampered = rewriteFormatVersion(original, "v1.0")

        // When
        val ex = runCatching { serializer.deserialize(ByteArrayInputStream(tampered)) }
            .exceptionOrNull()

        // Then
        assertThat(ex).isInstanceOf(CorruptedContainerException::class.java)
    }

    // ============================================================
    // V6 보조: forward compat — manifest 에 알 수 없는 part 가 있어도 무시 (Loose)
    // ============================================================

    @Test
    fun `V6b - manifest 에 알 수 없는 part 가 있어도 required false 면 무시하고 로드`() {
        // Given: 알 수 없는 future 형 part 1 개 추가 (실제 entry 는 없음, required = false)
        val original = serializeToBytes(buildSampleDocument())
        val tampered = appendUnknownPart(original, "future/extra.bin")

        // When
        val restored = serializer.deserialize(ByteArrayInputStream(tampered))

        // Then
        assertThat(restored.sections[0].paragraphs[0].elements[0])
            .isInstanceOf(Run::class.java)
    }

}
