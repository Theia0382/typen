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
 *   mid-drag crossing) 각각의 이동·resize·rotate 가 활성됨을 봉인한다. 활성(호출 카운트) 위에 값-oracle 을
 *   얹는다 — resize 는 band-index≥1 fixture 에서 total-delta 가 pixel 변위 [CoordinateSystem.pixelToEMU]
 *   와 정합함을(grabHit content-global 좌표공간), rotate 는 `rotationCenter.y` 가 owner pageId 기준
 *   content-global 임을(owner cumulativeTop 누락 회귀 RED) 값으로 판별한다. 호출 카운트만으로는 rotate seed 의
 *   non-null(경로 존재)만 구분되고 owner-vs-band offset 은 구분되지 않으므로 값-oracle 이 필수다.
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
        ctx.grab(document, shape.id, pageId = document.pages[0].id, downPx = frames.first())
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
        ctx.grab(document, shape.id, pageId = document.pages[0].id, downPx = down)
        frames.forEach { ctx.drag(document, it) }

        val onePageEmu = CoordinateSystem.pixelToEMU(page0HeightPx, dpi)
        // 첫 프레임(=grab 지점) Δ≈0 을 제외한 이후 프레임은 연속 양의 전진 + full-page jump 부재.
        ctx.moveDeltaY.drop(1).forEach { dy ->
            assertThat(dy).isGreaterThan(0L)
            assertThat(dy).isLessThan(onePageEmu)
        }
    }

    /**
     * page 폭을 넘는 X 로 drag 해도 어댑터가 controller 에 넘기는 frame 증분에는 clamp 절단이 없어
     * 이동 증분이 지속된다 — page-local clamp 였다면 page 폭 도달 후 Δx=0 로 정지(R8 절단). 마지막
     * (page 폭 초과) 프레임 Δx>0 를 관측.
     *
     * 페이지 변에서 element 를 멈추는 벽 clamp 는 어댑터가 아니라 controller 의 몫이다 — controller 가
     * 이 무절단 증분을 clamp 전 위치에 누적하고 그 위치를 owner 페이지 사각형으로 clamp 해 내보내므로,
     * 손가락을 되돌리면 잡은 지점까지 돌아와야 element 가 벽에서 떨어진다. 이 테스트의 무절단 증분이
     * 그 체감의 전제다.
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
        ctx.grab(document, shape.id, pageId = document.pages[0].id, downPx = down)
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
        ctx.grab(document, shape.id, pageId = document.pages[1].id, downPx = down)
        frames.forEach { ctx.drag(document, it) }

        verify(exactly = frames.size) { ctx.shapeSpy.move(any(), any()) }
        // 실제 이동 발생 (freeze 이면 net Δ = 0) — 게이트 폐기로 band 무관 이동.
        assertThat(ctx.moveDeltaX.sum()).isGreaterThan(0L)
        assertThat(ctx.moveDeltaY.sum()).isGreaterThan(0L)
        // 페이지 전환은 포인터 band 가 **바뀔 때만** 일어난다 — grab 부터 포인터가 page1 band 안에만
        // 머물렀으므로 owner 는 page0 그대로다(포인터 band 와 owner 를 매 프레임 비교하면 첫 프레임에
        // page1 로 옮겨 간다).
        assertThat(ctx.shapeSpy.ephemeralOwnerPageId.value).isEqualTo(document.pages[0].id)
    }

    /**
     * modality (ii) resize 핸들 grab, owner page-index≥1: owner=page1 (cumulativeTop>0) shape 의 corner
     * handle 을 grab 한다. 실 [resolveSelfHandle] 은 핸들 grab 의 `grabBase.pageId` 를 owner(page1)로 seed
     * 하므로(`GrabBase(ownerPageId, ownerLocal)`) production-faithful 하게 [grabHandleOwner]로 owner
     * grabBase 를 주입한다 — body/first-select grab([grab], band grabBase)과 대비되는 handle-grab 불변식.
     *
     * 활성(호출 카운트) 위에 **값 oracle** 을 얹는다: 마지막 프레임 total-delta 가 grab 대비 pixel 변위의
     * [CoordinateSystem.pixelToEMU] 와 정합함을 봉인한다. owner 를 page-index≥1 에 둔 이유는 grab seed 를
     * content-global 대신 owner page-local(owner cumulativeTop 누락)로 seed 하는 회귀가 이 fixture 에서만
     * total-delta 를 owner cumulativeTop 만큼 오염시켜 RED 이기 때문이다 (page0 은 cumulativeTop=0 이라 마스킹).
     * content-global total-delta 는 원점 상쇄로 band-index 불변이므로 기대값은 순수 pixel 변위다.
     */
    @Test
    fun `resize handle grab on owner page-index 1 total delta matches pixelToEMU`() = runTest {
        val shape = shapeAt(200_000, 200_000, 1_200_000, 1_200_000)
        val document = twoPageDoc(shape, ownerIndex = 1)   // owner = page1 (cumulativeTop>0).
        documentFlow.value = document
        val ctx = grabContext(document, backgroundScope)
        ctx.selectShape(shape.id)

        // owner=page1 band content pixel (owner cumulativeTop>0 이라 seed cumulativeTop 누락 회귀 RED).
        val baseY = page0HeightPx + 300f
        val down = PointPx(500f, baseY)
        val frames = listOf(down, PointPx(560f, baseY + 60f), PointPx(640f, baseY + 140f))
        ctx.grabHandleOwner(
            document, shape.id, ownerPageId = document.pages[1].id, downPx = down,
            handle = HandlePosition.BOTTOM_RIGHT
        )
        frames.forEach { ctx.drag(document, it) }

        verify(exactly = frames.size) { ctx.shapeSpy.resize(HandlePosition.BOTTOM_RIGHT, any(), any()) }
        // 마지막 프레임 total-delta = grab 대비 pixel 변위의 pixelToEMU (cumulativeTop 상쇄, band-index 불변).
        val expectedDx = CoordinateSystem.pixelToEMU(640f - 500f, dpi)
        val expectedDy = CoordinateSystem.pixelToEMU((baseY + 140f) - baseY, dpi)
        val tol = 24_000L
        assertThat(kotlin.math.abs(ctx.resizeDeltaX.last() - expectedDx)).isAtMost(tol)
        assertThat(kotlin.math.abs(ctx.resizeDeltaY.last() - expectedDy)).isAtMost(tol)
    }

    /**
     * modality (ii) rotate owner≠band: owner=page1 shape 의 rotation handle 이 owner 위쪽 band(page0)로
     * 돌출한 상태에서 grab. down content-pixel 은 page0 band 에 물리적으로 놓이나(page-out 핸들 = 버그 Y),
     * 실 [resolveSelfHandle] 은 핸들 grab 의 `grabBase.pageId` 를 **owner(page1)** 로 seed 한다
     * (`GrabBase(ownerPageId, ownerLocal)`, ownerPageId = [ElementTransformController.ephemeralOwnerPageId]).
     * 즉 핸들 grab 의 grabBase 는 band 가 아니라 owner 다 — [executeElementGrab] 의 grab seed·rotation
     * center owner 소스가 이 단일 grabBase 로 통일된다(SSoT).
     *
     * **활성 oracle**: `rotationCenter` 가 non-null seed 되어야만 매 프레임 rotate 호출된다 —
     * grabBase owner pageId 로 [ElementTransformController.rotationCenter] 를 승격하지 못하면 seed 실패
     * (rotate 0회)로 RED (seed 경로 존재만 봉인).
     *
     * **값 oracle (승격 원점 판별)**: `pageLocalToContentGlobalEMU` 는 어느 유효 page 로도 non-null 을
     * 반환하므로 활성 카운트만으로는 승격 원점을 구분하지 못한다. 따라서 seed 된 `rotationCenter.y` 가
     * owner pageId(page1) cumulativeTop 기준 content-global(page0 높이 A4 만큼 앞섬)임을 값으로 단언한다 —
     * rotation center 를 owner cumulativeTop 없이(drop 또는 first-page document.pages[0] 승격) 승격하는
     * 회귀는 Y < page0 높이라 RED.
     */
    @Test
    fun `rotate on owner not band page seeds rotationCenter on owner page and invokes rotate`() = runTest {
        val shape = shapeAt(200_000, 200_000, 1_200_000, 1_200_000)
        val document = twoPageDoc(shape, ownerIndex = 1)   // owner = page1.
        documentFlow.value = document
        val ctx = grabContext(document, backgroundScope)
        ctx.selectShape(shape.id)

        // down content-pixel 은 page0 band 에 놓이나(owner=page1 위쪽 돌출 = page-out 핸들), 핸들 grab 은
        // resolveSelfHandle 과 동형으로 grabBase.pageId = owner(page1) 를 seed 한다. rotation center 주위를
        // 도는 궤적 — 각도 frame-delta 비영.
        val down = PointPx(700f, 200f)
        // page-out 전제 봉인: down 은 물리적으로 owner(page1) 밖 band(page0)에 놓인다(owner≠band). 좌표/page
        // 높이 변경으로 down 이 owner band 안으로 들어와 owner=band 로 붕괴하면 값-oracle(Y>page0 높이)이 조용히
        // GREEN 이 되므로, 실 band pageId 가 owner 와 다름을 여기서 못박는다.
        val downBand = viewportManager.contentPixelToPageLocalEMU(document, down.x, down.y, dpi)
        assertThat(downBand).isNotNull()
        assertThat(downBand!!.pageId).isNotEqualTo(document.pages[1].id)
        val frames = listOf(down, PointPx(760f, 300f), PointPx(700f, 400f))
        ctx.grabHandleOwner(
            document, shape.id, ownerPageId = document.pages[1].id, downPx = down,
            handle = HandlePosition.ROTATION
        )
        frames.forEach { ctx.drag(document, it) }

        // 활성: seed 경로 존재 → 매 프레임 rotate.
        verify(exactly = frames.size) { ctx.shapeSpy.rotate(any()) }
        // 값 판별: rotationCenter 가 owner(page1) cumulativeTop 기준 → content-global Y 가 page0 높이(A4)만큼
        //   앞섬. owner cumulativeTop 누락 승격(drop 또는 first-page 승격) 회귀면 Y < page0 높이 → RED.
        val page0HeightGlobalEmu = CoordinateSystem.pixelToEMU(page0HeightPx, dpi)
        assertThat(ctx.rotationCenter).isNotNull()
        assertThat(ctx.rotationCenter!!.y).isGreaterThan(page0HeightGlobalEmu)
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
        ctx.grab(document, shape.id, pageId = document.pages[0].id, downPx = down)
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
        ctx.grab(document, shape.id, pageId = document.pages[1].id, downPx = down)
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
        val resizeDeltaX = mutableListOf<Long>()
        val resizeDeltaY = mutableListOf<Long>()

        /** grab 이 seed 한 회전 중심 content-global 앵커 (owner-pageId 승격 값-oracle 관찰용). */
        val rotationCenter: PointEMU? get() = session.rotationCenter

        fun selectShape(id: ElementId) = shapeSpy.select(id)

        fun grab(
            document: Document,
            elementId: ElementId,
            pageId: PageId,
            downPx: PointPx,
            handle: HandlePosition? = null
        ) {
            // 실 band-resolution 구동 — 손 산식 복제(cumulativeTop 감산) 대신 실 resolver 로 band-local
            // seed 를 얻는다. IDENTITY transform 이라 origin pivot 항 0 (resolver default).
            val resolved = viewportManager.contentPixelToPageLocalEMU(
                document = document,
                contentX = downPx.x,
                contentY = downPx.y,
                dpi = dpi
            )
            // 의도한 band 를 실 resolver 가 산출하는지 봉인 — banding(cumulativeTop 감산) 산식 회귀 시 RED.
            assertThat(resolved).isNotNull()
            assertThat(resolved!!.pageId).isEqualTo(pageId)
            val hit = HitTarget.Element(elementId, handle, GrabBase(resolved.pageId, resolved.point))
            executeElementGrab(hit, set, session, { document }, viewportManager, dpi)
        }

        /**
         * 핸들 grab 을 실 [resolveSelfHandle] 산출과 동형으로 구동한다 — grabBase.pageId 를 band 가 아니라
         * **owner** 로 seed 한다(`GrabBase(ownerPageId, ownerLocal)`). owner-local down 은 실
         * [ViewportManagerImpl.contentPixelToOwnerPageLocalEMU](unclamped, page-out 허용)로 사상한다.
         * body/first-select grab([grab])과 달리 핸들 grab 은 owner pageId 를 grabBase 에 실으므로,
         * [executeElementGrab] 의 grab seed·rotation center owner 소스가 이 단일 owner grabBase 로 통일된다.
         */
        fun grabHandleOwner(
            document: Document,
            elementId: ElementId,
            ownerPageId: PageId,
            downPx: PointPx,
            handle: HandlePosition
        ) {
            val ownerLocal = viewportManager.contentPixelToOwnerPageLocalEMU(
                document = document,
                contentX = downPx.x,
                contentY = downPx.y,
                ownerPageId = ownerPageId,
                dpi = dpi
            )
            assertThat(ownerLocal).isNotNull()
            // 주입 owner grabBase 를 실 production owner-identity SSoT(select 가 seed 한 ephemeralOwnerPageId,
            // resolveSelfHandle:649 가 읽는 값)에 anchoring — select 의 owner seeding 회귀 시 fixture 가 조용히
            // ownerPageId 를 통과하지 않고 RED (sibling grab 의 band-identity 봉인과 대칭).
            assertThat(shapeSpy.ephemeralOwnerPageId.value).isEqualTo(ownerPageId)
            val hit = HitTarget.Element(elementId, handle, GrabBase(ownerPageId, ownerLocal!!))
            executeElementGrab(hit, set, session, { document }, viewportManager, dpi)
        }

        fun drag(document: Document, pos: PointPx) {
            executeElementDrag(
                documentProvider = { document },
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
        // move / resize Δ 캡처 (real 산식 유지 — spyk default callOriginal).
        every { shapeSpy.move(capture(ctx.moveDeltaX), capture(ctx.moveDeltaY)) } answers { callOriginal() }
        every {
            shapeSpy.resize(any(), capture(ctx.resizeDeltaX), capture(ctx.resizeDeltaY))
        } answers { callOriginal() }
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

    /**
     * 이종 크기(A4·A5) 두 [PermanentPage] fixture. 누적 세로 extent 는 두 permanent page 의 sum 이다.
     * band-crossing 은 permanent↔permanent 경계만 다루며 [PermanentPage.ephemeralPageIds] = emptyList
     * (EphemeralPage band 미포함) — ephemeral band 누적 높이 경로는 본 통합 가드의 대상이 아니다.
     */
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
