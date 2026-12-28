package com.starpiece.typen.architecture.sample.alpha.domain

import com.starpiece.typen.architecture.sample.beta.BetaValue

/**
 * 다른 파일의 최상위 함수 · 확장 함수 · 계산하는 속성을 부른다. 상수(ORIGIN · STEP)는 괜찮다.
 *
 * [ordered] 는 읽기의 함정 둘을 담는다. 인라인이 아닌 함수에 넘긴 호출 가능 참조(`::double`)는 파일 클래스를 리터럴로도 적고,
 * `sortedBy` 는 인라인 본문을 옮긴 비교 클래스를 만들며 그 클래스는 소스 파일 이름으로 표준 라이브러리의 파일을 적는다.
 */
class AlphaCalc {
    fun run(value: BetaValue): Int = double(1) + 2.triple() + 4.half + scaled(value) + ORIGIN + STEP

    fun ordered(values: List<Int>): List<Int> = transform(values, ::double).sortedBy { -it }

    private fun transform(values: List<Int>, step: (Int) -> Int): List<Int> = values.map(step)
}
