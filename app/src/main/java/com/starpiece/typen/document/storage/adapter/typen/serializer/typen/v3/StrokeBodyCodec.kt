package com.starpiece.typen.document.storage.adapter.typen.serializer.typen.v3

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.StrokeBody
import com.starpiece.typen.document.StrokePoint
import java.io.ByteArrayOutputStream

/**
 * 획 원본(`pages/{pageId}/strokes` 항목)의 레코드 payload 부호.
 *
 * ```
 * payload = n varint · n × ( zigzag Δx · zigzag Δy · pressure f32 big-endian 4 B · zigzag Δt )
 * ```
 *
 * x · y 는 [StrokeBody.points] 의 원점 상대 EMU 그대로, 차분의 기준은 직전 점(첫 점은 0). 필압은 `Float` 의 비트를 그대로 쓰고
 * 시각도 직전 점과의 차분이다 — 원본을 비트 단위로 되살린다(관용 정규화 없음).
 */
internal class StrokeBodyCodec(private val varInt: VarInt) {

    /** [body] 의 payload. */
    fun encodePayload(body: StrokeBody): ByteArray {
        val out = ByteArrayOutputStream()
        val points = body.points
        varInt.writeUnsigned(out, points.size.toLong())
        var previousX = 0L
        var previousY = 0L
        var previousT = 0L
        for (point in points) {
            varInt.writeSigned(out, point.x.value - previousX)
            varInt.writeSigned(out, point.y.value - previousY)
            val bits = point.pressure.toRawBits()
            out.write(bits ushr 24)
            out.write(bits ushr 16)
            out.write(bits ushr 8)
            out.write(bits)
            varInt.writeSigned(out, point.timestamp - previousT)
            previousX = point.x.value
            previousY = point.y.value
            previousT = point.timestamp
        }
        return out.toByteArray()
    }

    /**
     * [bytes] 의 [offset] 부터 [length] 바이트를 획 원본으로 되살린다.
     *
     * @throws com.starpiece.typen.document.CorruptedContainerException 잘렸거나 남는 바이트가 있는 경우.
     */
    fun decodePayload(bytes: ByteArray, offset: Int, length: Int, entryName: String): StrokeBody {
        val reader = VarInt.Reader(bytes, offset, offset + length, entryName)
        val count = reader.readCount(MIN_POINT_BYTES)
        val points = ArrayList<StrokePoint>(count)
        var x = 0L
        var y = 0L
        var t = 0L
        repeat(count) {
            x += reader.readSigned()
            y += reader.readSigned()
            val pressure = Float.fromBits(reader.readInt32())
            t += reader.readSigned()
            points += StrokePoint(x = Emu(x), y = Emu(y), pressure = pressure, timestamp = t)
        }
        if (!reader.atEnd) reader.corrupted("획 원본 레코드 끝에 남는 바이트가 있습니다")
        return StrokeBody(points)
    }

    companion object {
        /** 항목 머리의 매직. */
        const val MAGIC: String = "DNSB"

        /** 점 하나의 최소 바이트 — Δx 1 · Δy 1 · 필압 4 · Δt 1. */
        private const val MIN_POINT_BYTES = 7
    }
}
