package com.starpiece.docunote.presentation.formula.engine

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 테스트용 레코드 v1 바이트 작성기 — 형식 정본(Rust `src/record.rs` 머리 주석)을 손으로 따라 쓴다.
 * 해독기 코드를 쓰지 않으므로 해독기의 독립 오라클이다.
 */
internal class FormulaRecordBytes private constructor(status: Int) {
    private val out = ByteArrayOutputStream()

    init {
        out.write("DNFR".toByteArray())
        u16(1)
        u8(status)
    }

    fun u8(v: Int) = apply { out.write(v) }
    fun u16(v: Int) = apply { put(2) { it.putShort(v.toShort()) } }
    fun u32(v: Long) = apply { put(4) { it.putInt(v.toInt()) } }
    fun f64(v: Double) = apply { put(8) { it.putDouble(v) } }
    fun str(s: String) = apply {
        val bytes = s.toByteArray(Charsets.UTF_8)
        u32(bytes.size.toLong())
        out.write(bytes)
    }

    fun bytes(): ByteArray = out.toByteArray()

    private fun put(n: Int, write: (ByteBuffer) -> Unit) {
        val buffer = ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN)
        write(buffer)
        out.write(buffer.array())
    }

    companion object {
        fun ok() = FormulaRecordBytes(0)
        fun sourceError() = FormulaRecordBytes(1)
        fun panic() = FormulaRecordBytes(2)

        /** 항목 없는 성공 레코드 — advance · ascent · descent(pt). */
        fun emptySuccess(advance: Double = 1.0, ascent: Double = 1.0, descent: Double = 0.0): ByteArray =
            ok().f64(advance).f64(ascent).f64(descent).u32(0).bytes()

        /** 엔진 패닉 레코드. */
        fun panicRecord(message: String): ByteArray = panic().str(message).bytes()
    }
}
