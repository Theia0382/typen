package com.starpiece.docunote.data.serializer.dnote

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.exception.CorruptedContainerException
import com.starpiece.docunote.domain.exception.InvalidDnoteFormatException
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * [DnoteDocumentSerializer.deserialize] 손상 파일 시나리오 테스트 (Planning §5.2, C1~C10).
 *
 * 손상 케이스별로 정확한 예외 타입(reason 포함) 이 발생하는지 검증합니다.
 *
 * 테스트 ID 매핑 (Planning §5.2):
 * - C1: 빈 InputStream → InvalidDnoteFormatException(EMPTY_FILE)
 *       (Stage 3 사전 4 byte 헤더 검사로 분류 — Planning C1 의 MISSING_MIMETYPE_ENTRY 보다 정밀)
 * - C2: ZIP 헤더 없는 byte (텍스트) → InvalidDnoteFormatException(EMPTY_FILE) 또는
 *       CorruptedContainerException — 사전 헤더가 4 byte 미만이면 EMPTY_FILE,
 *       4 byte 이상이지만 PK 가 아니면 ZipException → CorruptedContainerException
 * - C3: ZIP 이지만 첫 entry 가 mimetype 이 아님 → InvalidDnoteFormatException(MISSING_MIMETYPE_ENTRY)
 * - C4: mimetype 내용 불일치 → InvalidDnoteFormatException(MIMETYPE_CONTENT_MISMATCH)
 * - C5: manifest.json 누락 → CorruptedContainerException
 * - C6: manifest.json 손상 (잘못된 JSON) → CorruptedContainerException
 * - C7: document.json 누락 → CorruptedContainerException
 * - C8: document.json 손상 → DeserializationException 계열 (구현은 DeserializationException 으로 wrap)
 * - C9: document.json SHA-256 불일치 → CorruptedContainerException
 * - C10: manifest 명시 미디어 part 누락 → CorruptedContainerException
 */
class DnoteDocumentSerializerCorruptedTest {

    private val serializer = DnoteDocumentSerializer()
    private val parserJson = kotlinx.serialization.json.Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    // ============================================================
    // 헬퍼: 정상 .dnote 생성 + ZIP 변형
    // ============================================================

    private fun createValidTextDocument(): Document {
        val document = Document()
        val section = Section()
        val paragraph = Paragraph()
        paragraph.addElement(Run(text = "Hello"))
        section.addParagraph(paragraph)
        document.addSection(section)
        return document
    }

