package com.starpiece.docunote.data.serializer.dnote

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.layout.model.RectEMU
import kotlinx.serialization.json.Json
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.Base64
import java.util.zip.ZipInputStream

/**
 * [DnoteDocumentSerializer] ZIP whitebox 보강 테스트 (Planning §5.6, Z6).
 *
 * Z1~Z5 는 [DnoteDocumentSerializerSerializeTest] 에서 검증됨.
 * 본 클래스는 Z6 (manifest.parts 와 실제 ZIP entries 의 정합성) 을 통합 검증합니다:
 *
 * - 모든 required = true 인 part 는 실제 ZIP entry 로 존재해야 함
 * - 모든 part 의 SHA-256 은 실제 entry 의 byte 와 일치해야 함
 * - 실제 ZIP entries 중 mimetype / manifest.json 은 manifest.parts 에 미포함 (P9)
 * - 그 외 모든 entry (document.json + media entries) 는 manifest.parts 에 1:1 매칭
 *
 * @see DnoteDocumentSerializer
 * @see DnoteFormat
 * @see DnoteManifest
 */
class DnoteDocumentSerializerWhiteboxTest {

    private val serializer = DnoteDocumentSerializer()
    private val parserJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    // ============================================================
    // 헬퍼
    // ============================================================

    private fun buildDocumentWithMixedMedia(): Document {
        val document = Document()
        val section = Section()
        val paragraph = Paragraph()
        paragraph.addElement(Run(text = "before"))
        paragraph.addElement(makeImage("png-bytes-1".toByteArray(Charsets.UTF_8), "image/png"))
        paragraph.addElement(makeImage("jpg-bytes-1".toByteArray(Charsets.UTF_8), "image/jpeg"))
        paragraph.addElement(makeImage("webp-bytes-1".toByteArray(Charsets.UTF_8), "image/webp"))
        paragraph.addElement(Run(text = "after"))
        section.addParagraph(paragraph)
        document.addSection(section)
        return document
    }

    private fun makeImage(bytes: ByteArray, mimeType: String): ImageElement = ImageElement(
        imageData = Base64.getEncoder().encodeToString(bytes),
        mimeType = mimeType,
        originalWidth = 50,
        originalHeight = 50,
        bounds = RectEMU(0, 0, 1_000_000, 1_000_000)
    )

    private fun serializeToBytes(document: Document): ByteArray {
        val baos = ByteArrayOutputStream()
        serializer.serialize(document, baos)
        return baos.toByteArray()
    }

    private data class EntryInfo(
        val name: String,
        val content: ByteArray
    )

    private fun readAllEntries(zipBytes: ByteArray): List<EntryInfo> {
        val entries = mutableListOf<EntryInfo>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zin ->
            var e = zin.nextEntry
            while (e != null) {
                entries += EntryInfo(e.name, zin.readBytes())
                zin.closeEntry()
                e = zin.nextEntry
            }
        }
        return entries
    }

    private fun parseManifest(entries: List<EntryInfo>): DnoteManifest {
        val manifestEntry = entries.first { it.name == DnoteFormat.MANIFEST_ENTRY_NAME }
        return parserJson.decodeFromString(
            DnoteManifest.serializer(),
            manifestEntry.content.toString(Charsets.UTF_8)
        )
    }

    private fun ByteArray.sha256Hex(): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(this)
        return digest.joinToString("") { "%02x".format(it) }
    }

    // ============================================================
    // Z6: manifest.parts ↔ 실제 entries 정합성
    // ============================================================

    @Test
    fun `Z6 - manifest parts 의 required true 인 모든 part 는 실제 ZIP entry 로 존재`() {
        // Given
        val document = buildDocumentWithMixedMedia()

        // When
        val zipBytes = serializeToBytes(document)
        val entries = readAllEntries(zipBytes)
        val manifest = parseManifest(entries)
        val entryNames = entries.map { it.name }.toSet()

        // Then
        val requiredParts = manifest.parts.filter { it.required }
        assertThat(requiredParts).isNotEmpty() // 최소 document.json
        requiredParts.forEach { part ->
            assertThat(entryNames).contains(part.name)
        }
    }

    @Test
    fun `Z6 - manifest parts 의 모든 part SHA-256 은 실제 entry byte 의 SHA-256 과 일치`() {
        // Given
        val document = buildDocumentWithMixedMedia()

        // When
        val zipBytes = serializeToBytes(document)
        val entries = readAllEntries(zipBytes)
        val manifest = parseManifest(entries)
        val entryByName = entries.associate { it.name to it.content }

        // Then
        manifest.parts.forEach { part ->
            val bytes = entryByName[part.name]
            assertThat(bytes).isNotNull()
            val actualChecksum = "${DnoteFormat.CHECKSUM_ALGORITHM_PREFIX}${bytes!!.sha256Hex()}"
            assertThat(part.checksum).isEqualTo(actualChecksum)
        }
    }

    @Test
    fun `Z6 - manifest parts 와 실제 entries 는 mimetype manifest 자체 제외 시 1대1 매칭 (P9)`() {
        // Given
        val document = buildDocumentWithMixedMedia()

        // When
        val zipBytes = serializeToBytes(document)
        val entries = readAllEntries(zipBytes)
        val manifest = parseManifest(entries)

        // Then
        val excludedNames = setOf(
            DnoteFormat.MIMETYPE_ENTRY_NAME,
            DnoteFormat.MANIFEST_ENTRY_NAME
        )
        val expectedPartNames = entries
            .map { it.name }
            .filter { it !in excludedNames }
            .toSet()
        val actualPartNames = manifest.parts.map { it.name }.toSet()

        assertThat(actualPartNames).isEqualTo(expectedPartNames)
        // 추가: mimetype/manifest 는 절대 manifest.parts 에 포함되지 않음
        assertThat(actualPartNames).doesNotContain(DnoteFormat.MIMETYPE_ENTRY_NAME)
        assertThat(actualPartNames).doesNotContain(DnoteFormat.MANIFEST_ENTRY_NAME)
    }
}
