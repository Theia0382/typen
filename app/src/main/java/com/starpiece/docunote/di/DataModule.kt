package com.starpiece.docunote.di

import com.starpiece.docunote.data.file.FileManager
import com.starpiece.docunote.data.file.LocalFileManager
import com.starpiece.docunote.data.library.LocalLibraryRepository
import com.starpiece.docunote.data.library.index.LibraryIndexStore
import com.starpiece.docunote.data.repository.LocalDocumentRepository
import com.starpiece.docunote.data.serializer.DocumentSerializer
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import org.koin.android.ext.koin.androidContext
import org.koin.core.qualifier.named
import org.koin.dsl.module
import java.io.File

/**
 * Data Layer 의존성 모듈
 *
 * Repository, Serializer, FileManager, IndexStore 를 Koin DI 로 정의합니다.
 *
 * Clean Architecture 준수:
 * - Domain Layer 인터페이스를 타입으로 사용
 * - Data Layer 구현체를 바인딩
 *
 * 의존성 그래프 (DOCUNOTE-134 영속화 추가):
 * ```
 * DocumentRepository (Domain Interface)
 *   ↑ 구현
 * LocalDocumentRepository
 *   ├── FileManager (Interface) ← LocalFileManager
 *   └── DocumentSerializer (Interface) ← DnoteDocumentSerializer
 *
 * LibraryRepository (Domain Interface)
 *   ↑ 구현
 * LocalLibraryRepository
 *   ├── LocalFileManager (구체)
 *   ├── DocumentRepository
 *   ├── DnoteDocumentSerializer (구체, displayName overload 호출)
 *   ├── LibraryIndexStore
 *   │     ├── Context
 *   │     ├── FileManager
 *   │     ├── Json (named "libraryIndexJson", prettyPrint=true)
 *   │     ├── Json (named "dnoteManifestJson", ignoreUnknownKeys=true)
 *   │     └── baseDirProvider: () -> File
 *   └── CoroutineScope (named "applicationScope", SupervisorJob+IO)
 * ```
 */
val dataModule = module {

    /**
     * FileManager (Singleton)
     *
     * Android Context 를 사용하여 로컬 파일 시스템에 접근합니다.
     * Application Context 를 주입받아 메모리 누수를 방지합니다.
     */
    single<FileManager> { LocalFileManager(androidContext()) }

    /**
     * DnoteDocumentSerializer 구체 타입 (Singleton).
     *
     * DOCUNOTE-134: [LocalLibraryRepository] 가 displayName overload 호출을 위해
     * 구체 타입에 직접 의존합니다. SRP 위반 최소 — LibraryRepository 는 본질적으로
     * .dnote 전용 책임이므로 수용 가능.
     */
    single { DnoteDocumentSerializer() }

    /**
     * DocumentSerializer alias (동일 [DnoteDocumentSerializer] 인스턴스).
     *
     * [DocumentRepository] 등 인터페이스 의존자가 사용. `get<DnoteDocumentSerializer>()` 로
     * 동일 인스턴스를 재사용하여 메모리 효율 + Json 인스턴스 공유.
     *
     * DOCUNOTE-126: JsonDocumentSerializer → DnoteDocumentSerializer 전환 완료.
     */
    single<DocumentSerializer> { get<DnoteDocumentSerializer>() }

    /**
     * DocumentRepository (Singleton)
     *
     * 단일 문서 저장/불러오기를 담당합니다.
     * FileManager 와 DocumentSerializer 를 조합합니다.
     */
    single<DocumentRepository> {
        LocalDocumentRepository(
            fileManager = get(),
            serializer = get()
        )
    }

    // ============================================================
    // 라이브러리 영속화 (DOCUNOTE-134)
    // ============================================================

    /**
     * 인덱스 전용 Json (Planning P6).
     *
     * - prettyPrint = true: 인덱스는 사용자/개발자 디버깅용 우선
     * - ignoreUnknownKeys = true: schemaVersion 진화 대비 forward compat
     * - encodeDefaults = true: Optional 필드 명시적 인코딩 → wire format 안정성
     */
    single<Json>(named("libraryIndexJson")) {
        Json {
            prettyPrint = true
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }

    /**
     * .dnote manifest 부분 파싱 전용 Json.
     *
     * formatVersion 1.0 (displayName 필드 부재) 와 1.1 (displayName 필드 보유) 양립 위한
     * `ignoreUnknownKeys = true`. prettyPrint 는 무관 (decode only).
     */
    single<Json>(named("dnoteManifestJson")) {
        Json {
            prettyPrint = false
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }

    /**
     * applicationScope (Singleton, Planning P3).
     *
     * SupervisorJob + Dispatchers.IO. [LocalLibraryRepository] init 비동기 로드용.
     * Koin single + SupervisorJob 으로 앱 종료까지 유지됩니다.
     */
    single<CoroutineScope>(named("applicationScope")) {
        CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    /**
     * LibraryIndexStore (Singleton, DOCUNOTE-134).
     *
     * `library_index.json` 영속화 + .dnote 스캔 자가 복구 책임.
     * baseDirProvider 는 [LocalFileManager.getDefaultDirectory] 를 lazy 호출 (테스트 주입성).
     */
    single<LibraryIndexStore> {
        LibraryIndexStore(
            context = androidContext(),
            fileManager = get(),
            json = get(named("libraryIndexJson")),
            manifestJson = get(named("dnoteManifestJson")),
            baseDirProvider = { File((get<FileManager>() as LocalFileManager).getDefaultDirectory()) }
        )
    }

    /**
     * LibraryRepository (Singleton, DOCUNOTE-133 → DOCUNOTE-134)
     *
     * # 영속화 (DOCUNOTE-134)
     *
     * - 생성자 init 에서 [applicationScope] 로 비동기 로드
     * - 모든 mutation 후 [LibraryIndexStore.save] 호출
     * - rename 시 .dnote manifest 도 재직렬화 (displayName 동기화)
     *
     * # Singleton 채택 근거
     *
     * - LibraryRepository 는 앱 전역 SSoT (Library 화면 / Editor 진입 모두 동일 인스턴스 참조)
     * - 단일 인스턴스가 인덱스 SSoT 와 init Job 라이프사이클 보장
     */
    single<LibraryRepository> {
        LocalLibraryRepository(
            fileManager = get<FileManager>() as LocalFileManager,
            documentRepository = get(),
            dnoteSerializer = get(),
            indexStore = get(),
            applicationScope = get(named("applicationScope")),
        )
    }
}
