package com.starpiece.typen.core.storage.testing

import com.starpiece.typen.core.document.body.BodyLookup
import com.starpiece.typen.core.document.body.BodyUnavailableException
import com.starpiece.typen.core.document.body.StrokePoints
import com.starpiece.typen.core.document.exception.SerializationException
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.ImageElement
import com.starpiece.typen.core.document.model.PageElement
import com.starpiece.typen.core.document.model.ShapeElement
import com.starpiece.typen.core.document.model.StrokeElement
import com.starpiece.typen.core.document.version.TypenFormatVersion
import com.starpiece.typen.core.storage.serializer.typen.ImageWire
import com.starpiece.typen.core.storage.serializer.typen.StrokeWire
import com.starpiece.typen.core.storage.serializer.typen.TypenDocumentSerializer
import com.starpiece.typen.core.storage.serializer.typen.TypenDocumentSerializer.Companion.toLowerHex
import com.starpiece.typen.core.storage.serializer.typen.TypenFormat
import com.starpiece.typen.core.storage.serializer.typen.TypenManifest
import com.starpiece.typen.core.storage.serializer.typen.TypenPartEntry
import com.starpiece.typen.core.storage.serializer.typen.io.NoCloseOutputStream
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToStream
import kotlinx.serialization.json.jsonObject
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.time.Instant
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 테스트 지원 — `.typen` wire 2.7 writer.
 *
 * 앱은 2.x 를 쓰지 않는다(3.x 판 writer 하나). 2.x 읽기 경로를 검증하는 테스트가 2.7 입력 바이트를 만들 때 이 writer 를 쓴다 — 앱이
 * 3.0 으로 옮기기 전의 writer 와 같은 산출(항목 순서 · 압축 · 체크섬 · overlay 형상)을 낸다.
 *
 * 항목: `mimetype`(STORED) → `media/…`(STORED) → `document.json`(DEFLATED 6, 획 점은 원본의 상대 점에 원점을 더한 절대 EMU)
 * → `manifest.json`(DEFLATED, 마지막, `formatVersion` "2.7").
 */
object Typen27TestWriter {

    /** manifest 의 형식 버전 — 이 writer 는 언제나 2.7 을 쓴다(앱의 `CURRENT` 와 무관). */
    val VERSION = TypenFormatVersion(2, 7)

    private val json: Json = TypenDocumentSerializer.createDefaultJson()

    /** [document] 를 2.7 바이트로. 획 · 이미지 원본은 [bodies] 에서 찾는다. */
    fun write(document: Document, bodies: BodyLookup): ByteArray =
        ByteArrayOutputStream().also { write(document, bodies, it) }.toByteArray()

