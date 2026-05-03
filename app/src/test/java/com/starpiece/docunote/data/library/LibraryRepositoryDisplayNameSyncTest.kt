package com.starpiece.docunote.data.library

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.data.file.LocalFileManager
import com.starpiece.docunote.data.library.index.LibraryIndexStore
import com.starpiece.docunote.data.library.thumbnail.ThumbnailCache
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentMetadata
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.exception.FileNotFoundException
import com.starpiece.docunote.domain.export.PdfExporter
import com.starpiece.docunote.domain.library.naming.DefaultFileNameGenerator
import com.starpiece.docunote.domain.library.naming.DefaultFileNameGeneratorImpl
import com.starpiece.docunote.domain.library.thumbnail.ThumbnailGenerator
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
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
 * **DOCUNOTE-151 Stage 5 (D7 + D8 옵션 B)** — Library Repository 의 displayName SSoT 동기화 검증.
 *
 * # 검증 범위
 *
 * Stage 4 의 1-arg `serialize` API 를 LocalLibraryRepository.createDocument / rename 이
 * 위임 호출하는 흐름을 봉인합니다 (D7 SSoT). 이는 R3 (LibraryIndex 동기화 누락 → Library
 * 그리드 stale 표시) 위험을 회복합니다 (Planning Worklog §4.5 R3).
 *
 * # 시나리오 매트릭스
 *
 * | ID | 검증 항목 |
 * |----|----------|
 * | S1 | createDocument(displayName = "Untitled") → manifest.displayName = "Untitled" + LibraryIndex.displayName = "Untitled" |
 * | S2 | createDocument(displayName = null) → DefaultFileNameGenerator 위임 + manifest / LibraryIndex 일관 |
 * | S3 | rename(itemId, "새 이름") → LibraryIndex.displayName 갱신 + manifest 재직렬화 |
 * | S4 | createDocument 가 documentRepository.saveDocument 1-arg API 호출 (Stage 4 정합) |
 * | S5 | rename 이 documentRepository.saveDocument 1-arg API 호출 (Stage 4 정합) |
 * | S6 | createDocument 가 metadata.displayName 사전 갱신 후 saveDocument 호출 (D7 SSoT 흐름) |
 *
 * # Mock 전략
 *
 * - [LocalFileManager], [LibraryIndexStore]: 실제 인스턴스 (Robolectric Context, displayName 영속화 검증)
 * - [DnoteDocumentSerializer]: 실제 인스턴스 (manifest displayName 영속화 검증)
 * - [DocumentRepository]: MockK — saveDocument 가 실제 dnoteSerializer 1-arg 호출하도록 wire
 *   (production [com.starpiece.docunote.data.repository.LocalDocumentRepository] 와 동등 동작)
 *
 * # Acceptance Criteria 매핑 (Stage 5)
 *
 * | AC | 시나리오 |
 * |----|---------|
 * | AC #2 (createDocument → manifest.displayName + LibraryIndex 갱신) | S1 |
 * | AC #3 (rename → LibraryIndex.displayName 갱신) | S3 |
 * | AC #4 (notifyDocumentSaved 명시 호출 — createDocument / rename / save 흐름 명시) | S4 / S5 (saveDocument 호출 검증) |
 *
 * @see com.starpiece.docunote.data.library.LocalLibraryRepository
 * @see com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class LibraryRepositoryDisplayNameSyncTest : BaseTest() {

    private lateinit var fileManager: LocalFileManager
    private lateinit var documentRepository: DocumentRepository
    private lateinit var dnoteSerializer: DnoteDocumentSerializer
    private lateinit var indexStore: LibraryIndexStore
    private lateinit var applicationScope: CoroutineScope
    private lateinit var thumbnailGenerator: ThumbnailGenerator
    private lateinit var thumbnailCache: ThumbnailCache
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

        fileManager = LocalFileManager(context)
        dnoteSerializer = DnoteDocumentSerializer()
        documentRepository = mockk(relaxed = true)

        coEvery { documentRepository.createDocument() } returns Document.createEmpty()
        coEvery { documentRepository.loadDocument(any()) } returns Document.createEmpty()
        // production LocalDocumentRepository.saveDocument 와 동등 동작 — 1-arg serialize 호출.
        coEvery { documentRepository.saveDocument(any(), any()) } answers {
            val doc = firstArg<Document>()
            val path = secondArg<String>()
            File(path).outputStream().use { os ->
                dnoteSerializer.serialize(doc, os)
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

        val baseDir = File(fileManager.getDefaultDirectory())
        baseDir.mkdirs()

        indexStore = LibraryIndexStore(
            context = context,
            fileManager = fileManager,
            json = indexJson,
            manifestJson = manifestJson,
            baseDirProvider = { baseDir }
        )
        applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        generatedThumbnailFiles.clear()
        thumbnailGenerator = object : ThumbnailGenerator {
            override suspend fun generate(document: Document, outputFile: File): Boolean {
                generatedThumbnailFiles.add(outputFile)
                outputFile.parentFile?.mkdirs()
                outputFile.writeBytes(byteArrayOf(0x52, 0x49, 0x46, 0x46))
                return true
            }
        }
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
        } catch (e: Exception) {
            // 정리 실패 무시
        }
    }

    private fun indexFilePath(): File {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        return File(File(context.filesDir, "library"), "library_index.json")
    }

    // ────────────────────────────────────────────────────────────────
    // S1: createDocument(displayName = "Untitled") — manifest + LibraryIndex 동기화
    // ────────────────────────────────────────────────────────────────

    /**
     * **S1** — `createDocument(displayName = "Untitled")` 호출 시 :
     *
     * - `manifest.displayName == "Untitled"` (.dnote scan 자가 복구로 검증)
     * - `LibraryIndex.displayName == "Untitled"` (인덱스 파일 텍스트 검증)
     * - `LibraryItem.displayName == "Untitled"` (Repository observeAll Flow 검증)
     *
     * Stage 5 AC #2 핵심 검증.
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

        // assert: manifest.displayName SSoT (.dnote scan 자가 복구 — 인덱스 삭제 후 재생성)
        indexFilePath().delete()
        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val newRepo = LocalLibraryRepository(
            fileManager = fileManager,
            documentRepository = documentRepository,
            dnoteSerializer = dnoteSerializer,
            indexStore = indexStore,
            applicationScope = newScope,
            thumbnailGenerator = thumbnailGenerator,
            thumbnailCache = thumbnailCache,
            cacheDir = ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir,
            defaultFileNameGenerator = defaultFileNameGenerator,
            pdfExporter = pdfExporter,
        )
        val restored = newRepo.get(item.id)
        assertThat(restored).isNotNull()
        assertThat(restored!!.displayName).isEqualTo("Untitled")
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

        // assert: manifest.displayName SSoT 일관 — .dnote scan 자가 복구
        indexFilePath().delete()
        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val newRepo = LocalLibraryRepository(
            fileManager = fileManager,
            documentRepository = documentRepository,
            dnoteSerializer = dnoteSerializer,
            indexStore = indexStore,
            applicationScope = newScope,
            thumbnailGenerator = thumbnailGenerator,
            thumbnailCache = thumbnailCache,
            cacheDir = ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir,
            defaultFileNameGenerator = defaultFileNameGenerator,
            pdfExporter = pdfExporter,
        )
        val restored = newRepo.get(item.id)
        assertThat(restored).isNotNull()
        assertThat(restored!!.displayName).isEqualTo(item.displayName)
    }

    // ────────────────────────────────────────────────────────────────
    // S3: rename(itemId, newName) — LibraryIndex 갱신 + manifest 재직렬화
    // ────────────────────────────────────────────────────────────────

    /**
     * **S3** — `rename(itemId, "새 이름")` 호출 시 :
     *
     * - LibraryIndex.displayName 갱신 (인덱스 파일 텍스트 검증)
     * - .dnote manifest.displayName 재직렬화 (.dnote scan 자가 복구로 검증)
     *
     * Stage 5 AC #3 핵심 검증.
     */
    @Test
    fun `S3 rename updates library index and dnote manifest`() = runTest {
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

        // assert: manifest.displayName 재직렬화 — .dnote scan 자가 복구
        indexFilePath().delete()
        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val newRepo = LocalLibraryRepository(
            fileManager = fileManager,
            documentRepository = documentRepository,
            dnoteSerializer = dnoteSerializer,
            indexStore = indexStore,
            applicationScope = newScope,
            thumbnailGenerator = thumbnailGenerator,
            thumbnailCache = thumbnailCache,
            cacheDir = ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir,
            defaultFileNameGenerator = defaultFileNameGenerator,
            pdfExporter = pdfExporter,
        )
        val restored = newRepo.get(item.id)
        assertThat(restored).isNotNull()
        assertThat(restored!!.displayName).isEqualTo("새 이름")
    }

    // ────────────────────────────────────────────────────────────────
    // S4: createDocument → documentRepository.saveDocument 1-arg API 호출 봉인
    // ────────────────────────────────────────────────────────────────

    /**
     * **S4** — `createDocument` 가 [DocumentRepository.saveDocument] 1-arg API 를 호출하는지
     * 검증 (Stage 4 의 1-arg API 정합 봉인). 2-arg `serialize(doc, os, displayName)` 패턴이
     * 더 이상 호출되지 않음을 간접 검증합니다.
     */
    @Test
    fun `S4 createDocument invokes saveDocument with metadata-injected document`() = runTest {
        // arrange — saveDocument 의 인자 capture
        val docSlot = slot<Document>()
        val pathSlot = slot<String>()
        coEvery { documentRepository.saveDocument(capture(docSlot), capture(pathSlot)) } answers {
            val doc = docSlot.captured
            val path = pathSlot.captured
            File(path).outputStream().use { os ->
                dnoteSerializer.serialize(doc, os)
            }
        }

        // act
        val item = repository.createDocument(displayName = "saveDocument 검증")

        // assert: saveDocument 호출됨 (1-arg API)
        coVerify(exactly = 1) { documentRepository.saveDocument(any(), eq(item.sourceUri)) }

        // assert: D7 SSoT 흐름 — saveDocument 에 전달된 Document 가 metadata.displayName 사전 갱신 상태
        assertThat(docSlot.captured.metadata).isNotNull()
        assertThat(docSlot.captured.metadata!!.displayName).isEqualTo("saveDocument 검증")
        assertThat(docSlot.captured.metadata!!.createdAt).isNotNull()
        assertThat(docSlot.captured.metadata!!.modifiedAt).isNotNull()
    }

    // ────────────────────────────────────────────────────────────────
    // S5: rename → documentRepository.saveDocument 1-arg API 호출 봉인
    // ────────────────────────────────────────────────────────────────

    /**
     * **S5** — `rename` 이 [DocumentRepository.saveDocument] 1-arg API 를 호출하는지 검증
     * (Stage 4 의 1-arg API 정합 봉인).
     *
     * createDocument 도 saveDocument 를 호출하므로 본 테스트는 createDocument 후 추가 1회 호출 검증.
     */
    @Test
    fun `S5 rename invokes saveDocument with displayName-updated metadata`() = runTest {
        // arrange — createDocument 1회 발생
        val item = repository.createDocument(displayName = "원본")

        // arrange — rename 호출의 saveDocument 인자만 capture
        val renamedDocSlot = slot<Document>()
        coEvery { documentRepository.saveDocument(capture(renamedDocSlot), any()) } answers {
            val doc = renamedDocSlot.captured
            val path = secondArg<String>()
            File(path).outputStream().use { os ->
                dnoteSerializer.serialize(doc, os)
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
        coEvery { documentRepository.saveDocument(capture(docSlot), any()) } answers {
            val doc = docSlot.captured
            val path = secondArg<String>()
            File(path).outputStream().use { os ->
                dnoteSerializer.serialize(doc, os)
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
}
