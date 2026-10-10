package com.starpiece.docunote.data.document.session

import com.starpiece.docunote.data.serializer.dnote.DnoteFormat
import com.starpiece.docunote.data.serializer.dnote.DnoteManifest
import com.starpiece.docunote.data.serializer.dnote.v3.DnoteV3Entries
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.exception.CorruptedContainerException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipException
import java.util.zip.ZipFile

/**
 * 열린 `.dnote` 3.0 컨테이너 파일 하나 — `ZipFile` 핸들과 항목 색인.
 *
 * 읽기는 핸들을 빌려 쓴다. [close] 는 진행 중인 읽기가 끝난 뒤 핸들을 닫는다 — 저장이 같은 경로를 원자 교체하거나 그 파일이
 * 지워져도, 열린 핸들은 옛 내용을 끝까지 읽는다(플랫폼 성질 — `ZipPlatformBehaviorTest`).
 *
 * `ZipFile` 은 STORED 항목을 읽을 때 CRC 를 검사하지 않으므로 [readEntryVerified] 가 manifest 의 SHA-256 으로 직접 검증한다.
 */
internal class ContainerSession(val file: File, private val zip: ZipFile, val index: ContainerIndex) {

    private val lock = Any()
    private var activeReads = 0
    private var closeRequested = false

    /** 이 핸들로 항목을 읽은 횟수 — 지연 읽기를 관측하는 테스트용. */
    internal val entryReads = AtomicInteger()

    /**
     * 항목 [name] 의 바이트를 읽어 manifest 의 SHA-256 과 대조한다.
     *
     * @throws CorruptedContainerException 항목 · 체크섬이 없거나 체크섬이 맞지 않는 경우.
     * @throws IOException 읽기 실패 · 이미 닫힌 경우.
     */
    fun readEntryVerified(name: String): ByteArray = borrow {
        val expected = index.checksums[name]
            ?: throw CorruptedContainerException("manifest 에 체크섬이 없는 항목입니다 (entry=$name)")
        val entry = zip.getEntry(name)
            ?: throw CorruptedContainerException("항목이 누락되었습니다 (entry=$name)")
        entryReads.incrementAndGet()
        val bytes = zip.getInputStream(entry).use { it.readBytes() }
        val actual = sha256(bytes)
        if (actual != expected) {
            throw CorruptedContainerException("체크섬 불일치: $name (expected=$expected, actual=$actual)")
        }
        bytes
    }

    /** 항목 [name] 의 크기 · CRC-32 — 중앙 디렉터리 값. */
    fun sizeAndCrc(name: String): Pair<Long, Long> = borrow {
        val entry = zip.getEntry(name) ?: throw CorruptedContainerException("항목이 누락되었습니다 (entry=$name)")
        entry.size to entry.crc
    }

    /**
     * 항목 [name] 의 바이트를 해석 없이 [out] 에 옮긴다. 손상은 받는 쪽(`ZipOutputStream` 의 CRC 대조 · writer 의 SHA)이 잡는다.
     *
     * @throws IOException 읽기 실패 · 이미 닫힌 경우.
     */
    fun copyEntryTo(name: String, out: OutputStream) = borrow {
        val entry = zip.getEntry(name) ?: throw CorruptedContainerException("항목이 누락되었습니다 (entry=$name)")
        entryReads.incrementAndGet()
        zip.getInputStream(entry).use { it.copyTo(out) }
        Unit
    }

    /** 핸들을 닫는다 — 진행 중인 읽기가 있으면 마지막 읽기가 끝날 때 닫는다. 두 번째 호출은 무동작. */
    fun close() {
        val closeNow = synchronized(lock) {
            if (closeRequested) return
            closeRequested = true
            activeReads == 0
        }
        if (closeNow) closeQuietly()
    }

    private inline fun <T> borrow(block: () -> T): T {
        synchronized(lock) {
            if (closeRequested) throw IOException("닫힌 컨테이너입니다 (file=${file.name})")
            activeReads++
        }
        try {
            return block()
        } catch (e: ZipException) {
            throw CorruptedContainerException("컨테이너 항목을 읽지 못했습니다 (file=${file.name})", e)
        } finally {
            val closeNow = synchronized(lock) {
                activeReads--
                closeRequested && activeReads == 0
            }
            if (closeNow) closeQuietly()
        }
    }

    private fun closeQuietly() {
        try {
            zip.close()
        } catch (_: IOException) {
            // 닫기 실패는 읽은 결과에 영향이 없다.
        }
    }

    companion object {

        private val manifestJson = Json { ignoreUnknownKeys = true }

        /**
         * 막 원자 교체로 쓴 [file] 을 연다 — 색인은 그 파일에 쓴 문서 [saved] 와 그 파일의 manifest 체크섬으로 만든다.
         * 본문 항목은 읽지 않는다(중앙 디렉터리 · manifest 만).
         *
         * @throws CorruptedContainerException manifest 를 읽지 못한 경우.
         * @throws IOException 파일을 열지 못한 경우.
         */
        fun openWritten(file: File, saved: Document): ContainerSession {
            val zip = ZipFile(file)
            try {
                val manifestEntry = zip.getEntry(DnoteFormat.MANIFEST_ENTRY_NAME)
                    ?: throw CorruptedContainerException("manifest.json 항목이 누락되었습니다 (file=${file.name})")
                val manifest = zip.getInputStream(manifestEntry).use {
                    manifestJson.decodeFromString(DnoteManifest.serializer(), it.readBytes().decodeToString())
                }
                return ContainerSession(file, zip, ContainerIndex.of(saved, manifest.parts.associate { it.name to it.checksum }))
            } catch (e: Throwable) {
                zip.close()
                throw e
            }
        }

        /** SHA-256 을 `.dnote` 체크섬 표기(`sha256:` + 소문자 hex)로. */
        fun sha256(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return DnoteFormat.CHECKSUM_ALGORITHM_PREFIX + digest.joinToString("") { "%02x".format(it) }
        }
    }
}

/**
 * 컨테이너의 원본 항목 색인 — 원본 키 이름(raw) → 항목 이름. 키 인스턴스를 쥐지 않는다(문자열만 — 키 인스턴스의 도달성이
 * 고정 원본의 수명이므로 색인이 키를 붙들면 안 된다).
 *
 * @property strokeEntryOf 획 원본 키 이름 → 그 획 본문이 있는 `pages/{pageId}/strokes` 항목.
 * @property mediaEntries 이미지 원본 항목 이름(= 이미지 원본 키 이름).
 * @property checksums 항목 이름 → manifest 의 `sha256:` 체크섬.
 */
internal class ContainerIndex(
    val strokeEntryOf: Map<String, String>,
    val mediaEntries: Set<String>,
    val checksums: Map<String, String>,
) {
    companion object {

        /**
         * [document] 가 그 컨테이너에 쓰인 모양대로의 색인 — 획 본문은 그 획 element 가 있는 페이지의 항목이다(writer 가 저장마다
         * 지금 페이지 소속대로 쓴다).
         */
        fun of(document: Document, checksums: Map<String, String>): ContainerIndex {
            val strokes = HashMap<String, String>()
            val media = HashSet<String>()
            for (page in document.pages) {
                val entry = DnoteV3Entries.pageStrokes(page.id)
                for (element in page.overlays) {
                    when (element) {
                        is StrokeElement -> strokes[element.body.raw] = entry
                        is ImageElement -> media += element.body.raw
                        // 원본을 문서 값 밖에 두지 않는 종류.
                        is ShapeElement -> Unit
                    }
                }
            }
            return ContainerIndex(strokes, media, checksums)
        }
    }
}
