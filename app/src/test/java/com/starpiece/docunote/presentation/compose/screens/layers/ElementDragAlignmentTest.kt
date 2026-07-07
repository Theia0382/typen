package com.starpiece.docunote.presentation.compose.screens.layers

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.element.ElementControllerSet
import com.starpiece.docunote.application.viewmodel.element.ElementTransformController
import com.starpiece.docunote.application.viewmodel.element.ImageElementRebuilder
import com.starpiece.docunote.application.viewmodel.element.ShapeElementRebuilder
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.gesture.GrabBase
import com.starpiece.docunote.presentation.gesture.HitTarget
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import io.mockk.verify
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

/**
 * owner≠band element 이동 정합 통합 가드 — 실 [ViewportManagerImpl] resolver 를
 * [executeElementGrab] / [executeElementDrag] drag-loop seam 에 결합해 구동한다.
 *
 * # 검증 축 (AC1 / AC2 / AC4)
 *
 * - **AC1 — owner≠band 이동 + R8 해소**: page 경계를 넘는 mid-drag band-crossing 에서
 *   [ElementTransformController.move] 가 매 프레임 호출되고(게이트 폐기 = freeze 해소), content-global
 *   Δ 가 경계에서 full-page jump 없이 연속하며, page 폭을 넘는 X 에서도 clamp 절단 없이 이동이
 *   지속됨(R8)을 봉인한다.
 * - **AC2 — 다중 page 정밀 정합**: 이종 크기(A4·A5) fixture 에서 두 modality (down-time owner≠band /
 *   mid-drag crossing) 각각의 이동·resize·rotate 가 활성됨을 봉인한다. rotate 는 `rotationCenter` 가
 *   owner pageId 로 seed 되어야만 호출되므로(null 이면 skip), 매 프레임 호출이 owner-pageId seed 정합의
 *   구조적 oracle 이다.
 * - **AC4 — owner=band 비회귀**: 단일 page 와 다중 page(page-index≥1, cumulativeTop>0) owner=band
 *   이동의 net Δ 가 동일 pixel 변위의 [CoordinateSystem.pixelToEMU] 와 정합함을 봉인한다 — cumulativeTop
 *   원점이 frame-delta 에서 상쇄됨(§2.3 동치, R12)을 page-index 불변성으로 인코딩한다.
 *
 * # oracle 원칙
 *
 * net Δ 기대값은 [CoordinateSystem.pixelToEMU] (좌표 변환 SSoT) 재사용으로만 유도하며 cumulativeTop
 * 합성 산식을 재유도(replica)하지 않는다. 이동 활성 여부는 controller spy 호출 카운트로 관측한다
 * (freeze 이면 0회).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ElementDragAlignmentTest : BaseTest() {

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var documentFlow: MutableStateFlow<Document>
    private lateinit var viewportManager: ViewportManagerImpl

    private val dpi = CoordinateSystem.DEFAULT_DPI

    /** 첫 page(A4) 세로 band 높이(px) — mid-drag band-crossing 경계. */
    private val page0HeightPx = CoordinateSystem.emuToPixel(PageSize.A4.heightEmu, dpi)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        editorViewModel = mockk(relaxed = true)
        documentFlow = MutableStateFlow(Document(id = DocumentId.generate(), pages = emptyList(), metadata = null))
        every { editorViewModel.document } returns documentFlow.asStateFlow()
        viewportManager = ViewportManagerImpl()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // ==============================
    // AC1 — owner≠band 이동 + R8 (mid-drag band-crossing)
    // ==============================

    /**
     * down band=owner=page0 → drag 가 A4 page0 → A5 page1 경계를 넘어 crossing.
     * 게이트 폐기로 경계 프레임을 포함해 [ElementTransformController.move] 가 매 프레임 호출된다.
     */
    @Test
    fun `owner=band mid-drag band-crossing invokes move on every frame`() = runTest {
        val shape = shapeAt(300_000, 300_000, 1_300_000, 1_300_000)
        val document = twoPageDoc(shape, ownerIndex = 0)
        documentFlow.value = document
        val ctx = grabContext(document, backgroundScope)
        ctx.selectShape(shape.id)

        // grab content pixel (page0 band 내부).
        val frames = listOf(
            PointPx(300f, 1600f),
            PointPx(300f, page0HeightPx - 40f),
            PointPx(300f, page0HeightPx + 40f),   // 경계 crossing 프레임 (page1 band 진입).
            PointPx(300f, page0HeightPx + 300f)
        )
        ctx.grab(document, shape.id, pageId = document.pages[0].id, downPx = frames.first(), cumulativeTopPx = 0f)
        frames.forEach { ctx.drag(document, it) }

        // 경계 프레임 포함 매 프레임 move — freeze(게이트 차단) 이면 0회.
        verify(exactly = frames.size) { ctx.shapeSpy.move(any(), any()) }
    }

    /**
     * band-crossing 프레임의 content-global Δ 가 경계에서 full-page jump 없이 연속(한 page 높이보다
     * 훨씬 작음)이고, 각 프레임 Δ 가 양(+)으로 단조 전진한다(freeze 정지 부재).
     */
    @Test
    fun `owner=band band-crossing produces continuous frame delta without full-page jump`() = runTest {
        val shape = shapeAt(300_000, 300_000, 1_300_000, 1_300_000)
        val document = twoPageDoc(shape, ownerIndex = 0)
        documentFlow.value = document
        val ctx = grabContext(document, backgroundScope)
        ctx.selectShape(shape.id)

        val step = 120f
        val down = PointPx(300f, page0HeightPx - 2 * step)
        val frames = listOf(
            down,
            PointPx(300f, page0HeightPx - step),
            PointPx(300f, page0HeightPx + step),   // 경계 crossing.
            PointPx(300f, page0HeightPx + 2 * step)
        )
        ctx.grab(document, shape.id, pageId = document.pages[0].id, downPx = down, cumulativeTopPx = 0f)
        frames.forEach { ctx.drag(document, it) }

        val onePageEmu = CoordinateSystem.pixelToEMU(page0HeightPx, dpi)
        // 첫 프레임(=grab 지점) Δ≈0 을 제외한 이후 프레임은 연속 양의 전진 + full-page jump 부재.
        ctx.moveDeltaY.drop(1).forEach { dy ->
            assertThat(dy).isGreaterThan(0L)
            assertThat(dy).isLessThan(onePageEmu)
        }
    }

    /**
     * page 폭을 넘는 X 로 drag 해도 content-global 은 clamp 절단이 없어 이동이 지속된다 — page-local
     * clamp 였다면 page 폭 도달 후 Δx=0 로 정지(R8 절단). 마지막(page 폭 초과) 프레임 Δx>0 를 관측.
     */
    @Test
    fun `move continues past page width without clamp truncation`() = runTest {
        val shape = shapeAt(100_000, 100_000, 600_000, 600_000)
        val document = twoPageDoc(shape, ownerIndex = 0)
        documentFlow.value = document
        val ctx = grabContext(document, backgroundScope)
        ctx.selectShape(shape.id)

        val pageWidthPx = CoordinateSystem.emuToPixel(PageSize.A4.widthEmu, dpi)
        val down = PointPx(pageWidthPx - 200f, 400f)
        val frames = listOf(
            down,
            PointPx(pageWidthPx - 100f, 400f),
            PointPx(pageWidthPx + 100f, 400f),   // page 폭 초과.
            PointPx(pageWidthPx + 400f, 400f)    // page 폭 초과 지속.
        )
        ctx.grab(document, shape.id, pageId = document.pages[0].id, downPx = down, cumulativeTopPx = 0f)
        frames.forEach { ctx.drag(document, it) }

        // 마지막 프레임(page 폭 초과 영역)까지 Δx>0 — clamp 였다면 폭 도달 후 0.
        assertThat(ctx.moveDeltaX.last()).isGreaterThan(0L)
    }

    // ==============================
    // AC2 — 다중 page 정밀 정합 (2 modality, resize/rotate)
    // ==============================

    /**
     * modality (i) down-time owner≠band: shape owner=page0, grab band=page1 (self re-grab 이 band 무관
     * controller 를 획득). 게이트 폐기로 이동이 활성(매 프레임 move + 실제 bounds 이동).
     */
    @Test
    fun `down-time owner not band still moves every frame via self re-grab`() = runTest {
        val shape = shapeAt(300_000, 300_000, 1_300_000, 1_300_000)
        val document = twoPageDoc(shape, ownerIndex = 0)   // owner = page0.
        documentFlow.value = document
        val ctx = grabContext(document, backgroundScope)
        ctx.selectShape(shape.id)

        // grab band = page1 (owner≠band), page1 band content pixel 로 drag.
        val down = PointPx(300f, page0HeightPx + 200f)
        val frames = listOf(down, PointPx(360f, page0HeightPx + 320f), PointPx(420f, page0HeightPx + 460f))
        ctx.grab(document, shape.id, pageId = document.pages[1].id, downPx = down, cumulativeTopPx = page0HeightPx)
        frames.forEach { ctx.drag(document, it) }

        verify(exactly = frames.size) { ctx.shapeSpy.move(any(), any()) }
        // 실제 이동 발생 (freeze 이면 net Δ = 0) — 게이트 폐기로 band 무관 이동.
        assertThat(ctx.moveDeltaX.sum()).isGreaterThan(0L)
        assertThat(ctx.moveDeltaY.sum()).isGreaterThan(0L)
    }

    /**
     * modality (ii) resize owner≠band: owner=page1 shape 를 band=page0 에서 corner handle grab
     * (grab POINT=band pageId seed) → grab-base total-delta 로 매 프레임 [ElementTransformController.resize]
     * 호출. content-global total-delta 는 band·owner 원점 무관 불변이므로 게이트 폐기만으로 활성된다.
     */
    @Test
    fun `resize on owner not band page invokes resize every frame`() = runTest {
        val shape = shapeAt(200_000, 200_000, 1_200_000, 1_200_000)
        val document = twoPageDoc(shape, ownerIndex = 1)   // owner = page1 (page-index≥1).
        documentFlow.value = document
        val ctx = grabContext(document, backgroundScope)
        ctx.selectShape(shape.id)

        // grab band = page0 (owner≠band), page0 band content pixel.
        val down = PointPx(500f, 500f)
        val frames = listOf(down, PointPx(560f, 560f), PointPx(640f, 640f))
        ctx.grab(
            document, shape.id, pageId = document.pages[0].id, downPx = down,
            cumulativeTopPx = 0f, handle = HandlePosition.BOTTOM_RIGHT
        )
        frames.forEach { ctx.drag(document, it) }

        verify(exactly = frames.size) { ctx.shapeSpy.resize(HandlePosition.BOTTOM_RIGHT, any(), any()) }
    }

    /**
     * modality (ii) rotate owner≠band: owner=page1 shape 를 band=page0 에서 rotation handle grab.
     * `rotationCenter` 는 grab band(page0) 가 아니라 owner pageId(page1, [Document.findOwnerPageId]) 로
     * seed 되어야만 non-null → 매 프레임 rotate 호출. owner offset 대신 band offset 을 가산하거나 owner
     * 미식별이면 seed 실패(rotate 0회)로 RED — owner-pageId 승격의 구조적 oracle(L1-F1).
     */
    @Test
    fun `rotate on owner not band page seeds rotationCenter and invokes rotate every frame`() = runTest {
        val shape = shapeAt(200_000, 200_000, 1_200_000, 1_200_000)
        val document = twoPageDoc(shape, ownerIndex = 1)   // owner = page1.
        documentFlow.value = document
        val ctx = grabContext(document, backgroundScope)
        ctx.selectShape(shape.id)

        // grab band = page0 (owner≠band). rotation center 주위를 도는 궤적 — 각도 frame-delta 비영.
        val down = PointPx(700f, 200f)
        val frames = listOf(down, PointPx(760f, 300f), PointPx(700f, 400f))
        ctx.grab(
            document, shape.id, pageId = document.pages[0].id, downPx = down,
            cumulativeTopPx = 0f, handle = HandlePosition.ROTATION
        )
        frames.forEach { ctx.drag(document, it) }

        verify(exactly = frames.size) { ctx.shapeSpy.rotate(any()) }
    }

    // ==============================
    // AC4 — owner=band 비회귀 (page-index 불변성)
    // ==============================

    /**
     * 단일 page(page0) owner=band 이동: net Δ 가 pixel 변위의 [CoordinateSystem.pixelToEMU] 와 정합.
     */
    @Test
    fun `single page owner=band move net delta matches pixelToEMU`() = runTest {
        val shape = shapeAt(300_000, 300_000, 1_300_000, 1_300_000)
        val document = singlePageDoc(shape)
        documentFlow.value = document
        val ctx = grabContext(document, backgroundScope)
        ctx.selectShape(shape.id)

        val down = PointPx(300f, 900f)
        ctx.grab(document, shape.id, pageId = document.pages[0].id, downPx = down, cumulativeTopPx = 0f)
        listOf(down, PointPx(450f, 1100f), PointPx(600f, 1300f)).forEach { ctx.drag(document, it) }

        assertNetDelta(ctx, expectedPxDx = 300f, expectedPxDy = 400f)
    }

    /**
     * 다중 page(A4·A5) 에서 owner=band=page1(page-index≥1, cumulativeTop>0) 이동: net Δ 가 단일 page 와
     * **동일한** pixel 변위 [CoordinateSystem.pixelToEMU] 와 정합 — cumulativeTop 원점이 frame-delta 에서
     * 상쇄됨(§2.3, R12)을 page-index 불변성으로 봉인.
     */
    @Test
    fun `multi page owner=band on page-index 1 move net delta matches pixelToEMU`() = runTest {
        val shape = shapeAt(300_000, 300_000, 1_300_000, 1_300_000)
        val document = twoPageDoc(shape, ownerIndex = 1)
        documentFlow.value = document
        val ctx = grabContext(document, backgroundScope)
        ctx.selectShape(shape.id)

        val baseY = page0HeightPx + 400f
        val down = PointPx(300f, baseY)
        ctx.grab(document, shape.id, pageId = document.pages[1].id, downPx = down, cumulativeTopPx = page0HeightPx)
        listOf(down, PointPx(450f, baseY + 200f), PointPx(600f, baseY + 400f)).forEach { ctx.drag(document, it) }

        // page-index≥1 이어도 단일 page 와 동일한 net Δ (원점 상쇄).
        assertNetDelta(ctx, expectedPxDx = 300f, expectedPxDy = 400f)
    }

    // ==============================
    // Helpers
    // ==============================

    /** net move Δ (프레임 합 = telescoping) 가 pixel 변위의 pixelToEMU 와 tolerance 안에서 정합. */
    private fun assertNetDelta(ctx: GrabContext, expectedPxDx: Float, expectedPxDy: Float) {
        val netDx = ctx.moveDeltaX.sum()
        val netDy = ctx.moveDeltaY.sum()
        val expectedDx = CoordinateSystem.pixelToEMU(expectedPxDx, dpi)
        val expectedDy = CoordinateSystem.pixelToEMU(expectedPxDy, dpi)
        // pixelToEMU 프레임별 버림 + EMU↔pixel 왕복 오차 허용 (수 px 상당).
        val tol = 24_000L
        assertThat(kotlin.math.abs(netDx - expectedDx)).isAtMost(tol)
        assertThat(kotlin.math.abs(netDy - expectedDy)).isAtMost(tol)
    }

    /**
     * grab-loop 구동 컨텍스트 — controller spy + set + session + move Δ 캡처를 묶어 seam 을 구동한다.
     * IDENTITY transform (scale=1) 에서 content pixel == content 좌표라 origin pivot 항이 0 이다.
     */
    private inner class GrabContext(
        val shapeSpy: ElementTransformController<ShapeElement>,
        private val set: ElementControllerSet,
        private val session: ElementManipulationSession
    ) {
        val moveDeltaX = mutableListOf<Long>()
        val moveDeltaY = mutableListOf<Long>()

        fun selectShape(id: ElementId) = shapeSpy.select(id)

        fun grab(
            document: Document,
            elementId: ElementId,
            pageId: PageId,
            downPx: PointPx,
            cumulativeTopPx: Float,
            handle: HandlePosition? = null
        ) {
            val localPoint = PointEMU(
                CoordinateSystem.pixelToEMU(downPx.x, dpi),
                CoordinateSystem.pixelToEMU(downPx.y - cumulativeTopPx, dpi)
            )
            val hit = HitTarget.Element(elementId, handle, GrabBase(pageId, localPoint))
            executeElementGrab(hit, set, session, document, viewportManager, dpi)
        }

        fun drag(document: Document, pos: PointPx) {
            executeElementDrag(
                document = document,
                pos = pos,
                session = session,
                inputCoordinateResolver = viewportManager,
                transformStateProvider = { TransformState.IDENTITY },
                transformOriginScreenXProvider = { 0f },
                transformOriginScreenYProvider = { 0f },
                dpi = dpi
            )
        }
    }

    private fun grabContext(document: Document, scope: CoroutineScope): GrabContext {
        val shapeSpy = spyk(
            ElementTransformController(editorViewModel, ShapeElementRebuilder(), ShapeElement::class, scope)
        )
        val imageController =
            ElementTransformController(editorViewModel, ImageElementRebuilder(), ImageElement::class, scope)
        val ctx = GrabContext(shapeSpy, ElementControllerSet(shapeSpy, imageController), ElementManipulationSession())
        // move Δ 캡처 (real 산식 유지 — spyk default callOriginal).
        every { shapeSpy.move(capture(ctx.moveDeltaX), capture(ctx.moveDeltaY)) } answers { callOriginal() }
        return ctx
    }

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

    private fun singlePageDoc(shape: ShapeElement): Document =
        Document(
            id = DocumentId.generate(),
            pages = listOf<Page>(page(PageId.generate(), PageSize.A4, listOf(shape))),
            metadata = null
        )

    private fun twoPageDoc(shape: ShapeElement, ownerIndex: Int): Document {
        val overlays0 = if (ownerIndex == 0) listOf<PageElement>(shape) else emptyList()
        val overlays1 = if (ownerIndex == 1) listOf<PageElement>(shape) else emptyList()
        val page0 = page(PageId.generate(), PageSize.A4, overlays0)
        val page1 = page(PageId.generate(), PageSize.A5, overlays1)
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
