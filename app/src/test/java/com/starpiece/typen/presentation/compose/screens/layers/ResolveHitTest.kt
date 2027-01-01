package com.starpiece.typen.presentation.compose.screens.layers

import com.starpiece.typen.document.Emu
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.element.ElementControllerSet
import com.starpiece.typen.application.viewmodel.element.ElementTransformController
import com.starpiece.typen.application.viewmodel.element.ImageElementRebuilder
import com.starpiece.typen.application.viewmodel.element.ShapeElementRebuilder
import com.starpiece.typen.document.Px
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.model.FlowRange
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.viewport.TransformState
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.HandlePosition
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.core.rendering.InputCoordinateResolver
import com.starpiece.typen.core.rendering.PageLocalHit
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.domain.editor.SelectionEdge
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import androidx.compose.ui.geometry.Offset
import com.starpiece.typen.presentation.compose.screens.input.InputHitResolver
import com.starpiece.typen.presentation.compose.screens.input.testHitMetrics
import com.starpiece.typen.presentation.compose.screens.input.testMapping
import com.starpiece.typen.presentation.compose.screens.model.PageAnchoredPoint
import com.starpiece.typen.presentation.compose.screens.model.SelectionHandleAnchors
import com.starpiece.typen.presentation.gesture.GrabBase
import com.starpiece.typen.presentation.gesture.HitTarget
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry
import com.starpiece.typen.platform.logging.api.NoOpLogger
import com.starpiece.typen.viewport.ScreenPxProvider

