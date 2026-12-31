package com.starpiece.typen.data.library.index

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.files.adapter.local.LocalFileManager
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.TypenDocumentSerializer
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.TypenFormat
import com.starpiece.typen.document.storage.adapter.typen.testing.serialize
import com.starpiece.typen.document.storage.adapter.typen.testing.testTypenSerializer
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentMetadata
import com.starpiece.typen.domain.library.model.LibraryItem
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
import com.starpiece.typen.testing.testFileManager
import com.starpiece.typen.testing.testLibraryFiles

/**
 * [LibraryIndexStore] 단위 테스트
 *
 * # 시나리오
 *
 * - **S1**: save → load 라운드트립 (schemaVersion + items + modifiedAt 보존)
 * - **S2**: load (파일 없음, 첫 실행) → null
 * - **S3**: load (손상 JSON) → null + `.corrupted-{ts}` 백업
 * - **S4**: save (atomic write 검증) → indexPath 존재 + tmp 누락
 * - **S5**: rebuildFromScan → .typen 파일들에서 LibraryItem 복구 (displayName 포함)
 * - **S6**: schemaVersion mismatch (forward incompat) → 손상 처리와 동일 (백업 + null)
 * - **S7**: 인덱스 파일 위치 = `baseDirProvider` 디렉토리 (`.typen` 스캔과 같은 경로)
 *
 * # Mock 전략
 *
 * - [LocalFileManager], [LibraryIndexStore]: 실제 인스턴스 (Robolectric Context)
 * - [TypenDocumentSerializer]: 실제 인스턴스 (manifest displayName 검증 위해)
 *
 * @see LibraryIndexStore
 * @see LibraryIndexFile
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class LibraryIndexStoreTest : BaseTest() {

 private lateinit var fileManager: LocalFileManager
 private lateinit var typenSerializer: TypenDocumentSerializer
 private lateinit var indexStore: LibraryIndexStore
 private lateinit var indexJson: Json

 /** 테스트용 baseDir (라이브러리 .typen 디렉토리). */
 private lateinit var baseDir: File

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

 baseDir = File(testLibraryFiles().getDefaultDirectory())
 baseDir.mkdirs()

 indexStore = LibraryIndexStore(
 fileManager = fileManager,
 json = indexJson,
 manifestJson = manifestJson,
 baseDirProvider = { baseDir }
 )
 }

 @After
 fun cleanup() {
 // 인덱스 파일 + .typen 정리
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
 val uri = sourceUri ?: File(baseDir, "$id.typen").absolutePath
 return LibraryItem(
 id = id,
 displayName = displayName,
 sourceUri = uri,
 createdAt = createdAt,
 modifiedAt = modifiedAt
 )
 }

 /**
 * 빈 .typen 파일을 baseDir 에 작성 (manifest displayName 포함).
 *
 * — 2-arg overload 폐기에 따라
 * `Document.metadata.displayName` 사전 갱신 후 표시명 인자 없는 `serialize` 호출.
 */
 private suspend fun writeTypenFile(id: String, displayName: String): File {
 val fileName = testLibraryFiles().generateLibraryFileName(id)
 val target = File(baseDir, fileName)
 val emptyDoc = Document.createEmpty()
 val docWithDisplayName = Document(
 id = emptyDoc.id,
 pages = emptyDoc.pages,
 metadata = DocumentMetadata(displayName = displayName),
 )
 target.outputStream().use { os ->
 typenSerializer.serialize(docWithDisplayName, os)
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

 /**
 * T-AC3-3 (P7): 손상 인덱스 백업은 항상 최신 1개만 보존된다 — 새 백업 생성 시 기존
 * 백업을 먼저 삭제한다. 반복 손상(예: 재기동마다 손상 인덱스가 다시 쓰이는 상황)에도
 * `.corrupted-*` 파일이 무기한 누적되지 않는다.
 */
 @Test
 fun `S3b - repeated corruption keeps only the latest corrupted backup`() = runTest {
 val target = indexFile()
 target.parentFile?.mkdirs()

 // 1차 손상 → 백업 1개 생성
 target.writeText("{ this-is-not-valid-json (1)", Charsets.UTF_8)
 assertThat(indexStore.load()).isNull()
 val backupsAfterFirst = target.parentFile?.listFiles()
 ?.filter { it.name.startsWith("library_index.json.corrupted-") }
 assertThat(backupsAfterFirst).isNotNull()
 assertThat(backupsAfterFirst!!).hasSize(1)
 val firstBackupName = backupsAfterFirst.first().name

 // 파일명이 epochMillis 접미사이므로 동일 ms 충돌을 피해 두 번째 손상을 분리한다.
 Thread.sleep(5)

 // 2차 손상 (target 은 1차 load() 의 rename 으로 사라졌으므로 재작성) →
 // 기존 백업이 삭제되고 새 백업 1개만 남는다.
 target.writeText("{ this-is-not-valid-json (2)", Charsets.UTF_8)
 assertThat(indexStore.load()).isNull()

 val backupsAfterSecond = target.parentFile?.listFiles()
 ?.filter { it.name.startsWith("library_index.json.corrupted-") }
 assertThat(backupsAfterSecond).isNotNull()
 assertThat(backupsAfterSecond!!).hasSize(1)
 assertThat(backupsAfterSecond.first().name).isNotEqualTo(firstBackupName)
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
 // S5: rebuildFromScan → .typen 파일들에서 LibraryItem 복구
 // ============================================================

 @Test
 fun `S5 - rebuildFromScan restores items from typen manifests (displayName preserved)`() = runTest {
 // Given: .typen 2개 작성 (manifest.displayName 포함)
 val id1 = "550e8400-e29b-41d4-a716-446655440010"
 val id2 = "550e8400-e29b-41d4-a716-446655440020"
 writeTypenFile(id1, "스캔 복구 A")
 writeTypenFile(id2, "스캔 복구 B")

 // When
 val rebuilt = indexStore.rebuildFromScan()

 // Then
 assertThat(rebuilt.items).hasSize(2)
 val byId = rebuilt.items.associateBy { it.id }
 assertThat(byId.keys).containsExactly(id1, id2)
 assertThat(byId[id1]!!.displayName).isEqualTo("스캔 복구 A")
 assertThat(byId[id2]!!.displayName).isEqualTo("스캔 복구 B")
 // sourceUri 가 baseDir 의 .typen 절대 경로
 assertThat(byId[id1]!!.sourceUri).endsWith("$id1${TypenFormat.EXTENSION_WITH_DOT}")
 }

 /**
 * S5 보조: displayName 빈 문자열 (1.0 파일 시뮬레이션) → fallback 으로 id (UUID).
 */
 @Test
 fun `S5b - parseManifestFromTypen falls back to id when displayName blank`() = runTest {
 // Given: displayName "" 으로 .typen 작성
 val id = "550e8400-e29b-41d4-a716-446655440030"
 val file = writeTypenFile(id, displayName = "")

 // When
 val item = indexStore.parseManifestFromTypen(file)

 // Then
 assertThat(item).isNotNull()
 assertThat(item!!.id).isEqualTo(id)
 assertThat(item.displayName).isEqualTo(id) // fallback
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
 // 추가: rebuildFromScan + 손상 .typen 무시
 // ============================================================

 @Test
 fun `rebuildFromScan ignores corrupted typen files`() = runTest {
 // Given: 정상 .typen 1개 + 손상 .typen 1개
 val validId = "550e8400-e29b-41d4-a716-446655440100"
 writeTypenFile(validId, "정상 문서")

 val corruptedFile = File(baseDir, "corrupted-id.typen")
 corruptedFile.writeText("not-a-zip", Charsets.UTF_8)

 // When
 val rebuilt = indexStore.rebuildFromScan()

 // Then: 정상 파일만 인덱스에 포함
 assertThat(rebuilt.items).hasSize(1)
 assertThat(rebuilt.items[0].id).isEqualTo(validId)
 }

 // ============================================================
 // 추가: rebuildFromScan + 저장 실패 마커 파일 비오염
 // (com.starpiece.typen.data.library.MarkerFileSaveFailureStore 의
 // `{itemId}.typen.savefail` 이 스캔 대상에서 자연히 제외되는지)
 // ============================================================

 @Test
 fun `rebuildFromScan does not pick up save-failure marker files`() = runTest {
 // Given: 정상 .typen 1개 + 동일 baseDir 에 저장 실패 마커 파일 1개
 val validId = "550e8400-e29b-41d4-a716-446655440200"
 writeTypenFile(validId, "정상 문서")

 val markerFile = File(baseDir, "$validId.typen.savefail")
 markerFile.writeText("""{"failedAt":1,"reason":"disk full"}""", Charsets.UTF_8)

 // When
 val rebuilt = indexStore.rebuildFromScan()

 // Then: 마커는 무시되고 .typen 1개만 복구 — 스캔이 오염되지 않는다.
 assertThat(rebuilt.items).hasSize(1)
 assertThat(rebuilt.items[0].id).isEqualTo(validId)
 // 그리고 인덱스 재구성이 마커를 소거하지도 않는다 (세션 밖 표출 대상 보존).
 assertThat(markerFile.exists()).isTrue()
 }

 // ============================================================
 // T-AC4-2: rebuildFromScan + 복구 스냅샷 사이드카 디렉토리 비오염
 // (com.starpiece.typen.data.library.SidecarRecoverySnapshotStore 의
 // `recovery/` 전용 하위 디렉토리가 스캔 대상에서 자연히 제외되는지)
 // ============================================================

 @Test
 fun `rebuildFromScan does not pick up recovery sidecar directory`() = runTest {
 // Given: 정상 .typen 1개 + 동일 baseDir 하위 recovery/ 에 사이드카 payload+meta
 val validId = "550e8400-e29b-41d4-a716-446655440300"
 writeTypenFile(validId, "정상 문서")

 val orphanId = "550e8400-e29b-41d4-a716-446655440301"
 val recoveryDir = File(baseDir, "recovery").apply { mkdirs() }
 File(recoveryDir, "$orphanId.typen.recovery").writeText("not-a-real-container", Charsets.UTF_8)
 File(recoveryDir, "$orphanId.typen.recovery-meta")
 .writeText("""{"failedAt":1,"reason":"disk full","baselineMainMtime":0}""", Charsets.UTF_8)

 // When
 val rebuilt = indexStore.rebuildFromScan()

 // Then: 정상 .typen 1개만 복구 — 하위 디렉토리(recovery/)와 그 안 파일이
 // listFiles() 비재귀 + it.isFile 필터로 자연 제외되어 스캔이 오염되지 않는다.
 assertThat(rebuilt.items).hasSize(1)
 assertThat(rebuilt.items[0].id).isEqualTo(validId)
 // 그리고 인덱스 재구성이 사이드카를 소거하지도 않는다.
 assertThat(File(recoveryDir, "$orphanId.typen.recovery").exists()).isTrue()
 assertThat(File(recoveryDir, "$orphanId.typen.recovery-meta").exists()).isTrue()
 }

 // ============================================================
 // S7: 인덱스 파일 위치 — baseDirProvider 디렉토리
 // ============================================================

 /**
 * 인덱스 파일은 `baseDirProvider` 가 주는 디렉토리에 놓인다 — 앱 파일 디렉토리의 `library` 를 따로 조립하지
 * 않는다. 다른 테스트는 제공자가 `filesDir/library` 를 돌려 두 경로가 겹치므로, 겹치지 않는 디렉토리를
 * 주입해 경로가 제공자 하나에서 온다는 것을 가른다.
 */
 @Test
 fun `S7 - index file lives in baseDirProvider directory`() = runTest {
 val context = ApplicationProvider.getApplicationContext<android.content.Context>()
 val altBaseDir = File(context.cacheDir, "index-alt-base-${System.nanoTime()}").apply { mkdirs() }
 try {
 val altStore = LibraryIndexStore(
 fileManager = fileManager,
 json = indexJson,
 manifestJson = Json { ignoreUnknownKeys = true },
 baseDirProvider = { altBaseDir }
 )
 val item = makeItem(id = "550e8400-e29b-41d4-a716-446655440400", displayName = "다른 위치")

 altStore.save(LibraryIndexFile(items = listOf(item)))

 assertThat(File(altBaseDir, "library_index.json").isFile).isTrue()
 assertThat(indexFile().exists()).isFalse()
 assertThat(altStore.load()?.items?.map { it.id }).containsExactly(item.id)
 } finally {
 altBaseDir.deleteRecursively()
 }
 }
}
