package com.starpiece.docunote.application.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.ReachabilityProbe
import com.starpiece.docunote.TestImageLodEncoder
import com.starpiece.docunote.application.autosave.AutoSaveDeps
import com.starpiece.docunote.application.autosave.SavingState
import com.starpiece.docunote.createPermanentPage
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.domain.common.logging.NoOpLogger
import com.starpiece.docunote.domain.document.body.BodyKeys
import com.starpiece.docunote.domain.document.body.BodyStore
import com.starpiece.docunote.domain.document.body.LodFactory
import com.starpiece.docunote.domain.document.body.MemoryBodyStore
import com.starpiece.docunote.domain.document.body.StrokeBody
import com.starpiece.docunote.domain.document.body.StrokeBodyKey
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
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.lang.ref.WeakReference

/**
 * 편집 세션 해제 뒤 ViewModel 이 남아도(화면 쪽 내부 상태가 붙든 경우) 문서 원본에 닿는 길이 남지 않고, 늦게 도는 예약 없는
 * 자동 저장은 원본 없는 저장으로 진행하지 않고 건너뛴다.
 *
 * 테스트는 ViewModel 을 끝까지 강하게 쥔다 — 화면 쪽 내부 상태가 해제된 편집 화면을 다음 배치까지 붙드는 상황의 모사다.
 * 원본의 회수는 [ReachabilityProbe] 로 관측한다.
 *
 * 보이는 페이지를 주지 않아 상주 관리자의 계획이 돌지 않는다 — 계획을 한 번 끝낸 상주 관리자가 해제 뒤 놓은 저장소를 붙들지
 * 않는지는 [com.starpiece.docunote.application.residency.ResidencyControllerReleaseGuardTest] 가 본다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelReleaseGuardTest {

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
    fun clearedViewModel_heldByTheScreen_doesNotKeepTheDocumentBodies() {
        val (store, viewModel, body) = viewModelWithOneStroke(repository = mockk(relaxed = true))
        // 대조 — 해제 전에는 원본이 남는다.
        assertThat(ReachabilityProbe.awaitCollected(body.reference)).isFalse()

        store.clear()

        assertThat(ReachabilityProbe.awaitCollected(body.reference)).isTrue()
        assertThat(viewModel.bodies.peek(body.key)).isNull()
    }

    @Test
    fun unreservedSave_afterRelease_isSkipped_notRecordedAsFailure() = runBlocking<Unit> {
        val repository = writingRepository()
        val (store, viewModel, _) = viewModelWithOneStroke(repository)
        viewModel.dispatch(EditorCommand.InsertText("X"))

        store.clear()
        viewModel.autoSave.flushNow()

        coVerify(exactly = 0) { repository.saveDocument(any(), any(), any()) }
        assertThat(viewModel.autoSave.savingState.value).isEqualTo(SavingState.Idle)
    }

    @Test
    fun reservedSave_beforeRelease_stillSaves() = runBlocking<Unit> {
        val repository = writingRepository()
        val (store, viewModel, _) = viewModelWithOneStroke(repository)
        viewModel.dispatch(EditorCommand.InsertText("X"))

        val reserved = viewModel.autoSave.reserveFlush()
        store.clear()
        viewModel.autoSave.flushNow(reserved)
        reserved!!.close()

        coVerify(exactly = 1) { repository.saveDocument(any(), any(), any()) }
        assertThat(viewModel.autoSave.savingState.value).isEqualTo(SavingState.Idle)
    }

    /** 원본의 약한 참조와 그 키 — 키는 테스트가 쥔다(문서 값이 쥐는 것과 같다). */
    private class HeldBody(val key: StrokeBodyKey, val reference: WeakReference<StrokeBody>)

    /**
     * 획 하나를 메모리 저장소에 고정한 문서로 ViewModel 을 만든다 — 저장소 · 원본은 이 함수 안에서만 강하게 쥐어, 돌려받은 쪽은
     * ViewModel 과 원본의 약한 참조만 갖는다.
     */
    private fun viewModelWithOneStroke(repository: LibraryRepository): Triple<ViewModelStore, EditorViewModel, HeldBody> {
        val bodies = MemoryBodyStore()
        val points = listOf(StrokePoint(1_000, 2_000, 0.5f, 100), StrokePoint(1_300, 2_600, 0.625f, 108))
        val bounds = RectEMU(1_000, 2_000, 1_301, 2_601)
        val body = StrokeBody.fromAbsolute(points, StrokeElement.originOf(bounds))
        val key = BodyKeys.newStroke().also { bodies.pin(it, body) }
        val stroke = StrokeElement(ElementId("s"), bounds, 2, PenType.PEN, 0, 3f, key, LodFactory.strokeLod(body))
        val base = createPermanentPage("a")
        val page = PermanentPage(id = base.id, pageSettings = base.pageSettings, overlays = listOf(stroke), flow = base.flow)
        val document = Document(id = DocumentId.generate(), pages = listOf(page))
        val store = ViewModelStore()
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = EditorViewModel(
                editorEngine = EditorEngineImpl(layoutEngine = StubLayoutEngine()),
                initialDocument = document,
                initialBodies = bodies,
                autoSaveDeps = AutoSaveDeps(
                    itemId = "item",
                    libraryRepository = repository,
                    saveFailureStore = NoOpSaveFailureStore,
                    recoverySnapshotStore = NoOpRecoverySnapshotStore,
                    logger = NoOpLogger,
                ),
            ) as T
        }
        val viewModel = ViewModelProvider(store, factory)[EditorViewModel::class.java]
        return Triple(store, viewModel, HeldBody(key, WeakReference(body)))
    }

    /** 받은 보유로 실 직렬화기의 쓰기를 돌리는 Library 저장소 대역 — 원본을 얻지 못하면 쓰기가 던진다. */
    private fun writingRepository(): LibraryRepository = mockk(relaxed = true) {
        coEvery { saveDocument(any(), any(), any()) } answers {
            serializer.serialize(secondArg(), thirdArg<BodyStore>(), ByteArrayOutputStream())
            SaveDocumentOutcome.SAVED
        }
    }
}
