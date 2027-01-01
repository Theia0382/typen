package com.starpiece.typen.presentation.compose.screens.layers

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.element.ElementControllerSet
import com.starpiece.typen.application.viewmodel.element.ElementTransformController
import com.starpiece.typen.application.viewmodel.element.ImageElementRebuilder
import com.starpiece.typen.application.viewmodel.element.ShapeElementRebuilder
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.Px
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.HandlePosition
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.core.rendering.ViewportManagerImpl
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import com.starpiece.typen.presentation.compose.screens.input.InputHitResolver
import com.starpiece.typen.presentation.compose.screens.input.testHitMetrics
import com.starpiece.typen.presentation.compose.screens.input.testMapping
import com.starpiece.typen.presentation.gesture.GrabBase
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
import org.junit.Before
import org.junit.Test
import kotlin.math.abs
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * 선택 element body self-hit 의 owner-local 재해석 가드 — `resolveHit`/`resolveSelfBody` 를 실
 * [ViewportManagerImpl] + 실 [LayoutEngineImpl.hitTestOverlay] 에 결합해 구동한다(mock resolver
 * 스텁은 좌표 재해석 결함을 관측하지 못한다 — 사상 자체가 스텁이면 수정 전후가 같은 값을 낸다).
 *
 * # fixture
 *
 * 두 [PermanentPage] P1(owner, pageTop 0)·P2(band) — 폭 10,000,000 EMU, 높이 5,715,000 EMU(=
 * dpi 160 에서 정확히 1000 px, [Px.toEmu] 가 EMU/px = 5715 정수라 down px 값과
 * EMU 기대값이 반올림 오차 없이 대응한다). margins 0, IDENTITY transform, origin (0,0) — content
 * pixel == content 좌표. element 는 전부 P1 overlays 에만 둔다.
 *
 * # leg 개관
 *
 * - A1·A2 — owner 세로 돌출(다른 band) 위 down 이 band-local 비교로는 false positive 였던 것을
 *   owner-local 재해석이 해제(`TextWithElementSelected`)로 되돌린다(shape·image 대칭).
 * - A3·A4 — owner 하단 돌출부(테두리 안, 본체 clip) 안 down 을 이전엔 놓쳤던(false negative) 것을
 *   owner-local 재해석이 재-grab 한다(shape·image 대칭).
 * - A5 — owner=band 인데도 X clamp 로 성립하던 수평 false positive 를, D3=A 페이지 사각형 게이트가
 *   해제로 되돌린다.
 * - A6 — owner=band 수평 완전 돌출부를 owner-local unclamped 로 재-grab 한다(X clamp FN 해소).
 * - A7 — D3=A 게이트는 **미선택** 걸침 element 를 page 밖 빈 canvas 에서 첫 선택시키지 않는다(R9
 *   봉인 — 그 우발 도달은 X 절단 grabBase 의 결함 경로였다).
 * - A12 — 사각형 밖 게이트는 페이지 사이 간격 안 down 에서도 미선택 걸침 element 를 첫 선택시키지 않는다(대조 leg 는
 *   같은 element 의 사각형 안 첫 선택).
 * - A8~A11 — 대조군(비회귀): in-page 본체·in-page 미선택 first-select(band 쌍 정확 등호)·미선택
 *   돌출부의 page-keyed 유지·돌출부 안 핸들 우선.
 * - 선택 여부(`HitTarget.Element.selected`) — 이미 선택된 element 의 본체(A8)·핸들(A11)은 `true`, 미선택 element 의 첫
 *   선택(A9)은 `false` 다. 손가락 펜 켬의 손가락이 판정 없이 엔진 경로로 가는지를 이 값이 가른다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ResolveHitSelfBodyOwnerLocalTest : BaseTest() {

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var documentFlow: MutableStateFlow<Document>
    private lateinit var viewportManager: ViewportManagerImpl
    private lateinit var layoutEngine: LayoutEngineImpl

    private val dpi = Px.DEFAULT_DPI

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        editorViewModel = mockk(relaxed = true)
        documentFlow = MutableStateFlow(Document(id = DocumentId.generate(), pages = emptyList(), metadata = null))
        every { editorViewModel.document } returns documentFlow.asStateFlow()
        viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        layoutEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // ==============================
    // A1 / A2 — 세로 false positive
    // ==============================

    @Test
    fun `A1 owner 세로 돌출부 위 down 이 냈던 shape false positive 를 owner-local 재해석이 해제로 되돌린다`() = runTest {
        val shape = shapeAt(1_000_000, 1_000_000, 3_000_000, 2_500_000)
        val (document, _, _) = twoPageDocument(listOf(shape))
        documentFlow.value = document
        val (sc, _, set) = controllers(backgroundScope) { documentFlow.value }
        sc.select(shape.id)

        val result = resolveDown(document, PointPx(Px(350f), Px(1315f)), set)

        assertThat(result).isEqualTo(HitTarget.TextWithElementSelected)
    }

    @Test
    fun `A2 owner 세로 돌출부 위 down 이 냈던 image false positive 를 owner-local 재해석이 해제로 되돌린다`() = runTest {
        val image = imageAt(1_000_000, 1_000_000, 3_000_000, 2_500_000)
        val (document, _, _) = twoPageDocument(listOf(image))
        documentFlow.value = document
        val (_, ic, set) = controllers(backgroundScope) { documentFlow.value }
        ic.select(image.id)

        val result = resolveDown(document, PointPx(Px(350f), Px(1315f)), set)

        assertThat(result).isEqualTo(HitTarget.TextWithElementSelected)
    }

    // ==============================
    // A3 / A4 — 세로 false negative(돌출부 재-grab)
    // ==============================

    @Test
    fun `A3 owner 하단 돌출부 안 down 이 놓쳤던 shape self-hit 를 owner-local 재해석이 재-grab 한다`() = runTest {
        val shape = shapeAt(1_000_000, 5_000_000, 3_000_000, 6_000_000)
        val (document, p1, _) = twoPageDocument(listOf(shape))
        documentFlow.value = document
        val (sc, _, set) = controllers(backgroundScope) { documentFlow.value }
        sc.select(shape.id)

        val result = resolveDown(document, PointPx(Px(350f), Px(1015f)), set)

        assertThat(result).isInstanceOf(HitTarget.Element::class.java)
        val element = result as HitTarget.Element
        assertThat(element.elementId).isEqualTo(shape.id)
        assertThat(element.grabbedHandle).isNull()
        assertThat(element.grabBase.pageId).isEqualTo(p1)
        assertPointWithin(PointEMU(Emu(2_000_250), Emu(5_800_725)), element.grabBase.point, tolerance = 2)
    }

    @Test
    fun `A4 owner 하단 돌출부 안 down 이 놓쳤던 image self-hit 를 owner-local 재해석이 재-grab 한다`() = runTest {
        val image = imageAt(1_000_000, 5_000_000, 3_000_000, 6_000_000)
        val (document, p1, _) = twoPageDocument(listOf(image))
        documentFlow.value = document
        val (_, ic, set) = controllers(backgroundScope) { documentFlow.value }
        ic.select(image.id)

        val result = resolveDown(document, PointPx(Px(350f), Px(1015f)), set)

        assertThat(result).isInstanceOf(HitTarget.Element::class.java)
        val element = result as HitTarget.Element
        assertThat(element.elementId).isEqualTo(image.id)
        assertThat(element.grabbedHandle).isNull()
        assertThat(element.grabBase.pageId).isEqualTo(p1)
        assertPointWithin(PointEMU(Emu(2_000_250), Emu(5_800_725)), element.grabBase.point, tolerance = 2)
    }

    // ==============================
    // A5 / A6 / A7 — 수평 page-out(owner=band, X clamp)
    // ==============================

    @Test
    fun `A5 owner=band 수평 false positive 는 D3=A 게이트로 해제로 귀결된다`() = runTest {
        val shape = shapeAt(8_000_000, 2_000_000, 12_000_000, 3_000_000)
        val (document, _, _) = twoPageDocument(listOf(shape))
        documentFlow.value = document
        val (sc, _, set) = controllers(backgroundScope) { documentFlow.value }
        sc.select(shape.id)

        val result = resolveDown(document, PointPx(Px(2200f), Px(440f)), set)

        assertThat(result).isEqualTo(HitTarget.TextWithElementSelected)
    }

    @Test
    fun `A6 owner=band 수평 완전 돌출 shape 를 owner-local unclamped 로 재-grab 한다`() = runTest {
        val shape = shapeAt(10_500_000, 2_000_000, 12_000_000, 3_000_000)
        val (document, p1, _) = twoPageDocument(listOf(shape))
        documentFlow.value = document
        val (sc, _, set) = controllers(backgroundScope) { documentFlow.value }
        sc.select(shape.id)

        val result = resolveDown(document, PointPx(Px(1960f), Px(440f)), set)

        assertThat(result).isInstanceOf(HitTarget.Element::class.java)
        val element = result as HitTarget.Element
        assertThat(element.elementId).isEqualTo(shape.id)
        assertThat(element.grabbedHandle).isNull()
        assertThat(element.grabBase.pageId).isEqualTo(p1)
        assertPointWithin(PointEMU(Emu(11_201_400), Emu(2_514_600)), element.grabBase.point, tolerance = 2)
    }

    @Test
    fun `A7 D3=A 게이트는 page 밖 빈 canvas 에서 미선택 걸침 shape 를 첫 선택시키지 않는다`() = runTest {
        val shape = shapeAt(8_000_000, 2_000_000, 12_000_000, 3_000_000)
        val (document, _, _) = twoPageDocument(listOf(shape))
        documentFlow.value = document
        val (_, _, set) = controllers(backgroundScope) { documentFlow.value }
        // 미선택 — self-hit·핸들 모두 skip. step4 page-keyed resolve 만 발화한다.

        val result = resolveDown(document, PointPx(Px(2200f), Px(440f)), set)

        assertThat(result).isEqualTo(HitTarget.Text)
    }

    /**
     * A12 — 페이지 사이 간격 안 down 은 미선택 element 를 첫 선택시키지 않는다. P1 아래 변 1000 px, 간격 1.5 mm =
     * 54,000 EMU = 9.4488 px 라 간격은 y [1000, 1009.4488), 중간점 1004.7244(수기 독립 리터럴). y 1002 는 P1 띠의 간격
     * 안이라 역변환 점이 P1 아래 변(5,715,000)으로 clamp 되고, 그 점은 P1 아래로 돌출한 미선택 shape(5,000,000 ~
     * 6,000,000) 안이다 — 사각형 밖 게이트가 첫 선택을 막아 텍스트 처분으로 간다.
     */
    @Test
    fun `A12 사각형 밖 게이트는 페이지 사이 간격에서 미선택 걸침 shape 를 첫 선택시키지 않는다`() = runTest {
        val shape = shapeAt(1_000_000, 5_000_000, 3_000_000, 6_000_000)
        val (document, _, _) = twoPageDocument(listOf(shape))
        documentFlow.value = document
        val (_, _, set) = controllers(backgroundScope) { documentFlow.value }

        val result = resolveDown(document, PointPx(Px(350f), Px(1002f)), set)

        assertThat(result).isEqualTo(HitTarget.Text)
    }

    /** A12 대조 — 같은 shape 를 P1 사각형 안(y 990 px = 5,657,850 EMU)에서 누르면 첫 선택된다. */
    @Test
    fun `A12 대조 — 같은 미선택 shape 를 P1 사각형 안에서 누르면 첫 선택된다`() = runTest {
        val shape = shapeAt(1_000_000, 5_000_000, 3_000_000, 6_000_000)
        val (document, p1, _) = twoPageDocument(listOf(shape))
        documentFlow.value = document
        val (_, _, set) = controllers(backgroundScope) { documentFlow.value }

        val result = resolveDown(document, PointPx(Px(350f), Px(990f)), set)

        assertThat(result).isInstanceOf(HitTarget.Element::class.java)
        val element = result as HitTarget.Element
        assertThat(element.elementId).isEqualTo(shape.id)
        assertThat(element.selected).isFalse()
        assertThat(element.grabBase.pageId).isEqualTo(p1)
    }

    // ==============================
    // A8 ~ A11 — 대조군(비회귀)
    // ==============================

    @Test
    fun `A8 owner=band in-page 본체 self-hit 는 대조군으로 GREEN 을 유지한다`() = runTest {
        val shape = shapeAt(1_000_000, 1_000_000, 3_000_000, 2_500_000)
        val (document, p1, _) = twoPageDocument(listOf(shape))
        documentFlow.value = document
        val (sc, _, set) = controllers(backgroundScope) { documentFlow.value }
        sc.select(shape.id)

        val result = resolveDown(document, PointPx(Px(350f), Px(300f)), set)

        assertThat(result).isInstanceOf(HitTarget.Element::class.java)
        val element = result as HitTarget.Element
        assertThat(element.elementId).isEqualTo(shape.id)
        assertThat(element.grabbedHandle).isNull()
        assertThat(element.selected).isTrue()
        assertThat(element.grabBase.pageId).isEqualTo(p1)
        assertPointWithin(PointEMU(Emu(2_000_250), Emu(1_714_500)), element.grabBase.point, tolerance = 2)
    }

    @Test
    fun `A9 owner=band in-page 미선택 first-select 는 band 쌍 정확 등호로 비회귀를 유지한다`() = runTest {
        val shape = shapeAt(1_000_000, 1_000_000, 3_000_000, 2_500_000)
        val (document, p1, _) = twoPageDocument(listOf(shape))
        documentFlow.value = document
        val (_, _, set) = controllers(backgroundScope) { documentFlow.value }
        // 미선택 — first-select page-keyed 경로(사각형 안이라 clamp 항등).

        val result = resolveDown(document, PointPx(Px(350f), Px(300f)), set)

        assertThat(result).isEqualTo(
            HitTarget.Element(shape.id, null, GrabBase(p1, PointEMU(Emu(2_000_250), Emu(1_714_500))), selected = false)
        )
    }

    @Test
    fun `A10 미선택 돌출부는 page-keyed 유지로 여전히 잡히지 않는다`() = runTest {
        val shape = shapeAt(1_000_000, 5_000_000, 3_000_000, 6_000_000)
        val (document, _, _) = twoPageDocument(listOf(shape))
        documentFlow.value = document
        val (_, _, set) = controllers(backgroundScope) { documentFlow.value }
        // 미선택 — P2(band)에는 overlay 가 없어 page-keyed resolve 가 miss 한다.

        val result = resolveDown(document, PointPx(Px(350f), Px(1015f)), set)

        assertThat(result).isEqualTo(HitTarget.Text)
    }

    @Test
    fun `A11 돌출부 안에서도 핸들이 본체보다 우선한다`() = runTest {
        val shape = shapeAt(1_000_000, 5_000_000, 3_000_000, 6_000_000)
        val (document, p1, _) = twoPageDocument(listOf(shape))
        documentFlow.value = document
        val (sc, _, set) = controllers(backgroundScope) { documentFlow.value }
        sc.select(shape.id)

        val result = resolveDown(document, PointPx(Px(350f), Px(1050f)), set)

        assertThat(result).isInstanceOf(HitTarget.Element::class.java)
        val element = result as HitTarget.Element
        assertThat(element.elementId).isEqualTo(shape.id)
        assertThat(element.grabbedHandle).isEqualTo(HandlePosition.BOTTOM_CENTER)
        assertThat(element.selected).isTrue()
        assertThat(element.grabBase.pageId).isEqualTo(p1)
    }

    // ==============================
    // Harness
    // ==============================

    private fun resolveDown(document: Document, downPx: PointPx, controllers: ElementControllerSet): HitTarget =
        InputHitResolver(
            mapping = testMapping({ document }, viewportManager, dpi),
            elementControllers = controllers,
            lasso = null,
            anchorsProvider = { null },
            metrics = testHitMetrics(
                elementHandleHitRadiusPx = 24f,
                elementRotationHandleOffsetPx = 40f
            )
        ).resolveHit(downPx)

    /**
     * 두 controller + [ElementControllerSet] — `hitTestOverlay` 는 EditorScreen 합성 site 와 동일하게
     * 실 [LayoutEngineImpl.hitTestOverlay] 에 위임한다(mock stub 이 아니다 — D3=A 게이트·page-keyed
     * miss 를 실제로 관측하기 위한 필수 결합).
     */
    private fun controllers(
        scope: CoroutineScope,
        documentProvider: () -> Document
    ): Triple<ElementTransformController<ShapeElement>, ElementTransformController<ImageElement>, ElementControllerSet> {
        val sc = ElementTransformController(editorViewModel, ShapeElementRebuilder(), ShapeElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), scope)
        val ic = ElementTransformController(editorViewModel, ImageElementRebuilder(), ImageElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), scope)
        val set = ElementControllerSet(
            sc, ic,
            hitTestOverlay = { pid, point, isCandidate ->
                layoutEngine.hitTestOverlay(documentProvider(), pid, point, isCandidate)
            }
        )
        return Triple(sc, ic, set)
    }

    private fun assertPointWithin(expected: PointEMU, actual: PointEMU, tolerance: Long) {
        assertThat(abs((expected.x - actual.x).value) <= tolerance && abs((expected.y - actual.y).value) <= tolerance)
            .isTrue()
    }

    // ==============================
    // Fixtures
    // ==============================

    /** owner=P1(overlays 보유) · band=P2(빈 overlays) — 두 [PermanentPage], W=10,000,000 H=5,715,000. */
    private fun twoPageDocument(overlaysP1: List<PageElement>): Triple<Document, PageId, PageId> {
        val p1 = PageId.generate()
        val p2 = PageId.generate()
        val page1 = page(p1, overlaysP1)
        val page2 = page(p2, emptyList())
        val document = Document(id = DocumentId.generate(), pages = listOf(page1, page2), metadata = null)
        return Triple(document, p1, p2)
    }

    private fun page(pageId: PageId, overlays: List<PageElement>): PermanentPage {
        val base = Document.createEmpty().pages.first() as PermanentPage
        return PermanentPage(
            id = pageId,
            pageSettings = PageSettings(
                pageSize = PageSize(widthEmu = Emu(PAGE_W), heightEmu = Emu(PAGE_H)),
                margins = PageMargins(top = Emu(0L), right = Emu(0L), bottom = Emu(0L), left = Emu(0L))
            ),
            overlays = overlays,
            flow = base.flow,
            ephemeralPageIds = emptyList()
        )
    }

    private fun shapeAt(left: Int, top: Int, right: Int, bottom: Int): ShapeElement =
        ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(left.toLong()), Emu(top.toLong()), Emu(right.toLong()), Emu(bottom.toLong())),
            zOrder = 0,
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

    private fun imageAt(left: Int, top: Int, right: Int, bottom: Int): ImageElement =
        testImage(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(left.toLong()), Emu(top.toLong()), Emu(right.toLong()), Emu(bottom.toLong())),
            zOrder = 0,
            media = testMedia("media/img-selfbody-ownerlocal-test.png"),
            mimeType = "image/png"
        )

    private companion object {
        private const val PAGE_W = 10_000_000L
        private const val PAGE_H = 5_715_000L
    }
}
