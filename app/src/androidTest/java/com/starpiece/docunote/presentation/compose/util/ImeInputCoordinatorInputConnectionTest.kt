package com.starpiece.docunote.presentation.compose.util

import android.text.InputType
import android.view.KeyEvent as NativeKeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.CursorPolicy
import com.starpiece.docunote.domain.editor.CursorPrecedingText
import com.starpiece.docunote.domain.editor.DefaultUndoStack
import com.starpiece.docunote.domain.editor.EditorEngineImpl
import com.starpiece.docunote.domain.layout.DpiConstants
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.presentation.compose.editor.handleEditorPreviewKey
import com.starpiece.docunote.presentation.layout.AndroidLineBreaker
import com.starpiece.docunote.presentation.layout.AndroidTextMeasurement
import com.starpiece.docunote.presentation.layout.FontResolver
import com.starpiece.docunote.presentation.layout.PaintPool
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * [ImeInputCoordinator] 의 실 `InputConnection` 종단 주입 instrumented 하니스.
 *
 * # 겨냥하는 경로
 *
 * `ImeInputCoordinatorTest`(JVM/Robolectric)가 [ImeInputCoordinator.onImeValueChange] 를 직접
 * 호출해 diff→dispatch 파이프라인을 검증하는 반면, 본 클래스는 그보다 한 단계 앞선 경로 —
 * 실 Android `InputConnection`(`setComposingText` / `deleteSurroundingText` / `commitText` /
 * `finishComposingText`)이 실 [androidx.compose.foundation.text.BasicTextField] 의
 * `onValueChange` 를 거쳐 [ImeInputCoordinator.onImeValueChange] 에 도달하는지를 검증한다.
 * `dispatch`/`notifyComposing` 콜백은 실 [EditorViewModel] + 실
 * [com.starpiece.docunote.domain.editor.EditorEngineImpl] + 실
 * [com.starpiece.docunote.domain.layout.LayoutEngineImpl] 로 결선한다(fake 미사용).
 *
 * `InputConnection` 은 focus 를 쥔 invisible `BasicTextField` 가 등록한 IME 세션을 소유하는
 * 루트 Compose View(`AndroidComposeView`) 로부터 획득한다 — `View.onCreateInputConnection`
 * (public API, 실 IME/`InputMethodManager` 가 호출하는 것과 동일한 진입점)을 직접 호출해, 시스템
 * IME 없이도 production `InputConnection` 구현체를 실 노드 그래프 위에서 구동한다.
 *
 * # 실행 게이트 (환경 제약)
 *
 * DevContainer 는 연결된 디바이스/에뮬레이터가 없어 instrumented 실행이 불가하다. 본 하니스는
 * **androidTest 컴파일 게이트**로 건전성을 확인하고, 실 실행은 device/CI 확보 시점의 실기기 manual
 * 게이트로 이연한다 — IC-1/IC-2 는 214 계보의 M-1~M-6, 이번에 신설된 IC-3·IC-4·IC-6·IC-7 은
 * M-IC 다. 이 프로젝트 최초의 IME 관련 androidTest 다 — 기존
 * `EditorImeFocusOwnershipTest.kt` 는 `androidTest` 가 아니라 `src/test` 의 Robolectric
 * 노드 테스트라 실 `InputConnection` 을 구동하지 않는다.
 *
 * # 재현 범위와 한계
 *
 * [composeAndFocus] 가 조립하는 테스트 Box 는 조상 `Modifier.onPreviewKeyEvent { … }` 에 실
 * [handleEditorPreviewKey] 를 결선한다(`editableFieldFocused=false` 고정 — 문서 편집 상태
 * 전용) — 따라서 `Key.Enter`/`Key.NumPadEnter` 의 `BareKeyRoute.Handle` 라우팅(finalize →
 * dispatch(`InsertParagraphBreak`) → reset)을 실 `InputConnection.sendKeyEvent` 로 관통시킨
 * IC-3·IC-4 케이스가 이 최소 합성 위에서 성립한다(IC-6 은 텍스트 채널, IC-7 은 `EditorInfo`
 * 계약이라 키 라우팅을 타지 않는다). 다만 `EditorScreen` 전체 UI(툴바 상호작용, composing
 * guard 트리거 키 전 열거, 페이지 전환, `onTapDispatched`)는 재현하지 않는다 — 그 범위는
 * 본 하니스가 아니라 실기기 manual 이 담당한다(이 경계는 `ImeInputCoordinatorTest`
 * KDoc 과 동형).
 *
 * 본 하니스가 [obtainRealInputConnection] 으로 얻는 `InputConnection` 은 시스템 IMM 핸드셰이크
 * 밖에서 직접 취득한 것이라, 디바이스에 실제로 바인딩된 IME 가 같은 세션을 "제2 writer" 로 함께
 * 관측할 수 있다 — 그 IME 가 자신이 만들지 않은 조합 구간을 리셋할 수 있으므로, 조합 시퀀스를
 * 구성하는 케이스(IC-1)는 중간 상태가 새지 않도록 `beginBatchEdit`/`endBatchEdit` 로 원자화한다.
 */
