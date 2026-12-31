package com.starpiece.typen.core.storage.session

import com.starpiece.typen.core.document.body.Body
import com.starpiece.typen.core.document.body.BodyKey
import com.starpiece.typen.core.document.body.BodyOrigin
import com.starpiece.typen.core.document.body.BodyStore
import com.starpiece.typen.core.document.body.BodyUnavailableException
import com.starpiece.typen.core.document.body.BodyWeight
import com.starpiece.typen.core.document.body.EncodedBody
import com.starpiece.typen.core.document.body.MediaBody
import com.starpiece.typen.core.document.body.MediaBodyKey
import com.starpiece.typen.core.document.body.StrokeBody
import com.starpiece.typen.core.document.body.StrokeBodyKey
import com.starpiece.typen.core.document.image.MediaBytes
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.storage.serializer.typen.v3.RecordEntryCodec
import com.starpiece.typen.core.storage.serializer.typen.v3.StrokeBodyCodec
import com.starpiece.typen.platform.logging.api.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.CRC32
import com.starpiece.typen.core.storage.serializer.typen.ContainerCodecs

/**
 * 편집 세션 또는 Library 단발 연산 하나의 본문 저장소 — 원본을 메모리(고정 · 상주)와 열린 컨테이너에서 찾는다.
 *
 * | 출처 | 뜻 | 저장이 쓰는 법 |
 * |---|---|---|
 * | 고정 | 새 · 바뀐 원본, 끌어올린 옛 원본, 2.x 로 연 전 원본 — 어느 컨테이너에도 없거나 다시 읽을 곳이 사라질 원본 | 메모리에서 부호화 |
 * | 상주 | 편집 세션의 [load] 가 컨테이너에서 읽어 올려 둔 원본 — [evictExcept] 로 내릴 수 있다 | 메모리에서 부호화 |
 * | 컨테이너 | 컨테이너에만 있는 원본 | 옛 항목 바이트를 옮겨 씀 |
 *
 * 키는 약하게 쥔다 — 맵은 키 정체성의 [WeakHashMap] 이고 색인은 키 이름(문자열)만 쥔다. 그래서 고정 원본의 수명은 키 인스턴스의
 * 도달성이고, 컨테이너 출처 키 표(`known`)는 "그 키를 아직 누가 쥐는가" 를 GC 가 답하게 한다(끌어올림 판정).
 *
 * 컨테이너 읽기는 항목 단위다 — 획 하나를 읽어도 그 페이지 본문 항목 전체를 읽어 검증한다. 원본을 남기지 않는 읽기([require] ·
 * [verify] · 저장의 출처 조회 · 끌어올림, 단발 연산 모드([retainLoaded] = false)의 [load])는 모드와 무관하게 마지막으로 읽은 본문
 * 항목 하나를 두어, 페이지 순서로 도는 연산이 한 페이지의 획마다 같은 항목을 다시 읽지 않게 한다.
 *
 * 이 객체는 보유(handle) 하나다. [share] 가 같은 저장소의 보유를 하나 더 만들고, 모든 보유가 닫히면 컨테이너를 닫는다.
 */
internal class SessionBodyStore private constructor(private val core: Core) : BodyStore {

    private val closed = AtomicBoolean(false)

    override fun peek(key: StrokeBodyKey): StrokeBody? = core.peek(key) as StrokeBody?

    override fun peek(key: MediaBodyKey): MediaBody? = core.peek(key) as MediaBody?

    // 원본을 읽기만 한다 — 상주는 load 만 만든다.
    override suspend fun require(key: StrokeBodyKey): StrokeBody = core.peek(key) as StrokeBody? ?: io {
        open().readStroke(key)
    }

    override suspend fun require(key: MediaBodyKey): MediaBody = core.peek(key) as MediaBody? ?: io {
        open().readMedia(key, retain = false)
    }

    override fun pin(key: StrokeBodyKey, body: StrokeBody) = core.pin(key, body)

