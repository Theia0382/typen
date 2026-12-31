package com.starpiece.typen.core.formula.engine

import com.starpiece.typen.core.document.formula.FormulaCurveCommand
import com.starpiece.typen.core.document.formula.FormulaDiagnostic
import com.starpiece.typen.core.document.formula.FormulaFailureKind
import com.starpiece.typen.core.document.formula.FormulaFillRule
import com.starpiece.typen.core.document.formula.FormulaFont
import com.starpiece.typen.core.document.formula.FormulaGeometry
import com.starpiece.typen.core.document.formula.FormulaItem
import com.starpiece.typen.core.document.formula.FormulaLayout
import com.starpiece.typen.core.document.formula.FormulaLayoutKey
import com.starpiece.typen.core.document.formula.FormulaPaint
import com.starpiece.typen.core.document.formula.FormulaStroke
import com.starpiece.typen.core.document.formula.FormulaTransform
import com.starpiece.typen.core.document.formula.FormulaTypesetResult
import com.starpiece.typen.core.document.geometry.CoordinateSystem
import com.starpiece.typen.core.document.shape.LineCap
import com.starpiece.typen.core.document.shape.LineJoin
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 엔진 레코드 v1 → 조판 결과.
 *
 * 레코드 형식의 정본은 Rust `src/record.rs` 머리 주석이다(little-endian, 길이 · 위치는 pt, 문자열은 u32 바이트 수 + UTF-8,
 * 있음 · 없음은 u8). pt 는 [CoordinateSystem.pointToEMURounded] 로만 EMU 가 된다. 형식에 맞지 않는 레코드(마법 수 · 판 ·
 * 태그 · 길이 · 남는 바이트)는 엔진 결함으로 보고 [FormulaFailureKind.ENGINE_PANIC] 을 돌려준다.
 */
internal class FormulaRecordDecoder {

    /** [record] 를 해독한다. 성공 결과에는 [key] 를 붙인다. */
    fun decode(record: ByteArray, key: FormulaLayoutKey): FormulaTypesetResult = try {
        Reader(ByteBuffer.wrap(record).order(ByteOrder.LITTLE_ENDIAN)).run {
            check(bytes(4).contentEquals(MAGIC)) { "bad magic" }
            val version = u16()
            check(version == VERSION) { "unsupported version $version" }
            val result = when (val status = u8()) {
                STATUS_OK -> FormulaTypesetResult.Success(
                    FormulaLayout(advance = emu(), ascent = emu(), descent = emu(), items = items(), key = key)
                )
                STATUS_SOURCE_ERROR -> FormulaTypesetResult.Failure(
                    FormulaFailureKind.SOURCE_ERROR,
                    List(u32Count()) { FormulaDiagnostic(string(), range()) },
                )
                STATUS_ENGINE_PANIC -> FormulaTypesetResult.Failure(
                    FormulaFailureKind.ENGINE_PANIC,
                    listOf(FormulaDiagnostic(string(), null)),
                )
                else -> error("unknown status $status")
            }
            check(!buffer.hasRemaining()) { "${buffer.remaining()} trailing bytes" }
            result
        }
    } catch (e: IllegalStateException) {
        malformed(e.message)
    } catch (e: IllegalArgumentException) {
        // 길이 · 위치 값이 환산 정의역(유한 · |pt| ≤ 10000) 밖
        malformed(e.message)
    } catch (e: BufferUnderflowException) {
        malformed("truncated")
    }

    private fun malformed(detail: String?) = FormulaTypesetResult.Failure(
        FormulaFailureKind.ENGINE_PANIC,
        listOf(FormulaDiagnostic("malformed record: $detail", null)),
    )

    private class Reader(val buffer: ByteBuffer) {
        fun bytes(n: Int): ByteArray = ByteArray(n).also { buffer.get(it) }
        fun u8(): Int = buffer.get().toInt() and 0xFF
        fun u16(): Int = buffer.short.toInt() and 0xFFFF
        fun u32(): Long = buffer.int.toLong() and 0xFFFF_FFFFL
        fun f64(): Double = buffer.double
        fun emu(): Long = CoordinateSystem.pointToEMURounded(f64())

        /** 개수 u32 — 남은 바이트보다 많으면 잘린 레코드다(거대한 목록 할당을 막는다). */
        fun u32Count(): Int {
            val n = u32()
            check(n <= buffer.remaining()) { "count $n exceeds remaining ${buffer.remaining()}" }
            return n.toInt()
        }

