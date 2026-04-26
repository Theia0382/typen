package com.starpiece.docunote.data.serializer.dnote

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.exception.DeserializationException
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
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * [DnoteDocumentSerializer] forward compatibility 테스트 (Planning §5.4, F1~F4).
 *
 * 미래 버전에서 추가될 가능성이 있는 알 수 없는 데이터를 reader 가
 * 어떻게 처리하는지 검증합니다.
 *
 * 테스트 ID 매핑 (Planning §5.4):
 * - F1: 알 수 없는 ZIP entry (`extra/foo.txt`) 존재 → 무시하고 정상 로드
 *   (manifest.parts 에 명시되어 있지 않으므로 verifyChecksums 가 검증 생략)
 * - F2: document.json 에 알 수 없는 필드 → ignoreUnknownKeys=true 로 무시, 정상 로드
 * - F3: manifest 에 알 수 없는 필드 → ignoreUnknownKeys=true 로 무시, 정상 로드
 * - F4: 알 수 없는 ParagraphElement type → DeserializationException (P11 결정)
 *
 * 모든 변형 시나리오에서 manifest 의 SHA-256 체크섬은 변형된 entry 와 일치하도록
 * 재계산합니다 (verifyChecksums 통과 필요).
 *
 * @see DnoteDocumentSerializer
 * @see DnoteFormat
 * @see DnoteManifest
 */
class DnoteDocumentSerializerForwardCompatTest {

    private val serializer = DnoteDocumentSerializer()

    /** manifest 재작성에 사용할 Json (정렬은 무관, encodeDefaults 보존). */
    private val rebuildJson = Json {
        prettyPrint = false
        encodeDefaults = true
    }

    // ============================================================
    // 헬퍼: 정상 .dnote 생성 + ZIP 변형
    // ============================================================

    private fun buildSampleDocument(): Document {
        val document = Document()
        val section = Section()
        val paragraph = Paragraph()
        paragraph.addElement(Run(text = "forward compat sample"))
        section.addParagraph(paragraph)
        document.addSection(section)
        return document
    }

    private fun serializeToBytes(document: Document): ByteArray {
        val baos = ByteArrayOutputStream()
        serializer.serialize(document, baos)
        return baos.toByteArray()
    }

    private data class EntryRaw(
        val name: String,
        val method: Int,
        val content: ByteArray
    )

