package com.starpiece.typen.data.library

import com.starpiece.typen.core.document.body.BodyOrigins
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.testing.openDocumentForTest
import com.starpiece.typen.core.layout.LayoutEngineImpl
import com.starpiece.typen.core.layout.ViewportAnchor
import com.starpiece.typen.core.layout.cache.LayoutCacheConfig
import com.starpiece.typen.core.layout.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.core.layout.testing.MockSingleLineBreaker
import com.starpiece.typen.core.layout.testing.MockTextMeasurement
import com.starpiece.typen.files.adapter.local.LocalFileManager
import com.starpiece.typen.core.storage.repository.LocalDocumentRepository
import com.starpiece.typen.core.storage.serializer.OpenMode
import com.starpiece.typen.core.storage.serializer.typen.TypenDocumentSerializer
import com.starpiece.typen.core.storage.serializer.typen.TypenFormat
import com.starpiece.typen.core.storage.testing.FormatDetectorTestFixtures
import com.starpiece.typen.core.storage.testing.ImportFixtureFiles
import com.starpiece.typen.core.storage.testing.deserializeDocument
import com.starpiece.typen.core.storage.testing.serialize
import com.starpiece.typen.core.storage.testing.testTypenSerializer
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.data.library.index.LibraryIndexFile
import com.starpiece.typen.data.library.index.LibraryIndexStore
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.DocumentMetadata
import com.starpiece.typen.core.document.model.EphemeralPage
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.PageSettings
import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.document.model.ParagraphFormat
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.RunId
import com.starpiece.typen.core.document.model.TextFlow
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.core.document.repository.DocumentRepository
import com.starpiece.typen.core.document.validation.DocumentValidator
import com.starpiece.typen.core.document.exception.CorruptedContainerException
import com.starpiece.typen.core.document.exception.DeserializationException
import com.starpiece.typen.core.document.exception.FileNotFoundException
import com.starpiece.typen.core.document.exception.InputTooLargeException
import com.starpiece.typen.core.document.exception.InvalidTypenFormatException
import com.starpiece.typen.domain.export.PdfExporter
import com.starpiece.typen.domain.library.fixtures.InMemoryPageFlowAxisStore
import com.starpiece.typen.domain.library.fixtures.InMemoryViewportAnchorStore
import com.starpiece.typen.domain.library.model.LibraryItem
import com.starpiece.typen.domain.library.model.SaveFailureKind
import com.starpiece.typen.domain.library.model.SaveFailureReason
import com.starpiece.typen.domain.library.naming.DefaultFileNameGenerator
import com.starpiece.typen.domain.library.naming.DefaultFileNameGeneratorImpl
import com.starpiece.typen.domain.library.repository.NoOpSaveFailureStore
import com.starpiece.typen.domain.library.repository.RecoverySnapshotMeta
import com.starpiece.typen.domain.library.repository.RecoverySnapshotStore
import com.starpiece.typen.domain.library.repository.SaveDocumentOutcome
import com.starpiece.typen.domain.library.repository.SaveFailureRecord
import com.starpiece.typen.domain.library.repository.SaveFailureStore
import com.starpiece.typen.domain.library.repository.ViewportAnchorStore
import com.starpiece.typen.domain.library.thumbnail.ThumbnailGenerator
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import com.starpiece.typen.export
import com.starpiece.typen.generate
import com.starpiece.typen.record
import com.starpiece.typen.saveDocument
import com.starpiece.typen.core.document.body.BodyLookup
import com.starpiece.typen.core.document.repository.OpenedDocument
import com.starpiece.typen.core.document.body.MemoryBodyStore
import com.starpiece.typen.core.layout.testing.TestFormulaFonts
import com.starpiece.typen.files.adapter.local.AndroidStorageFailureClassifier
import com.starpiece.typen.testing.testFileManager
import com.starpiece.typen.testing.testLibraryFiles
import com.starpiece.typen.core.storage.serializer.typen.ContainerCodecs
import com.starpiece.typen.core.storage.serializer.typen.DefaultFormatDetector
import com.starpiece.typen.core.storage.serializer.typen.DefaultTypenImportInspector
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * [LocalLibraryRepository] 단위 테스트
 *
 * # 검증 시나리오 (T1~T12)
 *
 * - **T1**: createDocument → 파일 생성 + observeAll Flow에 항목 추가
 * - **T2**: observeAll Flow emit 검증 (구독 즉시 현재 값 emit)
 * - **T3**: get(id) → 정확한 LibraryItem
 * - **T4**: get(잘못된 id) → null
 * - **T5**: delete(id) → 파일 삭제 + 인덱스 갱신
 * - **T6**: rename(id) → displayName + modifiedAt 갱신
 * - **T7**: 다중 문서 생성/삭제 라운드트립
 * - **T9**: rename(존재하지 않는 id) → false
 * - **T10**: createDocument 시 saveDocument 실패 → 인덱스에 추가되지 않음
 * - **T11**: delete(존재하지 않는 id) → false
 * - **T12**: delete(이미 파일이 삭제된 경우) → true (멱등성)
 *
 * # 영속화 검증 시나리오 (T13~T20)
 *
 * - **T13**: createDocument 후 디스크 인덱스 파일 존재 + 항목 포함
 * - **T14**: 재시작 시뮬레이션 (Repository 재생성) → 이전 항목 복원
 * - **T15**: 손상 인덱스 → 빈 인덱스 + scan 자가 복구
 * - **T16**: Missing 파일 자동 제거 (인덱스 O, 디스크 X)
 * - **T17**: Orphan 파일 자동 추가 (디스크 O, 인덱스 X)
 * - **T18**: displayName 복구 (manifest)
 * - **T19**: rename 시 manifest + 인덱스 동시 갱신
 * - **T20**: 동시성 (Mutex) — 여러 createDocument 병렬
 *
 * # Mock 전략
 *
 * - [LocalFileManager]: 실제 인스턴스 (Robolectric Context)
 * - [TypenDocumentSerializer]: 실제 인스턴스 (manifest displayName 검증 위해)
 * - [DocumentRepository]: 실제 [com.starpiece.typen.core.storage.repository.LocalDocumentRepository] 또는 MockK
 * - T1~T12 호환을 위해 MockK 유지하되, .typen serialize 호출은 별도 처리
 * - [LibraryIndexStore]: 실제 인스턴스
 * - [CoroutineScope]: `CoroutineScope(SupervisorJob() + Dispatchers.IO)` (테스트용)
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class LocalLibraryRepositoryTest : BaseTest() {

 private lateinit var fileManager: LocalFileManager
 private lateinit var documentRepository: DocumentRepository
 private lateinit var typenSerializer: TypenDocumentSerializer

 /** 스테이징 파일을 실제로 여는 문서 저장소 — Import 의 열기만 이쪽으로 보낸다(setUp). */
 private lateinit var realDocumentRepository: LocalDocumentRepository
 private lateinit var indexStore: LibraryIndexStore
 private lateinit var applicationScope: CoroutineScope
 private lateinit var thumbnailGenerator: ThumbnailGenerator
 private lateinit var defaultFileNameGenerator: DefaultFileNameGenerator
 private lateinit var pdfExporter: PdfExporter
 private lateinit var saveFailureStore: SaveFailureStore
 private lateinit var recoverySnapshotStore: RecoverySnapshotStore
 private lateinit var viewportAnchorStore: ViewportAnchorStore
 private lateinit var repository: LocalLibraryRepository

 /**
  * 썸네일 생성 코루틴의 결정화된 디스패처 — 이 클래스 인스턴스(JUnit4: 테스트 메서드당 1개)
  * 전용 [kotlinx.coroutines.test.TestCoroutineScheduler] 를 소유한다.
  *
  * 주입 대상은 썸네일 생성을 실제로 launch 하는 인스턴스다 — [repository](주 인스턴스),
  * 순서 검증용 `orderingRepo`, purge 격리 검증용 LLR-PURGE-1~3·5 의 `newRepo` 4곳(각자
  * 격리 디렉터리를 쓰되 결정화를 위해 동일 [testDispatcher] 공유)
  * 총 6곳이다. 재시작·인덱스 자가 복구만 관측하고 썸네일을 launch 하지 않는 그 외
  * `newRepo` 계열(예: LLR-IDX-1)은 주입하지 않는다.
  *
  * 진짜 동시성(real thread race)을 검증하는 테스트(T25 `raceRepo` / LLR-S3-1a
  * `serializingRepo` / LLR-ET-4 `delayedRepo` / LLR-ET-6 `burstRepo` /
  * LLR-PURGE-4 `newRepo`)도 의도적으로 기본값(`Dispatchers.Default`, 실 스레드)을
  * 유지해 주입하지 않는다.
  *
  * 결정성의 1차 근거는 여전히 [LocalLibraryRepository.awaitThumbnailIdle] 의 실완료 join 이다 —
  * `applicationScope` 자체가 `Dispatchers.IO` 이고 하위 계층([LibraryIndexStore.save] 등)에
  * 하드코딩된 `withContext(Dispatchers.IO)` 가 잔존해 가상 시간이 전체 경로를 지배하지 않기
  * 때문이다. 본 디스패처 주입은 launch 시작 시점의 스레드·순서만 결정화한다.
  */
 private val testDispatcher = StandardTestDispatcher()

 /**
  * 가짜 ThumbnailGenerator 가 생성을 시도한 출력 파일 목록.
  *
  * [thumbnailGenerator] 를 공유하는 모든 repository 인스턴스([repository] / `orderingRepo` /
  * LLR-PURGE-4 `newRepo` 등)가 이 리스트에 기록한다. 대부분은 [testDispatcher] 단일
  * 스케줄러 위에서 실행되지만 LLR-PURGE-4 처럼 실 스레드(`Dispatchers.Default`)로
  * 생성하는 인스턴스도 있어 동기화 리스트(`synchronizedList`)로 방어한다.
  */
 private val generatedThumbnailFiles: MutableList<File> =
 java.util.Collections.synchronizedList(mutableListOf())

 /** 가짜 ThumbnailGenerator 가 반환할 결과 (true=성공, false=실패). 기본 true. */
 private var thumbnailGenerateResult: Boolean = true

 @Before
 fun setup() {
 try {
 stopKoin()
 } catch (e: Exception) {
 // Koin 미시작 시 무시
 }

 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 fileManager = testFileManager(context)
 typenSerializer = testTypenSerializer()
 realDocumentRepository = LocalDocumentRepository(fileManager, typenSerializer)
 documentRepository = mockk(relaxed = true)

 // 기본 mock: createDocument → 빈 Document 반환
 coEvery { documentRepository.createDocument() } returns Document.createEmpty()
 // 이름 변경 · 썸네일 확보 · PDF 는 단발 연산으로 연다 → 빈 Document
 coEvery { documentRepository.openForOperation(any()) } returns OpenedDocument(Document.createEmpty(), MemoryBodyStore())
 // Import 는 스테이징 파일(cacheDir/typen-import/)을 실제로 연다 — 표시명 폴백(문서 metadata) · 다시 쓰기가 가져온 문서를
 // 쓰므로, 빈 Document 를 돌려주면 Import 가 입력과 무관한 문서를 등재해 가드가 입력을 보지 않는다.
 coEvery { documentRepository.openForOperation(match { it.contains("${File.separator}typen-import${File.separator}") }) } coAnswers {
 realDocumentRepository.openForOperation(firstArg())
 }
 // LocalLibraryRepository.createDocument / rename 이
 // 더 이상 typenSerializer 직접 호출하지 않고 documentRepository.saveDocument 에 위임.
 // 본 mock 은 production LocalDocumentRepository.saveDocument 와 동등한 동작을 제공
 // (표시명 인자 없는 TypenDocumentSerializer 호출 → manifest.displayName SSoT 영속화). T15 / T18 /
 // T19 의 .typen scan-based 자가 복구가 정상 동작합니다.
 coEvery { documentRepository.saveDocument(any(), any(), any()) } answers {
 val doc = firstArg<Document>()
 val path = thirdArg<String>()
 File(path).outputStream().use { os ->
 typenSerializer.serialize(doc, secondArg(), os)
 }
 }
 // deleteDocument는 실제로 파일을 삭제
 coEvery { documentRepository.deleteDocument(any()) } answers {
 val path = firstArg<String>()
 val file = File(path)
 if (!file.exists()) throw FileNotFoundException("File not found: $path")
 file.delete()
 }

 val indexJson = Json {
 prettyPrint = true
 ignoreUnknownKeys = true
 encodeDefaults = true
 }
 val manifestJson = Json {
 prettyPrint = false
 ignoreUnknownKeys = true
 encodeDefaults = true
 }
 // saveFailureJson 동형 — 소형 단일 레코드 payload 용 (production DataModule 결선과 동일 구성).
 val recoverySnapshotJson = Json {
 prettyPrint = false
 ignoreUnknownKeys = true
 encodeDefaults = true
 }

 // 라이브러리 baseDir 미리 생성 (테스트 baseDirProvider 와 일치)
 val baseDir = File(testLibraryFiles().getDefaultDirectory())
 baseDir.mkdirs()

 indexStore = LibraryIndexStore(
 fileManager = fileManager,
 json = indexJson,
 manifestJson = manifestJson,
 baseDirProvider = { baseDir }
 )
 applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

 // 기본값 없이 명시 주입으로 전환 — 프로덕션 결선과 동형(§2.10/§2.11).
 saveFailureStore = NoOpSaveFailureStore
 recoverySnapshotStore = SidecarRecoverySnapshotStore(
 fileManager = fileManager,
 serializer = typenSerializer,
 json = recoverySnapshotJson,
 baseDirProvider = { baseDir },
 mainFileNameProvider = testLibraryFiles()::generateLibraryFileName,
 )
 viewportAnchorStore = InMemoryViewportAnchorStore()

 // 썸네일 의존성 — 비트맵 없이 빈 .webp 파일만 생성하는 fake
 generatedThumbnailFiles.clear()
 thumbnailGenerateResult = true
 thumbnailGenerator = object : ThumbnailGenerator {
 override suspend fun generate(document: Document, bodies: BodyLookup, outputFile: File): Boolean {
 generatedThumbnailFiles.add(outputFile)
 return if (thumbnailGenerateResult) {
 outputFile.parentFile?.mkdirs()
 outputFile.writeBytes(byteArrayOf(0x52, 0x49, 0x46, 0x46)) // RIFF magic prefix
 true
 } else {
 false
 }
 }
 }

 // D5: DefaultFileNameGenerator 의존성 주입
 defaultFileNameGenerator = DefaultFileNameGeneratorImpl()

 // PdfExporter mock — LR-1~3 에서 기본 success.
 // 개별 테스트가 필요 시 coEvery 로 재정의합니다.
 pdfExporter = mockk(relaxed = true) {
 coEvery { export(any(), any(), any()) } returns Result.success(Unit)
 }

 repository = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 indexStore = indexStore,
 applicationScope = applicationScope,
 thumbnailGenerator = thumbnailGenerator,
 cacheDir = context.cacheDir,
 defaultFileNameGenerator = defaultFileNameGenerator,
 pdfExporter = pdfExporter,
 saveFailureStore = saveFailureStore,
 recoverySnapshotStore = recoverySnapshotStore,
 viewportAnchorStore = viewportAnchorStore,
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 thumbnailDispatcher = testDispatcher,
 lockDispatcher = testDispatcher,
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )
 }

 @After
 fun cleanup() {
 applicationScope.cancel()
 try {
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val externalDir = context.getExternalFilesDir(null)?.parentFile
 externalDir?.listFiles()?.forEach {
 if (it.isDirectory) it.deleteRecursively()
 }
 File(context.filesDir, "library").deleteRecursively()
 // 썸네일 cacheDir 정리
 File(context.cacheDir, "library").deleteRecursively()
 // purge 계열이 만든 격리 cacheDir 정리 (실행마다 누적 방지)
 context.cacheDir.listFiles()?.forEach {
 if (it.isDirectory && it.name.startsWith("purge-test-")) it.deleteRecursively()
 }
 } catch (e: Exception) {
 // 정리 실패 무시
 }
 }

 private fun indexFilePath(): File {
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 return File(File(context.filesDir, "library"), "library_index.json")
 }

 /**
 * 빈 Document 에 [displayName] 을 metadata 로 사전 반영한 뒤 표시명 인자 없는 `serialize` 로
 * .typen 직렬화한 결과를 [target] 에 작성합니다
 *
 * 표시명 인자 없는 API 정합 — 2-arg `serialize(doc, out, displayName)` 폐기에 따라
 * 본 헬퍼는 외부 .typen 파일 시뮬레이션 (T17 orphan / T34 orphan / T26~ external import)
 * 의 단일 작성 진입점입니다 (DRY).
 */
 private fun writeTypenWithDisplayName(target: File, displayName: String) {
 val doc = Document(
 id = Document.createEmpty().id,
 pages = Document.createEmpty().pages,
 metadata = DocumentMetadata(displayName = displayName),
 )
 target.outputStream().use { os ->
 typenSerializer.serialize(doc, os)
 }
 }

 /**
 * mimetype 내용이 [TypenFormat.MIME_TYPE] 과 다르면서 manifest.json 을 동봉한 .typen ZIP.
 *
 * Import 검사 게이트의 magic 판정이 열기(manifest 해석)보다 먼저 실행됨을 검증하는
 * fixture — manifest.json 이 존재해도 mismatch 판정이 우선 거부한다 (T-R2).
 */
 private fun createMismatchedMimetypeWithManifestBytes(actualMime: String): ByteArray {
 val baos = ByteArrayOutputStream()
 ZipOutputStream(baos).use { zos ->
 val mimeBytes = actualMime.toByteArray(Charsets.UTF_8)
 val mimeEntry = ZipEntry(TypenFormat.MIMETYPE_ENTRY_NAME).apply {
 method = ZipEntry.STORED
 size = mimeBytes.size.toLong()
 compressedSize = mimeBytes.size.toLong()
 crc = CRC32().apply { update(mimeBytes) }.value
 }
 zos.putNextEntry(mimeEntry)
 zos.write(mimeBytes)
 zos.closeEntry()

 zos.putNextEntry(ZipEntry(TypenFormat.MANIFEST_ENTRY_NAME))
 zos.write("{}".toByteArray(Charsets.UTF_8))
 zos.closeEntry()
 }
 return baos.toByteArray()
 }

 /**
 * 정상 mimetype + 정상(빈 parts) manifest.json + 지정 document.json 내용을 가진 .typen ZIP.
 *
 * manifest.parts 가 비어 있어 체크섬 검증을 통과하므로, [documentJsonContent] 만으로
 * 열기(document.json 해석)의 성공/실패를 가른다 (T-R5).
 */
 private fun createTypenBytesWithDocumentJson(documentJsonContent: String): ByteArray {
 val baos = ByteArrayOutputStream()
 ZipOutputStream(baos).use { zos ->
 val mimeBytes = TypenFormat.MIME_TYPE.toByteArray(Charsets.UTF_8)
 val mimeEntry = ZipEntry(TypenFormat.MIMETYPE_ENTRY_NAME).apply {
 method = ZipEntry.STORED
 size = mimeBytes.size.toLong()
 compressedSize = mimeBytes.size.toLong()
 crc = CRC32().apply { update(mimeBytes) }.value
 }
 zos.putNextEntry(mimeEntry)
 zos.write(mimeBytes)
 zos.closeEntry()

 // 2.x 컨테이너 — 체크섬 part 없이 document.json 을 바로 해석하는 2.x reader 의 본문 게이트를 본다.
 zos.putNextEntry(ZipEntry(TypenFormat.MANIFEST_ENTRY_NAME))
 zos.write("""{"formatVersion":"2.7"}""".toByteArray(Charsets.UTF_8))
 zos.closeEntry()

 zos.putNextEntry(ZipEntry(TypenFormat.DOCUMENT_ENTRY_NAME))
 zos.write(documentJsonContent.toByteArray(Charsets.UTF_8))
 zos.closeEntry()
 }
 return baos.toByteArray()
 }

 // ================================================================
 // 시나리오 (T1~T12) — 영속화 변경 후에도 동일 동작
 // ================================================================

 /** T1: createDocument → 파일 생성 + observeAll Flow에 항목 추가 */
 @Test
 fun createDocument_createsFileAndAddsToFlow() = runTest(testDispatcher) {
 val item = repository.createDocument()

 assertThat(item.id).isNotEmpty()
 assertThat(item.displayName).isNotEmpty()
 assertThat(item.sourceUri).endsWith(".typen")
 assertThat(item.createdAt).isAtLeast(0L)
 assertThat(item.modifiedAt).isEqualTo(item.createdAt)
 // createDocument 반환 시점에는 썸네일 미생성 (async launch)
 assertThat(item.thumbnailUpdatedAt).isNull()

 // 디스크 파일 존재
 assertThat(File(item.sourceUri).exists()).isTrue()

 // observeAll Flow 추가 (id/sourceUri 기준 비교 — 썸네일 비동기 갱신과 race 회피)
 val items = repository.observeAll().first()
 assertThat(items).hasSize(1)
 assertThat(items.first().id).isEqualTo(item.id)
 assertThat(items.first().sourceUri).isEqualTo(item.sourceUri)
 assertThat(items.first().displayName).isEqualTo(item.displayName)

 // fileName = "{uuid}.typen" 검증
 assertThat(File(item.sourceUri).name).isEqualTo("${item.id}${TypenFormat.EXTENSION_WITH_DOT}")
 }

 /** T2: observeAll Flow emit 검증 */
 @Test
 fun observeAll_emitsCurrentValueImmediately() = runTest(testDispatcher) {
 val emptyList = repository.observeAll().first()
 assertThat(emptyList).isEmpty()

 val item = repository.createDocument()
 val updatedList = repository.observeAll().first()
 assertThat(updatedList).hasSize(1)
 assertThat(updatedList.first().id).isEqualTo(item.id)
 }

 /** T3: get(id) → 정확한 LibraryItem 반환 */
 @Test
 fun get_returnsCorrectItem() = runTest(testDispatcher) {
 val created = repository.createDocument(displayName = "테스트 문서")

 val retrieved = repository.get(created.id)

 // 썸네일 비동기 갱신 race 회피 — 핵심 필드만 검증
 assertThat(retrieved).isNotNull()
 assertThat(retrieved!!.id).isEqualTo(created.id)
 assertThat(retrieved.sourceUri).isEqualTo(created.sourceUri)
 assertThat(retrieved.displayName).isEqualTo("테스트 문서")
 }

 /** T4: get(잘못된 id) → null 반환 */
 @Test
 fun get_returnsNullForUnknownId() = runTest(testDispatcher) {
 repository.createDocument()

 val retrieved = repository.get("non-existent-uuid")

 assertThat(retrieved).isNull()
 }

 /** T5: delete(id) → 파일 삭제 + 인덱스 갱신 */
 @Test
 fun delete_removesFileAndItem() = runTest(testDispatcher) {
 val item = repository.createDocument()
 assertThat(File(item.sourceUri).exists()).isTrue()

 val result = repository.delete(item.id)

 assertThat(result).isTrue()
 assertThat(File(item.sourceUri).exists()).isFalse()
 assertThat(repository.observeAll().first()).isEmpty()
 coVerify(exactly = 1) { documentRepository.deleteDocument(eq(item.sourceUri)) }
 }

 /** T11: delete(존재하지 않는 id) → false */
 @Test
 fun delete_returnsFalseForUnknownId() = runTest(testDispatcher) {
 val item = repository.createDocument()

 val result = repository.delete("non-existent-uuid")

 assertThat(result).isFalse()
 assertThat(repository.observeAll().first()).hasSize(1)
 assertThat(File(item.sourceUri).exists()).isTrue()
 }

 /** T12: delete(이미 파일이 삭제된 경우) → true (멱등성) */
 @Test
 fun delete_returnsTrueWhenFileAlreadyDeleted() = runTest(testDispatcher) {
 val item = repository.createDocument()

 File(item.sourceUri).delete()
 assertThat(File(item.sourceUri).exists()).isFalse()

 val result = repository.delete(item.id)

 assertThat(result).isTrue()
 assertThat(repository.observeAll().first()).isEmpty()
 }

 /**
 * T-AC3-2 (delete 훅): delete(id) → [SaveFailureStore.clear] 와
 * [RecoverySnapshotStore.clear] 가 나란히 호출된다 (orphan 마커·사이드카 방지).
 */
 @Test
 fun delete_clearsSaveFailureMarkerAndRecoverySnapshotViaHook() = runTest(testDispatcher) {
 val mockSaveFailureStore: SaveFailureStore = mockk(relaxed = true)
 val mockRecoverySnapshotStore: RecoverySnapshotStore = mockk(relaxed = true)
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val repoWithStore = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 indexStore = indexStore,
 applicationScope = applicationScope,
 thumbnailGenerator = thumbnailGenerator,
 cacheDir = context.cacheDir,
 defaultFileNameGenerator = defaultFileNameGenerator,
 pdfExporter = pdfExporter,
 saveFailureStore = mockSaveFailureStore,
 recoverySnapshotStore = mockRecoverySnapshotStore,
 viewportAnchorStore = viewportAnchorStore,
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 thumbnailDispatcher = testDispatcher,
 lockDispatcher = testDispatcher,
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )

 val item = repoWithStore.createDocument()

 val result = repoWithStore.delete(item.id)

 assertThat(result).isTrue()
 coVerify(exactly = 1) { mockSaveFailureStore.clear(item.id) }
 coVerify(exactly = 1) { mockRecoverySnapshotStore.clear(item.id) }
 }

 /**
 * T-AC3-2 (reconcile Missing 훅 — P7 공백 해소, guard-first): 인덱스에는 있으나 디스크
 * 파일이 사라진(Missing) 항목이 reconcile 로 제거될 때, 그 항목의 저장 실패 마커와
 * 복구 스냅샷도 함께 소거된다 — [delete] 훅만 있고 Missing reconcile 경로에는 정리
 * 훅이 없던 기존 공백(P7)의 해소.
 *
 * 인덱스에 남아 생존하는 항목의 정리 훅은 호출되지 않는다(음성 축) — 로드마다 도는
 * reconcile 이 생존 항목의 유일 온전본까지 지우지 않음을 함께 고정한다.
 *
 * # pre-fix RED 관측
 *
 * production 코드([LocalLibraryRepository.reconcileWithFileSystem]) 안, Missing 판정 뒤의
 * `.forEach { clearItemSidecars(it) }` 호출 1줄을 `.forEach { }` 로 임시 치환한 채 본
 * 테스트만 단독 실행하면 두 `coVerify` 가 모두 실패했다 — Missing 제거 경로가 두 저장소의
 * 정리 훅을 전혀 호출하지 않는 공백을 실측했다. 그 줄을 복원한 현재 상태는 GREEN 이다.
 * (재현 절차 앵커는 라인 번호가 아니라 함수명으로 지목한다 — 같은 함수 안 앞선 편집이 줄
 * 번호를 밀어내는 드리프트를 피한다.)
 */
 @Test
 fun reconcile_missingItem_clearsSaveFailureMarkerAndRecoverySnapshot() = runTest(testDispatcher) {
 val mockSaveFailureStore: SaveFailureStore = mockk(relaxed = true)
 val mockRecoverySnapshotStore: RecoverySnapshotStore = mockk(relaxed = true)
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()

 val missingItem = repository.createDocument(displayName = "Missing 대상")
 val liveItem = repository.createDocument(displayName = "생존 항목")
 File(missingItem.sourceUri).delete()
 assertThat(File(missingItem.sourceUri).exists()).isFalse()
 assertThat(File(liveItem.sourceUri).exists()).isTrue()

 // 새 Repository 로 재시작 시뮬레이션 → 로드가 reconcileWithFileSystem 을 경유한다.
 val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
 val newRepo = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 indexStore = indexStore,
 applicationScope = newScope,
 thumbnailGenerator = thumbnailGenerator,
 cacheDir = context.cacheDir,
 defaultFileNameGenerator = defaultFileNameGenerator,
 pdfExporter = pdfExporter,
 saveFailureStore = mockSaveFailureStore,
 recoverySnapshotStore = mockRecoverySnapshotStore,
 viewportAnchorStore = viewportAnchorStore,
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )

 // get() 이 ensureLoaded 를 join 하므로 reconcile(Missing 제거 포함) 완료가 보장된다.
 assertThat(newRepo.get(missingItem.id)).isNull()
 assertThat(newRepo.get(liveItem.id)).isNotNull()

 coVerify(exactly = 1) { mockSaveFailureStore.clear(missingItem.id) }
 coVerify(exactly = 1) { mockRecoverySnapshotStore.clear(missingItem.id) }
 // 생존 항목은 Missing 이 아니므로 정리 훅이 호출되지 않는다(음성 축) —
 // filterNot { it in survivedIds } 를 제거해 전량 clear 하는 오구현을 잡는다.
 coVerify(exactly = 0) { mockSaveFailureStore.clear(liveItem.id) }
 coVerify(exactly = 0) { mockRecoverySnapshotStore.clear(liveItem.id) }
 newScope.cancel()
 }

 /**
 * T-R2e (AutoSaveController 성공 소거 사슬과 동형인 Data 계층 처분):
 * [LocalLibraryRepository.clearItemSidecars] 가 `delete` 훅 경로에서 취소 요청 중에도 세
 * 저장소 clear 모두 완주한다. 첫 clear(마커)의
 * 협조적 취소 지점에 취소를 주입한다 — `mockk(relaxed = true)` 는 정지점이 없어 취소가
 * 착지할 수 없으므로(vacuous green) 협조형 fake 가 필수다(위 두 relaxed mockk 케이스는
 * 그대로 존치한다).
 *
 * # pre-fix RED
 *
 * `clearItemSidecars` 를 `withContext(NonCancellable)` 로 감싸기 전에는 첫 clear 안의
 * 취소 착지가 나머지 clear 를 건너뛰게 만든다 — 그 감싸기를 제거한 채 본 테스트만 단독
 * 실행하면 `recordingRecoveryStore.clearCalls` · `recordingViewportAnchorStore.clearCalls`
 * 단언이 모두 실패한다. 감싸기를 복원한 현재 상태는 GREEN 이다.
 */
 @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
 @Test
 fun clearItemSidecars_cancellationDuringFirstClear_stillReachesRemainingStores() =
 runTest(testDispatcher) {
 val gate = CompletableDeferred<Unit>()
 val gatedSaveFailureStore = GatedSaveFailureStore(gate)
 val recordingRecoveryStore = RecordingRecoverySnapshotStore()
 val recordingViewportAnchorStore = RecordingViewportAnchorStore()
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val repoWithStore = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 indexStore = indexStore,
 applicationScope = applicationScope,
 thumbnailGenerator = thumbnailGenerator,
 cacheDir = context.cacheDir,
 defaultFileNameGenerator = defaultFileNameGenerator,
 pdfExporter = pdfExporter,
 saveFailureStore = gatedSaveFailureStore,
 recoverySnapshotStore = recordingRecoveryStore,
 viewportAnchorStore = recordingViewportAnchorStore,
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 thumbnailDispatcher = testDispatcher,
 lockDispatcher = testDispatcher,
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )
 val item = repoWithStore.createDocument()
 repoWithStore.awaitThumbnailIdle() // 생성 직후 백그라운드 썸네일 job 을 실완료 join 으로 정착 — delete 의 mutex 획득이 그 잔여와 경합하지 않게 한다.

 val job = launch { repoWithStore.delete(item.id) }
 runCurrent() // delete 훅 → clearItemSidecars → 첫 clear(마커) 진입 → gate 대기

 assertThat(gatedSaveFailureStore.clearCalls).containsExactly(item.id)
 job.cancel()
 runCurrent()
 gate.complete(Unit)
 job.join()

 assertThat(job.isCancelled).isTrue()
 assertThat(recordingRecoveryStore.clearCalls).containsExactly(item.id)
 assertThat(recordingViewportAnchorStore.clearCalls).containsExactly(item.id)
 }

 /**
 * T-AC3-2 (purgeOrphans sweep — 2 축): 로드 경로마다 도는 orphan sweep 이 (양성) 인덱스
 * 밖 itemId 의 복구 스냅샷을 소거하고, (음성) 인덱스 안 생존 itemId 의 복구 스냅샷은
 * sweep 후에도 존재 + 바이트 불변으로 보존한다. 음성 축이 없으면 `liveItemIds` 가 비거나
 * 조건이 반전돼도 GREEN 인 채로 생존 항목의 유일 온전본을 전량 삭제하는 구현이 통과한다.
 */
 @Test
 fun performLoadAndReconcile_purgesOrphanRecoverySnapshot_preservesLiveItemSnapshot() =
 runTest(testDispatcher) {
 val liveItem = repository.createDocument(displayName = "생존 항목")
 val orphanId = "550e8400-e29b-41d4-a716-446655440abc"

 // 생존 항목 사이드카 기록 — 인덱스에 존재하는 itemId.
 recoverySnapshotStore.record(
 itemId = liveItem.id,
 document = Document.createEmpty(),
 failedAt = 1L,
 reason = SaveFailureReason(SaveFailureKind.INTERNAL, null),
 )
 // orphan 사이드카 기록 — 대상 itemId 는 인덱스에 없다.
 recoverySnapshotStore.record(
 itemId = orphanId,
 document = Document.createEmpty(),
 failedAt = 2L,
 reason = SaveFailureReason(SaveFailureKind.INTERNAL, null),
 )

 val baseDir = File(testLibraryFiles().getDefaultDirectory())
 val recoveryDir = File(baseDir, "recovery")
 val livePayload = File(recoveryDir, "${liveItem.id}.typen.recovery")
 val liveMeta = File(recoveryDir, "${liveItem.id}.typen.recovery-meta")
 val orphanPayload = File(recoveryDir, "$orphanId.typen.recovery")
 val orphanMeta = File(recoveryDir, "$orphanId.typen.recovery-meta")
 assertThat(livePayload.exists()).isTrue()
 assertThat(orphanPayload.exists()).isTrue()
 val livePayloadBytesBefore = livePayload.readBytes()
 val liveMetaBytesBefore = liveMeta.readBytes()

 // 새 Repository 로 재시작 시뮬레이션 → 로드 경로가 purgeOrphans sweep 을 태운다.
 val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
 val newRepo = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 indexStore = indexStore,
 applicationScope = newScope,
 thumbnailGenerator = thumbnailGenerator,
 cacheDir = ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir,
 defaultFileNameGenerator = defaultFileNameGenerator,
 pdfExporter = pdfExporter,
 saveFailureStore = saveFailureStore,
 recoverySnapshotStore = recoverySnapshotStore,
 viewportAnchorStore = viewportAnchorStore,
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )
 // get() 이 ensureLoaded 를 join 하므로 sweep 완료가 보장된다.
 newRepo.get(liveItem.id)

 // (양성) orphan 소거
 assertThat(orphanPayload.exists()).isFalse()
 assertThat(orphanMeta.exists()).isFalse()

 // (음성) 생존 항목 사이드카는 존재 + 바이트 불변
 assertThat(livePayload.exists()).isTrue()
 assertThat(liveMeta.exists()).isTrue()
 assertThat(livePayload.readBytes()).isEqualTo(livePayloadBytesBefore)
 assertThat(liveMeta.readBytes()).isEqualTo(liveMetaBytesBefore)

 newScope.cancel()
 }

 /**
 * [performLoadAndReconcile] 의 sweep 가드 — 로드 결과 인덱스가 빈 상태(생존 항목
 * 0개)면 [RecoverySnapshotStore.purgeOrphans] 를 호출하지 않는다. sweep 은 인덱스를
 * 유일 진실로 삼으므로, 인덱스 로드/재구성이 일시적 IO 이상으로 빈 결과를 준
 * 상황에서도 그대로 발화하면 실제로는 살아 있는 항목의 최후 방어선(복구 스냅샷)까지
 * 전량 orphan 으로 오판해 지울 수 있다.
 */
 @Test
 fun performLoadAndReconcile_skipsRecoverySnapshotSweep_whenIndexIsEmpty() = runTest(testDispatcher) {
 val mockRecoverySnapshotStore: RecoverySnapshotStore = mockk(relaxed = true)
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()

 // 문서를 하나도 만들지 않은 빈 라이브러리 — reconciled.items 가 구조적으로 0개다.
 val repoWithEmptyIndex = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 indexStore = indexStore,
 applicationScope = applicationScope,
 thumbnailGenerator = thumbnailGenerator,
 cacheDir = context.cacheDir,
 defaultFileNameGenerator = defaultFileNameGenerator,
 pdfExporter = pdfExporter,
 saveFailureStore = saveFailureStore,
 recoverySnapshotStore = mockRecoverySnapshotStore,
 viewportAnchorStore = viewportAnchorStore,
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 thumbnailDispatcher = testDispatcher,
 lockDispatcher = testDispatcher,
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )

 // get() 이 ensureLoaded 를 join 하므로 performLoadAndReconcile 완료가 보장된다.
 repoWithEmptyIndex.get("아무-id")

 coVerify(exactly = 0) { mockRecoverySnapshotStore.purgeOrphans(any()) }
 }

 /**
 * 자가 복구(reconcileWithFileSystem) 가 저장 실패 마커를 orphan 문서로 흡수하지 않는다.
 *
 * `filesDir/library` 를 listFiles 로 훑는 경로는 LibraryIndexStore.rebuildFromScan 과
 * LocalLibraryRepository.reconcileWithFileSystem 두 곳이다. 마커 파일명이 `.typen` 으로
 * 끝나지 않는다는 성질이 두 경로 모두에서 필터되는지를 각각 고정한다 — 후자의 필터가
 * 느슨해지면 마커가 LibraryItem 으로 흡수돼 라이브러리 목록을 오염시킨다.
 */
 @Test
 fun reconcile_doesNotAbsorbSaveFailureMarkerAsOrphanItem() = runTest(testDispatcher) {
 val seeded = repository.createDocument(displayName = "정상 문서")
 // 배경 썸네일 Job 의 indexStore.save 를 소진시킨 뒤 마커를 놓는다 (T15 선례와 동일).
 repository.awaitThumbnailIdle()

 val baseDir = File(testLibraryFiles().getDefaultDirectory())
 val markerFile = File(baseDir, "${seeded.id}.typen.savefail")
 markerFile.writeText("""{"failedAt":1,"reason":"disk full"}""", Charsets.UTF_8)

 // 새 repository 인스턴스로 재시작 시뮬레이션 → 로드가 reconcileWithFileSystem 을 경유한다.
 val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
 val reloaded = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 saveFailureStore = saveFailureStore,
 recoverySnapshotStore = recoverySnapshotStore,
 viewportAnchorStore = viewportAnchorStore,
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 indexStore = indexStore,
 applicationScope = newScope,
 thumbnailGenerator = thumbnailGenerator,
 cacheDir = ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir,
 defaultFileNameGenerator = defaultFileNameGenerator,
 pdfExporter = pdfExporter,
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )

 // get() 이 ensureLoaded 를 join 하므로 로드(=reconcile) 완료가 보장된다.
 assertThat(reloaded.get(seeded.id)).isNotNull()
 val items = reloaded.observeAll().first()

 assertThat(items.map { it.id }).containsExactly(seeded.id)
 assertThat(items.none { it.sourceUri.endsWith(".savefail") }).isTrue()
 assertThat(markerFile.exists()).isTrue()
 newScope.cancel()
 }

 /**
 * T-AC4-2: 라이브러리 자가 복구(reconcileWithFileSystem)가 복구 스냅샷 사이드카
 * 디렉토리(`recovery/`)를 orphan 문서로 흡수하지 않는다 — `.typen` 확장자 필터 +
 * 비재귀 `listFiles()`가 하위 디렉토리 자체를 자연 제외한다. 사이드카는 생존 항목
 * 소유라 purgeOrphans sweep 후에도 존재한다.
 */
 @Test
 fun reconcile_doesNotAbsorbRecoverySidecarDirectoryAsOrphanItem() = runTest(testDispatcher) {
 val seeded = repository.createDocument(displayName = "정상 문서")
 repository.awaitThumbnailIdle()

 // 생존 항목(seeded)의 복구 스냅샷을 기록 — purgeOrphans sweep 이 지우지 않는 대상.
 recoverySnapshotStore.record(
 itemId = seeded.id,
 document = Document.createEmpty(),
 failedAt = 1L,
 reason = SaveFailureReason(SaveFailureKind.INTERNAL, null),
 )
 val baseDir = File(testLibraryFiles().getDefaultDirectory())
 val recoveryDir = File(baseDir, "recovery")
 val payload = File(recoveryDir, "${seeded.id}.typen.recovery")
 val meta = File(recoveryDir, "${seeded.id}.typen.recovery-meta")
 assertThat(payload.exists()).isTrue()
 assertThat(meta.exists()).isTrue()

 // 새 repository 인스턴스로 재시작 시뮬레이션 → 로드가 reconcileWithFileSystem 을 경유한다.
 val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
 val reloaded = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 saveFailureStore = saveFailureStore,
 recoverySnapshotStore = recoverySnapshotStore,
 viewportAnchorStore = viewportAnchorStore,
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 indexStore = indexStore,
 applicationScope = newScope,
 thumbnailGenerator = thumbnailGenerator,
 cacheDir = ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir,
 defaultFileNameGenerator = defaultFileNameGenerator,
 pdfExporter = pdfExporter,
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )

 // get() 이 ensureLoaded 를 join 하므로 로드(=reconcile + purgeOrphans sweep) 완료가 보장된다.
 assertThat(reloaded.get(seeded.id)).isNotNull()
 val items = reloaded.observeAll().first()

 // recovery/ 하위 파일이 별도 LibraryItem 으로 흡수되지 않는다 — 생존 항목 1개만.
 assertThat(items.map { it.id }).containsExactly(seeded.id)
 assertThat(items.none { it.sourceUri.contains("recovery") }).isTrue()
 // 생존 항목의 사이드카는 purgeOrphans sweep 후에도 존재 (orphan 이 아니므로).
 assertThat(payload.exists()).isTrue()
 assertThat(meta.exists()).isTrue()
 newScope.cancel()
 }

 /** T6: rename(id) → displayName + modifiedAt 갱신, sourceUri 불변 */
 @Test
 fun rename_updatesDisplayNameAndModifiedAt() = runTest(testDispatcher) {
 val original = repository.createDocument(displayName = "원본")
 val originalSourceUri = original.sourceUri
 val originalCreatedAt = original.createdAt

 Thread.sleep(10)

 val result = repository.rename(original.id, "새 이름")

 assertThat(result).isTrue()
 val renamed = repository.get(original.id)!!
 assertThat(renamed.displayName).isEqualTo("새 이름")
 assertThat(renamed.sourceUri).isEqualTo(originalSourceUri)
 assertThat(renamed.createdAt).isEqualTo(originalCreatedAt)
 assertThat(renamed.modifiedAt).isAtLeast(originalCreatedAt)
 }

 /** T9: rename(존재하지 않는 id) → false */
 @Test
 fun rename_returnsFalseForUnknownId() = runTest(testDispatcher) {
 val item = repository.createDocument(displayName = "원본")

 val result = repository.rename("non-existent-uuid", "새 이름")

 assertThat(result).isFalse()
 val unchanged = repository.get(item.id)!!
 assertThat(unchanged.displayName).isEqualTo("원본")
 }

 /**
 * T7: 다중 문서 생성/삭제 라운드트립.
 *
 * fileName = "{uuid}.typen" 로 변경되어 timestamp 충돌이 없으므로
 * Thread.sleep(1100) 회피 코드 제거 (테스트 속도 개선).
 */
 @Test
 fun createDelete_multipleDocuments_maintainsConsistency() = runTest(testDispatcher) {
 val item1 = repository.createDocument(displayName = "문서 1")
 val item2 = repository.createDocument(displayName = "문서 2")
 val item3 = repository.createDocument(displayName = "문서 3")

 val ids = listOf(item1.id, item2.id, item3.id)
 assertThat(ids.toSet()).hasSize(3)

 val uris = listOf(item1.sourceUri, item2.sourceUri, item3.sourceUri)
 assertThat(uris.toSet()).hasSize(3)

 val all = repository.observeAll().first()
 assertThat(all).hasSize(3)

 repository.delete(item2.id)
 val afterDelete = repository.observeAll().first()
 assertThat(afterDelete).hasSize(2)
 assertThat(afterDelete.map { it.id }).containsExactly(item1.id, item3.id).inOrder()

 assertThat(File(item1.sourceUri).exists()).isTrue()
 assertThat(File(item2.sourceUri).exists()).isFalse()
 assertThat(File(item3.sourceUri).exists()).isTrue()
 }

 /** T10: createDocument에서 .typen 직렬화 실패 → 인덱스에 추가되지 않음 */
 @Test
 fun createDocument_whenSaveFails_doesNotAddToIndex() = runTest(testDispatcher) {
 // baseDir 을 readonly 로 만들어 writeAtomic 실패 유도 — Robolectric 환경에서는 어렵다.
 // 대신 documentRepository.createDocument 가 throw 하도록 변경.
 coEvery { documentRepository.createDocument() } throws
 com.starpiece.typen.core.document.exception.IOException("simulated create failure")

 var thrown: Throwable? = null
 try {
 repository.createDocument()
 } catch (e: Throwable) {
 thrown = e
 }

 assertThat(thrown).isNotNull()
 assertThat(repository.observeAll().first()).isEmpty()
 }

 // ================================================================
 // 영속화 검증 시나리오 (T13~T20)
 // ================================================================

 /** T13: createDocument 후 디스크 인덱스 파일 존재 + 항목 포함 */
 @Test
 fun T13_createDocument_persistsToIndexFile() = runTest(testDispatcher) {
 val item = repository.createDocument(displayName = "T13 문서")

 // 인덱스 파일이 디스크에 존재
 val indexFile = indexFilePath()
 assertThat(indexFile.exists()).isTrue()

 // 직접 읽어 항목 확인
 val text = indexFile.readText(Charsets.UTF_8)
 assertThat(text).contains(item.id)
 assertThat(text).contains("T13 문서")
 }

 /**
 * T14: 앱 재시작 시뮬레이션 (Repository 재생성) → 이전 항목 복원.
 */
 @Test
 fun T14_restartRestoresItems() = runTest(testDispatcher) {
 val item = repository.createDocument(displayName = "T14 문서")
 val originalId = item.id

 // 새 Repository 인스턴스 생성 (재시작 시뮬레이션)
 val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
 val newRepo = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 saveFailureStore = saveFailureStore,
 recoverySnapshotStore = recoverySnapshotStore,
 viewportAnchorStore = viewportAnchorStore,
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 indexStore = indexStore,
 applicationScope = newScope,
 thumbnailGenerator = thumbnailGenerator,
 cacheDir = ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir,
 defaultFileNameGenerator = defaultFileNameGenerator,
 pdfExporter = pdfExporter,
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )

 // ensureLoaded 가 join 으로 init 완료 보장
 val restored = newRepo.get(originalId)
 assertThat(restored).isNotNull()
 assertThat(restored!!.displayName).isEqualTo("T14 문서")
 assertThat(restored.id).isEqualTo(originalId)
 newScope.cancel()
 }

 /**
 * T15: 손상 인덱스 → 빈 인덱스 + scan 자가 복구.
 *
 * .typen 파일은 디스크에 남아있고 인덱스만 손상된 경우, 자가 복구로 .typen manifest 에서
 * displayName 까지 복원되어야 함
 */
 @Test
 fun T15_corruptedIndex_recoversFromTypenScan() = runTest(testDispatcher) {
 // Given: 정상 createDocument → 인덱스 + .typen 모두 존재
 val item = repository.createDocument(displayName = "T15 복구 대상")
 assertThat(File(item.sourceUri).exists()).isTrue()
 assertThat(indexFilePath().exists()).isTrue()

 // 배경 썸네일 Job 의 indexStore.save 를 모두 소진시킨 뒤 인덱스를 조작한다 —
 // 소진하지 않으면 조작된 인덱스가 정상 인덱스로 덮어써져 자가 복구 시나리오가 소멸한다.
 repository.awaitThumbnailIdle()

 // When: 인덱스 파일 손상
 indexFilePath().writeText("{ corrupted-json", Charsets.UTF_8)

 // 새 Repository 로 재시작 시뮬레이션
 val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
 val newRepo = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 saveFailureStore = saveFailureStore,
 recoverySnapshotStore = recoverySnapshotStore,
 viewportAnchorStore = viewportAnchorStore,
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 indexStore = indexStore,
 applicationScope = newScope,
 thumbnailGenerator = thumbnailGenerator,
 cacheDir = ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir,
 defaultFileNameGenerator = defaultFileNameGenerator,
 pdfExporter = pdfExporter,
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )

 // Then: 자가 복구로 .typen manifest 에서 displayName 복원
 val restored = newRepo.get(item.id)
 assertThat(restored).isNotNull()
 assertThat(restored!!.id).isEqualTo(item.id)
 assertThat(restored.displayName).isEqualTo("T15 복구 대상")
 newScope.cancel()
 }

 /** 새 저장소로 재시작해 첫 로드까지 끝낸 뒤 돌려준다 — 호출자가 반환된 스코프를 취소한다. */
 private suspend fun restartRepository(): Pair<LocalLibraryRepository, CoroutineScope> {
 val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
 val newRepo = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 saveFailureStore = saveFailureStore,
 recoverySnapshotStore = recoverySnapshotStore,
 viewportAnchorStore = viewportAnchorStore,
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 indexStore = indexStore,
 applicationScope = newScope,
 thumbnailGenerator = thumbnailGenerator,
 cacheDir = ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir,
 defaultFileNameGenerator = defaultFileNameGenerator,
 pdfExporter = pdfExporter,
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )
 newRepo.get("restart-load-barrier") // 첫 로드 완료 대기
 return newRepo to newScope
 }

 /**
 * LLR-LOAD-1: 인덱스에 저장된 본문 절대 경로의 디렉터리가 실제와 달라도(다른 사용자 id 로의 백업 복원 등)
 * 로드가 경로를 항목 id 에서 다시 파생해 맞춘다 — 그 경로로 본문을 열 수 있다.
 */
 @Test
 fun LLR_LOAD_1_staleSourceUri_rederivedOnLoad() = runTest(testDispatcher) {
 val item = repository.createDocument(displayName = "LLR-LOAD-1")
 repository.awaitThumbnailIdle()
 val stalePath = "/stale/root/${item.id}.typen"
 val indexText = indexFilePath().readText(Charsets.UTF_8)
 assertThat(indexText).contains(item.sourceUri)
 indexFilePath().writeText(indexText.replace(item.sourceUri, stalePath), Charsets.UTF_8)

 val (newRepo, newScope) = restartRepository()
 try {
 val restored = newRepo.get(item.id)
 assertThat(restored).isNotNull()
 assertThat(restored!!.sourceUri).isEqualTo(File(testLibraryFiles().getDefaultDirectory(), "${item.id}.typen").absolutePath)
 File(restored.sourceUri).inputStream().use { input -> typenSerializer.deserializeDocument(input) }
 assertThat(indexFilePath().readText(Charsets.UTF_8)).doesNotContain(stalePath)
 } finally {
 newScope.cancel()
 }
 }

 /**
 * LLR-LOAD-2: 인덱스 파일이 없어 스캔으로 재구성한 로드는 그 인덱스를 바로 저장한다 — 다음 기동이 다시
 * 재구성하지 않는다.
 */
 @Test
 fun LLR_LOAD_2_rebuiltIndex_persistedOnLoad() = runTest(testDispatcher) {
 val item = repository.createDocument(displayName = "LLR-LOAD-2")
 repository.awaitThumbnailIdle()
 assertThat(indexFilePath().delete()).isTrue()

 val (newRepo, newScope) = restartRepository()
 try {
 assertThat(newRepo.get(item.id)).isNotNull()
 assertThat(indexFilePath().exists()).isTrue()
 assertThat(indexStore.load()?.items?.map { it.id }).containsExactly(item.id)
 } finally {
 newScope.cancel()
 }
 }

 /** LLR-LOAD-3 (대조): 정상 인덱스의 로드는 인덱스 파일을 다시 쓰지 않는다(경로가 이미 파생 경로와 같다). */
 @Test
 fun LLR_LOAD_3_healthyIndex_notRewrittenOnLoad() = runTest(testDispatcher) {
 val item = repository.createDocument(displayName = "LLR-LOAD-3")
 repository.awaitThumbnailIdle()
 val before = indexFilePath().readBytes()

 val (newRepo, newScope) = restartRepository()
 try {
 assertThat(newRepo.get(item.id)).isNotNull()
 assertThat(indexFilePath().readBytes()).isEqualTo(before)
 } finally {
 newScope.cancel()
 }
 }

 /** T16: Missing 파일 자동 제거 (인덱스 O, 디스크 X) */
 @Test
 fun T16_missingFile_removedFromIndex() = runTest(testDispatcher) {
 // Given: createDocument 후 .typen 파일을 외부에서 삭제 (인덱스에는 남음)
 val item = repository.createDocument(displayName = "T16 사라진 파일")
 File(item.sourceUri).delete()
 assertThat(File(item.sourceUri).exists()).isFalse()

 // When: 새 Repository 로 재시작
 val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
 val newRepo = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 saveFailureStore = saveFailureStore,
 recoverySnapshotStore = recoverySnapshotStore,
 viewportAnchorStore = viewportAnchorStore,
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 indexStore = indexStore,
 applicationScope = newScope,
 thumbnailGenerator = thumbnailGenerator,
 cacheDir = ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir,
 defaultFileNameGenerator = defaultFileNameGenerator,
 pdfExporter = pdfExporter,
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )

 // Then: missing 항목이 자동 제거됨
 val restored = newRepo.get(item.id)
 assertThat(restored).isNull()
 assertThat(newRepo.observeAll().first()).isEmpty()
 newScope.cancel()
 }

 /**
 * T17: Orphan 파일 자동 추가 (디스크 O, 인덱스 X).
 */
 @Test
 fun T17_orphanFile_absorbedIntoIndex() = runTest(testDispatcher) {
 // Given: 인덱스 외부에서 .typen 파일을 직접 작성 (orphan)
 val orphanId = "550e8400-e29b-41d4-a716-446655440777"
 val orphanFileName = testLibraryFiles().generateLibraryFileName(orphanId)
 val orphanFile = File(testLibraryFiles().getDefaultDirectory(), orphanFileName)

 withContext(Dispatchers.IO) {
 // — 표시명 인자 없음 + metadata SSoT
 writeTypenWithDisplayName(orphanFile, "T17 Orphan")
 }
 assertThat(orphanFile.exists()).isTrue()

 // When: 새 Repository 시작 (init 자가 복구)
 val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
 val newRepo = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 saveFailureStore = saveFailureStore,
 recoverySnapshotStore = recoverySnapshotStore,
 viewportAnchorStore = viewportAnchorStore,
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 indexStore = indexStore,
 applicationScope = newScope,
 thumbnailGenerator = thumbnailGenerator,
 cacheDir = ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir,
 defaultFileNameGenerator = defaultFileNameGenerator,
 pdfExporter = pdfExporter,
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )

 // Then: orphan 이 인덱스에 흡수됨 + displayName 복원
 val restored = newRepo.get(orphanId)
 assertThat(restored).isNotNull()
 assertThat(restored!!.displayName).isEqualTo("T17 Orphan")
 assertThat(restored.sourceUri).isEqualTo(orphanFile.absolutePath)
 newScope.cancel()
 }

 /** T18: displayName 복구 (manifest) — T15/T17 에 통합 검증되어 있으나 명시적으로 분리 */
 @Test
 fun T18_displayNamePersistedInManifest() = runTest(testDispatcher) {
 // Given
 val item = repository.createDocument(displayName = "T18 manifest displayName")

 // 배경 썸네일 Job 의 indexStore.save 소진 후 조작 (인덱스 복원 race 차단)
 repository.awaitThumbnailIdle()

 // When: 인덱스 파일 삭제 (강제로 rebuildFromScan 유도)
 indexFilePath().delete()

 val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
 val newRepo = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 saveFailureStore = saveFailureStore,
 recoverySnapshotStore = recoverySnapshotStore,
 viewportAnchorStore = viewportAnchorStore,
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 indexStore = indexStore,
 applicationScope = newScope,
 thumbnailGenerator = thumbnailGenerator,
 cacheDir = ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir,
 defaultFileNameGenerator = defaultFileNameGenerator,
 pdfExporter = pdfExporter,
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )

 // Then: get() 으로 init 완료 보장 후 검증
 val restored = newRepo.get(item.id)
 assertThat(restored).isNotNull()
 assertThat(restored!!.displayName).isEqualTo("T18 manifest displayName")

 // observeAll 도 동일한 값
 val items = newRepo.observeAll().first()
 assertThat(items).hasSize(1)
 assertThat(items[0].displayName).isEqualTo("T18 manifest displayName")
 newScope.cancel()
 }

 /**
 * T19: rename 시 manifest + 인덱스 동시 갱신.
 */
 @Test
 fun T19_renameUpdatesManifestAndIndex() = runTest(testDispatcher) {
 val item = repository.createDocument(displayName = "T19 원본")

 repository.awaitThumbnailIdle()
 repository.rename(item.id, "T19 변경됨")
 repository.awaitThumbnailIdle()

 // 인덱스 파일에 변경된 displayName
 val indexText = indexFilePath().readText(Charsets.UTF_8)
 assertThat(indexText).contains("T19 변경됨")
 assertThat(indexText).doesNotContain("T19 원본")

 // .typen manifest 에서도 displayName 갱신 → 인덱스 삭제 후 자가 복구로 재확인
 indexFilePath().delete()
 val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
 val newRepo = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 saveFailureStore = saveFailureStore,
 recoverySnapshotStore = recoverySnapshotStore,
 viewportAnchorStore = viewportAnchorStore,
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 indexStore = indexStore,
 applicationScope = newScope,
 thumbnailGenerator = thumbnailGenerator,
 cacheDir = ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir,
 defaultFileNameGenerator = defaultFileNameGenerator,
 pdfExporter = pdfExporter,
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )
 val restored = newRepo.get(item.id)
 assertThat(restored).isNotNull()
 assertThat(restored!!.displayName).isEqualTo("T19 변경됨")
 newScope.cancel()
 }

 // ================================================================
 // 썸네일 통합 검증 (T21~T25)
 // ================================================================

 /** T21: createDocument 후 백그라운드 썸네일 생성 → eventually thumbnailUpdatedAt 갱신 */
 @Test
 fun T21_createDocument_eventuallySetsThumbnailUpdatedAt() = runTest(testDispatcher) {
 val item = repository.createDocument(displayName = "T21 썸네일")

 // 백그라운드 생성 Job 완료 대기 — polling 이 아니라 실완료 join.
 repository.awaitThumbnailIdle()

 val updated = repository.get(item.id)
 assertThat(updated).isNotNull()
 assertThat(updated!!.thumbnailUpdatedAt).isNotNull()

 // 디스크 썸네일 파일 존재 (cacheDir/library/thumbnails/{id}.webp)
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val thumbFile = File(context.cacheDir, "library/thumbnails/${item.id}.webp")
 assertThat(thumbFile.exists()).isTrue()
 }

 /**
  * T22: saveDocument → thumbnailUpdatedAt 갱신 + 인덱스 영속화 (썸네일/인덱스 갱신 흐름 보존).
  *
  * create → [LocalLibraryRepository.awaitThumbnailIdle] → save → 재차 idle 대기 →
  * 조회/인덱스 실내용 단언. `awaitThumbnailIdle` 이 join 하는 Job 완료는 `indexStore.save`
  * 완료를 포함하므로(같은 mutex 블록 안에서 순차 수행) 배리어-검증 간극이 없다.
  */
 @Test
 fun T22_saveDocument_updatesIndex() = runTest(testDispatcher) {
 val item = repository.createDocument(displayName = "T22 저장")
 repository.awaitThumbnailIdle()

 // 새 Document 로 다시 저장 (본문 write + 썸네일 갱신 시뮬레이션)
 val newDoc = Document.createEmpty()
 repository.saveDocument(item.id, newDoc)
 repository.awaitThumbnailIdle()

 // saveDocument 가 2회차 생성을 실제로 트리거했는지 — 아래 thumbnailUpdatedAt 단언은
 // createDocument 단계만으로도 성립하므로 이 횟수 단언이 판별력을 담당한다.
 assertThat(generatedThumbnailFiles).hasSize(2)

 val updated = repository.get(item.id)
 val updatedAt = updated!!.thumbnailUpdatedAt
 assertThat(updatedAt).isNotNull()

 // 인덱스 파일에도 썸네일 완료 시각 영속화
 val indexText = indexFilePath().readText(Charsets.UTF_8)
 assertThat(indexText).contains("\"thumbnailUpdatedAt\": $updatedAt")
 }

 /** T23: delete 시 썸네일 파일 정리 (메모리 캐시는 표시 계층 소유 — 키에 완료 시각을 넣어 무효화가 필요 없다) */
 @Test
 fun T23_delete_cleansThumbnailFile() = runTest(testDispatcher) {
 val item = repository.createDocument(displayName = "T23 삭제")
 repository.awaitThumbnailIdle()

 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val thumbFile = File(context.cacheDir, "library/thumbnails/${item.id}.webp")
 assertThat(thumbFile.exists()).isTrue()

 // 삭제 → 디스크 정리
 repository.delete(item.id)

 assertThat(thumbFile.exists()).isFalse()
 }

 /** T24: 생성 실패 시 thumbnailUpdatedAt null 유지 (lazy fallback) */
 @Test
 fun T24_generationFailure_keepsThumbnailUpdatedAtNull() = runTest(testDispatcher) {
 thumbnailGenerateResult = false // fake 가 false 반환

 val item = repository.createDocument(displayName = "T24 실패")
 // 백그라운드 생성 Job 완료 대기 (실패 반환이어도 Job 자체는 정상 완료됨)
 repository.awaitThumbnailIdle()

 val stored = repository.get(item.id)
 assertThat(stored).isNotNull()
 assertThat(stored!!.thumbnailUpdatedAt).isNull() // 실패 시 null 유지
 }

 /** T25: 생성 도중 delete race → orphan 썸네일 파일 정리 */
 @Test
 fun T25_deleteRaceCleansOrphanThumbnail() = runTest(testDispatcher) {
 // 느린 생성 시뮬레이션을 위해 직접 generator 교체
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val orphanFiles = java.util.concurrent.CopyOnWriteArrayList<File>()
 val slowGenerator = object : ThumbnailGenerator {
 override suspend fun generate(document: Document, bodies: BodyLookup, outputFile: File): Boolean {
 // 100ms 지연 — delete 가 그 사이에 발생할 시간 확보
 kotlinx.coroutines.delay(100)
 orphanFiles.add(outputFile)
 outputFile.parentFile?.mkdirs()
 outputFile.writeBytes(byteArrayOf(0x52, 0x49, 0x46, 0x46))
 return true
 }
 }
 val raceRepo = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 saveFailureStore = saveFailureStore,
 recoverySnapshotStore = recoverySnapshotStore,
 viewportAnchorStore = viewportAnchorStore,
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 indexStore = indexStore,
 applicationScope = applicationScope,
 thumbnailGenerator = slowGenerator,
 cacheDir = context.cacheDir,
 defaultFileNameGenerator = defaultFileNameGenerator,
 pdfExporter = pdfExporter,
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )

 val item = raceRepo.createDocument(displayName = "T25 race")

 // 즉시 delete (썸네일 생성 중)
 raceRepo.delete(item.id)

 // 배경 생성 Job 의 실완료를 join 으로 대기한다. `runTest` 가상 시계에서는
 // `kotlinx.coroutines.delay` 가 즉시 소진되므로 폴링 대기는 배경 생성이 단 한 번도
 // 실행되지 않아도 통과해 버린다 (false-green).
 raceRepo.awaitThumbnailIdle()

 // 배경 생성이 실제로 완주했는지 먼저 고정한다 — 이 단언이 없으면 아래 '삭제됨'
 // 단언은 '애초에 만들어지지 않았다' 와 구분되지 않는다.
 assertThat(orphanFiles).isNotEmpty()

 // 생성된 파일은 orphan 정리되어 디스크에서 삭제됨
 val thumbFile = File(context.cacheDir, "library/thumbnails/${item.id}.webp")
 assertThat(thumbFile.exists()).isFalse()
 }

 // ================================================================
 // 자동 저장 본문 영속화 회귀 가드 (위임층 — AC1 / AC3 / AC4-a)
 // ================================================================

 /**
 * 본문 텍스트를 가진 최소 valid Document 를 생성합니다 (round-trip 본문 복원 검증용).
 */
 private fun documentWithText(docId: String, text: String): Document =
 Document(
 id = DocumentId(docId),
 pages = listOf(
 PermanentPage(
 id = PageId("perm-$docId"),
 pageSettings = PageSettings.DEFAULT,
 overlays = emptyList(),
 flow = TextFlow(
 paragraphs = listOf(
 Paragraph(
 id = ParagraphId("para-$docId"),
 format = ParagraphFormat(),
 runs = listOf(
 Run(
 id = RunId("run-$docId"),
 text = text,
 format = TextFormat(),
 )
 )
 )
 )
 ),
 ephemeralPageIds = emptyList(),
 )
 ),
 metadata = null,
 )

 /**
 * S5-1 (AC1 / AC4-a): `saveDocument` 가 `documentRepository.saveDocument(document, sourceUri)`
 * 에 정확한 인자로 위임함을 고정. 본문 write 호출이 빠지면 RED.
 *
 * T-AC1-7 (AC1(c)): 정상 항목 저장은 [SaveDocumentOutcome.SAVED] 를 반환한다 — 반환값
 * 단언이 없으면 프로덕션 저장소가 항상 SAVED 를 반환해도 스위트가 GREEN 이라 A-6 반환형
 * 승격의 실 경로를 검증하지 못한다.
 */
 @Test
 fun S5_1_saveDocument_delegatesBodyWrite() = runTest(testDispatcher) {
 val item = repository.createDocument(displayName = "S5-1 위임")
 repository.awaitThumbnailIdle()

 val newDoc = documentWithText("s5-1-doc", "S5-1 본문")
 val outcome = repository.saveDocument(item.id, newDoc)

 assertThat(outcome).isEqualTo(SaveDocumentOutcome.SAVED)
 // 본문 write 위임 — createDocument(빈 문서) 1회 + saveDocument 1회 = sourceUri 로 2회
 coVerify(exactly = 2) { documentRepository.saveDocument(any(), any(), eq(item.sourceUri)) }
 // saveDocument 호출 시 전달 Document 의 본문이 그대로 위임됨 — 표시명은 항목 표시명으로 맞춰 쓴다
 coVerify(exactly = 1) {
 documentRepository.saveDocument(
 match { it.id == newDoc.id && it.pages === newDoc.pages && it.metadata?.displayName == "S5-1 위임" }, any(),
 eq(item.sourceUri))
 }
 }

 /**
 * S5-2 (AC4-a / R5): 본문 write(`documentRepository.saveDocument`) 가
 * 썸네일 생성(썸네일 생성 시작 → fake generator)보다 **선행** 호출됨을 고정.
 * 본문 영속화 선행 불변식 — 순서가 뒤집히면 RED.
 */
 @Test
 fun S5_2_saveDocument_bodyWriteBeforeThumbnail() = runTest(testDispatcher) {
 // 호출 순서 기록 — 본문 write 위임 / 썸네일 생성 양쪽을 동일 리스트에 캡처.
 // 별도 generator 를 주입한 전용 repo 로 순서를 관찰한다.
 val order = mutableListOf<String>()
 val orderingGenerator = object : ThumbnailGenerator {
 override suspend fun generate(document: Document, bodies: BodyLookup, outputFile: File): Boolean {
 order.add("thumbnail")
 generatedThumbnailFiles.add(outputFile)
 outputFile.parentFile?.mkdirs()
 outputFile.writeBytes(byteArrayOf(0x52, 0x49, 0x46, 0x46))
 return true
 }
 }
 val orderingRepo = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 saveFailureStore = saveFailureStore,
 recoverySnapshotStore = recoverySnapshotStore,
 viewportAnchorStore = viewportAnchorStore,
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 indexStore = indexStore,
 applicationScope = applicationScope,
 thumbnailGenerator = orderingGenerator,
 cacheDir = ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir,
 defaultFileNameGenerator = defaultFileNameGenerator,
 pdfExporter = pdfExporter,
 thumbnailDispatcher = testDispatcher,
 lockDispatcher = testDispatcher,
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )

 val item = orderingRepo.createDocument(displayName = "S5-2 순서")
 // createDocument 의 썸네일 생성 완료(실완료 join) 대기 후 순서 기록 리셋
 orderingRepo.awaitThumbnailIdle()
 order.clear()

 // 본문 write 위임을 순서 리스트에 기록 (sourceUri 직렬화 유지)
 coEvery { documentRepository.saveDocument(any(), any(), eq(item.sourceUri)) } answers {
 order.add("body-write")
 val doc = firstArg<Document>()
 val path = thirdArg<String>()
 File(path).outputStream().use { os -> typenSerializer.serialize(doc, secondArg(), os) }
 }

 orderingRepo.saveDocument(item.id, documentWithText("s5-2-doc", "S5-2 본문"))

 // 썸네일 생성 완료까지 대기 (실완료 join idle barrier)
 orderingRepo.awaitThumbnailIdle()

 // 본문 write 가 썸네일 생성보다 선행 (R5 불변식)
 val firstBodyWrite = order.indexOf("body-write")
 val firstThumbnail = order.indexOf("thumbnail")
 assertThat(firstBodyWrite).isAtLeast(0)
 assertThat(firstThumbnail).isAtLeast(0)
 assertThat(firstBodyWrite).isLessThan(firstThumbnail)
 }

 /**
 * S5-3 (AC4-a no-op): 존재하지 않는 itemId 로 `saveDocument` 시 본문 write 미수행 (no-op).
 *
 * T-AC1-7 (AC1(c)): 대상 부재는 [SaveDocumentOutcome.TARGET_ABSENT] 를 반환한다 — 반환값
 * 단언이 없으면 프로덕션 저장소가 항상 SAVED 를 반환해도 스위트가 GREEN 이라 A-6 반환형
 * 승격의 실 경로를 검증하지 못한다.
 */
 @Test
 fun S5_3_saveDocument_unknownItemIsNoOp() = runTest(testDispatcher) {
 // createDocument 로 1개 항목 + sourceUri write 1회 발생
 val item = repository.createDocument(displayName = "S5-3 noop")
 repository.awaitThumbnailIdle()
 val genCountBefore = generatedThumbnailFiles.size

 val outcome = repository.saveDocument("non-existent-uuid", documentWithText("s5-3-doc", "무시"))

 assertThat(outcome).isEqualTo(SaveDocumentOutcome.TARGET_ABSENT)
 // 미지의 itemId → 어떤 sourceUri 로도 추가 본문 write 없음 (createDocument 1회만)
 coVerify(exactly = 1) { documentRepository.saveDocument(any(), any(), eq(item.sourceUri)) }
 // 썸네일 생성도 추가 트리거 안 됨
 assertThat(generatedThumbnailFiles.size).isEqualTo(genCountBefore)
 }

 /**
 * S5-4 (AC1): `saveDocument` 후 디스크 `.typen` 본문이 실제로 기록되어 round-trip 으로
 * 편집 내용이 복원됨. 본문 write 는 동기(await) 이므로 idle barrier 불요.
 */
 @Test
 fun S5_4_saveDocument_persistsBodyRoundTrip() = runTest(testDispatcher) {
 val item = repository.createDocument(displayName = "S5-4 라운드트립")
 repository.awaitThumbnailIdle()

 val edited = documentWithText("s5-4-doc", "편집된 본문 내용")
 repository.saveDocument(item.id, edited)

 // 디스크 .typen 을 실제 deserialize → 본문 복원 일치
 val restored = File(item.sourceUri).inputStream().use { input ->
 typenSerializer.deserializeDocument(input)
 }
 val restoredText = (restored.pages.first() as PermanentPage)
 .flow.paragraphs.first().runs.first().text
 assertThat(restoredText).isEqualTo("편집된 본문 내용")
 }

 /**
 * T3 (AC3 — 재발 방지 통합 가드): 자식 EphemeralPage 가 존재하는 실 Auto-Creation 산출
 * 문서(`LayoutEngineImpl.layoutDocument` 구동)의 저장 → 재로드(직렬화/역직렬화) 왕복이
 * 자식 chain 구조(ephemeralPageIds 순서 + 각 flowRange)를 보존하고, 왕복 결과가 여전히
 * [DocumentValidator.validate] 를 통과함. S5-4 (자식 0 개 픽스처) 가 남긴 자식 chain
 * round-trip 공백을 해소한다.
 */
 @Test
 fun T3_saveDocument_roundTripsAutoCreationChildChain() = runTest(testDispatcher) {
 val item = repository.createDocument(displayName = "T3 오버플로 라운드트립")
 repository.awaitThumbnailIdle()

 val engine = LayoutEngineImpl(
 textMeasurement = MockTextMeasurement(),
 lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L),
 cacheConfig = LayoutCacheConfig.default(),
 formulaFonts = TestFormulaFonts,
 logger = NoOpLogger
 )
 val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 200_000L)
 val paragraphs = (1..10).map { LayoutEngineV2Fixtures.paragraph(text = "오버플로문단$it") }
 val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = paragraphs)
 val overflowDoc = LayoutEngineV2Fixtures.document(pages = listOf(page))
 val overflowed = engine.layoutDocument(overflowDoc)
 val parent = overflowed.pages.first { it.id == page.id } as PermanentPage
 // 실물 오버플로 산출 사전 확인 — 자식 chain 미형성이면 본 가드가 공허해진다.
 assertThat(parent.ephemeralPageIds).isNotEmpty()

 repository.saveDocument(item.id, overflowed)

 // 디스크 .typen 을 실제 deserialize → 자식 chain 구조 왕복 일치
 val restored = File(item.sourceUri).inputStream().use { input ->
 typenSerializer.deserializeDocument(input)
 }
 val restoredParent = restored.pages.first { it.id == page.id } as PermanentPage
 assertThat(restoredParent.ephemeralPageIds).isEqualTo(parent.ephemeralPageIds)
 val originalChildren = overflowed.pages.filterIsInstance<EphemeralPage>()
 val restoredChildren = restored.pages.filterIsInstance<EphemeralPage>()
 assertThat(restoredChildren.map { it.id to it.flowRange })
 .isEqualTo(originalChildren.map { it.id to it.flowRange })

 // 왕복 결과가 여전히 합집합 모델 검증 (I-PP3 등) 을 통과.
 DocumentValidator.create().validate(restored)
 }

 /**
 * S5-5 (AC3): `saveDocument` 의 본문 write 가 기존 썸네일 / 인덱스 갱신 흐름을 깨지 않음.
 * fire-and-forget 썸네일 생성 완료를 실완료 join idle barrier 로 명시 대기.
 */
 @Test
 fun S5_5_saveDocument_thumbnailAndIndexRegressionZero() = runTest(testDispatcher) {
 val item = repository.createDocument(displayName = "S5-5 회귀0")
 repository.awaitThumbnailIdle()
 val genCountBefore = generatedThumbnailFiles.size

 repository.saveDocument(item.id, documentWithText("s5-5-doc", "S5-5 본문"))

 // 썸네일 재생성 launch 완료 대기 (createDocument + saveDocument 순차 join)
 repository.awaitThumbnailIdle()

 // saveDocument 가 재생성을 실제로 트리거했는지 (판별력 확보)
 assertThat(generatedThumbnailFiles).hasSize(genCountBefore + 1)

 // 썸네일 완료 시각 인덱스 갱신 보존
 val updated = repository.get(item.id)
 assertThat(updated!!.thumbnailUpdatedAt).isNotNull()

 // 인덱스 파일 fileSize 갱신 보존 (본문 write 후 재측정 > 0)
 assertThat(updated.fileSize).isNotNull()
 assertThat(updated.fileSize!!).isGreaterThan(0L)

 val indexText = indexFilePath().readText(Charsets.UTF_8)
 assertThat(indexText).contains("\"thumbnailUpdatedAt\": ${updated.thumbnailUpdatedAt}")
 }

 // ================================================================
 // 썸네일 생성 경로 재구성 (LLR-S1-1 / LLR-S2-1 / LLR-S3-1 / LLR-IDX-1)
 // ================================================================

 /**
 * LLR-S1-1 (S1 요인 1·2): 재생성(두 번째 썸네일 생성) 완료 시 [LibraryItem.thumbnailUpdatedAt] 이 재생성 시각으로
 * 갱신된다 — 표시 계층의 메모리 캐시는 이 완료 시각을 키에 넣어 옛 비트맵을 돌려주지 않는다.
 *
 * [LocalLibraryRepository.awaitThumbnailIdle] 로 생성 완료를 정확히 대기한다 — generate()
 * 호출 **진입** 시점만 관측하는 폴링(완료가 아님) 은 그 뒤 인덱스 갱신 mutex
 * 블록 실행 전에 assertion 이 실행되는 race 가 있어 결정성이 실완료 join API 로 확립된다.
 */
 @Test
 fun LLR_S1_1_regeneration_bumpsThumbnailUpdatedAt() = runTest(testDispatcher) {
 val item = repository.createDocument(displayName = "LLR-S1-1")
 repository.awaitThumbnailIdle()

 val beforeUpdatedAt = repository.get(item.id)!!.thumbnailUpdatedAt

 // 두 생성이 같은 밀리초에 완료되면 isNotEqualTo 가 실패한다 — LLR-S2-1 과 동형으로
 // 실 시간 경계를 확보한다 (runTest 가상 시계에서 delay 는 즉시 소진되므로 실 sleep).
 withContext(Dispatchers.IO) { Thread.sleep(20) }

 // 재생성 트리거 (saveDocument → 썸네일 생성 2회차)
 repository.saveDocument(item.id, Document.createEmpty())
 repository.awaitThumbnailIdle()

 val afterUpdatedAt = repository.get(item.id)!!.thumbnailUpdatedAt
 assertThat(afterUpdatedAt).isNotNull()
 assertThat(afterUpdatedAt).isNotEqualTo(beforeUpdatedAt)
 }

 /**
 * LLR-S2-1 (S2): 썸네일 재생성 완료만으로는 [LibraryItem.modifiedAt] 이 바뀌지 않는다(보존) — 썸네일 갱신은
 * 문서 편집이 아니므로 그리드 정렬 키를 밀어올리지 않는다. 재생성은 편집 저장이 아니라 "디스크 썸네일 삭제 →
 * 확보 요청" 으로 일으킨다(편집 저장은 수정 시각을 올린다 — LLR-SAVE-1).
 *
 * [LocalLibraryRepository.awaitThumbnailIdle] 로 생성 완료를 정확히 대기한다 — `Dispatchers.IO` 로 전환한 실
 * `Thread.sleep` 을 재생성 앞뒤에 끼워 넣는다. `runTest` 의 가상 시계 위에서 `kotlinx.coroutines.delay` 는 즉시
 * 소진되어 실제 밀리초 경계를 보장하지 못하고, 같은 밀리초에 끝나면 수정 시각을 덮어쓰는 결함도 값이 같아
 * 보여 false-green 이 난다.
 */
 @Test
 fun LLR_S2_1_regeneration_preservesModifiedAt() = runTest(testDispatcher) {
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val item = repository.createDocument(displayName = "LLR-S2-1")
 repository.awaitThumbnailIdle()
 val before = repository.get(item.id)!!

 withContext(Dispatchers.IO) { Thread.sleep(20) }
 assertThat(File(context.cacheDir, "library/thumbnails/${item.id}.webp").delete()).isTrue()
 assertThat(repository.ensureThumbnail(item.id)).isNotNull()
 repository.awaitThumbnailIdle()
 withContext(Dispatchers.IO) { Thread.sleep(20) }

 val after = repository.get(item.id)!!
 // 재생성이 실제로 반영됐는지(판별력) — 완료 시각은 바뀌고 수정 시각은 그대로다.
 assertThat(after.thumbnailUpdatedAt).isNotEqualTo(before.thumbnailUpdatedAt)
 assertThat(after.modifiedAt).isEqualTo(before.modifiedAt)
 }

 /**
 * LLR-SAVE-1: 편집 저장이 `SAVED` 로 끝나면 항목 수정 시각이 저장 시각으로 올라간다(ADR-0150) — 카드
 * 수정일과 "최근 수정 우선" 정렬이 편집을 반영한다. 저장 직전에 잰 현재 시각 이상이어야 한다.
 */
 @Test
 fun LLR_SAVE_1_saveDocument_advancesModifiedAt() = runTest(testDispatcher) {
 val item = repository.createDocument(displayName = "LLR-SAVE-1")
 repository.awaitThumbnailIdle()
 val before = repository.get(item.id)!!.modifiedAt

 withContext(Dispatchers.IO) { Thread.sleep(20) }
 val saveStartedAt = System.currentTimeMillis()
 val outcome = repository.saveDocument(item.id, documentWithText("save-1", "LLR-SAVE-1 본문"))

 assertThat(outcome).isEqualTo(SaveDocumentOutcome.SAVED)
 val after = repository.get(item.id)!!.modifiedAt
 assertThat(after).isGreaterThan(before)
 assertThat(after).isAtLeast(saveStartedAt)
 }

 /**
 * LLR-SAVE-9 (봉인): 기기 시계가 항목 생성 시각보다 뒤로 가 있어도 편집 저장은 `SAVED` 로 끝나고 수정 시각을
 * 생성 시각으로 둔다 — 항목은 수정 시각 ≥ 생성 시각을 요구하므로, 그대로 "지금" 을 쓰면 본문을 쓴 뒤 항목
 * 반영에서 예외가 나 저장이 매번 실패한다. 생성 시각을 먼 미래(2100-01-01)로 둔 인덱스로 재시작해 만든다.
 */
 @Test
 fun LLR_SAVE_9_clockBehindCreatedAt_savesWithModifiedAtAtCreatedAt() = runTest(testDispatcher) {
 val futureCreatedAt = 4_102_444_800_000L
 val item = repository.createDocument(displayName = "LLR-SAVE-9")
 repository.awaitThumbnailIdle()
 indexFilePath().writeText(
 """
 {
 "schemaVersion": ${LibraryIndexFile.CURRENT_SCHEMA_VERSION},
 "items": [
 {
 "id": "${item.id}",
 "displayName": "LLR-SAVE-9",
 "sourceUri": "${item.sourceUri.replace("\\", "\\\\")}",
 "createdAt": $futureCreatedAt,
 "modifiedAt": $futureCreatedAt
 }
 ],
 "modifiedAt": "2026-10-08T00:00:00Z"
 }
 """.trimIndent(),
 Charsets.UTF_8,
 )
 val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
 val newRepo = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 saveFailureStore = saveFailureStore,
 recoverySnapshotStore = recoverySnapshotStore,
 viewportAnchorStore = viewportAnchorStore,
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 indexStore = indexStore,
 applicationScope = newScope,
 thumbnailGenerator = thumbnailGenerator,
 cacheDir = ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir,
 defaultFileNameGenerator = defaultFileNameGenerator,
 pdfExporter = pdfExporter,
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )
 assertThat(newRepo.get(item.id)!!.createdAt).isEqualTo(futureCreatedAt)

 val outcome = newRepo.saveDocument(item.id, documentWithText("save-9", "LLR-SAVE-9 본문"))
 newRepo.awaitThumbnailIdle()

 assertThat(outcome).isEqualTo(SaveDocumentOutcome.SAVED)
 assertThat(newRepo.get(item.id)!!.modifiedAt).isEqualTo(futureCreatedAt)
 newScope.cancel()
 }

 /** LLR-SAVE-2 (대조): 저장 도중 삭제된 항목의 저장(`TARGET_ABSENT`)은 다른 항목의 수정 시각을 바꾸지 않는다. */
 @Test
 fun LLR_SAVE_2_targetAbsent_leavesOtherItemsModifiedAt() = runTest(testDispatcher) {
 val removed = repository.createDocument(displayName = "LLR-SAVE-2 삭제")
 val kept = repository.createDocument(displayName = "LLR-SAVE-2 유지")
 repository.awaitThumbnailIdle()
 repository.delete(removed.id)
 val keptBefore = repository.get(kept.id)!!.modifiedAt

 withContext(Dispatchers.IO) { Thread.sleep(20) }
 val outcome = repository.saveDocument(removed.id, Document.createEmpty())

 assertThat(outcome).isEqualTo(SaveDocumentOutcome.TARGET_ABSENT)
 assertThat(repository.get(removed.id)).isNull()
 assertThat(repository.get(kept.id)!!.modifiedAt).isEqualTo(keptBefore)
 }

 /** LLR-SAVE-3 (봉인): 본문 쓰기가 예외로 끝나면 예외가 전파되고 항목 수정 시각은 그대로다. */
 @Test
 fun LLR_SAVE_3_writeFailure_propagatesAndKeepsModifiedAt() = runTest(testDispatcher) {
 val item = repository.createDocument(displayName = "LLR-SAVE-3")
 repository.awaitThumbnailIdle()
 val before = repository.get(item.id)!!.modifiedAt
 coEvery { documentRepository.saveDocument(any(), any(), eq(item.sourceUri)) } throws
 java.io.IOException("simulated write failure")

 withContext(Dispatchers.IO) { Thread.sleep(20) }
 val thrown = try {
 repository.saveDocument(item.id, Document.createEmpty())
 null
 } catch (e: java.io.IOException) {
 e
 }

 assertThat(thrown).isNotNull()
 assertThat(repository.get(item.id)!!.modifiedAt).isEqualTo(before)
 }

 /**
 * LLR-SAVE-4 (봉인): 본문을 쓴 뒤 취소가 관측되면 취소가 전파되고 항목 수정 시각은 그대로다 — 편집 저장은
 * 취소 면역 밖이고 호출자가 다음 저장에서 다시 쓴다.
 */
 @Test
 fun LLR_SAVE_4_cancelAfterWrite_propagatesAndKeepsModifiedAt() = runTest(testDispatcher) {
 val item = repository.createDocument(displayName = "LLR-SAVE-4")
 repository.awaitThumbnailIdle()
 val before = repository.get(item.id)!!.modifiedAt
 coEvery { documentRepository.saveDocument(any(), any(), eq(item.sourceUri)) } answers {
 File(thirdArg<String>()).outputStream().use { os -> typenSerializer.serialize(firstArg(), secondArg(), os) }
 throw kotlinx.coroutines.CancellationException("simulated cancel after write")
 }

 withContext(Dispatchers.IO) { Thread.sleep(20) }
 val thrown = try {
 repository.saveDocument(item.id, Document.createEmpty())
 null
 } catch (e: kotlinx.coroutines.CancellationException) {
 e
 }

 assertThat(thrown).isNotNull()
 assertThat(repository.get(item.id)!!.modifiedAt).isEqualTo(before)
 }

 /**
 * LLR-SAVE-5: 편집 저장은 반환 시점에 본문 크기를 항목에 반영한다 — 썸네일 생성이 실패해도 크기가 맞다
 * (크기는 본문을 쓴 연산이 재고, 썸네일 완료는 재지 않는다).
 */
 @Test
 fun LLR_SAVE_5_saveDocument_reflectsFileSizeWithoutThumbnail() = runTest(testDispatcher) {
 thumbnailGenerateResult = false
 val item = repository.createDocument(displayName = "LLR-SAVE-5")
 repository.awaitThumbnailIdle()
 val createdSize = repository.get(item.id)!!.fileSize

 repository.saveDocument(item.id, documentWithText("save-5", "크기 반영 ".repeat(400)))

 val expected = File(item.sourceUri).length()
 assertThat(expected).isNotEqualTo(createdSize)
 assertThat(repository.get(item.id)!!.fileSize).isEqualTo(expected)
 }

 /** LLR-SAVE-6 (대조): 썸네일 생성이 성공하는 경우도 저장 뒤 크기는 본문 파일 길이와 같다. */
 @Test
 fun LLR_SAVE_6_saveDocument_fileSizeWithThumbnail() = runTest(testDispatcher) {
 val item = repository.createDocument(displayName = "LLR-SAVE-6")
 repository.awaitThumbnailIdle()

 repository.saveDocument(item.id, documentWithText("save-6", "크기 반영 ".repeat(400)))
 repository.awaitThumbnailIdle()

 assertThat(repository.get(item.id)!!.fileSize).isEqualTo(File(item.sourceUri).length())
 }

 /**
 * LLR-SAVE-7: 편집 저장은 쓰는 문서의 표시명을 항목 표시명으로 맞춘다 — manifest 표시명이 인덱스 표시명과 같게
 * 유지된다(복구본처럼 옛 표시명을 실은 문서를 저장해도). manifest 는 ZIP 에서 직접 읽는다 —
 * `LibraryIndexStore.parseManifestFromTypen` 은 빈 표시명을 id 로 바꿔 `""` 를 가린다.
 */
 @Test
 fun LLR_SAVE_7_saveDocument_writesItemDisplayNameToManifest() = runTest(testDispatcher) {
 val item = repository.createDocument(displayName = "새 이름")
 repository.awaitThumbnailIdle()
 val base = documentWithText("save-7", "표시명 맞춤")

 repository.saveDocument(item.id, Document(base.id, base.pages, DocumentMetadata(displayName = "옛 이름")))
 assertThat(manifestDisplayName(File(item.sourceUri))).isEqualTo("새 이름")

 repository.saveDocument(item.id, Document(base.id, base.pages, metadata = null))
 assertThat(manifestDisplayName(File(item.sourceUri))).isEqualTo("새 이름")
 }

 /** LLR-SAVE-8 (대조): 표시명이 이미 항목 표시명과 같은 문서를 저장하면 manifest 표시명도 그 값이다. */
 @Test
 fun LLR_SAVE_8_saveDocument_sameDisplayNameKept() = runTest(testDispatcher) {
 val item = repository.createDocument(displayName = "새 이름")
 repository.awaitThumbnailIdle()
 val base = documentWithText("save-8", "같은 표시명")

 repository.saveDocument(item.id, Document(base.id, base.pages, DocumentMetadata(displayName = "새 이름")))

 assertThat(manifestDisplayName(File(item.sourceUri))).isEqualTo("새 이름")
 }

 /** 본문 파일 ZIP 의 manifest 항목을 직접 해석해 표시명을 돌려준다(빈 표시명도 그대로). */
 private fun manifestDisplayName(file: File): String {
 val manifestJson = Json { ignoreUnknownKeys = true }
 java.util.zip.ZipInputStream(file.inputStream()).use { zip ->
 var entry = zip.nextEntry
 while (entry != null) {
 if (entry.name == TypenFormat.MANIFEST_ENTRY_NAME) {
 return manifestJson.decodeFromString(
 com.starpiece.typen.core.storage.serializer.typen.TypenManifest.serializer(),
 zip.readBytes().decodeToString(),
 ).displayName
 }
 entry = zip.nextEntry
 }
 }
 error("manifest.json 항목이 없다: ${file.name}")
 }

 /**
 * LLR-S3-1a (S3 — 레포 측): 동일 id 에 대한 save 연타가 per-id 직렬화(순차 완주)로
 * 처리되어 동시에 두 생성이 같은 tmp 파일을 건드리지 않고, 각 호출이 최종적으로
 * 유효한 최종 파일을 남긴다. 진행 중 생성이 겹치면 즉시 실패시키는 감지용
 * generator 로 위반을 관측한다.
 */
 @Test
 fun LLR_S3_1a_rapidSaveSerializesPerIdGeneration() = runTest(testDispatcher) {
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val concurrentViolation = java.util.concurrent.atomic.AtomicBoolean(false)
 val inFlight = java.util.concurrent.atomic.AtomicBoolean(false)
 val generationCount = java.util.concurrent.atomic.AtomicInteger(0)
 val stagingTargets = java.util.concurrent.CopyOnWriteArrayList<File>()
 val serializingGenerator = object : ThumbnailGenerator {
 override suspend fun generate(document: Document, bodies: BodyLookup, outputFile: File): Boolean {
 stagingTargets.add(outputFile)
 if (!inFlight.compareAndSet(false, true)) {
 concurrentViolation.set(true)
 }
 try {
 kotlinx.coroutines.delay(30)
 outputFile.parentFile?.mkdirs()
 outputFile.writeBytes(byteArrayOf(0x52, 0x49, 0x46, 0x46))
 generationCount.incrementAndGet()
 return true
 } finally {
 inFlight.set(false)
 }
 }
 }
 val serializingRepo = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 saveFailureStore = saveFailureStore,
 recoverySnapshotStore = recoverySnapshotStore,
 viewportAnchorStore = viewportAnchorStore,
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 indexStore = indexStore,
 applicationScope = applicationScope,
 thumbnailGenerator = serializingGenerator,
 cacheDir = context.cacheDir,
 defaultFileNameGenerator = defaultFileNameGenerator,
 pdfExporter = pdfExporter,
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )

 val item = serializingRepo.createDocument(displayName = "LLR-S3-1a 연타")
 // 첫 생성(createDocument 트리거)이 진행 중인 채로 연타 — chain 의 prev?.join() 이
 // per-id 순차 완주를 보장해야 한다.
 serializingRepo.saveDocument(item.id, Document.createEmpty())
 serializingRepo.saveDocument(item.id, Document.createEmpty())

 serializingRepo.awaitThumbnailIdle()

 assertThat(concurrentViolation.get()).isFalse()
 assertThat(generationCount.get()).isEqualTo(3) // createDocument + save 2회 = 순차 완주 3회

 // 생성기는 언제나 tmp 스테이징 경로만 받는다 — 최종 경로는 Repository 의
 // Files.move 원자 교체로만 만들어진다 (S3).
 assertThat(stagingTargets).isNotEmpty()
 stagingTargets.forEach { assertThat(it.name).endsWith(".webp.tmp") }

 val thumbFile = File(context.cacheDir, "library/thumbnails/${item.id}.webp")
 assertThat(thumbFile.exists()).isTrue()
 val tmpFile = File(context.cacheDir, "library/thumbnails/${item.id}.webp.tmp")
 assertThat(tmpFile.exists()).isFalse()
 }

 /**
 * LLR-S3-1b (R4 — CHM 재진입 회귀 가드): 이미 취소된 [CoroutineScope] 에서
 * [LocalLibraryRepository.createDocument] 를 호출해도 (내부적으로
 * 썸네일 생성 시작이 즉시 취소 완료 Job 을 반환) 예외 없이 정상 반환된다.
 *
 * 완료 핸들러를 `ConcurrentHashMap.compute` 매핑 함수 **안**에서 등록하면, 이미 취소된
 * scope 의 `launch` 가 즉시 완료 Job 을 반환할 때 핸들러가 그 자리에서 동기 실행되어
 * `compute` 진행 중 같은 key 를 건드리게 된다 — `ConcurrentHashMap` 계약상 매핑 함수
 * 안에서 같은 맵을 수정하는 것은 금지되며 동작이 정의되지 않는다(구현에 따라 예외 또는
 * 무한 대기). 등록을 `compute` 밖에서 수행하면 이 상황 자체가 성립하지 않는다.
 */
 @Test
 fun LLR_S3_1b_cancelledScopeLaunchDoesNotThrow() = runTest(testDispatcher) {
 val cancelledScope = CoroutineScope(SupervisorJob())
 cancelledScope.cancel()
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val cancelledRepo = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 saveFailureStore = saveFailureStore,
 recoverySnapshotStore = recoverySnapshotStore,
 viewportAnchorStore = viewportAnchorStore,
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 indexStore = indexStore,
 applicationScope = cancelledScope,
 thumbnailGenerator = thumbnailGenerator,
 cacheDir = context.cacheDir,
 defaultFileNameGenerator = defaultFileNameGenerator,
 pdfExporter = pdfExporter,
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )

 val item = cancelledRepo.createDocument(displayName = "LLR-S3-1b 취소 scope")

 assertThat(item.id).isNotEmpty()
 }

 /**
 * LLR-IDX-1 (R8): [LibraryItem.thumbnailUpdatedAt] 필드가 없는 구 스키마 인덱스도
 * loose 호환(`ignoreUnknownKeys` + default null)으로 정상 로드된다 —
 * [LibraryIndexFile.CURRENT_SCHEMA_VERSION] 변경 없이 forward-compat 이 성립함을 고정.
 */
 @Test
 fun LLR_IDX_1_loadsOldSchemaIndexWithoutThumbnailUpdatedAt() = runTest(testDispatcher) {
 val item = repository.createDocument(displayName = "LLR-IDX-1 구 스키마")
 repository.awaitThumbnailIdle()

 // thumbnailUpdatedAt 키 자체가 없는 구 스키마 인덱스로 직접 덮어쓴다.
 val oldSchemaJson = """
 {
 "schemaVersion": 1,
 "items": [
 {
 "id": "${item.id}",
 "displayName": "${item.displayName}",
 "sourceUri": "${item.sourceUri.replace("\\", "\\\\")}",
 "createdAt": ${item.createdAt},
 "modifiedAt": ${item.modifiedAt}
 }
 ],
 "modifiedAt": "2026-01-01T00:00:00Z"
 }
 """.trimIndent()
 indexFilePath().writeText(oldSchemaJson, Charsets.UTF_8)

 val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val newRepo = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 saveFailureStore = saveFailureStore,
 recoverySnapshotStore = recoverySnapshotStore,
 viewportAnchorStore = viewportAnchorStore,
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 indexStore = indexStore,
 applicationScope = newScope,
 thumbnailGenerator = thumbnailGenerator,
 cacheDir = context.cacheDir,
 defaultFileNameGenerator = defaultFileNameGenerator,
 pdfExporter = pdfExporter,
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )

 val restored = newRepo.get(item.id)
 assertThat(restored).isNotNull()
 assertThat(restored!!.id).isEqualTo(item.id)
 assertThat(restored.thumbnailUpdatedAt).isNull()
 assertThat(LibraryIndexFile.CURRENT_SCHEMA_VERSION).isEqualTo(1)
 newScope.cancel()
 }

 // ================================================================
 // ensureThumbnail — 단일-flight 썸네일 보장 API (LLR-ET-1~4)
 // ================================================================

 /**
 * LLR-ET-1: 썸네일 파일이 이미 존재하면 절대 경로를 즉시 반환하고 렌더를 트리거하지 않는다
 * (fast path — 렌더 0회).
 */
 @Test
 fun LLR_ET_1_ensureThumbnail_fastPathWhenFileExists_noRegeneration() = runTest(testDispatcher) {
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val item = repository.createDocument(displayName = "LLR-ET-1 fast-path")
 repository.awaitThumbnailIdle()

 val finalFile = File(context.cacheDir, "library/thumbnails/${item.id}.webp")
 assertThat(finalFile.exists()).isTrue()
 val baselineCount = generatedThumbnailFiles.size

 val path = repository.ensureThumbnail(item.id)

 assertThat(path).isEqualTo(finalFile.absolutePath)
 assertThat(generatedThumbnailFiles.size).isEqualTo(baselineCount)
 }

 /**
 * LLR-ET-2: 썸네일 파일이 부재하면 문서를 로드해 생성한 뒤 그 절대 경로를 반환한다.
 */
 @Test
 fun LLR_ET_2_ensureThumbnail_generatesWhenFileAbsent_returnsPath() = runTest(testDispatcher) {
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val item = repository.createDocument(displayName = "LLR-ET-2 부재")
 repository.awaitThumbnailIdle()

 val finalFile = File(context.cacheDir, "library/thumbnails/${item.id}.webp")
 assertThat(finalFile.delete()).isTrue()
 assertThat(finalFile.exists()).isFalse()
 val baselineCount = generatedThumbnailFiles.size

 val path = repository.ensureThumbnail(item.id)

 assertThat(path).isEqualTo(finalFile.absolutePath)
 assertThat(finalFile.exists()).isTrue()
 assertThat(generatedThumbnailFiles.size).isEqualTo(baselineCount + 1)
 }

 /**
 * LLR-ET-3: 문서 로드가 실패하면 `null` 을 반환하고, 생성 시도(렌더러 호출) 자체를 하지 않는다.
 */
 @Test
 fun LLR_ET_3_ensureThumbnail_documentLoadFailure_returnsNull() = runTest(testDispatcher) {
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val item = repository.createDocument(displayName = "LLR-ET-3 로드 실패")
 repository.awaitThumbnailIdle()

 val finalFile = File(context.cacheDir, "library/thumbnails/${item.id}.webp")
 assertThat(finalFile.delete()).isTrue()
 coEvery { documentRepository.openForOperation(any()) } throws
 FileNotFoundException("simulated load failure for ensureThumbnail")
 val baselineCount = generatedThumbnailFiles.size

 val path = repository.ensureThumbnail(item.id)

 assertThat(path).isNull()
 assertThat(generatedThumbnailFiles.size).isEqualTo(baselineCount)
 }

 /**
 * LLR-ET-4: [itemId] 에 진행 중인 백그라운드 생성 Job 이 있으면 그 완료에 합류하고, 새 생성을
 * 중복 트리거하지 않는다 — 전체 생성 호출 횟수가 정확히 1회로 유지된다.
 */
 @Test
 fun LLR_ET_4_ensureThumbnail_joinsInProgressJob_singleGeneration() = runTest(testDispatcher) {
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val generationCount = java.util.concurrent.atomic.AtomicInteger(0)
 val delayedGenerator = object : ThumbnailGenerator {
 override suspend fun generate(document: Document, bodies: BodyLookup, outputFile: File): Boolean {
 generationCount.incrementAndGet()
 kotlinx.coroutines.delay(50)
 outputFile.parentFile?.mkdirs()
 outputFile.writeBytes(byteArrayOf(0x52, 0x49, 0x46, 0x46))
 return true
 }
 }
 val delayedRepo = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 saveFailureStore = saveFailureStore,
 recoverySnapshotStore = recoverySnapshotStore,
 viewportAnchorStore = viewportAnchorStore,
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 indexStore = indexStore,
 applicationScope = applicationScope,
 thumbnailGenerator = delayedGenerator,
 cacheDir = context.cacheDir,
 defaultFileNameGenerator = defaultFileNameGenerator,
 pdfExporter = pdfExporter,
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )

 // createDocument 는 썸네일 생성을 fire-and-forget 으로 launch 만 하고
 // 반환하므로, 이 시점에는 generate() 가 delay(50) 안에서 진행 중일 가능성이 높다 —
 // ensureThumbnail 이 그 진행 중 Job 에 합류해야 한다.
 val item = delayedRepo.createDocument(displayName = "LLR-ET-4 진행중 합류")

 // 경합창을 놓쳐 fast path 로 빠지면 generationCount==1 이 그대로 성립해 커버리지가
 // 조용히 소실된다 — 최종 파일이 아직 없음을 고정해 그 실행을 즉시 실패시킨다.
 val expectedFinal = File(context.cacheDir, "library/thumbnails/${item.id}.webp")
 assertThat(expectedFinal.exists()).isFalse()

 val path = delayedRepo.ensureThumbnail(item.id)

 assertThat(path).isNotNull()
 assertThat(File(path!!).exists()).isTrue()
 assertThat(generationCount.get()).isEqualTo(1)
 }

 /**
 * LLR-ET-5: 렌더 자체가 실패하면(생성기 `false` 반환 → 최종 파일 미생성) `null` 을 반환한다.
 * 도메인 KDoc 이 선언한 "생성 실패 시 null" 계약 중 렌더 실패 갈래를 고정한다
 * (LLR-ET-3 은 문서 로드 실패 갈래).
 */
 @Test
 fun LLR_ET_5_ensureThumbnail_renderFailure_returnsNull() = runTest(testDispatcher) {
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val item = repository.createDocument(displayName = "LLR-ET-5 렌더 실패")
 repository.awaitThumbnailIdle()

 val finalFile = File(context.cacheDir, "library/thumbnails/${item.id}.webp")
 assertThat(finalFile.delete()).isTrue()
 thumbnailGenerateResult = false
 val baselineCount = generatedThumbnailFiles.size

 val path = repository.ensureThumbnail(item.id)

 assertThat(path).isNull()
 // 렌더는 시도됐고(호출 1회 증가) 최종 파일은 만들어지지 않았다.
 assertThat(generatedThumbnailFiles.size).isEqualTo(baselineCount + 1)
 assertThat(finalFile.exists()).isFalse()
 }

 /**
 * LLR-ET-6 (LLR-S3-1 의 ensureThumbnail 몫): 동일 id 에 대한 save 연타 도중
 * [LocalLibraryRepository.ensureThumbnail] 이 동시에 진입해도 per-id 직렬화가 유지되어
 * tmp 충돌·부분 파일이 발생하지 않고, 최종 파일과 반환 경로가 모두 유효하다.
 */
 @Test
 fun LLR_ET_6_saveBurstWithConcurrentEnsureThumbnail_staysSerialized() = runTest(testDispatcher) {
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val concurrentViolation = java.util.concurrent.atomic.AtomicBoolean(false)
 val inFlight = java.util.concurrent.atomic.AtomicBoolean(false)
 val stagingTargets = java.util.concurrent.CopyOnWriteArrayList<File>()
 val serializingGenerator = object : ThumbnailGenerator {
 override suspend fun generate(document: Document, bodies: BodyLookup, outputFile: File): Boolean {
 stagingTargets.add(outputFile)
 if (!inFlight.compareAndSet(false, true)) {
 concurrentViolation.set(true)
 }
 try {
 kotlinx.coroutines.delay(20)
 outputFile.parentFile?.mkdirs()
 outputFile.writeBytes(byteArrayOf(0x52, 0x49, 0x46, 0x46))
 return true
 } finally {
 inFlight.set(false)
 }
 }
 }
 val burstRepo = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 saveFailureStore = saveFailureStore,
 recoverySnapshotStore = recoverySnapshotStore,
 viewportAnchorStore = viewportAnchorStore,
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 indexStore = indexStore,
 applicationScope = applicationScope,
 thumbnailGenerator = serializingGenerator,
 cacheDir = context.cacheDir,
 defaultFileNameGenerator = defaultFileNameGenerator,
 pdfExporter = pdfExporter,
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )

 val item = burstRepo.createDocument(displayName = "LLR-ET-6 동시 진입")
 burstRepo.saveDocument(item.id, Document.createEmpty())

 // 생성이 진행 중인 상태에서 표시 계층 경로가 동시에 진입한다.
 val ensured = burstRepo.ensureThumbnail(item.id)

 burstRepo.saveDocument(item.id, Document.createEmpty())
 burstRepo.awaitThumbnailIdle()

 assertThat(concurrentViolation.get()).isFalse()
 assertThat(ensured).isNotNull()
 assertThat(stagingTargets).isNotEmpty()
 stagingTargets.forEach { assertThat(it.name).endsWith(".webp.tmp") }

 val finalFile = File(context.cacheDir, "library/thumbnails/${item.id}.webp")
 assertThat(finalFile.exists()).isTrue()
 assertThat(finalFile.readBytes()).isEqualTo(byteArrayOf(0x52, 0x49, 0x46, 0x46))
 assertThat(File(context.cacheDir, "library/thumbnails/${item.id}.webp.tmp").exists()).isFalse()
 }

 /**
 * LLR-ET-7: 본문 로드가 실패한 항목은 그 실패를 기억해, 다음 확보 요청이 본문을 다시 로드하지 않고
 * 바로 `null` 을 돌려준다 — Library 그리드가 화면 밖 카드를 버렸다 다시 합성할 때마다 손상 문서를
 * 전체 로드하지 않게 한다.
 *
 * 생성 단계의 썸네일 생성은 성공해야 한다 — 생성 때 렌더가 실패하면 그 실패도 기억돼 첫 확보부터
 * 로드를 하지 않으므로 "로드 1회" 오라클이 성립하지 않는다.
 */
 @Test
 fun LLR_ET_7_ensureThumbnail_remembersLoadFailure_loadsOnce() = runTest(testDispatcher) {
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val item = repository.createDocument(displayName = "LLR-ET-7 실패 기억")
 repository.awaitThumbnailIdle()

 val finalFile = File(context.cacheDir, "library/thumbnails/${item.id}.webp")
 assertThat(finalFile.delete()).isTrue()
 coEvery { documentRepository.openForOperation(any()) } throws
 FileNotFoundException("simulated load failure for remembered-failure guard")

 val first = repository.ensureThumbnail(item.id)
 val second = repository.ensureThumbnail(item.id)

 assertThat(first).isNull()
 assertThat(second).isNull()
 coVerify(exactly = 1) { documentRepository.openForOperation(any()) }
 }

 /**
 * LLR-ET-8: 편집 저장이 띄운 썸네일 생성이 기억된 로드 실패를 버린다 — 저장 뒤 디스크 썸네일이 다시
 * 사라지면 확보가 본문을 다시 로드해 만든다. 디스크 파일을 지워 빠른 경로를 막았으므로, 경로가
 * 돌아오고 로드 횟수가 1 늘어난 것은 기억 해제를 관측한 것이다.
 *
 * 해제 지점은 둘이다 — 생성 요청 등록과 생성 성공. 이 테스트는 둘 중 하나라도 남아 있으면 통과한다
 * (요청 등록 때의 해제는 뒤이은 생성의 성공 · 실패가 기억을 다시 정하므로 따로 관측되지 않는다).
 * 기억이 아예 없는 저장소에서도 통과하는 대조 leg 로, [LLR_ET_7_ensureThumbnail_remembersLoadFailure_loadsOnce]
 * 와 짝을 이룬다.
 */
 @Test
 fun LLR_ET_8_saveDocument_clearsRememberedFailure() = runTest(testDispatcher) {
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val item = repository.createDocument(displayName = "LLR-ET-8 기억 해제")
 repository.awaitThumbnailIdle()

 val finalFile = File(context.cacheDir, "library/thumbnails/${item.id}.webp")
 assertThat(finalFile.delete()).isTrue()
 coEvery { documentRepository.openForOperation(any()) } throws
 FileNotFoundException("simulated load failure before save")
 assertThat(repository.ensureThumbnail(item.id)).isNull()
 coVerify(exactly = 1) { documentRepository.openForOperation(any()) }

 coEvery { documentRepository.openForOperation(any()) } returns OpenedDocument(Document.createEmpty(), MemoryBodyStore())
 repository.saveDocument(item.id, Document.createEmpty())
 repository.awaitThumbnailIdle()
 assertThat(finalFile.delete()).isTrue()

 val path = repository.ensureThumbnail(item.id)

 assertThat(path).isNotNull()
 assertThat(File(path!!).exists()).isTrue()
 coVerify(exactly = 2) { documentRepository.openForOperation(any()) }
 }

 /**
 * LLR-ET-9: 렌더가 실패한 항목도 그 실패를 기억해, 다음 확보 요청이 본문을 다시 로드 · 렌더하지 않고
 * 바로 `null` 을 돌려준다 (LLR-ET-7 은 로드 실패 갈래).
 */
 @Test
 fun LLR_ET_9_ensureThumbnail_remembersRenderFailure_rendersOnce() = runTest(testDispatcher) {
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val item = repository.createDocument(displayName = "LLR-ET-9 렌더 실패 기억")
 repository.awaitThumbnailIdle()
 assertThat(generatedThumbnailFiles).hasSize(1)

 val finalFile = File(context.cacheDir, "library/thumbnails/${item.id}.webp")
 assertThat(finalFile.delete()).isTrue()
 thumbnailGenerateResult = false

 val first = repository.ensureThumbnail(item.id)
 val second = repository.ensureThumbnail(item.id)

 assertThat(first).isNull()
 assertThat(second).isNull()
 assertThat(generatedThumbnailFiles).hasSize(2)
 coVerify(exactly = 1) { documentRepository.openForOperation(any()) }
 }

 /**
 * LLR-ET-10: 본문 로드가 메모리 부족([OutOfMemoryError])으로 끝나도 예외 로드 실패(LLR-ET-7)와 같이 실패를
 * 기억하고 `null` 을 돌려준다 — `Error` 가 확보 밖으로 새면 Library 카드의 코루틴에서 앱이 종료된다.
 */
 @Test
 fun LLR_ET_10_ensureThumbnail_outOfMemoryLoad_remembersFailure_loadsOnce() = runTest(testDispatcher) {
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val item = repository.createDocument(displayName = "LLR-ET-10 메모리 부족")
 repository.awaitThumbnailIdle()

 val finalFile = File(context.cacheDir, "library/thumbnails/${item.id}.webp")
 assertThat(finalFile.delete()).isTrue()
 coEvery { documentRepository.openForOperation(any()) } throws
 OutOfMemoryError("simulated out-of-memory load for ensureThumbnail")

 val first = repository.ensureThumbnail(item.id)
 val second = repository.ensureThumbnail(item.id)

 assertThat(first).isNull()
 assertThat(second).isNull()
 coVerify(exactly = 1) { documentRepository.openForOperation(any()) }
 }

 // ================================================================
 // 썸네일 렌더 규약 1회 purge (LLR-PURGE-1~5)
 //
 // 각 테스트는 shared `repository`(setup() 에서 이미 백그라운드 initJob 이 진행 중)와
 // 격리하기 위해, `context.cacheDir` 대신 테스트 전용 하위 디렉터리를 cacheDir 로 주입한
 // 별도 Repository 인스턴스를 사용한다 — repository 자신의 initJob 도 동일 purge 로직을
 // 수행하므로, 같은 cacheDir 를 공유하면 두 purge 호출이 경합해 테스트가 세팅한 파일을
 // 의도하지 않은 시점에 지워 버릴 수 있다.
 // ================================================================

 private fun isolatedThumbnailCacheDir(context: android.content.Context): File =
 File(context.cacheDir, "purge-test-${java.util.UUID.randomUUID()}")

 /**
 * LLR-PURGE-1: 마커 파일이 없으면(렌더 규약 축 도입 이전 세대 = 1 로 간주) 최초 로드 시
 * 썸네일 디스크 캐시 전체가 purge 되고, 마커가 현재 렌더
 * 규약 버전으로 새로 기록된다.
 */
 @Test
 fun LLR_PURGE_1_noMarker_purgesDiskAndWritesMarker() = runTest(testDispatcher) {
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val isolatedCacheDir = isolatedThumbnailCacheDir(context)
 val thumbDir = File(isolatedCacheDir, "library/thumbnails")
 thumbDir.mkdirs()
 val staleFile = File(thumbDir, "stale-item.webp")
 staleFile.writeBytes(byteArrayOf(1, 2, 3))

 val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
 val newRepo = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 saveFailureStore = saveFailureStore,
 recoverySnapshotStore = recoverySnapshotStore,
 viewportAnchorStore = viewportAnchorStore,
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 indexStore = indexStore,
 applicationScope = newScope,
 thumbnailGenerator = thumbnailGenerator,
 cacheDir = isolatedCacheDir,
 defaultFileNameGenerator = defaultFileNameGenerator,
 pdfExporter = pdfExporter,
 thumbnailDispatcher = testDispatcher,
 lockDispatcher = testDispatcher,
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )

 // get() 은 initJob 완료(= performLoadAndReconcile 완료, 곧 purge 완료)를 join 으로 보장한다.
 newRepo.get("무관한-id")

 assertThat(staleFile.exists()).isFalse()
 val marker = File(thumbDir, ".render-contract")
 assertThat(marker.exists()).isTrue()
 assertThat(marker.readText().trim()).isEqualTo("6")
 newScope.cancel()
 }

 /**
 * LLR-PURGE-2: 마커가 현재 렌더 규약 버전과 일치하면 purge 하지 않는다 — 기존
 * 디스크 썸네일 파일이 그대로 보존된다.
 */
 @Test
 fun LLR_PURGE_2_matchingMarker_doesNotPurgeExistingFiles() = runTest(testDispatcher) {
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val isolatedCacheDir = isolatedThumbnailCacheDir(context)
 val thumbDir = File(isolatedCacheDir, "library/thumbnails")
 thumbDir.mkdirs()
 val preservedFile = File(thumbDir, "preserved-item.webp")
 preservedFile.writeBytes(byteArrayOf(4, 5, 6))
 File(thumbDir, ".render-contract").writeText("6")

 val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
 val newRepo = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 saveFailureStore = saveFailureStore,
 recoverySnapshotStore = recoverySnapshotStore,
 viewportAnchorStore = viewportAnchorStore,
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 indexStore = indexStore,
 applicationScope = newScope,
 thumbnailGenerator = thumbnailGenerator,
 cacheDir = isolatedCacheDir,
 defaultFileNameGenerator = defaultFileNameGenerator,
 pdfExporter = pdfExporter,
 thumbnailDispatcher = testDispatcher,
 lockDispatcher = testDispatcher,
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )

 newRepo.get("무관한-id")

 assertThat(preservedFile.exists()).isTrue()
 assertThat(preservedFile.readBytes()).isEqualTo(byteArrayOf(4, 5, 6))
 newScope.cancel()
 }

 /**
 * LLR-PURGE-3: 마커가 존재하지만 값이 현재 렌더 규약 버전과 다르면(향후 규약 변경
 * 시나리오) 다시 purge 하고 마커를 현재 버전으로 재기록한다.
 */
 @Test
 fun LLR_PURGE_3_mismatchedMarker_rePurgesAndRewritesMarker() = runTest(testDispatcher) {
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val isolatedCacheDir = isolatedThumbnailCacheDir(context)
 val thumbDir = File(isolatedCacheDir, "library/thumbnails")
 thumbDir.mkdirs()
 val staleFile = File(thumbDir, "stale-item.webp")
 staleFile.writeBytes(byteArrayOf(7, 8, 9))
 File(thumbDir, ".render-contract").writeText("1")

 val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
 val newRepo = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 saveFailureStore = saveFailureStore,
 recoverySnapshotStore = recoverySnapshotStore,
 viewportAnchorStore = viewportAnchorStore,
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 indexStore = indexStore,
 applicationScope = newScope,
 thumbnailGenerator = thumbnailGenerator,
 cacheDir = isolatedCacheDir,
 defaultFileNameGenerator = defaultFileNameGenerator,
 pdfExporter = pdfExporter,
 thumbnailDispatcher = testDispatcher,
 lockDispatcher = testDispatcher,
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )

 newRepo.get("무관한-id")

 assertThat(staleFile.exists()).isFalse()
 val marker = File(thumbDir, ".render-contract")
 assertThat(marker.exists()).isTrue()
 assertThat(marker.readText().trim()).isEqualTo("6")
 newScope.cancel()
 }

 /**
 * LLR-PURGE-4 (시나리오 B): mutation([createDocument])이 `initJob` 보다 먼저 mutex 를
 * 잡는 진입 순서에서도, purge 는 그 mutation 이 만든 항목의 `_items` 반영과 썸네일
 * 생성 launch 보다 먼저 끝난다.
 *
 * 시나리오 B 는 '유도' 가 아니라 **강제**한다 — `newRepo` 의 `applicationScope` 에 이 테스트가
 * 절대 advance 하지 않는 별도 스케줄러의 [StandardTestDispatcher] 를 주입해 `initJob` 이
 * 큐에만 머물게 한다. 따라서 `performLoadAndReconcile`(= purge)에 도달하는 경로는
 * [LocalLibraryRepository.createDocument] → `ensureLoadedInternal` 하나뿐이다.
 * (썸네일 생성은 `thumbnailDispatcher` 기본값 = 실 스레드로 돌기 때문에 그대로 완주한다.)
 *
 * 두 절을 각각 단언한다:
 * 1. purge 가 `_items` 의 첫 non-empty emit 보다 먼저 끝난다 — 첫 emit 순간에 마커가 이미
 *    기록돼 있는지를 unconfined 수집기로 그 자리에서 관측한다. 순서가 역전되면 이미 화면에
 *    뜬 카드가 `thumbnailUpdatedAt` 불변으로 재조회를 트리거하지 못한다 (R6).
 * 2. purge 가 모든 썸네일 생성 launch 보다 먼저 끝난다 — 새 항목의 썸네일이 살아남는다
 *    (역전 시 purge 가 방금 만든 파일을 삼킨다).
 */
 @Test
 fun LLR_PURGE_4_scenarioB_mutationFirst_purgesBeforeItemEmitAndGeneration() = runTest(testDispatcher) {
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val isolatedCacheDir = isolatedThumbnailCacheDir(context)
 val thumbDir = File(isolatedCacheDir, "library/thumbnails")
 thumbDir.mkdirs()
 val staleFile = File(thumbDir, "stale-item.webp")
 staleFile.writeBytes(byteArrayOf(1, 2, 3))
 val marker = File(thumbDir, ".render-contract")

 // 이 테스트가 절대 advance 하지 않는 스케줄러 — initJob 은 큐에만 머문다.
 val idleDispatcher = StandardTestDispatcher(TestCoroutineScheduler())
 val newScope = CoroutineScope(SupervisorJob() + idleDispatcher)
 val newRepo = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 saveFailureStore = saveFailureStore,
 recoverySnapshotStore = recoverySnapshotStore,
 viewportAnchorStore = viewportAnchorStore,
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 indexStore = indexStore,
 applicationScope = newScope,
 thumbnailGenerator = thumbnailGenerator,
 cacheDir = isolatedCacheDir,
 defaultFileNameGenerator = defaultFileNameGenerator,
 pdfExporter = pdfExporter,
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )

 // _items 의 첫 non-empty emit 순간에 마커가 이미 있었는지를 그 자리에서 포착한다.
 // Unconfined 수집기는 emit 스레드에서 즉시 재개되므로 '검증 시점' 이 아니라
 // 'emit 시점' 의 상태를 관측한다.
 var markerAtFirstItemEmit: Boolean? = null
 val collectJob = launch(Dispatchers.Unconfined) {
 newRepo.observeAll().collect { items ->
 if (items.isNotEmpty() && markerAtFirstItemEmit == null) {
 markerAtFirstItemEmit = marker.isFile
 }
 }
 }

 // initJob 이 영구히 큐에 머무는 상태이므로, purge 에 도달하는 경로는
 // createDocument → ensureLoadedInternal 뿐이다 (시나리오 B 강제).
 val item = newRepo.createDocument(displayName = "LLR-PURGE-4 시나리오 B")
 newRepo.awaitThumbnailIdle()
 collectJob.cancel()

 // (1) purge 가 _items 첫 emit 보다 선행
 assertThat(markerAtFirstItemEmit).isTrue()

 assertThat(staleFile.exists()).isFalse()
 assertThat(marker.exists()).isTrue()
 assertThat(marker.readText().trim()).isEqualTo("6")
 // (2) purge 가 새 항목의 생성보다 뒤에 실행됐다면 아래 파일도 함께 지워졌을 것이다.
 val newItemThumb = File(thumbDir, "${item.id}.webp")
 assertThat(newItemThumb.exists()).isTrue()
 newScope.cancel()
 }

 /**
 * LLR-PURGE-5: 마커가 직전 세대 값("5" — 페이지 그림자 · 테두리가 썸네일에 그려지던 렌더 규약)이면
 * 현재 버전과 불일치이므로 다시 purge 하고 마커를 현재 버전("6")으로 재기록한다.
 * LLR-PURGE-3 과 같은 구조이나 "1"(축 도입 이전 전체)이 아니라 "5"(바로 이전 세대)
 * 하나만 어긋난 경우를 별도로 봉인한다.
 */
 @Test
 fun LLR_PURGE_5_previousGenerationMarker_rePurgesAndRewritesMarker() = runTest(testDispatcher) {
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val isolatedCacheDir = isolatedThumbnailCacheDir(context)
 val thumbDir = File(isolatedCacheDir, "library/thumbnails")
 thumbDir.mkdirs()
 val staleFile = File(thumbDir, "stale-item.webp")
 staleFile.writeBytes(byteArrayOf(7, 8, 9))
 File(thumbDir, ".render-contract").writeText("5")

 val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
 val newRepo = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 saveFailureStore = saveFailureStore,
 recoverySnapshotStore = recoverySnapshotStore,
 viewportAnchorStore = viewportAnchorStore,
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 indexStore = indexStore,
 applicationScope = newScope,
 thumbnailGenerator = thumbnailGenerator,
 cacheDir = isolatedCacheDir,
 defaultFileNameGenerator = defaultFileNameGenerator,
 pdfExporter = pdfExporter,
 thumbnailDispatcher = testDispatcher,
 lockDispatcher = testDispatcher,
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )

 newRepo.get("무관한-id")

 assertThat(staleFile.exists()).isFalse()
 val marker = File(thumbDir, ".render-contract")
 assertThat(marker.exists()).isTrue()
 assertThat(marker.readText().trim()).isEqualTo("6")
 newScope.cancel()
 }

 /**
 * T20: 동시성 (Mutex) — 여러 createDocument 병렬.
 *
 * Mutex 직렬화로 인덱스가 손상되지 않고 모든 항목이 정상 보존되어야 함.
 */
 @Test
 fun T20_concurrentCreateDocuments_allPersisted() = runTest(testDispatcher) {
 // 5개 동시 생성
 val items = (1..5).map {
 repository.createDocument(displayName = "T20 문서 $it")
 }

 // 모든 항목이 고유 ID + 인덱스에 존재
 val ids = items.map { it.id }.toSet()
 assertThat(ids).hasSize(5)

 val all = repository.observeAll().first()
 assertThat(all).hasSize(5)
 assertThat(all.map { it.id }.toSet()).isEqualTo(ids)

 // 배경 썸네일 Job 의 indexStore.save 를 모두 소진시킨 뒤 인덱스 파일을 읽는다.
 repository.awaitThumbnailIdle()

 // 인덱스 파일에 모든 항목 포함
 val indexText = indexFilePath().readText(Charsets.UTF_8)
 items.forEach { item ->
 assertThat(indexText).contains(item.id)
 }
 }

 // ================================================================
 // Import / Export / fileSize / DefaultFileNameGenerator
 // (T26~T36 — T21~T25 는 썸네일 점유)
 // ================================================================

 /**
 * 외부 .typen 파일을 시뮬레이션하기 위해 내부 cacheDir 에 작성한 후
 * `file://` URI 로 노출합니다. ContentResolver 는 file URI 의 openInputStream 을
 * 자연 처리하므로 SAF 흐름과 동치 검증 가능합니다.
 */
 private fun createExternalTypenFile(displayName: String): Pair<File, android.net.Uri> {
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val externalDir = File(context.cacheDir, "external-test").apply { mkdirs() }
 val externalFile = File(externalDir, "external-${System.nanoTime()}.typen")
 // — 표시명 인자 없음 + metadata SSoT
 writeTypenWithDisplayName(externalFile, displayName)
 return externalFile to android.net.Uri.fromFile(externalFile)
 }

 /**
 * T26: importFromStream 성공 — 새 UUID + 문서 metadata 표시명 폴백 + fileSize 측정
 *
 * 호출자가 InputStream 직접 보유 (file.inputStream() use 블록)하여 전달한다.
 */
 @Test
 fun T26_importFromStream_success() = runTest(testDispatcher) {
 val (externalFile, _) = createExternalTypenFile("T26 외부 문서")
 assertThat(externalFile.exists()).isTrue()

 // displayName = null → 문서 metadata 표시명 폴백 ("T26 외부 문서")
 val item = externalFile.inputStream().use { input ->
 repository.importFromStream(input, displayName = null)
 }

 // 새 UUID (외부 파일과 다른 ID 보장 — D3)
 assertThat(item.id).isNotEmpty()
 assertThat(item.displayName).isEqualTo("T26 외부 문서")

 // 내부 baseDir 에 다시 써서 등재됨 — 외부 파일과 내용은 같고 바이트는 다를 수 있다
 assertThat(item.sourceUri).isNotEqualTo(externalFile.absolutePath)
 assertThat(item.sourceUri).startsWith(testLibraryFiles().getDefaultDirectory())
 assertThat(File(item.sourceUri).exists()).isTrue()

 // fileSize 측정됨
 assertThat(item.fileSize).isNotNull()
 assertThat(item.fileSize!!).isGreaterThan(0L)
 assertThat(item.fileSize).isEqualTo(File(item.sourceUri).length())

 // observeAll 추가
 val all = repository.observeAll().first()
 assertThat(all.map { it.id }).contains(item.id)
 }

 /**
 * T26b: importFromStream 의 displayName 우선순위 — 호출자 전달 displayName 우선,
 * null 시 문서 metadata 표시명 폴백.
 */
 @Test
 fun T26b_importFromStream_displayNamePriority() = runTest(testDispatcher) {
 val (externalFile, _) = createExternalTypenFile("manifest 이름")

 // 호출자 displayName 명시 → 문서 표시명 무시하고 호출자 값 사용
 val item = externalFile.inputStream().use { input ->
 repository.importFromStream(input, displayName = "SAF 이름")
 }
 assertThat(item.displayName).isEqualTo("SAF 이름")
 }

 /**
 * T26c: 인자 표시명이 없고 문서 metadata 표시명도 비었으면 기본 표시명 생성기가 고른 이름을 쓴다 — 스테이징 파일
 * 이름(`import-…`)이 표시명이 되지 않는다.
 */
 @Test
 fun T26c_importFromStream_blankManifestName_usesDefaultName() = runTest(testDispatcher) {
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val externalDir = File(context.cacheDir, "external-test").apply { mkdirs() }
 val externalFile = File(externalDir, "external-blank-${System.nanoTime()}.typen")
 externalFile.outputStream().use { os -> typenSerializer.serialize(Document.createEmpty(), os) }

 val item = externalFile.inputStream().use { input -> repository.importFromStream(input, displayName = null) }

 assertThat(item.displayName).isEqualTo("새 문서")
 }

 /** T26d (대조): 인자 표시명이 없으면 비지 않은 문서 metadata 표시명을 쓴다. */
 @Test
 fun T26d_importFromStream_manifestNameUsedWhenArgumentAbsent() = runTest(testDispatcher) {
 val (externalFile, _) = createExternalTypenFile("회의록")

 val item = externalFile.inputStream().use { input -> repository.importFromStream(input, displayName = null) }

 assertThat(item.displayName).isEqualTo("회의록")
 }

 /** T27: importFromStream 의 D3 (새 UUID) — 동일 파일 두 번 import 시 별개 항목 */
 @Test
 fun T27_importFromStream_alwaysNewUuid() = runTest(testDispatcher) {
 val (externalFile, _) = createExternalTypenFile("T27 중복 import")

 val first = externalFile.inputStream().use { input ->
 repository.importFromStream(input, displayName = null)
 }
 val second = externalFile.inputStream().use { input ->
 repository.importFromStream(input, displayName = null)
 }

 assertThat(first.id).isNotEqualTo(second.id)
 assertThat(first.sourceUri).isNotEqualTo(second.sourceUri)
 assertThat(File(first.sourceUri).exists()).isTrue()
 assertThat(File(second.sourceUri).exists()).isTrue()

 val all = repository.observeAll().first()
 assertThat(all).hasSize(2)
 }

 /**
 * T28: importFromStream 손상 .typen (ZIP 형식 아님) → 스테이징 복사의 앞부분 판정이
 * [InvalidTypenFormatException] (reason=[InvalidTypenFormatException.Reason.NOT_A_ZIP]) 로
 * 거부하고, 인덱스·library 디렉토리는 무변경이다.
 */
 @Test
 fun T28_importFromStream_corruptedTypen_throws() = runTest(testDispatcher) {
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val corruptDir = File(context.cacheDir, "external-corrupt").apply { mkdirs() }
 val corruptFile = File(corruptDir, "corrupt-${System.nanoTime()}.typen")
 corruptFile.writeText("not a zip file")

 // 첫 로드를 끝낸 뒤 기준을 잰다 — 인덱스 파일이 없으면 첫 로드가 재구성한 인덱스를 저장한다.
 repository.get("load-barrier")
 val baseDirCountBefore = File(testLibraryFiles().getDefaultDirectory()).listFiles()?.size ?: 0

 var thrown: Throwable? = null
 try {
 corruptFile.inputStream().use { input ->
 repository.importFromStream(input, displayName = null)
 }
 } catch (e: Throwable) {
 thrown = e
 }

 assertThat(thrown).isInstanceOf(InvalidTypenFormatException::class.java)
 assertThat((thrown as InvalidTypenFormatException).reason)
 .isEqualTo(InvalidTypenFormatException.Reason.NOT_A_ZIP)
 // 핵심: 인덱스에 추가되지 않음
 assertThat(repository.observeAll().first()).isEmpty()
 // 핵심: library 디렉토리에 파일이 생성되지 않음 (C16 배치 차단)
 assertThat(File(testLibraryFiles().getDefaultDirectory()).listFiles()?.size ?: 0)
 .isEqualTo(baseDirCountBefore)
 }

 /**
 * T-R1 (첫 항목 판정 — MISSING_MIMETYPE_ENTRY): importFromStream 에 mimetype entry 가 없는 ZIP(manifest.json 만 보유) 을
 * 주입하면 스테이징 복사의 앞부분 판정이 [InvalidTypenFormatException]
 * (reason=[InvalidTypenFormatException.Reason.MISSING_MIMETYPE_ENTRY]) 로 거부한다.
 *
 * manifest.json 이 실제로 존재해도 첫 항목 판정이 열기(manifest 해석)보다 먼저라 이 입력은 열기에 도달하지 못한다.
 */
 @Test
 fun `T-R1 importFromStream missing mimetype entry rejected by magic gate`() = runTest(testDispatcher) {
 val bytes = FormatDetectorTestFixtures.createMissingMimetypeBytes()
 // 첫 로드를 끝낸 뒤 기준을 잰다 — 인덱스 파일이 없으면 첫 로드가 재구성한 인덱스를 저장한다.
 repository.get("load-barrier")
 val baseDirCountBefore = File(testLibraryFiles().getDefaultDirectory()).listFiles()?.size ?: 0

 var thrown: Throwable? = null
 try {
 bytes.inputStream().use { input ->
 repository.importFromStream(input, displayName = null)
 }
 } catch (e: Throwable) {
 thrown = e
 }

 assertThat(thrown).isInstanceOf(InvalidTypenFormatException::class.java)
 assertThat((thrown as InvalidTypenFormatException).reason)
 .isEqualTo(InvalidTypenFormatException.Reason.MISSING_MIMETYPE_ENTRY)
 assertThat(repository.observeAll().first()).isEmpty()
 assertThat(File(testLibraryFiles().getDefaultDirectory()).listFiles()?.size ?: 0)
 .isEqualTo(baseDirCountBefore)
 }

 /**
 * T-R2: mimetype 내용이 다른 형식(EPUB)이면서 manifest.json 을 동봉한 ZIP 을 주입해도
 * Import 검사 게이트의 첫 단계(magic 판정)가 [InvalidTypenFormatException.Reason.MIMETYPE_CONTENT_MISMATCH] 로
 * 거부한다 — 열기(manifest 해석)로 넘어가지 않는다.
 */
 @Test
 fun `T-R2 importFromStream mismatched mimetype with manifest rejected by magic gate`() =
 runTest(testDispatcher) {
 val bytes = createMismatchedMimetypeWithManifestBytes("application/epub+zip")
 // 첫 로드를 끝낸 뒤 기준을 잰다 — 인덱스 파일이 없으면 첫 로드가 재구성한 인덱스를 저장한다.
 repository.get("load-barrier")
 val baseDirCountBefore = File(testLibraryFiles().getDefaultDirectory()).listFiles()?.size ?: 0

 var thrown: Throwable? = null
 try {
 bytes.inputStream().use { input ->
 repository.importFromStream(input, displayName = null)
 }
 } catch (e: Throwable) {
 thrown = e
 }

 assertThat(thrown).isInstanceOf(InvalidTypenFormatException::class.java)
 assertThat((thrown as InvalidTypenFormatException).reason)
 .isEqualTo(InvalidTypenFormatException.Reason.MIMETYPE_CONTENT_MISMATCH)
 assertThat(repository.observeAll().first()).isEmpty()
 assertThat(File(testLibraryFiles().getDefaultDirectory()).listFiles()?.size ?: 0)
 .isEqualTo(baseDirCountBefore)
 }

 /**
 * T-R4: magic 은 정상(mimetype entry 만 보유)이나 manifest.json 이 없는 ZIP 을 주입하면
 * 열기가 거부한다 — 2.x 순차 reader 의 manifest 누락 [CorruptedContainerException] 을 문서 저장소가
 * [DeserializationException] 으로 감싸 원인 사슬에 담는다(사슬의 몇 번째인지는 저장소 구현 소관이라 사슬 전체에서 찾는다).
 */
 @Test
 fun `T-R4 importFromStream missing manifest rejected by open`() = runTest(testDispatcher) {
 val bytes = FormatDetectorTestFixtures.createValidTypenBytes()
 // 첫 로드를 끝낸 뒤 기준을 잰다 — 인덱스 파일이 없으면 첫 로드가 재구성한 인덱스를 저장한다.
 repository.get("load-barrier")
 val baseDirCountBefore = File(testLibraryFiles().getDefaultDirectory()).listFiles()?.size ?: 0

 var thrown: Throwable? = null
 try {
 bytes.inputStream().use { input ->
 repository.importFromStream(input, displayName = null)
 }
 } catch (e: Throwable) {
 thrown = e
 }

 assertThat(thrown).isInstanceOf(DeserializationException::class.java)
 assertThat(generateSequence(thrown) { it.cause }.any { it is CorruptedContainerException }).isTrue()
 assertThat(repository.observeAll().first()).isEmpty()
 assertThat(File(testLibraryFiles().getDefaultDirectory()).listFiles()?.size ?: 0)
 .isEqualTo(baseDirCountBefore)
 }

 /**
 * T-R5: magic·manifest 는 정상이나 document.json 이 손상된 ZIP 을
 * 주입하면 열기가 [DeserializationException] 으로 거부하고, baseDir 에
 * 파일이 생성되지 않으며 tmp 파일도 잔존하지 않는다.
 *
 * `openForOperation` mock 은 실 [TypenDocumentSerializer] 로 tmp 파일을 위임 역직렬화한다 —
 * `throws` 로 재-stub 하면 fixture 내용과 무관하게 항상 예외가 던져져 이 게이트가 실제로
 * tmp 내용을 검사하는지 검증할 수 없다 (oracle 우회 금지).
 */
 @Test
 fun `T-R5 importFromStream corrupted document json rejected by content gate`() =
 runTest(testDispatcher) {
 coEvery { documentRepository.openForOperation(any()) } answers {
 typenSerializer.open(File(firstArg<String>()), OpenMode.SINGLE_OPERATION)
 }

 val bytes = createTypenBytesWithDocumentJson("not valid json {")
 // 첫 로드를 끝낸 뒤 기준을 잰다 — 인덱스 파일이 없으면 첫 로드가 재구성한 인덱스를 저장한다.
 repository.get("load-barrier")
 val baseDirCountBefore = File(testLibraryFiles().getDefaultDirectory()).listFiles()?.size ?: 0
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val tmpDir = File(context.cacheDir, "typen-import")

 var thrown: Throwable? = null
 try {
 bytes.inputStream().use { input ->
 repository.importFromStream(input, displayName = null)
 }
 } catch (e: Throwable) {
 thrown = e
 }

 assertThat(thrown).isInstanceOf(DeserializationException::class.java)
 assertThat(repository.observeAll().first()).isEmpty()
 assertThat(File(testLibraryFiles().getDefaultDirectory()).listFiles()?.size ?: 0)
 .isEqualTo(baseDirCountBefore)
 // tmp 파일 무잔존 (finally 정리 — 거부 경로 포함)
 assertThat(tmpDir.listFiles()?.toList().orEmpty()).isEmpty()
 }

 /**
 * T-R6 (positive control): 정상 .typen 은 Import 의 검사 · 열기 · 본문 선검증을 모두 통과해 import 에
 * 성공하고, 열기([DocumentRepository.openForOperation])가 스테이징 파일(경로에 "typen-import" 포함)을 대상으로 정확히
 * 1 회 호출된다 — 라이브러리 경로가 아니라 스테이징 경로를 열고, 문서 열기는 Import 한 번에 1 회임을 실행으로 고정한다.
 */
 @Test
 fun `T-R6 importFromStream valid typen succeeds and loads tmp path once`() = runTest(testDispatcher) {
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val externalDir = File(context.cacheDir, "external-valid").apply { mkdirs() }
 val externalFile = File(externalDir, "valid-${System.nanoTime()}.typen")
 writeTypenWithDisplayName(externalFile, "T-R6 정상 문서")

 val item = externalFile.inputStream().use { input ->
 repository.importFromStream(input, displayName = null)
 }

 assertThat(item.id).isNotEmpty()
 assertThat(File(item.sourceUri).exists()).isTrue()
 coVerify(exactly = 1) { documentRepository.openForOperation(any()) }
 coVerify(exactly = 1) {
 documentRepository.openForOperation(match { it.contains("typen-import") })
 }
 }

 // ================================================================
 // Import 의 잠금 · 줄 세움 · 앞부분 판정 · 남은 스테이징 정리
 // ================================================================

 /**
 * Import 는 스테이징 복사 · 검사 동안 저장소 잠금을 쥐지 않는다 — 입력이 복사 도중 멈춘 사이에도 다른 Library 연산(문서
 * 생성 — 저장소 잠금 안에서 돈다)이 끝난다. 막힌 입력이 풀리면 Import 도 끝난다.
 */
 @Test
 fun `Import 복사 중에도 저장소 잠금을 쥐지 않아 문서 생성이 끝난다`() = runTest(testDispatcher) {
 repository.get("load-barrier")
 val (externalFile, _) = createExternalTypenFile("잠금 밖 복사")
 val gated = GatedInputStream(externalFile.readBytes(), gateAfter = 64)

 val importJob = async { repository.importFromStream(gated, displayName = "가져옴") }
 runCurrent()
 withContext(Dispatchers.IO) { assertThat(gated.reachedGate.await(5, TimeUnit.SECONDS)).isTrue() }

 val created = withContext(Dispatchers.Default) { withTimeout(2_000) { repository.createDocument("잠금 대조") } }
 assertThat(created.displayName).isEqualTo("잠금 대조")

 // 대조: 입력을 풀면 Import 도 끝나 항목이 둘이 된다
 gated.release.countDown()
 val imported = importJob.await()
 assertThat(repository.observeAll().first().map { it.id }).containsExactly(created.id, imported.id)
 }

 /**
 * Import 끼리는 줄 선다 — 첫 Import 가 복사 도중 멈춘 사이 띄운 둘째 Import 는 스테이징 파일을 만들지도, 남은 스테이징 정리로
 * 첫 Import 의 스테이징 파일을 지우지도 않는다. 풀면 둘 다 끝난다.
 */
 @Test
 fun `둘째 Import 는 첫 Import 가 끝날 때까지 스테이징을 만들거나 지우지 않는다`() = runTest(testDispatcher) {
 repository.get("load-barrier")
 val (externalFile, _) = createExternalTypenFile("줄 세움")
 val bytes = externalFile.readBytes()
 val stagingDir = File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "typen-import")
 val first = GatedInputStream(bytes, gateAfter = 64)

 val firstJob = async { repository.importFromStream(first, displayName = "첫째") }
 runCurrent()
 withContext(Dispatchers.IO) { assertThat(first.reachedGate.await(5, TimeUnit.SECONDS)).isTrue() }
 val firstStaging = stagingDir.listFiles()!!.single()

 val secondJob = async { repository.importFromStream(bytes.inputStream(), displayName = "둘째") }
 runCurrent()
 withContext(Dispatchers.IO) { Thread.sleep(200) }
 assertThat(stagingDir.listFiles()!!.toList()).containsExactly(firstStaging)

 first.release.countDown()
 firstJob.await()
 secondJob.await()
 assertThat(repository.observeAll().first().map { it.displayName }).containsExactly("첫째", "둘째")
 }

 /** ZIP 이 아닌 큰 입력은 복사 앞부분에서 형식 거부로 멈춘다 — 끝까지 복사하지 않고, 스테이징 파일도 남지 않는다. */
 @Test
 fun `ZIP 이 아닌 10 MiB 입력은 앞부분만 읽고 NOT_A_ZIP 으로 거부한다`() = runTest(testDispatcher) {
 repository.get("load-barrier")
 val input = FormatDetectorTestFixtures.CountingInputStream(java.io.ByteArrayInputStream(ByteArray(10 * 1024 * 1024)))
 val stagingDir = File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "typen-import")

 var thrown: Throwable? = null
 try {
 repository.importFromStream(input, displayName = null)
 } catch (e: Throwable) {
 thrown = e
 }

 assertThat(thrown).isInstanceOf(InvalidTypenFormatException::class.java)
 assertThat((thrown as InvalidTypenFormatException).reason).isEqualTo(InvalidTypenFormatException.Reason.NOT_A_ZIP)
 assertThat(input.count).isAtMost(65_536L)
 assertThat(stagingDir.listFiles()?.toList().orEmpty()).isEmpty()
 assertThat(repository.observeAll().first()).isEmpty()
 }

 /** 대조 — 아래 고친 입력들의 원본은 Import 에 성공한다. 고친 입력의 거부는 고친 성질 하나에서 온다. */
 @Test
 fun `고친 입력들의 원본은 Import 에 성공한다`() = runTest(testDispatcher) {
 val item = ImportFixtureFiles.bytes(ImportFixtureFiles.ORIGINAL).inputStream().use {
 repository.importFromStream(it, displayName = null)
 }

 assertThat(item.displayName).isEqualTo("원본")
 assertThat(repository.observeAll().first().map { it.id }).containsExactly(item.id)
 }

 @Test
 fun `중앙 디렉터리의 크기 선언이 실제와 다른 입력은 손상으로 거부하고 아무것도 등재하지 않는다`() = runTest(testDispatcher) {
 val thrown = importRejected(ImportFixtureFiles.DECLARED_SIZE_MISMATCH)

 assertThat(thrown).isInstanceOf(CorruptedContainerException::class.java)
 }

 @Test
 fun `같은 이름의 항목이 둘인 입력은 손상으로 거부하고 아무것도 등재하지 않는다`() = runTest(testDispatcher) {
 val thrown = importRejected(ImportFixtureFiles.DUPLICATE_NAME)

 assertThat(thrown).isInstanceOf(CorruptedContainerException::class.java)
 }

 @Test
 fun `풀면 256 MiB 를 넘는 항목이 든 입력은 ENTRY_SIZE 로 거부하고 아무것도 등재하지 않는다`() = runTest(testDispatcher) {
 val thrown = importRejected(ImportFixtureFiles.BOMB)

 assertThat(thrown).isInstanceOf(InputTooLargeException::class.java)
 assertThat((thrown as InputTooLargeException).limit).isEqualTo(InputTooLargeException.Limit.ENTRY_SIZE)
 }

 /**
 * [ImportFixtureFiles] 의 [name] 을 Import 해 던져진 예외를 돌려준다 — 거부여야 하며, 인덱스 · library 디렉토리 · 스테이징
 * 디렉토리에 아무것도 남지 않아야 한다. 열기는 부르지 않는다(검사 게이트가 열기 전에 거부한다).
 */
 private suspend fun importRejected(name: String): Throwable {
 // 첫 로드를 끝낸 뒤 기준을 잰다 — 인덱스 파일이 없으면 첫 로드가 재구성한 인덱스를 저장한다.
 repository.get("load-barrier")
 val baseDirCountBefore = File(testLibraryFiles().getDefaultDirectory()).listFiles()?.size ?: 0
 val stagingDir = File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "typen-import")

 val thrown = runCatching {
 ImportFixtureFiles.bytes(name).inputStream().use { repository.importFromStream(it, displayName = null) }
 }.exceptionOrNull()

 assertThat(thrown).isNotNull()
 assertThat(repository.observeAll().first()).isEmpty()
 assertThat(File(testLibraryFiles().getDefaultDirectory()).listFiles()?.size ?: 0).isEqualTo(baseDirCountBefore)
 assertThat(stagingDir.listFiles()?.toList().orEmpty()).isEmpty()
 coVerify(exactly = 0) { documentRepository.openForOperation(any()) }
 return thrown!!
 }

 /** 앞선 Import 가 지우지 못하고 남긴 스테이징 파일은 다음 Import 가 시작할 때 지운다. */
 @Test
 fun `남은 스테이징 파일은 다음 Import 시작 때 지운다`() = runTest(testDispatcher) {
 val stagingDir = File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "typen-import").apply { mkdirs() }
 val stale = File(stagingDir, "import-stale.typen").apply { writeBytes(byteArrayOf(1, 2, 3)) }
 val (externalFile, _) = createExternalTypenFile("정리")

 externalFile.inputStream().use { repository.importFromStream(it, displayName = null) }

 assertThat(stale.exists()).isFalse()
 }

 /**
 * [bytes] 를 내주되 앞 [gateAfter] 바이트 뒤에서 한 번 멈추는 입력 — 멈춘 순간 [reachedGate] 를 내리고 [release] 가 풀릴 때까지
 * 블로킹 대기한다(`InputStream.read` 는 suspend 가 아니다).
 */
 private class GatedInputStream(private val bytes: ByteArray, private val gateAfter: Int) : java.io.InputStream() {
 val reachedGate = CountDownLatch(1)
 val release = CountDownLatch(1)
 private var position = 0

 override fun read(): Int {
 val one = ByteArray(1)
 return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
 }

 override fun read(b: ByteArray, off: Int, len: Int): Int {
 if (position >= bytes.size) return -1
 if (position >= gateAfter && reachedGate.count > 0) {
 reachedGate.countDown()
 release.await(10, TimeUnit.SECONDS)
 }
 val limit = if (position < gateAfter) gateAfter else bytes.size
 val count = minOf(len, limit - position)
 System.arraycopy(bytes, position, b, off, count)
 position += count
 return count
 }
 }

 /**
 * T29: exportToStream 성공 — byte copy, true 반환, 원본 LibraryItem 무변경.
 *
 * 호출자가 OutputStream 직접 보유 (java.io.ByteArrayOutputStream / FileOutputStream use 블록).
 */
 @Test
 fun T29_exportToStream_success() = runTest(testDispatcher) {
 val item = repository.createDocument(displayName = "T29 export")
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val destDir = File(context.cacheDir, "export-dest").apply { mkdirs() }
 val destFile = File(destDir, "exported-${System.nanoTime()}.typen")

 val result = destFile.outputStream().use { output ->
 repository.exportToStream(item.id, output)
 }

 assertThat(result).isTrue()
 assertThat(destFile.exists()).isTrue()
 assertThat(destFile.length()).isEqualTo(File(item.sourceUri).length())

 // 원본 LibraryItem 불변
 val unchanged = repository.get(item.id)
 assertThat(unchanged).isNotNull()
 assertThat(unchanged!!.id).isEqualTo(item.id)
 assertThat(unchanged.sourceUri).isEqualTo(item.sourceUri)
 }

 /**
 * T29b: exportToStream 정밀 byte-level 검증
 * ByteArrayOutputStream 으로 메모리 내에서 결과 byte 와 source 의 동일성 비교.
 */
 @Test
 fun T29b_exportToStream_byteEqual() = runTest(testDispatcher) {
 val item = repository.createDocument(displayName = "T29b byte-equal")
 val sourceBytes = File(item.sourceUri).readBytes()

 val baos = java.io.ByteArrayOutputStream()
 val result = baos.use { output ->
 repository.exportToStream(item.id, output)
 }

 assertThat(result).isTrue()
 assertThat(baos.toByteArray()).isEqualTo(sourceBytes)
 }

 /** T30: exportToStream 항목 부재 → false, 예외 미발생 */
 @Test
 fun T30_exportToStream_unknownId_returnsFalse() = runTest(testDispatcher) {
 val baos = java.io.ByteArrayOutputStream()

 val result = baos.use { output ->
 repository.exportToStream("non-existent-uuid", output)
 }

 assertThat(result).isFalse()
 // OutputStream 에 byte 미작성
 assertThat(baos.toByteArray()).isEmpty()
 }

 /** T31: createDocument 가 DefaultFileNameGenerator 위임 — generateDefault 호출 검증 */
 @Test
 fun T31_createDocument_delegatesToDefaultFileNameGenerator() = runTest(testDispatcher) {
 // 첫 호출: 빈 컬렉션 → "새 문서"
 val first = repository.createDocument()
 assertThat(first.displayName).isEqualTo("새 문서")

 // 두 번째 호출: "새 문서" 존재 → "새 문서 (2)"
 val second = repository.createDocument()
 assertThat(second.displayName).isEqualTo("새 문서 (2)")
 }

 /** T32: createDocument 의 fileSize 측정 */
 @Test
 fun T32_createDocument_setsFileSize() = runTest(testDispatcher) {
 val item = repository.createDocument(displayName = "T32 fileSize")

 assertThat(item.fileSize).isNotNull()
 assertThat(item.fileSize!!).isGreaterThan(0L)
 assertThat(item.fileSize).isEqualTo(File(item.sourceUri).length())
 }

 /** T33: rename 의 fileSize 갱신 — 재측정된 값 (manifest 변경으로 약간 다를 수 있음) */
 @Test
 fun T33_rename_updatesFileSize() = runTest(testDispatcher) {
 val original = repository.createDocument(displayName = "T33 short")
 val originalSize = original.fileSize
 assertThat(originalSize).isNotNull()

 // 매우 긴 이름으로 변경 — manifest displayName 도 변경되므로 fileSize 갱신
 val newName = "T33 매우 긴 이름 ".repeat(20).trim()
 repository.rename(original.id, newName)

 val renamed = repository.get(original.id)!!
 assertThat(renamed.fileSize).isNotNull()
 assertThat(renamed.fileSize).isEqualTo(File(original.sourceUri).length())
 }

 /** T34: parseManifestFromTypen 의 fileSize 자가 복구 — orphan 흡수 시 file.length() */
 @Test
 fun T34_orphan_absorbsFileSize() = runTest(testDispatcher) {
 // Given: 인덱스 외부에서 .typen 파일을 직접 작성 (orphan)
 val orphanId = "550e8400-e29b-41d4-a716-446655440334"
 val orphanFileName = testLibraryFiles().generateLibraryFileName(orphanId)
 val orphanFile = File(testLibraryFiles().getDefaultDirectory(), orphanFileName)
 withContext(Dispatchers.IO) {
 // — 표시명 인자 없음 + metadata SSoT
 writeTypenWithDisplayName(orphanFile, "T34 Orphan")
 }
 val expectedSize = orphanFile.length()
 assertThat(expectedSize).isGreaterThan(0L)

 // When: 새 Repository 시작 (init 자가 복구)
 val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
 val newRepo = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 saveFailureStore = saveFailureStore,
 recoverySnapshotStore = recoverySnapshotStore,
 viewportAnchorStore = viewportAnchorStore,
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 indexStore = indexStore,
 applicationScope = newScope,
 thumbnailGenerator = thumbnailGenerator,
 cacheDir = ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir,
 defaultFileNameGenerator = defaultFileNameGenerator,
 pdfExporter = pdfExporter,
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )

 // Then: fileSize 자가 복구
 val restored = newRepo.get(orphanId)
 assertThat(restored).isNotNull()
 assertThat(restored!!.fileSize).isNotNull()
 assertThat(restored.fileSize).isEqualTo(expectedSize)
 newScope.cancel()
 }

 /**
 * T35: 구 인덱스 (fileSize 부재) 호환 — schemaVersion 1 + fileSize 필드 부재 → null.
 *
 * 인덱스를 구 형식으로 덮어쓰기 전에 첫 저장소([repository])가 `createDocument` 에서 띄운
 * 썸네일 작업을 [LocalLibraryRepository.awaitThumbnailIdle] 로 끝까지 기다린다. 그 작업은
 * 끝날 때 메모리 목록(fileSize 가 찬 항목) 스냅샷으로 인덱스를 저장하므로, 덮어쓰기 뒤에 끝나면 구 형식 인덱스를
 * fileSize 가 찬 인덱스로 되돌린다 — 새 저장소의 로드(실 IO 스레드)가 그 저장보다 늦으면
 * fileSize null 단언이 부하에 따라 실패한다. 대기 뒤 첫 저장소에는 인덱스를 쓰는 작업이 남지
 * 않는다(init 로드는 이미 끝났고 이후 첫 저장소에 mutation 을 부르지 않는다).
 */
 @Test
 fun T35_legacyIndex_fileSizeNullCompat() = runTest(testDispatcher) {
 // Given: createDocument → 정상 인덱스 작성됨
 val item = repository.createDocument(displayName = "T35 legacy")

 // 첫 저장소의 썸네일 작업(끝나면 fileSize 가 찬 메모리 목록으로 인덱스를 다시 저장)을 끝까지 기다린 뒤
 // 인덱스를 덮어쓴다 — 덮어쓰기 뒤에 끝나면 구 형식 인덱스가 되돌려진다.
 repository.awaitThumbnailIdle()

 // 인덱스 파일을 직접 수동으로 구 schemaVersion 1 (fileSize 부재) 형식으로 변조 — 모델에 없는 두 키
 // (thumbnailUri · previewText)를 담아, 모델에 없는 키가 남은 구 인덱스도 읽히는지 함께 본다.
 val indexFile = indexFilePath()
 val legacyJson = """
 {
 "schemaVersion": 1,
 "items": [
 {
 "id": "${item.id}",
 "displayName": "T35 legacy",
 "sourceUri": "${item.sourceUri.replace("\\", "\\\\")}",
 "createdAt": ${item.createdAt},
 "modifiedAt": ${item.modifiedAt},
 "thumbnailUri": null,
 "previewText": null
 }
 ],
 "modifiedAt": "2026-04-28T00:00:00Z"
 }
 """.trimIndent()
 indexFile.writeText(legacyJson, Charsets.UTF_8)

 // When: 새 Repository 로 재시작 (구 인덱스 로드)
 val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
 val newRepo = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 saveFailureStore = saveFailureStore,
 recoverySnapshotStore = recoverySnapshotStore,
 viewportAnchorStore = viewportAnchorStore,
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 indexStore = indexStore,
 applicationScope = newScope,
 thumbnailGenerator = thumbnailGenerator,
 cacheDir = ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir,
 defaultFileNameGenerator = defaultFileNameGenerator,
 pdfExporter = pdfExporter,
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )

 // Then: forward-compat — fileSize == null 로 로드됨
 val loaded = newRepo.get(item.id)
 assertThat(loaded).isNotNull()
 assertThat(loaded!!.id).isEqualTo(item.id)
 assertThat(loaded.fileSize).isNull()

 // 이후 mutation 시 fileSize 채워짐 (rename 으로 검증)
 newRepo.rename(item.id, "T35 갱신됨")
 val afterRename = newRepo.get(item.id)
 assertThat(afterRename!!.fileSize).isNotNull()
 assertThat(afterRename.fileSize!!).isGreaterThan(0L)
 newScope.cancel()
 }

 /**
 * T36: importFromStream 의 fileSize 측정 + 새 UUID 디스크 파일 검증 — 등재 파일은 다시 쓴 파일이라 크기는 외부 파일이 아니라
 * 라이브러리 파일의 실제 길이다.
 */
 @Test
 fun T36_importFromStream_setsFileSize() = runTest(testDispatcher) {
 val (externalFile, _) = createExternalTypenFile("T36 fileSize import")

 val item = externalFile.inputStream().use { input ->
 repository.importFromStream(input, displayName = null)
 }

 assertThat(item.fileSize).isNotNull()
 assertThat(item.fileSize!!).isGreaterThan(0L)
 assertThat(item.fileSize).isEqualTo(File(item.sourceUri).length())
 }

 // ================================================================
 // PDF Export (LR-1, LR-2, LR-3)
 // ================================================================

 /**
 * LR-1: exportToPdfStream 의 itemId 부재 시나리오.
 *
 * - 검증 1: `false` 반환
 * - 검증 2: PdfExporter.export 호출되지 않음 (`coVerify(exactly = 0)`)
 * - 검증 3: 인덱스 무변경 (read-only)
 */
 @Test
 fun LR1_exportToPdfStream_unknownId_returnsFalse() = runTest(testDispatcher) {
 val baos = java.io.ByteArrayOutputStream()

 val result = baos.use { output ->
 repository.exportToPdfStream("non-existent-uuid", output)
 }

 assertThat(result).isFalse()
 // PdfExporter 호출 안 됨
 coVerify(exactly = 0) { pdfExporter.export(any(), any(), any()) }
 // OutputStream 에 byte 미작성
 assertThat(baos.toByteArray()).isEmpty()
 // 인덱스 무변경
 assertThat(repository.observeAll().first()).isEmpty()
 }

 /**
 * LR-2: exportToPdfStream 의 정상 흐름.
 *
 * - 흐름: itemId 조회 → openForOperation → PdfExporter.export → success
 * - 검증 1: `true` 반환
 * - 검증 2: PdfExporter.export 정확히 1회 호출 (OutputStream 타입 정밀 검증)
 * - 검증 3: 원본 LibraryItem 무변경 (read-only)
 *
 * : 호출자 (본 테스트) 가 OutputStream 직접 보유.
 * Repository 는 위임받은 stream 을 그대로 PdfExporter 에 전달 (1:1 패턴).
 */
 @Test
 fun LR2_exportToPdfStream_success_delegatesToPdfExporter() = runTest(testDispatcher) {
 val item = repository.createDocument(displayName = "LR2 PDF export")
 val baos = java.io.ByteArrayOutputStream()

 val result = baos.use { output ->
 repository.exportToPdfStream(item.id, output)
 }

 assertThat(result).isTrue()
 // PdfExporter.export 1회 호출 (mock 은 setup 에서 Result.success 반환)
 // 두 번째 인자가 OutputStream 임을 타입으로 검증
 // (Repository 가 호출자 OutputStream 을 그대로 PdfExporter 에 위임 — 출력 스트림은
 // Presentation Layer 의 SAF 결선 컴포넌트가 선택기 결과로 연다).
 coVerify(exactly = 1) { pdfExporter.export(any(), any(), any<java.io.OutputStream>()) }
 // 원본 LibraryItem 무변경 (PDF Export 는 read-only)
 val unchanged = repository.get(item.id)
 assertThat(unchanged).isNotNull()
 assertThat(unchanged!!.id).isEqualTo(item.id)
 assertThat(unchanged.sourceUri).isEqualTo(item.sourceUri)
 }

 /**
 * LR-2b: exportToPdfStream 은 연 문서와 그 본문 저장소를 한 쌍으로 PdfExporter 에 넘긴다 — 문서 값의 획 · 이미지
 * element 는 원본 키만 가지므로, 다른 저장소를 넘기면 PDF 가 원본을 찾지 못한다.
 */
 @Test
 fun LR2b_exportToPdfStream_passesOpenedDocumentWithItsBodies() = runTest(testDispatcher) {
 val item = repository.createDocument(displayName = "LR2b PDF export")
 val openedDocument = Document.createEmpty()
 val openedBodies = MemoryBodyStore()
 coEvery { documentRepository.openForOperation(item.sourceUri) } returns OpenedDocument(openedDocument, openedBodies)

 val result = java.io.ByteArrayOutputStream().use { output -> repository.exportToPdfStream(item.id, output) }

 assertThat(result).isTrue()
 coVerify(exactly = 1) {
 pdfExporter.export(match { it === openedDocument }, match { it === openedBodies }, any<java.io.OutputStream>())
 }
 }

 /**
 * LR-3: exportToPdfStream 의 PdfExporter 실패 시나리오.
 *
 * - 시나리오: PdfExporter.export 가 Result.failure 반환
 * - 검증 1: `false` 반환 (예외 미전파)
 * - 검증 2: 인덱스 무변경
 */
 @Test
 fun LR3_exportToPdfStream_pdfExporterFailure_returnsFalse() = runTest(testDispatcher) {
 val item = repository.createDocument(displayName = "LR3 PDF fail")

 // PdfExporter 실패 시뮬레이션
 coEvery { pdfExporter.export(any(), any(), any()) } returns
 Result.failure(java.io.IOException("simulated PDF export failure"))

 val baos = java.io.ByteArrayOutputStream()
 val result = baos.use { output ->
 repository.exportToPdfStream(item.id, output)
 }

 assertThat(result).isFalse()
 // 호출은 발생함 (실패 응답) — OutputStream 타입 정밀 검증
 coVerify(exactly = 1) { pdfExporter.export(any(), any(), any<java.io.OutputStream>()) }
 // 인덱스 무변경 — 항목은 여전히 존재
 val stillThere = repository.get(item.id)
 assertThat(stillThere).isNotNull()
 }
}

