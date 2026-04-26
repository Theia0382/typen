package com.starpiece.docunote.data.serializer.dnote

import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * [FormatDetector] 테스트용 in-memory ZIP fixture 헬퍼.
 *
 * 다양한 시나리오의 .dnote ZIP 바이트 배열을 생성합니다:
 * - 정상 .dnote (mimetype STORED + 정확한 MIME_TYPE)
 * - 끝 개행 포함 mimetype
 * - mimetype 내용 불일치 (예: EPUB MIME)
 * - mimetype entry 누락 (첫 entry가 manifest.json)
 *
 * EPUB 관례 따라 mimetype entry는 STORED(무압축)로 생성합니다.
 */
internal object FormatDetectorTestFixtures {

    /**
     * 정상 .dnote ZIP 바이트 배열.
     *
     * 첫 entry: "mimetype" (STORED, 내용 = [DnoteFormat.MIME_TYPE])
     */
    fun createValidDnoteBytes(): ByteArray =
        createDnoteBytesWithMimetype(DnoteFormat.MIME_TYPE)

    /**
     * 끝에 LF 개행이 포함된 mimetype을 가진 .dnote ZIP.
     *
     * trimEnd 검증용 (FormatDetector가 끝 개행을 제거하고 비교해야 함).
     */
    fun createValidDnoteBytesWithTrailingNewline(): ByteArray =
        createDnoteBytesWithMimetype(DnoteFormat.MIME_TYPE + "\n")

    /**
     * mimetype 내용이 다른 형식의 ZIP.
     *
     * @param actualMime 실제 mimetype 내용 (예: "application/epub+zip")
     */
    fun createMimetypeMismatchBytes(actualMime: String): ByteArray =
        createDnoteBytesWithMimetype(actualMime)

    /**
     * mimetype entry 없이 manifest.json만 가진 ZIP.
     *
     * 첫 entry가 "mimetype"이 아닐 때의 시나리오.
     */
    fun createMissingMimetypeBytes(): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("manifest.json"))
            zos.write("{}".toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        return baos.toByteArray()
    }

    /**
     * 지정된 mimetype 내용으로 .dnote ZIP 생성 (STORED, 무압축).
     *
     * @param mimetypeContent mimetype entry 내용
     */
    private fun createDnoteBytesWithMimetype(mimetypeContent: String): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            val bytes = mimetypeContent.toByteArray(Charsets.UTF_8)
            val entry = ZipEntry(DnoteFormat.MIMETYPE_ENTRY_NAME).apply {
                method = ZipEntry.STORED
                size = bytes.size.toLong()
                compressedSize = bytes.size.toLong()
                crc = CRC32().apply { update(bytes) }.value
            }
            zos.putNextEntry(entry)
            zos.write(bytes)
            zos.closeEntry()
        }
        return baos.toByteArray()
    }
}
