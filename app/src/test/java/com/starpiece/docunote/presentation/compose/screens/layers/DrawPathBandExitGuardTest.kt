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
import com.starpiece.docunote.application.viewmodel.ShapeViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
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

/**
 * `runShapePath` / `runStrokePath` / `runEraserPath` 의 drag 프레임이 owner band(첫 hit
 * page)를 이탈했다 재진입할 때, 이탈 프레임을 `hit == null` 과 동형으로 skip 하고 재진입
 * 프레임부터 같은 live 상태에 이어짐을 봉인한다.
 *
 * # 주입 경로
 *
 * 실 [EditorInputLayer] 를 600×1200 px 노드에 호스팅하고 실 [ViewportManagerImpl] 을 resolver 로
 * 결합해 `down(300, 300)` → `moveTo(300, 400)`(page0 band 안) → `moveTo(300, 800)`(page1 band
 * 이탈) → `moveTo(300, 500)`(page0 band 재진입) → `up()` 을 주입한다. dpi=72 에서 1 px = 12,700
 * EMU 정확이므로 down/in-band/재진입 프레임의 page-local EMU 좌표는 각각 `(3,810,000,
 * 3,810,000)` / `(3,810,000, 5,080,000)` / `(3,810,000, 6,350,000)` 인 독립 리터럴이다(순변환
 * 재유도 아님). 이탈 프레임의 band-local y 는 page1 기준 float 절사가 섞여 정확한 EMU 값을
 * 단언하지 않고, 대신 "모든 캡처 y ≥ down y"(경로가 아래로만 진행하므로 그보다 작은 y 는 다른
 * band 의 band-local 누수) 로 그 프레임의 존재/부재를 판별한다.
 *
 * # oracle
 *
 * 캡처된 좌표 sequence 와 시작/종료/취소 호출 횟수로 판별한다 — 이탈 프레임이 좌표를
 * 흘리면(pre-fix) 캡처 리스트에 down y 보다 작은 값이 섞이거나(도형·손글씨), erase 호출 수가
 * 커서 갱신 호출 수와 어긋난다(지우개, 4:3 vs 3:3). 이벤트 수와 무관한 판별은 "전 캡처 y ≥ down
 * y" 와 "마지막 캡처 = 재진입 리터럴" 두 단언이 담당하고, `containsExactly` / `exactly = 3` 의
 * 정확 개수 단언은 Compose `performTouchInput.moveTo` 가 호출당 move 이벤트를 정확히 1개 보낸다는
 * 사실(swipe 와 달리 보간 없음 — 본 하네스 GREEN 실측)에 기대는 더 엄격한 형태다(중복 프레임까지
 * 잡는다). 지우개 leg 의 이탈 프레임 커서 숨김은 up·finally 의 `clearEraserCursor` 와 구분하기
 * 위해 in-band 지우기 → 숨김 → 재진입 지우기 의 상대 순서로 단언한다(`verifyOrder`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1000dp-h1600dp")
class DrawPathBandExitGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val dpi = 72f
    private val tag = "inputLayer"

    // 노드 px 크기 — page1 band 를 덮도록 page0(A5, ~595px) 높이 + 여유.
    private val nodeWidthPx = 600f
    private val nodeHeightPx = 1200f

    // 주입 좌표(px) — down/in-band 는 page0(A5, 약 595px) band 안, 이탈은 그 너머(page1 band),
    // 재진입은 다시 page0 band 로.
    private val downX = 300f
    private val downY = 300f
    private val inBandY = 400f
    private val exitY = 800f
    private val reentryY = 500f

    // dpi=72 → 1 px = 914,400 / 72 = 12,700 EMU 정확. down/in-band/재진입 리터럴(순변환 재유도 아님).
    private val downEmu = 3_810_000L
    private val inBandEmu = 5_080_000L
    private val reentryEmu = 6_350_000L

    private fun twoA5PageDoc(): Document {
        val page0 = a5Page(PageId.generate())
        val page1 = a5Page(PageId.generate())
        return Document(id = DocumentId.generate(), pages = listOf<Page>(page0, page1), metadata = null)
    }

    private fun a5Page(pageId: PageId): PermanentPage {
        val base = Document.createEmpty().pages.first() as PermanentPage
        return PermanentPage(
            id = pageId,
            pageSettings = PageSettings(
                pageSize = PageSize.A5,
                margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
            ),
            overlays = emptyList(),
            flow = base.flow,
            ephemeralPageIds = emptyList()
        )
    }

    @Test
    fun `shape drag skips band-exit frame and resumes at reentry`() {
        val document = twoA5PageDoc()
        val ownerPage = document.pages[0].id

        val shapeVm = mockk<ShapeViewModel>(relaxed = true)
        val hwVm = mockk<HandwritingViewModel>(relaxed = true)
        val editorVm = mockk<EditorViewModel>(relaxed = true)

        val updatePoints = mutableListOf<PointEMU>()
        every { shapeVm.updateDrawing(capture(updatePoints)) } returns Unit

        hostAndDrag(
            document = document,
            inputMode = InputMode.ShapeDrawing,
            penConfig = PenConfig(),
            shapeViewModel = shapeVm,
            handwritingViewModel = hwVm,
            editorViewModel = editorVm
        )

        verify(exactly = 1) { shapeVm.startDrawing(ownerPage, PointEMU(downEmu, downEmu)) }
        verify(exactly = 1) { shapeVm.commitShape() }
        verify(exactly = 0) { shapeVm.cancelDrawing() }

        // 이탈 프레임(y ≈ 800px)의 좌표는 흘러들지 않는다 — 캡처가 정확히 in-band → 재진입
        // 순서로만 존재한다(pre-fix 는 이탈 프레임의 band-local y 도 그대로 섞여 이 등치가 깨진다).
        assertThat(updatePoints.map { it.y }).containsExactly(inBandEmu, reentryEmu).inOrder()
        // 마지막 캡처 = 재진입 리터럴 (x = 300 px = 3,810,000, y = 500 px = 6,350,000).
        assertThat(updatePoints.last()).isEqualTo(PointEMU(downEmu, reentryEmu))
        updatePoints.forEach { assertThat(it.y).isAtLeast(downEmu) }
    }

    @Test
    fun `stroke drag skips band-exit frame and continues the same live stroke`() {
        val document = twoA5PageDoc()
        val ownerPage = document.pages[0].id

        val hwVm = mockk<HandwritingViewModel>(relaxed = true)
        val editorVm = mockk<EditorViewModel>(relaxed = true)

        val continuedPoints = mutableListOf<StrokePoint>()
        every { hwVm.continueLiveStroke(capture(continuedPoints)) } returns Unit

        hostAndDrag(
            document = document,
            inputMode = InputMode.ShapeDrawing,
            penConfig = PenConfig(penType = PenType.PEN),
            shapeViewModel = null,
            handwritingViewModel = hwVm,
            editorViewModel = editorVm
        )

        verify(exactly = 1) { hwVm.startLiveStroke(ownerPage, any()) }
        verify(exactly = 1) { hwVm.endLiveStroke(any(), any(), any()) }
        // 이탈 프레임을 cancel 하지 않는다 — skip 이 곧 이어짐(같은 live 상태, R8).
        verify(exactly = 0) { hwVm.cancelLiveStroke() }

        assertThat(continuedPoints.map { it.y }).containsExactly(inBandEmu, reentryEmu).inOrder()
        // 마지막 캡처 = 재진입 리터럴 (x = 300 px = 3,810,000, y = 500 px = 6,350,000).
        assertThat(continuedPoints.last().x).isEqualTo(downEmu)
        assertThat(continuedPoints.last().y).isEqualTo(reentryEmu)
        continuedPoints.forEach { assertThat(it.y).isAtLeast(downEmu) }
    }

    @Test
    fun `eraser drag skips erase and cursor update on band-exit frame but keeps cursor hidden`() {
        val document = twoA5PageDoc()
        val ownerPage = document.pages[0].id

        val hwVm = mockk<HandwritingViewModel>(relaxed = true)
        val editorVm = mockk<EditorViewModel>(relaxed = true)

        val eraseY = mutableListOf<Long>()
        every {
            hwVm.eraseStrokeElementsAt(any(), any(), capture(eraseY), any())
        } returns Unit
        val cursorCenters = mutableListOf<PointEMU>()
        every {
            hwVm.updateEraserCursor(any(), capture(cursorCenters), any())
        } returns Unit

        hostAndDrag(
            document = document,
            inputMode = InputMode.ShapeDrawing,
            penConfig = PenConfig(penType = PenType.ERASER),
            shapeViewModel = null,
            handwritingViewModel = hwVm,
            editorViewModel = editorVm
        )

        // erase 는 전부 owner(page0) 대상이고, 캡처 y 는 down → in-band → 재진입 3개뿐이다 —
        // 이탈 프레임(y ≈ 800px)은 지우기 자체를 건너뛴다(post-fix 3, pre-fix 는 이탈 프레임도
        // 지워 4 로 어긋난다).
        verify(exactly = 3) { hwVm.eraseStrokeElementsAt(ownerPage, any(), any(), any()) }
        assertThat(eraseY).containsExactly(downEmu, inBandEmu, reentryEmu).inOrder()

        // 지우기 호출과 커서 갱신 호출이 1:1 로 짝지어진다 — pre-fix 는 이탈 프레임이 지우기만
        // 하고 커서는 숨기므로(erase=4, cursor=3) 이 등치가 깨진다.
        assertThat(cursorCenters).hasSize(3)
        verify(exactly = cursorCenters.size) { hwVm.updateEraserCursor(ownerPage, any(), any()) }

        // 이탈 프레임에서 커서가 내려간다(커서 숨김 정책 유지 — ADR-0121 결정 3). up 프레임과
        // runStrokePath 의 finally 도 clearEraserCursor 를 부르므로 총 호출 수(≥ 1)로는 이탈 프레임
        // 호출을 가려낼 수 없다 — in-band 지우기(5,080,000) 와 재진입 지우기(6,350,000) 사이에
        // 숨김이 놓이는 상대 순서로 단언한다(그 사이의 clearEraserCursor 는 이탈 프레임 것뿐이다).
        verifyOrder {
            hwVm.eraseStrokeElementsAt(ownerPage, any(), inBandEmu, any())
            hwVm.clearEraserCursor()
            hwVm.eraseStrokeElementsAt(ownerPage, any(), reentryEmu, any())
        }
    }

    /**
     * 실 [EditorInputLayer] 를 px 고정 노드에 호스팅하고 down → in-band → band 이탈 → 재진입 →
     * up 을 주입해 그리기/지우기 helper 를 구동한다. [ViewportManagerImpl] 을 실 resolver 로
     * 결합(band-resolution 실 구동) — [ElementCreationAttributionTest.hostAndDrag] 원형.
     */
    private fun hostAndDrag(
        document: Document,
        inputMode: InputMode,
        penConfig: PenConfig,
        shapeViewModel: ShapeViewModel?,
        handwritingViewModel: HandwritingViewModel,
        editorViewModel: EditorViewModel
    ) {
        // P111 — EditorInputLayer 손글씨 pre-gate 가 이 레이어에 첫 VM selection read 를
        //   만든다. relaxed mock 은 StateFlow<Selection> 반환을 스스로 유도하지 못하므로 여기서
        //   명시 스텁한다.
        val firstParagraphId = (document.pages[0] as PermanentPage).flow.paragraphs.first().id
        every { editorViewModel.selection } returns
            MutableStateFlow(Selection.collapsed(Cursor(firstParagraphId, 0)))

        val viewportManager = ViewportManagerImpl()
        composeTestRule.setContent {
            val density = LocalDensity.current
            val wDp = with(density) { nodeWidthPx.toDp() }
            val hDp = with(density) { nodeHeightPx.toDp() }
            // 부모 Box 를 px 고정 → 내부 fillMaxSize 노드가 정확히 그 px 를 채운다(density 무관).
            Box(Modifier.size(wDp, hDp)) {
                EditorInputLayer(
                    documentProvider = { document },
                    inputMode = inputMode,
                    fingerAsPenEnabled = true,
                    penConfig = penConfig,
                    handwritingViewModel = handwritingViewModel,
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { TransformState.IDENTITY },
                    dpi = dpi,
                    tickClock = { composeTestRule.mainClock.currentTime },
                    shapeViewModel = shapeViewModel,
                    modifier = Modifier.testTag(tag)
                )
            }
        }

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(Offset(downX, downY))
            moveTo(Offset(downX, inBandY))
            moveTo(Offset(downX, exitY))
            moveTo(Offset(downX, reentryY))
            up()
        }
        composeTestRule.waitForIdle()
    }
}
