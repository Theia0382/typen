package com.starpiece.docunote.di

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.presentation.logging.AndroidLogger
import org.koin.dsl.module

/**
 * Domain Layer 의존성 모듈
 *
 * Domain Layer의 독립적인 컴포넌트들을 Koin DI로 정의합니다.
 *
 * Clean Architecture 원칙:
 * - Domain Layer 인터페이스를 타입으로 사용
 * - Presentation Layer 구현체를 바인딩 (Logger)
 *
 * 의존성 그래프:
 * ```
 * Logger (Domain Interface)
 * ↑ 구현
 * AndroidLogger (Presentation)
 * ```
 *
 * 사용 예시:
 * ```kotlin
 * // 다른 모듈의 정의 본문에서 생성자 인자로 조회
 * factory { SomeClass(logger = get<Logger>()) }
 * ```
 */
val domainModule = module {

 /**
 * Logger (Singleton)
 *
 * Domain Layer의 Logger 인터페이스를 Presentation Layer의 AndroidLogger 객체로 구현합니다.
 * Clean Architecture DIP (Dependency Inversion Principle) 준수:
 * - Domain Layer는 Logger 인터페이스에 의존
 * - Presentation Layer에서 AndroidLogger 구현 제공
 *
 * AndroidLogger 는 앱의 로그 출력 지점인 단일 객체라 그대로 넘깁니다 — presentation 이 직접 부르는
 * 객체와 같은 인스턴스입니다.
 */
 single<Logger> { AndroidLogger }
}
