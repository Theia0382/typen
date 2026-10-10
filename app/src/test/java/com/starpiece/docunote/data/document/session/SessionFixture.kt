package com.starpiece.docunote.data.document.session

import com.starpiece.docunote.createPermanentPage
import com.starpiece.docunote.data.serializer.dnote.DnoteChecksum
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.data.serializer.dnote.DnoteFormat
import com.starpiece.docunote.data.serializer.dnote.DnoteManifest
import com.starpiece.docunote.data.serializer.dnote.DnotePartEntry
import com.starpiece.docunote.data.serializer.dnote.v3.DnoteV3Entries
import com.starpiece.docunote.data.serializer.dnote.v3.RecordEntryCodec
import com.starpiece.docunote.data.serializer.dnote.v3.StrokeBodyCodec
import com.starpiece.docunote.domain.document.body.BodyKeys
import com.starpiece.docunote.domain.document.body.ImageLod
import com.starpiece.docunote.domain.document.body.LodFactory
import com.starpiece.docunote.domain.document.body.MediaBodyKey
import com.starpiece.docunote.domain.document.body.StrokeBody
import com.starpiece.docunote.domain.document.body.StrokeBodyKey
import com.starpiece.docunote.domain.document.body.bodyKeys
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.document.version.DnoteFormatVersion
import java.io.File
import java.io.FileOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * 세션 · 세션 본문 저장소 테스트의 최소 3.0 컨테이너 — 페이지 둘(각 획 하나), 이미지 하나.
 *
 * 컨테이너는 문서 구조(`document.json`) 없이 세션이 읽는 항목만 담는다 — `mimetype` · 페이지 획 본문 항목 · media 항목 ·
 * manifest(체크섬). 바이트는 레코드 부호([StrokeBodyCodec])와 손으로 정한 리터럴로 만든다.
 */
internal class SessionFixture(
    val document: Document,
    val strokeA: StrokeBodyKey,
    val strokeB: StrokeBodyKey,
    val media: MediaBodyKey,
    val bodyA: StrokeBody,
    val bodyB: StrokeBody,
) {
    val pageA: PermanentPage get() = document.pages[0] as PermanentPage
    val pageB: PermanentPage get() = document.pages[1] as PermanentPage

    /** [document] 의 컨테이너를 [file] 에 쓴다 — 이미지 바이트 [mediaBytes], 페이지 A 본문 항목은 [corruptPageA] 면 1 B 손상. */
    fun write(file: File, mediaBytes: ByteArray, corruptPageA: Boolean = false): File {
        val entries = LinkedHashMap<String, ByteArray>()
        entries[DnoteV3Entries.pageStrokes(pageA.id)] = strokeEntry(strokeA.raw, bodyA)
        entries[DnoteV3Entries.pageStrokes(pageB.id)] = strokeEntry(strokeB.raw, bodyB)
        entries[media.raw] = mediaBytes
        val parts = entries.map { (name, bytes) ->
            DnotePartEntry(name = name, type = "application/octet-stream", required = false, checksum = DnoteChecksum.of(bytes))
        }
        if (corruptPageA) {
            val bytes = entries.getValue(DnoteV3Entries.pageStrokes(pageA.id))
            bytes[bytes.size - 1] = (bytes[bytes.size - 1].toInt() xor 0x01).toByte()
        }
        ZipOutputStream(FileOutputStream(file)).use { zip ->
            stored(zip, DnoteFormat.MIMETYPE_ENTRY_NAME, DnoteFormat.MIME_TYPE.toByteArray())
            for ((name, bytes) in entries) stored(zip, name, bytes)
            val manifest = DnoteManifest(formatVersion = DnoteFormatVersion(3, 0), parts = parts)
            stored(zip, DnoteFormat.MANIFEST_ENTRY_NAME, json.encodeToString(DnoteManifest.serializer(), manifest).toByteArray())
        }
        return file
    }

    /** [file] 의 세션 저장소 — 문서의 키를 컨테이너 출처로 등록한다. */
    fun open(file: File, retainLoaded: Boolean): SessionBodyStore {
        val zip = ZipFile(file)
        val checksums = HashMap<String, String>()
        val manifest = zip.getInputStream(zip.getEntry(DnoteFormat.MANIFEST_ENTRY_NAME)).use {
            json.decodeFromString(DnoteManifest.serializer(), it.readBytes().decodeToString())
        }
        manifest.parts.forEach { checksums[it.name] = it.checksum }
        val session = ContainerSession(file, zip, ContainerIndex.of(document, checksums))
        return SessionBodyStore.forContainer(session, document.bodyKeys(), retainLoaded)
    }

    companion object {

        private val json = DnoteDocumentSerializer.createDefaultJson()

        fun create(): SessionFixture {
            val keys = BodyKeys.interner()
            val strokeA = keys.stroke("stroke-a")
            val strokeB = keys.stroke("stroke-b")
            val media = keys.media("media/img-one.png")
            val bodyA = StrokeBody(listOf(StrokePoint(0, 0, 0.5f, 10), StrokePoint(30, 40, 0.75f, 18)))
            val bodyB = StrokeBody(listOf(StrokePoint(5, 5, 0.25f, 20), StrokePoint(-7, 9, 1.0f, 28)))
            val pageA = withOverlays(createPermanentPage("a"), listOf(stroke("sa", strokeA, bodyA), image("ia", media)))
            val pageB = withOverlays(createPermanentPage("b"), listOf(stroke("sb", strokeB, bodyB)))
            val document = Document(id = DocumentId.generate(), pages = listOf(pageA, pageB))
            return SessionFixture(document, strokeA, strokeB, media, bodyA, bodyB)
        }

        fun strokeEntry(keyRaw: String, body: StrokeBody): ByteArray =
            RecordEntryCodec.encode(
                StrokeBodyCodec.MAGIC,
                listOf(RecordEntryCodec.Record(keyRaw, StrokeBodyCodec.encodePayload(body))),
            )

        private fun stroke(id: String, key: StrokeBodyKey, body: StrokeBody) = StrokeElement(
            id = ElementId(id),
            bounds = RectEMU(0, 0, 100, 100),
            zOrder = 0,
            penType = PenType.PEN,
            color = 0,
            baseWidth = 2f,
            body = key,
            lod = LodFactory.strokeLod(body),
        )

        private fun image(id: String, key: MediaBodyKey) = ImageElement(
            id = ElementId(id),
            bounds = RectEMU(0, 0, 100, 100),
            zOrder = 1,
            body = key,
            mimeType = "image/png",
            lod = ImageLod.Undecodable,
        )

        private fun withOverlays(page: PermanentPage, overlays: List<com.starpiece.docunote.domain.document.model.PageElement>) =
            PermanentPage(id = page.id, pageSettings = page.pageSettings, overlays = overlays, flow = page.flow)

        private fun stored(zip: ZipOutputStream, name: String, bytes: ByteArray) {
            zip.putNextEntry(
                ZipEntry(name).apply {
                    method = ZipEntry.STORED
                    size = bytes.size.toLong()
                    compressedSize = bytes.size.toLong()
                    crc = CRC32().apply { update(bytes) }.value
                }
            )
            zip.write(bytes)
            zip.closeEntry()
        }
    }
}
