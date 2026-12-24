package com.starpiece.typen.presentation.compose.screens.layers

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.BaseTest
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.element.ElementControllerSet
import com.starpiece.typen.application.viewmodel.element.ElementTransformController
import com.starpiece.typen.application.viewmodel.element.ImageCropGeometry
import com.starpiece.typen.application.viewmodel.element.ImageElementRebuilder
import com.starpiece.typen.application.viewmodel.element.ShapeElementRebuilder
import com.starpiece.typen.domain.document.findOwnerPageId
import com.starpiece.typen.domain.document.findPage
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.typen.domain.document.model.Document
import com.starpiece.typen.domain.document.model.DocumentId
import com.starpiece.typen.domain.document.model.ElementId
import com.starpiece.typen.domain.document.model.ImageElement
import com.starpiece.typen.domain.document.model.PageId
import com.starpiece.typen.domain.image.model.ImageCrop
import com.starpiece.typen.domain.image.model.ImageStyle
import com.starpiece.typen.domain.document.model.PageMargins
import com.starpiece.typen.domain.document.model.PageSettings
import com.starpiece.typen.domain.document.model.PageSize
import com.starpiece.typen.domain.document.model.PermanentPage
import com.starpiece.typen.domain.document.model.ShapeElement
import com.starpiece.typen.domain.document.model.displayBoundsEmu
import com.starpiece.typen.domain.layout.CoordinateSystem
import com.starpiece.typen.domain.layout.PageFlowAxis
import com.starpiece.typen.domain.layout.TransformState
import com.starpiece.typen.domain.layout.model.ElementTransform
import com.starpiece.typen.domain.layout.model.PointEMU
import com.starpiece.typen.domain.layout.model.PointPx
import com.starpiece.typen.domain.layout.model.RectEMU
import com.starpiece.typen.domain.shape.model.ShapeGeometry
import com.starpiece.typen.domain.shape.model.ShapeStyle
import com.starpiece.typen.domain.shape.model.ShapeType
import com.starpiece.typen.presentation.compose.screens.input.ElementManipulationSession
import com.starpiece.typen.presentation.compose.screens.input.executeElementDrag
import com.starpiece.typen.presentation.compose.screens.input.executeElementGrab
import com.starpiece.typen.presentation.compose.screens.input.resolveHit
import com.starpiece.typen.presentation.gesture.HitTarget
import com.starpiece.typen.presentation.rendering.ViewportManagerImpl
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.math.abs
import com.starpiece.typen.testMedia
import com.starpiece.typen.testImage

