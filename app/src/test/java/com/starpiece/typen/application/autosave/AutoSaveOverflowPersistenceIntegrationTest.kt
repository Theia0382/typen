package com.starpiece.typen.application.autosave

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.domain.testing.openDocumentForTest
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.document.layout.domain.testing.PromotionFixtures
import com.starpiece.typen.files.adapter.local.LocalFileManager
import com.starpiece.typen.document.storage.adapter.typen.repository.LocalDocumentRepository
import com.starpiece.typen.document.storage.adapter.typen.testing.testTypenSerializer
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.data.library.LocalLibraryRepository
import com.starpiece.typen.data.library.MarkerFileSaveFailureStore
import com.starpiece.typen.data.library.index.LibraryIndexStore
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.DocumentValidator
import com.starpiece.typen.domain.export.PdfExporter
import com.starpiece.typen.domain.library.fixtures.InMemoryPageFlowAxisStore
import com.starpiece.typen.domain.library.fixtures.InMemoryViewportAnchorStore
import com.starpiece.typen.domain.library.naming.DefaultFileNameGeneratorImpl
import com.starpiece.typen.domain.library.repository.NoOpRecoverySnapshotStore
import com.starpiece.typen.domain.library.thumbnail.ThumbnailGenerator
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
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
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.generate
import com.starpiece.typen.document.BodyLookup
import com.starpiece.typen.platform.logging.api.NoOpLogger
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.files.adapter.local.AndroidStorageFailureClassifier
import com.starpiece.typen.testing.testFileManager
import com.starpiece.typen.testing.testLibraryFiles
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.ContainerCodecs
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.DefaultFormatDetector
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.DefaultTypenImportInspector

