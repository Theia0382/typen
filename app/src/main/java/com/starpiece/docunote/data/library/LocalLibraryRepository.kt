package com.starpiece.docunote.data.library

import android.util.Log
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.data.file.LocalFileManager
import com.starpiece.docunote.data.file.moveReplacingAtomically
import com.starpiece.docunote.data.library.index.LibraryIndexFile
import com.starpiece.docunote.data.library.index.LibraryIndexStore
import com.starpiece.docunote.data.library.thumbnail.ThumbnailCache
import com.starpiece.docunote.data.serializer.dnote.DnoteFormat
import com.starpiece.docunote.data.serializer.dnote.FormatDetector
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentMetadata
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.exception.CorruptedContainerException
import com.starpiece.docunote.domain.exception.FileNotFoundException
import com.starpiece.docunote.domain.export.PdfExporter
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.naming.DefaultFileNameGenerator
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.domain.library.repository.PageFlowAxisStore
import com.starpiece.docunote.domain.library.repository.RecoverySnapshotStore
import com.starpiece.docunote.domain.library.repository.SaveDocumentOutcome
import com.starpiece.docunote.domain.library.repository.SaveFailureStore
import com.starpiece.docunote.domain.library.repository.ViewportAnchorStore
import com.starpiece.docunote.domain.library.thumbnail.ThumbnailGenerator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * [LibraryRepository] 의 로컬 영속화 구현
 *
 * # 책임
 *
 * - LibraryItem CRUD (createDocument / delete / rename) + observeAll
 * - `library_index.json` 영속화 ([LibraryIndexStore] 위임)
 * - 양방향 자가 복구 (missing 제거 + orphan 흡수)
 * - .dnote manifest 와 인덱스의 displayName 동기화
 *
 * # 라이프사이클
 *
 * 생성자 init 블록에서 [applicationScope] 로 비동기 로드를 시작합니다.
 * 이후 모든 mutation 메서드는 [ensureLoaded] 로 init 완료를 보장한 뒤 진행합니다 — race 방지.
 *
 * StateFlow 자연 emit 으로 첫 [observeAll] 호출은 빈 리스트로 시작했다가 로드 완료 시 자동 갱신됩니다.
 *
 * # 동시성
 *
 * `createDocument` / `delete` / `rename` / `importFromStream` 은 연산 전체를 저장소 잠금([withRepositoryLock])
 * 안에서 수행해 서로 직렬화합니다. `exportToStream` / `exportToPdfStream` 은 인덱스 조회만
 * mutex 안에서 하고, 바이트 복사·PDF 변환은 mutex 밖에서 합니다. [saveDocument] 는 존재
 * 확인만 mutex 안에서 하고 본문 write 는 mutex 밖에서 수행합니다 — 상세는 [saveDocument]
 * KDoc "body write 의 mutex 배치" 절을 참고하십시오. 이 배치는 동시 편집자가 없는 단일
 * 사용자 가정에 기대며, mutex 밖 구간과 겹치는 창은 그 절이 적습니다.
 *
 * # 자가 복구 알고리즘
 *
 * 1. `indexStore.load()` → null 시 `indexStore.rebuildFromScan()` (자가 복구)
 * 2. [reconcileWithFileSystem] :
 * - **Missing**: 인덱스에는 있으나 디스크 파일 부재 → 인덱스에서 제거 (로그)
 * - **Orphan**: 디스크에는 있으나 인덱스에 없는 .dnote → manifest 부분 파싱으로 흡수
 * 3. 변경이 있으면 `indexStore.save(reconciled)` 로 즉시 영속화
 *
 * # rename 시 manifest 동기화
 *
 * 단순 인덱스 갱신만 하면 자가 복구 시 displayName 손실 → .dnote manifest 도 재직렬화하여
 * 양쪽 SSoT 를 유지합니다
 *
 * # displayName SSoT 흐름
 *
 * displayName SSoT 는 `Document.metadata.displayName` 으로 봉인되어 있습니다.
 * 본 Repository 의 [createDocument] / [rename] 은 다음 1-arg 흐름을 따릅니다:
 *
 * 1. `Document.metadata` 를 `DocumentMetadata(displayName = name, modifiedAt = Instant.now())` 로 사전 갱신
 * - [Document] 가 `class` (data class 미사용, domain model invariant 보호) 이므로
 * 신규 [Document] 인스턴스 생성 (id / pages 보존, metadata 만 교체).
 * - [DocumentMetadata] 는 `data class` 이므로 `copy(displayName = ..., modifiedAt = ...)` 안전.
 * 2. `documentRepository.saveDocument(updated, sourceUri)` 1-arg 호출
 * - `LocalDocumentRepository.saveDocument` 가 [com.starpiece.docunote.domain.document.validation.DocumentValidator] 검증 + atomic write 수행.
 * - serialize 내부에서 `document.metadata?.displayName` 을 자동 추출하여 `manifest.displayName` 영속화.
 *
 * 이 흐름은 Editor 흐름과
 * Library 흐름이 동일한 SSoT 동기화 규약을 따릅니다.
 *
 * # LibraryIndex 동기화 호출 위치 매트릭스
 *
 * 자동 감지 (Repository 가 save 후 자체적으로 LibraryIndex 갱신) 패턴이 아닌, 각 mutation
 * 경로가 명시적으로 [launchThumbnailGeneration] 및 인덱스 갱신을 수행하는 패턴을 채택합니다.
 * 본 Repository 의 호출 위치 매트릭스:
 *
 * | 호출 위치 | 트리거 | 갱신 항목 |
 * |---------|--------|----------|
 * | [createDocument] (내부 자체 호출) | 빈 문서 첫 카드 인상 | 썸네일 비동기 생성 → 인덱스 thumbnailUri / thumbnailUpdatedAt 갱신 |
 * | [rename] (인덱스 즉시 갱신, 썸네일 미트리거) | rename 시점 | LibraryIndex.displayName / modifiedAt / fileSize 즉시 갱신 |
 * | `importFromStream` (내부 자체 호출) | Import 완료 직후 | 새 항목 인덱스 추가 + 썸네일 비동기 생성 |
 * | Editor 흐름 ([saveDocument], `AutoSaveController` 의 자동 저장 호출) | 자동/수동 저장 | 본문 .dnote write → 썸네일 비동기 재생성 → 인덱스 thumbnailUri / thumbnailUpdatedAt / fileSize 갱신 (modifiedAt 은 보존) |
 *
 * 이 매트릭스로 LibraryIndex 동기화 누락 (Library 그리드 stale 표시) 을 방지합니다 —
 * 위 표의 경로들에서 LibraryIndex 가 .dnote 와 동기화됩니다.
 *
 * # 썸네일 통합
 *
 * - [saveDocument]: 본문 write 후 [applicationScope] 에서 백그라운드 썸네일 생성 + 인덱스 갱신
 * - `createDocument`: 빈 문서 저장 직후 자체적으로 [launchThumbnailGeneration] 호출 (첫 카드 인상 보장)
 * - `delete`: 디스크 썸네일 (`cacheDir/library/thumbnails/{id}.webp`) + 메모리 캐시 + 저장 실패
 * 마커 ([SaveFailureStore.clear]) + 복구 스냅샷 ([RecoverySnapshotStore.clear]) + 마지막
 * 뷰포트 앵커 ([ViewportAnchorStore.clear]) + 문서별 페이지 배열 축 ([PageFlowAxisStore.clear]) 정리
 * ([clearItemSidecars])
 * - 썸네일 경로는 [LibraryItem.thumbnailUri] 에 **상대 경로** (`thumbnails/{id}.webp`) 로 저장됨
 * (cacheDir 시스템 정리 대비)
 * - 생성 완료 시 [LibraryItem.thumbnailUpdatedAt] 을 갱신하고 [LibraryItem.modifiedAt] 은
 * 갱신하지 않는다 — 썸네일 재생성은 문서 편집이 아니다
 *
 * @property fileManager [LocalFileManager] (`getAbsolutePath` / `generateLibraryFileName` / `getDefaultDirectory` 보조 메서드 사용)
 * @property documentRepository 단일 문서 I/O 위임 (createDocument / loadDocument / deleteDocument)
 * @property indexStore `library_index.json` 영속화 + 자가 복구 스토어
 * @property applicationScope init 비동기 로드 + 썸네일 백그라운드 생성용 scope (Koin SupervisorJob+Dispatchers.IO)
 * @property thumbnailGenerator [Document] → WEBP 비트맵 생성기
 * @property thumbnailCache 썸네일 LRU 메모리 캐시
 * @property cacheDir 앱 캐시 디렉토리 ([android.content.Context.cacheDir] SSoT).
 * 썸네일 디스크 캐시 (`cacheDir/library/thumbnails/{id}.webp`) + import tmp 디렉토리
 * (`cacheDir/dnote-import/`) 의 루트로 사용됩니다. 시스템 캐시 정리 시 자동 제거 대상이며,
 * 본 Repository 는 [android.content.Context] full reference 가 아닌 [java.io.File] 단일 의존만
 * 보유 (SRP / DIP 강화). DI 등록은 [com.starpiece.docunote.di.dataModule] 의
 * `single<File>(named("appCacheDir"))` 위임.
 * @property defaultFileNameGenerator 기본 표시명 생성 인터페이스.
 * `displayName == null` 인 [createDocument] 호출 시 위임.
 * @property pdfExporter Document → PDF 변환기. [exportToPdfStream] 가 .dnote
 * deserialize 후 본 인스턴스에 위임합니다. Mutex 미진입 (격리된 RenderingPipeline 사용).
 * @property saveFailureStore 저장 실패 사실 영속 기록 포트. [clearItemSidecars] 를 경유해
 * [delete] 가 orphan 마커 방지를 위해 [SaveFailureStore.clear] 를 호출합니다 (기록/해소의
 * 주 경로는 [com.starpiece.docunote.application.autosave.AutoSaveController] — 본 Repository 는
 * 문서 삭제 시 정리 훅 + [reconcileWithFileSystem] 의 Missing 제거 항목 정리 훅을 담당). 기본값이
 * 없다 — 호출부는 실제 저장소 또는
 * [com.starpiece.docunote.domain.library.repository.NoOpSaveFailureStore] 를 명시 주입한다
 * (무음 기본값 경로에서 정리 훅이 조용히 소멸하는 축을 막기 위함).
 * @property recoverySnapshotStore 저장 실패 시점 편집 스냅샷의 격리 보존 포트. [clearItemSidecars]
 * 를 경유해 [delete] 의 정리 훅 + [reconcileWithFileSystem] 의 Missing 제거 항목 정리 훅이
 * [saveFailureStore] 와 나란히 [RecoverySnapshotStore.clear] 를 호출하고,
 * [performLoadAndReconcile] 이 로드 경로마다 [RecoverySnapshotStore.purgeOrphans] 로 항목별
 * 훅이 놓친 잔존 사이드카를 회수합니다. 기본값이 없다 — 기록/조회의 주 경로는
 * [com.starpiece.docunote.application.autosave.AutoSaveController] 와 재진입 복구 host 다.
 * @property viewportAnchorStore 항목별 마지막 뷰포트 앵커 영속 포트. [clearItemSidecars] 를
 * 경유해 [delete] 의 정리 훅 + [reconcileWithFileSystem] 의 Missing 제거 항목 정리 훅이
 * [saveFailureStore] · [recoverySnapshotStore] 와 나란히 [ViewportAnchorStore.clear] 를
 * 호출하고, [performLoadAndReconcile] 이 로드 경로마다 [ViewportAnchorStore.purgeOrphans] 로
 * 항목별 훅이 놓친 잔존 사이드카를 회수합니다. 기본값이 없다 — 기록/조회의 주 경로는
 * 편집 진입 host 와 앱 수명 보유자다.
 * @property pageFlowAxisStore 항목별 페이지 배열 축(이 문서만의 방향) 영속 포트. [viewportAnchorStore] 와 같은
 * 두 훅([clearItemSidecars] 의 [PageFlowAxisStore.clear] · [performLoadAndReconcile] 의
 * [PageFlowAxisStore.purgeOrphans])을 따른다. 기본값이 없다 — 기록/조회의 주 경로는 편집 진입 host 와 앱 수명
 * 보유자다.
 * @property thumbnailDispatcher 썸네일 생성 코루틴([launchThumbnailGeneration]) 및
 * [ensureThumbnail] 의 썸네일 파일 존재 확인 I/O 디스패처.
 * 기본값 [Dispatchers.Default] — 생성기 ctor 기본값 주입 선례와 동형이며, Koin 결선은 이
 * 기본값에 의존해 무변경으로 유지됩니다.
 * 테스트가 `StandardTestDispatcher` 등을 주입해 launch 순서를 결정화할 수 있습니다.
 * @property lockDispatcher 저장소 잠금([withRepositoryLock])의 획득 대기 · 보유 · 해제가 일어나는
 * 디스패처 — Main 이 아니어야 한다. 기본값 [Dispatchers.IO] 이며 Koin 결선은 이 기본값에 의존해
 * 무변경으로 유지됩니다. 테스트가 썸네일 디스패처와 같은 테스트 디스패처를 주입해 잠금 안 작업까지
 * 가상 시간에 둘 수 있습니다.
 */
