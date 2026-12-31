package com.starpiece.typen.presentation.compose.util

import com.starpiece.typen.document.FormulaFontIdentity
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
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.layout.domain.engine.LineBreaker
import com.starpiece.typen.typography.adapter.android.AndroidTextMeasurement
import com.starpiece.typen.typography.adapter.android.FontResolver
import com.starpiece.typen.typography.adapter.android.PaintPool
import com.starpiece.typen.domain.editor.CursorPolicy
import com.starpiece.typen.domain.editor.CursorPrecedingText
import com.starpiece.typen.domain.editor.DefaultUndoStack
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.presentation.compose.screens.editor.handleEditorPreviewKey
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.starpiece.typen.document.model.domain.body.MemoryBodyStore
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.platform.logging.api.NoOpLogger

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
 * [com.starpiece.typen.domain.editor.EditorEngineImpl] + 실
 * [com.starpiece.typen.document.layout.domain.LayoutEngineImpl] 로 결선한다(fake 미사용).
 *
 * `InputConnection` 은 focus 를 쥔 invisible `BasicTextField` 가 등록한 IME 세션을 소유하는
 * 루트 Compose View(`AndroidComposeView`) 로부터 획득한다 — `View.onCreateInputConnection`
 * (public API, 실 IME/`InputMethodManager` 가 호출하는 것과 동일한 진입점)을 직접 호출해, 시스템
 * IME 없이도 production `InputConnection` 구현체를 실 노드 그래프 위에서 구동한다.
 *
 * # 실행 게이트
 *
 * 실 디바이스에서 클래스 단위 전건 통과가 확인된 마지막 실행은 2026-10-03 이다 — SM-X910
 * (Android 16)에서 `am instrument -e class …ImeInputCoordinatorInputConnectionTest` 를 기본
 * 입력기만 바꿔 가며 돌렸다. 삼성 HoneyBoard 5.9.30.97 바인딩 3회, Gboard 18.4.1 바인딩 15회
 * (평소 상태 10회 — 그중 첫 회는 입력기 전환 직후라 Gboard 의 입력 뷰 생성이 첫 케이스 실행과
 * 겹쳤다 — 와, 입력기 프로세스를 강제 종료해 콜드 시작시킨 5회)가 모두 `OK (6 tests)` 였다.
 * 여섯 케이스(IC-1 · IC-2 · IC-3 · IC-4 · IC-6 · IC-7) 각각 통과했고 실패 · 건너뜀은 0 이다.
 * instrumented 테스트는 정기적으로 실행되지 않으므로, 그 뒤 이 하니스가 구동하는 코드(조립
 * 코드 · [ImeInputCoordinator] 와 그 판정 함수(`ImeBufferGuards.kt` 의 편집 건전성 판정과 재동기
 * 판정) · 키 라우팅 [handleEditorPreviewKey] · 실 편집 파이프라인)나 입력기가 바뀌면 다시
 * 돌리기 전까지 기기 통과는 확인되지 않는다. 기기가 붙지 않은 환경에서는 instrumented 실행
 * 자체가 불가하므로 그 환경에서 확인되는 것은 **androidTest 컴파일 게이트**까지다. 실
 * `InputConnection` 을 구동하는 유일한 androidTest 다 —
 * `app/src/androidTest` 에서 `onCreateInputConnection` · `setComposingText` · `commitText` 를
 * 호출하는 곳은 이 파일뿐이고, `EditorImeFocusOwnershipTest.kt` 는 `androidTest` 가 아니라
 * `src/test` 의 Robolectric 노드 테스트라 실 `InputConnection` 을 구동하지 않는다.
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
 * 밖에서 직접 취득한 것이라, editor 세션에 대해 **하니스 자신이 제2 writer** 다. 디바이스에
 * 바인딩된 입력기는 같은 세션의 selection/composition 통보(`onUpdateSelection`)를 받으므로,
 * 하니스가 연 조합 구간에 반응할 수 있다. 반응은 입력기마다 다르다(위 실행 게이트와 같은 기기 ·
 * 입력기 버전의 측정. 배치 없이 조합을 나눠 연 시퀀스는 이 클래스에 없는 임시 테스트로 따로
 * 돌렸다 — HoneyBoard 바인딩 3회 · Gboard 바인딩 10회):
 *
 * - **삼성 HoneyBoard** 는 조합 통보를 받을 때마다 수 ms 안에 `finishComposingText` 로 조합을
 *   닫는다. 매번 그렇게 하는 결정적 반응이다.
 * - **Gboard** 는 평소에는 조합을 닫거나 지우지 않는다. 다만 입력 뷰를 처음 만드는 콜드 시작
 *   중에는 통보에 대한 첫 반응이 수십~수백 ms 늦어진다. 배치 없이 조합을 나눠 연 시퀀스에서
 *   그 늦은 반응이 아직 열린 조합에 닿은 1회는 조합 텍스트가 지워져 문서가 비었다(평소 상태
 *   0/8 · 콜드 시작 1/2). 지운 쪽은 Gboard 로 보지만, 어떤 `InputConnection` 호출이었는지는
 *   특정되지 않았다.
 *
 * 따라서 조합 시퀀스를 구성하는 케이스(IC-1)는 조합 중간 상태가 통보되지 않도록
 * `beginBatchEdit`/`endBatchEdit` 로 원자화한다. 그 필요는 HoneyBoard 에서 실증됐다. Gboard 의
 * 콜드 시작 개입을 배치가 막는지는 확인되지 않았다. 그 대가로 조합 구간 안의 치환(자모→음절)이
 * 실 `InputConnection` 을 거쳐 호출마다 coordinator 에 전달되는 구간은 이 하니스가 관측하지
 * 않는다 — 그 구간은 바인딩된 IME 가 없어 원자화가 필요 없는 Robolectric 클래스
 * `ImeInputCoordinatorRealInputConnectionComposingTest` 가 지킨다.
 *
 * 이 하니스가 판별하지 않는 것(known limitation):
 *
 * - 단언은 문서 문단과 버퍼만 본다. 그래서 입력기마다 다른 내부 경로(조합을 닫는 주체, 값
 *   변경이 coordinator 에 도착하는 건수)는 가리지 않는다 — IC-1 · IC-3 · IC-6 이 입력기에 따라
 *   다른 경로로 같은 단언에 도달한다.
 * - 기대 에코 억제(`verdict=SuppressEcho`)는 측정한 두 입력기 바인딩 어디에서도 발화하지
 *   않았다(위 측정 18회 모두 0건). 억제 발화의 실증은 실기기 manual 로그가 담당한다.
 * - Gboard 콜드 시작이 IC-1 의 열린 조합 창 중 느린 쪽과 겹치는 조건은 시험되지 않았다(IC-1
 *   KDoc 참조).
 */