    private fun createValidImageDocument(): Document {
        val document = Document()
        val section = Section()
        val paragraph = Paragraph()
        paragraph.addElement(
            ImageElement(
                imageData = Base64.getEncoder().encodeToString(
                    "img-bytes".toByteArray(Charsets.UTF_8)
                ),
                mimeType = "image/png",
                originalWidth = 50,
                originalHeight = 50,
                bounds = RectEMU(0, 0, 1_000_000, 1_000_000)
            )
        )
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

    /** 정상 .dnote 의 모든 entry 를 (name, method, content) 형태로 추출. */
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

    /**
     * 임의의 entry 목록으로 새 ZIP 을 생성합니다 (테스트 fixture 용).
     *
     * STORED entry 는 size/crc 를 사전 설정해야 합니다.
     */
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

    // ============================================================
    // C1: 빈 InputStream
    // ============================================================

    @Test
    fun `C1 - 빈 byte array 는 EMPTY_FILE 로 거부`() {
        val ex = runCatching { serializer.deserialize(ByteArrayInputStream(ByteArray(0))) }
            .exceptionOrNull()

        assertThat(ex).isInstanceOf(InvalidDnoteFormatException::class.java)
        assertThat((ex as InvalidDnoteFormatException).reason)
            .isEqualTo(InvalidDnoteFormatException.Reason.EMPTY_FILE)
    }

    // ============================================================
    // C2: ZIP 헤더 없는 byte (텍스트 파일)
    // ============================================================

    @Test
    fun `C2 - 텍스트 파일 (ZIP 헤더 없음) 는 도메인 예외로 거부`() {
        // Given: 4 byte 이상의 텍스트 (ZIP 헤더 PK 03 04 가 아님)
        val textBytes = "this is plain text not a zip".toByteArray(Charsets.UTF_8)

        // When
        val ex = runCatching { serializer.deserialize(ByteArrayInputStream(textBytes)) }
            .exceptionOrNull()

        // Then: 사전 EMPTY_FILE 검사는 통과(4 byte 이상). ZipInputStream 동작에 따라 두 경로 가능:
        // 1) nextEntry=null → firstEntry==true → InvalidDnoteFormatException(MISSING_MIMETYPE_ENTRY)
        // 2) ZipException → CorruptedContainerException
        // 양쪽 모두 사용자에게 "올바르지 않은 파일" 로 표시되므로 OR 검증.
        val isInvalidFormat = ex is InvalidDnoteFormatException &&
            ex.reason == InvalidDnoteFormatException.Reason.MISSING_MIMETYPE_ENTRY
        val isCorrupted = ex is CorruptedContainerException
        assertThat(isInvalidFormat || isCorrupted).isTrue()
    }

    // ============================================================
    // C3: ZIP 이지만 mimetype entry 없음 (다른 첫 entry)
    // ============================================================

    @Test
    fun `C3 - ZIP 이지만 첫 entry 가 mimetype 이 아니면 MISSING_MIMETYPE_ENTRY`() {
        // Given: 첫 entry 가 "wrong-first.txt"
        val zipBytes = buildZip(
            listOf(
                EntryRaw("wrong-first.txt", ZipEntry.DEFLATED, "x".toByteArray()),
                EntryRaw(DnoteFormat.MANIFEST_ENTRY_NAME, ZipEntry.DEFLATED, "{}".toByteArray())
            )
        )

        // When
        val ex = runCatching { serializer.deserialize(ByteArrayInputStream(zipBytes)) }
            .exceptionOrNull()

        // Then
        assertThat(ex).isInstanceOf(InvalidDnoteFormatException::class.java)
        assertThat((ex as InvalidDnoteFormatException).reason)
            .isEqualTo(InvalidDnoteFormatException.Reason.MISSING_MIMETYPE_ENTRY)
    }

    // ============================================================
    // C4: mimetype 내용 불일치
    // ============================================================

    @Test
    fun `C4 - mimetype entry 내용이 다른 MIME 이면 MIMETYPE_CONTENT_MISMATCH`() {
        // Given: 첫 entry 는 mimetype 이지만 내용이 다른 MIME
        val wrongMime = "application/epub+zip".toByteArray(Charsets.UTF_8)
        val mimetypeEntry = EntryRaw(DnoteFormat.MIMETYPE_ENTRY_NAME, ZipEntry.STORED, wrongMime)
        val zipBytes = buildZip(listOf(mimetypeEntry))

        // When
        val ex = runCatching { serializer.deserialize(ByteArrayInputStream(zipBytes)) }
            .exceptionOrNull()

        // Then
        assertThat(ex).isInstanceOf(InvalidDnoteFormatException::class.java)
        assertThat((ex as InvalidDnoteFormatException).reason)
            .isEqualTo(InvalidDnoteFormatException.Reason.MIMETYPE_CONTENT_MISMATCH)
    }

    // ============================================================
    // C5: manifest.json 누락
    // ============================================================

    @Test
    fun `C5 - manifest_json 이 누락되면 CorruptedContainerException`() {
        // Given: 정상 직렬화된 .dnote 에서 manifest.json 만 제거
        val original = serializeToBytes(createValidTextDocument())
        val entries = readAllRawEntries(original)
            .filter { it.name != DnoteFormat.MANIFEST_ENTRY_NAME }
        val tampered = buildZip(entries)

        // When
        val ex = runCatching { serializer.deserialize(ByteArrayInputStream(tampered)) }
            .exceptionOrNull()

        // Then
        assertThat(ex).isInstanceOf(CorruptedContainerException::class.java)
        assertThat(ex!!.message).contains(DnoteFormat.MANIFEST_ENTRY_NAME)
    }

    // ============================================================
    // C6: manifest.json 손상 (잘못된 JSON)
    // ============================================================

    @Test
    fun `C6 - manifest_json 이 잘못된 JSON 이면 CorruptedContainerException`() {
        // Given: manifest.json 내용을 잘못된 JSON 으로 교체
        val original = serializeToBytes(createValidTextDocument())
        val entries = readAllRawEntries(original).map { raw ->
            if (raw.name == DnoteFormat.MANIFEST_ENTRY_NAME) {
                raw.copy(content = "{ this is not valid json }".toByteArray(Charsets.UTF_8))
            } else raw
        }
        val tampered = buildZip(entries)

        // When
        val ex = runCatching { serializer.deserialize(ByteArrayInputStream(tampered)) }
            .exceptionOrNull()

        // Then
        assertThat(ex).isInstanceOf(CorruptedContainerException::class.java)
    }

    // ============================================================
    // C7: document.json 누락
    // ============================================================

    @Test
    fun `C7 - document_json 이 누락되면 CorruptedContainerException`() {
        // Given: 정상 직렬화된 .dnote 에서 document.json 제거.
        // verifyChecksums 단계 또는 documentBytes null 체크 단계에서 검출됨.
        val original = serializeToBytes(createValidTextDocument())
        val entries = readAllRawEntries(original)
            .filter { it.name != DnoteFormat.DOCUMENT_ENTRY_NAME }
        val tampered = buildZip(entries)

        // When
        val ex = runCatching { serializer.deserialize(ByteArrayInputStream(tampered)) }
            .exceptionOrNull()

        // Then
        assertThat(ex).isInstanceOf(CorruptedContainerException::class.java)
        assertThat(ex!!.message).contains(DnoteFormat.DOCUMENT_ENTRY_NAME)
    }

    // ============================================================
    // C8: document.json 파싱 실패
    // ============================================================

    @Test
    fun `C8 - document_json 이 잘못된 JSON 이면 검증 단계에서 거부`() {
        // Given: document.json 내용을 잘못된 JSON 으로 교체.
        // 단, manifest 의 SHA-256 은 원본 기준이므로 verifyChecksums 가 먼저 실패하여
        // CorruptedContainerException 이 발생합니다 (P11 흐름과 일치).
        val original = serializeToBytes(createValidTextDocument())
        val entries = readAllRawEntries(original).map { raw ->
            if (raw.name == DnoteFormat.DOCUMENT_ENTRY_NAME) {
                raw.copy(content = "{ broken document json }".toByteArray(Charsets.UTF_8))
            } else raw
        }
        val tampered = buildZip(entries)

        // When
        val ex = runCatching { serializer.deserialize(ByteArrayInputStream(tampered)) }
            .exceptionOrNull()

        // Then
        // verifyChecksums 가 먼저 검출 → CorruptedContainerException
        assertThat(ex).isInstanceOf(CorruptedContainerException::class.java)
    }

    // ============================================================
    // C9: document.json SHA-256 불일치
    // ============================================================

    @Test
    fun `C9 - document_json 이 manifest 체크섬과 불일치하면 CorruptedContainerException`() {
        // Given: document.json 의 마지막 byte 1 개를 변조.
        // ZIP CRC 는 entry 작성 시 자동 재계산되지만, manifest 의 SHA-256 은
        // 원본 byte 기준이므로 verifyChecksums 가 불일치를 검출합니다.
        val original = serializeToBytes(createValidTextDocument())
        val entries = readAllRawEntries(original).map { raw ->
            if (raw.name == DnoteFormat.DOCUMENT_ENTRY_NAME) {
                // ZIP entry 는 DEFLATED 라 readAllRawEntries 는 inflate 후 byte 반환.
                // buildZip 에서 다시 deflate 되므로 실제로 manifest 가 기대한 SHA-256 과 달라짐.
                // 추가로 1-byte 변조하여 inflate 결과 자체도 달라지게 함.
                val mutated = raw.content.copyOf().apply { this[0] = (this[0] + 1).toByte() }
                raw.copy(content = mutated)
            } else raw
        }
        val tampered = buildZip(entries)

        // When
        val ex = runCatching { serializer.deserialize(ByteArrayInputStream(tampered)) }
            .exceptionOrNull()

        // Then: 체크섬 불일치 또는 변조 로 인한 CorruptedContainerException 또는
        // (운이 좋아 JSON 파싱은 통과해도) manifest checksum 비교 단계에서 거부.
        assertThat(ex).isInstanceOf(Throwable::class.java)
        // 체크섬 검증 단계는 가장 먼저 트리거됨 → 메시지에 "체크섬 불일치" 포함.
        assertThat(ex).isInstanceOf(CorruptedContainerException::class.java)
        assertThat(ex!!.message).contains("체크섬")
    }

    // ============================================================
    // C10: 미디어 part 누락 (manifest 에 명시되어 있는데 entry 누락)
    // ============================================================

    @Test
    fun `C10 - manifest 명시 media part 가 ZIP entry 에 누락되면 검출`() {
        // Given: ImageElement 가 있는 정상 .dnote 에서 미디어 entry 만 제거
        val original = serializeToBytes(createValidImageDocument())
        val entries = readAllRawEntries(original)
            .filter { !it.name.startsWith(DnoteFormat.MEDIA_DIRECTORY_PREFIX) }
        val tampered = buildZip(entries)

        // When
        val ex = runCatching { serializer.deserialize(ByteArrayInputStream(tampered)) }
            .exceptionOrNull()

        // Then: media part 는 required = false 이므로 verifyChecksums 단계에서는 통과.
        // restoreImages 가 ImageElement.imageData (referenceKey) 를 복원하다가
        // entry 가 없음을 검출하여 CorruptedContainerException 을 throw.
        assertThat(ex).isInstanceOf(CorruptedContainerException::class.java)
        assertThat(ex!!.message).contains(DnoteFormat.MEDIA_DIRECTORY_PREFIX)
    }

}
