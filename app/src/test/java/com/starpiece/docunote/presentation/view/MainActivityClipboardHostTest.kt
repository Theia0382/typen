package com.starpiece.docunote.presentation.view

import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.editor.EditorCommand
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
 * [MainActivity] 의 클립보드 host 결선 — Cut/Copy/Paste/Delete helper(Cut/Delete 는
 * [EditorCommand.DeleteSelection] dispatch, Cut/Copy 는 [MainActivity.clipboardWriter] seam
 * 경유 원자적 쓰기, Paste 는 `normalizeClipboardLineBreaks` 정규화)·붙여넣기 활성 술어
 * (`canPasteFromHost` — `text/plain` ∨ `text/html`)·[MainActivity.textClipboardHost]
 * 위임 객체(`TextClipboardHost` 5 override 라우팅) — 단위 검증.
 *
 * [MainActivity.onCreate] 는 `setContent { AppNavHost(...) }` 로 Koin 실그래프를 요구한다. 이
 * 테스트는 `Robolectric.buildActivity(MainActivity::class.java).get()` 로 Activity 인스턴스만
 * 확보하고 `.create()` 는 호출하지 않는다 — `buildActivity` 시점에 이미 base [android.content.Context]
 * attach 가 끝나 있어 [android.content.Context.getSystemService] 는 onCreate 없이도 정상 동작하고,
 * helper·위임 객체 5 override 는 그 서비스 조회와 인자로 받는 [EditorViewModel] mock 만으로
 * 완결되는 순수 결선이라 onCreate 미호출로 인한 결손이 없다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MainActivityClipboardHostTest : BaseTest() {

    private fun newActivity(): MainActivity =
        Robolectric.buildActivity(MainActivity::class.java).get()

    private fun clipboardManager(activity: MainActivity): ClipboardManager =
        activity.getSystemService(ClipboardManager::class.java)

    /** URI 클립 fixture — `content://` 고정(`file://` 는 API≥24 `prepareToLeaveProcess` 의 StrictMode 경로를 탄다). */
    private fun rawUriClipData(): ClipData =
        ClipData.newRawUri("label", Uri.parse("content://docunote.test/clip"))

    @Test
    fun `canPasteFromHost returns false when clipboard has no primary clip`() {
        val activity = newActivity()

        assertThat(activity.canPasteFromHost()).isFalse()
    }

    @Test
    fun `canPasteFromHost returns true when clipboard holds a text-plain clip`() {
        val activity = newActivity()
        clipboardManager(activity).setPrimaryClip(ClipData.newPlainText("label", "clip text"))

        assertThat(activity.canPasteFromHost()).isTrue()
    }

    @Test
    fun `canPasteFromHost returns true when clipboard holds a text-html clip`() {
        val activity = newActivity()
        clipboardManager(activity)
            .setPrimaryClip(ClipData.newHtmlText("label", "plain", "<b>plain</b>"))

        assertThat(activity.canPasteFromHost()).isTrue()
    }

    @Test
    fun `canPasteFromHost returns false when clipboard holds a uri clip`() {
        val activity = newActivity()
        clipboardManager(activity).setPrimaryClip(rawUriClipData())

        assertThat(activity.canPasteFromHost()).isFalse()
    }

    @Test
    fun `handleCopyFromHost does not touch clipboard when selection is collapsed`() {
        val activity = newActivity()
        val editorViewModel = mockk<EditorViewModel>()
        every { editorViewModel.selectedText() } returns ""

        activity.handleCopyFromHost(editorViewModel)

        assertThat(clipboardManager(activity).hasPrimaryClip()).isFalse()
    }

    @Test
    fun `handleCopyFromHost writes selectedText to clipboard when selection is non-collapsed`() {
        val activity = newActivity()
        val editorViewModel = mockk<EditorViewModel>()
        every { editorViewModel.selectedText() } returns "선택된 텍스트"

        activity.handleCopyFromHost(editorViewModel)

        val clip = clipboardManager(activity).primaryClip
        assertThat(clip).isNotNull()
        assertThat(clip!!.getItemAt(0).text.toString()).isEqualTo("선택된 텍스트")
        verify(exactly = 1) { editorViewModel.selectedText() }
        // API 33(TIRAMISU)+ 는 시스템이 자체 복사 확인 UI 를 표시하므로 앱 Toast 를 생략한다.
        assertThat(ShadowToast.shownToastCount()).isEqualTo(0)
    }

    @Test
    fun `handleCopyFromHost shows no toast and leaves the clipboard untouched when the write fails`() {
        val activity = newActivity()
        val editorViewModel = mockk<EditorViewModel>()
        every { editorViewModel.selectedText() } returns "선택된 텍스트"
        activity.clipboardWriter = MainActivity.PlainTextClipboardWriter { false }

        activity.handleCopyFromHost(editorViewModel)

        assertThat(clipboardManager(activity).hasPrimaryClip()).isFalse()
        assertThat(ShadowToast.shownToastCount()).isEqualTo(0)
    }

    @Test
    fun `handlePasteFromHost dispatches InsertText without toast for a text-plain clip`() {
        val activity = newActivity()
        clipboardManager(activity).setPrimaryClip(ClipData.newPlainText("l", "clip"))
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)

        activity.handlePasteFromHost(editorViewModel)

        verify(exactly = 1) { editorViewModel.dispatch(EditorCommand.InsertText("clip")) }
        assertThat(ShadowToast.shownToastCount()).isEqualTo(0)
    }

    @Test
    fun `handlePasteFromHost does not dispatch when clipboard has no primary clip`() {
        val activity = newActivity()
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)

        activity.handlePasteFromHost(editorViewModel)

        verify(exactly = 0) { editorViewModel.dispatch(any()) }
        assertThat(ShadowToast.shownToastCount()).isEqualTo(0)
    }

    @Test
    fun `handlePasteFromHost does not dispatch for an empty text clip`() {
        val activity = newActivity()
        clipboardManager(activity).setPrimaryClip(ClipData.newPlainText("l", ""))
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)

        activity.handlePasteFromHost(editorViewModel)

        verify(exactly = 0) { editorViewModel.dispatch(any()) }
        assertThat(ShadowToast.shownToastCount()).isEqualTo(0)
    }

    @Test
    fun `handlePasteFromHost does not dispatch for a uri clip with null text`() {
        val activity = newActivity()
        clipboardManager(activity).setPrimaryClip(rawUriClipData())
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)

        activity.handlePasteFromHost(editorViewModel)

        verify(exactly = 0) { editorViewModel.dispatch(any()) }
        assertThat(ShadowToast.shownToastCount()).isEqualTo(0)
    }

    @Test
    fun `textClipboardHost copy writes selectedText to clipboard without dispatch`() {
        val activity = newActivity()
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.selectedText() } returns "선택된 텍스트"

        activity.textClipboardHost.copy(editorViewModel)

        val clip = clipboardManager(activity).primaryClip
        assertThat(clip).isNotNull()
        assertThat(clip!!.getItemAt(0).text.toString()).isEqualTo("선택된 텍스트")
        verify(exactly = 0) { editorViewModel.dispatch(any()) }
    }

    @Test
    fun `textClipboardHost paste dispatches InsertText for a text-plain clip`() {
        val activity = newActivity()
        clipboardManager(activity).setPrimaryClip(ClipData.newPlainText("l", "clip"))
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)

        activity.textClipboardHost.paste(editorViewModel)

        verify(exactly = 1) { editorViewModel.dispatch(EditorCommand.InsertText("clip")) }
    }

    @Test
    fun `textClipboardHost canPaste matches canPasteFromHost`() {
        val activity = newActivity()

        assertThat(activity.textClipboardHost.canPaste()).isEqualTo(activity.canPasteFromHost())
        assertThat(activity.textClipboardHost.canPaste()).isFalse()

        clipboardManager(activity).setPrimaryClip(ClipData.newPlainText("label", "clip text"))

        assertThat(activity.textClipboardHost.canPaste()).isEqualTo(activity.canPasteFromHost())
        assertThat(activity.textClipboardHost.canPaste()).isTrue()
    }

    @Test
    fun `textClipboardHost cut writes selection then dispatches DeleteSelection in order`() {
        val activity = newActivity()
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.selectedText() } returns "선택된 텍스트"
        // 실제 클립보드 쓰기 시점과 dispatch 시점을 하나의 리터럴 순서열에 기록한다 — write 를
        // dispatch 뒤로 옮긴 변형은 이 순서열의 순서가 뒤바뀌어 실패한다(editor Spec §24.4 원자성).
        val order = mutableListOf<String>()
        activity.clipboardWriter = MainActivity.PlainTextClipboardWriter { text ->
            order += "write:$text"
            clipboardManager(activity).setPrimaryClip(ClipData.newPlainText("Docunote", text))
            true
        }
        every { editorViewModel.dispatch(EditorCommand.DeleteSelection) } answers { order += "dispatch" }

        activity.textClipboardHost.cut(editorViewModel)

        assertThat(order).containsExactly("write:선택된 텍스트", "dispatch").inOrder()
        val clip = clipboardManager(activity).primaryClip
        assertThat(clip).isNotNull()
        assertThat(clip!!.getItemAt(0).text.toString()).isEqualTo("선택된 텍스트")
        verify(exactly = 1) { editorViewModel.dispatch(EditorCommand.DeleteSelection) }
        // API 33(TIRAMISU)+ 는 잘라내기 Toast 를 생략한다 — `handleCopyFromHost writes
        // selectedText to clipboard when selection is non-collapsed` · `textClipboardHost
        // delete dispatches DeleteSelection without toast` 와 대칭.
        assertThat(ShadowToast.shownToastCount()).isEqualTo(0)
    }

    @Test
    fun `textClipboardHost delete dispatches DeleteSelection without toast`() {
        val activity = newActivity()
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)

        activity.textClipboardHost.delete(editorViewModel)

        verify(exactly = 1) { editorViewModel.dispatch(EditorCommand.DeleteSelection) }
        assertThat(ShadowToast.shownToastCount()).isEqualTo(0)
    }

    @Test
    fun `handleCutFromHost does not touch clipboard or dispatch when selection is collapsed`() {
        val activity = newActivity()
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.selectedText() } returns ""

        activity.handleCutFromHost(editorViewModel)

        assertThat(clipboardManager(activity).hasPrimaryClip()).isFalse()
        verify(exactly = 0) { editorViewModel.dispatch(any()) }
    }

    @Test
    fun `handleCutFromHost skips DeleteSelection when the clipboard write fails`() {
        val activity = newActivity()
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.selectedText() } returns "선택된 텍스트"
        activity.clipboardWriter = MainActivity.PlainTextClipboardWriter { false }

        activity.handleCutFromHost(editorViewModel)

        assertThat(clipboardManager(activity).hasPrimaryClip()).isFalse()
        verify(exactly = 0) { editorViewModel.dispatch(any()) }
    }

    @Test
    fun `handlePasteFromHost normalizes CRLF line breaks before dispatching InsertText`() {
        val activity = newActivity()
        clipboardManager(activity).setPrimaryClip(ClipData.newPlainText("l", "a\r\nb"))
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)

        activity.handlePasteFromHost(editorViewModel)

        verify(exactly = 1) { editorViewModel.dispatch(EditorCommand.InsertText("a\nb")) }
    }

    // API 33(TIRAMISU) 미만은 시스템 자체 복사/잘라내기 확인 UI 가 없어 앱 Toast 로 대신
    // 알린다 — 클래스 기본 @Config(sdk = [33]) 를 개별 override 해 그 분기를 실측한다.

    @Test
    @Config(sdk = [32])
    fun `handleCopyFromHost shows a toast on API below 33`() {
        val activity = newActivity()
        val editorViewModel = mockk<EditorViewModel>()
        every { editorViewModel.selectedText() } returns "선택된 텍스트"

        activity.handleCopyFromHost(editorViewModel)

        assertThat(ShadowToast.shownToastCount()).isEqualTo(1)
        assertThat(ShadowToast.getTextOfLatestToast()).isEqualTo("복사 완료")
    }

    @Test
    @Config(sdk = [32])
    fun `handleCutFromHost shows a toast on API below 33`() {
        val activity = newActivity()
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.selectedText() } returns "선택된 텍스트"

        activity.handleCutFromHost(editorViewModel)

        assertThat(ShadowToast.shownToastCount()).isEqualTo(1)
        assertThat(ShadowToast.getTextOfLatestToast()).isEqualTo("잘라내기 완료")
    }

    @Test
    @Config(sdk = [32])
    fun `handlePasteFromHost shows no toast on API below 33`() {
        val activity = newActivity()
        clipboardManager(activity).setPrimaryClip(ClipData.newPlainText("Docunote", "선택된 텍스트"))
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)

        activity.handlePasteFromHost(editorViewModel)

        verify(exactly = 1) { editorViewModel.dispatch(EditorCommand.InsertText("선택된 텍스트")) }
        assertThat(ShadowToast.shownToastCount()).isEqualTo(0)
    }
}
