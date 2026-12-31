package com.starpiece.typen.data.library

import com.starpiece.typen.core.document.body.BodyStore
import com.starpiece.typen.core.document.body.BodyUnavailableException
import com.starpiece.typen.core.document.body.MemoryBodyStore
import com.starpiece.typen.core.document.exception.CorruptedContainerException
import com.starpiece.typen.core.document.exception.FileNotFoundException
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentMetadata
import com.starpiece.typen.core.document.repository.DocumentRepository
import com.starpiece.typen.core.document.repository.OpenedDocument
import com.starpiece.typen.core.storage.serializer.typen.TypenFormat
import com.starpiece.typen.core.storage.serializer.typen.FormatDetector
import com.starpiece.typen.core.storage.serializer.typen.TypenImportInspector
import com.starpiece.typen.data.library.index.LibraryIndexFile
import com.starpiece.typen.files.FileManager
import com.starpiece.typen.files.StorageFailureClassifier
import com.starpiece.typen.data.library.index.LibraryIndexStore
import com.starpiece.typen.data.library.thumbnail.LibraryThumbnailLifecycle
import com.starpiece.typen.domain.export.PdfExporter
import com.starpiece.typen.domain.library.model.LibraryItem
import com.starpiece.typen.domain.library.naming.DefaultFileNameGenerator
import com.starpiece.typen.domain.library.repository.LibraryRepository
import com.starpiece.typen.domain.library.repository.PageFlowAxisStore
import com.starpiece.typen.domain.library.repository.RecoverySnapshotStore
import com.starpiece.typen.domain.library.repository.SaveDocumentOutcome
import com.starpiece.typen.domain.library.repository.SaveFailureStore
import com.starpiece.typen.domain.library.repository.ViewportAnchorStore
import com.starpiece.typen.domain.library.thumbnail.ThumbnailGenerator
import com.starpiece.typen.platform.logging.api.Logger
import com.starpiece.typen.platform.logging.api.NoOpLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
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
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * [LibraryRepository] 의 로컬 영속화 구현
 *
 * # 책임
 *
 * - LibraryItem CRUD (createDocument / delete / rename) + observeAll
 * - `library_index.json` 영속화 ([LibraryIndexStore] 위임)
 * - 양방향 자가 복구 (missing 제거 + orphan 흡수)
 * - .typen manifest 와 인덱스의 displayName 동기화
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
 * `createDocument` / `delete` / `rename` / [saveDocument] 는 연산 전체(편집 저장은
 * 조회 · 본문 쓰기 · 항목 반영)를 저장소 잠금([withRepositoryLock]) 안에서 수행해 서로 직렬화합니다 —
 * 같은 항목의 본문을 쓰는 연산이 겹치지 않습니다(상세는 [saveDocument] KDoc "다른 변경 연산과의 직렬화").
 * `importFromStream` 은 등재(다시 쓰기 · 항목 · 인덱스 반영)만 저장소 잠금 안에서 하고, 그 앞의 스테이징 복사 · 검사 ·
 * 열기 · 본문 선검증은 잠금 밖에서 Import 끼리만 줄 세워 한다([importFromStream] KDoc "단계").
 * `exportToStream` / `exportToPdfStream` 은 인덱스 조회만 잠금 안에서 하고, 바이트 복사·PDF 변환은
 * 잠금 밖에서 합니다.
 *
 * # 자가 복구 알고리즘
 *
 * 1. `indexStore.load()` → null 시 `indexStore.rebuildFromScan()` (자가 복구)
 * 2. [reconcileWithFileSystem] :
 * - **Missing**: 인덱스에는 있으나 디스크에 `{id}.typen` 부재 → 인덱스에서 제거 (로그)
 * - **Orphan**: 디스크에는 있으나 인덱스에 없는 .typen → manifest 부분 파싱으로 흡수
 * - 생존 항목의 `sourceUri` 는 id 에서 다시 파생한 경로로 맞춘다(저장된 절대 경로가 달라도 치유)
 * 3. 인덱스가 스캔 재구성에서 왔거나 reconcile 이 무엇이든 바꿨으면 `indexStore.save(reconciled)` 로 즉시 영속화
 *
 * # rename 시 manifest 동기화
 *
 * 단순 인덱스 갱신만 하면 자가 복구 시 displayName 손실 → .typen manifest 도 재직렬화하여
 * 양쪽 SSoT 를 유지합니다. 이 재기록은 편집 내용을 승계하지 않으므로 복구 사이드카 계보를 이월하는
 * [RecoverySnapshotStore.rewriteMainPreservingLineage] 로 씁니다 — 저장 실패로 보존한 편집분이 이름 변경
 * 때문에 지워지지 않습니다.
 *
 * # displayName SSoT 흐름
 *
 * displayName SSoT 는 `Document.metadata.displayName` 으로 봉인되어 있습니다.
 * 본 Repository 의 [createDocument] / [rename] 은 다음 표시명 인자 없는 흐름을 따릅니다([saveDocument] 는 1 단계에서
 * 표시명만 항목 표시명으로 맞춘다 — 수정 시각 등 나머지 메타데이터는 받은 그대로):
 *
 * 1. `Document.metadata` 를 `DocumentMetadata(displayName = name, modifiedAt = Instant.now())` 로 사전 갱신
 * - [Document] 가 `class` (data class 미사용, domain model invariant 보호) 이므로
 * 신규 [Document] 인스턴스 생성 (id / pages 보존, metadata 만 교체).
 * - [DocumentMetadata] 는 `data class` 이므로 `copy(displayName = ..., modifiedAt = ...)` 안전.
 * 2. `documentRepository.saveDocument(updated, bodies, sourceUri)` 호출(표시명 인자 없음 — 표시명은 문서 값이 싣는다)
 * - `LocalDocumentRepository.saveDocument` 가 [com.starpiece.typen.core.document.validation.DocumentValidator] 검증 + atomic write 수행.
 * - serialize 내부에서 `document.metadata?.displayName` 을 자동 추출하여 `manifest.displayName` 영속화.
 *
 * 이 흐름으로 Editor 흐름과 Library 흐름이 동일한 SSoT 동기화 규약을 따릅니다 — 본문을 쓰는 세 경로
 * (생성 · 이름 변경 · 편집 저장)가 모두 항목 표시명을 manifest 에 싣는다.
 *
 * # LibraryIndex 동기화 호출 위치 매트릭스
 *
 * 자동 감지 (Repository 가 save 후 자체적으로 LibraryIndex 갱신) 패턴이 아닌, 각 mutation
 * 경로가 명시적으로 썸네일 생성 시작([LibraryThumbnailLifecycle.launch]) 및 인덱스 갱신을 수행하는 패턴을 채택합니다.
 * 본 Repository 의 호출 위치 매트릭스:
 *
 * | 호출 위치 | 트리거 | 갱신 항목 |
 * |---------|--------|----------|
 * | [createDocument] (내부 자체 호출) | 빈 문서 첫 카드 인상 | 썸네일 비동기 생성 → 인덱스 thumbnailUpdatedAt 갱신 |
 * | [rename] (인덱스 즉시 갱신, 썸네일 미트리거) | rename 시점 | LibraryIndex.displayName / modifiedAt / fileSize 즉시 갱신 |
 * | `importFromStream` (내부 자체 호출) | Import 완료 직후 | 새 항목 인덱스 추가 + 썸네일 비동기 생성 |
 * | Editor 흐름 ([saveDocument], `AutoSaveController` 의 자동 저장 호출) | 자동/수동 저장 | 본문 .typen write → LibraryIndex.modifiedAt / fileSize 즉시 갱신 → 썸네일 비동기 재생성 → 인덱스 thumbnailUpdatedAt 갱신 |
 *
 * 이 매트릭스로 LibraryIndex 동기화 누락 (Library 그리드 stale 표시) 을 방지합니다 —
 * 위 표의 경로들에서 LibraryIndex 가 .typen 과 동기화됩니다.
 *
 * # 썸네일 통합
 *
 * 썸네일 수명(항목별 생성 등록부 · 생성 1건 · 확보 · 렌더 규약 폐기 · 삭제 정리)은 협력 부품
 * [LibraryThumbnailLifecycle] 이 소유하고, 본 Repository 는 생성자 안에서 그 부품을 만들어 위임한다.
 * 생성 완료의 항목 반영은 [commitThumbnail] 이 저장소 잠금 안에서 한다.
 *
 * - [saveDocument]: 본문 write · 항목 반영 후 [applicationScope] 에서 백그라운드 썸네일 생성 (완료 시
 * thumbnailUpdatedAt 반영)
 * - `createDocument`: 빈 문서 저장 직후 자체적으로 썸네일 생성 시작 (첫 카드 인상 보장)
 * - `delete`: 디스크 썸네일 (`cacheDir/library/thumbnails/{id}.webp`) + 썸네일 실패
 * 기억([LibraryThumbnailLifecycle.discard]) + 저장 실패 마커 ([SaveFailureStore.clear]) + 복구 스냅샷 ([RecoverySnapshotStore.clear]) + 마지막
 * 뷰포트 앵커 ([ViewportAnchorStore.clear]) + 문서별 페이지 배열 축 ([PageFlowAxisStore.clear]) 정리
 * ([clearItemSidecars])
 * - 생성 완료 시 [LibraryItem.thumbnailUpdatedAt] 을 갱신하고 [LibraryItem.modifiedAt] 은
 * 갱신하지 않는다 — 썸네일 재생성은 문서 편집이 아니다
 *
 * @property fileManager 파일 연산 — 썸네일 파일의 원자 교체에 쓴다
 * @property libraryFiles `.typen` 디렉터리와 항목 파일 이름(`getAbsolutePath` / `generateLibraryFileName` / `getDefaultDirectory`)
 * @property failureClassifier Import 의 쓰기 · 본문 실패를 공간 부족과 입출력 실패로 가른다
 * @property documentRepository 단일 문서 I/O 위임 (createDocument / openForOperation / saveDocument / deleteDocument)
 * @property indexStore `library_index.json` 영속화 + 자가 복구 스토어
 * @property applicationScope init 비동기 로드 + 썸네일 백그라운드 생성용 scope (Koin SupervisorJob+Dispatchers.IO)
 * @property thumbnailGenerator [Document] → WEBP 비트맵 생성기
 * @property cacheDir 앱 캐시 디렉토리 ([android.content.Context.cacheDir] SSoT).
 * 썸네일 디스크 캐시 (`cacheDir/library/thumbnails/{id}.webp`) + import tmp 디렉토리
 * (`cacheDir/typen-import/`) 의 루트로 사용됩니다. 시스템 캐시 정리 시 자동 제거 대상이며,
 * 본 Repository 는 [android.content.Context] full reference 가 아닌 [java.io.File] 단일 의존만
 * 보유 (SRP / DIP 강화). DI 등록은 [com.starpiece.typen.di.dataModule] 의
 * `single<File>(named("appCacheDir"))` 위임.
 * @property defaultFileNameGenerator 기본 표시명 생성 인터페이스.
 * `displayName == null` 인 [createDocument] 호출 시 위임.
 * @property pdfExporter Document → PDF 변환기. [exportToPdfStream] 가 .typen
 * deserialize 후 본 인스턴스에 위임합니다. Mutex 미진입 (격리된 RenderingPipeline 사용).
 * @property saveFailureStore 저장 실패 사실 영속 기록 포트. [clearItemSidecars] 를 경유해
 * [delete] 가 orphan 마커 방지를 위해 [SaveFailureStore.clear] 를 호출합니다 (기록/해소의
 * 주 경로는 [com.starpiece.typen.application.autosave.AutoSaveController] — 본 Repository 는
 * 문서 삭제 시 정리 훅 + [reconcileWithFileSystem] 의 Missing 제거 항목 정리 훅을 담당). 기본값이
 * 없다 — 호출부는 실제 저장소 또는
 * [com.starpiece.typen.domain.library.repository.NoOpSaveFailureStore] 를 명시 주입한다
 * (무음 기본값 경로에서 정리 훅이 조용히 소멸하는 축을 막기 위함).
 * @property recoverySnapshotStore 저장 실패 시점 편집 스냅샷의 격리 보존 포트. [clearItemSidecars]
 * 를 경유해 [delete] 의 정리 훅 + [reconcileWithFileSystem] 의 Missing 제거 항목 정리 훅이
 * [saveFailureStore] 와 나란히 [RecoverySnapshotStore.clear] 를 호출하고,
 * [performLoadAndReconcile] 이 로드 경로마다 [RecoverySnapshotStore.purgeOrphans] 로 항목별
 * 훅이 놓친 잔존 사이드카를 회수합니다. [rename] 은 본문 재기록을 [RecoverySnapshotStore.rewriteMainPreservingLineage]
 * 안에서 해 사이드카 계보를 이월합니다. 기본값이 없다 — 기록/조회의 주 경로는
 * [com.starpiece.typen.application.autosave.AutoSaveController] 와 재진입 복구 host 다.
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
 * @property formatDetector 가져오기 스테이징 복사의 앞부분 판정.
 * @property importInspector 가져오기의 ZIP 검사 게이트.
 * @property thumbnailDispatcher 썸네일 생성 코루틴([LibraryThumbnailLifecycle.launch]) 및
 * [ensureThumbnail] 의 썸네일 파일 존재 확인 I/O 디스패처 — 썸네일 수명 부품에 그대로 넘긴다.
 * 기본값 [Dispatchers.Default] — 생성기 ctor 기본값 주입 선례와 동형이며, Koin 결선은 이
 * 기본값에 의존해 무변경으로 유지됩니다.
 * 테스트가 `StandardTestDispatcher` 등을 주입해 launch 순서를 결정화할 수 있습니다.
 * @property lockDispatcher 저장소 잠금([withRepositoryLock])의 획득 대기 · 보유 · 해제가 일어나는
 * 디스패처 — Main 이 아니어야 한다. 기본값 [Dispatchers.IO] 이며 Koin 결선은 이 기본값에 의존해
 * 무변경으로 유지됩니다. 테스트가 썸네일 디스패처와 같은 테스트 디스패처를 주입해 잠금 안 작업까지
 * 가상 시간에 둘 수 있습니다.
 * @property logger 저장소 연산 · 인덱스 조정 · 썸네일 수명 로그를 남기는 로깅 포트
 */
