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
import com.starpiece.typen.document.StrokeBodyKey
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.model.domain.testing.ReachabilityProbe
import com.starpiece.typen.document.model.domain.testing.createPermanentPage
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
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.lang.ref.WeakReference
import com.starpiece.typen.document.BodyKey
import com.starpiece.typen.document.model.domain.body.ArrayStrokeLod
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation

/**
 * 편집 세션 해제 뒤 ViewModel 이 남아도(화면 쪽 내부 상태가 붙든 경우) 문서 원본에 닿는 길이 남지 않고, 늦게 도는 예약 없는
 * 자동 저장은 원본 없는 저장으로 진행하지 않고 건너뛴다.
 *
 * 테스트는 ViewModel 을 끝까지 강하게 쥔다 — 화면 쪽 내부 상태가 해제된 편집 화면을 다음 배치까지 붙드는 상황의 모사다.
 * 원본의 회수는 [ReachabilityProbe] 로 관측한다.
 *
 * 보이는 페이지를 주지 않아 상주 관리자의 계획이 돌지 않는다 — 계획을 한 번 끝낸 상주 관리자가 해제 뒤 놓은 저장소를 붙들지
 * 않는지는 [com.starpiece.typen.application.residency.ResidencyControllerReleaseGuardTest] 가 본다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelReleaseGuardTest {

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
        val points = listOf(StrokePoint(Emu(1_000), Emu(2_000), 0.5f, 100), StrokePoint(Emu(1_300), Emu(2_600), 0.625f, 108))
        val bounds = RectEMU(Emu(1_000), Emu(2_000), Emu(1_301), Emu(2_601))
        val body = StrokeBody.fromAbsolute(points, StrokeElement.originOf(bounds))
        val key = BodyKey.newStroke().also { bodies.pin(it, body) }
        val stroke = StrokeElement(ElementId("s"), bounds, 2, PenType.PEN, 0, Pt(3f), key, ArrayStrokeLod.of(body))
        val base = createPermanentPage("a")
        val page = PermanentPage(id = base.id, pageSettings = base.pageSettings, overlays = listOf(stroke), flow = base.flow)
        val document = Document(id = DocumentId.generate(), pages = listOf(page))
        val store = ViewModelStore()
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = EditorViewModel(
                editorEngine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), pageTranslation = DefaultElementPageTranslation()),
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
