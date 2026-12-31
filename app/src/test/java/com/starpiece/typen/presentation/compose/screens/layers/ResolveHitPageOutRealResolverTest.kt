package com.starpiece.typen.presentation.compose.screens.layers

import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.element.ElementControllerSet
import com.starpiece.typen.application.viewmodel.element.ElementTransformController
import com.starpiece.typen.application.viewmodel.element.ImageElementRebuilder
import com.starpiece.typen.application.viewmodel.element.ShapeElementRebuilder
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.ElementId
import com.starpiece.typen.core.document.model.ImageElement
import com.starpiece.typen.core.document.model.Page
import com.starpiece.typen.core.document.model.PageElement
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.PageMargins
import com.starpiece.typen.core.document.model.PageSettings
import com.starpiece.typen.core.document.model.PageSize
import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.document.model.ParagraphFormat
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.RunId
import com.starpiece.typen.core.document.model.ShapeElement
import com.starpiece.typen.core.document.model.TextFlow
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.core.document.geometry.CoordinateSystem
import com.starpiece.typen.core.layout.PageFlowAxis
import com.starpiece.typen.core.layout.TransformState
import com.starpiece.typen.core.layout.model.HandlePosition
import com.starpiece.typen.core.layout.model.PointPx
import com.starpiece.typen.core.rendering.ViewportManagerImpl
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.core.document.geometry.ElementTransform
import com.starpiece.typen.core.document.geometry.PointEMU
import com.starpiece.typen.core.document.geometry.RectEMU
import com.starpiece.typen.core.document.shape.ShapeGeometry
import com.starpiece.typen.core.document.shape.ShapeStyle
import com.starpiece.typen.core.document.shape.ShapeType
import com.starpiece.typen.presentation.compose.screens.input.InputHitResolver
import com.starpiece.typen.presentation.compose.screens.input.testHitMetrics
import com.starpiece.typen.presentation.compose.screens.input.testMapping
import com.starpiece.typen.presentation.gesture.HitTarget
import io.mockk.every
import io.mockk.mockk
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.starpiece.typen.core.document.testing.testMedia
import com.starpiece.typen.core.document.testing.testImage
import com.starpiece.typen.core.layout.DefaultElementPagePlacement
import com.starpiece.typen.core.layout.crop.DefaultImageCropGeometry

