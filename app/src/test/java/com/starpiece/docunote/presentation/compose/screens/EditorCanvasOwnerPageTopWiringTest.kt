package com.starpiece.docunote.presentation.compose.screens

import android.graphics.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.ImageViewModel
import com.starpiece.docunote.application.viewmodel.ShapeViewModel
import com.starpiece.docunote.application.viewmodel.element.ElementTransformMode
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ImageRenderer
import com.starpiece.docunote.presentation.rendering.InputCoordinateResolver
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.ShapeRenderer
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * N-1 봉인 — owner≠첫-page(비-P0) element 의 ephemeral 렌더 owner pageTop 주입 경로를 **실
 * [EditorCanvas] 호스팅** 으로 구동해, EditorCanvas 의 remember-블록
 * (`effectiveOwnerPageId = ephemeralOwnerPageId ?: findOwnerPageId` →
 * [InputCoordinateResolver.pageTopContentPx]) 이 산출해 [ShapeLayer]/[ImageLayer] 의
 * `ownerPageTopContentPx` 파라미터로 주입하는 값을 관측한다.
 *
 * # 무엇을 봉인하는가 (기존 가드와의 차이)
 *
 * [com.starpiece.docunote.presentation.compose.screens.layers.ElementLayerOwnerPageTopRenderTest]
 * 는 `drawShapeLayerContent` / `drawImageLayerContent` 에 `ownerPageTopContentPx` 를 **직접
 * 주입** 해 draw translate 를 검증한다 — EditorCanvas 의 remember-블록(effective owner 해석 →
 * pageTopContentPx 산출 → 파라미터 결선)을 **우회** 한다. 같은 파일의 배선 가드는 resolver
 * 를 **고립** 호출한다. [EditorCanvasRealHostingPlacementTest] 는 shape/imageViewModel·renderer
 * 를 전부 null 로 두어 element 레이어를 **미구동** 한다.
 *
 * 본 테스트는 그 세 seam 사이의 **합성 경로** 를 봉인한다: 실 EditorCanvas 를 비-null
 * shapeViewModel/imageViewModel + renderer 로 호스팅하고, 선택 element 를 owner≠band(P1, A5)
 * 로 두어, remember-블록이 **선택 element 로부터** owner 를 [Document.findOwnerPageId] 로 해석해
 * resolver 를 그 owner 로 호출하고 그 반환값이 곧 레이어에 주입되는 값임을 관측한다.
 *
 * # 오라클 설계 (Compose oracle 원칙)
 *
 * - **실 산출 경로 구동(직접 주입 우회 금지)**: [RecordingInputCoordinateResolver] 로 실
 *   [ViewportManagerImpl] 을 감싸 EditorCanvas 가 실제 호출한 [pageTopContentPx] 의 (pageId,
 *   반환값) 를 캡처한다. 테스트가 translate 를 스스로 넣지 않는다 — code-under-test 가 산출한
 *   값을 캡처한다.
 * - **독립 리터럴**: 기대 pageTop 을 owner(P1) 앞 첫 page(A4) 높이로부터
 *   [CoordinateSystem.emuToPixel] **단일 변환** 으로 산출한 [ownerP1TopPx] 로 고정한다 — 누적
 *   loop 재유도 없음, resolver 재호출로 기대값 유도 없음.
 * - **owner≠band 확증**: 캡처된 pageId 가 첫 page(P0) 가 **아님** 을 함께 단언해, 첫-page
 *   fallback(pageTop=0) 이 아니라 실제 비-P0 owner 가 해석되었음을 봉인한다.
 *
 * # pre-fix RED
 *
 * owner pageTop 주입 이전에는 EditorCanvas 에 이 remember-블록이 없어 resolver 가 선택
 * element 의 owner 로 호출되지 않았다(주입값 0 / 미결선). 그 상태에서는 캡처가 0 건이므로
 * "owner=P1 로 [ownerP1TopPx] 호출" 단언이 구조적으로 실패(RED)한다.
 *
 * # 환경
 *
 * landscape viewport + A4(P0)·A5(P1) 2-page 문서. 선택 element 는 P1(A5) 에 존재하여
 * findOwnerPageId 가 P1 을 해석하고 그 pageTop = 앞선 A4 높이(px) 다. 페이지 마진 0 —
 * content 높이 = page 높이(px) 로 리터럴 산출을 단순화한다(배선 가드 fixture 와 동형).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class EditorCanvasOwnerPageTopWiringTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val dpi = CoordinateSystem.DEFAULT_DPI

    /**
     * owner(P1) pageTop 독립 리터럴 = 앞선 첫 page(A4) 높이의 content pixel. 누적 loop 재유도
     * 없이 단일 page 높이 변환([CoordinateSystem.emuToPixel])으로 산출한다. Robolectric 기본
     * density(1.0) → EditorCanvas 내부 dpi = 160 = [CoordinateSystem.DEFAULT_DPI] 이므로
     * production 이 산출하는 반환값과 동일 좌표계다.
     */
    private val ownerP1TopPx = CoordinateSystem.emuToPixel(PageSize.A4.heightEmu, dpi)

    private val viewportWidth = 2000
    private val viewportHeight = 1400

    // ==================== ShapeLayer 주입 경로 ====================

    @Test
    fun editorCanvas_injectsOwnerPageTop_forShapeSelectedOnNonFirstPage() {
        val shape = shapeAt(0, 0, 1000, 1000)
        val document = twoPageDocWithOwnerOnPage1(shape)
        val ownerPageId = document.pages[1].id

        val recording = RecordingInputCoordinateResolver(ViewportManagerImpl())
        val shapeViewModel = mockk<ShapeViewModel>(relaxed = true) {
            every { shapeMode } returns MutableStateFlow(ElementTransformMode.SELECTED)
            every { selectedShapeElement } returns MutableStateFlow(shape)
            every { shapeEphemeralOwnerPageId } returns MutableStateFlow<PageId?>(null)
            every { liveShapeState } returns MutableStateFlow(null)
        }

        composeTestRule.setContent {
            val density = LocalDensity.current
            Box(
                modifier = Modifier.requiredSize(
                    width = with(density) { viewportWidth.toDp() },
                    height = with(density) { viewportHeight.toDp() }
                )
            ) {
                EditorCanvas(
                    document = document,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculator = recording.delegate,
                    inputCoordinateResolver = recording,
                    positionCalculator = mockk<PositionCalculator>(relaxed = true),
                    shapeViewModel = shapeViewModel,
                    shapeRenderer = mockk<ShapeRenderer>(relaxed = true),
                    modifier = Modifier.requiredSize(
                        width = with(density) { viewportWidth.toDp() },
                        height = with(density) { viewportHeight.toDp() }
                    )
                )
            }
        }
        composeTestRule.waitForIdle()

        assertOwnerPageTopInjected(recording, ownerPageId, firstPageId = document.pages[0].id)
    }

    // ==================== ImageLayer 주입 경로 ====================

    @Test
    fun editorCanvas_injectsOwnerPageTop_forImageSelectedOnNonFirstPage() {
        val image = imageAt(0, 0, 1000, 1000)
        val document = twoPageDocWithOwnerOnPage1(image)
        val ownerPageId = document.pages[1].id

        val recording = RecordingInputCoordinateResolver(ViewportManagerImpl())
        val imageViewModel = mockk<ImageViewModel>(relaxed = true) {
            every { imageMode } returns MutableStateFlow(ElementTransformMode.SELECTED)
            every { selectedImageElement } returns MutableStateFlow(image)
            every { imageEphemeralOwnerPageId } returns MutableStateFlow<PageId?>(null)
        }

        composeTestRule.setContent {
            val density = LocalDensity.current
            Box(
                modifier = Modifier.requiredSize(
                    width = with(density) { viewportWidth.toDp() },
                    height = with(density) { viewportHeight.toDp() }
                )
            ) {
                EditorCanvas(
                    document = document,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculator = recording.delegate,
                    inputCoordinateResolver = recording,
                    positionCalculator = mockk<PositionCalculator>(relaxed = true),
                    imageViewModel = imageViewModel,
                    imageRenderer = mockk<ImageRenderer>(relaxed = true),
                    modifier = Modifier.requiredSize(
                        width = with(density) { viewportWidth.toDp() },
                        height = with(density) { viewportHeight.toDp() }
                    )
                )
            }
        }
        composeTestRule.waitForIdle()

        assertOwnerPageTopInjected(recording, ownerPageId, firstPageId = document.pages[0].id)
    }

    // ==================== 공통 단언 ====================

    /**
     * EditorCanvas 가 실제로 호출한 [InputCoordinateResolver.pageTopContentPx] 캡처가
     * owner(비-P0) page 로 [ownerP1TopPx] 를 산출했음을 봉인한다.
     *
     * - owner page 로의 호출이 존재(선택 element → findOwnerPageId 해석)한다.
     * - 그 반환값이 독립 리터럴 [ownerP1TopPx] 와 일치(올바른 좌표계/누적)한다.
     * - owner page 가 첫 page(P0) 가 아니다(첫-page fallback pageTop=0 이 아님 — owner≠band 확증).
     */
    private fun assertOwnerPageTopInjected(
        recording: RecordingInputCoordinateResolver,
        ownerPageId: PageId,
        firstPageId: PageId
    ) {
        val ownerCall = recording.pageTopCalls.firstOrNull { it.pageId == ownerPageId }
        assertThat(ownerCall).isNotNull()
        assertThat(ownerCall!!.result).isEqualTo(ownerP1TopPx)
        assertThat(ownerPageId).isNotEqualTo(firstPageId)
    }

    // ==================== 지원 타입 / fixture ====================

    /** 실 [ViewportManagerImpl] 을 감싸 [pageTopContentPx] 호출을 캡처하는 데코레이터(실 산출 위임). */
    private class RecordingInputCoordinateResolver(
        val delegate: ViewportManagerImpl
    ) : InputCoordinateResolver by delegate {

        data class PageTopCall(val pageId: PageId, val result: Float?)

        val pageTopCalls = mutableListOf<PageTopCall>()

        override fun pageTopContentPx(document: Document, pageId: PageId, dpi: Float): Float? {
            val result = delegate.pageTopContentPx(document, pageId, dpi)
            pageTopCalls.add(PageTopCall(pageId, result))
            return result
        }
    }

    /** 페이지 본문 draw 를 하지 않는 no-op [RenderingPipeline] — 본 봉인은 배선 값 관측이라 draw 불요. */
    private class NoOpRenderingPipeline : RenderingPipeline {
        override fun renderPage(
            canvas: Canvas,
            document: Document,
            page: com.starpiece.docunote.domain.document.model.Page,
            mediaContext: RenderMediaContext
        ) { /* no-op */ }

        override fun renderDocument(
            document: Document,
            mediaContext: RenderMediaContext,
            onPageBegin: (page: com.starpiece.docunote.domain.document.model.Page, pageIndex: Int) -> Canvas,
            onPageEnd: (page: com.starpiece.docunote.domain.document.model.Page, pageIndex: Int) -> Unit
        ) { /* no-op */ }

        override fun renderViewport(
            canvas: Canvas,
            document: Document,
            viewportPages: List<PageViewport>,
            mediaContext: RenderMediaContext,
            skipElementIds: Set<ElementId>
        ) { /* no-op */ }

        override fun invalidateAllCaches() { /* no-op */ }
    }

    /** owner element 를 page-index 1(A5) 에 둔 A4·A5 2-page 문서 — 앞선 A4 하나가 owner pageTop 을 만든다. */
    private fun twoPageDocWithOwnerOnPage1(owner: PageElement): Document {
        val page0 = page(PageId.generate(), PageSize.A4, emptyList())
        val page1 = page(PageId.generate(), PageSize.A5, listOf(owner))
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
            referenceKey = "media/img-test.png",
            mimeType = "image/png",
            transform = ElementTransform.IDENTITY
        )
}
