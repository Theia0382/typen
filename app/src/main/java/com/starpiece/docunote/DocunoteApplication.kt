package com.starpiece.docunote

import android.app.Application
import com.starpiece.docunote.data.file.LocalFileManager
import com.starpiece.docunote.data.repository.LocalDocumentRepository
import com.starpiece.docunote.data.serializer.JsonDocumentSerializer
import com.starpiece.docunote.domain.document.repository.DocumentRepository

/**
 * Docunote Application 클래스
 *
 * 앱 전체의 생명주기를 관리하고 의존성 주입(DI) 준비를 담당합니다.
 *
 * 책임:
 * - Application 단위 초기화
 * - 전역 의존성 객체 생성 및 관리
 * - Clean Architecture의 DI 계층 준수
 *
 * MVP Phase 1: 수동 DI
 * - DocumentRepository를 Application에서 생성
 * - ViewModelFactory에 주입
 * - Presentation Layer → Domain Layer 의존성 준수
 *
 * Phase 2: Hilt/Koin 마이그레이션
 * - DI 프레임워크 도입
 * - @Inject 어노테이션 사용
 * - 모듈화된 의존성 그래프
 *
 * AndroidManifest.xml 등록:
 * ```xml
 * <application
 *     android:name=".DocunoteApplication"
 *     ...>
 * </application>
 * ```
 *
 * 사용 예시:
 * ```kotlin
 * // EditorActivity.kt
 * override fun onCreate(savedInstanceState: Bundle?) {
 *     super.onCreate(savedInstanceState)
 *
 *     val app = application as DocunoteApplication
 *     val viewModel: EditorViewModel by viewModels {
 *         EditorViewModelFactory(
 *             applicationContext,
 *             app.documentRepository  // Application에서 주입
 *         )
 *     }
 * }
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
     * 전역 의존성 객체를 생성하고 초기화합니다.
     */
    override fun onCreate() {
        super.onCreate()

        // MVP Phase 1: 수동 DI (의존성 직접 생성)
        // Phase 2: Hilt/Koin으로 대체
        initializeDependencies()
    }

    /**
     * 의존성 초기화 (수동 DI)
     *
     * MVP Phase 1:
     * - LocalFileManager: 로컬 파일 시스템 관리
     * - JsonDocumentSerializer: JSON 직렬화/역직렬화
     * - LocalDocumentRepository: 위 두 컴포넌트를 조합
     *
     * Phase 2 (Hilt 마이그레이션 예시):
     * ```kotlin
     * @Module
     * @InstallIn(SingletonComponent::class)
     * object AppModule {
     *     @Provides
     *     @Singleton
     *     fun provideDocumentRepository(
     *         fileManager: FileManager,
     *         serializer: DocumentSerializer
     *     ): DocumentRepository = LocalDocumentRepository(fileManager, serializer)
     * }
     * ```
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
