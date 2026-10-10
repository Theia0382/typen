package com.starpiece.docunote.data.serializer.dnote

import com.starpiece.docunote.domain.document.body.BodyKeyInterner
import com.starpiece.docunote.domain.document.body.BodyKeys
import com.starpiece.docunote.domain.document.body.BodyPinning
import com.starpiece.docunote.domain.document.body.ImageLod
import com.starpiece.docunote.domain.document.body.ImageLodEncoder
import com.starpiece.docunote.domain.document.body.LodFactory
import com.starpiece.docunote.domain.document.body.MediaBody
import com.starpiece.docunote.domain.document.body.MediaBodyKey
import com.starpiece.docunote.domain.document.body.StrokeBody
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.exception.CorruptedContainerException
import com.starpiece.docunote.domain.exception.DeserializationException
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.image.model.MediaBytes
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
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Page overlay element 의 `.dnote` wire 2.x `document.json` 형상 — 2.x 읽기 전용.
 *
 * 한 element 는 `{"type": <갈래>, …필드}` 객체다. 갈래와 필드는 형식 Spec §6.6 이 정한다 — `shape`(도형 필드),
 * `stroke`(`id` · `bounds` · `zOrder` · `penType` · `color` · `baseWidth` · `points` — 점은 page-local 절대 EMU),
 * `image`(`id` · `bounds` · `zOrder` · `referenceKey` · `mimeType` · `transform` · `style`). 갈래 키(`"type"`)가 맨 앞이고
 * 그 이름은 Page 갈래와 같은 문서 Json 의 `classDiscriminator` 다.
 *
 * 읽기: 획은 절대 점을 원점 기준 상대 점으로 바꿔([StrokeBody.fromAbsolute]) 새 원본 키로 고정하고 LOD 를 만든다. 이미지는 같은 참조
 * 키를 한 원본 키로 모아, 처음 본 참조 키에서만 media 항목 바이트를 고정하고 LOD 를 만든다. 모르는 갈래는 [SerializationException]
 * 이다(조용히 버리지 않는다). 갈래 객체의 모르는 키는 문서 Json 의 규칙대로 무시한다.
 *
 * 앱은 2.x 를 쓰지 않는다 — 쓰기는 3.0 직렬화기([com.starpiece.docunote.data.serializer.dnote.v3.OverlayWireV3Serializer])의
 * 몫이고, 이 직렬화기의 [serialize] 는 거부한다.
 *
 * 인스턴스는 한 읽기 호출의 지역 값으로만 쓴다 — 그 컨테이너의 항목 맵을 쥔다. JSON 형식 전용이다.
 *
 * 새 overlay 종류는 읽기의 갈래 이름 분기(문자열이라 빠뜨려도 컴파일된다)에 갈래를 더한다.
 *
 * @see <a href="/Guidelines/element종류추가가이드">element 종류 추가 가이드</a>
 */
internal class OverlayWireSerializer private constructor(private val reader: Reader) : KSerializer<PageElement> {

    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("com.starpiece.docunote.PageElement")

    override fun serialize(encoder: Encoder, value: PageElement) {
        throw SerializationException("wire 2.x 는 쓰지 않습니다 — 쓰기는 3.0 직렬화기로 합니다")
    }

    override fun deserialize(decoder: Decoder): PageElement {
        val jsonDecoder = decoder as? JsonDecoder
            ?: throw SerializationException("PageElement 는 JSON 으로만 역직렬화합니다")
        val read = reader
        val json = jsonDecoder.json
        val obj = jsonDecoder.decodeJsonElement().jsonObject
        return when (val type = obj[json.configuration.classDiscriminator]?.jsonPrimitive?.contentOrNull) {
            TYPE_SHAPE -> json.decodeFromJsonElement(ShapeElement.serializer(), obj)
            TYPE_STROKE -> read.stroke(json.decodeFromJsonElement(StrokeWire.serializer(), obj))
            TYPE_IMAGE -> read.image(json.decodeFromJsonElement(ImageWire.serializer(), obj))
            else -> throw SerializationException("알 수 없는 PageElement 갈래입니다 (type=$type)")
        }
    }

