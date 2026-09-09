package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.editor.CursorPrecedingText
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngine
import com.starpiece.docunote.presentation.compose.editor.ComposingFinalizeOnDisposeEffect
import com.starpiece.docunote.presentation.compose.util.ImeInputCoordinator
import com.starpiece.docunote.presentation.compose.util.ImeModelObservation
import com.starpiece.docunote.presentation.compose.util.IME_PRECEDING_TEXT_WINDOW
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [ComposingFinalizeOnDisposeEffect] 행위 하네스 — composition 이탈 시 열린 composing Undo group
 * 을 종결하는 사슬을 seam → [ImeInputCoordinator] → [EditorViewModel] → [EditorEngine] 까지 한
 * 하네스 안에서 끝까지 관측한다.
 *
 * # 결선 형태
 *
 * `notifyComposing` 은 기록 람다가 아니라 production 과 같은 형태의
 * `editorViewModel::notifyComposingStateChanged` 메서드 참조로 결선한다 — dispose 시
 * `commitUndoGroup` 호출을 추론이 아니라 관측으로 닫기 위함이다. `dispatch` 만 기록 람다로 남겨
 * dispose 시 추가 mutation 이 없음을 잰다.
 *
 * # vacuous 회피
 *
 * 실 [ImeInputCoordinator] + 실 [EditorViewModel] 을 host 하므로, seam 이 no-op 으로 퇴화하거나
 * 통지 결선이 끊기면 [io.mockk.verify] 단언이 직접 실패한다 — 값을 재관측하지 않고 프로덕션
 * 심볼의 실제 호출 여부만 잰다.
 *
 * # 기록 람다 dispatch 와 tail 정합 재동기
 *
 * `dispatch` 는 기록 람다라 모델을 바꾸지 않는다 — 관측 공급자([viewModelObserveModel])가 자기
 * dispatch 반영을 재현하지 않으면 `textBeforeCursor` 가 dispatch 된 텍스트를 접미로 갖지 못해
 * tail 정합 재동기(editor Spec §25.3)가 이 하네스의 주제(dispose 시 group 종결)와 무관하게
 * 발화한다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class EditorComposingFinalizeOnDisposeTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var editorEngine: EditorEngine
    private lateinit var viewModel: EditorViewModel

    /**
     * [EditorEngine.isUndoGroupActive] 를 실 undo group 의미론(begin→true / commit→false)으로
     * 되비추는 상태 backing — 정적 `returns` 로 고정하면 [EditorViewModel.notifyComposingStateChanged]
     * 의 진입/종료 두 분기가 서로를 배제해(둘 다 `isUndoGroupActive` 를 조건으로 삼는다) 한쪽
     * 호출을 관측할 수 없다. mock 이 실 엔진의 상태 전이를 그대로 되비춰야 CF-1 의 "진입 →
     * 종결" 두 호출을 모두 정직하게 관측한다.
     */
    private var undoGroupActive = false

    @Before
    fun setUp() {
        // EditorViewModel 의 init 이 viewModelScope 를 사용(autoSave.start / stateIn) — 메인
        // 디스패처를 테스트 디스패처로 교체(선례 EditorViewModelTest.kt:104).
        Dispatchers.setMain(UnconfinedTestDispatcher())

        undoGroupActive = false
        editorEngine = mockk(relaxed = false)
        every { editorEngine.canUndo } returns false
        every { editorEngine.canRedo } returns false
        every { editorEngine.resolveDisplayPageId(any(), any(), any()) } returns null
        every { editorEngine.isUndoGroupActive } answers { undoGroupActive }
        every { editorEngine.beginUndoGroup() } answers { undoGroupActive = true }
        every { editorEngine.commitUndoGroup() } answers { undoGroupActive = false }

        viewModel = EditorViewModel(editorEngine = editorEngine, initialDocument = Document.createEmpty())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** CF-1: composing 중 dispose → commitUndoGroup 정확히 1회 + composition null + text 보존 + 추가 dispatch 0. */
    @Test
    fun composingDispose_commitsUndoGroupExactlyOnce_preservesTextAndDispatchesNothingMore() {
        val dispatched = mutableListOf<EditorCommand>()
        val composedTail = StringBuilder()
        val coordinator = ImeInputCoordinator(
            dispatch = { command ->
                dispatched += command
                if (command is EditorCommand.InsertText) composedTail.append(command.text)
            },
            notifyComposing = viewModel::notifyComposingStateChanged,
            observeModel = viewModelObserveModel(composedTailProvider = composedTail::toString),
        )
        val mounted = mutableStateOf(true)
        composeRule.setContent {
            if (mounted.value) ComposingFinalizeOnDisposeEffect(coordinator)
        }

        composeRule.runOnIdle {
            coordinator.onImeValueChange(TextFieldValue("ㄱ", TextRange(1), TextRange(0, 1)))
        }
        verify(exactly = 1) { editorEngine.beginUndoGroup() }
        val dispatchedBefore = dispatched.size

        composeRule.runOnIdle { mounted.value = false }
        composeRule.waitForIdle()

        verify(exactly = 1) { editorEngine.commitUndoGroup() }
        assertThat(coordinator.bufferValue.composition).isNull()
        assertThat(coordinator.bufferValue.text).isEqualTo("ㄱ")
        assertThat(dispatched).hasSize(dispatchedBefore)
    }

    /** CF-2: 비-composing dispose → commitUndoGroup 0회 (no-op, popBackStack 무해). */
    @Test
    fun nonComposingDispose_doesNotCommitUndoGroup() {
        val dispatched = mutableListOf<EditorCommand>()
        val coordinator = ImeInputCoordinator(
            dispatch = { dispatched += it },
            notifyComposing = viewModel::notifyComposingStateChanged,
            observeModel = viewModelObserveModel(),
        )
        val mounted = mutableStateOf(true)
        composeRule.setContent {
            if (mounted.value) ComposingFinalizeOnDisposeEffect(coordinator)
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle { mounted.value = false }
        composeRule.waitForIdle()

        verify(exactly = 0) { editorEngine.commitUndoGroup() }
        assertThat(coordinator.bufferValue.composition).isNull()
    }

    /**
     * [viewModel] 의 실 `StateFlow` + 실 [CursorPrecedingText] 로 조립하는 관측 공급자.
     *
     * [composedTailProvider] 는 기록 람다로 결선된 `dispatch` 가 실제로는 바꾸지 못하는 모델
     * 변화를 대신 재현한다 — CF-1 이 이 인자로 자기 dispatch 한 텍스트의 누적을 넘기지 않으면
     * `textBeforeCursor` 가 그 텍스트를 접미로 갖지 못해 tail 정합 재동기가 무관하게 발화한다.
     * 기본값(빈 문자열)은 실 모델 스냅샷을 그대로 돌려주며, CF-2 를 포함한 dispatch 없는
     * 시나리오에 영향이 없다.
     */
    private fun viewModelObserveModel(composedTailProvider: () -> String = { "" }): () -> ImeModelObservation = {
        val ownerCursor = viewModel.cursor.value
        ImeModelObservation(
            cursor = ownerCursor,
            documentVersion = viewModel.documentVersion.value,
            textBeforeCursor = CursorPrecedingText.textBefore(
                document = viewModel.document.value,
                cursor = ownerCursor,
                maxChars = IME_PRECEDING_TEXT_WINDOW,
            )?.plus(composedTailProvider()),
            windowChars = IME_PRECEDING_TEXT_WINDOW,
        )
    }
}
