package com.starpiece.docunote.application.residency

import com.starpiece.docunote.domain.document.format.MediaFormat
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.TestImageLodEncoder
import com.starpiece.docunote.createPermanentPage
import com.starpiece.docunote.data.document.session.SessionBodyStore
import com.starpiece.docunote.data.serializer.OpenMode
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.data.serializer.dnote.v3.DnoteV3Entries
import com.starpiece.docunote.domain.document.body.BodyKeys
import com.starpiece.docunote.domain.document.body.BodyUnavailableException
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
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.image.model.MediaBytes
import com.starpiece.docunote.domain.layout.model.RectEMU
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

/**
 * 편집 화면 진입의 원본 검증: 3.x 판 문서를 열면 설치 전에 모든 원본 항목을 읽어 검증하되 메모리에 남기지 않고, 본문 항목
 * 하나라도 손상이면 열기가 실패하며 연 문서가 닫힌다(열린 컨테이너 핸들을 남기지 않는다).
 */
class EditorBodyVerificationTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val serializer = DnoteDocumentSerializer(TestImageLodEncoder)
    private val pointsA = listOf(StrokePoint(1_000, 2_000, 0.5f, 100), StrokePoint(1_300, 2_600, 0.625f, 108))
    private val pointsB = listOf(StrokePoint(9_000, 100, 0.75f, 300), StrokePoint(9_500, 900, 0.5f, 308))
    private val photoBytes = byteArrayOf(0x50, 0x48, 0x4F, 0x54, 0x4F)

    @Test
    fun verified_v3Document_readsEveryEntry_keepsNoBodyInMemory() = runBlocking<Unit> {
        val (document, file) = writeFixture()
        val opened = serializer.open(file, OpenMode.EDIT)
        val reads = (opened.bodies as SessionBodyStore).containerForTest!!.entryReads

        val verified = EditorBodyVerification.verified(opened)

        assertThat(verified).isSameInstanceAs(opened)
        // 페이지 획 본문 항목 둘 + 사진 항목 하나를 읽었다.
        assertThat(reads.get()).isEqualTo(3)
        val strokes = strokesOf(verified.document)
        strokes.forEach { assertThat(verified.bodies.peek(it.body)).isNull() }
        val image = verified.document.pages.flatMap { it.overlays }.filterIsInstance<ImageElement>().single()
        assertThat(verified.bodies.peek(image.body)).isNull()
        // 원본은 컨테이너에서 그대로 읽을 수 있다.
        assertThat(strokes.map { absolute(verified.bodies.require(it.body), it) }).containsExactly(pointsA, pointsB).inOrder()
        assertThat(verified.bodies.require(image.body).bytes.contentEquals(MediaBytes(photoBytes))).isTrue()
        assertThat(document.pages).hasSize(2)
        verified.close()
    }

    @Test
    fun verified_corruptBodyEntry_failsAndClosesTheOpenedDocument() = runBlocking<Unit> {
        val (document, file) = writeFixture()
        val corrupt = corruptEntry(file, DnoteV3Entries.pageStrokes(document.pages[1].id))
        val opened = serializer.open(corrupt, OpenMode.EDIT)
        val store = opened.bodies as SessionBodyStore
        assertThat(store.containerForTest).isNotNull()

        assertThrows(BodyUnavailableException::class.java) { runBlocking { EditorBodyVerification.verified(opened) } }

        assertThat(store.containerForTest).isNull()
        // 손상 항목의 획은 메모리에 없다 — 닫힌 저장소는 컨테이너를 읽지 않는다
        val corrupted = strokesOf(opened.document).last()
        assertThat(opened.bodies.peek(corrupted.body)).isNull()
        assertThrows(BodyUnavailableException::class.java) { runBlocking { opened.bodies.require(corrupted.body) } }
    }

    private fun writeFixture(): Pair<Document, File> {
        val bodies = MemoryBodyStore()
        val photo = BodyKeys.newMedia(MediaFormat.JPEG).also { bodies.pin(it, MediaBody(MediaBytes(photoBytes))) }
        fun strokeOf(id: String, points: List<StrokePoint>): StrokeElement {
            val bounds = RectEMU(points.minOf { it.x }, points.minOf { it.y }, points.maxOf { it.x } + 1, points.maxOf { it.y } + 1)
            val body = StrokeBody.fromAbsolute(points, StrokeElement.originOf(bounds))
            val key = BodyKeys.newStroke()
            bodies.pin(key, body)
            return StrokeElement(ElementId(id), bounds, 2, PenType.PEN, 0, 3f, key, LodFactory.strokeLod(body))
        }
        val pageA = page(
            createPermanentPage("a"),
            listOf(strokeOf("a", pointsA), ImageElement(ElementId("photo"), RectEMU(0, 0, 1_000, 1_000), 1, photo, "image/jpeg", ImageLod.Undecodable)),
        )
        val pageB = page(createPermanentPage("b"), listOf(strokeOf("b", pointsB)))
        val document = Document(id = DocumentId.generate(), pages = listOf(pageA, pageB))
        val file = temp.newFile("doc.dnote")
        FileOutputStream(file).use { serializer.serialize(document, bodies, it) }
        return document to file
    }

    /** [file] 의 [entryName] 항목 마지막 바이트를 뒤집은 사본 — ZIP CRC 는 맞추고 manifest 체크섬(SHA-256)만 어긋난다. */
    private fun corruptEntry(file: File, entryName: String): File {
        val out = temp.newFile("corrupt.dnote")
        ZipFile(file).use { zip ->
            ZipOutputStream(FileOutputStream(out)).use { zout ->
                for (entry in zip.entries()) {
                    val bytes = zip.getInputStream(entry).use { it.readBytes() }
                    if (entry.name == entryName) bytes[bytes.size - 1] = (bytes[bytes.size - 1].toInt() xor 0x01).toByte()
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

    private fun page(base: PermanentPage, overlays: List<PageElement>) =
        PermanentPage(id = base.id, pageSettings = base.pageSettings, overlays = overlays, flow = base.flow)

    private fun strokesOf(document: Document) = document.pages.flatMap { it.overlays }.filterIsInstance<StrokeElement>()

    private fun absolute(body: StrokeBody, stroke: StrokeElement): List<StrokePoint> {
        val source = StrokePoints.of(body, stroke.origin)
        return body.points.mapIndexed { i, p -> p.copy(x = source.xEmu(i), y = source.yEmu(i)) }
    }
}
