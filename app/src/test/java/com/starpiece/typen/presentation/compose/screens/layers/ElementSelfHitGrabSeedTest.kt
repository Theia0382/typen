package com.starpiece.typen.presentation.compose.screens.layers

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.BaseTest
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.element.ElementControllerSet
import com.starpiece.typen.application.viewmodel.element.ElementTransformController
import com.starpiece.typen.application.viewmodel.element.ImageElementRebuilder
import com.starpiece.typen.application.viewmodel.element.ShapeElementRebuilder
import com.starpiece.typen.domain.document.model.Document
import com.starpiece.typen.domain.document.model.DocumentId
import com.starpiece.typen.domain.document.model.ElementId
import com.starpiece.typen.domain.document.model.ImageElement
import com.starpiece.typen.domain.document.model.PageElement
import com.starpiece.typen.domain.document.model.PageId
import com.starpiece.typen.domain.document.model.PageMargins
import com.starpiece.typen.domain.document.model.PageSettings
import com.starpiece.typen.domain.document.model.PageSize
import com.starpiece.typen.domain.document.model.PermanentPage
import com.starpiece.typen.domain.document.model.ShapeElement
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
 * owner≠band self-hit body grab seed 좌표계 정합 가드 (F2 / D3).
 *
 * # 겨냥 결함
 *
 * 이미 선택된 element 의 본체를 owner page 가 아닌 다른 band 에서 다시 down 하면 [resolveHit] 이
 * [resolveSelfBody] 로 self-hit body grab 을 산출한다. 이 grab seed 의 `GrabBase` 가 `pageId` 는
 * owner page(band 아님), `point` 는 band-local 좌표인 **좌표계 불일치 쌍**이면, [executeElementGrab]
 * 의 `pageLocalToContentGlobalEMU(owner, band-local)` 승격이 grab pointer 의 참 content-global 을
 * `cumulativeTop(band) - cumulativeTop(owner)` 만큼 어긋나게 seed 한다. 결과로 down 위치와 동일한
 * 첫 drag 프레임에서 `frameDelta = curHit - previousHit` 이 0 이 아닌 **첫 프레임 점프**가 발생한다.
 *
 * # 관측 (독립 리터럴 + pre-fix RED)
 *
 * 실 [ViewportManagerImpl] resolver 를 [resolveHit] → [executeElementGrab] → [executeElementDrag]
 * seam 에 결합해 self-hit body grab 을 실제로 구동한다([ElementDragAlignmentTest] 선례 하네스).
 * 오라클은 grab seed 가 만든 첫 프레임 점프를 **독립 리터럴**로 겨냥한다 — 첫 drag 프레임(=down 위치
 * 재입력)의 move Δ 가 0(점프 부재)이고, net move Δ 가 순수 pixel 변위의 [CoordinateSystem.pixelToEMU]
 * (좌표 변환 SSoT)와 정합함을 봉인한다. 점프 크기(band offset)는 오라클에 인코딩하지 않는다 —
 * "0 + pixel 변위" 만으로 판별하므로 forward 산식 재유도(replica)가 아니다.
 *
 * 불일치 쌍 GrabBase(owner, band-local) 이면 첫 프레임 Δy = `cumulativeTop(band)`(owner=page0
 * 이므로 A4 page 높이 + page 사이 간격)만큼 점프해 RED 다. 현행 self-hit 는 [resolveSelfBody] 가 owner-local
 * unclamped 재해석으로 GrabBase(owner, owner-local) clean 쌍을 굽고, 미선택 first-select 만 band 쌍
 * (페이지 사각형 안이라 clamp 항등)을 굽는다 — 어느 쪽이든 pageId 와 point 가 같은 좌표계라 첫 프레임
 * 점프가 0 이다. shape·image 대칭으로 [resolveSelfBody] 의 두 controller 호출을 각각 겨냥하며, 혼합
 * 용지 leg 는 band 폭 X clamp 가 seed 에 섞이지 않음(X 점프 0)을 추가로 봉인한다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ElementSelfHitGrabSeedTest : BaseTest() {

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var documentFlow: MutableStateFlow<Document>
    private lateinit var viewportManager: ViewportManagerImpl

    private val dpi = CoordinateSystem.DEFAULT_DPI

    /** 첫 page(A4) 세로 band 높이(px) — owner=page0 기준 band-crossing 경계. */
    private val page0HeightPx = CoordinateSystem.emuToPixel(PageSize.A4.heightEmu, dpi)

    /** 둘째 page 원점 Y(px) — A4 높이 + page 사이 간격 1.5 mm(54,000 EMU). */
    private val page1TopPx = CoordinateSystem.emuToPixel(PageSize.A4.heightEmu + 54_000L, dpi)

    /** grab seed 점프 tolerance(EMU) — 프레임별 [CoordinateSystem.pixelToEMU] 버림 + 왕복 오차 상당. */
    private val tol = 24_000L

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
     * shape self-hit: owner=page0 shape 를 band=page1 body 에서 재-grab → 첫 프레임 점프 부재 +
     * net Δ = pixel 변위. bounds 세로 extent(11,692,000)는 owner-local 재해석 이후의 참 hit
     * (down y ≈ H_A4 + 54,000 + 600,000 — 간격 포함)을 담기 위한 값이다 — pre-fix 의 band-local 비교(600,000)도 이
     * bounds 안에 있어 self-hit 자체는 두 버전 모두 GREEN 으로 발화한다(결함 관측은
     * [ResolveHitSelfBodyOwnerLocalTest] 가 담당). 본 가드가 고정하는 것은 self-hit 발화 뒤의
     * grabBase 좌표계 정합(첫 프레임 점프 0)뿐이다.
     */
    @Test
    fun `shape self-hit body grab at owner not band seeds no first-frame jump`() = runTest {
        val shape = shapeAt(300_000, 300_000, 3_000_000, 11_992_000)
        val document = docWith(shape)
        documentFlow.value = document
        val ctx = context(backgroundScope)
        ctx.shapeController.select(shape.id)

        assertSelfHitBodyGrabAlignment(ctx, document, shape.id)
    }

    /**
     * image self-hit: owner=page0 image 를 band=page1 body 에서 재-grab → [resolveSelfBody] image
     * 분기. shape 미선택으로 image 분기만 발화한다. 첫 프레임 점프 부재 + net Δ = pixel 변위. bounds
     * 확장 근거는 shape leg 와 동일(참 hit 을 담는 세로 extent).
     */
    @Test
    fun `image self-hit body grab at owner not band seeds no first-frame jump`() = runTest {
        val image = imageAt(300_000, 300_000, 3_000_000, 11_992_000)
        val document = docWith(image)
        documentFlow.value = document
        val ctx = context(backgroundScope)
        ctx.imageController.select(image.id)

        assertSelfHitBodyGrabAlignment(ctx, document, image.id)
    }

    /**
     * 혼합 용지 X 점프: owner=page0(A4, W=7,560,000) shape 를 band=page1(A5, W=5,328,000) 우측
     * 경계에 걸치도록 둔다. page-local 변환([ViewportManagerImpl.screenPixelToPageLocalEMU])은 band
     * 원점 X(A5 는 문서 최대 폭 A4 중심축 정렬로 195.27557px → 1,115,999 EMU)를 감산한 뒤 band 폭으로
     * X 를 절단하므로, grabBase 가 (band pageId + band-local X, X 절단됨) 쌍이면 down 의 참
     * content-global X(6,858,000)와 ≈414,001 EMU(= 6,858,000 − (5,328,000 + 1,115,999)) 어긋나 첫
     * drag 프레임에 X 점프를 낸다. owner-local 재해석은 X 를 절단하지 않으므로 이 점프가 사라진다.
     */
    @Test
    fun `shape self-hit body grab across mixed paper widths seeds no first-frame X jump`() = runTest {
        val shape = shapeAt(4_500_000, 300_000, 7_400_000, 13_000_000)
        val document = docWith(shape)
        documentFlow.value = document
        val ctx = context(backgroundScope)
        ctx.shapeController.select(shape.id)

        // band(page1=A5) 우측 경계를 넘는 x_content=1200px — owner-local 6,858,000 EMU(shape 본체
        // 안), band-local 은 원점 X 감산 뒤 6,858,000 − 1,115,999 = 5,742,001 > A5 폭이라
        // 5,328,000 으로 절단되지만 owner-local 은 절단되지 않는다.
        val down = PointPx(1200f, page0HeightPx + 300f)
        val frames = listOf(
            down,
            PointPx(1300f, page0HeightPx + 450f),
            PointPx(1400f, page0HeightPx + 600f)
        )

        // 전제 — down 은 band=page1 대역에서 band 폭으로 X 가 절단되는 위치다(이 절단이 없으면 band
        //   쌍 grabBase 도 점프를 내지 않아 이 leg 의 판별력이 사라진다).
        val bandHit = viewportManager.screenPixelToPageLocalEMU(document, down.x, down.y, dpi)
        assertThat(bandHit).isNotNull()
        assertThat(bandHit!!.pageId).isEqualTo(document.pages[1].id)
        assertThat(bandHit.point.x).isEqualTo(5_328_000L)

        val hit = ctx.resolveDown(document, down)
        assertThat(hit).isInstanceOf(HitTarget.Element::class.java)
        val element = hit as HitTarget.Element
        assertThat(element.grabbedHandle).isNull()
        assertThat(element.elementId).isEqualTo(shape.id)

        ctx.grab(element, document)
        frames.forEach { ctx.drag(document, it) }

        assertThat(abs(ctx.moveDeltaX.first())).isAtMost(tol)
        assertThat(abs(ctx.moveDeltaY.first())).isAtMost(tol)

        val expectedNetDx = CoordinateSystem.pixelToEMU(200f, dpi)
        val expectedNetDy = CoordinateSystem.pixelToEMU(300f, dpi)
        assertThat(abs(ctx.moveDeltaX.sum() - expectedNetDx)).isAtMost(tol)
        assertThat(abs(ctx.moveDeltaY.sum() - expectedNetDy)).isAtMost(tol)
    }

    // ==============================
    // Shared assertion
    // ==============================

    /**
     * owner=page0 element 를 band=page1 body 에서 self-hit grab 한 뒤 3 프레임 drag 하고,
     * ① self-hit body 산출(grabbedHandle=null) ② 첫 프레임 점프 부재 ③ net Δ = pixel 변위를 봉인한다.
     */
    private fun assertSelfHitBodyGrabAlignment(ctx: SelfHitContext, document: Document, elementId: ElementId) {
        // band=page1(A5) 사각형 안 band-local (600k, 600k) — A5 는 문서 최대 폭(A4) 중심축 정렬로 원점 X 가
        //   195.27557px 라 content X = 104.98687px(600k) + 195.27557px = 300.26245px(손 산출 리터럴).
        //   owner-local(page0=A4, 원점 X 0) 로는 (1,715,999, H_A4 + 간격 54k + 600k ≈ 11,346,000) 이며 element
        //   bounds(300k..3,000,000 × 300k..11,992,000) 내부라 owner-local 재해석에서 self-hit 가 발화한다.
        val bandLocalEmu = 600_000L
        val downX = 300.26245f
        val downY = page1TopPx + CoordinateSystem.emuToPixel(bandLocalEmu, dpi)
        val down = PointPx(downX, downY)

        // 전제 — down 은 page1 좌우 회색이 아닌 page1 사각형 안이다(band-local X ≈ 600,000).
        val bandHit = viewportManager.screenPixelToPageLocalEMU(document, down.x, down.y, dpi)
        assertThat(bandHit).isNotNull()
        assertThat(bandHit!!.pageId).isEqualTo(document.pages[1].id)
        assertThat(abs(bandHit.point.x - bandLocalEmu)).isAtMost(2L)

        // 순 pixel 변위 +200 / +300 (첫 프레임은 down 재입력 = 점프 probe).
        val frames = listOf(
            down,
            PointPx(downX + 100f, downY + 150f),
            PointPx(downX + 200f, downY + 300f)
        )

        val hit = ctx.resolveDown(document, down)
        // self-hit body grab — owner≠band 에서도 page-agnostic containsBody 로 발화, handle 아님.
        assertThat(hit).isInstanceOf(HitTarget.Element::class.java)
        val element = hit as HitTarget.Element
        assertThat(element.grabbedHandle).isNull()
        assertThat(element.elementId).isEqualTo(elementId)

        ctx.grab(element, document)
        frames.forEach { ctx.drag(document, it) }

        // ② 첫 프레임(down 재입력) 점프 부재 — grab seed 가 (owner, owner-local) clean 쌍이면 curHit==grab.
        //    불일치 쌍(owner, band-local) 이면 Δy = cumulativeTop(page1) = A4 높이 + 간격 → tol 초과 RED.
        assertThat(abs(ctx.moveDeltaX.first())).isAtMost(tol)
        assertThat(abs(ctx.moveDeltaY.first())).isAtMost(tol)

        // ③ net Δ = 순 pixel 변위 (종착 리터럴, SSoT 변환). pre-fix 는 첫 프레임 점프가 net 에 누적 → RED.
        val expectedNetDx = CoordinateSystem.pixelToEMU(200f, dpi)
        val expectedNetDy = CoordinateSystem.pixelToEMU(300f, dpi)
        assertThat(abs(ctx.moveDeltaX.sum() - expectedNetDx)).isAtMost(tol)
        assertThat(abs(ctx.moveDeltaY.sum() - expectedNetDy)).isAtMost(tol)
    }

    // ==============================
    // Harness
    // ==============================

    /**
     * self-hit grab-loop 구동 컨텍스트 — 실 resolver 로 [resolveHit] → [executeElementGrab] →
     * [executeElementDrag] seam 을 구동하고, 활성 controller 의 move Δ 를 캡처한다. IDENTITY
     * transform (scale=1) 에서 screen pixel == content 좌표라 origin pivot 항이 0 이다.
     */
    private inner class SelfHitContext(
        val shapeController: ElementTransformController<ShapeElement>,
        val imageController: ElementTransformController<ImageElement>,
        private val set: ElementControllerSet,
        private val session: ElementManipulationSession,
        val moveDeltaX: MutableList<Long>,
        val moveDeltaY: MutableList<Long>
    ) {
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

    private fun context(scope: CoroutineScope): SelfHitContext {
        val moveX = mutableListOf<Long>()
        val moveY = mutableListOf<Long>()
        val shapeSpy = spyk(
            ElementTransformController(editorViewModel, ShapeElementRebuilder(), ShapeElement::class, scope)
        )
        val imageSpy = spyk(
            ElementTransformController(editorViewModel, ImageElementRebuilder(), ImageElement::class, scope)
        )
        // 활성 controller 는 테스트당 하나뿐 — move Δ 는 그 controller 에서만 캡처된다.
        every { shapeSpy.move(capture(moveX), capture(moveY)) } answers { callOriginal() }
        every { imageSpy.move(capture(moveX), capture(moveY)) } answers { callOriginal() }
        return SelfHitContext(
            shapeSpy, imageSpy, ElementControllerSet(shapeSpy, imageSpy),
            ElementManipulationSession(), moveX, moveY
        )
    }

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
            media = testMedia("media/img-selfhit-test.png"),
            mimeType = "image/png"
        )

    /** owner=page0(A4) + 빈 page1(A5) fixture. element 는 page0 overlays 에만 귀속. */
    private fun docWith(element: PageElement): Document {
        val page0 = page(PageId.generate(), PageSize.A4, listOf(element))
        val page1 = page(PageId.generate(), PageSize.A5, emptyList())
        return Document(id = DocumentId.generate(), pages = listOf(page0, page1), metadata = null)
    }

    private fun page(pageId: PageId, size: PageSize, overlays: List<PageElement>): PermanentPage {
        val base = Document.createEmpty().pages.first() as PermanentPage
        return PermanentPage(
            id = pageId,
            pageSettings = PageSettings(
                pageSize = size,
                margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
            ),
            overlays = overlays,
            flow = base.flow,
            ephemeralPageIds = emptyList()
        )
    }
}
