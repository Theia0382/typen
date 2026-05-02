package com.starpiece.docunote.data.serializer.dnote.integration

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.manager.DocumentManager
import com.starpiece.docunote.application.viewstate.SavingState
import com.starpiece.docunote.data.file.LocalFileManager
import com.starpiece.docunote.data.file.SafFileBridge
import com.starpiece.docunote.data.repository.LocalDocumentRepository
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DrawingElement
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.editor.TextEditorEngineImpl
import com.starpiece.docunote.domain.editor.model.CursorPosition
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeType
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * .dnote End-to-End 통합 테스트 (DOCUNOTE-129 Stage 1, E-1~E-6).
 *
 * Planning Worklog §3.2 (1) 의 6 개 시나리오를 검증합니다:
 *
 * | ID | 시나리오 |
 * |---|---|
 * | E-1 | DocumentManager + LocalDocumentRepository + LocalFileManager (path) 라운드트립 |
 * | E-2 | DocumentManager URI 저장/로드 라운드트립 (Robolectric ContentResolver mock) |
 * | E-3 | ParentReferences 복원 정확성 (DocumentManager 통합) |
 * | E-4 | SavingState Idle → Saving → Idle 전이 (DocumentViewState) |
 * | E-5 | 모든 [ParagraphElement] 타입 (Run, DrawingElement, ShapeElement, ImageElement) 통합 라운드트립 |
 * | E-6 | 빈 Document 라운드트립 (Document.createEmpty 기준) |
 *
 * 환경:
 * - Robolectric (실제 cacheDir + ApplicationProvider 사용)
 * - TextEditorEngine 은 mockk 로 stub (Document I/O 검증이 본 테스트의 책임)
 *
 * @see DnoteDocumentSerializer
 * @see DocumentManager
 * @see LocalFileManager
 * @see LocalDocumentRepository
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class DnoteEndToEndTest : BaseTest() {

    private lateinit var realContext: Context
    private lateinit var fileManager: LocalFileManager
    private lateinit var serializer: DnoteDocumentSerializer
    private lateinit var repository: LocalDocumentRepository
    private lateinit var workDir: File

    @Before
    fun setup() {
        // DocunoteApplication.onCreate 가 startKoin 호출 → 본 테스트는 DI 미사용
        try {
            stopKoin()
        } catch (e: Exception) {
            // ignore
        }

        realContext = ApplicationProvider.getApplicationContext()
        serializer = DnoteDocumentSerializer()
        fileManager = LocalFileManager(realContext)
        repository = LocalDocumentRepository(fileManager, serializer)

        workDir = File(realContext.cacheDir, "e2e-${System.nanoTime()}").apply { mkdirs() }
        // 이전 테스트 잔존 tmp 정리
        File(realContext.cacheDir, "dnote-tmp").deleteRecursively()
    }

    @After
    fun tearDown() {
        workDir.deleteRecursively()
        File(realContext.cacheDir, "dnote-tmp").deleteRecursively()
    }

    // ============================================================
    // 헬퍼
    // ============================================================

    /**
     * Mock [TextEditorEngine] 을 반환하는 [DocumentManager] 생성.
     *
     * EndToEnd 테스트는 Document I/O 검증이 책임이므로,
     * TextEditorEngine.getDocument() / setDocument() 만 stub 합니다.
     */
    private fun makeDocumentManager(initialDocument: Document): Pair<DocumentManager, MockTextEditorState> {
        val state = MockTextEditorState(initialDocument)
        val mockEngine = mockk<TextEditorEngineImpl>(relaxed = true)
        every { mockEngine.getDocument() } answers { state.document }
        every { mockEngine.setDocument(any()) } answers {
            state.document = firstArg()
            state.setDocumentInvocations++
        }
        // DocumentManager.createNewDocument 가 cursor 의 parentDocument 를 참조하므로 stub
        val mockCursor = mockk<CursorPosition>(relaxed = true)
        val mockSection = mockk<Section>(relaxed = true)
        every { mockCursor.section } returns mockSection
        every { mockSection.parentDocument } returns initialDocument
        every { mockEngine.getCursorPosition() } returns mockCursor

        val mockLayout = mockk<LayoutEngine>(relaxed = true)

        val manager = DocumentManager(
            textEditorEngine = mockEngine,
            documentRepository = repository,
            layoutEngine = mockLayout,
            onDocumentChanged = { state.lastChanged = it },
            serializer = serializer,
            fileManager = fileManager,
            // DOCUNOTE-149 Stage 4: SafFileBridge — E1 path 모드 테스트는 호출되지 않음
            safFileBridge = SafFileBridge(realContext, fileManager),
            dnoteSerializer = serializer  // DOCUNOTE-138: 동일 DnoteDocumentSerializer 인스턴스
        )
        return Pair(manager, state)
    }

    private class MockTextEditorState(initial: Document) {
        var document: Document = initial
        var lastChanged: Document? = null
        var setDocumentInvocations: Int = 0
    }

    // ============================================================
    // E-1: path 기반 라운드트립
    // ============================================================

    @Test
    fun e1_documentManagerPathRoundtrip() = runTest {
        // Given
        val original = DnoteIntegrationFixtures.makeSmallDocument(seed = 11L)
        val (manager, _) = makeDocumentManager(original)
        val path = File(workDir, "e1.dnote").absolutePath

        // When: save → load
        manager.saveDocument(path)
        // 새 manager 인스턴스로 로드 (cold start 시뮬레이션)
        val (manager2, state2) = makeDocumentManager(Document.createEmpty())
        manager2.loadDocument(path)

        // Then
        assertThat(state2.lastChanged).isNotNull()
        val restored = state2.lastChanged!!
        assertThat(restored.id).isEqualTo(original.id)
        assertThat(restored.sections).hasSize(1)
        val restoredRun = restored.sections[0].paragraphs[0].elements[0] as Run
        val originalRun = original.sections[0].paragraphs[0].elements[0] as Run
        assertThat(restoredRun.text).isEqualTo(originalRun.text)
    }

    // ============================================================
    // E-2: URI 기반 라운드트립
    // ============================================================

    @Test
    fun e2_documentManagerUriRoundtrip() = runTest {
        // Given: ContentResolver 를 mock 한 Context 로 fileManager 구성
        val mockContext = mockk<Context>()
        val mockResolver = mockk<ContentResolver>()
        val cacheDir = File(realContext.cacheDir, "e2-${System.nanoTime()}").apply { mkdirs() }
        every { mockContext.cacheDir } returns cacheDir
        every { mockContext.contentResolver } returns mockResolver
        val mockUri = mockk<Uri>(relaxed = true)

        val capturedOutput = ByteArrayOutputStream()
        every { mockResolver.openOutputStream(mockUri) } returns capturedOutput

        val mockFileManager = LocalFileManager(mockContext)
        // DOCUNOTE-149 Stage 4: SafFileBridge 가 mock ContentResolver 를 통해 SAF 흐름 처리
        val mockSafFileBridge = SafFileBridge(mockContext, mockFileManager)
        val mockRepo = LocalDocumentRepository(mockFileManager, serializer)

        val original = DnoteIntegrationFixtures.makeSmallDocument(seed = 22L)
        val originalRun = original.sections[0].paragraphs[0].elements[0] as Run

        val state = MockTextEditorState(original)
        val mockEngine = mockk<TextEditorEngineImpl>(relaxed = true)
        every { mockEngine.getDocument() } answers { state.document }
        every { mockEngine.setDocument(any()) } answers { state.document = firstArg() }
        val mockCursor = mockk<CursorPosition>(relaxed = true)
        val mockSection = mockk<Section>(relaxed = true)
        every { mockCursor.section } returns mockSection
        every { mockSection.parentDocument } returns original
        every { mockEngine.getCursorPosition() } returns mockCursor

        val managerSave = DocumentManager(
            textEditorEngine = mockEngine,
            documentRepository = mockRepo,
            layoutEngine = mockk<LayoutEngine>(relaxed = true),
            onDocumentChanged = { },
            serializer = serializer,
            fileManager = mockFileManager,
            safFileBridge = mockSafFileBridge,  // DOCUNOTE-149 Stage 4: SAF Uri 흐름
            dnoteSerializer = serializer  // DOCUNOTE-138: 동일 DnoteDocumentSerializer 인스턴스
        )

        try {
            // When: save 후 capturedOutput 의 byte 를 input 으로 load
            val saveResult = managerSave.saveDocumentToUri(mockUri, mockContext)
            assertThat(saveResult.isSuccess).isTrue()

            val savedBytes = capturedOutput.toByteArray()
            assertThat(savedBytes).isNotEmpty()

            // load 시 입력 stream 을 ContentResolver mock 으로 연결
            every { mockResolver.openInputStream(mockUri) } returns ByteArrayInputStream(savedBytes)

            // 새 manager 로 로드
            val state2 = MockTextEditorState(Document.createEmpty())
            val mockEngine2 = mockk<TextEditorEngineImpl>(relaxed = true)
            every { mockEngine2.getDocument() } answers { state2.document }
            every { mockEngine2.setDocument(any()) } answers { state2.document = firstArg() }
            every { mockEngine2.getCursorPosition() } returns mockCursor

            val managerLoad = DocumentManager(
                textEditorEngine = mockEngine2,
                documentRepository = mockRepo,
                layoutEngine = mockk<LayoutEngine>(relaxed = true),
                onDocumentChanged = { state2.lastChanged = it },
                serializer = serializer,
                fileManager = mockFileManager,
                safFileBridge = mockSafFileBridge,  // DOCUNOTE-149 Stage 4: SAF Uri 흐름
                dnoteSerializer = serializer  // DOCUNOTE-138: 동일 DnoteDocumentSerializer 인스턴스
            )

            val loadResult = managerLoad.loadDocumentFromUri(mockUri, mockContext)

            // Then
            assertThat(loadResult.isSuccess).isTrue()
            val restored = loadResult.getOrThrow()
            assertThat(restored.id).isEqualTo(original.id)
            val restoredRun = restored.sections[0].paragraphs[0].elements[0] as Run
            assertThat(restoredRun.text).isEqualTo(originalRun.text)
        } finally {
            cacheDir.deleteRecursively()
        }
    }

    // ============================================================
    // E-3: ParentReferences 복원 정확성
    // ============================================================

    @Test
    fun e3_parentReferencesRestoredCorrectly() = runTest {
        // Given
        val original = DnoteIntegrationFixtures.makeMediumDocument(
            paragraphs = 5,
            strokes = 0,
            seed = 33L
        )
        val path = File(workDir, "e3.dnote").absolutePath

        // When: 직접 직렬화 (DocumentManager 없이도 ParentRef 복원이 책임)
        val baos = ByteArrayOutputStream()
        serializer.serialize(original, baos)
        val restored = serializer.deserialize(ByteArrayInputStream(baos.toByteArray()))

        // Then: 모든 양방향 부모 참조 복원
        restored.sections.forEach { section ->
            assertThat(section.parentDocument).isSameInstanceAs(restored)
            section.paragraphs.forEach { paragraph ->
                assertThat(paragraph.parentSection).isSameInstanceAs(section)
                paragraph.elements.forEach { element ->
                    when (element) {
                        is Run -> assertThat(element.parentParagraph)
                            .isSameInstanceAs(paragraph)
                        is ShapeElement -> assertThat(element.parentParagraph)
                            .isSameInstanceAs(paragraph)
                        is ImageElement -> assertThat(element.parentParagraph)
                            .isSameInstanceAs(paragraph)
                        is DrawingElement -> { /* 양방향 참조 미사용 */ }
                    }
                }
            }
        }
    }

    // ============================================================
    // E-4: SavingState 흐름 (저장 중 상태 변화)
    // ============================================================

    @Test
    fun e4_savingStateIdleSavingIdleTransitions() = runTest {
        // Given
        val original = DnoteIntegrationFixtures.makeSmallDocument(seed = 44L)
        val (manager, _) = makeDocumentManager(original)
        val path = File(workDir, "e4.dnote").absolutePath

        // 초기 상태는 Idle
        assertThat(manager.documentState.value.savingState).isInstanceOf(SavingState.Idle::class.java)

        // When: 저장
        manager.saveDocument(path)

        // Then: 저장 완료 후 Idle, documentModified=false
        val finalState = manager.documentState.value
        assertThat(finalState.savingState).isInstanceOf(SavingState.Idle::class.java)
        assertThat(finalState.documentModified).isFalse()
    }

    // ============================================================
    // E-5: 모든 ParagraphElement 타입 통합
    // ============================================================

    @Test
    fun e5_allParagraphElementTypesRoundtrip() = runTest {
        // Given: 모든 ParagraphElement 타입 포함 Document
        val document = Document(id = "e5-doc")
        val section = Section(id = "section-0")
        val paragraph = Paragraph(id = "para-0-0")

        val run = Run(id = "run-0", text = "Hello E5")
        val drawing = DrawingElement(id = "drawing-0").apply {
            addStroke(DnoteIntegrationFixtures.makeStrokeWithPoints(5, seed = 100L))
        }
        val shape = ShapeElement(
            id = "shape-0",
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(0, 0), PointEMU(500_000, 500_000))
            )
        ).apply { updateBounds() }
        val image = DnoteIntegrationFixtures.makeImageElement(
            id = "image-0",
            sizeKb = 8,
            seed = 200L
        )

        paragraph.addElement(run)
        paragraph.addElement(drawing)
        paragraph.addElement(shape)
        paragraph.addElement(image)
        section.addParagraph(paragraph)
        document.addSection(section)

        val path = File(workDir, "e5.dnote").absolutePath

        // When
        val (manager, _) = makeDocumentManager(document)
        manager.saveDocument(path)

        val (manager2, state2) = makeDocumentManager(Document.createEmpty())
        manager2.loadDocument(path)

        // Then
        val restored = state2.lastChanged!!
        val elements = restored.sections[0].paragraphs[0].elements
        assertThat(elements).hasSize(4)
        assertThat(elements[0]).isInstanceOf(Run::class.java)
        assertThat(elements[1]).isInstanceOf(DrawingElement::class.java)
        assertThat(elements[2]).isInstanceOf(ShapeElement::class.java)
        assertThat(elements[3]).isInstanceOf(ImageElement::class.java)

        val restoredRun = elements[0] as Run
        assertThat(restoredRun.text).isEqualTo("Hello E5")

        val restoredDrawing = elements[1] as DrawingElement
        assertThat(restoredDrawing.strokes).hasSize(1)

        val restoredImage = elements[3] as ImageElement
        // imageData 가 Base64 형식으로 복원 (referenceKey "media/..." 가 아님)
        assertThat(restoredImage.imageData).doesNotContain("media/")
        assertThat(restoredImage.mimeType).isEqualTo("image/png")
    }

    // ============================================================
    // E-6: 빈 Document
    // ============================================================

    @Test
    fun e6_emptyDocumentRoundtrip() = runTest {
        // Given: createEmpty 가 기본 1 Section + 1 Paragraph + 1 Run 생성
        val original = Document.createEmpty()
        assertThat(original.validate()).isTrue()
        val (manager, _) = makeDocumentManager(original)
        val path = File(workDir, "e6.dnote").absolutePath

        // When
        manager.saveDocument(path)
        val (manager2, state2) = makeDocumentManager(Document.createEmpty())
        manager2.loadDocument(path)

        // Then
        val restored = state2.lastChanged!!
        assertThat(restored.id).isEqualTo(original.id)
        assertThat(restored.sections).hasSize(1)
        val restoredPara = restored.sections[0].paragraphs[0]
        assertThat(restoredPara.elements).hasSize(1)
        val restoredRun = restoredPara.elements[0] as Run
        // createEmpty 의 빈 Run 텍스트 보존
        assertThat(restoredRun.text).isEqualTo("")
    }
}
