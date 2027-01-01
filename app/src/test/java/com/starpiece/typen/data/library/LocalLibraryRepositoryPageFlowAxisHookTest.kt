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
import com.starpiece.typen.domain.library.fixtures.InMemoryViewportAnchorStore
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
 * [LocalLibraryRepository] 의 문서별 페이지 배열 축 사이드카 정리 훅 — 항목별 삭제 · Missing reconcile 소거, 로드
 * 경로 orphan sweep 경계, rename · 자가 복구 스캔 무간섭. 뷰포트 앵커 훅 테스트와 같은 하네스 · 시나리오이며 대상
 * 저장소만 실 [SidecarPageFlowAxisStore] 다(앵커 저장소는 메모리 대역).
 *
 * # 시나리오
 *
 * - 삭제: raw `{id}.typen.pageflow` 를 만든 뒤 `delete(id)` → 파일 부재
 * - Missing reconcile: `{id}.typen` 을 디스크에서 지우고 새 저장소로 로드 → 사이드카 부재
 * - orphan sweep: 생존 항목 1 + `{ghost}.typen.pageflow` → 로드 → ghost 부재, 생존 항목 사이드카 존치
 * - sweep 건너뜀(대조): 생존 항목 0 + ghost → 로드 → ghost 존치
 * - 스캔 무흡수(대조): `{id}.typen.pageflow` 가 있는 디렉토리를 스캔 재구성해도 문서 항목으로 흡수되지 않음
 * - rename 무간섭(대조): raw `{id}.typen.pageflow` 작성 → `rename(id, ...)` → 파일 존치 · 바이트 불변
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class LocalLibraryRepositoryPageFlowAxisHookTest : BaseTest() {

    private lateinit var fileManager: LocalFileManager
    private lateinit var documentRepository: DocumentRepository
    private lateinit var typenSerializer: TypenDocumentSerializer
    private lateinit var indexStore: LibraryIndexStore
    private lateinit var applicationScope: CoroutineScope
    private lateinit var thumbnailGenerator: ThumbnailGenerator
    private lateinit var defaultFileNameGenerator: DefaultFileNameGenerator
    private lateinit var pdfExporter: PdfExporter
    private lateinit var pageFlowAxisStore: SidecarPageFlowAxisStore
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
        pageFlowAxisStore = SidecarPageFlowAxisStore(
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
            viewportAnchorStore = InMemoryViewportAnchorStore(),
            pageFlowAxisStore = pageFlowAxisStore,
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

    private fun axisFile(itemId: String): File = File(baseDir, "$itemId.typen.pageflow")

    /**
     * [SidecarPageFlowAxisStore] 의 wire 계약과 같은 모양의 raw JSON 을 직접 디스크에 써서 사이드카를 만든다 — 저장소의
     * 쓰기 경로를 경유하지 않는다. 이 가드가 겨냥하는 것은 [LocalLibraryRepository] 의 정리 훅이므로 파일 존재로만
     * 판정한다.
     */
    private fun writeRawAxisFile(itemId: String, axis: String = "horizontal") {
        axisFile(itemId).apply {
            parentFile?.mkdirs()
            writeText("""{"axis":"$axis"}""", Charsets.UTF_8)
        }
    }

    @Test
    fun `delete removes the raw page flow axis sidecar file`() = runTest {
        val item = repository.createDocument(displayName = "삭제 대상")
        repository.awaitThumbnailIdle()
        writeRawAxisFile(item.id)
        assertThat(axisFile(item.id).exists()).isTrue()

        val result = repository.delete(item.id)

        assertThat(result).isTrue()
        assertThat(axisFile(item.id).exists()).isFalse()
    }

    @Test
    fun `Missing reconcile removes page flow axis sidecar for a file deleted from disk`() = runTest {
        val item = repository.createDocument(displayName = "Missing 대상")
        repository.awaitThumbnailIdle()
        writeRawAxisFile(item.id)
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
            viewportAnchorStore = InMemoryViewportAnchorStore(),
            pageFlowAxisStore = pageFlowAxisStore,
            formatDetector = DefaultFormatDetector(),
            importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
        )
        // get() 이 ensureLoaded 를 join 하므로 reconcile(Missing 제거 포함) 완료가 보장된다.
        assertThat(newRepo.get(item.id)).isNull()

        assertThat(axisFile(item.id).exists()).isFalse()
        newScope.cancel()
    }

    @Test
    fun `load purges orphan page flow sidecar while preserving a live item sidecar`() = runTest {
        val liveItem = repository.createDocument(displayName = "생존 항목")
        repository.awaitThumbnailIdle()
        writeRawAxisFile(liveItem.id)
        val liveBytesBefore = axisFile(liveItem.id).readBytes()

        val ghostId = "550e8400-e29b-41d4-a716-446655440fff"
        writeRawAxisFile(ghostId)
        assertThat(axisFile(ghostId).exists()).isTrue()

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
            pageFlowAxisStore = pageFlowAxisStore,
            formatDetector = DefaultFormatDetector(),
            importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
        )
        newRepo.get(liveItem.id)

        assertThat(axisFile(ghostId).exists()).isFalse()
        assertThat(axisFile(liveItem.id).exists()).isTrue()
        assertThat(axisFile(liveItem.id).readBytes()).isEqualTo(liveBytesBefore)
        newScope.cancel()
    }

    @Test
    fun `load skips the orphan sweep when the reconciled index is empty`() = runTest {
        val ghostId = "550e8400-e29b-41d4-a716-446655440abc"
        writeRawAxisFile(ghostId)
        assertThat(axisFile(ghostId).exists()).isTrue()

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
            pageFlowAxisStore = pageFlowAxisStore,
            formatDetector = DefaultFormatDetector(),
            importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
        )
        // 인덱스에 항목이 하나도 없는 라이브러리 — reconciled.items 가 구조적으로 0개다.
        newRepo.get("아무-id")

        assertThat(axisFile(ghostId).exists()).isTrue()
        newScope.cancel()
    }

    @Test
    fun `self-recovery scan does not absorb the page flow axis sidecar as a document item`() = runTest {
        val item = repository.createDocument(displayName = "스캔 대상")
        repository.awaitThumbnailIdle()
        writeRawAxisFile(item.id)
        assertThat(axisFile(item.id).exists()).isTrue()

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
            viewportAnchorStore = InMemoryViewportAnchorStore(),
            pageFlowAxisStore = pageFlowAxisStore,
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
    fun `rename does not touch the raw page flow axis sidecar file`() = runTest {
        val item = repository.createDocument(displayName = "원래 이름")
        repository.awaitThumbnailIdle()
        writeRawAxisFile(item.id)
        val bytesBefore = axisFile(item.id).readBytes()

        val renamed = repository.rename(item.id, "새 이름")

        assertThat(renamed).isTrue()
        assertThat(axisFile(item.id).exists()).isTrue()
        assertThat(axisFile(item.id).readBytes()).isEqualTo(bytesBefore)
    }
}
