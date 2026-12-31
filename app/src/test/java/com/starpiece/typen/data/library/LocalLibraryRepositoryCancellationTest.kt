package com.starpiece.typen.data.library

import com.starpiece.typen.document.model.domain.testing.openDocumentForTest
import com.starpiece.typen.document.model.domain.testing.saveDocument
import com.starpiece.typen.files.FileManager
import com.starpiece.typen.files.adapter.local.LocalFileManager
import com.starpiece.typen.document.storage.adapter.typen.repository.LocalDocumentRepository
import com.starpiece.typen.document.storage.adapter.typen.serializer.DocumentSerializer
import com.starpiece.typen.document.OpenMode
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.TypenDocumentSerializer
import com.starpiece.typen.document.storage.adapter.typen.testing.deserializeDocument
import com.starpiece.typen.document.storage.adapter.typen.testing.serialize
import com.starpiece.typen.document.storage.adapter.typen.testing.testTypenSerializer
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.BodyOrigins
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.data.library.index.LibraryIndexStore
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentRepository
import com.starpiece.typen.domain.export.PdfExporter
import com.starpiece.typen.domain.library.fixtures.InMemoryPageFlowAxisStore
import com.starpiece.typen.domain.library.fixtures.InMemoryViewportAnchorStore
import com.starpiece.typen.domain.library.model.LibraryItem
import com.starpiece.typen.domain.library.naming.DefaultFileNameGeneratorImpl
import com.starpiece.typen.domain.library.repository.NoOpRecoverySnapshotStore
import com.starpiece.typen.domain.library.repository.NoOpSaveFailureStore
import com.starpiece.typen.domain.library.thumbnail.ThumbnailGenerator
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import com.starpiece.typen.generate
import com.starpiece.typen.document.BodyLookup
import com.starpiece.typen.document.model.OpenedDocument
import com.starpiece.typen.files.adapter.local.AndroidStorageFailureClassifier
import com.starpiece.typen.testing.testFileManager
import com.starpiece.typen.testing.testLibraryFiles
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.ContainerCodecs
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.DefaultFormatDetector
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.DefaultTypenImportInspector

