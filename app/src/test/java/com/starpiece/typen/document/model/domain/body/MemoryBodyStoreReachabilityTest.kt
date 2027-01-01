package com.starpiece.typen.document.model.domain.body

import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.model.domain.testing.ReachabilityProbe
import org.junit.Test
import java.lang.ref.WeakReference
import com.starpiece.typen.document.BodyKey
import com.starpiece.typen.document.StrokeBody
import com.starpiece.typen.document.StrokeBodyKey

/**
 * 메모리 저장소가 키를 약하게 쥐는지 — 키 인스턴스를 쥔 값이 사라지면 고정 원본이 풀리고, 누가 키를 쥐고 있으면 남는다.
 *
 * 키와 원본은 별도 함수 안에서 만들고 약한 참조만 돌려받는다 — 테스트 함수 프레임에 강한 참조가 남지 않게.
 */
class MemoryBodyStoreReachabilityTest {

    private class Pinned(val key: WeakReference<StrokeBodyKey>, val body: WeakReference<StrokeBody>)

    private fun pinTransient(store: MemoryBodyStore): Pinned {
        val key = BodyKey.newStroke()
        val body = StrokeBody(listOf(StrokePoint(Emu(0), Emu(0), 0.5f, 0), StrokePoint(Emu(100), Emu(100), 0.5f, 8)))
        store.pin(key, body)
        return Pinned(WeakReference(key), WeakReference(body))
    }

    @Test
    fun releasedKey_releasesThePinnedBody() {
        val store = MemoryBodyStore()
        val pinned = pinTransient(store)

        assertWithMessage("키를 아무도 쥐지 않으면 저장소도 키를 붙들지 않는다")
            .that(ReachabilityProbe.awaitCollected(pinned.key)).isTrue()
        // 약한 맵은 풀린 키의 항목을 다음 접근에서 정리한다 — 기다리는 동안 저장소를 읽어 정리를 일으킨다.
        assertWithMessage("키가 풀린 뒤 저장소를 다시 읽으면 원본도 놓는다")
            .that(ReachabilityProbe.awaitCollected(pinned.body) { store.peek(BodyKey.newStroke()) }).isTrue()
    }

    @Test
    fun heldKey_keepsThePinnedBody() {
        val store = MemoryBodyStore()
        val holder = ArrayList<StrokeBodyKey>()
        val pinned = pinTransient(store)
        holder += checkNotNull(pinned.key.get())

        assertWithMessage("키를 쥔 값이 있는 동안 원본은 남는다")
            .that(ReachabilityProbe.awaitCollected(pinned.body)).isFalse()
        assertWithMessage("남은 원본을 그 키로 찾는다")
            .that(store.peek(holder.single())).isSameInstanceAs(pinned.body.get())
    }
}
