package com.starpiece.docunote.di

import com.starpiece.docunote.data.file.FileManager
import com.starpiece.docunote.data.file.LocalFileManager
import com.starpiece.docunote.data.file.SafFileBridge
import com.starpiece.docunote.data.image.MediaBytesStore
import com.starpiece.docunote.data.library.LocalLibraryRepository
import com.starpiece.docunote.data.library.index.LibraryIndexStore
import com.starpiece.docunote.data.library.thumbnail.ThumbnailCache
import com.starpiece.docunote.data.repository.LocalDocumentRepository
import com.starpiece.docunote.data.serializer.DocumentSerializer
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.image.ImageByteSink
import com.starpiece.docunote.domain.image.ImageByteSourceResolver
import com.starpiece.docunote.domain.library.naming.DefaultFileNameGenerator
import com.starpiece.docunote.domain.library.naming.DefaultFileNameGeneratorImpl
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
 * Repository, Serializer, FileManager, IndexStore 등 외부 데이터 소스 책임을 가진
 * Data Layer 컴포넌트를 Koin DI 로 정의합니다.
 *
 * # 책임 범위 (DOCUNOTE-147 D3 Layer 이동 후)
 *
 * - 외부 데이터 소스 (파일 시스템, .dnote 직렬화, 라이브러리 인덱스)
 * - DOCUNOTE-147 이후 PDF Export 관련 컴포넌트 (PdfExporter / PdfRenderingStackFactory)
 *   는 [presentationModule] 로 이관됨 — 본 모듈은 외부 데이터 소스 책임만 보유.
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
 *   ├── CoroutineScope (named "applicationScope", SupervisorJob+IO)
 *   ├── ThumbnailGenerator / ThumbnailCache
 *   ├── File (named "appCacheDir", DOCUNOTE-149 Stage 9 D1 — Context.cacheDir SSoT)
 *   ├── DefaultFileNameGenerator
 *   └── PdfExporter (presentationModule 에서 등록)
 * ```
 *
 * # DOCUNOTE-149 Stage 9 변경 (D1 + D2)
 *
 * - **D1**: `LocalLibraryRepository` 의 `context: Context` ctor 인자가 `cacheDir: File` 로 적정화됨.
 *   `single<File>(named("appCacheDir")) { androidContext().cacheDir }` 신규 등록.
 * - **D2**: `LocalLibraryRepository` 의 `safFileBridge: SafFileBridge` ctor 인자 제거 (1차 Stage 5
 *   D1 후 사용 0건의 데드 의존). `SafFileBridge` 클래스 자체는 [DocumentManager] 등 다른 호출자
 *   가 보존하므로 single 등록 (line 90) 은 유지됨.
 */
val dataModule = module {

    /**
     * LocalFileManager (Singleton, 구체 타입).
     *
     * Android Context 를 사용하여 로컬 파일 시스템에 접근합니다.
     * Application Context 를 주입받아 메모리 누수를 방지합니다.
     *
     * DOCUNOTE-149 Stage 4: 구체 타입을 별도 등록하여 [SafFileBridge] 가 internal API
     * (newTmpFile / tmpDir) 위임에 활용 + [FileManager] alias 와 동일 인스턴스 공유.
     */
    single<LocalFileManager> { LocalFileManager(androidContext()) }

    /**
     * FileManager alias (동일 [LocalFileManager] 인스턴스).
     *
     * Path-only Stream API (DOCUNOTE-149 Stage 4 — Platform-agnostic interface).
     */
    single<FileManager> { get<LocalFileManager>() }

    /**
     * SafFileBridge (Singleton, DOCUNOTE-149 Stage 4 D2 = C Hybrid).
     *
     * SAF Uri ↔ atomic 정책 어댑터 — [FileManager] 의 Path-only interface 순수성과
     * atomic write 정책 봉인을 동시에 보존하는 Hybrid 패턴.
     */
    single<SafFileBridge> { SafFileBridge(androidContext(), get<LocalFileManager>()) }

    /**
     * MediaBytesStore Singleton — DOCUNOTE-158 Iteration 13 Stage 5 (RC-IMAGE-5 + RC-IMAGE-7).
     *
     * # 책임 (UDQ_ITER13-7 = A + UDQ_ITER13-8 = C 정합)
     *
     * `referenceKey: String` (`.dnote` v2.1 §6.6.4) → raw byte payload (PNG / JPEG / WebP) 의
     * process-level 단일 store.
     *
     * # wire site
     *
     * - [com.starpiece.docunote.application.viewmodel.ImageViewModel.insertImage] — SAF Content
     *   URI 의 byte 를 본 store 에 등록 (저장 시 직렬화 영역에서 lookup).
     * - [DnoteDocumentSerializer] — serialize 시 [ImageByteSourceResolver.resolveBytes] 로
     *   lookup, deserialize 시 [ImageByteSink.storeBytes] 로 등록.
     * - [com.starpiece.docunote.presentation.image.rendering.ImageRendererImpl] — 렌더링 시점
     *   [com.starpiece.docunote.presentation.image.cache.ImageBitmapCache.get] 의 byteSource
     *   lambda 안에서 [ImageByteSourceResolver.resolveBytes] 호출.
     *
     * # singleton 보장
     *
     * 모든 wire site 가 동일 인스턴스를 참조해야 referenceKey → byte 매핑이 일관 보존됩니다.
     */
    single { MediaBytesStore() }

    /**
     * [ImageByteSourceResolver] alias (DIP — Domain interface 의존자용).
     *
     * 동일 [MediaBytesStore] singleton 인스턴스를 [ImageByteSourceResolver] interface 로
     * 노출 — read-only 의존자 (DnoteDocumentSerializer.serialize / ImageRenderer 의 byteSource
     * lambda) 가 본 alias 로 의존.
     */
    single<ImageByteSourceResolver> { get<MediaBytesStore>() }

    /**
     * [ImageByteSink] alias (DIP — Domain interface 의존자용).
     *
     * 동일 [MediaBytesStore] singleton 인스턴스를 [ImageByteSink] interface 로 노출 —
     * write 의존자 (DnoteDocumentSerializer.deserialize / ImageViewModel.insertImage) 가 본
     * alias 로 의존.
     */
    single<ImageByteSink> { get<MediaBytesStore>() }

    /**
     * DnoteDocumentSerializer 구체 타입 (Singleton).
     *
     * DOCUNOTE-134: [LocalLibraryRepository] 가 displayName overload 호출을 위해
     * 구체 타입에 직접 의존합니다. SRP 위반 최소 — LibraryRepository 는 본질적으로
     * .dnote 전용 책임이므로 수용 가능.
     *
     * # DOCUNOTE-158 Iteration 13 Stage 5 (RC-IMAGE-5)
     *
     * Image byte 영역 (resolver / sink) 을 [MediaBytesStore] singleton 으로 wire — `.dnote`
     * serialize 시 [ImageByteSourceResolver.resolveBytes] 로 byte lookup, deserialize 시
     * [ImageByteSink.storeBytes] 로 byte 등록.
     */
    single {
        DnoteDocumentSerializer(
            imageByteSourceResolver = get<ImageByteSourceResolver>(),
            imageByteSink = get<ImageByteSink>()
        )
    }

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
     * 앱 캐시 디렉토리 (Singleton, DOCUNOTE-149 Stage 9 D1).
     *
     * `androidContext().cacheDir` 의 SSoT — [LocalLibraryRepository] 가 썸네일 디스크 캐시
     * (`cacheDir/library/thumbnails/{id}.webp`) + import tmp 디렉토리 (`cacheDir/dnote-import/`)
     * 의 루트로 사용합니다.
     *
     * # 명명 규약 근거 (Planning §3.2.3 UDQ-1)
     *
     * `appCacheDir` 접두사는 system 의 `cacheDir` 와 구분하기 위한 의미적 prefix 입니다.
     * 현 단계는 Application Context.cacheDir 동등이지만, 향후 sub-dir 분리 (예: 썸네일 전용
     * cacheDir) 시 자연 확장 가능합니다.
     *
     * # KMP / 테스트 용이성
     *
     * 본 등록을 named qualifier 로 분리하여 향후 Kotlin Multiplatform 마이그레이션 시
     * actual 분리 (예: iOS NSCachesDirectory) 를 LocalLibraryRepository ctor 변경 0 건으로
     * 수용할 수 있습니다 (LSP / DIP 정합).
     */
    single<File>(named("appCacheDir")) { androidContext().cacheDir }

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
            baseDirProvider = { File(get<LocalFileManager>().getDefaultDirectory()) }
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
    // ============================================================
    // 썸네일 캐시 (DOCUNOTE-135 → DOCUNOTE-149 D3)
    // ============================================================

    /**
     * ThumbnailCache (Singleton, DOCUNOTE-135 Stage 1 Step 4 → DOCUNOTE-149 Stage 6 D3).
     *
     * 라이브러리 화면이 표시할 비트맵을 메모리에 LRU 캐싱합니다 (기본 32 항목, Planning P5).
     * 디스크 → 메모리 디코딩 자체와 UI 표시는 본 이슈 범위 외 (DOCUNOTE-136).
     *
     * # 위치 유지 근거 (DOCUNOTE-149 D3)
     *
     * Cache/Repository 책임 (Bitmap 메모리 보관 + Library 메타데이터 양방향 캐시) 은
     * Data Layer 의 외부 데이터 소스 본질에 정합하므로 본 모듈 잔존.
     *
     * Rendering 책임 (Document → Bitmap 변환) 은 Presentation Layer 로 분해 이동되었으며
     * [presentationModule] 의 [com.starpiece.docunote.presentation.library.thumbnail.CanvasThumbnailGenerator]
     * 에서 등록됩니다.
     */
    single<ThumbnailCache> {
        ThumbnailCache()
    }

    // ============================================================
    // 표시명 생성 (DOCUNOTE-137, D5 + A5)
    // ============================================================

    /**
     * DefaultFileNameGenerator (Singleton, DOCUNOTE-137).
     *
     * DOCUNOTE-127 deferred #3 흡수 — 도메인 인터페이스이지만 데이터 영속화 흐름의 보조 헬퍼이므로
     * `dataModule` 에 묶어 등록합니다 (A5).
     *
     * [LocalLibraryRepository.createDocument] 가 displayName=null 시 본 generator 의
     * `generateDefault(existingNames)` 를 호출하여 사용자 친화적 기본명 ("새 문서", "새 문서 (2)" ...)
     * 을 생성합니다.
     */
    single<DefaultFileNameGenerator> {
        DefaultFileNameGeneratorImpl()
    }

    /**
     * LibraryRepository (Singleton).
     *
     * `pdfExporter` 의존성은 Koin 글로벌 컨테이너에서 [presentationModule] 의
     * `single<PdfExporter>` 가 주입됩니다 (DOCUNOTE-147 D3 Layer 이동).
     */
    single<LibraryRepository> {
        LocalLibraryRepository(
            fileManager = get<LocalFileManager>(),
            // DOCUNOTE-149 Stage 9 (D2): safFileBridge 인자 제거 — 1차 Stage 5 (D1) 후 사용 0건
            documentRepository = get(),
            dnoteSerializer = get(),
            indexStore = get(),
            applicationScope = get(named("applicationScope")),
            thumbnailGenerator = get(),
            thumbnailCache = get(),
            // DOCUNOTE-149 Stage 9 (D1): context = androidContext() → cacheDir 직접 주입
            cacheDir = get(named("appCacheDir")),
            defaultFileNameGenerator = get(),
            pdfExporter = get(),  // DOCUNOTE-99 Stage 3 → DOCUNOTE-147 D3: PresentationModule 에서 등록
        )
    }
}
