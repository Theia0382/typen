package com.starpiece.docunote.data.library.index

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.data.file.LocalFileManager
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.data.serializer.dnote.DnoteFormat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentMetadata
import com.starpiece.docunote.domain.library.model.LibraryItem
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
 * [LibraryIndexStore] 단위 테스트 (DOCUNOTE-134 Stage 1 Step 9).
 *
 * # Planning §3.1 시나리오 매핑
 *
 * - **S1**: save → load 라운드트립 (schemaVersion + items + modifiedAt 보존)
 * - **S2**: load (파일 없음, 첫 실행) → null
 * - **S3**: load (손상 JSON) → null + `.corrupted-{ts}` 백업
 * - **S4**: save (atomic write 검증) → indexPath 존재 + tmp 누락
 * - **S5**: rebuildFromScan → .dnote 파일들에서 LibraryItem 복구 (displayName 포함)
 * - **S6**: schemaVersion mismatch (forward incompat) → 손상 처리와 동일 (백업 + null)
 *
 * # Mock 전략
 *
 * - [LocalFileManager], [LibraryIndexStore]: 실제 인스턴스 (Robolectric Context)
 * - [DnoteDocumentSerializer]: 실제 인스턴스 (manifest displayName 검증 위해)
 *
 * @see LibraryIndexStore
 * @see LibraryIndexFile
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class LibraryIndexStoreTest : BaseTest() {

    private lateinit var fileManager: LocalFileManager
    private lateinit var dnoteSerializer: DnoteDocumentSerializer
    private lateinit var indexStore: LibraryIndexStore
    private lateinit var indexJson: Json

    /** 테스트용 baseDir (라이브러리 .dnote 디렉토리). */
    private lateinit var baseDir: File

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

        indexJson = Json {
            prettyPrint = true
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
        val manifestJson = Json {
            prettyPrint = false
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        baseDir = File(fileManager.getDefaultDirectory())
        baseDir.mkdirs()

        indexStore = LibraryIndexStore(
            context = context,
            fileManager = fileManager,
            json = indexJson,
            manifestJson = manifestJson,
            baseDirProvider = { baseDir }
        )
    }

    @After
    fun cleanup() {
        // 인덱스 파일 + .dnote 정리
        try {
            val context = ApplicationProvider.getApplicationContext<android.content.Context>()
            val externalDir = context.getExternalFilesDir(null)?.parentFile
            externalDir?.listFiles()?.forEach {
                if (it.isDirectory) it.deleteRecursively()
            }
            // filesDir/library 정리
            File(context.filesDir, "library").deleteRecursively()
        } catch (e: Exception) {
            // 정리 실패는 무시
        }
    }

    // ============================================================
    // 헬퍼
    // ============================================================

    private fun indexFile(): File {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        return File(File(context.filesDir, "library"), "library_index.json")
    }

    private fun makeItem(
        id: String = "550e8400-e29b-41d4-a716-446655440000",
        displayName: String = "테스트 문서",
        sourceUri: String? = null,
        createdAt: Long = 1_700_000_000_000L,
        modifiedAt: Long = 1_700_000_000_000L,
    ): LibraryItem {
        val uri = sourceUri ?: File(baseDir, "$id.dnote").absolutePath
        return LibraryItem(
            id = id,
            displayName = displayName,
            sourceUri = uri,
            createdAt = createdAt,
            modifiedAt = modifiedAt
        )
    }

    /**
     * 빈 .dnote 파일을 baseDir 에 작성 (manifest displayName 포함).
     *
     * DOCUNOTE-151 Stage 5 (D7 — displayName SSoT) — 2-arg overload 폐기에 따라
     * `Document.metadata.displayName` 사전 갱신 후 1-arg `serialize` 호출.
     */
    private suspend fun writeDnoteFile(id: String, displayName: String): File {
        val fileName = fileManager.generateLibraryFileName(id)
        val target = File(baseDir, fileName)
        val emptyDoc = Document.createEmpty()
        val docWithDisplayName = Document(
            id = emptyDoc.id,
            pages = emptyDoc.pages,
            metadata = DocumentMetadata(displayName = displayName),
        )
        target.outputStream().use { os ->
            dnoteSerializer.serialize(docWithDisplayName, os)
        }
        return target
    }

    // ============================================================
    // S1: save → load 라운드트립
    // ============================================================

    @Test
    fun `S1 - save and load roundtrip preserves items`() = runTest {
        // Given
        val items = listOf(
            makeItem(id = "550e8400-e29b-41d4-a716-446655440001", displayName = "문서 A"),
            makeItem(id = "550e8400-e29b-41d4-a716-446655440002", displayName = "문서 B")
        )
        val original = LibraryIndexFile(items = items)

        // When
        indexStore.save(original)
        val loaded = indexStore.load()

        // Then
        assertThat(loaded).isNotNull()
        assertThat(loaded!!.schemaVersion).isEqualTo(LibraryIndexFile.CURRENT_SCHEMA_VERSION)
        assertThat(loaded.items).hasSize(2)
        assertThat(loaded.items.map { it.displayName }).containsExactly("문서 A", "문서 B").inOrder()
        // modifiedAt 은 save 시점에 자동 갱신됨 (빈 문자열 아님)
        assertThat(loaded.modifiedAt).isNotEmpty()
    }

    // ============================================================
    // S2: load (파일 없음, 첫 실행)
    // ============================================================

    @Test
    fun `S2 - load returns null when file does not exist (first run)`() = runTest {
        // Given (파일 없음)
        assertThat(indexFile().exists()).isFalse()

        // When
        val loaded = indexStore.load()

        // Then
        assertThat(loaded).isNull()
    }

    // ============================================================
    // S3: load (손상 JSON)
    // ============================================================

    @Test
    fun `S3 - load returns null and backs up corrupted JSON`() = runTest {
        // Given: 손상된 JSON 작성
        val target = indexFile()
        target.parentFile?.mkdirs()
        target.writeText("{ this-is-not-valid-json", Charsets.UTF_8)

        // When
        val loaded = indexStore.load()

        // Then
        assertThat(loaded).isNull()
        // 손상 파일은 rename 되어 사라짐
        assertThat(target.exists()).isFalse()
        // .corrupted-{ts} 백업 파일 존재
        val backups = target.parentFile?.listFiles()
            ?.filter { it.name.startsWith("library_index.json.corrupted-") }
        assertThat(backups).isNotNull()
        assertThat(backups!!).isNotEmpty()
    }

    // ============================================================
    // S4: save (atomic write 검증)
    // ============================================================

    @Test
    fun `S4 - save persists file at index path`() = runTest {
        // Given
        val items = listOf(makeItem())
        val index = LibraryIndexFile(items = items)

        // When
        indexStore.save(index)

        // Then: 파일 존재 + 정상 파싱 가능
        val target = indexFile()
        assertThat(target.exists()).isTrue()
        assertThat(target.isFile).isTrue()
        val text = target.readText(Charsets.UTF_8)
        assertThat(text).contains("\"items\"")
        assertThat(text).contains("\"schemaVersion\"")
    }

    // ============================================================
    // S5: rebuildFromScan → .dnote 파일들에서 LibraryItem 복구
    // ============================================================

    @Test
    fun `S5 - rebuildFromScan restores items from dnote manifests (displayName preserved)`() = runTest {
        // Given: .dnote 2개 작성 (manifest.displayName 포함)
        val id1 = "550e8400-e29b-41d4-a716-446655440010"
        val id2 = "550e8400-e29b-41d4-a716-446655440020"
        writeDnoteFile(id1, "스캔 복구 A")
        writeDnoteFile(id2, "스캔 복구 B")

        // When
        val rebuilt = indexStore.rebuildFromScan()

        // Then
        assertThat(rebuilt.items).hasSize(2)
        val byId = rebuilt.items.associateBy { it.id }
        assertThat(byId.keys).containsExactly(id1, id2)
        assertThat(byId[id1]!!.displayName).isEqualTo("스캔 복구 A")
        assertThat(byId[id2]!!.displayName).isEqualTo("스캔 복구 B")
        // sourceUri 가 baseDir 의 .dnote 절대 경로
        assertThat(byId[id1]!!.sourceUri).endsWith("$id1${DnoteFormat.EXTENSION_WITH_DOT}")
    }

    /**
     * S5 보조: displayName 빈 문자열 (1.0 파일 시뮬레이션) → fallback 으로 id (UUID).
     */
    @Test
    fun `S5b - parseManifestFromDnote falls back to id when displayName blank`() = runTest {
        // Given: displayName "" 으로 .dnote 작성
        val id = "550e8400-e29b-41d4-a716-446655440030"
        val file = writeDnoteFile(id, displayName = "")

        // When
        val item = indexStore.parseManifestFromDnote(file)

        // Then
        assertThat(item).isNotNull()
        assertThat(item!!.id).isEqualTo(id)
        assertThat(item.displayName).isEqualTo(id)  // fallback
    }

    // ============================================================
    // S6: schemaVersion mismatch → 손상 처리와 동일
    // ============================================================

    @Test
    fun `S6 - load treats unknown schemaVersion as corrupted (backup + null)`() = runTest {
        // Given: schemaVersion = 999 인 인덱스 작성
        val target = indexFile()
        target.parentFile?.mkdirs()
        val futureIndex = """
            {
              "schemaVersion": 999,
              "items": [],
              "modifiedAt": "2026-04-28T10:00:00Z"
            }
        """.trimIndent()
        target.writeText(futureIndex, Charsets.UTF_8)

        // When
        val loaded = indexStore.load()

        // Then
        assertThat(loaded).isNull()
        // 백업 생성
        val backups = target.parentFile?.listFiles()
            ?.filter { it.name.startsWith("library_index.json.corrupted-") }
        assertThat(backups).isNotNull()
        assertThat(backups!!).isNotEmpty()
    }

    // ============================================================
    // 추가: rebuildFromScan + 손상 .dnote 무시
    // ============================================================

    @Test
    fun `rebuildFromScan ignores corrupted dnote files`() = runTest {
        // Given: 정상 .dnote 1개 + 손상 .dnote 1개
        val validId = "550e8400-e29b-41d4-a716-446655440100"
        writeDnoteFile(validId, "정상 문서")

        val corruptedFile = File(baseDir, "corrupted-id.dnote")
        corruptedFile.writeText("not-a-zip", Charsets.UTF_8)

        // When
        val rebuilt = indexStore.rebuildFromScan()

        // Then: 정상 파일만 인덱스에 포함
        assertThat(rebuilt.items).hasSize(1)
        assertThat(rebuilt.items[0].id).isEqualTo(validId)
    }
}
