package com.starpiece.typen.document.model.domain.body

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.MediaFormat
import com.starpiece.typen.document.MediaBytes
import com.starpiece.typen.document.StrokePoint
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Test
import com.starpiece.typen.document.BodyKey
import com.starpiece.typen.document.BodyKeyInterner
import com.starpiece.typen.document.BodyUnavailableException
import com.starpiece.typen.document.MediaBody
import com.starpiece.typen.document.StrokeBody

/**
 * 본문 키 정체성과 메모리 저장소의 고정 규칙.
 *
 * - 키는 발급마다 새 인스턴스이고, 같은 내용의 원본 둘을 각각 고정해도 각 키는 자기 원본을 돌려준다.
 * - 한 키는 한 원본 — 다른 원본 인스턴스로 다시 고정하면 거부하고, 같은 인스턴스는 그대로 둔다.
 * - 읽기 표는 같은 항목 이름을 한 키로 모으고, 표가 다르면 다른 키다.
 */
class BodyKeysAndStoreTest {

    private fun strokeBody(): StrokeBody = StrokeBody(listOf(StrokePoint(Emu(0), Emu(0), 0.5f, 0), StrokePoint(Emu(10), Emu(10), 0.5f, 8)))

    @Test
    fun newStroke_issuesADistinctInstanceEachTime() {
        val first = BodyKey.newStroke()
        val second = BodyKey.newStroke()

        assertThat(first).isNotSameInstanceAs(second)
        assertThat(first.raw).isNotEqualTo(second.raw)
        assertThat(first.raw).startsWith("stroke-")
    }

    @Test
    fun pinnedKeys_returnTheirOwnBody_evenForEqualContent() {
        val store = MemoryBodyStore()
        val keyA = BodyKey.newStroke()
        val keyB = BodyKey.newStroke()
        val bodyA = strokeBody()
        val bodyB = strokeBody()

        store.pin(keyA, bodyA)
        store.pin(keyB, bodyB)

        assertThat(store.peek(keyA)).isSameInstanceAs(bodyA)
        assertThat(store.peek(keyB)).isSameInstanceAs(bodyB)
    }

    @Test
    fun pin_rejectsADifferentBodyForAnAlreadyPinnedKey() {
        val store = MemoryBodyStore()
        val key = BodyKey.newStroke()
        val body = strokeBody()
        store.pin(key, body)

        assertThrows(IllegalStateException::class.java) { store.pin(key, strokeBody()) }
        assertThat(store.peek(key)).isSameInstanceAs(body)
    }

    @Test
    fun pin_acceptsTheSameBodyAgain() {
        val store = MemoryBodyStore()
        val key = BodyKey.newStroke()
        val body = strokeBody()
        store.pin(key, body)

        store.pin(key, body)

        assertThat(store.peek(key)).isSameInstanceAs(body)
    }

    @Test
    fun unknownKey_peeksNullAndRequireThrows() {
        val store = MemoryBodyStore()
        val strokeKey = BodyKey.newStroke()
        val mediaKey = BodyKey.newMedia(MediaFormat.PNG)

        assertThat(store.peek(strokeKey)).isNull()
        assertThat(store.peek(mediaKey)).isNull()
        assertThrows(BodyUnavailableException::class.java) { runBlocking { store.require(strokeKey) } }
        assertThrows(BodyUnavailableException::class.java) { runBlocking { store.require(mediaKey) } }
    }

    @Test
    fun require_returnsThePinnedBody() {
        val store = MemoryBodyStore()
        val key = BodyKey.newMedia(MediaFormat.JPEG)
        val body = MediaBody(MediaBytes(byteArrayOf(1, 2, 3)))
        store.pin(key, body)

        assertThat(runBlocking { store.require(key) }).isSameInstanceAs(body)
    }

    @Test
    fun newMedia_namesTheEntryByFormatExtension() {
        assertThat(BodyKey.newMedia(MediaFormat.JPEG).raw).matches("""media/img-[0-9a-f-]{36}\.jpg""")
        assertThat(BodyKey.newMedia(MediaFormat.PNG).raw).matches("""media/img-[0-9a-f-]{36}\.png""")
        assertThat(BodyKey.newMedia(MediaFormat.WEBP).raw).matches("""media/img-[0-9a-f-]{36}\.webp""")
    }

    @Test
    fun mediaFormat_ofMimeType_matchesExactlyTheThreeFormats() {
        assertThat(MediaFormat.ofMimeType("image/png")).isEqualTo(MediaFormat.PNG)
        assertThat(MediaFormat.ofMimeType("image/jpeg")).isEqualTo(MediaFormat.JPEG)
        assertThat(MediaFormat.ofMimeType("image/webp")).isEqualTo(MediaFormat.WEBP)
        // 포함 판정이 아니다 — 표 밖 문자열은 형식이 없다.
        assertThat(MediaFormat.ofMimeType("image/jpg")).isNull()
        assertThat(MediaFormat.ofMimeType("image/gif")).isNull()
        assertThat(MediaFormat.ofMimeType("image/heif")).isNull()
        assertThat(MediaFormat.ofMimeType("")).isNull()
    }

    @Test
    fun interner_sharesOneKeyPerRaw_withinOneTableOnly() {
        val first = BodyKeyInterner.create()
        val second = BodyKeyInterner.create()

        val a = first.media("media/img-a.png")
        val again = first.media("media/img-a.png")
        val other = first.media("media/img-b.png")
        val fromAnotherRead = second.media("media/img-a.png")

        assertThat(again).isSameInstanceAs(a)
        assertThat(other).isNotSameInstanceAs(a)
        assertThat(fromAnotherRead).isNotSameInstanceAs(a)
        assertThat(fromAnotherRead.raw).isEqualTo(a.raw)
        // 같은 raw 라도 다른 표의 키는 같지 않다 — 키 비교가 raw 값 비교면 약한 맵이 두 열기의 원본을 한 항목으로 묶는다.
        assertThat(fromAnotherRead).isNotEqualTo(a)
    }

    @Test
    fun interner_sharesOneStrokeKeyPerRaw_withinOneTableOnly() {
        val first = BodyKeyInterner.create()
        val second = BodyKeyInterner.create()

        val a = first.stroke("stroke-a")
        val again = first.stroke("stroke-a")
        val other = first.stroke("stroke-b")
        val fromAnotherRead = second.stroke("stroke-a")

        assertThat(again).isSameInstanceAs(a)
        assertThat(a.raw).isEqualTo("stroke-a")
        assertThat(other).isNotSameInstanceAs(a)
        assertThat(fromAnotherRead).isNotSameInstanceAs(a)
        assertThat(fromAnotherRead.raw).isEqualTo(a.raw)
    }
}
