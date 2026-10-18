package com.starpiece.docunote.presentation.formula

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.formula.FormulaDisplay
import com.starpiece.docunote.domain.formula.FormulaFailureKind
import com.starpiece.docunote.domain.formula.FormulaFont
import com.starpiece.docunote.domain.formula.FormulaGeometry
import com.starpiece.docunote.domain.formula.FormulaItem
import com.starpiece.docunote.domain.formula.FormulaLayout
import com.starpiece.docunote.domain.formula.FormulaPaint
import com.starpiece.docunote.domain.formula.FormulaRequest
import com.starpiece.docunote.domain.formula.FormulaTypesetResult
import com.starpiece.docunote.presentation.formula.engine.FormulaEngineBinding
import com.starpiece.docunote.presentation.formula.engine.TypstNativeBinding
import com.starpiece.docunote.presentation.layout.FontResolver
import io.mockk.mockk
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/**
 * 실제 typst 엔진(호스트용 네이티브 라이브러리 — 단위 테스트 태스크가 빌드해 `java.library.path` 에 둔다)으로 조판 포트를 검사한다.
 *
 * 오라클은 수식 폰트 New Computer Modern Math Book 의 테이블 값이다(`head.unitsPerEm` = 1000, `hmtx` advance — 글리프
 * 3570(𝑥, U+1D465 — `cmap`) 572 · 첨자 크기 `2`(GSUB `ssty` 변형) 569, MATH 상수 `ScriptPercentScaleDown` 70 ·
 * `SpaceAfterScript` 56 · `FractionRuleThickness` 48). Noto Sans KR `cmap` U+D55C → 20904 · U+AE00 → 10828.
 * 글리프 경계 상자(CFF): 3570 yMax 442 · yMin −11. EMU 는 pt × 12,700 을 손으로 계산한 값이다.
 */
class TypstEngineIntegrationTest {

    /** 앱 자산의 수식 World 폰트를 파일에서 읽는다 — 경로는 앱과 같은 FontResolver 상수. */
    private object HostFonts : FormulaFontSource {
        private val assets = File(System.getProperty("docunote.formula.fontDir")!!).parentFile
        override val mathFontBytes = File(assets, FontResolver.ASSET_FORMULA_MATH).readBytes()
        override val textFontBytes = File(assets, FontResolver.ASSET_NOTO_SANS_CJK_REGULAR).readBytes()
        override val fontDigest = FormulaFontSource.digestOf(mathFontBytes, textFontBytes)
    }

    /** 실제 엔진을 감싸 World 생성 횟수를 센다. */
    private class CountingEngine : FormulaEngineBinding by TypstNativeBinding {
        val creates = AtomicInteger()
        override fun create(mathFont: ByteArray, textFont: ByteArray): Long =
            TypstNativeBinding.create(mathFont, textFont).also { creates.incrementAndGet() }
    }

    private fun typesetter(timeoutMillis: Long = 10_000, engine: FormulaEngineBinding = TypstNativeBinding) =
        TypstFormulaTypesetter(HostFonts, mockk<Logger>(relaxed = true), timeoutMillis, engine)

    private val t = typesetter()

    private fun layout(source: String, display: FormulaDisplay = FormulaDisplay.INLINE, halfPoints: Int = 22): FormulaLayout =
        (t.typeset(FormulaRequest(source, display, halfPoints)) as FormulaTypesetResult.Success).layout

    private fun failure(source: String, typesetter: TypstFormulaTypesetter = t) =
        typesetter.typeset(FormulaRequest(source, FormulaDisplay.INLINE, 22)) as FormulaTypesetResult.Failure

    private fun glyphRuns(items: List<FormulaItem>): List<FormulaItem.Glyphs> = items.flatMap {
        when (it) {
            is FormulaItem.Glyphs -> listOf(it)
            is FormulaItem.Group -> glyphRuns(it.items)
            is FormulaItem.Shape -> emptyList()
        }
    }

    @Test
    fun `single glyph advance comes from hmtx`() {
        val l = layout("x")
        assertThat(l.advance).isEqualTo(79_908L) // 572 × 11 / 1000 = 6.292pt
        assertThat(l.items).containsExactly(
            FormulaItem.Glyphs(FormulaFont.MATH, 139_700, listOf(3570), listOf(0L), listOf(0L), FormulaPaint.RunColor)
        )
        assertThat(l.key.engineVersion).isEqualTo("typst 0.15.1")
    }

    @Test
    fun `superscript is scaled and sits above the baseline`() {
        val l = layout("x^2")
        val runs = glyphRuns(l.items)
        assertThat(runs).hasSize(2)
        assertThat(runs[1].size).isEqualTo(97_790L) // 11 × 0.70 = 7.7pt
        assertThat(l.advance).isEqualTo(143_374L) // (572 × 11 + 569 × 7.7 + 56 × 11) / 1000 = 11.2893pt
        assertThat(runs[1].ys.single()).isLessThan(0L)
    }

    @Test
    fun `fraction rule thickness comes from the math table`() {
        val l = layout("frac(a, b)")
        val rule = l.items.filterIsInstance<FormulaItem.Shape>().single()
        assertThat(rule.stroke!!.thickness).isEqualTo(6_706L) // 48 × 11 / 1000 = 0.528pt
        assertThat(rule.stroke!!.paint).isEqualTo(FormulaPaint.RunColor)
        assertThat(rule.x).isGreaterThan(0L)
        assertThat((rule.geometry as FormulaGeometry.Line).dy).isEqualTo(0L)
        assertThat(l.descent).isGreaterThan(0L)
    }

