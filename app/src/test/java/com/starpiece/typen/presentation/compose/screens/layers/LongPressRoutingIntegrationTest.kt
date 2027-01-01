package com.starpiece.typen.presentation.compose.screens.layers

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.element.ElementControllerSet
import com.starpiece.typen.application.viewmodel.element.ElementTransformController
import com.starpiece.typen.application.viewmodel.element.ImageElementRebuilder
import com.starpiece.typen.application.viewmodel.element.ShapeElementRebuilder
import com.starpiece.typen.document.Px
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.ElementId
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
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.core.rendering.InputCoordinateResolver
import com.starpiece.typen.core.rendering.PageLocalHit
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
import com.starpiece.typen.presentation.gesture.DefaultGestureEngine
import com.starpiece.typen.presentation.gesture.GestureAction
import com.starpiece.typen.presentation.gesture.GestureContext
import com.starpiece.typen.presentation.gesture.GestureEvent
import com.starpiece.typen.presentation.gesture.GestureState
import com.starpiece.typen.presentation.gesture.HitTarget
import com.starpiece.typen.presentation.input.InputMode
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
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * `resolveHit`(D1·D2 라우팅) → [DefaultGestureEngine] long-press(Timeout) 모달리티 통합 회귀 테스트.
 *
 * 엔진 단위 테스트([com.starpiece.typen.presentation.gesture.GestureEngineTest])는 손수 만든
 * [HitTarget] 으로 Timeout 전이만 검증하나, 본 통합 테스트는 **`resolveHit` 이 실제로 그 HitTarget 을
 * 산출**해 long-press 경로로 흐르는지를 end-to-end 로 입증한다. D18(element 선택 중 본문
 * long-press) / D2.2(transformed body long-press) 회귀를 차단한다.
 *
 * # 검증 영역
 *
 * - **TC-F2b**: 선택된 element 가 있고 page 안 빈 영역(element body miss)을 long-press →
 *   `resolveHit`→[HitTarget.TextWithElementSelected] → Timeout 시 element 해제 후 단어 선택
 *   (`[ElementDeselect, TextLongPress]` 순서 방출).
 * - **TC-F3c**: 이동/회전된 element 의 **가시 body** long-press → transform-aware `hitTestOverlay`
 *   로 `resolveHit`→[HitTarget.Element] → Timeout 시 [GestureAction.ElementContextMenu]
 *   (`TextLongPress` 누출 없음). raw bounds 로는 miss 였을 가시 위치를 입증한다.
 *
 * # 통합 범위
 *
 * 좌표 변환(px→EMU)은 SSoT([InputCoordinateResolver])라 F2/F3 라우팅과 직교하므로 stub 한다.
 * body hit 은 production [LayoutEngineImpl.hitTestOverlay](transform-aware)를 실제로 호출해
 * TC-F3c 의 역변환 경로를 end-to-end 로 구동한다.
 *
 * # Domain 순수성
 *
 * `hitTestOverlay` 는 Mock [com.starpiece.typen.document.TextMeasurement] /
 * Mock [com.starpiece.typen.document.ILineBreaker] 로 구동(Robolectric 불요).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LongPressRoutingIntegrationTest : BaseTest() {

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var documentFlow: MutableStateFlow<Document>
    private lateinit var resolver: InputCoordinateResolver
    private val engine = DefaultGestureEngine()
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

    private fun shapeController(scope: CoroutineScope) =
        ElementTransformController(editorViewModel, ShapeElementRebuilder(), ShapeElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), scope)

    private fun imageController(scope: CoroutineScope) =
        ElementTransformController(editorViewModel, ImageElementRebuilder(), ImageElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), scope)

    private fun stubResolver(hit: PageLocalHit?) {
        every {
            resolver.screenPixelToPageLocalEMU(any(), any(), any(), any(), any(), any(), any())
        } returns hit
        // page-agnostic 핸들 grab 경로(resolveSelfHandle)가 owner-page-local unclamped 사상을 쓴다.
        // owner==band(단일 page) 최빈 케이스에서 owner-local 은 page-local 과 ≤1 EMU 동치이므로
        // hit.point 로 스텁한다(미스텁 시 relaxed mock 이 (0,0) 을 반환해 origin element 핸들 오검출).
        every {
            resolver.screenPixelToOwnerPageLocalEMU(
                any(), any(), any(), any(), any(), any(), any(), any()
            )
        } returns hit?.point
    }

    private fun resolve(controllers: ElementControllerSet?): HitTarget = InputHitResolver(
        mapping = testMapping({ documentFlow.value }, resolver, 160f),
        elementControllers = controllers,
        lasso = null,
        anchorsProvider = { null },
        metrics = testHitMetrics(
            elementHandleHitRadiusPx = 24f,
            elementRotationHandleOffsetPx = 40f
        )
    ).resolveHit(PointPx(Px(100f), Px(100f)))

    /** down 시점 baking 된 [GestureContext](Touch, long-press 직전 SingleTouch 진입 전제). */
    private fun ctx(hit: HitTarget): GestureContext = GestureContext(
        inputMode = InputMode.TextInput,
        fingerAsPenEnabled = false,
        shapeAvailable = false,
        hitTarget = hit,
        touchSlop = Px(8f)
    )

    /** SingleTouch(대기) 상태에서 long-press Timeout 을 흘려 산출 액션 1개를 반환. */
    private fun longPressActions(hit: HitTarget): List<GestureAction> {
        val singleTouch = GestureState.SingleTouch(PointPx(Px(0f), Px(0f)))
        return engine.process(singleTouch, GestureEvent.Timeout, ctx(hit)).actions
    }

    // =============================================================
    // TC-F2b — 빈 영역 long-press (선택 상태) → element 해제 + 단어 선택
    // =============================================================

    @Test
    fun `TC-F2b 선택 상태 빈 영역 long-press — resolveHit TextWithElementSelected → Timeout ElementDeselect+TextLongPress 순서 방출`() = runTest {
        // 선택된 shape 가 있고 탭점이 element body 밖(self-hit containsBody false + hitTestOverlay
        // null) → resolveHit 가 TextWithElementSelected. SingleTouch + Timeout 전이에서
        // [ElementDeselect, TextLongPress] 를 순서대로 방출해 element 해제 후 단어 선택으로 흐름을
        // 입증한다(선택 상태 long-press 는 no-op 이 아니다).
        val shape = shapeAt(0, 0, 1_000_000, 1_000_000)
        documentFlow.value = documentWith(listOf(shape))
        // bounds(0,0~1000000,1000000) 밖 점 — containsBody false + 모든 handle 반경 밖 + body miss.
        stubResolver(PageLocalHit(pageId, PointEMU(Emu(1_500_000), Emu(1_500_000))))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        sc.select(shape.id)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> null })

        val hit = resolve(set)
        assertThat(hit).isEqualTo(HitTarget.TextWithElementSelected)

        val actions = longPressActions(hit)
        assertThat(actions)
            .containsExactly(GestureAction.ElementDeselect, GestureAction.TextLongPress(PointPx(Px(0f), Px(0f))))
            .inOrder()
    }

    @Test
    fun `TC-F2c 회귀 — 미선택 빈 영역 long-press → resolveHit Text → TextLongPress 정상 유지`() = runTest {
        // 선택이 전혀 없으면 빈 영역 long-press 는 텍스트 영역 의도 → Text → TextLongPress(회귀 0).
        // 미선택 갈래는 D18 후에도 Text → TextLongPress 로 보존된다(대조군).
        stubResolver(PageLocalHit(pageId, PointEMU(Emu(500), Emu(500))))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> null })

        val hit = resolve(set)
        assertThat(hit).isEqualTo(HitTarget.Text)

        val actions = longPressActions(hit)
        assertThat(actions).containsExactly(GestureAction.TextLongPress(PointPx(Px(0f), Px(0f))))
    }

    // =============================================================
    // TC-F3c — transformed element 가시 body long-press → ElementContextMenu
    //          (transform-aware hitTestOverlay end-to-end)
    // =============================================================

    @Test
    fun `TC-F3c 이동된 element 가시 body long-press — resolveHit Element → Timeout ElementContextMenu`() = runTest {
        // 이동된(offset≠0) shape 의 가시 body 를 long-press. resolveHit 이 production
        // LayoutEngineImpl.hitTestOverlay(transform-aware)로 가시 위치를 역변환 hit → Element 산출.
        // Timeout 시 ElementContextMenu 도달(TextLongPress 누출 없음, D2.2). raw bounds 로는 miss 였음.
        val engineForHit = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        // base bounds 중심 (200000,200000). offsetX +200000 → 가시 중심 (400000,200000).
        val baseBounds = RectEMU(Emu(100_000L), Emu(100_000L), Emu(300_000L), Emu(300_000L))
        val shape = shapeOverlay(baseBounds, ElementTransform(offsetX = Emu(200_000L)))
        val (document, hitPageId) = documentWithOverlay(shape)
        documentFlow.value = document

        // 가시 body 위 점 (400000,200000) — raw bounds(X 100000~300000) 밖.
        val visiblePoint = PointEMU(Emu(400_000L), Emu(200_000L))
        stubResolver(PageLocalHit(hitPageId, visiblePoint))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        // resolveHit 의 body 판정이 production transform-aware hitTestOverlay 를 실제로 호출.
        val set = ElementControllerSet(
            sc, ic,
            hitTestOverlay = { pid, point, isCandidate ->
                engineForHit.hitTestOverlay(document, pid, point, isCandidate)
            }
        )

        // 회귀 가드: raw bounds 로는 가시 위치가 miss 였음.
        assertThat(baseBounds.contains(visiblePoint.x, visiblePoint.y)).isFalse()

        val hit = resolve(set)
        assertThat(hit).isInstanceOf(HitTarget.Element::class.java)
        assertThat((hit as HitTarget.Element).elementId).isEqualTo(shape.id)

        val actions = longPressActions(hit)
        assertThat(actions).containsExactly(GestureAction.ElementContextMenu(hit))
        assertThat(actions).doesNotContain(GestureAction.TextLongPress(PointPx(Px(0f), Px(0f))))
    }

    // =============================================================
    // Fixtures
    // =============================================================

    private fun shapeAt(left: Int, top: Int, right: Int, bottom: Int): ShapeElement =
        shapeOverlay(
            RectEMU(Emu(left.toLong()), Emu(top.toLong()), Emu(right.toLong()), Emu(bottom.toLong())),
            ElementTransform.IDENTITY
        )

    private fun shapeOverlay(bounds: RectEMU, transform: ElementTransform): ShapeElement =
        ShapeElement(
            id = ElementId.generate(),
            bounds = bounds,
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(
                    PointEMU(bounds.left, bounds.top),
                    PointEMU(bounds.right, bounds.bottom)
                )
            ),
            style = ShapeStyle.DEFAULT,
            transform = transform
        )

    /** F2b 용 — pageId 고정 단일 page. */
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

    /** F3c 용 — production hitTestOverlay 가 page 를 선택할 수 있도록 margins=0 의 큰 page. */
    private fun documentWithOverlay(overlay: PageElement): Pair<Document, PageId> {
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize(widthEmu = Emu(10_000_000L), heightEmu = Emu(100_000_000L)),
                margins = PageMargins(top = Emu(0L), right = Emu(0L), bottom = Emu(0L), left = Emu(0L))
            ),
            overlays = listOf(overlay),
            flow = TextFlow(listOf(paragraphWith(""))),
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
        return document to page.id
    }

    private fun paragraphWith(text: String): Paragraph = Paragraph(
        id = ParagraphId.generate(),
        format = ParagraphFormat(),
        runs = listOf(Run(id = RunId.generate(), text = text, format = TextFormat()))
    )
}