/**
 * cross-page element 이동 통합 정합 가드 (relocate commit · 포인터 기준 페이지 전환).
 *
 * # 겨냥 결함
 *
 * owner page(P1) 위 element 를 다른 band(P2) 로 mid-drag 하면 [reattributeOwnerToPointerBand] 가
 * **포인터**가 넘어간 프레임에서 [ElementTransformController.rebaseOwner] 로 owner 를 P2 로 재귀속하고
 * geometry 를 P2 page-local 로 rebase 한 뒤 P2 페이지 사각형 안으로 들인다(조작 중 dispatch 0). 그러나 release 시
 * [ElementTransformController.finishTransform] 가 same-page 전용 [EditorCommand.ReplaceOverlay] 로만
 * commit 하면, 대상 page(P2)에 element id 가 부재하여 engine 이 NoOp 이 되거나(cross-page relocate
 * 불가) committed owner(P1)에 P2-local geometry 를 박제하여 element 가 owner page 를 가로지르지 못한다.
 *
 * # 관측 (독립 리터럴 + guard-first pre-fix RED)
 *
 * 실 [ViewportManagerImpl] resolver 를 [resolveHit] → [executeElementGrab] → [executeElementDrag]
 * seam 에 결합해 owner=P1 element 를 P2 로 넘기는 mid-drag 를 실제로 구동한다([ElementSelfHitGrabSeedTest]
 * 선례 하네스). 세 관측을 독립 리터럴로 봉인한다:
 *
 * - **① 전환 프레임에서 새 page 안**: 재귀속 직후 ephemeral 의 가시 top 이 P2-local 0 이다 — 전환은
 *   포인터 기준이고 element 는 새 page 사각형 안으로 들어온다(도형·이미지 배치 경계 — owner 페이지
 *   사각형 안). 가로는 P1·P2 폭이 같아 이동이 없다(X 연속).
 * - **②a owner==band**: release 시 [finishTransform] 가 dispatch 한 command 를 실 [EditorEngineImpl]
 *   에 적용한 결과 document 에서 element 의 owner 가 P2(band)임을 봉인한다(owner 귀속 assert).
 * - **②b geometry=owner page-local**: 종착 geometry 의 중심 Y 를 fixture + 직접 변환 + 리터럴 page
 *   높이로 산출한 **독립 concrete 리터럴**과 대조하고, geometry 가 P2 page 경계 안(clip 미절단)임을
 *   별도 assert 한다(②a 와 분리).
 *
 * pre-fix([finishTransform] 의 same-page [ReplaceOverlay] 단독 경로)에서는 dispatch 가
 * [EditorCommand.ReplaceOverlay] 이고 engine 적용 후 owner=P1 로 남아 ②a RED, D5-B relocate 분기
 * ([EditorCommand.RelocateOverlay]) 후 owner=P2 로 GREEN.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ElementCrossPageRelocateTest : BaseTest() {

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var documentFlow: MutableStateFlow<Document>
    private lateinit var viewportManager: ViewportManagerImpl

    private val dpi = CoordinateSystem.DEFAULT_DPI

    /** A4 세로 높이(EMU) — P1 아래 변 · page-local 높이. fixture 리터럴(누적 산출점 미유도). */
    private val a4HeightEmu = PageSize.A4.heightEmu

    /**
     * P2 원점 Y(content-global EMU) — A4 높이 + 이웃한 page 사이 간격 1.5mm(54,000 EMU). P1/P2 band 경계는 간격
     * 중간점(A4 높이 + 27,000)이다. fixture 리터럴(누적 산출점 미유도).
     */
    private val p2OriginYEmu = a4HeightEmu + 54_000L

    /** 종착 geometry page-local 리터럴 tolerance(EMU) — 프레임별 [CoordinateSystem.pixelToEMU] 버림 상당. */
    private val geomTolEmu = 24_000L

    /** 크로싱 연속 tolerance(px) — pixelToEMU→emuToPixel 왕복 버림 상당(sub-px). */
    private val continuityTolPx = 4f

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        editorViewModel = mockk(relaxed = true)
        documentFlow = MutableStateFlow(Document(id = DocumentId.generate(), pages = emptyList(), metadata = null))
        every { editorViewModel.document } returns documentFlow.asStateFlow()
        viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /**
     * owner=P1 shape 를 P2 로 mid-drag → 크로싱 연속 + release relocate owner==P2 + 종착 geometry
     * P2-local 리터럴. pre-fix RED(dispatch=ReplaceOverlay, engine 적용 후 owner=P1).
     */
    @Test
    fun `shape dragged across band relocates owner to crossed band on release`() = runTest {
        // P1(A4) owner 하단 근처의 shape — center content-global Y = 10,200,000 (< A4 높이 10,692,000).
        val shape = shapeAt(1_000_000, 10_000_000, 1_400_000, 10_400_000)
        val (document, page1, page2) = docWith(shape)
        documentFlow.value = document

        val ctx = context(backgroundScope, document, useImage = false)
        ctx.controller.select(shape.id)

        // down = shape 중심(owner=band=P1, 일관 seed) → 아래로 +200px drag(P2 로 크로싱).
        val downX = CoordinateSystem.emuToPixel(1_200_000, dpi)
        val downY = CoordinateSystem.emuToPixel(10_200_000, dpi)
        val down = PointPx(downX, downY)
        val frames = listOf(
            down,
            PointPx(downX, downY + 100f),
            PointPx(downX, downY + 200f)
        )

        val hit = ctx.resolveDown(document, down)
        assertThat(hit).isInstanceOf(HitTarget.Element::class.java)
        val element = hit as HitTarget.Element
        assertThat(element.grabbedHandle).isNull()
        assertThat(element.elementId).isEqualTo(shape.id)

        ctx.grab(element, document)
        frames.forEach { ctx.drag(document, it) }

        // 재귀속이 1회(크로싱 프레임) 발생하고 owner 가 P2 로 넘어갔다.
        assertThat(ctx.rebaseCount).isEqualTo(1)
        assertThat(ctx.controller.ephemeralOwnerPageId.value).isEqualTo(page2.id)

        // ① 전환 프레임에서 새 page 안 — 전환 직후 잉크(기본 2pt 돌출 12,700) top 이 P2-local 0, 가시 top
        //   12,700 (전환 전 위치 그대로면 P2-local top = 10,200,000 + pixelToEMU(100px) − 400,000/2 − P2 원점
        //   (A4 높이 + 간격 54,000) = −174,500 으로 P2 위쪽 밖). 가로는 P1·P2 폭이 같아 이동 없음(X 연속).
        assertThat(ctx.postRebaseVisibleTopEmu).isEqualTo(12_700L)
        assertThat(abs(ctx.preRebaseCenterGlobalPxX - ctx.postRebaseCenterGlobalPxX))
            .isLessThan(continuityTolPx)

        // release — finishTransform 가 relocate command 를 dispatch 한다.
        ctx.controller.finishTransform()
        assertThat(ctx.dispatched).hasSize(1)
        val command = ctx.dispatched.single()

        // dispatch 를 실 engine 에 적용해 relocate 결과를 봉인한다.
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine())
        val cursor = Cursor(page1.flow.paragraphs.first().id, 0)
        val result = engine.execute(document, cursor, Selection.collapsed(cursor), command)

        // ②a owner==band — element 가 P2 로 재귀속되었다(pre-fix 는 P1 로 남아 RED).
        assertThat(result.document.findOwnerPageId(shape.id)).isEqualTo(page2.id)

        // ②b geometry=owner page-local 독립 리터럴 + clip 미절단. element 의 실제 위치는 base
        // geometry(bounds) + transform offset 이므로 effective 값으로 판정한다(move 는 offset 누적).
        val relocated = result.document.findPage(page2.id)!!.let { page ->
            (page as PermanentPage).overlays.first { it.id == shape.id } as ShapeElement
        }
        val effectiveCenterY = relocated.bounds.centerY + relocated.transform.offsetY
        val effectiveTop = relocated.bounds.top + relocated.transform.offsetY
        val effectiveBottom = relocated.bounds.bottom + relocated.transform.offsetY
        // 종착 center content-global Y = 10,200,000 + pixelToEMU(200px); P2-local = 그 값 - P2 원점(A4 높이 + 간격).
        val expectedGlobalCenterY = 10_200_000L + CoordinateSystem.pixelToEMU(200f, dpi)
        val expectedP2LocalCenterY = expectedGlobalCenterY - p2OriginYEmu
        assertThat(abs(effectiveCenterY - expectedP2LocalCenterY)).isAtMost(geomTolEmu)
        // clip 미절단 — 실제 geometry 가 P2 page 경계 안(owner 귀속과 별도 assert).
        assertThat(effectiveTop).isAtLeast(0L)
        assertThat(effectiveBottom).isAtMost(a4HeightEmu)
    }

    /**
     * 포인터 기준 페이지 전환 — element 의 **아래쪽**을 잡아 포인터만 P2 로 넘기면, element 중심이
     * 아직 P1 이어도 그 프레임에 P2 로 옮겨 가 P2 위쪽 변에 붙는다. 중심 기준 판정(pre-fix)에서는 중심이
     * 경계를 넘지 않아 owner 가 P1 에 남는다(RED).
     *
     * fixture: P1 도형 (1,000,000, 9,600,000)-(1,400,000, 10,400,000), 중심 아래 grab (1,200,000,
     * 10,200,000) — 가장 가까운 핸들(아래 변 중점 (1,200,000, 10,400,000))까지 200,000 EMU 로 핸들 hit
     * 반경 24px(= 137,160 EMU)보다 멀어 본체 grab 이다. 아래로 +100px(= 571,500 EMU) → 포인터 content
     * Y 10,771,500 > P2 원점(A4 높이 10,692,000 + 간격 54,000 = 10,746,000) (P2), 도형 중심 10,000,000 + 571,500 =
     * 10,571,500 < 10,692,000 (아직 P1).
     */
    @Test
    fun `pointer crossing into next page moves element into that page even while its center is still on previous page`() = runTest {
        val shape = shapeAt(1_000_000, 9_600_000, 1_400_000, 10_400_000)
        val (document, page1, page2) = docWith(shape)
        documentFlow.value = document

        val ctx = context(backgroundScope, document, useImage = false)
        ctx.controller.select(shape.id)

        val downX = CoordinateSystem.emuToPixel(1_200_000, dpi)
        val downY = CoordinateSystem.emuToPixel(10_200_000, dpi)
        val down = PointPx(downX, downY)

        val hit = ctx.resolveDown(document, down) as HitTarget.Element
        assertThat(hit.elementId).isEqualTo(shape.id)
        assertThat(hit.grabbedHandle).isNull()   // 본체 grab (핸들 아님 — 이동 경로).
        ctx.grab(hit, document)
        listOf(down, PointPx(downX, downY + 100f)).forEach { ctx.drag(document, it) }

        // 포인터가 P2 로 넘어간 프레임 — owner P2, 잉크(기본 2pt 돌출 12,700)가 P2 위쪽 변에 붙음 (P2-local).
        assertThat(ctx.controller.ephemeralOwnerPageId.value).isEqualTo(page2.id)
        val visible = ctx.controller.selectedElement.value!!.displayBoundsEmu()
        assertThat(visible.top).isEqualTo(12_700L)
        assertThat(visible.bottom).isEqualTo(812_700L)

        // release — P2 로 relocate.
        ctx.controller.finishTransform()
        val command = ctx.dispatched.single()
        assertThat(command).isInstanceOf(EditorCommand.RelocateOverlay::class.java)
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine())
        val cursor = Cursor(page1.flow.paragraphs.first().id, 0)
        val result = engine.execute(document, cursor, Selection.collapsed(cursor), command)
        assertThat(result.document.findOwnerPageId(shape.id)).isEqualTo(page2.id)
    }

    /**
     * 대조 — 포인터가 같은 page 안에서만 움직이면 owner 는 바뀌지 않는다.
     */
    @Test
    fun `pointer staying on the same page keeps owner`() = runTest {
        val shape = shapeAt(1_000_000, 10_000_000, 1_400_000, 10_400_000)
        val (document, page1, _) = docWith(shape)
        documentFlow.value = document

        val ctx = context(backgroundScope, document, useImage = false)
        ctx.controller.select(shape.id)

        val downX = CoordinateSystem.emuToPixel(1_200_000, dpi)
        val downY = CoordinateSystem.emuToPixel(10_200_000, dpi)
        val down = PointPx(downX, downY)
        val hit = ctx.resolveDown(document, down) as HitTarget.Element
        ctx.grab(hit, document)
        listOf(down, PointPx(downX + 30f, downY + 10f)).forEach { ctx.drag(document, it) }

        assertThat(ctx.rebaseCount).isEqualTo(0)
        assertThat(ctx.controller.ephemeralOwnerPageId.value).isEqualTo(page1.id)
    }

    /**
     * G16-5 빠른 flick — 둘째 페이지(P2) 소유 도형을 한 프레임에 첫 페이지 위 문서 밖(content Y < 0)으로 끌면,
     * 문서 밖 포인터의 band 를 가까운 끝 페이지(첫 페이지)로 보아 owner 가 P1 으로 옮겨 간다. 이어서 더 위로
     * 끌면 P1 윗벽에 붙는다(잉크 top 0 — 표시 top 12,700).
     *
     * fixture: P2-local (1,000,000, 1,000,000)-(1,400,000, 1,400,000), 중심 (1,200,000, 1,200,000) 본체 grab
     * (가장 가까운 핸들 200,000 EMU > 반경 137,160). 누르는 화면 Y 는 P2 원점(A4 높이 + 간격 54,000)에 중심 Y 를 더한
     * 값이다 — A4 높이만 더하면 P2-local 1,146,000 이라 중심에서 간격만큼 윗변 핸들 쪽으로 어긋난다.
     */
    @Test
    fun `fast flick from the second page to above the document moves the element to the first page`() = runTest {
        val shape = shapeAt(1_000_000, 1_000_000, 1_400_000, 1_400_000)
        val (document, page1, page2) = docWithOnSecond(shape)
        documentFlow.value = document

        val ctx = context(backgroundScope, document, useImage = false)
        ctx.controller.select(shape.id)

        val downX = CoordinateSystem.emuToPixel(1_200_000, dpi)
        val downY = CoordinateSystem.emuToPixel(p2OriginYEmu + 1_200_000, dpi)
        val down = PointPx(downX, downY)
        val hit = ctx.resolveDown(document, down) as HitTarget.Element
        assertThat(hit.grabbedHandle).isNull()
        ctx.grab(hit, document)
        assertThat(ctx.controller.ephemeralOwnerPageId.value).isEqualTo(page2.id)

        listOf(down, PointPx(downX, -100f), PointPx(downX, -200f)).forEach { ctx.drag(document, it) }

        assertThat(ctx.controller.ephemeralOwnerPageId.value).isEqualTo(page1.id)
        assertThat(ctx.controller.selectedElement.value!!.displayBoundsEmu().top).isEqualTo(12_700L)
    }

    /**
     * G16-5 대조 — 마지막 페이지 소유 도형을 마지막 페이지 아래 문서 밖으로 끌면 끝 페이지가 곧 owner 라
     * 페이지 전환이 없다.
     */
    @Test
    fun `dragging below the last page keeps the last page owner`() = runTest {
        val shape = shapeAt(1_000_000, 1_000_000, 1_400_000, 1_400_000)
        val (document, _, page2) = docWithOnSecond(shape)
        documentFlow.value = document

        val ctx = context(backgroundScope, document, useImage = false)
        ctx.controller.select(shape.id)

        val downX = CoordinateSystem.emuToPixel(1_200_000, dpi)
        val downY = CoordinateSystem.emuToPixel(p2OriginYEmu + 1_200_000, dpi)
        val down = PointPx(downX, downY)
        val hit = ctx.resolveDown(document, down) as HitTarget.Element
        ctx.grab(hit, document)
        // 문서 끝 = A4 두 장 + 간격(54,000 EMU) — 그보다 100 px 아래.
        val belowDocument = CoordinateSystem.emuToPixel(a4HeightEmu * 2 + 54_000L, dpi) + 100f
        listOf(down, PointPx(downX, belowDocument)).forEach { ctx.drag(document, it) }

        assertThat(ctx.rebaseCount).isEqualTo(0)
        assertThat(ctx.controller.ephemeralOwnerPageId.value).isEqualTo(page2.id)
    }

    /**
     * shape 케이스와 대칭 — owner=P1 ImageElement 를 P2 로 mid-drag → release relocate owner==P2 +
     * 종착 geometry P2-local 리터럴. relocate/rebase/finishTransform 는 [ElementTransformController]<E>
     * generic 이므로 image 도 shape 와 동일 경로를 타야 함을 봉인한다.
     */
    @Test
    fun `image dragged across band relocates owner to crossed band on release`() = runTest {
        val image = imageAt(1_000_000, 10_000_000, 1_400_000, 10_400_000)
        val (document, page1, page2) = docWith(image)
        documentFlow.value = document

        val ctx = context(backgroundScope, document, useImage = true)
        ctx.controller.select(image.id)

        val downX = CoordinateSystem.emuToPixel(1_200_000, dpi)
        val downY = CoordinateSystem.emuToPixel(10_200_000, dpi)
        val down = PointPx(downX, downY)
        val frames = listOf(
            down,
            PointPx(downX, downY + 100f),
            PointPx(downX, downY + 200f)
        )

        val hit = ctx.resolveDown(document, down)
        assertThat(hit).isInstanceOf(HitTarget.Element::class.java)
        val element = hit as HitTarget.Element
        assertThat(element.grabbedHandle).isNull()
        assertThat(element.elementId).isEqualTo(image.id)

        ctx.grab(element, document)
        frames.forEach { ctx.drag(document, it) }

        assertThat(ctx.rebaseCount).isEqualTo(1)
        assertThat(ctx.controller.ephemeralOwnerPageId.value).isEqualTo(page2.id)

        // ① 전환 프레임에서 새 page 안 — 전환 직후 가시 top 이 P2-local 0 (전환 전 위치 그대로면
        //   P2-local top = 10,200,000 + pixelToEMU(100px) − 400,000/2 − P2 원점(A4 높이 + 간격 54,000) = −174,500 으로
        //   P2 위쪽 밖).
        //   가로는 P1·P2 폭이 같아 이동 없음(X 연속).
        assertThat(ctx.postRebaseVisibleTopEmu).isEqualTo(0L)
        assertThat(abs(ctx.preRebaseCenterGlobalPxX - ctx.postRebaseCenterGlobalPxX))
            .isLessThan(continuityTolPx)

        // release relocate.
        ctx.controller.finishTransform()
        assertThat(ctx.dispatched).hasSize(1)
        val command = ctx.dispatched.single()

        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine())
        val cursor = Cursor(page1.flow.paragraphs.first().id, 0)
        val result = engine.execute(document, cursor, Selection.collapsed(cursor), command)

        // ②a owner==band.
        assertThat(result.document.findOwnerPageId(image.id)).isEqualTo(page2.id)

        // ②b geometry=owner page-local 독립 리터럴 + clip 미절단.
        val relocated = result.document.findPage(page2.id)!!.let { page ->
            (page as PermanentPage).overlays.first { it.id == image.id } as ImageElement
        }
        val effectiveCenterY = relocated.bounds.centerY + relocated.transform.offsetY
        val effectiveTop = relocated.bounds.top + relocated.transform.offsetY
        val effectiveBottom = relocated.bounds.bottom + relocated.transform.offsetY
        val expectedGlobalCenterY = 10_200_000L + CoordinateSystem.pixelToEMU(200f, dpi)
        val expectedP2LocalCenterY = expectedGlobalCenterY - p2OriginYEmu
        assertThat(abs(effectiveCenterY - expectedP2LocalCenterY)).isAtMost(geomTolEmu)
        assertThat(effectiveTop).isAtLeast(0L)
        assertThat(effectiveBottom).isAtMost(a4HeightEmu)
    }

    /**
     * off-center crop ImageElement 의 cross-band 재귀속 — 새 page 로 들이는 기준이 crop rect
     * (`bounds` + offset)임을 봉인한다. off-center crop 은 원본 frame F 의 중심이 가시 중심과 다르므로,
     * 회귀로 기준이 F 로 되돌아가면 전환 직후 가시 top 이 0 에서 어긋난다 — 본 가드는 (i) 회전 pivot
     * SSoT([ElementTransformController.rotationCenter])가 가시 중심이고 F 중심과 상이함을 실측하고,
     * (ii) 포인터 기준으로 P2 로 전환된 뒤 crop rect 가 P2 위쪽 변(top = 0)에 들어와 relocate
     * 가 P2 로 귀속됨을 봉인한다.
     */
    @Test
    fun `off-center crop image dragged across band relocates into crossed page by visible crop rect`() = runTest {
        val image = imageAtCropped(
            left = 1_000_000, top = 10_000_000, right = 1_400_000, bottom = 10_400_000,
            crop = ImageCrop(left = 0.1f, top = 0.2f, right = 0.5f, bottom = 0.6f)
        )
        val (document, page1, page2) = docWith(image)
        documentFlow.value = document

        val ctx = context(backgroundScope, document, useImage = true)
        ctx.controller.select(image.id)

        // (i) 회전 pivot SSoT = crop rect 중심(bounds.center + offset), F 중심 아님.
        val visibleCenter = ctx.controller.rotationCenter()!!
        assertThat(visibleCenter.x).isEqualTo(1_200_000L)   // bounds.center.x + offset(0).
        assertThat(visibleCenter.y).isEqualTo(10_200_000L)  // bounds.center.y + offset(0).
        val source = ImageCropGeometry.sourcePlacement(image.bounds, image.style.crop)
        val sourceCenterY = (source.origin.y + source.yAxis.y / 2).toLong()
        // off-center crop 판별력 — source rect 중심이 가시 중심과 실제로 다름(가드 teeth 확보).
        assertThat(abs(sourceCenterY - visibleCenter.y)).isGreaterThan(geomTolEmu)

        val downX = CoordinateSystem.emuToPixel(1_200_000, dpi)
        val downY = CoordinateSystem.emuToPixel(10_200_000, dpi)
        val down = PointPx(downX, downY)
        val frames = listOf(
            down,
            PointPx(downX, downY + 100f),
            PointPx(downX, downY + 200f)
        )

        val hit = ctx.resolveDown(document, down)
        assertThat(hit).isInstanceOf(HitTarget.Element::class.java)
        val element = hit as HitTarget.Element
        assertThat(element.grabbedHandle).isNull()
        assertThat(element.elementId).isEqualTo(image.id)

        ctx.grab(element, document)
        frames.forEach { ctx.drag(document, it) }

        // (ii) 포인터 기준 band 크로싱 → P2 재귀속 + crop rect 가 P2 안.
        assertThat(ctx.rebaseCount).isEqualTo(1)
        assertThat(ctx.controller.ephemeralOwnerPageId.value).isEqualTo(page2.id)
        // ① 전환 프레임에서 새 page 안 — 전환 직후 가시 top 이 P2-local 0 (전환 전 위치 그대로면
        //   P2-local top = 10,200,000 + pixelToEMU(100px) − 400,000/2 − P2 원점(A4 높이 + 간격 54,000) = −174,500 으로
        //   P2 위쪽 밖).
        //   가로는 P1·P2 폭이 같아 이동 없음(X 연속).
        assertThat(ctx.postRebaseVisibleTopEmu).isEqualTo(0L)
        assertThat(abs(ctx.preRebaseCenterGlobalPxX - ctx.postRebaseCenterGlobalPxX))
            .isLessThan(continuityTolPx)

        ctx.controller.finishTransform()
        assertThat(ctx.dispatched).hasSize(1)
        val command = ctx.dispatched.single()

        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine())
        val cursor = Cursor(page1.flow.paragraphs.first().id, 0)
        val result = engine.execute(document, cursor, Selection.collapsed(cursor), command)

        // owner==band(P2) + crop style 보존.
        assertThat(result.document.findOwnerPageId(image.id)).isEqualTo(page2.id)
        val relocated = result.document.findPage(page2.id)!!.let { page ->
            (page as PermanentPage).overlays.first { it.id == image.id } as ImageElement
        }
        assertThat(relocated.style.crop).isEqualTo(ImageCrop(0.1f, 0.2f, 0.5f, 0.6f))
    }

    // ==============================
    // Harness
    // ==============================

    /**
     * cross-page drag 구동 컨텍스트 — 실 resolver 로 grab-loop 을 구동하고, rebaseOwner 전/후 중심의
     * content-global 위치를 캡처하며, finishTransform 의 dispatch 를 수집한다. [controller] 는 본
     * 케이스의 대상(shape 또는 image) — relocate 경로가 generic 이라 star-projection 으로 구동한다.
     */
    private inner class CrossPageContext(
        val controller: ElementTransformController<*>,
        private val set: ElementControllerSet,
        private val session: ElementManipulationSession,
        val dispatched: MutableList<EditorCommand>
    ) {
        var rebaseCount: Int = 0
        var preRebaseCenterGlobalPxX: Float = Float.NaN
        var postRebaseCenterGlobalPxX: Float = Float.NaN
        var preRebaseCenterGlobalPxY: Float = Float.NaN
        var postRebaseCenterGlobalPxY: Float = Float.NaN
        var postRebaseVisibleTopEmu: Long = Long.MIN_VALUE

        fun resolveDown(document: Document, downPx: PointPx): HitTarget =
            resolveHit(
                documentProvider = { document },
                downPosition = downPx,
                elementControllers = set,
                inputCoordinateResolver = viewportManager,
                transformStateProvider = { TransformState.IDENTITY },
                transformOriginScreenXProvider = { 0f },
                transformOriginScreenYProvider = { 0f },
                dpi = dpi,
                elementHandleHitRadiusPx = 24f,
                elementRotationHandleOffsetPx = 40f
            )

        fun grab(hit: HitTarget.Element, document: Document) =
            executeElementGrab(hit, set, session, { document }, viewportManager, dpi)

        fun drag(document: Document, pos: PointPx) =
            executeElementDrag(
                documentProvider = { document },
                pos = pos,
                session = session,
                inputCoordinateResolver = viewportManager,
                transformStateProvider = { TransformState.IDENTITY },
                transformOriginScreenXProvider = { 0f },
                transformOriginScreenYProvider = { 0f },
                dpi = dpi,
                rotationSnap = true
            )
    }

    private fun context(scope: CoroutineScope, document: Document, useImage: Boolean): CrossPageContext {
        val dispatched = mutableListOf<EditorCommand>()
        every { editorViewModel.dispatch(capture(dispatched)) } answers { }

        val shapeSpy = spyk(
            ElementTransformController(editorViewModel, ShapeElementRebuilder(), ShapeElement::class, scope)
        )
        val imageSpy = spyk(
            ElementTransformController(editorViewModel, ImageElementRebuilder(), ImageElement::class, scope)
        )
        val underTest: ElementTransformController<*> = if (useImage) imageSpy else shapeSpy
        val ctx = CrossPageContext(
            underTest, ElementControllerSet(shapeSpy, imageSpy),
            ElementManipulationSession(), dispatched
        )

        // rebaseOwner 전/후 중심의 content-global 위치를 캡처한다 — rebase(순수 좌표계 이동)의 절대
        // 위치 불변식을 값 대조로 관측(재유도 없음). 실제 중심 = controller.rotationCenter() (rebuilder
        // SSoT: base bounds center + transform offset — move 는 offset 에 누적되고 bounds 는 고정).
        // X 도 Y 와 동일하게 owner 원점을 가산해 캡처한다 — 이 fixture 는 page1/page2 가 폭
        // 동일(A4)이라 owner 원점 X 가 둘 다 0 이므로 X 연속은 자명하지만, rebaseOwner 3 인자
        // 시그니처(가로 원점 차분)를 이 하네스가 계속 정확히 구동함을 봉인한다(폭이 다른 page
        // 사이 비자명 X 판별은 ElementCrossWidthReattributionGuardTest 소관).
        every { underTest.rebaseOwner(any(), any(), any()) } answers {
            val oldOwner = underTest.ephemeralOwnerPageId.value!!
            val oldOrigin = viewportManager.pageOriginContentPx(document, oldOwner, dpi)!!
            ctx.preRebaseCenterGlobalPxX = CoordinateSystem.emuToPixel(effectiveCenterX(underTest), dpi) + oldOrigin.x
            ctx.preRebaseCenterGlobalPxY = CoordinateSystem.emuToPixel(effectiveCenterY(underTest), dpi) + oldOrigin.y
            callOriginal()
            val newOwner = underTest.ephemeralOwnerPageId.value!!
            val newOrigin = viewportManager.pageOriginContentPx(document, newOwner, dpi)!!
            ctx.postRebaseCenterGlobalPxX = CoordinateSystem.emuToPixel(effectiveCenterX(underTest), dpi) + newOrigin.x
            ctx.postRebaseCenterGlobalPxY = CoordinateSystem.emuToPixel(effectiveCenterY(underTest), dpi) + newOrigin.y
            ctx.postRebaseVisibleTopEmu = underTest.selectedElement.value!!.displayBoundsEmu().top
            ctx.rebaseCount++
        }
        return ctx
    }

    /** 현 ephemeral element 의 실제 중심 X — [ElementTransformController.rotationCenter] SSoT 위임. */
    private fun effectiveCenterX(controller: ElementTransformController<*>): Long =
        controller.rotationCenter()!!.x

    /** 현 ephemeral element 의 실제 중심 Y — [ElementTransformController.rotationCenter] SSoT 위임. */
    private fun effectiveCenterY(controller: ElementTransformController<*>): Long =
        controller.rotationCenter()!!.y

    // ==============================
    // Fixtures
    // ==============================

    private fun shapeAt(left: Int, top: Int, right: Int, bottom: Int): ShapeElement =
        ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(left.toLong(), top.toLong(), right.toLong(), bottom.toLong()),
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(
                    PointEMU(left.toLong(), top.toLong()),
                    PointEMU(right.toLong(), bottom.toLong())
                )
            ),
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform.IDENTITY
        )

    private fun imageAt(left: Int, top: Int, right: Int, bottom: Int): ImageElement =
        testImage(
            id = ElementId.generate(),
            bounds = RectEMU(left.toLong(), top.toLong(), right.toLong(), bottom.toLong()),
            zOrder = 0,
            media = testMedia("media/test-image.png"),
            mimeType = "image/png",
            transform = ElementTransform.IDENTITY
        )

    private fun imageAtCropped(
        left: Int, top: Int, right: Int, bottom: Int, crop: ImageCrop
    ): ImageElement =
        testImage(
            id = ElementId.generate(),
            bounds = RectEMU(left.toLong(), top.toLong(), right.toLong(), bottom.toLong()),
            zOrder = 0,
            media = testMedia("media/test-image-cropped.png"),
            mimeType = "image/png",
            transform = ElementTransform.IDENTITY,
            style = ImageStyle(border = null, crop = crop)
        )

    /** owner=P1(A4) + P2(A4) fixture. element 는 P1 overlays 에만 귀속. */
    private fun docWith(element: com.starpiece.typen.domain.document.model.PageElement): Triple<Document, PermanentPage, PermanentPage> {
        val page1 = page(PageId.generate(), listOf(element))
        val page2 = page(PageId.generate(), emptyList())
        val document = Document(id = DocumentId.generate(), pages = listOf(page1, page2), metadata = null)
        return Triple(document, page1, page2)
    }

    /** P1(A4) + owner=P2(A4) fixture. element 는 P2 overlays 에만 귀속. */
    private fun docWithOnSecond(element: com.starpiece.typen.domain.document.model.PageElement): Triple<Document, PermanentPage, PermanentPage> {
        val page1 = page(PageId.generate(), emptyList())
        val page2 = page(PageId.generate(), listOf(element))
        val document = Document(id = DocumentId.generate(), pages = listOf(page1, page2), metadata = null)
        return Triple(document, page1, page2)
    }

    private fun page(pageId: PageId, overlays: List<com.starpiece.typen.domain.document.model.PageElement>): PermanentPage {
        val base = Document.createEmpty().pages.first() as PermanentPage
        return PermanentPage(
            id = pageId,
            pageSettings = PageSettings(
                pageSize = PageSize.A4,
                margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
            ),
            overlays = overlays,
            flow = base.flow,
            ephemeralPageIds = emptyList()
        )
    }
}
