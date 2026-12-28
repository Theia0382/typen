package com.starpiece.typen.core.storage.serializer.typen

import com.starpiece.typen.core.document.exception.CorruptedContainerException
import com.starpiece.typen.core.document.exception.InputTooLargeException
import com.starpiece.typen.core.document.exception.InvalidTypenFormatException
import com.starpiece.typen.core.storage.serializer.typen.v3.TypenV3Entries
import com.starpiece.typen.core.storage.serializer.typen.v3.TypenV3Reader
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
 * Import 게이트의 기술 상한 — 정상 문서가 닿지 않는, 앱이 메모리에 올릴 수 없는 크기다(크기 정책이 아니다).
 *
 * 값의 원칙: 측정 기기 힙(512 MiB)에서 `ZipFile` 경로의 항목 읽기는 항목 크기의 약 2 배를 한 순간에 쓰므로 256 MiB 넘는 항목은
 * 읽기만으로 힙을 넘는다. 3.x 판(Major 3 · 4)을 열 때 한꺼번에 오르는 항목(manifest · 구조 · 전 LOD)은 해독이 원 바이트의 최대 약 3 배라
 * 합이 256 MiB 면 그것만으로 힙을 넘는다. 2.x reader 는 전 항목을 메모리에 쥔 채 구조를 해석하므로 그 합도 같은 원칙이다.
 * 항목 수 · 이름 길이는 정상 문서(항목 수 = 3 + 2 × 이미지 수 + 2 × 획 있는 페이지 수, 이름 수십 바이트)가 닿지 않는 값이다.
 *
 * @property maxEntryUncompressedBytes 항목 하나의 풀린 크기 상한.
 * @property maxEagerUncompressedBytes 3.x 판의 열기 즉시 적재분(manifest · `document.json` · 페이지 LOD · 이미지 LOD) 풀린 크기 합 상한.
 * @property maxLegacyTotalUncompressedBytes 2.x(또는 판 미상) 파일의 전 항목 풀린 크기 합 상한.
 * @property maxEntryCount 항목 수 상한.
 * @property maxEntryNameBytes 항목 이름의 UTF-8 바이트 수 상한.
 */
data class ImportLimits(
    val maxEntryUncompressedBytes: Long,
    val maxEagerUncompressedBytes: Long,
    val maxLegacyTotalUncompressedBytes: Long,
    val maxEntryCount: Int,
    val maxEntryNameBytes: Int,
) {
    companion object {
        /** 앱의 Import 게이트가 쓰는 값. */
        val DEFAULT = ImportLimits(
            maxEntryUncompressedBytes = 256L * 1024 * 1024,
            maxEagerUncompressedBytes = 256L * 1024 * 1024,
            maxLegacyTotalUncompressedBytes = 256L * 1024 * 1024,
            maxEntryCount = 16_384,
            maxEntryNameBytes = 1_024,
        )
    }
}

/**
 * 외부 `.typen` 의 ZIP 검사 게이트 — Import 가 스테이징 파일을 열기 전에 부른다. 통과한 파일은 뒤의 모든 읽기가 같은 항목 ·
 * 같은 바이트를 보고, 그 읽기가 기술 상한 안에 묶인다.
 *
 * Import 뒤의 읽기는 해석이 둘이다 — 3.x 판 열기 · 컨테이너 세션 · 본문 선검증은 중앙 디렉터리([ZipFile]), 2.x reader 는 로컬
 * 헤더 순차([ZipInputStream]). 그래서 두 해석으로 각각 항목을 실제로 풀어 (이름 · 크기 · CRC-32) 를 세고 서로 대조한다:
 *
 * 1. [FormatDetector.verifyMagic] — 로컬 헤더 서명 · 첫 항목 이름 · mimetype 내용
 * 2. 로컬 순차 단계 — 항목마다 이름 길이 · 항목 수 · 같은 이름 · 두 구현의 판정이 갈리는 이름(NUL · `/` 시작 · `..` 요소 ·
 *    UTF-8 로 풀리지 않아 대체 문자가 든 이름)을
 *    판정하고, 내용을 흘려 세다 항목 상한을 넘는 순간 거부한다. `manifest.json` 은 바이트로도 받아 형식 Major 를 얻는다
 * 3. 합계 판정 — Major 가 [TypenV3Reader.MAJORS](3 · 4) 면 열기 즉시 적재분 합, 그 밖이면(2.x · 미상) 전 항목 합
 * 4. 중앙 디렉터리 단계 — 항목 수 · 순서 · 이름이 2 와 같은지, 선언 크기가 항목 상한 안인지(읽기 전), 흘려 센 실제 크기 ·
 *    CRC 가 중앙 디렉터리의 선언과 같고 2 의 같은 순번 기록과 같은지
 *
 * 선언 크기를 믿지 않는다 — 뒤의 `ZipFile` 읽기는 선언 크기만큼 버퍼를 먼저 잡으므로 선언이 실제와 같다는 것까지 여기서
 * 보장한다. 이름 판정은 기기(Android libcore)가 이미 거부하는 입력도 게이트가 스스로 거부해 단위 테스트(호스트 JDK)와 같은
 * 판정에 이르게 한다.
 *
 * 메모리에 항목을 쌓지 않는다 — 버퍼 하나로 흘려 보내며 바이트 수와 CRC 만 센다(manifest 한 항목만 바이트로 받는다).
 */
object TypenImportInspector {

    private const val BUFFER_SIZE = 64 * 1024

    private val manifestJson by lazy { TypenDocumentSerializer.createDefaultJson() }

    /**
     * [file] 을 검사한다.
     *
     * @param limits 기술 상한 — 앱은 [ImportLimits.DEFAULT].
     * @throws InvalidTypenFormatException 첫 항목 · magic 위반
     * @throws CorruptedContainerException ZIP 손상 · 같은 이름 항목 · 두 구현의 판정이 갈리는 이름(NUL · `/` 시작 · `..` 요소 ·
     *   대체 문자) · 두 해석의 항목 열 · 크기 · CRC 불일치
     * @throws InputTooLargeException 기술 상한 초과
     * @throws java.io.IOException 그 밖의 파일 읽기 실패
     */
    fun inspect(file: File, limits: ImportLimits = ImportLimits.DEFAULT) {
        FileInputStream(file).use { FormatDetector.verifyMagic(it) }
        val local = scanLocal(file, limits)
        checkTotals(local, limits)
        verifyCentral(file, local, limits)
    }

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
            TypenV3Entries.isPageLod(name) ||
            TypenV3Entries.isImageLod(name)

    private fun manifestMajor(bytes: ByteArray): Int? = try {
        TypenManifest.parse(manifestJson, bytes).formatVersion.major
    } catch (e: CorruptedContainerException) {
        // 해석은 열기가 다시 하고 분류한다 — 여기서는 판을 모른다는 사실만 쓴다.
        null
    }
}
