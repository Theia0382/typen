package com.starpiece.typen.document.storage.adapter.typen.serializer.typen

import com.starpiece.typen.document.CorruptedContainerException
import com.starpiece.typen.document.FormatDetector
import com.starpiece.typen.document.ImportLimits
import com.starpiece.typen.document.InputTooLargeException
import com.starpiece.typen.document.TypenImportInspector
import com.starpiece.typen.document.TypenManifest
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.v3.TypenV3Reader
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

/**
 * [TypenImportInspector] 의 구현 — 상태가 없다. Library 의 가져오기가 DI 로 받는다.
 *
 * @property formatDetector 첫 단계의 형식 식별.
 * @property codecs 열기 즉시 적재분을 가리는 3.0 항목 이름.
 */
internal class DefaultTypenImportInspector(
    private val formatDetector: FormatDetector,
    private val codecs: ContainerCodecs,
) : TypenImportInspector {

    /** [TypenImportInspector.inspect] 의 구현 — 네 단계는 인터페이스 KDoc 의 순서다. */
    override fun inspect(file: File, limits: ImportLimits) {
        FileInputStream(file).use { formatDetector.verifyMagic(it) }
        val local = scanLocal(file, limits)
        checkTotals(local, limits)
        verifyCentral(file, local, limits)
    }

    private val manifestJson by lazy { TypenDocumentSerializer.createDefaultJson() }

    /** 로컬 순차 단계가 센 항목 하나. */
    private class LocalRecord(val name: String, val size: Long, val crc: Long)

    /** 로컬 순차 단계의 결과 — 항목 열과 manifest 의 형식 Major(해석하지 못했으면 `null`). */
    private class LocalScan(val records: List<LocalRecord>, val major: Int?)

    private fun scanLocal(file: File, limits: ImportLimits): LocalScan {
        val records = ArrayList<LocalRecord>()
        val names = HashSet<String>()
        var major: Int? = null
        val buffer = ByteArray(BUFFER_SIZE)
        try {
            ZipInputStream(BufferedInputStream(FileInputStream(file), BUFFER_SIZE)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    checkEntryName(entry.name, records.size + 1, limits)
                    if (!names.add(entry.name)) {
                        throw CorruptedContainerException("같은 이름의 항목이 둘 이상입니다 (entry=${entry.name})")
                    }
                    val manifestBytes = if (entry.name == TypenFormat.MANIFEST_ENTRY_NAME) ByteArrayOutputStream() else null
                    val crc = CRC32()
                    val size = drain(zip, buffer, crc, manifestBytes, entry.name, limits)
                    records += LocalRecord(entry.name, size, crc.value)
                    if (manifestBytes != null) major = manifestMajor(manifestBytes.toByteArray())
                }
            }
        } catch (e: ZipException) {
            throw CorruptedContainerException(".typen 컨테이너의 로컬 헤더를 읽지 못했습니다", e)
        } catch (e: EOFException) {
            throw CorruptedContainerException(".typen 컨테이너가 잘려 있습니다 (EOF)", e)
        }
        return LocalScan(records, major)
    }

    private fun checkTotals(scan: LocalScan, limits: ImportLimits) {
        if (scan.major in TypenV3Reader.MAJORS) {
            val eager = scan.records.filter { isEager(it.name) }.sumOf { it.size }
            if (eager > limits.maxEagerUncompressedBytes) {
                throw InputTooLargeException(
                    InputTooLargeException.Limit.EAGER_TOTAL,
                    "열기 즉시 적재분이 상한을 넘습니다 (size=$eager, limit=${limits.maxEagerUncompressedBytes})",
                )
            }
        } else {
            val total = scan.records.sumOf { it.size }
            if (total > limits.maxLegacyTotalUncompressedBytes) {
                throw InputTooLargeException(
                    InputTooLargeException.Limit.LEGACY_TOTAL,
                    "2.x 전 항목 합이 상한을 넘습니다 (size=$total, limit=${limits.maxLegacyTotalUncompressedBytes})",
                )
            }
        }
    }

    private fun verifyCentral(file: File, scan: LocalScan, limits: ImportLimits) {
        val buffer = ByteArray(BUFFER_SIZE)
        try {
            ZipFile(file).use { zip ->
                if (zip.size() != scan.records.size) {
                    throw CorruptedContainerException(
                        "로컬 헤더와 중앙 디렉터리의 항목 수가 다릅니다 (local=${scan.records.size}, central=${zip.size()})"
                    )
                }
                val entries = zip.entries()
                var index = 0
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    val record = scan.records[index]
                    if (entry.name != record.name) {
                        throw CorruptedContainerException(
                            "로컬 헤더와 중앙 디렉터리의 항목 순서 · 이름이 다릅니다 (index=$index, local=${record.name}, central=${entry.name})"
                        )
                    }
                    if (entry.size > limits.maxEntryUncompressedBytes) throw entryTooLarge(entry.name, entry.size, limits)
                    if (entry.method == ZipEntry.STORED && entry.compressedSize != entry.size) {
                        throw CorruptedContainerException("STORED 항목의 선언 크기가 서로 다릅니다 (entry=${entry.name})")
                    }
                    val crc = CRC32()
                    val size = zip.getInputStream(entry).use { drain(it, buffer, crc, null, entry.name, limits) }
                    if (size != entry.size || crc.value != entry.crc || size != record.size || crc.value != record.crc) {
                        throw CorruptedContainerException(
                            "항목의 선언 크기 · CRC 가 실제와 다르거나 두 해석이 다른 바이트를 봅니다 (entry=${entry.name})"
                        )
                    }
                    index++
                }
            }
        } catch (e: ZipException) {
            throw CorruptedContainerException(".typen 컨테이너의 중앙 디렉터리를 읽지 못했습니다", e)
        } catch (e: EOFException) {
            throw CorruptedContainerException(".typen 컨테이너가 잘려 있습니다 (EOF)", e)
        }
    }

    /**
     * [input] 을 끝까지 흘려 읽으며 바이트 수와 [crc] 를 센다 — 항목 상한을 넘는 순간 거부한다. [sink] 가 있으면 읽은 바이트를
     * 그곳에도 쓴다(manifest).
     */
    private fun drain(
        input: InputStream,
        buffer: ByteArray,
        crc: CRC32,
        sink: ByteArrayOutputStream?,
        name: String,
        limits: ImportLimits,
    ): Long {
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) return total
            total += read
            if (total > limits.maxEntryUncompressedBytes) throw entryTooLarge(name, total, limits)
            crc.update(buffer, 0, read)
            sink?.write(buffer, 0, read)
        }
    }

    /**
     * 항목 이름 판정 — 이름 길이 · 순번(항목 수) 상한, 그리고 기기(Android libcore)와 호스트 JDK 의 판정이 갈리는 이름:
     * - 기기가 거부하고 호스트가 받아들이는 이름 — NUL 이 든 이름 · `/` 로 시작하는 이름 · 경로 구분자로 나눈 요소가 정확히
     *   `..` 인 이름(`foo..bar` 는 해당 없음)
     * - UTF-8 로 풀리지 않는 이름 — 호스트는 그 항목에서 [ZipException] 으로 거부하고, 기기는 대체 문자(U+FFFD)로 풀어
     *   받아들인다. 대체 문자가 든 이름을 거부해 두 구현이 같은 판정(손상)에 이르게 한다. 앱이 쓰는 이름은 ASCII 다
     */
    private fun checkEntryName(name: String, ordinal: Int, limits: ImportLimits) {
        val nameBytes = name.toByteArray(Charsets.UTF_8).size
        if (nameBytes > limits.maxEntryNameBytes) {
            throw InputTooLargeException(
                InputTooLargeException.Limit.ENTRY_NAME_LENGTH,
                "항목 이름이 상한을 넘습니다 (bytes=$nameBytes, limit=${limits.maxEntryNameBytes})",
            )
        }
        if (ordinal > limits.maxEntryCount) {
            throw InputTooLargeException(
                InputTooLargeException.Limit.ENTRY_COUNT,
                "항목 수가 상한을 넘습니다 (limit=${limits.maxEntryCount})",
            )
        }
        if (name.contains('\u0000') || name.contains('\uFFFD') || name.startsWith("/") || name.split('/').any { it == ".." }) {
            throw CorruptedContainerException("허용되지 않는 항목 이름입니다 (entry=$name)")
        }
    }

    private fun entryTooLarge(name: String, size: Long, limits: ImportLimits) = InputTooLargeException(
        InputTooLargeException.Limit.ENTRY_SIZE,
        "항목 하나의 풀린 크기가 상한을 넘습니다 (entry=$name, size≥$size, limit=${limits.maxEntryUncompressedBytes})",
    )

    /** 3.x 판을 열 때 한꺼번에 메모리에 오르는 항목인가 — manifest(파사드 probe) · 구조 · 페이지 LOD · 이미지 LOD. */
    private fun isEager(name: String): Boolean =
        name == TypenFormat.MANIFEST_ENTRY_NAME ||
            name == TypenFormat.DOCUMENT_ENTRY_NAME ||
            codecs.entries.isPageLod(name) ||
            codecs.entries.isImageLod(name)

    private fun manifestMajor(bytes: ByteArray): Int? = try {
        TypenManifest.parse(manifestJson, bytes).formatVersion.major
    } catch (e: CorruptedContainerException) {
        // 해석은 열기가 다시 하고 분류한다 — 여기서는 판을 모른다는 사실만 쓴다.
        null
    }

    private companion object {
        const val BUFFER_SIZE = 64 * 1024
    }
}
