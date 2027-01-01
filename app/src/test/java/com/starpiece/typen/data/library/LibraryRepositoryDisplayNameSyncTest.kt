package com.starpiece.typen.data.library

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.model.domain.testing.openDocumentForTest
import com.starpiece.typen.files.adapter.local.LocalFileManager
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.TypenDocumentSerializer
import com.starpiece.typen.document.storage.adapter.typen.testing.serialize
import com.starpiece.typen.document.storage.adapter.typen.testing.testTypenSerializer
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.data.library.index.LibraryIndexStore
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentMetadata
import com.starpiece.typen.document.DocumentRepository
import com.starpiece.typen.document.FileNotFoundException
import com.starpiece.typen.domain.export.PdfExporter
import com.starpiece.typen.domain.library.fixtures.InMemoryPageFlowAxisStore
import com.starpiece.typen.domain.library.naming.DefaultFileNameGenerator
import com.starpiece.typen.domain.library.naming.DefaultFileNameGeneratorImpl
import com.starpiece.typen.domain.library.repository.NoOpRecoverySnapshotStore
import com.starpiece.typen.domain.library.fixtures.InMemoryViewportAnchorStore
import com.starpiece.typen.domain.library.repository.NoOpSaveFailureStore
import com.starpiece.typen.domain.library.thumbnail.ThumbnailGenerator
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import com.starpiece.typen.export
import com.starpiece.typen.generate
import com.starpiece.typen.saveDocument
import com.starpiece.typen.document.BodyLookup
import com.starpiece.typen.document.model.OpenedDocument
import com.starpiece.typen.document.model.domain.body.MemoryBodyStore
import com.starpiece.typen.files.adapter.local.AndroidStorageFailureClassifier
import com.starpiece.typen.testing.testFileManager
import com.starpiece.typen.testing.testLibraryFiles
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.ContainerCodecs
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.DefaultFormatDetector
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.DefaultTypenImportInspector

