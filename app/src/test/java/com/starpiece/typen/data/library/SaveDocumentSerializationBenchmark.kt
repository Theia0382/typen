package com.starpiece.typen.data.library

import androidx.test.core.app.ApplicationProvider
import com.starpiece.typen.document.model.domain.testing.saveDocument
import com.starpiece.typen.files.adapter.local.LocalFileManager
import com.starpiece.typen.document.storage.adapter.typen.repository.LocalDocumentRepository
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.TypenDocumentSerializer
import com.starpiece.typen.document.storage.adapter.typen.testing.testTypenSerializer
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.data.library.index.LibraryIndexStore
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.domain.export.PdfExporter
import com.starpiece.typen.domain.library.fixtures.InMemoryPageFlowAxisStore
import com.starpiece.typen.domain.library.model.LibraryItem
import com.starpiece.typen.domain.library.naming.DefaultFileNameGeneratorImpl
import com.starpiece.typen.domain.library.repository.NoOpRecoverySnapshotStore
import com.starpiece.typen.domain.library.fixtures.InMemoryViewportAnchorStore
import com.starpiece.typen.domain.library.repository.NoOpSaveFailureStore
import com.starpiece.typen.domain.library.thumbnail.ThumbnailGenerator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import com.starpiece.typen.generate
import com.starpiece.typen.document.BodyLookup
import com.starpiece.typen.saveDocument
import com.starpiece.typen.files.adapter.local.AndroidStorageFailureClassifier
import com.starpiece.typen.testing.testFileManager
import com.starpiece.typen.testing.testLibraryFiles
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.ContainerCodecs
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.DefaultFormatDetector
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.DefaultTypenImportInspector