        fun string(): String = String(bytes(u32Count()), Charsets.UTF_8)

        fun range(): IntRange? {
            val start = u32()
            val end = u32()
            if (start == NO_POSITION && end == NO_POSITION) return null
            check(start <= end) { "diagnostic range $start..$end" }
            return start.toInt() until end.toInt()
        }

        fun paint(): FormulaPaint = when (val tag = u8()) {
            0 -> FormulaPaint.RunColor
            1 -> FormulaPaint.Solid(u32().toInt())
            else -> error("unknown paint $tag")
        }

        fun geometry(): FormulaGeometry = when (val tag = u8()) {
            1 -> FormulaGeometry.Line(dx = emu(), dy = emu())
            2 -> FormulaGeometry.Rect(width = emu(), height = emu())
            3 -> curve()
            else -> error("unknown geometry $tag")
        }

        fun curve(): FormulaGeometry.Curve = FormulaGeometry.Curve(
            List(u32Count()) {
                when (val op = u8()) {
                    1 -> FormulaCurveCommand.MoveTo(emu(), emu())
                    2 -> FormulaCurveCommand.LineTo(emu(), emu())
                    3 -> FormulaCurveCommand.CubicTo(emu(), emu(), emu(), emu(), emu(), emu())
                    4 -> FormulaCurveCommand.Close
                    else -> error("unknown curve op $op")
                }
            }
        )

        fun items(): List<FormulaItem> = List(u32Count()) { item() }

        fun item(): FormulaItem = when (val tag = u8()) {
            1 -> glyphs()
            2 -> shape()
            3 -> group()
            else -> error("unknown item $tag")
        }

        fun glyphs(): FormulaItem.Glyphs {
            val font = when (val f = u8()) {
                0 -> FormulaFont.MATH
                1 -> FormulaFont.TEXT
                else -> error("unknown font $f")
            }
            val size = emu()
            val paint = paint()
            val count = u32Count()
            val ids = ArrayList<Int>(count)
            val xs = ArrayList<Long>(count)
            val ys = ArrayList<Long>(count)
            repeat(count) {
                ids += u16()
                xs += emu()
                ys += emu()
            }
            return FormulaItem.Glyphs(font, size, ids, xs, ys, paint)
        }

        fun shape(): FormulaItem.Shape {
            val x = emu()
            val y = emu()
            val geometry = geometry()
            val fill = if (flag()) paint() else null
            val fillRule = when (val r = u8()) {
                0 -> FormulaFillRule.NON_ZERO
                1 -> FormulaFillRule.EVEN_ODD
                else -> error("unknown fill rule $r")
            }
            val stroke = if (flag()) stroke() else null
            return FormulaItem.Shape(x, y, geometry, fill, fillRule, stroke)
        }

        fun stroke(): FormulaStroke {
            val paint = paint()
            val thickness = emu()
            val cap = when (val c = u8()) {
                0 -> LineCap.BUTT
                1 -> LineCap.ROUND
                2 -> LineCap.SQUARE
                else -> error("unknown cap $c")
            }
            val join = when (val j = u8()) {
                0 -> LineJoin.MITER
                1 -> LineJoin.ROUND
                2 -> LineJoin.BEVEL
                else -> error("unknown join $j")
            }
            val miter = f64()
            val dash = List(u32Count()) { emu() }
            val phase = emu()
            return FormulaStroke(paint, thickness, cap, join, miter, dash, phase)
        }

        fun group(): FormulaItem.Group {
            val sx = f64()
            val ky = f64()
            val kx = f64()
            val sy = f64()
            val tx = emu()
            val ty = emu()
            val clip = if (flag()) {
                geometry() as? FormulaGeometry.Curve ?: error("clip is not a curve")
            } else {
                null
            }
            return FormulaItem.Group(FormulaTransform(sx, ky, kx, sy, tx, ty), clip, items())
        }

        fun flag(): Boolean = when (val b = u8()) {
            0 -> false
            1 -> true
            else -> error("bad flag $b")
        }
    }

    private companion object {
        val MAGIC = byteArrayOf('D'.code.toByte(), 'N'.code.toByte(), 'F'.code.toByte(), 'R'.code.toByte())

        const val VERSION = 1

        const val STATUS_OK = 0

        const val STATUS_SOURCE_ERROR = 1

        const val STATUS_ENGINE_PANIC = 2

        /** 진단 위치 없음 표지 — 시작 · 끝이 둘 다 이 값이면 소스 밖이다. */
        const val NO_POSITION = 0xFFFF_FFFFL
    }
}
