package com.starpiece.typen.document.storage.adapter.typen.serializer.typen.v3

import com.starpiece.typen.document.CorruptedContainerException
import java.io.OutputStream

/**
 * `.typen` 3.x 판 레코드 항목의 정수 부호 — 부호 없는 LEB128 varint 와 64 bit zigzag.
 *
 * zigzag 는 부호 있는 값을 부호 없는 값으로 접는다(0 → 0, −1 → 1, 1 → 2, −2 → 3 …) — 작은 차분이 짧은 varint 가 된다.
 */
internal class VarInt {

    /** [value] 를 부호 없는 varint 로 쓴다. [value] 는 0 이상이어야 한다. */
    fun writeUnsigned(out: OutputStream, value: Long) {
        require(value >= 0) { "unsigned varint must not be negative: $value" }
        var remaining = value
        while (remaining >= 0x80) {
            out.write(((remaining and 0x7F) or 0x80).toInt())
            remaining = remaining ushr 7
        }
        out.write(remaining.toInt())
    }

    /** [value] 를 zigzag 로 접어 varint 로 쓴다. */
    fun writeSigned(out: OutputStream, value: Long) {
        val folded = (value shl 1) xor (value shr 63)
        writeUnsignedBits(out, folded)
    }

    /** 부호 비트까지 64 bit 를 그대로 varint 로 쓴다(zigzag 결과는 음수 Long 으로 보일 수 있다). */
    private fun writeUnsignedBits(out: OutputStream, bits: Long) {
        var remaining = bits
        while ((remaining and 0x7FL.inv()) != 0L) {
            out.write(((remaining and 0x7F) or 0x80).toInt())
            remaining = remaining ushr 7
        }
        out.write(remaining.toInt())
    }

    /** 바이트 배열의 구간을 앞에서부터 읽는 커서. 구간을 벗어나면 [CorruptedContainerException]. */
    class Reader(private val bytes: ByteArray, start: Int, private val end: Int, private val entryName: String) {

        var position: Int = start

        /** 바이트 하나(0 ~ 255). */
        fun readByte(): Int {
            if (position >= end) corrupted("항목이 잘려 있습니다")
            return bytes[position++].toInt() and 0xFF
        }

        /**
         * 부호 없는 varint(최대 64 bit). 열 번째 바이트는 64 번째 비트 하나만 실을 수 있다 — 그 바이트에 다른 비트나
         * 이어짐 표시가 있으면 64 bit 를 넘는 값이라 손상이다.
         */
        fun readUnsignedBits(): Long {
            var result = 0L
            var shift = 0
            while (true) {
                val b = readByte()
                if (shift == LAST_BYTE_SHIFT && (b and 0xFE) != 0) corrupted("varint 가 64 bit 를 넘습니다")
                result = result or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) return result
                shift += 7
            }
        }

        /** zigzag varint 를 부호 있는 값으로 편다. */
        fun readSigned(): Long {
            val folded = readUnsignedBits()
            return (folded ushr 1) xor -(folded and 1)
        }

        /** 남은 구간 안에 들어가는 길이(바이트 수). */
        fun readLength(): Int {
            val value = readUnsignedBits()
            if (value < 0 || value > (end - position).toLong()) corrupted("길이가 항목을 넘습니다 (length=$value)")
            return value.toInt()
        }

        /** 항목 하나가 적어도 [minBytesPerItem] 바이트일 때 남은 구간에 들어갈 수 있는 개수. */
        fun readCount(minBytesPerItem: Int): Int {
            val value = readUnsignedBits()
            if (value < 0 || value > ((end - position) / minBytesPerItem).toLong()) {
                corrupted("개수가 항목을 넘습니다 (count=$value)")
            }
            return value.toInt()
        }

        /** big-endian 4 바이트. */
        fun readInt32(): Int {
            if (end - position < 4) corrupted("항목이 잘려 있습니다")
            val value = ((bytes[position].toInt() and 0xFF) shl 24) or
                ((bytes[position + 1].toInt() and 0xFF) shl 16) or
                ((bytes[position + 2].toInt() and 0xFF) shl 8) or
                (bytes[position + 3].toInt() and 0xFF)
            position += 4
            return value
        }

        /** [count] 바이트를 건너뛴다. */
        fun skip(count: Int) {
            if (count < 0 || count > end - position) corrupted("항목이 잘려 있습니다")
            position += count
        }

        /** 구간을 다 읽었는가. */
        val atEnd: Boolean get() = position == end

        fun corrupted(reason: String): Nothing =
            throw CorruptedContainerException("$reason (entry=$entryName)")
    }

    private companion object {
        /** 열 번째(마지막) varint 바이트의 자리 — 7 bit × 9. */
        const val LAST_BYTE_SHIFT = 63
    }
}
