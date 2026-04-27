package com.starpiece.docunote.di

import com.starpiece.docunote.data.file.FileManager
import com.starpiece.docunote.data.file.LocalFileManager
import com.starpiece.docunote.data.repository.LocalDocumentRepository
import com.starpiece.docunote.data.serializer.DocumentSerializer
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

/**
 * Data Layer 의존성 모듈
 *
 * Repository, Serializer, FileManager를 Koin DI로 정의합니다.
 *
 * Clean Architecture 준수:
 * - Domain Layer 인터페이스를 타입으로 사용
 * - Data Layer 구현체를 바인딩
 *
 * 의존성 그래프:
 * ```
 * DocumentRepository (Domain Interface)
 *   ↑ 구현
 * LocalDocumentRepository
 *   ├── FileManager (Interface) ← LocalFileManager
 *   └── DocumentSerializer (Interface) ← DnoteDocumentSerializer
 * ```
 *
 * 사용 예시:
 * ```kotlin
 * // Activity에서 주입
 * private val documentRepository: DocumentRepository by inject()
 *
 * // ViewModel에서 주입
 * class EditorViewModel(
 *     private val documentRepository: DocumentRepository
 * ) : ViewModel()
 * ```
 */
val dataModule = module {

    /**
     * FileManager (Singleton)
     *
     * Android Context를 사용하여 로컬 파일 시스템에 접근합니다.
     * Application Context를 주입받아 메모리 누수를 방지합니다.
     */
    single<FileManager> { LocalFileManager(androidContext()) }

    /**
     * DocumentSerializer (Singleton)
     *
     * .dnote (ZIP 컨테이너) 직렬화/역직렬화를 담당합니다.
     * 상태가 없으므로 Singleton으로 공유합니다 (ParentReferenceRestorer 도 stateless).
     *
     * DOCUNOTE-126: JsonDocumentSerializer → DnoteDocumentSerializer 전환 완료.
     */
    single<DocumentSerializer> { DnoteDocumentSerializer() }

    /**
     * DocumentRepository (Singleton)
     *
     * 문서 저장/불러오기를 담당합니다.
     * FileManager와 DocumentSerializer를 조합합니다.
     *
     * get()으로 위에서 정의한 의존성을 자동 주입받습니다.
     */
    single<DocumentRepository> {
        LocalDocumentRepository(
            fileManager = get(),
            serializer = get()
        )
    }
}
