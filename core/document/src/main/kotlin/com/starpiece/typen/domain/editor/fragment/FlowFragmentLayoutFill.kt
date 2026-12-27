package com.starpiece.typen.domain.editor.fragment

import com.starpiece.typen.core.document.FormulaLayoutFill
import com.starpiece.typen.core.document.formula.FormulaFontIdentity
import com.starpiece.typen.core.document.formula.FormulaTypesetter

/**
 * 흐름 조각 안 수식의 조판 결과 채움 — 붙여넣기 준비가 조각을 문서에 넣기 전에 부른다(ADR-0283 · ADR-0295).
 *
 * 수식마다 자기 서식의 글자 크기로 결과가 유효한지 보고, 결과가 없거나 무효인 것만 조판한다([FormulaLayoutFill.filledPiece] —
 * 문서 채움과 같은 판정 · 조판). 붙여 넣은 수식은 복사한 서식을 쓰므로(ADR-0294) 같은 앱 판 안의 보통 복사 · 붙여넣기는 결과가
 * 유효해 조판이 없다. 레이아웃 · 편집 명령 안에서 부르지 않는다(작업 스레드).
 */
object FlowFragmentLayoutFill {

    /**
     * 결과가 없거나 무효인 수식을 채운 조각 — 바뀐 수식이 없으면 [fragment] 그대로.
     *
     * @throws InterruptedException 조판을 기다리는 중 호출 스레드가 인터럽트된 경우(포트 계약)
     */
    fun fillInvalid(fragment: FlowFragment, typesetter: FormulaTypesetter, fonts: FormulaFontIdentity): FlowFragment =
        fragment.mapFormulas { formula, format -> FormulaLayoutFill.filledPiece(formula, format.fontSize, typesetter, fonts) }
}
