package com.starpiece.typen.presentation.compose.toolbar

import com.starpiece.typen.document.Emu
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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.MarginPreset
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.core.ui.theme.TypenTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * LAYOUT 탭 mm 필드의 붙여넣기가 IME 편집 명령에 되돌려지지 않는지 판정하는 가드
 * (editor Spec §26.4).
 *
 * # 결함 기제
 *
 * 값 문자열을 받는 텍스트 필드는 IME 편집 명령을 별도 버퍼에 적용해 값을 만들고, 그 버퍼는 다음
 * 재구성 때에야 새 값으로 재설정된다. 하드웨어 Ctrl+V 와 텍스트 메뉴 붙여넣기는 그 버퍼를 거치지
 * 않고 값만 바꾸므로, 다음 재구성 전에 IME 편집 명령이 한 건이라도 오면 버퍼에 남아 있던 붙여넣기
 * 전 텍스트가 다시 올라와 붙여넣기가 사라진다. 상태 기반 필드는 붙여넣기와 IME 명령이 한 상태를
 * 편집하므로 되울림이 없다.
 *
 * # 하네스
 *
 * - 하드웨어 Ctrl+V 와 텍스트 메뉴 붙여넣기는 같은 필드 붙여넣기 함수를 탄다. Robolectric 의 키
 *   문자 사상은 Ctrl 을 무시해 Ctrl+V 키가 문자 입력이 되므로, 필드의 붙여넣기 의미 동작으로 그
 *   함수에 닿는다
 * - IME 편집 명령은 필드 focus 뒤 루트 View 의 `onCreateInputConnection` 으로 얻은 활성 입력 세션에
 *   보낸다(조합 확정 명령 — 실 IME 가 조합 상태를 끝낼 때 보내는 것과 같은 종류)
 * - IME 명령이 이 필드에 닿는지는 붙여넣기 전에 먼저 확인한다 — 활성 입력 세션이 필드의 전체
 *   선택을 그대로 읽어야 한다(세션이 필드에 닿지 않으면 IME 명령이 아무것도 바꾸지 못해 되울림
 *   판정이 공허 통과한다)
 * - 붙여넣기와 IME 명령은 **같은 UI 스레드 차례**에 보낸다 — 사이에 재구성이 끼면 값 문자열 필드
 *   에서도 버퍼가 먼저 재설정돼 되울림이 사라진다(공허 통과). IME 명령이 없는 같은 절차를 대조로
 *   두어, 실패 원인이 되울림임을 분리한다
 * - 확정은 소프트 완료(`performImeAction`)로 일으킨다 — mm 필드의 확정 트리거는 blur 단독이고
 *   완료는 그 blur 를 일으킨다. 마운트 시점의 무변경 보고를 빼려고 붙여넣기 직전 확정 기록 크기를
 *   기준으로 잡는다
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h800dp-land")
class MmFieldPasteEchoGuardTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private val committed = mutableListOf<PageMargins>()

    /** 여백 4면이 모두 40 mm(1,440,000 EMU)인 사용자 정의 여백으로 LAYOUT 탭만 호스팅한다. */
    private fun hostLayoutTab() {
        val seed = PageMargins(left = Emu(1_440_000L), top = Emu(1_440_000L), right = Emu(1_440_000L), bottom = Emu(1_440_000L))
        composeRule.setContent {
            TypenTheme {
                LayoutTab(
                    currentPageSettings = PageSettings(margins = seed),
                    onPageSettingsChanged = { committed += it.margins },
                    selectedMarginPreset = MarginPreset.CUSTOM,
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp),
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun leftField(): SemanticsNodeInteraction = composeRule.onNodeWithText("좌측")

    private fun text(node: SemanticsNodeInteraction): String? =
        node.fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text

    /**
     * 필드 전체를 선택한 뒤, 같은 UI 스레드 차례에 붙여넣기와(선택적으로) IME 조합 확정 명령을 보낸다.
     *
     * @param selectedBeforePaste 붙여넣기 직전 필드에 보이는 텍스트 — 활성 입력 세션이 읽는 선택과 대조한다.
     */
    @OptIn(ExperimentalTestApi::class)
    private fun selectAllThenPaste(
        node: SemanticsNodeInteraction,
        selectedBeforePaste: String,
        clip: String,
        imeCommandAfterPaste: Boolean,
    ) {
        node.performTextInputSelection(TextRange(0, text(node)?.length ?: 0))
        composeRule.waitForIdle()
        val hostView = (node.fetchSemanticsNode().root as ViewRootForTest).view
        hostView.context.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("mm", clip))
        val inputConnection = hostView.onCreateInputConnection(EditorInfo())
        assertWithMessage("전제 실패 — 필드 focus 뒤 활성 입력 세션의 InputConnection 이 없다")
            .that(inputConnection).isNotNull()
        val selectedViaSession = composeRule.runOnUiThread { inputConnection!!.getSelectedText(0)?.toString() }
        assertWithMessage("전제 실패 — 활성 입력 세션이 이 필드의 전체 선택을 읽지 않는다(IME 명령이 필드에 닿지 않는다)")
            .that(selectedViaSession).isEqualTo(selectedBeforePaste)
        val paste = node.fetchSemanticsNode().config.getOrNull(SemanticsActions.PasteText)?.action
        assertWithMessage("전제 실패 — 필드에 붙여넣기 의미 동작이 없다").that(paste).isNotNull()
        composeRule.runOnUiThread {
            paste!!.invoke()
            if (imeCommandAfterPaste) inputConnection!!.finishComposingText()
        }
        composeRule.waitForIdle()
    }

    private fun focusLeftField() {
        leftField().performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun `붙여넣기 직후 재구성 전에 온 IME 편집 명령이 붙여넣기 전 값을 되울리지 않는다`() {
        hostLayoutTab()
        focusLeftField()
        val baseline = committed.size

        selectAllThenPaste(leftField(), selectedBeforePaste = "40", clip = "25", imeCommandAfterPaste = true)

        assertWithMessage("붙여넣기 뒤 IME 명령이 칸을 붙여넣기 전 값으로 되돌렸다")
            .that(text(leftField())).isEqualTo("25")
        leftField().performImeAction()
        composeRule.waitForIdle()
        val afterCommit = committed.drop(baseline).map { it.left }
        assertWithMessage("완료가 붙여넣은 25 mm(900,000 EMU) 한 건으로 확정되지 않았다 — 실제=$afterCommit")
            .that(afterCommit.map { it.value }).containsExactly(900_000L)
    }

    @Test
    fun `IME 편집 명령이 없으면 붙여넣은 값이 그대로 확정된다`() {
        hostLayoutTab()
        focusLeftField()
        val baseline = committed.size

        selectAllThenPaste(leftField(), selectedBeforePaste = "40", clip = "25", imeCommandAfterPaste = false)

        assertWithMessage("IME 명령 없는 붙여넣기가 칸에 반영되지 않았다")
            .that(text(leftField())).isEqualTo("25")
        leftField().performImeAction()
        composeRule.waitForIdle()
        val afterCommit = committed.drop(baseline).map { it.left }
        assertWithMessage("완료가 붙여넣은 25 mm(900,000 EMU) 한 건으로 확정되지 않았다 — 실제=$afterCommit")
            .that(afterCommit.map { it.value }).containsExactly(900_000L)
    }

    @Test
    fun `편집해 둔 값 위에 붙여넣은 뒤 IME 편집 명령이 와도 붙여넣은 값이 확정된다`() {
        hostLayoutTab()
        focusLeftField()
        leftField().performTextReplacement("3")
        composeRule.waitForIdle()
        val baseline = committed.size

        selectAllThenPaste(leftField(), selectedBeforePaste = "3", clip = "25", imeCommandAfterPaste = true)
        leftField().performImeAction()
        composeRule.waitForIdle()

        val afterCommit = committed.drop(baseline).map { it.left }
        assertWithMessage(
            "되울림이 붙여넣기를 지우고 편집해 둔 3 mm 를 확정했거나 확정이 없다 — 기대 900,000 EMU(25 mm), 실제=$afterCommit"
        ).that(afterCommit.map { it.value }).containsExactly(900_000L)
    }
}
