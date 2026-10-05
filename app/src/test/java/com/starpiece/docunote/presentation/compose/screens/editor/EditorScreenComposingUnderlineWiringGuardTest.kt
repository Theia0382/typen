package com.starpiece.docunote.presentation.compose.screens.editor

import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.editor.CursorPrecedingText
import com.starpiece.docunote.presentation.compose.screens.layers.ComposingUnderlineLayerTestTags
import com.starpiece.docunote.presentation.compose.screens.layers.CursorLayerTestTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 실 `EditorScreenHost`(실 Koin 그래프 · 실 [EditorViewModel] · 실 IME coordinator · 실 `EditorCanvas`)를
 * 호스팅하고 IME 통로 필드의 실 입력 연결로 조합을 보내, 조합 중인 글자 아래 표지 레이어가 마운트되는지
 * — 즉 `EditorScreen` 이 coordinator 의 조합 범위를 `EditorCanvas` 로 내려보내는지 — 봉인하는
 * guard-first 테스트.
 *
 * # 입력 연결의 출처
 *
 * 페이지 tap 으로 IME 세션을 활성화한 뒤, focus 를 쥔 IME 통로 필드 노드의 루트 Compose View 에서
 * `onCreateInputConnection` 을 직접 호출해 얻는다 — 실기기의 IME 가 받는 것과 같은 텍스트 필드 입력
 * 연결 구현체를 테스트가 구동한다(`ImeInputCoordinatorRealInputConnectionComposingTest` 와 같은 방법).
 * Robolectric 에는 바인딩된 IME 가 없어 실 IME 의 반응(조합 리셋 등)은 관측하지 않는다. 호출 하나를
 * UI 스레드 블록 하나로 보내고 블록마다 메인 루퍼를 소진한다.
 *
 * # 오라클
 *
 * 실 VM 의 커서 앞 1자(수기 리터럴) · 표지 레이어 · caret 레이어 노드 태그의 존재/부재.
 *
 * # 다리
 *
 * - **W-1**: `setComposingText("가")` — ① 문서에 "가" 가 들어간다(IME → 문서 결선 — 표지와 무관한
 *   전제) ② 표지 레이어와 caret 이 함께 있다.
 * - **W-2**: `setComposingText("가")` 뒤 표지 레이어가 있고, 이어 `finishComposingText()` 하면 글자는
 *   남고 표지 레이어가 없다 — 조합이 끝나면 표지가 사라지는 전이를 한 테스트 안에서 잰다.
 * - **W-3** (대조): `commitText("a")`(조합 없음) — 문서에 "a" 가 들어가고 표지 레이어가 없다.
 *
 * **pre-fix RED**: coordinator 의 조합 범위 질의 · 표지 레이어 · `EditorCanvas` 결선은 있으나
 * `EditorScreen` 이 조합 범위를 `EditorCanvas` 로 넘기지 않는 상태에서는 W-1 ② · W-2 의 확정 전
 * 단언이 표지 레이어 부재로 실패한다(W-1 ① · W-3 은 통과).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class EditorScreenComposingUnderlineWiringGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /** 문서 1쪽 편집 화면을 호스팅하고 IME 세션을 활성화한 뒤 실 입력 연결과 VM 을 돌려준다. */
    private fun hostAndObtainInputConnection(): Pair<InputConnection, EditorViewModel> {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        PageNavigationGuardHarness.assertSessionActive(composeTestRule, "페이지 tap 뒤 IME 세션")

        val field = PageNavigationGuardHarness.focusedTextFieldNode(composeTestRule, "IME 통로 필드")
        val hostView = (field.root as ViewRootForTest).view
        var connection: InputConnection? = null
        composeTestRule.runOnUiThread { connection = hostView.onCreateInputConnection(EditorInfo()) }
        return requireNotNull(connection) {
            "전제 실패 — focus 를 쥔 IME 통로 필드의 루트 View 가 입력 연결을 돌려주지 않았다"
        } to editorViewModel
    }

    /** 호출 하나를 UI 스레드 블록 하나로 보내고, 블록마다 메인 루퍼를 소진한다. */
    private fun InputConnection.sendInSeparateBlocks(vararg steps: InputConnection.() -> Unit) {
        steps.forEach { step ->
            composeTestRule.runOnUiThread { step() }
            composeTestRule.waitForIdle()
        }
    }

    private fun EditorViewModel.oneCharBeforeCursor(): String? =
        CursorPrecedingText.textBefore(document = document.value, cursor = cursor.value, maxChars = 1)

    @Test
    fun w1_composingText_reachesDocument_andShowsUnderlineWithCaret() {
        val (inputConnection, editorViewModel) = hostAndObtainInputConnection()

        inputConnection.sendInSeparateBlocks({ setComposingText("가", 1) })

        assertWithMessage("① 조합 글자가 문서의 커서 앞에 들어가야 한다(IME → 문서 결선)")
            .that(editorViewModel.oneCharBeforeCursor()).isEqualTo("가")
        composeTestRule.onNodeWithTag(ComposingUnderlineLayerTestTags.UNDERLINE_CANVAS).assertExists()
        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertExists()
    }

    @Test
    fun w2_finishComposing_hidesUnderline() {
        val (inputConnection, editorViewModel) = hostAndObtainInputConnection()

        inputConnection.sendInSeparateBlocks({ setComposingText("가", 1) })
        // 전이의 출발점 — 확정 전에는 표지가 있다(같은 테스트 안에서 "있다가 사라짐" 을 잰다).
        composeTestRule.onNodeWithTag(ComposingUnderlineLayerTestTags.UNDERLINE_CANVAS).assertExists()

        inputConnection.sendInSeparateBlocks({ finishComposingText() })

        assertWithMessage("확정 뒤에도 글자는 남는다")
            .that(editorViewModel.oneCharBeforeCursor()).isEqualTo("가")
        composeTestRule.onNodeWithTag(ComposingUnderlineLayerTestTags.UNDERLINE_CANVAS).assertDoesNotExist()
    }

    @Test
    fun w3_commitWithoutComposing_hasNoUnderline() {
        val (inputConnection, editorViewModel) = hostAndObtainInputConnection()

        inputConnection.sendInSeparateBlocks({ commitText("a", 1) })

        assertWithMessage("조합 없는 입력도 문서에 들어간다")
            .that(editorViewModel.oneCharBeforeCursor()).isEqualTo("a")
        composeTestRule.onNodeWithTag(ComposingUnderlineLayerTestTags.UNDERLINE_CANVAS).assertDoesNotExist()
    }
}
