package com.starpiece.docunote

import android.app.Application
import com.starpiece.docunote.data.file.LocalFileManager
import com.starpiece.docunote.data.repository.LocalDocumentRepository
import com.starpiece.docunote.data.serializer.JsonDocumentSerializer
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import org.koin.android.ext.koin.androidContext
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
 * - 임시로 수동 DI 유지 (Stage 2-4에서 Koin 모듈로 전환)
 *
 * Phase 2 Stage 2-4: Koin 모듈화 (예정)
 * - dataModule: FileManager, Serializer, Repository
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
     * 참고: Stage 2-4에서 Koin 모듈로 전환 후 제거 예정
     *
     * lateinit var + private set:
     * - onCreate()에서 초기화
     * - 외부에서 읽기 전용 (수정 불가)
     */
    lateinit var documentRepository: DocumentRepository
        private set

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
            // Stage 2-4에서 추가 예정:
            // - dataModule: FileManager, Serializer, Repository
            // - domainModule: UseCase
            // - viewModelModule: ViewModel
            modules(
                // Stage 2에서 dataModule 추가
                // Stage 3에서 domainModule 추가
                // Stage 4에서 viewModelModule 추가
            )
        }

        // 임시: 수동 DI (Stage 2-4에서 Koin으로 전환)
        initializeDependencies()
    }

    /**
     * 의존성 초기화 (수동 DI - 임시)
     *
     * Stage 1: 수동 DI 유지
     * - LocalFileManager: 로컬 파일 시스템 관리
     * - JsonDocumentSerializer: JSON 직렬화/역직렬화
     * - LocalDocumentRepository: 위 두 컴포넌트를 조합
     *
     * Stage 2-4 완료 후 이 메서드는 제거됩니다.
     * 모든 의존성이 Koin 모듈을 통해 주입됩니다.
     */
    private fun initializeDependencies() {
        // FileManager 생성 (로컬 파일 시스템)
        val fileManager = LocalFileManager(this)

        // DocumentSerializer 생성 (JSON)
        val serializer = JsonDocumentSerializer()

        // DocumentRepository 생성
        // - Domain 인터페이스 타입으로 선언
        // - Data Layer 구현체 주입
        documentRepository = LocalDocumentRepository(
            fileManager = fileManager,
            serializer = serializer
        )
    }
}
