package com.starpiece.typen.core.document.fragment

/**
 * 흐름 조각 ↔ 클립보드 앱 전용 표현(문자열) 변환 포트 — 클립 설명 extras 에 싣는 값(ADR-0293).
 *
 * 구현은 Document Management 모듈(data)이 맡는다 — 클립보드 host(presentation)는 이 포트만 안다.
 */
interface FlowFragmentCodec {

    /** [fragment] 를 앱 전용 표현 문자열로. */
    fun encode(fragment: FlowFragment): String

    /**
     * 앱 전용 표현 문자열을 조각으로 — 해독할 수 없거나 판이 다르거나 조각 불변식에 어긋나면 null 이다. 예외를 밖으로 내지 않는다.
     *
     * 해독한 수식의 조판 결과가 렌더러 형상 검사([com.starpiece.typen.core.document.formula.isWellFormed])에 어긋나면 그 결과만 버린
     * 조각을 돌려준다 — 수식은 남고 붙여넣기 준비가 다시 조판한다(ADR-0296).
     */
    fun decode(encoded: String): FlowFragment?
}
