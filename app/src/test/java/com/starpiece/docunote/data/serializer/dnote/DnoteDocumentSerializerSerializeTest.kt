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
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

/**
 * [DnoteDocumentSerializer.serialize] 직렬화 결과의 ZIP 구조 whitebox 검증 테스트.
 *
 * 본 테스트는 Stage 2 의 직렬화 구현만을 검증합니다.
 * 라운드트립 (R1~R9), 손상 파일 (C1~C10), 버전 호환성 (V1~V6) 등은 Stage 3
 * (deserialize 구현 완료 후) 에서 일괄 추가합니다.
 *
 * 검증 항목 (Planning §5.6 ZIP whitebox + 추가 직렬화 결과 검증):
 *
 * **ZIP 구조 (Z1~Z5)**:
 * - Z1: 첫 entry 가 mimetype
 * - Z2: mimetype 압축 method = STORED
 * - Z3: document.json 압축 method = DEFLATED
 * - Z4: media entry 압축 method = STORED
 * - Z5: manifest.json 마지막 entry
 * - 추가: ZIP 형식 유효성 (ZipInputStream 으로 읽을 수 있음)
 * - 추가: mimetype 내용 = [DnoteFormat.MIME_TYPE]
 *
 * **Manifest 정합성**:
 * - manifest.json 파싱 가능
 * - format == "dnote", formatVersion == CURRENT
 * - manifest.parts 에 document.json 포함 (required = true)
 * - manifest.parts 에 모든 media entry 포함 (required = false)
 * - manifest.parts 에 mimetype / manifest.json 미포함 (P9 결정)
 *
 * **체크섬 형식**:
 * - 모든 part 의 checksum: "sha256:" + 64자 lowercase hex
 * - 실제 entry 의 SHA-256 과 일치
 *
 * @see DnoteDocumentSerializer
 * @see DnoteFormat
 * @see DnoteManifest
 */
class DnoteDocumentSerializerSerializeTest {

    private val serializer = DnoteDocumentSerializer()
    private val parserJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    // ============================================================
    // 테스트 fixture 생성 헬퍼
    // ============================================================

    /**
     * 텍스트만 포함하는 단순 Document 생성.
     */
    private fun createTextOnlyDocument(): Document {
        val document = Document()
        val section = Section()
        val paragraph = Paragraph()
        paragraph.addElement(Run(text = "Hello, .dnote!"))
        section.addParagraph(paragraph)
        document.addSection(section)
        return document
    }

    /**
     * 단일 PNG ImageElement 를 포함한 Document 생성.
     */
    private fun createDocumentWithImage(
        imageBytes: ByteArray = "fake-png-bytes".toByteArray(Charsets.UTF_8),
        mimeType: String = "image/png"
    ): Document {
        val document = Document()
        val section = Section()
        val paragraph = Paragraph()
        paragraph.addElement(Run(text = "Before image"))
        paragraph.addElement(
            ImageElement(
                imageData = Base64.getEncoder().encodeToString(imageBytes),
                mimeType = mimeType,
                originalWidth = 100,
                originalHeight = 100,
                bounds = RectEMU(0, 0, 1_000_000, 1_000_000)
            )
        )
        paragraph.addElement(Run(text = "After image"))
        section.addParagraph(paragraph)
        document.addSection(section)
        return document
    }

    /**
     * Document 를 직렬화하고 결과 byte[] 반환.
     */
    private fun serializeToBytes(document: Document): ByteArray {
        val output = ByteArrayOutputStream()
        serializer.serialize(document, output)
        return output.toByteArray()
    }

    /**
     * ZIP byte[] 에서 모든 entry 를 (이름, method, content) 튜플 리스트로 추출.
     * entry 순서를 보존합니다.
     */
    private data class EntryInfo(
        val name: String,
        val method: Int,
        val content: ByteArray
    )

