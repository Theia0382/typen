package com.starpiece.typen.document.storage.adapter.typen.session

import com.starpiece.typen.document.CorruptedContainerException
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.TypenChecksum
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.TypenFormat
import com.starpiece.typen.document.TypenManifest
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.v3.TypenV3Entries
import com.starpiece.typen.platform.logging.api.Logger
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipException
import java.util.zip.ZipFile
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.ContainerCodecs

/**
 * 열린 `.typen` 3.x 판 컨테이너 파일 하나 — `ZipFile` 핸들과 항목 색인.
 *
 * 읽기는 핸들을 빌려 쓴다. [close] 는 진행 중인 읽기가 끝난 뒤 핸들을 닫는다 — 저장이 같은 경로를 원자 교체하거나 그 파일이
 * 지워져도, 열린 핸들은 옛 내용을 끝까지 읽는다(플랫폼 성질 — `ZipPlatformBehaviorTest`).
 *
 * `ZipFile` 은 STORED 항목을 읽을 때 CRC 를 검사하지 않으므로 [readEntryVerified] 가 manifest 의 SHA-256 으로 직접 검증한다
 * ([readVerified]).
 *
 * @property codecs 이 컨테이너를 읽는 부호 부품 — 세션 본문 저장소가 획 항목을 풀고 저장 뒤 다시 열 때 쓴다.
 */