    @Test
    fun `ascent and descent are the glyph ink extents`() {
        // 𝑥 경계 상자 yMax 442 · yMin −11 — 11pt: 4.862pt · 0.121pt, 22pt: 9.724pt · 0.242pt (× 12,700, 반올림)
        val small = layout("x", halfPoints = 22)
        assertThat(small.ascent).isEqualTo(61_747L)
        assertThat(small.descent).isEqualTo(1_537L)
        val large = layout("x", halfPoints = 44)
        assertThat(large.ascent).isEqualTo(123_495L)
        assertThat(large.descent).isEqualTo(3_073L)
    }

    @Test
    fun `typesets at the requested size`() {
        assertThat(layout("x", halfPoints = 44).advance).isEqualTo(159_817L) // 572 × 22 / 1000 = 12.584pt
        assertThat(layout("x", halfPoints = 44).key.fontSizeHalfPoints).isEqualTo(44)
    }

    @Test
    fun `block display keeps the fraction at full size`() {
        assertThat(glyphRuns(layout("frac(a, b)").items).first().size).isEqualTo(97_790L)
        assertThat(glyphRuns(layout("frac(a, b)", FormulaDisplay.BLOCK).items).first().size).isEqualTo(139_700L)
    }

    @Test
    fun `hangul is shaped with the text font`() {
        val text = glyphRuns(layout("x \"한글\" y").items).filter { it.font == FormulaFont.TEXT }
        assertThat(text.single().glyphIds).containsExactly(20904, 10828).inOrder()
    }

    @Test
    fun `syntax errors point into the source`() {
        val f = failure("frac(a,")
        assertThat(f.kind).isEqualTo(FormulaFailureKind.SOURCE_ERROR)
        val range = f.diagnostics.first().sourceRange!!
        assertThat(range.first).isAtLeast(0)
        assertThat(range.last + 1).isAtMost(7)
    }

    @Test
    fun `source colors are kept and unset colors follow the run color`() {
        val runs = glyphRuns(layout("#text(fill: red)[\$x\$] + #text(fill: black)[\$y\$] + z").items)
        assertThat(runs.first().paint).isEqualTo(FormulaPaint.Solid(0xFFFF4136.toInt())) // typst red = #ff4136
        assertThat(runs.map { it.paint }).contains(FormulaPaint.Solid(0xFF000000.toInt()))
        assertThat(runs.last().paint).isEqualTo(FormulaPaint.RunColor)
    }

    @Test
    fun `unsupported content fails as a source error`() {
        val cases = mapOf(
            "#text(fill: gradient.linear(red, blue))[\$x\$]" to "unsupported paint: gradient or tiling",
            "#text(stroke: red)[\$x\$]" to "unsupported content in formula: text stroke",
            "#image(bytes(\"<svg xmlns=\\\"http://www.w3.org/2000/svg\\\" width=\\\"10\\\" height=\\\"10\\\"/>\"))" to
                "unsupported content in formula: image",
        )
        for ((source, message) in cases) {
            val f = failure(source)
            assertThat(f.kind).isEqualTo(FormulaFailureKind.SOURCE_ERROR)
            assertThat(f.diagnostics.single().message).isEqualTo(message)
        }
    }

    @Test
    fun `the world denies files, packages and dates`() {
        for (source in listOf("#read(\"/etc/passwd\")", "#image(\"a.png\")", "#plugin(\"a.wasm\")", "#{ import \"@preview/foo:0.1.0\": * }")) {
            val f = failure(source)
            assertThat(f.kind).isEqualTo(FormulaFailureKind.SOURCE_ERROR)
            assertThat(f.diagnostics.first().message).contains("access denied")
        }
        assertThat(failure("#datetime.today()").kind).isEqualTo(FormulaFailureKind.SOURCE_ERROR)
    }

    @Test
    fun `the same request gives the same layout in the same and in a new world`() {
        val source = "sum_(i=1)^n i"
        val first = layout(source, FormulaDisplay.BLOCK)
        assertThat(layout(source, FormulaDisplay.BLOCK)).isEqualTo(first)
        assertThat((typesetter().typeset(FormulaRequest(source, FormulaDisplay.BLOCK, 22)) as FormulaTypesetResult.Success).layout)
            .isEqualTo(first)
    }

    @Test
    fun `an engine panic is caught and the next request gets a new world`() {
        val engine = CountingEngine()
        val t = typesetter(engine = engine)
        // 호스트 테스트 빌드(test-hooks)의 패닉 표지 — Rust src/test_hooks.rs PANIC_SOURCE
        val panic = failure("#docunote-test-hooks-panic", t)
        assertThat(panic.kind).isEqualTo(FormulaFailureKind.ENGINE_PANIC)
        assertThat(panic.diagnostics.single().message).contains("panicked")

        assertThat(t.typeset(FormulaRequest("x", FormulaDisplay.INLINE, 22))).isInstanceOf(FormulaTypesetResult.Success::class.java)
        assertThat(engine.creates.get()).isEqualTo(2)
    }

    @Test
    fun `a computation longer than the limit times out`() {
        val t = typesetter(timeoutMillis = 200)
        assertThat(failure("#{ let s = 0; for i in range(10000000) { s += i }; [#s] }", t).kind)
            .isEqualTo(FormulaFailureKind.TIMEOUT)
    }
}
