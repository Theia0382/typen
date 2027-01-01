package com.starpiece.typen.data.library

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Pt
import com.starpiece.typen.document.MediaFormat
import com.starpiece.typen.document.model.domain.testing.createPermanentPage
import com.starpiece.typen.files.FileManager
import com.starpiece.typen.files.adapter.local.LocalFileManager
import com.starpiece.typen.document.storage.adapter.typen.repository.LocalDocumentRepository
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.TypenDocumentSerializer
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.TypenFormat
import com.starpiece.typen.document.TypenImportInspector
import com.starpiece.typen.document.TypenManifest
import com.starpiece.typen.document.storage.adapter.typen.testing.SessionProbe
import com.starpiece.typen.document.storage.adapter.typen.testing.Typen27TestWriter
import com.starpiece.typen.document.storage.adapter.typen.testing.entryChecksum
import com.starpiece.typen.document.storage.adapter.typen.testing.strokesEntryName
import com.starpiece.typen.document.storage.adapter.typen.testing.testTypenSerializer
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.CorruptedContainerException
import com.starpiece.typen.document.DeserializationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.data.library.index.LibraryIndexStore
import com.starpiece.typen.data.library.thumbnail.LibraryThumbnailLifecycle
import com.starpiece.typen.document.BodyLookup
import com.starpiece.typen.document.BodyOrigins
import com.starpiece.typen.document.BodyStore
import com.starpiece.typen.document.BodyUnavailableException
import com.starpiece.typen.document.ImageLod
import com.starpiece.typen.document.MediaBody
import com.starpiece.typen.document.model.domain.body.MemoryBodyStore
import com.starpiece.typen.document.StrokeBody
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.DocumentRepository
import com.starpiece.typen.document.model.OpenedDocument
import com.starpiece.typen.domain.export.PdfExporter
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.MediaBytes
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.domain.library.fixtures.InMemoryPageFlowAxisStore
import com.starpiece.typen.domain.library.fixtures.InMemoryViewportAnchorStore
import com.starpiece.typen.domain.library.model.LibraryItem
import com.starpiece.typen.domain.library.model.SaveFailureKind
import com.starpiece.typen.domain.library.model.SaveFailureReason
import com.starpiece.typen.domain.library.naming.DefaultFileNameGeneratorImpl
import com.starpiece.typen.domain.library.repository.NoOpSaveFailureStore
import com.starpiece.typen.domain.library.repository.SaveDocumentOutcome
import com.starpiece.typen.domain.library.thumbnail.ThumbnailGenerator
import com.starpiece.typen.platform.logging.api.NoOpLogger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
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
import java.io.File
import java.io.OutputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.ZipFile
import com.starpiece.typen.files.adapter.local.AndroidStorageFailureClassifier
import com.starpiece.typen.testing.testFileManager
import com.starpiece.typen.testing.testLibraryFiles
import com.starpiece.typen.files.FileOperationException
import kotlinx.coroutines.CoroutineExceptionHandler
import com.starpiece.typen.document.BodyKey
import com.starpiece.typen.document.model.domain.body.ArrayStrokeLod
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.ContainerCodecs
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.DefaultFormatDetector
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.DefaultTypenImportInspector

