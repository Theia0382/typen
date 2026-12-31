package com.starpiece.typen.document

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.storage.adapter.typen.testing.ImportFixtureFiles
import com.starpiece.typen.document.storage.adapter.typen.testing.Typen27TestWriter
import com.starpiece.typen.document.storage.adapter.typen.testing.TypenFixtureFactory
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.ContainerCodecs
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.DefaultFormatDetector
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.DefaultTypenImportInspector
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.TypenFormat

/**
 * [TypenImportInspector] — 정상 파일 통과, 기술 상한의 경계 양쪽, 기기 libcore 가 거부하는 이름의 판정, 두 해석의 불일치 ·
 * 같은 이름 · 압축 폭탄 거부.
 *
 * 입력은 실제 직렬화기 · 2.7 테스트 writer · 표준 [ZipOutputStream] 이 만든 파일이다. 상한 경계는 작은 [ImportLimits] 로 본다.
 * 표준 writer 가 만들 수 없는 레코드(선언 크기 · CRC · 오프셋 · 이름 바이트를 고친 것)와 기본 상한을 넘는 폭탄은
 * [ImportFixtureFiles] 의 미리 만든 파일이다.
 */
class TypenImportInspectorTest {

    @get:Rule
    val temp = TemporaryFolder()

    // ─────────── 기본값 · 정상 파일 ───────────

    @Test
    fun `기본 상한은 항목 256 MiB · 열기 즉시 적재분 256 MiB · 2x 합계 256 MiB · 항목 16384 개 · 이름 1024 바이트`() {
        val limits = ImportLimits.DEFAULT
        assertThat(limits.maxEntryUncompressedBytes).isEqualTo(268_435_456L)
        assertThat(limits.maxEagerUncompressedBytes).isEqualTo(268_435_456L)
        assertThat(limits.maxLegacyTotalUncompressedBytes).isEqualTo(268_435_456L)
        assertThat(limits.maxEntryCount).isEqualTo(16_384)
        assertThat(limits.maxEntryNameBytes).isEqualTo(1_024)
    }

    @Test
    fun `앱이 쓴 3_0 파일은 기본 상한으로 통과한다`() {
        val file = temp.newFile("v3.typen").apply { writeBytes(TypenFixtureFactory.createMinimalTypen("정상")) }

        DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(file)
    }

    @Test
    fun `2_7 writer 가 쓴 파일은 기본 상한으로 통과한다`() {
        val file = temp.newFile("v27.typen").apply { writeBytes(Typen27TestWriter.write(Document.createEmpty(), TestBodies.store)) }

        DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(file)
    }

    // ─────────── 항목 하나 ───────────

    @Test
    fun `항목 하나가 상한과 같으면 통과하고 1 바이트 넘으면 ENTRY_SIZE`() {
        val limits = roomy().copy(maxEntryUncompressedBytes = 4_096)
        val atLimit = typen("v3", "3.0", "media/img-a.png" to pattern(4_096))
        val over = typen("v3over", "3.0", "media/img-a.png" to pattern(4_097))

        DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(atLimit, limits)
        val thrown = assertThrows(InputTooLargeException::class.java) { DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(over, limits) }

        assertThat(thrown.limit).isEqualTo(InputTooLargeException.Limit.ENTRY_SIZE)
    }

    // ─────────── 열기 즉시 적재분 (3.0) ───────────

    @Test
    fun `3_0 의 manifest · 구조 · 페이지 LOD · 이미지 LOD 합이 상한과 같으면 통과하고 넘으면 EAGER_TOTAL — media 는 세지 않는다`() {
        val entries = arrayOf(
            "media/img-a.png" to pattern(9_000),
            "lod/img-a.png.webp" to pattern(300),
            "pages/p1/strokes" to pattern(9_000),
            "pages/p1/lod" to pattern(700),
            "document.json" to pattern(1_000),
        )
        val eager = 300L + 700L + 1_000L + manifestBytes("3.0").size
        val file = typen("eager", "3.0", *entries)

        DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(file, roomy().copy(maxEagerUncompressedBytes = eager))
        val thrown = assertThrows(InputTooLargeException::class.java) {
            DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(file, roomy().copy(maxEagerUncompressedBytes = eager - 1))
        }

        assertThat(thrown.limit).isEqualTo(InputTooLargeException.Limit.EAGER_TOTAL)
    }

    // ─────────── 2.x 합계 ───────────

    @Test
    fun `2_x 의 전 항목 합이 상한과 같으면 통과하고 넘으면 LEGACY_TOTAL`() {
        val file = typen("legacy", "2.7", "media/img-a.png" to pattern(5_000), "document.json" to pattern(2_000))
        val total = MIME_BYTES + 5_000L + 2_000L + manifestBytes("2.7").size

        DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(file, roomy().copy(maxLegacyTotalUncompressedBytes = total))
        val thrown = assertThrows(InputTooLargeException::class.java) {
            DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(file, roomy().copy(maxLegacyTotalUncompressedBytes = total - 1))
        }

        assertThat(thrown.limit).isEqualTo(InputTooLargeException.Limit.LEGACY_TOTAL)
    }

