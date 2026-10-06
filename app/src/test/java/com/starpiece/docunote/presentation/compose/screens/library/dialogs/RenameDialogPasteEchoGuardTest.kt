package com.starpiece.docunote.presentation.compose.screens.library.dialogs

import android.content.ClipData
import android.content.ClipboardManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 이름 바꾸기 대화상자 이름 칸의 붙여넣기가 IME 편집 명령에 되돌려지지 않는지 판정하는
 * 가드(Library Spec §11.5).
 *
 * # 결함 기제
 *
 * 값 문자열을 받는 텍스트 필드는 IME 편집 명령을 별도 버퍼에 적용해 값을 만들고, 그 버퍼는 다음
 * 재구성 때에야 새 값으로 재설정된다. 하드웨어 Ctrl+V 와 텍스트 메뉴 붙여넣기는 그 버퍼를 거치지
 * 않고 값만 바꾸므로, 다음 재구성 전에 IME 편집 명령이 한 건이라도 오면 붙여넣기 전 텍스트가 다시
 * 올라와 붙여넣기가 사라진다 — 한글 조합 중에 붙여넣으면 IME 가 조합을 끝내는 명령이 바로 그 자리에
 * 올 수 있다. 상태 기반 필드는 붙여넣기와 IME 명령이 한 상태를 편집하므로 되울림이 없다.
 *
 * # 하네스
 *
 * 붙여넣기는 필드의 붙여넣기 의미 동작으로(Robolectric 의 키 문자 사상은 Ctrl 을 무시한다), IME
 * 명령은 대화상자 창 루트 View 의 `onCreateInputConnection` 으로 얻은 활성 입력 세션에 보낸다.
 * 붙여넣기와 IME 명령은 같은 UI 스레드 차례에 보내고(사이에 재구성이 끼면 공허 통과), IME 명령이
 * 없는 같은 절차를 대조로 둔다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class RenameDialogPasteEchoGuardTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private val confirmed = mutableListOf<String>()

    private fun hostDialog() {
        composeRule.setContent {
            DocunoteTheme {
                RenameDialog(initialName = "원본이름", onConfirm = { confirmed += it }, onDismiss = {})
            }
        }
        composeRule.waitForIdle()
    }

    private fun nameField(): SemanticsNodeInteraction = composeRule.onNode(hasSetTextAction())

    private fun text(node: SemanticsNodeInteraction): String? =
        node.fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text

    private fun focusAndConnect(clip: String): InputConnection {
        nameField().performClick()
        composeRule.waitForIdle()
        val hostView = (nameField().fetchSemanticsNode().root as ViewRootForTest).view
        hostView.context.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("name", clip))
        val inputConnection = hostView.onCreateInputConnection(EditorInfo())
        assertWithMessage("전제 실패 — 칸 focus 뒤 활성 입력 세션의 InputConnection 이 없다")
            .that(inputConnection).isNotNull()
        return inputConnection!!
    }

    private fun pasteThen(inputConnection: InputConnection, imeCommandAfterPaste: Boolean) {
        val paste = nameField().fetchSemanticsNode().config.getOrNull(SemanticsActions.PasteText)?.action
        assertWithMessage("전제 실패 — 칸에 붙여넣기 의미 동작이 없다").that(paste).isNotNull()
        composeRule.runOnUiThread {
            paste!!.invoke()
            if (imeCommandAfterPaste) inputConnection.finishComposingText()
        }
        composeRule.waitForIdle()
    }

    @OptIn(ExperimentalTestApi::class)
    private fun selectAll() {
        nameField().performTextInputSelection(TextRange(0, text(nameField())?.length ?: 0))
        composeRule.waitForIdle()
    }

    @Test
    fun `붙여넣기 직후 재구성 전에 온 IME 편집 명령이 붙여넣기 전 이름을 되울리지 않는다`() {
        hostDialog()
        val inputConnection = focusAndConnect(clip = "붙인이름")
        selectAll()

        pasteThen(inputConnection, imeCommandAfterPaste = true)

        assertWithMessage("붙여넣기 뒤 IME 명령이 칸을 붙여넣기 전 이름으로 되돌렸다")
            .that(text(nameField())).isEqualTo("붙인이름")
        composeRule.onNodeWithText("확인").assertIsEnabled().performClick()
        composeRule.waitForIdle()
        assertWithMessage("확인이 붙여넣은 이름을 넘기지 않았다 — 실제=$confirmed")
            .that(confirmed).containsExactly("붙인이름")
    }

    @Test
    fun `한글 조합 중 붙여넣은 뒤 조합 확정 명령이 와도 붙여넣기가 남는다`() {
        hostDialog()
        val inputConnection = focusAndConnect(clip = "25")
        composeRule.runOnUiThread { inputConnection.setComposingText("ㄱ", 1) }
        composeRule.waitForIdle()
        assertWithMessage("전제 실패 — 조합 중 텍스트가 칸 끝에 붙지 않았다")
            .that(text(nameField())).isEqualTo("원본이름ㄱ")

        pasteThen(inputConnection, imeCommandAfterPaste = true)

        assertWithMessage("조합 확정 명령이 붙여넣기를 지웠다")
            .that(text(nameField())).isEqualTo("원본이름ㄱ25")
    }

    @Test
    fun `IME 편집 명령이 없으면 붙여넣은 이름이 남는다`() {
        hostDialog()
        val inputConnection = focusAndConnect(clip = "붙인이름")
        selectAll()

        pasteThen(inputConnection, imeCommandAfterPaste = false)

        assertWithMessage("IME 명령 없는 붙여넣기가 칸에 반영되지 않았다")
            .that(text(nameField())).isEqualTo("붙인이름")
    }
}
