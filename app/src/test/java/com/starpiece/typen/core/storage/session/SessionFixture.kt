package com.starpiece.typen.core.storage.session

import com.starpiece.typen.core.document.body.ImageLod
import com.starpiece.typen.core.document.body.MediaBodyKey
import com.starpiece.typen.core.document.body.StrokeBody
import com.starpiece.typen.core.document.body.StrokeBodyKey
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.ElementId
import com.starpiece.typen.core.document.model.ImageElement
import com.starpiece.typen.core.document.model.PageElement
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.PageSettings
import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.document.model.ParagraphFormat
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.RunId
import com.starpiece.typen.core.document.model.StrokeElement
import com.starpiece.typen.core.document.model.TextFlow
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.core.document.stroke.PenType
import com.starpiece.typen.core.document.stroke.StrokePoint
import com.starpiece.typen.core.document.geometry.RectEMU
import com.starpiece.typen.core.document.version.TypenFormatVersion
import com.starpiece.typen.core.storage.serializer.typen.TypenChecksum
import com.starpiece.typen.core.storage.serializer.typen.TypenDocumentSerializer
import com.starpiece.typen.core.storage.serializer.typen.TypenFormat
import com.starpiece.typen.core.storage.serializer.typen.TypenManifest
import com.starpiece.typen.core.storage.serializer.typen.TypenPartEntry
import com.starpiece.typen.core.storage.serializer.typen.v3.RecordEntryCodec
import com.starpiece.typen.core.storage.serializer.typen.v3.StrokeBodyCodec
import com.starpiece.typen.core.storage.serializer.typen.v3.TypenV3Entries
import com.starpiece.typen.platform.logging.api.NoOpLogger
import java.io.File
import java.io.FileOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import com.starpiece.typen.core.document.body.BodyKeyInterner
import com.starpiece.typen.core.document.body.ArrayStrokeLod
import com.starpiece.typen.core.storage.serializer.typen.ContainerCodecs
import com.starpiece.typen.core.storage.serializer.typen.v3.VarInt

