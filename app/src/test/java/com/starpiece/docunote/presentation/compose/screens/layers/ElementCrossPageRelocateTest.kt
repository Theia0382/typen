package com.starpiece.docunote.presentation.compose.screens.layers

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.element.ElementControllerSet
import com.starpiece.docunote.application.viewmodel.element.ElementTransformController
import com.starpiece.docunote.application.viewmodel.element.ImageCropGeometry
import com.starpiece.docunote.application.viewmodel.element.ImageElementRebuilder
import com.starpiece.docunote.application.viewmodel.element.ShapeElementRebuilder
import com.starpiece.docunote.domain.document.findOwnerPageId
import com.starpiece.docunote.domain.document.findPage
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngineImpl
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.image.model.ImageCrop
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.gesture.HitTarget
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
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

/**
 * cross-page element 이동 통합 정합 가드 (AC3 / D5-B relocate commit).
 *
 * # 겨냥 결함
 *
 * owner page(P1) 위 element 를 다른 band(P2) 로 mid-drag 하면 [reattributeOwnerIfCrossedBand] 가
 * 중심이 넘어간 프레임에서 [ElementTransformController.rebaseOwner] 로 owner 를 P2 로 재귀속하고
 * geometry 를 P2 page-local 로 rebase 한다(조작 중 dispatch 0). 그러나 release 시
 * [ElementTransformController.finishTransform] 가 same-page 전용 [EditorCommand.ReplaceOverlay] 로만
 * commit 하면, 대상 page(P2)에 element id 가 부재하여 engine 이 NoOp 이 되거나(cross-page relocate
 * 불가) committed owner(P1)에 P2-local geometry 를 박제하여 element 가 owner page 를 가로지르지 못한다.
 *
 * # 관측 (D6 독립 리터럴 + guard-first pre-fix RED)
 *
 * 실 [ViewportManagerImpl] resolver 를 [resolveHit] → [executeElementGrab] → [executeElementDrag]
 * seam 에 결합해 owner=P1 element 를 P2 로 넘기는 mid-drag 를 실제로 구동한다([ElementSelfHitGrabSeedTest]
 * 선례 하네스). 세 관측을 독립 리터럴로 봉인한다:
 *
 * - **① 크로싱 연속**: 재귀속 프레임의 rebase 전/후 ephemeral 중심의 **content-global 절대위치**가
 *   연속(tolerance 내)임을 확인한다 — rebase 가 순수 좌표계 이동(절대 위치 불변)이라는 불변식을
 *   재유도 없이 값 대조로 관측한다.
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

    /** A4 세로 높이(EMU) — P1/P2 band 경계. fixture 리터럴(누적 산출점 미유도). */
    private val a4HeightEmu = PageSize.A4.heightEmu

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
        viewportManager = ViewportManagerImpl()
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

        // ① 크로싱 연속 — rebase 전/후 중심의 content-global 절대위치(px)가 연속(X·Y 공히).
        assertThat(abs(ctx.preRebaseCenterGlobalPxX - ctx.postRebaseCenterGlobalPxX))
            .isLessThan(continuityTolPx)
        assertThat(abs(ctx.preRebaseCenterGlobalPxY - ctx.postRebaseCenterGlobalPxY))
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
        // 종착 center content-global Y = 10,200,000 + pixelToEMU(200px); P2-local = 그 값 - A4 높이.
        val expectedGlobalCenterY = 10_200_000L + CoordinateSystem.pixelToEMU(200f, dpi)
        val expectedP2LocalCenterY = expectedGlobalCenterY - a4HeightEmu
        assertThat(abs(effectiveCenterY - expectedP2LocalCenterY)).isAtMost(geomTolEmu)
        // clip 미절단 — 실제 geometry 가 P2 page 경계 안(owner 귀속과 별도 assert).
        assertThat(effectiveTop).isAtLeast(0L)
        assertThat(effectiveBottom).isAtMost(a4HeightEmu)
    }

    /**
     * shape 케이스와 대칭 — owner=P1 ImageElement 를 P2 로 mid-drag → release relocate owner==P2 +
     * 종착 geometry P2-local 리터럴. relocate/rebase/finishTransform 는 [ElementTransformController]<E>
     * generic 이므로 image 도 shape 와 동일 경로를 타야 함을 봉인한다(Planning §2.6 shape·image 대칭).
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

        // ① 크로싱 연속(X·Y 공히).
        assertThat(abs(ctx.preRebaseCenterGlobalPxX - ctx.postRebaseCenterGlobalPxX))
            .isLessThan(continuityTolPx)
        assertThat(abs(ctx.preRebaseCenterGlobalPxY - ctx.postRebaseCenterGlobalPxY))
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
        val expectedP2LocalCenterY = expectedGlobalCenterY - a4HeightEmu
        assertThat(abs(effectiveCenterY - expectedP2LocalCenterY)).isAtMost(geomTolEmu)
        assertThat(effectiveTop).isAtLeast(0L)
        assertThat(effectiveBottom).isAtMost(a4HeightEmu)
    }

    /**
     * off-center crop ImageElement 의 cross-band 재귀속 — band 배정 기준점이 가시 crop-window 중심
     * (`bounds.center + offset`)임을 봉인한다. crop 이미지 회전/재귀속 pivot 을 가시 중심으로 통일한
     * 뒤(F 중심 폐기), cross-page relocate 가 소비하는 중심 SSoT([ElementTransformController.rotationCenter])
     * 도 가시 중심을 따라야 한다. off-center crop 은 `F.center ≠ bounds.center` 이므로, 만약 회귀로 pivot
     * 이 F 중심으로 되돌아가면 band 배정 기준점이 어긋난다 — 본 가드는 (i) rotationCenter 가 가시 중심이고
     * F 중심과 상이함을 실측하고, (ii) 그 가시 중심 기준으로 relocate 가 P2 로 귀속됨을 봉인한다.
     */
    @Test
    fun `off-center crop image dragged across band relocates by visible crop-window center`() = runTest {
        val image = imageAtCropped(
            left = 1_000_000, top = 10_000_000, right = 1_400_000, bottom = 10_400_000,
            crop = ImageCrop(left = 0.1f, top = 0.2f, right = 0.5f, bottom = 0.6f)
        )
        val (document, page1, page2) = docWith(image)
        documentFlow.value = document

        val ctx = context(backgroundScope, document, useImage = true)
        ctx.controller.select(image.id)

        // (i) band 배정 SSoT = 가시 crop-window 중심(bounds.center + offset), F 중심 아님.
        val visibleCenter = ctx.controller.rotationCenter()!!
        assertThat(visibleCenter.x).isEqualTo(1_200_000L)   // bounds.center.x + offset(0).
        assertThat(visibleCenter.y).isEqualTo(10_200_000L)  // bounds.center.y + offset(0).
        val fFrame = ImageCropGeometry.uncrop(image.bounds, image.style.crop)
        // off-center crop 판별력 — F 중심이 가시 중심과 실제로 다름(가드 teeth 확보).
        assertThat(abs(fFrame.centerY - visibleCenter.y)).isGreaterThan(geomTolEmu)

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

        // (ii) 가시 중심 기준 band 크로싱 → P2 재귀속.
        assertThat(ctx.rebaseCount).isEqualTo(1)
        assertThat(ctx.controller.ephemeralOwnerPageId.value).isEqualTo(page2.id)
        assertThat(abs(ctx.preRebaseCenterGlobalPxX - ctx.postRebaseCenterGlobalPxX))
            .isLessThan(continuityTolPx)
        assertThat(abs(ctx.preRebaseCenterGlobalPxY - ctx.postRebaseCenterGlobalPxY))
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
                dpi = dpi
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
        ImageElement(
            id = ElementId.generate(),
            bounds = RectEMU(left.toLong(), top.toLong(), right.toLong(), bottom.toLong()),
            zOrder = 0,
            referenceKey = "media/test-image.png",
            mimeType = "image/png",
            transform = ElementTransform.IDENTITY
        )

    private fun imageAtCropped(
        left: Int, top: Int, right: Int, bottom: Int, crop: ImageCrop
    ): ImageElement =
        ImageElement(
            id = ElementId.generate(),
            bounds = RectEMU(left.toLong(), top.toLong(), right.toLong(), bottom.toLong()),
            zOrder = 0,
            referenceKey = "media/test-image-cropped.png",
            mimeType = "image/png",
            transform = ElementTransform.IDENTITY,
            style = ImageStyle(border = null, crop = crop)
        )

    /** owner=P1(A4) + P2(A4) fixture. element 는 P1 overlays 에만 귀속. */
    private fun docWith(element: com.starpiece.docunote.domain.document.model.PageElement): Triple<Document, PermanentPage, PermanentPage> {
        val page1 = page(PageId.generate(), listOf(element))
        val page2 = page(PageId.generate(), emptyList())
        val document = Document(id = DocumentId.generate(), pages = listOf(page1, page2), metadata = null)
        return Triple(document, page1, page2)
    }

    private fun page(pageId: PageId, overlays: List<com.starpiece.docunote.domain.document.model.PageElement>): PermanentPage {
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
