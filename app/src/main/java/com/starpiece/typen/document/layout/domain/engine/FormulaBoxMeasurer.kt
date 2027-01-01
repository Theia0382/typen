package com.starpiece.typen.document.layout.domain.engine

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.FormulaFontIdentity
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.TextMeasurement
import com.starpiece.typen.document.FormulaBox

/**
 * 수식 상자의 산식 — 줄바꿈과 줄 안 X 기하가 모두 이 한 곳에서 수식 자리를 잰다.
 *
 * 레이아웃은 조판 엔진을 부르지 않는다(ADR-0282). 수식 Run 의 저장 결과가 지금 수식에 유효하면 그 크기를 그대로 쓰고
 * (저장 결과는 EMU 정수라 다시 환산하지 않는다 — ADR-0280), 결과가 없거나 무효면 자리 표지 크기를 쓴다(ADR-0287). 자리
 * 표지는 원문 소스를 텍스트로 잰 값이라 텍스트 측정과 같은 결정론을 갖는다(정준 측정 DPI · 선형 advance).
 *
 * @param fonts 지금 엔진에 등록하는 수식 폰트의 정체 — 저장 결과의 유효 판정에 digest 를 쓴다
 * @param measurement 텍스트 측정 포트 — 자리 표지를 잰다
 */
internal class FormulaBoxMeasurer(
    private val fonts: FormulaFontIdentity,
    private val measurement: TextMeasurement
) {

    /**
     * 수식 Run [run] 의 상자.
     *
     * 유효한 저장 결과([com.starpiece.typen.document.FormulaPiece.validLayout] — 폰트 digest 는 결과가 있을 때만
     * 읽는다)면 그 advance · ascent · descent · 결과다. 아니면 자리 표지: 서식 `f = run.format.placeholderFormat()` 로 폭 =
     * `placeholderText()` 의 폭, ascent = `getBaselineOffset(f)`, descent = `getTextHeight(f) − ascent`, 결과 null.
     *
     * @param run 수식 Run (`run.isFormula`)
     */
    fun measure(run: Run): FormulaBox {
        val piece = requireNotNull(run.formula) { "measure needs a formula Run (run=${run.id.raw})" }
        piece.validLayout(run.format.fontSize) { fonts.fontDigest }?.let { layout ->
            return FormulaBox(layout.advance, layout.ascent, layout.descent, layout)
        }
        val format = run.format.placeholderFormat()
        val ascent = measurement.getBaselineOffset(format)
        return FormulaBox(
            advance = measurement.measureTextWidth(format, piece.placeholderText()),
            ascent = ascent,
            descent = (measurement.getTextHeight(format) - ascent).coerceAtLeast(Emu.ZERO),
            layout = null,
        )
    }
}
