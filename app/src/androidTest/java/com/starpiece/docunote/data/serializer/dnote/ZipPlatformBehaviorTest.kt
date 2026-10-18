package com.starpiece.docunote.data.serializer.dnote

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * `.dnote` 3.x 판 컨테이너가 기대는 플랫폼 `java.util.zip` · 파일시스템 거동의 특성 테스트 — 기기에서 돈다.
 *
 * 3.0 의 저장은 바뀌지 않은 항목을 옛 컨테이너에서 바이트 그대로 옮겨 쓰고(STORED 항목을 원래 크기 · CRC 로 연 뒤 바이트
 * 복사), 세션은 연 `ZipFile` 핸들로 원자 교체 · 삭제 뒤에도 옛 내용을 읽는다고 가정한다. JVM(OpenJDK)에서는 이 성질이
 * 성립하지만 Android 의 `java.util.zip`(libcore)과 기기 파일시스템에서도 같은지 여기서 확인한다. 다르면 세션 · 옮겨 쓰기
 * 설계가 성립하지 않는다.
 *
 * 1. STORED 항목을 원본 크기 · CRC 로 옮겨 쓰면 바이트가 같다
 * 2. 손상된 STORED 항목을 옮기면 `ZipOutputStream` 이 CRC 불일치로 `ZipException` 을 던진다(손상이 조용히 새 파일로
 *    옮겨 가지 않는다). 그 항목을 `ZipFile` 로 읽기만 하면 CRC 를 검사하지 않는다 — 지연 읽기는 직접 검증해야 한다
 * 3. 열린 `ZipFile` 은 같은 경로가 원자 교체된 뒤에도, 그 파일이 지워진 뒤에도 옛 바이트를 읽는다
 */
@RunWith(AndroidJUnit4::class)
class ZipPlatformBehaviorTest {

    private lateinit var dir: File

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        dir = File(context.cacheDir, "zip-platform-behavior").apply {
            deleteRecursively()
            mkdirs()
        }
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun storedEntry_copiedWithSourceSizeAndCrc_isByteIdentical() {
        val source = writeZip(File(dir, "source.zip"), PAGE_ENTRY to PAGE_BYTES)
        val copy = File(dir, "copy.zip")

        ZipFile(source).use { zip -> copyStoredEntries(zip, copy) }

        ZipFile(copy).use { zip ->
            val entry = zip.getEntry(PAGE_ENTRY)
            assertThat(entry.method).isEqualTo(ZipEntry.STORED)
            assertThat(zip.getInputStream(entry).use { it.readBytes() }).isEqualTo(PAGE_BYTES)
        }
    }

    @Test
    fun corruptedStoredEntry_readDoesNotCheckCrc_butCopyThrowsZipException() {
        val source = writeZip(File(dir, "source.zip"), PAGE_ENTRY to PAGE_BYTES)
        val corrupted = corruptFirstOccurrence(source, File(dir, "corrupted.zip"), PAGE_BYTES)

        ZipFile(corrupted).use { zip ->
            val read = zip.getInputStream(zip.getEntry(PAGE_ENTRY)).use { it.readBytes() }
            assertThat(read).isNotEqualTo(PAGE_BYTES)
        }
        ZipFile(corrupted).use { zip ->
            val thrown = assertThrows(ZipException::class.java) { copyStoredEntries(zip, File(dir, "copy.zip")) }
            assertThat(thrown).hasMessageThat().contains("crc")
        }
    }

    @Test
    fun openZipFile_readsOldBytes_afterAtomicReplaceAndDelete() {
        val live = writeZip(File(dir, "live.zip"), PAGE_ENTRY to PAGE_BYTES)
        val replacementBytes = byteArrayOf(9, 8, 7, 6)

        ZipFile(live).use { zip ->
            val replacement = writeZip(File(dir, "replacement.zip"), PAGE_ENTRY to replacementBytes)
            Files.move(
                replacement.toPath(),
                live.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
            assertThat(readEntry(zip)).isEqualTo(PAGE_BYTES)
            ZipFile(live).use { reopened -> assertThat(readEntry(reopened)).isEqualTo(replacementBytes) }

            assertThat(live.delete()).isTrue()
            assertThat(readEntry(zip)).isEqualTo(PAGE_BYTES)
        }
    }

    private fun readEntry(zip: ZipFile): ByteArray =
        zip.getInputStream(zip.getEntry(PAGE_ENTRY)).use { it.readBytes() }

    private fun writeZip(file: File, vararg entries: Pair<String, ByteArray>): File {
        ZipOutputStream(FileOutputStream(file)).use { out ->
            for ((name, bytes) in entries) {
                val crc = CRC32().apply { update(bytes) }.value
                out.putNextEntry(
                    ZipEntry(name).apply {
                        method = ZipEntry.STORED
                        size = bytes.size.toLong()
                        compressedSize = bytes.size.toLong()
                        this.crc = crc
                    }
                )
                out.write(bytes)
                out.closeEntry()
            }
        }
        return file
    }

    /** STORED 항목을 원본 `ZipEntry` 의 크기 · CRC 로 열고 바이트를 그대로 옮긴다 — 3.x 판 writer 의 옮겨 쓰기와 같은 순서. */
    private fun copyStoredEntries(source: ZipFile, target: File) {
        ZipOutputStream(FileOutputStream(target)).use { out ->
            for (entry in source.entries()) {
                out.putNextEntry(
                    ZipEntry(entry.name).apply {
                        method = ZipEntry.STORED
                        size = entry.size
                        compressedSize = entry.size
                        crc = entry.crc
                    }
                )
                source.getInputStream(entry).use { it.copyTo(out) }
                out.closeEntry()
            }
        }
    }

    /** [source] 에서 [content] 가 처음 나오는 자리의 가운데 바이트 하나를 뒤집은 사본을 [target] 에 쓴다. */
    private fun corruptFirstOccurrence(source: File, target: File, content: ByteArray): File {
        val bytes = source.readBytes()
        val offset = (0..bytes.size - content.size).first { start ->
            content.indices.all { bytes[start + it] == content[it] }
        }
        bytes[offset + content.size / 2] = (bytes[offset + content.size / 2].toInt() xor 0x5A).toByte()
        target.writeBytes(bytes)
        return target
    }

    private companion object {
        const val PAGE_ENTRY = "pages/p1/strokes"

        /** 손상 위치를 파일에서 유일하게 찾을 수 있도록 반복 없는 64 바이트(0 ~ 63). */
        val PAGE_BYTES = ByteArray(64) { it.toByte() }
    }
}
