package com.starpiece.typen.di

import androidx.datastore.core.DataStore
import com.starpiece.typen.BuildConfig
import com.starpiece.typen.document.FlowFragmentCodec
import com.starpiece.typen.document.DocumentRepository
import com.starpiece.typen.document.storage.adapter.typen.repository.LocalDocumentRepository
import com.starpiece.typen.document.storage.adapter.typen.serializer.DocumentSerializer
import com.starpiece.typen.document.storage.adapter.typen.serializer.clipboard.JsonFlowFragmentCodec
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.TypenDocumentSerializer
import com.starpiece.typen.data.library.LocalLibraryRepository
import com.starpiece.typen.data.library.LibraryFiles
import com.starpiece.typen.data.library.MarkerFileSaveFailureStore
import com.starpiece.typen.data.library.SidecarPageFlowAxisStore
import com.starpiece.typen.data.library.SidecarRecoverySnapshotStore
import com.starpiece.typen.data.library.SidecarViewportAnchorStore
import com.starpiece.typen.data.library.index.LibraryIndexStore
import com.starpiece.typen.data.preferences.DataStoreDefaultPageFlowAxisRepository
import com.starpiece.typen.data.preferences.DataStoreRecentColorRepository
import com.starpiece.typen.data.preferences.DataStoreRotationSnapRepository
import com.starpiece.typen.data.preferences.UserPreferencesRecord
import com.starpiece.typen.data.preferences.createUserPreferencesDataStore
import com.starpiece.typen.domain.library.naming.DefaultFileNameGenerator
import com.starpiece.typen.domain.library.naming.DefaultFileNameGeneratorImpl
import com.starpiece.typen.domain.library.repository.LibraryRepository
import com.starpiece.typen.domain.library.repository.NoOpSaveFailureStore
import com.starpiece.typen.domain.library.repository.PageFlowAxisStore
import com.starpiece.typen.domain.library.repository.RecoverySnapshotStore
import com.starpiece.typen.domain.library.repository.SaveFailureStore
import com.starpiece.typen.domain.library.repository.ViewportAnchorStore
import com.starpiece.typen.domain.preferences.DefaultPageFlowAxisRepository
import com.starpiece.typen.domain.preferences.RecentColorRepository
import com.starpiece.typen.domain.preferences.RotationSnapRepository
import com.starpiece.typen.files.FileManager
import com.starpiece.typen.files.StorageFailureClassifier
import com.starpiece.typen.files.adapter.local.AndroidStorageFailureClassifier
import com.starpiece.typen.files.adapter.local.LocalFileManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import org.koin.android.ext.koin.androidContext
import org.koin.core.qualifier.named
import org.koin.core.scope.Scope
import org.koin.dsl.module
import java.io.File
import com.starpiece.typen.document.model.StrokeLodFactory
import com.starpiece.typen.document.model.DocumentValidator
import com.starpiece.typen.document.FormatDetector
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.DefaultFormatDetector
import com.starpiece.typen.document.TypenImportInspector
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.DefaultTypenImportInspector
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.ContainerCodecs

