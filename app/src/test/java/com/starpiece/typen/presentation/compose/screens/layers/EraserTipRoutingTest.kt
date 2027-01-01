package com.starpiece.typen.presentation.compose.screens.layers

import com.starpiece.typen.document.Emu
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.HandwritingViewModel
import com.starpiece.typen.application.viewmodel.ShapeViewModel
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.viewport.TransformState
import com.starpiece.typen.core.rendering.ViewportManagerImpl
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.handwriting.model.PenConfig
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.presentation.compose.screens.input.EditorInputLayer
import com.starpiece.typen.presentation.input.InputMode
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.Pt

/**
 * 지우개 입력(스타일러스 지우개 끝, 또는 접촉 시작에 측면 버튼을 누른 스타일러스) — 현재 펜 설정 · 입력 모드와 무관하게 지우개
 * 도구 설정으로 지운다. 이미지 배치 모드에서는 다른 포인터처럼 배치한다.
 *
 * # 주입 경로
 *
 * 실 [EditorInputLayer] 를 600 × 1200 px 노드에 호스팅하고 Compose 호스트 view 에 `TOOL_TYPE_ERASER` [MotionEvent] 를 직접
 * dispatch 한다(Compose 테스트 주입기는 도구 종류를 정할 수 없다). 문서는 A5 한 장(여백 0), dpi 72.
 *
 * # 오라클
 *
 * 반경 = 2 × 지우개 크기 값(pt) × 12,700 EMU — 크기 10 → 20 pt → 254,000 EMU, 크기 20 → 40 pt → 508,000 EMU(필압 반영 끔).
 * 현재 펜 두께 2(→ 펜으로 지운다면 50,800 EMU)와 달라 반경이 어느 설정에서 왔는지 가른다.
 *
 * | 테스트 | 입력 | 기대 |
 * |---|---|---|
 * | 펜 도구 + 지우개 끝 | 펜 설정(두께 2), 지우개 끝 설정 크기 10 | 반경 254,000 지우기 · 같은 반경 커서, 획 시작 0 |
 * | 지우개 끝 설정 갱신 | 크기 10 으로 한 획(입력 코루틴 기동) 뒤 지우개 끝 설정만 크기 20 으로 | 다음 획 반경 508,000 |
 * | 도형 도구 + 지우개 끝 | 도형 도구 무장 | 지우기, 도형 시작 0 |
 * | 배치 모드 + 지우개 끝 (대조) | 배치 모드 | 배치 확정 1, 지우기 0 |
 * | 펜 도구 + 측면 버튼 스타일러스 | `TOOL_TYPE_STYLUS` + `buttonState = BUTTON_STYLUS_PRIMARY` | 반경 254,000 지우기, 획 시작 0 |
 * | 도형 도구 + 측면 버튼 스타일러스 | 도형 도구 무장 | 지우기, 도형 시작 · 취소 0 |
 * | 측면 버튼 없는 스타일러스 (대조) | `buttonState = 0` | 획 시작 1, 지우기 0 |
 * | 배치 모드 + 측면 버튼 스타일러스 (대조) | 배치 모드 | 배치 확정 1, 지우기 0 |
 * | 지우개 끝 · 측면 버튼 스타일러스 · 스타일러스 + 지우개 도구 — down 만 (대조) | 각 입력의 ACTION_DOWN 만 | down 직후 (1,270,000, 1,270,000) 에서 반경 254,000 지우기 정확히 1 회 — 손가락 지우개(손가락 펜 켬)만 손가락 판정 전까지 지우기를 미룬다 |
 * | 마우스 좌클릭 (대조) | `TOOL_TYPE_MOUSE` + `BUTTON_PRIMARY` | 지우기 0 · 획 시작 0 (마우스는 처리하지 않는다) |
 * | 획 도중 측면 버튼 누름 | 버튼 없이 누름 → 버튼을 누른 채 이동 2 회 | 획 시작 1 · 획 끝 1, 지우기 0 (첫 down 의 판정이 손 뗄 때까지 간다) |
 * | 획 도중 측면 버튼 뗌 | 버튼을 누른 채 누름 → 버튼을 뗀 채 이동 2 회 | 뗀 뒤 이동점 (1,270,000, 2,540,000) 에서도 반경 254,000 지우기, 획 시작 0 |
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1000dp-h1600dp")
class EraserTipRoutingTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val dpi = 72f
    private val nodeWidthPx = 600f
    private val nodeHeightPx = 1200f
    private lateinit var hostView: View

    private val pen = PenConfig(penType = PenType.PEN, baseWidth = Pt(2f))

    @Test
    fun `펜 도구에서 지우개 끝은 지우개 도구 크기로 지우고 획을 그리지 않는다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        host(hw, eraserTip = mutableStateOf(PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f))))

        eraserStroke()

        verify(atLeast = 1) { hw.eraseStrokeElementsAt(any(), any(), any(), Emu(254_000L)) }
        verify(exactly = 0) { hw.eraseStrokeElementsAt(any(), any(), any(), Emu(neq(254_000L))) }
        verify(atLeast = 1) { hw.updateEraserCursor(any(), any(), Emu(254_000L)) }
        verify(exactly = 0) { hw.startLiveStroke(any(), any()) }
        verify(exactly = 0) { hw.endLiveStroke(any(), any(), any()) }
    }

    @Test
    fun `지우개 끝 설정이 바뀌면 다음 지우개 끝 획은 새 크기로 지운다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        val tip = mutableStateOf(PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f)))
        host(hw, eraserTip = tip)
        // 첫 획이 입력 코루틴을 띄운다 — 설정 변경이 이미 돌고 있는 코루틴에 닿아야 신선도를 잰다.
        eraserStroke()
        verify(atLeast = 1) { hw.eraseStrokeElementsAt(any(), any(), any(), Emu(254_000L)) }
        clearMocks(hw, answers = false, recordedCalls = true, childMocks = false, verificationMarks = true, exclusionRules = false)

        tip.value = PenConfig(penType = PenType.ERASER, baseWidth = Pt(20f))
        composeTestRule.waitForIdle()
        eraserStroke()

        verify(atLeast = 1) { hw.eraseStrokeElementsAt(any(), any(), any(), Emu(508_000L)) }
        verify(exactly = 0) { hw.eraseStrokeElementsAt(any(), any(), any(), Emu(254_000L)) }
    }

    @Test
    fun `도형 도구가 무장돼 있어도 지우개 끝은 지우고 도형을 시작하지 않는다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        val sv = mockk<ShapeViewModel>(relaxed = true)
        host(
            hw,
            eraserTip = mutableStateOf(PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f))),
            inputMode = InputMode.ShapeDrawing,
            sv = sv
        )

        eraserStroke()

        verify(atLeast = 1) { hw.eraseStrokeElementsAt(any(), any(), any(), Emu(254_000L)) }
        verify(exactly = 0) { sv.startDrawing(any(), any()) }
        verify(exactly = 0) { sv.cancelDrawing() }
    }

    @Test
    fun `배치 모드에서 지우개 끝은 다른 포인터처럼 배치한다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        val commits = mutableListOf<Pair<PageId, PointEMU>>()
        host(
            hw,
            eraserTip = mutableStateOf(PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f))),
            placementActive = true,
            onCommit = { pageId, point -> commits += pageId to point }
        )

        eraserStroke()

        assertThat(commits).hasSize(1)
        verify(exactly = 0) { hw.eraseStrokeElementsAt(any(), any(), any(), any()) }
    }

    @Test
    fun `펜 도구에서 측면 버튼을 누른 스타일러스는 지우개 도구 크기로 지우고 획을 그리지 않는다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        host(hw, eraserTip = mutableStateOf(PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f))))

        eraserStroke(tool = MotionEvent.TOOL_TYPE_STYLUS, buttonState = MotionEvent.BUTTON_STYLUS_PRIMARY)

        verify(atLeast = 1) { hw.eraseStrokeElementsAt(any(), any(), any(), Emu(254_000L)) }
        verify(exactly = 0) { hw.startLiveStroke(any(), any()) }
    }

    @Test
    fun `도형 도구가 무장돼 있어도 측면 버튼을 누른 스타일러스는 지우고 도형을 시작하지 않는다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        val sv = mockk<ShapeViewModel>(relaxed = true)
        host(
            hw,
            eraserTip = mutableStateOf(PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f))),
            inputMode = InputMode.ShapeDrawing,
            sv = sv
        )

        eraserStroke(tool = MotionEvent.TOOL_TYPE_STYLUS, buttonState = MotionEvent.BUTTON_STYLUS_PRIMARY)

        verify(atLeast = 1) { hw.eraseStrokeElementsAt(any(), any(), any(), Emu(254_000L)) }
        verify(exactly = 0) { sv.startDrawing(any(), any()) }
        verify(exactly = 0) { sv.cancelDrawing() }
    }

    @Test
    fun `대조 - 측면 버튼 없는 스타일러스는 손글씨를 그린다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        host(hw, eraserTip = mutableStateOf(PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f))))

        eraserStroke(tool = MotionEvent.TOOL_TYPE_STYLUS, buttonState = 0)

        verify(exactly = 1) { hw.startLiveStroke(any(), any()) }
        verify(exactly = 0) { hw.eraseStrokeElementsAt(any(), any(), any(), any()) }
    }

    @Test
    fun `대조 - 배치 모드에서 측면 버튼을 누른 스타일러스는 배치한다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        val commits = mutableListOf<Pair<PageId, PointEMU>>()
        host(
            hw,
            eraserTip = mutableStateOf(PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f))),
            placementActive = true,
            onCommit = { pageId, point -> commits += pageId to point }
        )

        eraserStroke(tool = MotionEvent.TOOL_TYPE_STYLUS, buttonState = MotionEvent.BUTTON_STYLUS_PRIMARY)

        assertThat(commits).hasSize(1)
        verify(exactly = 0) { hw.eraseStrokeElementsAt(any(), any(), any(), any()) }
    }

    @Test
    fun `대조 - 마우스 좌클릭은 지우개 입력이 아니다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        host(hw, eraserTip = mutableStateOf(PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f))))

        eraserStroke(tool = MotionEvent.TOOL_TYPE_MOUSE, buttonState = MotionEvent.BUTTON_PRIMARY, source = InputDevice.SOURCE_MOUSE)

        verify(exactly = 0) { hw.eraseStrokeElementsAt(any(), any(), any(), any()) }
        verify(exactly = 0) { hw.startLiveStroke(any(), any()) }
    }

    @Test
    fun `대조 - 지우개 끝은 첫 down 프레임에서 바로 지운다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        host(hw, eraserTip = mutableStateOf(PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f))))

        downThenFinish(tool = MotionEvent.TOOL_TYPE_ERASER, buttonState = 0) {
            verify(exactly = 1) { hw.eraseStrokeElementsAt(any(), Emu(1_270_000L), Emu(1_270_000L), Emu(254_000L)) }
        }
    }

    @Test
    fun `대조 - 측면 버튼을 누른 스타일러스는 첫 down 프레임에서 바로 지운다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        host(hw, eraserTip = mutableStateOf(PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f))))

        downThenFinish(tool = MotionEvent.TOOL_TYPE_STYLUS, buttonState = MotionEvent.BUTTON_STYLUS_PRIMARY) {
            verify(exactly = 1) { hw.eraseStrokeElementsAt(any(), Emu(1_270_000L), Emu(1_270_000L), Emu(254_000L)) }
        }
    }

    @Test
    fun `대조 - 지우개 도구를 고른 스타일러스는 첫 down 프레임에서 바로 지운다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        host(
            hw,
            eraserTip = mutableStateOf(PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f))),
            penConfig = PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f))
        )

        downThenFinish(tool = MotionEvent.TOOL_TYPE_STYLUS, buttonState = 0) {
            verify(exactly = 1) { hw.eraseStrokeElementsAt(any(), Emu(1_270_000L), Emu(1_270_000L), Emu(254_000L)) }
        }
    }

    @Test
    fun `획 도중 측면 버튼을 눌러도 펜 획은 지우개로 바뀌지 않는다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        host(hw, eraserTip = mutableStateOf(PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f))))

        buttonChangeStroke(downButtonState = 0, moveButtonState = MotionEvent.BUTTON_STYLUS_PRIMARY)

        verify(exactly = 1) { hw.startLiveStroke(any(), any()) }
        verify(exactly = 1) { hw.endLiveStroke(any(), any(), any()) }
        verify(exactly = 0) { hw.eraseStrokeElementsAt(any(), any(), any(), any()) }
    }

    @Test
    fun `획 도중 측면 버튼을 떼도 지우기는 펜 획으로 바뀌지 않는다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        host(hw, eraserTip = mutableStateOf(PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f))))

        buttonChangeStroke(downButtonState = MotionEvent.BUTTON_STYLUS_PRIMARY, moveButtonState = 0)

        verify(atLeast = 1) { hw.eraseStrokeElementsAt(any(), Emu(1_270_000L), Emu(2_540_000L), Emu(254_000L)) }
        verify(exactly = 0) { hw.startLiveStroke(any(), any()) }
    }

    @Test
    fun `지우개 도구를 고른 스타일러스로 문질러 떼면 마지막 지움 뒤에 문지르기 끝을 한 번 알린다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        host(
            hw,
            eraserTip = mutableStateOf(PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f))),
            penConfig = PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f))
        )

        eraserStroke(tool = MotionEvent.TOOL_TYPE_STYLUS, buttonState = 0)

        verify(exactly = 1) { hw.endErasing() }
        // 마지막 지움 = 이동점 (100, 150) px = (1,270,000, 1,905,000) EMU.
        verifyOrder {
            hw.eraseStrokeElementsAt(any(), Emu(1_270_000L), Emu(1_905_000L), Emu(254_000L))
            hw.endErasing()
        }
    }

    @Test
    fun `지우개 끝으로 문질러 떼면 마지막 지움 뒤에 문지르기 끝을 한 번 알린다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        host(hw, eraserTip = mutableStateOf(PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f))))

        eraserStroke()

        verify(exactly = 1) { hw.endErasing() }
        verifyOrder {
            hw.eraseStrokeElementsAt(any(), Emu(1_270_000L), Emu(1_905_000L), Emu(254_000L))
            hw.endErasing()
        }
    }

    @Test
    fun `측면 버튼을 누른 스타일러스로 문질러 떼면 마지막 지움 뒤에 문지르기 끝을 한 번 알린다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        host(hw, eraserTip = mutableStateOf(PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f))))

        eraserStroke(tool = MotionEvent.TOOL_TYPE_STYLUS, buttonState = MotionEvent.BUTTON_STYLUS_PRIMARY)

        verify(exactly = 1) { hw.endErasing() }
        verifyOrder {
            hw.eraseStrokeElementsAt(any(), Emu(1_270_000L), Emu(1_905_000L), Emu(254_000L))
            hw.endErasing()
        }
    }

    @Test
    fun `대조 - 측면 버튼 없는 스타일러스 획은 문지르기 끝을 알리지 않는다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        host(hw, eraserTip = mutableStateOf(PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f))))

        eraserStroke(tool = MotionEvent.TOOL_TYPE_STYLUS, buttonState = 0)

        verify(exactly = 1) { hw.endLiveStroke(any(), any(), any()) }
        verify(exactly = 0) { hw.endErasing() }
    }

    // ========================================================================
    // helpers
    // ========================================================================

    /** [tool] 로 (100,100) ACTION_DOWN 만 보낸 뒤 [afterDown] 으로 단언하고, 이동 · 손 뗌으로 gesture 를 끝낸다. */
    private fun downThenFinish(tool: Int, buttonState: Int, afterDown: () -> Unit) {
        val downTime = nextDownTime
        nextDownTime += 1_000L
        dispatch(MotionEvent.ACTION_DOWN, downTime, downTime + 16L, 100f, 100f, tool, buttonState, InputDevice.SOURCE_STYLUS)
        afterDown()
        dispatch(MotionEvent.ACTION_MOVE, downTime, downTime + 32L, 100f, 150f, tool, buttonState, InputDevice.SOURCE_STYLUS)
        dispatch(MotionEvent.ACTION_UP, downTime, downTime + 48L, 100f, 150f, tool, 0, InputDevice.SOURCE_STYLUS)
    }

    /**
     * [tool] 포인터로 (100,100) 누름 → (100,150) → 뗌 — 누름 · 이동은 [buttonState] 를 싣고 뗌은 0. 기본은 지우개 끝. 획마다
     * 시각을 뒤로 민다(이벤트 시각이 되돌아가지 않게).
     */
    private fun eraserStroke(
        tool: Int = MotionEvent.TOOL_TYPE_ERASER,
        buttonState: Int = 0,
        source: Int = InputDevice.SOURCE_STYLUS
    ) {
        val downTime = nextDownTime
        nextDownTime += 1_000L
        dispatch(MotionEvent.ACTION_DOWN, downTime, downTime + 16L, 100f, 100f, tool, buttonState, source)
        dispatch(MotionEvent.ACTION_MOVE, downTime, downTime + 32L, 100f, 150f, tool, buttonState, source)
        dispatch(MotionEvent.ACTION_UP, downTime, downTime + 48L, 100f, 150f, tool, 0, source)
    }

    /**
     * 스타일러스로 (100,100) 누름 → (100,150) → (100,200) → 뗌 — 누름은 [downButtonState], 두 이동은 [moveButtonState] 를 싣고
     * 뗌은 0(획 도중 측면 버튼 누름 · 뗌).
     */
    private fun buttonChangeStroke(downButtonState: Int, moveButtonState: Int) {
        val tool = MotionEvent.TOOL_TYPE_STYLUS
        val source = InputDevice.SOURCE_STYLUS
        val downTime = nextDownTime
        nextDownTime += 1_000L
        dispatch(MotionEvent.ACTION_DOWN, downTime, downTime + 16L, 100f, 100f, tool, downButtonState, source)
        dispatch(MotionEvent.ACTION_MOVE, downTime, downTime + 32L, 100f, 150f, tool, moveButtonState, source)
        dispatch(MotionEvent.ACTION_MOVE, downTime, downTime + 48L, 100f, 200f, tool, moveButtonState, source)
        dispatch(MotionEvent.ACTION_UP, downTime, downTime + 64L, 100f, 200f, tool, 0, source)
    }

    private var nextDownTime = 1_000L

    private fun dispatch(
        action: Int,
        downTime: Long,
        eventTime: Long,
        x: Float,
        y: Float,
        tool: Int,
        buttonState: Int,
        source: Int
    ) {
        val properties = MotionEvent.PointerProperties().apply {
            id = 0
            toolType = tool
        }
        val coords = MotionEvent.PointerCoords().apply {
            this.x = x
            this.y = y
            pressure = 0.5f
            size = 1f
        }
        val event = MotionEvent.obtain(
            downTime, eventTime, action, 1, arrayOf(properties), arrayOf(coords),
            0, buttonState, 1f, 1f, 0, 0, source, 0
        )
        composeTestRule.runOnUiThread { hostView.dispatchTouchEvent(event) }
        event.recycle()
        composeTestRule.waitForIdle()
    }

    private fun host(
        hw: HandwritingViewModel,
        eraserTip: MutableState<PenConfig>,
        inputMode: InputMode = InputMode.TextInput,
        penConfig: PenConfig = pen,
        sv: ShapeViewModel? = null,
        placementActive: Boolean = false,
        onCommit: (PageId, PointEMU) -> Unit = { _, _ -> }
    ) {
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
        val document = Document(id = DocumentId.generate(), pages = listOf<Page>(page), metadata = null)
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.selection } returns MutableStateFlow(Selection.collapsed(Cursor(page.flow.paragraphs.first().id, 0)))
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        composeTestRule.setContent {
            hostView = LocalView.current
            val density = LocalDensity.current
            Box(Modifier.size(with(density) { nodeWidthPx.toDp() }, with(density) { nodeHeightPx.toDp() })) {
                EditorInputLayer(
                    documentProvider = { document },
                    inputMode = inputMode,
                    fingerAsPenEnabled = false,
                    penConfig = penConfig,
                    eraserTipConfig = eraserTip.value,
                    rotationSnapEnabled = true,
                    handwritingViewModel = hw,
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { TransformState.IDENTITY },
                    dpi = dpi,
                    tickClock = { composeTestRule.mainClock.currentTime },
                    shapeViewModel = sv,
                    placementActiveProvider = { placementActive },
                    onPlacementCommit = onCommit,
                    modifier = Modifier.testTag("inputLayer")
                )
            }
        }
        composeTestRule.waitForIdle()
    }
}