/**
 * [SaveFailureStore] 협조형 fake — [T-R2e] 전용 (`clearItemSidecars_cancellationDuringFirstClear_stillReachesRemainingStores`).
 * `mockk(relaxed = true)`(위 T-AC3-2 케이스들)는 정지점이 없어 진행 중인 job 을 취소해도
 * 착지할 지점이 없다(vacuous green) — 이 fake 는 [clear] 진입 시 협조적 취소 검사
 * ([coroutineContext] [ensureActive])를 거친 뒤 [gate] 를 매달아 시험 코드가 정확한
 * 시점에 취소를 주입하게 한다. 실 구현(`MarkerFileSaveFailureStore`)의
 * `withContext(Dispatchers.IO)` 진입 검사와 동형이다.
 */
private class GatedSaveFailureStore(private val gate: CompletableDeferred<Unit>) : SaveFailureStore {
    val clearCalls = mutableListOf<String>()

    override suspend fun record(itemId: String, record: SaveFailureRecord) {}

    override suspend fun clear(itemId: String) {
        coroutineContext.ensureActive()
        clearCalls += itemId
        gate.await()
    }

    override suspend fun get(itemId: String): SaveFailureRecord? = null
}

/**
 * [RecoverySnapshotStore] 의 clear 호출 기록 fake — [T-R2e] 의 관측 지점(두 번째 clear 도달
 * 여부). [GatedSaveFailureStore] 와 동형의 취소 협조화만 갖추고 gate 는 두지 않는다 — 이
 * 시나리오가 필요로 하는 것은 "도달했는가" 뿐이다.
 */
