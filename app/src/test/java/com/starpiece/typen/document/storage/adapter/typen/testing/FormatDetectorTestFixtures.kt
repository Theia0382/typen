package com.starpiece.typen.document.storage.adapter.typen.testing

import com.starpiece.typen.document.FormatDetector
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.TypenFormat
import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * [FormatDetector] 테스트용 in-memory ZIP fixture 헬퍼.
 *
 * 다양한 시나리오의 .typen ZIP 바이트 배열을 생성합니다:
 * - 정상 .typen (mimetype STORED + 정확한 MIME_TYPE)
 * - 끝 개행 포함 mimetype
 * - mimetype 내용 불일치 (예: EPUB MIME)
 * - mimetype entry 누락 (첫 entry가 manifest.json)
 * - 첫 entry 가 mimetype 이 아닌 큰 항목 · mimetype 내용 뒤에 큰 꼬리가 붙은 항목 (첫 항목 짧은 읽기 검증)
 * - 첫 entry 이름이 mimetype 과 길이만 같은 항목 (앞부분 이름 바이트 대조 검증)
 *
 * 원천에서 읽어 간 바이트 수를 세는 [CountingInputStream] 도 함께 둔다 — [FormatDetector] 와 2.x reader 의 첫 항목 짧은 읽기
 * 테스트가 같은 계수기를 쓴다.
 *
 * EPUB 관례 따라 mimetype entry는 STORED(무압축)로 생성합니다.
 */
object FormatDetectorTestFixtures {

    /**
     * 정상 .typen ZIP 바이트 배열.
     *
     * 첫 entry: "mimetype" (STORED, 내용 = [TypenFormat.MIME_TYPE])
     */
    fun createValidTypenBytes(): ByteArray =
        createTypenBytesWithMimetype(TypenFormat.MIME_TYPE)

    /**
     * 끝에 LF 개행이 포함된 mimetype을 가진 .typen ZIP.
     *
     * trimEnd 검증용 (FormatDetector가 끝 개행을 제거하고 비교해야 함).
     */
    fun createValidTypenBytesWithTrailingNewline(): ByteArray =
        createTypenBytesWithMimetype(TypenFormat.MIME_TYPE + "\n")

    /**
     * mimetype 내용이 다른 형식의 ZIP.
     *
     * @param actualMime 실제 mimetype 내용 (예: "application/epub+zip")
     */
    fun createMimetypeMismatchBytes(actualMime: String): ByteArray =
        createTypenBytesWithMimetype(actualMime)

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
     * 첫 entry 가 [size] 바이트 STORED 항목 `big.bin` 인 ZIP — 첫 항목 이름을 내용보다 먼저 검사하는지 본다.
     */
    fun createLargeFirstEntryBytes(size: Int): ByteArray = storedZip("big.bin", ByteArray(size) { (it % 251).toByte() })

    /**
     * mimetype 내용(정확한 [TypenFormat.MIME_TYPE]) 뒤에 [tailSize] 바이트가 더 붙은 STORED 첫 항목 — 내용을 판정에
     * 필요한 만큼만 읽는지 본다.
     */
    fun createOversizedMimetypeBytes(tailSize: Int): ByteArray =
        storedZip(
            TypenFormat.MIMETYPE_ENTRY_NAME,
            TypenFormat.MIME_TYPE.toByteArray(Charsets.UTF_8) + ByteArray(tailSize) { 'x'.code.toByte() },
        )

    /** 첫 entry 이름이 [name] 이고 내용은 정확한 [TypenFormat.MIME_TYPE] 인 STORED ZIP. */
    fun createMisnamedFirstEntryBytes(name: String): ByteArray =
        storedZip(name, TypenFormat.MIME_TYPE.toByteArray(Charsets.UTF_8))

    /** 항목 하나([name] · [bytes], STORED)의 ZIP. */
    private fun storedZip(name: String, bytes: ByteArray): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            val entry = ZipEntry(name).apply {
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

    /**
     * 지정된 mimetype 내용으로 .typen ZIP 생성 (STORED, 무압축).
     *
     * @param mimetypeContent mimetype entry 내용
     */
    private fun createTypenBytesWithMimetype(mimetypeContent: String): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            val bytes = mimetypeContent.toByteArray(Charsets.UTF_8)
            val entry = ZipEntry(TypenFormat.MIMETYPE_ENTRY_NAME).apply {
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

    /** 원천에서 읽어 간 바이트 수를 세는 mark 미지원 스트림 — 끝까지 읽기 전에 거부했는지 본다. */
    class CountingInputStream(delegate: InputStream) : FilterInputStream(delegate) {
        var count = 0L
            private set

        override fun markSupported(): Boolean = false

        override fun read(): Int = super.read().also { if (it >= 0) count++ }

        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) count += it }

        override fun skip(n: Long): Long = super.skip(n).also { count += it }
    }
}