/**
 * 세션 · 세션 본문 저장소 테스트의 최소 3.0 컨테이너 — 페이지 둘(각 획 하나 — [create] 의 `twoStrokesOnA` 면 페이지 A 에 획
 * 하나 더), 이미지 하나.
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
    /** 페이지 A 의 둘째 획 — `create(twoStrokesOnA = true)` 일 때만. 같은 페이지 본문 항목에 [strokeA] 와 함께 든다. */
    val strokeA2: StrokeBodyKey? = null,
    val bodyA2: StrokeBody? = null,
) {
    val pageA: PermanentPage get() = document.pages[0] as PermanentPage
    val pageB: PermanentPage get() = document.pages[1] as PermanentPage

    /** [document] 의 컨테이너를 [file] 에 쓴다 — 이미지 바이트 [mediaBytes], 페이지 A 본문 항목은 [corruptPageA] 면 1 B 손상. */
    fun write(file: File, mediaBytes: ByteArray, corruptPageA: Boolean = false): File {
        val entries = LinkedHashMap<String, ByteArray>()
        entries[TypenV3Entries().pageStrokes(pageA.id)] = strokeEntry(
            listOfNotNull(strokeA.raw to bodyA, strokeA2?.let { it.raw to bodyA2!! })
        )
        entries[TypenV3Entries().pageStrokes(pageB.id)] = strokeEntry(listOf(strokeB.raw to bodyB))
        entries[media.raw] = mediaBytes
        val parts = entries.map { (name, bytes) ->
            TypenPartEntry(name = name, type = "application/octet-stream", required = false, checksum = TypenChecksum().of(bytes))
        }
        if (corruptPageA) {
            val bytes = entries.getValue(TypenV3Entries().pageStrokes(pageA.id))
            bytes[bytes.size - 1] = (bytes[bytes.size - 1].toInt() xor 0x01).toByte()
        }
        ZipOutputStream(FileOutputStream(file)).use { zip ->
            stored(zip, TypenFormat.MIMETYPE_ENTRY_NAME, TypenFormat.MIME_TYPE.toByteArray())
            for ((name, bytes) in entries) stored(zip, name, bytes)
            val manifest = TypenManifest(formatVersion = TypenFormatVersion(3, 0), parts = parts)
            stored(zip, TypenFormat.MANIFEST_ENTRY_NAME, json.encodeToString(TypenManifest.serializer(), manifest).toByteArray())
        }
        return file
    }

    /** [file] 의 세션 저장소 — 문서의 키를 컨테이너 출처로 등록한다. */
    fun open(file: File, retainLoaded: Boolean): SessionBodyStore {
        val zip = ZipFile(file)
        val checksums = HashMap<String, String>()
        val manifest = zip.getInputStream(zip.getEntry(TypenFormat.MANIFEST_ENTRY_NAME)).use {
            json.decodeFromString(TypenManifest.serializer(), it.readBytes().decodeToString())
        }
        manifest.parts.forEach { checksums[it.name] = it.checksum }
        val index = ContainerIndex.of(document, checksums, entries = TypenV3Entries()) { ContainerSession.entrySizeIn(zip, it) }
        val session = ContainerSession(file, zip, index, ContainerCodecs(), NoOpLogger)
        return SessionBodyStore.forContainer(session, document.bodyKeys(), retainLoaded, NoOpLogger)
    }

    companion object {

        private val json = TypenDocumentSerializer.createDefaultJson()

        fun create(twoStrokesOnA: Boolean = false): SessionFixture {
            val keys = BodyKeyInterner.create()
            val strokeA = keys.stroke("stroke-a")
            val strokeB = keys.stroke("stroke-b")
            val media = keys.media("media/img-one.png")
            val bodyA = StrokeBody(listOf(StrokePoint(0, 0, 0.5f, 10), StrokePoint(30, 40, 0.75f, 18)))
            val bodyB = StrokeBody(listOf(StrokePoint(5, 5, 0.25f, 20), StrokePoint(-7, 9, 1.0f, 28)))
            val strokeA2 = if (twoStrokesOnA) keys.stroke("stroke-a2") else null
            val bodyA2 = if (twoStrokesOnA) StrokeBody(listOf(StrokePoint(3, 1, 0.5f, 30), StrokePoint(8, 2, 0.5f, 38))) else null
            val overlaysA = listOfNotNull(
                stroke("sa", strokeA, bodyA),
                strokeA2?.let { stroke("sa2", it, bodyA2!!) },
                image("ia", media),
            )
            val pageA = page("a", overlaysA)
            val pageB = page("b", listOf(stroke("sb", strokeB, bodyB)))
            val document = Document(id = DocumentId.generate(), pages = listOf(pageA, pageB))
            return SessionFixture(document, strokeA, strokeB, media, bodyA, bodyB, strokeA2, bodyA2)
        }

        fun strokeEntry(keyRaw: String, body: StrokeBody): ByteArray = strokeEntry(listOf(keyRaw to body))

        /** 획 레코드 여럿을 담은 페이지 획 본문 항목. */
        fun strokeEntry(records: List<Pair<String, StrokeBody>>): ByteArray =
            RecordEntryCodec(VarInt()).encode(
                StrokeBodyCodec.MAGIC,
                records.map { (keyRaw, body) -> RecordEntryCodec.Record(keyRaw, StrokeBodyCodec(VarInt()).encodePayload(body)) },
            )

        private fun stroke(id: String, key: StrokeBodyKey, body: StrokeBody) = StrokeElement(
            id = ElementId(id),
            bounds = RectEMU(0, 0, 100, 100),
            zOrder = 0,
            penType = PenType.PEN,
            color = 0,
            baseWidth = 2f,
            body = key,
            lod = ArrayStrokeLod.of(body),
        )

        private fun image(id: String, key: MediaBodyKey) = ImageElement(
            id = ElementId(id),
            bounds = RectEMU(0, 0, 100, 100),
            zOrder = 1,
            body = key,
            mimeType = "image/png",
            lod = ImageLod.Undecodable,
        )

        /** 글자가 [text] 인 문단 하나와 [overlays] 를 가진 페이지. */
        private fun page(text: String, overlays: List<PageElement>) = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = overlays,
            flow = TextFlow(listOf(Paragraph(ParagraphId.generate(), ParagraphFormat(), listOf(Run(RunId.generate(), text, TextFormat()))))),
        )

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
