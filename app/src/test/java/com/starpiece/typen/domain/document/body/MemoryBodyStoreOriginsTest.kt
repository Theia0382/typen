package com.starpiece.typen.domain.document.body

import com.starpiece.typen.core.document.format.MediaFormat
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.ElementId
import com.starpiece.typen.core.document.model.ImageElement
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.ShapeElement
import com.starpiece.typen.core.document.model.StrokeElement
import com.starpiece.typen.core.document.stroke.PenType
import com.starpiece.typen.core.document.stroke.StrokePoint
import com.starpiece.typen.core.document.image.MediaBytes
import com.starpiece.typen.core.document.geometry.PointEMU
import com.starpiece.typen.core.document.geometry.RectEMU
import com.starpiece.typen.domain.shape.ShapeEngineImpl
import com.starpiece.typen.core.document.shape.ShapeType
import com.starpiece.typen.core.document.body.BodyKeys
import com.starpiece.typen.core.document.body.BodyOrigin
import com.starpiece.typen.core.document.body.BodyUnavailableException
import com.starpiece.typen.core.document.body.ImageLod
import com.starpiece.typen.core.document.body.LodFactory
import com.starpiece.typen.core.document.body.MediaBody
import com.starpiece.typen.core.document.body.MediaBodyKey
import com.starpiece.typen.core.document.body.MemoryBodyStore
import com.starpiece.typen.core.document.body.StrokeBody
import com.starpiece.typen.core.document.body.bodyKeys
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * 메모리 저장소의 쓰는 쪽 · 상주 포트 계약과 문서 값의 원본 키 집합.
 *
 * 메모리 저장소에는 컨테이너가 없다 — 원본은 언제나 메모리라 출처는 언제나 메모리, 적재는 있는지 확인만, 끌어올림 ·
 * 재결선은 할 일이 없고, 보유를 나눠도 같은 저장소다.
 */
class MemoryBodyStoreOriginsTest {

    private val strokeBody = StrokeBody(listOf(StrokePoint(0, 0, 0.5f, 0), StrokePoint(10, 10, 0.5f, 8)))
    private val mediaBody = MediaBody(MediaBytes(byteArrayOf(1, 2, 3, 4)))

    @Test
    fun originOf_isInMemoryWithThePinnedBody() {
        val store = MemoryBodyStore()
        val strokeKey = BodyKeys.newStroke()
        val mediaKey = BodyKeys.newMedia(MediaFormat.PNG)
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

        assertThrows(BodyUnavailableException::class.java) { store.originOf(BodyKeys.newStroke()) }
        assertThrows(BodyUnavailableException::class.java) { store.originOf(BodyKeys.newMedia(MediaFormat.PNG)) }
    }

    @Test
    fun load_passesForPinnedKeys_andThrowsForAMissingOne() {
        val store = MemoryBodyStore()
        val pinned = BodyKeys.newStroke()
        store.pin(pinned, strokeBody)
        val missing = BodyKeys.newMedia(MediaFormat.JPEG)

        runBlocking { store.load(listOf(pinned)) }
        val thrown = assertThrows(BodyUnavailableException::class.java) {
            runBlocking { store.load(listOf(pinned, missing)) }
        }
        assertThat(thrown.keyRaw).isEqualTo(missing.raw)
    }

    @Test
    fun share_isTheSameStore_andCloseKeepsBodies() {
        val store = MemoryBodyStore()
        val key = BodyKeys.newStroke()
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
        val key = BodyKeys.newStroke()
        store.pin(key, strokeBody)

        runBlocking { store.pinRetainedOutside(emptySet()) }
        store.rebindTo("/nonexistent/path.typen", Document.createEmpty())

        assertThat(store.peek(key)).isSameInstanceAs(strokeBody)
    }

    @Test
    fun bodyKeys_collectsStrokeAndImageKeysOncePerInstance_andSkipsShapes() {
        val strokeKey = BodyKeys.newStroke()
        val sharedMedia = BodyKeys.newMedia(MediaFormat.PNG)
        val stroke = StrokeElement(
            id = ElementId("s1"),
            bounds = RectEMU(0, 0, 11, 11),
            zOrder = 0,
            penType = PenType.PEN,
            color = 0,
            baseWidth = 2f,
            body = strokeKey,
            lod = LodFactory.strokeLod(strokeBody),
        )
        val imageA = image("i1", sharedMedia)
        val imageB = image("i2", sharedMedia)
        val shape: ShapeElement = ShapeEngineImpl().buildShape(
            type = ShapeType.LINE,
            startEMU = PointEMU(0, 0),
            endEMU = PointEMU(100_000, 100_000),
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
        bounds = RectEMU(0, 0, 100, 100),
        zOrder = 1,
        body = key,
        mimeType = "image/png",
        lod = ImageLod.Undecodable,
    )
}
