package com.starpiece.typen.data.library

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.testing.openDocumentForTest
import com.starpiece.typen.files.adapter.local.LocalFileManager
import com.starpiece.typen.core.storage.repository.LocalDocumentRepository
import com.starpiece.typen.core.storage.testing.testTypenSerializer
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.data.library.index.LibraryIndexStore
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.DocumentMetadata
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
import com.starpiece.typen.domain.export.PdfExporter
import com.starpiece.typen.domain.library.fixtures.InMemoryPageFlowAxisStore
import com.starpiece.typen.domain.library.fixtures.InMemoryViewportAnchorStore
import com.starpiece.typen.domain.library.model.SaveFailureKind
import com.starpiece.typen.domain.library.model.SaveFailureReason
import com.starpiece.typen.domain.library.naming.DefaultFileNameGeneratorImpl
import com.starpiece.typen.domain.library.repository.NoOpSaveFailureStore
import com.starpiece.typen.domain.library.repository.SaveDocumentOutcome
import com.starpiece.typen.domain.library.thumbnail.ThumbnailGenerator
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import com.starpiece.typen.readDocumentForTest
import com.starpiece.typen.generate
import com.starpiece.typen.record
import com.starpiece.typen.saveDocument
import com.starpiece.typen.core.document.body.BodyLookup
import com.starpiece.typen.files.adapter.local.AndroidStorageFailureClassifier
import com.starpiece.typen.testing.testFileManager
import com.starpiece.typen.testing.testLibraryFiles
import com.starpiece.typen.core.storage.serializer.typen.ContainerCodecs
import com.starpiece.typen.core.storage.serializer.typen.DefaultFormatDetector
import com.starpiece.typen.core.storage.serializer.typen.DefaultTypenImportInspector

