package com.starpiece.typen.architecture.sample.beta.domain

import com.starpiece.typen.architecture.sample.beta.BetaFailure
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/** 종류를 가리는 견본 — 열거형. */
enum class BetaColor { RED, BLUE }

/** 종류를 가리는 견본 — data object. */
data object BetaNone

/** 종류를 가리는 견본 — 타입 별칭. */
typealias BetaRecords = List<BetaRecord>

/** 종류를 가리는 견본 — 애너테이션. */
annotation class BetaMarker

/** 종류를 가리는 견본 — 앱의 예외를 거쳐 Throwable 에 닿는 예외. */
class BetaDeepFailure : BetaFailure("deep")

/** 종류를 가리는 견본 — 직렬화기 object. */
object BetaRecordSerializer : KSerializer<BetaRecord> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("BetaRecord", PrimitiveKind.INT)

    override fun serialize(encoder: Encoder, value: BetaRecord) = encoder.encodeInt(value.value)

    override fun deserialize(decoder: Decoder): BetaRecord = BetaRecord(decoder.decodeInt())
}
