package com.starpiece.docunote.di

import com.starpiece.docunote.data.file.FileManager
import com.starpiece.docunote.data.file.LocalFileManager
import com.starpiece.docunote.data.library.LocalLibraryRepository
import com.starpiece.docunote.data.repository.LocalDocumentRepository
import com.starpiece.docunote.data.serializer.DocumentSerializer
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.library.repository.LibraryRepository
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

    /**
     * LibraryRepository (Singleton, DOCUNOTE-133)
     *
     * 다중 문서 패러다임의 라이브러리 항목 컬렉션 관리자입니다.
     *
     * # 본 이슈 (DOCUNOTE-133)
     * - 인메모리 [LocalLibraryRepository] 구현 — 앱 라이프사이클 동안 _items 보유
     * - 앱 재시작 시 항목 손실 (영속화는 DOCUNOTE-134)
     *
     * # Singleton 채택 근거
     * - LibraryRepository는 앱 전역 SSoT (Library 화면 / Editor 진입 모두 동일 인스턴스 참조)
     * - DOCUNOTE-134 영속화 도입 후에도 single 유지 (단일 인스턴스가 인덱스 SSoT 보장)
     *
     * # LocalFileManager 캐스팅 근거
     * - `getAbsolutePath` / `generateDefaultFileName`은 [FileManager] 인터페이스에 없는 보조 메서드
     * - DOCUNOTE-134에서 인터페이스 확장 검토 예정
     */
    single<LibraryRepository> {
        LocalLibraryRepository(
            fileManager = get<FileManager>() as LocalFileManager,
            documentRepository = get(),
        )
    }
}