    override fun pin(key: MediaBodyKey, body: MediaBody) = core.pin(key, body)

    override fun pinIfAbsent(key: MediaBodyKey, body: MediaBody) = core.pinIfAbsent(key, body)

    override suspend fun load(keys: Collection<BodyKey>) {
        try {
            // 모두 메모리에 있으면 컨테이너를 읽지 않는다 — 닫힌 보유도 이 경우는 실패하지 않는다(BodyStore 계약).
            if (keys.all { core.peek(it) != null }) return
            io { open().load(keys, retain = retainLoaded) }
        } finally {
            // 호출마다 정확히 1 — 남긴 것이 없거나 실패해도. 상주 계획이 자기 호출 수로 자기 몫을 센다.
            core.advanceGeneration()
        }
    }

    override suspend fun verify(keys: Collection<BodyKey>) {
        // 메모리에 있는 원본은 읽지 않는다 — 닫힌 보유도 이 경우는 실패하지 않는다(load 와 같은 규칙).
        if (keys.all { core.peek(it) != null }) return
        io { open().load(keys, retain = false) }
    }

    override fun evictExcept(keep: Set<BodyKey>): Int = core.evictExcept(keep)

    override fun weightOf(key: BodyKey): BodyWeight = core.weightOf(key)

    override fun pinnedBytes(): Long = core.pinnedBytes()

    // 보유마다 같은 저장소 본체의 흐름 — share() 로 얻은 보유도 같은 전환을 본다.
    override val pinTransitions: StateFlow<Long> get() = core.pinTransitions

    override fun residencyGeneration(): Long = core.generation()

    override fun originOf(key: StrokeBodyKey): BodyOrigin<StrokeBody> =
        (core.peek(key) as StrokeBody?)?.let { BodyOrigin.InMemory(it) } ?: open().storedStroke(key)

    override fun originOf(key: MediaBodyKey): BodyOrigin<MediaBody> =
        (core.peek(key) as MediaBody?)?.let { BodyOrigin.InMemory(it) } ?: open().storedMedia(key)

    override suspend fun pinRetainedOutside(kept: Set<BodyKey>) = io { open().pinRetainedOutside(kept) }

    override fun rebindTo(path: String, saved: Document) {
        open()
        core.rebindTo(File(path), saved)
    }

