package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.HandwritingViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * `TextLongPress` 어댑터 결선(G-LP1) — 실 [EditorInputLayer] pointerInput pump 를
 * long-press timeout 까지 가상시간으로 흘려, 트리거 → `SelectWordAt` dispatch → IME 동기 콜백
 * 순서를 관측한다.
 *
 * # 하네스 성립 근거
 *
 * [BlinkIdiomVirtualTimeProbeTest] 가 `LaunchedEffect { delay(...) }` 관용구의 가상시간 구동을
 * 이미 봉인했다 — `Modifier.pointerInput` 코루틴의 `withTimeoutOrNull` 도 같은 composition
 * 코루틴 스코프(같은 `mainClock` 기반 dispatcher)에서 실행되므로 동일 메커니즘이 적용된다.
 * 미도래 예약 코루틴은 `waitForIdle()` 을 막지 않으며(위 가드가 확인), `mainClock.advanceTimeBy`
 * 만이 timeout 을 결정론적으로 발화시킨다. [ElementCreationAttributionTest] 의 실 hosting
 * 하네스(`IDENTITY` transform, 실 [ViewportManagerImpl])를 재사용한다.
 *
 * # pre-fix RED
 *
 * `TextLongPress` 분기가 비어 있던 상태(결선 이전)에서는 `editorViewModel.dispatch` 가 0 회
 * 호출되어 `hit 안쪽` 케이스의 `verify(exactly = 1)` 이 실패했다(관측: `Verification failed:
 * call 1 of 1: EditorViewModel(#1).dispatch(...)) was not called`) — 결선 본문을 제거한 상태에서
 * 재실행해 dispatch 0 회 RED 를 실측하고, 복원 후 GREEN 전환을 확인했다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1000dp-h1600dp")
class TextLongPressExecuteGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val dpi = 72f
    private val tag = "inputLayer"
    private val nodeWidthPx = 600f
    private val nodeHeightPx = 1200f

    // page0(A5, dpi=72 에서 높이 약 595px) 안쪽 점 — 그 page 로 hit.
    private val insideX = 300f
    private val insideY = 300f

    // 노드 안(0~1200px) · page 영역(0~약 595px, 폭 0~약 420px) 밖 — 어떤 page 로도 hit 되지
    // 않음. 노드 밖(예: 5000f)은 Compose 히트테스트가 pointerInput 자체로 라우팅하지 않아
    // resolveHit 의 Empty 분기를 관측하지 못한다.
    private val outsideX = 300f
    private val outsideY = 900f

    private val longPressTimeoutMillis =
        android.view.ViewConfiguration.getLongPressTimeout().toLong()

    private fun a5PageDoc(): Document {
        val base = Document.createEmpty().pages.first() as PermanentPage
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize.A5,
                margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
            ),
            overlays = emptyList(),
            flow = base.flow,
            ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf<Page>(page), metadata = null)
    }

    @Test
    fun `long-press inside a page dispatches SelectWordAt exactly once with IME sync order and no tap callback`() {
        val document = a5PageDoc()
        val expectedPageId = document.pages.first().id

        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        val events = mutableListOf<String>()
        every { editorViewModel.dispatch(any()) } answers {
            events.add("dispatch")
        }
        var onTapDispatchedCalls = 0

        hostAndLongPress(
            document = document,
            editorViewModel = editorViewModel,
            onTapDispatched = { onTapDispatchedCalls++ },
            onTextSelectionDispatching = { events.add("dispatching") },
            onTextSelectionDispatched = { events.add("dispatched") },
            downX = insideX,
            downY = insideY
        )

        // IDENTITY transform · dpi 72 · margin 0 · page top 0 이므로 (300px, 300px) 의 기대
        // page-local EMU 는 CoordinateSystem 산식 재유도 없이 독립 리터럴로 고정한다
        // (300 / 72 * 914400 = 3_810_000).
        val expectedPoint = PointEMU(3_810_000L, 3_810_000L)
        verify(exactly = 1) {
            editorViewModel.dispatch(
                match {
                    it is EditorCommand.SelectWordAt &&
                        it.pageId == expectedPageId &&
                        it.pointPageLocal == expectedPoint
                }
            )
        }
        assertThat(onTapDispatchedCalls).isEqualTo(0)
        assertThat(events).containsExactly("dispatching", "dispatch", "dispatched").inOrder()
    }

    @Test
    fun `long-press outside any page dispatches nothing`() {
        val document = a5PageDoc()

        val editorViewModel = mockk<EditorViewModel>(relaxed = true)

        hostAndLongPress(
            document = document,
            editorViewModel = editorViewModel,
            onTapDispatched = {},
            onTextSelectionDispatching = {},
            onTextSelectionDispatched = {},
            downX = outsideX,
            downY = outsideY
        )

        verify(exactly = 0) { editorViewModel.dispatch(any()) }
    }

    private fun hostAndLongPress(
        document: Document,
        editorViewModel: EditorViewModel,
        onTapDispatched: () -> Unit,
        onTextSelectionDispatching: () -> Unit,
        onTextSelectionDispatched: () -> Unit,
        downX: Float,
        downY: Float
    ) {
        val viewportManager = ViewportManagerImpl()
        val handwritingViewModel = mockk<HandwritingViewModel>(relaxed = true)
        composeTestRule.setContent {
            val density = LocalDensity.current
            val wDp = with(density) { nodeWidthPx.toDp() }
            val hDp = with(density) { nodeHeightPx.toDp() }
            Box(Modifier.size(wDp, hDp)) {
                EditorInputLayer(
                    documentProvider = { document },
                    inputMode = InputMode.TextInput,
                    fingerAsPenEnabled = false,
                    penConfig = PenConfig(),
                    handwritingViewModel = handwritingViewModel,
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { TransformState.IDENTITY },
                    dpi = dpi,
                    onTapDispatched = onTapDispatched,
                    onTextSelectionDispatching = onTextSelectionDispatching,
                    onTextSelectionDispatched = onTextSelectionDispatched,
                    modifier = Modifier.testTag(tag)
                )
            }
        }

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(Offset(downX, downY))
        }
        composeTestRule.mainClock.advanceTimeBy(longPressTimeoutMillis + 200L)
        composeTestRule.waitForIdle()
    }
}
