package com.starpiece.typen.presentation.compose.screens.editor

import com.starpiece.typen.document.Emu
import android.view.KeyEvent as NativeKeyEvent
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.document.CaretPosition
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.DefaultUndoStack
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.presentation.compose.util.ImeInputCoordinator
import com.starpiece.typen.presentation.compose.util.imeModelObserver
import com.starpiece.typen.testing.compose.keyDown
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation

/**
 * 조상 Box.onPreviewKeyEvent 결선 본문 [handleEditorPreviewKey] 를 통한 Enter 라우팅이 실
 * [ImeInputCoordinator] 의 기대 에코 억제와 정합하는지 검증하는 Robolectric 하니스.
 *
 * [ImeInputCoordinatorEchoSuppressionTest] 는 `handleEditorPreviewKey` 를 우회해 coordinator
 * 메서드를 직접 순서대로 호출하지만, 본 파일은 production 이 실제로 호출하는
 * [handleEditorPreviewKey] 를 그대로 관통시켜 라우팅 배선(`Key.Enter`/`Key.NumPadEnter` →
 * [com.starpiece.typen.presentation.compose.screens.editor.BareKeyRoute.Handle]) 자체가 억제
 * 시나리오와 어긋나지 않음을 별도로 증명한다(replica 회피). `Ctrl` 단축키 경로의
 * `resolveCtrlShortcut` 가 `keyEvent.nativeKeyEvent.repeatCount` 를 참조하므로 Compose
 * `KeyEvent` 가 실 `android.view.KeyEvent` 를 감싸야 하고, 이는 Android 프레임워크 클래스라
 * JVM 순수 테스트로는 구성할 수 없어 Robolectric 이 필요하다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class EditorImeEnterRoutingHarnessTest : BaseTest() {

    private lateinit var viewModel: EditorViewModel
    private lateinit var coordinator: ImeInputCoordinator

    @Before
    fun setUp() {
        val built = EditorEngineFixtures.singleParagraphDocument("")
        val stubLayoutEngine = StubLayoutEngine().apply {
            stubCaretPosition = CaretPosition(
                pageId = built.permanentPageIds.first(),
                rect = RectEMU(left = Emu(0L), top = Emu(0L), right = Emu(0L), bottom = Emu(0L)),
                baselineOffsetEmu = Emu(0L)
            )
        }
        val realEngine = EditorEngineImpl(
            layoutEngine = stubLayoutEngine,
            undoStack = DefaultUndoStack(bufferWindowMs = 0L),
            pageTranslation = DefaultElementPageTranslation()
        )
        viewModel = EditorViewModel(editorEngine = realEngine, initialDocument = built.document, initialBodies = TestBodies.store)
        coordinator = ImeInputCoordinator(
            dispatch = viewModel::dispatch,
            notifyComposing = viewModel::notifyComposingStateChanged,
            observeModel = viewModel.imeModelObserver(),
        )
    }

    /**
     * RH-1 — 조합 중 `KEYCODE_ENTER` 라우팅이 finalize → InsertParagraphBreak → reset 을
     * 그대로 관통시키고, 뒤이은 배치 flush 에코가 억제된다.
     */
    @Test
    fun `RH-1 — 조합 중 Enter 라우팅 뒤 배치 flush 에코가 억제된다`() {
        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = TextRange(0, 5)))

        val consumed = dispatchEnter(NativeKeyEvent.KEYCODE_ENTER)

        assertThat(consumed).isTrue()
        assertThat(paragraphTexts()).containsExactly("안녕하세요", "").inOrder()
        assertThat(viewModel.cursor.value).isEqualTo(Cursor(secondParagraphId(), 0))

        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = null))

        assertThat(paragraphTexts()).containsExactly("안녕하세요", "").inOrder()
        assertThat(coordinator.bufferValue.text).isEmpty()
    }

    /**
     * RH-2 — N21 순서(배치 flush 값이 키 메시지보다 먼저 도착) 에서도 Enter 라우팅이 정상적으로
     * 문단을 분리한다 — flush 가 세운 staging 을 guard finalize(no-op)가 지우지 않는다.
     */
    @Test
    fun `RH-2 — flush 선행 도착(N21) 뒤 Enter 라우팅이 정상적으로 문단을 분리한다`() {
        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = TextRange(0, 5)))
        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = null)) // flush 선행

        val consumed = dispatchEnter(NativeKeyEvent.KEYCODE_ENTER)

        assertThat(consumed).isTrue()
        assertThat(paragraphTexts()).containsExactly("안녕하세요", "").inOrder()
        assertThat(coordinator.bufferValue.text).isEmpty()
    }

    /**
     * RH-3 — 페이지 마지막 줄 형(StubLayoutEngine 은 EphemeralPage 를 만들지 않아 문단 배열
     * 오라클로 한정한다 — 페이지 경계 자체는 실기기 확인 대상) 조합 중 Enter 도 동일하게
     * 억제된다.
     */
    @Test
    fun `RH-3 — 문단 배열 오라클로 한정한 조합 중 Enter 도 에코가 억제된다`() {
        coordinator.onImeValueChange(TextFieldValue(text = "마지막줄", composition = TextRange(0, 4)))

        val consumed = dispatchEnter(NativeKeyEvent.KEYCODE_ENTER)

        assertThat(consumed).isTrue()
        assertThat(paragraphTexts()).containsExactly("마지막줄", "").inOrder()

        coordinator.onImeValueChange(TextFieldValue(text = "마지막줄", composition = null))

        assertThat(paragraphTexts()).containsExactly("마지막줄", "").inOrder()
        assertThat(coordinator.bufferValue.text).isEmpty()
    }

    /** RH-4 — NumPadEnter / Shift+Enter 도 bare `Key.Enter` 와 동일 경로로 라우팅된다(회귀 봉인). */
    @Test
    fun `RH-4 — NumPadEnter 와 Shift+Enter 도 같은 경로로 라우팅된다`() {
        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = TextRange(0, 5)))
        val numPadConsumed = dispatchEnter(NativeKeyEvent.KEYCODE_NUMPAD_ENTER)
        assertThat(numPadConsumed).isTrue()
        assertThat(paragraphTexts()).containsExactly("안녕하세요", "").inOrder()
        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = null))
        assertThat(paragraphTexts()).containsExactly("안녕하세요", "").inOrder()

        setUp() // 독립된 두 번째 시나리오 — 문서 상태를 재구성한다.
        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = TextRange(0, 5)))
        val shiftEnterConsumed = dispatchEnter(
            NativeKeyEvent.KEYCODE_ENTER,
            metaState = NativeKeyEvent.META_SHIFT_ON,
        )
        assertThat(shiftEnterConsumed).isTrue()
        assertThat(paragraphTexts()).containsExactly("안녕하세요", "").inOrder()
        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = null))
        assertThat(paragraphTexts()).containsExactly("안녕하세요", "").inOrder()
    }

    /**
     * RH-5 — `Ctrl+Z` 단축키 경로(finalize → Undo → reset)가 [ImeInputCoordinator.resetBuffer] 의
     * 재기준선을 남기므로, 그 직후 도착하는 새 조합은 거부되지 않고 정상 착지한다(INV3 R2 의
     * 단위 대체).
     */
    @Test
    fun `RH-5 — Ctrl+Z 단축키 경로 뒤 새 조합이 재기준선 위에서 정상 착지한다`() {
        coordinator.onImeValueChange(TextFieldValue(text = "가나", composition = null))
        assertThat(documentText()).isEqualTo("가나")

        val consumed = handleEditorPreviewKey(
            keyEvent = keyDown(NativeKeyEvent.KEYCODE_Z, NativeKeyEvent.META_CTRL_ON),
            editableFieldFocused = false,
            transformActive = false,
            onCommand = viewModel::dispatch,
            onFinalizeComposing = coordinator::finalizeComposingIfActive,
            onResetBuffer = coordinator::resetBuffer,
            onPageNavigate = {},
            onClipboardAction = {},
        )
        assertThat(consumed).isTrue()
        assertThat(coordinator.bufferValue.text).isEmpty()

        coordinator.onImeValueChange(TextFieldValue(text = "다", composition = TextRange(0, 1)))

        assertThat(documentText()).isEqualTo("다")
    }

    /**
     * RH-6 — dispatch 동기 완주 가드(R1 전제). 실 Robolectric Main 루퍼(`Main.immediate`) 위에서
     * [EditorViewModel.dispatch] 가 반환한 직후 `cursor`/`documentVersion` StateFlow 가 이미 결과를
     * 반영한다 — [ImeInputCoordinator.onImeValueChange] 의 `after = observeModel()` 동기 pull 이
     * 성립하는 전제다.
     */
    @Test
    fun `RH-6 — dispatch 반환 직후 cursor documentVersion 이 이미 전진해 있다`() {
        val versionBefore = viewModel.documentVersion.value

        viewModel.dispatch(EditorCommand.InsertText("가"))

        assertThat(viewModel.cursor.value.charOffset).isEqualTo(1)
        assertThat(viewModel.documentVersion.value).isEqualTo(versionBefore + 1L)
    }

    private fun documentText(): String =
        (viewModel.document.value.pages.first() as PermanentPage)
            .flow.paragraphs.first()
            .runs.joinToString("") { it.text }

    private fun dispatchEnter(keyCode: Int, metaState: Int = 0): Boolean = handleEditorPreviewKey(
        keyEvent = keyDown(keyCode, metaState),
        editableFieldFocused = false,
        transformActive = false,
        onCommand = viewModel::dispatch,
        onFinalizeComposing = coordinator::finalizeComposingIfActive,
        onResetBuffer = coordinator::resetBuffer,
        onPageNavigate = {},
        onClipboardAction = {},
    )

    private fun paragraphTexts(): List<String> =
        (viewModel.document.value.pages.first() as PermanentPage)
            .flow.paragraphs
            .map { paragraph -> paragraph.runs.joinToString("") { it.text } }

    private fun secondParagraphId() =
        (viewModel.document.value.pages.first() as PermanentPage).flow.paragraphs[1].id
}
