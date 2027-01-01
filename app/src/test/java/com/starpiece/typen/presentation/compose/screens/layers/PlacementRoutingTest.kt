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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.HandwritingViewModel
import com.starpiece.typen.document.Px
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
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
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.presentation.compose.screens.input.EditorInputLayer
import com.starpiece.typen.presentation.input.InputMode
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 이미지 배치 모드의 입력 결선 — 실 [EditorInputLayer] 노드에 Touch 를 주입해 배치 콜백
 * (`onPlacementGhost` · `onPlacementCommit`)의 호출과 인자를 잰다.
 *
 * # 주입 경로
 *
 * 실 [EditorInputLayer] 를 600 × 1200 px 노드에 호스팅하고 실 [ViewportManagerImpl] 을 resolver 로 쓴다.
 * 문서는 127 × 254 mm 페이지 두 장(여백 0) — dpi 72 에서 1 px = 12,700 EMU 정확이라 한 장이 360 × 720 px 다.
 * 노드 안에서 첫 페이지는 y 0~720, 페이지 사이 간격 1.5mm(54,000 EMU = 4.251969 px)을 지나 둘째 페이지는
 * y 724.251969~1200(노드 끝)이고, 페이지 오른쪽(x 360~600)은
 * 회색이다. 문서 위 띠는 표시를 200 px 내린 transform(`offsetY = −200`)으로 만든다 — 노드 y 100 이 content
 * y −100 이 된다. 기대 좌표는 전부 `px × 12,700` 으로 손 계산한 리터럴이다.
 *
 * 손가락-펜을 켠 채로 두어(손가락 down 이 손글씨 경로로 가는 설정) 배치 모드가 손글씨 갈래보다 먼저 서는지를
 * 함께 잰다 — 대조 leg 는 배치 모드를 끈 같은 입력이 손글씨로 가는 것을 보인다.
 *
 * 검증 항목:
 * 1. 배치 모드 — 첫 페이지 안 누르기 → 둘째 페이지로 끌기 → 떼기: 고스트 2회(첫 페이지 → 둘째 페이지), 확정 1회
 *    (둘째 페이지 점)
 * 2. 배치 모드 — 페이지 오른쪽 회색에서 누른 뒤 페이지 안으로 끌어 떼기: 콜백 0회
 * 3. 배치 모드 — 첫 페이지 안에서 눌러 문서 위 밖으로 끌어 떼기: 첫 페이지 기준 음수 Y 로 확정
 * 4. 대조 — 배치 모드가 아니면 같은 입력이 손글씨로 가고 배치 콜백은 0회
 * 5. 배치 모드 — 마우스 누르기도 건너뛰지 않고 배치로 가서 끌어 뗀 곳에 확정
 * 6. 배치 모드 — 끄는 중 입력 계층의 gesture 코루틴이 취소되면(pointerInput key 변경) 고스트를 1회 거두고
 *    뒤이은 떼기는 확정하지 않는다
 * 7. 배치 모드 — 스타일러스로 눌러 끌어도 끄는 동안은 손 뗌이 아니다(눌린 Touch 포인터가 없어도 추적 포인터가 눌려
 *    있다) — 끌어 뗀 곳에 확정. 마우스(5)와 같은 기대를 Compose 주입기가 만들지 못하는 스타일러스 도구 종류로 잰다
 * 8. 배치 모드 — 스타일러스로 끄는 중 손가락 둘이 닿아도 세지 않는다(스타일러스가 눌린 동안 손가락은 그 조작을 빼앗지
 *    않는다) — 고스트를 거두지 않고 스타일러스를 뗀 곳에 확정. 7 과 같은 확정 점이 대조다
 * 9. 배치 모드 — 손가락으로 끄는 중 두 번째 손가락이 닿으면 고스트를 1회 거두고, 두 손가락을 떼도 확정하지 않는다. 배치 모드는
 *    남아 다음 누르기가 배치한다. 한 손가락으로 끌어 떼면 확정하는 1 이 대조다
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1000dp-h1600dp")
class PlacementRoutingTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val dpi = 72f
    private val tag = "inputLayer"
    private val nodeWidthPx = 600f
    private val nodeHeightPx = 1200f

    private val firstPageId = PageId.generate()
    private val secondPageId = PageId.generate()
    private val document: Document = Document(
        id = DocumentId.generate(),
        pages = listOf(page(firstPageId), page(secondPageId)),
        metadata = null
    )

    private val ghosts = mutableListOf<Pair<PageId, PointEMU>>()
    private var ghostClears = 0
    private lateinit var hostView: View
    private val commits = mutableListOf<Pair<PageId, PointEMU>>()

    @Test
    fun `배치 모드 - 첫 페이지에서 눌러 둘째 페이지로 끌어 떼면 둘째 페이지 점으로 확정한다`() {
        host(placementActive = true) {
            down(Offset(100f, 300f))
            moveTo(Offset(100f, 800f))
            up()
        }

        assertThat(ghosts).containsExactly(
            firstPageId to PointEMU(Emu(1_270_000L), Emu(3_810_000L)),
            secondPageId to PointEMU(Emu(1_270_000L), Emu(962_000L))
        ).inOrder()
        assertThat(commits).containsExactly(secondPageId to PointEMU(Emu(1_270_000L), Emu(962_000L)))
    }

    @Test
    fun `배치 모드 - 페이지 밖에서 누른 gesture 는 안으로 끌어 떼도 고스트와 확정이 없다`() {
        host(placementActive = true) {
            down(Offset(500f, 300f))
            moveTo(Offset(100f, 300f))
            up()
        }

        assertThat(ghosts).isEmpty()
        assertThat(commits).isEmpty()
    }

    @Test
    fun `배치 모드 - 문서 위 밖으로 끌어 떼면 첫 페이지 기준 음수 Y 로 확정한다`() {
        host(placementActive = true, transformState = TransformState(offsetY = Px(-200f))) {
            // 노드 (100, 300) = content (100, 100) — 첫 페이지 안. 노드 (100, 100) = content (100, −100) — 문서 위 밖.
            down(Offset(100f, 300f))
            moveTo(Offset(100f, 100f))
            up()
        }

        assertThat(ghosts).containsExactly(
            firstPageId to PointEMU(Emu(1_270_000L), Emu(1_270_000L)),
            firstPageId to PointEMU(Emu(1_270_000L), Emu(-1_270_000L))
        ).inOrder()
        assertThat(commits).containsExactly(firstPageId to PointEMU(Emu(1_270_000L), Emu(-1_270_000L)))
    }

    @Test
    fun `대조 - 배치 모드가 아니면 같은 입력은 손글씨로 가고 배치 콜백은 없다`() {
        val handwritingViewModel = mockk<HandwritingViewModel>(relaxed = true)
        val strokePoints = mutableListOf<StrokePoint>()
        every { handwritingViewModel.continueLiveStroke(capture(strokePoints)) } returns Unit

        host(placementActive = false, handwritingViewModel = handwritingViewModel) {
            down(Offset(100f, 300f))
            moveTo(Offset(100f, 400f))
            up()
        }

        assertThat(strokePoints).isNotEmpty()
        assertThat(ghosts).isEmpty()
        assertThat(commits).isEmpty()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `배치 모드 - 마우스 누르기도 배치로 가서 끌어 뗀 곳에 확정한다`() {
        compose(placementActive = true)

        composeTestRule.onNodeWithTag(tag).performMouseInput {
            moveTo(Offset(100f, 300f))
            press()
            moveTo(Offset(100f, 800f))
            release()
        }
        composeTestRule.waitForIdle()

        assertThat(ghosts).containsExactly(
            firstPageId to PointEMU(Emu(1_270_000L), Emu(3_810_000L)),
            secondPageId to PointEMU(Emu(1_270_000L), Emu(962_000L))
        ).inOrder()
        assertThat(commits).containsExactly(secondPageId to PointEMU(Emu(1_270_000L), Emu(962_000L)))
    }

    @Test
    fun `배치 모드 - 스타일러스로 끌어도 끄는 동안은 손 뗌이 아니어서 끌어 뗀 곳에 확정한다`() {
        compose(placementActive = true)
        composeTestRule.waitForIdle()

        stylus(MotionEvent.ACTION_DOWN, 1_016L, 100f, 300f)
        stylus(MotionEvent.ACTION_MOVE, 1_032L, 100f, 800f)
        stylus(MotionEvent.ACTION_UP, 1_048L, 100f, 800f)

        assertThat(ghosts).containsExactly(
            firstPageId to PointEMU(Emu(1_270_000L), Emu(3_810_000L)),
            secondPageId to PointEMU(Emu(1_270_000L), Emu(962_000L))
        ).inOrder()
        assertThat(commits).containsExactly(secondPageId to PointEMU(Emu(1_270_000L), Emu(962_000L)))
    }

    @Test
    fun `배치 모드 - 스타일러스로 끄는 중 닿은 손가락 둘은 세지 않고 스타일러스를 뗀 곳에 확정한다`() {
        compose(placementActive = true)
        composeTestRule.waitForIdle()

        val pen = Pointer(id = 0, tool = MotionEvent.TOOL_TYPE_STYLUS)
        val f1 = Pointer(id = 1, tool = MotionEvent.TOOL_TYPE_FINGER)
        val f2 = Pointer(id = 2, tool = MotionEvent.TOOL_TYPE_FINGER)
        multi(MotionEvent.ACTION_DOWN, 1_016L, listOf(pen at (100f to 300f)))
        multi(MotionEvent.ACTION_MOVE, 1_032L, listOf(pen at (100f to 500f)))
        multi(pointerDown(1), 1_048L, listOf(pen at (100f to 500f), f1 at (250f to 300f)))
        multi(pointerDown(2), 1_064L, listOf(pen at (100f to 500f), f1 at (250f to 300f), f2 at (350f to 300f)))
        multi(MotionEvent.ACTION_MOVE, 1_080L, listOf(pen at (100f to 600f), f1 at (200f to 300f), f2 at (400f to 300f)))
        multi(pointerUp(2), 1_096L, listOf(pen at (100f to 600f), f1 at (200f to 300f), f2 at (400f to 300f)))
        multi(pointerUp(1), 1_112L, listOf(pen at (100f to 600f), f1 at (200f to 300f)))
        multi(MotionEvent.ACTION_MOVE, 1_128L, listOf(pen at (100f to 800f)))
        multi(MotionEvent.ACTION_UP, 1_144L, listOf(pen at (100f to 800f)))

        assertThat(ghostClears).isEqualTo(0)
        // 스타일러스를 뗀 점 (100, 800) px — 둘째 페이지(y 720 + 간격 4.251969 부터) 안 (100, 75.748031) px =
        //   (1,270,000, 1,016,000 − 간격 54,000 = 962,000) EMU.
        assertThat(commits).containsExactly(secondPageId to PointEMU(Emu(1_270_000L), Emu(962_000L)))
    }

    @Test
    fun `배치 모드 - 끄는 중 입력 계층이 다시 시작되면 고스트를 거두고 떼도 확정하지 않는다`() {
        val fingerAsPen = mutableStateOf(true)
        compose(placementActive = true, fingerAsPenEnabled = fingerAsPen)

        composeTestRule.onNodeWithTag(tag).performTouchInput { down(Offset(100f, 300f)) }
        composeTestRule.waitForIdle()
        // pointerInput key(손가락-펜) 변경 — 진행 중 gesture 의 코루틴이 취소되고 새 코루틴이 다음 down 을 기다린다.
        fingerAsPen.value = false
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(tag).performTouchInput { up() }
        composeTestRule.waitForIdle()

        assertThat(ghosts).containsExactly(firstPageId to PointEMU(Emu(1_270_000L), Emu(3_810_000L)))
        assertThat(ghostClears).isEqualTo(1)
        assertThat(commits).isEmpty()
    }

    @Test
    fun `배치 모드 - 손가락으로 끄는 중 두 번째 손가락이 닿으면 고스트를 거두고 떼도 확정하지 않는다`() {
        compose(placementActive = true)

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(100f, 300f))
            moveTo(0, Offset(100f, 400f))
        }
        composeTestRule.waitForIdle()
        // 두 번째 손가락 전 — 고스트가 끈 점까지 따라와 있다.
        assertThat(ghosts.last()).isEqualTo(firstPageId to PointEMU(Emu(1_270_000L), Emu(5_080_000L)))
        assertThat(ghostClears).isEqualTo(0)

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(1, Offset(250f, 400f))
            moveTo(1, Offset(280f, 400f))
        }
        composeTestRule.waitForIdle()
        // 손을 떼기 전 — 두 번째 손가락이 닿은 프레임에 거둔다.
        assertThat(ghostClears).isEqualTo(1)

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            up(1)
            up(0)
        }
        composeTestRule.waitForIdle()
        assertThat(commits).isEmpty()
        assertThat(ghostClears).isEqualTo(1)

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(Offset(200f, 100f))
            up()
        }
        composeTestRule.waitForIdle()
        assertThat(commits).containsExactly(firstPageId to PointEMU(Emu(2_540_000L), Emu(1_270_000L)))
    }

    @Test
    fun `배치 모드 - 끄는 중 시스템이 터치를 취소하면 확정하지 않고 고스트만 거두며 다음 누르기는 배치한다`() {
        compose(placementActive = true)

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(Offset(100f, 300f))
            moveTo(Offset(100f, 400f))
        }
        composeTestRule.waitForIdle()
        // 취소 전 — 고스트가 누른 점에서 끈 점으로 따라와 있다.
        assertThat(ghosts).containsExactly(
            firstPageId to PointEMU(Emu(1_270_000L), Emu(3_810_000L)),
            firstPageId to PointEMU(Emu(1_270_000L), Emu(5_080_000L))
        ).inOrder()

        composeTestRule.onNodeWithTag(tag).performTouchInput { cancel() }
        composeTestRule.waitForIdle()

        assertThat(commits).isEmpty()
        assertThat(ghostClears).isEqualTo(1)

        // 배치 모드는 남아 있어 다음 누르기가 정상 배치된다.
        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(Offset(200f, 100f))
            up()
        }
        composeTestRule.waitForIdle()

        assertThat(commits).containsExactly(firstPageId to PointEMU(Emu(2_540_000L), Emu(1_270_000L)))
    }

    // ========================================================================
    // helpers
    // ========================================================================

    private fun host(
        placementActive: Boolean,
        transformState: TransformState = TransformState.IDENTITY,
        handwritingViewModel: HandwritingViewModel = mockk(relaxed = true),
        touch: TouchInjectionScope.() -> Unit
    ) {
        compose(placementActive, transformState, handwritingViewModel)
        composeTestRule.onNodeWithTag(tag).performTouchInput(touch)
        composeTestRule.waitForIdle()
    }

    private fun compose(
        placementActive: Boolean,
        transformState: TransformState = TransformState.IDENTITY,
        handwritingViewModel: HandwritingViewModel = mockk(relaxed = true),
        fingerAsPenEnabled: MutableState<Boolean> = mutableStateOf(true)
    ) {
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        // 잉크 경로가 선택을 읽으므로 relaxed mock 이 만들지 못하는 StateFlow<Selection> 을 스텁한다.
        val firstParagraphId = (document.pages[0] as PermanentPage).flow.paragraphs.first().id
        every { editorViewModel.selection } returns MutableStateFlow(Selection.collapsed(Cursor(firstParagraphId, 0)))

        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        composeTestRule.setContent {
            hostView = LocalView.current
            val density = LocalDensity.current
            val wDp = with(density) { nodeWidthPx.toDp() }
            val hDp = with(density) { nodeHeightPx.toDp() }
            Box(Modifier.size(wDp, hDp)) {
                EditorInputLayer(
                    documentProvider = { document },
                    inputMode = InputMode.TextInput,
                    fingerAsPenEnabled = fingerAsPenEnabled.value,
                    penConfig = PenConfig(penType = PenType.PEN),
                    eraserTipConfig = PenConfig(penType = PenType.ERASER),
                    rotationSnapEnabled = true,
                    handwritingViewModel = handwritingViewModel,
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { transformState },
                    dpi = dpi,
                    tickClock = { composeTestRule.mainClock.currentTime },
                    placementActiveProvider = { placementActive },
                    onPlacementGhost = { pageId, point -> ghosts += pageId to point },
                    onPlacementGhostClear = { ghostClears++ },
                    onPlacementCommit = { pageId, point -> commits += pageId to point },
                    modifier = Modifier.testTag(tag)
                )
            }
        }
    }

    /** 스타일러스 도구 종류 [MotionEvent] 를 Compose 호스트 view 에 직접 dispatch 한다(Compose 주입기는 도구 종류를 못 정한다). */
    private fun stylus(action: Int, eventTime: Long, x: Float, y: Float) {
        val properties = MotionEvent.PointerProperties().apply {
            id = 0
            toolType = MotionEvent.TOOL_TYPE_STYLUS
        }
        val coords = MotionEvent.PointerCoords().apply {
            this.x = x
            this.y = y
            pressure = 0.5f
            size = 1f
        }
        val event = MotionEvent.obtain(
            1_000L, eventTime, action, 1, arrayOf(properties), arrayOf(coords),
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0
        )
        composeTestRule.runOnUiThread { hostView.dispatchTouchEvent(event) }
        event.recycle()
        composeTestRule.waitForIdle()
    }

    private data class Pointer(val id: Int, val tool: Int)

    private data class Placed(val pointer: Pointer, val x: Float, val y: Float)

    private infix fun Pointer.at(xy: Pair<Float, Float>) = Placed(this, xy.first, xy.second)

    private fun pointerDown(index: Int) = MotionEvent.ACTION_POINTER_DOWN or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)

    private fun pointerUp(index: Int) = MotionEvent.ACTION_POINTER_UP or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)

    /** 여러 도구 종류의 포인터를 한 [MotionEvent] 에 실어 dispatch 한다 — 스타일러스는 index 0 을 유지한다. */
    private fun multi(action: Int, eventTime: Long, ps: List<Placed>) {
        val properties = ps.map { p ->
            MotionEvent.PointerProperties().apply {
                id = p.pointer.id
                toolType = p.pointer.tool
            }
        }.toTypedArray()
        val coords = ps.map { p ->
            MotionEvent.PointerCoords().apply {
                x = p.x
                y = p.y
                pressure = 0.5f
                size = 1f
            }
        }.toTypedArray()
        val event = MotionEvent.obtain(
            1_000L, eventTime, action, ps.size, properties, coords,
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN or InputDevice.SOURCE_STYLUS, 0
        )
        composeTestRule.runOnUiThread { hostView.dispatchTouchEvent(event) }
        event.recycle()
        composeTestRule.waitForIdle()
    }

    private fun page(id: PageId): PermanentPage {
        val base = Document.createEmpty().pages.first() as PermanentPage
        return PermanentPage(
            id = id,
            pageSettings = PageSettings(
                pageSize = PageSize(widthEmu = Emu(4_572_000L), heightEmu = Emu(9_144_000L)),
                margins = PageMargins(top = Emu(0L), right = Emu(0L), bottom = Emu(0L), left = Emu(0L))
            ),
            overlays = emptyList(),
            flow = base.flow,
            ephemeralPageIds = emptyList()
        )
    }
}
