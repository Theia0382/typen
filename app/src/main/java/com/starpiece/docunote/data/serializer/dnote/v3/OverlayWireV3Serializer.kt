package com.starpiece.docunote.data.serializer.dnote.v3

import com.starpiece.docunote.data.serializer.dnote.OverlayWireTypes
import com.starpiece.docunote.domain.document.body.BodyKeyInterner
import com.starpiece.docunote.domain.document.body.ImageLod
import com.starpiece.docunote.domain.document.body.MediaBodyKey
import com.starpiece.docunote.domain.document.body.StrokeLod
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.exception.CorruptedContainerException
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.RectEMU
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Page overlay element 의 `.dnote` 3.x 판 구조 항목(`document.json`) 형상.
 *
 * 2.x 와 갈래 · 머리 필드는 같고, 원본이 구조 항목 밖에 있다:
 * - `stroke` — `id` · `bounds` · `zOrder` · `penType` · `color` · `baseWidth` · `body`(획 원본 키 이름). 점은
 *   `pages/{pageId}/strokes`, LOD 는 `pages/{pageId}/lod` 의 그 키 레코드
 * - `image` — `id` · `bounds` · `zOrder` · `referenceKey`(= media 항목 이름) · `mimeType` · `transform` · `style` · `lod`
 *   (`{"widthPx", "heightPx"}` 이면 바이트는 `lod/…webp` 항목, `{"undecodable": true}` 면 항목 없음)
 * - `shape` — 2.x 와 같음
 *
 * 갈래 키(`"type"`)가 맨 앞이고 그 이름은 문서 Json 의 `classDiscriminator` 다. 모르는 갈래는 [SerializationException] 이다.
 *
 * 인스턴스는 한 쓰기 · 읽기 호출의 지역 값이다 — 읽기 인스턴스는 그 컨테이너의 LOD 표를 쥔다.
 */
internal class OverlayWireV3Serializer private constructor(private val reader: Reader?) : KSerializer<PageElement> {

    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("com.starpiece.docunote.PageElementV3")

    override fun serialize(encoder: Encoder, value: PageElement) {
        val jsonEncoder = encoder as? JsonEncoder
            ?: throw SerializationException("PageElement 는 JSON 으로만 직렬화합니다")
        val json = jsonEncoder.json
        val (type, fields) = when (value) {
            is ShapeElement -> OverlayWireTypes.SHAPE to json.encodeToJsonElement(ShapeElement.serializer(), value)
            is StrokeElement -> OverlayWireTypes.STROKE to json.encodeToJsonElement(StrokeWire3.serializer(), strokeWire(value))
            is ImageElement -> OverlayWireTypes.IMAGE to json.encodeToJsonElement(ImageWire3.serializer(), imageWire(value))
        }
        val element = LinkedHashMap<String, JsonElement>()
        element[json.configuration.classDiscriminator] = JsonPrimitive(type)
        element.putAll(fields.jsonObject)
        jsonEncoder.encodeJsonElement(JsonObject(element))
    }

    override fun deserialize(decoder: Decoder): PageElement {
        val jsonDecoder = decoder as? JsonDecoder
            ?: throw SerializationException("PageElement 는 JSON 으로만 역직렬화합니다")
        val read = checkNotNull(reader) { "쓰기 전용 OverlayWireV3Serializer 로는 읽을 수 없습니다" }
        val json = jsonDecoder.json
        val obj = jsonDecoder.decodeJsonElement().jsonObject
        return when (val type = obj[json.configuration.classDiscriminator]?.jsonPrimitive?.contentOrNull) {
            OverlayWireTypes.SHAPE -> json.decodeFromJsonElement(ShapeElement.serializer(), obj)
            OverlayWireTypes.STROKE -> read.stroke(json.decodeFromJsonElement(StrokeWire3.serializer(), obj))
            OverlayWireTypes.IMAGE -> read.image(json.decodeFromJsonElement(ImageWire3.serializer(), obj))
            else -> throw SerializationException("알 수 없는 PageElement 갈래입니다 (type=$type)")
        }
    }

    private fun strokeWire(element: StrokeElement) = StrokeWire3(
        id = element.id,
        bounds = element.bounds,
        zOrder = element.zOrder,
        penType = element.penType,
        color = element.color,
        baseWidth = element.baseWidth,
        body = element.body.raw,
    )

    private fun imageWire(element: ImageElement) = ImageWire3(
        id = element.id,
        bounds = element.bounds,
        zOrder = element.zOrder,
        referenceKey = element.body.raw,
        mimeType = element.mimeType,
        transform = element.transform,
        style = element.style,
        lod = when (val lod = element.lod) {
            is ImageLod.Encoded -> ImageLodWire(widthPx = lod.widthPx, heightPx = lod.heightPx)
            ImageLod.Undecodable -> ImageLodWire(undecodable = true)
        },
    )

