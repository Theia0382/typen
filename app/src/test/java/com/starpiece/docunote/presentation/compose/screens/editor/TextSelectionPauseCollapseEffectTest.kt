package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.Selection
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [TextSelectionPauseCollapseEffect] 어댑터 결선 가드 — 실 composition 위에서 `ON_PAUSE`
 * 생명주기 이벤트가 [EditorViewModel.collapseSelectionIfActive] 를 정확히 1회 유발함을
 * 고정한다. [AutoSaveEffectLifecycleFlushTest] 의 `ON_PAUSE` 경로와 동형이다.
 *
 * 진입(초기 composition)만으로는, 또 `ON_RESUME` 만으로는 호출되지 않는다 — 앱 전환은
 * `ON_PAUSE` 에서만 소거 트리거다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class TextSelectionPauseCollapseEffectTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val editorViewModel: EditorViewModel = mockk(relaxed = true) {
        every { selection } returns MutableStateFlow(Selection.collapsed(Cursor(ParagraphId("p"), 0)))
    }

    private fun resumedOwner(): PauseCollapseTestLifecycleOwner =
        PauseCollapseTestLifecycleOwner().apply { registry.currentState = Lifecycle.State.RESUMED }

    private fun startedOwner(): PauseCollapseTestLifecycleOwner =
        PauseCollapseTestLifecycleOwner().apply { registry.currentState = Lifecycle.State.STARTED }

    /** 진입(초기 composition)만으로는 collapse 를 호출하지 않는다. */
    @Test
    fun compositionEntryAlone_doesNotCollapse() {
        val owner = resumedOwner()
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                TextSelectionPauseCollapseEffect(editorViewModel = editorViewModel)
            }
        }
        composeTestRule.waitForIdle()

        verify(exactly = 0) { editorViewModel.collapseSelectionIfActive() }
    }

    /**
     * `ON_RESUME` 만으로는 collapse 를 호출하지 않는다.
     *
     * owner 를 [Lifecycle.State.STARTED] 로 세워 `addObserver` up-sync 만으로는 `ON_RESUME`
     * 이 발화하지 않게 한 뒤, `handleLifecycleEvent(ON_RESUME)` 로 실제 `STARTED → RESUMED`
     * 전이를 일으켜 관찰력을 확보한다 (owner 를 처음부터 RESUMED 로 세우면 이 전이가
     * state==next 조기 return 으로 no-op 이 되어 판별력이 없다).
     */
    @Test
    fun onResumeEvent_doesNotCollapse() {
        val owner = startedOwner()
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                TextSelectionPauseCollapseEffect(editorViewModel = editorViewModel)
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.runOnUiThread {
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        composeTestRule.waitForIdle()

        assertThat(owner.registry.currentState).isEqualTo(Lifecycle.State.RESUMED)
        verify(exactly = 0) { editorViewModel.collapseSelectionIfActive() }
    }

    /** `ON_PAUSE` 이벤트 1회 → [EditorViewModel.collapseSelectionIfActive] 1회. */
    @Test
    fun onPauseEvent_collapsesExactlyOnce() {
        val owner = resumedOwner()
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                TextSelectionPauseCollapseEffect(editorViewModel = editorViewModel)
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.runOnUiThread {
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        }
        composeTestRule.waitForIdle()

        verify(exactly = 1) { editorViewModel.collapseSelectionIfActive() }
    }
}

/** [LifecycleRegistry] 를 테스트가 직접 구동하는 최소 [LifecycleOwner]. */
private class PauseCollapseTestLifecycleOwner : LifecycleOwner {
    val registry: LifecycleRegistry = LifecycleRegistry.createUnsafe(this)
    override val lifecycle: Lifecycle get() = registry
}
