package com.starpiece.docunote.presentation.compose.screens.editor

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.PersistableBundle
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.data.serializer.clipboard.JsonFlowFragmentCodec
import com.starpiece.docunote.domain.document.model.FormulaPiece
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.fragment.FlowFragment
import com.starpiece.docunote.domain.editor.fragment.FragmentParagraph
import com.starpiece.docunote.domain.editor.fragment.FragmentPiece
import com.starpiece.docunote.domain.formula.FormulaDisplay
import com.starpiece.docunote.presentation.view.MainActivity
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * [SystemTextClipboardHost] — Cut/Copy/Paste/Delete(Cut/Delete 는 [EditorCommand.DeleteSelection] dispatch, Cut/Copy 는
 * [SystemTextClipboardHost.clipboardWriter] seam 경유 원자적 쓰기 — 수식이 있으면 설명 extras 에 앱 전용 표현, Paste 는
 * `normalizeClipboardLineBreaks` 정규화 뒤 표현이 맞으면 조각 붙여넣기)·붙여넣기 활성 술어(`canPaste` — `text/plain` ∨
 * `text/html`) 단위 검증, 그리고 [MainActivity] 가 합성 루트에 provide 하는 host 가 이 구현인지.
 *
 * host 는 애플리케이션 문맥으로 만든다 — 클립보드 서비스 조회와 확인 Toast 만 문맥을 쓰고, 동작은 그 서비스와 인자로
 * 받는 [EditorViewModel] mock 만으로 완결된다.
 */
@RunWith(RobolectricTestRunner::class)
class SystemTextClipboardHostTest : BaseTest() {

    /** 실제 코덱 — fake 코덱이면 해독 경로(판 · 불변식 · 형상 검사)를 우회한다. */
    private val codec = JsonFlowFragmentCodec()
    private val big = TextFormat(fontSize = 40)
    private val alpha = FormulaPiece("x^2", FormulaDisplay.INLINE, null)

    /** `가α나` — 인라인 수식이 섞인 한 줄 조각. 평문은 `가$x^2$나`. */
    private val formulaFragment = FlowFragment(
        listOf(FragmentParagraph.Inline(listOf(FragmentPiece.Text("가"), FragmentPiece.Formula(alpha, big), FragmentPiece.Text("나"))))
    )

    /** 평문 [text] 항목 하나 + 설명 extras 에 [extra] 를 실은 클립. */
    private fun clipWithExtra(text: String, extra: String): ClipData = ClipData.newPlainText("Docunote", text).apply {
        description.extras = PersistableBundle().apply { putString(SystemTextClipboardHost.FRAGMENT_EXTRA_KEY, extra) }
    }

    private fun newHost(): SystemTextClipboardHost =
        SystemTextClipboardHost(ApplicationProvider.getApplicationContext<Context>(), codec)

    private fun clipboardManager(): ClipboardManager =
        ApplicationProvider.getApplicationContext<Context>().getSystemService(ClipboardManager::class.java)

    /** 텍스트 한 줄짜리 선택 조각 — 평문이 [text] 그대로다. */
    private fun textFragment(text: String): FlowFragment =
        FlowFragment(listOf(FragmentParagraph.Inline(listOf(FragmentPiece.Text(text)))))

    /** URI 클립 fixture — `content://` 고정(`file://` 는 API≥24 `prepareToLeaveProcess` 의 StrictMode 경로를 탄다). */
    private fun rawUriClipData(): ClipData =
        ClipData.newRawUri("label", Uri.parse("content://docunote.test/clip"))

    @Test
    fun `canPaste returns false when clipboard has no primary clip`() {
        val host = newHost()

        assertThat(host.canPaste()).isFalse()
    }

    @Test
    fun `canPaste returns true when clipboard holds a text-plain clip`() {
        val host = newHost()
        clipboardManager().setPrimaryClip(ClipData.newPlainText("label", "clip text"))

        assertThat(host.canPaste()).isTrue()
    }