/**
 * [LocalLibraryRepository] 의 취소 처분 가드 — 실 [LocalDocumentRepository] · 실 [LocalFileManager] 결선.
 *
 * 기존 `LocalLibraryRepositoryTest` 는 문서 저장소가 relaxed mockk 라 취소가 착지할 정지점이 없다.
 * 이 클래스는 취소를 **정지점에 착지하는 자리**(직렬화기 · 역직렬화기, 문서 저장소 · 인덱스 저장소에 준
 * 파일 포트, 내보내기 대상 스트림, 문서 저장소의 빈 문서 생성 · 본문 로드 직후)에서 요청하고, 그 요청이
 * 실제로 그 자리에 도달했는지를 전제로 단언한다.
 *
 * 계약 (ADR-0191 — Library 변경 연산의 영속 구간 취소 면역):
 * - 변경 연산(생성 · 이름 변경 · 삭제 · Import)은 첫 영속 쓰기부터 인덱스 저장까지를 끝까지 하고,
 *   취소는 그 뒤에 호출자에게 전파된다 — 문서 파일 · 메모리 목록 · 인덱스 파일이 어긋나지 않는다
 * - 첫 영속 쓰기 전의 취소는 아무것도 쓰지 않고 전파된다
 * - 내보내기는 취소를 `false` 로 바꾸지 않고 전파한다
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class LocalLibraryRepositoryCancellationTest : BaseTest() {

    private lateinit var fileManager: LocalFileManager
    private lateinit var baseDir: File
    private lateinit var indexStore: LibraryIndexStore
    private lateinit var repository: LocalLibraryRepository
    private lateinit var plainDocumentRepository: LocalDocumentRepository
    private lateinit var applicationScope: CoroutineScope
    private lateinit var callerScope: CoroutineScope

    private val typenSerializer = testTypenSerializer()

    /** 이번 테스트가 취소할 호출 Job — 훅이 켜지면 훅 자리에서 이 Job 을 취소한다. */
    private val callerJob = AtomicReference<Job?>(null)

    private val afterSerialize = AtomicReference<(() -> Unit)?>(null)
    private val afterDeserialize = AtomicReference<(() -> Unit)?>(null)
    private val beforeDocumentFileDelete = AtomicReference<(() -> Unit)?>(null)
    private val beforeIndexWrite = AtomicReference<(() -> Unit)?>(null)
    private val afterCreateDocument = AtomicReference<(() -> Unit)?>(null)
    private val afterLoadDocument = AtomicReference<(() -> Unit)?>(null)

    private val cancelCaller: () -> Unit = { callerJob.get()?.cancel() }

    @Before
    fun setUp() {
        try {
            stopKoin()
        } catch (e: Exception) {
            // Koin 이 시작되지 않은 경우 무시
        }
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        fileManager = testFileManager(context)
        baseDir = File(testLibraryFiles().getDefaultDirectory()).apply { mkdirs() }
        val json = Json {
            prettyPrint = false
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
        indexStore = LibraryIndexStore(
            fileManager = HookedFileManager(fileManager, beforeWrite = beforeIndexWrite),
            json = json,
            manifestJson = json,
            baseDirProvider = { baseDir },
        )
        plainDocumentRepository = LocalDocumentRepository(fileManager, typenSerializer)
        val hookedDocumentRepository = HookedDocumentRepository(
            delegate = LocalDocumentRepository(
                HookedFileManager(fileManager, beforeDelete = beforeDocumentFileDelete),
                HookedSerializer(typenSerializer, afterSerialize, afterDeserialize),
            ),
            afterCreate = afterCreateDocument,
            afterLoad = afterLoadDocument,
        )
        applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        callerScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        repository = LocalLibraryRepository(
            fileManager = fileManager,
            libraryFiles = testLibraryFiles(),
            failureClassifier = AndroidStorageFailureClassifier(),
            documentRepository = hookedDocumentRepository,
            indexStore = indexStore,
            applicationScope = applicationScope,
            // 썸네일 생성은 실패로 둔다 — 성공하면 완료 처리가 인덱스를 다시 저장해(같은 인덱스 파일 포트 훅을
            // 지난다) 변경 연산이 건너뛴 인덱스 저장을 대신 채우므로 G-L4 Import 가드가 공허해진다.
            thumbnailGenerator = object : ThumbnailGenerator {
                override suspend fun generate(document: Document, bodies: BodyLookup, outputFile: File): Boolean = false
            },
            cacheDir = context.cacheDir,
            defaultFileNameGenerator = DefaultFileNameGeneratorImpl(),
            pdfExporter = mockk<PdfExporter>(relaxed = true),
            saveFailureStore = NoOpSaveFailureStore,
            recoverySnapshotStore = NoOpRecoverySnapshotStore,
            viewportAnchorStore = InMemoryViewportAnchorStore(),
            pageFlowAxisStore = InMemoryPageFlowAxisStore(),
            formatDetector = DefaultFormatDetector(),
            importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
        )
    }

    @After
    fun tearDown() {
        try {
            callerScope.cancel()
            applicationScope.cancel()
            File(baseDir.path).deleteRecursively()
        } catch (e: Exception) {
            // 정리 실패는 무시
        }
    }

    // -----------------------------------------------------------------
    // rename
    // -----------------------------------------------------------------

    /** G-L1: manifest 재기록 중 취소 → 문서 파일 · 목록 · 인덱스가 모두 새 이름, 호출자는 CE */
    @Test
    fun rename_cancelledDuringRewrite_completesAndKeepsNamesConsistent() = runBlocking {
        val item = repository.createDocument(displayName = OLD_NAME)
        val reached = armCancelAt(afterSerialize)

        val thrown = runCancellable { repository.rename(item.id, NEW_NAME) }

        assertThat(reached.get()).isEqualTo(1)
        assertThat(thrown).isInstanceOf(CancellationException::class.java)
        assertThat(manifestName(item)).isEqualTo(NEW_NAME)
        assertThat(repository.get(item.id)?.displayName).isEqualTo(NEW_NAME)
        assertThat(indexedName(item)).isEqualTo(NEW_NAME)
    }

    /** G-L2 (대조): 본문 로드 중 취소 → 아무것도 바뀌지 않음, 호출자는 CE (현행도 같음) */
    @Test
    fun rename_cancelledDuringLoad_changesNothing() = runBlocking {
        val item = repository.createDocument(displayName = OLD_NAME)
        val reached = armCancelAt(afterDeserialize)

        val thrown = runCancellable { repository.rename(item.id, NEW_NAME) }

        assertThat(reached.get()).isEqualTo(1)
        assertThat(thrown).isInstanceOf(CancellationException::class.java)
        assertThat(manifestName(item)).isEqualTo(OLD_NAME)
        assertThat(repository.get(item.id)?.displayName).isEqualTo(OLD_NAME)
        assertThat(indexedName(item)).isEqualTo(OLD_NAME)
    }

    /**
     * 면역 진입 전 취소 (rename): 본문 로드가 끝난 직후 취소 → 아무것도 바뀌지 않음, 호출자는 CE.
     *
     * G-L2 와 달리 취소가 로드 안의 정지점이 아니라 로드 **뒤**에 요청된다 — 그 뒤 재기록 전까지 정지점이
     * 없어, 이 취소는 면역 구간 진입 직전의 활성 확인에서만 관측된다. 그 확인이 빠지면 취소 불가 문맥이
     * 새 이름을 끝까지 써서 이 단언이 실패한다.
     */
    @Test
    fun rename_cancelledAfterLoadBeforeRewrite_changesNothing() = runBlocking {
        val item = repository.createDocument(displayName = OLD_NAME)
        val reached = armCancelAt(afterLoadDocument)

        val thrown = runCancellable { repository.rename(item.id, NEW_NAME) }

        assertThat(reached.get()).isEqualTo(1)
        assertThat(thrown).isInstanceOf(CancellationException::class.java)
        assertThat(manifestName(item)).isEqualTo(OLD_NAME)
        assertThat(repository.get(item.id)?.displayName).isEqualTo(OLD_NAME)
        assertThat(indexedName(item)).isEqualTo(OLD_NAME)
    }

    /** G-L1 대조 leg: 취소 없는 rename → true, 세 곳 모두 새 이름 */
    @Test
    fun rename_notCancelled_returnsTrueAndKeepsNamesConsistent() = runBlocking {
        val item = repository.createDocument(displayName = OLD_NAME)

        assertThat(repository.rename(item.id, NEW_NAME)).isTrue()
        assertThat(manifestName(item)).isEqualTo(NEW_NAME)
        assertThat(repository.get(item.id)?.displayName).isEqualTo(NEW_NAME)
        assertThat(indexedName(item)).isEqualTo(NEW_NAME)
    }

    // -----------------------------------------------------------------
    // createDocument · delete · import (G-L4)
    // -----------------------------------------------------------------

    /** G-L4 생성: 빈 문서 직렬화 중 취소 → 본문 파일 · 목록 · 인덱스에 새 항목, 호출자는 CE */
    @Test
    fun createDocument_cancelledDuringFirstWrite_completesAndRegistersItem() = runBlocking {
        repository.get("warm-up") // 초기 로드를 끝내 둔다 — 취소가 생성 쓰기에만 착지하게
        val itemsBefore = repository.observeAllSnapshot()
        val reached = armCancelAt(afterSerialize)

        val thrown = runCancellable { repository.createDocument(displayName = NEW_NAME) }

        assertThat(reached.get()).isEqualTo(1)
        assertThat(thrown).isInstanceOf(CancellationException::class.java)
        val created = repository.observeAllSnapshot() - itemsBefore.toSet()
        assertWithMessage("목록에 새 항목이 1개여야 한다").that(created).hasSize(1)
        val item = created.single()
        assertThat(File(item.sourceUri).exists()).isTrue()
        assertThat(indexStore.load()?.items?.map { it.id }.orEmpty()).contains(item.id)
    }

    /** G-L4 대조 (면역 진입 전 취소): 빈 문서 생성 직후 취소 → 아무것도 쓰지 않음, 호출자는 CE */
    @Test
    fun createDocument_cancelledBeforeFirstWrite_writesNothing() = runBlocking {
        repository.get("warm-up")
        val itemsBefore = repository.observeAllSnapshot()
        val filesBefore = typenFiles()
        val reached = armCancelAt(afterCreateDocument)

        val thrown = runCancellable { repository.createDocument(displayName = NEW_NAME) }

        assertThat(reached.get()).isEqualTo(1)
        assertThat(thrown).isInstanceOf(CancellationException::class.java)
        assertThat(repository.observeAllSnapshot()).isEqualTo(itemsBefore)
        assertThat(typenFiles()).isEqualTo(filesBefore)
    }

    /** G-L4 삭제: 본문 파일 삭제 직전 취소 → 파일 · 목록 · 인덱스에서 모두 제거, 호출자는 CE */
    @Test
    fun delete_cancelledAtFileDelete_completesAndRemovesItem() = runBlocking {
        val item = repository.createDocument(displayName = OLD_NAME)
        val reached = armCancelAt(beforeDocumentFileDelete)

        val thrown = runCancellable { repository.delete(item.id) }

        assertThat(reached.get()).isEqualTo(1)
        assertThat(thrown).isInstanceOf(CancellationException::class.java)
        assertThat(File(item.sourceUri).exists()).isFalse()
        assertThat(repository.get(item.id)).isNull()
        assertThat(indexStore.load()?.items?.map { it.id }.orEmpty()).doesNotContain(item.id)
    }

    /** G-L4 Import: 인덱스 저장 직전 취소 → 인덱스 파일에 새 항목, 호출자는 CE */
    @Test
    fun import_cancelledAtIndexWrite_completesAndPersistsIndex() = runBlocking {
        repository.get("warm-up")
        val bytes = typenBytes()
        val itemsBefore = repository.observeAllSnapshot()
        val reached = armCancelAt(beforeIndexWrite)

        val thrown = runCancellable { repository.importFromStream(bytes.inputStream(), NEW_NAME) }

        assertThat(reached.get()).isEqualTo(1)
        assertThat(thrown).isInstanceOf(CancellationException::class.java)
        val imported = repository.observeAllSnapshot() - itemsBefore.toSet()
        assertWithMessage("목록에 새 항목이 1개여야 한다").that(imported).hasSize(1)
        assertThat(indexStore.load()?.items?.map { it.id }.orEmpty()).contains(imported.single().id)
    }

    /**
     * 면역 진입 전 취소 (Import): 열기가 끝난 직후 취소 → 라이브러리 디렉터리 · 목록 무변경, 호출자는 CE. 이 취소는
     * 본문 선검증 뒤 저장소 잠금 진입 또는 면역 구간 직전의 활성 확인에서 관측되고, 등재(다시 쓰기)는 일어나지 않는다.
     */
    @Test
    fun import_cancelledAfterOpen_writesNothing() = runBlocking {
        repository.get("warm-up")
        val bytes = typenBytes()
        val itemsBefore = repository.observeAllSnapshot()
        val filesBefore = typenFiles()
        val reached = armCancelAt(afterLoadDocument)

        val thrown = runCancellable { repository.importFromStream(bytes.inputStream(), NEW_NAME) }

        assertThat(reached.get()).isEqualTo(1)
        assertThat(thrown).isInstanceOf(CancellationException::class.java)
        assertThat(repository.observeAllSnapshot()).isEqualTo(itemsBefore)
        assertThat(typenFiles()).isEqualTo(filesBefore)
    }

    // -----------------------------------------------------------------
    // 내보내기 (G-L3)
    // -----------------------------------------------------------------

    /** G-L3: .typen 내보내기 복사 중 취소 → false 가 아니라 CE */
    @Test
    fun exportToStream_cancelledDuringCopy_propagatesCancellation() = runBlocking {
        val item = repository.createDocument(displayName = OLD_NAME)
        val writes = AtomicInteger(0)
        val output = object : OutputStream() {
            override fun write(b: Int) = onWrite()
            override fun write(b: ByteArray, off: Int, len: Int) = onWrite()
            private fun onWrite() {
                if (writes.incrementAndGet() == 1) cancelCaller()
            }
        }

        val thrown = runCancellable { repository.exportToStream(item.id, output) }

        assertThat(writes.get()).isAtLeast(1)
        assertThat(thrown).isInstanceOf(CancellationException::class.java)
    }

    /** G-L3 대조 leg: 취소 없는 .typen 내보내기 → true */
    @Test
    fun exportToStream_notCancelled_returnsTrue() = runBlocking {
        val item = repository.createDocument(displayName = OLD_NAME)
        val output = ByteArrayOutputStream()

        assertThat(repository.exportToStream(item.id, output)).isTrue()
        assertThat(output.size()).isGreaterThan(0)
    }

    /** G-L3: PDF 내보내기의 본문 로드 중 취소 → false 가 아니라 CE */
    @Test
    fun exportToPdfStream_cancelledDuringLoad_propagatesCancellation() = runBlocking {
        val item = repository.createDocument(displayName = OLD_NAME)
        val reached = armCancelAt(afterDeserialize)

        val thrown = runCancellable { repository.exportToPdfStream(item.id, ByteArrayOutputStream()) }

        assertThat(reached.get()).isEqualTo(1)
        assertThat(thrown).isInstanceOf(CancellationException::class.java)
    }

    // -----------------------------------------------------------------
    // 헬퍼
    // -----------------------------------------------------------------

    /** [hook] 자리에 "호출 Job 취소" 를 건다. 반환값은 그 자리에 도달한 횟수다(1회만 취소). */
    private fun armCancelAt(hook: AtomicReference<(() -> Unit)?>): AtomicInteger {
        val reached = AtomicInteger(0)
        hook.set {
            if (reached.incrementAndGet() == 1) cancelCaller()
        }
        return reached
    }

    /** [block] 을 취소 가능한 호출 Job 에서 돌리고, 그 Job 이 받은 예외를 돌려준다(없으면 실패). */
    private suspend fun runCancellable(block: suspend () -> Any?): Throwable {
        var thrown: Throwable? = null
        val job = callerScope.launch(start = CoroutineStart.LAZY) {
            try {
                block()
            } catch (e: Throwable) {
                thrown = e
            }
        }
        callerJob.set(job)
        job.start()
        withTimeout(JOIN_TIMEOUT_MS) { job.join() }
        repository.awaitThumbnailIdle()
        assertWithMessage("호출이 예외 없이 끝났다").that(thrown).isNotNull()
        return thrown!!
    }

    private suspend fun manifestName(item: LibraryItem): String? =
        plainDocumentRepository.openDocumentForTest(item.sourceUri).metadata?.displayName

    private suspend fun indexedName(item: LibraryItem): String? =
        indexStore.load()?.items?.firstOrNull { it.id == item.id }?.displayName

    private suspend fun LocalLibraryRepository.observeAllSnapshot(): List<LibraryItem> {
        get("snapshot") // 초기 로드 보장
        return observeAll().first()
    }

    private fun typenFiles(): Set<String> =
        baseDir.listFiles()?.filter { it.name.endsWith(".typen") }?.map { it.name }?.toSet().orEmpty()

    private suspend fun typenBytes(): ByteArray {
        val source = File(baseDir.parentFile, "import-source-${System.nanoTime()}.typen")
        plainDocumentRepository.saveDocument(Document.createEmpty(), source.absolutePath)
        return source.readBytes().also { source.delete() }
    }

    private class HookedSerializer(
        private val delegate: TypenDocumentSerializer,
        private val afterSerialize: AtomicReference<(() -> Unit)?>,
        private val afterDeserialize: AtomicReference<(() -> Unit)?>,
    ) : DocumentSerializer {
        override fun serialize(document: Document, origins: BodyOrigins, output: OutputStream) {
            delegate.serialize(document, origins, output)
            afterSerialize.get()?.invoke()
        }

        override fun open(file: File, mode: OpenMode): OpenedDocument =
            delegate.open(file, mode).also { afterDeserialize.get()?.invoke() }
    }

    private class HookedFileManager(
        private val delegate: FileManager,
        private val beforeWrite: AtomicReference<(() -> Unit)?>? = null,
        private val beforeDelete: AtomicReference<(() -> Unit)?>? = null,
    ) : FileManager by delegate {
        override suspend fun writeAtomic(path: String, writer: (OutputStream) -> Unit) {
            beforeWrite?.get()?.invoke()
            delegate.writeAtomic(path, writer)
        }

        override suspend fun deleteFile(path: String) {
            beforeDelete?.get()?.invoke()
            delegate.deleteFile(path)
        }
    }

    private class HookedDocumentRepository(
        private val delegate: DocumentRepository,
        private val afterCreate: AtomicReference<(() -> Unit)?>,
        private val afterLoad: AtomicReference<(() -> Unit)?>,
    ) : DocumentRepository by delegate {
        override suspend fun createDocument(): Document =
            delegate.createDocument().also { afterCreate.get()?.invoke() }

        override suspend fun openDocument(path: String): OpenedDocument =
            delegate.openDocument(path).also { afterLoad.get()?.invoke() }

        override suspend fun openForOperation(path: String): OpenedDocument =
            delegate.openForOperation(path).also { afterLoad.get()?.invoke() }
    }

    private companion object {
        const val OLD_NAME = "old-name"
        const val NEW_NAME = "new-name"
        const val JOIN_TIMEOUT_MS = 15_000L
    }
}
