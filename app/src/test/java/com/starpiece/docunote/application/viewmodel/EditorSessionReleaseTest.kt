package com.starpiece.docunote.application.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.TestImageLodEncoder
import com.starpiece.docunote.application.autosave.AutoSaveDeps
import com.starpiece.docunote.application.autosave.SavingState
import com.starpiece.docunote.createPermanentPage
import com.starpiece.docunote.data.document.session.SessionBodyStore
import com.starpiece.docunote.data.serializer.OpenMode
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.domain.common.logging.NoOpLogger
import com.starpiece.docunote.domain.document.body.BodyKeys
import com.starpiece.docunote.domain.document.body.BodyStore
import com.starpiece.docunote.domain.document.body.LodFactory
import com.starpiece.docunote.domain.document.body.MemoryBodyStore
import com.starpiece.docunote.domain.document.body.StrokeBody
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngineImpl
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.domain.library.repository.NoOpRecoverySnapshotStore
import com.starpiece.docunote.domain.library.repository.NoOpSaveFailureStore
import com.starpiece.docunote.domain.library.repository.SaveDocumentOutcome
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.FileOutputStream

/**
 * 편집 세션의 수명 — ViewModel 정리는 설치된 저장소의 보유를 닫고, 화면 이탈 때 예약한 flush 는 그 뒤에 시작해도 예약 보유로
 * 메모리에 없는 원본을 컨테이너에서 옮겨 쓰며, 끝나면 예약 보유를 닫아 세션이 닫힌다.
 *
 * 편집 세션은 3.x 판 파일을 전부 적재 없이 연 저장소다 — 획 원본이 메모리에 없어 저장이 컨테이너에서 옮겨 써야 한다(세션이
 * 닫혔으면 실패한다). 저장소 대역은 받은 보유로 실 직렬화기의 쓰기를 돌린다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorSessionReleaseTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val serializer = DnoteDocumentSerializer(TestImageLodEncoder)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun reservedFlush_afterTheViewModelIsCleared_savesFromTheReservedHold_thenClosesTheSession() = runBlocking<Unit> {
        val session = openLazySession()
        val repository = writingRepository()
        val (store, viewModel) = viewModelOn(session, repository)
        viewModel.dispatch(EditorCommand.InsertText("X"))

        val reserved = viewModel.autoSave.reserveFlush()
        store.clear()
        assertThat(reserved).isNotNull()
        assertThat((session.bodies as SessionBodyStore).containerForTest).isNotNull()

        viewModel.autoSave.flushNow(reserved)
        reserved!!.close()

        coVerify(exactly = 1) { repository.saveDocument(any(), any(), any()) }
        assertThat(viewModel.autoSave.savingState.value).isEqualTo(SavingState.Idle)
        assertThat((session.bodies as SessionBodyStore).containerForTest).isNull()
    }

    /** 대조 — 예약 없이 ViewModel 정리 뒤 flush 하면 세션은 이미 닫혀 저장 없이 끝난다(실패 전이 없음). */
    @Test
    fun unreservedFlush_afterTheViewModelIsCleared_savesNothing() = runBlocking<Unit> {
        val session = openLazySession()
        val repository = writingRepository()
        val (store, viewModel) = viewModelOn(session, repository)
        viewModel.dispatch(EditorCommand.InsertText("X"))

        store.clear()
        assertThat((session.bodies as SessionBodyStore).containerForTest).isNull()

        viewModel.autoSave.flushNow()

        coVerify(exactly = 0) { repository.saveDocument(any(), any(), any()) }
        assertThat(viewModel.autoSave.savingState.value).isEqualTo(SavingState.Idle)
    }

    /**
     * 앱 수명 PDF 내보내기의 보유 — Main 에서 얻은 보유는 ViewModel 정리 뒤에도 메모리에 없는 원본을 컨테이너에서 읽고,
     * 그 보유를 닫아야 세션이 닫힌다.
     */
    @Test
    fun sharedBodies_afterTheViewModelIsCleared_stillReadFromTheContainer_thenCloseTheSession() = runBlocking<Unit> {
        val session = openLazySession()
        val (store, viewModel) = viewModelOn(session, writingRepository())
        val strokeKey = (session.document.pages[0].overlays.single() as StrokeElement).body

        val shared = viewModel.shareBodies()
        store.clear()
        assertThat(shared).isNotNull()
        assertThat((session.bodies as SessionBodyStore).containerForTest).isNotNull()

        assertThat(shared!!.require(strokeKey).points).hasSize(2)
        shared.close()

        assertThat((session.bodies as SessionBodyStore).containerForTest).isNull()
    }

    /** 대조 — ViewModel 정리 뒤에는 보유를 더 얻을 수 없다. */
    @Test
    fun shareBodies_afterTheViewModelIsCleared_isNull() = runBlocking<Unit> {
        val session = openLazySession()
        val (store, viewModel) = viewModelOn(session, writingRepository())

        store.clear()

        assertThat(viewModel.shareBodies()).isNull()
    }

    // ============================================================
    // 픽스처
    // ============================================================

    /** 획 하나를 담은 3.x 판 문서를 편집 모드 · 전부 적재 없이 연다. */
    private fun openLazySession(): com.starpiece.docunote.domain.document.repository.OpenedDocument {
        val bodies = MemoryBodyStore()
        val points = listOf(StrokePoint(1_000, 2_000, 0.5f, 100), StrokePoint(1_300, 2_600, 0.625f, 108))
        val bounds = RectEMU(1_000, 2_000, 1_301, 2_601)
        val body = StrokeBody.fromAbsolute(points, StrokeElement.originOf(bounds))
        val key = BodyKeys.newStroke().also { bodies.pin(it, body) }
        val stroke = StrokeElement(ElementId("s"), bounds, 2, PenType.PEN, 0, 3f, key, LodFactory.strokeLod(body))
        val base = createPermanentPage("a")
        val page = PermanentPage(id = base.id, pageSettings = base.pageSettings, overlays = listOf(stroke), flow = base.flow)
        val file = temp.newFile("doc.dnote")
        FileOutputStream(file).use { serializer.serialize(Document(id = DocumentId.generate(), pages = listOf(page)), bodies, it) }
        return serializer.open(file, OpenMode.EDIT).also { opened ->
            assertThat(opened.bodies.peek((opened.document.pages[0].overlays.single() as StrokeElement).body)).isNull()
        }
    }

    /** 받은 보유로 실 직렬화기의 쓰기를 돌리는 Library 저장소 대역 — 원본을 얻지 못하면 쓰기가 던진다. */
    private fun writingRepository(): LibraryRepository = mockk(relaxed = true) {
        coEvery { saveDocument(any(), any(), any()) } answers {
            serializer.serialize(secondArg(), thirdArg<BodyStore>(), ByteArrayOutputStream())
            SaveDocumentOutcome.SAVED
        }
    }

    private fun viewModelOn(
        session: com.starpiece.docunote.domain.document.repository.OpenedDocument,
        repository: LibraryRepository,
    ): Pair<ViewModelStore, EditorViewModel> {
        val store = ViewModelStore()
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = EditorViewModel(
                editorEngine = EditorEngineImpl(layoutEngine = StubLayoutEngine()),
                initialDocument = session.document,
                initialBodies = session.bodies,
                autoSaveDeps = AutoSaveDeps(
                    itemId = "item",
                    libraryRepository = repository,
                    saveFailureStore = NoOpSaveFailureStore,
                    recoverySnapshotStore = NoOpRecoverySnapshotStore,
                    logger = NoOpLogger,
                ),
            ) as T
        }
        return store to ViewModelProvider(store, factory)[EditorViewModel::class.java]
    }
}
