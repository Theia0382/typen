package com.starpiece.typen.data.library

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.domain.testing.openDocumentForTest
import com.starpiece.typen.files.adapter.local.LocalFileManager
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.TypenDocumentSerializer
import com.starpiece.typen.document.storage.adapter.typen.testing.serialize
import com.starpiece.typen.document.storage.adapter.typen.testing.testTypenSerializer
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.data.library.index.LibraryIndexStore
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentRepository
import com.starpiece.typen.domain.export.PdfExporter
import com.starpiece.typen.domain.library.fixtures.InMemoryPageFlowAxisStore
import com.starpiece.typen.domain.library.naming.DefaultFileNameGenerator
import com.starpiece.typen.domain.library.naming.DefaultFileNameGeneratorImpl
import com.starpiece.typen.domain.library.repository.NoOpRecoverySnapshotStore
import com.starpiece.typen.domain.library.repository.NoOpSaveFailureStore
import com.starpiece.typen.domain.library.thumbnail.ThumbnailGenerator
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
 * [LocalLibraryRepository] 의 뷰포트 앵커 사이드카 정리 훅 단위 테스트 — 항목별 삭제·
 * Missing reconcile 소거, 로드 경로 orphan sweep 경계, rename·자가 복구 스캔 무간섭.
 *
 * # 시나리오
 *
 * - 삭제: 라이브러리 디렉토리에 raw `{id}.typen.viewport` 를 만든 뒤 `delete(id)` → 파일 부재
 * - Missing reconcile: `{id}.typen` 을 디스크에서 지우고 새 저장소로 로드 → 사이드카 부재
 * - orphan sweep: 생존 항목 1 + `{ghost}.typen.viewport` → 로드 → ghost 부재, 생존 항목 사이드카 존치
 * - sweep 건너뜀(대조): 생존 항목 0 + ghost → 로드 → ghost 존치
 * - 스캔 무흡수(대조): `{id}.typen.viewport` 가 있는 디렉토리를 스캔 재구성해도 문서 항목으로 흡수되지 않음
 * - rename 무간섭(대조): raw `{id}.typen.viewport` 작성 → `rename(id, ...)` → 파일 존치·바이트 불변
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class LocalLibraryRepositoryViewportAnchorHookTest : BaseTest() {

    private lateinit var fileManager: LocalFileManager
    private lateinit var documentRepository: DocumentRepository
    private lateinit var typenSerializer: TypenDocumentSerializer
    private lateinit var indexStore: LibraryIndexStore
    private lateinit var applicationScope: CoroutineScope
    private lateinit var thumbnailGenerator: ThumbnailGenerator
    private lateinit var defaultFileNameGenerator: DefaultFileNameGenerator
    private lateinit var pdfExporter: PdfExporter
    private lateinit var viewportAnchorStore: SidecarViewportAnchorStore
    private lateinit var baseDir: File
    private lateinit var repository: LocalLibraryRepository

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
        documentRepository = mockk(relaxed = true)

        coEvery { documentRepository.createDocument() } returns Document.createEmpty()
        coEvery { documentRepository.openForOperation(any()) } returns OpenedDocument(Document.createEmpty(), MemoryBodyStore())
        coEvery { documentRepository.saveDocument(any(), any(), any()) } answers {
            val doc = firstArg<Document>()
            val path = thirdArg<String>()
            File(path).outputStream().use { os -> typenSerializer.serialize(doc, secondArg(), os) }
        }
        coEvery { documentRepository.deleteDocument(any()) } answers {
            val path = firstArg<String>()
            val file = File(path)
            if (file.exists()) file.delete()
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
        val sidecarJson = Json {
            prettyPrint = false
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        baseDir = File(testLibraryFiles().getDefaultDirectory())
        baseDir.mkdirs()

        indexStore = LibraryIndexStore(
            fileManager = fileManager,
            json = indexJson,
            manifestJson = manifestJson,
            baseDirProvider = { baseDir },
        )
        applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        viewportAnchorStore = SidecarViewportAnchorStore(
            fileManager = fileManager,
            json = sidecarJson,
            baseDirProvider = { baseDir },
        )

        thumbnailGenerator = object : ThumbnailGenerator {
            override suspend fun generate(document: Document, bodies: BodyLookup, outputFile: File): Boolean {
                outputFile.parentFile?.mkdirs()
                outputFile.writeBytes(byteArrayOf(0x52, 0x49, 0x46, 0x46))
                return true
            }
        }
        defaultFileNameGenerator = DefaultFileNameGeneratorImpl()
        pdfExporter = mockk(relaxed = true)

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
            viewportAnchorStore = viewportAnchorStore,
            pageFlowAxisStore = InMemoryPageFlowAxisStore(),
            formatDetector = DefaultFormatDetector(),
            importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
        )
    }

    @After
    fun cleanup() {
        try {
            if (::applicationScope.isInitialized) applicationScope.cancel()
            val context = ApplicationProvider.getApplicationContext<android.content.Context>()
            File(context.filesDir, "library").deleteRecursively()
        } catch (e: Exception) {
            // 정리 실패는 무시
        }
    }

    private fun anchorFile(itemId: String): File = File(baseDir, "$itemId.typen.viewport")

    /**
     * [SidecarViewportAnchorStore] 의 wire 계약과 같은 모양의 raw JSON 을 직접 디스크에
     * 써서 사이드카를 만든다 — [SidecarViewportAnchorStore.write] 를 경유하지 않는다. 이
     * 가드가 겨냥하는 것은 [LocalLibraryRepository] 의 정리 훅(삭제·Missing reconcile·
     * orphan sweep)이지 저장소 자신의 쓰기 경로가 아니므로, 저장소 구현 상태(seam·실
     * 구현 어느 쪽이든)와 무관하게 파일 존재로만 판정한다.
     */
    private fun writeRawAnchorFile(itemId: String, pageId: String = "page-0", pageIndex: Int = 0, x: Long = 1L, y: Long = 2L) {
        anchorFile(itemId).apply {
            parentFile?.mkdirs()
            writeText(
                """{"pageId":"$pageId","pageIndex":$pageIndex,"x":$x,"y":$y}""",
                Charsets.UTF_8,
            )
        }
    }

    @Test
    fun `delete removes the raw viewport anchor sidecar file`() = runTest {
        val item = repository.createDocument(displayName = "삭제 대상")
        repository.awaitThumbnailIdle()
        writeRawAnchorFile(item.id)
        assertThat(anchorFile(item.id).exists()).isTrue()

        val result = repository.delete(item.id)

        assertThat(result).isTrue()
        assertThat(anchorFile(item.id).exists()).isFalse()
    }

    @Test
    fun `Missing reconcile removes viewport anchor sidecar for a file deleted from disk`() = runTest {
        val item = repository.createDocument(displayName = "Missing 대상")
        repository.awaitThumbnailIdle()
        writeRawAnchorFile(item.id)
        File(item.sourceUri).delete()
        assertThat(File(item.sourceUri).exists()).isFalse()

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
            viewportAnchorStore = viewportAnchorStore,
            pageFlowAxisStore = InMemoryPageFlowAxisStore(),
            formatDetector = DefaultFormatDetector(),
            importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
        )
        // get() 이 ensureLoaded 를 join 하므로 reconcile(Missing 제거 포함) 완료가 보장된다.
        assertThat(newRepo.get(item.id)).isNull()

        assertThat(anchorFile(item.id).exists()).isFalse()
        newScope.cancel()
    }

    @Test
    fun `load purges orphan anchor sidecar while preserving a live item anchor`() = runTest {
        val liveItem = repository.createDocument(displayName = "생존 항목")
        repository.awaitThumbnailIdle()
        writeRawAnchorFile(liveItem.id, pageId = "page-1", pageIndex = 1, x = 10L, y = 20L)
        val liveBytesBefore = anchorFile(liveItem.id).readBytes()

        val ghostId = "550e8400-e29b-41d4-a716-446655440fff"
        writeRawAnchorFile(ghostId)
        assertThat(anchorFile(ghostId).exists()).isTrue()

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
            viewportAnchorStore = viewportAnchorStore,
            pageFlowAxisStore = InMemoryPageFlowAxisStore(),
            formatDetector = DefaultFormatDetector(),
            importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
        )
        newRepo.get(liveItem.id)

        assertThat(anchorFile(ghostId).exists()).isFalse()
        assertThat(anchorFile(liveItem.id).exists()).isTrue()
        assertThat(anchorFile(liveItem.id).readBytes()).isEqualTo(liveBytesBefore)
        newScope.cancel()
    }

    @Test
    fun `load skips the orphan sweep when the reconciled index is empty`() = runTest {
        val ghostId = "550e8400-e29b-41d4-a716-446655440abc"
        writeRawAnchorFile(ghostId)
        assertThat(anchorFile(ghostId).exists()).isTrue()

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
            viewportAnchorStore = viewportAnchorStore,
            pageFlowAxisStore = InMemoryPageFlowAxisStore(),
            formatDetector = DefaultFormatDetector(),
            importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
        )
        // 인덱스에 항목이 하나도 없는 라이브러리 — reconciled.items 가 구조적으로 0개다.
        newRepo.get("아무-id")

        assertThat(anchorFile(ghostId).exists()).isTrue()
        newScope.cancel()
    }

    @Test
    fun `self-recovery scan does not absorb the viewport anchor sidecar as a document item`() = runTest {
        val item = repository.createDocument(displayName = "스캔 대상")
        repository.awaitThumbnailIdle()
        writeRawAnchorFile(item.id)
        assertThat(anchorFile(item.id).exists()).isTrue()

        // 인덱스 파일을 손상시켜 rebuildFromScan 자가 복구 경로를 태운다.
        val indexFile = File(baseDir, "library_index.json")
        indexFile.writeText("이건 유효한 인덱스가 아니다", Charsets.UTF_8)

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
            viewportAnchorStore = viewportAnchorStore,
            pageFlowAxisStore = InMemoryPageFlowAxisStore(),
            formatDetector = DefaultFormatDetector(),
            importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
        )

        val restored = newRepo.get(item.id)

        assertThat(restored).isNotNull()
        // 재구성된 인덱스는 .typen 문서 항목만 담는다 — 사이드카는 흡수되지 않는다(항목 수 = 1).
        assertThat(newRepo.observeAll().first()).hasSize(1)
        newScope.cancel()
    }

    @Test
    fun `rename does not touch the raw viewport anchor sidecar file`() = runTest {
        val item = repository.createDocument(displayName = "원래 이름")
        repository.awaitThumbnailIdle()
        writeRawAnchorFile(item.id, x = 3L, y = 4L)
        val bytesBefore = anchorFile(item.id).readBytes()

        val renamed = repository.rename(item.id, "새 이름")

        assertThat(renamed).isTrue()
        assertThat(anchorFile(item.id).exists()).isTrue()
        assertThat(anchorFile(item.id).readBytes()).isEqualTo(bytesBefore)
    }
}