/**
 * 이름 변경과 복구 사이드카 계보 — 실 [LocalLibraryRepository] · 실 [SidecarRecoverySnapshotStore] ·
 * 실 [LocalDocumentRepository] 결선(ADR-0211).
 *
 * 이름 변경은 본문을 원자 교체로 다시 써 본 파일 수정 시각을 바꾼다. 그 재기록은 편집 내용을 승계하지 않으므로
 * 저장 실패로 보존한 사이드카의 계보를 이월해야 한다 — 그러지 않으면 다음 진입의 제시 판정이 계보 단절로 보고
 * 사이드카를 복구 제안 없이 지운다. 본 파일 수정 시각을 고정값으로 주어, 기록과 재기록이 같은 밀리초에 들어가
 * 수정 시각이 우연히 같아지는 경우를 없앤다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class RenameRecoveryLineageTest : BaseTest() {

    private companion object {
        const val OLD_NAME = "옛 이름"
        const val NEW_NAME = "새 이름"
        const val RECOVERED_TEXT = "복구본 본문"
        const val BASELINE_MTIME = 1_000_000_000_000L
        const val BROKEN_MTIME = 2_000_000_000_000L
        const val FAILED_AT = 1_234L
    }

    private lateinit var baseDir: File
    private lateinit var applicationScope: CoroutineScope
    private lateinit var documents: LocalDocumentRepository
    private lateinit var recoveryStore: SidecarRecoverySnapshotStore
    private lateinit var repository: LocalLibraryRepository

    private val reason = SaveFailureReason(SaveFailureKind.INTERNAL, "simulated")

    @Before
    fun setUp() {
        try {
            stopKoin()
        } catch (e: Exception) {
            // Koin 이 시작되지 않은 경우 무시
        }
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val fileManager = testFileManager(context)
        baseDir = File(testLibraryFiles().getDefaultDirectory()).apply { mkdirs() }
        val serializer = testTypenSerializer()
        val json = Json {
            prettyPrint = false
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
        documents = LocalDocumentRepository(fileManager, serializer)
        recoveryStore = SidecarRecoverySnapshotStore(
            fileManager = fileManager,
            serializer = serializer,
            json = json,
            baseDirProvider = { baseDir },
            mainFileNameProvider = testLibraryFiles()::generateLibraryFileName,
        )
        applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        repository = LocalLibraryRepository(
            fileManager = fileManager,
            libraryFiles = testLibraryFiles(),
            failureClassifier = AndroidStorageFailureClassifier(),
            documentRepository = documents,
            indexStore = LibraryIndexStore(
                fileManager = fileManager,
                json = json,
                manifestJson = json,
                baseDirProvider = { baseDir },
            ),
            applicationScope = applicationScope,
            thumbnailGenerator = object : ThumbnailGenerator {
                override suspend fun generate(document: Document, bodies: BodyLookup, outputFile: File): Boolean = false
            },
            cacheDir = context.cacheDir,
            defaultFileNameGenerator = DefaultFileNameGeneratorImpl(),
            pdfExporter = mockk<PdfExporter>(relaxed = true),
            saveFailureStore = NoOpSaveFailureStore,
            recoverySnapshotStore = recoveryStore,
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

    /** 이름 변경 뒤에도 저장 실패 사이드카가 제시된다 — 미저장 편집분이 복구 제안 없이 지워지지 않는다. */
    @Test
    fun rename_carriesRecoveryLineage_snapshotStillProposed() = runBlocking {
        val item = repository.createDocument(displayName = OLD_NAME)
        File(item.sourceUri).setLastModified(BASELINE_MTIME)
        recoveryStore.record(item.id, recoveredDocument(), failedAt = FAILED_AT, reason = reason)

        assertThat(repository.rename(item.id, NEW_NAME)).isTrue()

        assertThat(recoveryStore.findProposable(item.id)?.failedAt).isEqualTo(FAILED_AT)
    }

    /** 대조: 이름 변경 전에 이미 계보가 끊긴 사이드카는 이름 변경 뒤에도 제시되지 않는다. */
    @Test
    fun rename_doesNotRestoreBrokenLineage() = runBlocking {
        val item = repository.createDocument(displayName = OLD_NAME)
        File(item.sourceUri).setLastModified(BASELINE_MTIME)
        recoveryStore.record(item.id, recoveredDocument(), failedAt = FAILED_AT, reason = reason)
        File(item.sourceUri).setLastModified(BROKEN_MTIME)

        assertThat(repository.rename(item.id, NEW_NAME)).isTrue()

        assertThat(recoveryStore.findProposable(item.id)).isNull()
    }

    /**
     * 복구 채택 흐름: 옛 표시명을 실은 복구본을 이름 변경 뒤에 읽어 저장하면 manifest 표시명은 새 이름이고, 그
     * 성공 저장이 본 파일을 갱신했으므로 사이드카는 더는 제시되지 않는다(내용이 본 파일로 승계됐다).
     */
    @Test
    fun recoveredDocumentSavedAfterRename_keepsNewNameAndInheritsSnapshot() = runBlocking {
        val item = repository.createDocument(displayName = OLD_NAME)
        File(item.sourceUri).setLastModified(BASELINE_MTIME)
        recoveryStore.record(item.id, recoveredDocument(), failedAt = FAILED_AT, reason = reason)
        assertThat(repository.rename(item.id, NEW_NAME)).isTrue()
        assertThat(recoveryStore.findProposable(item.id)).isNotNull()

        val recovered = checkNotNull(recoveryStore.readDocumentForTest(item.id))
        assertThat(recovered.metadata?.displayName).isEqualTo(OLD_NAME)
        // 성공 저장의 본 파일 수정 시각이 이름 변경 재기록과 같은 밀리초에 들어가면 계보가 우연히 이어져 마지막
        // 단언이 흔들린다 — 실시간 20ms 를 두어 두 쓰기의 수정 시각을 가른다.
        Thread.sleep(20)
        assertThat(repository.saveDocument(item.id, recovered)).isEqualTo(SaveDocumentOutcome.SAVED)

        val saved = documents.openDocumentForTest(item.sourceUri)
        assertThat(saved.metadata?.displayName).isEqualTo(NEW_NAME)
        assertThat(bodyText(saved)).isEqualTo(RECOVERED_TEXT)
        assertThat(recoveryStore.findProposable(item.id)).isNull()
    }

    /** 저장 실패 시점의 편집 문서 — 표시명은 이름 변경 전 값이다. */
    private fun recoveredDocument(): Document =
        Document(
            id = DocumentId("recovered-doc"),
            pages = listOf(
                PermanentPage(
                    id = PageId("perm-recovered"),
                    pageSettings = PageSettings.DEFAULT,
                    overlays = emptyList(),
                    flow = TextFlow(
                        paragraphs = listOf(
                            Paragraph(
                                id = ParagraphId("para-recovered"),
                                format = ParagraphFormat(),
                                runs = listOf(Run(id = RunId("run-recovered"), text = RECOVERED_TEXT, format = TextFormat())),
                            ),
                        ),
                    ),
                    ephemeralPageIds = emptyList(),
                ),
            ),
            metadata = DocumentMetadata(displayName = OLD_NAME),
        )

    private fun bodyText(document: Document): String =
        document.pages.filterIsInstance<PermanentPage>()
            .flatMap { it.flow.paragraphs }
            .flatMap { it.runs }
            .joinToString("") { it.text }
}