class LocalLibraryRepository(
 private val fileManager: FileManager,
 private val libraryFiles: LibraryFiles,
 private val failureClassifier: StorageFailureClassifier,
 private val documentRepository: DocumentRepository,
 private val indexStore: LibraryIndexStore,
 private val applicationScope: CoroutineScope,
 private val thumbnailGenerator: ThumbnailGenerator,
 private val cacheDir: File,
 private val defaultFileNameGenerator: DefaultFileNameGenerator,
 private val pdfExporter: PdfExporter,
 private val saveFailureStore: SaveFailureStore,
 private val recoverySnapshotStore: RecoverySnapshotStore,
 private val viewportAnchorStore: ViewportAnchorStore,
 private val pageFlowAxisStore: PageFlowAxisStore,
 private val formatDetector: FormatDetector,
 private val importInspector: TypenImportInspector,
 private val thumbnailDispatcher: CoroutineDispatcher = Dispatchers.Default,
 private val lockDispatcher: CoroutineDispatcher = Dispatchers.IO,
 private val logger: Logger = NoOpLogger,
) : LibraryRepository {

 companion object {
 private const val TAG = "LocalLibraryRepo"
 }

 /** 항목 목록 · 인덱스 · 로드를 직렬화하는 저장소 잠금 — [withRepositoryLock] 으로만 연다. */
 private val mutex = Mutex()

 /**
 * 저장소 잠금 구간의 유일한 진입 — 획득 대기 · 보유 · 해제를 [lockDispatcher] 위에서 실행한다.
 *
 * Editor 화면이 사라질 때 onDispose 는 Main 을 `runBlocking` 으로 막은 채 저장하고, 그 저장은
 * [saveDocument] 에서 이 잠금을 기다린다(편집 저장은 조회 · 본문 쓰기 · 항목 반영 전체가 잠금 안이다).
 * 잠금을 쥔 연산이 호출자 디스패처(Library 화면은 생성 · 이름 변경 · 삭제를 Main 에서 부른다)에서 잠금을 열면, IO 에서 돌아와 잠금을 놓으려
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
 logger.debug(TAG, "repo lock acquired op=$op thread=${Thread.currentThread().name}")
 try {
 block()
 } finally {
 logger.debug(TAG, "repo lock released op=$op heldMs=${(System.nanoTime() - acquiredAt) / 1_000_000}")
 }
 }
 }

 private val _items = MutableStateFlow<List<LibraryItem>>(emptyList())

 /**
 * 썸네일 수명(항목별 생성 등록부 · 생성 1건 · 확보 · 렌더 규약 폐기 · 삭제 정리)의 협력 부품.
 *
 * [initJob] 보다 먼저 선언한다 — 초기 로드가 첫 문장에서 렌더 규약 폐기를 부르므로, 즉시 실행되는
 * 디스패처에서도 이 부품이 초기화된 뒤에 로드가 시작되게 한다. 생성 완료의 항목 반영은
 * [commitThumbnail] 이 저장소 잠금 안에서 한다.
 */
 private val thumbnails = LibraryThumbnailLifecycle(
 applicationScope = applicationScope,
 generator = thumbnailGenerator,
 cacheDir = cacheDir,
 dispatcher = thumbnailDispatcher,
 documentRepository = documentRepository,
 fileManager = fileManager,
 sourcePathOf = { itemId -> _items.value.firstOrNull { it.id == itemId }?.sourceUri },
 commitGenerated = ::commitThumbnail,
 logger = logger,
 )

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

 override suspend fun awaitLoaded() = ensureLoaded()

 override suspend fun get(itemId: String): LibraryItem? {
 ensureLoaded()
 return _items.value.firstOrNull { it.id == itemId }
 }

 override suspend fun createDocument(displayName: String?): LibraryItem = withRepositoryLock("createDocument") {
 ensureLoadedInternal()

 val id = UUID.randomUUID().toString()
 val fileName = libraryFiles.generateLibraryFileName(id) // "{uuid}.typen"
 val sourceUri = libraryFiles.getAbsolutePath(fileName)
 val now = System.currentTimeMillis()
 // 기본 표시명은 DefaultFileNameGenerator 에 위임
 val name = displayName
 ?: nextDefaultDisplayName()

 // 표시명 인자 없는 API 사용. metadata 사전 갱신 후
 // documentRepository.saveDocument 위임 (DocumentValidator + atomic write 통합).
 // Document 가 class (data class 미사용) 이므로 새 인스턴스 생성 (id / pages 보존).
 val nowInstant = Instant.now()
 val emptyDocument = documentRepository.createDocument()
 // 빈 문서에는 획 · 이미지 원본이 없다 — 빈 저장소로 쓴다(썸네일 생성은 그 보유를 하나 더 받는다).
 val emptyBodies = MemoryBodyStore()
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
 documentRepository.saveDocument(documentToSave, emptyBodies, sourceUri)
 } catch (e: Exception) {
 // 부분 상태 방지: 인덱스에 추가하지 않음
 logger.error(TAG, "Failed to save .typen at $sourceUri", e)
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
 persistIndex(_items.value, "createDocument")
 created
 }
 logger.debug(TAG, "Created LibraryItem: id=$id, sourceUri=$sourceUri")

 // 빈 문서 썸네일 백그라운드 생성 → 첫 카드 인상 보장
 // 저장소 잠금 내부지만 launch 자체는 즉시 반환 (시작만 하고 기다리지 않는다).
 // 썸네일 생성 + 인덱스 thumbnailUpdatedAt 갱신을 createDocument 가 직접 launch 합니다.
 thumbnails.launch(id, documentToSave, emptyBodies.share())
 emptyBodies.close()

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
 logger.warning(TAG, "File already deleted: ${item.sourceUri}")
 }

 // 썸네일 디스크 파일 · 실패 기억 정리 (멱등)
 thumbnails.discard(itemId)

 // 저장 실패 마커 + 복구 스냅샷 + 마지막 뷰포트 앵커 + 문서별 페이지 배열 축 정리 (orphan 방지) — 문서
 // 자체가 사라지므로 세션 밖 표출 대상도, 복원할 위치 · 방향도 없다.
 clearItemSidecars(itemId)

 _items.update { list -> list.filterNot { it.id == itemId } }
 persistIndex(_items.value, "delete")
 }
 logger.debug(TAG, "Deleted LibraryItem: id=$itemId")
 true
 }

 override suspend fun rename(itemId: String, newName: String): Boolean = withRepositoryLock("rename") {
 require(newName.isNotBlank()) { "newName must not be blank" }
 ensureLoadedInternal()

 val item = _items.value.firstOrNull { it.id == itemId } ?: return@withRepositoryLock false
 val now = System.currentTimeMillis()

 // 1. .typen 본문 열기 + manifest.displayName 갱신본 조립 — 아직 아무것도 쓰지 않았으므로 취소 가능.
 // 표시명 인자 없는 API 사용. metadata 사전 갱신 후 documentRepository.saveDocument 위임.
 // DocumentMetadata 는 data class 이므로 copy() 안전, Document 는 class 이므로 신규 인스턴스.
 // 단발 연산으로 연다 — 원본을 메모리에 올리지 않고, 다시 쓰기가 옛 항목 바이트를 그대로 옮긴다(3.x 판). 열린 편집
 // 세션은 재결선하지 않는다 — 그 세션은 옛 파일의 열린 핸들로 계속 읽고 다음 저장에서 새 이름을 쓴다(ADR-0223).
 val opened = try {
 documentRepository.openForOperation(item.sourceUri)
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 // 본문 로드 실패 시 인덱스 변경 없이 false 반환 (인덱스 ↔ manifest 일관성 유지)
 logger.error(TAG, "Failed to load .typen for rename: id=$itemId", e)
 return@withRepositoryLock false
 }
 // 다시 쓰기가 끝나면 연 문서를 닫는다 — 다시 쓰기가 그 저장소의 원본을 쓴다.
 opened.use {
 val originalDoc = it.document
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
 val updatedDoc = Document(
 id = originalDoc.id,
 pages = originalDoc.pages,
 metadata = updatedMetadata,
 )

 // 2. manifest 재기록(첫 영속 쓰기)부터 인덱스 저장까지는 취소 면역으로 완주한다(ADR-0191) — 쓰기
 // 뒤 관측된 취소가 "manifest 는 새 이름, 목록 · 인덱스는 옛 이름" 을 남기지 않게 한다. 그 전에
 // 요청된 취소는 여기서 관측해 아무것도 쓰지 않는다.
 // 재기록은 편집 내용을 승계하지 않으므로 복구 사이드카의 계보를 이월하는 연산으로 쓴다 — 저장 실패로
 // 보존한 미저장 편집분이 다음 진입에서 복구 제안 없이 지워지지 않게 한다(ADR-0211). 면역 구간 안이라
 // 재기록 뒤 취소가 와도 이월이 빠지지 않는다.
 currentCoroutineContext().ensureActive()
 withContext(NonCancellable) {
 try {
 recoverySnapshotStore.rewriteMainPreservingLineage(itemId) {
 documentRepository.saveDocument(updatedDoc, it.bodies, item.sourceUri)
 }
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 // .typen 갱신 실패 시 인덱스 변경 없이 false 반환 (인덱스 ↔ manifest 일관성 유지)
 logger.error(TAG, "Failed to update .typen manifest for rename: id=$itemId", e)
 return@withContext false
 }

 // 3. 인덱스 갱신
 val updated = item.copy(
 displayName = newName,
 modifiedAt = maxOf(now, item.createdAt),
 fileSize = File(item.sourceUri).safeLength(),
 )
 _items.update { list -> list.map { entry -> if (entry.id == itemId) updated else entry } }
 persistIndex(_items.value, "rename")
 logger.debug(TAG, "Renamed LibraryItem: id=$itemId, newName=$newName")
 true
 }
 }
 }

 /**
 * Editor 흐름 (자동 / 수동 저장) 의 본문 영속화 진입점
 *
 * # 동작 — 조회 · 본문 쓰기 · 항목 반영을 저장소 잠금 한 구간에서
 *
 * 1. [ensureLoaded] 로 init 완료 보장 (잠금 밖 진입). 이어서 잠금 밖에서 끌어올림
 *    ([com.starpiece.typen.core.document.body.BodyOrigins.pinRetainedOutside]) — 문서가 더는 참조하지 않지만 아직
 *    누가 쥔 컨테이너 원본을 메모리에 고정한다(교체되면 다시 읽을 곳이 없다). 본문 항목을 읽을 수 있어 잠금 밖이다
 * 2. 저장소 잠금([withRepositoryLock]) 안에서 [_items] 의 [itemId] 를 찾는다. 없으면(저장 도중
 *    [delete] 됨) 본문 write 를 생략하고 [SaveDocumentOutcome.TARGET_ABSENT] 를 반환한다.
 * 3. 쓰는 문서의 `metadata.displayName` 을 항목 표시명으로 맞춘다([withDisplayName]) — manifest 표시명이
 *    인덱스 표시명과 같게 유지된다. 세션의 문서 객체는 바꾸지 않는다(호출자가 다음 저장에도 같은 문서를
 *    넘기고 이 단계가 다시 맞춘다).
 * 4. `documentRepository.saveDocument(…, bodies, item.sourceUri)` 로 본문 .typen write (suspend, 동기 await).
 *    atomic write + SHA-256 + 검증은 `LocalDocumentRepository.saveDocument` 내부에 봉인되어 있으므로
 *    재구현 없이 위임 (SSoT). 예외 · 취소는 그대로 전파한다. 쓰기가 끝나면 [bodies] 를 방금 쓴 파일로 재결선한다
 *    ([com.starpiece.typen.core.document.body.BodyOrigins.rebindTo] — 실패는 경고만, 세션은 옛 핸들로 같은 내용을 읽는다).
 * 5. 항목 수정 시각 `max(지금, createdAt)` 과 본문 크기를 담은 목록 스냅샷으로 인덱스를 저장하고(실패는
 *    흡수, 취소는 전파), 그 뒤에 목록을 공개한다.
 * 6. 썸네일 생성을 시작하고([LibraryThumbnailLifecycle.launch] — 기다리지 않음, [bodies] 의 보유를 하나 더 넘겨 생성이
 *    끝날 때 놓게 한다) `SAVED` 를 반환한다.
 *    썸네일 완료는 썸네일 완료 시각만 반영하고 수정 시각은 바꾸지 않는다([commitThumbnail]).
 *
 * `SAVED` 는 본문 쓰기와 항목 반영이 모두 끝났다는 뜻이다(ADR-0150 · ADR-0212).
 *
 * # 반영 순서 — 인덱스 저장 뒤 목록 공개
 *
 * 편집 저장은 취소 면역 밖이다(취소되면 호출자가 같은 내용을 다음 저장에서 다시 쓴다 — ADR-0191). 다른
 * 변경 연산처럼 목록을 먼저 바꾸면, 인덱스 저장 도중 관측된 취소가 "목록은 갱신 · 결과는 취소" 를
 * 남긴다(ADR-0150 은 취소되면 갱신하지 않는다). 그래서 인덱스를 먼저 저장하고 목록을 공개한다. 인덱스
 * 원자 교체가 끝난 뒤 복귀에서 취소가 관측되면 인덱스 파일에만 새 값이 남는다 — 본문이 이미 새 내용이라
 * 사실과 어긋나지 않고, 호출자가 다음 저장에서 목록 · 인덱스를 다시 맞춘다. 인덱스 저장 **실패**(취소
 * 아님)는 흡수하고 목록을 공개한다 — 목록이 진실이다.
 *
 * # 다른 변경 연산과의 직렬화
 *
 * 본문 쓰기가 저장소 잠금 안이므로 [delete] · [rename] 과 같은 항목에서 겹치지 않는다 — 삭제가 조회와
 * 본문 쓰기 사이에 끼어 삭제한 본문을 다시 만들거나, 이름 변경이 구 본문을 읽고 편집 저장을 덮는 창이
 * 없다. 대가로 편집 저장이 본문을 쓰는 동안 다른 항목의 Library 연산 · 썸네일 완료 반영이 기다린다
 * (동시에 열린 문서는 하나다). 같은 항목의 편집 저장끼리는 호출자([com.starpiece.typen.application.autosave.AutoSaveController]
 * 의 저장 잠금)가 직렬화한다.
 *
 * Editor 화면이 사라질 때 onDispose flush 는 Main 을 막은 채 이 저장을 기다린다 — 기다리는 구간은 조회 ·
 * 본문 쓰기 · 인덱스 쓰기 전체다. 잠금은 [withRepositoryLock] 으로만 열어 획득 · 해제가 Main 을 요구하지
 * 않는다(library Spec LIB-INV12).
 *
 * @return 본문 write · 항목 반영 수행 여부를 나타내는 [SaveDocumentOutcome]
 */
 override suspend fun saveDocument(itemId: String, document: Document, bodies: BodyStore): SaveDocumentOutcome {
 // (1) init 완료 보장 (잠금 밖 진입 - ensureLoaded 패턴)
 ensureLoaded()

 // (1') 끌어올림 — 이 문서가 더는 참조하지 않지만 아직 누가(Undo 스냅샷 등) 쥔 컨테이너 원본을 메모리에 고정한다. 저장이
 // 파일을 교체하면 그 원본을 다시 읽을 곳이 없어지기 때문이다. 본문 항목을 읽을 수 있어 저장소 잠금 밖에서 한다.
 bodies.pinRetainedOutside(document.bodyKeys())

 return withRepositoryLock("saveDocument") {
 // (2) 존재 확인. 저장 도중 delete 된 항목은 본문 write 를 생략하고 TARGET_ABSENT 를 반환한다
 // (호출자가 이 반환값으로 구분한다).
 val item = _items.value.firstOrNull { it.id == itemId }
 if (item == null) {
 logger.debug(TAG, "saveDocument: itemId=$itemId already removed, skip")
 return@withRepositoryLock SaveDocumentOutcome.TARGET_ABSENT
 }

 // (3) manifest 표시명이 인덱스 표시명과 같게 쓴다 — 저장 대상 문서만 바꾼다.
 val toWrite = document.withDisplayName(item.displayName)

 // (4) 본문 write - atomic / SHA-256 / 검증은 LocalDocumentRepository.saveDocument 내부에
 // 봉인되어 있으므로 재구현하지 않고 위임. 예외 · 취소는 그대로 전파한다.
 documentRepository.saveDocument(toWrite, bodies, item.sourceUri)

 // (4') 재결선 — 이후 원본 읽기는 방금 쓴 파일이다. 실패해도 저장은 끝났고 세션은 옛 핸들로 같은 내용을 읽으므로
 // 경고만 남긴다(다음 저장이 다시 재결선한다).
 try {
 bodies.rebindTo(item.sourceUri, toWrite)
 } catch (e: Exception) {
 logger.warning(TAG, "saveDocument: rebind to the written file failed, keeping the previous handle: itemId=$itemId", e)
 }

 // (5) 항목 반영 — 인덱스 저장 뒤에 목록 공개(취소가 목록만 갱신된 상태를 남기지 않게).
 val updated = item.copy(
 modifiedAt = maxOf(System.currentTimeMillis(), item.createdAt),
 fileSize = File(item.sourceUri).safeLength(),
 )
 val next = _items.value.map { if (it.id == itemId) updated else it }
 persistIndex(next, "saveDocument")
 _items.value = next

 // (6) 썸네일 재생성 시작 — 본문 write 완료 뒤에만(썸네일 생성 성공 · 실패와 무관하게 본문이 먼저 디스크에 있다).
 // 썸네일 생성은 세션 보유를 하나 더 받아 생성이 끝날 때 놓는다 — 호출자가 자기 보유를 먼저 닫아도 세션이 열려 있다.
 thumbnails.launch(itemId, toWrite, bodies.share())
 SaveDocumentOutcome.SAVED
 }
 }

 /**
 * [com.starpiece.typen.presentation.compose.screens.library.LibraryItemCard] 등 표시
 * 계층이 소비하는 단일-flight 썸네일 보장 API — 첫 로드 완료를 기다린 뒤 썸네일 수명 부품
 * ([LibraryThumbnailLifecycle.ensure])에 위임한다. 진행 중 생성 합류 → 디스크 파일 fast path →
 * 본문 로드 → 항목별 등록부 경유 생성의 절차와 실패 · 취소 처분은 그 부품의 KDoc 이 적는다.
 *
 * 문서 로드 실패 또는 렌더 실패 시 `null` 을 반환한다. 취소([CancellationException])는
 * 삼키지 않고 그대로 전파한다.
 *
 * # 교착 방지 규칙
 *
 * 본 함수는 저장소 잠금([withRepositoryLock])을 잡지 않은 최상위에서만 등록된 생성 작업을 기다린다 —
 * 생성 작업은 완료 반영([commitThumbnail])에서 저장소 잠금을 잡으므로, 잠금 안에서 기다리면 자기
 * 자신을 기다리는 교착이 될 수 있다.
 */
 override suspend fun ensureThumbnail(itemId: String): String? {
 ensureLoaded()
 return thumbnails.ensure(itemId)
 }

 // ------------------------------------------------------------
 // 내부 헬퍼
 // ------------------------------------------------------------

 /**
 * 등록된 전체 썸네일 생성 작업의 완료를 기다린다 (테스트·검증용 관측 API) — 썸네일 수명
 * 부품([LibraryThumbnailLifecycle.awaitIdle])에 위임한다.
 *
 * 도메인 인터페이스에 올리지 않는다 — 생산 소비자가 없고(테스트만 구체 타입
 * [LocalLibraryRepository] 를 직접 보유), 생산 소비자가 있어 도메인에 올라간
 * [ensureThumbnail] 과 대비된다.
 *
 * # 교착 방지 규칙
 *
 * 저장소 잠금([withRepositoryLock]) **밖**에서만 호출해야 한다 — 생성 작업은 완료 반영
 * ([commitThumbnail])에서 저장소 잠금을 잡으므로, 잠금 안에서 부르면 자기 자신을 기다리는
 * 교착이 될 수 있다.
 *
 * 스냅샷 시점의 등록 작업 목록만 기다린다 — 기다리는 도중 새로 등록되는 작업은 대상이 아니다
 * (호출자가 필요 시 재호출).
 */
 suspend fun awaitThumbnailIdle() {
 thumbnails.awaitIdle()
 }

 /**
 * 썸네일 생성 1건이 최종 파일 교체를 마친 뒤 항목에 반영한다 — [thumbnails] 의 완료 반영 콜백.
 *
 * 저장소 잠금 안에서 항목을 다시 찾는다. 생성 도중 [delete] 됐으면 `false` 를 돌려주고, 썸네일
 * 수명 부품이 방금 만든 최종 파일을 지운다(orphan 방지).
 *
 * # modifiedAt 보존
 *
 * [LibraryItem.modifiedAt] 은 건드리지 않는다 — 썸네일 갱신은 문서 편집이 아니므로
 * 그리드 정렬 키(`modifiedAt` 내림차순)를 밀어올리지 않는다.
 *
 * @param itemId 대상 항목 ID
 * @return 항목에 반영했으면 `true`, 항목이 없으면 `false`
 */
 private suspend fun commitThumbnail(itemId: String): Boolean =
 withRepositoryLock("thumbnail") {
 val current = _items.value.firstOrNull { it.id == itemId }
 ?: return@withRepositoryLock false
 // 썸네일 완료 시각만 쓴다 — 수정 시각은 보존하고(썸네일 갱신은 문서 편집이 아니다) 크기는
 // 본문을 쓴 연산(생성 · Import · 이름 변경 · 편집 저장)이 이미 반영했다.
 val updated = current.copy(
 thumbnailUpdatedAt = System.currentTimeMillis(), // 재생성 staleness 무효화 (2)
 )
 _items.update { list -> list.map { if (it.id == itemId) updated else it } }
 persistIndex(_items.value, "thumbnail generation")
 logger.debug(TAG, "Thumbnail registered: itemId=$itemId")
 true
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
 * # 첫 문장 — [LibraryThumbnailLifecycle.purgeStaleIfNeeded]
 *
 * `indexStore.load()` 및 `_items.value` 갱신보다 앞서 호출한다 — [initJob] 선행이든
 * mutation([ensureLoadedInternal] 경유) 선행이든 두 진입 경로의 유일한 합류점이 본 함수이므로,
 * 이 위치만이 다음 두 가지를 어떤 진입 순서에서도 보장한다: (1) purge 가 `_items` 의 첫 emit
 * 보다 먼저 끝난다 — 그렇지 않으면 이미 화면에 뜬 카드가 [LibraryItem.thumbnailUpdatedAt] 불변으로
 * 인해 재조회를 트리거하지 못한다. (2) purge 가 모든 썸네일 생성 시작보다 먼저 끝난다 — 모든
 * mutation 이 본문 선두에서 `ensureLoadedInternal`/`ensureLoaded` 를 거친 뒤에야 생성을 시작하므로,
 * purge 와 진행 중 생성 사이의 경합이 구조적으로 소멸한다.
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
 thumbnails.purgeStaleIfNeeded()
 val stored = indexStore.load()
 val loaded = stored ?: indexStore.rebuildFromScan()
 val reconciled = reconcileWithFileSystem(loaded)
 _items.value = reconciled.items
 // 재구성한 인덱스는 reconcile 이 바꾼 것이 없어도 저장한다 — 저장하지 않으면 인덱스 파일이 없는(또는
 // 손상돼 백업으로 옮겨진) 상태가 이어져 기동마다 모든 .typen 을 다시 읽는다.
 if (stored == null || reconciled != loaded) {
 try {
 indexStore.save(reconciled)
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 logger.error(TAG, "Failed to persist reconciled index", e)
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
 logger.warning(TAG, "Recovery snapshot orphan sweep failed; will retry on next load", e)
 }
 try {
 viewportAnchorStore.purgeOrphans(liveIds)
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 logger.warning(TAG, "Viewport anchor orphan sweep failed; will retry on next load", e)
 }
 try {
 pageFlowAxisStore.purgeOrphans(liveIds)
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 logger.warning(TAG, "Page flow axis orphan sweep failed; will retry on next load", e)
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
 * [com.starpiece.typen.application.autosave.AutoSaveController] 의 성공 소거 사슬과
 * 동형의 처분이다 — 형태 유사(NonCancellable 로 감싼 연쇄 clear)만 공유할 뿐 계층·로거·
 * 흡수 폭(Throwable/Exception)이 달라 공통 헬퍼로 승격하지 않는다.
 */
 private suspend fun clearItemSidecars(itemId: String): Unit = withContext(NonCancellable) {
 try {
 saveFailureStore.clear(itemId)
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 logger.warning(TAG, "Save-failure marker cleanup failed for id=$itemId", e)
 }
 try {
 recoverySnapshotStore.clear(itemId)
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 logger.warning(TAG, "Recovery snapshot cleanup failed for id=$itemId", e)
 }
 try {
 viewportAnchorStore.clear(itemId)
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 logger.warning(TAG, "Viewport anchor cleanup failed for id=$itemId", e)
 }
 try {
 pageFlowAxisStore.clear(itemId)
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 logger.warning(TAG, "Page flow axis cleanup failed for id=$itemId", e)
 }
 }

 /**
 * 양방향 자가 복구 + 경로 재파생.
 *
 * 본문 파일 이름은 항목 id 에서 파생된다(`{id}.typen`, LIB-INV1). Missing · orphan 판정은 이 파생 이름으로
 * 하고, 생존 항목의 `sourceUri` 는 생성 · Import 와 같은 파생 경로로 맞춘다 — 인덱스에 저장된 절대 경로의
 * 디렉터리 부분이 실제와 달라져도(다른 사용자 id 로의 백업 복원 등) 항목을 열 수 있게 치유한다.
 *
 * - **Missing**: 인덱스 항목의 본문 파일(`{id}.typen`)이 디스크에 없으면 제거 + 저장 실패
 * 마커·복구 스냅샷·마지막 뷰포트 앵커·문서별 페이지 배열 축도 함께 정리 ([clearItemSidecars]) — 문서가
 * 사라진 이상 그 잔존물도 orphan 이다
 * - **Orphan**: 디스크에 .typen 이 있으나 인덱스에 없으면 manifest 부분 파싱으로 흡수
 */
 private suspend fun reconcileWithFileSystem(loaded: LibraryIndexFile): LibraryIndexFile {
 val baseDir = File(libraryFiles.getDefaultDirectory())
 val diskFiles: List<File> = baseDir.takeIf { it.exists() && it.isDirectory }
 ?.listFiles()
 ?.filter { it.isFile && it.name.endsWith(TypenFormat.EXTENSION_WITH_DOT) }
 ?: emptyList()
 val diskFileNames: Set<String> = diskFiles.map { it.name }.toSet()

 // (1) Missing 제거 — 파일 이름은 항목 id 에서 파생한다.
 val survivedAsStored: List<LibraryItem> = loaded.items.filter { item ->
 val exists = libraryFiles.generateLibraryFileName(item.id) in diskFileNames
 if (!exists) {
 logger.warning(TAG, "Missing file removed from index: ${item.sourceUri}")
 }
 exists
 }
 // 생존 항목의 경로를 파생 경로로 맞춘다 — 같으면 원 항목 그대로(변경 판정에 걸리지 않게).
 val survived: List<LibraryItem> = survivedAsStored.map { item ->
 val derived = libraryFiles.getAbsolutePath(libraryFiles.generateLibraryFileName(item.id))
 if (item.sourceUri == derived) {
 item
 } else {
 logger.info(TAG, "Index path re-derived: id=${item.id}")
 item.copy(sourceUri = derived)
 }
 }
 val survivedIds: Set<String> = survived.map { it.id }.toSet()
 loaded.items.asSequence()
 .map { it.id }
 .filterNot { it in survivedIds }
 .forEach { clearItemSidecars(it) }

 // (2) Orphan 흡수
 val indexedFileNames: Set<String> = survived.map { libraryFiles.generateLibraryFileName(it.id) }.toSet()
 val orphans: List<LibraryItem> = diskFiles
 .filter { it.name !in indexedFileNames }
 .mapNotNull { file ->
 indexStore.parseManifestFromTypen(file).also { item ->
 if (item != null) {
 logger.info(TAG, "Orphan file absorbed into index: ${file.name}")
 } else {
 logger.warning(TAG, "Orphan file ignored (parse failure): ${file.name}")
 }
 }
 }

 if (loaded.items.size == survived.size && orphans.isEmpty() && survived == survivedAsStored) {
 // 변경 없음 — 동일 인스턴스 반환 (`loaded != reconciled` 비교 회피)
 return loaded
 }
 return LibraryIndexFile(
 schemaVersion = LibraryIndexFile.CURRENT_SCHEMA_VERSION,
 items = survived + orphans,
 modifiedAt = nowIsoUtc()
 )
 }

 /**
 * 현재 목록의 표시명과 겹치지 않는 기본 표시명 — 생성과 Import 표시명 폴백이 함께 쓴다.
 * 목록을 읽으므로 저장소 잠금([withRepositoryLock]) 안에서 부른다.
 */
 private fun nextDefaultDisplayName(): String =
 defaultFileNameGenerator.generateDefault(_items.value.map { it.displayName })

 /** [items] 를 [LibraryIndexFile] 로 스냅샷. */
 private fun indexFileOf(items: List<LibraryItem>): LibraryIndexFile = LibraryIndexFile(
 schemaVersion = LibraryIndexFile.CURRENT_SCHEMA_VERSION,
 items = items,
 modifiedAt = nowIsoUtc()
 )

 /**
 * [items] 스냅샷으로 인덱스를 저장한다 — 변경 연산 · 편집 저장 · 썸네일 완료 반영이 공유하는 처분.
 *
 * 취소는 다시 던지고, 그 밖의 실패는 로그만 남긴다 — 메모리 목록이 진실이고(library Spec LIB-INV2) 본문
 * 파일은 이미 정상 작성됐으므로, 다음 인덱스 저장이 다시 쓰거나 재시작의 자가 복구가 흡수한다.
 *
 * @param items 저장할 항목 목록
 * @param op 실패 로그의 연산 이름
 */
 private suspend fun persistIndex(items: List<LibraryItem>, op: String) {
 try {
 indexStore.save(indexFileOf(items))
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 logger.error(TAG, "Failed to persist library index after $op", e)
 }
 }

 /**
 * 표시명이 [name] 인 같은 문서를 돌려준다 — 이미 같으면 원 객체 그대로. [Document] 는 data class 가
 * 아니므로 id · 페이지를 보존한 새 인스턴스를 만들고 메타데이터만 바꾼다(이름 변경과 같은 조립).
 */
 private fun Document.withDisplayName(name: String): Document {
 if (metadata?.displayName == name) return this
 return Document(
 id = id,
 pages = pages,
 metadata = metadata?.copy(displayName = name) ?: DocumentMetadata(displayName = name),
 )
 }

 /**
 * 파일 크기를 안전하게 측정합니다
 *
 * `File.length()` 는 파일이 존재하지 않을 시 `0L` 을 반환하지만, 본 헬퍼는 의미를 명시화합니다.
 * - 정상 측정: 실제 바이트 수
 * - 측정 실패 (파일 부재 / I/O 예외): `null` ([LibraryItem.fileSize] 의 "미측정" semantics 유지)
 *
 * # 사용처
 *
 * createDocument / rename / importFromStream / saveDocument 의 인덱스 갱신 직전.
 */
 private fun File.safeLength(): Long? = try {
 if (exists() && isFile) length() else null
 } catch (e: SecurityException) {
 logger.warning(TAG, "SecurityException reading file size: $absolutePath", e)
 null
 }

 private fun nowIsoUtc(): String =
 DateTimeFormatter.ISO_INSTANT.format(Instant.now())

 // ============================================================
 // Import / Export — InputStream / OutputStream 추상화
 // SAF Uri ↔ 스트림 변환(ContentResolver)은 호출자 (Presentation Layer SAF 결선 컴포넌트) 가 맡는다
 // ============================================================

 /**
 * 외부 [InputStream] 의 .typen 데이터를 라이브러리에 Import 합니다.
 *
 * # 단계
 *
 * Import 끼리는 [importMutex] 로 줄 선다 — 동시에 두 Import 가 문서를 메모리에 올리지 않고, 2 의 정리가 다른 Import 의
 * 스테이징 파일을 지우지 않는다. 저장소 잠금([withRepositoryLock])은 6 ~ 9 만 쥔다 — 1 ~ 5 는 이 호출의 스테이징 파일과 그
 * 파일의 열린 문서만 만지므로, 느린 입력을 복사 · 검사하는 동안 편집 저장 · 화면 이탈 flush 가 기다리지 않는다.
 *
 * 1. 남은 스테이징 파일 정리 — 앞선 Import 가 프로세스 종료 등으로 지우지 못한 `cacheDir/typen-import/import-*.typen`
 * 2. 스테이징 복사([copyToStaging]) — 앞부분으로 `.typen` 인지 먼저 보고(아니면 나머지를 읽지 않고 거부), 쓰기 쪽 실패는
 * 공간 부족 · 입출력 예외로 분류, 도중 취소 관측
 * 3. ZIP 검사 게이트([TypenImportInspector]) — 두 ZIP 해석(로컬 헤더 · 중앙 디렉터리)을 실제로 풀어 대조, 선언 크기 정직성,
 * 같은 이름 · 두 ZIP 구현의 판정이 갈리는 이름, 기술 상한(앱이 메모리에 올릴 수 없는 크기)
 * 4. 열기 — `documentRepository.openForOperation(tmpFile.absolutePath)`(단발 연산). manifest 유효성 · 판(2.x · 3.x) · 구조 ·
 * 관계 불변식을 여기서 검사한다
 * 5. 본문 선검증 — 열린 문서의 전 원본을 읽어 manifest 체크섬과 대조(3.x 판은 열기가 본문 항목을 읽지 않는다 — 읽은 원본은
 * 남지 않는다). 실패는 원인대로 문서 예외로 바꾼다([importBodyFailure])
 * 6. [저장소 잠금] 첫 로드 보장 · 취소 확인
 * 7. 새 UUID 발급 + 표시명 결정 + 열린 문서를 `documentRepository.saveDocument` 로 `baseDir/{newId}.typen` 에 현행 형식으로 다시
 * 써서 등재 — 판과 무관하다(옛 판 문서는 이때 현행 형식으로 바뀐다). 원본은 스테이징 컨테이너에서 옮겨 쓴다. manifest 표시명은 항목
 * 표시명이다
 * 8. 항목 발급(생성 · 수정 시각 = 지금, 크기 측정) + 목록 · 인덱스 반영
 * 9. 백그라운드 썸네일 생성 시작 — 4 에서 연 문서(표시명 반영)와 그 저장소의 보유 하나를 넘긴다(생성이 끝날 때 놓는다, 실패는
 * Import 성공에 영향 없음)
 * 10. 스테이징 파일 삭제 (finally — 거부 경로 포함)
 *
 * 2 ~ 5 의 거부는 모두 7 보다 앞이므로 거부된 Import 는 `filesDir/library` 에 아무것도 쓰지 않는다. 7(첫 영속 쓰기)부터 8 의
 * 인덱스 저장까지는 취소 면역으로 완주하고, 그 앞 단계는 취소 가능하다. 이 호출이 저장소의 첫 로드를 맡았다면 6 의 로드가
 * 인덱스를 저장할 수는 있다 — 어느 연산이 첫 로드를 맡아도 일어나는 로드의 쓰기이지 Import 의 쓰기가 아니다.
 *
 * # displayName 우선순위
 *
 * - [displayName] non-null → 그 값 사용 (호출자가 SAF 메타데이터에서 추출)
 * - null → 열린 문서의 metadata 표시명(manifest 표시명의 원본) — 비었거나 공백뿐이면 기본 표시명 생성기
 * ([defaultFileNameGenerator])가 기존 표시명과 겹치지 않게 고른 이름. 스테이징 파일 이름은 쓰지 않는다
 *
 * # 자원 관리
 *
 * 호출자가 [input] 의 close 책임을 가집니다 (use 블록 권장). 본 메서드는 stream 을
 * 끝까지 read 하지만(앞부분이 `.typen` 이 아니면 거기서 멈춘다) 직접 close 하지는 않습니다.
 *
 * # 예외 정책
 *
 * - .typen 형식이 아님 (앞부분 · magic 판정) → [com.starpiece.typen.core.document.exception.InvalidTypenFormatException]
 * - ZIP 손상 · 두 ZIP 해석의 불일치 · 같은 이름 항목 · 본문 항목 손상 → [CorruptedContainerException]
 * - 기술 상한 초과 → [com.starpiece.typen.core.document.exception.InputTooLargeException]
 * - 열기 실패(manifest 누락 · 역직렬화 · 검증 · 버전 비호환) → 문서 저장소의 로드 예외 그대로(대개
 * [com.starpiece.typen.core.document.exception.DeserializationException] — 원인 사슬에 상세)
 * - 공간 부족 → [com.starpiece.typen.core.document.exception.InsufficientStorageException] (스테이징 복사 · 본문 선검증 · 다시 쓰기)
 * - I/O 실패 → 입력 읽기는 `java.io.IOException`, 스테이징 쓰기 · 본문 읽기 · 다시 쓰기는 도메인
 * [com.starpiece.typen.core.document.exception.IOException]
 */
 override suspend fun importFromStream(
 input: InputStream,
 displayName: String?,
 ): LibraryItem = withContext(lockDispatcher) {
 importMutex.withLock {
 // 1. 남은 스테이징 정리 + 새 스테이징 파일 — 블로킹 입출력은 IO 에서
 val tmpFile = withContext(Dispatchers.IO) {
 val stagingDir = importTmpDir()
 purgeStaleStaging(stagingDir)
 File.createTempFile("import-", ".typen", stagingDir)
 }

 try {
 // 2. 스테이징 복사 — 호출자가 연 InputStream 을 받는다(본 Repository 는 ContentResolver 를 쓰지 않는다)
 FileOutputStream(tmpFile).use { out -> copyToStaging(input, out, tmpFile.path, failureClassifier, formatDetector) }

 // 3. ZIP 검사 게이트
 withContext(Dispatchers.IO) { importInspector.inspect(tmpFile) }

 // 4. 열기 — 단발 연산. 연 쪽의 보유는 9 까지 끝나거나 그 사이 실패하면 닫는다 — 썸네일 생성이 쥔 보유가 세션을
 // 연 채 두고, 스테이징 파일을 지운 뒤에도 열린 핸들로 읽는다.
 val opened = documentRepository.openForOperation(tmpFile.absolutePath)
 opened.use { _ ->
 // 5. 본문 선검증
 verifyBodies(opened)

 withRepositoryLock("import") {
 // 6. 첫 로드 보장. 앞 단계(임시 복사 · 검사 · 열기 · 검증)는 취소 가능하며, 그 사이 요청된 취소는 여기서
 // 관측해 아무것도 쓰지 않는다.
 ensureLoadedInternal()
 currentCoroutineContext().ensureActive()

 // 7 · 8. 다시 쓰기(첫 영속 쓰기)부터 인덱스 저장까지는 취소 면역으로 완주한다(ADR-0191) — 본문 파일만
 // 남기고 목록 · 인덱스 등록을 건너뛰지 않게 한다.
 val item = withContext(NonCancellable) {
 val name = displayName
 ?: opened.document.metadata?.displayName?.takeIf { it.isNotBlank() }
 ?: nextDefaultDisplayName()
 val newId = UUID.randomUUID().toString()
 val sourceUri = libraryFiles.getAbsolutePath(libraryFiles.generateLibraryFileName(newId))
 // 판과 무관하게 열린 문서를 현행 형식으로 다시 써서 등재한다 — manifest 표시명 = 항목 표시명
 documentRepository.saveDocument(opened.document.withDisplayName(name), opened.bodies, sourceUri)

 val now = System.currentTimeMillis()
 val imported = LibraryItem(
 id = newId,
 displayName = name,
 sourceUri = sourceUri,
 createdAt = now,
 modifiedAt = now,
 fileSize = File(sourceUri).safeLength(),
 )
 _items.update { it + imported }
 persistIndex(_items.value, "import")
 imported
 }
 logger.debug(TAG, "Imported LibraryItem: id=${item.id}, sourceUri=${item.sourceUri}")

 // 9. 백그라운드 썸네일 생성 시작 — 생성 · 편집 저장과 같이 저장소 잠금 안(시작만), 항목 반영 뒤. 잠금을 놓은 뒤
 // 시작하면 그 사이 같은 항목의 삭제가 끼어들어 지운 항목의 썸네일 생성이 시작될 수 있다.
 thumbnails.launch(item.id, opened.document.withDisplayName(item.displayName), opened.bodies.share())
 item
 }
 }
 } finally {
 // 10. 스테이징 파일 정리
 withContext(NonCancellable + Dispatchers.IO) { deleteStaging(tmpFile) }
 }
 }
 }

 /** Import 끼리 줄 세우는 잠금 — 편집 저장 · flush 는 기다리지 않는다(저장소 잠금의 Main 교착 조건 밖). */
 private val importMutex = Mutex()

 /** 열린 문서의 전 원본을 읽어 검증만 한다(남기지 않는다) — 실패를 원인대로 문서 예외로 바꾼다. */
 private suspend fun verifyBodies(opened: OpenedDocument) {
 try {
 opened.bodies.verify(opened.document.bodyKeys())
 } catch (e: BodyUnavailableException) {
 throw importBodyFailure(e, failureClassifier)
 }
 }

 /**
 * [stagingDir] 에 남은 Import 스테이징 파일(`import-*.typen`)을 지운다 — [importMutex] 안에서만 부른다(그때 진행 중인 다른
 * Import 가 없다). 이미 열린 핸들(앞선 Import 의 썸네일 생성이 쥔 스테이징 세션)은 파일이 지워져도 옛 내용을 읽는다.
 */
 private fun purgeStaleStaging(stagingDir: File) {
 val stale = stagingDir.listFiles { f -> f.name.startsWith("import-") && f.name.endsWith(".typen") } ?: return
 for (file in stale) deleteStaging(file)
 }

 /** 스테이징 파일 하나를 지운다 — 실패는 로그만 남긴다. */
 private fun deleteStaging(file: File) {
 try {
 if (file.exists() && !file.delete()) {
 logger.warning(TAG, "Failed to delete tmp import file: ${file.absolutePath}")
 }
 } catch (e: SecurityException) {
 logger.warning(TAG, "SecurityException deleting tmp import file", e)
 }
 }

 /**
 * 라이브러리 항목을 외부 [OutputStream] 으로 Export 합니다.
 *
 * # 단계
 *
 * 1. itemId 로 인덱스 조회 (mutex 진입은 read-only 단계만)
 * 2. 내부 .typen → [output] 으로 byte stream 복사 (zero-cost)
 * 3. 성공 시 `true`, 실패 시 `false` (실패는 예외로 전파하지 않고 Logcat 으로 디버깅 — 취소는
 * `false` 가 아니라 [CancellationException] 으로 전파한다)
 *
 * # 비원자 복사
 *
 * 본 메서드는 단순 byte copy 다 — [output] 목적지에 대한 원자적 교체를 제공하지 않는다.
 * 복사 도중 실패하면 SAF 대상 파일에 부분 내용이 남을 수 있고, 본 메서드는 그 대상 파일을
 * 정리하지 않는다 — `false` 를 받은 호출자(SAF 결선 컴포넌트)가 대상을 처분한다.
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
 logger.warning(TAG, "Export failed: itemId=$itemId not found in index")
 return false
 }

 // 2. 내부 .typen → 외부 OutputStream 으로 byte stream 복사
 // 호출자가 연 OutputStream 에 쓴다 — 본 Repository 는 ContentResolver 를 쓰지 않는다.
 // 비원자 복사 — 실패 시 대상 파일에 부분 내용이 남을 수 있다(KDoc "비원자 복사").
 return try {
 withContext(Dispatchers.IO) {
 FileInputStream(File(item.sourceUri)).use { input ->
 input.copyTo(output)
 output.flush()
 }
 }
 logger.debug(TAG, "Exported item $itemId to OutputStream")
 true
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 logger.error(TAG, "Export failed: itemId=$itemId", e)
 false
 }
 }

 /**
 * Import tmp 파일 디렉토리. `cacheDir/typen-import/`.
 *
 * typen-tmp ([com.starpiece.typen.files.FileManager.writeAtomic] 의 atomic write tmp) 와 분리하여 디버깅 명확성 확보.
 */
 private fun importTmpDir(): File {
 val dir = File(cacheDir, "typen-import")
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
 * 2. .typen → 문서 열기 ([DocumentRepository.openForOperation] — 단발 연산, 원본을 남기지 않아 내보내기가 페이지마다
 * 그 페이지 원본만 읽는다. 끝나면 닫는다)
 * 3. [PdfExporter.export] 위임 (격리된 RenderingPipeline 으로 벡터 PDF 작성, [output] 직접 전달)
 * 4. 성공 시 `true`, 실패 시 `false` (실패는 예외로 전파하지 않고 취소는 [CancellationException]
 * 으로 전파한다 — [exportToStream] 패턴 1:1)
 *
 * # OutputStream 책임
 *
 * 본 메서드는 호출자가 이미 ContentResolver.openOutputStream 으로 획득한 [output] 을
 * 직접 수신합니다. SAF Uri ↔ OutputStream 변환 책임은 호출자 (Presentation Layer
 * SAF 결선 컴포넌트) 에 있습니다 — PdfExporter 패턴 일관.
 *
 * # exportToStream 와의 차이
 *
 * - [exportToStream]: .typen 바이트 스트림 복사 (zero-cost)
 * - 본 메서드: .typen → Document → PDF 변환 (PdfExporter 가 내보내기마다 격리 조립한
 * 렌더 스택으로 화면과 동등한 벡터 PDF 생성)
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
 logger.warning(TAG, "PDF Export failed: itemId=$itemId not found in index")
 return false
 }

 // 2~3. .typen → Document → PDF (실패는 false — 취소는 그대로 전파)
 // 호출자가 연 OutputStream 에 쓴다 — 본 Repository 는 ContentResolver 를 쓰지 않는다
 return try {
 val result = documentRepository.openForOperation(item.sourceUri).use {
 pdfExporter.export(it.document, it.bodies, output)
 }
 if (result.isSuccess) {
 logger.debug(TAG, "PDF exported: itemId=$itemId")
 true
 } else {
 logger.error(
 TAG,
 "PDF Export failed: itemId=$itemId",
 result.exceptionOrNull(),
 )
 false
 }
 } catch (e: CancellationException) {
 throw e
 } catch (e: Exception) {
 // 문서 열기 / 기타 예외 (DocumentException, IOException 등)
 logger.error(TAG, "PDF Export failed: itemId=$itemId", e)
 false
 }
 }
}