    /**
     * 읽기 문맥 — 키 표 · 그 컨테이너의 획 LOD 표 · 이미지 원본 항목 존재 확인 · 이미지 LOD 바이트 읽기.
     *
     * @param strokeLods 획 원본 키 이름 → LOD(페이지 LOD 항목들에서 읽은 것).
     * @param hasMedia 이미지 원본 항목이 컨테이너에 있는가.
     * @param readImageLod 이미지 LOD 항목 바이트(검증된).
     */
    class Reader(
        private val keys: BodyKeyInterner,
        private val strokeLods: Map<String, StrokeLod>,
        private val hasMedia: (String) -> Boolean,
        private val readImageLod: (referenceKey: String) -> ByteArray,
    ) {
        private val seenStrokes = HashSet<String>()
        private val imageLods = HashMap<MediaBodyKey, ImageLod>()

        fun stroke(wire: StrokeWire3): StrokeElement {
            if (!seenStrokes.add(wire.body)) {
                throw CorruptedContainerException("두 획 element 가 같은 원본 키를 가집니다 (key=${wire.body})")
            }
            val lod = strokeLods[wire.body]
                ?: throw CorruptedContainerException("획의 LOD 레코드가 없습니다 (key=${wire.body}, id=${wire.id.raw})")
            return StrokeElement(
                id = wire.id,
                bounds = wire.bounds,
                zOrder = wire.zOrder,
                penType = wire.penType,
                color = wire.color,
                baseWidth = wire.baseWidth,
                body = keys.stroke(wire.body),
                lod = lod,
            )
        }

        fun image(wire: ImageWire3): ImageElement {
            if (!hasMedia(wire.referenceKey)) {
                throw CorruptedContainerException(
                    "이미지 element 의 referenceKey 가 가리키는 media entry 가 누락되었습니다 (referenceKey=${wire.referenceKey})"
                )
            }
            val key = keys.media(wire.referenceKey)
            val lod = imageLods.getOrPut(key) { lodOf(wire) }
            return ImageElement(
                id = wire.id,
                bounds = wire.bounds,
                zOrder = wire.zOrder,
                body = key,
                mimeType = wire.mimeType,
                lod = lod,
                transform = wire.transform,
                style = wire.style,
            )
        }

        private fun lodOf(wire: ImageWire3): ImageLod {
            val lodWire = wire.lod
            if (lodWire.undecodable) return ImageLod.Undecodable
            val width = lodWire.widthPx
            val height = lodWire.heightPx
            if (width == null || height == null || width < 1 || height < 1) {
                throw CorruptedContainerException("이미지 LOD 크기가 올바르지 않습니다 (referenceKey=${wire.referenceKey})")
            }
            val bytes = readImageLod(wire.referenceKey)
            return ImageLod.Encoded(com.starpiece.docunote.domain.image.model.MediaBytes(bytes), width, height)
        }
    }

    companion object {
        /** 쓰기 인스턴스 — 원본을 보지 않는다(원본은 writer 가 별도 항목으로 쓴다). */
        fun forWrite(): OverlayWireV3Serializer = OverlayWireV3Serializer(reader = null)

        /** 한 컨테이너의 읽기 인스턴스. */
        fun forRead(reader: Reader): OverlayWireV3Serializer = OverlayWireV3Serializer(reader)
    }
}

/** 3.x 판 획 element 의 구조 항목 형상 — 원본 대신 원본 키 이름 [body]. */
@Serializable
internal class StrokeWire3(
    val id: ElementId,
    val bounds: RectEMU,
    val zOrder: Int,
    val penType: PenType,
    val color: Int,
    val baseWidth: Float,
    val body: String,
)

/** 3.x 판 이미지 element 의 구조 항목 형상 — 이미지 LOD 의 크기 · 디코드 불가 표지 [lod]. */
@Serializable
internal class ImageWire3(
    val id: ElementId,
    val bounds: RectEMU,
    val zOrder: Int,
    val referenceKey: String,
    val mimeType: String,
    val transform: ElementTransform = ElementTransform.IDENTITY,
    val style: ImageStyle = ImageStyle.DEFAULT,
    val lod: ImageLodWire,
)

/** 이미지 LOD 의 구조 항목 형상 — 크기(바이트는 `lod/…webp` 항목) 또는 디코드 불가. */
@Serializable
internal class ImageLodWire(
    val widthPx: Int? = null,
    val heightPx: Int? = null,
    val undecodable: Boolean = false,
)
