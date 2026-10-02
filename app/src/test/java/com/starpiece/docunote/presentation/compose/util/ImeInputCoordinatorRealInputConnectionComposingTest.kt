package com.starpiece.docunote.presentation.compose.util

import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.CursorPrecedingText
import com.starpiece.docunote.domain.editor.DefaultUndoStack
import com.starpiece.docunote.domain.editor.EditorEngineImpl
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 실 `InputConnection` 이 조합 갱신을 호출마다 [ImeInputCoordinator] 에 전달하는 구간의 봉인
 * 오라클(Robolectric).
 *
 * # 겨냥하는 구간
 *
 * IME 가 조합을 이어 갈 때 `setComposingText` 는 조합 구간을 새 텍스트로 바꾼다("ㄱ" → "가").
 * 배치(`beginBatchEdit` … `endBatchEdit`) 밖에서 오는 호출은 텍스트 필드의 입력 연결 구현체가
 * 호출마다 편집을 적용해 `BasicTextField.onValueChange` 를 부르므로, coordinator 는 조합이 유지된
 * 값을 연달아 받고 그 차이를 조합 구간 안의 치환(`ImeTextDiff.Replace`)으로 사상해 문서에
 * 반영한다. 이 클래스는 그 전달 — 실 입력 연결 → `onValueChange` → coordinator 의 수락 경로 →
 * 문서 — 을 고정한다.
 *
 * 치환 사상 자체(diff 산출과 명령 변환)와 coordinator 가 그 값을 수락해 문서에 반영하는 것은
 * 순수 diff 테스트(`ImeTextDiffTest`)와 coordinator 를 직접 호출하는 테스트
 * (`ImeInputCoordinatorTest` · `ImeInputCoordinatorResyncTest` ·
 * `ImeInputCoordinatorEchoSuppressionTest`)가 지킨다. 그 테스트들은 값을 직접 만들어 넣으므로,
 * 실 입력 연결이 조합 갱신을 하나로 접지 않고 호출마다 넘기는지는 관측하지 않는다 — 이 클래스가
 * 그 몫이다. 배치 안의 두 `setComposingText` 는 값 하나로 접혀 coordinator 에 삽입 하나로만
 * 도착하므로(androidTest `ImeInputCoordinatorInputConnectionTest` 의 IC-1 이 그 배치 형상이다),
 * 그 형상으로는 이 구간을 관측할 수 없다.
 *
 * # 입력 연결의 출처
 *
 * focus 를 쥔 invisible `BasicTextField` 의 루트 Compose View 에서 `onCreateInputConnection` 을
 * 직접 호출해 얻는다. 돌려받는 객체는 Compose UI 의 래퍼이고, 그 래퍼가 텍스트 필드의 입력 연결
 * 구현체(compose foundation 의 `RecordingInputConnection`)에 위임한다 — 실기기의 IME 가 받는
 * 것과 같은 구현체를 테스트가 직접 구동한다. 래퍼와 구현체의 클래스명은 단언하지 않는다. 둘 다
 * 라이브러리 내부 클래스라 라이브러리 갱신에 흔들리고, 이 오라클이 지키는 것은 클래스명이 아니라
 * 그 구현체를 거친 전달이다.
 *
 * # 계층 경계
 *
 * Robolectric 에는 바인딩된 IME 가 없다. 실기기에서 하니스가 IMM 핸드셰이크 밖에서 입력 연결을
 * 얻으면 바인딩된 실 IME 가 자기가 만들지 않은 조합 구간을 보고 `finishComposingText` 로 리셋할
 * 수 있는데, 이 계층에는 그 리셋의 원천이 없으므로 배치로 접지 않은 원래 조합 시퀀스를 그대로
 * 보낼 수 있다. 대신 실 IME 의 반응(리셋 · 선택 영역 통보 처리)과 IMM 핸드셰이크로 IME 가 쥔 입력
 * 연결은 이 클래스가 관측하지 않는다 — 그것은 instrumented 테스트와 실기기 검증의 몫이다. 이
 * 계층을 고른 근거는 ADR-0180 이다.
 *
 * # 단언
 *
 * 각 케이스는 호출 하나를 UI 스레드 블록 하나로 보내고 블록마다 `waitForIdle` 로 소진한다 —
 * 편집 적용이 동기든 비동기든 값마다 도착을 관측한다. 단언은 두 가지를 이 순서로 한다.
 *
 * 1. 문서 텍스트 — 사람이 계산한 리터럴
 * 2. coordinator 에 도착한 값의 순서 — `(텍스트, 조합 구간)` 리터럴 목록. selection 은 입력 연결
 *    구현의 커서 처리 세부라 보지 않는다. diff 를 테스트 안에서 계산해 기대값으로 쓰지 않는다
 *    (대상 산식의 재현이 된다)
 *
 * 문서 단언만으로는 이 구간을 지키지 못한다. 조합 갱신이 값 하나로 접혀도 문서는 같은 결과가
 * 되기 때문이다 — 도착 순서 단언이 그 접힘을 실패로 드러낸다. 문서를 먼저 단언하는 것은, 치환
 * 사상이 깨졌을 때(문서가 달라짐)와 전달이 접혔을 때(문서는 같고 도착만 달라짐)를 실패 지점으로
 * 구별하기 위해서다.
 *
 * 조립은 실 [EditorViewModel] + 실 [EditorEngineImpl] + 실 [ImeInputCoordinator] 이고 레이아웃은
 * [StubLayoutEngine] 이다 — 이 구간은 텍스트 측정 · 줄바꿈에 의존하지 않는다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class ImeInputCoordinatorRealInputConnectionComposingTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var viewModel: EditorViewModel
    private lateinit var coordinator: ImeInputCoordinator

    /** `BasicTextField.onValueChange` 가 coordinator 로 넘긴 값 — 도착 순서 그대로. */
    private val arrivals = mutableListOf<TextFieldValue>()

    private fun buildPipeline() {
        val built = EditorEngineFixtures.singleParagraphDocument("")
        val stubLayoutEngine = StubLayoutEngine().apply {
            stubCaretPosition = CaretPosition(
                pageId = built.permanentPageIds.first(),
                rect = RectEMU(left = 0L, top = 0L, right = 0L, bottom = 0L),
                baselineOffsetEmu = 0L
            )
        }
        val realEngine = EditorEngineImpl(
            layoutEngine = stubLayoutEngine,
            undoStack = DefaultUndoStack(bufferWindowMs = 0L)
        )
        viewModel = EditorViewModel(editorEngine = realEngine, initialDocument = built.document)
        coordinator = ImeInputCoordinator(
            dispatch = viewModel::dispatch,
            notifyComposing = viewModel::notifyComposingStateChanged,
            observeModel = {
                val ownerCursor = viewModel.cursor.value
                ImeModelObservation(
                    cursor = ownerCursor,
                    documentVersion = viewModel.documentVersion.value,
                    textBeforeCursor = CursorPrecedingText.textBefore(
                        document = viewModel.document.value,
                        cursor = ownerCursor,
                        maxChars = IME_PRECEDING_TEXT_WINDOW,
                    ),
                    windowChars = IME_PRECEDING_TEXT_WINDOW,
                )
            },
        )
    }

    /**
     * coordinator 를 invisible `BasicTextField` 에 바인딩해 focus 를 쥐게 한 뒤, 루트 Compose
     * View 의 `onCreateInputConnection` 으로 실 입력 연결을 얻는다. `onValueChange` 를 감싼
     * 람다는 도착 값을 기록만 하고 같은 값을 그대로 coordinator 에 넘긴다.
     */
    private fun composeAndObtainInputConnection(): InputConnection {
        buildPipeline()
        composeRule.setContent {
            val focusRequester = remember { FocusRequester() }
            BasicTextField(
                value = coordinator.bufferValue,
                onValueChange = { value ->
                    arrivals += value
                    coordinator.onImeValueChange(value)
                },
                modifier = Modifier
                    .size(1.dp)
                    .alpha(0f)
                    .focusRequester(focusRequester)
                    .testTag(IME_FIELD_TAG),
            )
            LaunchedEffect(Unit) { focusRequester.requestFocus() }
        }
        composeRule.onNodeWithTag(IME_FIELD_TAG).assertIsFocused()
        composeRule.waitForIdle()

        val hostView = (composeRule.onNodeWithTag(IME_FIELD_TAG).fetchSemanticsNode().root as ViewRootForTest).view
        var connection: InputConnection? = null
        composeRule.runOnUiThread { connection = hostView.onCreateInputConnection(EditorInfo()) }
        return requireNotNull(connection) {
            "전제 실패 — focus 를 쥔 텍스트 필드의 루트 View 가 입력 연결을 돌려주지 않았다"
        }
    }

    /** 호출 하나를 UI 스레드 블록 하나로 보내고, 블록마다 메인 루퍼를 소진한다. */
    private fun InputConnection.sendInSeparateBlocks(vararg steps: InputConnection.() -> Unit) {
        steps.forEach { step ->
            composeRule.runOnUiThread { step() }
            composeRule.waitForIdle()
        }
    }

    private fun documentText(): String =
        (viewModel.document.value.pages.first() as PermanentPage)
            .flow.paragraphs.first()
            .runs.joinToString("") { it.text }

    private fun arrivalTrace(): List<Pair<String, TextRange?>> =
        arrivals.map { it.text to it.composition }

    private fun assertDocumentThenArrivals(
        expectedDocument: String,
        expectedArrivals: List<Pair<String, TextRange?>>,
    ) {
        assertWithMessage("문서 텍스트").that(documentText()).isEqualTo(expectedDocument)
        assertWithMessage(
            "coordinator 에 도착한 (텍스트, 조합 구간) 순서 — 조합 갱신이 값 하나로 접혔거나 " +
                "순서가 바뀌었다"
        ).that(arrivalTrace()).containsExactlyElementsIn(expectedArrivals).inOrder()
    }

    /** RIC-1 — 자모가 음절로 바뀌는 조합 갱신("ㄱ" → "가")이 치환으로 문서에 도달한다. */
    @Test
    fun `RIC-1 — 자모에서 음절로의 조합 갱신이 실 입력 연결을 거쳐 문서에 치환으로 도달한다`() {
        val inputConnection = composeAndObtainInputConnection()

        inputConnection.sendInSeparateBlocks(
            { setComposingText("ㄱ", 1) },
            { setComposingText("가", 1) },
            { finishComposingText() },
        )

        assertDocumentThenArrivals(
            expectedDocument = "가",
            expectedArrivals = listOf(
                "ㄱ" to TextRange(0, 1),
                "가" to TextRange(0, 1),
                "가" to null,
            ),
        )
    }

    /** RIC-2 — 조합 구간 안의 치환이 이어진다("ㄱ" → "가" → "각", 받침 추가). */
    @Test
    fun `RIC-2 — 받침이 붙는 3단 조합 갱신이 연속 치환으로 문서에 도달한다`() {
        val inputConnection = composeAndObtainInputConnection()

        inputConnection.sendInSeparateBlocks(
            { setComposingText("ㄱ", 1) },
            { setComposingText("가", 1) },
            { setComposingText("각", 1) },
            { finishComposingText() },
        )

        assertDocumentThenArrivals(
            expectedDocument = "각",
            expectedArrivals = listOf(
                "ㄱ" to TextRange(0, 1),
                "가" to TextRange(0, 1),
                "각" to TextRange(0, 1),
                "각" to null,
            ),
        )
    }

    /**
     * RIC-3 — 조합 중인 "ㄱ" 을 `commitText("가")` 로 덮어 확정한다. `commitText` 는 조합 구간을 새
     * 텍스트로 바꾸고 조합을 닫으므로, 치환과 조합 닫힘이 값 하나에 함께 도착한다.
     */
    @Test
    fun `RIC-3 — 조합을 commitText 로 덮어 확정하면 치환과 조합 닫힘이 한 값으로 도달한다`() {
        val inputConnection = composeAndObtainInputConnection()

        inputConnection.sendInSeparateBlocks(
            { setComposingText("ㄱ", 1) },
            { commitText("가", 1) },
        )

        assertDocumentThenArrivals(
            expectedDocument = "가",
            expectedArrivals = listOf(
                "ㄱ" to TextRange(0, 1),
                "가" to null,
            ),
        )
    }

    /** RIC-4 — 조합 중 Backspace 처럼 음절이 자모로 되돌아간다("가" → "ㄱ"). */
    @Test
    fun `RIC-4 — 음절에서 자모로 되돌아가는 조합 갱신이 치환으로 문서에 도달한다`() {
        val inputConnection = composeAndObtainInputConnection()

        inputConnection.sendInSeparateBlocks(
            { setComposingText("ㄱ", 1) },
            { setComposingText("가", 1) },
            { setComposingText("ㄱ", 1) },
            { finishComposingText() },
        )

        assertDocumentThenArrivals(
            expectedDocument = "ㄱ",
            expectedArrivals = listOf(
                "ㄱ" to TextRange(0, 1),
                "가" to TextRange(0, 1),
                "ㄱ" to TextRange(0, 1),
                "ㄱ" to null,
            ),
        )
    }

    private companion object {
        const val IME_FIELD_TAG = "ime"
    }
}
