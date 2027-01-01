package com.starpiece.typen.document.model.domain.model

/**
 * 텍스트 [Run] 의 세 인자 생성자 표지 — 테스트 소스셋 전용.
 *
 * [Run] 의 넷째 인자(수식 조각)는 기본값 없는 필수다. 기존 Run 을 다시 만드는 자리가 수식 조각을 조용히 버리지 않게 하려는
 * 것이다. 테스트는 텍스트 Run 을 많이 만들므로 세 인자 생성자를 두되, 이 표지로 묶어 테스트 컴파일에만 opt-in 한다
 * (`build-logic` 의 `optInTestOnlyConstructors`) — main 에서 부르면 컴파일 오류다.
 */
@RequiresOptIn(
    message = "텍스트 Run 의 세 인자 생성자는 테스트 전용이다 — main 은 수식 조각 인자를 명시하거나 Run.slice · withFormat 을 쓴다",
    level = RequiresOptIn.Level.ERROR,
)
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.CONSTRUCTOR)
annotation class TextRunConstructor
