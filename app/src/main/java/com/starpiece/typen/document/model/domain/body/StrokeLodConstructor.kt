package com.starpiece.typen.document.model.domain.body

/**
 * [ArrayStrokeLod] 생성자의 표지 — 획 LOD 는 원본에서 만들거나([ArrayStrokeLod.of]) 저장된 레코드에서 되살리는([StrokeLodFactory.restore]) 두
 * 자리에서만 생긴다. 그 밖에서 좌표를 직접 넣어 만들면 원본과 어긋난 LOD 가 화면에 나오므로, 두 자리만 opt-in 하고 다른 곳에서
 * 부르면 컴파일 오류가 나게 한다. 테스트 컴파일에는 허용한다(`build-logic` 의 `optInTestOnlyConstructors`).
 */
@RequiresOptIn(
    message = "획 LOD 는 StrokeLodFactory 로 만들거나 되살린다",
    level = RequiresOptIn.Level.ERROR,
)
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.CONSTRUCTOR)
annotation class StrokeLodConstructor
