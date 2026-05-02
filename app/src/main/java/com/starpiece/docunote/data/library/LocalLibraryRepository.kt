package com.starpiece.docunote.data.library

import android.content.Context
import android.net.Uri
import android.util.Log
import com.starpiece.docunote.data.file.LocalFileManager
import com.starpiece.docunote.data.file.SafFileBridge
import com.starpiece.docunote.data.library.index.LibraryIndexFile
import com.starpiece.docunote.data.library.index.LibraryIndexStore
import com.starpiece.docunote.data.library.thumbnail.ThumbnailCache
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.data.serializer.dnote.DnoteFormat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.exception.FileNotFoundException
import com.starpiece.docunote.domain.export.PdfExporter
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.naming.DefaultFileNameGenerator
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.domain.library.thumbnail.ThumbnailGenerator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * [LibraryRepository] 의 로컬 영속화 구현 (DOCUNOTE-133 → DOCUNOTE-134)
 *
 * # 책임
 *
 * - LibraryItem CRUD (createDocument / delete / rename) + observeAll
 * - `library_index.json` 영속화 ([LibraryIndexStore] 위임, Planning P1 / P7)
 * - 양방향 자가 복구 (missing 제거 + orphan 흡수, Planning P2)
 * - .dnote manifest 와 인덱스의 displayName 동기화 (DOCUNOTE-134, formatVersion 1.1)
 *
 * # 라이프사이클 (Planning P3)
 *
 * 생성자 init 블록에서 [applicationScope] 로 비동기 로드를 시작합니다.
 * 이후 모든 mutation 메서드는 [ensureLoaded] 로 init 완료를 보장한 뒤 진행합니다 — race 방지.
 *
 * StateFlow 자연 emit 으로 첫 [observeAll] 호출은 빈 리스트로 시작했다가 로드 완료 시 자동 갱신됩니다.
 *
 * # 동시성 (Planning §2.8)
 *
 * 모든 mutation 은 [Mutex.withLock] 으로 직렬화합니다. 인덱스 SSoT 와 디스크 I/O 의 일관성을
 * 단일 사용자 가정 하에 보장합니다 (Library Module HLD §10.2).
 *
 * # 자가 복구 알고리즘 (Planning §2.8)
 *
 * 1. `indexStore.load()` → null 시 `indexStore.rebuildFromScan()` (P5 자가 복구)
 * 2. [reconcileWithFileSystem] :
 *    - **Missing**: 인덱스에는 있으나 디스크 파일 부재 → 인덱스에서 제거 (로그)
 *    - **Orphan**: 디스크에는 있으나 인덱스에 없는 .dnote → manifest 부분 파싱으로 흡수
 * 3. 변경이 있으면 `indexStore.save(reconciled)` 로 즉시 영속화
 *
 * # rename 시 manifest 동기화
 *
 * 단순 인덱스 갱신만 하면 자가 복구 시 displayName 손실 → .dnote manifest 도 재직렬화하여
 * 양쪽 SSoT 를 유지합니다 (DOCUNOTE-134).
 *
 * # 썸네일 통합 (DOCUNOTE-135)
 *
 * - `notifyDocumentSaved`: [applicationScope] 에서 백그라운드 썸네일 생성 + 인덱스 갱신
 * - `createDocument`: 빈 문서 저장 직후 자체적으로 [notifyDocumentSaved] 호출 (첫 카드 인상 보장)
 * - `delete`: 디스크 썸네일 (`cacheDir/library/thumbnails/{id}.webp`) + 메모리 캐시 정리
 * - 썸네일 경로는 [LibraryItem.thumbnailUri] 에 **상대 경로** (`thumbnails/{id}.webp`) 로 저장됨
 *   (cacheDir 시스템 정리 대비, Planning §2.2)
 *
 * @property fileManager [LocalFileManager] (`getAbsolutePath` / `generateLibraryFileName` / `getDefaultDirectory` 보조 메서드 사용)
 * @property documentRepository 단일 문서 I/O 위임 (createDocument / loadDocument / deleteDocument)
 * @property dnoteSerializer .dnote ZIP 직렬화기 (displayName overload 호출용, DOCUNOTE-134)
 * @property indexStore `library_index.json` 영속화 + 자가 복구 스토어
 * @property applicationScope init 비동기 로드 + 썸네일 백그라운드 생성용 scope (Koin SupervisorJob+Dispatchers.IO)
 * @property thumbnailGenerator [Document] → WEBP 비트맵 생성기 (DOCUNOTE-135)
 * @property thumbnailCache 썸네일 LRU 메모리 캐시 (DOCUNOTE-135)
 * @property context 썸네일 cacheDir + ContentResolver (Import / Export) 용 [Context]
 *   (DOCUNOTE-135 / DOCUNOTE-137)
 * @property defaultFileNameGenerator 기본 표시명 생성 인터페이스 (DOCUNOTE-137, D5).
 *   `displayName == null` 인 [createDocument] 호출 시 위임. DOCUNOTE-127 deferred #3 흡수.
 * @property pdfExporter Document → PDF 변환기 (DOCUNOTE-99). [exportToPdfUri] 가 .dnote
 *   deserialize 후 본 인스턴스에 위임합니다. Mutex 미진입 (격리된 RenderingPipeline 사용).
 */