    override fun share(): BodyStore {
        check(!closed.get()) { "닫힌 본문 저장소 보유입니다" }
        core.retain()
        return SessionBodyStore(core)
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) core.release()
    }

    /** 이 보유가 열려 있음을 확인한다 — 닫힌 보유는 컨테이너를 읽지 않는다. */
    private fun open(): Core {
        if (closed.get()) throw BodyUnavailableException("(닫힌 본문 저장소 보유)")
        return core
    }

    /** 편집 세션 저장소인가 — [load] 가 읽은 원본을 상주로 남기는 저장소. */
    private val retainLoaded: Boolean get() = core.retainLoaded

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    /** 지금 쥔 컨테이너 — 테스트가 항목 읽기 횟수를 본다. */
    internal val containerForTest: ContainerSession? get() = core.containerForTest

    /** 보유들이 나눠 쥐는 저장소 본체. */
    private class Core(
        private var container: ContainerSession?,
        val retainLoaded: Boolean,
        private val codecs: ContainerCodecs,
        private val logger: Logger,
    ) {

        private val lock = Any()
        private var holders = 1
        private val pinned = WeakHashMap<BodyKey, Body>()
        private val resident = WeakHashMap<BodyKey, Body>()
        private val known = WeakHashMap<BodyKey, Unit>()
        private val _pinTransitions = MutableStateFlow(0L)

        /** 끌어올림 · 재결선 밖의 고정 · 상주 맵 변경 호출 횟수([BodyStore.residencyGeneration]) — 잠금 안에서만 읽고 쓴다. */
        private var generation = 0L

        /** 문서 값 변경 없이 고정 ↔ 상주 구분을 바꾼 횟수 — 끌어올림(옮긴 키가 있을 때) · 재결선이 올린다. */
        val pinTransitions: StateFlow<Long> = _pinTransitions.asStateFlow()

        /** 원본을 남기지 않는 읽기가 마지막으로 읽은 본문 항목 — 세션 · 이름 · 검증된 바이트 · 레코드 위치. */
        private var lastEntry: ParsedStrokeEntry? = null

        val containerForTest: ContainerSession? get() = synchronized(lock) { container }

        fun peek(key: BodyKey): Body? = synchronized(lock) { pinned[key] ?: resident[key] }

        fun generation(): Long = synchronized(lock) { generation }

        fun advanceGeneration() {
            synchronized(lock) { generation++ }
        }

        fun pin(key: BodyKey, body: Body) {
            synchronized(lock) {
                val existing = pinned[key] ?: resident[key]
                check(existing == null || existing === body) { "이미 다른 원본으로 고정된 키입니다 (key=${key.raw})" }
                resident.remove(key)
                pinned[key] = body
                generation++
            }
        }

        /** 고정 · 상주 어느 쪽에도 없을 때만 고정한다 — 있으면 그대로 둔다(상주를 고정으로 끌어올리지 않는다). */
        fun pinIfAbsent(key: BodyKey, body: Body) {
            synchronized(lock) {
                if ((pinned[key] ?: resident[key]) != null) return
                pinned[key] = body
                generation++
            }
        }

        /** 컨테이너 출처 키로 등록한다 — 열기가 문서의 키마다 부른다. */
        fun registerContainerKey(key: BodyKey) {
            synchronized(lock) { known[key] = Unit }
        }

        fun retain() {
            synchronized(lock) {
                check(holders > 0) { "닫힌 본문 저장소입니다" }
                holders++
            }
        }

        fun release() {
            val toClose = synchronized(lock) {
                holders--
                if (holders == 0) container.also { container = null; lastEntry = null } else null
            }
            toClose?.close()
        }

        /**
         * [key] 의 원본을 컨테이너에서 읽어 돌려준다 — 상주로 남기지 않는다(획을 상주로 올리는 것은 [load] 의 항목 묶음
         * 읽기뿐).
         */
        fun readStroke(key: StrokeBodyKey): StrokeBody {
            peek(key)?.let { return it as StrokeBody }
            strokeLocation(key).use { located ->
                val (session, entryName) = located.value
                return parsedEntry(session, entryName, keepLast = true).decode(key.raw)
                    ?: throw BodyUnavailableException(key.raw)
            }
        }

        /** [key] 의 원본을 컨테이너에서 읽는다 — [retain] 이면 상주로 남긴다(편집 세션 저장소일 때만). */
        fun readMedia(key: MediaBodyKey, retain: Boolean): MediaBody {
            peek(key)?.let { return it as MediaBody }
            mediaLocation(key).use { located ->
                val body = MediaBody(MediaBytes(readVerified(located.value, key.raw, key)))
                if (retain) keepIfResident(key, body)
                return body
            }
        }

        /** [keys] 의 원본을 읽어 검증한다 — [retain] 이면 상주로 남긴다. */
        fun load(keys: Collection<BodyKey>, retain: Boolean) {
            // 획은 항목별로 묶어 항목마다 한 번 읽는다. 세션 대여는 항목마다 처음 시작한 것 하나만 쥐고(같은 항목의 다음
            // 획이 시작한 대여는 같은 세션이라 바로 놓는다) 다 읽은 뒤 놓는다.
            val strokesByEntry = LinkedHashMap<Pair<ContainerSession, String>, MutableList<StrokeBodyKey>>()
            val leases = ArrayList<AutoCloseable>()
            try {
                for (key in keys) {
                    if (peek(key) != null) continue
                    when (key) {
                        is StrokeBodyKey -> {
                            val located = strokeLocation(key)
                            val entryKeys = strokesByEntry[located.value]
                            if (entryKeys == null) {
                                leases += located
                                strokesByEntry[located.value] = arrayListOf(key)
                            } else {
                                located.close()
                                entryKeys += key
                            }
                        }
                        is MediaBodyKey -> readMedia(key, retain)
                    }
                }
                for ((location, entryKeys) in strokesByEntry) {
                    val parsed = parsedEntry(location.first, location.second, keepLast = !retain)
                    for (key in entryKeys) {
                        val body = parsed.decode(key.raw) ?: throw BodyUnavailableException(key.raw)
                        if (retain) keepIfResident(key, body)
                    }
                }
            } finally {
                leases.forEach { it.close() }
            }
        }

        fun evictExcept(keep: Set<BodyKey>): Int = synchronized(lock) {
            // 키는 equals 를 재정의하지 않으므로 retainAll 은 정체성 비교다. 고정 맵은 건드리지 않는다.
            val before = resident.size
            resident.keys.retainAll(keep)
            val evicted = before - resident.size
            if (evicted > 0) generation++
            evicted
        }

        fun weightOf(key: BodyKey): BodyWeight {
            val session = synchronized(lock) {
                pinned[key]?.let { return BodyWeight(it.memoryWeight(), pinned = true) }
                resident[key]?.let { return BodyWeight(it.memoryWeight(), pinned = false) }
                if (known[key] == null) return BodyWeight.NONE
                container ?: return BodyWeight.NONE
            }
            // 항목 크기는 세션을 만들 때 색인에 읽어 두었다 — 핸들을 빌리거나 컨테이너를 조회하지 않는다.
            val index = session.index
            val bytes = when (key) {
                is StrokeBodyKey -> {
                    val entry = index.strokeEntryOf[key.raw] ?: return BodyWeight.NONE
                    val strokes = index.strokeCountOf[entry] ?: return BodyWeight.NONE
                    (index.entrySizes[entry] ?: return BodyWeight.NONE) * STROKE_ENTRY_MEMORY_FACTOR / strokes
                }
                is MediaBodyKey -> index.entrySizes[key.raw] ?: return BodyWeight.NONE
            }
            return BodyWeight(bytes, pinned = false)
        }

        fun pinnedBytes(): Long = synchronized(lock) { pinned.values.sumOf { it.memoryWeight() } }

        fun storedStroke(key: StrokeBodyKey): BodyOrigin<StrokeBody> {
            strokeLocation(key).use { located ->
                val (session, entryName) = located.value
                // 저장은 획마다 출처를 묻는다 — 같은 항목의 다음 획이 그 항목을 다시 읽지 않게 마지막 항목을 둔다.
                val payload = parsedEntry(session, entryName, keepLast = true).payload(key.raw)
                    ?: throw BodyUnavailableException(key.raw)
                return BodyOrigin.Stored(BytesEncodedBody(RecordEntryCodec.VERSION, payload))
            }
        }

        fun storedMedia(key: MediaBodyKey): BodyOrigin<MediaBody> {
            val (session, sizeAndCrc) = mediaLocation(key).use { located ->
                located.value to guarded(key) { located.value.sizeAndCrc(key.raw) }
            }
            val (size, crc) = sizeAndCrc
            return BodyOrigin.Stored(object : EncodedBody {
                override val codecVersion: Int = 0
                override val byteLength: Long = size
                override val crc32: Long = crc
                override fun writeTo(out: OutputStream) = guarded(key) { session.copyEntryTo(key.raw, out) }
            })
        }

        fun pinRetainedOutside(kept: Set<BodyKey>) {
            val candidates = synchronized(lock) { known.keys.filter { it !in kept && pinned[it] == null } }
            var moved = 0
            var movedFromResident = false
            try {
                for (key in candidates) {
                    val body = when (key) {
                        // 바로 아래에서 고정으로 옮기므로 상주로 남기지 않는다.
                        is StrokeBodyKey -> peek(key) ?: readStroke(key)
                        is MediaBodyKey -> peek(key) ?: readMedia(key, retain = false)
                    }
                    synchronized(lock) {
                        if (resident.remove(key) != null) movedFromResident = true
                        pinned[key] = body
                    }
                    moved++
                }
            } finally {
                // 중간 키의 읽기가 실패해도 그때까지 옮긴 키는 고정이다 — 구분이 바뀌었으면 알린다. 상주를 고정으로 옮긴 것은
                // 다 올라 있던 페이지의 구분을 바꾸므로 세대에도 센다(컨테이너에만 있던 원본은 전환만으로 알린다).
                if (movedFromResident) synchronized(lock) { generation++ }
                if (moved > 0) _pinTransitions.update { it + 1 }
            }
        }

        fun rebindTo(file: File, saved: Document) {
            val next = ContainerSession.openWritten(file, saved, codecs, logger)
            val previous = synchronized(lock) {
                val old = container
                container = next
                lastEntry = null
                val savedKeys = saved.bodyKeys()
                for (key in savedKeys) {
                    pinned.remove(key)?.let { resident[key] = it }
                }
                known.clear()
                for (key in savedKeys) known[key] = Unit
                old
            }
            // 저장된 키가 고정에서 상주로 바뀌었을 수 있고, 새 세션이라 무게의 원천(항목 크기)도 바뀌었다.
            _pinTransitions.update { it + 1 }
            previous?.close()
        }

        private fun keepIfResident(key: BodyKey, body: Body) {
            if (!retainLoaded) return
            synchronized(lock) {
                if (pinned[key] == null) resident[key] = body
            }
        }

        /**
         * [key] 획 본문이 있는 세션과 항목 — 이 잠금 안에서 그 세션의 대여를 시작해 함께 돌려준다. 재결선은 같은 잠금 안에서
         * 세션을 바꾸고 잠금 밖에서 옛 세션을 닫으므로, 대여 중인 옛 세션은 이 읽기가 끝날 때까지 닫히지 않는다(닫힌
         * 세션을 위치로 받는 경합이 없다). 다 읽으면 닫는다.
         */
        private fun strokeLocation(key: StrokeBodyKey): Leased<Pair<ContainerSession, String>> = synchronized(lock) {
            val session = container ?: throw BodyUnavailableException(key.raw)
            if (known[key] == null) throw BodyUnavailableException(key.raw)
            val entry = session.index.strokeEntryOf[key.raw] ?: throw BodyUnavailableException(key.raw)
            Leased(session to entry, guarded(key) { session.lease() })
        }

        /** [key] 이미지 원본이 있는 세션 — [strokeLocation] 과 같은 대여 규칙. */
        private fun mediaLocation(key: MediaBodyKey): Leased<ContainerSession> = synchronized(lock) {
            val session = container ?: throw BodyUnavailableException(key.raw)
            if (known[key] == null || key.raw !in session.index.mediaEntries) throw BodyUnavailableException(key.raw)
            Leased(session, guarded(key) { session.lease() })
        }

        /**
         * 검증한 페이지 본문 항목. [keepLast] 면 마지막 항목으로 둬 같은 항목을 연달아 읽는 호출(획마다 읽는 저장 · PDF ·
         * 단발 연산)이 다시 읽지 않게 한다 — 남기지 않는 읽기가 쓴다. 상주로 남기는 읽기는 그 원본이 메모리에 남아 같은
         * 항목을 다시 읽을 일이 없으므로 두지 않는다.
         */
        private fun parsedEntry(session: ContainerSession, entryName: String, keepLast: Boolean): ParsedStrokeEntry {
            synchronized(lock) {
                lastEntry?.takeIf { it.session === session && it.name == entryName }?.let { return it }
            }
            val bytes = readVerified(session, entryName, null)
            val parsed = guarded(null) { ParsedStrokeEntry(session, entryName, bytes) }
            if (keepLast) synchronized(lock) { lastEntry = parsed }
            return parsed
        }

        private fun readVerified(session: ContainerSession, entryName: String, key: BodyKey?): ByteArray =
            guarded(key, entryName) { session.readEntryVerified(entryName) }

        private inline fun <T> guarded(key: BodyKey?, entryName: String? = null, block: () -> T): T = try {
            block()
        } catch (e: BodyUnavailableException) {
            throw e
        } catch (e: Exception) {
            throw BodyUnavailableException(key?.raw ?: entryName ?: "?").apply { initCause(e) }
        }
    }

    /** 위치 조회 결과와 그 조회가 시작한 세션 대여 — 다 읽으면 닫는다. */
    private class Leased<T>(val value: T, private val lease: AutoCloseable) : AutoCloseable {
        override fun close() = lease.close()
    }

    /** 검증된 페이지 본문 항목 하나와 그 레코드 위치. */
    private class ParsedStrokeEntry(val session: ContainerSession, val name: String, private val bytes: ByteArray) {

        private val refs = session.codecs.records.decode(StrokeBodyCodec.MAGIC, bytes, name).associateBy { it.keyRaw }

        fun payload(keyRaw: String): ByteArray? =
            refs[keyRaw]?.let { bytes.copyOfRange(it.payloadOffset, it.payloadOffset + it.payloadLength) }

        fun decode(keyRaw: String): StrokeBody? =
            refs[keyRaw]?.let { session.codecs.strokeBodies.decodePayload(bytes, it.payloadOffset, it.payloadLength, name) }
    }

    /** 메모리에 있는 부호화 바이트. */
    private class BytesEncodedBody(override val codecVersion: Int, private val bytes: ByteArray) : EncodedBody {
        override val byteLength: Long get() = bytes.size.toLong()
        override val crc32: Long = CRC32().apply { update(bytes) }.value
        override fun writeTo(out: OutputStream) = out.write(bytes)
    }

    companion object {

        /**
         * 획 본문 항목 바이트 → 메모리 무게 계수 — 컨테이너에만 있는 획의 무게 추정(항목 크기 × 이 계수 ÷ 그 항목의 획 수)에
         * 쓴다. 점 하나의 메모리 [com.starpiece.typen.core.document.body.StrokeBody.MEMORY_BYTES_PER_POINT](40 B) ÷
         * 부호화된 점 하나 약 11.2 B(실측 — 100 쪽 합성 손글씨 문서의 획 본문 항목 합 ÷ 점 수) ≈ 3.6, 올려서 4.
         */
        const val STROKE_ENTRY_MEMORY_FACTOR: Long = 4

        /**
         * 열린 컨테이너의 저장소 — [keys] 를 컨테이너 출처로 등록한다(전부 아직 메모리에 없다).
         *
         * @param retainLoaded true 면 [load] 가 읽은 원본을 상주로 남기는 편집 세션, false 면 [load] 도 검증만 하는 단발 연산 —
         *   그 밖의 읽기([require] · [verify] · 출처 조회)는 두 모드 모두 원본을 남기지 않는다.
         * @param logger 저장 뒤 다시 연 컨테이너 세션([rebindTo])에 넘기는 로깅 포트
         */
        fun forContainer(
            container: ContainerSession,
            keys: Collection<BodyKey>,
            retainLoaded: Boolean,
            logger: Logger,
        ): SessionBodyStore {
            val core = Core(container, retainLoaded, container.codecs, logger)
            keys.forEach(core::registerContainerKey)
            return SessionBodyStore(core)
        }

        /**
         * 컨테이너 없는 저장소 — 2.x 로 연 문서처럼 모든 원본을 고정으로 받는다.
         *
         * @param codecs 저장 뒤 처음 여는 컨테이너 세션([rebindTo])의 부호 부품
         * @param logger 저장 뒤 처음 여는 컨테이너 세션([rebindTo])에 넘기는 로깅 포트
         */
        fun inMemory(codecs: ContainerCodecs, logger: Logger): SessionBodyStore =
            SessionBodyStore(Core(container = null, retainLoaded = true, codecs = codecs, logger = logger))
    }
}
