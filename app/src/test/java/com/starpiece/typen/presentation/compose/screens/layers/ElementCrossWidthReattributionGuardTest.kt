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

/**
 * 폭이 다른 page 사이 cross-band 재귀속의 가로 원점 차분 정합 가드 — element 를 문서 최대 폭
 * 중심축에서 벗어난 폭의 page 사이로 끌 때, 가로로는 손가락 아래에서 무점프로 연속 이동해야 한다
 * (세로는 새 page 사각형 안으로 들어오는 전환 이동이 있다 — 도형·이미지 배치 경계).
 *
 * # 겨냥 결함
 *
 * [reattributeOwnerToPointerBand] 가 band 크로싱 프레임에서 [ElementTransformController.rebaseOwner]
 * 를 세로 변위만으로 호출하면(가로 원점 차분 누락), owner-local X 가 옛 owner 기준 그대로 남는다.
 * 두 owner page 의 가로 원점이 다르면(문서 최대 폭 중심축 정렬) 그 그대로 남은 X 는 새 owner 기준
 * 절대 위치가 어긋난다 — 손가락 아래에서 element 가 가로로 점프한다.
 *
 * # 관측 (독립 리터럴 + guard-first pre-fix RED)
 *
 * page0(A4 가로, 문서 최대 폭 — 원점 X = 0)의 shape 를 **수직으로만** 끌어 page1(A4 세로, 원점 X =
 * 1,566,000 EMU) 로 횡단시킨다. 가로 이동이 전혀 없었으므로 절대 content-global X 는 불변이어야
 * 하고, owner-local X 는 두 원점의 차만큼 움직여야 한다 — [ElementTransformController.rebaseOwner]
 * 를 이 테스트는 직접 참조하지 않는다(mock/spy 없이 실 [reattributeOwnerToPointerBand] 경로를
 * 그대로 구동해 결과만 본다).
 *
 * - **owner-local X**: rebase 후 [ElementTransformController.rotationCenter] 의 X 가
 *   3,434,000 EMU(= grab 시점 owner-local X 5,000,000 + ΔX(0 − 1,566,000)).
 * - **절대 X 왕복**: 그 owner-local 점을 [ViewportManagerImpl.pageLocalToContentGlobalEMU] 로 새
 *   owner(page1) 기준 content-global 로 되돌리면 5,000,000 EMU(가로 이동 0 이 보존).
 *
 * pre-fix([reattributeOwnerToPointerBand] 가 Y 변위만 넘기는 상태)에서는 owner-local X 가
 * 5,000,000 로 남아 위 두 리터럴 모두 어긋난다(RED).
 *
 * 역방향(좁은 page → 넓은 page)도 같은 차분이 부호만 바뀌어 성립해야 한다 — page0(A4 세로, 원점
 * X = 1,566,000 EMU)의 owner-local X 3,434,000(= content-global 5,000,000) shape 를 수직으로만 끌어
 * page1(A4 가로, 원점 X = 0)로 넘기면 owner-local X 가 5,000,000(= 3,434,000 + ΔX(1,566,000 − 0))
 * 이 되고, 새 owner 기준 content-global 도 5,000,000 이다. 차분을 빠뜨리면 owner-local X 가
 * 3,434,000 에 남는다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ElementCrossWidthReattributionGuardTest : BaseTest() {

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var documentFlow: MutableStateFlow<Document>
    private lateinit var viewportManager: ViewportManagerImpl

    private val dpi = CoordinateSystem.DEFAULT_DPI // 160f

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

    @Test
    fun `수직 전용 크로싱 — owner-local X 가 원점 차분으로 가로 절대 위치를 보존한다`() = runTest {
        // page0 = A4 가로(문서 최대 폭, 원점 X = 0) · page1 = A4 세로(원점 X = 1,566,000 EMU).
        val shape = shapeAt(left = 4_800_000, top = 6_800_000, right = 5_200_000, bottom = 7_200_000)
        val page0 = page(PageId.generate(), PageSize.A4.transposed(), listOf(shape))
        val page1 = page(PageId.generate(), PageSize.A4, emptyList())
        val document = Document(id = DocumentId.generate(), pages = listOf(page0, page1), metadata = null)
        documentFlow.value = document

        // down = shape 중심(owner=page0, 원점 X=0 이라 content px == owner-local px).
        val shapeController = grabAndDragVertically(
            document = document,
            shape = shape,
            downX = CoordinateSystem.emuToPixel(5_000_000L, dpi),
            downY = CoordinateSystem.emuToPixel(7_000_000L, dpi),
            scope = backgroundScope
        )

        assertThat(shapeController.ephemeralOwnerPageId.value).isEqualTo(page1.id)

        val ownerLocalCenter = shapeController.rotationCenter()!!
        assertThat(abs(ownerLocalCenter.x - 3_434_000L)).isAtMost(2L)

        val globalCenter =
            viewportManager.pageLocalToContentGlobalEMU(document, page1.id, ownerLocalCenter, dpi)
        assertThat(abs(globalCenter.x - 5_000_000L)).isAtMost(2L)
    }

    @Test
    fun `역방향 수직 크로싱 — 좁은 page 에서 넓은 page 로 넘어가도 가로 절대 위치를 보존한다`() = runTest {
        // page0 = A4 세로(원점 X = 1,566,000 EMU) · page1 = A4 가로(문서 최대 폭, 원점 X = 0).
        //   shape 중심 owner-local (3,434,000, 10,400,000) — content-global X 5,000,000, page0 하단
        //   (높이 10,692,000) 근처라 아래로 100px(571,500 EMU) 끌면 band 가 page1 로 바뀐다.
        val shape = shapeAt(left = 3_234_000, top = 10_200_000, right = 3_634_000, bottom = 10_600_000)
        val page0 = page(PageId.generate(), PageSize.A4, listOf(shape))
        val page1 = page(PageId.generate(), PageSize.A4.transposed(), emptyList())
        val document = Document(id = DocumentId.generate(), pages = listOf(page0, page1), metadata = null)
        documentFlow.value = document

        // down X = content-global 5,000,000 EMU(= page0 원점 X 1,566,000 + owner-local 3,434,000).
        val shapeController = grabAndDragVertically(
            document = document,
            shape = shape,
            downX = CoordinateSystem.emuToPixel(5_000_000L, dpi),
            downY = CoordinateSystem.emuToPixel(10_400_000L, dpi),
            scope = backgroundScope
        )

        assertThat(shapeController.ephemeralOwnerPageId.value).isEqualTo(page1.id)

        val ownerLocalCenter = shapeController.rotationCenter()!!
        assertThat(abs(ownerLocalCenter.x - 5_000_000L)).isAtMost(2L)

        val globalCenter =
            viewportManager.pageLocalToContentGlobalEMU(document, page1.id, ownerLocalCenter, dpi)
        assertThat(abs(globalCenter.x - 5_000_000L)).isAtMost(2L)
    }

    /**
     * 좁은 page 옆 회색으로 끌기 — page0(A4 가로, 최대 폭)의 오른쪽 도형을 수직으로만 끌어
     * page1(A4 세로, 원점 X 1,566,000 EMU)로 넘기면, 포인터는 page1 오른쪽 변(content X 9,126,000)
     * 바깥 회색에 있어도 band 는 세로로만 정해져 owner = page1 이고, 가시 right 가 page1 오른쪽 변
     * (page1-local 7,560,000)에 멈춘다. pre-fix 는 가로 절대 위치를 보존해 page1-local right =
     * 9,400,000 − 1,566,000 = 7,834,000 (page1 밖).
     */
    @Test
    fun `좁은 page 옆 회색으로 끌면 좁은 page 오른쪽 변에 멈춘다`() = runTest {
        val shape = shapeAt(left = 9_000_000, top = 6_800_000, right = 9_400_000, bottom = 7_200_000)
        val page0 = page(PageId.generate(), PageSize.A4.transposed(), listOf(shape))
        val page1 = page(PageId.generate(), PageSize.A4, emptyList())
        val document = Document(id = DocumentId.generate(), pages = listOf(page0, page1), metadata = null)
        documentFlow.value = document

        val shapeController = grabAndDragVertically(
            document = document,
            shape = shape,
            downX = CoordinateSystem.emuToPixel(9_200_000L, dpi),
            downY = CoordinateSystem.emuToPixel(7_000_000L, dpi),
            scope = backgroundScope
        )

        assertThat(shapeController.ephemeralOwnerPageId.value).isEqualTo(page1.id)
        // 잉크(기본 2pt 돌출 12,700)가 좁은 page 오른쪽 변 7,560,000 에 닿는다 → 가시 right 7,547,300.
        assertThat(shapeController.selectedElement.value!!.displayBoundsEmu().right).isEqualTo(7_547_300L)
    }

    /**
     * [shape] 를 select → 실 [resolveHit] → [executeElementGrab] → [executeElementDrag] 사슬로 down
     * (downX, downY) 에서 **수직으로만** 100px · 200px 끌고, 그 shape 의 컨트롤러를 돌려준다
     * (IDENTITY transform — content px == 화면 px).
     */
    private fun grabAndDragVertically(
        document: Document,
        shape: ShapeElement,
        downX: Float,
        downY: Float,
        scope: CoroutineScope
    ): ElementTransformController<ShapeElement> {
        val shapeController =
            ElementTransformController(editorViewModel, ShapeElementRebuilder(), ShapeElement::class, scope)
        val imageController =
            ElementTransformController(editorViewModel, ImageElementRebuilder(), ImageElement::class, scope)
        val set = ElementControllerSet(shapeController, imageController)
        val session = ElementManipulationSession()

        // shape 를 select 해 self-body 판정 경로(page-agnostic)로 grab 한다 — 미선택 첫 tap 의
        // hitTestOverlay 배선은 본 가드의 관심사가 아니다.
        shapeController.select(shape.id)

        val down = PointPx(downX, downY)

        val hit = resolveHit(
            documentProvider = { document },
            downPosition = down,
            elementControllers = set,
            inputCoordinateResolver = viewportManager,
            transformStateProvider = { TransformState.IDENTITY },
            transformOriginScreenXProvider = { 0f },
            transformOriginScreenYProvider = { 0f },
            dpi = dpi,
            elementHandleHitRadiusPx = 24f,
            elementRotationHandleOffsetPx = 40f
        )
        assertThat(hit).isInstanceOf(HitTarget.Element::class.java)
        val element = hit as HitTarget.Element
        assertThat(element.grabbedHandle).isNull()
        assertThat(element.elementId).isEqualTo(shape.id)

        executeElementGrab(element, set, session, { document }, viewportManager, dpi)

        // 수직으로만 200px 끌어(가로 이동 0) page1 로 횡단.
        val frames = listOf(down, PointPx(downX, downY + 100f), PointPx(downX, downY + 200f))
        frames.forEach { pos ->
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
        return shapeController
    }

    private fun shapeAt(left: Long, top: Long, right: Long, bottom: Long): ShapeElement =
        ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(left, top, right, bottom),
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(left, top), PointEMU(right, bottom))
            ),
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform.IDENTITY
        )

    private fun page(pageId: PageId, pageSize: PageSize, overlays: List<PageElement>): PermanentPage {
        val base = Document.createEmpty().pages.first() as PermanentPage
        return PermanentPage(
            id = pageId,
            pageSettings = PageSettings(
                pageSize = pageSize,
                margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
            ),
            overlays = overlays,
            flow = base.flow,
            ephemeralPageIds = emptyList()
        )
    }
}
