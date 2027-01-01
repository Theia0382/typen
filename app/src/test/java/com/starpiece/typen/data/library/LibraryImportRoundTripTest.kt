package com.starpiece.typen.data.library

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.domain.testing.openDocumentForTest
import com.starpiece.typen.files.adapter.local.LocalFileManager
import com.starpiece.typen.document.storage.adapter.typen.repository.LocalDocumentRepository
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.TypenDocumentSerializer
import com.starpiece.typen.document.storage.adapter.typen.testing.TypenFixtureFactory
import com.starpiece.typen.document.storage.adapter.typen.testing.deserializeDocument
import com.starpiece.typen.document.storage.adapter.typen.testing.testTypenSerializer
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.data.library.index.LibraryIndexStore
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.DocumentRepository
import com.starpiece.typen.domain.export.PdfExporter
import com.starpiece.typen.domain.library.fixtures.InMemoryPageFlowAxisStore
import com.starpiece.typen.domain.library.naming.DefaultFileNameGenerator
import com.starpiece.typen.domain.library.naming.DefaultFileNameGeneratorImpl
import com.starpiece.typen.domain.library.repository.NoOpRecoverySnapshotStore
import com.starpiece.typen.domain.library.fixtures.InMemoryViewportAnchorStore
import com.starpiece.typen.domain.library.repository.NoOpSaveFailureStore
import com.starpiece.typen.testing.FakeThumbnailGenerator
import io.mockk.coEvery
import io.mockk.mockk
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
import com.starpiece.typen.files.adapter.local.AndroidStorageFailureClassifier
import com.starpiece.typen.testing.testFileManager
import com.starpiece.typen.testing.testLibraryFiles
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.ContainerCodecs
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.DefaultFormatDetector
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.DefaultTypenImportInspector