private class RecordingRecoverySnapshotStore : RecoverySnapshotStore {
    val clearCalls = mutableListOf<String>()

    override suspend fun record(itemId: String, document: Document, origins: BodyOrigins, failedAt: Long, reason: SaveFailureReason) {}
    override suspend fun findProposable(itemId: String): RecoverySnapshotMeta? = null
    override suspend fun readDocument(itemId: String): OpenedDocument? = null

    override suspend fun clear(itemId: String) {
        coroutineContext.ensureActive()
        clearCalls += itemId
    }

    override suspend fun <T> rewriteMainPreservingLineage(itemId: String, write: suspend () -> T): T = write()
    override suspend fun purgeOrphans(liveItemIds: Set<String>) {}
}

/**
 * [ViewportAnchorStore] 의 clear 호출 기록 fake — [T-R2e] 의 관측 지점(세 번째 clear 도달
 * 여부). [RecordingRecoverySnapshotStore] 와 동형이다.
 */
private class RecordingViewportAnchorStore : ViewportAnchorStore {
    val clearCalls = mutableListOf<String>()

    override suspend fun read(itemId: String): ViewportAnchor? = null
    override suspend fun write(itemId: String, anchor: ViewportAnchor) {}

    override suspend fun clear(itemId: String) {
        coroutineContext.ensureActive()
        clearCalls += itemId
    }

    override suspend fun purgeOrphans(liveItemIds: Set<String>) {}
}
