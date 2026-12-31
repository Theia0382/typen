package com.starpiece.typen.core.storage.serializer.typen.v3

import com.starpiece.typen.core.document.body.BodyOrigin
import com.starpiece.typen.core.document.body.BodyOrigins
import com.starpiece.typen.core.document.body.ImageLod
import com.starpiece.typen.core.document.exception.SerializationException
import com.starpiece.typen.core.document.image.MediaBytes
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.ImageElement
import com.starpiece.typen.core.document.model.ShapeElement
import com.starpiece.typen.core.document.model.StrokeElement
import com.starpiece.typen.core.storage.serializer.typen.TypenDocumentSerializer
import com.starpiece.typen.core.storage.serializer.typen.TypenFormat
import com.starpiece.typen.core.storage.serializer.typen.TypenManifest
import com.starpiece.typen.core.storage.serializer.typen.TypenPartEntry
import com.starpiece.typen.core.storage.serializer.typen.io.NoCloseOutputStream
import com.starpiece.typen.platform.logging.api.Logger
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.DigestOutputStream
import java.time.Instant
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import com.starpiece.typen.core.storage.serializer.typen.ContainerCodecs

/**
 * `.typen` 3.x 판 writer — manifest 형식 버전은 현행 형식([TypenFormat.CURRENT_FORMAT_VERSION])이다.
 *
 * 항목 순서(writer 보장):
 * 1. `mimetype` — STORED, 첫 항목
 * 2. `media/…` — STORED, 이미지 원본
 * 3. `lod/….webp` — STORED, 이미지 LOD(디코드 가능한 이미지만)
 * 4. 페이지마다 `pages/{pageId}/strokes` · `pages/{pageId}/lod` — STORED, 획 원본 · 획 LOD 레코드(획 있는 페이지만)
 * 5. `document.json` — DEFLATED 6, 구조
 * 6. `manifest.json` — DEFLATED 6, 마지막 — 1 · 6 밖 전 항목의 SHA-256
 *
 * 원본은 [BodyOrigins] 에서 얻는다 — 메모리에 있으면 부호화해 쓰고([BodyOrigin.InMemory]), 옛 컨테이너에만 있으면 그 바이트를
 * 해석 없이 옮긴다([BodyOrigin.Stored]). STORED 항목은 머리에 크기 · CRC 가 먼저 필요하므로 페이지 레코드 항목은 메모리에 모아
 * (페이지 하나) 쓰고, 옮기는 이미지는 옛 항목의 크기 · CRC 로 연다 — 옮긴 바이트가 손상되었으면 `ZipOutputStream` 이 CRC 불일치로
 * 실패한다. LOD 는 늘 문서 값의 LOD 를 부호화한다.
 *
 * 저장은 페이지 소속대로 쓴다 — 획 본문은 그 획 element 가 지금 있는 페이지 항목에 들어간다(다른 페이지로 옮겨진 획은 옛 항목의
 * 레코드 바이트를 새 페이지 항목으로 옮긴다).
 *
 * 자원 관리: [write] 는 받은 스트림을 close 하지 않는다.
 */