/**
 * 격상(promote) 산출 문서 × 실 저장 경로 결합 가드 — I-PP3 검증기 정합화와 자동 저장 재설계가
 * 함께 성립함을, 그리고 격상으로 재배치된 `Document.pages` 순서가 저장·재로드 후에도 보존됨을
 * **실 영속화**로 실증한다.
 *
 * # 왜 필요한가 (fake 대역의 한계)
 *
 * `AutoSaveControllerTest` 는 [com.starpiece.typen.domain.library.repository.LibraryRepository]
 * 를 mockk 대역으로 두고 [Document.createEmpty] 를 저장한다 — 저장 **호출**은 관측되지만
 * 디스크에 무엇이 쓰였는지, 오버플로(자식 EphemeralPage chain) 문서가 저장 경로의 검증
 * 관문을 통과하는지는 관측되지 않는다. 저장 경로의 그 관문
 * (`LocalDocumentRepository.saveDocument` → [DocumentValidator]) 이 오버플로 문서를 거부하면
 * 저장이 매번 실패한다.
 *
 * 본 가드는 그 축을 실물로 잇는다 — 실 [LayoutEngineImpl] 이 오버플로시킨 뒤 격상까지 마친
 * 문서를 실 [LocalLibraryRepository] · 실 [LocalDocumentRepository] · 실 `.typen` 직렬화로
 * 저장하고, 디스크에서 되읽어 구조와 페이지 순서가 보존됐는지 확인한다.
 *
 * # 오라클
 *
 * - 저장 성공은 [AutoSaveController.savingState] 가 아니라 **디스크 왕복**으로 판정한다
 *   (상태는 컨트롤러 자신의 산출물이므로 단독 오라클로 쓰면 자기참조다).
 * - 격상으로 재배치된 `Document.pages` 순서 보존은 격상 직후 산출된 id 리스트와 재로드 후
 *   id 리스트의 리터럴 동등으로 판정한다.
 * - 실패 마커 부재는 실 [MarkerFileSaveFailureStore] 로 확인한다 — 저장이 조용히 실패하고
 *   상태만 Idle 인 경로를 배제한다.
 * - 입력 문서는 손조립하지 않는다. 실 엔진 산출물만 쓴다
 *   (`AutoCreationValidatorCrossCheckTest` 의 규율과 동일 — 손조립 픽스처는 엔진 산출물과
 *   형태가 달라 false-green 을 재생산한다).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class AutoSaveOverflowPersistenceIntegrationTest : BaseTest() {

    private lateinit var fileManager: LocalFileManager
    private lateinit var documentRepository: LocalDocumentRepository
    private lateinit var libraryRepository: LocalLibraryRepository
    private lateinit var saveFailureStore: MarkerFileSaveFailureStore
    private lateinit var applicationScope: CoroutineScope

    @Before
    fun setUp() {
        try {
            stopKoin()
        } catch (e: Exception) {
            // Koin 미시작 시 무시
        }

        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        fileManager = testFileManager(context)
        val typenSerializer = testTypenSerializer()
        documentRepository = LocalDocumentRepository(fileManager, typenSerializer)

        val json = Json {
            prettyPrint = false
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
        val baseDir = File(testLibraryFiles().getDefaultDirectory()).apply { mkdirs() }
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
        applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        libraryRepository = LocalLibraryRepository(
            fileManager = fileManager,
            libraryFiles = testLibraryFiles(),
            failureClassifier = AndroidStorageFailureClassifier(),
            documentRepository = documentRepository,
            indexStore = indexStore,
            applicationScope = applicationScope,
            // 썸네일은 본 가드의 관측 대상이 아니다 — 렌더 없이 성공만 보고하는 대역.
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
            // 본 가드의 관측 대상은 저장 경로의 디스크 왕복이다 — 복구 스냅샷 기록 경로는
            // SidecarRecoverySnapshotStoreTest / AutoSaveControllerTest(T-AC1) 가 담당한다.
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
            val context = ApplicationProvider.getApplicationContext<android.content.Context>()
            File(context.filesDir, "library").deleteRecursively()
        } catch (e: Exception) {
            // 정리 실패는 무시
        }
    }

    /**
     * 4 fit/page (height 200,000 EMU / lineHeight 50,000 EMU), 10 paragraph → 자식
     * EphemeralPage chain 이 형성된 실 엔진 산출물의 첫 자식을 격상까지 마친 문서 —
     * [LayoutEngineV2Fixtures.overflowDocument] 의 미분산 산출물을 실
     * [LayoutEngineImpl.layoutDocument] 로 분산시킨 뒤, 첫 자식을 [LayoutEngineImpl.promote]
     * 로 격상해 재배치된 `Document.pages` 순서를 저장 대상으로 만든다.
     */
    private fun promotedOverflowDocument(): Pair<Document, PageId> {
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L), formulaFonts = TestFormulaFonts, logger = NoOpLogger
        )
        val (doc, parentPageId) = LayoutEngineV2Fixtures.overflowDocument()
        val laidOut = engine.layoutDocument(doc)
        val parentBeforePromote = laidOut.pages.first { it.id == parentPageId } as PermanentPage
        // 사전 확인 — 자식 chain 미형성이면 격상이 성립하지 않아 본 가드는 공허해진다.
        assertThat(parentBeforePromote.ephemeralPageIds).isNotEmpty()
        val firstChildId = parentBeforePromote.ephemeralPageIds.first()
        val promoted = engine.promote(
            document = laidOut,
            ephemeralPageId = firstChildId,
            newOverlay = PromotionFixtures.newStrokeOverlay()
        ).document
        return promoted to parentPageId
    }

    @Test
    fun `promoted overflow document survives the real auto-save path and its page order round-trips from disk`() = runTest {
        val (promotedDoc, parentPageId) = promotedOverflowDocument()
        val expectedPageIds = promotedDoc.pages.map { it.id }

        val item = libraryRepository.createDocument(displayName = "overflow-autosave")
        val documentVersion = MutableStateFlow(0L)
        val controller = AutoSaveController(
            itemId = item.id,
            documentVersion = documentVersion,
            currentDocument = { promotedDoc },
            libraryRepository = libraryRepository,
            saveFailureStore = saveFailureStore,
            // 본 가드의 관측 대상은 저장 경로의 디스크 왕복이다 — 복구 스냅샷 기록 경로는
            // SidecarRecoverySnapshotStoreTest / AutoSaveControllerTest(T-AC1) 가 담당한다.
            recoverySnapshotStore = NoOpRecoverySnapshotStore,
            logger = NoOpLogger,
            bodyStore = { TestBodies.store },
        )

        documentVersion.value = 1L
        controller.flushNow() // 자동 저장 1회 구동 (루프 미기동 — 저장 경로만 관측)
        libraryRepository.awaitThumbnailIdle()

        // (i) 디스크 왕복 — 저장된 .typen 을 실 로드 경로로 되읽는다.
        val reloaded = documentRepository.openDocumentForTest(item.sourceUri)
        DocumentValidator.create().validate(reloaded)

        // (ii) 격상 산출 페이지 순서 보존 — 저장 전 id 리스트와 재로드 후 id 리스트가 리터럴로
        // 동등해야 한다(격상으로 재배치된 순서가 저장·재로드 경로에서 흐트러지지 않음).
        assertThat(reloaded.pages.map { it.id }).isEqualTo(expectedPageIds)
        assertThat(reloaded.pages.count { it is EphemeralPage })
            .isEqualTo(promotedDoc.pages.count { it is EphemeralPage })
        assertThat(reloaded.pages.size).isEqualTo(promotedDoc.pages.size)
        // parentPageId 는 fixture 산출 위치 확인용(격상 대상 페이지의 원 부모) — 여전히 문서에
        // 존재해야 한다.
        assertThat(reloaded.pages.any { it.id == parentPageId }).isTrue()

        // (iii) 저장이 조용히 실패하지 않았다 — 실패 마커 부재 + 세션 내 상태 Idle.
        assertThat(saveFailureStore.get(item.id)).isNull()
        assertThat(controller.savingState.value).isEqualTo(SavingState.Idle)
    }
}
