package com.starpiece.docunote.di

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.editor.CursorManager
import com.starpiece.docunote.domain.editor.TextFormatter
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
 * - Document 의존 Engine들은 Factory 패턴으로 제공
 *
 * 의존성 그래프:
 * ```
 * Logger (Domain Interface)
 *   ↑ 구현
 * AndroidLogger (Presentation)
 *
 * TextFormatter (Stateless utility)
 * CursorManager (Independent)
 * ```
 *
 * Document 의존 Engine들 (Stage 4에서 Factory로 제공):
 * - TextEditorEngineImpl: Document, PositionCalculator, LayoutEngine, Logger
 * - PositionCalculatorImpl: Document, screenDensity, ITextMeasurement, Logger
 * - StrokeEngineImpl: Document
 * - SelectionManagerImpl: TextEditorEngine, LayoutEngine, Logger
 *
 * 이유: Document는 런타임에 생성되므로 Singleton으로 정의할 수 없음
 *
 * 사용 예시:
 * ```kotlin
 * // Activity에서 주입
 * private val logger: Logger by inject()
 * private val textFormatter: TextFormatter by inject()
 *
 * // Factory에서 주입
 * val logger: Logger = get()
 * val cursorManager: CursorManager = get()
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

    /**
     * TextFormatter (Singleton)
     *
     * Run 및 Paragraph 서식을 변경하는 유틸리티 클래스입니다.
     * 상태가 없으므로 Singleton으로 공유합니다.
     */
    single { TextFormatter() }

    /**
     * CursorManager (Factory)
     *
     * 커서 깜빡임 및 상태를 관리합니다.
     * 각 EditorViewModel마다 독립적인 CursorManager가 필요하므로 Factory로 정의합니다.
     *
     * factory {} = 매번 새 인스턴스 생성
     * single {} = Singleton (한 번만 생성)
     */
    factory { CursorManager() }
}