/**
 * [InputHitResolver.resolveHit] 단위 테스트 — down 시점 [HitTarget] 산출 + select 부작용 0 검증.
 *
 * # 검증 영역
 *
 * - **page miss** → [HitTarget.Empty].
 * - **body hit** → [HitTarget.Element] (grabbedHandle null) + **선택 부작용 0** (resolve 의 select
 *   람다 미실행 → controller selectedId 가 null 로 유지).
 * - **element miss (page hit)** → 선택 존재 시 [HitTarget.TextWithElementSelected] (element 해제 +
 *   텍스트 처분 대상, D18) / 선택 없음 시 [HitTarget.Text] (cursor 배치 가능 영역).
 * - **elementControllers null** → page hit 여부로만 Text / Empty.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ResolveHitTest : BaseTest() {

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var documentFlow: MutableStateFlow<Document>
    private lateinit var resolver: InputCoordinateResolver
    private val pageId: PageId = PageId.generate()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        editorViewModel = mockk(relaxed = true)
        documentFlow = MutableStateFlow(documentWith(emptyList()))
        every { editorViewModel.document } returns documentFlow.asStateFlow()
        resolver = mockk(relaxed = true)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun shapeController(scope: kotlinx.coroutines.CoroutineScope) =
        ElementTransformController(editorViewModel, ShapeElementRebuilder(), ShapeElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), scope)

    private fun imageController(scope: kotlinx.coroutines.CoroutineScope) =
        ElementTransformController(editorViewModel, ImageElementRebuilder(), ImageElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), scope)

    private fun stubResolver(hit: PageLocalHit?) {
        every {
            resolver.screenPixelToPageLocalEMU(any(), any(), any(), any(), any(), any(), any())
        } returns hit
        // page-agnostic 핸들 grab 경로(resolveSelfHandle)는 owner-page-local unclamped 사상을 쓴다.
        // owner==band(단일 page) 최빈 케이스에서 owner-local 은 page-local 과 ≤1 EMU 동치이므로
        // hit.point 로 스텁한다. page-out 확장 케이스는 개별 테스트에서 이 스텁을 override 한다.
        every {
            resolver.screenPixelToOwnerPageLocalEMU(
                any(), any(), any(), any(), any(), any(), any(), any()
            )
        } returns hit?.point
    }

    private fun resolve(
        controllers: ElementControllerSet?,
        scale: Float = 1f,
        hitRadiusPx: Float = 24f,
        rotationOffsetPx: Float = 40f
    ): HitTarget = InputHitResolver(
        mapping = testMapping({ documentFlow.value }, resolver, 160f, { TransformState.IDENTITY.copy(scale = scale) }),
        elementControllers = controllers,
        lasso = null,
        anchorsProvider = { null },
        metrics = testHitMetrics(
            elementHandleHitRadiusPx = hitRadiusPx,
            elementRotationHandleOffsetPx = rotationOffsetPx
        )
    ).resolveHit(PointPx(Px(100f), Px(100f)))

    // ========================================
    // G19 — step1.5 텍스트 선택 핸들 판정
    // ========================================

    private val startAnchorEmu = PointEMU(Emu(1_000L), Emu(2_000L))
    private val endAnchorEmu = PointEMU(Emu(3_000L), Emu(4_000L))

    private fun handleAnchors(
        start: PointEMU = startAnchorEmu,
        end: PointEMU = endAnchorEmu
    ) = SelectionHandleAnchors(
        start = PageAnchoredPoint(pageId, start),
        end = PageAnchoredPoint(pageId, end),
        startFocusRef = PageAnchoredPoint(pageId, start),
        endFocusRef = PageAnchoredPoint(pageId, end)
    )

    /**
     * G19 전용 resolver — `pageLocalEmuToScreenPx`(pageId 오버로드)만 anchor → 화면 px 표로 답하고
     * (표에 없거나 null 이면 owner page 미발견 모사) 나머지 멤버는 mockk [resolver] 에 위임한다.
     *
     * mockk 로 스텁하지 않는 이유(실측): 반환형이 value class(`Offset?`)인 함수를 `every {}` 로
     * 기록하는 순간 mockk 1.13.8 이 boxed 값 산출(`ValueClassSupport.getBoxedValue`)과 자기 자신의
     * `Offset.unbox-impl` 가로채기 사이에서 무한 재귀해(jstack 1,000+ 프레임 동일 반복) heap 을
     * 소진한다 — 그 스텁이 있던 4 leg 가 단독 실행에서도 hang 했다. 반환값이 value class 인 멤버는
     * 손으로 쓴 위임 fake 로만 대체한다.
     */
    private class HandleScreenPxResolver(
        private val delegate: InputCoordinateResolver,
        private val screenPxByAnchor: Map<PointEMU, Offset?>
    ) : InputCoordinateResolver by delegate {
        override fun pageLocalEmuToScreenPx(
            document: Document,
            pageId: PageId,
            anchor: PointEMU,
            dpi: Float,
            transformStateProvider: () -> TransformState,
            transformOriginScreenXProvider: ScreenPxProvider,
            transformOriginScreenYProvider: ScreenPxProvider
        ): Offset? = screenPxByAnchor[anchor]
    }

    private fun resolveWithHandle(
        downPosition: PointPx,
        anchorsProvider: () -> SelectionHandleAnchors?,
        screenPxByAnchor: Map<PointEMU, Offset?> = emptyMap(),
        sizePx: Float = 25f,
        hitRadiusPx: Float = 24f,
        controllers: ElementControllerSet? = null
    ): HitTarget = InputHitResolver(
        mapping = testMapping({ documentFlow.value }, HandleScreenPxResolver(resolver, screenPxByAnchor), 160f),
        elementControllers = controllers,
        lasso = null,
        anchorsProvider = anchorsProvider,
        metrics = testHitMetrics(
            elementHandleHitRadiusPx = 24f,
            elementRotationHandleOffsetPx = 40f,
            selectionHandleSizePx = sizePx,
            selectionHandleHitRadiusPx = hitRadiusPx
        )
    ).resolveHit(downPosition)

    @Test
    fun `resolveHit — 텍스트 핸들 반경 안 down 시 SelectionHandle(End) (G19)`() = runTest {
        stubResolver(null)
        // End anchor 화면 px (100,100), size 25 → 원 중심 (112.5,112.5)(half=12.5, End=+half,+half).
        val result = resolveWithHandle(
            downPosition = PointPx(Px(112f), Px(112f)),
            anchorsProvider = { handleAnchors() },
            screenPxByAnchor = mapOf(endAnchorEmu to Offset(100f, 100f), startAnchorEmu to null)
        )

        assertEquals(HitTarget.SelectionHandle(SelectionEdge.End), result)
    }

    @Test
    fun `resolveHit — 텍스트 핸들 반경 밖 down 시 Text 로 fall-through (G19)`() = runTest {
        stubResolver(PageLocalHit(pageId, PointEMU(Emu(500), Emu(500))))

        // 원 중심(112.5,112.5) 로부터 거리 = sqrt(27.5^2+12.5^2) ≈ 30.2 > 24(hitRadius) → miss.
        val result = resolveWithHandle(
            downPosition = PointPx(Px(140f), Px(100f)),
            anchorsProvider = { handleAnchors() },
            screenPxByAnchor = mapOf(endAnchorEmu to Offset(100f, 100f), startAnchorEmu to null)
        )

        assertEquals(HitTarget.Text, result)
    }

    @Test
    fun `resolveHit — 시작·끝 핸들 동률이면 End 를 택한다 (G19 tie-break)`() = runTest {
        stubResolver(null)
        // 두 anchor 를 같은 화면 px 로 스텁 — Start 중심 (87.5,112.5), End 중심 (112.5,112.5).
        // down (100,112.5) 은 두 중심으로부터 정확히 12.5 로 동률.
        val result = resolveWithHandle(
            downPosition = PointPx(Px(100f), Px(112.5f)),
            anchorsProvider = { handleAnchors() },
            screenPxByAnchor = mapOf(startAnchorEmu to Offset(100f, 100f), endAnchorEmu to Offset(100f, 100f))
        )

        assertEquals(HitTarget.SelectionHandle(SelectionEdge.End), result)
    }

    @Test
    fun `resolveHit — anchorsProvider null 이면 핸들 판정을 건너뛰고 기존 경로로 진행 (G19)`() = runTest {
        stubResolver(PageLocalHit(pageId, PointEMU(Emu(500), Emu(500))))

        val result = resolveWithHandle(
            downPosition = PointPx(Px(112f), Px(112f)),
            anchorsProvider = { null }
        )

        assertEquals(HitTarget.Text, result)
    }

    @Test
    fun `resolveHit — element 핸들과 텍스트 핸들이 겹쳐도 element 핸들이 우선(step1) (G19)`() = runTest {
        // 선택 shape 의 BOTTOM_RIGHT 핸들 down — 기존 TC-InPage-Shape 와 동일 설정에 anchorsProvider
        // 를 non-null 로 추가해도 step1(element 핸들)이 앞서 결과가 Element 로 유지됨을 봉인한다.
        val shape = shapeAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(shape))
        val handlePoint = PointEMU(Emu(1_000_000), Emu(1_000_000)) // BOTTOM_RIGHT
        stubResolver(PageLocalHit(pageId, handlePoint))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        sc.select(shape.id)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> shape })

        val result = resolveWithHandle(
            downPosition = PointPx(Px(100f), Px(100f)),
            anchorsProvider = { handleAnchors() },
            screenPxByAnchor = mapOf(endAnchorEmu to Offset(0f, 0f), startAnchorEmu to Offset(0f, 0f)),
            controllers = set
        )

        assertTrue(result is HitTarget.Element)
        assertEquals(HandlePosition.BOTTOM_RIGHT, (result as HitTarget.Element).grabbedHandle)
    }

    @Test
    fun `resolveHit — page miss 시 Empty`() = runTest {
        stubResolver(null)
        val set = ElementControllerSet(
            shapeController(backgroundScope),
            imageController(backgroundScope),
            hitTestOverlay = { _, _, _ -> null }
        )

        assertEquals(HitTarget.Empty, resolve(set))
    }

    @Test
    fun `resolveHit — body hit 시 Element(grabbedHandle null) + select 부작용 0`() = runTest {
        val shape = shapeAt(0, 0, 1000, 1000, zOrder = 0)
        documentFlow.value = documentWith(listOf(shape))
        stubResolver(PageLocalHit(pageId, PointEMU(Emu(500), Emu(500))))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> shape })

        val result = resolve(set)

        assertTrue(result is HitTarget.Element)
        val element = result as HitTarget.Element
        assertEquals(shape.id, element.elementId)
        assertNull(element.grabbedHandle)
        assertEquals(pageId, element.grabBase.pageId)
        assertEquals(PointEMU(Emu(500), Emu(500)), element.grabBase.point)
        // select 부작용 0 — resolveHit 은 resolve 의 hit 만 사용하고 select 람다를 실행하지 않는다.
        assertNull(sc.selectedId.value)
        assertNull(ic.selectedId.value)
    }

    @Test
    fun `resolveHit — element miss (page hit) 시 Text`() = runTest {
        stubResolver(PageLocalHit(pageId, PointEMU(Emu(500), Emu(500))))
        val set = ElementControllerSet(
            shapeController(backgroundScope),
            imageController(backgroundScope),
            hitTestOverlay = { _, _, _ -> null }
        )

        assertEquals(HitTarget.Text, resolve(set))
    }

    @Test
    fun `resolveHit — elementControllers null + page hit 시 Text`() = runTest {
        stubResolver(PageLocalHit(pageId, PointEMU(Emu(500), Emu(500))))

        assertEquals(HitTarget.Text, resolve(null))
    }

    @Test
    fun `resolveHit — elementControllers null + page miss 시 Empty`() = runTest {
        stubResolver(null)

        assertEquals(HitTarget.Empty, resolve(null))
    }

    // ========================================
    // handle 반경 화면 상수 zoom 역보정 (C-2: 고배율 하한 폐기)
    // ========================================

    @Test
    fun `resolveHit — 저배율(scale 0_5)·표준배율(scale 1) 모두 24dp 반경 화면 상수로 hit (구 TC-F3b)`() = runTest {
        // BOTTOM_RIGHT handle (1000000,1000000) 로부터 거리 120000 인 점.
        //   scale 1 반경 137,160(24dp) 안 → hit. scale 0.5 반경 274,320(24dp/0.5) 안 → hit.
        //   두 zoom 모두 hit — 화면 상수 계약(AC2)상 반경이 배율에 반비례해 화면에서는 항상 24dp.
        val shape = shapeAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(shape))
        val handlePoint = PointEMU(Emu((1_000_000 - 120_000).toLong()), Emu(1_000_000))
        stubResolver(PageLocalHit(pageId, handlePoint))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        sc.select(shape.id)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> shape })

        // scale 1: 반경 137,160 → handle hit(grabbedHandle = BOTTOM_RIGHT).
        val atScale1 = resolve(set, scale = 1f)
        assertTrue(atScale1 is HitTarget.Element)
        assertEquals(HandlePosition.BOTTOM_RIGHT, (atScale1 as HitTarget.Element).grabbedHandle)

        // scale 0.5: 반경 274,320 → handle hit(grabbedHandle = BOTTOM_RIGHT).
        val atScale05 = resolve(set, scale = 0.5f)
        assertTrue(atScale05 is HitTarget.Element)
        val hit = atScale05 as HitTarget.Element
        assertEquals(shape.id, hit.elementId)
        assertEquals(HandlePosition.BOTTOM_RIGHT, hit.grabbedHandle)
    }

    @Test
    fun `resolveHit — 고배율(scale 2_0)에서는 24dp 반경이 EMU 로 작아져 miss (구 R7, C-2 하한 폐기)`() = runTest {
        // BOTTOM_RIGHT handle 로부터 거리 70000 인 점.
        //   scale 2 의 반경 68,580(24dp/2) 밖 → miss. 고배율일수록 화면 24dp 를 유지하려면 EMU 반경은
        //   작아지는 것이 옳다 — 하한(coerceAtLeast)을 두지 않는다(C-2).
        val shape = shapeAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(shape))
        val handlePoint = PointEMU(Emu((1_000_000 - 70_000).toLong()), Emu(1_000_000))
        stubResolver(PageLocalHit(pageId, handlePoint))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        sc.select(shape.id)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> shape })

        // scale 2: 반경 68,580 밖 → handle miss, body 로 fallthrough(grabbedHandle null).
        val result = resolve(set, scale = 2f)

        assertTrue(result is HitTarget.Element)
        assertNull((result as HitTarget.Element).grabbedHandle)
    }

    @Test
    fun `resolveHit — 이미지 저배율·표준배율 handle 반경 화면 상수 동형 적용 (구 TC-F3b image)`() = runTest {
        // imageController.findHandleAt 경로에도 동일 handleRadius 가 주입됨을 명시 봉인.
        // shape 대조 leg 와 동일 거리/배율 구성 — image element 만 교체.
        val image = imageAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(image))
        val handlePoint = PointEMU(Emu((1_000_000 - 120_000).toLong()), Emu(1_000_000))
        stubResolver(PageLocalHit(pageId, handlePoint))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        ic.select(image.id)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> image })

        // scale 1: 반경 137,160 → image handle hit(BOTTOM_RIGHT).
        val atScale1 = resolve(set, scale = 1f)
        assertTrue(atScale1 is HitTarget.Element)
        assertEquals(HandlePosition.BOTTOM_RIGHT, (atScale1 as HitTarget.Element).grabbedHandle)

        // scale 0.5: 반경 274,320 → image handle hit(BOTTOM_RIGHT).
        val atScale05 = resolve(set, scale = 0.5f)
        assertTrue(atScale05 is HitTarget.Element)
        val hit = atScale05 as HitTarget.Element
        assertEquals(image.id, hit.elementId)
        assertEquals(HandlePosition.BOTTOM_RIGHT, hit.grabbedHandle)
    }

    // ========================================
    // 핸들 hit 반경·회전 오프셋 화면 상수화 (G5·G6·G7, AC2·AC3)
    //
    // 세 가드는 각각 여러 배율·거리 leg 으로 계약을 덮는데, 한 @Test 안에 순차 leg 으로 묶으면
    // JUnit 이 **첫 실패에서 중단** 해 나머지 leg 의 전환(RED→GREEN)이 개별 관측되지 않는다.
    // 그래서 leg 마다 @Test 를 분리하고, 각 leg 이 자기 stub 을 명시해 앞 leg 의 stub 을 물려받는
    // 순서 의존도 끊는다 — 어느 leg 이 무너져도 그 leg 만 RED 로 지목된다.
    // ========================================

    /** G5 공통 픽스처 — 선택된 이미지 1개. page-local 사상은 null 이라 핸들은 owner-local 로만 판정된다. */
    private fun rotationCenterFixture(scope: kotlinx.coroutines.CoroutineScope): ElementControllerSet {
        val image = imageAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(image))
        stubResolver(null)
        val sc = shapeController(scope)
        val ic = imageController(scope)
        ic.select(image.id)
        return ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> null })
    }

    /** G6 공통 픽스처 — 선택된 도형 1개(bounds 0..1,000,000, BOTTOM_RIGHT = (1,000,000, 1,000,000)). */
    private fun selectedShapeFixture(scope: kotlinx.coroutines.CoroutineScope): ElementControllerSet {
        val shape = shapeAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(shape))
        val sc = shapeController(scope)
        val ic = imageController(scope)
        sc.select(shape.id)
        return ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> shape })
    }

    /** G7 공통 픽스처 — 선택된 이미지 1개(G6 와 동형 bounds·핸들 배치, image 축 동형 확인용). */
    private fun selectedImageFixture(scope: kotlinx.coroutines.CoroutineScope): ElementControllerSet {
        val image = imageAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(image))
        val sc = shapeController(scope)
        val ic = imageController(scope)
        ic.select(image.id)
        return ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> image })
    }

    /** BOTTOM_RIGHT 핸들(1,000,000, 1,000,000)에서 X 축으로 [distanceEmu] 만큼 떨어진 질의점을 주입한다. */
    private fun stubDistanceFromBottomRight(distanceEmu: Long) {
        stubResolver(PageLocalHit(pageId, PointEMU(Emu(1_000_000 - distanceEmu), Emu(1_000_000))))
    }

    // G5 — 회전 핸들 정중앙 tap 은 전 zoom 에서 ROTATION (AC3 불변식의 영구 오라클).
    //   오프셋 40dp·반경 24dp 를 dpi 160 에서 EMU 화한 정중앙 질의점 — 어느 배율에서도 TOP_CENTER
    //   거리(= 오프셋)가 반경보다 크고 ROTATION 거리는 0 이라 항상 ROTATION 이어야 한다.
    //   불변식 40 ≥ 24 + 8(dp)이 무너지면 이 세 leg 이 배율별로 따로 RED 가 된다.

    @Test
    fun `resolveHit — 회전 핸들 정중앙 tap 은 scale 0_25 에서 ROTATION (G5-1, AC3)`() = runTest {
        // 오프셋 914,400 EMU(40dp/0.25) · 반경 548,640 EMU(24dp/0.25).
        val set = rotationCenterFixture(backgroundScope)
        stubOwnerLocal(PointEMU(Emu(500_000), Emu(-914_400)))

        val hit = resolve(set, scale = 0.25f) as HitTarget.Element

        assertEquals(HandlePosition.ROTATION, hit.grabbedHandle)
    }

    @Test
    fun `resolveHit — 회전 핸들 정중앙 tap 은 scale 1 에서 ROTATION (G5-2, AC3)`() = runTest {
        // 오프셋 228,600 EMU(40dp) · 반경 137,160 EMU(24dp).
        val set = rotationCenterFixture(backgroundScope)
        stubOwnerLocal(PointEMU(Emu(500_000), Emu(-228_600)))

        val hit = resolve(set, scale = 1f) as HitTarget.Element

        assertEquals(HandlePosition.ROTATION, hit.grabbedHandle)
    }

    @Test
    fun `resolveHit — 회전 핸들 정중앙 tap 은 scale 4 에서 ROTATION (G5-3, AC3)`() = runTest {
        // 오프셋 57,150 EMU(40dp/4) · 반경 34,290 EMU(24dp/4).
        val set = rotationCenterFixture(backgroundScope)
        stubOwnerLocal(PointEMU(Emu(500_000), Emu(-57_150)))

        val hit = resolve(set, scale = 4f) as HitTarget.Element

        assertEquals(HandlePosition.ROTATION, hit.grabbedHandle)
    }

    // G6 — element(도형) 핸들 hit 반경이 화면 상수임을 HIT/MISS 대칭 4 leg 으로 봉인한다(AC2).
    //   반경 EMU = 24dp ÷ scale 이므로, 같은 화면 거리는 어느 배율에서도 같은 판정을 내야 한다.

    @Test
    fun `resolveHit — 도형 핸들 거리 120,000 @ scale 1 은 HIT (G6-1, AC2)`() = runTest {
        // 반경 137,160(24dp @ scale 1) > 거리 120,000 → HIT.
        val set = selectedShapeFixture(backgroundScope)
        stubDistanceFromBottomRight(120_000)

        val hit = resolve(set, scale = 1f) as HitTarget.Element

        assertEquals(HandlePosition.BOTTOM_RIGHT, hit.grabbedHandle)
    }

    @Test
    fun `resolveHit — 도형 핸들 거리 200,000 @ scale 0_5 은 HIT (G6-2, AC2 저배율 확대)`() = runTest {
        // 반경 274,320(24dp/0.5) > 거리 200,000 → HIT. 저배율에서 EMU 반경이 커져야 화면 크기가 같다.
        val set = selectedShapeFixture(backgroundScope)
        stubDistanceFromBottomRight(200_000)

        val hit = resolve(set, scale = 0.5f) as HitTarget.Element

        assertEquals(HandlePosition.BOTTOM_RIGHT, hit.grabbedHandle)
    }

    @Test
    fun `resolveHit — 도형 핸들 거리 200,000 @ scale 1 은 MISS (G6-3, 반경 무한 확대 안전 대조)`() = runTest {
        // 반경 137,160(24dp @ scale 1) < 거리 200,000 → MISS. G6-2 와 같은 거리를 배율만 바꿔 대조하되,
        //   stub 은 이 leg 이 직접 세운다(앞 leg 의 stub 재사용 금지 — 순서 의존 차단).
        val set = selectedShapeFixture(backgroundScope)
        stubDistanceFromBottomRight(200_000)

        val hit = resolve(set, scale = 1f) as HitTarget.Element

        assertNull(hit.grabbedHandle)
    }

    @Test
    fun `resolveHit — 도형 핸들 거리 70,000 @ scale 2 는 MISS (G6-4, C-2 고배율 하한 폐기)`() = runTest {
        // 반경 68,580(24dp/2) < 거리 70,000 → MISS. 구 코드의 고배율 하한(coerceAtLeast 91,440)이
        //   살아 있으면 91,440 > 70,000 이라 HIT 가 되어 이 leg 만 RED 가 된다 — C-2 의 전용 오라클.
        val set = selectedShapeFixture(backgroundScope)
        stubDistanceFromBottomRight(70_000)

        val hit = resolve(set, scale = 2f) as HitTarget.Element

        assertNull(hit.grabbedHandle)
    }

    // G7 — image 축 동형(AC2). controller 종류가 달라도 같은 반경 계약을 따른다.

    @Test
    fun `resolveHit — 이미지 핸들 거리 120,000 @ scale 1 은 HIT (G7-1, AC2 image 동형)`() = runTest {
        val set = selectedImageFixture(backgroundScope)
        stubDistanceFromBottomRight(120_000)

        val hit = resolve(set, scale = 1f) as HitTarget.Element

        assertEquals(HandlePosition.BOTTOM_RIGHT, hit.grabbedHandle)
    }

    @Test
    fun `resolveHit — 이미지 핸들 거리 70,000 @ scale 2 는 MISS (G7-2, C-2 image 동형)`() = runTest {
        val set = selectedImageFixture(backgroundScope)
        stubDistanceFromBottomRight(70_000)

        val hit = resolve(set, scale = 2f) as HitTarget.Element

        assertNull(hit.grabbedHandle)
    }

    // ========================================
    // D1 빈 영역 탭 라우팅 (TC-F2a / TC-F2c / R6)
    // ========================================

    @Test
    fun `resolveHit — 선택 존재 + element 밖 빈 영역 tap 시 TextWithElementSelected (TC-F2a, D18)`() = runTest {
        // 선택된 shape 가 있고 탭점이 element body 밖(self-hit containsBody false + hitTestOverlay
        //   null)이면 element 해제 + 텍스트 처분 대상 → TextWithElementSelected(엔진 Timeout 시
        //   [ElementDeselect, TextLongPress], PointerUp 시 Deselect).
        val shape = shapeAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(shape))
        // 탭점(1500000,1500000) — bounds(0,0~1000000,1000000) 밖 → containsBody false,
        //   모든 handle 반경 밖, hitTestOverlay null → step5 TextWithElementSelected.
        stubResolver(PageLocalHit(pageId, PointEMU(Emu(1_500_000), Emu(1_500_000))))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        sc.select(shape.id)
        // body miss — hitTestOverlay null. handle 도 miss(탭점이 handle 반경 밖).
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> null })

        assertEquals(HitTarget.TextWithElementSelected, resolve(set))
    }

    @Test
    fun `resolveHit — 이미지 선택 존재 + element 밖 빈 영역 tap 시 TextWithElementSelected (TC-F2a, image 동형, D18)`() = runTest {
        // image 만 선택돼도 OR 판정으로 element 밖 빈 영역 탭은 TextWithElementSelected(shape 와 동형).
        stubResolver(PageLocalHit(pageId, PointEMU(Emu(1_500_000), Emu(1_500_000))))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        val image = imageAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(image))
        ic.select(image.id)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> null })

        assertEquals(HitTarget.TextWithElementSelected, resolve(set))
    }

    @Test
    fun `resolveHit — 선택 없음 + element miss 시 Text(기존 cursor 경로) (TC-F2c R6)`() = runTest {
        // 선택이 전혀 없으면(둘 다 null) 빈 영역 탭은 텍스트 커서 배치 영역 → Text(회귀 0).
        stubResolver(PageLocalHit(pageId, PointEMU(Emu(500), Emu(500))))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> null })

        assertEquals(HitTarget.Text, resolve(set))
    }

    // ========================================
    // step3.5 self-hit (선택 element 재-grab page-agnostic body 판정)
    // ========================================

    @Test
    fun `resolveHit — 선택 shape body self-hit 시 Element(grabbedHandle null, grabBase owner page)`() = runTest {
        // 선택된 shape 본체 안 down → self-hit(page-agnostic containsBody) → Element(body grab).
        //   hitTestOverlay 가 null 을 반환해도(page-keyed miss) self-hit 가 우선 산출하여 면역.
        val shape = shapeAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(shape))
        // 중심점(500000,500000) — bounds 내부 + 모든 handle 반경 밖.
        stubResolver(PageLocalHit(pageId, PointEMU(Emu(500_000), Emu(500_000))))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        sc.select(shape.id)
        // page-keyed resolve miss(hitTestOverlay null) 라도 self-hit 가 우선.
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> null })

        val result = resolve(set)

        assertTrue(result is HitTarget.Element)
        val element = result as HitTarget.Element
        assertEquals(shape.id, element.elementId)
        assertNull(element.grabbedHandle)
        // grabBase.pageId = owner page(findOwnerPageId) — owner=band 최빈 케이스라 pageId 와 동일.
        assertEquals(pageId, element.grabBase.pageId)
        assertEquals(PointEMU(Emu(500_000), Emu(500_000)), element.grabBase.point)
    }

    @Test
    fun `resolveHit — 선택 image body self-hit 시 Element(grabbedHandle null, grabBase owner page)`() = runTest {
        // image 동형(type-무관 단일 지점) — 선택 image 본체 self-hit → body grab.
        val image = imageAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(image))
        stubResolver(PageLocalHit(pageId, PointEMU(Emu(500_000), Emu(500_000))))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        ic.select(image.id)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> null })

        val result = resolve(set)

        assertTrue(result is HitTarget.Element)
        val element = result as HitTarget.Element
        assertEquals(image.id, element.elementId)
        assertNull(element.grabbedHandle)
        assertEquals(pageId, element.grabBase.pageId)
        assertEquals(PointEMU(Emu(500_000), Emu(500_000)), element.grabBase.point)
    }

    @Test
    fun `resolveHit — 미선택 element body tap 시 self-hit 미산출 → page-keyed resolve 경로 (TC-R2)`() = runTest {
        // selectedElement null → self-hit 미발화. 첫 body-tap 선택은 step3 page-keyed resolve 경유
        //   (cross-type deselect + VM hook 보존). hitTestOverlay 가 shape 를 반환하면 그 element-hit.
        val shape = shapeAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(shape))
        stubResolver(PageLocalHit(pageId, PointEMU(Emu(500_000), Emu(500_000))))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        // 선택 없음 — self-hit 미진입.
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> shape })

        val result = resolve(set)

        assertTrue(result is HitTarget.Element)
        val element = result as HitTarget.Element
        assertEquals(shape.id, element.elementId)
        assertNull(element.grabbedHandle)
        // self-hit 미발화 → page-keyed resolve 산출 grabBase(firstHit.toGrabBase) = pageId.
        assertEquals(pageId, element.grabBase.pageId)
        // 부작용 0 — resolveHit 은 select 람다 미실행.
        assertNull(sc.selectedId.value)
    }

    @Test
    fun `resolveHit — 선택 element handle down 시 handle 우선(self-hit 미진입) (TC-R1)`() = runTest {
        // step1 page-agnostic handle 이 step3 self-body 보다 앞이므로, handle 잡힘 시 즉시
        //   Element(grabbedHandle non-null) 반환하고 self-body 에 도달하지 않는다 → resize/rotate 비회귀.
        val shape = shapeAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(shape))
        // BOTTOM_RIGHT handle(1000000,1000000) 위 점 → handle hit.
        stubResolver(PageLocalHit(pageId, PointEMU(Emu(1_000_000), Emu(1_000_000))))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        sc.select(shape.id)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> shape })

        val result = resolve(set)

        assertTrue(result is HitTarget.Element)
        val element = result as HitTarget.Element
        assertEquals(shape.id, element.elementId)
        // handle grab(non-null) — self-hit(grabbedHandle null) 미진입 입증.
        assertEquals(HandlePosition.BOTTOM_RIGHT, element.grabbedHandle)
    }

    @Test
    fun `resolveHit — 선택 element 밖 빈 영역 self-hit miss → step5 TextWithElementSelected (TC-F2a self-hit, D18)`() = runTest {
        // 선택 element 의 body 밖 점 → containsBody false → self-hit 미발화 + hitTestOverlay null →
        //   step5 TextWithElementSelected(element 해제 + 텍스트 처분 대상).
        val shape = shapeAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(shape))
        // bounds 밖 점.
        stubResolver(PageLocalHit(pageId, PointEMU(Emu(2_000_000), Emu(2_000_000))))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        sc.select(shape.id)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> null })

        assertEquals(HitTarget.TextWithElementSelected, resolve(set))
    }

    // resolveSelfBody 는 element 의 owner pageId 를 findOwnerPageId 로 직접 lookup 하지 않는다 —
    // controller.ephemeralOwnerPageId(라이브 owner 식별원)를 거쳐 owner-local 좌표로 재해석한 뒤
    // containsBody 에 넘길 뿐이다. 따라서 'owner==null 가드' self-hit 미산출 계약은 없으며 이를
    // 봉인하던 케이스는 제거한다 — self-hit 이 owner 쌍 grabBase 로 Element 를 산출하는 계약은
    // TC-D3-SUCCEED / TC-D3-GREEN 이 봉인한다.

    // ========================================
    // 자르기 세션 — 선택 이미지는 라이브 crop rect 로만 잡힌다 (실 LayoutEngineImpl.hitTestOverlay 결합)
    //
    // 자르기 세션은 커밋(세션 종료)까지 문서를 바꾸지 않는다 — 커밋된 문서의 이미지는 진입 시점 bounds(crop 없는 이미지면
    // source rect 전체) 그대로이고, crop 마크로 줄인 crop rect 는 controller 의 라이브 기하에만 있다. 리터럴: 이미지
    // (0,0)-(4_000_000,3_000_000), crop 마크 BOTTOM_RIGHT 를 (2_000_000,2_000_000) 으로 끌어 crop rect (0,0)-(2_000_000,2_000_000).
    // 점 (3_500_000,2_500_000) 은 crop rect 밖 · 진입 bounds 안, (1_000_000,1_000_000) 은 crop rect 안이다(핸들 반경 24 px =
    // 137_160 EMU 밖).
    // ========================================

    private fun croppingImageSet(scope: kotlinx.coroutines.CoroutineScope): ElementControllerSet {
        val image = imageAt(0, 0, 4_000_000, 3_000_000, zOrder = 0)
        val (document, _) = singlePageDocument(listOf(image))
        documentFlow.value = document
        val sc = shapeController(scope)
        val ic = imageController(scope)
        ic.select(image.id)
        ic.enterCropMode()
        ic.beginTransform()
        ic.crop(HandlePosition.CROP_BOTTOM_RIGHT, PointEMU(Emu(4_000_000), Emu(3_000_000)), PointEMU(Emu(2_000_000), Emu(2_000_000)))
        ic.finishTransform()
        // 전제 — 라이브 crop rect 는 줄었고 문서는 진입 시점 그대로다.
        assertEquals(RectEMU(Emu(0), Emu(0), Emu(2_000_000), Emu(2_000_000)), ic.selectedElement.value!!.bounds)
        return ElementControllerSet(sc, ic, hitTestOverlay = realHitTestOverlay { documentFlow.value })
    }

    @Test
    fun `resolveHit — 자르기 세션의 crop rect 밖 · 진입 bounds 안 down 은 선택 밖`() = runTest {
        val set = croppingImageSet(backgroundScope)
        stubResolver(PageLocalHit(documentFlow.value.pages.first().id, PointEMU(Emu(3_500_000), Emu(2_500_000))))

        assertEquals(HitTarget.TextWithElementSelected, resolve(set))
    }

    /** 대조 leg — crop rect 안 down 은 선택 이미지 본체다. */
    @Test
    fun `resolveHit — 자르기 세션의 crop rect 안 down 은 선택 이미지 본체`() = runTest {
        val set = croppingImageSet(backgroundScope)
        stubResolver(PageLocalHit(documentFlow.value.pages.first().id, PointEMU(Emu(1_000_000), Emu(1_000_000))))

        val result = resolve(set)

        assertTrue(result is HitTarget.Element)
        val element = result as HitTarget.Element
        assertNull(element.grabbedHandle)
        assertTrue(element.selected)
    }

    // ========================================
    // D3 false-green 재앵커링 (실 LayoutEngineImpl.hitTestOverlay + 실 document 결합)
    //
    // 직전 self-hit 테스트들은 hitTestOverlay = { _, _, _ -> shape/null } stub 으로 pageId 를
    // 무시한다(false-green) — owner≠band page-keyed miss 경로를 한 번도 실제로 검증하지
    // 못한다. 아래 케이스는 stub 대신 EditorScreen 합성 site 와 동일한 배선
    // (hitTestOverlay = { pid, point, isCandidate -> engine.hitTestOverlay(document, pid, point, isCandidate) }) 으로
    // 실 LayoutEngineImpl 를 직접 결합해, owner≠band 에서 page-keyed resolve 가 실제로 miss
    // 함을 입증하고 self-hit(page-agnostic) 가 그 miss 를 면역함을 GREEN 으로 봉인한다.
    //
    // 기대값은 독립 리터럴(HitTarget.Element / grabbedHandle null / grabBase == 클린 owner 쌍)로
    // 명시한다 — forward 산식 재유도(replica) 금지. self-hit 재-grab 은 owner-local unclamped
    // 재해석(resolveSelfOwnerLocal)으로 baking 되어 handle grab 과 동일 clean 쌍이므로,
    // grabBase.pageId 는 down 이 hit 한 band page 가 아니라 element owner page 다.
    //
    // 단 owner-local 사상 자체는 스텁(stubOwnerLocal)이라 band-local ↔ owner-local 좌표 재해석
    // 결함은 이 하네스에서 관측되지 않는다 — 그 관측(false-green 차단)은 실 ViewportManagerImpl
    // 결합의 ResolveHitSelfBodyOwnerLocalTest 가 담당하고, 아래 TC-D3-GREEN 2건은 "self-hit 가
    // page-keyed miss 를 면역한다" + "grabBase 는 owner 쌍이다" 계약 형태만 봉인한다.
    // ========================================

    @Test
    fun `resolveHit — owner=band 실 hitTestOverlay 선택 shape body press → Element (TC-D3-SUCCEED)`() = runTest {
        // 단일 PermanentPage(owner=band) + 선택 shape — resolveHit 은 step3 self-hit
        //   (resolveSelfBody: selectedId!=null && containsBody(owner-local) true)에서 먼저 산출하므로
        //   step4(elementControllers.resolve→realHitTestOverlay)에 도달하지 않는다 → realHitTestOverlay
        //   콜백은 본 케이스에서 미호출(short-circuit). 본 케이스가 봉인하는 것은 (1) self-hit 우선
        //   산출 (2) owner=band grabBase.pageId 정합 (3) 실 LayoutEngineImpl 결합 시 비충돌이다.
        //   owner=band page-keyed 실결합 FIND(realHitTestOverlay 가 element 를 반환)의 GREEN 봉인은
        //   선택 없는 TC-R2 실결합(아래)이 담당한다.
        val shape = shapeAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        val (document, ownerPageId) = singlePageDocument(listOf(shape))
        documentFlow.value = document
        val bodyPoint = PointEMU(Emu(500_000), Emu(500_000))
        stubResolver(PageLocalHit(ownerPageId, bodyPoint))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        sc.select(shape.id)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = realHitTestOverlay { documentFlow.value })

        val result = resolve(set)

        assertTrue(result is HitTarget.Element)
        val element = result as HitTarget.Element
        assertEquals(shape.id, element.elementId)
        assertNull(element.grabbedHandle)
        // owner=band 라 grabBase.pageId = owner = band = ownerPageId.
        assertEquals(ownerPageId, element.grabBase.pageId)
    }

    @Test
    fun `resolveHit — owner≠band(down-band=P2) 실 hitTestOverlay miss 를 self-hit 가 면역 → Element (TC-D3-GREEN)`() = runTest {
        // owner=PermanentPage P1(선택 shape), down-band=PermanentPage P2(빈 overlays). 실
        //   hitTestOverlay(P2, point) 는 P2.overlays(빈)에서 검색 → null(page-keyed miss).
        //   self-hit(page-agnostic containsBody, selectedElement 라이브 geometry)가 우선 산출하여
        //   Element(grabBase = owner 쌍(P1, owner-local)) → GREEN(self-hit 면역 입증).
        //
        //   self-hit 이 없으면 실 hitTestOverlay(P2) null → step5 TextWithElementSelected 가 되어
        //   본 단정(HitTarget.Element)이 실패한다(self-hit 면역 판별 속성).
        // 세로 extent(101,000,000) ≥ Δ(bigPageSettings 의 page 높이 100,000,000) — owner-local
        //   재해석 이후의 참 hit(owner-local y ≈ 100,500,000)을 담기 위한 bounds.
        val shape = shapeAt(0, 0, 1_000_000, 101_000_000, zOrder = 0)
        val (document, ownerPageId, bandPageId) = ownerNotBandDocument(listOf(shape))
        documentFlow.value = document
        val bodyPoint = PointEMU(Emu(500_000), Emu(500_000))
        // firstHit.pageId = P2(band) — owner(P1)≠band(P2) 강제.
        stubResolver(PageLocalHit(bandPageId, bodyPoint))
        // owner-local 참값 override — band-local(500k,500k) + Δ(owner P1 앞 누적 100,000,000).
        val ownerLocalPoint = PointEMU(Emu(500_000), Emu(100_500_000))
        stubOwnerLocal(ownerLocalPoint)
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        sc.select(shape.id)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = realHitTestOverlay { documentFlow.value })

        val result = resolve(set)

        // 회귀 가드: 실 page-keyed hitTestOverlay(P2, point) 는 owner≠band 라 miss(null).
        val engine = LayoutEngineImpl(MockTextMeasurement(), MockSingleLineBreaker(), LayoutCacheConfig.default(), formulaFonts = TestFormulaFonts, logger = NoOpLogger)
        assertNull(engine.hitTestOverlay(document, bandPageId, bodyPoint) { true })

        assertTrue(result is HitTarget.Element)
        val element = result as HitTarget.Element
        assertEquals(shape.id, element.elementId)
        assertNull(element.grabbedHandle)
        // self-hit grabBase = owner 쌍(ownerPageId, owner-local) — handle grab 과 동일한 clean 쌍
        //   (owner-local unclamped 재해석, down band(P2) 가 아니다).
        assertEquals(GrabBase(ownerPageId, ownerLocalPoint), element.grabBase)
    }

    @Test
    fun `resolveHit — owner=PermanentPage·down-band=EphemeralPage 실 hitTestOverlay null 을 self-hit 가 면역 → Element (TC-D3-GREEN ephemeral band)`() = runTest {
        // owner 는 항상 PermanentPage(I-EP1) — 'EphemeralPage owner' fixture 는 작성 불가하므로,
        //   EphemeralPage 정합은 'down-band 가 EphemeralPage(P2)로 해석' 케이스로 검증한다. 실
        //   hitTestOverlay(P2=EphemeralPage, point) 는 `is EphemeralPage → null`(overlays 항상 빈,
        //   I-EP1) → page-keyed miss. self-hit 가 owner=PermanentPage(P1) geometry 로 면역.
        // 세로 extent(101,000,000) ≥ Δ — TC-D3-GREEN 과 동일 근거(ephemeralBand 도 bigPageSettings).
        val image = imageAt(0, 0, 1_000_000, 101_000_000, zOrder = 0)
        val (document, ownerPageId, ephemeralBandId) = ownerNotEphemeralBandDocument(listOf(image))
        documentFlow.value = document
        val bodyPoint = PointEMU(Emu(500_000), Emu(500_000))
        stubResolver(PageLocalHit(ephemeralBandId, bodyPoint))
        val ownerLocalPoint = PointEMU(Emu(500_000), Emu(100_500_000))
        stubOwnerLocal(ownerLocalPoint)
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        ic.select(image.id)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = realHitTestOverlay { documentFlow.value })

        val result = resolve(set)

        // 회귀 가드: EphemeralPage 밴드 hitTestOverlay 는 항상 null(is EphemeralPage 분기).
        val engine = LayoutEngineImpl(MockTextMeasurement(), MockSingleLineBreaker(), LayoutCacheConfig.default(), formulaFonts = TestFormulaFonts, logger = NoOpLogger)
        assertNull(engine.hitTestOverlay(document, ephemeralBandId, bodyPoint) { true })

        assertTrue(result is HitTarget.Element)
        val element = result as HitTarget.Element
        assertEquals(image.id, element.elementId)
        assertNull(element.grabbedHandle)
        // self-hit grabBase = owner 쌍(ownerPageId, owner-local) — down band(EphemeralPage) 가
        //   아니라 element owner(PermanentPage P1) 기준(owner-local unclamped 재해석).
        assertEquals(GrabBase(ownerPageId, ownerLocalPoint), element.grabBase)
    }

    @Test
    fun `resolveHit — 미선택 element 본체 press 실 hitTestOverlay FIND → page-keyed Element (TC-R2 실결합)`() = runTest {
        // 선택 없음(self-hit 미발화) + owner=band 실 hitTestOverlay(P1, point) FIND → step3
        //   page-keyed resolve 산출 Element(grabBase.pageId = band = P1). 첫 선택 경로 실결합 비회귀.
        val shape = shapeAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        val (document, ownerPageId) = singlePageDocument(listOf(shape))
        documentFlow.value = document
        stubResolver(PageLocalHit(ownerPageId, PointEMU(Emu(500_000), Emu(500_000))))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        // 선택 없음 — self-hit 미진입, page-keyed resolve 만.
        val set = ElementControllerSet(sc, ic, hitTestOverlay = realHitTestOverlay { documentFlow.value })

        val result = resolve(set)

        assertTrue(result is HitTarget.Element)
        val element = result as HitTarget.Element
        assertEquals(shape.id, element.elementId)
        assertNull(element.grabbedHandle)
        assertEquals(ownerPageId, element.grabBase.pageId)
        // 부작용 0 — resolveHit 은 select 람다 미실행.
        assertNull(sc.selectedId.value)
    }

    // ========================================
    // page-agnostic 핸들 grab (resolveSelfHandle — owner-page-local unclamped)
    //
    // 핸들 판정을 firstHit(page-local, clamp+band-null) 앞으로 옮기고, 선택 element 의 owner page
    // 기준 unclamped 좌표로 findHandleAt 을 호출한다. in-page 는 기존과 (좌표 허용오차 내) 동치,
    // page-out(cross-band / 수평 / 첫 page 위 음수 Y)에서만 확장된다(crop/resize/rotation 공통).
    // ========================================

    /** owner-page-local 좌표 스텁 override — page-local(null 등)과 독립으로 핸들 좌표를 주입한다. */
    private fun stubOwnerLocal(point: PointEMU?) {
        every {
            resolver.screenPixelToOwnerPageLocalEMU(
                any(), any(), any(), any(), any(), any(), any(), any()
            )
        } returns point
    }

    private fun assertPointWithin(expected: PointEMU, actual: PointEMU, tolerance: Long) {
        assertTrue(
            "expected $expected within ±$tolerance of $actual",
            kotlin.math.abs((expected.x - actual.x).value) <= tolerance &&
                kotlin.math.abs((expected.y - actual.y).value) <= tolerance
        )
    }

    @Test
    fun `resolveHit — in-page image 핸들 grab → Element(handle non-null, grabBase owner 쌍 ±2 EMU) (TC-InPage-Image)`() = runTest {
        // owner==band(단일 page) — owner-local 이 page-local 과 ≤1 EMU 동치라 기존 handle 경로와
        //   (좌표 허용오차 내) 동일한 Element 를 산출한다.
        val image = imageAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(image))
        val handlePoint = PointEMU(Emu(1_000_000), Emu(1_000_000)) // BOTTOM_RIGHT
        stubResolver(PageLocalHit(pageId, handlePoint))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        ic.select(image.id)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> image })

        val result = resolve(set)

        assertTrue(result is HitTarget.Element)
        val element = result as HitTarget.Element
        assertEquals(image.id, element.elementId)
        assertEquals(HandlePosition.BOTTOM_RIGHT, element.grabbedHandle)
        // grabBase = (owner pageId, owner-local). owner==band 라 pageId 동일, point≈handlePoint(±2 EMU).
        assertEquals(pageId, element.grabBase.pageId)
        assertPointWithin(handlePoint, element.grabBase.point, tolerance = 2)
    }

    @Test
    fun `resolveHit — in-page shape 핸들 grab → Element(handle non-null) (TC-InPage-Shape, AC5 대칭)`() = runTest {
        // AC5 image+shape 대칭 — shape 선택 핸들도 동일 page-agnostic 경로로 산출.
        val shape = shapeAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(shape))
        val handlePoint = PointEMU(Emu(1_000_000), Emu(1_000_000)) // BOTTOM_RIGHT
        stubResolver(PageLocalHit(pageId, handlePoint))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        sc.select(shape.id)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> shape })

        val result = resolve(set)

        assertTrue(result is HitTarget.Element)
        val element = result as HitTarget.Element
        assertEquals(shape.id, element.elementId)
        assertEquals(HandlePosition.BOTTOM_RIGHT, element.grabbedHandle)
        assertEquals(pageId, element.grabBase.pageId)
        assertPointWithin(handlePoint, element.grabBase.point, tolerance = 2)
    }

    @Test
    fun `resolveHit — page-out resize 핸들 grab (page-local null, owner-local hit) → Element (TC-PageOut-Resize)`() = runTest {
        // 버그 Y 핵심: 핸들이 owner page 밖으로 돌출해 page-local(clamp+band-null)이 null 을
        //   반환해도, owner-page-local unclamped 사상이 핸들을 포착해 Element(handle non-null)을 낳는다.
        val image = imageAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(image))
        stubResolver(null)                       // page-local miss (page-out clamp/band-null)
        stubOwnerLocal(PointEMU(Emu(1_000_000), Emu(1_000_000))) // owner-local 은 BOTTOM_RIGHT 위 좌표
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        ic.select(image.id)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> null })

        val result = resolve(set)

        assertTrue(result is HitTarget.Element)
        val element = result as HitTarget.Element
        assertEquals(image.id, element.elementId)
        assertEquals(HandlePosition.BOTTOM_RIGHT, element.grabbedHandle)
        assertEquals(pageId, element.grabBase.pageId)
        assertPointWithin(PointEMU(Emu(1_000_000), Emu(1_000_000)), element.grabBase.point, tolerance = 2)
    }

    @Test
    fun `resolveHit — page-out rotation 핸들 grab (owner-local 음수 Y, cross-band 상향 모사) → Element (TC-PageOut-Rotation)`() = runTest {
        // ROTATION 핸들 = (centerX, top - 오프셋). scale 1 · dpi 160 에서 오프셋 40 dp = 228,600 EMU
        //   → (500000, -228600) — owner page 위(음수 Y). 본 테스트는 resolver 를 완전 stub 하여 라우팅
        //   계약만 격리 검증한다: owner-local 이 음수 Y 를 보존(page-local clamp 는 Y 를 0 으로 절단해
        //   rotation 핸들 miss)하면 findHandleAt 이 ROTATION 을 낳음을 봉인한다. 음수 owner-local Y 가
        //   물리적으로 실현되는 경로는 owner≠band 인 multi-page cross-band 상향과, 첫 page 위(content
        //   Y<0 — 문서 밖) 돌출이다. 실 ViewportManagerImpl 로 두 실현 경로를 봉인하는 것은
        //   ResolveHitPageOutRealResolverTest.
        val image = imageAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(image))
        stubResolver(null)
        stubOwnerLocal(PointEMU(Emu(500_000), Emu(-228_600))) // ROTATION handle
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        ic.select(image.id)                          // SELECTED → boundsHandlePositions(ROTATION 포함)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> null })

        val result = resolve(set)

        assertTrue(result is HitTarget.Element)
        val element = result as HitTarget.Element
        assertEquals(image.id, element.elementId)
        assertEquals(HandlePosition.ROTATION, element.grabbedHandle)
    }

    @Test
    fun `resolveHit — 저배율(scale 0_4) 회전 중심 tap 은 겹침 최근접 판정으로 ROTATION (258 K 재현)`() = runTest {
        // ROTATION handle = (centerX, top - 오프셋). scale 0.4 · dpi 160 에서 오프셋 40 dp/0.4 = 571,500
        //   EMU → (500000, -571500). 반경 24 dp/0.4 = 342,900 EMU 안에 다른 핸들이 들지 않으므로
        //   (TOP_CENTER 거리 571,500 > 342,900) 후보는 ROTATION 하나뿐이지만, 겹침 최근접 판정(거리
        //   0)이 여전히 정확히 ROTATION 을 반환함을 저배율에서도 봉인한다(258 K 재현 — G5 의 3-zoom
        //   불변식과 같은 계약을 단일 leg 로 재확인).
        val image = imageAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(image))
        stubOwnerLocal(PointEMU(Emu(500_000), Emu(-571_500)))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        ic.select(image.id)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> null })

        val result = resolve(set, scale = 0.4f)

        assertTrue(result is HitTarget.Element)
        val element = result as HitTarget.Element
        assertEquals(image.id, element.elementId)
        assertEquals(HandlePosition.ROTATION, element.grabbedHandle)
    }

    @Test
    fun `resolveHit — page-out crop 핸들 grab (CROPPING mode) → Element (TC-PageOut-Crop)`() = runTest {
        // CROPPING mode → findHandleAt 이 cropHandlePositions 를 택일. crop=null 이라 cropRect=bounds
        //   → CROP_BOTTOM_RIGHT=(1000000,1000000). page-out(page-local null) 에서도 owner-local 로 포착.
        val image = imageAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(image))
        stubResolver(null)
        stubOwnerLocal(PointEMU(Emu(1_000_000), Emu(1_000_000))) // CROP_BOTTOM_RIGHT
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        ic.select(image.id)
        ic.enterCropMode()
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> null })

        val result = resolve(set)

        assertTrue(result is HitTarget.Element)
        val element = result as HitTarget.Element
        assertEquals(image.id, element.elementId)
        assertEquals(HandlePosition.CROP_BOTTOM_RIGHT, element.grabbedHandle)
    }

    @Test
    fun `resolveHit — page-out resize 핸들 grab (shape, AC5 대칭) → Element (TC-PageOut-Shape)`() = runTest {
        // AC5 image+shape 대칭 — shape resize 핸들도 page-out 에서 owner-local 로 포착.
        val shape = shapeAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(shape))
        stubResolver(null)
        stubOwnerLocal(PointEMU(Emu(1_000_000), Emu(1_000_000))) // BOTTOM_RIGHT
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        sc.select(shape.id)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> null })

        val result = resolve(set)

        assertTrue(result is HitTarget.Element)
        val element = result as HitTarget.Element
        assertEquals(shape.id, element.elementId)
        assertNotNull(element.grabbedHandle)
        assertEquals(HandlePosition.BOTTOM_RIGHT, element.grabbedHandle)
        assertEquals(pageId, element.grabBase.pageId)
    }

    @Test
    fun `resolveHit — 선택 없음 → resolveSelfHandle skip(owner-local 미호출) → 기존 firstHit 경로 (TC-NoSelection)`() = runTest {
        // 선택이 없으면 resolveSelfHandle 은 selectedId null 로 즉시 skip — owner-local 사상을 호출조차
        //   하지 않고 기존 firstHit(page-local) 경로로 진행한다. page hit + 선택 없음 → Text.
        //   step4 의 페이지 사각형 게이트(ScreenPageMapping.isOutsidePageRect — 같은 owner-local 사상 소비)는 resolve
        //   가 element 를 찾았을 때만 평가되므로, hitTestOverlay null 인 본 케이스에서는 호출 0 이
        //   유지된다 — 아래 verify(exactly = 0) 가 "게이트는 resolve hit 뒤에만" 순서를 봉인한다.
        stubResolver(PageLocalHit(pageId, PointEMU(Emu(500_000), Emu(500_000))))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> null })

        assertEquals(HitTarget.Text, resolve(set))
        // 선택 없음 → resolveSelfHandle 즉시 skip(owner-local 사상 미호출) 봉인.
        verify(exactly = 0) {
            resolver.screenPixelToOwnerPageLocalEMU(
                any(), any(), any(), any(), any(), any(), any(), any()
            )
        }
    }

    @Test
    fun `resolveHit — 선택 element + 핸들 미명중 down → resolveSelfHandle null → body·텍스트 처분(TextWithElementSelected) 라우팅 불변 (TC-Precedence)`() = runTest {
        // precedence reorder 회귀 가드 — 핸들을 firstHit 앞으로 옮겨도, 핸들 미명중 시 resolveSelfHandle
        //   이 null 을 반환해 이하 body/first-select/텍스트 처분 라우팅으로 정상 fall-through 한다
        //   (body/빈영역 tap 을 삼키지 않음).
        val shape = shapeAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(shape))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        sc.select(shape.id)

        // (a) body 안 down(핸들 미명중, owner-local=center) → self-body body grab(grabbedHandle null).
        stubResolver(PageLocalHit(pageId, PointEMU(Emu(500_000), Emu(500_000))))
        val bodySet = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> null })
        val bodyResult = resolve(bodySet)
        assertTrue(bodyResult is HitTarget.Element)
        val bodyElement = bodyResult as HitTarget.Element
        assertEquals(shape.id, bodyElement.elementId)
        assertNull(bodyElement.grabbedHandle)

        // (b) body 밖 빈 영역 down(핸들·body 미명중) → TextWithElementSelected(element 해제 +
        //     텍스트 처분 라우팅 불변, D18).
        stubResolver(PageLocalHit(pageId, PointEMU(Emu(1_500_000), Emu(1_500_000))))
        val emptySet = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> null })
        assertEquals(HitTarget.TextWithElementSelected, resolve(emptySet))
    }

    // ========================================
    // Fixtures (ElementControllerSetTest 와 동형)
    // ========================================

    /**
     * EditorScreen 합성 site 와 동일한 `layoutEngine::hitTestOverlay { document }` 배선 모사 —
     * stub 이 아닌 실 [LayoutEngineImpl] 인스턴스에 위임한다([LayoutEngineImpl] 은 domain 순수라
     * Robolectric 불요, Mock [com.starpiece.typen.document.TextMeasurement] /
     * Mock [com.starpiece.typen.document.ILineBreaker] 로 구동). document 는 콜백 호출
     * 시점 fresh read(`documentProvider`)라 page 갱신 후에도 정합한다.
     */
    private fun realHitTestOverlay(
        documentProvider: () -> Document
    ): (PageId, PointEMU, (PageElement) -> Boolean) -> PageElement? {
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        return { pid, point, isCandidate -> engine.hitTestOverlay(documentProvider(), pid, point, isCandidate) }
    }

    /** owner=band 단일 PermanentPage(margins=0 의 큰 page — production hitTestOverlay 가 page 선택 가능). */
    private fun singlePageDocument(overlays: List<PageElement>): Pair<Document, PageId> {
        val page = bigPermanentPage(overlays)
        val document = Document(id = Document.createEmpty().id, pages = listOf<Page>(page), metadata = null)
        return document to page.id
    }

    /** owner≠band — P1(owner, element 보유)·P2(down-band, 빈 overlays) 두 PermanentPage. */
    private fun ownerNotBandDocument(overlays: List<PageElement>): Triple<Document, PageId, PageId> {
        val ownerPage = bigPermanentPage(overlays)
        val bandPage = bigPermanentPage(emptyList())
        val document = Document(
            id = Document.createEmpty().id,
            pages = listOf<Page>(ownerPage, bandPage),
            metadata = null
        )
        return Triple(document, ownerPage.id, bandPage.id)
    }

    /** owner=PermanentPage(P1, element 보유)·down-band=EphemeralPage(P2, overlays 항상 빈, I-EP1). */
    private fun ownerNotEphemeralBandDocument(overlays: List<PageElement>): Triple<Document, PageId, PageId> {
        val ownerPage = bigPermanentPage(overlays)
        val ephemeralBand = EphemeralPage(
            id = PageId.generate(),
            pageSettings = bigPageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 0,
                startCharInPara = 0,
                endParaIndex = 0,
                endCharInPara = 0
            )
        )
        val document = Document(
            id = Document.createEmpty().id,
            pages = listOf<Page>(ownerPage, ephemeralBand),
            metadata = null
        )
        return Triple(document, ownerPage.id, ephemeralBand.id)
    }

    /** margins=0 의 큰 page — bodyPoint(500000,500000)이 page bounds 안이라 hitTestOverlay 가 page 선택. */
    private fun bigPermanentPage(overlays: List<PageElement>): PermanentPage = PermanentPage(
        id = PageId.generate(),
        pageSettings = bigPageSettings(),
        overlays = overlays,
        flow = TextFlow(
            listOf(
                Paragraph(
                    id = ParagraphId.generate(),
                    format = ParagraphFormat(),
                    runs = listOf(
                        Run(id = RunId.generate(), text = "", format = TextFormat())
                    )
                )
            )
        ),
        ephemeralPageIds = emptyList()
    )

    private fun bigPageSettings(): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = Emu(10_000_000L), heightEmu = Emu(100_000_000L)),
        margins = PageMargins(top = Emu(0L), right = Emu(0L), bottom = Emu(0L), left = Emu(0L))
    )

    private fun shapeAt(left: Int, top: Int, right: Int, bottom: Int, zOrder: Int): ShapeElement =
        ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(left.toLong()), Emu(top.toLong()), Emu(right.toLong()), Emu(bottom.toLong())),
            zOrder = zOrder,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(
                    PointEMU(Emu(left.toLong()), Emu(top.toLong())),
                    PointEMU(Emu(right.toLong()), Emu(bottom.toLong()))
                )
            ),
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform.IDENTITY
        )

    private fun imageAt(left: Int, top: Int, right: Int, bottom: Int, zOrder: Int): ImageElement =
        testImage(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(left.toLong()), Emu(top.toLong()), Emu(right.toLong()), Emu(bottom.toLong())),
            zOrder = zOrder,
            media = testMedia("media/img-${ElementId.generate().raw}.png"),
            mimeType = "image/png",
            transform = ElementTransform.IDENTITY
        )

    private fun documentWith(overlays: List<PageElement>): Document {
        val base = Document.createEmpty()
        val basePage = base.pages.first() as PermanentPage
        val customPage = PermanentPage(
            id = pageId,
            pageSettings = PageSettings.DEFAULT,
            overlays = overlays,
            flow = basePage.flow,
            ephemeralPageIds = emptyList()
        )
        return Document(id = base.id, pages = listOf<Page>(customPage), metadata = null)
    }
}
