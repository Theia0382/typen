package com.starpiece.docunote.presentation.compose.util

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
 * 게이트(M-1~M-6)로 이연한다. 이 프로젝트 최초의 IME 관련 androidTest 다 — 기존
 * `EditorImeFocusOwnershipTest.kt` 는 `androidTest` 가 아니라 `src/test` 의 Robolectric 노드
 * 테스트라 실 `InputConnection` 을 구동하지 않는다.
 *
 * # 재현 범위와 한계
 *
 * 본 하니스는 [ImeInputCoordinator] 를 실제 `EditorScreen` 배선(Handle 분기 `resetBuffer()` /
 * `handleEditorPreviewKey` / `onTapDispatched`)과 독립적으로 구동한다 — `EditorScreen` 이 어떻게
 * coordinator 를 호출하는지(호출 지점·순서)는 본 하니스가 아니라 실기기 manual 이 담당한다(이
 * 경계는 `ImeInputCoordinatorTest` KDoc 과 동형).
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
     */
    private fun composeAndFocus() {
        buildRealPipeline()
        composeTestRule.setContent {
            val focusRequester = remember { FocusRequester() }
            Box {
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
     */
    private fun obtainRealInputConnection(): InputConnection {
        val decorView = composeTestRule.activity.window.decorView
        val composeView = requireNotNull(findAndroidComposeView(decorView)) {
            "AndroidComposeView 를 View 트리에서 찾지 못했다"
        }
        var connection: InputConnection? = null
        composeTestRule.runOnUiThread {
            connection = composeView.onCreateInputConnection(EditorInfo())
        }
        return requireNotNull(connection) {
            "실 InputConnection 을 생성하지 못했다 — BasicTextField 가 IME 세션을 시작하지 않았을 " +
                "가능성"
        }
    }

    private fun documentText(): String =
        (viewModel.document.value.pages.first() as PermanentPage)
            .flow.paragraphs.first()
            .runs.joinToString("") { it.text }

    /**
     * IC-1 — 실 `InputConnection.setComposingText` 조합 시퀀스 + `finishComposingText` 확정이
     * [ImeInputCoordinator.onImeValueChange] 를 거쳐 실 [EditorViewModel] dispatch 로 도달해
     * 문서에 반영된다.
     */
    @Test
    fun ic1_realInputConnection_setComposingText_thenFinish_commitsToDocument() {
        composeAndFocus()
        val inputConnection = obtainRealInputConnection()

        composeTestRule.runOnUiThread { inputConnection.setComposingText("ㄱ", 1) }
        composeTestRule.waitForIdle()

        composeTestRule.runOnUiThread { inputConnection.setComposingText("가", 1) }
        composeTestRule.waitForIdle()

        composeTestRule.runOnUiThread { inputConnection.finishComposingText() }
        composeTestRule.waitForIdle()

        assertThat(documentText()).isEqualTo("가")
    }

    /**
     * IC-2 — 실 `InputConnection.commitText` 로 확정 삽입 후 `deleteSurroundingText` 가 실
     * [ImeInputCoordinator.onImeValueChange] diff 를 거쳐 문서에서 문자를 제거한다.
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
}
