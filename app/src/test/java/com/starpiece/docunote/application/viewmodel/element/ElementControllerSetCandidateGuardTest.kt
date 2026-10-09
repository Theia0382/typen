package com.starpiece.docunote.application.viewmodel.element

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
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
import com.starpiece.docunote.testStroke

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
        ElementTransformController(editorViewModel, ShapeElementRebuilder(), ShapeElement::class, scope)

    private fun imageController(scope: kotlinx.coroutines.CoroutineScope) =
        ElementTransformController(editorViewModel, ImageElementRebuilder(), ImageElement::class, scope)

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
            cacheConfig = LayoutCacheConfig.default()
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

        val resolution = set.resolve(pageId, PointEMU(300, 300))

        assertSame(shape, resolution!!.element)
        assertSame(set.shapeController, resolution.controller)
    }

    @Test
    fun `G-S2-4 동률 겹침 층인 도형 두 개 위 손글씨가 있어도 도형 중 합성 순서 최상위가 hit 된다`() = runTest {
        val a = shapeAt(0, 0, 600, 600, zOrder = 0)
        val b = shapeAt(0, 0, 600, 600, zOrder = 0)
        val stroke = strokeAt(0, 0, 600, 600, zOrder = 1)
        val set = realSet(listOf(a, b, stroke), backgroundScope)

        val resolution = set.resolve(pageId, PointEMU(300, 300))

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

        val resolution = set.resolve(pageId, PointEMU(550, 550))

        assertNull(resolution)
    }

    // ========================================
    // Fixtures
    // ========================================

    private fun shapeAt(left: Int, top: Int, right: Int, bottom: Int, zOrder: Int): ShapeElement =
        ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(left.toLong(), top.toLong(), right.toLong(), bottom.toLong()),
            zOrder = zOrder,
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

    private fun strokeAt(left: Int, top: Int, right: Int, bottom: Int, zOrder: Int): StrokeElement {
        val bounds = RectEMU(left.toLong(), top.toLong(), right.toLong(), bottom.toLong())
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
