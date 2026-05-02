package com.starpiece.docunote

import android.app.Application
import com.starpiece.docunote.di.dataModule
import com.starpiece.docunote.di.domainModule
import com.starpiece.docunote.di.presentationModule
import com.starpiece.docunote.di.viewModelModule
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.android.inject
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin
import org.koin.core.logger.Level

/**
 * Docunote Application 클래스
 *
 * 앱 전체의 생명주기를 관리하고 Koin DI 프레임워크를 초기화합니다.
 *
 * 책임:
 * - Application 단위 초기화
 * - Koin DI 프레임워크 설정
 * - 전역 의존성 객체 생성 및 관리
 * - Clean Architecture의 DI 계층 준수
 *
 * Phase 2 Stage 1: Koin 초기화
 * - Koin DI 프레임워크 설정
 *
 * Phase 2 Stage 2: DataModule 구현
 * - dataModule: FileManager, Serializer, Repository
 *
 * Phase 2 Stage 3-4: 추가 모듈화 (예정)
 * - domainModule: UseCase
 * - viewModelModule: ViewModel
 *
 * AndroidManifest.xml 등록:
 * ```xml
 * <application
 *     android:name=".DocunoteApplication"
 *     ...>
 * </application>
 * ```
 *
 * Clean Architecture 준수:
 * ```
 * Presentation Layer (EditorActivity)
 *   ↓ 의존
 * Domain Layer (DocumentRepository 인터페이스)
 *   ↑ 구현
 * Data Layer (LocalDocumentRepository)
 * ```
 */
class DocunoteApplication : Application() {

    /**
     * 문서 저장소
     *
     * Clean Architecture:
     * - Domain Layer의 DocumentRepository 인터페이스 타입
     * - Data Layer의 LocalDocumentRepository 구현체 주입
     * - Presentation Layer는 인터페이스만 의존
     *
     * Koin DI로 주입받습니다.
     * by inject()는 lazy injection으로, 처음 접근 시 주입됩니다.
     *
     * 참고: Stage 4에서 EditorActivity가 직접 주입받으면 이 프로퍼티 제거 예정
     */
    val documentRepository: DocumentRepository by inject()

    /**
     * Application 생성 시 초기화
     *
     * 앱이 시작될 때 한 번만 호출됩니다.
     * Koin DI 프레임워크를 시작하고 의존성을 초기화합니다.
     */
    override fun onCreate() {
        super.onCreate()

        // Koin DI 프레임워크 시작
        startKoin {
            // Android 로그 출력 (Debug 레벨)
            androidLogger(Level.DEBUG)

            // Android Context 제공
            androidContext(this@DocunoteApplication)

            // DI 모듈 등록
            modules(
                dataModule,
                domainModule,
                presentationModule,  // DOCUNOTE-147 D3: PDF Export 등 Presentation Layer 의존성
                viewModelModule
            )
        }
    }
}