/**
 * 버그 Y 재발방지 가드 — 실 [ViewportManagerImpl] resolver + 실
 * [ElementTransformController.findHandleAt] 를 안정 진입점 [InputHitResolver.resolveHit] 의 [HitTarget] 출력에
 * 단언한다. 내부 판정 함수(`resolveSelfHandle`)는 직접 부르지 않는다.
 *
 * # 검증 축
 *
 * - **positive** — 핸들이 owner page(두 번째 page) 밖으로 돌출한 down:
 *   - **(a) cross-band (owner page 위)**: element 를 [ElementTransform] offset 으로 위로 밀어
 *     resize / rotation / crop 핸들이 owner page top 위(앞선 band, 문서 extent 안 Y≥0)로 돌출.
 *     band-search + clamp 를 통과하는 page-local 은 이 down 을 앞선 band 로 귀속(wrong-band clamp)
 *     하여 핸들을 miss 하나, owner-page-local unclamped 사상은 음수 Y 로 핸들을 포착한다.
 *   - **(b) 수평 page-out**: 핸들이 owner page 좌/우 경계 밖(X-clamp 영역). page-local X-clamp 가
 *     핸들을 miss 하나 owner-local X 는 clamp 없이 포착한다.
 *   - **image + shape 대칭 (AC5)**: `shapeController` / `imageController` 양쪽에서 동형 포착.
 * - **문서 세로 범위 밖**: 선택 element 의 핸들이 첫 page 위 · 마지막 page 아래로 돌출하면 그 핸들은
 *   잡힌다 — owner-page-local 사상이 문서 밖에서도 좌표를 낸다. 핸들 반경 밖 빈 곳과 문서 밖 본체는
 *   [HitTarget.Empty] 다(본체 재-grab 은 페이지 hit 뒤라 문서 밖에서 닿지 않는다).
 * - **in-page 동치 (AC5)**: owner band 안 핸들은 owner-local 이 page-local 과 ≤1 EMU 이내 동치라
 *   기존 경로와 (좌표 허용오차 내) 동일한 grabBase 를 산출한다(strict equality 금지).
 *
 * # oracle 정합
 *
 * down screen-pixel 은 IDENTITY transform 이라 content px 와 같아, target 핸들의 **시각(post-transform) content-global** 위치를 표준 EMU↔pixel
 * 변환([CoordinateSystem.emuToPixel])으로 배치한다(입력 배치 — 재유도 아님). 단언 대상은 독립 리터럴
 * [HandlePosition] 과 [HitTarget] 타입이며, 실 resolver·실 findHandleAt 가 산출한 결과를 검증한다.
 * [InputHitResolver.resolveHit] 의 1 단계(핸들을 owner page 기준으로 먼저 보는 판정)를 빼면 positive 가 [HitTarget.Empty] 로 떨어진다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ResolveHitPageOutRealResolverTest : BaseTest() {

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var documentFlow: MutableStateFlow<Document>

    /** 실 resolver — stub 아님. 실 band-search + clamp / owner-page-local 사상을 그대로 구동한다. */
    private val resolver = ViewportManagerImpl(PageFlowAxis.VERTICAL)

    private val dpi = CoordinateSystem.DEFAULT_DPI // 160

    // 두 page 모두 동일 크기. height 5,715,000 EMU → 160 dpi 에서 정확히 1000 px.
    private val pageWidthEmu = 10_000_000L
    private val pageHeightEmu = 5_715_000L

    // 두 page 사이 간격 1.5 mm = 54,000 EMU (160 dpi 에서 9.4488 px).
    private val pageGapEmu = 54_000L

    /** owner(두 번째) page 의 content-space 세로 원점 (= 첫 page 높이 + 간격) px. */
    private val page2TopPx = CoordinateSystem.emuToPixel(pageHeightEmu + pageGapEmu, dpi) // 1009.4488
    private val totalHeightPx = CoordinateSystem.emuToPixel(pageHeightEmu * 2 + pageGapEmu, dpi) // 2009.4488

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        editorViewModel = mockk(relaxed = true)
        documentFlow = MutableStateFlow(Document.createEmpty())
        every { editorViewModel.document } returns documentFlow.asStateFlow()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // ========================================
    // positive (a) — cross-band (owner page 위 돌출), image
    // ========================================

    @Test
    fun `resolveHit — cross-band image resize 핸들 (owner 위 돌출) → Element(TOP_LEFT, owner page) (TC-CrossBand-Image-Resize)`() = runTest {
        // offsetY 로 element 를 위로 밀어 TOP_LEFT 핸들이 owner page top 위(앞선 band, Y≥0)로 돌출.
        val image = imageAt(2_000_000, 2_000_000, 4_000_000, 4_000_000, offsetY = -3_000_000L)
        val (doc, _, p2) = twoPageDoc(image)
        selectImage(image.id, doc)

        // TOP_LEFT 시각 좌표 = bounds(2M,2M) + offset(0,-3M) = (2M, -1M) [owner-local]. Y<0 → cross-band.
        val down = downAtOwnerVisual(visualLocalXEmu = 2_000_000L, visualLocalYEmu = -1_000_000L)
        val result = resolve(down, imageSelected(doc))

        val element = assertElement(result, image.id)
        assertEquals(HandlePosition.TOP_LEFT, element.grabbedHandle)
        assertEquals(p2, element.grabBase.pageId) // owner page grabBase (band 아님)
        assertTrue("cross-band 은 owner-local Y<0", element.grabBase.point.y < 0)
    }

    @Test
    fun `resolveHit — cross-band image rotation 핸들 (owner 위 돌출) → Element(ROTATION, owner page) (TC-CrossBand-Image-Rotation)`() = runTest {
        val image = imageAt(2_000_000, 2_000_000, 4_000_000, 4_000_000, offsetY = -3_000_000L)
        val (doc, _, p2) = twoPageDoc(image)
        selectImage(image.id, doc)

        // ROTATION 시각 = (centerX 3M, top 2M − 228,600(40dp, scale 1·dpi 160)) + offset(0,−3M)
        //   = (3M, −1_228_600). Y<0.
        val down = downAtOwnerVisual(visualLocalXEmu = 3_000_000L, visualLocalYEmu = -1_228_600L)
        val result = resolve(down, imageSelected(doc))

        val element = assertElement(result, image.id)
        assertEquals(HandlePosition.ROTATION, element.grabbedHandle)
        assertEquals(p2, element.grabBase.pageId)
        assertTrue(element.grabBase.point.y < 0)
    }

    @Test
    fun `resolveHit — cross-band image crop 핸들 (CROPPING, owner 위 돌출) → Element(CROP_TOP_LEFT, owner page) (TC-CrossBand-Image-Crop)`() = runTest {
        val image = imageAt(2_000_000, 2_000_000, 4_000_000, 4_000_000, offsetY = -3_000_000L)
        val (doc, _, p2) = twoPageDoc(image)
        selectImage(image.id, doc)
        imageCtl.enterCropMode() // crop=null → cropRect=bounds. CROP_TOP_LEFT = bounds(2M,2M) 시각 = (2M,−1M).

        val down = downAtOwnerVisual(visualLocalXEmu = 2_000_000L, visualLocalYEmu = -1_000_000L)
        val result = resolve(down, controllerSet())

        val element = assertElement(result, image.id)
        assertEquals(HandlePosition.CROP_TOP_LEFT, element.grabbedHandle)
        assertEquals(p2, element.grabBase.pageId)
        assertTrue(element.grabBase.point.y < 0)
    }

    // ========================================
    // positive (b) — 수평 page-out (X-clamp), image
    // ========================================

    @Test
    fun `resolveHit — 수평 page-out image resize 핸들 (owner 우측 밖) → Element(MIDDLE_RIGHT, owner page) (TC-HPageOut-Image-Resize)`() = runTest {
        // offsetX 로 우측 밀어 MIDDLE_RIGHT 가 page width(10M) 밖으로 돌출 → page-local X-clamp miss.
        val image = imageAt(6_000_000, 2_000_000, 8_000_000, 4_000_000, offsetX = 2_500_000L)
        val (doc, _, p2) = twoPageDoc(image)
        selectImage(image.id, doc)

        // MIDDLE_RIGHT 시각 = bounds(right 8M, centerY 3M) + offset(2.5M,0) = (10.5M, 3M). X>pageWidth.
        val down = downAtOwnerVisual(visualLocalXEmu = 10_500_000L, visualLocalYEmu = 3_000_000L)
        val result = resolve(down, imageSelected(doc))

        val element = assertElement(result, image.id)
        assertEquals(HandlePosition.MIDDLE_RIGHT, element.grabbedHandle)
        assertEquals(p2, element.grabBase.pageId)
        assertTrue("수평 page-out 은 owner-local X>pageWidth", element.grabBase.point.x > pageWidthEmu)
    }

    // ========================================
    // positive — image + shape 대칭 (AC5)
    // ========================================

    @Test
    fun `resolveHit — cross-band shape resize 핸들 (owner 위 돌출) → Element(TOP_LEFT, owner page) (TC-CrossBand-Shape-Resize, AC5)`() = runTest {
        val shape = shapeAt(2_000_000, 2_000_000, 4_000_000, 4_000_000, offsetY = -3_000_000L)
        val (doc, _, p2) = twoPageDoc(shape)
        selectShape(shape.id, doc)

        val down = downAtOwnerVisual(visualLocalXEmu = 2_000_000L, visualLocalYEmu = -1_000_000L)
        val result = resolve(down, shapeSelected(doc))

        val element = assertElement(result, shape.id)
        assertEquals(HandlePosition.TOP_LEFT, element.grabbedHandle)
        assertEquals(p2, element.grabBase.pageId)
        assertTrue(element.grabBase.point.y < 0)
    }

    @Test
    fun `resolveHit — cross-band shape rotation 핸들 (owner 위 돌출) → Element(ROTATION, owner page) (TC-CrossBand-Shape-Rotation, AC5)`() = runTest {
        val shape = shapeAt(2_000_000, 2_000_000, 4_000_000, 4_000_000, offsetY = -3_000_000L)
        val (doc, _, p2) = twoPageDoc(shape)
        selectShape(shape.id, doc)

        // ROTATION 시각 = (centerX 3M, top 2M − 228,600(40dp, scale 1·dpi 160)) + offset(0,−3M)
        //   = (3M, −1_228_600).
        val down = downAtOwnerVisual(visualLocalXEmu = 3_000_000L, visualLocalYEmu = -1_228_600L)
        val result = resolve(down, shapeSelected(doc))

        val element = assertElement(result, shape.id)
        assertEquals(HandlePosition.ROTATION, element.grabbedHandle)
        assertEquals(p2, element.grabBase.pageId)
        assertTrue(element.grabBase.point.y < 0)
    }

    @Test
    fun `resolveHit — 수평 page-out shape resize 핸들 (owner 우측 밖) → Element(MIDDLE_RIGHT, owner page) (TC-HPageOut-Shape-Resize, AC5)`() = runTest {
        val shape = shapeAt(6_000_000, 2_000_000, 8_000_000, 4_000_000, offsetX = 2_500_000L)
        val (doc, _, p2) = twoPageDoc(shape)
        selectShape(shape.id, doc)

        val down = downAtOwnerVisual(visualLocalXEmu = 10_500_000L, visualLocalYEmu = 3_000_000L)
        val result = resolve(down, shapeSelected(doc))

        val element = assertElement(result, shape.id)
        assertEquals(HandlePosition.MIDDLE_RIGHT, element.grabbedHandle)
        assertEquals(p2, element.grabBase.pageId)
        assertTrue(element.grabBase.point.x > pageWidthEmu)
    }

    // ========================================
    // in-page 동치 (AC5) — owner band 안 핸들은 page-local 과 ≤2 EMU 이내 동치
    // ========================================

    @Test
    fun `resolveHit — in-page image resize 핸들 → grabBase ≈ page-local (±2 EMU) (TC-InPage-Image, AC5)`() = runTest {
        val image = imageAt(2_000_000, 2_000_000, 4_000_000, 4_000_000) // IDENTITY transform
        val (doc, _, p2) = twoPageDoc(image)
        selectImage(image.id, doc)

        // BOTTOM_RIGHT = bounds(4M,4M) [in-page, owner band 안].
        val down = downAtOwnerVisual(visualLocalXEmu = 4_000_000L, visualLocalYEmu = 4_000_000L)
        val result = resolve(down, imageSelected(doc))

        val element = assertElement(result, image.id)
        assertEquals(HandlePosition.BOTTOM_RIGHT, element.grabbedHandle)
        assertEquals(p2, element.grabBase.pageId)
        // 동치 oracle: 동일 down 의 실 page-local firstHit 과 owner-local grabBase 가 ≤2 EMU 이내.
        val pageLocal = resolver.screenPixelToPageLocalEMU(
            document = doc, screenX = down.x, screenY = down.y, dpi = dpi,
            transformStateProvider = { TransformState.IDENTITY }
        )
        assertEquals(p2, pageLocal!!.pageId)
        assertPointWithin(pageLocal.point, element.grabBase.point, tolerance = 2)
    }

    @Test
    fun `resolveHit — in-page shape resize 핸들 → grabBase ≈ page-local (±2 EMU) (TC-InPage-Shape, AC5)`() = runTest {
        val shape = shapeAt(2_000_000, 2_000_000, 4_000_000, 4_000_000)
        val (doc, _, p2) = twoPageDoc(shape)
        selectShape(shape.id, doc)

        val down = downAtOwnerVisual(visualLocalXEmu = 4_000_000L, visualLocalYEmu = 4_000_000L)
        val result = resolve(down, shapeSelected(doc))

        val element = assertElement(result, shape.id)
        assertEquals(HandlePosition.BOTTOM_RIGHT, element.grabbedHandle)
        assertEquals(p2, element.grabBase.pageId)
        val pageLocal = resolver.screenPixelToPageLocalEMU(
            document = doc, screenX = down.x, screenY = down.y, dpi = dpi,
            transformStateProvider = { TransformState.IDENTITY }
        )
        assertEquals(p2, pageLocal!!.pageId)
        assertPointWithin(pageLocal.point, element.grabBase.point, tolerance = 2)
    }

    // ========================================
    // 문서 세로 범위 밖 — 선택 element 의 핸들은 잡히고, 빈 곳 · 본체는 Empty
    // ========================================

    /**
     * 첫 페이지(owner) 윗변에 붙은 도형 (2,000,000, 0)-(4,000,000, 2,000,000) 의 회전 핸들은 윗변 중점 위
     * 40 px = 228,600 EMU — (3,000,000, −228,600), 문서 밖이다. 그 위 down (525, −40) px 은 회전 핸들을
     * 잡는다(owner = 첫 페이지). 1 px = 5,715 EMU.
     */
    @Test
    fun `resolveHit — 첫 페이지 위로 돌출한 회전 핸들 down → Element(ROTATION, 첫 페이지) (G16-9a)`() = runTest {
        val shape = shapeAt(2_000_000, 0, 4_000_000, 2_000_000)
        val (doc, p1, _) = twoPageDocOwnerFirst(shape)
        selectShape(shape.id, doc)

        val element = assertElement(resolve(PointPx(525f, -40f), shapeSelected(doc)), shape.id)
        assertEquals(HandlePosition.ROTATION, element.grabbedHandle)
        assertEquals(p1, element.grabBase.pageId)
    }

    /** 같은 도형의 윗변 중점 핸들 (3,000,000, 0) 바로 위 down (525, −10) px → Element(TOP_CENTER) (G16-9a). */
    @Test
    fun `resolveHit — 첫 페이지 위 윗변 핸들 down → Element(TOP_CENTER, 첫 페이지) (G16-9a)`() = runTest {
        val shape = shapeAt(2_000_000, 0, 4_000_000, 2_000_000)
        val (doc, p1, _) = twoPageDocOwnerFirst(shape)
        selectShape(shape.id, doc)

        val element = assertElement(resolve(PointPx(525f, -10f), shapeSelected(doc)), shape.id)
        assertEquals(HandlePosition.TOP_CENTER, element.grabbedHandle)
        assertEquals(p1, element.grabBase.pageId)
    }

    /**
     * 마지막 페이지(owner) 아랫변에 붙은 이미지 (2,000,000, 3,715,000)-(4,000,000, 5,715,000) — 아랫변 중점
     * (3,000,000, 5,715,000) 은 content y 2,009.4488 px(문서 끝 — 두 page 높이 2,000 + 간격 9.4488). 그 10 px 아래
     * down (525, 2019.45) px → Element(BOTTOM_CENTER,
     * 마지막 페이지) (G16-9b).
     */
    @Test
    fun `resolveHit — 마지막 페이지 아래 아랫변 핸들 down → Element(BOTTOM_CENTER, 마지막 페이지) (G16-9b)`() = runTest {
        val image = imageAt(2_000_000, 3_715_000, 4_000_000, 5_715_000)
        val (doc, _, p2) = twoPageDoc(image)
        selectImage(image.id, doc)

        val element = assertElement(resolve(PointPx(525f, 2019.45f), imageSelected(doc)), image.id)
        assertEquals(HandlePosition.BOTTOM_CENTER, element.grabbedHandle)
        assertEquals(p2, element.grabBase.pageId)
    }

    /**
     * 본체 제외(봉인) — 첫 페이지 도형을 offsetY −1,000,000 으로 문서 위에 걸치게 두고 선택한 뒤 문서 밖 본체
     * (3,000,000, −500,000) = (525, −87.5) px down → Empty. 가까운 핸들(윗변 중점 −175 px · 좌우 변 중점
     * x 350 · 700 px)은 반경 24 px 밖이고, 본체 재-grab 은 문서 밖에서 페이지 hit 가 먼저 실패해 닿지 않는다.
     */
    @Test
    fun `resolveHit — 문서 밖 본체 down → Empty (본체 제외, G16-9 봉인)`() = runTest {
        val shape = shapeAt(2_000_000, 0, 4_000_000, 2_000_000, offsetY = -1_000_000L)
        val (doc, _, _) = twoPageDocOwnerFirst(shape)
        selectShape(shape.id, doc)

        assertEquals(HitTarget.Empty, resolve(PointPx(525f, -87.5f), shapeSelected(doc)))
    }

    // ========================================
    // 문서 밖 빈 곳 — 핸들 반경 밖 down 은 Empty
    // ========================================

    @Test
    fun `resolveHit — 첫 page 위 빈 곳(핸들 반경 밖) down → Empty (TC-ExtentOut-Above)`() = runTest {
        val image = imageAt(2_000_000, 0, 4_000_000, 2_000_000, offsetY = -3_000_000L)
        val (doc, _, _) = twoPageDoc(image)
        selectImage(image.id, doc)

        // 첫 page 최상단 위 (content Y < 0). 이미지는 둘째 page 소유라 핸들이 content Y ≥ 2,715,000 EMU 로
        //   문서 안에 있어, 이 down 은 어느 핸들 반경(24 px = 137,160 EMU) 안에도 들지 않는다.
        val down = PointPx(200f, -100f)
        assertEquals(HitTarget.Empty, resolve(down, imageSelected(doc)))
    }

    @Test
    fun `resolveHit — 마지막 page 아래 빈 곳(핸들 반경 밖) down → Empty (TC-ExtentOut-Below)`() = runTest {
        val image = imageAt(2_000_000, 2_000_000, 4_000_000, 4_000_000)
        val (doc, _, _) = twoPageDoc(image)
        selectImage(image.id, doc)

        val down = PointPx(200f, totalHeightPx + 100f) // 누적 extent 아래 — 아랫변 핸들(y 4,000,000 EMU)에서 먼 곳
        assertEquals(HitTarget.Empty, resolve(down, imageSelected(doc)))
    }

    @Test
    fun `resolveHit — 첫 page 위 빈 곳 shape 선택 down → Empty (TC-ExtentOut-Shape)`() = runTest {
        val shape = shapeAt(2_000_000, 0, 4_000_000, 2_000_000, offsetY = -3_000_000L)
        val (doc, _, _) = twoPageDoc(shape)
        selectShape(shape.id, doc)

        val down = PointPx(200f, -100f)
        assertEquals(HitTarget.Empty, resolve(down, shapeSelected(doc)))
    }

    // ========================================
    // Helpers
    // ========================================

    /** owner(두 번째) page 의 시각(post-transform) local 좌표를 down screen-pixel 로 배치한다. */
    private fun downAtOwnerVisual(visualLocalXEmu: Long, visualLocalYEmu: Long): PointPx =
        PointPx(
            x = CoordinateSystem.emuToPixel(visualLocalXEmu, dpi),
            y = page2TopPx + CoordinateSystem.emuToPixel(visualLocalYEmu, dpi)
        )

    private fun resolve(down: PointPx, controllers: ElementControllerSet): HitTarget = InputHitResolver(
        mapping = testMapping({ documentFlow.value }, resolver, dpi),
        elementControllers = controllers,
        lasso = null,
        anchorsProvider = { null },
        metrics = testHitMetrics(
            elementHandleHitRadiusPx = 24f,
            elementRotationHandleOffsetPx = 40f
        )
    ).resolveHit(down)

    private fun assertElement(result: HitTarget, expectedId: ElementId): HitTarget.Element {
        assertTrue("expected HitTarget.Element but was $result", result is HitTarget.Element)
        val element = result as HitTarget.Element
        assertEquals(expectedId, element.elementId)
        return element
    }

    private fun assertPointWithin(expected: PointEMU, actual: PointEMU, tolerance: Long) {
        assertTrue(
            "expected $expected within ±$tolerance of $actual",
            kotlin.math.abs(expected.x - actual.x) <= tolerance &&
                kotlin.math.abs(expected.y - actual.y) <= tolerance
        )
    }

    private fun shapeController(scope: CoroutineScope) =
        ElementTransformController(editorViewModel, ShapeElementRebuilder(), ShapeElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), scope)

    private fun imageController(scope: CoroutineScope) =
        ElementTransformController(editorViewModel, ImageElementRebuilder(), ImageElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), scope)

    // 선택 상태 controller — selectImage / selectShape 가 backgroundScope 로 준비, 각 테스트가
    // 산출한 set 을 resolve 에 넘긴다. hitTestOverlay 는 항상 null(빈 영역) — 핸들 미명중이면
    // Empty 로 떨어져 positive 의 판별 속성(핸들 grab)이 유지된다.
    private lateinit var shapeCtl: ElementTransformController<ShapeElement>
    private lateinit var imageCtl: ElementTransformController<ImageElement>

    private fun kotlinx.coroutines.test.TestScope.prepareControllers(doc: Document) {
        documentFlow.value = doc
        shapeCtl = shapeController(backgroundScope)
        imageCtl = imageController(backgroundScope)
    }

    private fun kotlinx.coroutines.test.TestScope.selectImage(id: ElementId, doc: Document) {
        prepareControllers(doc)
        imageCtl.select(id)
    }

    private fun kotlinx.coroutines.test.TestScope.selectShape(id: ElementId, doc: Document) {
        prepareControllers(doc)
        shapeCtl.select(id)
    }

    private fun controllerSet(): ElementControllerSet =
        ElementControllerSet(shapeCtl, imageCtl, hitTestOverlay = { _, _, _ -> null })

    private fun imageSelected(doc: Document): ElementControllerSet = controllerSet()

    private fun shapeSelected(doc: Document): ElementControllerSet = controllerSet()

    private fun twoPageDoc(ownerElement: PageElement): Triple<Document, PageId, PageId> {
        val p1 = bigPage(emptyList())
        val p2 = bigPage(listOf(ownerElement))
        val doc = Document(id = Document.createEmpty().id, pages = listOf<Page>(p1, p2), metadata = null)
        return Triple(doc, p1.id, p2.id)
    }

    /** owner 를 첫 page 에 둔 두 page 문서. */
    private fun twoPageDocOwnerFirst(ownerElement: PageElement): Triple<Document, PageId, PageId> {
        val p1 = bigPage(listOf(ownerElement))
        val p2 = bigPage(emptyList())
        val doc = Document(id = Document.createEmpty().id, pages = listOf<Page>(p1, p2), metadata = null)
        return Triple(doc, p1.id, p2.id)
    }

    private fun bigPage(overlays: List<PageElement>): PermanentPage = PermanentPage(
        id = PageId.generate(),
        pageSettings = PageSettings(
            pageSize = PageSize(widthEmu = pageWidthEmu, heightEmu = pageHeightEmu),
            margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
        ),
        overlays = overlays,
        flow = TextFlow(
            listOf(
                Paragraph(
                    id = ParagraphId.generate(),
                    format = ParagraphFormat(),
                    runs = listOf(Run(id = RunId.generate(), text = "", format = TextFormat()))
                )
            )
        ),
        ephemeralPageIds = emptyList()
    )

    private fun shapeAt(
        left: Long, top: Long, right: Long, bottom: Long,
        offsetX: Long = 0L, offsetY: Long = 0L
    ): ShapeElement = ShapeElement(
        id = ElementId.generate(),
        bounds = RectEMU(left, top, right, bottom),
        zOrder = 0,
        shapeType = ShapeType.RECTANGLE,
        geometry = ShapeGeometry(vertices = listOf(PointEMU(left, top), PointEMU(right, bottom))),
        style = ShapeStyle.DEFAULT,
        transform = ElementTransform(offsetX = offsetX, offsetY = offsetY)
    )

    private fun imageAt(
        left: Long, top: Long, right: Long, bottom: Long,
        offsetX: Long = 0L, offsetY: Long = 0L
    ): ImageElement = testImage(
        id = ElementId.generate(),
        bounds = RectEMU(left, top, right, bottom),
        zOrder = 0,
        media = testMedia("media/img-${ElementId.generate().raw}.png"),
        mimeType = "image/png",
        transform = ElementTransform(offsetX = offsetX, offsetY = offsetY)
    )
}
