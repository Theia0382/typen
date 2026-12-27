package com.starpiece.typen.domain.formula

import com.starpiece.typen.core.document.formula.FormulaDiagnostic
import com.starpiece.typen.core.document.formula.FormulaFailureKind
import com.starpiece.typen.core.document.formula.FormulaRequest
import com.starpiece.typen.core.document.formula.FormulaTypesetResult
import com.starpiece.typen.core.document.formula.FormulaTypesetter

/**
 * 엔진이 결선되지 않은 자리의 조판 포트 — 모든 요청에 [FormulaFailureKind.ENGINE_UNAVAILABLE] 실패를 돌려준다.
 *
 * 편집 엔진의 기본 조판기다(테스트가 엔진 없이 엔진 객체를 만들 수 있게). 운영 편집 엔진은 DI 가 실제 조판기를 넘긴다.
 */
object UnavailableFormulaTypesetter : FormulaTypesetter {
    override fun typeset(request: FormulaRequest): FormulaTypesetResult = FormulaTypesetResult.Failure(
        FormulaFailureKind.ENGINE_UNAVAILABLE,
        listOf(FormulaDiagnostic("no formula engine is wired", null)),
    )
}
