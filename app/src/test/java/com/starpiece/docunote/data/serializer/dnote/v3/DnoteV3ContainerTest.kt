package com.starpiece.docunote.data.serializer.dnote.v3

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.TestImageLodEncoder
import com.starpiece.docunote.createPermanentPage
import com.starpiece.docunote.data.document.session.SessionBodyStore
import com.starpiece.docunote.data.serializer.OpenMode
import com.starpiece.docunote.data.serializer.dnote.Dnote27TestWriter
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.data.serializer.dnote.DnoteFormat
import com.starpiece.docunote.data.serializer.dnote.DnoteManifest
import com.starpiece.docunote.domain.document.body.BodyKeys
import com.starpiece.docunote.domain.document.body.ImageLod
import com.starpiece.docunote.domain.document.body.LodFactory
import com.starpiece.docunote.domain.document.body.MediaBody
import com.starpiece.docunote.domain.document.body.MemoryBodyStore
import com.starpiece.docunote.domain.document.body.StrokeBody
import com.starpiece.docunote.domain.document.body.StrokePoints
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.exception.SerializationException
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.image.model.MediaBytes
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.ShapeEngineImpl
import com.starpiece.docunote.domain.shape.model.ShapeType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/**
 * `.dnote` 3.0 컨테이너 — 2.x → 3.0 전환, 지연 읽기, 페이지를 옮긴 획의 본문 항목, writer 거부 규칙.
 *
 * 획 점 · 이미지 바이트의 오라클은 손으로 쓴 리터럴이다. 다시 연 3.0 문서의 비교는 새 세션의 `require` 결과로 한다 — 그 전에
 * `peek` 이 null 임을 먼저 단언해 메모리 원본으로 우회하는 통과를 막는다.
 */
