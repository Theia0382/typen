package com.starpiece.typen.data.library

import com.starpiece.typen.core.document.body.BodyOrigins
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.files.adapter.local.LocalFileManager
import com.starpiece.typen.core.storage.serializer.typen.TypenDocumentSerializer
import com.starpiece.typen.core.storage.testing.deserializeDocument
import com.starpiece.typen.core.storage.testing.serialize
import com.starpiece.typen.core.storage.testing.testTypenSerializer
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.data.library.index.LibraryIndexStore
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.PageSettings
import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.document.model.ParagraphFormat
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.RunId
import com.starpiece.typen.core.document.model.TextFlow
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.core.document.repository.DocumentRepository
import com.starpiece.typen.domain.export.PdfExporter
import com.starpiece.typen.domain.library.fixtures.InMemoryPageFlowAxisStore
import com.starpiece.typen.domain.library.fixtures.InMemoryViewportAnchorStore
import com.starpiece.typen.domain.library.naming.DefaultFileNameGeneratorImpl
import com.starpiece.typen.domain.library.repository.NoOpRecoverySnapshotStore
import com.starpiece.typen.domain.library.repository.NoOpSaveFailureStore
import com.starpiece.typen.domain.library.thumbnail.ThumbnailGenerator
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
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
import com.starpiece.typen.core.document.body.BodyLookup
import com.starpiece.typen.core.document.repository.OpenedDocument
import com.starpiece.typen.core.document.testing.TestBodies
import com.starpiece.typen.files.adapter.local.AndroidStorageFailureClassifier
import com.starpiece.typen.testing.testFileManager
import com.starpiece.typen.testing.testLibraryFiles
import com.starpiece.typen.core.storage.serializer.typen.ContainerCodecs
import com.starpiece.typen.core.storage.serializer.typen.DefaultFormatDetector
import com.starpiece.typen.core.storage.serializer.typen.DefaultTypenImportInspector