/**
 * 자동 저장 본문 영속화 경로의 직렬화/flush 시간 측정 벤치.
 *
 * Step 4-1 은 1000 단락 합성 Document 의 본문 write 단독 비용을
 * [LocalDocumentRepository.saveDocument] (실 [TypenDocumentSerializer] + 실 [LocalFileManager]
 * atomic write) 로 측정한다 — 직렬화 예산 <1.5초 충족 확인.
 *
 * Step 4-2 는 `onDispose` flush 의 실제 경계인 [LocalLibraryRepository.saveDocument]
 * (`ensureLoaded` + mutex 존재 확인 스냅샷 → `documentRepository.saveDocument` 본문 write →
 * fire-and-forget 썸네일 launch) 를 `runBlocking(NonCancellable)` 로 호출하여,
 * `AutoSaveController.flushNow` 의 실제 flush 호출 패턴과 동일한 호출 스레드 점유 시간을
 * 측정한다 — ANR 임계(메인 스레드 5초) 대비
 * 여유 확인. 썸네일 생성은 [applicationScope] 의 fire-and-forget launch 이므로 즉시 반환되어
 * 점유 시간에 포함되지 않는다.
 *
 * 두 Step 모두 tail(max) 기준 어서션으로 회귀를 가드한다 — median 기준은 tail spike(예산 위반)를
 * 통과시킬 수 있으므로 budget/ANR 가드는 max 기준이 타당하다. JUnit `assertTrue` 는 `-ea` 플래그와
 * 무관하게 무조건 평가되므로, 예산 위반 시 fail-loud 가 실제로 동작한다.
 *
 * # 한계 — fsync 비용은 이 벤치가 재지 못한다
 *
 * `LocalFileManager.writeAtomic` 이 rename 전 `os.fd.sync()` 로 tmp 파일 내용을 디스크에
 * 내구성 확정하는데, 여기서 사용하는 Robolectric 환경의 `filesDir`/`cacheDir` 는
 * (에뮬레이터·실기기와 달리) 임시 파일시스템 위에 있어 물리 디스크로의 flush 비용을 재현하지
 * 않는다 — 즉 이 벤치의 GREEN 은 fsync 를 포함한 저장 예산(<1.5초 / ANR 5초) 충족의 근거가
 * **아니다**(false-green). 회귀 감지 하한(직렬화 로직 자체의 성능 퇴화)으로는
 * 계속 유효하므로 존치하며, fsync 를 포함한 실측 예산 판정은 실기기 검증이
 * 1차 근거다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class SaveDocumentSerializationBenchmark : BaseTest() {

    private val serializationBudgetMs = 1_500L
    private val flushBudgetMs = 5_000L

    @Before
    fun setUp() {
        // 실 Application(TypenApplication) 의 onCreate 가 이 메서드보다 먼저 startKoin 을
        // 호출한다. 이 벤치는 Koin 없이 저장소를 직접 조립하므로 그 Koin 을 여기서 닫고 측정한다
        // (테스트 뒤 Koin 정지는 BaseTest teardown 이 맡는다).
        stopKoin()
    }

    /**
     * 1000 단락 합성 Document — 단일 PermanentPage + ephemeral 부재(최소 valid 구조).
     * 각 단락은 RunId 1 + 비자명 텍스트(실제 편집분 근사)로 구성한다.
     */
    private fun build1000ParagraphDocument(): Document {
        val sampleText =
            "The quick brown fox jumps over the lazy dog. 다람쥐 헌 쳇바퀴에 타고파. 0123456789"
        val paragraphs = (0 until 1000).map { i ->
            Paragraph(
                id = ParagraphId("para-$i"),
                format = ParagraphFormat(),
                runs = listOf(
                    Run(
                        id = RunId("run-$i"),
                        text = "$i: $sampleText",
                        format = TextFormat()
                    )
                )
            )
        }
        val page = PermanentPage(
            id = PageId("perm-bench-1"),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = paragraphs),
            ephemeralPageIds = emptyList()
        )
        return Document(
            id = DocumentId("doc-bench"),
            pages = listOf(page),
            metadata = null
        )
    }

    private fun newDocumentRepository(): Pair<LocalDocumentRepository, File> {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val fileManager = testFileManager(context)
        val repo = LocalDocumentRepository(fileManager, testTypenSerializer())
        val target = File(context.filesDir, "library/bench-${System.nanoTime()}.typen")
        target.parentFile?.mkdirs()
        return repo to target
    }

    /**
     * 실 flush 경계 [LocalLibraryRepository] 를 production 의존성으로 구성한다.
     * documentRepository 는 실 [LocalDocumentRepository] (본문 write 실측), 썸네일 생성기는
     * 즉시 false 반환 fake (fire-and-forget launch 의 즉시 반환 특성만 유지, 점유 시간 무관).
     * 단일 [LibraryItem] 을 인덱스에 사전 등록하여 mutex 존재 확인 스냅샷이 통과하도록 한다.
     */
    private fun newLibraryRepository(): Triple<LocalLibraryRepository, String, CoroutineScope> {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val fileManager = testFileManager(context)
        val documentRepository = LocalDocumentRepository(fileManager, testTypenSerializer())

        val itemId = java.util.UUID.randomUUID().toString()
        val fileName = testLibraryFiles().generateLibraryFileName(itemId)
        val sourceUri = testLibraryFiles().getAbsolutePath(fileName)

        // 본문 write 가 도달할 .typen 을 사전 작성(빈 문서) + 인덱스 항목 사전 등록.
        runBlocking { documentRepository.saveDocument(Document.createEmpty(), sourceUri) }

        val baseDir = File(testLibraryFiles().getDefaultDirectory()).also { it.mkdirs() }
        val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
        val indexStore = LibraryIndexStore(
            fileManager = fileManager,
            json = json,
            manifestJson = Json { ignoreUnknownKeys = true; encodeDefaults = true },
            baseDirProvider = { baseDir },
        )
        // 사전 등록 항목을 인덱스에 영속화하여 saveDocument 의 존재 확인 스냅샷이 통과하도록 한다.
        runBlocking {
            indexStore.save(
                com.starpiece.typen.data.library.index.LibraryIndexFile(
                    schemaVersion = com.starpiece.typen.data.library.index.LibraryIndexFile.CURRENT_SCHEMA_VERSION,
                    items = listOf(
                        LibraryItem(
                            id = itemId,
                            displayName = "bench",
                            sourceUri = sourceUri,
                            createdAt = 0L,
                            modifiedAt = 0L,
                            fileSize = null,
                        )
                    ),
                    modifiedAt = "1970-01-01T00:00:00Z",
                )
            )
        }

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val thumbnailGenerator = object : ThumbnailGenerator {
            override suspend fun generate(document: Document, bodies: BodyLookup, outputFile: File): Boolean = false
        }
        val repo = LocalLibraryRepository(
            fileManager = fileManager,
            libraryFiles = testLibraryFiles(),
            failureClassifier = AndroidStorageFailureClassifier(),
            documentRepository = documentRepository,
            indexStore = indexStore,
            applicationScope = scope,
            thumbnailGenerator = thumbnailGenerator,
            cacheDir = context.cacheDir,
            defaultFileNameGenerator = DefaultFileNameGeneratorImpl(),
            pdfExporter = mock<PdfExporter>(),
            saveFailureStore = NoOpSaveFailureStore,
            recoverySnapshotStore = NoOpRecoverySnapshotStore,
            viewportAnchorStore = InMemoryViewportAnchorStore(),
            pageFlowAxisStore = InMemoryPageFlowAxisStore(),
            formatDetector = DefaultFormatDetector(),
            importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
        )
        return Triple(repo, itemId, scope)
    }

    /**
     * Step 4-1 — 1000 단락 본문 write 단독(직렬화 + atomic write) 시간 측정.
     * tail(max) 기준 어서션으로 직렬화 예산(<1.5초)을 가드한다.
     */
    @Test
    fun `Step 4-1 - 1000 단락 saveDocument 직렬화 시간 측정`() {
        val (repo, target) = newDocumentRepository()
        val document = build1000ParagraphDocument()

        // 워밍업 1회 (JIT / 클래스 로딩 / 폰트 초기화 제외)
        runBlocking { repo.saveDocument(document, target.absolutePath) }

        val runs = 5
        val durationsMs = (0 until runs).map {
            val start = System.nanoTime()
            runBlocking { repo.saveDocument(document, target.absolutePath) }
            (System.nanoTime() - start) / 1_000_000.0
        }
        val median = durationsMs.sorted()[runs / 2]
        val max = durationsMs.max()

        println("[BENCH][Step4-1] saveDocument 1000 paragraphs: median=${"%.1f".format(median)}ms max=${"%.1f".format(max)}ms budget=${serializationBudgetMs}ms samples=$durationsMs")

        assertTrue(
            "직렬화 max ${max}ms 가 예산 ${serializationBudgetMs}ms 초과",
            max < serializationBudgetMs
        )
    }

    /**
     * Step 4-2 — `onDispose` flush 의 실제 경계 [LocalLibraryRepository.saveDocument] 를
     * `runBlocking(NonCancellable)` 로 호출하여 호출 스레드 점유 시간을 측정.
     * `AutoSaveController.flushNow`(saveOnce 경유) 의 실 flush 호출 패턴(ensureLoaded +
     * mutex 존재 확인 + 본문 write + 썸네일 fire-and-forget launch)을 1:1 재현하며,
     * saveDocument 내부는 Dispatchers.IO 로
     * 직렬화하나 runBlocking 은 호출 스레드를 블로킹하므로 그 점유가 ANR 임계 대비 여유인지 확인한다.
     * tail(max) 기준 어서션으로 ANR 임계(5초)를 가드한다.
     */
    @Test
    fun `Step 4-2 - onDispose runBlocking NonCancellable 점유 시간 측정`() {
        val (repo, itemId, scope) = newLibraryRepository()
        val document = build1000ParagraphDocument()

        try {
            // 워밍업 (실 flush 경계 경유)
            runBlocking(NonCancellable) { repo.saveDocument(itemId, document) }

            val runs = 5
            val occupancyMs = (0 until runs).map {
                val start = System.nanoTime()
                // AutoSaveEffect(→AutoSaveController.flushNow) 의 onDispose flush 형태와 동일한 호출 패턴
                // (AutoSaveController.saveOnce → libraryRepository.saveDocument(itemId, document)).
                runBlocking(NonCancellable) { repo.saveDocument(itemId, document) }
                (System.nanoTime() - start) / 1_000_000.0
            }
            val median = occupancyMs.sorted()[runs / 2]
            val max = occupancyMs.max()

            println("[BENCH][Step4-2] onDispose runBlocking(NonCancellable) main-thread occupancy: median=${"%.1f".format(median)}ms max=${"%.1f".format(max)}ms ANR-threshold=${flushBudgetMs}ms samples=$occupancyMs")

            assertTrue(
                "flush 점유 max ${max}ms 가 ANR 임계 ${flushBudgetMs}ms 초과",
                max < flushBudgetMs
            )
        } finally {
            scope.cancel()
        }
    }
}
