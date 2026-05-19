package com.starpiece.docunote.data.serializer.dnote

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PermanentPage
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
 * [DnoteDocumentSerializer] forward compatibility 테스트
 * (DOCUNOTE-151 Stage 6 — UDQ-5 / Acceptance Criteria #3, #4).
 *
 * # 검증 정책 (Stage 6 — forward compat)
 *
 * .dnote spec v2.2 §8.4 의 두 갈래 정책을 봉인합니다:
 *
 * 1. **ignoreUnknownKeys 흡수** (필드 추가 — backward / forward compat 양방향):
 *    `document.json` / `manifest.json` 에 미정의 최상위 필드 (예: 향후 도입될
 *    `schemaVersion`, `featureFlag` 등) 가 추가되어도 reader 가 무시하고 정상 로드.
 *    [DnoteDocumentSerializer.createDefaultJson] 의 `ignoreUnknownKeys = true` 정책
 *    과 결합.
 *
 * 2. **sealed unknown 자식 strict-fail** (UDQ-5 권장 채택):
 *    sealed [com.starpiece.docunote.domain.document.model.Page] (`@SerialName("permanent" / "ephemeral")`)
 *    또는 sealed [com.starpiece.docunote.domain.document.model.PageElement]
 *    (`@SerialName("stroke" / "shape" / "image")`) 에 등록되지 않은 discriminator
 *    값 (예: `"chart"`, `"math"`) 만나면 [kotlinx.serialization.SerializationException]
 *    strict-fail. [DnoteDocumentSerializer.parseDocument] 의 catch 블록이 이를
 *    [DeserializationException] 으로 wrap (P11). 명시 fallback class 는 도입하지 않음
 *    — silent drop 위험 차단.
 *
 * # 검증 매트릭스 (Acceptance Criteria 매핑)
 *
 * | Test | 변형 위치 | Expected |
 * |------|----------|----------|
 * | document.json 미정의 필드 | top-level field 추가 | 정상 로드 (ignoreUnknownKeys) |
 * | document.json schemaVersion 추가 | top-level field 추가 | 정상 로드 (informational) |
 * | manifest.json 미정의 필드 | top-level field 추가 | 정상 로드 (ignoreUnknownKeys) |
 * | unknown Page discriminator | `pages[]` 에 `"chart"` Page | [DeserializationException] |
 * | unknown PageElement discriminator | `overlays[]` 에 `"chart"` element | [DeserializationException] |
 *
 * # 테스트 정책
 *
 * 정상 v2 .dnote 를 직렬화한 뒤 manifest 또는 document.json entry 의 raw bytes 를
 * 변형 (JsonObject 트리 patch + SHA-256 재계산) 한 ZIP 으로 deserialize 시도.
 * SHA-256 재계산이 필요한 경우 (document.json 변형) 는 manifest.parts 의 checksum 도
 * 함께 갱신하여 verifyChecksums 의 통과를 보장 (본 테스트의 관심사는 ZIP 외 영역).
 *
 * @see DnoteDocumentSerializer
 * @see com.starpiece.docunote.domain.document.model.Page
 * @see com.starpiece.docunote.domain.document.model.PageElement
 */
class ForwardCompatTest {

    private val serializer = DnoteDocumentSerializer()

    /** rewrite 용 Json (정렬 무관, encodeDefaults 보존). */
    private val rebuildJson = Json {
        prettyPrint = false
        encodeDefaults = true
    }

    // ============================================================
    // 헬퍼: ZIP entry 추출 / 재구성 / manifest patch / document.json 교체 + 체크섬 갱신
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

    private fun ByteArray.sha256Hex(): String =
        MessageDigest.getInstance("SHA-256").digest(this)
            .joinToString("") { "%02x".format(it) }

    /** manifest.json 만 [transform] 으로 변형 (다른 entry 는 그대로). */
    private fun rewriteManifest(
        originalZipBytes: ByteArray,
        transform: (JsonObject) -> JsonObject,
    ): ByteArray {
        val entries = readAllRawEntries(originalZipBytes).map { raw ->
            if (raw.name == DnoteFormat.MANIFEST_ENTRY_NAME) {
                val original = rebuildJson.parseToJsonElement(
                    raw.content.toString(Charsets.UTF_8),
                ).jsonObject
                val transformed = transform(original)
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

    /**
     * `document.json` 을 [newDocumentBytes] 로 교체하고 manifest.parts 의 document.json
     * checksum 을 재계산합니다 (verifyChecksums 통과를 위해).
     */
    private fun replaceDocumentEntryAndRefreshChecksum(
        originalZipBytes: ByteArray,
        newDocumentBytes: ByteArray,
    ): ByteArray {
        // 1) document.json 교체
        val replaced = readAllRawEntries(originalZipBytes).map { raw ->
            if (raw.name == DnoteFormat.DOCUMENT_ENTRY_NAME) {
                raw.copy(content = newDocumentBytes)
            } else {
                raw
            }
        }
        val replacedZip = rebuildZip(replaced)

        // 2) manifest.parts 의 document.json checksum 갱신
        val newChecksum =
            "${DnoteFormat.CHECKSUM_ALGORITHM_PREFIX}${newDocumentBytes.sha256Hex()}"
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
                            },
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

    /** 정상 .dnote 의 document.json 을 [transform] 으로 변형 + checksum 갱신. */
    private fun rewriteDocumentJson(
        originalZipBytes: ByteArray,
        transform: (JsonObject) -> JsonObject,
    ): ByteArray {
        val originalEntries = readAllRawEntries(originalZipBytes)
        val originalDocBytes = originalEntries
            .first { it.name == DnoteFormat.DOCUMENT_ENTRY_NAME }
            .content
        val originalDocJson = rebuildJson.parseToJsonElement(
            originalDocBytes.toString(Charsets.UTF_8),
        ).jsonObject
        val transformedDocJson = transform(originalDocJson)
        val transformedDocBytes = rebuildJson
            .encodeToString(JsonObject.serializer(), transformedDocJson)
            .toByteArray(Charsets.UTF_8)
        return replaceDocumentEntryAndRefreshChecksum(originalZipBytes, transformedDocBytes)
    }

    // ============================================================
    // ignoreUnknownKeys — document.json 에 미정의 최상위 필드
    // ============================================================

    @Test
    fun `document_json 에 미정의 최상위 필드를 추가해도 ignoreUnknownKeys 로 정상 로드`() {
        // Given: 정상 .dnote 의 document.json 에 미정의 필드 2 종 추가
        val original = buildSampleDnote()
        val tampered = rewriteDocumentJson(original) { doc ->
            buildJsonObject {
                doc.entries.forEach { (k, v) -> put(k, v) }
                put("futureField", JsonPrimitive("future-value"))
                put("anotherUnknown", JsonPrimitive(42))
            }
        }

        // When
        val restored = serializer.deserialize(ByteArrayInputStream(tampered))

        // Then: 알 수 없는 필드 무시, 정상 로드
        assertThat(restored.pages).hasSize(1)
    }

    @Test
    fun `document_json 에 schemaVersion 필드를 추가해도 ignoreUnknownKeys 로 정상 로드 (informational)`() {
        // Given: spec v2.3 §8.3 — schemaVersion 은 informational, 검증은 manifest.formatVersion 만.
        //        값 "2.1" 은 임의 (informational 무시 정책 검증 — 다른 minor 값이라도 동일).
        val original = buildSampleDnote()
        val tampered = rewriteDocumentJson(original) { doc ->
            buildJsonObject {
                doc.entries.forEach { (k, v) -> put(k, v) }
                put("schemaVersion", JsonPrimitive("2.1"))
            }
        }

        // When
        val restored = serializer.deserialize(ByteArrayInputStream(tampered))

        // Then: schemaVersion 자체는 검증 대상 아님 — 정상 로드
        assertThat(restored.pages).hasSize(1)
    }

    @Test
    fun `manifest_json 에 미정의 최상위 필드를 추가해도 ignoreUnknownKeys 로 정상 로드`() {
        // Given: manifest 에 미정의 필드 추가
        val original = buildSampleDnote()
        val tampered = rewriteManifest(original) { manifest ->
            buildJsonObject {
                manifest.entries.forEach { (k, v) -> put(k, v) }
                put("featureFlag", JsonPrimitive("experimental"))
                put("future_int", JsonPrimitive(2026))
            }
        }

        // When
        val restored = serializer.deserialize(ByteArrayInputStream(tampered))

        // Then: 정상 로드
        assertThat(restored.pages).hasSize(1)
    }

    // ============================================================
    // sealed unknown 자식 — strict-fail (UDQ-5)
    // ============================================================

    @Test
    fun `pages 에 등록되지 않은 Page discriminator (chart) 가 있으면 DeserializationException strict-fail`() {
        // Given: pages[] 에 미등록 sealed 자식 (`"type": "chart"`) 추가
        val original = buildSampleDnote()
        val tampered = rewriteDocumentJson(original) { doc ->
            val originalPages = doc["pages"]!!.jsonArray
            val unknownPage = buildJsonObject {
                put("type", JsonPrimitive("chart"))
                put("id", JsonPrimitive("00000000-0000-0000-0000-000000000099"))
                put("title", JsonPrimitive("Future chart page"))
            }
            val newPages = buildJsonArray {
                originalPages.forEach { add(it) }
                add(unknownPage)
            }
            buildJsonObject {
                doc.entries.forEach { (k, v) ->
                    if (k == "pages") put("pages", newPages)
                    else put(k, v)
                }
            }
        }

        // When
        val ex = runCatching {
            serializer.deserialize(ByteArrayInputStream(tampered))
        }.exceptionOrNull()

        // Then: kotlinx.serialization 의 strict-fail (등록되지 않은 discriminator) →
        //       parseDocument 가 DeserializationException 으로 wrap (P11)
        assertThat(ex).isInstanceOf(DeserializationException::class.java)
    }

    @Test
    fun `overlays 에 등록되지 않은 PageElement discriminator (chart) 가 있으면 DeserializationException strict-fail`() {
        // Given: 첫 PermanentPage 의 overlays[] 에 미등록 sealed 자식 (`"type": "chart"`) 추가
        val original = buildSampleDnote()
        val tampered = rewriteDocumentJson(original) { doc ->
            val originalPages = doc["pages"]!!.jsonArray
            // 첫 page (PermanentPage) 만 patch
            val firstPage = originalPages[0].jsonObject
            val originalOverlays = firstPage["overlays"]?.jsonArray
            val unknownElement = buildJsonObject {
                put("type", JsonPrimitive("chart"))
                put("id", JsonPrimitive("00000000-0000-0000-0000-0000000000aa"))
                put(
                    "bounds",
                    buildJsonObject {
                        put("x", JsonPrimitive(0))
                        put("y", JsonPrimitive(0))
                        put("width", JsonPrimitive(100))
                        put("height", JsonPrimitive(100))
                    },
                )
                put("zOrder", JsonPrimitive(0))
            }
            val newOverlays = buildJsonArray {
                originalOverlays?.forEach { add(it) }
                add(unknownElement)
            }
            val newFirstPage = buildJsonObject {
                firstPage.entries.forEach { (k, v) ->
                    if (k == "overlays") put("overlays", newOverlays)
                    else put(k, v)
                }
            }
            val newPages = buildJsonArray {
                originalPages.forEachIndexed { idx, p ->
                    if (idx == 0) add(newFirstPage) else add(p)
                }
            }
            buildJsonObject {
                doc.entries.forEach { (k, v) ->
                    if (k == "pages") put("pages", newPages)
                    else put(k, v)
                }
            }
        }

        // When
        val ex = runCatching {
            serializer.deserialize(ByteArrayInputStream(tampered))
        }.exceptionOrNull()

        // Then: 미등록 PageElement discriminator → strict-fail
        assertThat(ex).isInstanceOf(DeserializationException::class.java)
    }

    // ============================================================
    // 회귀 가드 — 정상 .dnote 가 본 테스트 인프라로도 정상 로드 (sanity)
    // ============================================================

    @Test
    fun `정상 v2 dnote 는 본 테스트 helper 변형 없이 정상 round-trip (sanity)`() {
        val original = buildSampleDnote()
        val restored = serializer.deserialize(ByteArrayInputStream(original))
        assertThat(restored.pages).hasSize(1)
        assertThat(restored.pages.first()).isInstanceOf(PermanentPage::class.java)
    }
}
