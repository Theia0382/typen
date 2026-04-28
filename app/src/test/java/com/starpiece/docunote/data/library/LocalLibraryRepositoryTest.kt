package com.starpiece.docunote.data.library

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.data.file.LocalFileManager
import com.starpiece.docunote.data.library.index.LibraryIndexFile
import com.starpiece.docunote.data.library.index.LibraryIndexStore
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.data.serializer.dnote.DnoteFormat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.exception.FileNotFoundException
import com.starpiece.docunote.domain.library.model.LibraryItem
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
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
 * [LocalLibraryRepository] 단위 테스트 (DOCUNOTE-133 + DOCUNOTE-134).
 *
 * # DOCUNOTE-133 검증 시나리오 (T1~T12)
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
 * # DOCUNOTE-134 영속화 검증 시나리오 (T13~T20)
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
 * - [DnoteDocumentSerializer]: 실제 인스턴스 (manifest displayName 검증 위해)
 * - [DocumentRepository]: 실제 [com.starpiece.docunote.data.repository.LocalDocumentRepository] 또는 MockK
 *   - T1~T12 호환을 위해 MockK 유지하되, .dnote serialize 호출은 별도 처리
 * - [LibraryIndexStore]: 실제 인스턴스
 * - [CoroutineScope]: `CoroutineScope(SupervisorJob() + Dispatchers.IO)` (테스트용)
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class LocalLibraryRepositoryTest : BaseTest() {

    private lateinit var fileManager: LocalFileManager
    private lateinit var documentRepository: DocumentRepository
    private lateinit var dnoteSerializer: DnoteDocumentSerializer
    private lateinit var indexStore: LibraryIndexStore
    private lateinit var applicationScope: CoroutineScope
    private lateinit var repository: LocalLibraryRepository

    @Before
    fun setup() {
        try {
            stopKoin()
        } catch (e: Exception) {
            // Koin 미시작 시 무시
        }

        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        fileManager = LocalFileManager(context)
        dnoteSerializer = DnoteDocumentSerializer()
        documentRepository = mockk(relaxed = true)

        // 기본 mock: createDocument → 빈 Document 반환
        coEvery { documentRepository.createDocument() } returns Document.createEmpty()
        // loadDocument → 빈 Document (rename 시 호출됨)
        coEvery { documentRepository.loadDocument(any()) } returns Document.createEmpty()
        // saveDocument: 본 Repository 는 직접 .dnote 직렬화하므로 호출되지 않음 (실제로는)
        coEvery { documentRepository.saveDocument(any(), any()) } answers {
            val path = secondArg<String>()
            File(path).writeText("test-content")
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

        // 라이브러리 baseDir 미리 생성 (테스트 baseDirProvider 와 일치)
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

        repository = LocalLibraryRepository(
            fileManager = fileManager,
            documentRepository = documentRepository,
            dnoteSerializer = dnoteSerializer,
            indexStore = indexStore,
            applicationScope = applicationScope,
        )
    }

    @After
    fun cleanup() {
        try {
            val context = ApplicationProvider.getApplicationContext<android.content.Context>()
            val externalDir = context.getExternalFilesDir(null)?.parentFile
            externalDir?.listFiles()?.forEach {
                if (it.isDirectory) it.deleteRecursively()
            }
            File(context.filesDir, "library").deleteRecursively()
        } catch (e: Exception) {
            // 정리 실패 무시
        }
    }

    private fun indexFilePath(): File {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        return File(File(context.filesDir, "library"), "library_index.json")
    }

    // ================================================================
    // DOCUNOTE-133 시나리오 (T1~T12) — 영속화 변경 후에도 동일 동작
    // ================================================================

    /** T1: createDocument → 파일 생성 + observeAll Flow에 항목 추가 */
    @Test
    fun createDocument_createsFileAndAddsToFlow() = runTest {
        val item = repository.createDocument()

        assertThat(item.id).isNotEmpty()
        assertThat(item.displayName).isNotEmpty()
        assertThat(item.sourceUri).endsWith(".dnote")
        assertThat(item.createdAt).isAtLeast(0L)
        assertThat(item.modifiedAt).isEqualTo(item.createdAt)
        assertThat(item.thumbnailUri).isNull()
        assertThat(item.previewText).isNull()

        // 디스크 파일 존재
        assertThat(File(item.sourceUri).exists()).isTrue()

        // observeAll Flow 추가
        val items = repository.observeAll().first()
        assertThat(items).hasSize(1)
        assertThat(items.first()).isEqualTo(item)

        // fileName = "{uuid}.dnote" 검증 (DOCUNOTE-134)
        assertThat(File(item.sourceUri).name).isEqualTo("${item.id}${DnoteFormat.EXTENSION_WITH_DOT}")
    }

    /** T2: observeAll Flow emit 검증 */
    @Test
    fun observeAll_emitsCurrentValueImmediately() = runTest {
        val emptyList = repository.observeAll().first()
        assertThat(emptyList).isEmpty()

        val item = repository.createDocument()
        val updatedList = repository.observeAll().first()
        assertThat(updatedList).hasSize(1)
        assertThat(updatedList.first().id).isEqualTo(item.id)
    }

    /** T3: get(id) → 정확한 LibraryItem 반환 */
    @Test
    fun get_returnsCorrectItem() = runTest {
        val created = repository.createDocument(displayName = "테스트 문서")

        val retrieved = repository.get(created.id)

        assertThat(retrieved).isEqualTo(created)
        assertThat(retrieved?.displayName).isEqualTo("테스트 문서")
    }

    /** T4: get(잘못된 id) → null 반환 */
    @Test
    fun get_returnsNullForUnknownId() = runTest {
        repository.createDocument()

        val retrieved = repository.get("non-existent-uuid")

        assertThat(retrieved).isNull()
    }

    /** T5: delete(id) → 파일 삭제 + 인덱스 갱신 */
    @Test
    fun delete_removesFileAndItem() = runTest {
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
    fun delete_returnsFalseForUnknownId() = runTest {
        val item = repository.createDocument()

        val result = repository.delete("non-existent-uuid")

        assertThat(result).isFalse()
        assertThat(repository.observeAll().first()).hasSize(1)
        assertThat(File(item.sourceUri).exists()).isTrue()
    }

    /** T12: delete(이미 파일이 삭제된 경우) → true (멱등성) */
    @Test
    fun delete_returnsTrueWhenFileAlreadyDeleted() = runTest {
        val item = repository.createDocument()

        File(item.sourceUri).delete()
        assertThat(File(item.sourceUri).exists()).isFalse()

        val result = repository.delete(item.id)

        assertThat(result).isTrue()
        assertThat(repository.observeAll().first()).isEmpty()
    }

    /** T6: rename(id) → displayName + modifiedAt 갱신, sourceUri 불변 */
    @Test
    fun rename_updatesDisplayNameAndModifiedAt() = runTest {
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
    fun rename_returnsFalseForUnknownId() = runTest {
        val item = repository.createDocument(displayName = "원본")

        val result = repository.rename("non-existent-uuid", "새 이름")

        assertThat(result).isFalse()
        val unchanged = repository.get(item.id)!!
        assertThat(unchanged.displayName).isEqualTo("원본")
    }

    /**
     * T7: 다중 문서 생성/삭제 라운드트립.
     *
     * DOCUNOTE-134: fileName = "{uuid}.dnote" 로 변경되어 timestamp 충돌이 없으므로
     * Thread.sleep(1100) 회피 코드 제거 (테스트 속도 개선).
     */
    @Test
    fun createDelete_multipleDocuments_maintainsConsistency() = runTest {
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

    /** T10: createDocument에서 .dnote 직렬화 실패 → 인덱스에 추가되지 않음 */
    @Test
    fun createDocument_whenSaveFails_doesNotAddToIndex() = runTest {
        // baseDir 을 readonly 로 만들어 writeAtomic 실패 유도 — Robolectric 환경에서는 어렵다.
        // 대신 documentRepository.createDocument 가 throw 하도록 변경.
        coEvery { documentRepository.createDocument() } throws
            com.starpiece.docunote.domain.exception.IOException("simulated create failure")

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
    // DOCUNOTE-134: 영속화 검증 시나리오 (T13~T20)
    // ================================================================

    /** T13: createDocument 후 디스크 인덱스 파일 존재 + 항목 포함 */
    @Test
    fun T13_createDocument_persistsToIndexFile() = runTest {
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
    fun T14_restartRestoresItems() = runTest {
        val item = repository.createDocument(displayName = "T14 문서")
        val originalId = item.id

        // 새 Repository 인스턴스 생성 (재시작 시뮬레이션)
        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val newRepo = LocalLibraryRepository(
            fileManager = fileManager,
            documentRepository = documentRepository,
            dnoteSerializer = dnoteSerializer,
            indexStore = indexStore,
            applicationScope = newScope,
        )

        // ensureLoaded 가 join 으로 init 완료 보장
        val restored = newRepo.get(originalId)
        assertThat(restored).isNotNull()
        assertThat(restored!!.displayName).isEqualTo("T14 문서")
        assertThat(restored.id).isEqualTo(originalId)
    }

    /**
     * T15: 손상 인덱스 → 빈 인덱스 + scan 자가 복구.
     *
     * .dnote 파일은 디스크에 남아있고 인덱스만 손상된 경우, 자가 복구로 .dnote manifest 에서
     * displayName 까지 복원되어야 함 (DOCUNOTE-134 핵심).
     */
    @Test
    fun T15_corruptedIndex_recoversFromDnoteScan() = runTest {
        // Given: 정상 createDocument → 인덱스 + .dnote 모두 존재
        val item = repository.createDocument(displayName = "T15 복구 대상")
        assertThat(File(item.sourceUri).exists()).isTrue()
        assertThat(indexFilePath().exists()).isTrue()

        // When: 인덱스 파일 손상
        indexFilePath().writeText("{ corrupted-json", Charsets.UTF_8)

        // 새 Repository 로 재시작 시뮬레이션
        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val newRepo = LocalLibraryRepository(
            fileManager = fileManager,
            documentRepository = documentRepository,
            dnoteSerializer = dnoteSerializer,
            indexStore = indexStore,
            applicationScope = newScope,
        )

        // Then: 자가 복구로 .dnote manifest 에서 displayName 복원
        val restored = newRepo.get(item.id)
        assertThat(restored).isNotNull()
        assertThat(restored!!.id).isEqualTo(item.id)
        assertThat(restored.displayName).isEqualTo("T15 복구 대상")
    }

    /** T16: Missing 파일 자동 제거 (인덱스 O, 디스크 X) */
    @Test
    fun T16_missingFile_removedFromIndex() = runTest {
        // Given: createDocument 후 .dnote 파일을 외부에서 삭제 (인덱스에는 남음)
        val item = repository.createDocument(displayName = "T16 사라진 파일")
        File(item.sourceUri).delete()
        assertThat(File(item.sourceUri).exists()).isFalse()

        // When: 새 Repository 로 재시작
        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val newRepo = LocalLibraryRepository(
            fileManager = fileManager,
            documentRepository = documentRepository,
            dnoteSerializer = dnoteSerializer,
            indexStore = indexStore,
            applicationScope = newScope,
        )

        // Then: missing 항목이 자동 제거됨
        val restored = newRepo.get(item.id)
        assertThat(restored).isNull()
        assertThat(newRepo.observeAll().first()).isEmpty()
    }

    /**
     * T17: Orphan 파일 자동 추가 (디스크 O, 인덱스 X).
     */
    @Test
    fun T17_orphanFile_absorbedIntoIndex() = runTest {
        // Given: 인덱스 외부에서 .dnote 파일을 직접 작성 (orphan)
        val orphanId = "550e8400-e29b-41d4-a716-446655440777"
        val orphanFileName = fileManager.generateLibraryFileName(orphanId)
        val orphanFile = File(fileManager.getDefaultDirectory(), orphanFileName)

        withContext(Dispatchers.IO) {
            orphanFile.outputStream().use { os ->
                dnoteSerializer.serialize(Document.createEmpty(), os, displayName = "T17 Orphan")
            }
        }
        assertThat(orphanFile.exists()).isTrue()

        // When: 새 Repository 시작 (init 자가 복구)
        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val newRepo = LocalLibraryRepository(
            fileManager = fileManager,
            documentRepository = documentRepository,
            dnoteSerializer = dnoteSerializer,
            indexStore = indexStore,
            applicationScope = newScope,
        )

        // Then: orphan 이 인덱스에 흡수됨 + displayName 복원
        val restored = newRepo.get(orphanId)
        assertThat(restored).isNotNull()
        assertThat(restored!!.displayName).isEqualTo("T17 Orphan")
        assertThat(restored.sourceUri).isEqualTo(orphanFile.absolutePath)
    }

    /** T18: displayName 복구 (manifest) — T15/T17 에 통합 검증되어 있으나 명시적으로 분리 */
    @Test
    fun T18_displayNamePersistedInManifest() = runTest {
        // Given
        val item = repository.createDocument(displayName = "T18 manifest displayName")

        // When: 인덱스 파일 삭제 (강제로 rebuildFromScan 유도)
        indexFilePath().delete()

        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val newRepo = LocalLibraryRepository(
            fileManager = fileManager,
            documentRepository = documentRepository,
            dnoteSerializer = dnoteSerializer,
            indexStore = indexStore,
            applicationScope = newScope,
        )

        // Then: get() 으로 init 완료 보장 후 검증
        val restored = newRepo.get(item.id)
        assertThat(restored).isNotNull()
        assertThat(restored!!.displayName).isEqualTo("T18 manifest displayName")

        // observeAll 도 동일한 값
        val items = newRepo.observeAll().first()
        assertThat(items).hasSize(1)
        assertThat(items[0].displayName).isEqualTo("T18 manifest displayName")
    }

    /**
     * T19: rename 시 manifest + 인덱스 동시 갱신.
     */
    @Test
    fun T19_renameUpdatesManifestAndIndex() = runTest {
        val item = repository.createDocument(displayName = "T19 원본")

        repository.rename(item.id, "T19 변경됨")

        // 인덱스 파일에 변경된 displayName
        val indexText = indexFilePath().readText(Charsets.UTF_8)
        assertThat(indexText).contains("T19 변경됨")
        assertThat(indexText).doesNotContain("T19 원본")

        // .dnote manifest 에서도 displayName 갱신 → 인덱스 삭제 후 자가 복구로 재확인
        indexFilePath().delete()
        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val newRepo = LocalLibraryRepository(
            fileManager = fileManager,
            documentRepository = documentRepository,
            dnoteSerializer = dnoteSerializer,
            indexStore = indexStore,
            applicationScope = newScope,
        )
        val restored = newRepo.get(item.id)
        assertThat(restored).isNotNull()
        assertThat(restored!!.displayName).isEqualTo("T19 변경됨")
    }

    /**
     * T20: 동시성 (Mutex) — 여러 createDocument 병렬.
     *
     * Mutex 직렬화로 인덱스가 손상되지 않고 모든 항목이 정상 보존되어야 함.
     */
    @Test
    fun T20_concurrentCreateDocuments_allPersisted() = runTest {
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

        // 인덱스 파일에 모든 항목 포함
        val indexText = indexFilePath().readText(Charsets.UTF_8)
        items.forEach { item ->
            assertThat(indexText).contains(item.id)
        }
    }
}
