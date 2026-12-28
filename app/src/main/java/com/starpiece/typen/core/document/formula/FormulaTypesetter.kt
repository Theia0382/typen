package com.starpiece.typen.core.document.formula

import kotlinx.serialization.Serializable

/**
 * 수식 조판 포트 — typst 수식 소스 하나를 엔진과 무관한 조판 결과([FormulaLayout])로 바꾼다.
 *
 * 호출자에게는 동기 함수다. 호출자가 어느 스레드에서 결과를 기다릴지 정하고, 엔진 계산은 구현이 소유한 작업자에서 직렬로
 * 돈다. **레이아웃 · 편집 명령 안에서는 부르지 않는다** — 조판은 편집 패널의 미리보기 단계 · 편집 화면 열기의 결과
 * 채움처럼 레이아웃 밖에서 끝내고, 레이아웃은 그 결과만 읽는다(ADR-0282). 예외는 글자 크기를 바꾸는 서식 명령 하나다 —
 * 수식은 실제 크기로 조판하므로 그 명령이 크기가 바뀐 수식을 명령 안에서 동기로 다시 조판한다(ADR-0282).
 *
 * 같은 요청 · 같은 엔진 판 · 같은 폰트면 같은 결과다. 실패는 예외가 아니라 [FormulaTypesetResult.Failure] 로 돌려준다 —
 * 실패 종류는 [FormulaFailureKind]. 구현은 호출당 시간 제한을 두며, 시간을 넘긴 계산은 멈출 수 없어 그 작업자를 버리고
 * 교체한다. 버린 계산이 끝나기 전에 또 시간 초과가 나면 그 계산이 끝날 때까지 이후 요청이 정상 수식이어도 곧바로 시간
 * 초과로 실패한다(ADR-0285).
 */
interface FormulaTypesetter {

    /**
     * 수식 하나를 조판한다.
     *
     * @throws InterruptedException 기다리는 중 호출 스레드가 인터럽트된 경우 — 결과 종류로 바꾸지 않아 호출자의 취소가 보존된다
     */
    fun typeset(request: FormulaRequest): FormulaTypesetResult
}

/** 수식 표시 형식 — 값 이름은 `.typen` wire 의 일부다. */
@Serializable
enum class FormulaDisplay {
    /** 텍스트 줄 안 수식. */
    INLINE,

    /** display 형식 수식 — 큰 연산자 · 극한 위치 · 분수 크기가 인라인과 다르다. */
    BLOCK,
}

/**
 * 조판 요청.
 *
 * @property source typst 수식 소스(수식 안 내용 — `$` 없이)
 * @property display 표시 형식
 * @property fontSizeHalfPoints 글자 크기 — 문자 서식의 글자 크기와 같은 반 포인트 단위(22 = 11pt). 그 크기로 조판한다
 */
data class FormulaRequest(
    val source: String,
    val display: FormulaDisplay,
    val fontSizeHalfPoints: Int,
) {
    init {
        require(fontSizeHalfPoints > 0) { "fontSizeHalfPoints must be positive: $fontSizeHalfPoints" }
    }
}