@RunWith(AndroidJUnit4::class)
class ImeInputCoordinatorInputConnectionTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var viewModel: EditorViewModel
    private lateinit var coordinator: ImeInputCoordinator

    /**
     * 실 [EditorViewModel] + 실 [EditorEngineImpl] + 실 [LayoutEngineImpl](실 디바이스 Android
     * Paint 기반 측정 [AndroidTextMeasurement] 과 줄바꿈 [LineBreaker])을 구동해 [coordinator] 를
     * 만든다. Koin scope 를 거치지 않고 `di/ViewModelModule.kt` 의 `EditorDependencies` factory
     * 가 조립하는 것과 동일한 의존성 그래프를 직접 구성한다(production 조립 순서 재현).
     */
    private fun buildRealPipeline() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext

        val fontResolver = FontResolver(context.assets)
        // 측정 전용 풀 — 정준 DPI 고정. 이 하네스는 텍스트 측정/줄바꿈만 구동하므로 매체
        // (화면) DPI 는 필요 없다.
        val paintPool = PaintPool.measurement(fontResolver)
        val formulaFonts = object : FormulaFontIdentity { override val fontDigest: String = "instrumented-formula-font" }
        val textMeasurement = AndroidTextMeasurement(paintPool)
        val lineBreaker = LineBreaker(textMeasurement, formulaFonts)
        val layoutEngine = LayoutEngineImpl(textMeasurement, lineBreaker, formulaFonts = formulaFonts, logger = NoOpLogger)

        val document = layoutEngine.layoutDocument(Document.createEmpty())

        val policy = CursorPolicy.default()
        val editorEngine = EditorEngineImpl(
            layoutEngine = layoutEngine,
            undoStack = DefaultUndoStack(bufferWindowMs = policy.insertBufferWindowMs),
            pageTranslation = DefaultElementPageTranslation()
        )

        viewModel = EditorViewModel(editorEngine = editorEngine, initialDocument = document, initialBodies = MemoryBodyStore())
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
                        onClipboardAction = {},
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
     * IC-1 — **배치 원자화 시퀀스**. 하나의 배치에 묶인 두 `setComposingText` 가 값 하나로 접혀
     * [ImeInputCoordinator.onImeValueChange] 에 도착하고, 별도 블록의 `finishComposingText` 확정과
     * 함께 실 [EditorViewModel] dispatch 를 거쳐 문서에 반영된다.
     *
     * 재현하는 interleave: `beginBatchEdit → setComposingText("ㄱ") → setComposingText("가") →
     * endBatchEdit` 로 두 `setComposingText` 호출을 하나의 배치에 묶어 조합 중간 상태("ㄱ")를
     * 세션에 통보하지 않은 뒤, `finishComposingText` 를 별도 블록에서 호출해 확정한다.
     *
     * **배치가 필요한 이유(제2 writer 전제)**: 이 하니스는 [obtainRealInputConnection] 이
     * `View.onCreateInputConnection` 을 직접 호출해 시스템 IMM 핸드셰이크 밖에서 실
     * `InputConnection` 을 얻으므로, editor 세션에 대해 하니스 자신이 제2 writer 다. 디바이스에
     * 바인딩된 입력기는 같은 세션의 selection/composition 통보(`onUpdateSelection`)를 받고
     * 하니스가 연 조합 구간에 반응할 수 있다(반응의 입력기별 차이는 클래스 KDoc "재현 범위와
     * 한계"). 이 배치 없이 두 `setComposingText` 를 개별 블록으로 나눠 호출하면 첫 호출("ㄱ")이
     * flush 되는 순간 그 통보가 나간다. 그 뒤의 결과는 입력기마다 다르다:
     *
     * - 삼성 HoneyBoard 바인딩: HoneyBoard 가 통보를 받자마자 `finishComposingText` 로 조합 구간을
     *   닫아 두 번째 호출("가")이 REPLACE 가 아니라 INSERT 로 적용된다 — 문서가 "가" 가 아니라
     *   "ㄱ가" 가 된다(배치 없는 시퀀스로 3회 모두 재현). 이 배치의 근거가 이 반응이다.
     * - Gboard 바인딩: 같은 배치 없는 시퀀스가 평소에는 통과했다. 다만 Gboard 콜드 시작과 겹친
     *   1회는 조합 텍스트가 지워져 문서가 "" 가 됐다(10회 중 1회). 이 실패를 배치가 막는지는
     *   확인되지 않았다(아래 단락).
     *
     * 배치가 없애는 것은 조합 중간 상태("ㄱ")에 대한 반응이지 반응 자체가 아니다. 배치 flush 뒤의
     * "가" 조합도 통보되며, HoneyBoard 는 그것도 수 ms 안에 닫는다 — 닫히는 값이 이미 "가" 라
     * 결과가 맞을 뿐이다. Gboard 는 평소 그 통보에 반응하되 조합을 건드리지 않는다. 블록 1
     * (`endBatchEdit`) 뒤 블록 2(`finishComposingText`)까지 "가" 조합이 열려 있으며, Gboard
     * 바인딩에서 그 창은 측정 15회 중 12회가 36~39ms, 3회(모두 평소 상태)가 250~279ms 였다
     * (HoneyBoard 바인딩에서는 HoneyBoard 가 수 ms 안에 닫아 창이 남지 않는다). Gboard 콜드
     * 시작이 그 느린 창과 겹치는 조건은 시험되지 않았다 — 콜드 시작이 겹친 6회(입력기 프로세스를
     * 강제 종료한 5회와 입력기 전환 직후의 첫 회)는 모두 빠른 창이었고, 늦어진 Gboard 의 첫
     * 반응은 조합이 닫힌 뒤에 도착했다.
     *
     * **이 케이스가 고정하지 않는 것**: 배치는 두 `setComposingText` 를 단일 `onValueChange` 로
     * 접으므로 coordinator 가 보는 diff 는 `ImeTextDiff.InsertText("가")` 하나뿐이다 — 조합 구간
     * 안의 자모→음절 `ImeTextDiff.Replace` 축은 이 케이스에서 관측되지 않는다. 그 축은 두 곳이
     * 나눠 지킨다. 치환의 diff 산출 · 명령 사상은 순수 diff 테스트 `ImeTextDiffTest` 가, coordinator
     * 가 조합 갱신 값을 수락해 문서에 반영하는 것은 coordinator 를 직접 호출하는 테스트
     * (`ImeInputCoordinatorTest` · `ImeInputCoordinatorResyncTest` ·
     * `ImeInputCoordinatorEchoSuppressionTest`)가 지킨다. 실 `InputConnection` 이 조합 갱신을 값
     * 하나로 접지 않고 호출마다 전달하는 구간은 Robolectric 클래스
     * `ImeInputCoordinatorRealInputConnectionComposingTest` 가 지킨다 — 그 계층에는 바인딩된 IME 가
     * 없어 배치 없는 원래 시퀀스를 보낼 수 있다.
     */
    @Test
    fun ic1_batchedComposingSequence_foldsIntoSingleValue_commitsToDocument() {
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
     * 바인딩된 입력기가 하니스가 연 조합 구간에 개입하는 위험(클래스 KDoc "재현 범위와 한계")이
     * 이 케이스에는 성립하지 않는다 — 배치 없이 성립하는 것은 우연이 아니라 조합 구간 부재라는
     * 이유다. 관측 범위로 말하면, HoneyBoard 의 즉시 닫기는 닫을 조합이 없어 일어나지 않고,
     * Gboard 콜드 시작 중의 삭제도 관측된 1회는 열린 조합을 대상으로 했다. 이 케이스는 측정한
     * 두 입력기 바인딩 모두에서 통과했다.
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
     * **입력기 바인딩 아래의 실제 경로**: 조합을 누가 닫느냐가 입력기마다 다르다.
     *
     * - 삼성 HoneyBoard 바인딩: 이 케이스가 통과하는 경로는 `finalizeComposingIfActive` 의 text
     *   보존 close 를 거치지 않는다 — 최초 `setComposingText` flush 직후 2~3ms 만에 composition 이
     *   `set→null` 로 전이한다(`diff=NoChange`). 하니스가 제2 writer 로 연 조합 구간을
     *   HoneyBoard 가 세션 통보로 보고 `finishComposingText` 로 닫은 것이며(IC-1 의 배치 근거와
     *   같은 반응), 이 전이는 `begin → finishComposingText → sendKeyEvent` 블록보다 앞선다.
     *   따라서 그 블록 안의 `finalizeComposingIfActive` 는 `composing=false staged=false` 로
     *   no-op 이고, 뒤이은 `resetBuffer` 가 `arms=true` 로 무장하는 근거는 그 no-op 이 아니라
     *   HoneyBoard 발 close 가 이미 세운 `closedComposingText` staging 이다 — text 보존 close 는
     *   일어나되 주체가 `finalizeComposingIfActive` 가 아니다.
     * - Gboard 바인딩: Gboard 는 이 조합을 닫지 않으므로 블록 2 에 들어설 때까지 조합이 열려
     *   있다. 그 블록 안의 `finalizeComposingIfActive` 가 `composing=true staged=true` 로 text
     *   보존 close 를 하고(`set→null`), 뒤이은 `resetBuffer` 가 그 staging 으로 `arms=true`
     *   무장한다.
     *
     * 최종 단언(문단 분리 + 버퍼 공백)은 두 경로 모두에서 성립한다: Enter 라우팅의
     * `InsertParagraphBreak` dispatch 는 close 주체와 무관하게 진행되고, `resetBuffer` 의 무장은
     * 어느 close 가 staging 을 세웠든 동일하다.
     *
     * **함수명 "SuppressesEcho" 의 범위**: 이 케이스가 고정하는 것은 배치 경계를 넘나드는 키
     * 선행 순서에서도 문단 분리와 버퍼 무장이 성립한다는 것이지 에코 억제 발화 자체가 아니다 —
     * 실행 구간의 `verdict=SuppressEcho` 는 0건이다(억제할 에코 자체가 도착하지 않는다). 함수명은
     * 테스트 ID 안정성을 위해 유지하고, 억제 발화의 실증은 실기기 manual 로그의
     * `verdict=SuppressEcho` 채록이 담당한다.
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

    // IC-5 — N13(recomposition 이 flush 를 앞선다)는 이 하니스에 두지 않는다. 실 InputConnection
    // 배치 타이밍만으로는 recomposition 선행 순서를 디바이스 스케줄러에 의존하지 않고 강제할
    // 수단이 없기 때문이다. N13 커버리지는 JVM 결정론적 하니스인
    // `ImeInputCoordinatorEchoSuppressionTest` 의 `EC-5`(reset 뒤 빈 값 선행 도착이 토큰을 자연
    // 무효화한다)가 담당한다.

    /**
     * IC-6 — **Gboard 형**. 재현하는 interleave: `setComposingText → finishComposingText` 로
     * confirm 한 뒤(개행과 무관한 확정), 별도 배치에서 `commitText("\n")` 로 개행 문자를
     * 직접 커밋한다 — 키 채널이 아니라 텍스트 채널로 개행이 도착하는 경로(Gboard 관측형)이며,
     * 도메인 개행 정규화(`InsertText("\n")` → `InsertParagraphBreak` 분해)가 문단을 분리하고
     * dispatch 루프 말미의 문단 경계 횡단 재동기가 버퍼를 비운다.
     *
     * 이름의 "Gboard 형" 은 개행이 텍스트 채널로 도착하는 채널 모양을 가리키며, 바인딩된 입력기와
     * 무관하다 — 이 케이스는 삼성 HoneyBoard · Gboard 바인딩 모두에서 통과했다.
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
     * IC-7 — **EditorInfo 계약 비트**(층2). `onCreateInputConnection(EditorInfo())` 가 in-place 로
     * 채우는 값에서 3 불리언만 단언한다(전체 값 리터럴 비교는 하지 않는다 — 플랫폼/버전별 부가
     * 플래그 변동에 취약해지지 않도록): (1) `inputType` 이 `TYPE_TEXT_FLAG_MULTI_LINE` 비트를
     * 켠다 (2) `imeOptions` 가 `IME_FLAG_NO_ENTER_ACTION` 비트를 켠다 (3) `imeOptions` 의 액션
     * 마스크가 `IME_ACTION_UNSPECIFIED` 다 — 편집 화면이 IME 필드에 액션 채널을 결선하지 않고
     * 플랫폼 기본값을 그대로 쓴다는 계약의 층2(디바이스 실행) 가드.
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
