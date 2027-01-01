package com.starpiece.typen.domain.document.body

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Pt
import com.starpiece.typen.document.MediaFormat
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.MediaBytes
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.domain.shape.ShapeEngineImpl
import com.starpiece.typen.document.ShapeType
import com.starpiece.typen.document.BodyOrigin
import com.starpiece.typen.document.BodyUnavailableException
import com.starpiece.typen.document.ImageLod
import com.starpiece.typen.document.MediaBody
import com.starpiece.typen.document.MediaBodyKey
import com.starpiece.typen.document.model.domain.body.MemoryBodyStore
import com.starpiece.typen.document.StrokeBody
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Test
import com.starpiece.typen.document.BodyKey
import com.starpiece.typen.document.model.domain.body.ArrayStrokeLod

/**
 * 메모리 저장소의 쓰는 쪽 · 상주 포트 계약과 문서 값의 원본 키 집합.
 *
 * 메모리 저장소에는 컨테이너가 없다 — 원본은 언제나 메모리라 출처는 언제나 메모리, 적재는 있는지 확인만, 끌어올림 ·
 * 재결선은 할 일이 없고, 보유를 나눠도 같은 저장소다.
 */
class MemoryBodyStoreOriginsTest {

    private val strokeBody = StrokeBody(listOf(StrokePoint(Emu(0), Emu(0), 0.5f, 0), StrokePoint(Emu(10), Emu(10), 0.5f, 8)))
    private val mediaBody = MediaBody(MediaBytes(byteArrayOf(1, 2, 3, 4)))

    @Test
    fun originOf_isInMemoryWithThePinnedBody() {
        val store = MemoryBodyStore()
        val strokeKey = BodyKey.newStroke()
        val mediaKey = BodyKey.newMedia(MediaFormat.PNG)
        store.pin(strokeKey, strokeBody)
        store.pin(mediaKey, mediaBody)

        val strokeOrigin = store.originOf(strokeKey)
        val mediaOrigin = store.originOf(mediaKey)

        assertThat(strokeOrigin).isInstanceOf(BodyOrigin.InMemory::class.java)
        assertThat((strokeOrigin as BodyOrigin.InMemory).body).isSameInstanceAs(strokeBody)
        assertThat((mediaOrigin as BodyOrigin.InMemory).body).isSameInstanceAs(mediaBody)
    }

    @Test
    fun originOf_unknownKey_throwsBodyUnavailable() {
        val store = MemoryBodyStore()

        assertThrows(BodyUnavailableException::class.java) { store.originOf(BodyKey.newStroke()) }
        assertThrows(BodyUnavailableException::class.java) { store.originOf(BodyKey.newMedia(MediaFormat.PNG)) }
    }

    @Test
    fun load_passesForPinnedKeys_andThrowsForAMissingOne() {
        val store = MemoryBodyStore()
        val pinned = BodyKey.newStroke()
        store.pin(pinned, strokeBody)
        val missing = BodyKey.newMedia(MediaFormat.JPEG)

        runBlocking { store.load(listOf(pinned)) }
        val thrown = assertThrows(BodyUnavailableException::class.java) {
            runBlocking { store.load(listOf(pinned, missing)) }
        }
        assertThat(thrown.keyRaw).isEqualTo(missing.raw)
    }

    @Test
    fun share_isTheSameStore_andCloseKeepsBodies() {
        val store = MemoryBodyStore()
        val key = BodyKey.newStroke()
        store.pin(key, strokeBody)

        val shared = store.share()
        shared.close()
        store.close()

        assertThat(shared).isSameInstanceAs(store)
        assertThat(store.peek(key)).isSameInstanceAs(strokeBody)
        assertThat(runBlocking { store.require(key) }).isSameInstanceAs(strokeBody)
    }

    @Test
    fun pinRetainedOutside_andRebindTo_leaveBodiesAsTheyAre() {
        val store = MemoryBodyStore()
        val key = BodyKey.newStroke()
        store.pin(key, strokeBody)

        runBlocking { store.pinRetainedOutside(emptySet()) }
        store.rebindTo("/nonexistent/path.typen", Document.createEmpty())

        assertThat(store.peek(key)).isSameInstanceAs(strokeBody)
    }

    @Test
    fun bodyKeys_collectsStrokeAndImageKeysOncePerInstance_andSkipsShapes() {
        val strokeKey = BodyKey.newStroke()
        val sharedMedia = BodyKey.newMedia(MediaFormat.PNG)
        val stroke = StrokeElement(
            id = ElementId("s1"),
            bounds = RectEMU(Emu(0), Emu(0), Emu(11), Emu(11)),
            zOrder = 0,
            penType = PenType.PEN,
            color = 0,
            baseWidth = Pt(2f),
            body = strokeKey,
            lod = ArrayStrokeLod.of(strokeBody),
        )
        val imageA = image("i1", sharedMedia)
        val imageB = image("i2", sharedMedia)
        val shape: ShapeElement = ShapeEngineImpl().buildShape(
            type = ShapeType.LINE,
            startEMU = PointEMU(Emu(0), Emu(0)),
            endEMU = PointEMU(Emu(100_000), Emu(100_000)),
        )
        val empty = Document.createEmpty()
        val page = empty.pages.first() as PermanentPage
        val document = Document(
            id = empty.id,
            pages = listOf(
                PermanentPage(
                    id = page.id,
                    pageSettings = page.pageSettings,
                    overlays = listOf(stroke, imageA, imageB, shape),
                    flow = page.flow,
                )
            ),
            metadata = empty.metadata,
        )

        val keys = document.bodyKeys()

        assertThat(keys).hasSize(2)
        assertThat(keys.any { it === strokeKey }).isTrue()
        assertThat(keys.any { it === sharedMedia }).isTrue()
    }

    private fun image(id: String, key: MediaBodyKey) = ImageElement(
        id = ElementId(id),
        bounds = RectEMU(Emu(0), Emu(0), Emu(100), Emu(100)),
        zOrder = 1,
        body = key,
        mimeType = "image/png",
        lod = ImageLod.Undecodable,
    )
}
