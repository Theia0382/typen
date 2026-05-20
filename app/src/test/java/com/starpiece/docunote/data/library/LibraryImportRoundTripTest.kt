package com.starpiece.docunote.data.library

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.data.file.LocalFileManager
import com.starpiece.docunote.data.library.index.LibraryIndexStore
import com.starpiece.docunote.data.library.thumbnail.ThumbnailCache
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.exception.FileNotFoundException
import com.starpiece.docunote.domain.export.PdfExporter
import com.starpiece.docunote.domain.library.naming.DefaultFileNameGenerator
import com.starpiece.docunote.domain.library.naming.DefaultFileNameGeneratorImpl
import com.starpiece.docunote.testing.DnoteFixtureFactory
import com.starpiece.docunote.testing.FakeThumbnailGenerator
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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

/**
 * **LIB-INT-IMPORT-1 (Tier 1)** — Repository import 라운드트립 단위 테스트 (DOCUNOTE-141 Stage 3).
 *
 * # 출처
 *
 * - Planning Worklog §3.2.1 LIB-INT-IMPORT-1 Tier 1 명세
 *   ([/Worklogs/202604/30/165935-DOCUNOTE-141-design-architect-Library통합UI테스트Planning](
 *    /Worklogs/202604/30/165935-DOCUNOTE-141-design-architect-Library통합UI테스트Planning))
 * - Planning §3.8.1 LIB-INT-IMPORT-1 (Tier 1) testcase 표
 * - Stage 2 Worklog §2.1 helper 카탈로그
 *   ([/Worklogs/202604/30/173422-DOCUNOTE-141-android-developer-Stage2-테스트인프라](
 *    /Worklogs/202604/30/173422-DOCUNOTE-141-android-developer-Stage2-테스트인프라))
 *
 * # 검증 범위
 *
 * 본 테스트는 [LocalLibraryRepository] 의 `importFromStream` API 를 **file InputStream 직접 주입 패턴**
 * (Planning §3.7 R4 — UDQ-2) 으로 검증한다. 즉, 외부 SAF Picker / FileProvider 를 우회하고,
 * cacheDir 의 임시 파일에 .dnote 바이트를 작성한 뒤 `file.inputStream()` use 블록으로 InputStream
 * 을 노출하여 Stream API 자연 처리 경로를 활용한다 (LocalLibraryRepositoryTest.T26~T28 패턴 인용).
 *
 * # DOCUNOTE-149 Stage 5 (D1) 변경
 *
 * Domain Layer 순수성 회복으로 [LocalLibraryRepository.importFromUri] 가
 * [LocalLibraryRepository.importFromStream] 으로 대체되었다 — Android Uri 의존 제거.
 * `Uri.fromFile()` 패턴은 더 이상 필요 없으며, file 의 inputStream() 을 use 블록으로 직접 활용한다.
 *
 * # Tier
 *
 * Tier 1 (Robolectric, DevContainer JVM). UI 영역은 Stage 4 의 LIB-INT-IMPORT-1 (Tier 2) 에서 별도 검증.
 *
 * # 의존성 (Planning §3.2.1)
 *
 * - 실 [LocalFileManager] (Robolectric Application Context)
 * - 실 [LibraryIndexStore]
 * - 실 [DnoteDocumentSerializer]
 * - mockk [DocumentRepository] (relaxed) — `loadDocument` / `deleteDocument` 만 동작 정의
 * - [FakeThumbnailGenerator] (Stage 2)
 * - mockk [PdfExporter] (relaxed) — Import 시나리오에서는 호출되지 않음
 * - 실 [DefaultFileNameGeneratorImpl]
 *
 * # 테스트 케이스
 *
 * | ID | 요지 |
 * |---|---|
 * | A | 기본 import 라운드트립 — `.dnote` → 새 LibraryItem (UUID/displayName/fileSize/sourceUri) |
 * | B | 다중 단락 .dnote import — 라운드트립 후 `loadDocument` 단락 수 일치 (DocumentRepository delegation 검증) |
 * | C | 동일 displayName 중복 import — 두 개의 별도 id (충돌 차단 정책 없음) |
 * | D | 재시작 시뮬레이션 (인덱스 자가 복구) — 신규 Repository 가 import 항목 동일 발견 |
 * | E | 잘못된 .dnote (파일 손상) import — 인덱스 무변경 + 예외 전파 |
 * | F | import 후 export 라운드트립 — `exportToStream` 산출 .dnote 와 source .dnote 의 displayName 일치 |
 *
 * # Setup / Teardown (D7 — 메서드 단위 격리)
 *
 * - `@Before` : Robolectric Application Context 의 `filesDir/library` 와 `cacheDir/library` 를
 *   recursive delete 한 뒤, [LocalLibraryRepository] 인스턴스를 새로 생성한다.
 * - `@After`  : 동일 디렉터리 다시 recursive delete + Koin / mockk 정리 (BaseTest).
 *
 * @see com.starpiece.docunote.testing.DnoteFixtureFactory
 * @see com.starpiece.docunote.testing.FakeThumbnailGenerator
 * @see com.starpiece.docunote.data.library.LocalLibraryRepository
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class LibraryImportRoundTripTest : BaseTest() {

    private lateinit var fileManager: LocalFileManager
    private lateinit var documentRepository: DocumentRepository
    private lateinit var dnoteSerializer: DnoteDocumentSerializer
    private lateinit var indexStore: LibraryIndexStore
    private lateinit var applicationScope: CoroutineScope
    private lateinit var thumbnailGenerator: FakeThumbnailGenerator
    private lateinit var thumbnailCache: ThumbnailCache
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

        fileManager = LocalFileManager(context)
        // DOCUNOTE-149 Stage 9 (D2): safFileBridge 제거 — 1차 Stage 5 (D1) 후 LocalLibraryRepository
        //   에서 사용 0건의 데드 의존이었음. 본 테스트는 path 모드만 사용.
        dnoteSerializer = DnoteDocumentSerializer()
        documentRepository = mockk(relaxed = true)

        // mock 동작 정의: createDocument / loadDocument / deleteDocument.
        // saveDocument 는 LocalLibraryRepository 의 importFromStream 흐름에서 호출되지 않음 (writeAtomic 직접).
        coEvery { documentRepository.createDocument() } returns Document.createEmpty()
        coEvery { documentRepository.loadDocument(any()) } returns Document.createEmpty()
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

        // baseDir = filesDir/library (LocalLibraryRepositoryTest 패턴 인용 Lines 138~141)
        val baseDir = File(fileManager.getDefaultDirectory())
        baseDir.mkdirs()

        indexStore = LibraryIndexStore(
            context = context,
            fileManager = fileManager,
            json = indexJson,
            manifestJson = manifestJson,
            baseDirProvider = { baseDir },
        )
        applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        // Stage 2 산출 helper.
        thumbnailGenerator = FakeThumbnailGenerator()
        thumbnailCache = ThumbnailCache()
        defaultFileNameGenerator = DefaultFileNameGeneratorImpl()

        pdfExporter = mockk(relaxed = true) {
            coEvery { export(any(), any()) } returns Result.success(Unit)
        }

        repository = LocalLibraryRepository(
            fileManager = fileManager,
            documentRepository = documentRepository,
            dnoteSerializer = dnoteSerializer,
            indexStore = indexStore,
            applicationScope = applicationScope,
            thumbnailGenerator = thumbnailGenerator,
            thumbnailCache = thumbnailCache,
            cacheDir = context.cacheDir,
            defaultFileNameGenerator = defaultFileNameGenerator,
            pdfExporter = pdfExporter,
        )
    }

    @After
    fun cleanup() {
        try {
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
     * 외부 .dnote 시뮬레이션 — cacheDir/import-roundtrip 에 fixture 바이트를 기록한 뒤
     * [File] + [android.net.Uri] 페어로 노출한다.
     *
     * # DOCUNOTE-149 Stage 5 (D1) 이후
     *
     * importFromStream / exportToStream 호출 사이트는 더 이상 Uri 가 필요 없다 ([File.inputStream]
     * / [java.io.ByteArrayOutputStream] 사용). Uri 는 후속 호환성 (혹시 추가될 SAF wrapper 테스트)
     * 을 위해 반환값에 유지하지만, 본 테스트 대부분의 케이스는 destructuring 의 `_` 로 무시한다.
     */
    private fun writeExternalDnote(label: String, bytes: ByteArray): Pair<File, android.net.Uri> {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val dir = File(context.cacheDir, "import-roundtrip").apply { mkdirs() }
        val file = File(dir, "$label-${System.nanoTime()}.dnote")
        DnoteFixtureFactory.writeToFile(file, bytes)
        return file to android.net.Uri.fromFile(file)
    }

    // ════════════════════════════════════════════════════════════════
    // LIB-INT-IMPORT-1-A: 기본 import 라운드트립
    // ════════════════════════════════════════════════════════════════

    /**
     * **LIB-INT-IMPORT-1-A**: valid .dnote 를 import 하면 새 UUID / 보존된 displayName /
     * 내부 baseDir 의 sourceUri / 측정된 fileSize 를 가진 LibraryItem 이 생성된다.
     *
     * DOCUNOTE-149 Stage 5 (D1): importFromUri → importFromStream 시그니처 변경.
     * 호출자가 file.inputStream() use 블록으로 InputStream 보유.
     */
    @Test
    fun `LIB-INT-IMPORT-1-A basic import roundtrip preserves displayName and creates fresh item`() = runTest {
        // arrange
        val displayName = "LIB-INT-IMPORT-1-A 외부 문서"
        val bytes = DnoteFixtureFactory.createDnoteWithText(
            displayName = displayName,
            text = "Stage 3 import 검증 본문",
        )
        val (externalFile, _) = writeExternalDnote(label = "import-A", bytes = bytes)
        assertThat(externalFile.exists()).isTrue()
        val externalSize = externalFile.length()

        // act — DOCUNOTE-149 D1: stream 화 (displayName = null → manifest 폴백)
        val item = externalFile.inputStream().use { input ->
            repository.importFromStream(input, displayName = null)
        }

        // assert: id / displayName 보존
        assertThat(item.id).isNotEmpty()
        assertThat(item.displayName).isEqualTo(displayName)

        // assert: 내부 baseDir 으로 복사됨 (외부 경로와 다른 sourceUri)
        assertThat(item.sourceUri).isNotEqualTo(externalFile.absolutePath)
        assertThat(item.sourceUri).startsWith(fileManager.getDefaultDirectory())
        assertThat(File(item.sourceUri).exists()).isTrue()

        // assert: fileSize 측정 (UDQ-2 / D9)
        assertThat(item.fileSize).isNotNull()
        assertThat(item.fileSize).isEqualTo(externalSize)
        assertThat(File(item.sourceUri).length()).isEqualTo(externalSize)

        // assert: observeAll 에 1건 추가
        val all = repository.observeAll().first()
        assertThat(all).hasSize(1)
        assertThat(all.first().id).isEqualTo(item.id)
        assertThat(all.first().displayName).isEqualTo(displayName)
    }

    // ════════════════════════════════════════════════════════════════
    // LIB-INT-IMPORT-1-B: 다중 단락 .dnote import
    // ════════════════════════════════════════════════════════════════

    /**
     * **LIB-INT-IMPORT-1-B**: 다수 Paragraph 를 가진 .dnote 를 import 한 뒤
     * `loadDocument` (mock) 가 sourceUri 로 호출되어 라운드트립 위임이 발생함을 검증한다.
     *
     * 본 테스트는 mockk DocumentRepository 의 `loadDocument` 가 빈 Document 를 반환하도록 stub 되어 있으므로,
     * 실제 단락 수 비교는 mock 동작에 종속되지 않도록 (a) `sourceUri` 가 실제 디스크에 존재하고
     * (b) 그 .dnote 를 직접 [DnoteDocumentSerializer.deserialize] 로 라운드트립 하여 단락 수를 검증한다.
     * 이 패턴은 `DocumentRepository` 의 진짜 직렬화 동작을 본 테스트에서 흉내내지 않으면서도
     * Repository 가 manifest displayName 을 보존하고 byte stream 을 atomic 복사함을 보장한다.
     */
    @Test
    fun `LIB-INT-IMPORT-1-B multi-paragraph dnote import preserves paragraph structure on disk`() = runTest {
        // arrange
        val paragraphCount = 10
        val displayName = "LIB-INT-IMPORT-1-B 다중 단락"
        val bytes = DnoteFixtureFactory.createDnoteWithMultipleParagraphs(
            displayName = displayName,
            paragraphCount = paragraphCount,
        ) { index -> "단락 #${index + 1} (LIB-INT-IMPORT-1-B)" }
        val (externalFile, _) = writeExternalDnote(label = "import-B", bytes = bytes)

        // act — DOCUNOTE-149 D1: stream 화
        val item = externalFile.inputStream().use { input ->
            repository.importFromStream(input, displayName = null)
        }

        // assert: 내부 baseDir 의 .dnote 가 외부와 byte-equal
        val importedFile = File(item.sourceUri)
        assertThat(importedFile.length()).isEqualTo(externalFile.length())
        assertThat(importedFile.readBytes()).isEqualTo(externalFile.readBytes())

        // assert: 라운드트립 — DnoteDocumentSerializer 로 직접 deserialize 후 단락 수 일치
        val roundTripped = importedFile.inputStream().use { input ->
            dnoteSerializer.deserialize(input)
        }
        // DOCUNOTE-178 Stage 1 — v2 mapping: Document.sections → Document.pages (Page sealed cast).
        // Per Planning §5.3, paragraph 총 수는 PermanentPage.flow.paragraphs 합으로 계산.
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
     * **LIB-INT-IMPORT-1-C**: 같은 displayName 의 .dnote 를 두 번 import 하면 두 개의 별개 id /
     * 별개 sourceUri 가 발급된다 (Library 정책: displayName 충돌 차단 없음 — D3 새 UUID 발급).
     */
    @Test
    fun `LIB-INT-IMPORT-1-C duplicate displayName import creates two independent items`() = runTest {
        // arrange
        val sharedName = "LIB-INT-IMPORT-1-C 공유 이름"
        val bytes = DnoteFixtureFactory.createDnoteWithText(displayName = sharedName, text = "원본")
        val (file1, _) = writeExternalDnote(label = "import-C-first", bytes = bytes)
        val (file2, _) = writeExternalDnote(label = "import-C-second", bytes = bytes)

        // act — DOCUNOTE-149 D1: stream 화
        val first = file1.inputStream().use { input ->
            repository.importFromStream(input, displayName = null)
        }
        val second = file2.inputStream().use { input ->
            repository.importFromStream(input, displayName = null)
        }

        // assert: 두 항목 모두 동일 displayName
        assertThat(first.displayName).isEqualTo(sharedName)
        assertThat(second.displayName).isEqualTo(sharedName)

        // assert: id 와 sourceUri 는 서로 다름 (D3 새 UUID)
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
        // arrange & act 1: import — DOCUNOTE-149 D1: stream 화
        val displayName = "LIB-INT-IMPORT-1-D 재시작 검증"
        val bytes = DnoteFixtureFactory.createDnoteWithText(displayName = displayName, text = "재시작 본문")
        val (externalFile, _) = writeExternalDnote(label = "import-D", bytes = bytes)
        val originalItem = externalFile.inputStream().use { input ->
            repository.importFromStream(input, displayName = null)
        }

        // act 2: 새 Repository 로 재시작 시뮬레이션 (인덱스 파일은 보존됨)
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val newRepository = LocalLibraryRepository(
            fileManager = fileManager,
            documentRepository = documentRepository,
            dnoteSerializer = dnoteSerializer,
            indexStore = indexStore,
            applicationScope = newScope,
            thumbnailGenerator = FakeThumbnailGenerator(),
            thumbnailCache = ThumbnailCache(),
            cacheDir = context.cacheDir,
            defaultFileNameGenerator = defaultFileNameGenerator,
            pdfExporter = pdfExporter,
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
    }

    // ════════════════════════════════════════════════════════════════
    // LIB-INT-IMPORT-1-E: 잘못된 .dnote (파일 손상) import
    // ════════════════════════════════════════════════════════════════

    /**
     * **LIB-INT-IMPORT-1-E**: 손상된 byte 시퀀스를 import 하면 [IllegalArgumentException] 또는
     * I/O 계열 예외가 전파되며, 인덱스에 변동이 없다. (LocalLibraryRepository.importFromStream
     * + LocalLibraryRepositoryTest.T28 패턴 인용)
     */
    @Test
    fun `LIB-INT-IMPORT-1-E corrupt dnote import does not mutate library state`() = runTest {
        // arrange: 정상 baseline 1 건 — DOCUNOTE-149 D1: stream 화
        val baselineBytes = DnoteFixtureFactory.createMinimalDnote(displayName = "baseline")
        val (baselineFile, _) = writeExternalDnote(label = "import-E-baseline", bytes = baselineBytes)
        val baseline = baselineFile.inputStream().use { input ->
            repository.importFromStream(input, displayName = null)
        }

        val before = repository.observeAll().first()
        assertThat(before).hasSize(1)
        assertThat(before.first().id).isEqualTo(baseline.id)

        // arrange: 손상된 .dnote (DnoteFixtureFactory.createCorruptDnote — ZIP 헤더 없는 byte 시퀀스)
        val (corruptFile, _) = writeExternalDnote(
            label = "import-E-corrupt",
            bytes = DnoteFixtureFactory.createCorruptDnote(),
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

        // assert: 예외가 발생함 (IllegalArgumentException 또는 I/O 계열)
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
     * 내보낸 .dnote 가 source 와 byte-equal 하다 (zero-cost ZIP byte copy 정책 검증).
     *
     * Library Module 의 export 흐름은 .dnote → .dnote 의 zero-cost stream copy 이므로
     * 두 ZIP 파일은 byte-equal 해야 한다 (LocalLibraryRepositoryTest.T29 패턴 인용 Lines 891~910).
     * 본 테스트는 import 와 export 를 합쳐 라운드트립 무결성을 한 번에 검증한다.
     */
    @Test
    fun `LIB-INT-IMPORT-1-F import then export produces byte-equal dnote`() = runTest {
        // arrange: 외부 .dnote (3 단락) — DOCUNOTE-149 D1: stream 화
        val displayName = "LIB-INT-IMPORT-1-F 라운드트립"
        val bytes = DnoteFixtureFactory.createDnoteWithMultipleParagraphs(
            displayName = displayName,
            paragraphCount = 3,
        ) { i -> "라운드트립 단락 ${i + 1}" }
        val (sourceFile, _) = writeExternalDnote(label = "import-F-source", bytes = bytes)

        // act 1: import
        val item = sourceFile.inputStream().use { input ->
            repository.importFromStream(input, displayName = null)
        }
        val importedFile = File(item.sourceUri)
        assertThat(importedFile.exists()).isTrue()
        // 내부 baseDir 의 .dnote 와 외부 source 가 byte-equal (atomic copy 검증)
        assertThat(importedFile.readBytes()).isEqualTo(sourceFile.readBytes())

        // act 2: export 외부 destination 으로
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val destDir = File(context.cacheDir, "import-roundtrip").apply { mkdirs() }
        val destFile = File(destDir, "import-F-export-${System.nanoTime()}.dnote")
        val exportResult = destFile.outputStream().use { output ->
            repository.exportToStream(item.id, output)
        }

        // assert: export 성공 + byte-equal 라운드트립
        assertThat(exportResult).isTrue()
        assertThat(destFile.exists()).isTrue()
        assertThat(destFile.readBytes()).isEqualTo(sourceFile.readBytes())

        // assert: 원본 LibraryItem 무변경 (export 는 read-only)
        val unchanged = repository.get(item.id)
        assertThat(unchanged).isNotNull()
        assertThat(unchanged!!.id).isEqualTo(item.id)
        assertThat(unchanged.displayName).isEqualTo(displayName)
        assertThat(unchanged.sourceUri).isEqualTo(item.sourceUri)
    }
}
