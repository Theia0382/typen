package com.starpiece.docunote.presentation.formula

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.formula.FormulaDisplay
import com.starpiece.docunote.domain.formula.FormulaLayout
import com.starpiece.docunote.domain.formula.FormulaRequest
import com.starpiece.docunote.domain.formula.FormulaTypesetResult
import com.starpiece.docunote.domain.formula.MAX_GROUP_DEPTH
import com.starpiece.docunote.domain.formula.groupDepth
import com.starpiece.docunote.domain.formula.isWellFormed
import com.starpiece.docunote.presentation.formula.engine.TypstNativeBinding
import com.starpiece.docunote.presentation.layout.FontResolver
import io.mockk.mockk
import org.junit.Test
import java.io.File

/**
 * 조판 결과 형상 검사([isWellFormed])가 실제 엔진의 정상 결과를 거르지 않는지 — 실제 typst 엔진(호스트용 네이티브 라이브러리)으로
 * 코퍼스를 조판해 본다(ADR-0296).
 *
 * 엔진은 항등 변환 · clip 없는 그룹을 펼치고 항등이 아닌 변환(회전 · 크기)이나 clip 이 있는 그룹만 남긴다 — 겹친 분수 · 근호 ·
 * 행렬 · 첨자 사슬은 그룹을 남기지 않는다. 그래서 코퍼스는 보통 수식과 함께 그룹을 남기는 수식(회전 · 크기 · clip 상자와 그 중첩)과,
 * 잉크가 baseline 한쪽에만 있어 descent · ascent 가 음수일 수 있는 수식(빼기 기호 · 프라임 · 첨자)을 담는다. 코퍼스의 최대 그룹 깊이는 [MAX_GROUP_DEPTH] 산정의 근거다 — 상한이 그 값의 넉넉한
 * 배수(4 배 이상)인지 함께 본다.
 */
class FormulaLayoutChecksEngineCorpusTest {

    /** 앱 자산의 수식 World 폰트를 파일에서 읽는다 — 경로는 앱과 같은 FontResolver 상수. */
    private object HostFonts : FormulaFontSource {
        private val assets = File(System.getProperty("docunote.formula.fontDir")!!).parentFile
        override val mathFontBytes = File(assets, FontResolver.ASSET_FORMULA_MATH).readBytes()
        override val textFontBytes = File(assets, FontResolver.ASSET_NOTO_SANS_CJK_REGULAR).readBytes()
        override val fontDigest = FormulaFontSource.digestOf(mathFontBytes, textFontBytes)
    }

    private val typesetter = TypstFormulaTypesetter(HostFonts, mockk<Logger>(relaxed = true), 10_000, TypstNativeBinding)

    private fun layout(source: String, display: FormulaDisplay): FormulaLayout {
        val result = typesetter.typeset(FormulaRequest(source, display, 22))
        assertWithMessage("코퍼스 수식 조판 실패 — $source ($display): $result").that(result).isInstanceOf(FormulaTypesetResult.Success::class.java)
        return (result as FormulaTypesetResult.Success).layout
    }

    @Test
    fun `실제 엔진의 정상 결과는 모두 형상 검사를 통과하고 상한은 코퍼스 최대 깊이의 넉넉한 배수다`() {
        val depths = CORPUS.flatMap { source ->
            listOf(FormulaDisplay.INLINE, FormulaDisplay.BLOCK).map { display ->
                val layout = layout(source, display)
                assertWithMessage("정상 결과를 거름 — $source ($display)").that(layout.isWellFormed()).isTrue()
                Triple(source, display, layout.groupDepth())
            }
        }
        val deepest = depths.maxBy { it.third }
        println("FormulaLayoutChecks corpus: formulas=${depths.size} maxGroupDepth=${deepest.third} at ${deepest.first} (${deepest.second})")
        assertThat(deepest.third * 4).isAtMost(MAX_GROUP_DEPTH)
    }

    @Test
    fun `잉크가 baseline 한쪽에만 있는 수식은 음수 경계도 정상이다 — 부호를 보지 않는다`() {
        // 블록 빼기 기호는 잉크가 baseline 위에만 있어 descent 가 음수다(인라인은 0) — 음수 경계가 실제로 난 결과로 본다
        val minus = layout("-", FormulaDisplay.BLOCK)
        assertWithMessage("블록 빼기 기호의 descent 가 음수 — descent=${minus.descent} ascent=${minus.ascent}").that(minus.descent).isLessThan(0L)
        assertWithMessage("블록 빼기 기호의 descent=${minus.descent} ascent=${minus.ascent}").that(minus.isWellFormed()).isTrue()
    }

    private companion object {
        val CORPUS = listOf(
            "x", "-", "x'", "x^2", "x_2", "x_2^3",
            "a/b", "(a/b)/(c/d)", "((a/b)/(c/d))/((e/f)/(g/h))", "frac(frac(frac(1, 2), 3), 4)",
            "sqrt(x)", "sqrt(sqrt(sqrt(x)))", "root(3, x + 1)",
            "mat(1, 2; 3, 4)", "mat(mat(1, 2; 3, 4), 0; 0, mat(1, 2; 3, 4))", "vec(1, 2, 3)",
            "x_(a_(b_(c_d)))", "x^(a^(b^(c^d)))", "attach(x, t: 1, b: 2, tl: 3, bl: 4)",
            "sum_(i=1)^n i", "integral_0^1 f(x) dif x", "lim_(x -> 0) (sin x)/x", "binom(n, k)",
            "cases(1 \"if\" x > 0, 0 \"else\")", "abs(x)", "norm(x)", "lr((a/b))",
            "overline(a + b)", "underbrace(a + b, n)", "a dot b times c", "\"한글\" + x",
            // 엔진이 그룹을 남기는 수식 — 항등이 아닌 변환(회전 · 크기)과 clip 상자, 그리고 그 중첩
            "a + #rotate(90deg, reflow: true)[\$x\$]",
            "a + #box(clip: true)[\$x^2\$]",
            "a + #scale(x: 50%, reflow: true)[\$x\$]",
            "#rotate(10deg)[\$#rotate(10deg)[\$#rotate(10deg)[\$x\$]\$]\$]",
            "#box(clip: true)[\$#box(clip: true)[\$#box(clip: true)[\$#box(clip: true)[\$x/y\$]\$]\$]\$]",
            "#scale(x: 80%)[\$#rotate(30deg)[\$#box(clip: true)[\$sqrt(x)\$]\$]\$]",
        )
    }
}
