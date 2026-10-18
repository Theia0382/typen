package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.document.model.FormulaPiece
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.model.FormulaBox

/**
 * 인라인 수식 상자의 산식 — 측정 포트 구현은 모두 이 한 곳에 위임한다.
 *
 * 레이아웃은 조판 엔진을 부르지 않는다(ADR-0282). 수식 Run 의 저장 결과가 지금 수식에 유효하면 그 크기를 그대로 쓰고
 * (저장 결과는 EMU 정수라 다시 환산하지 않는다 — ADR-0280), 결과가 없거나 무효면 자리 표지 크기를 쓴다(ADR-0287). 자리
 * 표지는 원문 소스를 텍스트로 잰 값이라 텍스트 측정과 같은 결정론을 갖는다(정준 측정 DPI · 선형 advance).
 */
object FormulaBoxes {

    /** 자리 표지 문자열에 싣는 소스의 최대 코드 포인트 수. */
    const val PLACEHOLDER_MAX_CODE_POINTS = 32

    /**
     * 수식 Run [run] 의 상자.
     *
     * 유효한 저장 결과([FormulaPiece.validLayout] — [fontDigest] 는 결과가 있을 때만 읽는다)면 그 advance · ascent · descent ·
     * 결과다. 아니면 자리 표지: 서식 `f = placeholderFormat(run.format)` 로 폭 = [placeholderText] 의 폭, ascent =
     * `getBaselineOffset(f)`, descent = `getTextHeight(f) − ascent`, 결과 null.
     *
     * @param run 수식 Run (`run.isFormula`)
     * @param fontDigest 지금 엔진에 등록하는 폰트의 digest
     * @param text 텍스트 측정 포트 — 자리 표지를 잰다
     */
    fun measure(run: Run, fontDigest: () -> String, text: ITextMeasurement): FormulaBox {
        val piece = requireNotNull(run.formula) { "measure needs a formula Run (run=${run.id.raw})" }
        piece.validLayout(run.format.fontSize, fontDigest)?.let { layout ->
            return FormulaBox(layout.advance, layout.ascent, layout.descent, layout)
        }
        val format = placeholderFormat(run.format)
        val ascent = text.getBaselineOffset(format)
        return FormulaBox(
            advance = text.measureTextWidth(format, placeholderText(piece)),
            ascent = ascent,
            descent = (text.getTextHeight(format) - ascent).coerceAtLeast(0L),
            layout = null,
        )
    }

    /**
     * 자리 표지 문자열 — `"$" + 소스 + "$"`. 소스는 공백 문자 열(줄바꿈 포함)을 공백 하나로 접고 앞뒤 공백을 지운 뒤,
     * [PLACEHOLDER_MAX_CODE_POINTS] 코드 포인트를 넘으면 그만큼만 남기고 `"…"` 를 붙인다.
     */
    fun placeholderText(piece: FormulaPiece): String {
        val collapsed = piece.source.trim().replace(WHITESPACE_RUN, " ")
        val codePoints = collapsed.codePointCount(0, collapsed.length)
        val shown = if (codePoints > PLACEHOLDER_MAX_CODE_POINTS) {
            collapsed.substring(0, collapsed.offsetByCodePoints(0, PLACEHOLDER_MAX_CODE_POINTS)) + "…"
        } else {
            collapsed
        }
        return "\$" + shown + "\$"
    }

    /**
     * 자리 표지를 재고 그리는 서식 — 수식 Run 서식 중 글자 크기만 잇고 나머지는 [TextFormat] 기본값이다.
     *
     * 수식에 쓰는 문자 서식은 글자 크기 · 색뿐이라(ADR-0281) 수식 Run 의 굵게 · 글꼴 등이 자리 표지 폭을 바꾸지 않는다.
     * 렌더는 이 서식에 오류 색 · 밑줄만 얹는다(밑줄은 폭에 영향이 없다).
     */
    fun placeholderFormat(format: TextFormat): TextFormat = TextFormat(fontSize = format.fontSize)

    private val WHITESPACE_RUN = Regex("\\s+")
}
