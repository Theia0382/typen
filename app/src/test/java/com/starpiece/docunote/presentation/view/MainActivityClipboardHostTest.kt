package com.starpiece.docunote.presentation.view

import android.content.ClipData
import android.content.ClipboardManager
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [MainActivity] 의 클립보드 host 결선 — 복사(`handleCopyFromHost`)와 D6 확정 변형의 붙여넣기
 * 활성 술어(`canPasteFromHost`) — 단위 검증.
 *
 * [MainActivity.onCreate] 는 `setContent { AppNavHost(...) }` 로 Koin 실그래프를 요구한다. 이
 * 테스트는 `Robolectric.buildActivity(MainActivity::class.java).get()` 로 Activity 인스턴스만
 * 확보하고 `.create()` 는 호출하지 않는다 — `buildActivity` 시점에 이미 base [android.content.Context]
 * attach 가 끝나 있어 [android.content.Context.getSystemService] 는 onCreate 없이도 정상 동작하고,
 * `handleCopyFromHost` / `canPasteFromHost` 는 그 서비스 조회와 인자로 받는 [EditorViewModel] mock
 * 만으로 완결되는 순수 결선이라 onCreate 미호출로 인한 결손이 없다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MainActivityClipboardHostTest : BaseTest() {

    private fun newActivity(): MainActivity =
        Robolectric.buildActivity(MainActivity::class.java).get()

    private fun clipboardManager(activity: MainActivity): ClipboardManager =
        activity.getSystemService(ClipboardManager::class.java)

    @Test
    fun `canPasteFromHost returns false when clipboard has no primary clip`() {
        val activity = newActivity()

        assertThat(activity.canPasteFromHost()).isFalse()
    }

    @Test
    fun `canPasteFromHost returns true when clipboard holds text mime type data`() {
        val activity = newActivity()
        clipboardManager(activity).setPrimaryClip(ClipData.newPlainText("label", "clip text"))

        assertThat(activity.canPasteFromHost()).isTrue()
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
    }
}
