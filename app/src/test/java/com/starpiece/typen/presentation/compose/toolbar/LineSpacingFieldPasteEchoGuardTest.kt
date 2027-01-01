package com.starpiece.typen.presentation.compose.toolbar

import android.content.ClipData
import android.content.ClipboardManager
import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.TextAlignment
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.core.ui.theme.TypenTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.Pt

/**
 * HOME 탭 줄 간격 칸의 붙여넣기 되울림 — 붙여넣기 직후 같은 UI 스레드 차례(재구성 전)에 IME 편집 명령이 와도
 * 칸이 붙여넣기 전 값으로 돌아가지 않고 붙여넣은 값이 확정되는지.
 *
 * 값 문자열을 받는 텍스트 필드는 IME 편집 명령을 다음 재구성 때 재설정되는 별도 버퍼에 적용해, 붙여넣기 직후 온
 * IME 명령이 이전 텍스트를 다시 올린다. 상태 기반 칸은 붙여넣기와 IME 가 한 상태를 편집해 그 경로가 없다.
 * IME 명령이 없는 대조 leg 는 두 결선 모두에서 통과한다(LAYOUT 탭 mm 칸 가드와 같은 하네스).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h1280dp-land")
class LineSpacingFieldPasteEchoGuardTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private val committed = mutableListOf<Float>()

    /** 줄 간격 1.5 인 HOME 탭만 호스팅한다. */
    private fun hostHomeTab() {
        composeRule.setContent {
            TypenTheme {
                HomeTab(
                    isBold = false,
                    isItalic = false,
                    isUnderline = false,
                    isStrikethrough = false,
                    currentFontSize = Pt(12f),
                    currentColor = 0xFF000000.toInt(),
                    customStartColor = 0xFF000000.toInt(),
                    onFormatToggled = { _, _ -> },
                    onFontSizeChanged = {},
                    currentAlignment = TextAlignment.LEFT,
                    currentLineSpacing = 1.5f,
                    onAlignmentChanged = {},
                    onLineSpacingChanged = { committed += it },
                    onColorSelected = {},
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun field(): SemanticsNodeInteraction = composeRule.onNodeWithTag(LineSpacingFieldTags.FIELD)

    private fun text(node: SemanticsNodeInteraction): String? =
        node.fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text

    /** 칸 전체를 선택한 뒤 같은 UI 스레드 차례에 붙여넣기와(선택적으로) IME 조합 확정 명령을 보낸다. */
    @OptIn(ExperimentalTestApi::class)
    private fun selectAllThenPaste(clip: String, imeCommandAfterPaste: Boolean) {
        val node = field()
        node.performTextInputSelection(TextRange(0, text(node)?.length ?: 0))
        composeRule.waitForIdle()
        val hostView = (node.fetchSemanticsNode().root as ViewRootForTest).view
        hostView.context.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("spacing", clip))
        val inputConnection = hostView.onCreateInputConnection(EditorInfo())
        assertWithMessage("전제 실패 — 칸 focus 뒤 활성 입력 세션의 InputConnection 이 없다")
            .that(inputConnection).isNotNull()
        val selectedViaSession = composeRule.runOnUiThread { inputConnection!!.getSelectedText(0)?.toString() }
        assertWithMessage("전제 실패 — 활성 입력 세션이 이 칸의 전체 선택을 읽지 않는다")
            .that(selectedViaSession).isEqualTo("1.5")
        val paste = node.fetchSemanticsNode().config.getOrNull(SemanticsActions.PasteText)?.action
        assertWithMessage("전제 실패 — 칸에 붙여넣기 의미 동작이 없다").that(paste).isNotNull()
        composeRule.runOnUiThread {
            paste!!.invoke()
            if (imeCommandAfterPaste) inputConnection!!.finishComposingText()
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `an ime command right after a paste does not echo the value before the paste`() {
        hostHomeTab()
        field().performClick()
        composeRule.waitForIdle()

        selectAllThenPaste(clip = "2.5", imeCommandAfterPaste = true)

        assertWithMessage("붙여넣기 뒤 IME 명령이 칸을 붙여넣기 전 값으로 되돌렸다").that(text(field())).isEqualTo("2.5")
        field().performImeAction()
        composeRule.waitForIdle()
        assertWithMessage("완료가 붙여넣은 2.5 한 건으로 확정되지 않았다 — 실제=$committed").that(committed).containsExactly(2.5f)
    }

    @Test
    fun `a paste without an ime command is committed as pasted`() {
        hostHomeTab()
        field().performClick()
        composeRule.waitForIdle()

        selectAllThenPaste(clip = "2.5", imeCommandAfterPaste = false)

        assertWithMessage("IME 명령 없는 붙여넣기가 칸에 반영되지 않았다").that(text(field())).isEqualTo("2.5")
        field().performImeAction()
        composeRule.waitForIdle()
        assertWithMessage("완료가 붙여넣은 2.5 한 건으로 확정되지 않았다 — 실제=$committed").that(committed).containsExactly(2.5f)
    }
}
