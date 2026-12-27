package com.starpiece.typen.di

import com.starpiece.typen.platform.logging.android.AndroidLogger
import com.starpiece.typen.platform.logging.api.Logger
import org.koin.dsl.module

/**
 * 로깅 포트의 의존성 모듈
 *
 * 로깅 포트 `Logger`(`platform/logging/api`)에 Android 구현 `AndroidLogger`(`platform/logging/android`)를 바인딩합니다.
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
 * 로그 발신자는 Logger 포트에만 의존하고, 어떤 구현을 쓸지는 여기서 정합니다.
 *
 * AndroidLogger 는 앱의 로그 출력 지점인 단일 객체라 그대로 넘깁니다 — presentation 이 직접 부르는
 * 객체와 같은 인스턴스입니다.
 */
 single<Logger> { AndroidLogger }
}
