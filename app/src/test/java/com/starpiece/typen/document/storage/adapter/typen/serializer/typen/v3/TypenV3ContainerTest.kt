package com.starpiece.typen.document.storage.adapter.typen.serializer.typen.v3

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Pt
import com.starpiece.typen.document.MediaFormat
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.domain.testing.createPermanentPage
import com.starpiece.typen.document.ImageLod
import com.starpiece.typen.document.MediaBody
import com.starpiece.typen.document.model.domain.body.MemoryBodyStore
import com.starpiece.typen.document.StrokeBody
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.CorruptedContainerException
import com.starpiece.typen.document.SerializationException
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.MediaBytes
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ShapeType
import com.starpiece.typen.document.OpenMode
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.TypenChecksum
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.TypenDocumentSerializer
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.TypenFormat
import com.starpiece.typen.document.TypenManifest
import com.starpiece.typen.document.storage.adapter.typen.session.SessionBodyStore
import com.starpiece.typen.document.storage.adapter.typen.testing.Typen27TestWriter
import com.starpiece.typen.document.storage.adapter.typen.testing.testTypenSerializer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import com.starpiece.typen.document.BodyKey
import com.starpiece.typen.document.model.domain.body.ArrayStrokeLod

/**
 * `.typen` 3.x 판 컨테이너 — 2.x → 현행 형식(4.1) 전환, 지연 읽기, 페이지를 옮긴 획의 본문 항목, writer 거부 규칙.
 *
 * 획 점 · 이미지 바이트의 오라클은 손으로 쓴 리터럴이다. 다시 연 3.x 판 문서의 비교는 새 세션의 `require` 결과로 한다 — 그 전에
 * `peek` 이 null 임을 먼저 단언해 메모리 원본으로 우회하는 통과를 막는다.
 */
