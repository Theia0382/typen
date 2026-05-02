package com.starpiece.docunote.data.serializer.dnote

import com.starpiece.docunote.domain.document.version.DnoteFormatVersion
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * [DnoteFormatVersion] Custom Serializer.
 *
 * JSON 내에서 String "Major.Minor" 형식으로 표현됩니다.
 *
 * 직렬화:
 * - DnoteFormatVersion(1, 0) → "1.0"
 * - DnoteFormatVersion(2, 5) → "2.5"
 *
 * 역직렬화:
 * - "1.0" → DnoteFormatVersion(1, 0)
 * - 잘못된 형식("1.0.0", "v1.0", "" 등) → IllegalArgumentException
 *   (kotlinx.serialization이 SerializationException으로 wrap)
 *
 * 패턴: [com.starpiece.docunote.data.serializer.FontFamilySerializer] 와 동일.
 */
object DnoteFormatVersionSerializer : KSerializer<DnoteFormatVersion> {

    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor(
            "com.starpiece.docunote.DnoteFormatVersion",
            PrimitiveKind.STRING
        )

    /**
     * [DnoteFormatVersion]을 String "Major.Minor" 형식으로 직렬화.
     *
     * @param encoder 인코더
     * @param value 직렬화할 [DnoteFormatVersion]
     */
    override fun serialize(encoder: Encoder, value: DnoteFormatVersion) {
        encoder.encodeString(value.toString())
    }

    /**
     * String "Major.Minor"를 [DnoteFormatVersion]으로 역직렬화.
     *
     * 형식 오류 시 [DnoteFormatVersion.parse]가 [IllegalArgumentException]을 throw하며,
     * kotlinx.serialization 내부에서 [kotlinx.serialization.SerializationException]으로 wrap됩니다.
     *
     * @param decoder 디코더
     * @return 역직렬화된 [DnoteFormatVersion]
     */
    override fun deserialize(decoder: Decoder): DnoteFormatVersion {
        val raw = decoder.decodeString()
        return DnoteFormatVersion.parse(raw)
    }
}