    @Test
    fun `canPaste returns true when clipboard holds a text-html clip`() {
        val host = newHost()
        clipboardManager()
            .setPrimaryClip(ClipData.newHtmlText("label", "plain", "<b>plain</b>"))

        assertThat(host.canPaste()).isTrue()
    }

    @Test
    fun `canPaste returns false when clipboard holds a uri clip`() {
        val host = newHost()
        clipboardManager().setPrimaryClip(rawUriClipData())

        assertThat(host.canPaste()).isFalse()
    }

    @Test
    fun `element clip marker is the latest clip with an empty plain text and disables text paste`() {
        val host = newHost()

        host.write("token-1")

        assertThat(host.latestToken()).isEqualTo("token-1")
        assertThat(clipboardManager().primaryClip?.getItemAt(0)?.text?.toString()).isEqualTo("")
        assertThat(host.canPaste()).isFalse()
    }

    @Test
    fun `a later text clip replaces the element clip marker`() {
        val host = newHost()
        host.write("token-1")

        clipboardManager().setPrimaryClip(ClipData.newPlainText("label", "clip text"))

        assertThat(host.latestToken()).isNull()
        assertThat(host.canPaste()).isTrue()
    }

    @Test
    fun `text paste of the element clip marker inserts nothing`() {
        val host = newHost()
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        host.write("token-1")

        host.paste(editorViewModel)

        verify(exactly = 0) { editorViewModel.dispatch(any()) }
        verify(exactly = 0) { editorViewModel.pasteFragment(any()) }
    }

    @Test
    fun `copy does not touch clipboard when selection is collapsed`() {
        val host = newHost()
        val editorViewModel = mockk<EditorViewModel>()
        every { editorViewModel.selectedFragment() } returns null

        host.copy(editorViewModel)

        assertThat(clipboardManager().hasPrimaryClip()).isFalse()
    }

    @Test
    fun `copy writes selected fragment plain text to clipboard when selection is non-collapsed`() {
        val host = newHost()
        val editorViewModel = mockk<EditorViewModel>()
        every { editorViewModel.selectedFragment() } returns textFragment("선택된 텍스트")

        host.copy(editorViewModel)

        val clip = clipboardManager().primaryClip
        assertThat(clip).isNotNull()
        assertThat(clip!!.getItemAt(0).text.toString()).isEqualTo("선택된 텍스트")
        verify(exactly = 1) { editorViewModel.selectedFragment() }
        verify(exactly = 0) { editorViewModel.dispatch(any()) }
        // API 33(TIRAMISU)+ 는 시스템이 자체 복사 확인 UI 를 표시하므로 앱 Toast 를 생략한다.
        assertThat(ShadowToast.shownToastCount()).isEqualTo(0)
    }

    @Test
    fun `copy shows no toast and leaves the clipboard untouched when the write fails`() {
        val host = newHost()
        val editorViewModel = mockk<EditorViewModel>()
        every { editorViewModel.selectedFragment() } returns textFragment("선택된 텍스트")
        host.clipboardWriter = SystemTextClipboardHost.ClipboardWriter { _, _ -> false }

        host.copy(editorViewModel)

        assertThat(clipboardManager().hasPrimaryClip()).isFalse()
        assertThat(ShadowToast.shownToastCount()).isEqualTo(0)
    }

    @Test
    fun `paste dispatches InsertText without toast for a text-plain clip`() {
        val host = newHost()
        clipboardManager().setPrimaryClip(ClipData.newPlainText("l", "clip"))
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)

        host.paste(editorViewModel)

