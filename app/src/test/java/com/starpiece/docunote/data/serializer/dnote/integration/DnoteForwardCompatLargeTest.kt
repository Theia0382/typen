package com.starpiece.docunote.data.serializer.dnote.integration

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.data.serializer.dnote.DnoteFormat
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DrawingElement
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * .dnote 큰 문서 forward compatibility 테스트 (DOCUNOTE-129 Stage 1, FC-1~FC-3).
 *
 * Planning Worklog §3.2 (4) 의 3 개 시나리오를 검증합니다:
 *
 * | ID | 시나리오 |
 * |---|---|
 * | FC-1 | 큰 문서 + 알 수 없는 part 10 종 (manifest required=false) → 무시하고 정상 로드 |
 * | FC-2 | 큰 document.json + 알 수 없는 필드 다수 → ignoreUnknownKeys 동작 |
 * | FC-3 | manifest 에 알 수 없는 필드 다수 → ignoreUnknownKeys 동작 |
 *
 * 단위 테스트 [com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializerForwardCompatTest]
 * 의 F1~F4 가 작은 fixture 로 검증한 동작을, 본 테스트는 큰 문서 (수백 단락 + 다수 스트로크) 에서도
 * 동일하게 작동하는지 확인합니다.
 *
 * @see com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializerForwardCompatTest
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class DnoteForwardCompatLargeTest : BaseTest() {

    private lateinit var serializer: DnoteDocumentSerializer
    private val rebuildJson = Json {
        prettyPrint = false
        encodeDefaults = true
    }

    @Before
    fun setup() {
        try {
            stopKoin()
        } catch (e: Exception) {
            // ignore
        }
        ApplicationProvider.getApplicationContext<android.content.Context>()
        serializer = DnoteDocumentSerializer()
    }

    @After
    fun tearDown() {
        DnoteIntegrationFixtures.forceGc()
    }

    // ============================================================
    // ZIP 변형 헬퍼
    // ============================================================

    private data class EntryRaw(
        val name: String,
        val method: Int,
        val content: ByteArray
    )

    private fun serializeBytes(document: Document): ByteArray {
        val baos = ByteArrayOutputStream()
        serializer.serialize(document, baos)
        return baos.toByteArray()
    }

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

    private fun replaceDocumentEntryAndRefreshChecksum(
        originalZipBytes: ByteArray,
        newDocumentBytes: ByteArray
    ): ByteArray {
        val replaced = readAllRawEntries(originalZipBytes).map { raw ->
            if (raw.name == DnoteFormat.DOCUMENT_ENTRY_NAME) {
                raw.copy(content = newDocumentBytes)
            } else raw
        }
        val replacedZip = buildZip(replaced)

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
    // FC-1: 큰 문서 + 알 수 없는 part 10 종
    // ============================================================

    @Test
    fun fc1_largeDocumentWithTenUnknownPartsIgnored() {
        // Given: 200 단락 + 1000 스트로크 의 큰 .dnote
        val original = DnoteIntegrationFixtures.makeMediumDocument(
            paragraphs = 200,
            strokes = 1000,
            seed = 21L
        )
        val originalBytes = serializeBytes(original)
        val originalEntries = readAllRawEntries(originalBytes)

        // mimetype 직후 알 수 없는 entry 10 개 삽입 (manifest 미명시)
        val tamperedEntries = mutableListOf<EntryRaw>()
        originalEntries.forEachIndexed { idx, raw ->
            tamperedEntries += raw
            if (idx == 0) {
                for (i in 0 until 10) {
                    tamperedEntries += EntryRaw(
                        name = "future-extension/part-$i.dat",
                        method = ZipEntry.DEFLATED,
                        content = "future-extension-data-$i".toByteArray(Charsets.UTF_8)
                    )
                }
            }
        }
        val tampered = buildZip(tamperedEntries)

        // When
        val restored = serializer.deserialize(ByteArrayInputStream(tampered))

        // Then: 알 수 없는 entry 무시, 정상 로드
        assertThat(restored.id).isEqualTo(original.id)
        assertThat(restored.getTotalParagraphCount()).isEqualTo(200)
        val totalStrokes = restored.sections[0].paragraphs
            .flatMap { it.elements }
            .filterIsInstance<DrawingElement>()
            .sumOf { it.strokes.size }
        assertThat(totalStrokes).isEqualTo(1000)
    }

    // ============================================================
    // FC-2: 큰 document.json + 알 수 없는 필드 다수
    // ============================================================

    @Test
    fun fc2_largeDocumentJsonWithUnknownFieldsIgnored() {
        // Given: 100 단락 의 .dnote
        val original = DnoteIntegrationFixtures.makeMediumDocument(
            paragraphs = 100,
            strokes = 0,
            seed = 22L
        )
        val originalBytes = serializeBytes(original)
        val originalEntries = readAllRawEntries(originalBytes)
        val originalDocBytes = originalEntries
            .first { it.name == DnoteFormat.DOCUMENT_ENTRY_NAME }
            .content

        val originalDocJson = rebuildJson.parseToJsonElement(
            originalDocBytes.toString(Charsets.UTF_8)
        ).jsonObject

        // 알 수 없는 최상위 필드 5 개 추가
        val tamperedDocJson = buildJsonObject {
            originalDocJson.entries.forEach { (k, v) -> put(k, v) }
            put("futureField1", JsonPrimitive("v1"))
            put("futureField2", JsonPrimitive(42))
            put("futureField3", JsonPrimitive(true))
            put("futureField4", JsonPrimitive(3.14))
            put("featureFlags", JsonPrimitive("experimental"))
        }
        val tamperedDocBytes = rebuildJson.encodeToString(JsonObject.serializer(), tamperedDocJson)
            .toByteArray(Charsets.UTF_8)

        val tampered = replaceDocumentEntryAndRefreshChecksum(originalBytes, tamperedDocBytes)

        // When
        val restored = serializer.deserialize(ByteArrayInputStream(tampered))

        // Then: 알 수 없는 필드 무시, 정상 로드
        assertThat(restored.id).isEqualTo(original.id)
        assertThat(restored.getTotalParagraphCount()).isEqualTo(100)
    }

    // ============================================================
    // FC-3: manifest 에 알 수 없는 필드 다수
    // ============================================================

    @Test
    fun fc3_manifestWithUnknownFieldsIgnored() {
        // Given: 50 단락 의 .dnote
        val original = DnoteIntegrationFixtures.makeMediumDocument(
            paragraphs = 50,
            strokes = 200,
            seed = 23L
        )
        val originalBytes = serializeBytes(original)

        // manifest 에 알 수 없는 최상위 필드 6 개 추가
        val tampered = rewriteManifest(originalBytes) { manifest ->
            buildJsonObject {
                manifest.entries.forEach { (k, v) -> put(k, v) }
                put("custom_writer", JsonPrimitive("future-tool"))
                put("schema_extension", JsonPrimitive("v2"))
                put("compression_hint", JsonPrimitive("zstd"))
                put("integrity_level", JsonPrimitive(2))
                put("metadata_locale", JsonPrimitive("ko-KR"))
                put("future_int", JsonPrimitive(2026))
            }
        }

        // When
        val restored = serializer.deserialize(ByteArrayInputStream(tampered))

        // Then: 알 수 없는 필드 무시, 정상 로드
        assertThat(restored.id).isEqualTo(original.id)
        assertThat(restored.getTotalParagraphCount()).isEqualTo(50)
        val totalStrokes = restored.sections[0].paragraphs
            .flatMap { it.elements }
            .filterIsInstance<DrawingElement>()
            .sumOf { it.strokes.size }
        assertThat(totalStrokes).isEqualTo(200)
    }
}
