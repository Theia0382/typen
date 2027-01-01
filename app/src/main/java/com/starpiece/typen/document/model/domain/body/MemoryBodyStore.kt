package com.starpiece.typen.document.model.domain.body

import com.starpiece.typen.document.Body
import com.starpiece.typen.document.BodyKey
import com.starpiece.typen.document.BodyOrigin
import com.starpiece.typen.document.BodyResidency
import com.starpiece.typen.document.BodyStore
import com.starpiece.typen.document.BodyUnavailableException
import com.starpiece.typen.document.BodyWeight
import com.starpiece.typen.document.MediaBody
import com.starpiece.typen.document.MediaBodyKey
import com.starpiece.typen.document.StrokeBody
import com.starpiece.typen.document.StrokeBodyKey
import com.starpiece.typen.document.model.Document
import java.util.WeakHashMap

/**
 * 모든 원본을 메모리에 고정하는 본문 저장소.
 *
 * 맵은 [WeakHashMap] 이다 — [BodyKey] 가 `equals` · `hashCode` 를 재정의하지 않으므로 키 비교는 인스턴스 정체성이고,
 * 키는 약하게 쥔다. 그래서 고정 원본의 수명은 키 인스턴스의 도달성이다: 문서 값 · Undo 스냅샷 · 진행 중 저장 같은
 * 값이 키를 모두 놓으면 GC 가 키를 거두고, 그 뒤 이 저장소를 처음 읽거나 쓸 때 항목이 정리되어 원본도 도달 불가가
 * 된다. 원본([Body])은 키를 참조하지 않는다.
 *
 * [WeakHashMap] 은 읽기(`get`)도 내부 정리로 맵을 바꾸므로 읽기 · 쓰기 모두 한 잠금 안에서 한다.
 *
 * 컨테이너가 없으므로 원본은 언제나 메모리에 있다 — [originOf] 는 언제나 [BodyOrigin.InMemory], [load] · [verify] 는 원본이
 * 있는지만 확인하고, 모든 원본이 고정이라 [evictExcept] 는 내릴 것이 없으며 [pinRetainedOutside] · [rebindTo] 는 할 일이
 * 없다 — 고정 전환이 없으므로 [pinTransitions] 는 언제나 0 이고, [residencyGeneration] 은 [load] · [pin] 마다, [pinIfAbsent]
 * 는 고정했을 때 오른다. [share] 는 같은 인스턴스를 돌려주고 [close] 는 아무것도 하지 않는다 — 맵은 이 저장소 인스턴스와 함께
 * 도달 불가가 된다.
 */
class MemoryBodyStore : BodyStore {

    private val lock = Any()
    private val bodies = WeakHashMap<BodyKey, Body>()
    private var generation = 0L

    override fun peek(key: StrokeBodyKey): StrokeBody? = synchronized(lock) { bodies[key] as StrokeBody? }

    override fun peek(key: MediaBodyKey): MediaBody? = synchronized(lock) { bodies[key] as MediaBody? }

    override suspend fun require(key: StrokeBodyKey): StrokeBody = peek(key) ?: throw BodyUnavailableException(key.raw)

    override suspend fun require(key: MediaBodyKey): MediaBody = peek(key) ?: throw BodyUnavailableException(key.raw)

    override fun pin(key: StrokeBodyKey, body: StrokeBody) = pinBody(key, body)

    override fun pin(key: MediaBodyKey, body: MediaBody) = pinBody(key, body)

    override fun pinIfAbsent(key: MediaBodyKey, body: MediaBody) {
        synchronized(lock) {
            if (bodies[key] != null) return
            bodies[key] = body
            generation++
        }
    }

    override suspend fun load(keys: Collection<BodyKey>) {
        synchronized(lock) {
            // 호출마다 정확히 1 — 원본이 없어 던져도(포트 계약).
            generation++
            requirePresent(keys)
        }
    }

    override suspend fun verify(keys: Collection<BodyKey>) = synchronized(lock) { requirePresent(keys) }

    override fun evictExcept(keep: Set<BodyKey>): Int = 0

    override fun weightOf(key: BodyKey): BodyWeight =
        synchronized(lock) { bodies[key] }?.let { BodyWeight(it.memoryWeight(), pinned = true) } ?: BodyWeight.NONE

    override fun pinnedBytes(): Long = synchronized(lock) { bodies.values.sumOf { it.memoryWeight() } }

    override val pinTransitions = BodyResidency.NO_PIN_TRANSITIONS

    override fun residencyGeneration(): Long = synchronized(lock) { generation }

    override fun originOf(key: StrokeBodyKey): BodyOrigin<StrokeBody> =
        BodyOrigin.InMemory(peek(key) ?: throw BodyUnavailableException(key.raw))

    override fun originOf(key: MediaBodyKey): BodyOrigin<MediaBody> =
        BodyOrigin.InMemory(peek(key) ?: throw BodyUnavailableException(key.raw))

    override suspend fun pinRetainedOutside(kept: Set<BodyKey>) = Unit

    override fun rebindTo(path: String, saved: Document) = Unit

    override fun share(): BodyStore = this

    override fun close() = Unit

    private fun pinBody(key: BodyKey, body: Body) {
        synchronized(lock) {
            val existing = bodies[key]
            check(existing == null || existing === body) {
                "이미 다른 원본으로 고정된 키입니다 (key=${key.raw})"
            }
            bodies[key] = body
            generation++
        }
    }

    /** 잠금 안에서 부른다. */
    private fun requirePresent(keys: Collection<BodyKey>) {
        keys.firstOrNull { bodies[it] == null }?.let { throw BodyUnavailableException(it.raw) }
    }
}
