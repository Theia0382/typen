package com.starpiece.typen.presentation.compose.screens.layers

import com.starpiece.typen.document.Emu
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.HandwritingViewModel
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.viewport.TransformState
import com.starpiece.typen.core.rendering.ViewportManagerImpl
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.handwriting.model.PenConfig
import com.starpiece.typen.presentation.compose.screens.input.EditorInputLayer
import com.starpiece.typen.presentation.input.InputMode
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.Pt

/**
 * 지우개 입력 경로의 반경 — 지우기 히트와 시각 커서가 같은 값을 받고, 필압 반영이 켜져 있으면 그 값이 필압으로 정해진다.
 *
 * # 주입 경로
 *
 * 실 [EditorInputLayer] 를 600×1200 px 노드에 호스팅하고 Compose 호스트 view 에 스타일러스 [MotionEvent] 를 직접
 * dispatch 한다 — Compose 테스트 주입기(`performTouchInput`)는 좌표만 채워 필압이 늘 0 이라 필압 축을 잴 수 없다.
 * G3-0 이 이 경로로 필압이 실제로 전달되는지(펜 경로가 저장하는 필압)를 먼저 보인다 — 그래서 G3-1 · G3-3 이 실패하면
 * "필압이 안 왔다" 가 아니라 "반경이 필압을 안 쓴다" 를 뜻한다.
 *
 * # oracle
 *
 * 기대값은 손으로 계산한 리터럴이다(1pt = 12,700 EMU). 지우개 크기 10 → 반경 20pt.
 *
 * | ID | 입력 | 기대 |
 * |----|------|------|
 * | G3-0 | 펜 · 필압 0.5 | `startLiveStroke` 점의 필압 0.5 (주입 실현성) |
 * | G3-1 | 지우개 크기 10 · 필압 반영 켬 · 필압 0.5 | 지우기·커서 반경 모두 152,400 EMU (20pt × 0.6 = 12pt) |
 * | G3-2 | 지우개 크기 10 · 필압 반영 끔 · 필압 0.5 | 지우기·커서 반경 모두 254,000 EMU (20pt) |
 * | G3-3 | 지우개 크기 10 · 필압 반영 켬 · down 필압 0.5 → move 필압 1.0 | 지우기 반경 프레임 순서대로 152,400 · 254,000 EMU, 커서도 같은 목록 (프레임마다 그 프레임의 필압으로 다시 계산) |
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1000dp-h1600dp")
class EraserRadiusRoutingTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val dpi = 72f
    private val nodeWidthPx = 600f
    private val nodeHeightPx = 1200f

    // 주입 좌표(px) — A5 page(약 420×595px, dpi 72) 안.
    private val downX = 300f
    private val downY = 300f
    private val moveY = 400f

    @Test
    fun `G3-0 injected stylus pressure reaches the pen path`() {
        val hwVm = mockk<HandwritingViewModel>(relaxed = true)
        val firstPoint = slot<StrokePoint>()
        every { hwVm.startLiveStroke(any(), capture(firstPoint)) } returns Unit

        hostAndStroke(PenConfig.default(), hwVm, pressure = 0.5f)

        assertThat(firstPoint.isCaptured).isTrue()
        assertThat(firstPoint.captured.pressure).isEqualTo(0.5f)
    }

    @Test
    fun `G3-1 pressure enabled eraser radius follows the pressure for both hit and cursor`() {
        val hwVm = mockk<HandwritingViewModel>(relaxed = true)
        val eraseRadii = mutableListOf<Long>()
        val cursorRadii = mutableListOf<Long>()
        every { hwVm.eraseStrokeElementsAt(any(), any(), any(), Emu(capture(eraseRadii))) } returns Unit
        every { hwVm.updateEraserCursor(any(), any(), Emu(capture(cursorRadii))) } returns Unit

        val eraser = PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f), eraserPressureEnabled = true)
        hostAndStroke(eraser, hwVm, pressure = 0.5f)

        assertThat(eraseRadii).isNotEmpty()
        assertThat(eraseRadii.toSet()).containsExactly(152_400L)
        assertThat(cursorRadii).isEqualTo(eraseRadii)
    }

    @Test
    fun `G3-2 pressure disabled eraser radius ignores the pressure`() {
        val hwVm = mockk<HandwritingViewModel>(relaxed = true)
        val eraseRadii = mutableListOf<Long>()
        val cursorRadii = mutableListOf<Long>()
        every { hwVm.eraseStrokeElementsAt(any(), any(), any(), Emu(capture(eraseRadii))) } returns Unit
        every { hwVm.updateEraserCursor(any(), any(), Emu(capture(cursorRadii))) } returns Unit

        val eraser = PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f), eraserPressureEnabled = false)
        hostAndStroke(eraser, hwVm, pressure = 0.5f)

        assertThat(eraseRadii).isNotEmpty()
        assertThat(eraseRadii.toSet()).containsExactly(254_000L)
        assertThat(cursorRadii).isEqualTo(eraseRadii)
    }

    @Test
    fun `G3-3 pressure enabled eraser radius is recomputed every frame from the frame pressure`() {
        val hwVm = mockk<HandwritingViewModel>(relaxed = true)
        val eraseRadii = mutableListOf<Long>()
        val cursorRadii = mutableListOf<Long>()
        every { hwVm.eraseStrokeElementsAt(any(), any(), any(), Emu(capture(eraseRadii))) } returns Unit
        every { hwVm.updateEraserCursor(any(), any(), Emu(capture(cursorRadii))) } returns Unit

        val eraser = PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f), eraserPressureEnabled = true)
        hostAndStroke(eraser, hwVm, pressure = 0.5f, movePressure = 1.0f)

        // first frame(down 필압 0.5) → drag frame(move 필압 1.0) 순서.
        assertThat(eraseRadii).containsExactly(152_400L, 254_000L).inOrder()
        assertThat(cursorRadii).isEqualTo(eraseRadii)
    }

    private fun singleA5PageDoc(): Document {
        val base = Document.createEmpty().pages.first() as PermanentPage
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize.A5,
                margins = PageMargins(top = Emu(0L), right = Emu(0L), bottom = Emu(0L), left = Emu(0L))
            ),
            overlays = emptyList(),
            flow = base.flow,
            ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf<Page>(page), metadata = null)
    }

    /** 스타일러스로 down([pressure]) → move([movePressure]) → up([movePressure]) 을 주입한다. */
    private fun hostAndStroke(
        penConfig: PenConfig,
        hwVm: HandwritingViewModel,
        pressure: Float,
        movePressure: Float = pressure
    ) {
        val document = singleA5PageDoc()
        val editorVm = mockk<EditorViewModel>(relaxed = true)
        val firstParagraphId = (document.pages[0] as PermanentPage).flow.paragraphs.first().id
        every { editorVm.selection } returns MutableStateFlow(Selection.collapsed(Cursor(firstParagraphId, 0)))

        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        var hostView: View? = null
        composeTestRule.setContent {
            hostView = LocalView.current
            val density = LocalDensity.current
            val wDp = with(density) { nodeWidthPx.toDp() }
            val hDp = with(density) { nodeHeightPx.toDp() }
            Box(Modifier.size(wDp, hDp)) {
                EditorInputLayer(
                    documentProvider = { document },
                    inputMode = InputMode.TextInput,
                    fingerAsPenEnabled = false,
                    penConfig = penConfig,
                    eraserTipConfig = PenConfig(penType = PenType.ERASER),
                    rotationSnapEnabled = true,
                    handwritingViewModel = hwVm,
                    editorViewModel = editorVm,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { TransformState.IDENTITY },
                    dpi = dpi,
                    tickClock = { composeTestRule.mainClock.currentTime },
                    shapeViewModel = null,
                    modifier = Modifier.testTag("inputLayer")
                )
            }
        }
        composeTestRule.waitForIdle()
        val view = checkNotNull(hostView)

        val downTime = 1_000L
        dispatch(view, MotionEvent.ACTION_DOWN, downTime, downTime, downX, downY, pressure)
        dispatch(view, MotionEvent.ACTION_MOVE, downTime, downTime + 16L, downX, moveY, movePressure)
        dispatch(view, MotionEvent.ACTION_UP, downTime, downTime + 32L, downX, moveY, movePressure)
    }

    private fun dispatch(view: View, action: Int, downTime: Long, eventTime: Long, x: Float, y: Float, pressure: Float) {
        val properties = MotionEvent.PointerProperties().apply {
            id = 0
            toolType = MotionEvent.TOOL_TYPE_STYLUS
        }
        val coords = MotionEvent.PointerCoords().apply {
            this.x = x
            this.y = y
            this.pressure = pressure
            size = 1f
        }
        val event = MotionEvent.obtain(
            downTime, eventTime, action, 1, arrayOf(properties), arrayOf(coords),
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0
        )
        composeTestRule.runOnUiThread { view.dispatchTouchEvent(event) }
        event.recycle()
        composeTestRule.waitForIdle()
    }
}
