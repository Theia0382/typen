package com.starpiece.typen.application.viewmodel.element

import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testStroke
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * `ElementControllerSet.resolve` 를 실 [LayoutEngineImpl] 에 결합해, 손글씨(더 높은 겹침 층)가
 * 그 아래 도형·이미지의 첫 선택을 가리지 않음을 실측하는 가드.
 *
 * # pre-fix RED 근거
 *
 * 기존 `ElementControllerSet.resolve` 는 후보 한정 없이 hit 결과의 type 만 dispatch 한다
 * (`else -> null`) — 합성 순서 최상위가 손글씨(Stroke)면 그 아래 도형·이미지가 있어도 `resolve`
 * 는 null 을 반환한다(영구 미선택). 본 가드는 실 [LayoutEngineImpl] + 실 [ElementControllerSet]
 * 을 결합해 이 결손을 관측한다.
 *
 * # 선택 중인 element 는 후보가 아니다
 *
 * 선택 중인 element 의 hit 는 입력 레이어가 라이브 기하(controller 의 핸들 · 본체 판정)로 먼저 정한다. `resolve` 가
 * 커밋된 문서의 기하로 그 element 를 다시 잡으면, 자르기 세션처럼 커밋을 미루는 동안(라이브 crop rect ≠ 문서의 진입 시점
 * bounds) crop rect 밖 down 이 그 이미지로 잡힌다. 리터럴: 이미지 A (0,0)-(4_000_000,3_000_000), 점 (3_500_000,2_500_000).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ElementControllerSetCandidateGuardTest : BaseTest() {

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var documentFlow: MutableStateFlow<Document>
    private val pageId: PageId = PageId.generate()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        editorViewModel = mockk(relaxed = true)
        documentFlow = MutableStateFlow(documentWith(emptyList()))
        every { editorViewModel.document } returns documentFlow.asStateFlow()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun shapeController(scope: kotlinx.coroutines.CoroutineScope) =
        ElementTransformController(editorViewModel, ShapeElementRebuilder(), ShapeElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), scope)

    private fun imageController(scope: kotlinx.coroutines.CoroutineScope) =
        ElementTransformController(editorViewModel, ImageElementRebuilder(), ImageElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), scope)

    /**
     * 결선 헬퍼 — 단언 줄과 분리된 유일한 결선 지점. [ElementControllerSet] 의 3-인자
     * `hitTestOverlay` 콜백에 실 엔진을 결합하고 후보 술어(`isCandidate`)는 그대로 넘긴다 —
     * 술어는 `resolve` 가 정한다.
     */
    private fun realSet(
        overlays: List<PageElement>,
        scope: kotlinx.coroutines.CoroutineScope
    ): ElementControllerSet {
        documentFlow.value = documentWith(overlays)
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        return ElementControllerSet(
            shapeController(scope),
            imageController(scope),
            hitTestOverlay = { pid, point, isCandidate ->
                engine.hitTestOverlay(documentFlow.value, pid, point, isCandidate)
            }
        )
    }

    @Test
    fun `G-S2-3 도형 아래 손글씨가 더 높은 겹침 층이어도 도형이 hit 된다`() = runTest {
        val shape = shapeAt(100, 100, 500, 500, zOrder = 0)
        val stroke = strokeAt(0, 0, 600, 600, zOrder = 1)
        val set = realSet(listOf(shape, stroke), backgroundScope)

        val resolution = set.resolve(pageId, PointEMU(Emu(300), Emu(300)))

        assertSame(shape, resolution!!.element)
        assertSame(set.shapeController, resolution.controller)
    }

    @Test
    fun `G-S2-4 동률 겹침 층인 도형 두 개 위 손글씨가 있어도 도형 중 합성 순서 최상위가 hit 된다`() = runTest {
        val a = shapeAt(0, 0, 600, 600, zOrder = 0)
        val b = shapeAt(0, 0, 600, 600, zOrder = 0)
        val stroke = strokeAt(0, 0, 600, 600, zOrder = 1)
        val set = realSet(listOf(a, b, stroke), backgroundScope)

        val resolution = set.resolve(pageId, PointEMU(Emu(300), Emu(300)))

        assertSame(b, resolution!!.element)
    }

    /**
     * L-S2-2 대조 leg — 점이 손글씨에만 속하면(도형 bounds 밖) `resolve` 는 null 이다. 후보 한정이
     * 없는 곳에 hit 를 만들어 내지 않음을 본다(후보 한정 전후 모두 GREEN).
     */
    @Test
    fun `L-S2-2 점이 손글씨에만 속하면 resolve 는 null 이다`() = runTest {
        val shape = shapeAt(100, 100, 500, 500, zOrder = 0)
        val stroke = strokeAt(0, 0, 600, 600, zOrder = 1)
        val set = realSet(listOf(shape, stroke), backgroundScope)

        val resolution = set.resolve(pageId, PointEMU(Emu(550), Emu(550)))

        assertNull(resolution)
    }

    @Test
    fun `선택 중인 이미지는 첫 선택 후보가 아니다 — 같은 점의 resolve 는 null`() = runTest {
        val image = imageAt(0, 0, 4_000_000, 3_000_000, zOrder = 0)
        val set = realSet(listOf(image), backgroundScope)
        set.imageController.select(image.id)

        assertNull(set.resolve(pageId, PointEMU(Emu(3_500_000), Emu(2_500_000))))
    }

    /** 대조 leg — 선택이 없으면 같은 점이 그 이미지의 첫 선택이다. */
    @Test
    fun `선택이 없으면 같은 점의 resolve 는 그 이미지`() = runTest {
        val image = imageAt(0, 0, 4_000_000, 3_000_000, zOrder = 0)
        val set = realSet(listOf(image), backgroundScope)

        val resolution = set.resolve(pageId, PointEMU(Emu(3_500_000), Emu(2_500_000)))

        assertSame(image, resolution!!.element)
        assertSame(set.imageController, resolution.controller)
    }

    @Test
    fun `선택 중인 이미지 아래 도형이 같은 점에 있으면 resolve 는 그 도형`() = runTest {
        val shape = shapeAt(3_000_000, 2_000_000, 3_800_000, 2_800_000, zOrder = 0)
        val image = imageAt(0, 0, 4_000_000, 3_000_000, zOrder = 1)
        val set = realSet(listOf(shape, image), backgroundScope)
        set.imageController.select(image.id)

        val resolution = set.resolve(pageId, PointEMU(Emu(3_500_000), Emu(2_500_000)))

        assertSame(shape, resolution!!.element)
        assertSame(set.shapeController, resolution.controller)
    }

    // ========================================
    // Fixtures
    // ========================================

    private fun imageAt(left: Int, top: Int, right: Int, bottom: Int, zOrder: Int): ImageElement =
        testImage(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(left.toLong()), Emu(top.toLong()), Emu(right.toLong()), Emu(bottom.toLong())),
            zOrder = zOrder,
            media = testMedia("media/img-candidate-guard.png"),
            mimeType = "image/png"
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

    private fun strokeAt(left: Int, top: Int, right: Int, bottom: Int, zOrder: Int): StrokeElement {
        val bounds = RectEMU(Emu(left.toLong()), Emu(top.toLong()), Emu(right.toLong()), Emu(bottom.toLong()))
        return testStroke(
            id = ElementId.generate(),
            bounds = bounds,
            zOrder = zOrder,
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 2.0f,
            points = listOf(
                StrokePoint(x = bounds.left, y = bounds.top, pressure = 0.5f, timestamp = 0L),
                StrokePoint(x = bounds.right, y = bounds.bottom, pressure = 0.5f, timestamp = 1L)
            )
        )
    }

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
