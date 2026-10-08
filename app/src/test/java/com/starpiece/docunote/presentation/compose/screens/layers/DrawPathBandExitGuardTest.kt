package com.starpiece.docunote.presentation.compose.screens.layers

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
import com.starpiece.docunote.domain.layout.PageFlowAxis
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
 * `runStrokePath` / `runShapePath` / `runEraserPath` 의 owner 기준 연속 사상과 페이지 사각형
 * 시작 게이트를 봉인한다(ADR-0127).
 *
 * # 규칙 요지
 *
 * - **손글씨**(D4=A) — drag 가 owner band(첫 hit page)를 벗어나도 매 프레임
 *   `contentPixelToOwnerPageLocalEMU(owner = firstHit.pageId)` 로 무clamp 연장한다. page 밖
 *   (음수 포함) 좌표가 그대로 누적되며, 표시(렌더 clip)만 owner page 사각형으로 잘린다 — 이 클래스는
 *   좌표 누적만 본다.
 * - **도형**(D5=A) — 같은 사상 뒤 owner page 사각형으로 축별 clamp 한다(이탈한 축만 경계에 고정,
 *   다른 축은 포인터를 그대로 따른다). in-band 프레임은 기존 band-local clamp 와 값 동치다.
 * - **지우개**(P8) — 앞선 결정(ADR-0121) 그대로다: owner band 이탈 프레임은 지우기·커서 갱신을
 *   건너뛰고 커서만 숨긴다. 대상 page 는 첫 hit band 로 고정. 이 leg(X3)는 값 오라클을 바꾸지 않는다.
 * - **시작 게이트**(D7=A) — 그리기·지우기의 시작은 페이지 사각형 안 down 에서만 일어난다. first hit
 *   직후 그 지점이 페이지 사각형 밖이면(`isTapOutsidePageRect`) 아무 것도 시작하지 않고
 *   [EditorInputLayer]의 `onTapOutsidePage` 를 호출한 뒤 종료한다(여백 tap ① 과 같은 처분).
 * - **문서 위 · 아래 밖**(G16-6 · 7 · 8) — owner 기준 사상은 첫 page 위 · 마지막 page 아래에서도 좌표를
 *   내므로 손글씨는 그 점을 누적하고 도형은 같은 축별 clamp 를 받는다(아래 → 아랫변, 위 → 윗변).
 *   지우개는 band 판정(page-local 역변환)을 쓰므로 문서 밖 프레임은 지우기 · 커서 갱신을 건너뛰고
 *   커서를 숨기지 않는다. 손가락 지우개는 시작 창 동안 지우기를 미뤘다가 창이 닫히는 첫 프레임(그 프레임이 문서 밖 ·
 *   band 밖이어도)에 재생한다. 아래 leg 는 노드 안의 문서 아래 띠를, 위 leg 는 표시를 200 px 내린 transform
 *   으로 만든 노드 안의 문서 위 띠를 쓴다.
 *
 * # 주입 경로
 *
 * 실 [EditorInputLayer] 를 600×1200 px 노드에 호스팅하고 실 [ViewportManagerImpl] 을 resolver 로
 * 결합한다. dpi=72 에서 1 px = 12,700 EMU 정확이므로 각 leg 의 기대 좌표는 전부 이 테스트가 배치한
 * 독립 리터럴이다(순변환 재유도 아님 — Planning §2.5 원장 리터럴을 그대로 쓴다). A5 page 는
 * `W_A5 = 5,328,000` · `H_A5 = 7,560,000` EMU.
 *
 * # oracle
 *
 * 캡처된 좌표 sequence 와 시작/종료/취소 호출 횟수로 판별한다. X1·X2·X5·X6a~c·X7·X8 은 수정 전
 * 코드 `5a1ab2b7`(band 이탈 skip + 시작 게이트 부재)에서 pre-fix RED 를 낸다 — 그 코드에 이 테스트를
 * 얹어 `--tests DrawPathBandExitGuardTest` 로 실행한 출력으로 확인한다. X3(지우개)·X4(도형 in-band 수평)는
 * pre-fix 에도 GREEN 인 비회귀 leg 다(오라클 자체를 바꾸지 않는다 — false RED 주장 금지).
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
                margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
            ),
            overlays = emptyList(),
            flow = base.flow,
            ephemeralPageIds = emptyList()
        )
    }

    // ============================================================
    // X1 — 도형 세로: owner 사각형 축별 clamp(하단 고정 + x 추종).
    // ============================================================

    @Test
    fun `X1 shape drag clamps to owner rect bottom on band exit and resumes tracking`() {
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

        verify(exactly = 1) { shapeVm.startDrawing(ownerPage, PointEMU(downEmu, downEmu)) }
        verify(exactly = 1) { shapeVm.commitShape() }
        verify(exactly = 0) { shapeVm.cancelDrawing() }

        // 이탈 프레임은 사라지지 않는다 — owner 사각형 하단(H_A5)으로 clamp 되어 캡처에 남는다.
        assertThat(updatePoints).containsExactly(
            PointEMU(downEmu, inBandEmu),
            PointEMU(downEmu, heightA5Emu),
            PointEMU(downEmu, reentryEmu)
        ).inOrder()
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
        assertThat(continuedPoints.map { it.y }).containsExactly(
            inBandEmu,
            exitOwnerUnclampedEmu,
            reentryEmu
        ).inOrder()
        continuedPoints.forEach { assertThat(it.x).isEqualTo(downEmu) }
        assertThat(exitOwnerUnclampedEmu).isGreaterThan(heightA5Emu)
    }

    // ============================================================
    // X3 — 지우개: 이탈 프레임 skip 비회귀(ADR-0121 3항 유지, P8).
    // ============================================================

    @Test
    fun `X3 eraser drag skips erase and cursor update on band-exit frame but keeps cursor hidden`() {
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
            hwVm.eraseStrokeElementsAt(ownerPage, any(), inBandEmu, any())
            hwVm.clearEraserCursor()
            hwVm.eraseStrokeElementsAt(ownerPage, any(), reentryEmu, any())
        }
    }

    // ============================================================
    // X4 — 도형 수평: in-band X clamp 동치(비회귀 대조 leg).
    // ============================================================

    @Test
    fun `X4 shape drag in-band horizontal clamp is unchanged`() {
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

        assertThat(updatePoints).containsExactly(PointEMU(widthA5Emu, inBandEmu))
    }

    // ============================================================
    // X5 — 손글씨 수평: page-out 무clamp 연장(C5).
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
        assertThat(continuedPoints.first().x).isEqualTo(outsideXEmu)
        assertThat(continuedPoints.first().y).isEqualTo(inBandEmu)
        assertThat(outsideXEmu).isGreaterThan(widthA5Emu)
    }

    // ============================================================
    // X6a/b/c — 시작 게이트: 페이지 사각형 밖 down 은 아무 것도 시작하지 않는다(D7=A·P14).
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
        // 손글씨 pre-gate 의 collapseSelectionIfActive(:345) 는 게이트와 무관하게 먼저 발화한다.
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
        // ShapeDrawing pre-gate(:317)는 손글씨 pre-gate 앞이라 collapseSelectionIfActive 를 부르지 않는다.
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
        // 지우개도 handwriting pre-gate(:345) 를 거치므로 collapseSelectionIfActive 는 1회 발화한다.
        verify(exactly = 1) { editorVm.collapseSelectionIfActive() }
    }

    // ============================================================
    // X7/X8 — page1 에서 시작해 page0 쪽으로 넘어가는 상단 clamp/연장.
    // ============================================================

    @Test
    fun `X7 shape drag started on page1 clamps to owner top when crossing into page0 band`() {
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
        assertThat(updatePoints).containsExactly(PointEMU(downEmu, 0L))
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
        assertThat(continuedPoints.first().x).isEqualTo(downEmu)
        assertThat(continuedPoints.first().y).isLessThan(0L)
    }

    // ============================================================
    // G16-6 · 7 · 8 — 문서 세로 범위 밖(마지막 페이지 아래) 프레임.
    //   A5 두 장 = 15,120,000 EMU ≈ 1,190.55 px < 노드 1,200 px — 노드 안의 문서 아래 띠.
    // ============================================================

    /**
     * G16-6 도형 그리기 — 마지막 페이지에서 시작해 끝점을 문서 아래 띠 (400, 1195) 로 끈다. 그 프레임도
     * 끝점으로 넘어와 x 는 포인터(400 px = 5,080,000)를 따르고 y 는 owner 사각형 아래변 H_A5 로 clamp 된다.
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
        assertThat(updatePoints).containsExactly(PointEMU(5_080_000L, heightA5Emu))
    }

    /**
     * G16-7 손글씨 — 마지막 페이지에서 시작해 문서 아래 띠 (300, 1195) 로 나갔다가 (300, 1000) 으로 돌아온다.
     * 문서 밖 점(owner-local y = 1,195 × 12,700 − 7,560,000 = 7,616,500, 원점 절삭 순서차 ±1)이 누적되고
     * 재진입 점(1,000 × 12,700 − 7,560,000 = 5,140,000)이 그 뒤에 온다.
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
        continuedPoints.forEach { assertThat(it.x).isEqualTo(downEmu) }
        assertThat(continuedPoints[0].y).isIn(com.google.common.collect.Range.closed(7_616_499L, 7_616_501L))
        assertThat(continuedPoints[1].y).isIn(com.google.common.collect.Range.closed(5_139_999L, 5_140_001L))
    }

    /**
     * G16-8 지우개(봉인) — 마지막 페이지에서 시작한 지우개가 문서 아래 띠로 나간 프레임에서는 그 점을 지우지 않고 커서
     * 갱신도 숨김도 하지 않는다(band 판정 무변경). 지우기는 시작 점 · 재진입 점 두 번뿐이다 — 손가락 지우개는 시작 점을
     * 시작 창 동안 미뤘다가 창이 닫히는 문서 밖 프레임에서 재생한다.
     */
    @Test
    fun `G16-8 eraser drag below the last page skips erasing and keeps the cursor`() {
        val document = twoA5PageDoc()
        val ownerPage = document.pages[1].id

        val hwVm = mockk<HandwritingViewModel>(relaxed = true)
        val editorVm = mockk<EditorViewModel>(relaxed = true)

        // 호출 순서 기록 — 문서 밖 프레임에서 지우기 · 커서 갱신 · 커서 숨김이 모두 없어야 한다.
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
            down(Offset(downX, exitY))
            moveTo(Offset(downX, 1195f))
            moveTo(Offset(downX, 1000f))
            up()
        }

        verify(exactly = 2) { hwVm.eraseStrokeElementsAt(ownerPage, any(), any(), any()) }
        // 시작 점(800 px — page1 윗변 7,560,000 EMU 기준 2,600,000) · 재진입 점(1000 px — 5,140,000) 두 점만 지운다.
        verify(exactly = 1) { hwVm.eraseStrokeElementsAt(ownerPage, any(), match { it in 2_599_999L..2_600_001L }, any()) }
        verify(exactly = 1) { hwVm.eraseStrokeElementsAt(ownerPage, any(), match { it in 5_139_999L..5_140_001L }, any()) }
        // 첫 프레임은 커서만(시작 창 동안 지우기 미룸) → 문서 밖 프레임에서 창이 닫혀 시작 점 재생 → 재진입 지우기 · 커서.
        //   그 사이(문서 밖 프레임)에 커서를 숨기지 않는다 — 숨김은 up 뒤에만 온다.
        assertThat(events.takeWhile { it != "clear" })
            .containsExactly("cursor", "erase", "erase", "cursor").inOrder()
    }

    /**
     * G16-9 지우개 — 손가락 지우개의 시작 창이 owner band 밖 프레임에서 닫혀도 그 프레임에 미룬 지우기를 재생한다(다음
     * band 안 프레임 · 손 뗌까지 미루지 않는다).
     */
    @Test
    fun `G16-9 finger eraser replays deferred erasing on the band-exit frame that closes the start window`() {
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
        verify(exactly = 1) { hwVm.eraseStrokeElementsAt(ownerPage, any(), 3_810_000L, any()) }
        // 첫 프레임 커서 → band 밖 프레임에서 창이 닫혀 재생 → 같은 프레임의 band 이탈 숨김.
        assertThat(events.takeWhile { it != "clear" }).containsExactly("cursor", "erase").inOrder()
    }

    // ============================================================
    // G16-6 · 7 위쪽 — 첫 페이지 위(content Y < 0) 프레임.
    //   표시를 200 px 내린 transform(배율 1 · offsetY −200 → content y = 화면 y − 200)으로 첫 페이지
    //   윗변을 노드 y 200 에 두어, 노드 안 화면 y 100 이 문서 위 띠(content y −100)가 된다.
    // ============================================================

    /**
     * G16-6 도형 그리기(위) — 첫 페이지 안 화면 (300, 300) = content (300, 100) 에서 시작해 끝점을 문서 위 띠
     * 화면 (400, 100) = content (400, −100) 으로 끈다. 그 프레임의 끝점은 x 가 포인터(400 px = 5,080,000)를
     * 따르고 y 는 owner 사각형 윗변 0 으로 clamp 된다.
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
        assertThat(updatePoints).containsExactly(PointEMU(5_080_000L, 0L))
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
        continuedPoints.forEach { assertThat(it.x).isEqualTo(downEmu) }
        assertThat(continuedPoints[0].y).isIn(com.google.common.collect.Range.closed(-1_270_001L, -1_269_999L))
        assertThat(continuedPoints[1].y).isIn(com.google.common.collect.Range.closed(2_539_999L, 2_540_001L))
    }

    /** 배율 1 · offsetY −200 — content y = 화면 y − 200 (첫 페이지 윗변이 노드 y 200). */
    private val documentShiftedDown = TransformState(offsetY = -200f)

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
        // P111 — EditorInputLayer 손글씨 pre-gate 가 이 레이어에 첫 VM selection read 를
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
