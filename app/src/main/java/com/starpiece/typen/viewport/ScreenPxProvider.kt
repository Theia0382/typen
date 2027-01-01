package com.starpiece.typen.viewport

import com.starpiece.typen.document.Px

/**
 * 부를 때마다 다시 읽는 화면 px 값 하나 — 입력 좌표 변환이 받는 변환 원점(transformOrigin)의 x · y 성분 공급자.
 *
 * 함수 타입 `() -> Px` 는 제네릭 `Function0` 이라 반환을 객체로 감싼다. 함수형 인터페이스는 메서드가 원시 `float` 를 돌려주므로
 * 입력 이벤트마다 부르는 좌표 변환에서 감싸기가 생기지 않는다. 람다는 SAM 변환으로 넘긴다(`{ Px(pivot.x) }`).
 */
fun interface ScreenPxProvider {

    /** 지금의 화면 px 값. */
    fun px(): Px
}
