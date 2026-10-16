package com.starpiece.docunote

import android.app.Application
import com.starpiece.docunote.di.dataModule
import com.starpiece.docunote.di.domainModule
import com.starpiece.docunote.di.presentationModule
import com.starpiece.docunote.di.viewModelModule
import com.starpiece.docunote.presentation.logging.containerLogLevel
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin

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
 * Koin 모듈 구성:
 * - dataModule: FileManager, Serializer, Repository
 * - domainModule: Domain Layer `Logger` 인터페이스의 구현(`AndroidLogger`) 바인딩
 * - presentationModule: Presentation Layer 의존성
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
 * Presentation Layer (MainActivity, Compose 화면)
 *   ↓ 의존
 * Domain Layer (DocumentRepository 인터페이스)
 *   ↑ 구현
 * Data Layer (LocalDocumentRepository)
 * ```
 */
class DocunoteApplication : Application() {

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
            // Koin 자신의 로그 수준 — 디버그 빌드는 DEBUG, 그 밖의 빌드는 앱 로그와 같은 하한(INFO)
            androidLogger(containerLogLevel(BuildConfig.DEBUG))

            // Android Context 제공
            androidContext(this@DocunoteApplication)

            // DI 모듈 등록
            modules(
                dataModule,
                domainModule,
                presentationModule,  // PDF Export 등 Presentation Layer 의존성
                viewModelModule
            )
        }
    }
}