    private fun readAllEntries(zipBytes: ByteArray): List<EntryInfo> {
        val entries = mutableListOf<EntryInfo>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zin ->
            var entry = zin.nextEntry
            while (entry != null) {
                val bytes = zin.readBytes()
                entries += EntryInfo(entry.name, entry.method, bytes)
                zin.closeEntry()
                entry = zin.nextEntry
            }
        }
        return entries
    }

    private fun ByteArray.sha256Hex(): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(this)
        return digest.joinToString("") { "%02x".format(it) }
    }

    // ============================================================
    // ZIP 형식 유효성 + Z1 ~ Z5
    // ============================================================

    @Test
    fun `serialize - 결과 byte 가 유효한 ZIP 형식 (ZipInputStream 으로 읽을 수 있음)`() {
        // Given
        val document = createTextOnlyDocument()

        // When
        val zipBytes = serializeToBytes(document)

        // Then: 예외 없이 모든 entry 를 읽을 수 있어야 함
        val entries = readAllEntries(zipBytes)
        assertThat(entries).isNotEmpty()
    }

    @Test
    fun `Z1 - 첫 entry 는 mimetype`() {
        // Given
        val document = createTextOnlyDocument()

        // When
        val entries = readAllEntries(serializeToBytes(document))

        // Then
        assertThat(entries.first().name).isEqualTo(DnoteFormat.MIMETYPE_ENTRY_NAME)
    }

    @Test
    fun `Z2 - mimetype entry 는 STORED 압축`() {
        // Given
        val document = createTextOnlyDocument()

        // When
        val entries = readAllEntries(serializeToBytes(document))
        val mimetypeEntry = entries.first { it.name == DnoteFormat.MIMETYPE_ENTRY_NAME }

        // Then
        assertThat(mimetypeEntry.method).isEqualTo(ZipEntry.STORED)
    }

    @Test
    fun `Z3 - document_json entry 는 DEFLATED 압축`() {
        // Given
        val document = createTextOnlyDocument()

        // When
        val entries = readAllEntries(serializeToBytes(document))
        val documentEntry = entries.first { it.name == DnoteFormat.DOCUMENT_ENTRY_NAME }

        // Then
        assertThat(documentEntry.method).isEqualTo(ZipEntry.DEFLATED)
    }

    @Test
    fun `Z4 - media entry 는 STORED 압축 (이미지는 이미 압축됨)`() {
        // Given
        val document = createDocumentWithImage()

        // When
        val entries = readAllEntries(serializeToBytes(document))
        val mediaEntries = entries.filter {
            it.name.startsWith(DnoteFormat.MEDIA_DIRECTORY_PREFIX)
        }

        // Then
        assertThat(mediaEntries).isNotEmpty()
        mediaEntries.forEach { entry ->
            assertThat(entry.method).isEqualTo(ZipEntry.STORED)
        }
    }

    @Test
    fun `Z5 - manifest_json 은 마지막 entry`() {
        // Given
        val document = createDocumentWithImage()

        // When
        val entries = readAllEntries(serializeToBytes(document))

        // Then
        assertThat(entries.last().name).isEqualTo(DnoteFormat.MANIFEST_ENTRY_NAME)
    }

    @Test
    fun `Z5 - 텍스트만 있는 문서에서도 manifest_json 이 마지막 entry`() {
        // Given
        val document = createTextOnlyDocument()

        // When
        val entries = readAllEntries(serializeToBytes(document))

        // Then
        assertThat(entries.last().name).isEqualTo(DnoteFormat.MANIFEST_ENTRY_NAME)
    }

    // ============================================================
    // mimetype entry 내용 검증
    // ============================================================

    @Test
    fun `mimetype entry 의 내용이 DnoteFormat MIME_TYPE 와 일치`() {
        // Given
        val document = createTextOnlyDocument()

        // When
        val entries = readAllEntries(serializeToBytes(document))
        val mimetypeEntry = entries.first { it.name == DnoteFormat.MIMETYPE_ENTRY_NAME }
        val content = mimetypeEntry.content.toString(Charsets.UTF_8)

        // Then
        assertThat(content).isEqualTo(DnoteFormat.MIME_TYPE)
    }

    // ============================================================
    // 필수 entry 존재 검증
    // ============================================================

    @Test
    fun `직렬화 결과에 mimetype manifest_json document_json entry 가 모두 존재`() {
        // Given
        val document = createTextOnlyDocument()

        // When
        val entries = readAllEntries(serializeToBytes(document))
        val names = entries.map { it.name }

        // Then
        assertThat(names).contains(DnoteFormat.MIMETYPE_ENTRY_NAME)
        assertThat(names).contains(DnoteFormat.MANIFEST_ENTRY_NAME)
        assertThat(names).contains(DnoteFormat.DOCUMENT_ENTRY_NAME)
    }

    @Test
    fun `이미지 포함 문서는 media 디렉토리 entry 도 포함`() {
        // Given
        val document = createDocumentWithImage()

        // When
        val entries = readAllEntries(serializeToBytes(document))
        val mediaEntries = entries.filter {
            it.name.startsWith(DnoteFormat.MEDIA_DIRECTORY_PREFIX)
        }

        // Then
        assertThat(mediaEntries).hasSize(1)
        assertThat(mediaEntries.first().name).startsWith(DnoteFormat.MEDIA_DIRECTORY_PREFIX)
        assertThat(mediaEntries.first().name).endsWith(".png")
    }

    // ============================================================
    // Manifest 파싱 및 정합성
    // ============================================================

    private fun parseManifest(zipBytes: ByteArray): DnoteManifest {
        val entries = readAllEntries(zipBytes)
        val manifestEntry = entries.first { it.name == DnoteFormat.MANIFEST_ENTRY_NAME }
        val jsonText = manifestEntry.content.toString(Charsets.UTF_8)
        return parserJson.decodeFromString(DnoteManifest.serializer(), jsonText)
    }

    @Test
    fun `manifest_json 은 파싱 가능하며 format 식별자가 dnote`() {
        // Given
        val document = createTextOnlyDocument()

        // When
        val manifest = parseManifest(serializeToBytes(document))

        // Then
        assertThat(manifest.format).isEqualTo(DnoteFormat.FORMAT_IDENTIFIER)
    }

    @Test
    fun `manifest formatVersion 은 CURRENT_FORMAT_VERSION 과 일치`() {
        // Given
        val document = createTextOnlyDocument()

        // When
        val manifest = parseManifest(serializeToBytes(document))

        // Then
        assertThat(manifest.formatVersion).isEqualTo(DnoteFormat.CURRENT_FORMAT_VERSION)
    }

    @Test
    fun `manifest parts 에 document_json 이 포함되며 required true`() {
        // Given
        val document = createTextOnlyDocument()

        // When
        val manifest = parseManifest(serializeToBytes(document))
        val docPart = manifest.parts.firstOrNull { it.name == DnoteFormat.DOCUMENT_ENTRY_NAME }

        // Then
        assertThat(docPart).isNotNull()
        assertThat(docPart!!.required).isTrue()
        assertThat(docPart.type).isEqualTo("application/json")
    }

    @Test
    fun `manifest parts 에 모든 media entry 가 포함되며 required false`() {
        // Given
        val document = createDocumentWithImage()

        // When
        val zipBytes = serializeToBytes(document)
        val manifest = parseManifest(zipBytes)
        val entries = readAllEntries(zipBytes)
        val mediaEntryNames = entries
            .filter { it.name.startsWith(DnoteFormat.MEDIA_DIRECTORY_PREFIX) }
            .map { it.name }

        // Then
        val mediaParts = manifest.parts.filter {
            it.name.startsWith(DnoteFormat.MEDIA_DIRECTORY_PREFIX)
        }
        assertThat(mediaParts).hasSize(mediaEntryNames.size)
        mediaParts.forEach { part ->
            assertThat(mediaEntryNames).contains(part.name)
            assertThat(part.required).isFalse()
        }
    }

    @Test
    fun `manifest parts 에는 mimetype 이 포함되지 않음 (P9)`() {
        // Given
        val document = createDocumentWithImage()

        // When
        val manifest = parseManifest(serializeToBytes(document))

        // Then
        val mimetypePart = manifest.parts.firstOrNull {
            it.name == DnoteFormat.MIMETYPE_ENTRY_NAME
        }
        assertThat(mimetypePart).isNull()
    }

    @Test
    fun `manifest parts 에는 manifest_json 자기 자신이 포함되지 않음 (P9)`() {
        // Given
        val document = createDocumentWithImage()

        // When
        val manifest = parseManifest(serializeToBytes(document))

        // Then
        val selfPart = manifest.parts.firstOrNull {
            it.name == DnoteFormat.MANIFEST_ENTRY_NAME
        }
        assertThat(selfPart).isNull()
    }

    // ============================================================
    // 체크섬 형식 및 정확성
    // ============================================================

    @Test
    fun `모든 part checksum 은 sha256 prefix 를 가지며 64자 lowercase hex`() {
        // Given
        val document = createDocumentWithImage()

        // When
        val manifest = parseManifest(serializeToBytes(document))

        // Then
        val hexPattern = Regex("^[0-9a-f]{${DnoteFormat.CHECKSUM_HEX_LENGTH}}$")
        manifest.parts.forEach { part ->
            assertThat(part.checksum).startsWith(DnoteFormat.CHECKSUM_ALGORITHM_PREFIX)
            val hex = part.checksum.removePrefix(DnoteFormat.CHECKSUM_ALGORITHM_PREFIX)
            assertThat(hexPattern.matches(hex)).isTrue()
        }
    }

    @Test
    fun `document_json checksum 은 실제 entry bytes 의 SHA-256 과 일치`() {
        // Given
        val document = createTextOnlyDocument()

        // When
        val zipBytes = serializeToBytes(document)
        val entries = readAllEntries(zipBytes)
        val manifest = parseManifest(zipBytes)
        val documentEntry = entries.first { it.name == DnoteFormat.DOCUMENT_ENTRY_NAME }
        val docPart = manifest.parts.first { it.name == DnoteFormat.DOCUMENT_ENTRY_NAME }

        val expectedChecksum = "${DnoteFormat.CHECKSUM_ALGORITHM_PREFIX}" +
            documentEntry.content.sha256Hex()

        // Then
        assertThat(docPart.checksum).isEqualTo(expectedChecksum)
    }

    @Test
    fun `media entry checksum 은 실제 원본 byte 의 SHA-256 과 일치`() {
        // Given
        val originalImageBytes = "specific-image-content".toByteArray(Charsets.UTF_8)
        val document = createDocumentWithImage(imageBytes = originalImageBytes)

        // When
        val zipBytes = serializeToBytes(document)
        val entries = readAllEntries(zipBytes)
        val manifest = parseManifest(zipBytes)
        val mediaEntry = entries.first { it.name.startsWith(DnoteFormat.MEDIA_DIRECTORY_PREFIX) }
        val mediaPart = manifest.parts.first { it.name == mediaEntry.name }

        val expectedChecksum = "${DnoteFormat.CHECKSUM_ALGORITHM_PREFIX}" +
            originalImageBytes.sha256Hex()

        // Then: media entry 는 STORED 라 entry content == 원본
        assertThat(mediaEntry.content).isEqualTo(originalImageBytes)
        assertThat(mediaPart.checksum).isEqualTo(expectedChecksum)
    }

    // ============================================================
    // ImageElement 분리 동작 검증
    // ============================================================

    @Test
    fun `직렬화 후 원본 Document 의 ImageElement imageData 는 변경되지 않음 (P3 deep-copy)`() {
        // Given
        val originalBase64 = Base64.getEncoder().encodeToString(
            "deep-copy-test".toByteArray(Charsets.UTF_8)
        )
        val document = Document()
        val section = Section()
        val paragraph = Paragraph()
        val image = ImageElement(
            imageData = originalBase64,
            mimeType = "image/png",
            originalWidth = 50,
            originalHeight = 50,
            bounds = RectEMU(0, 0, 100, 100)
        )
        paragraph.addElement(image)
        section.addParagraph(paragraph)
        document.addSection(section)

        // When
        serializeToBytes(document)

        // Then: 원본은 그대로
        val originalImage = document.sections[0].paragraphs[0].elements[0] as ImageElement
        assertThat(originalImage.imageData).isEqualTo(originalBase64)
    }

    @Test
    fun `media entry 이름은 referenceKey 형식 (media slash image dash uuid dot ext)`() {
        // Given
        val document = createDocumentWithImage(mimeType = "image/jpeg")

        // When
        val entries = readAllEntries(serializeToBytes(document))
        val mediaEntry = entries.first { it.name.startsWith(DnoteFormat.MEDIA_DIRECTORY_PREFIX) }

        // Then: "media/image-{uuid}.jpg" 형식 (P2 결정)
        val pattern = Regex(
            "^${DnoteFormat.MEDIA_DIRECTORY_PREFIX}image-[0-9a-fA-F-]{36}\\.jpg$"
        )
        assertThat(pattern.matches(mediaEntry.name)).isTrue()
    }

    @Test
    fun `media entry 확장자는 mimeType 별로 정확히 매핑 (png jpg webp)`() {
        // Given
        val pngDoc = createDocumentWithImage(mimeType = "image/png")
        val jpegDoc = createDocumentWithImage(mimeType = "image/jpeg")
        val webpDoc = createDocumentWithImage(mimeType = "image/webp")

        // When
        val pngEntries = readAllEntries(serializeToBytes(pngDoc))
        val jpegEntries = readAllEntries(serializeToBytes(jpegDoc))
        val webpEntries = readAllEntries(serializeToBytes(webpDoc))

        val pngMedia = pngEntries.first { it.name.startsWith(DnoteFormat.MEDIA_DIRECTORY_PREFIX) }
        val jpegMedia = jpegEntries.first { it.name.startsWith(DnoteFormat.MEDIA_DIRECTORY_PREFIX) }
        val webpMedia = webpEntries.first { it.name.startsWith(DnoteFormat.MEDIA_DIRECTORY_PREFIX) }

        // Then
        assertThat(pngMedia.name).endsWith(".png")
        assertThat(jpegMedia.name).endsWith(".jpg")
        assertThat(webpMedia.name).endsWith(".webp")
    }

    // ============================================================
    // 자원 관리 (인터페이스 계약)
    // ============================================================

    @Test
    fun `M1 - serialize does not close output stream`() {
        // Given
        val document = createTextOnlyDocument()
        var closeCalled = false
        val output = object : ByteArrayOutputStream() {
            override fun close() {
                closeCalled = true
                super.close()
            }
        }

        // When
        serializer.serialize(document, output)

        // Then
        assertThat(closeCalled).isFalse()
    }

    @Test
    fun `여러 번 serialize 호출 가능 (idempotent)`() {
        // Given
        val document = createTextOnlyDocument()

        // When: 동일 Document 를 두 번 직렬화
        val bytes1 = serializeToBytes(document)
        val bytes2 = serializeToBytes(document)

        // Then: 두 결과 모두 유효한 ZIP 이며 동일 entry 구조 (createdAt 시각만 다를 수 있음)
        val entries1 = readAllEntries(bytes1)
        val entries2 = readAllEntries(bytes2)
        assertThat(entries1.map { it.name }).isEqualTo(entries2.map { it.name })
    }
}
