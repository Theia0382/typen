package com.starpiece.docunote.data.serializer.dnote

import com.starpiece.docunote.domain.exception.CorruptedContainerException
import com.starpiece.docunote.domain.image.model.ImageMedia
import com.starpiece.docunote.domain.image.model.MediaBytes
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * [ImageMedia] 의 `document.json` 형상 — 참조 키 문자열 하나.
 *
 * [com.starpiece.docunote.domain.document.model.ImageElement.media] 는 직렬 이름 `referenceKey` 의
 * contextual 값이다. 이 serializer 는 그 자리에 참조 키 문자열만 쓰고 읽는다 — 바이트는 wire 의 같은
 * 자리에 실리지 않고 컨테이너의 media 항목으로 따로 실리므로, `document.json` 의 형상은 참조 키
 * 문자열을 직접 가진 element 와 같다(.dnote 형식 Spec §6.6.4).
 *
 * - **쓰기**: 참조 키 문자열을 쓴다. 바이트는 직렬화기가 element 에서 모아 media 항목으로 쓴다.
 * - **읽기**: 읽은 참조 키로 그 컨테이너의 항목 맵에서 바이트를 찾아 [ImageMedia] 를 만든다. 항목이
 *   없으면 [CorruptedContainerException] 을 던진다(참조 검사 — 다시 열 수 없는 파일을 문서로 만들지
 *   않는다). 같은 참조 키는 한 인스턴스를 돌려준다 — 같은 이미지를 여러 번 배치한 element 들이 바이트
 *   하나를 공유한다.
 *
 * 읽기 인스턴스는 한 컨테이너의 항목 맵(모든 media 원본)을 쥐므로 읽기 호출의 지역 값으로만 쓴다 —
 * 필드 · 캐시에 두면 그 원본들이 함께 남는다.
 *
 * 인스턴스는 [forWrite] · [forContainer] 로만 얻는다. Json 결선은
 * [DnoteDocumentSerializer.documentWriteJson] · [DnoteDocumentSerializer.documentReadJson] 이 한다.
 */
internal class ImageMediaSerializer private constructor(
    private val entries: Map<String, ByteArray>?
) : KSerializer<ImageMedia> {

    private val resolved: MutableMap<String, ImageMedia> = HashMap()

    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("com.starpiece.docunote.ImageMedia", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: ImageMedia) {
        encoder.encodeString(value.referenceKey)
    }

    override fun deserialize(decoder: Decoder): ImageMedia {
        val referenceKey = decoder.decodeString()
        val source = checkNotNull(entries) {
            "쓰기 전용 ImageMediaSerializer 로는 읽을 수 없습니다 — 읽기는 forContainer 로 만든 인스턴스로 합니다"
        }
        return resolved.getOrPut(referenceKey) {
            val bytes = source[referenceKey]
                ?: throw CorruptedContainerException(
                    "ImageElement.referenceKey 가 가리키는 media entry 가 누락되었습니다 " +
                        "(referenceKey=$referenceKey)"
                )
            ImageMedia(referenceKey, MediaBytes(bytes))
        }
    }

    companion object {
        /** 쓰기 전용 — 참조 키만 쓴다. 읽기에 쓰면 [IllegalStateException]. */
        fun forWrite(): ImageMediaSerializer = ImageMediaSerializer(entries = null)

        /**
         * 한 컨테이너의 읽기용 — [entries] 에서 바이트를 찾는다.
         *
         * @param entries 그 컨테이너의 ZIP 항목 이름 → 바이트. 바이트 배열의 소유권이 만들어지는 [MediaBytes]
         *                로 넘어간다 — 호출자는 이후 배열을 변이하지 않는다.
         */
        fun forContainer(entries: Map<String, ByteArray>): ImageMediaSerializer = ImageMediaSerializer(entries)
    }
}