class LocalLibraryRepository(
    private val fileManager: LocalFileManager,
    private val safFileBridge: SafFileBridge,  // DOCUNOTE-149 Stage 4: SAF Uri 흐름 위임
    private val documentRepository: DocumentRepository,
    private val dnoteSerializer: DnoteDocumentSerializer,
    private val indexStore: LibraryIndexStore,
    private val applicationScope: CoroutineScope,
    private val thumbnailGenerator: ThumbnailGenerator,
    private val thumbnailCache: ThumbnailCache,
    private val context: Context,
    private val defaultFileNameGenerator: DefaultFileNameGenerator,
    private val pdfExporter: PdfExporter,
) : LibraryRepository {

    companion object {
        private const val TAG = "LocalLibraryRepo"

        /** 썸네일 디스크 캐시 루트 (Planning §2.2, P2 cacheDir) — `cacheDir/library/` 하위 */
        private const val THUMBNAIL_CACHE_ROOT: String = "library"

        /** 썸네일 상대 경로 prefix (`thumbnails/{id}.webp`) */
        private const val THUMBNAIL_RELATIVE_DIR: String = "thumbnails"

        /** 썸네일 파일 확장자 (Planning P3, WEBP_LOSSY) */
        private const val THUMBNAIL_EXTENSION: String = ".webp"
    }

    private val mutex = Mutex()
    private val _items = MutableStateFlow<List<LibraryItem>>(emptyList())

    /**
     * 첫 로드 완료 여부. mutex.withLock 내에서만 read/write.
     *
     * init 의 [initJob] 이 비동기로 자가 복구를 수행하지만, race 로 mutation 이 더 먼저
     * lock 을 획득할 수 있으므로 mutation 진입 시 본 flag 를 확인하여 필요 시 직접 로드합니다.
     */
    private var initialized: Boolean = false

    /**
     * init 단계 비동기 로드 + 자가 복구 Job. [ensureLoaded] 가 join 으로 완료 보장.
     *
     * 본 Job 도 mutex.withLock 으로 진입하므로, mutation 보다 먼저 도달하면 init 가 수행되고
     * 이후 mutation 은 [initialized] = true 를 보고 skip. mutation 이 먼저 lock 을 잡으면
     * mutation 안에서 직접 [performLoadAndReconcile] 호출 → init 는 lock 획득 시 skip.
     */
    private val initJob: Job = applicationScope.launch {
        mutex.withLock {
            if (!initialized) {
                performLoadAndReconcile()
                initialized = true
            }
        }
    }

    override fun observeAll(): Flow<List<LibraryItem>> = _items.asStateFlow()

    override suspend fun get(itemId: String): LibraryItem? {
        ensureLoaded()
        return _items.value.firstOrNull { it.id == itemId }
    }

    override suspend fun createDocument(displayName: String?): LibraryItem = mutex.withLock {
        ensureLoadedInternal()

        val id = UUID.randomUUID().toString()
        val fileName = fileManager.generateLibraryFileName(id)  // "{uuid}.dnote"
        val sourceUri = fileManager.getAbsolutePath(fileName)
        val now = System.currentTimeMillis()
        // DOCUNOTE-137 D5: deriveDefaultDisplayName private 헬퍼 → DefaultFileNameGenerator 위임
        val name = displayName
            ?: defaultFileNameGenerator.generateDefault(_items.value.map { it.displayName })

        // 빈 Document 를 .dnote 로 직렬화 (manifest.displayName 포함)
        val emptyDocument = documentRepository.createDocument()
        try {
            fileManager.writeAtomic(sourceUri) { os ->
                dnoteSerializer.serialize(emptyDocument, os, displayName = name)
            }
        } catch (e: Exception) {
            // 부분 상태 방지 (T10 호환): 인덱스에 추가하지 않음
            Log.e(TAG, "Failed to save .dnote at $sourceUri", e)
            throw e
        }

        // DOCUNOTE-137 D9: fileSize 측정 (atomic write 직후 디스크 메타데이터 syscall)
        val fileSize = File(sourceUri).safeLength()

        val item = LibraryItem(
            id = id,
            displayName = name,
            sourceUri = sourceUri,
            createdAt = now,
            modifiedAt = now,
            fileSize = fileSize,
        )
        _items.update { it + item }
        try {
            indexStore.save(currentIndexFile())
        } catch (e: Exception) {
            // 인덱스 영속화 실패는 로그만 — _items 는 SSoT 유지, 디스크 .dnote 도 정상 작성됨.
            // 다음 mutation 시 다시 save 시도되거나, 재시작 시 자가 복구로 흡수됨.
            Log.e(TAG, "Failed to persist library index after createDocument", e)
        }
        Log.d(TAG, "Created LibraryItem: id=$id, sourceUri=$sourceUri")

        // DOCUNOTE-135: 빈 문서 썸네일 백그라운드 생성 → 첫 카드 인상 보장
        // mutex.withLock 내부지만 launchThumbnailGeneration 자체는 즉시 반환 (launch 만 수행)
        launchThumbnailGeneration(id, emptyDocument)

        item
    }

    override suspend fun delete(itemId: String): Boolean = mutex.withLock {
        ensureLoadedInternal()

        val item = _items.value.firstOrNull { it.id == itemId } ?: return@withLock false

        try {
            documentRepository.deleteDocument(item.sourceUri)
        } catch (e: FileNotFoundException) {
            // 멱등성 (T6): 이미 디스크에서 삭제된 경우에도 인덱스 정리 진행
            Log.w(TAG, "File already deleted: ${item.sourceUri}")
        }

        // DOCUNOTE-135: 썸네일 디스크 + 메모리 캐시 정리 (멱등)
        try {
            val thumbnailFile = thumbnailFileFor(itemId)
            if (thumbnailFile.exists() && !thumbnailFile.delete()) {
                Log.w(TAG, "Failed to delete thumbnail file: ${thumbnailFile.absolutePath}")
            }
        } catch (e: Exception) {
            // 썸네일 정리 실패는 핵심 흐름과 무관 — 로그만
            Log.w(TAG, "Thumbnail cleanup failed for id=$itemId", e)
        }
        thumbnailCache.remove(itemId)

        _items.update { list -> list.filterNot { it.id == itemId } }
        try {
            indexStore.save(currentIndexFile())
        } catch (e: Exception) {
            Log.e(TAG, "Failed to persist library index after delete", e)
        }
        Log.d(TAG, "Deleted LibraryItem: id=$itemId")
        true
    }

    override suspend fun rename(itemId: String, newName: String): Boolean = mutex.withLock {
        require(newName.isNotBlank()) { "newName must not be blank" }
        ensureLoadedInternal()

        val item = _items.value.firstOrNull { it.id == itemId } ?: return@withLock false
        val now = System.currentTimeMillis()

        // 1. .dnote 재직렬화 (manifest.displayName 갱신, DOCUNOTE-134)
        try {
            val doc = documentRepository.loadDocument(item.sourceUri)
            fileManager.writeAtomic(item.sourceUri) { os ->
                dnoteSerializer.serialize(doc, os, displayName = newName)
            }
        } catch (e: Exception) {
            // .dnote 갱신 실패 시 인덱스 변경 없이 false 반환 (인덱스 ↔ manifest 일관성 유지)
            Log.e(TAG, "Failed to update .dnote manifest for rename: id=$itemId", e)
            return@withLock false
        }

        // 2. 인덱스 갱신 (DOCUNOTE-137 D9: fileSize 재측정)
        val updated = item.copy(
            displayName = newName,
            modifiedAt = maxOf(now, item.createdAt),
            fileSize = File(item.sourceUri).safeLength(),
        )
        _items.update { list -> list.map { if (it.id == itemId) updated else it } }
        try {
            indexStore.save(currentIndexFile())
        } catch (e: Exception) {
            Log.e(TAG, "Failed to persist library index after rename", e)
        }
        Log.d(TAG, "Renamed LibraryItem: id=$itemId, newName=$newName")
        true
    }

    override suspend fun notifyDocumentSaved(itemId: String, document: Document) {
        // DOCUNOTE-135: ensureLoaded 로 init 완료 보장 후 백그라운드 launch
        ensureLoaded()
        val exists = mutex.withLock { _items.value.any { it.id == itemId } }
        if (!exists) {
            // 이미 삭제된 항목 — no-op (race 방지)
            Log.d(TAG, "notifyDocumentSaved: itemId=$itemId already removed, skip")
            return
        }
        launchThumbnailGeneration(itemId, document)
    }

    // ------------------------------------------------------------
    // 내부 헬퍼
    // ------------------------------------------------------------

    /**
     * 썸네일 백그라운드 생성 작업을 [applicationScope] 에 launch (DOCUNOTE-135).
     *
     * 즉시 반환 — 실제 생성 + 인덱스 갱신은 [Dispatchers.Default] 에서 비동기 수행.
     *
     * # Race 처리 (Planning §2.6 R5)
     *
     * 생성 도중 항목이 [delete] 된 경우:
     * - mutex.withLock 진입 후 항목 부재 확인 → 생성된 썸네일 파일 즉시 정리 (orphan 방지)
     *
     * # 호출 위치
     *
     * - [createDocument] 끝 (mutex 내부에서 호출되어도 launch 자체는 비동기)
     * - [notifyDocumentSaved] (mutex 외부)
     *
     * @param itemId 대상 항목 ID
     * @param document 썸네일 소스 [Document]
     */
    private fun launchThumbnailGeneration(itemId: String, document: Document) {
        applicationScope.launch(Dispatchers.Default) {
            val relativePath = "$THUMBNAIL_RELATIVE_DIR/$itemId$THUMBNAIL_EXTENSION"
            val absoluteFile = thumbnailFileFor(itemId)

            val ok = thumbnailGenerator.generate(document, absoluteFile)
            if (!ok) {
                // P4: 실패 시 thumbnailUri null 유지 (lazy fallback, P7 — DOCUNOTE-136)
                Log.w(TAG, "Thumbnail generation returned false for itemId=$itemId")
                return@launch
            }

            // 인덱스 갱신 (mutex 직렬화)
            mutex.withLock {
                val current = _items.value.firstOrNull { it.id == itemId }
                if (current == null) {
                    // R5: 생성 도중 delete 됨 → orphan 파일 정리
                    Log.i(TAG, "Item $itemId removed during thumbnail generation; cleaning up orphan file")
                    if (absoluteFile.exists() && !absoluteFile.delete()) {
                        Log.w(TAG, "Failed to delete orphan thumbnail file: ${absoluteFile.absolutePath}")
                    }
                    return@withLock
                }
                // DOCUNOTE-137 D9: 썸네일 갱신 시점에도 fileSize 재측정 (.dnote 파일이 외부에서
                // 수정된 경우 — 예: DocumentManager.save() 후 notifyDocumentSaved 경로 — 동기화).
                val updated = current.copy(
                    thumbnailUri = relativePath,
                    modifiedAt = maxOf(current.modifiedAt, System.currentTimeMillis()),
                    fileSize = File(current.sourceUri).safeLength(),
                )
                _items.update { list -> list.map { if (it.id == itemId) updated else it } }
                try {
                    indexStore.save(currentIndexFile())
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to persist library index after thumbnail generation", e)
                }
                Log.d(TAG, "Thumbnail registered: itemId=$itemId path=$relativePath")
            }
        }
    }

    /**
     * 주어진 [itemId] 에 해당하는 디스크 썸네일 파일 ([File]) 을 반환한다 (DOCUNOTE-135).
     *
     * 경로: `cacheDir/library/thumbnails/{itemId}.webp` (Planning §2.2)
     */
    private fun thumbnailFileFor(itemId: String): File =
        File(context.cacheDir, "$THUMBNAIL_CACHE_ROOT/$THUMBNAIL_RELATIVE_DIR/$itemId$THUMBNAIL_EXTENSION")

    /**
     * [initJob] 완료를 보장합니다 (mutex 외부 진입 메서드용).
     *
     * [observeAll] 은 StateFlow 자연 emit 으로 race 없이 복원되지만, [get] 은 즉시 정확한 값을
     * 반환해야 하므로 본 함수를 호출합니다.
     */
    private suspend fun ensureLoaded() {
        if (!initialized && initJob.isActive) initJob.join()
    }

    /**
     * mutex.withLock 블록 내에서 호출하는 내부 ensureLoaded.
     *
     * mutation 진입 시 [initialized] 를 확인하여 미완료 시 직접 로드합니다.
     * 본 호출 후 [initialized] = true 가 되어 후속 mutation 은 즉시 통과.
     *
     * # Race 처리
     *
     * - 시나리오 A: init 가 먼저 lock 획득 → 본 메서드 호출 시 [initialized] = true → skip
     * - 시나리오 B: mutation 이 먼저 lock 획득 → 본 메서드가 직접 로드 → init 는 lock 획득 시 skip
     *
     * # 호출 위치
     *
     * 반드시 `mutex.withLock { ... }` 블록 내에서만 호출해야 합니다 — 호출자 책임.
     */
    private suspend fun ensureLoadedInternal() {
        if (!initialized) {
            performLoadAndReconcile()
            initialized = true
        }
    }

    /**
     * 인덱스 로드 + 자가 복구 + reconcile + 변경 시 저장.
     *
     * mutex.withLock 내부에서만 호출해야 합니다 (호출자 책임).
     * idempotent — 여러 번 호출되어도 동일 상태 수렴.
     */
    private suspend fun performLoadAndReconcile() {
        val loaded = indexStore.load() ?: indexStore.rebuildFromScan()
        val reconciled = reconcileWithFileSystem(loaded)
        _items.value = reconciled.items
        if (reconciled != loaded) {
            try {
                indexStore.save(reconciled)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to persist reconciled index", e)
            }
        }
    }

    /**
     * 양방향 자가 복구 (Planning P2).
     *
     * - **Missing**: 인덱스 항목의 sourceUri 파일이 디스크에 없으면 제거
     * - **Orphan**: 디스크에 .dnote 가 있으나 인덱스에 없으면 manifest 부분 파싱으로 흡수
     */
    private suspend fun reconcileWithFileSystem(loaded: LibraryIndexFile): LibraryIndexFile {
        val baseDir = File(fileManager.getDefaultDirectory())
        val diskFiles: List<File> = baseDir.takeIf { it.exists() && it.isDirectory }
            ?.listFiles()
            ?.filter { it.isFile && it.name.endsWith(DnoteFormat.EXTENSION_WITH_DOT) }
            ?: emptyList()
        val diskFileNames: Set<String> = diskFiles.map { it.name }.toSet()

        // (1) Missing 제거
        val survived: List<LibraryItem> = loaded.items.filter { item ->
            val fileName = File(item.sourceUri).name
            val exists = fileName in diskFileNames
            if (!exists) {
                Log.w(TAG, "Missing file removed from index: ${item.sourceUri}")
            }
            exists
        }

        // (2) Orphan 흡수
        val indexedFileNames: Set<String> = survived.map { File(it.sourceUri).name }.toSet()
        val orphans: List<LibraryItem> = diskFiles
            .filter { it.name !in indexedFileNames }
            .mapNotNull { file ->
                indexStore.parseManifestFromDnote(file).also { item ->
                    if (item != null) {
                        Log.i(TAG, "Orphan file absorbed into index: ${file.name}")
                    } else {
                        Log.w(TAG, "Orphan file ignored (parse failure): ${file.name}")
                    }
                }
            }

        if (loaded.items.size == survived.size && orphans.isEmpty()) {
            // 변경 없음 — 동일 인스턴스 반환 (`loaded != reconciled` 비교 회피)
            return loaded
        }
        return LibraryIndexFile(
            schemaVersion = LibraryIndexFile.CURRENT_SCHEMA_VERSION,
            items = survived + orphans,
            modifiedAt = nowIsoUtc()
        )
    }

    /** 현재 _items 를 [LibraryIndexFile] 로 스냅샷. */
    private fun currentIndexFile(): LibraryIndexFile = LibraryIndexFile(
        schemaVersion = LibraryIndexFile.CURRENT_SCHEMA_VERSION,
        items = _items.value,
        modifiedAt = nowIsoUtc()
    )

    /**
     * 파일 크기를 안전하게 측정합니다 (DOCUNOTE-137 D9 헬퍼).
     *
     * `File.length()` 는 파일이 존재하지 않을 시 `0L` 을 반환하지만, 본 헬퍼는 의미를 명시화합니다.
     * - 정상 측정: 실제 바이트 수
     * - 측정 실패 (파일 부재 / I/O 예외): `null` ([LibraryItem.fileSize] 의 "미측정" semantics 유지)
     *
     * # 사용처
     *
     * createDocument / rename / importFromUri / launchThumbnailGeneration 의 인덱스 갱신 직전.
     */
    private fun File.safeLength(): Long? = try {
        if (exists() && isFile) length() else null
    } catch (e: SecurityException) {
        Log.w(TAG, "SecurityException reading file size: $absolutePath", e)
        null
    }

    private fun nowIsoUtc(): String =
        DateTimeFormatter.ISO_INSTANT.format(Instant.now())

    // ============================================================
    // DOCUNOTE-137: Import / Export (D3, D4, D6, D9)
    // ============================================================

    /**
     * 외부 SAF URI 의 .dnote 파일을 라이브러리에 Import 합니다 (DOCUNOTE-137).
     *
     * # 단계
     *
     * 1. URI → tmp 파일 byte stream 복사 (cacheDir/dnote-import)
     * 2. `indexStore.parseManifestFromDnote(tmpFile)` 로 manifest 부분 파싱 + 무결성 검증
     * 3. 새 UUID 발급 (D3 — 기존 manifest id 무시)
     * 4. tmp → `baseDir/{newId}.dnote` 로 atomic 복사 (`fileManager.writeAtomic`)
     * 5. fileSize 측정 + LibraryItem 발급 + 인덱스 영속화
     * 6. 백그라운드 썸네일 생성 트리거 (실패는 import 성공에 영향 없음)
     * 7. tmp 파일 삭제 (finally)
     *
     * # 예외 정책
     *
     * - `ContentResolver.openInputStream(uri) == null` → [IOException]
     * - manifest 부분 파싱 실패 (손상 .dnote / manifest.json 부재) → [IllegalArgumentException]
     * - I/O 실패 → [IOException] (도메인 또는 java.io)
     */
    override suspend fun importFromUri(uri: Uri): LibraryItem = mutex.withLock {
        ensureLoadedInternal()

        val tmpFile = withContext(Dispatchers.IO) {
            File.createTempFile("import-", ".dnote", importTmpDir())
        }

        try {
            // 1. URI → tmp 파일 byte stream 복사
            withContext(Dispatchers.IO) {
                val input = context.contentResolver.openInputStream(uri)
                    ?: throw IOException("Cannot open input stream for URI: $uri")
                input.use { src ->
                    FileOutputStream(tmpFile).use { dst ->
                        src.copyTo(dst)
                        dst.flush()
                    }
                }
            }

            // 2. manifest 부분 파싱 (무결성 검증)
            val parsedItem = indexStore.parseManifestFromDnote(tmpFile)
                ?: throw IllegalArgumentException(
                    "Invalid .dnote: manifest parse failed for $uri"
                )

            // 3. 새 UUID 발급 (D3) + 내부 baseDir 경로 결정 (D4)
            val newId = UUID.randomUUID().toString()
            val fileName = fileManager.generateLibraryFileName(newId)
            val sourceUri = fileManager.getAbsolutePath(fileName)
            val now = System.currentTimeMillis()

            // 4. tmp → 내부 baseDir 로 atomic 복사 (DRY: writeAtomic 재사용)
            fileManager.writeAtomic(sourceUri) { os ->
                FileInputStream(tmpFile).use { input -> input.copyTo(os) }
            }

            // 5. fileSize 측정 + LibraryItem 발급 (D9)
            val fileSize = File(sourceUri).safeLength()
            val item = LibraryItem(
                id = newId,
                displayName = parsedItem.displayName,
                sourceUri = sourceUri,
                createdAt = now,
                modifiedAt = now,
                fileSize = fileSize,
            )

            _items.update { it + item }
            try {
                indexStore.save(currentIndexFile())
            } catch (e: Exception) {
                Log.e(TAG, "Failed to persist library index after import", e)
            }
            Log.d(TAG, "Imported LibraryItem: id=$newId, sourceUri=$sourceUri, from=$uri")

            // 6. 백그라운드 썸네일 생성 트리거 (실패는 import 성공에 영향 없음)
            try {
                val doc = documentRepository.loadDocument(sourceUri)
                launchThumbnailGeneration(newId, doc)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to load document for thumbnail after import: id=$newId", e)
                // lazy fallback — 카드 표시 시 재시도 (DOCUNOTE-136 정책)
            }

            item
        } finally {
            // 7. tmp 파일 정리
            try {
                if (tmpFile.exists() && !tmpFile.delete()) {
                    Log.w(TAG, "Failed to delete tmp import file: ${tmpFile.absolutePath}")
                }
            } catch (e: SecurityException) {
                Log.w(TAG, "SecurityException deleting tmp import file", e)
            }
        }
    }

    /**
     * 라이브러리 항목을 외부 SAF URI 로 Export 합니다 (DOCUNOTE-137).
     *
     * # 단계
     *
     * 1. itemId 로 인덱스 조회 (mutex 진입은 read-only 단계만)
     * 2. `fileManager.writeAtomic(destinationUri)` 재사용으로 atomic byte copy
     * 3. 성공 시 `true`, 실패 시 `false` (예외 미전파, Logcat 으로 디버깅)
     *
     * # 원본 무변경
     *
     * `_items` / 인덱스 갱신 없음 (read-only 작업).
     */
    override suspend fun exportToUri(itemId: String, destinationUri: Uri): Boolean {
        // 1. 항목 조회 (mutex 진입 read-only)
        val item = mutex.withLock {
            ensureLoadedInternal()
            _items.value.firstOrNull { it.id == itemId }
        }
        if (item == null) {
            Log.w(TAG, "Export failed: itemId=$itemId not found in index")
            return false
        }

        // 2. 내부 .dnote → 외부 URI 로 atomic byte stream 복사
        // DOCUNOTE-149 Stage 4: SafFileBridge 위임 (FileManager Uri 오버로드 제거 정합)
        return try {
            safFileBridge.writeAtomic(destinationUri) { os ->
                FileInputStream(File(item.sourceUri)).use { input -> input.copyTo(os) }
            }
            Log.d(TAG, "Exported item $itemId to $destinationUri")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Export failed: itemId=$itemId, dest=$destinationUri", e)
            false
        }
    }

    /**
     * Import tmp 파일 디렉토리. `cacheDir/dnote-import/`.
     *
     * dnote-tmp ([LocalFileManager.writeAtomic] 의 atomic write tmp) 와 분리하여 디버깅 명확성 확보.
     */
    private fun importTmpDir(): File {
        val dir = File(context.cacheDir, "dnote-import")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    // ============================================================
    // DOCUNOTE-99: PDF Export
    // ============================================================

    /**
     * 라이브러리 항목을 PDF 로 외부 SAF URI 에 Export 합니다 (DOCUNOTE-99 → DOCUNOTE-147 D7).
     *
     * # 단계
     *
     * 1. itemId 로 인덱스 조회 (mutex 진입 read-only — 인덱스 mutation 없음)
     * 2. .dnote → Document deserialize ([DocumentRepository.loadDocument])
     * 3. [android.content.ContentResolver.openOutputStream] 으로 SAF URI → [java.io.OutputStream] 획득
     * 4. [PdfExporter.export] 위임 (격리된 RenderingPipeline 으로 벡터 PDF 작성, stream 직접 전달)
     * 5. `use` block 종료 시 자동 close → SAF flush
     * 6. 성공 시 `true`, 실패 시 `false` (예외 미전파, [exportToUri] 패턴 1:1)
     *
     * # ContentResolver 책임 (DOCUNOTE-147 D7)
     *
     * D7 (Domain Layer 순수성 회복) 적용으로 [PdfExporter] interface 가
     * [java.io.OutputStream] 을 직접 수신하도록 변경되었습니다. 본 호출자가
     * `ContentResolver.openOutputStream(uri)` 호출 + `use` block close 책임을 가집니다.
     *
     * # exportToUri 와의 차이
     *
     * - [exportToUri]: .dnote 바이트 스트림 복사 (zero-cost)
     * - 본 메서드: .dnote → Document → PDF 변환 (PdfExporter 가 격리된
     *   `PdfRenderingStack` 으로 화면과 동등한 벡터 PDF 생성, D4)
     *
     * # Mutex 미진입 근거
     *
     * 본 메서드는 인덱스를 변경하지 않습니다 (read-only 조회만). PdfExporter 도 격리된
     * RenderingPipeline 을 사용하여 Editor 의 활성 인스턴스와 충돌하지 않습니다.
     * 단, 인덱스 read 는 [mutex.withLock] 으로 [ensureLoadedInternal] 후 스냅샷합니다 —
     * [exportToUri] 와 동일 패턴.
     */
    override suspend fun exportToPdfUri(itemId: String, destinationUri: Uri): Boolean {
        // 1. 항목 조회 (mutex 진입 read-only — exportToUri 패턴 1:1)
        val item = mutex.withLock {
            ensureLoadedInternal()
            _items.value.firstOrNull { it.id == itemId }
        }
        if (item == null) {
            Log.w(TAG, "PDF Export failed: itemId=$itemId not found in index")
            return false
        }

        // 2~5. .dnote → Document → ContentResolver.openOutputStream → PDF (예외 미전파)
        return try {
            val document = documentRepository.loadDocument(item.sourceUri)
            // DOCUNOTE-147 D7: ContentResolver 책임은 호출자 (본 Repository)
            val outputStream = context.contentResolver.openOutputStream(destinationUri)
            if (outputStream == null) {
                Log.e(
                    TAG,
                    "PDF Export failed: cannot open OutputStream, itemId=$itemId, dest=$destinationUri",
                )
                return false
            }
            val result = outputStream.use { stream ->
                pdfExporter.export(document, stream)
            }
            if (result.isSuccess) {
                Log.d(TAG, "PDF exported: itemId=$itemId, dest=$destinationUri")
                true
            } else {
                Log.e(
                    TAG,
                    "PDF Export failed: itemId=$itemId, dest=$destinationUri",
                    result.exceptionOrNull(),
                )
                false
            }
        } catch (e: Exception) {
            // loadDocument / openOutputStream / 기타 예외 (DocumentException, IOException 등)
            Log.e(TAG, "PDF Export failed: itemId=$itemId, dest=$destinationUri", e)
            false
        }
    }
}
