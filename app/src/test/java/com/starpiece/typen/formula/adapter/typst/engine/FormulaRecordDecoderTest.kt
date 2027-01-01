package com.starpiece.typen.formula.adapter.typst.engine

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.FormulaCurveCommand
import com.starpiece.typen.document.FormulaDiagnostic
import com.starpiece.typen.document.FormulaDisplay
import com.starpiece.typen.document.FormulaFailureKind
import com.starpiece.typen.document.FormulaFillRule
import com.starpiece.typen.document.FormulaFont
import com.starpiece.typen.document.FormulaGeometry
import com.starpiece.typen.document.FormulaItem
import com.starpiece.typen.document.FormulaLayout
import com.starpiece.typen.document.FormulaLayoutKey
import com.starpiece.typen.document.FormulaPaint
import com.starpiece.typen.document.FormulaStroke
import com.starpiece.typen.document.FormulaTransform
import com.starpiece.typen.document.FormulaTypesetResult
import com.starpiece.typen.document.LineCap
import com.starpiece.typen.document.LineJoin
import org.junit.Test

/**
 * 레코드 v1 해독 — 손으로 쓴 바이트([FormulaRecordBytes])를 오라클로, pt → EMU 는 12,700 배를 손으로 계산한 리터럴.
 */
class FormulaRecordDecoderTest {

    private val key = FormulaLayoutKey("s".repeat(64), FormulaDisplay.INLINE, 22, "f".repeat(64), "typst 0.15.1")

    private fun failure(record: ByteArray) = FormulaRecordDecoder().decode(record, key) as FormulaTypesetResult.Failure

    @Test
    fun `glyph record becomes a layout in EMU`() {
        val record = FormulaRecordBytes.ok()
            .f64(6.292).f64(4.862).f64(0.121) // advance · ascent · descent
            .u32(1)
            .u8(1).u8(0).f64(11.0).u8(0).u32(1) // 글리프 묶음: 수식 폰트 · 11pt · 기본 칠 · 1 개
            .u16(3570).f64(0.0).f64(0.0)
            .bytes()

        assertThat(FormulaRecordDecoder().decode(record, key)).isEqualTo(
            FormulaTypesetResult.Success(
                FormulaLayout(
                    advance = Emu(79_908), // 6.292 × 12,700 = 79,908.4
                    ascent = Emu(61_747), // 4.862 × 12,700 = 61,747.4
                    descent = Emu(1_537), // 0.121 × 12,700 = 1,536.7
                    items = listOf(FormulaItem.Glyphs(FormulaFont.MATH, Emu(139_700), listOf(3570), listOf(Emu(0L)), listOf(Emu(0L)), FormulaPaint.RunColor)),
                    key = key,
                )
            )
        )
    }

    @Test
    fun `shape record keeps its origin, stroke and dash`() {
        val record = FormulaRecordBytes.ok()
            .f64(1.0).f64(1.0).f64(0.0)
            .u32(1)
            .u8(2).f64(1.1).f64(-2.75) // 도형 원점
            .u8(1).f64(4.774).f64(0.0) // 선
            .u8(0) // 채움 없음
            .u8(1) // 채움 규칙 EVEN_ODD
            .u8(1).u8(1).u32(0xFF000000L).f64(0.528).u8(1).u8(2).f64(4.0) // 선: 단색 검정 · 두께 · ROUND · BEVEL · miter
            .u32(2).f64(1.0).f64(0.5).f64(0.25) // dash 2 개 · phase
            .bytes()

        val layout = (FormulaRecordDecoder().decode(record, key) as FormulaTypesetResult.Success).layout
        assertThat(layout.items).containsExactly(
            FormulaItem.Shape(
                x = Emu(13_970), y = Emu(-34_925),
                geometry = FormulaGeometry.Line(dx = Emu(60_630), dy = Emu(0)), // 4.774 × 12,700 = 60,629.8
                fill = null,
                fillRule = FormulaFillRule.EVEN_ODD,
                stroke = FormulaStroke(
                    paint = FormulaPaint.Solid(0xFF000000.toInt()),
                    thickness = Emu(6_706), // 0.528 × 12,700 = 6,705.6
                    cap = LineCap.ROUND,
                    join = LineJoin.BEVEL,
                    miterLimit = 4.0,
                    dash = listOf(Emu(12_700L), Emu(6_350L)),
                    dashPhase = Emu(3_175),
                ),
            )
        )
    }