    private class Reader(
        private val entries: Map<String, ByteArray>,
        private val keys: BodyKeyInterner,
        private val pinning: BodyPinning,
        private val imageLodEncoder: ImageLodEncoder,
    ) {
        private val lods = HashMap<MediaBodyKey, ImageLod>()

        fun stroke(wire: StrokeWire): StrokeElement {
            val body = try {
                StrokeBody.fromAbsolute(wire.points, StrokeElement.originOf(wire.bounds))
            } catch (e: ArithmeticException) {
                throw DeserializationException("획 점의 원점 기준 좌표가 Long 범위를 넘습니다 (id=${wire.id.raw})", e)
            }
            val lod = try {
                LodFactory.strokeLod(body)
            } catch (e: IllegalArgumentException) {
                throw DeserializationException("획 점의 원점 기준 좌표가 너무 큽니다 (id=${wire.id.raw})", e)
            }
            val key = BodyKeys.newStroke()
            pinning.pin(key, body)
            return StrokeElement(
                id = wire.id,
                bounds = wire.bounds,
                zOrder = wire.zOrder,
                penType = wire.penType,
                color = wire.color,
                baseWidth = wire.baseWidth,
                body = key,
                lod = lod
            )
        }

        fun image(wire: ImageWire): ImageElement {
            val key = keys.media(wire.referenceKey)
            val lod = lods.getOrPut(key) {
                val bytes = entries[wire.referenceKey]
                    ?: throw CorruptedContainerException(
                        "이미지 element 의 referenceKey 가 가리키는 media entry 가 누락되었습니다 " +
                            "(referenceKey=${wire.referenceKey})"
                    )
                val body = MediaBody(MediaBytes(bytes))
                pinning.pin(key, body)
                imageLodEncoder.encode(body)
            }
            return ImageElement(
                id = wire.id,
                bounds = wire.bounds,
                zOrder = wire.zOrder,
                body = key,
                mimeType = wire.mimeType,
                lod = lod,
                transform = wire.transform,
                style = wire.style
            )
        }
    }

    companion object {
        private const val TYPE_SHAPE = "shape"
        private const val TYPE_STROKE = "stroke"
        private const val TYPE_IMAGE = "image"

        /**
         * 한 컨테이너의 읽기용.
         *
         * @param entries 그 컨테이너의 ZIP 항목 이름 → 바이트. 바이트 배열의 소유권이 만들어지는 원본으로 넘어간다.
         * @param keys 이 읽기의 키 표 — 같은 참조 키를 한 원본 키로 모은다.
         * @param pinning 읽은 원본을 고정할 저장소.
         * @param imageLodEncoder 이미지 원본의 LOD 를 만드는 인코더 — 참조 키마다 한 번 부른다.
         */
        fun forRead(
            entries: Map<String, ByteArray>,
            keys: BodyKeyInterner,
            pinning: BodyPinning,
            imageLodEncoder: ImageLodEncoder,
        ): OverlayWireSerializer = OverlayWireSerializer(Reader(entries, keys, pinning, imageLodEncoder))
    }
}

/** 획 element 의 wire 2.7 형상 — 점은 page-local 절대 EMU. 필드 순서가 `document.json` 의 순서다. */
@Serializable
internal class StrokeWire(
    val id: ElementId,
    val bounds: RectEMU,
    val zOrder: Int,
    val penType: PenType,
    val color: Int,
    val baseWidth: Float,
    val points: List<StrokePoint>
)

/** 이미지 element 의 wire 2.7 형상 — 원본 바이트 대신 참조 키 문자열. 필드 순서가 `document.json` 의 순서다. */
@Serializable
internal class ImageWire(
    val id: ElementId,
    val bounds: RectEMU,
    val zOrder: Int,
    val referenceKey: String,
    val mimeType: String,
    val transform: ElementTransform = ElementTransform.IDENTITY,
    val style: ImageStyle = ImageStyle.DEFAULT
)