class LocalLibraryRepository(
 private val fileManager: LocalFileManager,
 private val documentRepository: DocumentRepository,
 private val indexStore: LibraryIndexStore,
 private val applicationScope: CoroutineScope,
 private val thumbnailGenerator: ThumbnailGenerator,
 private val thumbnailCache: ThumbnailCache,
 private val cacheDir: File,
 private val defaultFileNameGenerator: DefaultFileNameGenerator,
 private val pdfExporter: PdfExporter,
 private val saveFailureStore: SaveFailureStore,
 private val recoverySnapshotStore: RecoverySnapshotStore,
 private val viewportAnchorStore: ViewportAnchorStore,
 private val pageFlowAxisStore: PageFlowAxisStore,
 private val thumbnailDispatcher: CoroutineDispatcher = Dispatchers.Default,
 private val lockDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : LibraryRepository {

 companion object {
 private const val TAG = "LocalLibraryRepo"

 /** 썸네일 디스크 캐시 루트 (cacheDir) — `cacheDir/library/` 하위 */
 private const val THUMBNAIL_CACHE_ROOT: String = "library"

 /** 썸네일 상대 경로 prefix (`thumbnails/{id}.webp`) */
 private const val THUMBNAIL_RELATIVE_DIR: String = "thumbnails"

 /** 썸네일 파일 확장자 (WEBP_LOSSY) */
 private const val THUMBNAIL_EXTENSION: String = ".webp"

 /** 원자 교체 전 스테이징 tmp 파일 접미사 (`{id}.webp.tmp`) */
 private const val THUMBNAIL_TMP_SUFFIX: String = ".tmp"

 /**
 * 썸네일 **렌더 규약** 버전 — 같은 문서를 그려도 결과 픽셀이 달라지는 변경(예: DPI·fit
 * 산식 변경)이 있을 때마다 +1 한다. 마커 파일 부재는 이 축 도입 이전 세대(=1)로 간주해
 * 1회 purge 를 유발한다.
 *
 * [LibraryIndexFile.CURRENT_SCHEMA_VERSION] (인덱스 필드 스키마 축)과는 무관한 별도
 * 축이다 — 이름이 "schema" 를 쓰지 않는 이유이기도 하다.
 */
 private const val THUMBNAIL_RENDER_CONTRACT_VERSION = 5

 /**
 * 렌더 규약 버전 마커 파일명. [thumbnailDir] 하위에 위치한다
 * (`cacheDir/library/thumbnails/.render-contract`) — purge 대상과 동거시켜 시스템
 * 캐시 정리로 소실되어도 필요 이상의 위치 오염이 없다.
 */
 private const val THUMBNAIL_RENDER_CONTRACT_MARKER = ".render-contract"
 }

 /** 항목 목록 · 인덱스 · 로드를 직렬화하는 저장소 잠금 — [withRepositoryLock] 으로만 연다. */
 private val mutex = Mutex()

 /**
 * 저장소 잠금 구간의 유일한 진입 — 획득 대기 · 보유 · 해제를 [lockDispatcher] 위에서 실행한다.
 *
 * Editor 화면이 사라질 때 onDispose 는 Main 을 `runBlocking` 으로 막은 채 저장하고, 그 저장은
 * [saveDocument] 의 항목 조회에서 이 잠금을 기다린다. 잠금을 쥔 연산이 호출자 디스패처(Library
 * 화면은 생성 · 이름 변경 · 삭제를 Main 에서 부른다)에서 잠금을 열면, IO 에서 돌아와 잠금을 놓으려
 * 할 때 Main 을 요구해 교착한다. 그래서 `withLock` 바깥을 `withContext` 로 감싼다 — 본문만 옮기면
 * 해제와 대기자 재개가 호출자 디스패처에 남는다(library Spec §10.3 · LIB-INV12). 획득 · 해제마다
 * 디버그 로그를 남긴다(화면 이탈 시점에 잠금을 누가 쥐었는지와 보유 시간의 판정 근거).
 *
 * @param op 디버그 로그의 연산 이름
 */
 private suspend fun <T> withRepositoryLock(op: String, block: suspend () -> T): T =
 withContext(lockDispatcher) {
 mutex.withLock {
 val acquiredAt = System.nanoTime()
 if (BuildConfig.DEBUG) {
 Log.d(TAG, "repo lock acquired op=$op thread=${Thread.currentThread().name}")
 }
 try {
 block()
 } finally {
 if (BuildConfig.DEBUG) {
 Log.d(TAG, "repo lock released op=$op heldMs=${(System.nanoTime() - acquiredAt) / 1_000_000}")
 }
 }
 }
 }

 private val _items = MutableStateFlow<List<LibraryItem>>(emptyList())

 /**
 * itemId → 진행 중(또는 예정) 썸네일 생성 [Job]. per-id 단일-flight 직렬화의 SSoT.
 *
 * [launchThumbnailGeneration] 이 등록·chain 하고, 완료 시 스스로 제거한다.
 * [awaitThumbnailIdle] 이 전체 관측에 사용한다.
 */
 private val thumbnailJobs = ConcurrentHashMap<String, Job>()

 /**
 * 첫 로드 완료 여부. write 는 저장소 잠금([withRepositoryLock]) 안에서만 한다. mutex 밖의 [ensureLoaded] 는
 * 잠금 없이 읽는다 — 오래된 `false` 를 읽어도 [initJob] 이 끝났으면 기다리지 않고, 진행
 * 중이면 그 완료를 기다릴 뿐이라 결과가 같다.
 *
 * init 의 [initJob] 이 비동기로 자가 복구를 수행하지만, race 로 mutation 이 더 먼저
 * lock 을 획득할 수 있으므로 mutation 진입 시 본 flag 를 확인하여 필요 시 직접 로드합니다.
 */
 private var initialized: Boolean = false

 /**
 * init 단계 비동기 로드 + 자가 복구 Job. [ensureLoaded] 가 join 으로 완료 보장.
 *
 * 본 Job 도 저장소 잠금([withRepositoryLock])으로 진입하므로, mutation 보다 먼저 도달하면 init 가 수행되고
 * 이후 mutation 은 [initialized] = true 를 보고 skip. mutation 이 먼저 lock 을 잡으면
 * mutation 안에서 직접 [performLoadAndReconcile] 호출 → init 는 lock 획득 시 skip.
 */
 private val initJob: Job = applicationScope.launch {
 withRepositoryLock("init") {
 if (!initialized) {
 performLoadAndReconcile()
 initialized = true
 }
 }
 }

 override fun observeAll(): Flow<List<LibraryItem>> = _items.asStateFlow()

 override suspend fun get(itemId: String): LibraryItem? {
 ensureLoaded()
 return _items.value.firstOrNull { it.id == itemId }
 }

 override suspend fun createDocument(displayName: String?): LibraryItem = withRepositoryLock("createDocument") {
 ensureLoadedInternal()

 val id = UUID.randomUUID().toString()
 val fileName = fileManager.generateLibraryFileName(id) // "{uuid}.dnote"
 val sourceUri = fileManager.getAbsolutePath(fileName)
 val now = System.currentTimeMillis()
 // 기본 표시명은 DefaultFileNameGenerator 에 위임
 val name = displayName
 ?: defaultFileNameGenerator.generateDefault(_items.value.map { it.displayName })

 // 1-arg API 사용. metadata 사전 갱신 후
 // documentRepository.saveDocument 위임 (DocumentValidator + atomic write 통합).
 // Document 가 class (data class 미사용) 이므로 새 인스턴스 생성 (id / pages 보존).
 val nowInstant = Instant.now()
 val emptyDocument = documentRepository.createDocument()
 val documentToSave = Document(
 id = emptyDocument.id,
 pages = emptyDocument.pages,
 metadata = DocumentMetadata(
 displayName = name,
 createdAt = nowInstant,
 modifiedAt = nowInstant,
 )
 )
 // 첫 영속 쓰기(빈 문서 저장)부터 인덱스 저장까지는 취소 면역으로 완주한다(ADR-0191) — 쓰기 뒤
 // 관측된 취소가 본문 파일만 남기고 목록 · 인덱스 등록을 건너뛰지 않게 한다. 그 전에 이미 요청된
 // 취소는 여기서 관측해 아무것도 쓰지 않는다(NonCancellable 진입 검사는 새 문맥만 보므로 따로 확인).
 currentCoroutineContext().ensureActive()
 val item = withContext(NonCancellable) {
 try {
 documentRepository.saveDocument(documentToSave, sourceUri)
 } catch (e: Exception) {
 // 부분 상태 방지: 인덱스에 추가하지 않음
 Log.e(TAG, "Failed to save .dnote at $sourceUri", e)
 throw e
 }

 // fileSize 측정 (atomic write 직후 디스크 메타데이터 syscall)
 val fileSize = File(sourceUri).safeLength()

 val created = LibraryItem(
 id = id,
 displayName = name,
 sourceUri = sourceUri,
 createdAt = now,
 modifiedAt = now,
 fileSize = fileSize,
 )
 _items.update { it + created }
 try {
 indexStore.save(currentIndexFile())
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 // 인덱스 영속화 실패는 로그만 — _items 는 SSoT 유지, 디스크 .dnote 도 정상 작성됨.
 // 다음 mutation 시 다시 save 시도되거나, 재시작 시 자가 복구로 흡수됨.
 Log.e(TAG, "Failed to persist library index after createDocument", e)
 }
 created
 }
 Log.d(TAG, "Created LibraryItem: id=$id, sourceUri=$sourceUri")

 // 빈 문서 썸네일 백그라운드 생성 → 첫 카드 인상 보장
 // 저장소 잠금 내부지만 launchThumbnailGeneration 자체는 즉시 반환 (launch 만 수행).
 // 썸네일 생성 + 인덱스 thumbnailUri 갱신을 createDocument 가 직접 launch 합니다.
 launchThumbnailGeneration(id, documentToSave)

 item
 }

 override suspend fun delete(itemId: String): Boolean = withRepositoryLock("delete") {
 ensureLoadedInternal()

 val item = _items.value.firstOrNull { it.id == itemId } ?: return@withRepositoryLock false

 // 첫 영속 변경(본문 삭제)부터 인덱스 저장까지는 취소 면역으로 완주한다(ADR-0191) — 본문만 지우고
 // 목록 · 인덱스 · 사이드카 정리를 건너뛰지 않게 한다. 그 전에 요청된 취소는 아무것도 지우지 않는다.
 currentCoroutineContext().ensureActive()
 withContext(NonCancellable) {
 try {
 documentRepository.deleteDocument(item.sourceUri)
 } catch (e: FileNotFoundException) {
 // 멱등성: 이미 디스크에서 삭제된 경우에도 인덱스 정리 진행
 Log.w(TAG, "File already deleted: ${item.sourceUri}")
 }

 // 썸네일 디스크 + 메모리 캐시 정리 (멱등)
 try {
 val thumbnailFile = thumbnailFileFor(itemId)
 if (thumbnailFile.exists() && !thumbnailFile.delete()) {
 Log.w(TAG, "Failed to delete thumbnail file: ${thumbnailFile.absolutePath}")
 }
 } catch (e: Exception) {
 // 썸네일 정리 실패는 핵심 흐름과 무관 — 로그만
 Log.w(TAG, "Thumbnail cleanup failed for id=$itemId", e)
 }
 thumbnailCache.remove(itemId)

 // 저장 실패 마커 + 복구 스냅샷 + 마지막 뷰포트 앵커 + 문서별 페이지 배열 축 정리 (orphan 방지) — 문서
 // 자체가 사라지므로 세션 밖 표출 대상도, 복원할 위치 · 방향도 없다.
 clearItemSidecars(itemId)

 _items.update { list -> list.filterNot { it.id == itemId } }
 try {
 indexStore.save(currentIndexFile())
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 Log.e(TAG, "Failed to persist library index after delete", e)
 }
 }
 Log.d(TAG, "Deleted LibraryItem: id=$itemId")
 true
 }

 override suspend fun rename(itemId: String, newName: String): Boolean = withRepositoryLock("rename") {
 require(newName.isNotBlank()) { "newName must not be blank" }
 ensureLoadedInternal()

 val item = _items.value.firstOrNull { it.id == itemId } ?: return@withRepositoryLock false
 val now = System.currentTimeMillis()

 // 1. .dnote 본문 로드 + manifest.displayName 갱신본 조립 — 아직 아무것도 쓰지 않았으므로 취소 가능.
 // 1-arg API 사용. metadata 사전 갱신 후 documentRepository.saveDocument 위임.
 // DocumentMetadata 는 data class 이므로 copy() 안전, Document 는 class 이므로 신규 인스턴스.
 val updatedDoc = try {
 val originalDoc = documentRepository.loadDocument(item.sourceUri)
 val nowInstant = Instant.now()
 val previousMetadata = originalDoc.metadata
 val updatedMetadata = previousMetadata?.copy(
 displayName = newName,
 modifiedAt = nowInstant,
 ) ?: DocumentMetadata(
 displayName = newName,
 createdAt = nowInstant,
 modifiedAt = nowInstant,
 )
 Document(
 id = originalDoc.id,
 pages = originalDoc.pages,
 metadata = updatedMetadata,
 )
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 // 본문 로드 실패 시 인덱스 변경 없이 false 반환 (인덱스 ↔ manifest 일관성 유지)
 Log.e(TAG, "Failed to load .dnote for rename: id=$itemId", e)
 return@withRepositoryLock false
 }

 // 2. manifest 재기록(첫 영속 쓰기)부터 인덱스 저장까지는 취소 면역으로 완주한다(ADR-0191) — 쓰기
 // 뒤 관측된 취소가 "manifest 는 새 이름, 목록 · 인덱스는 옛 이름" 을 남기지 않게 한다. 그 전에
 // 요청된 취소는 여기서 관측해 아무것도 쓰지 않는다.
 currentCoroutineContext().ensureActive()
 withContext(NonCancellable) {
 try {
 documentRepository.saveDocument(updatedDoc, item.sourceUri)
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 // .dnote 갱신 실패 시 인덱스 변경 없이 false 반환 (인덱스 ↔ manifest 일관성 유지)
 Log.e(TAG, "Failed to update .dnote manifest for rename: id=$itemId", e)
 return@withContext false
 }

 // 3. 인덱스 갱신
 val updated = item.copy(
 displayName = newName,
 modifiedAt = maxOf(now, item.createdAt),
 fileSize = File(item.sourceUri).safeLength(),
 )
 _items.update { list -> list.map { if (it.id == itemId) updated else it } }
 try {
 indexStore.save(currentIndexFile())
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 Log.e(TAG, "Failed to persist library index after rename", e)
 }
 Log.d(TAG, "Renamed LibraryItem: id=$itemId, newName=$newName")
 true
 }
 }

 /**
 * Editor 흐름 (자동 / 수동 저장) 의 본문 영속화 진입점
 *
 * # 동작 (write -> 썸네일 -> 인덱스 순차 위임)
 *
 * 1. [ensureLoaded] 로 init 완료 보장 (mutex 외부 진입)
 * 2. [_items] 에서 [itemId] 존재 확인 + 스냅샷 (mutex 직렬화). 저장 도중 [delete] 된
 *    항목은 본문 write 를 생략하고 [SaveDocumentOutcome.TARGET_ABSENT] 를 반환한다
 *    (race 방지).
 * 3. `documentRepository.saveDocument(document, item.sourceUri)` 로 본문 .dnote write
 *    (suspend, 동기 await). atomic write + SHA-256 + 검증은
 *    `LocalDocumentRepository.saveDocument` 내부에 봉인되어 있으므로 재구현 없이 위임 (SSoT).
 * 4. [launchThumbnailGeneration] 으로 썸네일 재생성 + 인덱스 (thumbnailUri /
 *    thumbnailUpdatedAt / fileSize) 갱신. `modifiedAt` 은 보존한다 — 썸네일 갱신은
 *    문서 편집이 아니므로 그리드 정렬 키를 밀어올리지 않는다.
 *
 * # body write 의 mutex 배치
 *
 * 본문 write 는 본 Repository 의 [mutex] 밖에서 수행한다. write 는 atomic (tmp->최종) 이고
 * `sourceUri` 등 인덱스 키를 변경하지 않으므로, 존재 확인 스냅샷 (2단계) 만 [mutex] 로
 * 보호한다. [launchThumbnailGeneration] 내부의 mutex 재확인이 정리하는 것은 그 사이 생성된
 * 썸네일 파일 하나뿐이다 — 존재 확인과 본문 write 사이에 [delete] 가 끼면 write 가 삭제된
 * `.dnote` 파일을 다시 만들고, 인덱스에 없는 그 파일은 다음 로드의 [reconcileWithFileSystem]
 * 이 orphan 으로 흡수해 삭제한 항목이 목록에 되돌아온다. 이 창은 이 재확인으로 닫히지 않는다.
 * [rename] 과 겹치는 창은 아래 문단이 적는다.
 *
 * 동일 항목의 동시 저장 자체는 본 Repository 가 아니라 **호출자**가 막는다 — 자동 저장
 * 경로의 호출자([com.starpiece.docunote.application.autosave.AutoSaveController] 의 내부
 * mutex)가 그 경로 안의 직렬화(debounce 루프 / `ON_PAUSE` flush / `onDispose` flush 3
 * 진입점)를 보장한다. Library 측 [createDocument] / [rename] 은 본 Repository 자체의 [mutex] 안에서
 * 수행되므로 자기 자신은 안전하지만, **두 계열(자동 저장 경로 ↔ Library create/rename) 사이의
 * 직렬화는 보장되지 않는다** — 동일 항목에 대한 자동 저장 write 진행 중 Library 화면에서의
 * rename write-back 이 겹치는 극소 창은 관찰 항목으로 남아 있다 — 동시 편집자가 없다는
 * 단일 사용자 가정 위에서 허용된 잔여 창이다.
 *
 * @return 본문 write 수행 여부를 나타내는 [SaveDocumentOutcome]
 *
 * # 본문 영속화 선행 불변식
 *
 * 본문 write (await) 가 [launchThumbnailGeneration] (fire-and-forget) 보다 선행 완료된다.
 * 따라서 썸네일 생성 성공/실패와 무관하게 본문은 디스크에 영속화된다. `onDispose` flush
 * (`runBlocking`) 는 본문 write 까지 동기 보장하며, 썸네일/인덱스 갱신은 dispose 후
 * best-effort 이고 인덱스 stale 는 다음 [observeAll] emit / 재시작 자가 복구가 흡수한다.
 */
 override suspend fun saveDocument(itemId: String, document: Document): SaveDocumentOutcome {
 // (1) init 완료 보장 (mutex 외부 진입 - ensureLoaded 패턴)
 ensureLoaded()

 // (2) 존재 확인 + 스냅샷 (mutex 직렬화). 저장 도중 delete 된 항목은 본문 write 를
 // 생략하고 TARGET_ABSENT 를 반환한다 (race 방지 — 호출자가 이 반환값으로 구분한다).
 val item = withRepositoryLock("saveDocument") { _items.value.firstOrNull { it.id == itemId } }
 if (item == null) {
 Log.d(TAG, "saveDocument: itemId=$itemId already removed, skip")
 return SaveDocumentOutcome.TARGET_ABSENT
 }

 // (3) 본문 write - atomic / SHA-256 / 검증은 LocalDocumentRepository.saveDocument 내부에
 // 봉인되어 있으므로 재구현하지 않고 위임. suspend (내부 withContext(Dispatchers.IO)) 로
 // 동기 await 되어 본문 영속화가 (4) 보다 선행 완료됨을 보장.
 documentRepository.saveDocument(document, item.sourceUri)

 // (4) 썸네일 재생성 + 인덱스 (thumbnailUri / thumbnailUpdatedAt / fileSize) 갱신.
 // modifiedAt 은 보존한다.
 // 본문 write(await) 완료 후에만 호출 - 본문 영속화 선행 불변식.
 launchThumbnailGeneration(itemId, document)
 return SaveDocumentOutcome.SAVED
 }

 /**
 * [com.starpiece.docunote.presentation.compose.screens.library.LibraryItemCard] 등 표시
 * 계층이 소비하는 단일-flight 썸네일 보장 API — 표시 계층이 요청할 때의 생성도
 * 생성·저장·Import 뒤의 비동기 생성과 같은 [launchThumbnailGeneration] per-id registry 를
 * 거치게 해, 썸네일 파일의 writer 를 그 registry 하나로 모으는 축이다.
 *
 * # 동작
 *
 * 1. [thumbnailJobs] 에 [itemId] 진행 중 Job 이 있으면 합류한다 (완료까지 대기) — 이미
 *    진행 중인 생성이 있으면 그 결과를 그대로 쓴다.
 * 2. [thumbnailFileFor] 파일이 이미 존재하면 그 절대 경로를 즉시 반환한다 (fast path —
 *    렌더 0회). 최종 파일은 [performThumbnailGeneration] 의 원자 교체로만
 *    생기고 구세대 파일은 [purgeStaleThumbnailsIfNeeded] 가 이미 소거했으므로, 이 시점의
 *    `exists()` 는 '완결된 현세대 WEBP' 와 동치다.
 * 3. 부재 시 [documentRepository] 로 문서를 로드하고, 로드(suspend 지점) 사이에 다른
 *    진입자가 끝냈을 수 있으므로 1·2 를 한 번 더 반복한 뒤, 여전히 부재면
 *    [launchThumbnailGeneration] 을 거쳐 생성을 완주하고(registry 경유이므로 이 경로도
 *    per-id 직렬화 안이다) 파일을 재확인한다.
 *
 * 동시 진입 2건이 모두 '부재' 로 판정하는 좁은 경합창은 registry chain 이 흡수한다 — 렌더가
 * 순차 2회가 될 수는 있으나 tmp 경로·최종 교체는 여전히 per-id 직렬화 안이다.
 *
 * 문서 로드 실패 또는 렌더 실패 시 `null` 을 반환한다. 취소([CancellationException])는
 * 삼키지 않고 그대로 전파한다.
 *
 * # 데드락 방지 규칙
 *
 * 본 함수는 저장소 잠금([withRepositoryLock])을 잡지 않은 최상위에서만 [thumbnailJobs] 의 Job 을 join 한다 —
 * [launchThumbnailGeneration] 이 반환하는 Job 은 내부에서 저장소 잠금을 잡으므로, mutex
 * 내부에서 join 하면 자기 자신을 기다리는 데드락이 될 수 있다.
 */
 override suspend fun ensureThumbnail(itemId: String): String? {
 ensureLoaded()

 // 1. 진행 중 Job 이 있으면 합류 — 완료 후에는 fast path 가 파일을 찾을 수 있다.
 thumbnailJobs[itemId]?.join()

 val finalFile = thumbnailFileFor(itemId)

 // 2. fast path — 유효 파일이 이미 있으면 렌더 0회.
 if (withContext(thumbnailDispatcher) { finalFile.exists() }) {
 return finalFile.absolutePath
 }

 // 3. 부재 — 문서 로드 후 registry 경유 생성 (per-id 직렬화 안).
 val item = _items.value.firstOrNull { it.id == itemId } ?: return null
 val document = try {
 documentRepository.loadDocument(item.sourceUri)
 } catch (e: CancellationException) {
 // 취소는 협조적으로 전파한다 — 카드가 화면 밖으로 나가 produceState 코루틴이 취소된
 // 경우 이를 삼키면 호출자가 '생성 실패' 로 오인하고 취소 전파가 끊긴다.
 throw e
 } catch (e: Exception) {
 Log.w(TAG, "ensureThumbnail: failed to load document for id=$itemId", e)
 return null
 }

 // 4. 문서 로드는 suspend 지점이다 — 그 사이 다른 진입자가 생성을 등록·완주했을 수 있으므로
 // launch 직전에 한 번 더 합류하고 파일을 재확인한다 (동시 진입 시 중복 렌더 축소).
 thumbnailJobs[itemId]?.join()
 if (withContext(thumbnailDispatcher) { finalFile.exists() }) {
 return finalFile.absolutePath
 }

 launchThumbnailGeneration(itemId, document).join()

 return if (withContext(thumbnailDispatcher) { finalFile.exists() }) finalFile.absolutePath else null
 }

 // ------------------------------------------------------------
 // 내부 헬퍼
 // ------------------------------------------------------------

 /**
 * 썸네일 백그라운드 생성 작업을 [applicationScope] 에 launch 하고, [itemId] 기준
 * per-id 직렬화([thumbnailJobs] registry)에 chain 한다.
 *
 * 즉시 반환하지 않고 [Job] 을 반환한다 — [awaitThumbnailIdle] / [ensureThumbnail] 가 이
 * Job 에 합류할 수 있다. 반환된 Job 자체는 fire-and-forget 호출자
 * ([createDocument] / [saveDocument] / [importFromStream]) 입장에서는 launch-only 로
 * 취급된다 (join 하지 않음).
 *
 * # per-id 순차 완주 (latest-wins 아님)
 *
 * 동일 [itemId] 에 대해 연달아 호출되면, 새 Job 은 이전 Job 의 완료([prev.join])를
 * 기다린 뒤에야 자신의 생성을 시작한다 — blocking 렌더·파일 I/O 는 협조적 취소가 걸리지
 * 않아 이전 Job 을 취소하면 반쯤 죽은 writer 를 남길 수 있으므로, 순차 완주가 더 단순하고
 * 안전하다 (마지막 실행이 최신 [document] 스냅샷을 그린다).
 *
 * # `CoroutineStart.LAZY` + 완료 핸들러 등록 순서 — `ConcurrentHashMap` 재진입 회피
 *
 * `thumbnailJobs.compute` 의 mapping function **안**에서는 새 [Job] 을 생성해 교체하는
 * 것만 한다 (LAZY 라 아직 시작되지 않는다 — 자기 맵 수정 0). `invokeOnCompletion` 등록과
 * `job.start()` 는 반드시 `compute` **밖**에서 순서대로 수행한다. 이미 취소된 [applicationScope]
 * 위에서는 `launch` 가 (LAZY 여부와 무관하게) 즉시 취소 완료된 [Job] 을 반환할 수 있는데,
 * 그 상태에서 `invokeOnCompletion` 을 `compute` 안에서 등록하면 핸들러가 그 자리에서
 * 동기 실행되어 `compute` 진행 중 같은 key 를 `remove` 하게 되고, `ConcurrentHashMap` 은
 * 이를 recursive update 로 간주해 `IllegalStateException` 을 던진다. 등록을 `compute` 밖으로
 * 옮기면 핸들러가 동기 실행되더라도 더 이상 `compute` 호출 스택 안이 아니므로 안전하다.
 *
 * # 데드락 방지 규칙
 *
 * [thumbnailJobs] 에 등록된 [Job] 을 join 하는 코드(본 함수를 포함해 [awaitThumbnailIdle]
 * 등)는 반드시 저장소 잠금([withRepositoryLock]) **밖**에서만 호출해야 한다. 본 함수 자체는 launch 만 하고
 * join 하지 않으므로 [createDocument] 처럼 mutex 내부에서 호출되어도 안전하다.
 *
 * # Race 처리
 *
 * 생성 도중 항목이 [delete] 된 경우: 저장소 잠금 진입 후 항목 부재 확인 → 생성된
 * 최종 썸네일 파일 즉시 정리 (orphan 방지, [performThumbnailGeneration] 내부).
 *
 * # 호출 위치
 *
 * - [createDocument] 끝 (mutex 내부에서 호출되어도 launch 자체는 비동기)
 * - [saveDocument] (mutex 외부, 본문 write 후)
 *
 * @param itemId 대상 항목 ID
 * @param document 썸네일 소스 [Document]
 * @return 생성 작업을 감싼 [Job] (등록·chain 완료, 이미 기동됨)
 */
 private fun launchThumbnailGeneration(itemId: String, document: Document): Job {
 lateinit var job: Job
 // compute 안에서는 LAZY Job 생성·교체만 한다 (자기 맵 수정 0).
 thumbnailJobs.compute(itemId) { _, prev ->
 applicationScope.launch(thumbnailDispatcher, start = CoroutineStart.LAZY) {
 prev?.join()
 performThumbnailGeneration(itemId, document)
 }.also { job = it }
 }
 job.invokeOnCompletion { thumbnailJobs.remove(itemId, job) } // 해제 등록 — compute 밖
 job.start() // 결선 완료 후 기동
 return job
 }

 /**
 * 등록된 전체 썸네일 생성 [Job] 의 완료를 기다린다 (테스트·검증용 관측 API).
 *
 * 도메인 인터페이스에 올리지 않는다 — 생산 소비자가 없고(테스트만 구체 타입
 * [LocalLibraryRepository] 를 직접 보유), 생산 소비자가 있어 도메인에 올라간
 * [ensureThumbnail] 과 대비된다.
 *
 * # 데드락 방지 규칙
 *
 * 저장소 잠금([withRepositoryLock]) **밖**에서만 호출해야 한다 — [launchThumbnailGeneration] 이 chain
 * 하는 Job 은 내부에서 저장소 잠금을 잡으므로, 본 함수를 mutex 내부에서 호출하면
 * 자기 자신을 기다리는 데드락이 될 수 있다.
 *
 * 스냅샷 시점의 등록 Job 목록만 join 한다 — join 도중 새로 등록되는 Job 은 대상이 아니다
 * (호출자가 필요 시 재호출).
 */
 suspend fun awaitThumbnailIdle() {
 thumbnailJobs.values.toList().forEach { it.join() }
 }

 /**
 * 썸네일 1건을 실제로 생성한다 — [launchThumbnailGeneration] 이 chain 하는 본문.
 *
 * # 원자 교체 (webp tmp→rename)
 *
 * per-id 직렬화 덕에 id 당 tmp 파일 1개로 충분하다. [ThumbnailGenerator] (Presentation)
 * 에는 tmp 파일을 넘겨 렌더+인코딩만 위임하고 ([ThumbnailGenerator] 계약 무변경), 성공 시
 * 본 함수(Data)가 [moveReplacingAtomically] 로 최종 경로를 원자 교체한다 — 렌더러가 파일
 * 수명·교체 정책을 갖지 않는 것이 SRP 정합이고, 교체 절차 자체는 [LocalFileManager] 의
 * `writeAtomic` 과 같은 단일 정의를 공유한다(DRY). tmp 와 최종 파일이 동일 디렉터리라
 * 항상 동일 파일시스템 내 rename 이다. 교체가 실패하면 예외를 흡수하고 썸네일을 갱신하지
 * 않는다 — 본 코루틴은 [applicationScope] 에서 실행되므로 예외가 탈출하면 앱 크래시가 된다.
 *
 * # 재생성 staleness 무효화
 *
 * (1) [thumbnailCache] 메모리 LRU 를 [itemId] 기준으로 무효화한다 — 재생성된 최신
 * 비트맵을 다음 조회가 강제로 디코드하게 한다. (2) [LibraryItem.thumbnailUpdatedAt] 을
 * 생성 완료 시각으로 갱신한다 — 카드 표시 계층이 (경로가 같아도) 이 필드 변화만으로
 * 재조회를 트리거할 수 있다.
 *
 * # modifiedAt 보존
 *
 * [LibraryItem.modifiedAt] 은 건드리지 않는다 — 썸네일 갱신은 문서 편집이 아니므로
 * 그리드 정렬 키(`modifiedAt` 내림차순)를 밀어올리지 않는다.
 */
 private suspend fun performThumbnailGeneration(itemId: String, document: Document) {
 val relativePath = "$THUMBNAIL_RELATIVE_DIR/$itemId$THUMBNAIL_EXTENSION"
 val finalFile = thumbnailFileFor(itemId)
 val tmpFile = thumbnailTmpFileFor(itemId)

 val ok = thumbnailGenerator.generate(document, tmpFile)
 if (!ok) {
 // 실패 시 thumbnailUri null 유지 (lazy fallback)
 if (tmpFile.exists() && !tmpFile.delete()) {
 Log.w(TAG, "Failed to delete leftover thumbnail tmp file: ${tmpFile.absolutePath}")
 }
 Log.w(TAG, "Thumbnail generation returned false for itemId=$itemId")
 return
 }

 try {
 moveReplacingAtomically(tmpFile, finalFile)
 } catch (e: IOException) {
 // 교체 실패는 흡수한다 — 본 코루틴은 applicationScope(CoroutineExceptionHandler 미보유)
 // 에서 실행되므로 예외가 탈출하면 앱 크래시가 된다. 썸네일 미갱신 = 기존 lazy fallback 계약.
 Log.e(TAG, "Failed to replace thumbnail file for itemId=$itemId", e)
 if (tmpFile.exists() && !tmpFile.delete()) {
 Log.w(TAG, "Failed to delete leftover thumbnail tmp file: ${tmpFile.absolutePath}")
 }
 return
 }

 // 재생성 staleness 무효화 (1) — 메모리 LRU 무효화 (delete 경로와 이 재생성 경로가 모두 호출)
 thumbnailCache.remove(itemId)

 // 인덱스 갱신 (mutex 직렬화)
 withRepositoryLock("thumbnail") {
 val current = _items.value.firstOrNull { it.id == itemId }
 if (current == null) {
 // 생성 도중 delete 됨 → orphan 파일 정리
 Log.i(TAG, "Item $itemId removed during thumbnail generation; cleaning up orphan file")
 if (finalFile.exists() && !finalFile.delete()) {
 Log.w(TAG, "Failed to delete orphan thumbnail file: ${finalFile.absolutePath}")
 }
 return@withRepositoryLock
 }
 // 썸네일 갱신 시점에도 fileSize 재측정 (.dnote 파일이 외부에서
 // 수정된 경우 — 예: 저장 후 saveDocument 경로 — 동기화).
 // modifiedAt 은 보존한다 — 썸네일 갱신은 문서 편집이 아니다.
 val updated = current.copy(
 thumbnailUri = relativePath,
 thumbnailUpdatedAt = System.currentTimeMillis(), // 재생성 staleness 무효화 (2)
 fileSize = File(current.sourceUri).safeLength(),
 )
 _items.update { list -> list.map { if (it.id == itemId) updated else it } }
 try {
 indexStore.save(currentIndexFile())
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 Log.e(TAG, "Failed to persist library index after thumbnail generation", e)
 }
 Log.d(TAG, "Thumbnail registered: itemId=$itemId path=$relativePath")
 }
 }

 /**
 * 썸네일 디스크 캐시 디렉터리 ([File]) — `cacheDir/library/thumbnails`.
 *
 * [thumbnailFileFor] / [thumbnailTmpFileFor] / [purgeStaleThumbnailsIfNeeded] 가 공유하는
 * 단일 경로 SSoT.
 */
 private fun thumbnailDir(): File = File(cacheDir, "$THUMBNAIL_CACHE_ROOT/$THUMBNAIL_RELATIVE_DIR")

 /**
 * 주어진 [itemId] 에 해당하는 디스크 썸네일 파일 ([File]) 을 반환한다
 *
 * 경로: `cacheDir/library/thumbnails/{itemId}.webp`
 */
 private fun thumbnailFileFor(itemId: String): File =
 File(thumbnailDir(), "$itemId$THUMBNAIL_EXTENSION")

 /**
 * [itemId] 의 원자 교체 전 스테이징 tmp 파일 ([File]).
 *
 * 경로: `cacheDir/library/thumbnails/{itemId}.webp.tmp` — [thumbnailFileFor] 와 동일
 * 디렉터리이므로 [performThumbnailGeneration] 의 원자 교체가 항상 동일 파일시스템
 * 내 rename 이 된다. per-id 직렬화([launchThumbnailGeneration] chain) 덕에 동일 id 의
 * 두 생성이 동시에 같은 tmp 경로를 건드리지 않는다.
 */
 private fun thumbnailTmpFileFor(itemId: String): File =
 File(thumbnailDir(), "$itemId$THUMBNAIL_EXTENSION$THUMBNAIL_TMP_SUFFIX")

 /**
 * 썸네일 렌더 규약이 바뀐 뒤 남아있는 구세대 비트맵을 1회 소거한다.
 *
 * # 판정
 *
 * [thumbnailDir] 하위 마커 파일([THUMBNAIL_RENDER_CONTRACT_MARKER])의 내용이 현재
 * [THUMBNAIL_RENDER_CONTRACT_VERSION] 과 일치하면 아무 것도 하지 않는다. 마커가 없거나
 * (구세대 또는 최초 실행) 값이 다르면(향후 규약 변경) 디렉터리 전체를 지우고 메모리
 * LRU 도 함께 비운 뒤 새 마커를 기록한다.
 *
 * # 멱등성 · 실패 흡수
 *
 * 마커 기록까지 실패 없이 끝나야 다음 호출이 no-op 이 된다 — 기록이 실패하면(디스크
 * 오류 등) 다음 기동에서 동일 판정으로 재시도되며, `deleteRecursively` + `mkdirs` 는
 * 몇 번을 반복해도 최종 상태가 같은 순수 정리 동작이라 재시도 자체가 안전하다. 이 재시도
 * 계약이 성립하려면 실패가 호출자로 전파되면 안 된다 — 전파되면 [performLoadAndReconcile]
 * 전체가 중단되어 라이브러리 로드 자체가 불능이 되므로, 본 함수는 모든 예외를 로그 후
 * 흡수한다 ([LibraryIndexStore.load] 의 방어 규약과 동형).
 *
 * # 스레드
 *
 * 디렉터리 재귀 삭제 · 마커 I/O 는 [Dispatchers.IO] 에서 수행한다 — 본 함수는 저장소 잠금
 * 안에서 불리고 그 잠금 구간은 [lockDispatcher] 위에서 도는데, 그 디스패처가 주입값(테스트
 * 디스패처 등)이어도 블로킹 디렉터리 I/O 는 IO 에서 하기 위해서다.
 *
 * # 호출 지점
 *
 * 반드시 [performLoadAndReconcile] 의 **첫 문장**으로 호출한다 — `initJob` 선행이든
 * mutation([ensureLoadedInternal] 경유) 선행이든, 두 진입 경로의 유일한 합류점이
 * [performLoadAndReconcile] 이기 때문에 이 위치만이 다음 두 가지를 어떤 진입 순서에서도
 * 보장한다: (1) purge 가 `_items` 의 첫 emit 보다 먼저 끝난다 — 그렇지 않으면 이미
 * 화면에 뜬 카드가 [com.starpiece.docunote.domain.library.model.LibraryItem.thumbnailUpdatedAt]
 * 불변으로 인해 재조회를 트리거하지 못한다. (2) purge 가 모든
 * [launchThumbnailGeneration] launch 보다 먼저 끝난다 — 모든 mutation 이 본문 선두에서
 * `ensureLoadedInternal`/`ensureLoaded` 를 거친 뒤에야 생성을 launch 하므로, purge 와
 * 진행 중 생성 사이의 경합이 구조적으로 소멸한다.
 */
 private suspend fun purgeStaleThumbnailsIfNeeded() = withContext(Dispatchers.IO) {
 try {
 val dir = thumbnailDir()
 val marker = File(dir, THUMBNAIL_RENDER_CONTRACT_MARKER)
 if (marker.isFile &&
 marker.readText().trim() == THUMBNAIL_RENDER_CONTRACT_VERSION.toString()
 ) {
 return@withContext
 }
 dir.deleteRecursively()
 thumbnailCache.clear()
 dir.mkdirs()
 marker.writeText(THUMBNAIL_RENDER_CONTRACT_VERSION.toString())
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 // 흡수 — 마커 미기록 상태로 남아 다음 기동에서 동일 판정으로 재시도된다.
 Log.w(TAG, "Failed to purge stale thumbnails; will retry on next load", e)
 }
 }

 /**
 * [initJob] 완료를 보장합니다 (mutex 외부 진입 메서드용).
 *
 * [observeAll] 은 StateFlow 자연 emit 으로 race 없이 복원되지만, [get] 은 즉시 정확한 값을
 * 반환해야 하므로 본 함수를 호출합니다.
 */
 private suspend fun ensureLoaded() {
 if (!initialized && initJob.isActive) initJob.join()
 }

 /**
 * 저장소 잠금([withRepositoryLock]) 블록 내에서 호출하는 내부 ensureLoaded.
 *
 * mutation 진입 시 [initialized] 를 확인하여 미완료 시 직접 로드합니다.
 * 본 호출 후 [initialized] = true 가 되어 후속 mutation 은 즉시 통과.
 *
 * # Race 처리
 *
 * - 시나리오 A: init 가 먼저 lock 획득 → 본 메서드 호출 시 [initialized] = true → skip
 * - 시나리오 B: mutation 이 먼저 lock 획득 → 본 메서드가 직접 로드 → init 는 lock 획득 시 skip
 *
 * # 호출 위치
 *
 * 반드시 저장소 잠금([withRepositoryLock]) 블록 내에서만 호출해야 합니다 — 호출자 책임.
 */
 private suspend fun ensureLoadedInternal() {
 if (!initialized) {
 performLoadAndReconcile()
 initialized = true
 }
 }

 /**
 * 썸네일 purge + 인덱스 로드 + 자가 복구 + reconcile + 변경 시 저장.
 *
 * 저장소 잠금([withRepositoryLock]) 내부에서만 호출해야 합니다 (호출자 책임).
 * idempotent — 여러 번 호출되어도 동일 상태 수렴.
 *
 * # 첫 문장 — [purgeStaleThumbnailsIfNeeded]
 *
 * `indexStore.load()` 및 `_items.value` 갱신보다 앞서 호출한다 — [initJob] 과
 * [ensureLoadedInternal] 양쪽의 유일한 로드 경로가 본 함수이므로, 이 위치가
 * "purge → 첫 emit → 생성 launch" 순서를 진입 경로와 무관하게 보장하는 단일 지점이다
 * (근거는 [purgeStaleThumbnailsIfNeeded] KDoc 참조).
 *
 * # 말미 — [RecoverySnapshotStore.purgeOrphans] · [ViewportAnchorStore.purgeOrphans] ·
 * [PageFlowAxisStore.purgeOrphans] sweep
 *
 * 생존 항목 id 집합 밖의 복구 스냅샷 · 뷰포트 앵커 · 페이지 배열 축 사이드카를 로드 경로마다 각각 독립
 * try 로 일괄 회수한다 — 항목별 훅([delete], Missing reconcile)이 놓친 잔존물(예: 소거
 * 호출이 흡수된 I/O 실패)을 다음 로드가 회수하는 sweep 이다. 세 저장소는 서로 무관하게
 * 실패를 흡수한다 — 한쪽의 sweep 실패가 다른 쪽의 회수를 막지 않는다. 실패는 흡수하고
 * 다음 로드에서 재시도된다(썸네일 렌더 규약 purge 와 동일 규율).
 *
 * 생존 항목이 0개면 세 sweep 을 모두 건너뛴다 — sweep 은 인덱스를 유일 진실로 삼으므로,
 * 인덱스 로드/재구성이 일시적 IO 이상으로 빈 결과를 준 상황에서 그대로 실행하면 실제로는
 * 살아 있는 항목의 복구 스냅샷(최후 방어선)·뷰포트 앵커·페이지 배열 축까지 전량 orphan 으로 오판해
 * 지운다. 최악의 대가는 진짜 orphan 사이드카가 다음 로드까지 한 회차 더 생존하는
 * 것뿐이다.
 *
 * # 수용 잔여 — 진짜로 빈 라이브러리
 *
 * 위 가드의 반대편 잔여로, 라이브러리가 실제로 항목 0개인 상태(전 항목 삭제 등)가
 * 지속되면 세 sweep 은 그 상태가 유지되는 한 다시 돌지 않는다 — orphan 사이드카가 남아
 * 있어도 회수되지 않고 무기한 잔존한다. 항목별 훅([delete], Missing reconcile)이 놓친
 * orphan 만 이 경로의 대상이므로 실사용 상 발생 빈도는 낮고, 이후 항목이 하나라도
 * 생기면 다음 로드에서 sweep 이 재개돼 그 시점 orphan 은 회수된다. 오판정으로 생존
 * 항목의 최후 방어선·마지막 뷰포트 위치·문서별 방향을 지우는 사고를 막는 쪽을 이 잔여보다 우선했다.
 */
 private suspend fun performLoadAndReconcile() {
 purgeStaleThumbnailsIfNeeded()
 val loaded = indexStore.load() ?: indexStore.rebuildFromScan()
 val reconciled = reconcileWithFileSystem(loaded)
 _items.value = reconciled.items
 if (reconciled != loaded) {
 try {
 indexStore.save(reconciled)
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 Log.e(TAG, "Failed to persist reconciled index", e)
 }
 }
 if (reconciled.items.isEmpty()) {
 return
 }
 val liveIds = reconciled.items.map { it.id }.toSet()
 try {
 recoverySnapshotStore.purgeOrphans(liveIds)
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 Log.w(TAG, "Recovery snapshot orphan sweep failed; will retry on next load", e)
 }
 try {
 viewportAnchorStore.purgeOrphans(liveIds)
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 Log.w(TAG, "Viewport anchor orphan sweep failed; will retry on next load", e)
 }
 try {
 pageFlowAxisStore.purgeOrphans(liveIds)
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 Log.w(TAG, "Page flow axis orphan sweep failed; will retry on next load", e)
 }
 }

 /**
 * [itemId] 의 저장 실패 마커([SaveFailureStore]) · 복구 스냅샷([RecoverySnapshotStore]) ·
 * 마지막 뷰포트 앵커([ViewportAnchorStore]) · 문서별 페이지 배열 축([PageFlowAxisStore])을 함께 소거한다 —
 * [delete] 훅과 [reconcileWithFileSystem] 의 Missing 제거 항목 훅이 공유하는 헬퍼다. 각 저장소의 실패는
 * 개별 흡수한다(editor Spec §12.1 I-3) — 한 저장소의 실패가 다른 저장소의 소거나 호출자의
 * 판정을 막지 않는다.
 *
 * 함수 전체를 [kotlinx.coroutines.NonCancellable] 로 감싸 취소 요청에도 면역이다 — 두 호출자
 * (삭제 흐름, 로드 경로의 reconcile)는 모두 사용자 화면 이탈과 겹칠 수 있는 코루틴이라,
 * 정리 도중 취소되면 네 저장소 중 일부만 소거된 채 orphan 으로 남는다 — 이 감쌈이 그것을 막는다.
 * [com.starpiece.docunote.application.autosave.AutoSaveController] 의 성공 소거 사슬과
 * 동형의 처분이다 — 형태 유사(NonCancellable 로 감싼 연쇄 clear)만 공유할 뿐 계층·로거·
 * 흡수 폭(Throwable/Exception)이 달라 공통 헬퍼로 승격하지 않는다.
 */
 private suspend fun clearItemSidecars(itemId: String): Unit = withContext(NonCancellable) {
 try {
 saveFailureStore.clear(itemId)
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 Log.w(TAG, "Save-failure marker cleanup failed for id=$itemId", e)
 }
 try {
 recoverySnapshotStore.clear(itemId)
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 Log.w(TAG, "Recovery snapshot cleanup failed for id=$itemId", e)
 }
 try {
 viewportAnchorStore.clear(itemId)
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 Log.w(TAG, "Viewport anchor cleanup failed for id=$itemId", e)
 }
 try {
 pageFlowAxisStore.clear(itemId)
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 Log.w(TAG, "Page flow axis cleanup failed for id=$itemId", e)
 }
 }

 /**
 * 양방향 자가 복구.
 *
 * - **Missing**: 인덱스 항목의 sourceUri 파일이 디스크에 없으면 제거 + 저장 실패
 * 마커·복구 스냅샷·마지막 뷰포트 앵커·문서별 페이지 배열 축도 함께 정리 ([clearItemSidecars]) — 문서가
 * 사라진 이상 그 잔존물도 orphan 이다
 * - **Orphan**: 디스크에 .dnote 가 있으나 인덱스에 없으면 manifest 부분 파싱으로 흡수
 */
 private suspend fun reconcileWithFileSystem(loaded: LibraryIndexFile): LibraryIndexFile {
 val baseDir = File(fileManager.getDefaultDirectory())
 val diskFiles: List<File> = baseDir.takeIf { it.exists() && it.isDirectory }
 ?.listFiles()
 ?.filter { it.isFile && it.name.endsWith(DnoteFormat.EXTENSION_WITH_DOT) }
 ?: emptyList()
 val diskFileNames: Set<String> = diskFiles.map { it.name }.toSet()

 // (1) Missing 제거
 val survived: List<LibraryItem> = loaded.items.filter { item ->
 val fileName = File(item.sourceUri).name
 val exists = fileName in diskFileNames
 if (!exists) {
 Log.w(TAG, "Missing file removed from index: ${item.sourceUri}")
 }
 exists
 }
 val survivedIds: Set<String> = survived.map { it.id }.toSet()
 loaded.items.asSequence()
 .map { it.id }
 .filterNot { it in survivedIds }
 .forEach { clearItemSidecars(it) }

 // (2) Orphan 흡수
 val indexedFileNames: Set<String> = survived.map { File(it.sourceUri).name }.toSet()
 val orphans: List<LibraryItem> = diskFiles
 .filter { it.name !in indexedFileNames }
 .mapNotNull { file ->
 indexStore.parseManifestFromDnote(file).also { item ->
 if (item != null) {
 Log.i(TAG, "Orphan file absorbed into index: ${file.name}")
 } else {
 Log.w(TAG, "Orphan file ignored (parse failure): ${file.name}")
 }
 }
 }

 if (loaded.items.size == survived.size && orphans.isEmpty()) {
 // 변경 없음 — 동일 인스턴스 반환 (`loaded != reconciled` 비교 회피)
 return loaded
 }
 return LibraryIndexFile(
 schemaVersion = LibraryIndexFile.CURRENT_SCHEMA_VERSION,
 items = survived + orphans,
 modifiedAt = nowIsoUtc()
 )
 }

 /** 현재 _items 를 [LibraryIndexFile] 로 스냅샷. */
 private fun currentIndexFile(): LibraryIndexFile = LibraryIndexFile(
 schemaVersion = LibraryIndexFile.CURRENT_SCHEMA_VERSION,
 items = _items.value,
 modifiedAt = nowIsoUtc()
 )

 /**
 * 파일 크기를 안전하게 측정합니다
 *
 * `File.length()` 는 파일이 존재하지 않을 시 `0L` 을 반환하지만, 본 헬퍼는 의미를 명시화합니다.
 * - 정상 측정: 실제 바이트 수
 * - 측정 실패 (파일 부재 / I/O 예외): `null` ([LibraryItem.fileSize] 의 "미측정" semantics 유지)
 *
 * # 사용처
 *
 * createDocument / rename / importFromStream / launchThumbnailGeneration 의 인덱스 갱신 직전.
 */
 private fun File.safeLength(): Long? = try {
 if (exists() && isFile) length() else null
 } catch (e: SecurityException) {
 Log.w(TAG, "SecurityException reading file size: $absolutePath", e)
 null
 }

 private fun nowIsoUtc(): String =
 DateTimeFormatter.ISO_INSTANT.format(Instant.now())

 // ============================================================
 // Import / Export — InputStream / OutputStream 추상화
 // SAF Uri ↔ 스트림 변환(ContentResolver)은 호출자 (Presentation Layer SAF launcher) 가 맡는다
 // ============================================================

 /**
 * 외부 [InputStream] 의 .dnote 데이터를 라이브러리에 Import 합니다.
 *
 * # 단계
 *
 * 1. [input] → tmp 파일 byte stream 복사 (cacheDir/dnote-import)
 * 2. magic bytes 게이트 — tmp 파일을 재개방해 [FormatDetector.detectByMagic] 으로 검증
 * (tmp 파일명이 항상 `.dnote` 라 확장자 fast-path 를 우회하는 magic-only 직호출)
 * 3. manifest 게이트 — `indexStore.parseManifestFromDnote(tmpFile)` 로 manifest 부분
 * 파싱 + 무결성 검증
 * 4. 본문 선검증 — `documentRepository.loadDocument(tmpFile.absolutePath)` 로 tmp 경로를
 * 역직렬화해 baseDir 복사 이전에 손상 여부를 확정 (반환 Document 는 8 단계 썸네일
 * 생성에 재사용 — loadDocument 재호출 없음)
 * 5. 새 UUID 발급 (기존 manifest id 무시)
 * 6. tmp → `baseDir/{newId}.dnote` 로 atomic 복사 (`fileManager.writeAtomic`)
 * 7. fileSize 측정 + LibraryItem 발급 + 인덱스 영속화
 * 8. 백그라운드 썸네일 생성 트리거 (4 단계에서 확보한 Document 재사용, 실패는 import
 * 성공에 영향 없음)
 * 9. tmp 파일 삭제 (finally — 거부 경로 포함)
 *
 * 2~4 단계(거부 게이트)는 모두 6 단계(`writeAtomic`) 이전에 위치합니다 — 거부 시
 * `filesDir/library` 에 파일이 생성되지 않습니다.
 *
 * # displayName 우선순위
 *
 * - [displayName] non-null → 그 값 사용 (호출자가 SAF 메타데이터에서 추출)
 * - null → manifest.displayName 폴백 (.dnote 자체 메타데이터)
 *
 * # 자원 관리
 *
 * 호출자가 [input] 의 close 책임을 가집니다 (use 블록 권장). 본 메서드는 stream 을
 * 끝까지 read 하지만 직접 close 하지는 않습니다.
 *
 * # 예외 정책
 *
 * - .dnote 형식이 아님 (magic bytes 불일치) →
 * [com.starpiece.docunote.domain.exception.InvalidDnoteFormatException]
 * - manifest.json 누락 / 파싱 실패 → [CorruptedContainerException]
 * - 본문(document.json) 역직렬화·검증·버전 비호환 실패 →
 * [com.starpiece.docunote.domain.exception.DocumentException] 하위 타입
 * - I/O 실패 → 스테이징 복사 · 형식 검사 단계는 java.io.IOException, 라이브러리 원자 복사 단계는
 * 도메인 IOException (공간 부족으로 판별되면 InsufficientStorageException — 원자 쓰기의 분류)
 */
 override suspend fun importFromStream(
 input: InputStream,
 displayName: String?,
 ): LibraryItem = withRepositoryLock("import") {
 ensureLoadedInternal()

 val tmpFile = withContext(Dispatchers.IO) {
 File.createTempFile("import-", ".dnote", importTmpDir())
 }

 try {
 // 1. InputStream → tmp 파일 byte stream 복사
 // 호출자가 연 InputStream 을 받는다 — 본 Repository 는 ContentResolver 를 쓰지 않는다
 withContext(Dispatchers.IO) {
 FileOutputStream(tmpFile).use { dst ->
 input.copyTo(dst)
 dst.flush()
 }
 }

 // 2. magic bytes 게이트 — tmp 파일 재개방(별도 스트림)으로 확장자 fast-path 우회.
 // detectByMagic 은 검증 실패 시 InvalidDnoteFormatException 을 throw 하므로
 // 반환값은 사용하지 않고 "호출하고 던지게 두는" 형태의 순수 게이트다.
 withContext(Dispatchers.IO) {
 FileInputStream(tmpFile).use { magicIn -> FormatDetector.detectByMagic(magicIn) }
 }

 // 3. manifest 부분 파싱 (무결성 검증)
 val parsedItem = indexStore.parseManifestFromDnote(tmpFile)
 ?: throw CorruptedContainerException(
 "manifest.json 항목이 누락되었거나 손상되었습니다 (.dnote 컨테이너 손상)"
 )

 // 4. 본문 선검증 — baseDir 복사(6 단계) 이전에 tmp 경로를 직접 역직렬화한다.
 // 실패 시 도메인 DocumentException 하위 타입이 그대로 전파되며, 이 예외를
 // swallow 하지 않는다 — writeAtomic 이전 거부이므로 filesDir/library 무접촉이 보장된다.
 val doc = documentRepository.loadDocument(tmpFile.absolutePath)

 // 5. 새 UUID 발급 + 내부 baseDir 경로 결정
 val newId = UUID.randomUUID().toString()
 val fileName = fileManager.generateLibraryFileName(newId)
 val sourceUri = fileManager.getAbsolutePath(fileName)
 val now = System.currentTimeMillis()

 // 6 · 7. 내부 baseDir 로의 원자 복사(첫 영속 쓰기)부터 인덱스 저장까지는 취소 면역으로 완주한다
 // (ADR-0191) — 본문 파일만 남기고 목록 · 인덱스 등록을 건너뛰지 않게 한다. 앞 단계(임시 복사 ·
 // 형식 검사 · 로드 검증)는 취소 가능하며, 그 사이 요청된 취소는 여기서 관측해 아무것도 쓰지 않는다.
 currentCoroutineContext().ensureActive()
 val item = withContext(NonCancellable) {
 // 6. tmp → 내부 baseDir 로 atomic 복사 (DRY: writeAtomic 재사용)
 fileManager.writeAtomic(sourceUri) { os ->
 FileInputStream(tmpFile).use { tmpIn -> tmpIn.copyTo(os) }
 }

 // 7. fileSize 측정 + LibraryItem 발급
 // displayName 우선순위: 호출자가 전달한 값 > manifest.displayName 폴백
 val effectiveDisplayName = displayName ?: parsedItem.displayName
 val fileSize = File(sourceUri).safeLength()
 val imported = LibraryItem(
 id = newId,
 displayName = effectiveDisplayName,
 sourceUri = sourceUri,
 createdAt = now,
 modifiedAt = now,
 fileSize = fileSize,
 )

 _items.update { it + imported }
 try {
 indexStore.save(currentIndexFile())
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 Log.e(TAG, "Failed to persist library index after import", e)
 }
 imported
 }
 Log.d(TAG, "Imported LibraryItem: id=$newId, sourceUri=$sourceUri")

 // 8. 백그라운드 썸네일 생성 트리거 — 4 단계에서 확보한 Document 재사용
 // (loadDocument 총 호출 횟수는 1 회로 불변, 비용 중립)
 launchThumbnailGeneration(newId, doc)

 item
 } finally {
 // 9. tmp 파일 정리
 try {
 if (tmpFile.exists() && !tmpFile.delete()) {
 Log.w(TAG, "Failed to delete tmp import file: ${tmpFile.absolutePath}")
 }
 } catch (e: SecurityException) {
 Log.w(TAG, "SecurityException deleting tmp import file", e)
 }
 }
 }

 /**
 * 라이브러리 항목을 외부 [OutputStream] 으로 Export 합니다.
 *
 * # 단계
 *
 * 1. itemId 로 인덱스 조회 (mutex 진입은 read-only 단계만)
 * 2. 내부 .dnote → [output] 으로 byte stream 복사 (zero-cost)
 * 3. 성공 시 `true`, 실패 시 `false` (실패는 예외로 전파하지 않고 Logcat 으로 디버깅 — 취소는
 * `false` 가 아니라 [CancellationException] 으로 전파한다)
 *
 * # 비원자 복사
 *
 * 본 메서드는 단순 byte copy 다 — [output] 목적지에 대한 원자적 교체를 제공하지 않는다.
 * 복사 도중 실패하면 SAF 대상 파일에 부분 내용이 남을 수 있고, 본 메서드도 호출자도 그
 * 대상 파일을 정리하지 않는다.
 *
 * # 자원 관리
 *
 * 호출자가 [output] 의 close 책임을 가집니다 (use 블록 권장).
 * 본 메서드는 [OutputStream.flush] 까지 호출하고 반환합니다 — 호출자의 use 블록이
 * close 시점에 SAF flush 를 보장합니다.
 *
 * # 원본 무변경
 *
 * `_items` / 인덱스 갱신 없음 (read-only 작업).
 */
 override suspend fun exportToStream(itemId: String, output: OutputStream): Boolean {
 // 1. 항목 조회 (mutex 진입 read-only)
 val item = withRepositoryLock("exportToStream") {
 ensureLoadedInternal()
 _items.value.firstOrNull { it.id == itemId }
 }
 if (item == null) {
 Log.w(TAG, "Export failed: itemId=$itemId not found in index")
 return false
 }

 // 2. 내부 .dnote → 외부 OutputStream 으로 byte stream 복사
 // 호출자가 연 OutputStream 에 쓴다 — 본 Repository 는 ContentResolver 를 쓰지 않는다.
 // 비원자 복사 — 실패 시 대상 파일에 부분 내용이 남을 수 있다(KDoc "비원자 복사").
 return try {
 withContext(Dispatchers.IO) {
 FileInputStream(File(item.sourceUri)).use { input ->
 input.copyTo(output)
 output.flush()
 }
 }
 Log.d(TAG, "Exported item $itemId to OutputStream")
 true
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 Log.e(TAG, "Export failed: itemId=$itemId", e)
 false
 }
 }

 /**
 * Import tmp 파일 디렉토리. `cacheDir/dnote-import/`.
 *
 * dnote-tmp ([LocalFileManager.writeAtomic] 의 atomic write tmp) 와 분리하여 디버깅 명확성 확보.
 */
 private fun importTmpDir(): File {
 val dir = File(cacheDir, "dnote-import")
 if (!dir.exists()) dir.mkdirs()
 return dir
 }

 // ============================================================
 // PDF Export — OutputStream 추상화
 // ============================================================

 /**
 * 라이브러리 항목을 PDF 로 외부 [OutputStream] 에 Export 합니다.
 *
 * # 단계
 *
 * 1. itemId 로 인덱스 조회 (mutex 진입 read-only — 인덱스 mutation 없음)
 * 2. .dnote → Document deserialize ([DocumentRepository.loadDocument])
 * 3. [PdfExporter.export] 위임 (격리된 RenderingPipeline 으로 벡터 PDF 작성, [output] 직접 전달)
 * 4. 성공 시 `true`, 실패 시 `false` (실패는 예외로 전파하지 않고 취소는 [CancellationException]
 * 으로 전파한다 — [exportToStream] 패턴 1:1)
 *
 * # OutputStream 책임
 *
 * 본 메서드는 호출자가 이미 ContentResolver.openOutputStream 으로 획득한 [output] 을
 * 직접 수신합니다. SAF Uri ↔ OutputStream 변환 책임은 호출자 (Presentation Layer
 * SAF launcher) 에 있습니다 — PdfExporter 패턴 일관.
 *
 * # exportToStream 와의 차이
 *
 * - [exportToStream]: .dnote 바이트 스트림 복사 (zero-cost)
 * - 본 메서드: .dnote → Document → PDF 변환 (PdfExporter 가 격리된
 * `PdfRenderingStack` 으로 화면과 동등한 벡터 PDF 생성)
 *
 * # Mutex 미진입 근거
 *
 * 본 메서드는 인덱스를 변경하지 않습니다 (read-only 조회만). PdfExporter 도 격리된
 * RenderingPipeline 을 사용하여 Editor 의 활성 인스턴스와 충돌하지 않습니다.
 * 단, 인덱스 read 는 저장소 잠금([withRepositoryLock])으로 [ensureLoadedInternal] 후 스냅샷합니다 —
 * [exportToStream] 와 동일 패턴.
 *
 * # 자원 관리
 *
 * 호출자가 [output] 의 close 책임을 가집니다 (use 블록 권장).
 */
 override suspend fun exportToPdfStream(itemId: String, output: OutputStream): Boolean {
 // 1. 항목 조회 (mutex 진입 read-only — exportToStream 패턴 1:1)
 val item = withRepositoryLock("exportToPdfStream") {
 ensureLoadedInternal()
 _items.value.firstOrNull { it.id == itemId }
 }
 if (item == null) {
 Log.w(TAG, "PDF Export failed: itemId=$itemId not found in index")
 return false
 }

 // 2~3. .dnote → Document → PDF (실패는 false — 취소는 그대로 전파)
 // 호출자가 연 OutputStream 에 쓴다 — 본 Repository 는 ContentResolver 를 쓰지 않는다
 return try {
 val document = documentRepository.loadDocument(item.sourceUri)
 val result = pdfExporter.export(document, output)
 if (result.isSuccess) {
 Log.d(TAG, "PDF exported: itemId=$itemId")
 true
 } else {
 Log.e(
 TAG,
 "PDF Export failed: itemId=$itemId",
 result.exceptionOrNull(),
 )
 false
 }
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 // loadDocument / 기타 예외 (DocumentException, IOException 등)
 Log.e(TAG, "PDF Export failed: itemId=$itemId", e)
 false
 }
 }
}