    @Test
    fun `group record keeps transform, clip curve and nested items`() {
        val record = FormulaRecordBytes.ok()
            .f64(1.0).f64(1.0).f64(0.0)
            .u32(1)
            .u8(3).f64(0.0).f64(1.0).f64(-1.0).f64(0.0).f64(2.0).f64(3.0) // sx ky kx sy tx ty
            .u8(1).u8(3).u32(4) // clip 곡선 명령 4 개
            .u8(1).f64(0.0).f64(0.0)
            .u8(2).f64(1.0).f64(0.0)
            .u8(3).f64(1.0).f64(0.5).f64(0.5).f64(1.0).f64(0.0).f64(1.0)
            .u8(4)
            .u32(1)
            .u8(1).u8(1).f64(2.0).u8(1).u32(0xFF102030L).u32(1).u16(3).f64(0.0).f64(-1.0)
            .bytes()

        val layout = (FormulaRecordDecoder().decode(record, key) as FormulaTypesetResult.Success).layout
        assertThat(layout.items).containsExactly(
            FormulaItem.Group(
                transform = FormulaTransform(0.0, 1.0, -1.0, 0.0, Emu(25_400), Emu(38_100)),
                clip = FormulaGeometry.Curve(
                    listOf(
                        FormulaCurveCommand.MoveTo(Emu(0), Emu(0)),
                        FormulaCurveCommand.LineTo(Emu(12_700), Emu(0)),
                        FormulaCurveCommand.CubicTo(Emu(12_700), Emu(6_350), Emu(6_350), Emu(12_700), Emu(0), Emu(12_700)),
                        FormulaCurveCommand.Close,
                    )
                ),
                items = listOf(
                    FormulaItem.Glyphs(FormulaFont.TEXT, Emu(25_400), listOf(3), listOf(Emu(0L)), listOf(Emu(-12_700L)), FormulaPaint.Solid(0xFF102030.toInt()))
                ),
            )
        )
    }

    @Test
    fun `source error record keeps half open ranges and missing positions`() {
        val record = FormulaRecordBytes.sourceError()
            .u32(2)
            .str("unclosed delimiter").u32(4).u32(7)
            .str("outside").u32(0xFFFF_FFFFL).u32(0xFFFF_FFFFL)
            .bytes()

        assertThat(failure(record)).isEqualTo(
            FormulaTypesetResult.Failure(
                FormulaFailureKind.SOURCE_ERROR,
                listOf(FormulaDiagnostic("unclosed delimiter", 4 until 7), FormulaDiagnostic("outside", null)),
            )
        )
    }

    @Test
    fun `panic record is an engine panic`() {
        assertThat(failure(FormulaRecordBytes.panicRecord("formula engine panicked: boom"))).isEqualTo(
            FormulaTypesetResult.Failure(FormulaFailureKind.ENGINE_PANIC, listOf(FormulaDiagnostic("formula engine panicked: boom", null)))
        )
    }

    @Test
    fun `rust fixed byte records decode to the same values`() {
        // Rust record.rs 테스트 fixed_bytes_of_small_records 의 바이트 그대로 — 두 언어가 같은 형식을 읽고 쓴다
        val layoutBytes = byteArrayOf(
            'D'.code.toByte(), 'N'.code.toByte(), 'F'.code.toByte(), 'R'.code.toByte(), 1, 0, 0,
            *le(1.0), *le(0.5), *le(0.25),
            1, 0, 0, 0, 1, 1, *le(2.0), 1, 0x30, 0x20, 0x10, 0xFF.toByte(), 1, 0, 0, 0, 3, 0, *le(0.0), *le(-1.0),
        )
        assertThat((FormulaRecordDecoder().decode(layoutBytes, key) as FormulaTypesetResult.Success).layout).isEqualTo(
            FormulaLayout(
                advance = Emu(12_700), ascent = Emu(6_350), descent = Emu(3_175),
                items = listOf(FormulaItem.Glyphs(FormulaFont.TEXT, Emu(25_400), listOf(3), listOf(Emu(0L)), listOf(Emu(-12_700L)), FormulaPaint.Solid(0xFF102030.toInt()))),
                key = key,
            )
        )
        val errorBytes = byteArrayOf(
            'D'.code.toByte(), 'N'.code.toByte(), 'F'.code.toByte(), 'R'.code.toByte(), 1, 0, 1,
            1, 0, 0, 0, 1, 0, 0, 0, 'e'.code.toByte(), -1, -1, -1, -1, -1, -1, -1, -1,
        )
        assertThat(failure(errorBytes).diagnostics).containsExactly(FormulaDiagnostic("e", null))
    }