        verify(exactly = 1) { editorViewModel.dispatch(EditorCommand.InsertText("clip")) }
        assertThat(ShadowToast.shownToastCount()).isEqualTo(0)
    }

    @Test
    fun `paste does not dispatch when clipboard has no primary clip`() {
        val host = newHost()
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)

        host.paste(editorViewModel)

        verify(exactly = 0) { editorViewModel.dispatch(any()) }
        assertThat(ShadowToast.shownToastCount()).isEqualTo(0)
    }

    @Test
    fun `paste does not dispatch for an empty text clip`() {
        val host = newHost()
        clipboardManager().setPrimaryClip(ClipData.newPlainText("l", ""))
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)

        host.paste(editorViewModel)

        verify(exactly = 0) { editorViewModel.dispatch(any()) }
        assertThat(ShadowToast.shownToastCount()).isEqualTo(0)
    }

    @Test
    fun `paste does not dispatch for a uri clip with null text`() {
        val host = newHost()
        clipboardManager().setPrimaryClip(rawUriClipData())
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)

        host.paste(editorViewModel)

        verify(exactly = 0) { editorViewModel.dispatch(any()) }
        assertThat(ShadowToast.shownToastCount()).isEqualTo(0)
    }

    @Test
    fun `cut writes selection then dispatches DeleteSelection in order`() {
        val host = newHost()
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.selectedFragment() } returns textFragment("선택된 텍스트")
        // 실제 클립보드 쓰기 시점과 dispatch 시점을 하나의 리터럴 순서열에 기록한다 — write 를
        // dispatch 뒤로 옮긴 변형은 이 순서열의 순서가 뒤바뀌어 실패한다(editor Spec §24.4 원자성).
        val order = mutableListOf<String>()
        host.clipboardWriter = SystemTextClipboardHost.ClipboardWriter { text, _ ->
            order += "write:$text"
            clipboardManager().setPrimaryClip(ClipData.newPlainText("Docunote", text))
            true
        }
        every { editorViewModel.dispatch(EditorCommand.DeleteSelection) } answers { order += "dispatch" }

        host.cut(editorViewModel)

        assertThat(order).containsExactly("write:선택된 텍스트", "dispatch").inOrder()
        val clip = clipboardManager().primaryClip
        assertThat(clip).isNotNull()
        assertThat(clip!!.getItemAt(0).text.toString()).isEqualTo("선택된 텍스트")
        verify(exactly = 1) { editorViewModel.dispatch(EditorCommand.DeleteSelection) }
        // API 33(TIRAMISU)+ 는 잘라내기 Toast 를 생략한다 — `copy writes selected fragment plain text to clipboard
        // when selection is non-collapsed` · `delete dispatches DeleteSelection without toast` 와 대칭.
        assertThat(ShadowToast.shownToastCount()).isEqualTo(0)
    }

    @Test
    fun `delete dispatches DeleteSelection without toast`() {
        val host = newHost()
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)

        host.delete(editorViewModel)

        verify(exactly = 1) { editorViewModel.dispatch(EditorCommand.DeleteSelection) }
        assertThat(ShadowToast.shownToastCount()).isEqualTo(0)
    }

    @Test
    fun `cut does not touch clipboard or dispatch when selection is collapsed`() {
        val host = newHost()
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.selectedFragment() } returns null

        host.cut(editorViewModel)

        assertThat(clipboardManager().hasPrimaryClip()).isFalse()
        verify(exactly = 0) { editorViewModel.dispatch(any()) }
    }

    @Test
    fun `cut skips DeleteSelection when the clipboard write fails`() {
        val host = newHost()
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.selectedFragment() } returns textFragment("선택된 텍스트")
        host.clipboardWriter = SystemTextClipboardHost.ClipboardWriter { _, _ -> false }

        host.cut(editorViewModel)

        assertThat(clipboardManager().hasPrimaryClip()).isFalse()
        verify(exactly = 0) { editorViewModel.dispatch(any()) }
    }

    @Test
    fun `paste normalizes CRLF line breaks before dispatching InsertText`() {
        val host = newHost()
        clipboardManager().setPrimaryClip(ClipData.newPlainText("l", "a\r\nb"))
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)

        host.paste(editorViewModel)

        verify(exactly = 1) { editorViewModel.dispatch(EditorCommand.InsertText("a\nb")) }
    }

    // API 33(TIRAMISU) 미만은 시스템 자체 복사/잘라내기 확인 UI 가 없어 앱 Toast 로 대신
    // 알린다 — 전역 SDK(`robolectric.properties` — API 33 이상)를 개별 override 해 그 분기를 실측한다.

    @Test
    @Config(sdk = [32])
    fun `copy shows a toast on API below 33`() {
        val host = newHost()
        val editorViewModel = mockk<EditorViewModel>()
        every { editorViewModel.selectedFragment() } returns textFragment("선택된 텍스트")

        host.copy(editorViewModel)

        assertThat(ShadowToast.shownToastCount()).isEqualTo(1)
        assertThat(ShadowToast.getTextOfLatestToast()).isEqualTo("복사 완료")
    }

    @Test
    @Config(sdk = [32])
    fun `cut shows a toast on API below 33`() {
        val host = newHost()
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.selectedFragment() } returns textFragment("선택된 텍스트")

        host.cut(editorViewModel)

        assertThat(ShadowToast.shownToastCount()).isEqualTo(1)
        assertThat(ShadowToast.getTextOfLatestToast()).isEqualTo("잘라내기 완료")
    }

    @Test
    @Config(sdk = [32])
    fun `paste shows no toast on API below 33`() {
        val host = newHost()
        clipboardManager().setPrimaryClip(ClipData.newPlainText("Docunote", "선택된 텍스트"))
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)

        host.paste(editorViewModel)

        verify(exactly = 1) { editorViewModel.dispatch(EditorCommand.InsertText("선택된 텍스트")) }
        assertThat(ShadowToast.shownToastCount()).isEqualTo(0)
    }

    // ── 수식 조각 클립 ──────────────────────────────────────────────────────────────────────────

    @Test
    fun `수식이 든 선택의 복사는 평문 항목 하나와 설명 extras 표현을 쓴다`() {
        val host = newHost()
        val editorViewModel = mockk<EditorViewModel>()
        every { editorViewModel.selectedFragment() } returns formulaFragment

        host.copy(editorViewModel)

        val clip = clipboardManager().primaryClip!!
        assertThat(clip.itemCount).isEqualTo(1)
        assertThat(clip.getItemAt(0).text.toString()).isEqualTo("가\$x^2\$나")
        val extra = clip.description.extras?.getString(SystemTextClipboardHost.FRAGMENT_EXTRA_KEY)
        assertThat(codec.decode(extra!!)).isEqualTo(formulaFragment)
    }

    @Test
    fun `수식이 없는 선택의 복사는 extras 를 싣지 않는다`() {
        val host = newHost()
        val editorViewModel = mockk<EditorViewModel>()
        every { editorViewModel.selectedFragment() } returns textFragment("가나")

        host.copy(editorViewModel)

        val clip = clipboardManager().primaryClip!!
        assertThat(clip.getItemAt(0).text.toString()).isEqualTo("가나")
        assertThat(clip.description.extras?.getString(SystemTextClipboardHost.FRAGMENT_EXTRA_KEY)).isNull()
    }

    @Test
    fun `표현을 실은 쓰기가 실패하면 평문만으로 다시 써 잘라내기가 이어진다`() {
        val host = newHost()
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.selectedFragment() } returns formulaFragment
        val writes = mutableListOf<Boolean>()
        host.clipboardWriter = SystemTextClipboardHost.ClipboardWriter { text, extra ->
            writes += extra != null
            if (extra != null) return@ClipboardWriter false
            clipboardManager().setPrimaryClip(ClipData.newPlainText("Docunote", text))
            true
        }

        host.cut(editorViewModel)

        assertThat(writes).containsExactly(true, false).inOrder()
        assertThat(clipboardManager().primaryClip!!.getItemAt(0).text.toString()).isEqualTo("가\$x^2\$나")
        verify(exactly = 1) { editorViewModel.dispatch(EditorCommand.DeleteSelection) }
    }

    @Test
    fun `대조 - 두 쓰기가 모두 실패하면 잘라내기는 삭제하지 않는다`() {
        val host = newHost()
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.selectedFragment() } returns formulaFragment
        host.clipboardWriter = SystemTextClipboardHost.ClipboardWriter { _, _ -> false }

        host.cut(editorViewModel)

        verify(exactly = 0) { editorViewModel.dispatch(any()) }
    }

    @Test
    fun `표현이 맞는 클립의 붙여넣기는 조각 붙여넣기로 간다`() {
        val host = newHost()
        clipboardManager().setPrimaryClip(clipWithExtra("가\$x^2\$나", codec.encode(formulaFragment)))
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)

        host.paste(editorViewModel)

        verify(exactly = 1) { editorViewModel.pasteFragment(formulaFragment) }
        verify(exactly = 0) { editorViewModel.dispatch(any()) }
    }

    @Test
    fun `표현과 항목의 평문은 양쪽 모두 개행을 정규화해 대조한다`() {
        val host = newHost()
        // 수식 소스 안의 CRLF(여러 줄 소스)와 문단 경계 — 항목은 다른 쪽 개행으로 실려 와도 같은 내용이다
        val multiline = FlowFragment(
            listOf(
                FragmentParagraph.Inline(listOf(FragmentPiece.Text("가"), FragmentPiece.Formula(alpha, big))),
                FragmentParagraph.Inline(listOf(FragmentPiece.Formula(FormulaPiece("a\r\nb", FormulaDisplay.INLINE, null), big))),
            )
        )
        clipboardManager().setPrimaryClip(clipWithExtra("가\$x^2\$\r\n\$a\r\nb\$", codec.encode(multiline)))
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)

        host.paste(editorViewModel)

        verify(exactly = 1) { editorViewModel.pasteFragment(multiline) }
        verify(exactly = 0) { editorViewModel.dispatch(any()) }
    }

    @Test
    fun `다른 앱의 달러 텍스트는 수식으로 바꾸지 않고 그대로 넣는다`() {
        val host = newHost()
        clipboardManager().setPrimaryClip(ClipData.newPlainText("other", "\$5 \$10"))
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)

        host.paste(editorViewModel)

        verify(exactly = 1) { editorViewModel.dispatch(EditorCommand.InsertText("\$5 \$10")) }
        verify(exactly = 0) { editorViewModel.pasteFragment(any()) }
    }

    @Test
    fun `표현의 평문이 항목 평문과 다르면 평문으로 넣는다`() {
        val host = newHost()
        clipboardManager().setPrimaryClip(clipWithExtra("y", codec.encode(formulaFragment)))
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)

        host.paste(editorViewModel)

        verify(exactly = 1) { editorViewModel.dispatch(EditorCommand.InsertText("y")) }
        verify(exactly = 0) { editorViewModel.pasteFragment(any()) }
    }

    @Test
    fun `해독할 수 없는 표현이나 수식 없는 조각은 평문으로 넣는다`() {
        val host = newHost()
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)

        clipboardManager().setPrimaryClip(clipWithExtra("가나", "not json"))
        host.paste(editorViewModel)
        clipboardManager().setPrimaryClip(clipWithExtra("가나", codec.encode(textFragment("가나"))))
        host.paste(editorViewModel)

        verify(exactly = 2) { editorViewModel.dispatch(EditorCommand.InsertText("가나")) }
        verify(exactly = 0) { editorViewModel.pasteFragment(any()) }
    }

    @Test
    fun `수식 조각 클립도 붙여넣기 항목이 활성이다`() {
        val host = newHost()
        clipboardManager().setPrimaryClip(clipWithExtra("가\$x^2\$나", codec.encode(formulaFragment)))

        assertThat(host.canPaste()).isTrue()
    }

    @Test
    fun `MainActivity provides SystemTextClipboardHost at the composition root`() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).get()

        assertThat(activity.textClipboardHost).isInstanceOf(SystemTextClipboardHost::class.java)
    }
}