    @Test
    fun `대조 - 3_0 파일에는 2_x 합계 상한을 걸지 않는다`() {
        val file = typen("v3total", "3.0", "media/img-a.png" to pattern(5_000), "document.json" to pattern(2_000))

        DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(file, roomy().copy(maxLegacyTotalUncompressedBytes = 100))
    }

    @Test
    fun `4_0 은 3_0 과 같은 컨테이너라 열기 즉시 적재분으로 판정한다 — 2_x 합계 상한을 걸지 않는다`() {
        // 4.0 을 3.x 판 Major 집합에서 빠뜨리면 그 밖(2.x · 미상) 갈래로 가 전 항목 합(LEGACY_TOTAL)으로 거부된다.
        val file = typen("v4", "4.0", "media/img-a.png" to pattern(5_000), "document.json" to pattern(2_000))
        val eager = 2_000L + manifestBytes("4.0").size

        DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(
            file,
            roomy().copy(maxLegacyTotalUncompressedBytes = 100, maxEagerUncompressedBytes = eager)
        )
        val thrown = assertThrows(InputTooLargeException::class.java) {
            DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(file, roomy().copy(maxEagerUncompressedBytes = eager - 1))
        }

        assertThat(thrown.limit).isEqualTo(InputTooLargeException.Limit.EAGER_TOTAL)
    }

    // ─────────── 항목 수 · 이름 길이 ───────────

    @Test
    fun `항목 수가 상한과 같으면 통과하고 1 개 넘으면 ENTRY_COUNT`() {
        // mimetype + 세 항목 + manifest = 5 개
        val file = typen("count", "3.0", "media/img-a.png" to pattern(10), "media/img-b.png" to pattern(10), "document.json" to pattern(10))

        DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(file, roomy().copy(maxEntryCount = 5))
        val thrown = assertThrows(InputTooLargeException::class.java) {
            DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(file, roomy().copy(maxEntryCount = 4))
        }

        assertThat(thrown.limit).isEqualTo(InputTooLargeException.Limit.ENTRY_COUNT)
    }

    @Test
    fun `항목 이름이 상한 바이트와 같으면 통과하고 1 바이트 넘으면 ENTRY_NAME_LENGTH`() {
        val name = "media/" + "a".repeat(30) + ".png" // 6 + 30 + 4 = 40 바이트
        val file = typen("name", "3.0", name to pattern(10))

        DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(file, roomy().copy(maxEntryNameBytes = 40))
        val thrown = assertThrows(InputTooLargeException::class.java) {
            DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(file, roomy().copy(maxEntryNameBytes = 39))
        }

        assertThat(thrown.limit).isEqualTo(InputTooLargeException.Limit.ENTRY_NAME_LENGTH)
    }

    // ─────────── 두 ZIP 구현의 판정이 갈리는 이름 ───────────

    @Test
    fun `이름 요소가 정확히 점 둘인 항목은 손상으로 거부한다`() {
        val file = typen("dotdot", "3.0", "media/../x.png" to pattern(10))

        assertThrows(CorruptedContainerException::class.java) { DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(file) }
    }

    @Test
    fun `슬래시로 시작하는 이름의 항목은 손상으로 거부한다`() {
        val file = typen("abs", "3.0", "/media/x.png" to pattern(10))

        assertThrows(CorruptedContainerException::class.java) { DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(file) }
    }

    @Test
    fun `NUL 이 든 이름의 항목은 손상으로 거부한다`() {
        val file = typen("nul", "3.0", "media/x\u0000y.png" to pattern(10))

        assertThrows(CorruptedContainerException::class.java) { DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(file) }
    }

    @Test
    fun `대체 문자가 든 이름의 항목은 손상으로 거부한다 — 기기가 UTF-8 로 풀지 못한 이름을 대체 문자로 받아들이는 경우와 같은 판정`() {
        val file = typen("replacement", "3.0", "media/x\uFFFDy.png" to pattern(10))

        assertThrows(CorruptedContainerException::class.java) { DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(file) }
    }

    @Test
    fun `대조 - 한글 이름 항목은 통과한다`() {
        val file = typen("hangul", "3.0", "media/사진.png" to pattern(10))

        DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(file)
    }

    @Test
    fun `대조 - 점 둘이 이름 요소의 일부일 뿐이면 통과한다`() {
        val file = typen("dots", "3.0", "media/foo..bar.png" to pattern(10))

        DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(file)
    }

    // ─────────── 원본에서 성질 하나만 바꾼 입력 ([ImportFixtureFiles]) ───────────