    private fun readAllRawEntries(zipBytes: ByteArray): List<EntryRaw> {
        val entries = mutableListOf<EntryRaw>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zin ->
            var e = zin.nextEntry
            while (e != null) {
                entries += EntryRaw(e.name, e.method, zin.readBytes())
                zin.closeEntry()
                e = zin.nextEntry
            }
        }
        return entries
    }

    private fun buildZip(entries: List<EntryRaw>): ByteArray {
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

    private fun ByteArray.sha256Hex(): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(this)
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * [transform] 으로 manifest.json 을 rewrite 합니다.
     * 다른 entry 는 그대로 유지합니다.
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
        return buildZip(entries)
    }

    /**
     * document.json 의 byte 를 [newDocumentBytes] 로 교체하고,
     * manifest 의 document.json 체크섬을 새 byte 의 SHA-256 으로 재계산합니다.
     *
     * (verifyChecksums 통과를 위함 — 본 테스트의 관심사는 ZIP 외 영역의 forward compat 이므로
     * checksum 자체는 정상이어야 함.)
     */
    private fun replaceDocumentEntryAndRefreshChecksum(
        originalZipBytes: ByteArray,
        newDocumentBytes: ByteArray
    ): ByteArray {
        // 1) document.json 교체
        val replaced = readAllRawEntries(originalZipBytes).map { raw ->
            if (raw.name == DnoteFormat.DOCUMENT_ENTRY_NAME) {
                raw.copy(content = newDocumentBytes)
            } else raw
        }
        val replacedZip = buildZip(replaced)

        // 2) manifest 의 document.json 체크섬을 새 byte 의 SHA-256 으로 갱신
        val newChecksum = "${DnoteFormat.CHECKSUM_ALGORITHM_PREFIX}${newDocumentBytes.sha256Hex()}"
        return rewriteManifest(replacedZip) { manifest ->
            val updatedParts = buildJsonArray {
                manifest["parts"]?.jsonArray?.forEach { partElement ->
                    val part = partElement.jsonObject
                    if (part["name"]?.toString()?.trim('"') == DnoteFormat.DOCUMENT_ENTRY_NAME) {
                        add(
                            buildJsonObject {
                                part.entries.forEach { (k, v) ->
                                    if (k == "checksum") put("checksum", JsonPrimitive(newChecksum))
                                    else put(k, v)
                                }
                            }
                        )
                    } else {
                        add(part)
                    }
                }
            }
            buildJsonObject {
                manifest.entries.forEach { (k, v) ->
                    if (k == "parts") put("parts", updatedParts)
                    else put(k, v)
                }
            }
        }
    }

    // ============================================================
    // F1: 알 수 없는 ZIP entry 추가
    // ============================================================

    @Test
    fun `F1 - manifest 에 명시되지 않은 알 수 없는 ZIP entry 가 있어도 정상 로드`() {
        // Given: 정상 .dnote 의 끝(또는 중간)에 manifest 에 명시되지 않은 entry 추가
        val original = serializeToBytes(buildSampleDocument())
        val originalEntries = readAllRawEntries(original)

        // mimetype 은 반드시 첫 번째여야 하므로 그 다음 위치에 알 수 없는 entry 삽입
        val tamperedEntries = mutableListOf<EntryRaw>()
        originalEntries.forEachIndexed { idx, raw ->
            tamperedEntries += raw
            if (idx == 0) {
                // mimetype 직후에 알 수 없는 entry 추가 (manifest 미명시)
                tamperedEntries += EntryRaw(
                    name = "extra/foo.txt",
                    method = ZipEntry.DEFLATED,
                    content = "future-extension".toByteArray(Charsets.UTF_8)
                )
            }
        }
        val tampered = buildZip(tamperedEntries)

        // When
        val restored = serializer.deserialize(ByteArrayInputStream(tampered))

        // Then: 정상 로드
        assertThat(restored.sections).hasSize(1)
        assertThat((restored.sections[0].paragraphs[0].elements[0] as Run).text)
            .isEqualTo("forward compat sample")
    }

    // ============================================================
    // F2: document.json 에 알 수 없는 필드 추가
    // ============================================================

    @Test
    fun `F2 - document_json 의 알 수 없는 최상위 필드는 ignoreUnknownKeys 로 무시되고 정상 로드`() {
        // Given: 정상 .dnote 의 document.json 을 알 수 없는 필드를 추가한 새 JSON 으로 교체
        val original = serializeToBytes(buildSampleDocument())
        val originalEntries = readAllRawEntries(original)
        val originalDocBytes = originalEntries
            .first { it.name == DnoteFormat.DOCUMENT_ENTRY_NAME }
            .content

        // 원본 document.json (deflate 후 inflate 된 raw JSON) 에 알 수 없는 필드 삽입
        val originalDocJson = rebuildJson.parseToJsonElement(
            originalDocBytes.toString(Charsets.UTF_8)
        ).jsonObject

        val tamperedDocJson = buildJsonObject {
            originalDocJson.entries.forEach { (k, v) -> put(k, v) }
            put("futureField", JsonPrimitive("future-value"))
            put("anotherUnknown", JsonPrimitive(42))
        }
        val tamperedDocBytes = rebuildJson.encodeToString(JsonObject.serializer(), tamperedDocJson)
            .toByteArray(Charsets.UTF_8)

        val tampered = replaceDocumentEntryAndRefreshChecksum(original, tamperedDocBytes)

        // When
        val restored = serializer.deserialize(ByteArrayInputStream(tampered))

        // Then: 알 수 없는 필드 무시, 정상 로드
        assertThat(restored.sections).hasSize(1)
        assertThat((restored.sections[0].paragraphs[0].elements[0] as Run).text)
            .isEqualTo("forward compat sample")
    }

    // ============================================================
    // F3: manifest 에 알 수 없는 필드 추가
    // ============================================================

    @Test
    fun `F3 - manifest 의 알 수 없는 최상위 필드는 ignoreUnknownKeys 로 무시되고 정상 로드`() {
        // Given: manifest 에 알 수 없는 필드 추가
        val original = serializeToBytes(buildSampleDocument())
        val tampered = rewriteManifest(original) { manifest ->
            buildJsonObject {
                manifest.entries.forEach { (k, v) -> put(k, v) }
                put("featureFlag", JsonPrimitive("experimental"))
                put("future_int", JsonPrimitive(2026))
            }
        }

        // When
        val restored = serializer.deserialize(ByteArrayInputStream(tampered))

        // Then: 알 수 없는 필드 무시, 정상 로드
        assertThat(restored.sections).hasSize(1)
        assertThat((restored.sections[0].paragraphs[0].elements[0] as Run).text)
            .isEqualTo("forward compat sample")
    }

    // ============================================================
    // F4: 알 수 없는 ParagraphElement type → DeserializationException (P11)
    // ============================================================

    @Test
    fun `F4 - 알 수 없는 ParagraphElement type 은 DeserializationException 으로 거부 (P11)`() {
        // Given: document.json 을 직접 구성 — 알 수 없는 ParagraphElement type ("MathElement") 을
        //        포함시킴. kotlinx.serialization 의 sealed interface polymorphic
        //        역직렬화는 기본 discriminator "type" 을 사용하므로, 등록되지 않은
        //        type 값은 SerializationException 발생 → DeserializationException wrap (P11).
        val original = serializeToBytes(buildSampleDocument())
        val originalEntries = readAllRawEntries(original)
        val originalDocBytes = originalEntries
            .first { it.name == DnoteFormat.DOCUMENT_ENTRY_NAME }
            .content

        val originalDocJson = rebuildJson.parseToJsonElement(
            originalDocBytes.toString(Charsets.UTF_8)
        ).jsonObject

        // 첫 Section 의 첫 Paragraph 의 _elements 에 알 수 없는 type 의 element 를 삽입
        val sectionsJson = originalDocJson["_sections"]!!.jsonArray
        val firstSection = sectionsJson[0].jsonObject
        val paragraphsJson = firstSection["_paragraphs"]!!.jsonArray
        val firstParagraph = paragraphsJson[0].jsonObject
        val originalElements = firstParagraph["_elements"]!!.jsonArray

        val unknownElement = buildJsonObject {
            put("type", JsonPrimitive("MathElement"))
            put("id", JsonPrimitive("00000000-0000-0000-0000-000000000001"))
            put("latex", JsonPrimitive("E = mc^2"))
        }

        val tamperedElements = buildJsonArray {
            originalElements.forEach { add(it) }
            add(unknownElement)
        }

        val tamperedFirstParagraph = buildJsonObject {
            firstParagraph.entries.forEach { (k, v) ->
                if (k == "_elements") put("_elements", tamperedElements)
                else put(k, v)
            }
        }
        val tamperedParagraphs = buildJsonArray {
            paragraphsJson.forEachIndexed { idx, p ->
                if (idx == 0) add(tamperedFirstParagraph) else add(p)
            }
        }
        val tamperedFirstSection = buildJsonObject {
            firstSection.entries.forEach { (k, v) ->
                if (k == "_paragraphs") put("_paragraphs", tamperedParagraphs)
                else put(k, v)
            }
        }
        val tamperedSections = buildJsonArray {
            sectionsJson.forEachIndexed { idx, s ->
                if (idx == 0) add(tamperedFirstSection) else add(s)
            }
        }
        val tamperedDocJson = buildJsonObject {
            originalDocJson.entries.forEach { (k, v) ->
                if (k == "_sections") put("_sections", tamperedSections)
                else put(k, v)
            }
        }
        val tamperedDocBytes = rebuildJson.encodeToString(JsonObject.serializer(), tamperedDocJson)
            .toByteArray(Charsets.UTF_8)

        val tampered = replaceDocumentEntryAndRefreshChecksum(original, tamperedDocBytes)

        // When
        val ex = runCatching { serializer.deserialize(ByteArrayInputStream(tampered)) }
            .exceptionOrNull()

        // Then: 알 수 없는 polymorphic type → DeserializationException (P11)
        assertThat(ex).isInstanceOf(DeserializationException::class.java)
    }
}
