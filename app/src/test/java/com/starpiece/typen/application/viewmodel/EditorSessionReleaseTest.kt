package com.starpiece.typen.application.viewmodel

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Pt
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.application.autosave.AutoSaveDeps
import com.starpiece.typen.application.autosave.SavingState
import com.starpiece.typen.document.BodyStore
import com.starpiece.typen.document.model.domain.body.MemoryBodyStore
import com.starpiece.typen.document.StrokeBody
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.model.domain.testing.createPermanentPage
import com.starpiece.typen.document.OpenMode
import com.starpiece.typen.document.storage.adapter.typen.testing.SessionProbe
import com.starpiece.typen.document.storage.adapter.typen.testing.testTypenSerializer
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.typen.domain.library.repository.LibraryRepository
import com.starpiece.typen.domain.library.repository.NoOpRecoverySnapshotStore
import com.starpiece.typen.domain.library.repository.NoOpSaveFailureStore
import com.starpiece.typen.domain.library.repository.SaveDocumentOutcome
import com.starpiece.typen.platform.logging.api.NoOpLogger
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
import com.starpiece.typen.document.BodyKey
import com.starpiece.typen.document.model.domain.body.ArrayStrokeLod
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation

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

    private val serializer = testTypenSerializer()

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
        assertThat(SessionProbe(session.bodies).isOpen).isTrue()

        viewModel.autoSave.flushNow(reserved)
        reserved!!.close()

        coVerify(exactly = 1) { repository.saveDocument(any(), any(), any()) }
        assertThat(viewModel.autoSave.savingState.value).isEqualTo(SavingState.Idle)
        assertThat(SessionProbe(session.bodies).isOpen).isFalse()
    }

    /** 대조 — 예약 없이 ViewModel 정리 뒤 flush 하면 세션은 이미 닫혀 저장 없이 끝난다(실패 전이 없음). */
    @Test
    fun unreservedFlush_afterTheViewModelIsCleared_savesNothing() = runBlocking<Unit> {
        val session = openLazySession()
        val repository = writingRepository()
        val (store, viewModel) = viewModelOn(session, repository)
        viewModel.dispatch(EditorCommand.InsertText("X"))

        store.clear()
        assertThat(SessionProbe(session.bodies).isOpen).isFalse()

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
        assertThat(SessionProbe(session.bodies).isOpen).isTrue()

        assertThat(shared!!.require(strokeKey).points).hasSize(2)
        shared.close()

        assertThat(SessionProbe(session.bodies).isOpen).isFalse()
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
    private fun openLazySession(): com.starpiece.typen.document.model.OpenedDocument {
        val bodies = MemoryBodyStore()
        val points = listOf(StrokePoint(Emu(1_000), Emu(2_000), 0.5f, 100), StrokePoint(Emu(1_300), Emu(2_600), 0.625f, 108))
        val bounds = RectEMU(Emu(1_000), Emu(2_000), Emu(1_301), Emu(2_601))
        val body = StrokeBody.fromAbsolute(points, StrokeElement.originOf(bounds))
        val key = BodyKey.newStroke().also { bodies.pin(it, body) }
        val stroke = StrokeElement(ElementId("s"), bounds, 2, PenType.PEN, 0, Pt(3f), key, ArrayStrokeLod.of(body))
        val base = createPermanentPage("a")
        val page = PermanentPage(id = base.id, pageSettings = base.pageSettings, overlays = listOf(stroke), flow = base.flow)
        val file = temp.newFile("doc.typen")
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
        session: com.starpiece.typen.document.model.OpenedDocument,
        repository: LibraryRepository,
    ): Pair<ViewModelStore, EditorViewModel> {
        val store = ViewModelStore()
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = EditorViewModel(
                editorEngine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), pageTranslation = DefaultElementPageTranslation()),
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
