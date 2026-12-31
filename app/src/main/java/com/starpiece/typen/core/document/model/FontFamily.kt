package com.starpiece.typen.core.document.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * 폰트 패밀리.
 *
 * 텍스트의 폰트 종류를 정의합니다. 세 패밀리 모두 앱에 내장한 Noto 폰트로 그리며,
 * 패밀리를 Typeface 로 바꾸는 일은 `core/typography` 의 FontResolver 가 맡습니다
 * (내장 폰트에 없는 글자만 시스템 폰트로 대체).
 *
 * @see TextFormat
 */
@Serializable
enum class FontFamily {
    /**
     * Sans Serif (고딕체)
     *
     * - 본문용 폰트
     * - 화면 가독성 우수
     * - 앱 내장 글꼴: Noto Sans KR
     * - MVP 기본값
     */
    SANS_SERIF,

    /**
     * Serif (명조체)
     *
     * - 공식 문서, 전통적 스타일
     * - 인쇄물 가독성 우수
     * - 앱 내장 글꼴: Noto Serif KR
     */
    SERIF,

    /**
     * Monospace (고정폭)
     *
     * - 코드, 데이터 표시용
     * - 모든 문자가 동일한 너비
     * - 앱 내장 글꼴: Noto Sans Mono (한글은 Noto Sans KR 로 대체)
     */
    MONOSPACE;

    companion object {
        /**
         * Android 폰트 패밀리 이름으로부터 FontFamily 생성
         *
         * 역직렬화 시 호환성을 위해 사용됩니다.
         *
         * @param familyName Android 폰트 패밀리 이름
         * @return 대응하는 FontFamily (없으면 SANS_SERIF)
         */
        fun fromAndroidFontFamily(familyName: String): FontFamily {
            return when (familyName.lowercase()) {
                "sans-serif", "sans serif", "arial", "helvetica" -> SANS_SERIF
                "serif", "times", "times new roman", "georgia" -> SERIF
                "monospace", "mono", "courier", "courier new", "consolas" -> MONOSPACE
                else -> SANS_SERIF // 기본값
            }
        }
    }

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
     *     @Serializable(with = FontFamily.Serializer::class)
     *     val fontFamily: FontFamily = FontFamily.SANS_SERIF,
     *     // ...
     * )
     * ```
     */
    object Serializer : KSerializer<FontFamily> {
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
}
