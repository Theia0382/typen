package com.starpiece.typen.document.storage.adapter.typen.session

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.MediaFormat
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.BodyUnavailableException
import com.starpiece.typen.document.BodyWeight
import com.starpiece.typen.document.MediaBody
import com.starpiece.typen.document.StrokeBody
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.MediaBytes
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.v3.TypenV3Entries
import com.starpiece.typen.platform.logging.api.NoOpLogger
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.zip.ZipFile
import com.starpiece.typen.document.BodyKey
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.ContainerCodecs

/**
 * 세션 본문 저장소의 상주 포트 — 축출(고정은 그대로) · 무게(메모리 원본은 메모리 무게, 컨테이너 원본은 항목 크기 추정 —
 * 재결선 뒤에는 새 파일의 크기) · 고정 무게 합 · 검증만 하는 읽기 · 재결선 뒤 축출 · 고정 전환 횟수(끌어올림 · 재결선만 올린다) ·
 * 상주 세대(적재 · 내린 축출 · 고정 · 상주를 옮긴 끌어올림만 올린다).
 */
class SessionBodyStoreResidencyTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val fixture = SessionFixture.create(twoStrokesOnA = true)
    private val mediaBytes = byteArrayOf(1, 2, 3, 4, 5, 6)

    @Test
    fun evictExcept_dropsResidentOutsideKeep_leavesPinnedAlone() {
        val store = fixture.open(fixture.write(temp.newFile("a.typen"), mediaBytes), retainLoaded = true)
        val pinnedKey = BodyKey.newStroke()
        store.pin(pinnedKey, StrokeBody(listOf(StrokePoint(Emu(0), Emu(0), 0.5f, 0))))
        runBlocking { store.load(listOf(fixture.strokeA, fixture.strokeB, fixture.media)) }

        store.evictExcept(setOf(fixture.strokeA))

        assertThat(store.peek(fixture.strokeA)).isNotNull()
        assertThat(store.peek(fixture.strokeB)).isNull()
        assertThat(store.peek(fixture.media)).isNull()
        assertThat(store.peek(pinnedKey)).isNotNull()
    }

    @Test
    fun evictedBody_isReadAgainFromTheContainer() {
        val store = fixture.open(fixture.write(temp.newFile("a.typen"), mediaBytes), retainLoaded = true)
        runBlocking { store.load(listOf(fixture.strokeB)) }
        store.evictExcept(emptySet())

        val body = runBlocking { store.require(fixture.strokeB) }

        assertThat(body.points).containsExactlyElementsIn(fixture.bodyB.points).inOrder()
    }

    @Test
    fun weightOf_containerBodies_areEntrySizeEstimates() {
        val file = fixture.write(temp.newFile("a.typen"), mediaBytes)
        val pageAEntry = TypenV3Entries().pageStrokes(fixture.pageA.id)
        // 입력: 파일에 실제로 쓰인 페이지 A 획 항목 크기(중앙 디렉터리). 그 항목에 획이 둘이다.
        val pageASize = ZipFile(file).use { it.getEntry(pageAEntry).size }
        val store = fixture.open(file, retainLoaded = true)

        // 획: 항목 크기 × 4 ÷ 그 항목의 획 수 2. 이미지: 항목 크기 6 B.
        assertThat(store.weightOf(fixture.strokeA)).isEqualTo(BodyWeight(pageASize * 4 / 2, pinned = false))
        assertThat(store.weightOf(fixture.strokeA2!!)).isEqualTo(BodyWeight(pageASize * 4 / 2, pinned = false))
        assertThat(store.weightOf(fixture.media)).isEqualTo(BodyWeight(6, pinned = false))
        assertThat(store.weightOf(BodyKey.newStroke())).isEqualTo(BodyWeight.NONE)
    }

    @Test
    fun weightOf_memoryBodies_areMemoryWeights_andPinnedBytesSumsPinnedOnly() {
        val store = fixture.open(fixture.write(temp.newFile("a.typen"), mediaBytes), retainLoaded = true)
        val pinnedStroke = BodyKey.newStroke()
        val pinnedMedia = BodyKey.newMedia(MediaFormat.PNG)
        store.pin(pinnedStroke, StrokeBody(List(3) { StrokePoint(Emu(it.toLong()), Emu(0), 0.5f, it.toLong()) }))
        store.pin(pinnedMedia, MediaBody(MediaBytes(ByteArray(9))))
        runBlocking { store.load(listOf(fixture.strokeB)) }

        // 고정 획 점 3 × 40 = 120, 고정 이미지 9 B, 상주 획 B 점 2 × 40 = 80(고정 아님).
        assertThat(store.weightOf(pinnedStroke)).isEqualTo(BodyWeight(120, pinned = true))
        assertThat(store.weightOf(pinnedMedia)).isEqualTo(BodyWeight(9, pinned = true))
        assertThat(store.weightOf(fixture.strokeB)).isEqualTo(BodyWeight(80, pinned = false))
        assertThat(store.pinnedBytes()).isEqualTo(129)
    }

    @Test
    fun weightOf_afterTheLastHoldCloses_isNone() {
        val store = fixture.open(fixture.write(temp.newFile("a.typen"), mediaBytes), retainLoaded = true)

        store.close()

        assertThat(store.weightOf(fixture.strokeA)).isEqualTo(BodyWeight.NONE)
        assertThat(store.weightOf(fixture.media)).isEqualTo(BodyWeight.NONE)
    }

    @Test
    fun verify_readsAndChecks_withoutKeepingBodies() {
        val store = fixture.open(fixture.write(temp.newFile("a.typen"), mediaBytes), retainLoaded = true)

        runBlocking { store.verify(listOf(fixture.strokeA, fixture.strokeA2!!, fixture.strokeB, fixture.media)) }

        assertThat(store.containerForTest!!.entryReads.get()).isEqualTo(3)
        assertThat(store.peek(fixture.strokeA)).isNull()
        assertThat(store.peek(fixture.strokeB)).isNull()
        assertThat(store.peek(fixture.media)).isNull()
    }

    @Test
    fun verify_failsOnACorruptEntry() {
        val store = fixture.open(fixture.write(temp.newFile("a.typen"), mediaBytes, corruptPageA = true), retainLoaded = true)

        assertThrows(BodyUnavailableException::class.java) {
            runBlocking { store.verify(listOf(fixture.strokeA)) }
        }
    }

    @Test
    fun pinnedBodiesOfA2xOpen_becomeEvictableAfterSavingAndRebinding() {
        // 2.x 로 연 저장소 — 전 원본이 고정이라 축출되지 않는다.
        val store = SessionBodyStore.inMemory(ContainerCodecs(),NoOpLogger)
        store.pin(fixture.strokeA, fixture.bodyA)
        store.pin(fixture.strokeB, fixture.bodyB)
        store.evictExcept(emptySet())
        runBlocking { store.load(listOf(fixture.strokeA)) }
        assertThat(store.peek(fixture.strokeA)).isNotNull()
        // 고정 · 축출 · 적재는 고정 전환으로 세지 않는다.
        assertThat(store.pinTransitions.value).isEqualTo(0)

        // 3.0 으로 저장하고 재결선하면 저장된 키는 컨테이너 출처 상주가 되어 내릴 수 있다 — 문서 변경 없는 고정 전환 하나.
        store.rebindTo(fixture.write(temp.newFile("saved.typen"), mediaBytes).absolutePath, fixture.document)
        assertThat(store.pinTransitions.value).isEqualTo(1)
        store.evictExcept(emptySet())

        assertThat(store.peek(fixture.strokeA)).isNull()
        assertThat(store.peek(fixture.strokeB)).isNull()
        assertThat(runBlocking { store.require(fixture.strokeB) }.points).containsExactlyElementsIn(fixture.bodyB.points).inOrder()
    }

    @Test
    fun pinRetainedOutside_countsATransition_onlyWhenItMovesAKey() {
        val store = fixture.open(fixture.write(temp.newFile("a.typen"), mediaBytes), retainLoaded = true)
        runBlocking { store.load(listOf(fixture.strokeB)) }
        assertThat(store.pinTransitions.value).isEqualTo(0)

        // 문서가 더는 쥐지 않는 상주 원본 B 를 고정으로 옮긴다 — 전환 하나.
        val kept = fixture.document.bodyKeys() - fixture.strokeB
        runBlocking { store.pinRetainedOutside(kept) }
        assertThat(store.pinTransitions.value).isEqualTo(1)
        assertThat(store.weightOf(fixture.strokeB).pinned).isTrue()

        // 옮길 키가 없으면 세지 않는다.
        runBlocking { store.pinRetainedOutside(kept) }
        assertThat(store.pinTransitions.value).isEqualTo(1)
    }

    @Test
    fun weightOf_afterRebinding_isTheNewFilesEntrySize() {
        val store = fixture.open(fixture.write(temp.newFile("a.typen"), mediaBytes), retainLoaded = true)
        assertThat(store.weightOf(fixture.media)).isEqualTo(BodyWeight(6, pinned = false))

        // 같은 문서를 이미지 10 B 로 쓴 파일에 재결선한다 — 무게는 새 세션 색인의 항목 크기다.
        val larger = fixture.write(temp.newFile("saved.typen"), ByteArray(10) { it.toByte() })
        store.rebindTo(larger.absolutePath, fixture.document)

        assertThat(store.weightOf(fixture.media)).isEqualTo(BodyWeight(10, pinned = false))
    }

    @Test
    fun generation_countsResidencyChangingCalls_transitionsCountSaveMoves() {
        val store = fixture.open(fixture.write(temp.newFile("a.typen"), mediaBytes), retainLoaded = true)
        val shared = store.share()
        fun gen() = store.residencyGeneration()
        fun moves() = store.pinTransitions.value

        runBlocking { store.load(listOf(fixture.strokeB)) }
        assertThat(gen()).isEqualTo(1)
        // 이미 다 있어 읽지 않아도 호출마다 1.
        runBlocking { store.load(listOf(fixture.strokeB)) }
        assertThat(gen()).isEqualTo(2)
        // 읽기 · 무게 · 출처 조회는 세지 않는다.
        runBlocking { store.require(fixture.strokeA) }
        runBlocking { store.verify(listOf(fixture.media)) }
        store.weightOf(fixture.strokeA)
        store.pinnedBytes()
        store.originOf(fixture.strokeA)
        assertThat(gen()).isEqualTo(2)
        // 하나 이상 내리면 내린 수를 돌려주고 1, 내릴 것이 없으면 0 · 그대로.
        assertThat(store.evictExcept(emptySet())).isEqualTo(1)
        assertThat(gen()).isEqualTo(3)
        assertThat(store.evictExcept(emptySet())).isEqualTo(0)
        assertThat(gen()).isEqualTo(3)
        // 고정은 호출마다 1.
        store.pin(BodyKey.newStroke(), StrokeBody(listOf(StrokePoint(Emu(0), Emu(0), 0.5f, 0))))
        assertThat(gen()).isEqualTo(4)
        // 같은 저장소의 다른 보유도 같은 세대를 본다.
        assertThat(shared.residencyGeneration()).isEqualTo(4)

        // 끌어올림 — 컨테이너에만 있던 B 를 고정으로: 전환만 1, 세대는 그대로.
        runBlocking { store.pinRetainedOutside(fixture.document.bodyKeys() - fixture.strokeB) }
        assertThat(moves()).isEqualTo(1)
        assertThat(gen()).isEqualTo(4)
        // 끌어올림 — 상주로 올린 이미지를 고정으로: 전환 1 · 세대 1.
        runBlocking { store.load(listOf(fixture.media)) }
        assertThat(gen()).isEqualTo(5)
        runBlocking { store.pinRetainedOutside(fixture.document.bodyKeys() - fixture.media) }
        assertThat(moves()).isEqualTo(2)
        assertThat(gen()).isEqualTo(6)
        // 재결선 — 전환만 1.
        store.rebindTo(fixture.write(temp.newFile("saved.typen"), mediaBytes).absolutePath, fixture.document)
        assertThat(moves()).isEqualTo(3)
        assertThat(gen()).isEqualTo(6)
        shared.close()
    }

    @Test
    fun load_countsOnce_evenWhenItFails() {
        val store = fixture.open(fixture.write(temp.newFile("a.typen"), mediaBytes, corruptPageA = true), retainLoaded = true)

        // 페이지 B 항목을 남기고 페이지 A 항목에서 실패 — 한 번만 센다.
        assertThrows(BodyUnavailableException::class.java) {
            runBlocking { store.load(listOf(fixture.strokeB, fixture.strokeA)) }
        }
        assertThat(store.peek(fixture.strokeB)).isNotNull()
        assertThat(store.residencyGeneration()).isEqualTo(1)

        // 아무것도 남기지 못하고 실패(닫힌 보유)해도 1.
        val other = store.share()
        store.close()
        assertThrows(BodyUnavailableException::class.java) {
            runBlocking { store.load(listOf(fixture.media)) }
        }
        assertThat(other.residencyGeneration()).isEqualTo(2)
        other.close()
    }
}