class TypenV3ContainerTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val serializer = testTypenSerializer()

    /** 페이지 A 의 획 둘 · 페이지 B 의 획 하나(page-local 절대 EMU). */
    private val strokeA1 = listOf(StrokePoint(Emu(1_000), Emu(2_000), 0.5f, 100), StrokePoint(Emu(1_300), Emu(2_600), 0.625f, 108))
    private val strokeA2 = listOf(StrokePoint(Emu(5_000), Emu(5_000), 1.0f, 200), StrokePoint(Emu(4_000), Emu(6_000), 0.25f, 208))
    private val strokeB1 = listOf(StrokePoint(Emu(9_000), Emu(100), 0.75f, 300), StrokePoint(Emu(9_500), Emu(900), 0.5f, 308))
    private val photoBytes = byteArrayOf(0x50, 0x48, 0x4F, 0x54, 0x4F)
    private val iconBytes = byteArrayOf(0x49, 0x43, 0x4F, 0x4E)

    @Test
    fun v2Document_openedAndSaved_becomesV3WithTheSameContent() {
        val (v2Document, v2Bodies) = v2Fixture()
        val v2File = temp.newFile("v2.typen").apply { writeBytes(Typen27TestWriter.write(v2Document, v2Bodies)) }

        val opened2 = serializer.open(v2File, OpenMode.EDIT)
        assertThat(opened2.bodies).isInstanceOf(SessionBodyStore::class.java)
        val v3File = temp.newFile("v3.typen")
        FileOutputStream(v3File).use { serializer.serialize(opened2.document, opened2.bodies, it) }
        opened2.close()

        // 다시 저장은 현행 쓰기 버전(4.1 — 3.0 과 같은 컨테이너)으로 쓴다.
        assertThat(manifestOf(v3File).formatVersion.toString()).isEqualTo("4.1")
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
        val v3File = temp.newFile("v3.typen")
        FileOutputStream(v3File).use { serializer.serialize(v2Document, v2Bodies, it) }

        val names = ZipFile(v3File).use { zip -> zip.entries().toList().map { it.name to it.method } }
        val pageA = v2Document.pages[0].id
        val pageB = v2Document.pages[1].id
        assertThat(names.map { it.first }).containsAtLeast(
            TypenFormat.MIMETYPE_ENTRY_NAME,
            TypenV3Entries().pageStrokes(pageA),
            TypenV3Entries().pageLod(pageA),
            TypenV3Entries().pageStrokes(pageB),
            TypenV3Entries().pageLod(pageB),
            TypenFormat.DOCUMENT_ENTRY_NAME,
            TypenFormat.MANIFEST_ENTRY_NAME,
        )
        assertThat(names.first().first).isEqualTo(TypenFormat.MIMETYPE_ENTRY_NAME)
        assertThat(names.last().first).isEqualTo(TypenFormat.MANIFEST_ENTRY_NAME)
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
        val key = BodyKey.newMedia(MediaFormat.PNG)
        val store = MemoryBodyStore().apply { pin(key, MediaBody(MediaBytes(photoBytes))) }
        val lodBytes = byteArrayOf(0x52, 0x49, 0x46, 0x46)
        val image = ImageElement(
            id = ElementId("img"),
            bounds = RectEMU(Emu(0), Emu(0), Emu(200), Emu(300)),
            zOrder = 1,
            body = key,
            mimeType = "image/png",
            lod = ImageLod.Encoded(MediaBytes(lodBytes), widthPx = 2, heightPx = 3),
        )
        val document = documentOf(listOf(image))
        val file = temp.newFile("lod.typen")
        FileOutputStream(file).use { serializer.serialize(document, store, it) }

        ZipFile(file).use { zip -> assertThat(zip.getEntry(TypenV3Entries().imageLod(key.raw))).isNotNull() }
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
        val first = temp.newFile("first.typen")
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

        val second = temp.newFile("second.typen")
        FileOutputStream(second).use { serializer.serialize(moved, opened.bodies, it) }
        opened.close()

        val reopened = serializer.open(second, OpenMode.EDIT)
        val inB = reopened.document.pages[1].overlays.filterIsInstance<StrokeElement>().map { it.id.raw }
        assertThat(inB).containsExactly("b1", "a1").inOrder()
        val a1 = reopened.document.pages[1].overlays.filterIsInstance<StrokeElement>().first { it.id.raw == "a1" }
        assertThat(absolute(runBlocking { reopened.bodies.require(a1.body) }, a1)).isEqualTo(strokeA1)
        reopened.close()
    }

    /**
     * 같은 페이지 안에서 평행 이동한 획은 원본 레코드를 다시 쓰지 않는다 — 페이지 획 항목의 바이트가 이동 전과 같고, 다시 열면
     * 절대 점이 이동량만큼 옮겨져 있다(원본 점은 bounds 좌상단 기준 상대 좌표).
     */
    @Test
    fun strokeTranslatedWithinItsPage_keepsItsBodyRecordBytes_andReopensShifted() {
        val (v2Document, v2Bodies) = v2Fixture()
        val before = temp.newFile("before.typen")
        FileOutputStream(before).use { serializer.serialize(v2Document, v2Bodies, it) }
        val pageA = v2Document.pages[0] as PermanentPage
        val a1 = pageA.overlays.filterIsInstance<StrokeElement>().first { it.id.raw == "a1" }
        val moved = Document(
            id = v2Document.id,
            pages = listOf(page(pageA, pageA.overlays.map { if (it === a1) a1.translated(Emu(500L), Emu(-700L)) else it }), v2Document.pages[1]),
            metadata = v2Document.metadata,
        )
        val after = temp.newFile("after.typen")
        FileOutputStream(after).use { serializer.serialize(moved, v2Bodies, it) }

        val entry = TypenV3Entries().pageStrokes(pageA.id)
        assertThat(entryBytes(after, entry).contentEquals(entryBytes(before, entry))).isTrue()

        val reopened = serializer.open(after, OpenMode.EDIT)
        val reopenedA1 = reopened.document.pages[0].overlays.filterIsInstance<StrokeElement>().first { it.id.raw == "a1" }
        assertThat(reopened.bodies.peek(reopenedA1.body)).isNull()
        assertThat(absolute(runBlocking { reopened.bodies.require(reopenedA1.body) }, reopenedA1))
            .containsExactly(StrokePoint(Emu(1_500), Emu(1_300), 0.5f, 100), StrokePoint(Emu(1_800), Emu(1_900), 0.625f, 108)).inOrder()
        reopened.close()
    }

    @Test
    fun writer_rejectsTwoStrokesWithTheSameBodyKey() {
        val key = BodyKey.newStroke()
        val body = StrokeBody(listOf(StrokePoint(Emu(0), Emu(0), 0.5f, 0), StrokePoint(Emu(1), Emu(1), 0.5f, 8)))
        val store = MemoryBodyStore().apply { pin(key, body) }
        val one = stroke("s1", key, body, PenType.PEN)
        val two = stroke("s2", key, body, PenType.PEN)

        assertThrows(SerializationException::class.java) {
            serializer.serialize(documentOf(listOf(one, two)), store, java.io.ByteArrayOutputStream())
        }
    }

    /**
     * 구조 항목(`document.json`, DEFLATED)의 압축 스트림이 깨진 3.x 판 파일은 손상으로 거부한다 — 압축 해제 실패가 파일 읽기
     * 실패로 분류되지 않는다. 대조: 같은 파일의 깨지지 않은 사본은 열린다.
     */
    @Test
    fun brokenDeflateStreamInTheStructureEntry_isRejectedAsCorruption() {
        val (v2Document, v2Bodies) = v2Fixture()
        val intact = temp.newFile("intact.typen")
        FileOutputStream(intact).use { serializer.serialize(v2Document, v2Bodies, it) }
        serializer.open(intact, OpenMode.SINGLE_OPERATION).close()

        // 구조 항목 데이터의 첫 바이트 0xFF = 마지막 블록 · 예약된 블록 형식(11) — 압축 해제가 형식 오류로 실패한다
        val bytes = intact.readBytes()
        bytes[localDataOffset(bytes, TypenFormat.DOCUMENT_ENTRY_NAME)] = 0xFF.toByte()
        val broken = temp.newFile("broken.typen").apply { writeBytes(bytes) }

        assertThrows(CorruptedContainerException::class.java) { serializer.open(broken, OpenMode.SINGLE_OPERATION) }
    }

    /**
     * 구조의 두 획 element 가 같은 원본 키 이름을 가지면(앱은 획 키를 공유하지 않는다) 손상, 구조의 획이 페이지 LOD 레코드를
     * 찾지 못하면 손상이다. 대조: 같은 방식으로 다시 쓰되 구조를 바꾸지 않은 사본은 열린다.
     */
    @Test
    fun structureStrokeBodyNames_sharedOrWithoutLod_areRejectedAsCorruption() {
        val (v2Document, v2Bodies) = v2Fixture()
        val file = temp.newFile("base.typen")
        FileOutputStream(file).use { serializer.serialize(v2Document, v2Bodies, it) }
        val bodyName = Regex("\"body\":\"(stroke-[^\"]+)\"")

        val unchanged = rewriteStructure(file, "unchanged.typen") { it }
        serializer.open(unchanged, OpenMode.SINGLE_OPERATION).close()

        val shared = rewriteStructure(file, "shared.typen") { json ->
            val names = bodyName.findAll(json).map { it.groupValues[1] }.toList()
            assertThat(names).hasSize(3)
            json.replace("\"body\":\"${names[1]}\"", "\"body\":\"${names[0]}\"")
        }
        val sharedFailure = assertThrows(CorruptedContainerException::class.java) { serializer.open(shared, OpenMode.SINGLE_OPERATION) }
        assertThat(sharedFailure).hasMessageThat().contains("같은 원본 키")

        val withoutLod = rewriteStructure(file, "without-lod.typen") { json ->
            val first = bodyName.find(json)!!.groupValues[1]
            json.replace("\"body\":\"$first\"", "\"body\":\"stroke-not-in-any-lod\"")
        }
        val lodFailure = assertThrows(CorruptedContainerException::class.java) { serializer.open(withoutLod, OpenMode.SINGLE_OPERATION) }
        assertThat(lodFailure).hasMessageThat().contains("LOD 레코드가 없습니다")
    }

    /**
     * [source] 의 구조 항목(`document.json`)을 [transform] 으로 고쳐 쓴 사본 — 다른 항목은 바이트 · 압축 방식 그대로, manifest 의
     * 구조 항목 체크섬만 새 바이트로 맞춘다(체크섬 검증이 아니라 구조 해석의 갈래에 닿게).
     */
    private fun rewriteStructure(source: File, name: String, transform: (String) -> String): File {
        val json = TypenDocumentSerializer.createDefaultJson()
        val out = temp.newFile(name)
        ZipFile(source).use { zip ->
            val structure = transform(zip.getInputStream(zip.getEntry(TypenFormat.DOCUMENT_ENTRY_NAME)).use { it.readBytes() }.decodeToString())
                .toByteArray()
            ZipOutputStream(FileOutputStream(out)).use { zout ->
                for (entry in zip.entries()) {
                    val bytes = when (entry.name) {
                        TypenFormat.DOCUMENT_ENTRY_NAME -> structure
                        TypenFormat.MANIFEST_ENTRY_NAME -> {
                            val manifest = json.decodeFromString(TypenManifest.serializer(), zip.getInputStream(entry).use { it.readBytes() }.decodeToString())
                            val parts = manifest.parts.map {
                                if (it.name == TypenFormat.DOCUMENT_ENTRY_NAME) it.copy(checksum = TypenChecksum().of(structure)) else it
                            }
                            json.encodeToString(TypenManifest.serializer(), manifest.copy(parts = parts)).toByteArray()
                        }
                        else -> zip.getInputStream(entry).use { it.readBytes() }
                    }
                    val copy = ZipEntry(entry.name).apply {
                        method = entry.method
                        if (entry.method == ZipEntry.STORED) {
                            size = bytes.size.toLong()
                            compressedSize = bytes.size.toLong()
                            crc = CRC32().apply { update(bytes) }.value
                        }
                    }
                    zout.putNextEntry(copy)
                    zout.write(bytes)
                    zout.closeEntry()
                }
            }
        }
        return out
    }

    /** [name] 항목의 로컬 헤더 뒤 데이터 시작 위치 — 로컬 헤더 고정부 30 B · 이름 · extra 다음. */
    private fun localDataOffset(bytes: ByteArray, name: String): Int {
        val nameBytes = name.toByteArray(Charsets.UTF_8)
        fun u16(at: Int) = (bytes[at].toInt() and 0xFF) or ((bytes[at + 1].toInt() and 0xFF) shl 8)
        var i = 0
        while (i + 30 <= bytes.size) {
            val isLocalHeader = bytes[i] == 0x50.toByte() && bytes[i + 1] == 0x4B.toByte() &&
                bytes[i + 2] == 0x03.toByte() && bytes[i + 3] == 0x04.toByte()
            if (isLocalHeader) {
                val nameLength = u16(i + 26)
                val extraLength = u16(i + 28)
                if (nameLength == nameBytes.size && bytes.copyOfRange(i + 30, i + 30 + nameLength).contentEquals(nameBytes)) {
                    return i + 30 + nameLength + extraLength
                }
            }
            i++
        }
        error("로컬 헤더를 찾지 못했습니다: $name")
    }

    /** 2.x 픽스처 — 페이지 A: 획 둘 · 도형 하나 · 사진 하나, 페이지 B: 획 하나 · 같은 아이콘 두 번. */
    private fun v2Fixture(): Pair<Document, MemoryBodyStore> {
        val store = MemoryBodyStore()
        fun strokeOf(id: String, points: List<StrokePoint>, pen: PenType): StrokeElement {
            val bounds = boundsOf(points)
            val body = StrokeBody.fromAbsolute(points, StrokeElement.originOf(bounds))
            val key = BodyKey.newStroke()
            store.pin(key, body)
            return StrokeElement(ElementId(id), bounds, 2, pen, 0xFF000000.toInt(), Pt(3f), key, ArrayStrokeLod.of(body))
        }
        val photo = BodyKey.newMedia(MediaFormat.JPEG).also { store.pin(it, MediaBody(MediaBytes(photoBytes))) }
        val icon = BodyKey.newMedia(MediaFormat.PNG).also { store.pin(it, MediaBody(MediaBytes(iconBytes))) }
        val line = ShapeType.LINE.createGeometry(PointEMU(Emu(0), Emu(0)), PointEMU(Emu(10_000), Emu(10_000)))
        val shape = ShapeElement(ElementId.generate(), line.calculateBounds(), zOrder = 1, shapeType = ShapeType.LINE, geometry = line)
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

    private fun imageOf(id: String, key: com.starpiece.typen.document.MediaBodyKey, mime: String) =
        ImageElement(ElementId(id), RectEMU(Emu(0), Emu(0), Emu(1_000), Emu(1_000)), 1, key, mime, ImageLod.Undecodable)

    private fun stroke(id: String, key: com.starpiece.typen.document.StrokeBodyKey, body: StrokeBody, pen: PenType) =
        StrokeElement(ElementId(id), RectEMU(Emu(0), Emu(0), Emu(2), Emu(2)), 2, pen, 0, Pt(2f), key, ArrayStrokeLod.of(body))

    private fun boundsOf(points: List<StrokePoint>) =
        RectEMU(Emu(points.minOf { it.x.value }), Emu(points.minOf { it.y.value }), Emu(points.maxOf { it.x.value } + 1), Emu(points.maxOf { it.y.value } + 1))

    private fun documentOf(overlays: List<PageElement>) =
        Document(id = DocumentId.generate(), pages = listOf(page(createPermanentPage("x"), overlays)))

    private fun page(base: PermanentPage, overlays: List<PageElement>) =
        PermanentPage(id = base.id, pageSettings = base.pageSettings, overlays = overlays, flow = base.flow)

    private fun absolute(body: StrokeBody, stroke: StrokeElement): List<StrokePoint> {
        val source = body.pointSource(stroke.origin)
        return body.points.mapIndexed { i, p -> p.copy(x = source.xEmu(i), y = source.yEmu(i)) }
    }

    private fun entryBytes(file: File, name: String): ByteArray = ZipFile(file).use { zip ->
        zip.getInputStream(zip.getEntry(name)).use { it.readBytes() }
    }

    private fun manifestOf(file: File): TypenManifest = ZipFile(file).use { zip ->
        val bytes = zip.getInputStream(zip.getEntry(TypenFormat.MANIFEST_ENTRY_NAME)).use { it.readBytes() }
        TypenDocumentSerializer.createDefaultJson().decodeFromString(TypenManifest.serializer(), bytes.decodeToString())
    }
}
