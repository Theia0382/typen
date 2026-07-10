package com.starpiece.docunote.presentation.compose.screens.layers

import android.graphics.Canvas
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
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
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.rendering.ImageRenderer
import com.starpiece.docunote.presentation.rendering.PageRenderer
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import com.starpiece.docunote.presentation.rendering.RenderingPipelineImpl
import com.starpiece.docunote.presentation.rendering.ShapeRenderer
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F1 정합 가드 — owner≠첫-page element 의 ephemeral 렌더 레이어(ShapeLayer/ImageLayer)가 owner
 * page 의 pageTop(content pixel)을 draw 좌표에 주입함을 recording Canvas 로 봉인한다(AC2 / AC5).
 *
 * # 결함 (pre-fix)
 *
 * ephemeral 레이어([drawShapeLayerContent] / [drawImageLayerContent])는 `transformState=IDENTITY`
 * + pageTop 미가산이라, owner≠첫-page element 는 **선택 순간부터**(핸들 상시 렌더) 그리고 조작 중
 * (본체 렌더) 잘못된 세로 위치에 그려졌다. committed 경로([RenderingPipelineImpl.renderViewport])는
 * per-page `canvas.translate(0f, pageTopContentPx)` 로 pageTop 을 이미 가산하므로, ephemeral 만
 * pageTop 이 누락되어 핸들/본체가 owner page 밖으로 어긋났다(증상 B).
 *
 * # 오라클 설계
 *
 * - **실 draw 경로 구동(replica 아님)**: @Composable ShapeLayer/ImageLayer 가 호출하는 그 순수 draw
 *   함수([drawShapeLayerContent] / [drawImageLayerContent])를 recording([mockk] relaxed) Canvas 로
 *   직접 구동한다. 테스트가 translate 를 스스로 계산해 넣지 않고, code-under-test 가 주입한 translate
 *   값을 캡처해 검증한다.
 * - **독립 리터럴**: owner=P2(page-index 1) fixture 의 pageTop 기대값을 fixture 의 알려진 첫 page
 *   높이(A4)로부터 [CoordinateSystem.emuToPixel] 로 직접 산출한 concrete 값([ownerP2TopPx])으로
 *   고정한다. 누적 산출점([ViewportManagerImpl.pageTopContentPx])을 호출해 기대값을 유도하지
 *   않는다(forward 재유도 false-green 차단).
 * - **상호 대조 금지**: ephemeral 캡처 값과 committed 캡처 값을 서로 비교하지 않는다 — 각 경로가
 *   각자 독립 리터럴([ownerP2TopPx])과 대조한다.
 * - **두 draw 상태**: ① ephemeral-active=true(조작 중, 본체+핸들) ② ephemeral-active=false(순수
 *   선택, 핸들만) — 증상 B 의 온셋이 조작 개시가 아니라 선택 순간이며 핸들이 게이트 밖 상시 렌더됨을
 *   겨냥한다.
 *
 * # sub-Box placement (별도 확인)
 *
 * ephemeral 레이어가 놓이는 content-anchored sub-Box 의 화면 배치 정합(localToRoot)은
 * [com.starpiece.docunote.presentation.compose.screens.EditorCanvasRealHostingPlacementTest] 가
 * 실 노드 [androidx.compose.ui.layout.LayoutCoordinates.localToRoot] 로 이미 봉인한다(첫 page
 * content origin anchor). 본 가드는 그 sub-Box 안에서 owner pageTop 만큼의 draw-time 세로 offset
 * 주입을 담당한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class ElementLayerOwnerPageTopRenderTest : BaseTest() {

    private val dpi = CoordinateSystem.DEFAULT_DPI

    /**
     * owner page(P2, page-index 1)의 pageTop 독립 리터럴 = 첫 page(A4) 높이의 content pixel.
     * owner=P2 는 앞선 page 가 A4 단 하나이므로 pageTop = A4 높이(px). 누적 loop 재유도 없이
     * 단일 page 높이 변환([CoordinateSystem.emuToPixel])으로 산출한다.
     */
    private val ownerP2TopPx = CoordinateSystem.emuToPixel(PageSize.A4.heightEmu, dpi)

    private val mediaContext = RenderMediaContext(target = RenderTarget.Screen, dpi = dpi)

    // ==================== ShapeLayer ephemeral 렌더 ====================

    @Test
    fun shapeLayer_ephemeralBody_appliesOwnerPageTopTranslate() {
        val canvas = mockk<Canvas>(relaxed = true)
        val shapeRenderer = mockk<ShapeRenderer>(relaxed = true)
        val shape = shapeAt(0, 0, 1000, 1000)

        drawShapeLayerContent(
            canvas = canvas,
            liveShapeState = null,
            selectedShapeElement = shape,
            shapeEphemeralActive = true,
            ownerPageTopContentPx = ownerP2TopPx,
            mediaContext = mediaContext,
            shapeRenderer = shapeRenderer,
            transformState = TransformState.IDENTITY
        )

        // 본체(ephemeral-active) + 핸들이 owner pageTop translate 안에서 그려진다.
        verifyOrder {
            canvas.save()
            canvas.translate(0f, ownerP2TopPx)
            shapeRenderer.render(canvas, shape, mediaContext)
            shapeRenderer.renderHandles(canvas, shape)
            canvas.restore()
        }
        assertCapturedPageTop(canvas)
    }

    @Test
    fun shapeLayer_handlesOnly_appliesOwnerPageTopTranslate() {
        val canvas = mockk<Canvas>(relaxed = true)
        val shapeRenderer = mockk<ShapeRenderer>(relaxed = true)
        val shape = shapeAt(0, 0, 1000, 1000)

        // 순수 선택(tap) — ephemeral-active=false. 본체 skip, 핸들만 그린다.
        drawShapeLayerContent(
            canvas = canvas,
            liveShapeState = null,
            selectedShapeElement = shape,
            shapeEphemeralActive = false,
            ownerPageTopContentPx = ownerP2TopPx,
            mediaContext = mediaContext,
            shapeRenderer = shapeRenderer,
            transformState = TransformState.IDENTITY
        )

        verifyOrder {
            canvas.save()
            canvas.translate(0f, ownerP2TopPx)
            shapeRenderer.renderHandles(canvas, shape)
            canvas.restore()
        }
        // 본체는 그리지 않는다(선택 순간엔 핸들만).
        verify(exactly = 0) { shapeRenderer.render(any(), any(), any()) }
        assertCapturedPageTop(canvas)
    }

    // ==================== ImageLayer ephemeral 렌더 ====================

    @Test
    fun imageLayer_ephemeralBody_appliesOwnerPageTopTranslate() {
        val canvas = mockk<Canvas>(relaxed = true)
        val imageRenderer = mockk<ImageRenderer>(relaxed = true)
        val image = imageAt(0, 0, 1000, 1000)

        drawImageLayerContent(
            canvas = canvas,
            selectedImageElement = image,
            imageEphemeralActive = true,
            ownerPageTopContentPx = ownerP2TopPx,
            mediaContext = mediaContext,
            imageRenderer = imageRenderer,
            transformState = TransformState.IDENTITY
        )

        verifyOrder {
            canvas.save()
            canvas.translate(0f, ownerP2TopPx)
            imageRenderer.render(canvas, image, mediaContext)
            imageRenderer.renderHandles(canvas, image)
            canvas.restore()
        }
        assertCapturedPageTop(canvas)
    }

    @Test
    fun imageLayer_handlesOnly_appliesOwnerPageTopTranslate() {
        val canvas = mockk<Canvas>(relaxed = true)
        val imageRenderer = mockk<ImageRenderer>(relaxed = true)
        val image = imageAt(0, 0, 1000, 1000)

        drawImageLayerContent(
            canvas = canvas,
            selectedImageElement = image,
            imageEphemeralActive = false,
            ownerPageTopContentPx = ownerP2TopPx,
            mediaContext = mediaContext,
            imageRenderer = imageRenderer,
            transformState = TransformState.IDENTITY
        )

        verifyOrder {
            canvas.save()
            canvas.translate(0f, ownerP2TopPx)
            imageRenderer.renderHandles(canvas, image)
            canvas.restore()
        }
        verify(exactly = 0) { imageRenderer.render(any(), any(), any()) }
        assertCapturedPageTop(canvas)
    }

    // ==================== committed 正本 reference (독립 리터럴, 상호 대조 없음) ====================

    /**
     * committed 경로([RenderingPipelineImpl.renderViewport])는 owner=P2 page 를 pageTop 만큼
     * translate 한다 — ephemeral 과 **같은** 독립 리터럴([ownerP2TopPx])을 각자 대조(상호 비교 금지).
     * ephemeral 캡처와 별도 assert 로, 두 경로가 동일 좌표계로 수렴함을 replica 없이 봉인한다.
     */
    @Test
    fun committedPipeline_appliesOwnerPageTopTranslate_referenceLiteral() {
        val pageRenderer = mockk<PageRenderer>(relaxed = true)
        val pipeline = RenderingPipelineImpl(pageRenderer)
        val canvas = mockk<Canvas>(relaxed = true)
        val doc = ownerOnPage2Doc()
        // P2 viewport 의 pageTopContentPx 를 독립 리터럴로 공급(rpi7 패턴).
        val viewportPages = listOf(
            PageViewport(page = doc.pages[1], pageLocalClip = null, pageTopContentPx = ownerP2TopPx)
        )

        pipeline.renderViewport(canvas, doc, viewportPages, mediaContext)

        verify { canvas.translate(0f, ownerP2TopPx) }
    }

    // ==================== 배선(wiring): resolver 산출값 = 독립 리터럴 ====================

    /**
     * EditorCanvas 가 ephemeral 레이어에 하향하는 pageTop 산출점([ViewportManagerImpl.pageTopContentPx])
     * 이 owner=P2 에 대해 독립 리터럴([ownerP2TopPx])과 일치함을 봉인 — production 이 레이어에 넣는
     * 값이 곧 이 pageTop 임을 배선 차원에서 교차 확인한다(누적 off-by-one/오page 방어).
     */
    @Test
    fun viewportManager_pageTopContentPx_forOwnerP2_matchesIndependentLiteral() {
        val viewportManager = ViewportManagerImpl()
        val doc = ownerOnPage2Doc()

        val pageTop = viewportManager.pageTopContentPx(doc, doc.pages[1].id, dpi)

        assertThat(pageTop).isNotNull()
        assertThat(pageTop!!).isEqualTo(ownerP2TopPx)
    }

    // ==================== helpers ====================

    /** 단일 translate 캡처값이 owner pageTop 독립 리터럴과 일치함을 명시 assert (RED 시 실측값 노출). */
    private fun assertCapturedPageTop(canvas: Canvas) {
        val topSlot = slot<Float>()
        verify { canvas.translate(0f, capture(topSlot)) }
        assertThat(topSlot.captured).isEqualTo(ownerP2TopPx)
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

    /** owner element 를 page-index 1(A5) 에 둔 A4·A5 혼합 fixture — 앞선 page(A4) 하나가 pageTop 을 만든다. */
    private fun ownerOnPage2Doc(): Document {
        val page0 = page(PageId.generate(), PageSize.A4, emptyList())
        val page1 = page(PageId.generate(), PageSize.A5, listOf(shapeAt(0, 0, 1000, 1000)))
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