/**
 * Library 저장소 · 복구 저장소가 편집 세션 저장소(3.x 판 지연 세션)를 다루는 방식 — 끌어올림, 재결선, 열린 핸들로 읽기,
 * 썸네일 생성의 보유.
 *
 * 저장 사슬은 실물이다([LocalLibraryRepository] → [LocalDocumentRepository] → [TypenDocumentSerializer] → 파일). 편집 세션은
 * 전부 적재 없이 연다([DocumentRepository.openDocument] — 원본이 메모리에 없다). 그래야 저장 · 복구 기록이 옛 컨테이너 항목을
 * 옮겨 쓰는 갈래를 탄다. 획 점 · 이미지 바이트의 오라클은 손으로 쓴 리터럴이다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class LibrarySessionWiringTest : BaseTest() {

    /** 페이지 A 의 획 둘 · 페이지 B 의 획 하나(page-local 절대 EMU) · 이미지 바이트. */
    private val pointsA1 = listOf(StrokePoint(Emu(1_000), Emu(2_000), 0.5f, 100), StrokePoint(Emu(1_300), Emu(2_600), 0.625f, 108))
    private val pointsA2 = listOf(StrokePoint(Emu(5_000), Emu(5_000), 1.0f, 200), StrokePoint(Emu(4_000), Emu(6_000), 0.25f, 208))
    private val pointsB1 = listOf(StrokePoint(Emu(9_000), Emu(100), 0.75f, 300), StrokePoint(Emu(9_500), Emu(900), 0.5f, 308))
    private val pointsB1Edited = listOf(StrokePoint(Emu(100), Emu(100), 0.5f, 400), StrokePoint(Emu(200), Emu(300), 0.5f, 408))
    private val photoBytes = byteArrayOf(0x50, 0x48, 0x4F, 0x54, 0x4F)

    private lateinit var fileManager: LocalFileManager
    private lateinit var serializer: TypenDocumentSerializer
    private lateinit var documentRepository: CapturingDocumentRepository
    private lateinit var recoveryStore: SidecarRecoverySnapshotStore
    private lateinit var thumbnailGenerator: RecordingThumbnailGenerator
    private lateinit var pdfExporter: GatedPdfExporter
    private lateinit var applicationScope: CoroutineScope
    private lateinit var repository: LocalLibraryRepository
    private lateinit var recoveryJson: Json
    private lateinit var baseDir: File

    @Before
    fun setUp() {
        try {
            stopKoin()
        } catch (e: Exception) {
            // Koin 미시작 시 무시
        }
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        File(context.filesDir, "library").deleteRecursively()
        File(context.cacheDir, "library").deleteRecursively()
        fileManager = testFileManager(context)
        serializer = testTypenSerializer()
        documentRepository = CapturingDocumentRepository(LocalDocumentRepository(fileManager, serializer))
        val json = Json {
            prettyPrint = false
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
        recoveryJson = json
        baseDir = File(testLibraryFiles().getDefaultDirectory()).apply { mkdirs() }
        recoveryStore = recoveryStoreOn(fileManager)
        thumbnailGenerator = RecordingThumbnailGenerator()
        pdfExporter = GatedPdfExporter()
        applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        repository = repositoryOn(applicationScope, json, baseDir)
    }

    @After
    fun tearDown() {
        applicationScope.cancel()
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        File(context.filesDir, "library").deleteRecursively()
        File(context.cacheDir, "library").deleteRecursively()
    }

    // ============================================================
    // 편집 저장 — 끌어올림 · 재결선
    // ============================================================

    /**
     * 지운 획을 Undo 스냅샷만 쥔 채 저장해도, 저장 뒤 그 원본을 읽을 수 있다. 끌어올림이 없으면 그 원본은 교체된 새
     * 컨테이너에 없고(새 문서가 참조하지 않는다) 세션은 새 파일로 재결선돼 읽을 곳이 없다.
     */
    @Test
    fun save_removedStrokeStillHeldByUndo_isPinnedBeforeTheFileIsReplaced() = runBlocking {
        val item = seed()
        val session = documentRepository.openDocument(item.sourceUri)
        val removed = strokesOf(session.document)[0]
        assertThat(session.bodies.peek(removed.body)).isNull()

        val edited = withoutElement(session.document, removed.id)
        assertThat(repository.saveDocument(item.id, edited, session.bodies)).isEqualTo(SaveDocumentOutcome.SAVED)

        // 저장된 파일에는 지운 획이 없다
        assertThat(strokesOf(reopen(item)).map { it.id.raw }).containsExactly("a2", "b1").inOrder()
        // 세션은 새 파일로 재결선됐고, 지운 획의 원본은 메모리에 고정돼 있다
        assertThat(containerFile(session)).isEqualTo(File(item.sourceUri))
        assertThat(absolute(session.bodies.peek(removed.body)!!, removed)).isEqualTo(pointsA1)
        assertThat(absolute(session.bodies.require(removed.body), removed)).isEqualTo(pointsA1)
        thumbnailsIdle()
        session.close()
    }

    /** 저장 뒤 남은 원본은 새 파일에서 읽는다(재결선), 세션에 새로 고정했던 획은 메모리 출처로 남는다. */
    @Test
    fun save_rebindsTheSessionToTheWrittenFile() = runBlocking {
        val item = seed()
        val session = documentRepository.openDocument(item.sourceUri)
        val before = SessionProbe(session.bodies).container
        assertThat(before).isNotNull()
        val added = newStroke(session.bodies, "new", pointsB1Edited)
        val edited = withElementOnPage(session.document, pageIndex = 1, element = added)

        repository.saveDocument(item.id, edited, session.bodies)
        thumbnailsIdle()

        val after = SessionProbe(session.bodies)
        assertThat(after.isOpen).isTrue()
        assertThat(after.container).isNotSameInstanceAs(before)
        assertThat(after.file).isEqualTo(File(item.sourceUri))
        // 썸네일 생성이 첫 페이지 첫 획(a1)을 새 파일에서 읽었다 — 남기지 않는 읽기는 그 페이지 항목을 마지막 항목으로
        // 두므로, 같은 항목의 a2 는 메모리에 없어도 새 파일의 그 항목에서 다시 읽지 않고 나온다
        val readsBefore = after.entryReads
        assertThat(readsBefore).isAtLeast(1)
        val kept = strokesOf(edited)[1]
        assertThat(session.bodies.peek(kept.body)).isNull()
        assertThat(absolute(session.bodies.require(kept.body), kept)).isEqualTo(pointsA2)
        assertThat(after.entryReads).isEqualTo(readsBefore)
        assertThat((session.bodies as BodyOrigins).originOf(added.body))
            .isInstanceOf(com.starpiece.typen.document.BodyOrigin.InMemory::class.java)
        session.close()
    }

    // ============================================================
    // 이름 변경
    // ============================================================

    /** 이름 변경의 다시 쓰기는 옛 본문 · media 항목 바이트를 그대로 옮긴다. */
    @Test
    fun rename_rewritesBodyEntriesByteForByte() = runBlocking {
        val item = seed()
        val pageIds = reopen(item).pages.map { it.id }
        val names = pageIds.map { strokesEntryName(it) } + mediaEntryNames(item)
        val before = entryBytes(item, names)

        assertThat(repository.rename(item.id, "새 이름")).isTrue()

        val after = entryBytes(item, names)
        assertThat(after.keys).isEqualTo(before.keys)
        names.forEach { assertThat(after.getValue(it)).isEqualTo(before.getValue(it)) }
        assertThat(manifestOf(item).displayName).isEqualTo("새 이름")
        thumbnailsIdle()
    }

    /**
     * 이름 변경이 파일을 교체해도 같은 항목을 연 편집 세션은 재결선되지 않고(옛 핸들), 그 세션의 다음 저장은 옛 핸들에서
     * 옮긴 본문과 새 표시명을 쓴다.
     */
    @Test
    fun rename_thenEditorSessionSave_copiesBodiesFromTheOldHandle_andKeepsTheNewName() = runBlocking {
        val item = seed()
        val session = documentRepository.openDocument(item.sourceUri)
        val beforeRename = SessionProbe(session.bodies).container
        assertThat(beforeRename).isNotNull()

        assertThat(repository.rename(item.id, "새 이름")).isTrue()
        assertThat(SessionProbe(session.bodies).container).isSameInstanceAs(beforeRename)

        assertThat(repository.saveDocument(item.id, session.document, session.bodies)).isEqualTo(SaveDocumentOutcome.SAVED)

        assertThat(manifestOf(item).displayName).isEqualTo("새 이름")
        assertSeedBodies(item)
        thumbnailsIdle()
        session.close()
    }

    // ============================================================
    // 저장과 Library PDF 겹침
    // ============================================================

    /**
     * Library PDF 가 페이지 1 원본을 읽은 뒤 멈춘 사이 편집 저장이 페이지 2 획을 다른 내용으로 바꿔 파일을 교체해도,
     * PDF 가 이어 읽은 페이지 2 원본은 교체 전 내용이다(내보내기 세션은 연 파일의 핸들로 읽는다).
     */
    @Test
    fun libraryPdf_overlappingAnEditorSave_readsThePreReplacementContent() = runBlocking {
        val item = seed()
        val session = documentRepository.openDocument(item.sourceUri)

        val export = async(Dispatchers.IO) { repository.exportToPdfStream(item.id, OutputStream.nullOutputStream()) }
        withTimeout(10_000) { pdfExporter.firstPageRead.await() }

        val oldB1 = strokesOf(session.document)[2]
        val replacement = newStroke(session.bodies, "b1", pointsB1Edited)
        val edited = withElementOnPage(withoutElement(session.document, oldB1.id), pageIndex = 1, element = replacement)
        assertThat(repository.saveDocument(item.id, edited, session.bodies)).isEqualTo(SaveDocumentOutcome.SAVED)
        assertThat(strokesOf(reopen(item)).last().let { absolute(requireFresh(item, it), it) }).isEqualTo(pointsB1Edited)

        pdfExporter.release.complete(Unit)
        assertThat(withTimeout(10_000) { export.await() }).isTrue()
        assertThat(pdfExporter.secondPagePoints).isEqualTo(pointsB1)
        thumbnailsIdle()
        session.close()
    }

    // ============================================================
    // 복구 기록 · 복구 세션
    // ============================================================

    /** 메모리에 원본이 없는 편집 세션의 복구 기록은 원본을 컨테이너에서 옮겨 쓴다. */
    @Test
    fun recoveryRecord_fromALazySession_copiesBodiesFromTheContainer() = runBlocking {
        val item = seed()
        val session = documentRepository.openDocument(item.sourceUri)

        recoveryStore.record(item.id, session.document, session.bodies, failedAt = 1L, reason = REASON)

        assertRecoveredBodies(item.id)
        session.close()
    }

    /** 항목 파일이 지워진 뒤에도 그 파일을 연 세션의 복구 기록은 열린 핸들에서 원본을 옮겨 쓴다. */
    @Test
    fun recoveryRecord_afterTheItemFileIsDeleted_copiesFromTheOpenHandle() = runBlocking {
        val item = seed()
        val session = documentRepository.openDocument(item.sourceUri)
        thumbnailsIdle()
        assertThat(repository.delete(item.id)).isTrue()
        assertThat(File(item.sourceUri).exists()).isFalse()

        recoveryStore.record(item.id, session.document, session.bodies, failedAt = 1L, reason = REASON)

        assertRecoveredBodies(item.id)
        session.close()
    }

    /** 복구 세션(출처 = payload)의 다음 기록이 자기 payload 를 교체해도 그 세션은 옛 핸들로 원본을 읽는다. */
    @Test
    fun recoverySession_reRecordReplacesItsOwnPayload_andTheSessionStillReads() = runBlocking {
        val item = seed()
        val editor = documentRepository.openDocument(item.sourceUri)
        recoveryStore.record(item.id, editor.document, editor.bodies, failedAt = 1L, reason = REASON)
        editor.close()
        val recovered = serializer.openForRecovery(payloadFile(item.id))
        val b1 = strokesOf(recovered.document)[2]
        assertThat(recovered.bodies.peek(b1.body)).isNull()

        recoveryStore.record(item.id, recovered.document, recovered.bodies, failedAt = 2L, reason = REASON)

        assertThat(absolute(recovered.bodies.require(b1.body), b1)).isEqualTo(pointsB1)
        assertRecoveredBodies(item.id)
        recovered.close()
    }

    /**
     * 복구 읽기가 payload 를 연 뒤 호출자 취소로 그 결과가 버려지면(돌려줄 값을 받을 쪽이 없다) 연 payload 세션을 닫는다 —
     * 열린 컨테이너 핸들을 남기지 않는다.
     */
    @Test
    fun recoveryRead_cancelledAfterOpening_closesTheOpenedPayload() = runBlocking {
        assertCancelledRecoveryReadCloses(cancelOnRead = 1)
    }

    /** 검증 뒤 돌려줄 세션을 다시 연 직후 취소돼도 그 세션을 닫는다(두 번째 열기). */
    @Test
    fun recoveryRead_cancelledAfterReopeningForReturn_closesThatSession() = runBlocking {
        assertCancelledRecoveryReadCloses(cancelOnRead = 2)
    }

    /** 복구 읽기의 [cancelOnRead] 번째 payload 열기 직후 호출자를 취소하면 그 열기의 세션이 닫힌다. */
    private suspend fun assertCancelledRecoveryReadCloses(cancelOnRead: Int) = kotlinx.coroutines.coroutineScope {
        val item = seed()
        val editor = documentRepository.openDocument(item.sourceUri)
        recoveryStore.record(item.id, editor.document, editor.bodies, failedAt = 1L, reason = REASON)
        editor.close()
        val opened = AtomicReference<OpenedDocument>()
        val reading = AtomicReference<Job>()
        val reads = java.util.concurrent.atomic.AtomicInteger()
        val cancelling = object : FileManager by fileManager {
            override suspend fun <T> readFile(path: String, reader: (File) -> T): T =
                fileManager.readFile(path) { file ->
                    reader(file).also {
                        if (reads.incrementAndGet() == cancelOnRead) {
                            opened.set(it as OpenedDocument)
                            reading.get().cancel()
                        }
                    }
                }
        }
        val store = recoveryStoreOn(cancelling)

        val job = launch(Dispatchers.IO, start = CoroutineStart.LAZY) { store.readDocument(item.id) }
        reading.set(job)
        job.start()
        job.join()

        assertThat(job.isCancelled).isTrue()
        assertThat(reads.get()).isEqualTo(cancelOnRead)
        assertThat(SessionProbe(opened.get().bodies).isOpen).isFalse()
    }

    /** 복구 읽기는 본문 항목까지 검증하되 원본을 메모리에 올리지 않고 돌려준다 — 무엇을 올릴지는 받는 쪽이 정한다. */
    @Test
    fun recoveryRead_verifiesBodies_butReturnsTheSessionWithoutResidentBodies() = runBlocking {
        val item = seed()
        val editor = documentRepository.openDocument(item.sourceUri)
        recoveryStore.record(item.id, editor.document, editor.bodies, failedAt = 1L, reason = REASON)
        editor.close()

        val recovered = recoveryStore.readDocument(item.id)!!

        val strokes = strokesOf(recovered.document)
        strokes.forEach { assertThat(recovered.bodies.peek(it.body)).isNull() }
        assertThat(strokes.map { absolute(recovered.bodies.require(it.body), it) }).containsExactly(pointsA1, pointsA2, pointsB1).inOrder()
        recovered.close()
    }

    /** 본문 항목 하나가 손상된 payload 는 열기(구조)가 성공해도 손상이다 — 저장소가 소거하고 `null` 을 돌려준다. */
    @Test
    fun recoveryRead_corruptBodyEntry_cullsThePayloadAndReturnsNull() = runBlocking {
        val item = seed()
        val editor = documentRepository.openDocument(item.sourceUri)
        recoveryStore.record(item.id, editor.document, editor.bodies, failedAt = 1L, reason = REASON)
        val pageB = editor.document.pages[1].id
        editor.close()
        corruptEntryInPlace(payloadFile(item.id), strokesEntryName(pageB))

        assertThat(recoveryStore.readDocument(item.id)).isNull()
        assertThat(payloadFile(item.id).exists()).isFalse()
    }

    /** 복구 세션의 첫 편집 저장은 본 파일로 재결선한다 — payload 를 지운 뒤에도 원본을 읽는다. */
    @Test
    fun recoverySession_firstSaveRebindsToTheMainFile_soThePayloadCanBeDeleted() = runBlocking {
        val item = seed()
        val editor = documentRepository.openDocument(item.sourceUri)
        recoveryStore.record(item.id, editor.document, editor.bodies, failedAt = 1L, reason = REASON)
        editor.close()
        val recovered = serializer.openForRecovery(payloadFile(item.id))

        assertThat(repository.saveDocument(item.id, recovered.document, recovered.bodies)).isEqualTo(SaveDocumentOutcome.SAVED)
        assertThat(containerFile(recovered)).isEqualTo(File(item.sourceUri))
        recoveryStore.clear(item.id)
        assertThat(payloadFile(item.id).exists()).isFalse()

        val b1 = strokesOf(recovered.document)[2]
        assertThat(absolute(recovered.bodies.require(b1.body), b1)).isEqualTo(pointsB1)
        thumbnailsIdle()
        recovered.close()
    }

    // ============================================================
    // 썸네일 생성의 보유
    // ============================================================

    /** 편집 저장 뒤 썸네일 생성은 자기 보유로 읽고(저장한 쪽이 먼저 닫아도), 생성이 끝나면 놓아 세션이 닫힌다. */
    @Test
    fun saveThumbnail_holdsTheSessionUntilGenerationEnds() = runBlocking {
        val item = seed()
        val session = documentRepository.openDocument(item.sourceUri)
        thumbnailGenerator.gate = CompletableDeferred()

        repository.saveDocument(item.id, session.document, session.bodies)
        withTimeout(10_000) { thumbnailGenerator.entered.await() }
        session.close()
        val probe = SessionProbe(session.bodies)
        assertThat(probe.isOpen).isTrue()

        thumbnailGenerator.gate!!.complete(Unit)
        thumbnailsIdle()
        assertThat(thumbnailGenerator.firstStrokePoints.last()).isEqualTo(pointsA1)
        assertThat(probe.isOpen).isFalse()
    }

    /** 썸네일 생성이 실패로 끝나도 보유를 놓는다. */
    @Test
    fun saveThumbnail_failedGeneration_stillReleasesTheHold() = runBlocking {
        val item = seed()
        val session = documentRepository.openDocument(item.sourceUri)
        thumbnailGenerator.succeed = false

        repository.saveDocument(item.id, session.document, session.bodies)
        thumbnailsIdle()
        session.close()

        assertThat(SessionProbe(session.bodies).isOpen).isFalse()
    }

    /**
     * 앱 수명 범위가 이미 취소돼 썸네일 생성이 한 번도 돌지 않아도 넘겨받은 보유를 놓는다. 저장소 전체는 취소된 범위에서
     * 초기 적재부터 돌지 않으므로 썸네일 수명 부품을 직접 쓴다.
     */
    @Test
    fun thumbnailLaunch_onACancelledScope_neverRuns_butReleasesTheHold() = runBlocking {
        val item = seed()
        val cancelled = CoroutineScope(SupervisorJob() + Dispatchers.IO).apply { cancel() }
        val lifecycle = LibraryThumbnailLifecycle(
            applicationScope = cancelled,
            generator = thumbnailGenerator,
            cacheDir = ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir,
            dispatcher = Dispatchers.IO,
            documentRepository = documentRepository,
            fileManager = testFileManager(ApplicationProvider.getApplicationContext()),
            sourcePathOf = { item.sourceUri },
            commitGenerated = { true },
            logger = NoOpLogger,
        )
        val session = documentRepository.openDocument(item.sourceUri)
        val generated = thumbnailGenerator.firstStrokePoints.size

        lifecycle.launch(item.id, session.document, session.bodies.share()).join()
        session.close()

        assertThat(thumbnailGenerator.firstStrokePoints.size).isEqualTo(generated)
        assertThat(SessionProbe(session.bodies).isOpen).isFalse()
    }

    /**
     * 썸네일 파일의 원자 교체가 실패하면 수명 부품이 그 실패를 흡수한다 — 생성 작업은 앱 수명 범위에서 돌고 그 범위에는 예외
     * 처리기가 없어, 새는 예외는 앱을 끝낸다. 파일 연산은 교체 실패를 [FileOperationException] 으로 알린다.
     *
     * 대조: 같은 조립에서 교체가 성공하면 항목 반영(`commitGenerated`)이 한 번 불린다 — 실패 갈래에서는 불리지 않는다.
     */
    @Test
    fun thumbnailReplaceFailure_isAbsorbedAndNotCommitted() = runBlocking<Unit> {
        val item = seed()
        val uncaught = CopyOnWriteArrayList<Throwable>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, e -> uncaught += e })
        val realFiles = testFileManager(ApplicationProvider.getApplicationContext())
        fun lifecycleWith(failMove: Boolean, commits: CopyOnWriteArrayList<String>) = LibraryThumbnailLifecycle(
            applicationScope = scope,
            generator = thumbnailGenerator,
            cacheDir = ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir,
            dispatcher = Dispatchers.IO,
            documentRepository = documentRepository,
            fileManager = object : FileManager by realFiles {
                override suspend fun moveReplacing(src: File, dst: File) {
                    if (failMove) throw FileOperationException.Failed("move refused") else realFiles.moveReplacing(src, dst)
                }
            },
            sourcePathOf = { item.sourceUri },
            commitGenerated = { id -> commits += id; true },
            logger = NoOpLogger,
        )

        val failedCommits = CopyOnWriteArrayList<String>()
        val session = documentRepository.openDocument(item.sourceUri)
        lifecycleWith(failMove = true, commits = failedCommits).launch(item.id, session.document, session.bodies.share()).join()
        val okCommits = CopyOnWriteArrayList<String>()
        lifecycleWith(failMove = false, commits = okCommits).launch(item.id, session.document, session.bodies.share()).join()
        session.close()
        scope.cancel()

        assertThat(uncaught).isEmpty()
        assertThat(failedCommits).isEmpty()
        assertThat(okCommits).containsExactly(item.id)
    }

    /** Import 는 스테이징을 연 세션의 보유를 썸네일에 넘기고(스테이징 파일을 지운 뒤에도 생성이 원본을 읽는다), 생성이 끝나면 닫힌다. */
    @Test
    fun importThumbnail_readsFromTheStagingSession_andClosesIt() = runBlocking {
        val item = seed()
        val bytes = File(item.sourceUri).readBytes()
        documentRepository.opened.clear()
        thumbnailGenerator.gate = CompletableDeferred()

        val imported = bytes.inputStream().use { repository.importFromStream(it, displayName = "가져옴") }
        withTimeout(10_000) { thumbnailGenerator.entered.await() }
        val staging = documentRepository.opened.single()
        assertThat(File(containerFile(staging)!!.path).exists()).isFalse()

        // 단발 연산으로 열었다 — 선검증으로 전 원본을 읽었어도 메모리에 남지 않는다
        strokesOf(staging.document).forEach { assertThat(staging.bodies.peek(it.body)).isNull() }

        thumbnailGenerator.gate!!.complete(Unit)
        thumbnailsIdle()
        assertThat(thumbnailGenerator.firstStrokePoints.last()).isEqualTo(pointsA1)
        assertThat(SessionProbe(staging.bodies).isOpen).isFalse()
        assertSeedBodies(imported)
    }

    // ============================================================
    // Import — 본문 선검증 실패 분류 · 판 무관 다시 쓰기
    // ============================================================

    /**
     * 본문 항목 하나가 manifest 체크섬과 맞지 않는 3.x 판 파일 — Import 는 본문 선검증에서 손상으로 거부하고(문서 예외 — 손상 문구),
     * 목록 · 라이브러리 디렉터리는 그대로다. 입력은 ZIP 수준으로는 정상이라(CRC 를 바뀐 바이트로 다시 계산) ZIP 검사 게이트를
     * 통과한다 — 거부가 본문 선검증에서 일어났음을 확인하는 leg.
     */
    @Test
    fun importOfACorruptBodyEntry_isRejectedAsCorrupted_andTheLibraryIsUnchanged() = runBlocking {
        val item = seed()
        val external = externalCopyOf(item, "corrupt-body")
        val strokesEntry = ZipFile(external).use { zip -> zip.entries().toList().map { it.name }.first { it.endsWith("/strokes") } }
        corruptEntryInPlace(external, strokesEntry)
        DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(external)
        val itemsBefore = repository.observeAll().first()
        val filesBefore = baseDir.listFiles { f -> f.name.endsWith(".typen") }!!.map { it.name }.toSet()

        var thrown: Throwable? = null
        try {
            external.inputStream().use { repository.importFromStream(it, displayName = "손상") }
        } catch (e: Throwable) {
            thrown = e
        }

        assertThat(thrown).isInstanceOf(CorruptedContainerException::class.java)
        // 본문 선검증의 실패 분류를 지났다 — 본문 저장소가 원본을 얻지 못한 예외가 원인 사슬에 있다(코루틴 경계의 예외 복사가 한
        // 겹을 더할 수 있어 사슬 전체에서 찾는다)
        assertThat(generateSequence(thrown) { it.cause }.any { it is BodyUnavailableException }).isTrue()
        assertThat(repository.observeAll().first()).isEqualTo(itemsBefore)
        assertThat(baseDir.listFiles { f -> f.name.endsWith(".typen") }!!.map { it.name }.toSet()).isEqualTo(filesBefore)
    }

    /** 2.x 파일을 가져오면 라이브러리 파일은 현행 형식(4.1)으로 다시 쓰이고 manifest 표시명은 항목 표시명이며, 획 원본은 그대로다. */
    @Test
    fun importOfA2xFile_isRewrittenAsCurrentFormat_withTheItemNameAndTheSameBodies() = runBlocking {
        val bodies = MemoryBodyStore()
        val stroke = strokeOf(bodies, "legacy", pointsA1)
        val document = Document(id = DocumentId.generate(), pages = listOf(page(createPermanentPage("legacy page"), listOf(stroke))))
        val bytes = Typen27TestWriter.write(document, bodies)

        val imported = bytes.inputStream().use { repository.importFromStream(it, displayName = "옛 판") }
        thumbnailsIdle()

        val manifest = manifestOf(imported)
        assertThat(manifest.formatVersion.toString()).isEqualTo("4.1")
        assertThat(manifest.displayName).isEqualTo("옛 판")
        assertThat(absolute(requireFresh(imported, stroke), stroke)).isEqualTo(pointsA1)
    }

    /**
     * 3.0 파일도 다시 써서 등재한다 — manifest 에 없는 항목은 라이브러리 파일에 들어가지 않고, manifest 표시명은 항목 표시명이며,
     * 원본은 옮겨 쓴 그대로다.
     */
    @Test
    fun importOfA30File_isRewritten_droppingUnlistedEntries_andWritingTheItemName() = runBlocking {
        val item = seed()
        val external = externalCopyOf(item, "unlisted-entry")
        appendEntry(external, "extra.bin", byteArrayOf(1, 2, 3, 4))

        val imported = external.inputStream().use { repository.importFromStream(it, displayName = "SAF 이름") }
        thumbnailsIdle()

        val names = ZipFile(File(imported.sourceUri)).use { zip -> zip.entries().toList().map { it.name } }
        assertThat(names).doesNotContain("extra.bin")
        assertThat(manifestOf(imported).displayName).isEqualTo("SAF 이름")
        assertSeedBodies(imported)
    }

    /** 원점 기준 좌표가 Int 를 넘는 획을 담은 2.x 파일은 열기에서 손상으로 거부되고 목록은 그대로다. */
    @Test
    fun importOfA2xFileWithAStrokeBeyondTheLodRange_isRejected_andTheLibraryIsUnchanged() = runBlocking {
        val bodies = MemoryBodyStore()
        val stroke = strokeOf(bodies, "wide", pointsA1)
        val document = Document(id = DocumentId.generate(), pages = listOf(page(createPermanentPage("wide page"), listOf(stroke))))
        val bytes = withStrokeBeyondLodRange(Typen27TestWriter.write(document, bodies))
        repository.get("load-barrier")
        val itemsBefore = repository.observeAll().first()

        var thrown: Throwable? = null
        try {
            bytes.inputStream().use { repository.importFromStream(it, displayName = "넓은 획") }
        } catch (e: Throwable) {
            thrown = e
        }

        assertThat(thrown).isInstanceOf(DeserializationException::class.java)
        assertThat(repository.observeAll().first()).isEqualTo(itemsBefore)
    }

    /** 표시 계층의 썸네일 확보가 연 문서는 생성이 끝나면 닫힌다(연 쪽 · 생성 쪽 보유 모두). */
    @Test
    fun ensureThumbnail_closesTheOpenedDocumentAfterGeneration() = runBlocking {
        val item = seed()
        thumbnailsIdle()
        thumbnailGenerator.outputs.forEach { it.parentFile?.deleteRecursively() }
        documentRepository.opened.clear()

        assertThat(repository.ensureThumbnail(item.id)).isNotNull()

        val opened = documentRepository.opened.single()
        assertThat(SessionProbe(opened.bodies).isOpen).isFalse()
        assertThat(thumbnailGenerator.firstStrokePoints.last()).isEqualTo(pointsA1)
    }

    // ============================================================
    // 픽스처
    // ============================================================

    /** 3.0 항목 하나 — 페이지 A(획 a1 · a2 · 사진), 페이지 B(획 b1). 썸네일 생성이 끝난 상태로 돌려준다. */
    private suspend fun seed(): LibraryItem {
        val item = repository.createDocument("시드")
        val bodies = MemoryBodyStore()
        val photo = BodyKey.newMedia(MediaFormat.JPEG).also { bodies.pin(it, MediaBody(MediaBytes(photoBytes))) }
        val pageA = page(
            createPermanentPage("page a"),
            listOf(
                strokeOf(bodies, "a1", pointsA1),
                strokeOf(bodies, "a2", pointsA2),
                ImageElement(ElementId("photo"), RectEMU(Emu(0), Emu(0), Emu(1_000), Emu(1_000)), 1, photo, "image/jpeg", ImageLod.Undecodable),
            ),
        )
        val pageB = page(createPermanentPage("page b"), listOf(strokeOf(bodies, "b1", pointsB1)))
        val document = Document(id = DocumentId.generate(), pages = listOf(pageA, pageB))
        assertThat(repository.saveDocument(item.id, document, bodies)).isEqualTo(SaveDocumentOutcome.SAVED)
        thumbnailsIdle()
        return repository.get(item.id)!!
    }

    private fun strokeOf(bodies: BodyStore, id: String, points: List<StrokePoint>): StrokeElement {
        val bounds = RectEMU(Emu(points.minOf { it.x.value }), Emu(points.minOf { it.y.value }), Emu(points.maxOf { it.x.value } + 1), Emu(points.maxOf { it.y.value } + 1))
        val body = StrokeBody.fromAbsolute(points, StrokeElement.originOf(bounds))
        val key = BodyKey.newStroke()
        bodies.pin(key, body)
        return StrokeElement(ElementId(id), bounds, 2, PenType.PEN, 0xFF000000.toInt(), Pt(3f), key, ArrayStrokeLod.of(body))
    }

    private fun newStroke(bodies: BodyStore, id: String, points: List<StrokePoint>) = strokeOf(bodies, id, points)

    private fun page(base: PermanentPage, overlays: List<PageElement>) =
        PermanentPage(id = base.id, pageSettings = base.pageSettings, overlays = overlays, flow = base.flow)

    private fun withoutElement(document: Document, id: ElementId) = Document(
        id = document.id,
        pages = document.pages.map { p -> page(p as PermanentPage, p.overlays.filterNot { it.id == id }) },
        metadata = document.metadata,
    )

    private fun withElementOnPage(document: Document, pageIndex: Int, element: PageElement) = Document(
        id = document.id,
        pages = document.pages.mapIndexed { i, p ->
            if (i == pageIndex) page(p as PermanentPage, p.overlays + element) else p
        },
        metadata = document.metadata,
    )

    private fun strokesOf(document: Document) = document.pages.flatMap { it.overlays }.filterIsInstance<StrokeElement>()

    private fun absolute(body: StrokeBody, stroke: StrokeElement): List<StrokePoint> {
        val source = body.pointSource(stroke.origin)
        return body.points.mapIndexed { i, p -> p.copy(x = source.xEmu(i), y = source.yEmu(i)) }
    }

    /** [item] 파일을 새 세션으로 연 문서(원본은 읽지 않는다). */
    private fun reopen(item: LibraryItem): Document =
        serializer.open(File(item.sourceUri), com.starpiece.typen.document.OpenMode.EDIT).use { it.document }

    private suspend fun requireFresh(item: LibraryItem, stroke: StrokeElement): StrokeBody =
        serializer.open(File(item.sourceUri), com.starpiece.typen.document.OpenMode.EDIT).use { opened ->
            opened.bodies.require(strokesOf(opened.document).single { it.id == stroke.id }.body)
        }

    /** [item] 파일의 획 · 이미지 원본이 시드 리터럴과 같다 — 새 세션의 `require` 로(먼저 `peek` null). */
    private suspend fun assertSeedBodies(item: LibraryItem) {
        serializer.open(File(item.sourceUri), com.starpiece.typen.document.OpenMode.EDIT).use { opened ->
            assertBodies(opened)
        }
    }

    /** 복구 payload 의 원본이 시드 리터럴과 같다. */
    private suspend fun assertRecoveredBodies(itemId: String) {
        serializer.openForRecovery(payloadFile(itemId)).use { assertBodies(it) }
    }

    private suspend fun assertBodies(opened: OpenedDocument) {
        val strokes = strokesOf(opened.document)
        strokes.forEach { assertThat(opened.bodies.peek(it.body)).isNull() }
        assertThat(strokes.map { absolute(opened.bodies.require(it.body), it) }).containsExactly(pointsA1, pointsA2, pointsB1).inOrder()
        val image = opened.document.pages.flatMap { it.overlays }.filterIsInstance<ImageElement>().single()
        assertThat(opened.bodies.require(image.body).bytes.contentEquals(MediaBytes(photoBytes))).isTrue()
    }

    private fun containerFile(opened: OpenedDocument): File? = SessionProbe(opened.bodies).file

    private fun payloadFile(itemId: String) =
        File(File(testLibraryFiles().getDefaultDirectory(), "recovery"), "$itemId.typen.recovery")

    private fun mediaEntryNames(item: LibraryItem): List<String> =
        ZipFile(File(item.sourceUri)).use { zip -> zip.entries().toList().map { it.name }.filter { it.startsWith("media/") } }

    private fun entryBytes(item: LibraryItem, names: List<String>): Map<String, List<Byte>> =
        ZipFile(File(item.sourceUri)).use { zip ->
            names.associateWith { name -> zip.getInputStream(zip.getEntry(name)).use { it.readBytes().toList() } }
        }

    private fun manifestOf(item: LibraryItem): TypenManifest = ZipFile(File(item.sourceUri)).use { zip ->
        val bytes = zip.getInputStream(zip.getEntry(TypenFormat.MANIFEST_ENTRY_NAME)).use { it.readBytes() }
        TypenDocumentSerializer.createDefaultJson().decodeFromString(TypenManifest.serializer(), bytes.decodeToString())
    }

    /** [file] 의 [entryName] 항목 마지막 바이트를 뒤집어 다시 쓴다 — ZIP CRC 는 맞추고 manifest 체크섬(SHA-256)만 어긋난다. */
    private fun corruptEntryInPlace(file: File, entryName: String) {
        val entries = readEntries(file).map { (name, method, bytes) ->
            if (name == entryName) bytes[bytes.size - 1] = (bytes[bytes.size - 1].toInt() xor 0x01).toByte()
            Triple(name, method, bytes)
        }
        writeEntries(file, entries)
    }

    /** [item] 파일을 cacheDir 아래 외부 파일로 복사한다. */
    private fun externalCopyOf(item: LibraryItem, label: String): File {
        val dir = File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "external-$label").apply { mkdirs() }
        return File(item.sourceUri).copyTo(File(dir, "$label.typen"), overwrite = true)
    }

    /** [file] 의 항목을 그대로 옮겨 쓰고 끝에 [name] 항목([bytes], DEFLATED)을 하나 더한다. */
    private fun appendEntry(file: File, name: String, bytes: ByteArray) {
        val entries = readEntries(file) + Triple(name, java.util.zip.ZipEntry.DEFLATED, bytes)
        writeEntries(file, entries)
    }

    /**
     * 2.7 바이트 [bytes] 의 첫 획을 원점 기준 x 가 Int 를 넘는 획(bounds 0 ~ 2147483648, 점 x 0 · 2147483648)으로 바꾸고 manifest
     * 체크섬을 맞춘 2.7 바이트 — ZIP · 체크섬은 정상이고 획 좌표만 LOD 범위 밖이다.
     */
    private fun withStrokeBeyondLodRange(bytes: ByteArray): ByteArray {
        val source = File.createTempFile("wide-", ".typen").apply { writeBytes(bytes); deleteOnExit() }
        val entries = readEntries(source).toMutableList()
        val json = TypenDocumentSerializer.createDefaultJson()
        val documentIndex = entries.indexOfFirst { it.first == TypenFormat.DOCUMENT_ENTRY_NAME }
        val root = json.parseToJsonElement(entries[documentIndex].third.decodeToString()).jsonObject
        val page = root.getValue("pages").jsonArray[0].jsonObject
        val wide = buildJsonObject {
            page.getValue("overlays").jsonArray[0].jsonObject.forEach { (k, v) -> put(k, v) }
            put("bounds", json.parseToJsonElement("""{"left":0,"top":0,"right":2147483648,"bottom":10}"""))
            put(
                "points",
                json.parseToJsonElement(
                    """[{"x":0,"y":0,"pressure":0.5,"timestamp":0},{"x":2147483648,"y":10,"pressure":0.5,"timestamp":8}]"""
                ),
            )
        }
        val newPage = buildJsonObject {
            page.forEach { (k, v) -> put(k, v) }
            put("overlays", JsonArray(listOf(wide)))
        }
        val newRoot = buildJsonObject {
            root.forEach { (k, v) -> put(k, v) }
            put("pages", JsonArray(listOf(newPage) + root.getValue("pages").jsonArray.drop(1)))
        }
        val documentBytes = json.encodeToString(JsonObject.serializer(), newRoot).toByteArray(Charsets.UTF_8)
        entries[documentIndex] = Triple(TypenFormat.DOCUMENT_ENTRY_NAME, entries[documentIndex].second, documentBytes)
        val manifestIndex = entries.indexOfFirst { it.first == TypenFormat.MANIFEST_ENTRY_NAME }
        val manifest = json.decodeFromString(TypenManifest.serializer(), entries[manifestIndex].third.decodeToString())
        val fixed = manifest.copy(
            parts = manifest.parts.map {
                if (it.name == TypenFormat.DOCUMENT_ENTRY_NAME) it.copy(checksum = entryChecksum(documentBytes)) else it
            }
        )
        entries[manifestIndex] = Triple(
            TypenFormat.MANIFEST_ENTRY_NAME,
            entries[manifestIndex].second,
            json.encodeToString(TypenManifest.serializer(), fixed).toByteArray(Charsets.UTF_8),
        )
        writeEntries(source, entries)
        return source.readBytes()
    }

    private fun readEntries(file: File): List<Triple<String, Int, ByteArray>> = ZipFile(file).use { zip ->
        zip.entries().toList().map { entry -> Triple(entry.name, entry.method, zip.getInputStream(entry).use { it.readBytes() }) }
    }

    private fun writeEntries(file: File, entries: List<Triple<String, Int, ByteArray>>) {
        java.util.zip.ZipOutputStream(file.outputStream()).use { zout ->
            for ((name, method, bytes) in entries) {
                zout.putNextEntry(
                    java.util.zip.ZipEntry(name).apply {
                        this.method = method
                        if (method == java.util.zip.ZipEntry.STORED) {
                            size = bytes.size.toLong()
                            compressedSize = bytes.size.toLong()
                            crc = java.util.zip.CRC32().apply { update(bytes) }.value
                        }
                    }
                )
                zout.write(bytes)
                zout.closeEntry()
            }
        }
    }

    private suspend fun thumbnailsIdle() = repository.awaitThumbnailIdle()

    private fun recoveryStoreOn(files: FileManager) = SidecarRecoverySnapshotStore(
        fileManager = files,
        serializer = serializer,
        json = recoveryJson,
        baseDirProvider = { baseDir },
        mainFileNameProvider = testLibraryFiles()::generateLibraryFileName,
    )

    private fun repositoryOn(scope: CoroutineScope, json: Json, baseDir: File) = LocalLibraryRepository(
        fileManager = fileManager,
        libraryFiles = testLibraryFiles(),
        failureClassifier = AndroidStorageFailureClassifier(),
        documentRepository = documentRepository,
        indexStore = LibraryIndexStore(fileManager = fileManager, json = json, manifestJson = json, baseDirProvider = { baseDir }),
        applicationScope = scope,
        thumbnailGenerator = thumbnailGenerator,
        cacheDir = ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir,
        defaultFileNameGenerator = DefaultFileNameGeneratorImpl(),
        pdfExporter = pdfExporter,
        saveFailureStore = NoOpSaveFailureStore,
        recoverySnapshotStore = recoveryStore,
        viewportAnchorStore = InMemoryViewportAnchorStore(),
        pageFlowAxisStore = InMemoryPageFlowAxisStore(),
        formatDetector = DefaultFormatDetector(),
        importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
    )

    /** 실 문서 저장소 — 연 문서를 기록한다. */
    private class CapturingDocumentRepository(private val delegate: DocumentRepository) : DocumentRepository by delegate {
        val opened = CopyOnWriteArrayList<OpenedDocument>()
        override suspend fun openDocument(path: String): OpenedDocument = delegate.openDocument(path).also { opened += it }
        override suspend fun openForOperation(path: String): OpenedDocument = delegate.openForOperation(path).also { opened += it }
    }

    /** 첫 페이지 첫 획의 원본을 읽어 기록하는 썸네일 생성기 — [gate] 가 있으면 읽기 전에 멈춘다. */
    private inner class RecordingThumbnailGenerator : ThumbnailGenerator {
        @Volatile var gate: CompletableDeferred<Unit>? = null
        @Volatile var succeed = true
        val entered = CompletableDeferred<Unit>()
        val firstStrokePoints = CopyOnWriteArrayList<List<StrokePoint>>()
        val outputs = CopyOnWriteArrayList<File>()

        override suspend fun generate(document: Document, bodies: BodyLookup, outputFile: File): Boolean {
            entered.complete(Unit)
            gate?.await()
            val first = document.pages.first().overlays.filterIsInstance<StrokeElement>().firstOrNull() ?: return succeed.also {
                if (it) writeOutput(outputFile)
            }
            val body = try {
                bodies.require(first.body)
            } catch (e: BodyUnavailableException) {
                return false
            }
            firstStrokePoints += absolute(body, first)
            if (succeed) writeOutput(outputFile)
            return succeed
        }

        private fun writeOutput(outputFile: File) {
            outputFile.parentFile?.mkdirs()
            outputFile.writeBytes(byteArrayOf(0x52, 0x49, 0x46, 0x46))
            outputs += outputFile
        }
    }

    /** 페이지 1 첫 획을 읽은 뒤 [release] 까지 멈추고, 이어 페이지 2 첫 획을 읽어 기록하는 PDF 내보내기. */
    private inner class GatedPdfExporter : PdfExporter {
        val firstPageRead = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        @Volatile var secondPagePoints: List<StrokePoint>? = null

        override suspend fun export(document: Document, bodies: BodyLookup, output: OutputStream): Result<Unit> {
            val first = document.pages[0].overlays.filterIsInstance<StrokeElement>().first()
            bodies.require(first.body)
            firstPageRead.complete(Unit)
            release.await()
            val second = document.pages[1].overlays.filterIsInstance<StrokeElement>().first()
            secondPagePoints = absolute(bodies.require(second.body), second)
            return Result.success(Unit)
        }
    }

    private companion object {
        val REASON = SaveFailureReason(SaveFailureKind.INTERNAL, "test")
    }
}