/**
 * **LIB-INT-IMPORT-1 (Tier 1)** — Repository import 라운드트립 단위 테스트
 *
 * # 출처
 *
 * - LIB-INT-IMPORT-1 (Tier 1) 명세와 testcase 표
 * ([DOCUNOTE-141 Library 통합 UI 테스트](https://starpiecenet.atlassian.net/browse/DOCUNOTE-141))
 * - 테스트 helper — [com.starpiece.typen.document.storage.adapter.typen.testing.TypenFixtureFactory] ·
 * [com.starpiece.typen.testing.FakeThumbnailGenerator]
 *
 * # 검증 범위
 *
 * 본 테스트는 [LocalLibraryRepository] 의 `importFromStream` API 를 **file InputStream 직접 주입 패턴**
 * 으로 검증한다. 즉, 외부 SAF Picker / FileProvider 를 우회하고,
 * cacheDir 의 임시 파일에 .typen 바이트를 작성한 뒤 `file.inputStream()` use 블록으로 InputStream
 * 을 노출하여 Stream API 자연 처리 경로를 활용한다 (LocalLibraryRepositoryTest.T26~T28 패턴 인용).
 *
 * # InputStream 기반 API
 *
 * Domain Layer 는 Android `Uri` 에 의존하지 않는다 — [LocalLibraryRepository.importFromStream]
 * 은 [java.io.InputStream] 만 수신하므로 `Uri.fromFile()` 패턴은 필요 없으며, file 의
 * inputStream() 을 use 블록으로 직접 활용한다.
 *
 * # Tier
 *
 * Tier 1 (Robolectric, DevContainer JVM). UI 영역은 LIB-INT-IMPORT-1 (Tier 2) 에서 별도 검증.
 *
 * # 의존성
 *
 * - 실 [LocalFileManager] (Robolectric Application Context)
 * - 실 [LibraryIndexStore]
 * - 실 [TypenDocumentSerializer]
 * - 실 [LocalDocumentRepository] — Import 는 스테이징 파일을 열어 검증하고, 열린 문서를 라이브러리 파일에 다시 써서 등재한다
 * - [FakeThumbnailGenerator]
 * - mockk [PdfExporter] (relaxed) — Import 시나리오에서는 호출되지 않음
 * - 실 [DefaultFileNameGeneratorImpl]
 *
 * # 테스트 케이스
 *
 * | ID | 요지 |
 * |---|---|
 * | A | 기본 import 라운드트립 — `.typen` → 새 LibraryItem (UUID/displayName/fileSize/sourceUri) |
 * | B | 다중 단락 .typen import — 라운드트립 후 단락 수 일치 (DocumentRepository delegation 검증) |
 * | C | 동일 displayName 중복 import — 두 개의 별도 id (충돌 차단 정책 없음) |
 * | D | 재시작 시뮬레이션 (인덱스 자가 복구) — 신규 Repository 가 import 항목 동일 발견 |
 * | E | 잘못된 .typen (파일 손상) import — 인덱스 무변경 + 예외 전파 |
 * | F | import 후 export 라운드트립 — 내용은 source 와 같고, `exportToStream` 산출은 라이브러리 파일과 byte-equal |
 * | G | 프레임 측정 시험 문서(측정 모듈 assets 에 커밋된 `fixtures/frame-mixed.typen`)이 import 검사를 통과하고 생성기가 쓴 배치 그대로 열린다 |
 *
 * # Setup / Teardown (메서드 단위 격리)
 *
 * - `@Before` : Robolectric Application Context 의 `filesDir/library` 와 `cacheDir/library` 를
 * recursive delete 한 뒤, [LocalLibraryRepository] 인스턴스를 새로 생성한다.
 * - `@After` : 동일 디렉터리 다시 recursive delete + Koin / mockk 정리 (BaseTest).
 *
 * @see com.starpiece.typen.document.storage.adapter.typen.testing.TypenFixtureFactory
 * @see com.starpiece.typen.testing.FakeThumbnailGenerator
 * @see com.starpiece.typen.data.library.LocalLibraryRepository
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class LibraryImportRoundTripTest : BaseTest() {

 private lateinit var fileManager: LocalFileManager
 private lateinit var documentRepository: DocumentRepository
 private lateinit var typenSerializer: TypenDocumentSerializer
 private lateinit var indexStore: LibraryIndexStore
 private lateinit var applicationScope: CoroutineScope
 private lateinit var thumbnailGenerator: FakeThumbnailGenerator
 private lateinit var defaultFileNameGenerator: DefaultFileNameGenerator
 private lateinit var pdfExporter: PdfExporter
 private lateinit var repository: LocalLibraryRepository

 @Before
 fun setup() {
 // Robolectric Context 의 library / cache 디렉터리를 메서드 단위로 격리.
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 File(context.filesDir, "library").deleteRecursively()
 File(context.cacheDir, "library").deleteRecursively()
 File(context.cacheDir, "import-roundtrip").deleteRecursively()

 try {
 stopKoin()
 } catch (e: Exception) {
 // Koin 미시작 시 무시
 }

 fileManager = testFileManager(context)
 typenSerializer = testTypenSerializer()
 // 실 문서 저장소 — Import 의 열기 · 본문 선검증 · 다시 쓰기(등재)가 실제 파일을 지난다.
 documentRepository = LocalDocumentRepository(fileManager, typenSerializer)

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

 // baseDir = filesDir/library (LocalLibraryRepositoryTest 패턴 인용 Lines 138~141)
 val baseDir = File(testLibraryFiles().getDefaultDirectory())
 baseDir.mkdirs()

 indexStore = LibraryIndexStore(
 fileManager = fileManager,
 json = indexJson,
 manifestJson = manifestJson,
 baseDirProvider = { baseDir },
 )
 applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

 // 산출 helper.
 thumbnailGenerator = FakeThumbnailGenerator()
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
 File(context.cacheDir, "import-roundtrip").deleteRecursively()
 } catch (e: Exception) {
 // 정리 실패 무시
 }
 }

 // ─────────── 헬퍼 ───────────

 /**
 * 외부 .typen 시뮬레이션 — cacheDir/import-roundtrip 에 fixture 바이트를 기록한 뒤
 * [File] + [android.net.Uri] 페어로 노출한다.
 *
 * # 반환 Uri
 *
 * importFromStream / exportToStream 호출 사이트는 더 이상 Uri 가 필요 없다 ([File.inputStream]
 * / [java.io.ByteArrayOutputStream] 사용). Uri 는 후속 호환성 (혹시 추가될 SAF wrapper 테스트)
 * 을 위해 반환값에 유지하지만, 본 테스트 대부분의 케이스는 destructuring 의 `_` 로 무시한다.
 */
 private fun writeExternalTypen(label: String, bytes: ByteArray): Pair<File, android.net.Uri> {
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val dir = File(context.cacheDir, "import-roundtrip").apply { mkdirs() }
 val file = File(dir, "$label-${System.nanoTime()}.typen")
 TypenFixtureFactory.writeToFile(file, bytes)
 return file to android.net.Uri.fromFile(file)
 }

 // ════════════════════════════════════════════════════════════════
 // LIB-INT-IMPORT-1-A: 기본 import 라운드트립
 // ════════════════════════════════════════════════════════════════

 /**
 * **LIB-INT-IMPORT-1-A**: valid .typen 을 import 하면 새 UUID / 보존된 displayName /
 * 내부 baseDir 의 sourceUri / 측정된 fileSize 를 가진 LibraryItem 이 생성된다.
 *
 * 호출자가 file.inputStream() use 블록으로 확보한 InputStream 을 importFromStream 에 전달한다.
 */
 @Test
 fun `LIB-INT-IMPORT-1-A basic import roundtrip preserves displayName and creates fresh item`() = runTest {
 // arrange
 val displayName = "LIB-INT-IMPORT-1-A 외부 문서"
 val bytes = TypenFixtureFactory.createTypenWithText(
 displayName = displayName,
 text = "import 검증 본문",
 )
 val (externalFile, _) = writeExternalTypen(label = "import-A", bytes = bytes)
 assertThat(externalFile.exists()).isTrue()

 // act — stream 화 (displayName = null → 문서 metadata 표시명 폴백)
 val item = externalFile.inputStream().use { input ->
 repository.importFromStream(input, displayName = null)
 }

 // assert: id / displayName 보존
 assertThat(item.id).isNotEmpty()
 assertThat(item.displayName).isEqualTo(displayName)

 // assert: 내부 baseDir 에 다시 써서 등재됨 (외부 경로와 다른 sourceUri)
 assertThat(item.sourceUri).isNotEqualTo(externalFile.absolutePath)
 assertThat(item.sourceUri).startsWith(testLibraryFiles().getDefaultDirectory())
 assertThat(File(item.sourceUri).exists()).isTrue()

 // assert: fileSize 측정 — 다시 쓴 라이브러리 파일의 실제 길이
 assertThat(item.fileSize).isNotNull()
 assertThat(item.fileSize!!).isGreaterThan(0L)
 assertThat(item.fileSize).isEqualTo(File(item.sourceUri).length())

 // assert: 본문 보존 — 라이브러리 파일을 다시 열면 같은 텍스트
 val reopened = File(item.sourceUri).inputStream().use { typenSerializer.deserializeDocument(it) }
 val texts = reopened.pages.filterIsInstance<PermanentPage>().flatMap { page -> page.flow.paragraphs.flatMap { it.runs.map { run -> run.text } } }
 assertThat(texts).contains("import 검증 본문")

 // assert: observeAll 에 1건 추가
 val all = repository.observeAll().first()
 assertThat(all).hasSize(1)
 assertThat(all.first().id).isEqualTo(item.id)
 assertThat(all.first().displayName).isEqualTo(displayName)
 }

 // ════════════════════════════════════════════════════════════════
 // LIB-INT-IMPORT-1-B: 다중 단락 .typen import
 // ════════════════════════════════════════════════════════════════

 /**
 * **LIB-INT-IMPORT-1-B**: 다수 Paragraph 를 가진 .typen 을 import 하면 라이브러리 파일(열린 문서를 다시 쓴 파일)을
 * 다시 열었을 때 단락 구조가 source 와 같다 — Import 는 바이트를 복사하지 않고 다시 쓰므로 바이트가 아니라 구조를 대조한다.
 */
 @Test
 fun `LIB-INT-IMPORT-1-B multi-paragraph typen import preserves paragraph structure on disk`() = runTest {
 // arrange
 val paragraphCount = 10
 val displayName = "LIB-INT-IMPORT-1-B 다중 단락"
 val bytes = TypenFixtureFactory.createTypenWithMultipleParagraphs(
 displayName = displayName,
 paragraphCount = paragraphCount,
 ) { index -> "단락 #${index + 1} (LIB-INT-IMPORT-1-B)" }
 val (externalFile, _) = writeExternalTypen(label = "import-B", bytes = bytes)

 // act — D1: stream 화
 val item = externalFile.inputStream().use { input ->
 repository.importFromStream(input, displayName = null)
 }

 val importedFile = File(item.sourceUri)

 // assert: 라운드트립 — TypenDocumentSerializer 로 직접 deserialize 후 단락 수 일치
 val roundTripped = importedFile.inputStream().use { input ->
 typenSerializer.deserializeDocument(input)
 }
 // Document.sections → Document.pages (Page sealed cast).
 // paragraph 총 수는 PermanentPage.flow.paragraphs 합으로 계산.
 val totalParagraphs = roundTripped.pages
 .filterIsInstance<PermanentPage>()
 .sumOf { it.flow.paragraphs.size }
 assertThat(totalParagraphs).isEqualTo(paragraphCount)

 // assert: displayName 보존
 assertThat(item.displayName).isEqualTo(displayName)
 }

 // ════════════════════════════════════════════════════════════════
 // LIB-INT-IMPORT-1-C: 동일 displayName 중복 import
 // ════════════════════════════════════════════════════════════════

 /**
 * **LIB-INT-IMPORT-1-C**: 같은 displayName 의 .typen 을 두 번 import 하면 두 개의 별개 id /
 * 별개 sourceUri 가 발급된다 (Library 정책: displayName 충돌 차단 없음 — D3 새 UUID 발급).
 */
 @Test
 fun `LIB-INT-IMPORT-1-C duplicate displayName import creates two independent items`() = runTest {
 // arrange
 val sharedName = "LIB-INT-IMPORT-1-C 공유 이름"
 val bytes = TypenFixtureFactory.createTypenWithText(displayName = sharedName, text = "원본")
 val (file1, _) = writeExternalTypen(label = "import-C-first", bytes = bytes)
 val (file2, _) = writeExternalTypen(label = "import-C-second", bytes = bytes)

 // act — D1: stream 화
 val first = file1.inputStream().use { input ->
 repository.importFromStream(input, displayName = null)
 }
 val second = file2.inputStream().use { input ->
 repository.importFromStream(input, displayName = null)
 }

 // assert: 두 항목 모두 동일 displayName
 assertThat(first.displayName).isEqualTo(sharedName)
 assertThat(second.displayName).isEqualTo(sharedName)

 // assert: id 와 sourceUri 는 서로 다름 (import 마다 새 UUID 발급)
 assertThat(first.id).isNotEqualTo(second.id)
 assertThat(first.sourceUri).isNotEqualTo(second.sourceUri)
 assertThat(File(first.sourceUri).exists()).isTrue()
 assertThat(File(second.sourceUri).exists()).isTrue()

 // assert: observeAll 에 2건 모두 존재
 val all = repository.observeAll().first()
 assertThat(all).hasSize(2)
 val ids = all.map { it.id }.toSet()
 assertThat(ids).containsExactly(first.id, second.id)
 }

 // ════════════════════════════════════════════════════════════════
 // LIB-INT-IMPORT-1-D: 재시작 시뮬레이션 (인덱스 자가 복구)
 // ════════════════════════════════════════════════════════════════

 /**
 * **LIB-INT-IMPORT-1-D**: import 후 신규 [LocalLibraryRepository] 인스턴스를 만들면
 * 인덱스 파일 보존 + 자가 복구로 동일 항목이 복원된다 (LocalLibraryRepositoryTest.T14 패턴 인용 Lines 421~448).
 */
 @Test
 fun `LIB-INT-IMPORT-1-D restart preserves imported item via persisted index`() = runTest {
 // arrange & act 1: import — D1: stream 화
 val displayName = "LIB-INT-IMPORT-1-D 재시작 검증"
 val bytes = TypenFixtureFactory.createTypenWithText(displayName = displayName, text = "재시작 본문")
 val (externalFile, _) = writeExternalTypen(label = "import-D", bytes = bytes)
 val originalItem = externalFile.inputStream().use { input ->
 repository.importFromStream(input, displayName = null)
 }

 // act 2: 새 Repository 로 재시작 시뮬레이션 (인덱스 파일은 보존됨)
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
 val newRepository = LocalLibraryRepository(
 fileManager = fileManager,
 libraryFiles = testLibraryFiles(),
 failureClassifier = AndroidStorageFailureClassifier(),
 documentRepository = documentRepository,
 indexStore = indexStore,
 applicationScope = newScope,
 thumbnailGenerator = FakeThumbnailGenerator(),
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

 // assert: 동일 id / displayName / sourceUri 복원
 val restored = newRepository.get(originalItem.id)
 assertThat(restored).isNotNull()
 assertThat(restored!!.id).isEqualTo(originalItem.id)
 assertThat(restored.displayName).isEqualTo(displayName)
 assertThat(restored.sourceUri).isEqualTo(originalItem.sourceUri)

 // assert: observeAll 결과 동일 (size 1)
 val list = newRepository.observeAll().first()
 assertThat(list).hasSize(1)
 assertThat(list.first().id).isEqualTo(originalItem.id)
 newScope.cancel()
 }

 // ════════════════════════════════════════════════════════════════
 // LIB-INT-IMPORT-1-E: 잘못된 .typen (파일 손상) import
 // ════════════════════════════════════════════════════════════════

 /**
 * **LIB-INT-IMPORT-1-E**: 손상된 byte 시퀀스를 import 하면 스테이징 복사의 앞부분 판정이
 * [com.starpiece.typen.document.InvalidTypenFormatException] 또는 I/O 계열
 * 예외를 던지며, 인덱스에 변동이 없다. (LocalLibraryRepository.importFromStream
 * + LocalLibraryRepositoryTest.T28 패턴 인용)
 */
 @Test
 fun `LIB-INT-IMPORT-1-E corrupt typen import does not mutate library state`() = runTest {
 // arrange: 정상 baseline 1 건 — D1: stream 화
 val baselineBytes = TypenFixtureFactory.createMinimalTypen(displayName = "baseline")
 val (baselineFile, _) = writeExternalTypen(label = "import-E-baseline", bytes = baselineBytes)
 val baseline = baselineFile.inputStream().use { input ->
 repository.importFromStream(input, displayName = null)
 }

 val before = repository.observeAll().first()
 assertThat(before).hasSize(1)
 assertThat(before.first().id).isEqualTo(baseline.id)

 // arrange: 손상된 .typen (TypenFixtureFactory.createCorruptTypen — ZIP 헤더 없는 byte 시퀀스)
 val (corruptFile, _) = writeExternalTypen(
 label = "import-E-corrupt",
 bytes = TypenFixtureFactory.createCorruptTypen(),
 )

 // act: 손상 import → 예외 전파
 var thrown: Throwable? = null
 try {
 corruptFile.inputStream().use { input ->
 repository.importFromStream(input, displayName = null)
 }
 } catch (e: Throwable) {
 thrown = e
 }

 // assert: 예외가 발생함 (InvalidTypenFormatException 또는 I/O 계열)
 assertThat(thrown).isNotNull()

 // assert: 라이브러리 상태 무변경 — baseline 만 존재
 val after = repository.observeAll().first()
 assertThat(after).hasSize(1)
 assertThat(after.first().id).isEqualTo(baseline.id)
 }

 // ════════════════════════════════════════════════════════════════
 // LIB-INT-IMPORT-1-F: import → export 라운드트립
 // ════════════════════════════════════════════════════════════════

 /**
 * **LIB-INT-IMPORT-1-F** (선택): import 후 [LocalLibraryRepository.exportToStream] 로 다시 외부에
 * 내보낸 .typen 은 라이브러리 파일과 byte-equal 하고(내보내기는 라이브러리 파일의 바이트 복사), 내용(단락 텍스트 ·
 * 표시명)은 source 와 같다.
 *
 * Import 는 열린 문서를 현행 형식으로 다시 써서 등재하므로 라이브러리 파일 · 내보낸 파일의 바이트는 source 와 다를 수 있다 —
 * 그래서 source 와는 내용을, 라이브러리 파일과는 바이트를 대조한다.
 */
 @Test
 fun `LIB-INT-IMPORT-1-F import then export keeps content and exports the library bytes`() = runTest {
 // arrange: 외부 .typen (3 단락) — D1: stream 화
 val displayName = "LIB-INT-IMPORT-1-F 라운드트립"
 val bytes = TypenFixtureFactory.createTypenWithMultipleParagraphs(
 displayName = displayName,
 paragraphCount = 3,
 ) { i -> "라운드트립 단락 ${i + 1}" }
 val (sourceFile, _) = writeExternalTypen(label = "import-F-source", bytes = bytes)

 // act 1: import
 val item = sourceFile.inputStream().use { input ->
 repository.importFromStream(input, displayName = null)
 }
 val importedFile = File(item.sourceUri)
 assertThat(importedFile.exists()).isTrue()
 // 라이브러리 파일의 내용이 source 와 같다 — 문서 id · 단락 텍스트
 val sourceDocument = sourceFile.inputStream().use { typenSerializer.deserializeDocument(it) }
 val importedDocument = importedFile.inputStream().use { typenSerializer.deserializeDocument(it) }
 assertThat(importedDocument.id).isEqualTo(sourceDocument.id)
 assertThat(paragraphTexts(importedDocument)).containsExactly("라운드트립 단락 1", "라운드트립 단락 2", "라운드트립 단락 3").inOrder()

 // act 2: export 외부 destination 으로
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val destDir = File(context.cacheDir, "import-roundtrip").apply { mkdirs() }
 val destFile = File(destDir, "import-F-export-${System.nanoTime()}.typen")
 val exportResult = destFile.outputStream().use { output ->
 repository.exportToStream(item.id, output)
 }

 // assert: export 성공 + 라이브러리 파일과 byte-equal (내보내기는 라이브러리 파일의 바이트 복사)
 assertThat(exportResult).isTrue()
 assertThat(destFile.exists()).isTrue()
 assertThat(destFile.readBytes()).isEqualTo(importedFile.readBytes())

 // assert: 원본 LibraryItem 무변경 (export 는 read-only)
 val unchanged = repository.get(item.id)
 assertThat(unchanged).isNotNull()
 assertThat(unchanged!!.id).isEqualTo(item.id)
 assertThat(unchanged.displayName).isEqualTo(displayName)
 assertThat(unchanged.sourceUri).isEqualTo(item.sourceUri)
 }

 // ════════════════════════════════════════════════════════════════
 // LIB-INT-IMPORT-1-G: 프레임 측정 시험 문서
 // ════════════════════════════════════════════════════════════════

 /**
 * **LIB-INT-IMPORT-1-G**: 프레임 측정 모듈이 측정 앱에 외부 열기로 넘기는 시험 문서(`tools/typen_testdoc.py --set frame`
 * 이 만든 .typen 2.7 바이트, `benchmark/src/main/assets/fixtures/frame-mixed.typen`)을 실 import 경로로 가져와 다시 읽는다.
 *
 * 측정 시나리오의 좌표가 이 배치에 기대므로(1 쪽 사각형 · 쪽마다 첫 단락 · 획 띠), 생성기 출력이 import 검사에 걸리거나
 * 배치가 달라지면 측정이 엉뚱한 경로를 탄다. 파일은 test 소스셋 resources 에 연결한 측정 모듈 assets 디렉터리에서
 * 클래스패스로 읽는다(`app/build.gradle.kts`) — 커밋된 바이트가 바뀌면 이 테스트의 입력도 바뀐다.
 * 기대값은 생성기 상수에서 손으로 옮긴 리터럴이다.
 */
 @Test
 fun `LIB-INT-IMPORT-1-G frame measurement fixture imports with generator layout intact`() = runTest {
 // arrange
 val bytes = requireNotNull(javaClass.classLoader?.getResourceAsStream("fixtures/frame-mixed.typen")) {
 "시험 문서가 클래스패스에 없습니다: fixtures/frame-mixed.typen"
 }.use { it.readBytes() }
 val (externalFile, _) = writeExternalTypen(label = "import-G", bytes = bytes)

 // act
 val item = externalFile.inputStream().use { input ->
 repository.importFromStream(input, displayName = null)
 }

 // assert — 생성기 배치(A4 12 쪽, 쪽마다 단락 14 · 획 20, 1 쪽 사각형 1, 3 · 7 쪽 이미지)
 val imported = File(item.sourceUri).inputStream().use { typenSerializer.deserializeDocument(it) }
 val pages = imported.pages.filterIsInstance<PermanentPage>()
 assertThat(pages).hasSize(12)
 assertThat(pages.map { it.flow.paragraphs.size }.distinct()).containsExactly(14)
 assertThat(pages.first().flow.paragraphs.first().runs.joinToString("") { it.text })
 .isEqualTo("프레임 측정 시험 문서 — 1 쪽")
 assertThat(pages.map { page -> page.overlays.count { it is StrokeElement } }.distinct()).containsExactly(20)
 assertThat(pages.first().overlays.filterIsInstance<ShapeElement>()).hasSize(1)
 assertThat(pages.drop(1).flatMap { it.overlays.filterIsInstance<ShapeElement>() }).isEmpty()
 assertThat(pages.withIndex().filter { (_, page) -> page.overlays.any { it is ImageElement } }.map { it.index + 1 })
 .containsExactly(3, 7).inOrder()
 }

 /** [document] 의 영구 페이지 단락 텍스트(런 텍스트를 이은 값)를 순서대로. */
 private fun paragraphTexts(document: Document): List<String> =
 document.pages.filterIsInstance<PermanentPage>().flatMap { page -> page.flow.paragraphs.map { p -> p.runs.joinToString("") { it.text } } }
}
