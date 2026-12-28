package com.starpiece.typen.core.document.formula

/** [FormulaTypesetter.typeset] 의 결과. */
sealed interface FormulaTypesetResult {

    /** 조판 성공. */
    data class Success(val layout: FormulaLayout) : FormulaTypesetResult

    /** 조판 실패 — 결과 모델이 없다. 실패한 수식을 무엇으로 그릴지는 호출자가 정한다. */
    data class Failure(
        val kind: FormulaFailureKind,
        val diagnostics: List<FormulaDiagnostic>,
    ) : FormulaTypesetResult
}

/** 조판 실패 종류. */
enum class FormulaFailureKind {
    /** 소스의 문법 · 평가 오류, 또는 수식이 지원하지 않는 내용(이미지 · 단색이 아닌 칠 · 글자 외곽선 · 수식 밖 내용). */
    SOURCE_ERROR,

    /** 호출당 시간 제한을 넘겼다 — 기기 속도에 따라 갈리는 실패다. */
    TIMEOUT,

    /** 엔진이 패닉했다 — 엔진 결함. */
    ENGINE_PANIC,

    /** 이 기기에서 엔진 네이티브 라이브러리를 적재하지 못했다 — 소스 · 엔진이 아니라 기기 사정이다. */
    ENGINE_UNAVAILABLE,
}

/**
 * 조판 진단.
 *
 * @property message 엔진 원문 메시지
 * @property sourceRange 진단이 가리키는 요청 소스의 UTF-16 범위. 소스 밖(감싼 문서 쪽)이거나 위치가 없으면 null
 */
data class FormulaDiagnostic(
    val message: String,
    val sourceRange: IntRange?,
)