    @Test
    fun `대조 - 고친 입력들의 원본은 기본 상한으로 통과한다`() {
        DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(fixture(ImportFixtureFiles.ORIGINAL))
    }

    @Test
    fun `중앙 디렉터리의 풀린 크기 선언이 실제와 다르면 손상으로 거부한다`() {
        assertThrows(CorruptedContainerException::class.java) {
            DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(fixture(ImportFixtureFiles.DECLARED_SIZE_MISMATCH))
        }
    }

    @Test
    fun `중앙 디렉터리에만 있는 항목은 손상으로 거부한다`() {
        assertThrows(CorruptedContainerException::class.java) {
            DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(fixture(ImportFixtureFiles.CENTRAL_ONLY_ENTRY))
        }
    }

    @Test
    fun `중앙 디렉터리의 두 항목이 같은 로컬 데이터를 가리키면 손상으로 거부한다`() {
        assertThrows(CorruptedContainerException::class.java) {
            DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(fixture(ImportFixtureFiles.OVERLAPPING_ENTRIES))
        }
    }

    @Test
    fun `중앙 디렉터리 안에서는 선언과 실제가 맞아도 로컬 순차 해석과 다른 바이트를 보면 손상으로 거부한다`() {
        assertThrows(CorruptedContainerException::class.java) {
            DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(fixture(ImportFixtureFiles.OVERLAPPING_ENTRIES_SELF_CONSISTENT))
        }
    }

    @Test
    fun `로컬 헤더와 중앙 디렉터리의 CRC 가 다르면 손상으로 거부한다`() {
        assertThrows(CorruptedContainerException::class.java) {
            DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(fixture(ImportFixtureFiles.CRC_MISMATCH))
        }
    }

    @Test
    fun `같은 이름의 항목이 둘이면 손상으로 거부한다`() {
        assertThrows(CorruptedContainerException::class.java) {
            DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(fixture(ImportFixtureFiles.DUPLICATE_NAME))
        }
    }

    @Test
    fun `UTF-8 로 풀리지 않는 이름의 항목은 손상으로 거부한다 — 호스트 JDK 는 로컬 헤더 읽기에서 거부한다`() {
        assertThrows(CorruptedContainerException::class.java) {
            DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(fixture(ImportFixtureFiles.INVALID_UTF8_NAME))
        }
    }

    @Test
    fun `풀면 256 MiB 를 1 바이트 넘는 항목은 선언이 정직해도 ENTRY_SIZE 로 거부한다`() {
        val thrown = assertThrows(InputTooLargeException::class.java) {
            DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(fixture(ImportFixtureFiles.BOMB))
        }

        assertThat(thrown.limit).isEqualTo(InputTooLargeException.Limit.ENTRY_SIZE)
    }

    // ─────────── 헬퍼 ───────────

    /** [ImportFixtureFiles] 의 [name] 을 임시 파일로 꺼낸다. */
    private fun fixture(name: String): File = temp.newFile(name).apply { writeBytes(ImportFixtureFiles.bytes(name)) }

    /** 개별 경계를 보는 테스트가 나머지 상한에 걸리지 않게 넉넉히 잡은 값. */
    private fun roomy() = ImportLimits(
        maxEntryUncompressedBytes = 1_000_000,
        maxEagerUncompressedBytes = 1_000_000,
        maxLegacyTotalUncompressedBytes = 1_000_000,
        maxEntryCount = 1_000,
        maxEntryNameBytes = 1_000,
    )

    /** 압축이 잘 되지 않는 내용 [size] 바이트. */
    private fun pattern(size: Int): ByteArray = ByteArray(size) { ((it * 31 + it / 7) % 251).toByte() }

    private fun manifestBytes(version: String): ByteArray =
        """{"format":"typen","formatVersion":"$version"}""".toByteArray(Charsets.UTF_8)

    /** mimetype(STORED) → [entries](DEFLATED) → manifest(형식 버전 [version]) 순서의 파일. */
    private fun typen(label: String, version: String, vararg entries: Pair<String, ByteArray>): File {
        val file = temp.newFile("$label.typen")
        ZipOutputStream(file.outputStream()).use { zip ->
            val mime = TypenFormat.MIME_TYPE.toByteArray(Charsets.UTF_8)
            zip.putNextEntry(
                ZipEntry(TypenFormat.MIMETYPE_ENTRY_NAME).apply {
                    method = ZipEntry.STORED
                    size = mime.size.toLong()
                    compressedSize = mime.size.toLong()
                    crc = CRC32().apply { update(mime) }.value
                }
            )
            zip.write(mime)
            zip.closeEntry()
            for ((name, bytes) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry(TypenFormat.MANIFEST_ENTRY_NAME))
            zip.write(manifestBytes(version))
            zip.closeEntry()
        }
        return file
    }

    private companion object {
        /** "application/vnd.typen.document+zip" 의 바이트 수. */
        const val MIME_BYTES = 34L
    }
}
