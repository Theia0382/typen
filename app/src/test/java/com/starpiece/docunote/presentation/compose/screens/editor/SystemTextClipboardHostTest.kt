package com.starpiece.docunote.presentation.compose.screens.editor

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.editor.EditorCommand
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test
import org.junit.runner.RunWith
import com.starpiece.docunote.presentation.view.MainActivity
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * [SystemTextClipboardHost] — Cut/Copy/Paste/Delete(Cut/Delete 는 [EditorCommand.DeleteSelection] dispatch, Cut/Copy 는
 * [SystemTextClipboardHost.clipboardWriter] seam 경유 원자적 쓰기, Paste 는 `normalizeClipboardLineBreaks` 정규화)·붙여넣기
 * 활성 술어(`canPaste` — `text/plain` ∨ `text/html`) 단위 검증, 그리고 [MainActivity] 가 합성 루트에 provide 하는 host
 * 가 이 구현인지.
 *
 * host 는 애플리케이션 문맥으로 만든다 — 클립보드 서비스 조회와 확인 Toast 만 문맥을 쓰고, 동작은 그 서비스와 인자로
 * 받는 [EditorViewModel] mock 만으로 완결된다.
 */
@RunWith(RobolectricTestRunner::class)
class SystemTextClipboardHostTest : BaseTest() {

    private fun newHost(): SystemTextClipboardHost =
        SystemTextClipboardHost(ApplicationProvider.getApplicationContext<Context>())

    private fun clipboardManager(): ClipboardManager =
        ApplicationProvider.getApplicationContext<Context>().getSystemService(ClipboardManager::class.java)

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
    fun `copy does not touch clipboard when selection is collapsed`() {
        val host = newHost()
        val editorViewModel = mockk<EditorViewModel>()
        every { editorViewModel.selectedText() } returns ""

        host.copy(editorViewModel)

        assertThat(clipboardManager().hasPrimaryClip()).isFalse()
    }

    @Test
    fun `copy writes selectedText to clipboard when selection is non-collapsed`() {
        val host = newHost()
        val editorViewModel = mockk<EditorViewModel>()
        every { editorViewModel.selectedText() } returns "선택된 텍스트"

        host.copy(editorViewModel)

        val clip = clipboardManager().primaryClip
        assertThat(clip).isNotNull()
        assertThat(clip!!.getItemAt(0).text.toString()).isEqualTo("선택된 텍스트")
        verify(exactly = 1) { editorViewModel.selectedText() }
        // API 33(TIRAMISU)+ 는 시스템이 자체 복사 확인 UI 를 표시하므로 앱 Toast 를 생략한다.
        assertThat(ShadowToast.shownToastCount()).isEqualTo(0)
    }

    @Test
    fun `copy shows no toast and leaves the clipboard untouched when the write fails`() {
        val host = newHost()
        val editorViewModel = mockk<EditorViewModel>()
        every { editorViewModel.selectedText() } returns "선택된 텍스트"
        host.clipboardWriter = SystemTextClipboardHost.PlainTextClipboardWriter { false }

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
    fun `copy writes selectedText to clipboard without dispatch`() {
        val host = newHost()
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.selectedText() } returns "선택된 텍스트"

        host.copy(editorViewModel)

        val clip = clipboardManager().primaryClip
        assertThat(clip).isNotNull()
        assertThat(clip!!.getItemAt(0).text.toString()).isEqualTo("선택된 텍스트")
        verify(exactly = 0) { editorViewModel.dispatch(any()) }
    }

    @Test
    fun `paste dispatches InsertText for a text-plain clip`() {
        val host = newHost()
        clipboardManager().setPrimaryClip(ClipData.newPlainText("l", "clip"))
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)

        host.paste(editorViewModel)

        verify(exactly = 1) { editorViewModel.dispatch(EditorCommand.InsertText("clip")) }
    }

    @Test
    fun `cut writes selection then dispatches DeleteSelection in order`() {
        val host = newHost()
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.selectedText() } returns "선택된 텍스트"
        // 실제 클립보드 쓰기 시점과 dispatch 시점을 하나의 리터럴 순서열에 기록한다 — write 를
        // dispatch 뒤로 옮긴 변형은 이 순서열의 순서가 뒤바뀌어 실패한다(editor Spec §24.4 원자성).
        val order = mutableListOf<String>()
        host.clipboardWriter = SystemTextClipboardHost.PlainTextClipboardWriter { text ->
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
        // API 33(TIRAMISU)+ 는 잘라내기 Toast 를 생략한다 — `copy writes selectedText to clipboard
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
        every { editorViewModel.selectedText() } returns ""

        host.cut(editorViewModel)

        assertThat(clipboardManager().hasPrimaryClip()).isFalse()
        verify(exactly = 0) { editorViewModel.dispatch(any()) }
    }

    @Test
    fun `cut skips DeleteSelection when the clipboard write fails`() {
        val host = newHost()
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.selectedText() } returns "선택된 텍스트"
        host.clipboardWriter = SystemTextClipboardHost.PlainTextClipboardWriter { false }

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
        every { editorViewModel.selectedText() } returns "선택된 텍스트"

        host.copy(editorViewModel)

        assertThat(ShadowToast.shownToastCount()).isEqualTo(1)
        assertThat(ShadowToast.getTextOfLatestToast()).isEqualTo("복사 완료")
    }

    @Test
    @Config(sdk = [32])
    fun `cut shows a toast on API below 33`() {
        val host = newHost()
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.selectedText() } returns "선택된 텍스트"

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

    @Test
    fun `MainActivity provides SystemTextClipboardHost at the composition root`() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).get()

        assertThat(activity.textClipboardHost).isInstanceOf(SystemTextClipboardHost::class.java)
    }
}