class DnoteV3ContainerTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val serializer = DnoteDocumentSerializer(TestImageLodEncoder)

    /** 페이지 A 의 획 둘 · 페이지 B 의 획 하나(page-local 절대 EMU). */
    private val strokeA1 = listOf(StrokePoint(1_000, 2_000, 0.5f, 100), StrokePoint(1_300, 2_600, 0.625f, 108))
    private val strokeA2 = listOf(StrokePoint(5_000, 5_000, 1.0f, 200), StrokePoint(4_000, 6_000, 0.25f, 208))
    private val strokeB1 = listOf(StrokePoint(9_000, 100, 0.75f, 300), StrokePoint(9_500, 900, 0.5f, 308))
    private val photoBytes = byteArrayOf(0x50, 0x48, 0x4F, 0x54, 0x4F)
    private val iconBytes = byteArrayOf(0x49, 0x43, 0x4F, 0x4E)

    @Test
    fun v2Document_openedAndSaved_becomesV3WithTheSameContent() {
        val (v2Document, v2Bodies) = v2Fixture()
        val v2File = temp.newFile("v2.dnote").apply { writeBytes(Dnote27TestWriter.write(v2Document, v2Bodies)) }

        val opened2 = serializer.open(v2File, OpenMode.EDIT)
        assertThat(opened2.bodies).isInstanceOf(SessionBodyStore::class.java)
        val v3File = temp.newFile("v3.dnote")
        FileOutputStream(v3File).use { serializer.serialize(opened2.document, opened2.bodies, it) }
        opened2.close()

        assertThat(manifestOf(v3File).formatVersion.toString()).isEqualTo("3.0")
        val opened3 = serializer.open(v3File, OpenMode.EDIT)
        val document = opened3.document
        val strokes = document.pages.flatMap { it.overlays }.filterIsInstance<StrokeElement>()
        val images = document.pages.flatMap { it.overlays }.filterIsInstance<ImageElement>()

        // 열기는 원본을 올리지 않는다
        strokes.forEach { assertThat(opened3.bodies.peek(it.body)).isNull() }
        images.forEach { assertThat(opened3.bodies.peek(it.body)).isNull() }

        // 텍스트 · 도형 · 머리
        assertThat((document.pages[0] as PermanentPage).flow.paragraphs.first().runs.first().text).isEqualTo("page a")
        assertThat((document.pages[1] as PermanentPage).flow.paragraphs.first().runs.first().text).isEqualTo("page b")
        val shape = document.pages[0].overlays.filterIsInstance<ShapeElement>().single()
        assertThat(shape.shapeType).isEqualTo(ShapeType.LINE)
        assertThat(strokes.map { it.id.raw }).containsExactly("a1", "a2", "b1").inOrder()
        assertThat(strokes.map { it.penType }).containsExactly(PenType.PEN, PenType.PRESSURE_PEN, PenType.HIGHLIGHTER).inOrder()
        assertThat(images.map { it.id.raw }).containsExactly("photo", "icon1", "icon2").inOrder()

        // 원본 — 새 세션의 require
        val points = strokes.map { stroke -> absolute(runBlocking { opened3.bodies.require(stroke.body) }, stroke) }
        assertThat(points).containsExactly(strokeA1, strokeA2, strokeB1).inOrder()
        val bytes = images.map { runBlocking { opened3.bodies.require(it.body) }.bytes }
        assertThat(bytes[0].contentEquals(MediaBytes(photoBytes))).isTrue()
        assertThat(bytes[1].contentEquals(MediaBytes(iconBytes))).isTrue()
        // 같은 이미지의 두 배치는 원본 키 하나
        assertThat(images[1].body).isSameInstanceAs(images[2].body)
        opened3.close()
    }

    @Test
    fun v3Container_hasPageEntries_andOpenReadsNoBodyEntry() {
        val (v2Document, v2Bodies) = v2Fixture()
        val v3File = temp.newFile("v3.dnote")
        FileOutputStream(v3File).use { serializer.serialize(v2Document, v2Bodies, it) }

        val names = ZipFile(v3File).use { zip -> zip.entries().toList().map { it.name to it.method } }
        val pageA = v2Document.pages[0].id
        val pageB = v2Document.pages[1].id
        assertThat(names.map { it.first }).containsAtLeast(
            DnoteFormat.MIMETYPE_ENTRY_NAME,
            DnoteV3Entries.pageStrokes(pageA),
            DnoteV3Entries.pageLod(pageA),
            DnoteV3Entries.pageStrokes(pageB),
            DnoteV3Entries.pageLod(pageB),
            DnoteFormat.DOCUMENT_ENTRY_NAME,
            DnoteFormat.MANIFEST_ENTRY_NAME,
        )
        assertThat(names.first().first).isEqualTo(DnoteFormat.MIMETYPE_ENTRY_NAME)
        assertThat(names.last().first).isEqualTo(DnoteFormat.MANIFEST_ENTRY_NAME)
        assertThat(names.filter { it.first.startsWith("pages/") || it.first.startsWith("media/") }.map { it.second }.distinct())
            .containsExactly(ZipEntry.STORED)

        val opened = serializer.open(v3File, OpenMode.EDIT)
        val reads = (opened.bodies as SessionBodyStore).containerForTest!!.entryReads
        assertThat(reads.get()).isEqualTo(0)
        val firstStroke = opened.document.pages[0].overlays.filterIsInstance<StrokeElement>().first()
        runBlocking { opened.bodies.require(firstStroke.body) }
        assertThat(reads.get()).isEqualTo(1)
        opened.close()
    }

    @Test
    fun imageLod_encoded_roundTripsThroughItsEntry() {
        val key = BodyKeys.newMedia("image/png")
        val store = MemoryBodyStore().apply { pin(key, MediaBody(MediaBytes(photoBytes))) }
        val lodBytes = byteArrayOf(0x52, 0x49, 0x46, 0x46)
        val image = ImageElement(
            id = ElementId("img"),
            bounds = RectEMU(0, 0, 200, 300),
            zOrder = 1,
            body = key,
            mimeType = "image/png",
            lod = ImageLod.Encoded(MediaBytes(lodBytes), widthPx = 2, heightPx = 3),
        )
        val document = documentOf(listOf(image))
        val file = temp.newFile("lod.dnote")
        FileOutputStream(file).use { serializer.serialize(document, store, it) }

        ZipFile(file).use { zip -> assertThat(zip.getEntry(DnoteV3Entries.imageLod(key.raw))).isNotNull() }
        val reopened = serializer.open(file, OpenMode.SINGLE_OPERATION)
        val lod = reopened.document.pages[0].overlays.filterIsInstance<ImageElement>().single().lod as ImageLod.Encoded
        assertThat(lod.widthPx).isEqualTo(2)
        assertThat(lod.heightPx).isEqualTo(3)
        assertThat(lod.bytes.contentEquals(MediaBytes(lodBytes))).isTrue()
        reopened.close()
    }

    @Test
    fun strokeMovedToAnotherPage_isWrittenIntoItsNewPageEntry_fromTheOldEntryBytes() {
        val (v2Document, v2Bodies) = v2Fixture()
        val first = temp.newFile("first.dnote")
        FileOutputStream(first).use { serializer.serialize(v2Document, v2Bodies, it) }
        val opened = serializer.open(first, OpenMode.SINGLE_OPERATION)
        val pageA = opened.document.pages[0] as PermanentPage
        val pageB = opened.document.pages[1] as PermanentPage
        val moving = pageA.overlays.filterIsInstance<StrokeElement>().first { it.id.raw == "a1" }
        val moved = Document(
            id = opened.document.id,
            pages = listOf(
                page(pageA, pageA.overlays.filterNot { it === moving }),
                page(pageB, pageB.overlays + moving),
            ),
            metadata = opened.document.metadata,
        )
        assertThat(opened.bodies.peek(moving.body)).isNull()

        val second = temp.newFile("second.dnote")
        FileOutputStream(second).use { serializer.serialize(moved, opened.bodies, it) }
        opened.close()

        val reopened = serializer.open(second, OpenMode.EDIT)
        val inB = reopened.document.pages[1].overlays.filterIsInstance<StrokeElement>().map { it.id.raw }
        assertThat(inB).containsExactly("b1", "a1").inOrder()
        val a1 = reopened.document.pages[1].overlays.filterIsInstance<StrokeElement>().first { it.id.raw == "a1" }
        assertThat(absolute(runBlocking { reopened.bodies.require(a1.body) }, a1)).isEqualTo(strokeA1)
        reopened.close()
    }

    @Test
    fun writer_rejectsTwoStrokesWithTheSameBodyKey() {
        val key = BodyKeys.newStroke()
        val body = StrokeBody(listOf(StrokePoint(0, 0, 0.5f, 0), StrokePoint(1, 1, 0.5f, 8)))
        val store = MemoryBodyStore().apply { pin(key, body) }
        val one = stroke("s1", key, body, PenType.PEN)
        val two = stroke("s2", key, body, PenType.PEN)

        assertThrows(SerializationException::class.java) {
            serializer.serialize(documentOf(listOf(one, two)), store, java.io.ByteArrayOutputStream())
        }
    }

    /** 2.x 픽스처 — 페이지 A: 획 둘 · 도형 하나 · 사진 하나, 페이지 B: 획 하나 · 같은 아이콘 두 번. */
    private fun v2Fixture(): Pair<Document, MemoryBodyStore> {
        val store = MemoryBodyStore()
        fun strokeOf(id: String, points: List<StrokePoint>, pen: PenType): StrokeElement {
            val bounds = boundsOf(points)
            val body = StrokeBody.fromAbsolute(points, StrokeElement.originOf(bounds))
            val key = BodyKeys.newStroke()
            store.pin(key, body)
            return StrokeElement(ElementId(id), bounds, 2, pen, 0xFF000000.toInt(), 3f, key, LodFactory.strokeLod(body))
        }
        val photo = BodyKeys.newMedia("image/jpeg").also { store.pin(it, MediaBody(MediaBytes(photoBytes))) }
        val icon = BodyKeys.newMedia("image/png").also { store.pin(it, MediaBody(MediaBytes(iconBytes))) }
        val shape = ShapeEngineImpl().buildShape(type = ShapeType.LINE, startEMU = PointEMU(0, 0), endEMU = PointEMU(10_000, 10_000))
        val pageA = page(
            createPermanentPage("page a"),
            listOf(strokeOf("a1", strokeA1, PenType.PEN), strokeOf("a2", strokeA2, PenType.PRESSURE_PEN), shape, imageOf("photo", photo, "image/jpeg")),
        )
        val pageB = page(
            createPermanentPage("page b"),
            listOf(strokeOf("b1", strokeB1, PenType.HIGHLIGHTER), imageOf("icon1", icon, "image/png"), imageOf("icon2", icon, "image/png")),
        )
        return Document(id = DocumentId.generate(), pages = listOf(pageA, pageB)) to store
    }

    private fun imageOf(id: String, key: com.starpiece.docunote.domain.document.body.MediaBodyKey, mime: String) =
        ImageElement(ElementId(id), RectEMU(0, 0, 1_000, 1_000), 1, key, mime, ImageLod.Undecodable)

    private fun stroke(id: String, key: com.starpiece.docunote.domain.document.body.StrokeBodyKey, body: StrokeBody, pen: PenType) =
        StrokeElement(ElementId(id), RectEMU(0, 0, 2, 2), 2, pen, 0, 2f, key, LodFactory.strokeLod(body))

    private fun boundsOf(points: List<StrokePoint>) =
        RectEMU(points.minOf { it.x }, points.minOf { it.y }, points.maxOf { it.x } + 1, points.maxOf { it.y } + 1)

    private fun documentOf(overlays: List<PageElement>) =
        Document(id = DocumentId.generate(), pages = listOf(page(createPermanentPage("x"), overlays)))

    private fun page(base: PermanentPage, overlays: List<PageElement>) =
        PermanentPage(id = base.id, pageSettings = base.pageSettings, overlays = overlays, flow = base.flow)

    private fun absolute(body: StrokeBody, stroke: StrokeElement): List<StrokePoint> {
        val source = StrokePoints.of(body, stroke.origin)
        return body.points.mapIndexed { i, p -> p.copy(x = source.xEmu(i), y = source.yEmu(i)) }
    }

    private fun manifestOf(file: File): DnoteManifest = ZipFile(file).use { zip ->
        val bytes = zip.getInputStream(zip.getEntry(DnoteFormat.MANIFEST_ENTRY_NAME)).use { it.readBytes() }
        DnoteDocumentSerializer.createDefaultJson().decodeFromString(DnoteManifest.serializer(), bytes.decodeToString())
    }
}
