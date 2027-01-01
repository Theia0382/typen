package com.starpiece.typen.document.model.domain.body

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.MediaFormat
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.MediaBytes
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Test
import com.starpiece.typen.document.BodyKey
import com.starpiece.typen.document.BodyUnavailableException
import com.starpiece.typen.document.BodyWeight
import com.starpiece.typen.document.MediaBody
import com.starpiece.typen.document.StrokeBody

/** 메모리 전용 저장소의 상주 포트 — 전부 고정이라 내릴 것이 없고, 무게는 고정 원본의 메모리 무게이며, 세대는 적재 · 고정마다 오른다. */
class MemoryBodyStoreResidencyTest {

    private val store = MemoryBodyStore()
    private val stroke = BodyKey.newStroke()
    private val media = BodyKey.newMedia(MediaFormat.PNG)

    init {
        store.pin(stroke, StrokeBody(listOf(StrokePoint(Emu(0), Emu(0), 0.5f, 0), StrokePoint(Emu(1), Emu(1), 0.5f, 1), StrokePoint(Emu(2), Emu(2), 0.5f, 2))))
        store.pin(media, MediaBody(MediaBytes(byteArrayOf(1, 2, 3, 4, 5, 6, 7))))
    }

    @Test
    fun weights_areMemoryWeightsOfPinnedBodies() {
        // 점 3 개 × 40 B = 120, 이미지 7 B.
        assertThat(store.weightOf(stroke)).isEqualTo(BodyWeight(120, pinned = true))
        assertThat(store.weightOf(media)).isEqualTo(BodyWeight(7, pinned = true))
        assertThat(store.weightOf(BodyKey.newStroke())).isEqualTo(BodyWeight.NONE)
        assertThat(store.pinnedBytes()).isEqualTo(127)
    }

    @Test
    fun evictExcept_removesNothing() {
        store.evictExcept(emptySet())

        assertThat(store.peek(stroke)).isNotNull()
        assertThat(store.peek(media)).isNotNull()
    }

    @Test
    fun verify_passesPinnedKeys_failsUnknownKey() {
        runBlocking { store.verify(listOf(stroke, media)) }

        assertThrows(BodyUnavailableException::class.java) {
            runBlocking { store.verify(listOf(BodyKey.newStroke())) }
        }
    }

    @Test
    fun generation_countsLoadAndPin_evictRemovesNothing() {
        // init 의 고정 둘.
        assertThat(store.residencyGeneration()).isEqualTo(2)

        runBlocking { store.load(listOf(stroke)) }
        assertThat(store.residencyGeneration()).isEqualTo(3)
        assertThrows(BodyUnavailableException::class.java) {
            runBlocking { store.load(listOf(BodyKey.newStroke())) }
        }
        assertThat(store.residencyGeneration()).isEqualTo(4)
        runBlocking { store.verify(listOf(stroke)) }
        assertThat(store.evictExcept(emptySet())).isEqualTo(0)
        assertThat(store.residencyGeneration()).isEqualTo(4)
    }
}
