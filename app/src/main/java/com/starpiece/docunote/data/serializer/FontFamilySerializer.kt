package com.starpiece.docunote.data.serializer

import com.starpiece.docunote.domain.document.model.FontFamily
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * FontFamily Custom Serializer
 *
 * 기존 JSON 문서 호환성을 위해 String 폰트 이름을 FontFamily enum으로 변환합니다.
 *
 * 직렬화:
 * - FontFamily.SANS_SERIF → "SANS_SERIF"
 * - FontFamily.SERIF → "SERIF"
 * - FontFamily.MONOSPACE → "MONOSPACE"
 *
 * 역직렬화:
 * - "SANS_SERIF" → FontFamily.SANS_SERIF (enum 이름)
 * - "Arial", "sans-serif" → FontFamily.SANS_SERIF (Android 폰트 이름)
 * - "serif", "Times New Roman" → FontFamily.SERIF
 * - "monospace", "Courier" → FontFamily.MONOSPACE
 *
 * 사용 예:
 * ```kotlin
 * @Serializable
 * data class TextFormat(
 *     @Serializable(with = FontFamilySerializer::class)
 *     val fontFamily: FontFamily = FontFamily.SANS_SERIF,
 *     // ...
 * )
 * ```
 */
object FontFamilySerializer : KSerializer<FontFamily> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("FontFamily", PrimitiveKind.STRING)

    /**
     * FontFamily를 String으로 직렬화
     *
     * enum 이름을 그대로 사용합니다.
     * 예: FontFamily.SANS_SERIF → "SANS_SERIF"
     *
     * @param encoder 인코더
     * @param value 직렬화할 FontFamily
     */
    override fun serialize(encoder: Encoder, value: FontFamily) {
        encoder.encodeString(value.name) // "SANS_SERIF", "SERIF", "MONOSPACE"
    }

    /**
     * String을 FontFamily로 역직렬화
     *
     * 기존 JSON 호환성을 위해 두 가지 형식 지원:
     * 1. Enum 이름 ("SANS_SERIF", "SERIF", "MONOSPACE")
     * 2. Android 폰트 이름 ("Arial", "sans-serif", "Times New Roman", "Courier", etc.)
     *
     * @param decoder 디코더
     * @return 역직렬화된 FontFamily
     */
    override fun deserialize(decoder: Decoder): FontFamily {
        val name = decoder.decodeString()
        return try {
            // 1. Enum 이름으로 먼저 시도 (새 형식)
            FontFamily.valueOf(name.uppercase())
        } catch (e: IllegalArgumentException) {
            // 2. 실패 시 Android 폰트 이름으로 매핑 (기존 형식)
            FontFamily.fromAndroidFontFamily(name)
        }
    }
}