/**
 * 편집 저장과 Library 변경 연산(삭제 · 이름 변경)이 같은 항목에서 겹치지 않는다 — 편집 저장의 조회 · 본문 쓰기 ·
 * 항목 반영이 저장소 잠금 한 구간이다(ADR-0212).
 *
 * 문서 저장소 대역이 편집 저장의 본문 쓰기를 게이트에서 붙잡은 사이에 다른 연산을 시작한다. 그 연산이 본문
 * 파일에 닿는 지점(삭제의 파일 삭제 · 이름 변경의 본문 로드)에 신호를 두고, 신호가 짧은 관측 창 안에 오는지로
 * 겹침 여부를 본다 — 겹치면(직렬화가 없으면) 신호가 오고, 직렬화되면 잠금 대기로 오지 않는다. 그 뒤 게이트를
 * 풀어 두 연산을 끝까지 돌리고 최종 파일 상태를 단언한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class LocalLibraryRepositorySaveSerializationTest : BaseTest() {

    private companion object {
        const val OLD_NAME = "옛 이름"
        const val NEW_NAME = "새 이름"
        const val EDITED_TEXT = "편집본 본문"

        /** 겹침을 관측하는 창 — 직렬화가 없으면 삭제 · 로드가 이 안에 바로 닿는다. */
        const val OVERLAP_WINDOW_MS = 1_000L

        /** 연산 완료 상한 — 교착이면 이 안에 끝나지 않는다. */
        const val COMPLETION_LIMIT_MS = 10_000L
    }

    private lateinit var fileManager: LocalFileManager
    private lateinit var baseDir: File
    private lateinit var repository: LocalLibraryRepository
    private lateinit var applicationScope: CoroutineScope
    private lateinit var documents: GatedDocumentRepository

    private val typenSerializer = testTypenSerializer()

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
        documents = GatedDocumentRepository(typenSerializer)
        applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        repository = LocalLibraryRepository(
            fileManager = fileManager,
            libraryFiles = testLibraryFiles(),
            failureClassifier = AndroidStorageFailureClassifier(),
            documentRepository = documents,
            indexStore = indexStore,
            applicationScope = applicationScope,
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
            applicationScope.cancel()
            File(baseDir.path).deleteRecursively()
        } catch (e: Exception) {
            // 정리 실패는 무시
        }
    }

    /**
     * 편집 저장의 본문 쓰기 도중 시작한 삭제는 그 저장이 끝난 뒤에 본문을 지운다 — 삭제한 문서의 본문
     * 파일이 남지 않는다(남으면 다음 로드가 orphan 으로 흡수해 삭제한 문서가 목록에 돌아온다).
     */
    @Test
    fun deleteDuringEditSave_waitsForSave_leavesNoBodyFile() = runBlocking {
        val item = repository.createDocument(displayName = OLD_NAME)
        val bodyFile = File(item.sourceUri)
        documents.gateEditSaves()

        val save = async(Dispatchers.Default) { repository.saveDocument(item.id, documentWithText(EDITED_TEXT)) }
        withTimeout(COMPLETION_LIMIT_MS) { documents.editWriteStarted.await() }
        val delete = async(Dispatchers.Default) { repository.delete(item.id) }
        val deletedDuringSave = withTimeoutOrNull(OVERLAP_WINDOW_MS) { documents.bodyDeleted.await() } != null

        documents.releaseEditSaves()
        withTimeout(COMPLETION_LIMIT_MS) {
            save.await()
            delete.await()
        }

        assertThat(bodyFile.exists()).isFalse()
        assertThat(repository.get(item.id)).isNull()
        assertThat(deletedDuringSave).isFalse()
    }

    /** 대조: 겹치지 않는 저장 → 삭제는 본문 파일을 남기지 않는다. */
    @Test
    fun deleteAfterEditSave_leavesNoBodyFile() = runBlocking {
        val item = repository.createDocument(displayName = OLD_NAME)

        repository.saveDocument(item.id, documentWithText(EDITED_TEXT))
        repository.delete(item.id)

        assertThat(File(item.sourceUri).exists()).isFalse()
        assertThat(repository.get(item.id)).isNull()
    }

    /**
     * 편집 저장의 본문 쓰기 도중 시작한 이름 변경은 그 저장이 끝난 뒤의 본문을 읽어 새 이름을 얹는다 —
     * 편집 내용이 이름 변경의 재기록에 덮여 사라지지 않는다.
     *
     * 이름 변경의 재기록(표시명이 새 이름인 문서)은 대역이 편집 저장의 쓰기가 끝날 때까지 붙잡는다 — 직렬화가
     * 없으면 이름 변경이 구 본문을 먼저 읽고 편집 저장 뒤에 써서, 마지막 쓰기가 구 본문이 된다. 그래서 RED 는
     * 본문 단언에서 난다(표시명은 어느 쪽이든 마지막 쓰기가 이름 변경이라 새 이름이다).
     */
    @Test
    fun renameDuringEditSave_readsSavedBody_keepsEdit() = runBlocking {
        val item = repository.createDocument(displayName = OLD_NAME)
        documents.gateEditSaves()

        val save = async(Dispatchers.Default) { repository.saveDocument(item.id, documentWithText(EDITED_TEXT)) }
        withTimeout(COMPLETION_LIMIT_MS) { documents.editWriteStarted.await() }
        documents.holdRenameWritesUntilEditWritten()
        val rename = async(Dispatchers.Default) { repository.rename(item.id, NEW_NAME) }
        val loadedDuringSave = withTimeoutOrNull(OVERLAP_WINDOW_MS) { documents.bodyLoaded.await() } != null

        documents.releaseEditSaves()
        withTimeout(COMPLETION_LIMIT_MS) {
            save.await()
            assertThat(rename.await()).isTrue()
        }

        val saved = documents.readFile(item.sourceUri)
        assertThat(bodyText(saved)).isEqualTo(EDITED_TEXT)
        assertThat(saved.metadata?.displayName).isEqualTo(NEW_NAME)
        assertThat(loadedDuringSave).isFalse()
    }

    /** 대조: 순차 저장 → 이름 변경은 편집 본문에 새 이름을 얹는다. */
    @Test
    fun renameAfterEditSave_keepsEdit() = runBlocking {
        val item = repository.createDocument(displayName = OLD_NAME)

        repository.saveDocument(item.id, documentWithText(EDITED_TEXT))
        assertThat(repository.rename(item.id, NEW_NAME)).isTrue()

        val saved = documents.readFile(item.sourceUri)
        assertThat(bodyText(saved)).isEqualTo(EDITED_TEXT)
        assertThat(saved.metadata?.displayName).isEqualTo(NEW_NAME)
    }

    private fun documentWithText(text: String): Document =
        Document(
            id = DocumentId("serialization-doc"),
            pages = listOf(
                PermanentPage(
                    id = PageId("perm-serialization"),
                    pageSettings = PageSettings.DEFAULT,
                    overlays = emptyList(),
                    flow = TextFlow(
                        paragraphs = listOf(
                            Paragraph(
                                id = ParagraphId("para-serialization"),
                                format = ParagraphFormat(),
                                runs = listOf(Run(id = RunId("run-serialization"), text = text, format = TextFormat())),
                            ),
                        ),
                    ),
                    ephemeralPageIds = emptyList(),
                ),
            ),
            metadata = null,
        )

    /** 문서의 모든 영구 페이지 · 문단 · run 텍스트를 이어 붙인다. */
    private fun bodyText(document: Document): String =
        document.pages.filterIsInstance<PermanentPage>()
            .flatMap { it.flow.paragraphs }
            .flatMap { it.runs }
            .joinToString("") { it.text }

    /**
     * 파일을 직접 쓰고 읽는 문서 저장소 대역 — 디스패처를 바꾸지 않는다.
     *
     * - [gateEditSaves] 뒤의 편집 저장(표시명이 [NEW_NAME] 이 아닌 쓰기)은 [editWriteStarted] 를 알린 뒤
     *   [releaseEditSaves] 까지 멈췄다가 쓰고, 쓰고 나면 [editWritten] 을 알린다.
     * - [holdRenameWritesUntilEditWritten] 뒤의 이름 변경 쓰기(표시명이 [NEW_NAME])는 [editWritten] 까지 기다린다.
     * - 본문 로드 · 삭제는 [bodyLoaded] · [bodyDeleted] 를 알린다(게이트가 켜진 뒤의 첫 호출부터 관측).
     */
    private class GatedDocumentRepository(
        private val serializer: TypenDocumentSerializer,
    ) : DocumentRepository {

        @Volatile private var gated = false
        @Volatile private var holdRename = false
        private val gate = CompletableDeferred<Unit>()
        val editWriteStarted = CompletableDeferred<Unit>()
        private val editWritten = CompletableDeferred<Unit>()
        val bodyLoaded = CompletableDeferred<Unit>()
        val bodyDeleted = CompletableDeferred<Unit>()

        fun gateEditSaves() {
            gated = true
        }

        fun releaseEditSaves() {
            gate.complete(Unit)
        }

        fun holdRenameWritesUntilEditWritten() {
            holdRename = true
        }

        override suspend fun createDocument(): Document = Document.createEmpty()

        override suspend fun openDocument(path: String): OpenedDocument {
            val document = readFile(path)
            if (gated) bodyLoaded.complete(Unit)
            return OpenedDocument(document, TestBodies.store)
        }

        override suspend fun openForOperation(path: String): OpenedDocument = openDocument(path)

        override suspend fun saveDocument(document: Document, origins: BodyOrigins, path: String) {
            val isRenameWrite = document.metadata?.displayName == NEW_NAME
            if (gated && !isRenameWrite) {
                editWriteStarted.complete(Unit)
                gate.await()
                writeFile(document, path)
                editWritten.complete(Unit)
                return
            }
            if (holdRename && isRenameWrite) editWritten.await()
            writeFile(document, path)
        }

        override suspend fun deleteDocument(path: String) {
            File(path).delete()
            if (gated) bodyDeleted.complete(Unit)
        }

        fun readFile(path: String): Document =
            File(path).inputStream().use { input -> serializer.deserializeDocument(input) }

        private fun writeFile(document: Document, path: String) {
            File(path).outputStream().use { output -> serializer.serialize(document, output) }
        }
    }
}
