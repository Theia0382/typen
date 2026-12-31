package com.starpiece.typen.application.autosave

import com.starpiece.typen.document.model.domain.testing.openDocumentForTest
import com.starpiece.typen.files.adapter.local.LocalFileManager
import com.starpiece.typen.document.storage.adapter.typen.repository.LocalDocumentRepository
import com.starpiece.typen.document.storage.adapter.typen.serializer.DocumentSerializer
import com.starpiece.typen.document.OpenMode
import com.starpiece.typen.document.storage.adapter.typen.testing.deserializeDocument
import com.starpiece.typen.document.storage.adapter.typen.testing.serialize
import com.starpiece.typen.document.storage.adapter.typen.testing.testTypenSerializer
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.BodyOrigins
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.data.library.LocalLibraryRepository
import com.starpiece.typen.data.library.MarkerFileSaveFailureStore
import com.starpiece.typen.data.library.SidecarRecoverySnapshotStore
import com.starpiece.typen.data.library.index.LibraryIndexStore
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentMetadata
import com.starpiece.typen.domain.export.PdfExporter
import com.starpiece.typen.domain.library.fixtures.InMemoryPageFlowAxisStore
import com.starpiece.typen.domain.library.fixtures.InMemoryViewportAnchorStore
import com.starpiece.typen.domain.library.model.LibraryItem
import com.starpiece.typen.domain.library.naming.DefaultFileNameGeneratorImpl
import com.starpiece.typen.domain.library.thumbnail.ThumbnailGenerator
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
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
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.generate
import com.starpiece.typen.platform.logging.api.NoOpLogger
import com.starpiece.typen.document.BodyLookup
import com.starpiece.typen.document.model.OpenedDocument
import com.starpiece.typen.files.adapter.local.AndroidStorageFailureClassifier
import com.starpiece.typen.testing.testFileManager
import com.starpiece.typen.testing.testLibraryFiles
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.ContainerCodecs
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.DefaultFormatDetector
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.DefaultTypenImportInspector

