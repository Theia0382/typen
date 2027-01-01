package com.starpiece.typen.document.storage.adapter.typen.session

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.BodyOrigin
import com.starpiece.typen.document.BodyUnavailableException
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.MediaBody
import com.starpiece.typen.document.StrokeBody
import com.starpiece.typen.document.MediaFormat
import com.starpiece.typen.document.MediaBytes
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.v3.StrokeBodyCodec
import com.starpiece.typen.platform.logging.api.NoOpLogger
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import com.starpiece.typen.document.BodyKeyInterner
import com.starpiece.typen.document.BodyKey
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.ContainerCodecs
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.v3.VarInt

/**
 * 세션 본문 저장소 — 지연 읽기 · 항목 검증 · 상주 / 단발 모드 · 출처 · 보유 계수 · 재결선 · 끌어올림 · 경합.
 *
 * 픽스처([SessionFixture])는 페이지 둘(각 획 하나)과 이미지 하나의 최소 3.0 컨테이너다. 이미지 바이트는 파일마다 다른 수기
 * 리터럴을 써서 옛 파일 · 새 파일 어느 쪽에서 읽었는지 바이트로 가른다.
 */
class SessionBodyStoreTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val fixture = SessionFixture.create()
    private val mediaV1 = byteArrayOf(1, 1, 1, 1)
    private val mediaV2 = byteArrayOf(2, 2, 2, 2, 2)

    @Test
    fun open_readsNoBodyEntry_untilRequire() {
        val store = fixture.open(fixture.write(temp.newFile("a.typen"), mediaV1), retainLoaded = true)
        val reads = store.containerForTest!!.entryReads

        assertThat(store.peek(fixture.strokeA)).isNull()
        assertThat(store.peek(fixture.media)).isNull()
        assertThat(reads.get()).isEqualTo(0)

        val body = runBlocking { store.require(fixture.strokeA) }

        assertThat(body.points).containsExactlyElementsIn(fixture.bodyA.points).inOrder()
        assertThat(reads.get()).isEqualTo(1)
    }

    @Test
    fun editSession_keepsLoadedBodies_singleOperation_doesNot() {
        val file = fixture.write(temp.newFile("a.typen"), mediaV1)
        val edit = fixture.open(file, retainLoaded = true)
        val single = fixture.open(file, retainLoaded = false)

        // 상주로 올리는 것은 load 다 — 편집 세션은 남기고 단발 연산은 남기지 않는다(require 는 둘 다 남기지 않는다 —
        // SessionBodyStoreRetentionTest).
        runBlocking {
            edit.load(listOf(fixture.strokeA, fixture.media))
            single.load(listOf(fixture.strokeA, fixture.media))
        }

        assertThat(edit.peek(fixture.strokeA)).isNotNull()
        assertThat(edit.peek(fixture.media)!!.bytes.contentEquals(MediaBytes(mediaV1))).isTrue()
        assertThat(single.peek(fixture.strokeA)).isNull()
        assertThat(single.peek(fixture.media)).isNull()
    }

    @Test
    fun singleOperation_readsAPageEntryOnce_forConsecutiveRequires() {
        val store = fixture.open(fixture.write(temp.newFile("a.typen"), mediaV1), retainLoaded = false)
        val reads = store.containerForTest!!.entryReads

        runBlocking {
            store.require(fixture.strokeA)
            store.require(fixture.strokeA)
            store.require(fixture.strokeA)
        }
        assertThat(reads.get()).isEqualTo(1)

        runBlocking { store.require(fixture.strokeB) }
        assertThat(reads.get()).isEqualTo(2)
    }

    @Test
    fun corruptedPageEntry_failsOnlyThatPage() {
        val store = fixture.open(fixture.write(temp.newFile("a.typen"), mediaV1, corruptPageA = true), retainLoaded = true)

        val thrown = assertThrows(BodyUnavailableException::class.java) { runBlocking { store.require(fixture.strokeA) } }
        assertThat(thrown).hasCauseThat().hasMessageThat().contains("체크섬 불일치")
        val other = runBlocking { store.require(fixture.strokeB) }
        assertThat(other.points).containsExactlyElementsIn(fixture.bodyB.points).inOrder()
    }

    @Test
    fun load_readsEachEntryOnce_andFailsOnACorruptedEntry() {
        val good = fixture.open(fixture.write(temp.newFile("a.typen"), mediaV1), retainLoaded = true)
        runBlocking { good.load(listOf(fixture.strokeA, fixture.strokeB, fixture.media)) }
        assertThat(good.containerForTest!!.entryReads.get()).isEqualTo(3)
        assertThat(good.peek(fixture.strokeB)).isNotNull()

        val bad = fixture.open(fixture.write(temp.newFile("b.typen"), mediaV1, corruptPageA = true), retainLoaded = true)
        assertThrows(BodyUnavailableException::class.java) {
            runBlocking { bad.load(listOf(fixture.strokeA, fixture.strokeB)) }
        }
    }

    @Test
    fun foreignKeyWithTheSameName_isNotFound() {
        val store = fixture.open(fixture.write(temp.newFile("a.typen"), mediaV1), retainLoaded = true)
        val foreign = BodyKeyInterner.create().stroke(fixture.strokeA.raw)

        assertThrows(BodyUnavailableException::class.java) { runBlocking { store.require(foreign) } }
    }

    @Test
    fun originOf_inMemoryWhenLoadedOrPinned_storedOtherwise() {
        val store = fixture.open(fixture.write(temp.newFile("a.typen"), mediaV1), retainLoaded = true)

        val storedStroke = store.originOf(fixture.strokeA)
        val storedMedia = store.originOf(fixture.media)

        assertThat(storedStroke).isInstanceOf(BodyOrigin.Stored::class.java)
        val payload = ByteArrayOutputStream().also { (storedStroke as BodyOrigin.Stored).encoded.writeTo(it) }.toByteArray()
        assertThat(payload).isEqualTo(StrokeBodyCodec(VarInt()).encodePayload(fixture.bodyA))
        val mediaOut = ByteArrayOutputStream().also { (storedMedia as BodyOrigin.Stored).encoded.writeTo(it) }.toByteArray()
        assertThat(mediaOut).isEqualTo(mediaV1)
        assertThat((storedMedia as BodyOrigin.Stored).encoded.byteLength).isEqualTo(4)

        // 메모리로 올리는 것은 load 다(require 는 남기지 않는다).
        runBlocking { store.load(listOf(fixture.strokeA)) }
        val fresh = BodyKey.newStroke()
        val freshBody = StrokeBody(listOf(StrokePoint(Emu(1), Emu(1), 0.5f, 0)))
        store.pin(fresh, freshBody)

        assertThat(store.originOf(fixture.strokeA)).isInstanceOf(BodyOrigin.InMemory::class.java)
        assertThat((store.originOf(fresh) as BodyOrigin.InMemory).body).isSameInstanceAs(freshBody)
    }

    @Test
    fun holders_closeTheContainerOnlyWhenTheLastOneCloses() {
        val store = fixture.open(fixture.write(temp.newFile("a.typen"), mediaV1), retainLoaded = false)
        val second = store.share()
        val third = second.share()

        store.close()
        store.close() // 같은 보유의 두 번째 닫기는 무동작 — 계수를 두 번 줄이지 않는다
        second.close()
        val stillOpen = runBlocking { third.require(fixture.strokeB) }
        third.close()

        assertThat(stillOpen.points).hasSize(2)
        assertThrows(BodyUnavailableException::class.java) { runBlocking { third.require(fixture.strokeA) } }
        assertThrows(IllegalStateException::class.java) { third.share() }
        assertThrows(BodyUnavailableException::class.java) { third.originOf(fixture.media) }
    }

    @Test
    fun closedHandle_stillPeeksMemoryBodies_otherHandleKeepsReading() {
        val store = fixture.open(fixture.write(temp.newFile("a.typen"), mediaV1), retainLoaded = true)
        val other = store.share()
        runBlocking { store.load(listOf(fixture.strokeA)) }

        store.close()

        assertThat(store.peek(fixture.strokeA)).isNotNull()
        assertThrows(BodyUnavailableException::class.java) { runBlocking { store.require(fixture.strokeB) } }
        // 메모리에 있는 원본만 올리라는 load 는 컨테이너를 읽지 않으므로 닫힌 보유에서도 실패하지 않는다
        runBlocking { store.load(listOf(fixture.strokeA)) }
        assertThrows(BodyUnavailableException::class.java) { runBlocking { store.load(listOf(fixture.strokeA, fixture.strokeB)) } }
        assertThat(runBlocking { other.require(fixture.strokeB) }.points).hasSize(2)
    }

    @Test
    fun pinIfAbsent_leavesAResidentBodyAsIs_andPinsOnlyAMissingKey() {
        val store = fixture.open(fixture.write(temp.newFile("a.typen"), mediaV1), retainLoaded = true)
        runBlocking { store.load(listOf(fixture.media)) }
        val resident = store.peek(fixture.media)!!
        val other = MediaBody(MediaBytes(mediaV1))
        val generation = store.residencyGeneration()

        // 상주 원본이 있는 키 — 그대로 둔다(던지지 않고, 고정으로 끌어올리지 않고, 세대도 그대로)
        store.pinIfAbsent(fixture.media, other)
        assertThat(store.peek(fixture.media)).isSameInstanceAs(resident)
        assertThat(store.weightOf(fixture.media).pinned).isFalse()
        assertThat(store.residencyGeneration()).isEqualTo(generation)

        // 없는 키 — 고정한다(세대 1 증가)
        val fresh = BodyKey.newMedia(MediaFormat.PNG)
        store.pinIfAbsent(fresh, other)
        assertThat(store.peek(fresh)).isSameInstanceAs(other)
        assertThat(store.weightOf(fresh).pinned).isTrue()
        assertThat(store.residencyGeneration()).isEqualTo(generation + 1)

        // 대조 — 같은 상황의 pin 은 여전히 던진다
        assertThrows(IllegalStateException::class.java) { store.pin(fixture.media, other) }
    }

    @Test
    fun rebindTo_readsTheNewFile_andKeepsPinnedBodiesInMemory() {
        val oldFile = fixture.write(temp.newFile("a.typen"), mediaV1)
        val store = fixture.open(oldFile, retainLoaded = true)
        val pinnedMedia = MediaBody(MediaBytes(mediaV2))
        store.pin(fixture.media, pinnedMedia)
        val newFile = fixture.write(temp.newFile("b.typen"), mediaV2)

        store.rebindTo(newFile.absolutePath, fixture.document)

        assertThat(store.containerForTest!!.file).isEqualTo(newFile)
        // 고정이던 원본은 메모리에 그대로 남는다(같은 인스턴스)
        assertThat(store.peek(fixture.media)).isSameInstanceAs(pinnedMedia)
        // 메모리에 없는 원본은 새 파일에서 읽는다
        val strokeFromNew = runBlocking { store.require(fixture.strokeB) }
        assertThat(strokeFromNew.points).containsExactlyElementsIn(fixture.bodyB.points).inOrder()
    }

    @Test
    fun rebindTo_letsAnInFlightReadFinishOnTheOldFile_andTheNextReadSeesTheNewFile() {
        val store = fixture.open(fixture.write(temp.newFile("a.typen"), mediaV1), retainLoaded = false)
        val newFile = fixture.write(temp.newFile("b.typen"), mediaV2)
        val origin = store.originOf(fixture.media) as BodyOrigin.Stored
        val firstWrite = CountDownLatch(1)
        val release = CountDownLatch(1)
        val captured = ByteArrayOutputStream()
        val gated = object : OutputStream() {
            var gatedOnce = false
            override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
            override fun write(b: ByteArray, off: Int, len: Int) {
                if (!gatedOnce) {
                    gatedOnce = true
                    firstWrite.countDown()
                    release.await(5, TimeUnit.SECONDS)
                }
                captured.write(b, off, len)
            }
        }

        val reader = thread { origin.encoded.writeTo(gated) }
        assertThat(firstWrite.await(5, TimeUnit.SECONDS)).isTrue()
        store.rebindTo(newFile.absolutePath, fixture.document)
        release.countDown()
        reader.join(5_000)

        assertThat(captured.toByteArray()).isEqualTo(mediaV1)
        val next = runBlocking { store.require(fixture.media) }
        assertThat(next.bytes.contentEquals(MediaBytes(mediaV2))).isTrue()
    }

    @Test
    fun pinRetainedOutside_pinsReachableContainerKeysNotKept_soTheySurviveRebind() {
        val store = fixture.open(fixture.write(temp.newFile("a.typen"), mediaV1), retainLoaded = true)

        runBlocking { store.pinRetainedOutside(setOf(fixture.strokeB, fixture.media)) }

        // strokeA 는 kept 밖이고 픽스처가 키를 쥐고 있어 도달 가능 — 옛 컨테이너에서 읽어 고정
        assertThat(store.peek(fixture.strokeA)!!.points).containsExactlyElementsIn(fixture.bodyA.points).inOrder()
        assertThat(store.peek(fixture.strokeB)).isNull()

        // 페이지 B 만 든 문서로 재결선해 새 컨테이너 색인에 strokeA 가 없어도, 고정이라 메모리에 남는다
        val onlyB = com.starpiece.typen.document.model.Document(
            id = fixture.document.id,
            pages = listOf(fixture.pageB),
        )
        store.rebindTo(fixture.write(temp.newFile("b.typen"), mediaV2).absolutePath, onlyB)
        assertThat(store.originOf(fixture.strokeA)).isInstanceOf(BodyOrigin.InMemory::class.java)
    }

    @Test
    fun inMemoryStore_hasNoContainer_andKeepsPinnedBodies() {
        val store = SessionBodyStore.inMemory(ContainerCodecs(),NoOpLogger)
        val key = BodyKey.newStroke()
        val body = StrokeBody(listOf(StrokePoint(Emu(0), Emu(0), 0.5f, 0)))
        store.pin(key, body)

        assertThat((store.originOf(key) as BodyOrigin.InMemory).body).isSameInstanceAs(body)
        assertThrows(BodyUnavailableException::class.java) { store.originOf(BodyKey.newStroke()) }
        val shared = store.share()
        store.close()
        assertThat(runBlocking { shared.require(key) }).isSameInstanceAs(body)
        shared.close()
        assertThrows(IllegalStateException::class.java) { shared.share() }
    }
}