    @Test
    fun `rust fixed shape and group record decodes to the same values`() {
        // Rust record.rs 테스트 fixed_bytes_of_shape_and_group_records 의 바이트 그대로
        val bytes = byteArrayOf(
            'D'.code.toByte(), 'N'.code.toByte(), 'F'.code.toByte(), 'R'.code.toByte(), 1, 0, 0,
            *le(0.0), *le(0.0), *le(0.0),
            2, 0, 0, 0,
            // 도형: 원점 (1, -2) · 선 (3, 0) · 채움 없음 · 채움 규칙 0 · 선 있음(기본 칠 · 0.5 · ROUND · BEVEL · 4 · dash [1, 2] · 0.5)
            2, *le(1.0), *le(-2.0), 1, *le(3.0), *le(0.0), 0, 0, 1, 0, *le(0.5), 1, 2, *le(4.0), 2, 0, 0, 0, *le(1.0), *le(2.0), *le(0.5),
            // 그룹: 변환 [1, 0, 0, 1, 2, 3] · clip 있음(곡선 명령 4 개) · 자식 1 개
            3, *le(1.0), *le(0.0), *le(0.0), *le(1.0), *le(2.0), *le(3.0),
            1, 3, 4, 0, 0, 0,
            1, *le(0.0), *le(0.0),
            2, *le(1.0), *le(0.0),
            3, *le(1.0), *le(1.0), *le(0.5), *le(1.0), *le(0.0), *le(1.0),
            4,
            1, 0, 0, 0,
            // 자식 도형: 원점 (0, 0) · 사각형 1 × 2 · 채움 단색 0xFF102030 · 채움 규칙 1 · 선 없음
            2, *le(0.0), *le(0.0), 2, *le(1.0), *le(2.0), 1, 1, 0x30, 0x20, 0x10, 0xFF.toByte(), 1, 0,
        )
        assertThat((FormulaRecordDecoder().decode(bytes, key) as FormulaTypesetResult.Success).layout.items).containsExactly(
            FormulaItem.Shape(
                x = Emu(12_700), y = Emu(-25_400),
                geometry = FormulaGeometry.Line(dx = Emu(38_100), dy = Emu(0)),
                fill = null,
                fillRule = FormulaFillRule.NON_ZERO,
                stroke = FormulaStroke(FormulaPaint.RunColor, Emu(6_350), LineCap.ROUND, LineJoin.BEVEL, 4.0, listOf(Emu(12_700L), Emu(25_400L)), Emu(6_350)),
            ),
            FormulaItem.Group(
                transform = FormulaTransform(1.0, 0.0, 0.0, 1.0, Emu(25_400), Emu(38_100)),
                clip = FormulaGeometry.Curve(
                    listOf(
                        FormulaCurveCommand.MoveTo(Emu(0), Emu(0)),
                        FormulaCurveCommand.LineTo(Emu(12_700), Emu(0)),
                        FormulaCurveCommand.CubicTo(Emu(12_700), Emu(12_700), Emu(6_350), Emu(12_700), Emu(0), Emu(12_700)),
                        FormulaCurveCommand.Close,
                    )
                ),
                items = listOf(
                    FormulaItem.Shape(
                        x = Emu(0), y = Emu(0),
                        geometry = FormulaGeometry.Rect(width = Emu(12_700), height = Emu(25_400)),
                        fill = FormulaPaint.Solid(0xFF102030.toInt()),
                        fillRule = FormulaFillRule.EVEN_ODD,
                        stroke = null,
                    )
                ),
            ),
        ).inOrder()
    }

    @Test
    fun `malformed records are engine panics`() {
        val truncated = FormulaRecordBytes.emptySuccess().copyOf(10)
        val badMagic = FormulaRecordBytes.emptySuccess().also { it[0] = 'X'.code.toByte() }
        val badVersion = FormulaRecordBytes.emptySuccess().also { it[4] = 2 }
        val trailing = FormulaRecordBytes.emptySuccess() + byteArrayOf(0)
        val notFinite = FormulaRecordBytes.ok().f64(Double.NaN).f64(0.0).f64(0.0).u32(0).bytes()
        val hugeCount = FormulaRecordBytes.ok().f64(0.0).f64(0.0).f64(0.0).u32(0xFFFF_FFFFL).bytes()

        for (record in listOf(truncated, badMagic, badVersion, trailing, notFinite, hugeCount)) {
            val result = failure(record)
            assertThat(result.kind).isEqualTo(FormulaFailureKind.ENGINE_PANIC)
            assertThat(result.diagnostics.single().message).startsWith("malformed record: ")
        }
    }

    private fun le(v: Double): ByteArray =
        java.nio.ByteBuffer.allocate(8).order(java.nio.ByteOrder.LITTLE_ENDIAN).putDouble(v).array()
}
