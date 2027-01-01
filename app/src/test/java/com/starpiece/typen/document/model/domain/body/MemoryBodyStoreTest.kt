package com.starpiece.typen.document.model.domain.body

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.MediaFormat
import com.starpiece.typen.document.MediaBytes
import org.junit.Assert.assertThrows
import org.junit.Test
import com.starpiece.typen.document.BodyKey
import com.starpiece.typen.document.MediaBody

/**
 * [MemoryBodyStore.pinIfAbsent] — 이미 있는 원본은 그대로 두고 없는 키만 고정한다. 같은 키를 다른 인스턴스로 고정하는 [MemoryBodyStore.pin]
 * 은 여전히 실패한다(대조).
 */
class MemoryBodyStoreTest {

    private val store = MemoryBodyStore()
    private val first = MediaBody(MediaBytes(byteArrayOf(1, 2, 3, 4)))
    private val second = MediaBody(MediaBytes(byteArrayOf(1, 2, 3, 4)))

    @Test
    fun pinIfAbsent_leavesAnExistingBodyAsIs() {
        val key = BodyKey.newMedia(MediaFormat.PNG)
        store.pin(key, first)
        val generation = store.residencyGeneration()

        store.pinIfAbsent(key, second)

        assertThat(store.peek(key)).isSameInstanceAs(first)
        assertThat(store.residencyGeneration()).isEqualTo(generation)
        // 대조 — 같은 상황의 pin 은 던진다
        assertThrows(IllegalStateException::class.java) { store.pin(key, second) }
    }

    @Test
    fun pinIfAbsent_pinsAMissingKey() {
        val key = BodyKey.newMedia(MediaFormat.PNG)

        store.pinIfAbsent(key, second)

        assertThat(store.peek(key)).isSameInstanceAs(second)
        assertThat(store.weightOf(key).pinned).isTrue()
        assertThat(store.residencyGeneration()).isEqualTo(1L)
    }
}