internal class TypenV3Writer(
    private val json: Json,
    private val appVersion: String,
    private val codecs: ContainerCodecs,
    private val logger: Logger,
) {

    /**
     * @throws SerializationException 같은 원본 키의 획 element 가 둘이거나, 같은 이미지 이름에 다른 원본 · LOD 가 실린 경우,
     *   kotlinx 직렬화 실패
     * @throws com.starpiece.typen.core.document.body.BodyUnavailableException 원본을 얻을 수 없는 경우
     * @throws java.io.IOException 쓰기 실패 · 옮긴 바이트의 CRC 불일치
     */
    fun write(document: Document, origins: BodyOrigins, output: OutputStream) {
        val zip = ZipOutputStream(NoCloseOutputStream(output), Charsets.UTF_8).apply { setLevel(DEFLATE_LEVEL) }
        try {
            val parts = mutableListOf<TypenPartEntry>()
            val tally = OriginTally()
            writeStored(zip, TypenFormat.MIMETYPE_ENTRY_NAME, TypenFormat.MIME_TYPE.toByteArray(Charsets.UTF_8))

            val images = collectImages(document, origins)
            for (image in images.values) parts += writeMedia(zip, image, origins, tally)
            for (image in images.values) {
                val lod = image.lod as? ImageLod.Encoded ?: continue
                parts += writeStoredPart(zip, codecs.entries.imageLod(image.body.raw), IMAGE_LOD_TYPE, lod.bytes, required = true)
            }

            val seenStrokes = HashSet<String>()
            for (page in document.pages) {
                val strokes = page.overlays.mapNotNull { element ->
                    when (element) {
                        is StrokeElement -> element
                        // 획 본문 항목에 들지 않는 종류.
                        is ImageElement, is ShapeElement -> null
                    }
                }
                if (strokes.isEmpty()) continue
                for (stroke in strokes) {
                    if (!seenStrokes.add(stroke.body.raw)) {
                        throw SerializationException("두 획 element 가 같은 원본 키를 가집니다 (key=${stroke.body.raw})")
                    }
                }
                val bodies = codecs.records.encode(
                    StrokeBodyCodec.MAGIC,
                    strokes.map { RecordEntryCodec.Record(it.body.raw, strokePayload(it, origins, tally)) },
                )
                parts += writeStoredPart(zip, codecs.entries.pageStrokes(page.id), STROKES_TYPE, MediaBytes(bodies), required = true)
                val lods = codecs.records.encode(
                    StrokeLodCodec.MAGIC,
                    strokes.map { RecordEntryCodec.Record(it.body.raw, codecs.strokeLods.encodePayload(it.lod)) },
                )
                parts += writeStoredPart(zip, codecs.entries.pageLod(page.id), STROKE_LOD_TYPE, MediaBytes(lods), required = true)
            }

            parts += writeDocumentEntry(zip, document)
            writeManifest(zip, document, parts)
            zip.finish()
            // 원본 출처 집계 — 메모리 원본을 부호화했는가, 옛 항목을 옮겼는가(저장 경로 판정의 관측점).
            logger.debug(TAG, "v3 written: document=${document.id.raw} $tally")
        } catch (e: kotlinx.serialization.SerializationException) {
            throw SerializationException("Failed to serialize document: ${document.id.raw}", e)
        } finally {
            zip.close()
        }
    }

    /**
     * 이미지 이름별 첫 element. 같은 이름의 element 가 다른 원본 키 인스턴스를 가지면 두 원본이 메모리에 있고 내용이 같을 때만
     * 허용하고(한 media 항목으로 쓴다), 같은 이름에 다른 LOD 가 실려도 거부한다 — 한 이름에 바이트 하나만 쓸 수 있어 한쪽을 조용히
     * 버리면 다른 이미지로 바뀐다.
     */
    private fun collectImages(document: Document, origins: BodyOrigins): LinkedHashMap<String, ImageElement> {
        val images = LinkedHashMap<String, ImageElement>()
        for (page in document.pages) {
            for (element in page.overlays) {
                when (element) {
                    is ImageElement -> {
                        val existing = images[element.body.raw]
                        if (existing == null) {
                            images[element.body.raw] = element
                        } else {
                            if (existing.body !== element.body && !sameInMemoryBytes(existing, element, origins)) {
                                throw SerializationException(
                                    "같은 참조 키에 서로 다른 미디어 바이트가 실려 있습니다 " +
                                        "(referenceKey=${element.body.raw}, documentId=${document.id.raw})"
                                )
                            }
                            if (!sameLod(existing.lod, element.lod)) {
                                throw SerializationException(
                                    "같은 참조 키에 서로 다른 이미지 LOD 가 실려 있습니다 (referenceKey=${element.body.raw})"
                                )
                            }
                        }
                    }
                    // media 항목을 참조하지 않는 종류.
                    is StrokeElement, is ShapeElement -> Unit
                }
            }
        }
        return images
    }

    /** 두 이미지의 원본이 모두 메모리에 있고 바이트가 같은가. */
    private fun sameInMemoryBytes(a: ImageElement, b: ImageElement, origins: BodyOrigins): Boolean {
        val first = origins.originOf(a.body) as? BodyOrigin.InMemory ?: return false
        val second = origins.originOf(b.body) as? BodyOrigin.InMemory ?: return false
        return first.body.bytes === second.body.bytes || first.body.bytes.contentEquals(second.body.bytes)
    }

    private fun sameLod(a: ImageLod, b: ImageLod): Boolean = when (a) {
        ImageLod.Undecodable -> b === ImageLod.Undecodable
        is ImageLod.Encoded -> b is ImageLod.Encoded && (a === b ||
            (a.widthPx == b.widthPx && a.heightPx == b.heightPx && a.bytes.contentEquals(b.bytes)))
    }

    private fun strokePayload(stroke: StrokeElement, origins: BodyOrigins, tally: OriginTally): ByteArray =
        when (val origin = origins.originOf(stroke.body)) {
            is BodyOrigin.InMemory -> codecs.strokeBodies.encodePayload(origin.body).also { tally.strokesInMemory++ }
            is BodyOrigin.Stored -> {
                tally.strokesStored++
                if (origin.encoded.codecVersion != RecordEntryCodec.VERSION) {
                    throw SerializationException(
                        "옮길 수 없는 획 레코드 부호 판입니다 (key=${stroke.body.raw}, version=${origin.encoded.codecVersion})"
                    )
                }
                ByteArrayOutputStream().also { origin.encoded.writeTo(it) }.toByteArray()
            }
        }

    private fun writeMedia(zip: ZipOutputStream, image: ImageElement, origins: BodyOrigins, tally: OriginTally): TypenPartEntry =
        when (val origin = origins.originOf(image.body)) {
            // media 항목은 선택 part 다(2.x 와 같음 — 참조 검사는 구조 해석이 한다).
            is BodyOrigin.InMemory -> {
                tally.mediaInMemory++
                writeStoredPart(zip, image.body.raw, image.mimeType, origin.body.bytes, required = false)
            }
            is BodyOrigin.Stored -> {
                tally.mediaStored++
                val encoded = origin.encoded
                zip.putNextEntry(storedEntry(image.body.raw, encoded.byteLength, encoded.crc32))
                val digest = codecs.checksum.newDigest()
                DigestOutputStream(NoCloseOutputStream(zip), digest).use { encoded.writeTo(it) }
                zip.closeEntry()
                TypenPartEntry(image.body.raw, image.mimeType, required = false, checksum = codecs.checksum.of(digest))
            }
        }

    /** STORED 항목 — 바이트를 한 번 읽어 CRC-32 · SHA-256 을 먼저 구한 뒤 쓴다(바이트 배열은 내보내지 않는다 — [MediaBytes]). */
    private fun writeStoredPart(
        zip: ZipOutputStream,
        name: String,
        type: String,
        bytes: MediaBytes,
        required: Boolean,
    ): TypenPartEntry {
        val crc = CRC32()
        val digest = codecs.checksum.newDigest()
        DigestInputStream(CheckedInputStream(bytes.openStream(), crc), digest).use { input ->
            val buffer = ByteArray(DIGEST_BUFFER_SIZE)
            while (input.read(buffer) != -1) {
                // 읽기만으로 두 체크섬이 누적된다.
            }
        }
        zip.putNextEntry(storedEntry(name, bytes.size.toLong(), crc.value))
        bytes.writeTo(zip)
        zip.closeEntry()
        return TypenPartEntry(name = name, type = type, required = required, checksum = codecs.checksum.of(digest))
    }

    private fun writeStored(zip: ZipOutputStream, name: String, bytes: ByteArray) {
        zip.putNextEntry(storedEntry(name, bytes.size.toLong(), CRC32().apply { update(bytes) }.value))
        zip.write(bytes)
        zip.closeEntry()
    }

    private fun storedEntry(name: String, size: Long, crc: Long) = ZipEntry(name).apply {
        method = ZipEntry.STORED
        this.size = size
        compressedSize = size
        this.crc = crc
    }

    @OptIn(ExperimentalSerializationApi::class)
    private fun writeDocumentEntry(zip: ZipOutputStream, document: Document): TypenPartEntry {
        zip.putNextEntry(ZipEntry(TypenFormat.DOCUMENT_ENTRY_NAME).apply { method = ZipEntry.DEFLATED })
        val digest = codecs.checksum.newDigest()
        val tee = DigestOutputStream(NoCloseOutputStream(zip), digest)
        TypenDocumentSerializer.composeDocumentJson(json, OverlayWireV3Serializer.forWrite()).encodeToStream(document, tee)
        tee.flush()
        zip.closeEntry()
        return TypenPartEntry(TypenFormat.DOCUMENT_ENTRY_NAME, "application/json", required = true, checksum = codecs.checksum.of(digest))
    }

    /** manifest — 마지막 항목. 표시명은 [Document.metadata] 의 직렬화 사본이다(SSoT — 형식 Spec §5.6). */
    @OptIn(ExperimentalSerializationApi::class)
    private fun writeManifest(zip: ZipOutputStream, document: Document, parts: List<TypenPartEntry>) {
        val now = Instant.now().toString()
        val manifest = TypenManifest(
            format = TypenFormat.FORMAT_IDENTIFIER,
            formatVersion = TypenFormat.CURRENT_FORMAT_VERSION,
            appVersion = appVersion,
            displayName = document.metadata?.displayName ?: "",
            createdAt = now,
            modifiedAt = now,
            parts = parts,
        )
        zip.putNextEntry(ZipEntry(TypenFormat.MANIFEST_ENTRY_NAME).apply { method = ZipEntry.DEFLATED })
        val noClose = NoCloseOutputStream(zip)
        json.encodeToStream(manifest, noClose)
        noClose.flush()
        zip.closeEntry()
    }

    /** 한 번의 쓰기에서 원본 출처별로 쓴 획 · 이미지 수. */
    private class OriginTally {
        var strokesInMemory = 0
        var strokesStored = 0
        var mediaInMemory = 0
        var mediaStored = 0

        override fun toString() =
            "strokes inMemory=$strokesInMemory stored=$strokesStored media inMemory=$mediaInMemory stored=$mediaStored"
    }

    private companion object {
        const val TAG = "TypenV3Writer"
        const val DEFLATE_LEVEL = 6
        const val DIGEST_BUFFER_SIZE = 8 * 1024
        const val STROKES_TYPE = "application/vnd.typen.strokes"
        const val STROKE_LOD_TYPE = "application/vnd.typen.stroke-lod"
        const val IMAGE_LOD_TYPE = "image/webp"
    }
}
