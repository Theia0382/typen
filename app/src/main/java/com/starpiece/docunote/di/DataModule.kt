package com.starpiece.docunote.di

import androidx.datastore.core.DataStore
import com.starpiece.docunote.data.file.FileManager
import com.starpiece.docunote.data.file.LocalFileManager
import com.starpiece.docunote.data.image.MediaBytesStore
import com.starpiece.docunote.data.library.LocalLibraryRepository
import com.starpiece.docunote.data.library.MarkerFileSaveFailureStore
import com.starpiece.docunote.data.library.SidecarPageFlowAxisStore
import com.starpiece.docunote.data.library.SidecarRecoverySnapshotStore
import com.starpiece.docunote.data.library.SidecarViewportAnchorStore
import com.starpiece.docunote.data.library.index.LibraryIndexStore
import com.starpiece.docunote.data.library.thumbnail.ThumbnailCache
import com.starpiece.docunote.data.preferences.DataStoreDefaultPageFlowAxisRepository
import com.starpiece.docunote.data.preferences.DataStoreRecentColorRepository
import com.starpiece.docunote.data.preferences.UserPreferencesRecord
import com.starpiece.docunote.data.preferences.createUserPreferencesDataStore
import com.starpiece.docunote.data.repository.LocalDocumentRepository
import com.starpiece.docunote.data.serializer.DocumentSerializer
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.image.ImageByteSink
import com.starpiece.docunote.domain.image.ImageByteSourceResolver
import com.starpiece.docunote.domain.library.naming.DefaultFileNameGenerator
import com.starpiece.docunote.domain.library.naming.DefaultFileNameGeneratorImpl
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.domain.library.repository.NoOpSaveFailureStore
import com.starpiece.docunote.domain.library.repository.PageFlowAxisStore
import com.starpiece.docunote.domain.library.repository.RecoverySnapshotStore
import com.starpiece.docunote.domain.library.repository.SaveFailureStore
import com.starpiece.docunote.domain.library.repository.ViewportAnchorStore
import com.starpiece.docunote.domain.preferences.DefaultPageFlowAxisRepository
import com.starpiece.docunote.domain.preferences.RecentColorRepository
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
 * # 책임 범위
 *
 * - 외부 데이터 소스 (파일 시스템, .dnote 직렬화, 라이브러리 인덱스)
 * - PDF Export 관련 컴포넌트 (PdfExporter / PdfRenderingStackFactory) 는
 * [presentationModule] 소관 — 본 모듈은 외부 데이터 소스 책임만 보유.
 *
 * Clean Architecture 준수:
 * - Domain Layer 인터페이스를 타입으로 사용
 * - Data Layer 구현체를 바인딩
 *
 * 의존성 그래프:
 * ```
 * DocumentRepository (Domain Interface)
 * ↑ 구현
 * LocalDocumentRepository
 * ├── FileManager (Interface) ← LocalFileManager
 * └── DocumentSerializer (Interface) ← DnoteDocumentSerializer
 *
 * LibraryRepository (Domain Interface)
 * ↑ 구현
 * LocalLibraryRepository
 * ├── LocalFileManager (구체)
 * ├── DocumentRepository
 * ├── LibraryIndexStore
 * │ ├── Context
 * │ ├── FileManager
 * │ ├── Json (named "libraryIndexJson", prettyPrint=true)
 * │ ├── Json (named "dnoteManifestJson", ignoreUnknownKeys=true)
 * │ └── baseDirProvider: () -> File
 * ├── CoroutineScope (named "applicationScope", SupervisorJob+IO)
 * ├── ThumbnailGenerator / ThumbnailCache
 * ├── File (named "appCacheDir", Context.cacheDir SSoT)
 * ├── DefaultFileNameGenerator
 * ├── PdfExporter (presentationModule 에서 등록)
 * ├── SaveFailureStore (Domain Interface) ← MarkerFileSaveFailureStore
 * ├── RecoverySnapshotStore (Domain Interface) ← SidecarRecoverySnapshotStore
 * ├── ViewportAnchorStore (Domain Interface) ← SidecarViewportAnchorStore
 * └── PageFlowAxisStore (Domain Interface) ← SidecarPageFlowAxisStore
 * (두 사이드카 저장소의 파일 연산은 각자 안에서 만드는 ItemSidecarFiles — DI 대상 아님)
 *
 * RecentColorRepository (Domain Interface)
 * ↑ 구현
 * DataStoreRecentColorRepository
 * └── DataStore<UserPreferencesRecord>
 * ├── UserPreferencesSerializer ← Json (named "saveFailureJson")
 * └── produceFile: filesDir/datastore/user_preferences.json, scope: applicationScope
 *
 * DefaultPageFlowAxisRepository (Domain Interface)
 * ↑ 구현
 * DataStoreDefaultPageFlowAxisRepository
 * └── DataStore<UserPreferencesRecord> (위와 같은 인스턴스 — 같은 파일의 다른 필드)
 * ```
 *
 * # 라이브러리 영속화 의존성
 *
 * - `LocalLibraryRepository` 는 `cacheDir: File` 을 ctor 인자로 받습니다.
 * `single<File>(named("appCacheDir")) { androidContext().cacheDir }` 로 등록됩니다.
 */