/**
 * 실 저장 스택에서 자동 저장 루프의 취소가 "저장 실패" 로 기록되지 않는지 — AC1 의 Editor 축 가드.
 *
 * 결선: 실 [LocalLibraryRepository] + 실 [LocalDocumentRepository] + 실 [LocalFileManager] +
 * 실 [MarkerFileSaveFailureStore] · [SidecarRecoverySnapshotStore]. 문서 저장소의 직렬화기만
 * 실 `.typen` 직렬화기를 감싼 훅이며, 훅이 켜진 뒤의 직렬화가 끝나면 자동 저장 루프의 Job 을 취소한다.
 * 취소는 원자 쓰기의 디스패처 전환 복귀에서 관측된다 — 목적지 교체까지 끝난 뒤다.
 *
 * 기대(ADR-0052 "취소된 시도는 저장하지 않았다"): 실패 마커 · 복구 사이드카가 생기지 않고 저장 상태가
 * `Error` 가 아니다. `AutoSaveControllerTest` 의 취소 가드는 mock 저장소가 취소를 그대로 던지는 전제라
 * 실 저장소의 예외 변환을 지나지 않는다 — 이 클래스가 그 변환을 낀 경로를 고정한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class AutoSaveRealRepositoryCancellationTest : BaseTest() {

    private lateinit var fileManager: LocalFileManager
    private lateinit var baseDir: File
    private lateinit var libraryRepository: LocalLibraryRepository
    private lateinit var saveFailureStore: MarkerFileSaveFailureStore
    private lateinit var recoverySnapshotStore: SidecarRecoverySnapshotStore
    private lateinit var plainDocumentRepository: LocalDocumentRepository
    private lateinit var applicationScope: CoroutineScope
    private lateinit var loopScope: CoroutineScope

    private val typenSerializer = testTypenSerializer()
    private val hookArmed = AtomicBoolean(false)
    private val hookedSerializeCalls = AtomicInteger(0)
    private val jobToCancel = AtomicReference<Job?>(null)

    /** 실 직렬화기를 그대로 쓰되, 훅이 켜진 뒤에는 직렬화를 끝낸 직후 [jobToCancel] 을 취소한다. */
    private val hookedSerializer = object : DocumentSerializer {
        override fun serialize(document: Document, origins: BodyOrigins, output: OutputStream) {
            typenSerializer.serialize(document, output)
            if (hookArmed.get()) {
                hookedSerializeCalls.incrementAndGet()
                jobToCancel.get()?.cancel()
            }
        }

        override fun open(file: File, mode: OpenMode): OpenedDocument = typenSerializer.open(file, mode)
    }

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
        val indexStore = LibraryIndexStore(
            fileManager = fileManager,
            json = json,
            manifestJson = json,
            baseDirProvider = { baseDir },
        )
        saveFailureStore = MarkerFileSaveFailureStore(
            fileManager = fileManager,
            json = json,
            baseDirProvider = { baseDir },
        )
        recoverySnapshotStore = SidecarRecoverySnapshotStore(
            fileManager = fileManager,
            serializer = typenSerializer,
            json = json,
            baseDirProvider = { baseDir },
            mainFileNameProvider = testLibraryFiles()::generateLibraryFileName,
        )
        plainDocumentRepository = LocalDocumentRepository(fileManager, typenSerializer)
        applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        loopScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        libraryRepository = LocalLibraryRepository(
            fileManager = fileManager,
            libraryFiles = testLibraryFiles(),
            failureClassifier = AndroidStorageFailureClassifier(),
            documentRepository = LocalDocumentRepository(fileManager, hookedSerializer),
            indexStore = indexStore,
            applicationScope = applicationScope,
            thumbnailGenerator = object : ThumbnailGenerator {
                override suspend fun generate(document: Document, bodies: BodyLookup, outputFile: File): Boolean {
                    outputFile.parentFile?.mkdirs()
                    outputFile.writeBytes(byteArrayOf(0x52, 0x49, 0x46, 0x46))
                    return true
                }
            },
            cacheDir = context.cacheDir,
            defaultFileNameGenerator = DefaultFileNameGeneratorImpl(),
            pdfExporter = mockk<PdfExporter>(relaxed = true),
            saveFailureStore = saveFailureStore,
            recoverySnapshotStore = recoverySnapshotStore,
            viewportAnchorStore = InMemoryViewportAnchorStore(),
            pageFlowAxisStore = InMemoryPageFlowAxisStore(),
            formatDetector = DefaultFormatDetector(),
            importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
        )
    }

    @After
    fun tearDown() {
        try {
            loopScope.cancel()
            applicationScope.cancel()
            File(baseDir.path).deleteRecursively()
        } catch (e: Exception) {
            // 정리 실패는 무시
        }
    }

    /** G-C3: 루프 저장의 쓰기 중 취소 → 마커 · 복구 사이드카 없음, 저장 상태 Error 아님 */
    @Test
    fun loopSaveCancelledDuringWrite_recordsNoFailure() = runBlocking {
        val item = libraryRepository.createDocument(displayName = "before-cancel")
        val documentVersion = MutableStateFlow(0L)
        val controller = controllerFor(item, documentVersion)

        hookArmed.set(true)
        val loop = controller.start(loopScope)
        jobToCancel.set(loop)
        documentVersion.value = 1L
        withTimeout(LOOP_TIMEOUT_MS) { loop.join() }
        libraryRepository.awaitThumbnailIdle()

        // 전제 — 취소가 저장 안(직렬화 직후)에서 요청됐고, 쓰기는 끝까지 돌아 본 파일을 교체했다.
        // 이 전제가 없으면 취소가 debounce 대기 등 저장 밖에 착지해도 마커가 없어 공허 통과한다.
        assertThat(hookedSerializeCalls.get()).isEqualTo(1)
        assertThat(plainDocumentRepository.openDocumentForTest(item.sourceUri).metadata?.createdAt)
            .isEqualTo(EDITED_MARKER)

        assertThat(saveFailureStore.get(item.id)).isNull()
        assertThat(recoveryFilesFor(item.id)).isEmpty()
        assertThat(controller.savingState.value).isNotInstanceOf(SavingState.Error::class.java)
    }

    /** G-C3 대조 leg: 취소 없는 저장 → 저장 성공, 마커 없음, Idle */
    @Test
    fun saveWithoutCancellation_succeedsWithoutFailureRecord() = runBlocking {
        val item = libraryRepository.createDocument(displayName = "before-save")
        val documentVersion = MutableStateFlow(0L)
        val controller = controllerFor(item, documentVersion)

        hookArmed.set(true)
        documentVersion.value = 1L
        controller.flushNow()
        libraryRepository.awaitThumbnailIdle()

        assertThat(hookedSerializeCalls.get()).isEqualTo(1)
        assertThat(plainDocumentRepository.openDocumentForTest(item.sourceUri).metadata?.createdAt)
            .isEqualTo(EDITED_MARKER)
        assertThat(saveFailureStore.get(item.id)).isNull()
        assertThat(recoveryFilesFor(item.id)).isEmpty()
        assertThat(controller.savingState.value).isEqualTo(SavingState.Idle)
    }

    /**
     * 편집 문서를 돌려주는 자동 저장 컨트롤러 — 편집 문서의 메타데이터 생성 시각이 [EDITED_MARKER] 라, 본 파일에서
     * 그 값을 읽으면 이 저장이 본 파일을 교체했다는 증거가 된다(표시명은 저장소가 항목 표시명으로 맞춰 쓰므로
     * 표지가 되지 못한다).
     */
    private fun controllerFor(
        item: LibraryItem,
        documentVersion: MutableStateFlow<Long>,
    ): AutoSaveController {
        val base = Document.createEmpty()
        val edited = Document(
            id = base.id,
            pages = base.pages,
            metadata = DocumentMetadata(
                displayName = item.displayName,
                createdAt = EDITED_MARKER,
                modifiedAt = EDITED_MARKER,
            ),
        )
        return AutoSaveController(
            itemId = item.id,
            documentVersion = documentVersion,
            currentDocument = { edited },
            libraryRepository = libraryRepository,
            saveFailureStore = saveFailureStore,
            recoverySnapshotStore = recoverySnapshotStore,
            logger = NoOpLogger,
            bodyStore = { TestBodies.store },
        )
    }

    private fun recoveryFilesFor(itemId: String): List<File> =
        File(baseDir, "recovery").listFiles()?.filter { it.name.startsWith(itemId) }.orEmpty()

    private companion object {
        /** 편집 문서의 메타데이터 시각 표지 — 생성 시각(지금)과 겹치지 않는 고정값. */
        val EDITED_MARKER: Instant = Instant.parse("2001-02-03T04:05:06Z")

        /** debounce(2 초) 뒤 저장 1회 + 여유 — 루프가 끝나지 않으면 이 시간에 실패한다. */
        const val LOOP_TIMEOUT_MS = 20_000L
    }
}
