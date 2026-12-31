package com.starpiece.typen.core.storage.serializer.typen.v3

import com.starpiece.typen.core.document.body.StrokeLod
import com.starpiece.typen.core.document.body.StrokeLodFactory
import java.io.ByteArrayOutputStream

/**
 * 획 LOD(`pages/{pageId}/lod` 항목)의 레코드 payload 부호.
 *
 * ```
 * payload = n varint · n × ( zigzag Δx · zigzag Δy · pressureStep u8 )
 * ```
 *
 * x · y 는 [StrokeLod] 의 원점 상대 EMU(`Int`), 차분의 기준은 직전 점(첫 점은 0). 되살린 좌표가 `Int` 범위를 넘으면 손상이다.
 */
internal class StrokeLodCodec(private val varInt: VarInt) {

    /** [lod] 의 payload. */
    fun encodePayload(lod: StrokeLod): ByteArray {
        val out = ByteArrayOutputStream()
        varInt.writeUnsigned(out, lod.size.toLong())
        var previousX = 0L
        var previousY = 0L
        for (i in 0 until lod.size) {
            val x = lod.x(i).toLong()
            val y = lod.y(i).toLong()
            varInt.writeSigned(out, x - previousX)
            varInt.writeSigned(out, y - previousY)
            out.write(lod.pressureStep(i))
            previousX = x
            previousY = y
        }
        return out.toByteArray()
    }

    /**
     * [bytes] 의 [offset] 부터 [length] 바이트를 획 LOD 로 되살린다.
     *
     * @throws com.starpiece.typen.core.document.exception.CorruptedContainerException 잘렸거나 남는 바이트가 있거나 좌표가 `Int`
     *   범위를 넘는 경우.
     * @param lods 되살린 좌표 · 필압 단계로 LOD 를 만드는 자리.
     */
    fun decodePayload(bytes: ByteArray, offset: Int, length: Int, entryName: String, lods: StrokeLodFactory): StrokeLod {
        val reader = VarInt.Reader(bytes, offset, offset + length, entryName)
        val count = reader.readCount(MIN_POINT_BYTES)
        val xs = IntArray(count)
        val ys = IntArray(count)
        val pressures = ByteArray(count)
        var x = 0L
        var y = 0L
        for (i in 0 until count) {
            x += reader.readSigned()
            y += reader.readSigned()
            if (x !in Int.MIN_VALUE..Int.MAX_VALUE || y !in Int.MIN_VALUE..Int.MAX_VALUE) {
                reader.corrupted("획 LOD 좌표가 Int 범위를 넘습니다")
            }
            xs[i] = x.toInt()
            ys[i] = y.toInt()
            pressures[i] = reader.readByte().toByte()
        }
        if (!reader.atEnd) reader.corrupted("획 LOD 레코드 끝에 남는 바이트가 있습니다")
        return lods.restore(xs, ys, pressures)
    }

    companion object {
        /** 항목 머리의 매직. */
        const val MAGIC: String = "DNSL"

        /** 점 하나의 최소 바이트 — Δx 1 · Δy 1 · 필압 1. */
        private const val MIN_POINT_BYTES = 3
    }
}
