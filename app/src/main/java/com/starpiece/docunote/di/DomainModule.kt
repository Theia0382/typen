package com.starpiece.docunote.di

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.presentation.logging.AndroidLogger
import org.koin.dsl.module

/**
 * Domain Layer 의존성 모듈
 *
 * Domain Layer의 독립적인 컴포넌트들을 Koin DI로 정의합니다.
 *
 * # DOCUNOTE-155 Stage 10 변경 (D8 = B 정합)
 *
 * v1 잔존 의존성이 폐기됨:
 * - `TextFormatter` (Singleton) — `domain/editor/TextFormatter.kt` 폐기에 따라 등록 제거
 * - `CursorManager` (Factory) — `domain/editor/CursorManager.kt` 폐기에 따라 등록 제거
 *
 * 이들은 v2 [com.starpiece.docunote.domain.editor.EditorEngine] /
 * [com.starpiece.docunote.domain.editor.EditorEngineImpl] 가 흡수했으며,
 * v2 [EditorViewModel] 은 `EditorEngine` 만 의존합니다.
 *
 * Clean Architecture 원칙:
 * - Domain Layer 인터페이스를 타입으로 사용
 * - Presentation Layer 구현체를 바인딩 (Logger)
 *
 * 의존성 그래프:
 * ```
 * Logger (Domain Interface)
 *   ↑ 구현
 * AndroidLogger (Presentation)
 * ```
 *
 * 사용 예시:
 * ```kotlin
 * // Activity에서 주입
 * private val logger: Logger by inject()
 * ```
 */
val domainModule = module {

    /**
     * Logger (Singleton)
     *
     * Domain Layer의 Logger 인터페이스를 Presentation Layer의 AndroidLogger로 구현합니다.
     * Clean Architecture DIP (Dependency Inversion Principle) 준수:
     * - Domain Layer는 Logger 인터페이스에 의존
     * - Presentation Layer에서 AndroidLogger 구현 제공
     *
     * 상태가 없으므로 Singleton으로 공유합니다.
     */
    single<Logger> { AndroidLogger() }
}
