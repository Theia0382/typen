package com.starpiece.typen.presentation.compose.screens.layers

import com.starpiece.typen.document.Emu
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.HandwritingViewModel
import com.starpiece.typen.application.viewmodel.ShapeViewModel
import com.starpiece.typen.document.Px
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
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.presentation.compose.screens.input.EditorInputLayer
import com.starpiece.typen.presentation.input.InputMode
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
 * 펜 · 도형 · 지우개 처리기의 owner 기준 연속 사상과 페이지 사각형
 * 시작 게이트를 봉인한다(ADR-0127).
 *
 * # 규칙 요지
 *
 * - **손글씨** — drag 가 owner band(첫 hit page)를 벗어나도 매 프레임
 *   `screenPixelToOwnerPageLocalEMU(owner = firstHit.pageId)` 로 무clamp 연장한다. page 밖
 *   (음수 포함) 좌표가 그대로 누적되며, 표시(렌더 clip)만 owner page 사각형으로 잘린다 — 이 클래스는
 *   좌표 누적만 본다.
 * - **도형** — 같은 사상의 무clamp 점을 그대로 `updateDrawing` 에 넘긴다. 끝점의 owner page 사각형 clamp 와
 *   선 잉크 돌출량 안쪽 clamp 는 `ShapeViewModel.updateDrawing`(→ `ElementPagePlacement.drawingEndpoint`)이
 *   한다 — clamp 전 포인터로 막힌 변을 재야 하므로 어댑터는 자르지 않는다(끝점 결과는 그쪽 테스트가 봉인).
 * - **지우개** — ADR-0121 그대로다: owner band 이탈 프레임은 지우기·커서 갱신을
 *   건너뛰고 커서만 숨긴다. 대상 page 는 첫 hit band 로 고정(X3).
 * - **시작 게이트** — 그리기·지우기의 시작은 페이지 사각형 안 down 에서만 일어난다. first hit
 *   직후 그 지점이 페이지 사각형 밖이면(`ScreenPageMapping.isOutsidePageRect`) 아무 것도 시작하지 않고
 *   [EditorInputLayer]의 `onTapOutsidePage` 를 호출한 뒤 종료한다(editor Spec §24.5 여백 tap ① 과 같은 처분).
 * - **문서 위 · 아래 밖**(G16-6 · 7 · 8) — owner 기준 사상은 첫 page 위 · 마지막 page 아래에서도 좌표를
 *   내므로 손글씨는 그 점을 누적하고 도형도 그 무clamp 점을 그대로 넘긴다(아래 → 아랫변 밖, 위 → 윗변 밖).
 *   지우개는 band 판정(page-local 역변환)을 쓰므로 문서 밖 프레임은 지우기 · 커서 갱신을 건너뛰고
 *   커서를 숨기지 않는다. 손가락 지우개는 손가락 판정이 나기 전까지 지우기를 미뤘다가 판정이 잉크로 나는 첫 프레임(slop 을
 *   넘는 프레임 — 그 프레임이 문서 밖 · band 밖이어도)에 재생한다. 아래 leg 는 노드 안의 문서 아래 띠를, 위 leg 는 표시를 200 px 내린 transform
 *   으로 만든 노드 안의 문서 위 띠를 쓴다.
 *
 * # 주입 경로
 *
 * 실 [EditorInputLayer] 를 600×1200 px 노드에 호스팅하고 실 [ViewportManagerImpl] 을 resolver 로
 * 결합한다. dpi=72 에서 1 px = 12,700 EMU 정확이므로 각 leg 의 기대 좌표는 전부 이 테스트가 배치한
 * 독립 리터럴이다(순변환 재유도 아님). A5 page 는
 * `W_A5 = 5,328,000` · `H_A5 = 7,560,000` EMU. 두 page 사이에는 간격 1.5mm = 54,000 EMU(4.251969 px)가 있어 page1
 * 원점 Y 는 7,560,000 + 54,000 = 7,614,000 EMU(≈ 599.53 px)다.
 *
 * # oracle
 *
 * 캡처된 좌표 sequence 와 시작/종료/취소 호출 횟수로 판별한다. X1·X2·X5·X6a~f·X7·X8 은 그리기 drag 를
 * owner 기준 연속 사상 대신 band 에 구속(이탈 프레임 skip · band-local clamp)하거나 시작 게이트가 없는
 * 구현에서 실패하는 판별 leg 다. X4(도형 in-band 수평)는 어댑터가 도형 끝점을 페이지로 자르는 구현에서 실패한다.
 * X3(지우개)는 그런 구현에서도 통과하는 비회귀 leg 다 — 지우개의 band 이탈 skip 이 지켜지는지를 본다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1000dp-h1600dp")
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
    private val outsideX = 500f

    // dpi=72 → 1 px = 914,400 / 72 = 12,700 EMU 정확 (순변환 재유도 아님 — 독립 리터럴).
    private val downEmu = 3_810_000L
    private val inBandEmu = 5_080_000L
    private val reentryEmu = 6_350_000L
    private val exitOwnerUnclampedEmu = 10_160_000L // 800px owner(page0, top=0) 무clamp
    private val outsideXEmu = 6_350_000L // 500px, W_A5(5,328,000) 밖
    private val heightA5Emu = 7_560_000L
    private val widthA5Emu = 5_328_000L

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
                margins = PageMargins(top = Emu(0L), right = Emu(0L), bottom = Emu(0L), left = Emu(0L))
            ),
            overlays = emptyList(),
            flow = base.flow,
            ephemeralPageIds = emptyList()
        )
    }

    // ============================================================
    // X1 — 도형 세로: owner-local 무clamp 점 전달(clamp 는 updateDrawing 몫).
    // ============================================================

    @Test
    fun `X1 shape drag passes the unclamped owner-local point on band exit and resumes tracking`() {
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
        ) {
            down(Offset(downX, downY))
            moveTo(Offset(downX, inBandY))
            moveTo(Offset(downX, exitY))
            moveTo(Offset(downX, reentryY))
            up()
        }

        verify(exactly = 1) { shapeVm.startDrawing(ownerPage, PointEMU(Emu(downEmu), Emu(downEmu))) }
        verify(exactly = 1) { shapeVm.commitShape() }
        verify(exactly = 0) { shapeVm.cancelDrawing() }

        // 이탈 프레임은 사라지지 않는다 — owner 사각형 하단(H_A5) 밖 무clamp 점 그대로 캡처에 남는다.
        assertThat(updatePoints).containsExactly(
            PointEMU(Emu(downEmu), Emu(inBandEmu)),
            PointEMU(Emu(downEmu), Emu(exitOwnerUnclampedEmu)),
            PointEMU(Emu(downEmu), Emu(reentryEmu))
        ).inOrder()
        assertThat(exitOwnerUnclampedEmu).isGreaterThan(heightA5Emu)
    }

    // ============================================================
    // X2 — 손글씨 세로: owner-local 무clamp 연장(page 밖 좌표 저장).
    // ============================================================

    @Test
    fun `X2 stroke drag extends past owner rect on band exit without clamping`() {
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
        ) {
            down(Offset(downX, downY))
            moveTo(Offset(downX, inBandY))
            moveTo(Offset(downX, exitY))
            moveTo(Offset(downX, reentryY))
            up()
        }

        verify(exactly = 1) { hwVm.startLiveStroke(ownerPage, any()) }
        verify(exactly = 1) { hwVm.endLiveStroke(any(), any(), any()) }
        verify(exactly = 0) { hwVm.cancelLiveStroke() }

        // 이탈 프레임의 owner-local y 는 page 밖(H_A5 밖)이나 절단되지 않고 그대로 누적된다.
        assertThat(continuedPoints.map { it.y.value }).containsExactly(
            inBandEmu,
            exitOwnerUnclampedEmu,
            reentryEmu
        ).inOrder()
        continuedPoints.forEach { assertThat(it.x).isEqualTo(Emu(downEmu)) }
        assertThat(exitOwnerUnclampedEmu).isGreaterThan(heightA5Emu)
    }

    // ============================================================
    // X3 — 지우개: 이탈 프레임 skip 비회귀(ADR-0121 3항 유지).
    // ============================================================

    @Test
    fun `X3 eraser drag skips erase and cursor update on band-exit frame but keeps cursor hidden`() {
        val document = twoA5PageDoc()
        val ownerPage = document.pages[0].id

        val hwVm = mockk<HandwritingViewModel>(relaxed = true)
        val editorVm = mockk<EditorViewModel>(relaxed = true)

        val eraseY = mutableListOf<Long>()
        every {
            hwVm.eraseStrokeElementsAt(any(), any(), Emu(capture(eraseY)), any())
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
        ) {
            down(Offset(downX, downY))
            moveTo(Offset(downX, inBandY))
            moveTo(Offset(downX, exitY))
            moveTo(Offset(downX, reentryY))
            up()
        }

        verify(exactly = 3) { hwVm.eraseStrokeElementsAt(ownerPage, any(), any(), any()) }
        assertThat(eraseY).containsExactly(downEmu, inBandEmu, reentryEmu).inOrder()

        assertThat(cursorCenters).hasSize(3)
        verify(exactly = cursorCenters.size) { hwVm.updateEraserCursor(ownerPage, any(), any()) }

        verifyOrder {
            hwVm.eraseStrokeElementsAt(ownerPage, any(), Emu(inBandEmu), any())
            hwVm.clearEraserCursor()
            hwVm.eraseStrokeElementsAt(ownerPage, any(), Emu(reentryEmu), any())
        }
    }

    // ============================================================
    // X4 — 도형 수평: in-band 에서도 페이지 오른쪽 밖 x 를 자르지 않고 넘긴다.
    // ============================================================

    @Test
    fun `X4 shape drag passes x past the owner rect right edge within the band`() {
        val document = twoA5PageDoc()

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
        ) {
            down(Offset(downX, downY))
            moveTo(Offset(outsideX, inBandY))
            up()
        }

        assertThat(updatePoints).containsExactly(PointEMU(Emu(outsideXEmu), Emu(inBandEmu)))
        assertThat(outsideXEmu).isGreaterThan(widthA5Emu)
    }

    // ============================================================
    // X5 — 손글씨 수평: page-out 무clamp 연장.
    // ============================================================

    @Test
    fun `X5 stroke drag extends past owner rect on horizontal page-out`() {
        val document = twoA5PageDoc()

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
        ) {
            down(Offset(downX, downY))
            moveTo(Offset(outsideX, inBandY))
            up()
        }

        assertThat(continuedPoints).hasSize(1)
        assertThat(continuedPoints.first().x).isEqualTo(Emu(outsideXEmu))
        assertThat(continuedPoints.first().y).isEqualTo(Emu(inBandEmu))
        assertThat(outsideXEmu).isGreaterThan(widthA5Emu)
    }

    // ============================================================
    // X6a/b/c — 시작 게이트: 페이지 사각형 밖 down 은 아무 것도 시작하지 않는다.
    // ============================================================

    @Test
    fun `X6a pen down outside page rect does not start a stroke and notifies onTapOutsidePage`() {
        val document = twoA5PageDoc()

        val hwVm = mockk<HandwritingViewModel>(relaxed = true)
        val editorVm = mockk<EditorViewModel>(relaxed = true)
        var outsideCount = 0

        hostAndDrag(
            document = document,
            inputMode = InputMode.ShapeDrawing,
            penConfig = PenConfig(penType = PenType.PEN),
            shapeViewModel = null,
            handwritingViewModel = hwVm,
            editorViewModel = editorVm,
            onTapOutsidePage = { outsideCount++ }
        ) {
            down(Offset(outsideX, downY))
            moveTo(Offset(outsideX, inBandY))
            up()
        }

        verify(exactly = 0) { hwVm.startLiveStroke(any(), any()) }
        verify(exactly = 0) { hwVm.continueLiveStroke(any()) }
        verify(exactly = 0) { hwVm.endLiveStroke(any(), any(), any()) }
        assertThat(outsideCount).isEqualTo(1)
        // 잉크 경로의 collapseSelectionIfActive 는 시작 게이트와 무관하게 먼저 발화한다.
        verify(exactly = 1) { editorVm.collapseSelectionIfActive() }
    }

    @Test
    fun `X6b shape down outside page rect does not start drawing and notifies onTapOutsidePage`() {
        val document = twoA5PageDoc()

        val shapeVm = mockk<ShapeViewModel>(relaxed = true)
        val hwVm = mockk<HandwritingViewModel>(relaxed = true)
        val editorVm = mockk<EditorViewModel>(relaxed = true)
        var outsideCount = 0

        hostAndDrag(
            document = document,
            inputMode = InputMode.ShapeDrawing,
            penConfig = PenConfig(),
            shapeViewModel = shapeVm,
            handwritingViewModel = hwVm,
            editorViewModel = editorVm,
            onTapOutsidePage = { outsideCount++ }
        ) {
            down(Offset(outsideX, downY))
            moveTo(Offset(outsideX, inBandY))
            up()
        }

        verify(exactly = 0) { shapeVm.startDrawing(any(), any()) }
        verify(exactly = 0) { shapeVm.updateDrawing(any()) }
        verify(exactly = 0) { shapeVm.commitShape() }
        assertThat(outsideCount).isEqualTo(1)
        // 도형 그리기 경로는 잉크 경로가 아니라 collapseSelectionIfActive 를 부르지 않는다.
        verify(exactly = 0) { editorVm.collapseSelectionIfActive() }
    }

    @Test
    fun `X6c eraser down outside page rect does not start erasing and notifies onTapOutsidePage`() {
        val document = twoA5PageDoc()

        val hwVm = mockk<HandwritingViewModel>(relaxed = true)
        val editorVm = mockk<EditorViewModel>(relaxed = true)
        var outsideCount = 0

        hostAndDrag(
            document = document,
            inputMode = InputMode.ShapeDrawing,
            penConfig = PenConfig(penType = PenType.ERASER),
            shapeViewModel = null,
            handwritingViewModel = hwVm,
            editorViewModel = editorVm,
            onTapOutsidePage = { outsideCount++ }
        ) {
            down(Offset(outsideX, downY))
            moveTo(Offset(outsideX, inBandY))
            up()
        }

        verify(exactly = 0) { hwVm.eraseStrokeElementsAt(any(), any(), any(), any()) }
        verify(exactly = 0) { hwVm.updateEraserCursor(any(), any(), any()) }
        // 게이트가 ERASER 분기(try/finally) 진입 앞이라 finally 의 clearEraserCursor 도 도달하지 않는다.
        verify(exactly = 0) { hwVm.clearEraserCursor() }
        assertThat(outsideCount).isEqualTo(1)
        // 지우개도 잉크 경로를 거치므로 collapseSelectionIfActive 는 1회 발화한다.
        verify(exactly = 1) { editorVm.collapseSelectionIfActive() }
    }

    // ============================================================
    // X6d/e/f — 시작 게이트: 페이지 사이 간격 안 down 도 사각형 밖이라 아무 것도 시작하지 않는다.
    // ============================================================
    //
    // page0 아래 변 595.2756 px(7,560,000 / 12,700), 간격 4.2520 px(54,000 / 12,700) → 간격 y [595.2756, 599.5276),
    // 중간점 597.4016(수기 독립 리터럴). y 596.5 는 page0 띠 · 598.5 는 page1 띠의 간격 안이다.

    private val gapUpperY = 596.5f
    private val gapLowerY = 598.5f

    @Test
    fun `X6d pen down in the gap between pages does not start a stroke and notifies onTapOutsidePage`() {
        val document = twoA5PageDoc()

        val hwVm = mockk<HandwritingViewModel>(relaxed = true)
        val editorVm = mockk<EditorViewModel>(relaxed = true)
        var outsideCount = 0

        hostAndDrag(
            document = document,
            inputMode = InputMode.ShapeDrawing,
            penConfig = PenConfig(penType = PenType.PEN),
            shapeViewModel = null,
            handwritingViewModel = hwVm,
            editorViewModel = editorVm,
            onTapOutsidePage = { outsideCount++ }
        ) {
            down(Offset(downX, gapUpperY))
            moveTo(Offset(downX, inBandY))
            up()
        }

        verify(exactly = 0) { hwVm.startLiveStroke(any(), any()) }
        verify(exactly = 0) { hwVm.continueLiveStroke(any()) }
        verify(exactly = 0) { hwVm.endLiveStroke(any(), any(), any()) }
        assertThat(outsideCount).isEqualTo(1)
    }

    @Test
    fun `X6e shape down in the gap between pages does not start drawing and notifies onTapOutsidePage`() {
        val document = twoA5PageDoc()

        val shapeVm = mockk<ShapeViewModel>(relaxed = true)
        val hwVm = mockk<HandwritingViewModel>(relaxed = true)
        val editorVm = mockk<EditorViewModel>(relaxed = true)
        var outsideCount = 0

        hostAndDrag(
            document = document,
            inputMode = InputMode.ShapeDrawing,
            penConfig = PenConfig(),
            shapeViewModel = shapeVm,
            handwritingViewModel = hwVm,
            editorViewModel = editorVm,
            onTapOutsidePage = { outsideCount++ }
        ) {
            down(Offset(downX, gapLowerY))
            moveTo(Offset(downX, exitY))
            up()
        }

        verify(exactly = 0) { shapeVm.startDrawing(any(), any()) }
        verify(exactly = 0) { shapeVm.updateDrawing(any()) }
        verify(exactly = 0) { shapeVm.commitShape() }
        assertThat(outsideCount).isEqualTo(1)
    }

    @Test
    fun `X6f eraser down in the gap between pages does not start erasing and notifies onTapOutsidePage`() {
        val document = twoA5PageDoc()

        val hwVm = mockk<HandwritingViewModel>(relaxed = true)
        val editorVm = mockk<EditorViewModel>(relaxed = true)
        var outsideCount = 0

        hostAndDrag(
            document = document,
            inputMode = InputMode.ShapeDrawing,
            penConfig = PenConfig(penType = PenType.ERASER),
            shapeViewModel = null,
            handwritingViewModel = hwVm,
            editorViewModel = editorVm,
            onTapOutsidePage = { outsideCount++ }
        ) {
            down(Offset(downX, gapUpperY))
            moveTo(Offset(downX, inBandY))
            up()
        }

        verify(exactly = 0) { hwVm.eraseStrokeElementsAt(any(), any(), any(), any()) }
        verify(exactly = 0) { hwVm.updateEraserCursor(any(), any(), any()) }
        verify(exactly = 0) { hwVm.clearEraserCursor() }
        assertThat(outsideCount).isEqualTo(1)
    }

    // ============================================================
    // X7/X8 — page1 에서 시작해 page0 쪽으로 넘어가는 상단 밖 연장.
    // ============================================================

    @Test
    fun `X7 shape drag started on page1 passes the negative owner-local y when crossing into page0 band`() {
        val document = twoA5PageDoc()
        val ownerPage = document.pages[1].id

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
        ) {
            down(Offset(downX, exitY)) // page1 band 안(첫 점 y 는 float 절사라 any() 로 단언).
            moveTo(Offset(downX, inBandY)) // page0 band — owner(page1) 상단 밖.
            up()
        }

        verify(exactly = 1) { shapeVm.startDrawing(ownerPage, any()) }
        // owner(page1) 기준 y = 400 × 12,700 − (7,560,000 + 간격 54,000) = −2,534,000 (원점 절삭 순서차 ±1) — 윗변 밖 그대로.
        assertThat(updatePoints).hasSize(1)
        assertThat(updatePoints.first().x).isEqualTo(Emu(downEmu))
        assertThat(updatePoints.first().y.value).isIn(com.google.common.collect.Range.closed(-2_534_001L, -2_533_999L))
    }

    @Test
    fun `X8 stroke drag started on page1 extends negative when crossing into page0 band`() {
        val document = twoA5PageDoc()
        val ownerPage = document.pages[1].id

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
        ) {
            down(Offset(downX, exitY))
            moveTo(Offset(downX, inBandY))
            up()
        }

        verify(exactly = 1) { hwVm.startLiveStroke(ownerPage, any()) }
        verify(exactly = 1) { hwVm.endLiveStroke(any(), any(), any()) }
        verify(exactly = 0) { hwVm.cancelLiveStroke() }

        assertThat(continuedPoints).hasSize(1)
        assertThat(continuedPoints.first().x).isEqualTo(Emu(downEmu))
        assertThat(continuedPoints.first().y.value).isLessThan(0L)
    }

    // ============================================================
    // G16-6 · 7 · 8 — 문서 세로 범위 밖(마지막 페이지 아래) 프레임.
    //   A5 두 장 + 간격 = 15,174,000 EMU ≈ 1,194.80 px < 노드 1,200 px — 노드 안의 문서 아래 띠(입력 y 1,195 는 문서
    //   끝보다 0.2 px 아래다).
    // ============================================================

    /**
     * G16-6 도형 그리기 — 마지막 페이지에서 시작해 끝점을 문서 아래 띠 (400, 1195) 로 끈다. 그 프레임도
     * 끝점으로 넘어온다 — x 는 포인터(400 px = 5,080,000), y 는 owner 기준 1,195 × 12,700 − 7,614,000 = 7,562,500
     * (원점 절삭 순서차 ±1)로 아래변 H_A5 밖 무clamp 점 그대로다(clamp 는 updateDrawing 몫).
     */
    @Test
    fun `G16-6 shape drag below the last page still follows horizontally`() {
        val document = twoA5PageDoc()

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
        ) {
            down(Offset(downX, exitY))
            moveTo(Offset(400f, 1195f))
            up()
        }

        verify(exactly = 1) { shapeVm.startDrawing(document.pages[1].id, any()) }
        assertThat(updatePoints).hasSize(1)
        assertThat(updatePoints.first().x).isEqualTo(Emu(5_080_000L))
        assertThat(updatePoints.first().y.value).isIn(com.google.common.collect.Range.closed(7_562_499L, 7_562_501L))
    }

    /**
     * G16-7 손글씨 — 마지막 페이지에서 시작해 문서 아래 띠 (300, 1195) 로 나갔다가 (300, 1000) 으로 돌아온다.
     * 문서 밖 점(owner-local y = 1,195 × 12,700 − 7,614,000 = 7,562,500, 원점 절삭 순서차 ±1)이 누적되고
     * 재진입 점(1,000 × 12,700 − 7,614,000 = 5,086,000)이 그 뒤에 온다.
     */
    @Test
    fun `G16-7 stroke drag below the last page keeps the out-of-document point`() {
        val document = twoA5PageDoc()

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
        ) {
            down(Offset(downX, exitY))
            moveTo(Offset(downX, 1195f))
            moveTo(Offset(downX, 1000f))
            up()
        }

        verify(exactly = 1) { hwVm.startLiveStroke(document.pages[1].id, any()) }
        assertThat(continuedPoints).hasSize(2)
        continuedPoints.forEach { assertThat(it.x).isEqualTo(Emu(downEmu)) }
        assertThat(continuedPoints[0].y.value).isIn(com.google.common.collect.Range.closed(7_562_499L, 7_562_501L))
        assertThat(continuedPoints[1].y.value).isIn(com.google.common.collect.Range.closed(5_085_999L, 5_086_001L))
    }

    /**
     * G16-8 지우개(봉인) — 마지막 페이지에서 시작한 지우개가 문서 아래 띠로 나간 프레임에서는 그 점을 지우지 않고 커서
     * 갱신도 숨김도 하지 않는다(band 판정 무변경). 지우기는 시작 점 · 재진입 점 두 번뿐이다 — 손가락 지우개는 시작 점을
     * 판정 전까지 미뤘다가 slop 을 넘어 판정이 잉크로 나는 문서 밖 프레임에서 재생한다.
     */
    @Test
    fun `G16-8 eraser drag below the last page skips erasing and keeps the cursor`() {
        val document = twoA5PageDoc()
        val ownerPage = document.pages[1].id

        val hwVm = mockk<HandwritingViewModel>(relaxed = true)
        val editorVm = mockk<EditorViewModel>(relaxed = true)

        // 호출 순서 기록 — 문서 밖 프레임에서 지우기 · 커서 갱신 · 커서 숨김이 모두 없어야 한다.
        val events = mutableListOf<String>()
        // 지운 중심 y — 값 타입 인자는 answers 에 원시 값으로 온다(match 람다 · 목록 capture 는 ClassCastException).
        val erasedYs = mutableListOf<Emu>()
        every { hwVm.eraseStrokeElementsAt(any(), any(), any(), any()) } answers {
            events += "erase"
            erasedYs += Emu(it.invocation.args[2] as Long)
            Unit
        }
        every { hwVm.updateEraserCursor(any(), any(), any()) } answers { events += "cursor"; Unit }
        every { hwVm.clearEraserCursor() } answers { events += "clear"; Unit }

        hostAndDrag(
            document = document,
            inputMode = InputMode.ShapeDrawing,
            penConfig = PenConfig(penType = PenType.ERASER),
            shapeViewModel = null,
            handwritingViewModel = hwVm,
            editorViewModel = editorVm
        ) {
            down(Offset(downX, exitY))
            moveTo(Offset(downX, 1195f))
            moveTo(Offset(downX, 1000f))
            up()
        }

        verify(exactly = 2) { hwVm.eraseStrokeElementsAt(ownerPage, any(), any(), any()) }
        // 시작 점(800 px — page1 윗변 7,560,000 + 간격 54,000 = 7,614,000 EMU 기준 2,546,000) · 재진입 점(1000 px —
        //   5,086,000) 두 점만 지운다.
        assertThat(erasedYs).hasSize(2)
        assertThat(erasedYs.count { it.value in 2_545_999L..2_546_001L }).isEqualTo(1)
        assertThat(erasedYs.count { it.value in 5_085_999L..5_086_001L }).isEqualTo(1)
        // 첫 프레임은 커서만(판정 전 지우기 미룸) → 문서 밖 프레임에서 판정이 잉크로 나 시작 점 재생 → 재진입 지우기 · 커서.
        //   그 사이(문서 밖 프레임)에 커서를 숨기지 않는다 — 숨김은 up 뒤에만 온다.
        assertThat(events.takeWhile { it != "clear" })
            .containsExactly("cursor", "erase", "erase", "cursor").inOrder()
    }

    /**
     * 지우개 — 손가락 지우개의 판정이 owner band 밖 프레임에서 잉크로 나도 그 프레임에 미룬 지우기를 재생한다(다음
     * band 안 프레임 · 손 뗌까지 미루지 않는다).
     */
    @Test
    fun `finger eraser replays deferred erasing on the band-exit frame that settles the verdict as ink`() {
        val document = twoA5PageDoc()
        val ownerPage = document.pages[0].id

        val hwVm = mockk<HandwritingViewModel>(relaxed = true)
        val editorVm = mockk<EditorViewModel>(relaxed = true)

        val events = mutableListOf<String>()
        every { hwVm.eraseStrokeElementsAt(any(), any(), any(), any()) } answers { events += "erase"; Unit }
        every { hwVm.updateEraserCursor(any(), any(), any()) } answers { events += "cursor"; Unit }
        every { hwVm.clearEraserCursor() } answers { events += "clear"; Unit }

        hostAndDrag(
            document = document,
            inputMode = InputMode.ShapeDrawing,
            penConfig = PenConfig(penType = PenType.ERASER),
            shapeViewModel = null,
            handwritingViewModel = hwVm,
            editorViewModel = editorVm
        ) {
            down(Offset(downX, downY))
            moveTo(Offset(downX, exitY))
            up()
        }

        // 시작 점(300 px — page0 3,810,000 EMU) 하나만 지운다. page1 band 의 점은 지우지 않는다.
        verify(exactly = 1) { hwVm.eraseStrokeElementsAt(any(), any(), any(), any()) }
        verify(exactly = 1) { hwVm.eraseStrokeElementsAt(ownerPage, any(), Emu(3_810_000L), any()) }
        // 첫 프레임 커서 → band 밖 프레임에서 판정이 잉크로 나 재생 → 같은 프레임의 band 이탈 숨김.
        assertThat(events.takeWhile { it != "clear" }).containsExactly("cursor", "erase").inOrder()
    }

    // ============================================================
    // G16-6 · 7 위쪽 — 첫 페이지 위(content Y < 0) 프레임.
    //   표시를 200 px 내린 transform(배율 1 · offsetY −200 → content y = 화면 y − 200)으로 첫 페이지
    //   윗변을 노드 y 200 에 두어, 노드 안 화면 y 100 이 문서 위 띠(content y −100)가 된다.
    // ============================================================

    /**
     * G16-6 도형 그리기(위) — 첫 페이지 안 화면 (300, 300) = content (300, 100) 에서 시작해 끝점을 문서 위 띠
     * 화면 (400, 100) = content (400, −100) 으로 끈다. 그 프레임의 끝점은 x 가 포인터(400 px = 5,080,000),
     * y 가 owner 기준 −100 × 12,700 = −1,270,000(px→EMU 절삭 ±1)으로 윗변 밖 무clamp 점 그대로다.
     */
    @Test
    fun `G16-6 shape drag above the first page still follows horizontally`() {
        val document = twoA5PageDoc()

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
            editorViewModel = editorVm,
            transformState = documentShiftedDown
        ) {
            down(Offset(downX, 300f))
            moveTo(Offset(400f, 100f))
            up()
        }

        verify(exactly = 1) { shapeVm.startDrawing(document.pages[0].id, any()) }
        assertThat(updatePoints).hasSize(1)
        assertThat(updatePoints.first().x).isEqualTo(Emu(5_080_000L))
        assertThat(updatePoints.first().y.value).isIn(com.google.common.collect.Range.closed(-1_270_001L, -1_269_999L))
    }

    /**
     * G16-7 손글씨(위) — 첫 페이지 안 content (300, 100) 에서 시작해 문서 위 띠 content (300, −100) 으로
     * 나갔다가 content (300, 200) 으로 돌아온다. 문서 밖 점(owner-local y = −100 × 12,700 = −1,270,000)이
     * 누적되고 재진입 점(200 × 12,700 = 2,540,000)이 그 뒤에 온다(px→EMU 절삭 ±1).
     */
    @Test
    fun `G16-7 stroke drag above the first page keeps the out-of-document point`() {
        val document = twoA5PageDoc()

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
            editorViewModel = editorVm,
            transformState = documentShiftedDown
        ) {
            down(Offset(downX, 300f))
            moveTo(Offset(downX, 100f))
            moveTo(Offset(downX, 400f))
            up()
        }

        verify(exactly = 1) { hwVm.startLiveStroke(document.pages[0].id, any()) }
        assertThat(continuedPoints).hasSize(2)
        continuedPoints.forEach { assertThat(it.x).isEqualTo(Emu(downEmu)) }
        assertThat(continuedPoints[0].y.value).isIn(com.google.common.collect.Range.closed(-1_270_001L, -1_269_999L))
        assertThat(continuedPoints[1].y.value).isIn(com.google.common.collect.Range.closed(2_539_999L, 2_540_001L))
    }

    /** 배율 1 · offsetY −200 — content y = 화면 y − 200 (첫 페이지 윗변이 노드 y 200). */
    private val documentShiftedDown = TransformState(offsetY = Px(-200f))

    /**
     * 실 [EditorInputLayer] 를 px 고정 노드에 호스팅하고 [touch] 를 주입해 그리기/지우기 helper
     * 를 구동한다. [ViewportManagerImpl] 을 실 resolver 로 결합(band-resolution 실 구동) —
     * [ElementCreationAttributionTest.hostAndDrag] 원형. [transformState] 는 표시 변환(기본 IDENTITY —
     * content pixel == 노드 pixel).
     */
    private fun hostAndDrag(
        document: Document,
        inputMode: InputMode,
        penConfig: PenConfig,
        shapeViewModel: ShapeViewModel?,
        handwritingViewModel: HandwritingViewModel,
        editorViewModel: EditorViewModel,
        onTapOutsidePage: () -> Unit = {},
        transformState: TransformState = TransformState.IDENTITY,
        touch: TouchInjectionScope.() -> Unit
    ) {
        // EditorInputLayer 잉크 경로가 이 레이어에 첫 VM selection read 를
        //   만든다. relaxed mock 은 StateFlow<Selection> 반환을 스스로 유도하지 못하므로 여기서
        //   명시 스텁한다.
        val firstParagraphId = (document.pages[0] as PermanentPage).flow.paragraphs.first().id
        every { editorViewModel.selection } returns
            MutableStateFlow(Selection.collapsed(Cursor(firstParagraphId, 0)))

        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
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
                    eraserTipConfig = PenConfig(penType = PenType.ERASER),
                    rotationSnapEnabled = true,
                    handwritingViewModel = handwritingViewModel,
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { transformState },
                    dpi = dpi,
                    tickClock = { composeTestRule.mainClock.currentTime },
                    onTapOutsidePage = onTapOutsidePage,
                    shapeViewModel = shapeViewModel,
                    modifier = Modifier.testTag(tag)
                )
            }
        }

        composeTestRule.onNodeWithTag(tag).performTouchInput(touch)
        composeTestRule.waitForIdle()
    }
}