    /** [document] 를 2.7 로 [output] 에 쓴다(스트림은 닫지 않는다). */
    @OptIn(ExperimentalSerializationApi::class)
    fun write(document: Document, bodies: BodyLookup, output: OutputStream) {
        val images = LinkedHashMap<String, Pair<String, com.starpiece.typen.core.document.image.MediaBytes>>()
        for (page in document.pages) {
            for (element in page.overlays) {
                if (element !is ImageElement) continue
                val referenceKey = element.body.raw
                val bytes = (bodies.peek(element.body) ?: throw BodyUnavailableException(referenceKey)).bytes
                val existing = images[referenceKey]
                if (existing == null) {
                    images[referenceKey] = element.mimeType to bytes
                } else if (existing.second !== bytes && !existing.second.contentEquals(bytes)) {
                    throw SerializationException("같은 참조 키에 서로 다른 미디어 바이트가 실려 있습니다 (referenceKey=$referenceKey)")
                }
            }
        }

        val zip = ZipOutputStream(NoCloseOutputStream(output), Charsets.UTF_8).apply { setLevel(6) }
        try {
            val parts = mutableListOf<TypenPartEntry>()
            val mimetype = TypenFormat.MIME_TYPE.toByteArray(Charsets.UTF_8)
            zip.putNextEntry(stored(TypenFormat.MIMETYPE_ENTRY_NAME, mimetype.size.toLong(), CRC32().apply { update(mimetype) }.value))
            zip.write(mimetype)
            zip.closeEntry()

            for ((name, image) in images) {
                val (mimeType, bytes) = image
                val crc = CRC32()
                val digest = MessageDigest.getInstance("SHA-256")
                DigestInputStream(CheckedInputStream(bytes.openStream(), crc), digest).use { input ->
                    val buffer = ByteArray(8 * 1024)
                    while (input.read(buffer) != -1) {
                        // 읽기만으로 두 체크섬이 누적된다.
                    }
                }
                zip.putNextEntry(stored(name, bytes.size.toLong(), crc.value))
                bytes.writeTo(zip)
                zip.closeEntry()
                parts += TypenPartEntry(name, mimeType, required = false, checksum = checksum(digest))
            }

            zip.putNextEntry(ZipEntry(TypenFormat.DOCUMENT_ENTRY_NAME).apply { method = ZipEntry.DEFLATED })
            val digest = MessageDigest.getInstance("SHA-256")
            val tee = DigestOutputStream(NoCloseOutputStream(zip), digest)
            documentWriteJson(bodies).encodeToStream(document, tee)
            tee.flush()
            zip.closeEntry()
            parts += TypenPartEntry(TypenFormat.DOCUMENT_ENTRY_NAME, "application/json", required = true, checksum = checksum(digest))

            val now = Instant.now().toString()
            val manifest = TypenManifest(
                formatVersion = VERSION,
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
            zip.finish()
        } catch (e: kotlinx.serialization.SerializationException) {
            throw SerializationException("Failed to serialize document: ${document.id.raw}", e)
        } finally {
            zip.close()
        }
    }

    /** 2.7 `document.json` 쓰기 Json — overlay 는 [Overlay27Writer] 로(획 점은 [bodies] 원본의 절대 EMU). */
    fun documentWriteJson(bodies: BodyLookup): Json = TypenDocumentSerializer.composeDocumentJson(json, Overlay27Writer(bodies))

    private fun stored(name: String, size: Long, crc: Long) = ZipEntry(name).apply {
        method = ZipEntry.STORED
        this.size = size
        compressedSize = size
        this.crc = crc
    }

    private fun checksum(digest: MessageDigest) = "${TypenFormat.CHECKSUM_ALGORITHM_PREFIX}${digest.digest().toLowerHex()}"

    /** 2.7 overlay 쓰기 — `{"type", …필드}`, 획은 [StrokeWire](절대 점), 이미지는 [ImageWire]. */
    private class Overlay27Writer(private val bodies: BodyLookup) : KSerializer<PageElement> {

        override val descriptor: SerialDescriptor = buildClassSerialDescriptor("com.starpiece.typen.PageElement27Writer")

        override fun serialize(encoder: Encoder, value: PageElement) {
            val jsonEncoder = encoder as JsonEncoder
            val json = jsonEncoder.json
            val (type, fields) = when (value) {
                is ShapeElement -> "shape" to json.encodeToJsonElement(ShapeElement.serializer(), value)
                is StrokeElement -> "stroke" to json.encodeToJsonElement(StrokeWire.serializer(), strokeWire(value))
                is ImageElement -> "image" to json.encodeToJsonElement(
                    ImageWire.serializer(),
                    ImageWire(
                        id = value.id,
                        bounds = value.bounds,
                        zOrder = value.zOrder,
                        referenceKey = value.body.raw,
                        mimeType = value.mimeType,
                        transform = value.transform,
                        style = value.style,
                    ),
                )
            }
            val element = LinkedHashMap<String, JsonElement>()
            element[json.configuration.classDiscriminator] = JsonPrimitive(type)
            element.putAll(fields.jsonObject)
            jsonEncoder.encodeJsonElement(JsonObject(element))
        }

        override fun deserialize(decoder: Decoder): PageElement = error("쓰기 전용")

        private fun strokeWire(element: StrokeElement): StrokeWire {
            val body = bodies.peek(element.body) ?: throw BodyUnavailableException(element.body.raw)
            val absolute = StrokePoints.of(body, element.origin)
            return StrokeWire(
                id = element.id,
                bounds = element.bounds,
                zOrder = element.zOrder,
                penType = element.penType,
                color = element.color,
                baseWidth = element.baseWidth,
                points = body.points.mapIndexed { i, point -> point.copy(x = absolute.xEmu(i), y = absolute.yEmu(i)) },
            )
        }
    }
}