val dataModule = module {

 /**
 * LocalFileManager (Singleton, 구체 타입).
 *
 * Android Context 를 사용하여 로컬 파일 시스템에 접근합니다.
 * Application Context 를 주입받아 메모리 누수를 방지합니다.
 *
 * 구체 타입을 별도 등록하여 [FileManager] alias 와 동일 인스턴스를 공유하면서,
 * `getDefaultDirectory` · `generateLibraryFileName` 등 [FileManager] 표면 밖 보조
 * 메서드에 접근하는 소비자(storage Spec §3 INV-ST6)도 같은 인스턴스를 얻습니다.
 */
 single<LocalFileManager> { LocalFileManager(androidContext()) }

 /**
 * FileManager alias (동일 [LocalFileManager] 인스턴스).
 *
 * Path-only Stream API
 */
 single<FileManager> { get<LocalFileManager>() }

 /**
 * MediaBytesStore Singleton.
 *
 * # 책임
 *
 * `referenceKey: String` (`.dnote` 형식 Spec §6.6.4) → raw byte payload (PNG / JPEG / WebP) 의
 * process-level 단일 store.
 *
 * # wire site
 *
 * - [com.starpiece.docunote.application.viewmodel.ImageViewModel.prepareImagePlacement] — SAF
 * Content URI 의 byte 를 본 store 에 등록 (저장 시 직렬화 영역에서 lookup). 확정 없이 끝난 배치의
 * 등록은 [ImageByteSink.discardBytes] 로 철회.
 * - [DnoteDocumentSerializer] — serialize 시 [ImageByteSourceResolver.resolveBytes] 로
 * lookup, deserialize 시 [ImageByteSink.storeBytes] 로 등록.
 * - [com.starpiece.docunote.presentation.image.rendering.ImageRendererImpl] — 렌더링 시점
 * [com.starpiece.docunote.presentation.image.cache.ImageBitmapCache.get] 의 byteSource
 * lambda 안에서 [ImageByteSourceResolver.resolveBytes] 호출.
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
 * write 의존자 (DnoteDocumentSerializer.deserialize / ImageViewModel.prepareImagePlacement) 가 본
 * alias 로 의존.
 */
 single<ImageByteSink> { get<MediaBytesStore>() }

 /**
 * DnoteDocumentSerializer 구체 타입 (Singleton).
 *
 * [SidecarRecoverySnapshotStore] 가 복구 스냅샷 payload 기록/읽기(`serialize` /
 * `deserializeForRecovery`)를 위해 구체 타입에 직접 의존합니다 — 두 메서드 모두 포트
 * `DocumentSerializer` 표면에 없는 구체 전용 API 입니다. SRP 위반 최소 — 그 저장소는
 * 본질적으로 .dnote 컨테이너 전용 책임이므로 수용 가능.
 *
 * # Image byte wiring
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
 // 라이브러리 영속화
 // ============================================================

 /**
 * 인덱스 전용 Json.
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
 * manifest 필드가 스키마 진화로 늘어날 수 있어 `ignoreUnknownKeys = true` 로 forward
 * compat 를 유지한다. prettyPrint 는 무관 (decode only).
 */
 single<Json>(named("dnoteManifestJson")) {
 Json {
 prettyPrint = false
 ignoreUnknownKeys = true
 encodeDefaults = true
 }
 }

 /**
 * 저장 실패 마커 파일 전용 Json.
 *
 * `ignoreUnknownKeys = true`: 마커 페이로드 스키마 진화 대비 forward compat.
 * 소형 단일 레코드([com.starpiece.docunote.data.library.MarkerFileSaveFailureStore] 의
 * wire payload)라 prettyPrint 는 불필요.
 *
 * # 소비자 5 종
 *
 * [com.starpiece.docunote.data.library.MarkerFileSaveFailureStore](마커),
 * [com.starpiece.docunote.data.library.SidecarRecoverySnapshotStore](복구 스냅샷 meta),
 * [com.starpiece.docunote.data.preferences.UserPreferencesSerializer](사용자 설정),
 * [com.starpiece.docunote.data.library.SidecarViewportAnchorStore](뷰포트 앵커),
 * [com.starpiece.docunote.data.library.SidecarPageFlowAxisStore](페이지 배열 축) 가
 * 함께 재사용한다 — 다섯 payload 모두 소형 단일 레코드라는 동일 요구를 가지므로, 요구마다
 * 별도 Json 을 신설하는 것은 중복이다.
 */
 single<Json>(named("saveFailureJson")) {
 Json {
 prettyPrint = false
 ignoreUnknownKeys = true
 encodeDefaults = true
 }
 }

 /**
 * applicationScope (Singleton).
 *
 * SupervisorJob + Dispatchers.IO. [LocalLibraryRepository] init 비동기 로드용.
 * Koin single + SupervisorJob 으로 앱 종료까지 유지됩니다.
 */
 single<CoroutineScope>(named("applicationScope")) {
 CoroutineScope(SupervisorJob() + Dispatchers.IO)
 }

 /**
 * 앱 캐시 디렉토리 (Singleton).
 *
 * `androidContext().cacheDir` 의 SSoT — [LocalLibraryRepository] 가 썸네일 디스크 캐시
 * (`cacheDir/library/thumbnails/{id}.webp`) + import tmp 디렉토리 (`cacheDir/dnote-import/`)
 * 의 루트로 사용합니다.
 *
 * # 명명 규약 근거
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
 * LibraryIndexStore (Singleton).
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

 // ============================================================
 // 썸네일 캐시
 // ============================================================

 /**
 * ThumbnailCache (Singleton).
 *
 * 라이브러리 화면이 표시할 비트맵을 메모리에 LRU 캐싱합니다 (기본 32 항목).
 * 디스크 → 메모리 디코딩 자체와 UI 표시는 이 캐시의 책임이 아닙니다.
 *
 * # 위치 근거
 *
 * 항목 id 를 키로 한 비트맵 메모리 보관(LRU)은 Data Layer 의 캐시 책임이라 본 모듈이
 * 등록합니다.
 *
 * 썸네일 렌더는 Presentation Layer 의
 * [com.starpiece.docunote.presentation.library.thumbnail.CanvasThumbnailGenerator] 가
 * 맡으며 [presentationModule] 에서 등록됩니다.
 */
 single<ThumbnailCache> {
 ThumbnailCache()
 }

 // ============================================================
 // 표시명 생성
 // ============================================================

 /**
 * DefaultFileNameGenerator (Singleton).
 *
 * 도메인 인터페이스이지만 데이터 영속화 흐름의 보조 헬퍼이므로
 * `dataModule` 에 묶어 등록합니다.
 *
 * [LocalLibraryRepository.createDocument] 가 displayName=null 시 본 generator 의
 * `generateDefault(existingNames)` 를 호출하여 사용자 친화적 기본명 ("새 문서", "새 문서 (2)" ...)
 * 을 생성합니다.
 */
 single<DefaultFileNameGenerator> {
 DefaultFileNameGeneratorImpl()
 }

 // ============================================================
 // 저장 실패 사실 영속 기록
 // ============================================================

 /**
 * SaveFailureStore (Singleton) — 마커 파일 기반 실 구현.
 *
 * `filesDir/library/{itemId}.dnote.savefail` 소형 JSON — [MarkerFileSaveFailureStore] 참조.
 * [com.starpiece.docunote.application.autosave.AutoSaveController.noOp] 구성(자동 저장 재료
 * 미주입 단위 테스트 등)은 이 singleton 을 거치지 않고 [NoOpSaveFailureStore] 를 직접 사용한다.
 */
 single<SaveFailureStore> {
 MarkerFileSaveFailureStore(
 fileManager = get(),
 json = get(named("saveFailureJson")),
 baseDirProvider = { File(get<LocalFileManager>().getDefaultDirectory()) },
 )
 }

 /**
 * RecoverySnapshotStore (Singleton) — 사이드카 파일 기반 실 구현.
 *
 * `filesDir/library/recovery/{itemId}.dnote.recovery`(+`-meta`) — [SidecarRecoverySnapshotStore]
 * 참조. `mainFileNameProvider` 는 본 `.dnote` 명명 규약의 소유자
 * ([LocalFileManager.generateLibraryFileName]) 를 함수 참조로 주입한다 —
 * [FileManager] 인터페이스 자체에는 이 파생 메서드가 없어 구체 타입을 통해서만 얻을 수
 * 있다. [com.starpiece.docunote.application.autosave.AutoSaveController.noOp] 구성은 이
 * singleton 을 거치지 않고 [com.starpiece.docunote.domain.library.repository.NoOpRecoverySnapshotStore]
 * 를 직접 사용한다.
 */
 single<RecoverySnapshotStore> {
 SidecarRecoverySnapshotStore(
 fileManager = get(),
 serializer = get<DnoteDocumentSerializer>(),
 json = get(named("saveFailureJson")),
 baseDirProvider = { File(get<LocalFileManager>().getDefaultDirectory()) },
 mainFileNameProvider = get<LocalFileManager>()::generateLibraryFileName,
 )
 }

 /**
 * ViewportAnchorStore (Singleton) — 사이드카 파일 기반 실 구현.
 *
 * `filesDir/library/{itemId}.dnote.viewport` — [SidecarViewportAnchorStore] 참조. 항목별
 * 마지막 뷰포트 앵커만 담는다(문서 본문·wire 무관, 앱 로컬).
 */
 single<ViewportAnchorStore> {
 SidecarViewportAnchorStore(
 fileManager = get(),
 json = get(named("saveFailureJson")),
 baseDirProvider = { File(get<LocalFileManager>().getDefaultDirectory()) },
 )
 }

 /**
 * PageFlowAxisStore (Singleton) — 사이드카 파일 기반 실 구현.
 *
 * `filesDir/library/{itemId}.dnote.pageflow` — [SidecarPageFlowAxisStore] 참조. 항목별 페이지 배열 축(이
 * 문서만의 방향)만 담는다(문서 본문·wire 무관, 앱 로컬).
 */
 single<PageFlowAxisStore> {
 SidecarPageFlowAxisStore(
 fileManager = get(),
 json = get(named("saveFailureJson")),
 baseDirProvider = { File(get<LocalFileManager>().getDefaultDirectory()) },
 )
 }

 /**
 * LibraryRepository (Singleton).
 *
 * # 영속화
 *
 * - 생성자 init 에서 [applicationScope] 로 비동기 로드
 * - 모든 mutation 후 [LibraryIndexStore.save] 호출
 * - rename 시 .dnote manifest 도 재직렬화 (displayName 동기화)
 *
 * # Singleton 채택 근거
 *
 * - LibraryRepository 는 앱 전역 SSoT (Library 화면 / Editor 진입 모두 동일 인스턴스 참조)
 * - 단일 인스턴스가 인덱스 SSoT 와 init Job 라이프사이클 보장
 *
 * `pdfExporter` 의존성은 Koin 글로벌 컨테이너에서 [presentationModule] 의
 * `single<PdfExporter>` 가 주입됩니다
 */
 single<LibraryRepository> {
 LocalLibraryRepository(
 fileManager = get<LocalFileManager>(),
 documentRepository = get(),
 indexStore = get(),
 applicationScope = get(named("applicationScope")),
 thumbnailGenerator = get(),
 thumbnailCache = get(),
 // context = androidContext() → cacheDir 직접 주입
 cacheDir = get(named("appCacheDir")),
 defaultFileNameGenerator = get(),
 pdfExporter = get(), // PresentationModule 에서 등록
 saveFailureStore = get(),
 recoverySnapshotStore = get(),
 viewportAnchorStore = get(),
 pageFlowAxisStore = get(),
 )
 }

 // ============================================================
 // 사용자 설정 (문서 저장 경계 밖 — 팔레트 최근 사용 색 · 기본 페이지 배열 축)
 // ============================================================

 /**
 * 사용자 설정 typed DataStore (Singleton).
 *
 * `filesDir/datastore/user_preferences.json` —
 * [com.starpiece.docunote.data.preferences.USER_PREFERENCES_RELATIVE_PATH] 참조.
 * `applicationScope` 를 스코프로 받는다 — DataStore 는 같은 파일에 두 인스턴스가 동시에
 * 활성이면 예외를 던지므로(라이브러리 계약), 이 스코프가 취소돼야 파일 연결이 풀려 다음
 * 인스턴스가 같은 파일을 열 수 있다. 하네스가 Koin 을 재시작할 때 `applicationScope` 를
 * 먼저 취소하는 것(`PageNavigationGuardHarness.kt` 관용구)이 이 전제를 지킨다.
 */
 single<DataStore<UserPreferencesRecord>> {
 createUserPreferencesDataStore(
 filesDir = androidContext().filesDir,
 json = get(named("saveFailureJson")),
 scope = get(named("applicationScope")),
 )
 }

 /**
 * RecentColorRepository (Singleton).
 *
 * [com.starpiece.docunote.data.preferences.DataStoreRecentColorRepository] 가 위
 * DataStore 위에서 구현한다.
 */
 single<RecentColorRepository> {
 DataStoreRecentColorRepository(get())
 }

 /**
 * DefaultPageFlowAxisRepository (Singleton).
 *
 * [com.starpiece.docunote.data.preferences.DataStoreDefaultPageFlowAxisRepository] 가 위 DataStore 위에서
 * 구현한다(최근 사용 색과 같은 파일의 다른 필드).
 */
 single<DefaultPageFlowAxisRepository> {
 DataStoreDefaultPageFlowAxisRepository(get())
 }
}