/**
 * Data Layer 의존성 모듈
 *
 * Repository, Serializer, FileManager, IndexStore 등 외부 데이터 소스 책임을 가진
 * Data Layer 컴포넌트를 Koin DI 로 정의합니다.
 *
 * # 책임 범위
 *
 * - 외부 데이터 소스 (파일 시스템, .typen 직렬화, 라이브러리 인덱스)
 * - PDF Export 관련 컴포넌트 (PdfExporter / RenderStackAssembler) 는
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
 * ├── FileManager (Interface) ← LocalFileManager (files 모듈)
 * └── DocumentSerializer (Interface) ← TypenDocumentSerializer
 *
 * LibraryRepository (Domain Interface)
 * ↑ 구현
 * LocalLibraryRepository
 * ├── FileManager (썸네일 원자 교체)
 * ├── LibraryFiles (`.typen` 디렉터리 · 항목 파일 이름)
 * ├── StorageFailureClassifier (Import 실패 판별)
 * ├── DocumentRepository
 * ├── LibraryIndexStore
 * │ ├── FileManager
 * │ ├── Json (named "libraryIndexJson", prettyPrint=true)
 * │ ├── Json (named "typenManifestJson", ignoreUnknownKeys=true)
 * │ └── baseDirProvider: () -> File
 * ├── CoroutineScope (named "applicationScope", SupervisorJob+IO)
 * ├── ThumbnailGenerator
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
 *
 * RotationSnapRepository (Domain Interface)
 * ↑ 구현
 * DataStoreRotationSnapRepository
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
 * StorageFailureClassifier (Singleton) — 저장 실패의 공간 부족 판별(Android errno).
 *
 * 원자 쓰기([FileManager])와 Library 의 Import 실패 판정이 같은 인스턴스를 쓴다.
 */
 single<StorageFailureClassifier> { AndroidStorageFailureClassifier() }

 /**
 * FileManager (Singleton) — Path-only Stream API, [LocalFileManager] 구현.
 *
 * Android Context 를 사용하여 로컬 파일 시스템에 접근합니다.
 * Application Context 를 주입받아 메모리 누수를 방지합니다.
 */
 single<FileManager> { LocalFileManager(androidContext(), logger = get(), classifier = get()) }

 /**
 * LibraryFiles (Singleton) — Library 의 `.typen` 디렉터리(`filesDir/library`)와 항목 파일 이름의 정본.
 */
 single<LibraryFiles> { LibraryFiles(androidContext().filesDir) }

 /**
 * TypenDocumentSerializer 구체 타입 (Singleton).
 *
 * [SidecarRecoverySnapshotStore] 가 복구 스냅샷 payload 읽기(`openForRecovery` — 관계 불변식 검증을 생략하는 복구 전용
 * 읽기)를 위해 구체 타입에 직접 의존합니다 — 포트 `DocumentSerializer` 표면에 없는 구체 전용 API 입니다. SRP 위반 최소 —
 * 그 저장소는 본질적으로 .typen 컨테이너 전용 책임이므로 수용 가능.
 *
 * 획 · 이미지 원본은 문서 값 밖 본문 저장소가 쥔다 — 저장은 호출자가 넘긴 원본 출처에서 원본을 얻고(메모리 원본은 부호화,
 * 옛 컨테이너 원본은 옮겨 쓰기), 읽기는 3.x 판이면 구조 · LOD 만 읽어 원본을 지연 읽는 세션 저장소를, 2.x 면 모든 원본을 고정한
 * 저장소를 돌려준다. 2.x 이미지 LOD 는 플랫폼 코덱이 필요해 Presentation 의
 * [com.starpiece.typen.document.ImageLodEncoder] 구현을 주입받는다.
 */
 single {
 TypenDocumentSerializer(
 imageLodEncoder = get(),
 appVersion = BuildConfig.VERSION_NAME,
 logger = get(),
 strokeLods = get(),
 validator = get(),
 )
 }

 /** 획 LOD 를 만들고 되살리는 자리 (Singleton, 상태 없음) — `.typen` reader 가 쓴다. */
 single<StrokeLodFactory> { StrokeLodFactory.create() }

 /** 문서 관계 invariant 검사기 (Singleton, 상태 없음) — 문서 저장소 · `.typen` reader · 편집 엔진이 함께 쓴다. */
 single<DocumentValidator> { DocumentValidator.create() }

 /** `.typen` 형식 식별 · 가져오기 ZIP 검사 (Singleton) — 상태가 없다. Library 의 가져오기가 받는다. */
 single<FormatDetector> { DefaultFormatDetector() }
 single<TypenImportInspector> { DefaultTypenImportInspector(formatDetector = get(), codecs = ContainerCodecs()) }

 /**
 * DocumentSerializer alias (동일 [TypenDocumentSerializer] 인스턴스).
 *
 * [DocumentRepository] 등 인터페이스 의존자가 사용. `get<TypenDocumentSerializer>()` 로
 * 동일 인스턴스를 재사용하여 메모리 효율 + Json 인스턴스 공유.
 */
 single<DocumentSerializer> { get<TypenDocumentSerializer>() }

 /**
 * 흐름 조각 클립 표현 코덱 (Singleton) — 클립보드 앱 전용 표현(클립 설명 extras)의 JSON 해독 · 부호화(ADR-0293).
 * 상태가 없다. 클립보드 host 가 Activity 에서 얻는다.
 */
 single<FlowFragmentCodec> { JsonFlowFragmentCodec() }

 /**
 * DocumentRepository (Singleton)
 *
 * 단일 문서 저장/불러오기를 담당합니다.
 * FileManager 와 DocumentSerializer 를 조합합니다.
 */
 single<DocumentRepository> {
 LocalDocumentRepository(
 fileManager = get(),
 serializer = get(),
 validator = get(),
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
 * .typen manifest 부분 파싱 전용 Json.
 *
 * manifest 필드가 스키마 진화로 늘어날 수 있어 `ignoreUnknownKeys = true` 로 forward
 * compat 를 유지한다. prettyPrint 는 무관 (decode only).
 */
 single<Json>(named("typenManifestJson")) {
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
 * 소형 단일 레코드([com.starpiece.typen.data.library.MarkerFileSaveFailureStore] 의
 * wire payload)라 prettyPrint 는 불필요.
 *
 * # 소비자 5 종
 *
 * [com.starpiece.typen.data.library.MarkerFileSaveFailureStore](마커),
 * [com.starpiece.typen.data.library.SidecarRecoverySnapshotStore](복구 스냅샷 meta),
 * [com.starpiece.typen.data.preferences.UserPreferencesSerializer](사용자 설정),
 * [com.starpiece.typen.data.library.SidecarViewportAnchorStore](뷰포트 앵커),
 * [com.starpiece.typen.data.library.SidecarPageFlowAxisStore](페이지 배열 축) 가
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
 * applicationScope (Singleton) — 앱 수명 스코프.
 *
 * SupervisorJob + Dispatchers.IO. 화면 · ViewModel 수명과 무관하게 끝까지 가야 하는 작업을 띄우는 스코프다.
 * 예외 처리기가 없어 자식에서 새는 예외는 앱을 종료시킨다 — 이 스코프에 작업을 띄우는 자리가 예외를 흡수한다.
 * 작업을 띄우는 자리와 각 자리의 예외 흡수는 foundation Spec §3 FND-INV5 가 정본이다.
 * 프로덕션 코드는 이 스코프를 취소하지 않아 앱 프로세스와 함께 끝난다.
 */
 single<CoroutineScope>(named("applicationScope")) {
 CoroutineScope(SupervisorJob() + Dispatchers.IO)
 }

 /**
 * 앱 캐시 디렉토리 (Singleton).
 *
 * `androidContext().cacheDir` 의 SSoT — [LocalLibraryRepository] 가 썸네일 디스크 캐시
 * (`cacheDir/library/thumbnails/{id}.webp`) + import tmp 디렉토리 (`cacheDir/typen-import/`)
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
 * `library_index.json` 영속화 + .typen 스캔 자가 복구 책임.
 * baseDirProvider 는 [LibraryFiles.getDefaultDirectory] 를 lazy 호출 (테스트 주입성) — `.typen` 스캔과
 * 인덱스 파일 위치가 이 경로 하나를 쓴다.
 */
 single<LibraryIndexStore> {
 LibraryIndexStore(
 fileManager = get(),
 json = get(named("libraryIndexJson")),
 manifestJson = get(named("typenManifestJson")),
 baseDirProvider = libraryBaseDirProvider(),
 logger = get(),
 )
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
 * `filesDir/library/{itemId}.typen.savefail` 소형 JSON — [MarkerFileSaveFailureStore] 참조.
 * [com.starpiece.typen.application.autosave.AutoSaveController.noOp] 구성(자동 저장 재료
 * 미주입 단위 테스트 등)은 이 singleton 을 거치지 않고 [NoOpSaveFailureStore] 를 직접 사용한다.
 */
 single<SaveFailureStore> {
 MarkerFileSaveFailureStore(
 fileManager = get(),
 json = get(named("saveFailureJson")),
 baseDirProvider = libraryBaseDirProvider(),
 logger = get(),
 )
 }

 /**
 * RecoverySnapshotStore (Singleton) — 사이드카 파일 기반 실 구현.
 *
 * `filesDir/library/recovery/{itemId}.typen.recovery`(+`-meta`) — [SidecarRecoverySnapshotStore]
 * 참조. `mainFileNameProvider` 는 본 `.typen` 명명 규약의 소유자
 * ([LibraryFiles.generateLibraryFileName]) 를 함수 참조로 주입한다. [com.starpiece.typen.application.autosave.AutoSaveController.noOp] 구성은 이
 * singleton 을 거치지 않고 [com.starpiece.typen.domain.library.repository.NoOpRecoverySnapshotStore]
 * 를 직접 사용한다.
 */
 single<RecoverySnapshotStore> {
 SidecarRecoverySnapshotStore(
 fileManager = get(),
 serializer = get<TypenDocumentSerializer>(),
 json = get(named("saveFailureJson")),
 baseDirProvider = libraryBaseDirProvider(),
 mainFileNameProvider = get<LibraryFiles>()::generateLibraryFileName,
 logger = get(),
 )
 }

 /**
 * ViewportAnchorStore (Singleton) — 사이드카 파일 기반 실 구현.
 *
 * `filesDir/library/{itemId}.typen.viewport` — [SidecarViewportAnchorStore] 참조. 항목별
 * 마지막 뷰포트 앵커만 담는다(문서 본문·wire 무관, 앱 로컬).
 */
 single<ViewportAnchorStore> {
 SidecarViewportAnchorStore(
 fileManager = get(),
 json = get(named("saveFailureJson")),
 baseDirProvider = libraryBaseDirProvider(),
 logger = get(),
 )
 }

 /**
 * PageFlowAxisStore (Singleton) — 사이드카 파일 기반 실 구현.
 *
 * `filesDir/library/{itemId}.typen.pageflow` — [SidecarPageFlowAxisStore] 참조. 항목별 페이지 배열 축(이
 * 문서만의 방향)만 담는다(문서 본문·wire 무관, 앱 로컬).
 */
 single<PageFlowAxisStore> {
 SidecarPageFlowAxisStore(
 fileManager = get(),
 json = get(named("saveFailureJson")),
 baseDirProvider = libraryBaseDirProvider(),
 logger = get(),
 )
 }

 /**
 * LibraryRepository (Singleton).
 *
 * # 영속화
 *
 * - 생성자 init 에서 [applicationScope] 로 비동기 로드
 * - 모든 mutation 후 [LibraryIndexStore.save] 호출
 * - rename 시 .typen manifest 도 재직렬화 (displayName 동기화)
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
 fileManager = get(),
 libraryFiles = get(),
 failureClassifier = get(),
 documentRepository = get(),
 indexStore = get(),
 applicationScope = get(named("applicationScope")),
 thumbnailGenerator = get(),
 // context = androidContext() → cacheDir 직접 주입
 cacheDir = get(named("appCacheDir")),
 defaultFileNameGenerator = get(),
 pdfExporter = get(), // PresentationModule 에서 등록
 saveFailureStore = get(),
 recoverySnapshotStore = get(),
 viewportAnchorStore = get(),
 pageFlowAxisStore = get(),
 formatDetector = get(),
 importInspector = get(),
 logger = get(),
 )
 }

 // ============================================================
 // 사용자 설정 (문서 저장 경계 밖 — 팔레트 최근 사용 색 · 기본 페이지 배열 축)
 // ============================================================

 /**
 * 사용자 설정 typed DataStore (Singleton).
 *
 * `filesDir/datastore/user_preferences.json` —
 * [com.starpiece.typen.data.preferences.USER_PREFERENCES_RELATIVE_PATH] 참조.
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
 * [com.starpiece.typen.data.preferences.DataStoreRecentColorRepository] 가 위
 * DataStore 위에서 구현한다.
 */
 single<RecentColorRepository> {
 DataStoreRecentColorRepository(get())
 }

 /**
 * DefaultPageFlowAxisRepository (Singleton).
 *
 * [com.starpiece.typen.data.preferences.DataStoreDefaultPageFlowAxisRepository] 가 위 DataStore 위에서
 * 구현한다(최근 사용 색과 같은 파일의 다른 필드).
 */
 single<DefaultPageFlowAxisRepository> {
 DataStoreDefaultPageFlowAxisRepository(get())
 }

 /**
 * RotationSnapRepository (Singleton).
 *
 * [com.starpiece.typen.data.preferences.DataStoreRotationSnapRepository] 가 위 DataStore 위에서
 * 구현한다(최근 사용 색 · 기본 페이지 배열 축과 같은 파일의 다른 필드).
 */
 single<RotationSnapRepository> {
 DataStoreRotationSnapRepository(get())
 }
}

/**
 * 라이브러리 `.typen` 디렉터리 제공자 — 그 디렉터리에 파일을 두는 저장소(인덱스 · 저장 실패 기록 · 복구 스냅샷 · 뷰포트 앵커 ·
 * 페이지 넘김 방향)가 함께 쓴다. 경로의 정본은 [LibraryFiles.getDefaultDirectory] 다.
 *
 * 정의할 때 [LibraryFiles] 를 한 번 얻고, 제공자는 그 인스턴스에만 묻는다 — 부를 때마다 Koin 을 조회하지 않으므로
 * 저장소가 Koin 컨테이너를 붙잡지 않는다.
 */
private fun Scope.libraryBaseDirProvider(): () -> File {
    val libraryFiles = get<LibraryFiles>()
    return { File(libraryFiles.getDefaultDirectory()) }
}