internal class ContainerSession(
    val file: File,
    private val zip: ZipFile,
    val index: ContainerIndex,
    val codecs: ContainerCodecs,
    private val logger: Logger,
) {

    private val lock = Any()
    private var activeReads = 0
    private var closeRequested = false

    /** 이 핸들로 항목을 읽은 횟수 — 지연 읽기를 관측한다(테스트 단언 · 핸들을 놓을 때의 디버그 로그). */
    internal val entryReads = AtomicInteger()

    /**
     * 항목 [name] 의 바이트를 읽어 manifest 의 SHA-256 과 대조한다.
     *
     * @throws CorruptedContainerException 항목 · 체크섬이 없거나 체크섬이 맞지 않는 경우.
     * @throws IOException 읽기 실패 · 이미 닫힌 경우.
     */
    fun readEntryVerified(name: String): ByteArray = borrow {
        readVerified(zip, index.checksums, name, codecs.checksum) { entryReads.incrementAndGet() }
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

    /**
     * 핸들 대여를 시작한다 — 대여가 닫힐 때까지 [close] 가 와도 핸들을 닫지 않는다(진행 중 읽기와 같은 규칙). 대여를 닫을 때
     * 닫기 요청이 와 있고 다른 대여 · 읽기가 없으면 그때 닫는다. 두 번 닫아도 한 번만 센다.
     *
     * 닫기 요청 뒤에도 대여 · 읽기가 남아 있는 동안은 핸들이 열려 있으므로 새 대여 · 읽기를 받는다 — 대여를 쥔 쪽이 그
     * 대여 안에서 항목을 읽을 수 있어야 한다. 마지막 대여 · 읽기가 끝나 핸들이 닫힌 뒤에는 거절한다.
     *
     * @throws IOException 핸들이 이미 닫힌 경우.
     */
    fun lease(): AutoCloseable {
        synchronized(lock) {
            if (closeRequested && activeReads == 0) throw IOException("닫힌 컨테이너입니다 (file=${file.name})")
            activeReads++
        }
        val released = AtomicBoolean(false)
        return AutoCloseable { if (released.compareAndSet(false, true)) release() }
    }

    private fun release() {
        val closeNow = synchronized(lock) {
            activeReads--
            closeRequested && activeReads == 0
        }
        if (closeNow) closeQuietly()
    }

    private inline fun <T> borrow(block: () -> T): T = lease().use {
        try {
            block()
        } catch (e: ZipException) {
            throw CorruptedContainerException("컨테이너 항목을 읽지 못했습니다 (file=${file.name})", e)
        }
    }

    private fun closeQuietly() {
        try {
            zip.close()
        } catch (_: IOException) {
            // 닫기 실패는 읽은 결과에 영향이 없다.
        }
        // 세션 수명의 관측점 — 마지막 보유가 닫히고 진행 중 읽기가 끝나 핸들을 실제로 놓은 시점.
        logger.debug(TAG, "container closed: file=${file.name} entryReads=${entryReads.get()}")
    }

    companion object {

        private const val TAG = "ContainerSession"

        private val manifestJson = Json { ignoreUnknownKeys = true }

        /**
         * [zip] 의 항목 [name] 의 원래 크기(바이트) — 중앙 디렉터리 값이라 항목을 읽지 않는다. 없는 항목 · 모르는 크기면 0.
         * 세션 색인의 항목 크기([ContainerIndex.entrySizes])를 채우는 식 하나.
         */
        fun entrySizeIn(zip: ZipFile, name: String): Long = zip.getEntry(name)?.size?.coerceAtLeast(0) ?: 0

        /**
         * [zip] 의 항목 [name] 을 읽어 [checksums](manifest 의 항목 → 체크섬)와 대조한다 — 3.x 판 컨테이너 항목 검증 읽기의 지점
         * 하나(열기의 구조 · LOD 항목, 세션의 본문 항목). [onRead] 는 항목 바이트를 읽기 직전에 불린다. 체크섬 표기는 [checksum] 이
         * 낸다.
         *
         * @throws CorruptedContainerException 항목 · 체크섬이 없거나, 압축 해제가 실패하거나, 체크섬이 맞지 않는 경우.
         * @throws IOException 그 밖의 읽기 실패.
         */
        fun readVerified(
            zip: ZipFile,
            checksums: Map<String, String>,
            name: String,
            checksum: TypenChecksum,
            onRead: () -> Unit = {},
        ): ByteArray {
            val expected = checksums[name]
                ?: throw CorruptedContainerException("manifest 에 체크섬이 없는 항목입니다 (entry=$name)")
            val entry = zip.getEntry(name)
                ?: throw CorruptedContainerException("항목이 누락되었습니다 (entry=$name)")
            onRead()
            val bytes = try {
                zip.getInputStream(entry).use { it.readBytes() }
            } catch (e: ZipException) {
                throw CorruptedContainerException("항목을 읽지 못했습니다 (entry=$name)", e)
            }
            val actual = checksum.of(bytes)
            if (actual != expected) {
                throw CorruptedContainerException("체크섬 불일치: $name (expected=$expected, actual=$actual)")
            }
            return bytes
        }

        /**
         * 막 원자 교체로 쓴 [file] 을 연다 — 색인은 그 파일에 쓴 문서 [saved] 와 그 파일의 manifest 체크섬으로 만든다.
         * 본문 항목은 읽지 않는다(중앙 디렉터리 · manifest 만).
         *
         * @throws CorruptedContainerException manifest 를 읽지 못한 경우.
         * @param codecs 새 세션의 부호 부품 — 색인의 획 항목 이름도 이것으로 짓는다
         * @param logger 세션 닫힘을 남기는 로깅 포트
         * @throws IOException 파일을 열지 못한 경우.
         */
        fun openWritten(file: File, saved: Document, codecs: ContainerCodecs, logger: Logger): ContainerSession {
            val zip = ZipFile(file)
            try {
                val manifestEntry = zip.getEntry(TypenFormat.MANIFEST_ENTRY_NAME)
                    ?: throw CorruptedContainerException("manifest.json 항목이 누락되었습니다 (file=${file.name})")
                val manifest = TypenManifest.parse(manifestJson, zip.getInputStream(manifestEntry).use { it.readBytes() })
                val checksums = manifest.parts.associate { it.name to it.checksum }
                return ContainerSession(file, zip, ContainerIndex.of(saved, checksums, codecs.entries) { entrySizeIn(zip, it) }, codecs, logger)
            } catch (e: Throwable) {
                zip.close()
                throw e
            }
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
 * @property entrySizes 원본 항목(획 본문 항목 · 이미지 항목) 이름 → 원래 크기(바이트, 중앙 디렉터리) — 상주 계획의 무게
 *   추정이 핸들을 빌리지 않고 쓴다. 세션이 열린 동안 파일이 바뀌지 않으므로 세션을 만들 때 한 번 읽는다.
 */
internal class ContainerIndex(
    val strokeEntryOf: Map<String, String>,
    val mediaEntries: Set<String>,
    val checksums: Map<String, String>,
    val entrySizes: Map<String, Long>,
) {
    /** 획 본문 항목 이름 → 그 항목에 든 획 수 — 컨테이너에만 있는 획의 무게를 항목 크기로 나눠 추정할 때 쓴다. */
    val strokeCountOf: Map<String, Int> = strokeEntryOf.values.groupingBy { it }.eachCount()

    companion object {

        /**
         * [document] 가 그 컨테이너에 쓰인 모양대로의 색인 — 획 본문은 그 획 element 가 있는 페이지의 항목이다(writer 가 저장마다
         * 지금 페이지 소속대로 쓴다). 원본 항목마다 [sizeOf] 를 한 번 불러 크기를 둔다(보통 [ContainerSession.entrySizeIn]).
         * 페이지의 획 항목 이름은 [entries] 가 짓는다.
         */
        fun of(
            document: Document,
            checksums: Map<String, String>,
            entries: TypenV3Entries,
            sizeOf: (String) -> Long,
        ): ContainerIndex {
            val strokes = HashMap<String, String>()
            val media = HashSet<String>()
            for (page in document.pages) {
                val entry = entries.pageStrokes(page.id)
                for (element in page.overlays) {
                    when (element) {
                        is StrokeElement -> strokes[element.body.raw] = entry
                        is ImageElement -> media += element.body.raw
                        // 원본을 문서 값 밖에 두지 않는 종류.
                        is ShapeElement -> Unit
                    }
                }
            }
            val sizes = HashMap<String, Long>()
            for (entry in strokes.values.toSet() + media) sizes[entry] = sizeOf(entry)
            return ContainerIndex(strokes, media, checksums, sizes)
        }
    }
}