@RunWith(AndroidJUnit4::class)
class ImeInputCoordinatorInputConnectionTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var viewModel: EditorViewModel
    private lateinit var coordinator: ImeInputCoordinator

    /**
     * 실 [EditorViewModel] + 실 [EditorEngineImpl] + 실 [LayoutEngineImpl](실 디바이스 Android
     * Paint 기반 [AndroidTextMeasurement] / [AndroidLineBreaker])을 구동해 [coordinator] 를
     * 만든다. Koin scope 를 거치지 않고 `di/ViewModelModule.kt` 의 `EditorDependencies` factory
     * 가 조립하는 것과 동일한 의존성 그래프를 직접 구성한다(production 조립 순서 재현).
     */
    private fun buildRealPipeline() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val screenDensity = context.resources.displayMetrics.density
        val dpi = DpiConstants.densityToDpi(screenDensity)

        val fontResolver = FontResolver(context.assets)
        val paintPool = PaintPool(dpi, fontResolver)
        val textMeasurement = AndroidTextMeasurement(paintPool, dpi)
        val lineBreaker = AndroidLineBreaker(textMeasurement)
        val layoutEngine = LayoutEngineImpl(textMeasurement, lineBreaker)

        val document = layoutEngine.layoutDocument(Document.createEmpty())

        val policy = CursorPolicy.default()
        val editorEngine = EditorEngineImpl(
            layoutEngine = layoutEngine,
            undoStack = DefaultUndoStack(bufferWindowMs = policy.insertBufferWindowMs),
            cursorPolicy = policy,
        )

        viewModel = EditorViewModel(editorEngine = editorEngine, initialDocument = document)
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
     * [buildRealPipeline] 로 조립한 [coordinator] 를 invisible `BasicTextField` 에 바인딩하고
     * 편집 focus 를 명시 요청한다. `assertIsFocused()` 는 IME 세션이 등록될 전제(focus 보유)를
     * load-bearing 으로 검증한다.
     *
     * 조상 `Box` 에 `Modifier.onPreviewKeyEvent { … }` 로 실 [handleEditorPreviewKey] 를
     * 결선한다(`editableFieldFocused=false` — 문서 편집 상태, `transformActive=false` — 변형
     * 비활성) — `EditorScreen` 의 조상 Box.onPreviewKeyEvent 배선과 동형이다. `onPageNavigate`
     * 는 IC 시나리오가 페이지 전환을 다루지 않으므로 no-op.
     */
    private fun composeAndFocus() {
        buildRealPipeline()
        composeTestRule.setContent {
            val focusRequester = remember { FocusRequester() }
            Box(
                modifier = Modifier.onPreviewKeyEvent { keyEvent ->
                    handleEditorPreviewKey(
                        keyEvent = keyEvent,
                        editableFieldFocused = false,
                        transformActive = false,
                        onCommand = viewModel::dispatch,
                        onFinalizeComposing = coordinator::finalizeComposingIfActive,
                        onResetBuffer = coordinator::resetBuffer,
                        onPageNavigate = {},
                    )
                }
            ) {
                BasicTextField(
                    value = coordinator.bufferValue,
                    onValueChange = coordinator::onImeValueChange,
                    modifier = Modifier
                        .size(1.dp)
                        .alpha(0f)
                        .focusRequester(focusRequester)
                        .testTag("ime"),
                )
            }
            LaunchedEffect(Unit) { focusRequester.requestFocus() }
        }
        composeTestRule.onNodeWithTag("ime").assertIsFocused()
        composeTestRule.waitForIdle()
    }

    /**
     * 루트 `AndroidComposeView` 를 View 트리에서 탐색한다 — 타입명 매칭만 사용해 internal 클래스에
     * 직접 의존하지 않는다.
     */
    private fun findAndroidComposeView(view: View): View? {
        if (view.javaClass.simpleName == "AndroidComposeView") return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findAndroidComposeView(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    /**
     * focus 를 쥔 `BasicTextField` 가 등록한 IME 세션을 소유하는 루트 Compose View 로부터 실
     * `InputConnection` 을 획득한다. `View.onCreateInputConnection` 은 실 IME 가 호출하는 것과
     * 동일한 public 진입점이다.
     *
     * [editorInfo] 는 Android 의 out-parameter 관례를 따른다 — 호출자가 만들어 넘긴 인스턴스를
     * `onCreateInputConnection` 이 in-place 로 채운다. IC-7 은 이 인스턴스를 호출 뒤 직접
     * 검사해 `EditorInfo` 계약 비트를 단언한다.
     */
    private fun obtainRealInputConnection(editorInfo: EditorInfo = EditorInfo()): InputConnection {
        val decorView = composeTestRule.activity.window.decorView
        val composeView = requireNotNull(findAndroidComposeView(decorView)) {
            "AndroidComposeView 를 View 트리에서 찾지 못했다"
        }
        var connection: InputConnection? = null
        composeTestRule.runOnUiThread {
            connection = composeView.onCreateInputConnection(editorInfo)
        }
        return requireNotNull(connection) {
            "실 InputConnection 을 생성하지 못했다 — BasicTextField 가 IME 세션을 시작하지 않았을 " +
                "가능성"
        }
    }

    /** `InputConnection.sendKeyEvent` 로 KEYCODE_ENTER 의 DOWN/UP 쌍을 발행한다(IC-3·IC-4 공용). */
    private fun InputConnection.sendEnterKeyEvent() {
        sendKeyEvent(NativeKeyEvent(NativeKeyEvent.ACTION_DOWN, NativeKeyEvent.KEYCODE_ENTER))
        sendKeyEvent(NativeKeyEvent(NativeKeyEvent.ACTION_UP, NativeKeyEvent.KEYCODE_ENTER))
    }

    private fun documentText(): String =
        (viewModel.document.value.pages.first() as PermanentPage)
            .flow.paragraphs.first()
            .runs.joinToString("") { it.text }

    private fun paragraphTexts(): List<String> =
        (viewModel.document.value.pages.first() as PermanentPage)
            .flow.paragraphs
            .map { paragraph -> paragraph.runs.joinToString("") { it.text } }

    /**
     * IC-1 — 실 `InputConnection.setComposingText` 조합 시퀀스 + `finishComposingText` 확정이
     * [ImeInputCoordinator.onImeValueChange] 를 거쳐 실 [EditorViewModel] dispatch 로 도달해
     * 문서에 반영된다.
     *
     * 재현하는 interleave: `beginBatchEdit → setComposingText("ㄱ") → setComposingText("가") →
     * endBatchEdit` 로 두 `setComposingText` 호출을 하나의 배치에 묶어 조합 중간 상태("ㄱ")를
     * 이 `InputConnection` 을 공유 관측하는 실 IME 에 노출하지 않은 뒤, `finishComposingText` 를
     * 별도 블록에서 호출해 확정한다.
     *
     * 배치가 필요한 이유(제2 writer 전제): 이 하니스는 [obtainRealInputConnection] 이
     * `View.onCreateInputConnection` 을 직접 호출해 시스템 IMM 핸드셰이크를 거치지 않고 실
     * `InputConnection` 을 얻는다 — 그런데 디바이스에 바인딩된 실 IME(예: 삼성 HoneyBoard)는 여전히
     * 같은 세션을 관측하며, 자신이 만들지 않은 조합 구간의 변화를 볼 때마다 자체
     * `finishComposingText` 로 세션을 리셋한다("제2 writer"). 이 리셋 없이 두 `setComposingText`
     * 를 개별 블록으로 나눠 호출하면(원래 형태), 첫 호출("ㄱ")이 flush 된 직후 실 IME 가 리셋을
     * 발화해 두 번째 호출("가")이 REPLACE 가 아니라 INSERT 로 적용되어 "ㄱ가" 로 이중 반영된다 —
     * 2026-09-08 실기기 M-IC 실행 실패(`expected: 가 but was: ㄱ가`)가 이 경로로 재현됐다(로그:
     * `HBD IIFO[type:finish]` 가 앱의 첫 `set→null` 전이 직전에 발행, 즉 코디네이터의 버퍼 대입이
     * 아니라 실 IME 의 리셋이 composition 을 닫았다). 배치로 두 호출을 묶으면 중간 상태가 flush
     * 되지 않아 실 IME 가 반응할 기회 자체가 없다 — 프로덕션 대조 로그(HoneyBoard 가 조합을 스스로
     * 발원한 정상 타이핑, `IIFO type:set → type:set`, 그 사이 `type:finish` 없음)와 같은 형태다.
     */
    @Test
    fun ic1_realInputConnection_setComposingText_thenFinish_commitsToDocument() {
        composeAndFocus()
        val inputConnection = obtainRealInputConnection()

        composeTestRule.runOnUiThread {
            inputConnection.beginBatchEdit()
            inputConnection.setComposingText("ㄱ", 1)
            inputConnection.setComposingText("가", 1)
            inputConnection.endBatchEdit()
        }
        composeTestRule.waitForIdle()

        composeTestRule.runOnUiThread { inputConnection.finishComposingText() }
        composeTestRule.waitForIdle()

        assertThat(documentText()).isEqualTo("가")
    }

    /**
     * IC-2 — 실 `InputConnection.commitText` 로 확정 삽입 후 `deleteSurroundingText` 가 실
     * [ImeInputCoordinator.onImeValueChange] diff 를 거쳐 문서에서 문자를 제거한다.
     *
     * `commitText` 는 조합 구간을 열지 않고 즉시 커밋하므로(composing 상태 자체가 존재하지 않음),
     * IC-1 이 겪은 "제2 writer" 조합 리셋 위험이 애초에 발생하지 않는다 — 배치 없이도 통과하는 것은
     * 우연이 아니라 조합 구간 부재라는 구조적 이유다. 2026-09-08 실기기 M-IC 실행에서 이 케이스는
     * 배치 없이 통과했다(`INSTRUMENTATION_STATUS_CODE: 0`).
     */
    @Test
    fun ic2_realInputConnection_deleteSurroundingText_removesCommittedCharacter() {
        composeAndFocus()
        val inputConnection = obtainRealInputConnection()

        composeTestRule.runOnUiThread { inputConnection.commitText("나", 1) }
        composeTestRule.waitForIdle()
        assertThat(documentText()).isEqualTo("나")

        composeTestRule.runOnUiThread { inputConnection.deleteSurroundingText(1, 0) }
        composeTestRule.waitForIdle()
        assertThat(documentText()).isEmpty()
    }

    /**
     * IC-3 — **관측 순서(키 선행)**. `RecordingInputConnection` 은 `setComposingText`/
     * `finishComposingText` 를 배치 안에서 버퍼링해 `endBatchEdit` 이 batch depth 0 에 도달할
     * 때만 `onValueChange` 로 flush 한다 — 배치 **안에서** 조합을 열면 coordinator 가 그 조합을
     * 전혀 관측하지 못한 채 Enter 가 먼저 라우팅되므로, 조합은 배치 **밖에서** 먼저 연다:
     * `setComposingText` 단독 호출 + `waitForIdle` 로 flush 시켜 coordinator 가 실제로 composing
     * 상태("안녕하세요")를 추적하게 한 뒤, `begin → finishComposingText → sendKeyEvent(ENTER
     * DOWN/UP)` 를 한 블록에 묶고 메인 루퍼를 한 번 소진시킨다. `endBatchEdit` 은 별도 블록에서
     * 뒤늦게 flush 된다.
     *
     * **실측 경로(2026-09-08 M-IC, `ImeInputCoordinator` 태그 로그 20:25:28.241~.304)**: 위
     * 배치 세만틱과 달리, 실제로 통과하는 경로는 `finalizeComposingIfActive` 의 text 보존 close 를
     * 거치지 않는다 — 최초 `setComposingText` flush(.241) 직후 2ms 만에 composition 이 이미
     * `set→null` 로 전이한다(.243, `diff=NoChange` — 이 하니스가 아닌 실 IME 가 이 `InputConnection`
     * 을 함께 관측하다 자신이 만들지 않은 조합을 리셋하는, IC-1 과 같은 "제2 writer" 반응). 이
     * 시점은 `begin → finishComposingText → sendKeyEvent` 블록이 실행되기 **전**이라, 그 블록
     * 안에서 실행되는 `finalizeComposingIfActive` (.303)는 `composing=false staged=false` 로
     * no-op 이다. 뒤이은 `resetBuffer` (.304)가 `arms=true` 로 무장하는 근거는 이 no-op 이 아니라
     * .243 의 IME 발 close 가 이미 세운 `closedComposingText` staging 이다(부수 발견 ⓐ — text
     * 보존 close 자체는 일어났으나 그 주체가 `finalizeComposingIfActive` 가 아니라 IME 발
     * `onImeValueChange` 전이였다). 최종 단언(문단 분리 + 버퍼 공백)은 이 경로에서도 성립한다 —
     * Enter 라우팅의 `InsertParagraphBreak` dispatch 는 `finalizeComposingIfActive` 의 no-op
     * 여부와 무관하게 진행되고, `resetBuffer` 의 무장은 어느 close 가 staging 을 세웠든 동일하게
     * 작동한다.
     *
     * **함수명 "SuppressesEcho" 에 대한 재귀속**: 이 실측 실행 구간에서 `verdict=SuppressEcho` 는
     * 0건이었다(억제할 에코 자체가 도착하지 않았다 — 부수 발견 ⓑ). 이 케이스가 실증하는 것은
     * 배치 경계를 넘나드는 키 선행 순서에서도 문단 분리와 버퍼 무장이 성립한다는 것이지 에코
     * 억제 발화 자체가 아니다. 함수명은 테스트 ID 안정성을 위해 유지하되, 억제 발화의 실증은 이
     * 케이스가 아니라 실기기 manual 로그(M-A, `verdict=SuppressEcho`)가 담당한다.
     */
    @Test
    fun ic3_keyPrecedingBatchFlush_enterRoutingSuppressesEchoAfterSeparateEndBatchEdit() {
        composeAndFocus()
        val inputConnection = obtainRealInputConnection()

        composeTestRule.runOnUiThread { inputConnection.setComposingText("안녕하세요", 1) }
        composeTestRule.waitForIdle()

        composeTestRule.runOnUiThread {
            inputConnection.beginBatchEdit()
            inputConnection.finishComposingText()
            inputConnection.sendEnterKeyEvent()
        }
        composeTestRule.waitForIdle()

        composeTestRule.runOnUiThread { inputConnection.endBatchEdit() }
        composeTestRule.waitForIdle()

        assertThat(paragraphTexts()).containsExactly("안녕하세요", "").inOrder()
        assertThat(coordinator.bufferValue.text).isEmpty()
    }

    /**
     * IC-4 — **N21**(flush 가 키 메시지를 앞선다). 재현하는 interleave: `begin →
     * setComposingText → finishComposingText → sendKeyEvent(ENTER DOWN/UP) → endBatchEdit`
     * 다섯 호출을 **한 블록**에 몰아 넣는다 — `sendKeyEvent` 는 대상 View 로의 메시지 재게시라
     * 같은 동기 블록 안의 `endBatchEdit` flush 가 먼저 적용되고, 큐에 남은 키 메시지는 이어지는
     * `waitForIdle` 에서야 처리된다. 이 순서에서는 배치 전체(조합 시작~완료)가 **단일**
     * `onValueChange` 로 접혀 도착한다 — coordinator 는 이미 완결된 값("안녕하세요",
     * composition=null)을 한 번에 보므로 composing 을 추적한 적이 없고, 뒤이어 처리되는 Enter
     * 의 `finalizeComposingIfActive` 는 no-op 이다(억제할 에코 자체가 없다 — `resetBuffer` 도
     * 무장하지 않는다). 이 케이스가 고정하는 것은 "N21 순서에서도 문단 분리 자체는 정상
     * 진행된다" 는 사실이지 에코 억제가 아니다.
     */
    @Test
    fun ic4_flushPrecedingKey_n21_enterRoutingSplitsParagraphWithoutEchoToSuppress() {
        composeAndFocus()
        val inputConnection = obtainRealInputConnection()

        composeTestRule.runOnUiThread {
            inputConnection.beginBatchEdit()
            inputConnection.setComposingText("안녕하세요", 1)
            inputConnection.finishComposingText()
            inputConnection.sendEnterKeyEvent()
            inputConnection.endBatchEdit()
        }
        composeTestRule.waitForIdle()

        assertThat(paragraphTexts()).containsExactly("안녕하세요", "").inOrder()
        assertThat(coordinator.bufferValue.text).isEmpty()
    }

    // IC-5 — N13(recomposition 이 flush 를 앞선다)는 이 하니스에서 폐지됐다. IC-3 재구성 전 원본은
    // IC-3 과 바이트 동일한 본문이라 N13/N21 구분 축이 소실돼 있었고, 실 InputConnection 배치
    // 타이밍만으로 recomposition 선행 순서를 안정적으로 강제할 신뢰 가능한 수단이 없다(디바이스
    // 스케줄러 의존). N13 커버리지는 JVM 결정론적 하니스인
    // `ImeInputCoordinatorEchoSuppressionTest` 의 `EC-5`(reset 뒤 빈 값 선행 도착이 토큰을 자연
    // 무효화한다)가 담당한다.

    /**
     * IC-6 — **Gboard 형**. 재현하는 interleave: `setComposingText → finishComposingText` 로
     * confirm 한 뒤(개행과 무관한 확정), 별도 배치에서 `commitText("\n")` 로 개행 문자를
     * 직접 커밋한다 — 키 채널이 아니라 텍스트 채널로 개행이 도착하는 경로(Gboard 관측형)이며,
     * 도메인 개행 정규화(`InsertText("\n")` → `InsertParagraphBreak` 분해)가 문단을 분리하고
     * dispatch 루프 말미의 문단 경계 횡단 재동기가 버퍼를 비운다.
     */
    @Test
    fun ic6_gboardTextChannelNewline_commitTextSplitsParagraphAndResyncsBuffer() {
        composeAndFocus()
        val inputConnection = obtainRealInputConnection()

        composeTestRule.runOnUiThread {
            inputConnection.setComposingText("안녕하세요", 1)
            inputConnection.finishComposingText()
        }
        composeTestRule.waitForIdle()

        composeTestRule.runOnUiThread { inputConnection.commitText("\n", 1) }
        composeTestRule.waitForIdle()

        assertThat(paragraphTexts()).containsExactly("안녕하세요", "").inOrder()
        assertThat(coordinator.bufferValue.text).isEmpty()
    }

    /**
     * IC-7 — **EditorInfo 계약 비트**(D3→P20, 층2). `onCreateInputConnection(EditorInfo())` 가
     * in-place 로 채우는 값에서 3 불리언만 단언한다(P19 — 전체 값 리터럴 비교 금지, 플랫폼/버전별
     * 부가 플래그 변동에 취약해지지 않도록): (1) `inputType` 이 `TYPE_TEXT_FLAG_MULTI_LINE` 비트를
     * 켠다 (2) `imeOptions` 가 `IME_FLAG_NO_ENTER_ACTION` 비트를 켠다 (3) `imeOptions` 의 액션
     * 마스크가 `IME_ACTION_UNSPECIFIED` 다 — 액션 채널이 결선되지 않은 기본값 계약(P20)의
     * 층2(디바이스 실행) 가드.
     *
     * 이 케이스는 [composeAndFocus] 가 조립하는 하니스 자체의 invisible `BasicTextField` 가
     * 채운 `EditorInfo` 로 플랫폼 기본값 계약을 디바이스에서 고정한다 — `EditorScreen` 의 production
     * IME 필드가 `keyboardOptions` 등 계약 override 인자를 두지 않는지는 이 케이스가 아니라 층1
     * 소스 게이트(`EditorImeFieldContractSourceGateTest` 의 FG-1~FG-4)가 고정한다.
     */
    @Test
    fun ic7_onCreateInputConnection_fillsMultilineNoEnterActionUnspecifiedActionContract() {
        composeAndFocus()
        val editorInfo = EditorInfo()

        obtainRealInputConnection(editorInfo)

        assertThat(editorInfo.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE)
            .isNotEqualTo(0)
        assertThat(editorInfo.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION)
            .isNotEqualTo(0)
        assertThat(editorInfo.imeOptions and EditorInfo.IME_MASK_ACTION)
            .isEqualTo(EditorInfo.IME_ACTION_UNSPECIFIED)
    }
}