/**
 * Library Repository 의 displayName SSoT 동기화 검증.
 *
 * # 검증 범위
 *
 * 표시명 인자 없는 `serialize` API 를 LocalLibraryRepository.createDocument / rename 이
 * 위임 호출하는 흐름을 봉인합니다 — 표시명의 단일 출처는 .typen manifest 의 displayName 이고,
 * 저장 전에 metadata.displayName 을 먼저 갱신해 manifest 와 LibraryIndex 가 같은 값을 갖게
 * 합니다. 이로써 LibraryIndex 동기화 누락(Library 그리드의 낡은 표시명)을 막습니다.
 *
 * # 시나리오 매트릭스
 *
 * | ID | 검증 항목 |
 * |----|----------|
 * | S1 | createDocument(displayName = "Untitled") → manifest.displayName = "Untitled" + LibraryIndex.displayName = "Untitled" |
 * | S2 | createDocument(displayName = null) → DefaultFileNameGenerator 위임 + manifest / LibraryIndex 일관 |
 * | S3 | rename(itemId, "새 이름") → LibraryIndex.displayName 갱신 + manifest 재직렬화 |
 * | S4 | createDocument 가 documentRepository.saveDocument 표시명 인자 없는 API 호출 (정합) |
 * | S5 | rename 이 documentRepository.saveDocument 표시명 인자 없는 API 호출 (정합) |
 * | S6 | createDocument 가 metadata.displayName 사전 갱신 후 saveDocument 호출 (manifest SSoT 흐름) |
 * | S7 | rename 이 연 문서와 한 쌍인 본문 저장소로 saveDocument 를 호출 (다른 저장소면 획 · 이미지 원본을 찾지 못한다) |
 *
 * # Mock 전략
 *
 * - [LocalFileManager], [LibraryIndexStore]: 실제 인스턴스 (Robolectric Context, displayName 영속화 검증)
 * - [TypenDocumentSerializer]: 실제 인스턴스 (manifest displayName 영속화 검증)
 * - [DocumentRepository]: MockK — saveDocument 가 실제 typenSerializer 로 쓰도록 wire (표시명 인자 없는 serialize)
 * (production [com.starpiece.typen.document.storage.adapter.typen.repository.LocalDocumentRepository] 와 동등 동작)
 *
 * @see com.starpiece.typen.data.library.LocalLibraryRepository
 * @see com.starpiece.typen.document.storage.adapter.typen.serializer.typen.TypenDocumentSerializer
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class LibraryRepositoryDisplayNameSyncTest : BaseTest() {

 private lateinit var fileManager: LocalFileManager
 private lateinit var documentRepository: DocumentRepository
 private lateinit var typenSerializer: TypenDocumentSerializer
 private lateinit var indexStore: LibraryIndexStore
 private lateinit var applicationScope: CoroutineScope
 private lateinit var thumbnailGenerator: ThumbnailGenerator
 private lateinit var defaultFileNameGenerator: DefaultFileNameGenerator
 private lateinit var pdfExporter: PdfExporter
 private lateinit var repository: LocalLibraryRepository

 private val generatedThumbnailFiles = mutableListOf<File>()

 @Before
 fun setup() {
 try {
 stopKoin()
 } catch (e: Exception) {
 // Koin 미시작 시 무시
 }

 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 File(context.filesDir, "library").deleteRecursively()
 File(context.cacheDir, "library").deleteRecursively()

 fileManager = testFileManager(context)
 typenSerializer = testTypenSerializer()
 documentRepository = mockk(relaxed = true)

 coEvery { documentRepository.createDocument() } returns Document.createEmpty()
 // 이름 변경 · 썸네일 확보 · Import · PDF 는 단발 연산으로 연다
 coEvery { documentRepository.openForOperation(any()) } returns OpenedDocument(Document.createEmpty(), MemoryBodyStore())
 // production LocalDocumentRepository.saveDocument 와 동등 동작 — 표시명 인자 없는 serialize 호출.
 coEvery { documentRepository.saveDocument(any(), any(), any()) } answers {
 val doc = firstArg<Document>()
 val path = thirdArg<String>()
 File(path).outputStream().use { os ->
 typenSerializer.serialize(doc, secondArg(), os)
 }
 }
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

 val baseDir = File(testLibraryFiles().getDefaultDirectory())
 baseDir.mkdirs()

 indexStore = LibraryIndexStore(
 fileManager = fileManager,
 json = indexJson,
 manifestJson = manifestJson,
 baseDirProvider = { baseDir }
 )
 applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

 generatedThumbnailFiles.clear()
 thumbnailGenerator = object : ThumbnailGenerator {
 override suspend fun generate(document: Document, bodies: BodyLookup, outputFile: File): Boolean {
 generatedThumbnailFiles.add(outputFile)
 outputFile.parentFile?.mkdirs()
 outputFile.writeBytes(byteArrayOf(0x52, 0x49, 0x46, 0x46))
 return true
 }
 }
 defaultFileNameGenerator = DefaultFileNameGeneratorImpl()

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
 saveFailureStore = NoOpSaveFailureStore,
 recoverySnapshotStore = NoOpRecoverySnapshotStore,
 viewportAnchorStore = InMemoryViewportAnchorStore(),
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )
 }

 @After
 fun cleanup() {
 try {
 // setup() 이 중간에 실패하면 lateinit 미초기화라 cancel 이 던진다 —
 // try 밖에 두면 원 실패 원인이 가려지므로 안쪽에 둔다.
 if (::applicationScope.isInitialized) applicationScope.cancel()
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 File(context.filesDir, "library").deleteRecursively()
 File(context.cacheDir, "library").deleteRecursively()
 } catch (e: Exception) {
 // 정리 실패 무시
 }
 }

 private fun indexFilePath(): File {
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 return File(File(context.filesDir, "library"), "library_index.json")
 }

 /**
 * 인덱스 파일을 지워 다음에 만드는 새 저장소가 .typen 스캔 자가 복구 경로를 타게 한다.
 *
 * 지우기 전에 첫 저장소([repository])가 `createDocument` 에서 띄운 썸네일 작업을
 * [LocalLibraryRepository.awaitThumbnailIdle] 로 끝까지 기다린다 — 그 작업은 끝날 때 인덱스를
 * 다시 저장하므로(이 클래스는 썸네일 디스패처를 주입하지 않아 실 스레드에서 돈다), 지운 뒤에
 * 끝나면 인덱스가 되살아나 새 저장소가 스캔 대신 그 인덱스를 읽는다. 표시명 단언은 어느
 * 쪽이든 통과하므로 그때는 스캔 경로를 검증하지 못한 채 통과한다.
 *
 * 지운 뒤 인덱스 부재를 단언해 스캔 경로의 전제를 테스트에 드러낸다. 이 단언이 잡는 것은
 * 삭제와 단언 사이에 끝난 인덱스 저장이다 — 대기를 삭제 뒤로 옮기면 삭제 시점에 남아 있던 지연
 * 저장이 그 대기 안에서 끝나 반드시 잡히고, 대기를 빼면 저장이 그 사이에 끝난 실행에서만 잡힌다.
 * 단언 뒤 · 새 저장소 로드 전에 끼어드는 쓰기는 잡지 못하지만, 대기 뒤에는 인덱스를 쓰는 작업이
 * 첫 저장소에 남지 않는다(초기 로드 작업은 이미 끝났거나 `createDocument` 가 대신 로드해
 * 건너뛰고, `rename` 은 썸네일을 띄우지 않는다).
 */
 private suspend fun deleteIndexForScanRecovery() {
 repository.awaitThumbnailIdle()
 indexFilePath().delete()
 assertWithMessage("스캔 복구 경로의 전제 — 새 저장소를 만들기 전 인덱스 파일이 없어야 한다")
 .that(indexFilePath().exists()).isFalse()
 }

 // ────────────────────────────────────────────────────────────────
 // S1: createDocument(displayName = "Untitled") — manifest + LibraryIndex 동기화
 // ────────────────────────────────────────────────────────────────

 /**
 * **S1** — `createDocument(displayName = "Untitled")` 호출 시 :
 *
 * - `manifest.displayName == "Untitled"` (.typen scan 자가 복구로 검증)
 * - `LibraryIndex.displayName == "Untitled"` (인덱스 파일 텍스트 검증)
 * - `LibraryItem.displayName == "Untitled"` (Repository observeAll Flow 검증)
 */
 @Test
 fun `S1 createDocument with explicit displayName syncs manifest and library index`() = runTest {
 // arrange + act
 val item = repository.createDocument(displayName = "Untitled")

 // assert: LibraryItem.displayName
 assertThat(item.displayName).isEqualTo("Untitled")

 // assert: observeAll Flow
 val all = repository.observeAll().first()
 assertThat(all).hasSize(1)
 assertThat(all.first().displayName).isEqualTo("Untitled")

 // assert: LibraryIndex 영속화 (인덱스 파일에 displayName 존재)
 val indexText = indexFilePath().readText(Charsets.UTF_8)
 assertThat(indexText).contains("Untitled")

 // assert: manifest.displayName SSoT (.typen scan 자가 복구 — 인덱스 삭제 후 재생성)
 deleteIndexForScanRecovery()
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
 saveFailureStore = NoOpSaveFailureStore,
 recoverySnapshotStore = NoOpRecoverySnapshotStore,
 viewportAnchorStore = InMemoryViewportAnchorStore(),
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )
 val restored = newRepo.get(item.id)
 assertThat(restored).isNotNull()
 assertThat(restored!!.displayName).isEqualTo("Untitled")
 newScope.cancel()
 }

 // ────────────────────────────────────────────────────────────────
 // S2: createDocument(displayName = null) — DefaultFileNameGenerator 위임
 // ────────────────────────────────────────────────────────────────

 /**
 * **S2** — `createDocument(displayName = null)` 호출 시 [DefaultFileNameGeneratorImpl] 위임 +
 * manifest / LibraryIndex 일관.
 */
 @Test
 fun `S2 createDocument with null displayName delegates to default generator and syncs manifest`() = runTest {
 // arrange + act
 val item = repository.createDocument(displayName = null)

 // assert: 기본 displayName 자동 생성 (빈 문자열 아님)
 assertThat(item.displayName).isNotEmpty()

 // assert: manifest.displayName SSoT 일관 — .typen scan 자가 복구
 deleteIndexForScanRecovery()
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
 saveFailureStore = NoOpSaveFailureStore,
 recoverySnapshotStore = NoOpRecoverySnapshotStore,
 viewportAnchorStore = InMemoryViewportAnchorStore(),
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )
 val restored = newRepo.get(item.id)
 assertThat(restored).isNotNull()
 assertThat(restored!!.displayName).isEqualTo(item.displayName)
 newScope.cancel()
 }

 // ────────────────────────────────────────────────────────────────
 // S3: rename(itemId, newName) — LibraryIndex 갱신 + manifest 재직렬화
 // ────────────────────────────────────────────────────────────────

 /**
 * **S3** — `rename(itemId, "새 이름")` 호출 시 :
 *
 * - LibraryIndex.displayName 갱신 (인덱스 파일 텍스트 검증)
 * - .typen manifest.displayName 재직렬화 (.typen scan 자가 복구로 검증)
 */
 @Test
 fun `S3 rename updates library index and typen manifest`() = runTest {
 // arrange
 val item = repository.createDocument(displayName = "원본")

 // act
 val ok = repository.rename(item.id, "새 이름")

 // assert: rename 성공
 assertThat(ok).isTrue()

 // assert: LibraryIndex 갱신
 val indexText = indexFilePath().readText(Charsets.UTF_8)
 assertThat(indexText).contains("새 이름")
 assertThat(indexText).doesNotContain("원본")

 // assert: observeAll Flow
 val all = repository.observeAll().first()
 assertThat(all.first().displayName).isEqualTo("새 이름")

 // assert: manifest.displayName 재직렬화 — .typen scan 자가 복구
 deleteIndexForScanRecovery()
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
 saveFailureStore = NoOpSaveFailureStore,
 recoverySnapshotStore = NoOpRecoverySnapshotStore,
 viewportAnchorStore = InMemoryViewportAnchorStore(),
 pageFlowAxisStore = InMemoryPageFlowAxisStore(),
 formatDetector = DefaultFormatDetector(),
 importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
 )
 val restored = newRepo.get(item.id)
 assertThat(restored).isNotNull()
 assertThat(restored!!.displayName).isEqualTo("새 이름")
 newScope.cancel()
 }

 // ────────────────────────────────────────────────────────────────
 // S4: createDocument → documentRepository.saveDocument 표시명 인자 없는 API 호출 봉인
 // ────────────────────────────────────────────────────────────────

 /**
 * **S4** — `createDocument` 가 [DocumentRepository.saveDocument] 표시명 인자 없는 API 를 호출하는지
 * 검증 (표시명 인자 없는 API 정합 봉인). 2-arg `serialize(doc, os, displayName)` 패턴이
 * 더 이상 호출되지 않음을 간접 검증합니다.
 */
 @Test
 fun `S4 createDocument invokes saveDocument with metadata-injected document`() = runTest {
 // arrange — saveDocument 의 인자 capture
 val docSlot = slot<Document>()
 val pathSlot = slot<String>()
 coEvery { documentRepository.saveDocument(capture(docSlot), any(), capture(pathSlot)) } answers {
 val doc = docSlot.captured
 val path = pathSlot.captured
 File(path).outputStream().use { os ->
 typenSerializer.serialize(doc, secondArg(), os)
 }
 }

 // act
 val item = repository.createDocument(displayName = "saveDocument 검증")

 // assert: saveDocument 호출됨 (표시명 인자 없는 API)
 coVerify(exactly = 1) { documentRepository.saveDocument(any(), any(), eq(item.sourceUri)) }

 // assert: manifest SSoT 흐름 — saveDocument 에 전달된 Document 가 metadata.displayName 사전 갱신 상태
 assertThat(docSlot.captured.metadata).isNotNull()
 assertThat(docSlot.captured.metadata!!.displayName).isEqualTo("saveDocument 검증")
 assertThat(docSlot.captured.metadata!!.createdAt).isNotNull()
 assertThat(docSlot.captured.metadata!!.modifiedAt).isNotNull()
 }

 // ────────────────────────────────────────────────────────────────
 // S5: rename → documentRepository.saveDocument 표시명 인자 없는 API 호출 봉인
 // ────────────────────────────────────────────────────────────────

 /**
 * **S5** — `rename` 이 [DocumentRepository.saveDocument] 표시명 인자 없는 API 를 호출하는지 검증
 * (표시명 인자 없는 API 정합 봉인).
 *
 * createDocument 도 saveDocument 를 호출하므로 본 테스트는 createDocument 후 추가 1회 호출 검증.
 */
 @Test
 fun `S5 rename invokes saveDocument with displayName-updated metadata`() = runTest {
 // arrange — createDocument 1회 발생
 val item = repository.createDocument(displayName = "원본")

 // arrange — rename 호출의 saveDocument 인자만 capture
 val renamedDocSlot = slot<Document>()
 coEvery { documentRepository.saveDocument(capture(renamedDocSlot), any(), any()) } answers {
 val doc = renamedDocSlot.captured
 val path = thirdArg<String>()
 File(path).outputStream().use { os ->
 typenSerializer.serialize(doc, secondArg(), os)
 }
 }

 // act
 val ok = repository.rename(item.id, "새 이름")
 assertThat(ok).isTrue()

 // assert: rename 의 saveDocument 호출의 metadata 가 displayName 갱신됨
 assertThat(renamedDocSlot.isCaptured).isTrue()
 assertThat(renamedDocSlot.captured.metadata).isNotNull()
 assertThat(renamedDocSlot.captured.metadata!!.displayName).isEqualTo("새 이름")
 assertThat(renamedDocSlot.captured.metadata!!.modifiedAt).isNotNull()
 }

 // ────────────────────────────────────────────────────────────────
 // S6: createDocument 의 metadata 사전 갱신 흐름 — Document.copy 우회 (class)
 // ────────────────────────────────────────────────────────────────

 /**
 * **S6** — Document 가 `class` (data class 미사용) 임을 고려한 metadata 사전 갱신 흐름.
 *
 * `documentRepository.createDocument()` 가 반환한 빈 Document 의 id / pages 가 그대로
 * 보존되며, metadata 만 신규 [DocumentMetadata] 로 교체되었음을 검증.
 */
 @Test
 fun `S6 createDocument preserves id and pages while injecting metadata`() = runTest {
 // arrange — production createDocument 의 반환값 capture
 val emptyDoc = Document.createEmpty()
 coEvery { documentRepository.createDocument() } returns emptyDoc

 val docSlot = slot<Document>()
 coEvery { documentRepository.saveDocument(capture(docSlot), any(), any()) } answers {
 val doc = docSlot.captured
 val path = thirdArg<String>()
 File(path).outputStream().use { os ->
 typenSerializer.serialize(doc, secondArg(), os)
 }
 }

 // act
 repository.createDocument(displayName = "metadata-preservation")

 // assert: id / pages 보존 (class — copy() 미사용 → 신규 Document 인스턴스 생성)
 val captured = docSlot.captured
 assertThat(captured.id).isEqualTo(emptyDoc.id)
 assertThat(captured.pages).isEqualTo(emptyDoc.pages)
 assertThat(captured.metadata).isNotNull()
 assertThat(captured.metadata!!.displayName).isEqualTo("metadata-preservation")
 }

 // ────────────────────────────────────────────────────────────────
 // S7: rename 의 다시 쓰기는 연 문서의 본문 저장소로
 // ────────────────────────────────────────────────────────────────

 /**
 * **S7** — `rename` 은 연 문서([DocumentRepository.openForOperation] — 단발 연산)의 본문 저장소를 그대로 [DocumentRepository.saveDocument]
 * 에 넘긴다. 문서 값의 획 · 이미지 element 는 원본 키만 가지므로, 다른 저장소로 다시 쓰면 원본을 찾지 못해 이름 변경이
 * 실패한다.
 */
 @Test
 fun `S7 rename saves with the bodies of the opened document`() = runTest {
 val item = repository.createDocument(displayName = "원본")
 val openedBodies = MemoryBodyStore()
 coEvery { documentRepository.openForOperation(item.sourceUri) } returns OpenedDocument(Document.createEmpty(), openedBodies)

 assertThat(repository.rename(item.id, "새 이름")).isTrue()

 coVerify(exactly = 1) { documentRepository.saveDocument(any(), match { it === openedBodies }, item.sourceUri) }
 }
}
