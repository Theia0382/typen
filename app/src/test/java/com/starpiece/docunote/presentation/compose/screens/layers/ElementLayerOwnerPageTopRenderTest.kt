package com.starpiece.docunote.presentation.compose.screens.layers

import android.graphics.Canvas
import android.graphics.RectF
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EraserCursorState
import com.starpiece.docunote.application.viewmodel.LiveShapeState
import com.starpiece.docunote.application.viewmodel.LiveStrokeState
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
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.RectPx
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.rendering.CropDim
import com.starpiece.docunote.presentation.rendering.ImageRenderer
import com.starpiece.docunote.presentation.rendering.PageRenderer
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import com.starpiece.docunote.presentation.rendering.RenderingPipelineImpl
import com.starpiece.docunote.presentation.rendering.ResolvedCropChrome
import com.starpiece.docunote.presentation.rendering.ResolvedHandleChrome
import com.starpiece.docunote.presentation.rendering.ShapeRenderer
import com.starpiece.docunote.presentation.rendering.StrokePathGenerator
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.docunote.testMedia
import com.starpiece.docunote.testImage
import com.starpiece.docunote.TestBodies

/**
 * F1 정합 가드 — owner≠첫-page element 의 ephemeral 렌더 레이어(ShapeLayer/ImageLayer)가 owner
 * page 의 원점(content pixel, X·Y)을 draw 좌표에 주입함을 recording Canvas 로 봉인한다(그려진 위치와
 * 입력 위치의 정합).
 *
 * # 결함 (pre-fix)
 *
 * ephemeral 레이어([drawShapeLayerContent] / [drawImageLayerContent])는 뷰포트 변환 없이 content 좌표로 그리면서
 * 원점을 더하지 않아, owner≠첫-page element 는 **선택 순간부터**(핸들 상시 렌더) 그리고 조작 중
 * (본체 렌더) 잘못된 위치에 그려졌다. committed 경로([RenderingPipelineImpl.renderViewport])는
 * per-page `canvas.translate(origin.x, origin.y)` 로 원점을 이미 가산하므로, ephemeral 만
 * 원점이 누락되어 핸들/본체가 owner page 밖으로 어긋났다(증상 B).
 *
 * # 오라클 설계
 *
 * - **실 draw 경로 구동(replica 아님)**: @Composable ShapeLayer/ImageLayer 가 호출하는 그 순수 draw
 *   함수([drawShapeLayerContent] / [drawImageLayerContent])를 recording([mockk] relaxed) Canvas 로
 *   직접 구동한다. 테스트가 translate 를 스스로 계산해 넣지 않고, code-under-test 가 주입한 translate
 *   값을 캡처해 검증한다.
 * - **독립 리터럴**: owner=두 번째 page(page-index 1) fixture 의 원점 기대값을 fixture 의 알려진 문서 최대
 *   폭(A4)·첫 page 높이(A4)로부터 [CoordinateSystem.emuToPixel] 로 직접 산출하고 페이지 사이 간격(54,000 / 5,715 =
 *   9.448819 px)을 더한 concrete 값
 *   ([ownerP2OriginPx])으로 고정한다. 누적 산출점([ViewportManagerImpl.pageOriginContentPx])을
 *   호출해 기대값을 유도하지 않는다(forward 재유도 false-green 차단).
 * - **상호 대조 금지**: ephemeral 캡처 값과 committed 캡처 값을 서로 비교하지 않는다 — 각 경로가
 *   각자 독립 리터럴([ownerP2OriginPx])과 대조한다.
 * - **두 draw 상태**: ① ephemeral-active=true(조작 중, 본체+핸들) ② ephemeral-active=false(순수
 *   선택, 핸들만) — 증상 B 의 온셋이 조작 개시가 아니라 선택 순간이며 핸들이 게이트 밖 상시 렌더됨을
 *   겨냥한다.
 *
 * # 관측 범위 (선택 element 축 + 진행 중 프리뷰 축)
 *
 * 위 F1(선택 element) 축에 더해, **진행 중 프리뷰 2종**의 draw 본체도 같은 오라클 규율로 이 파일이
 * 봉인한다:
 *
 * - **도형 liveShape** — [drawShapeLayerContent] 의 liveShape 블록이 **자기 항**
 *   (`liveShapeOwnerPageOriginContentPx`)으로 translate 하는가(선택 도형 항과 서로 다른 리터럴로
 *   고정해 두 항 혼동을 판별) + 그 항이 `null` 이면 `renderLiveShape` 호출 0(skip 회귀).
 * - **손글씨 / ERASER** — [drawInkPreviewContent] 의 PEN 계열 translate,
 *   [drawEraserCursorContent] 의 커서 중심 owner 원점 가산 + 반경의 단일 변환 리터럴 정합
 *   (시각=히트 동일 값 소비).
 *
 * # sub-Box placement (별도 확인)
 *
 * ephemeral 레이어가 놓이는 content-anchored sub-Box 의 화면 배치 정합(localToRoot)은
 * [com.starpiece.docunote.presentation.compose.screens.EditorCanvasRealHostingPlacementTest] 가
 * 실 노드 [androidx.compose.ui.layout.LayoutCoordinates.localToRoot] 로 이미 봉인한다(첫 page
 * content origin anchor). 본 가드는 그 sub-Box 안에서 owner 원점만큼의 draw-time offset
 * 주입을 담당한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class ElementLayerOwnerPageTopRenderTest : BaseTest() {

    private val dpi = CoordinateSystem.DEFAULT_DPI

    /**
     * owner page(P2, page-index 1)의 pageTop 독립 리터럴 = 첫 page(A4) 높이의 content pixel + 이웃한 page 사이
     * 간격 1.5mm(54,000 EMU / 5,715 = 9.448819 px). owner=P2 는 앞선 page 가 A4 단 하나이므로 pageTop = A4 높이(px) +
     * 9.448819(= 1880.3150). 누적 loop 재유도 없이 단일 page 높이 변환([CoordinateSystem.emuToPixel])에 간격 리터럴을
     * 더해 산출한다.
     */
    private val ownerP2TopPx = CoordinateSystem.emuToPixel(PageSize.A4.heightEmu, dpi) + 9.448819f

    /**
     * owner page(문서 두 번째 page, A5)의 원점 X 독립 리터럴 — [ownerOnPage2Doc] fixture
     * ([A4, A5], 둘 다 세로) 의 문서 최대 폭(A4) 중심축 정렬. 손 산출(160dpi): A4 폭
     * 1322.8346px, A5 폭 932.28345px, (1322.8346 − 932.28345) / 2 = 195.27557px.
     */
    private val ownerP2LeftPx = 195.27557f

    /** owner=두 번째 page 의 원점([ownerP2LeftPx], [ownerP2TopPx]) — ephemeral 레이어·committed 경로가
     *  각자 독립으로 대조하는 단일 리터럴(DRY, 상호 비교는 하지 않는다). */
    private val ownerP2OriginPx = PointPx(ownerP2LeftPx, ownerP2TopPx)

    /** liveShape 프리뷰 전용 판별 원점 — 선택 도형 항([ownerP2OriginPx])과 X·Y 모두 다른 값이라
     *  두 항 혼동(liveShape 블록이 선택 도형 항을 잘못 참조)을 판별한다. */
    private val liveShapeOriginPx = PointPx(12.5f, 37.5f)

    private val mediaContext = RenderMediaContext(target = RenderTarget.Screen, dpi = dpi, bodies = TestBodies.store)

    /** 본 파일의 오라클(owner 원점 translate)과 무관한 임의 chrome 리터럴 — 값 자체는 검증 대상이
     * 아니고 신설 필수 인자 배선만 확인한다. */
    private val handleChrome = ResolvedHandleChrome(
        handleRadiusPx = 8f,
        handleStrokeWidthPx = 2f,
        boundsBorderStrokeWidthPx = 1.5f,
        rotationHandleOffsetEmu = 228_600L
    )

    /** [handleChrome] 과 동일 근거의 임의 crop chrome 리터럴. */
    private val cropChrome = ResolvedCropChrome(outlineStrokeWidthPx = 1.5f, markLengthPx = 16f, edgeMarkLengthPx = 28f, markThicknessPx = 3f, markBackdropRadiusPx = 14f)

    // ==================== ShapeLayer ephemeral 렌더 ====================

    @Test
    fun shapeLayer_ephemeralBody_appliesOwnerPageTopTranslate() {
        val canvas = mockk<Canvas>(relaxed = true)
        val shapeRenderer = mockk<ShapeRenderer>(relaxed = true)
        val shape = shapeAt(0, 0, 1000, 1000)

        drawShapeLayerContent(
            canvas = canvas,
            liveShapeState = null,
            liveShapeOwnerPageOriginContentPx = null,
            selectedShapeElement = shape,
            shapeEphemeralActive = true,
            ownerPageOriginContentPx = ownerP2OriginPx,
            mediaContext = mediaContext,
            shapeRenderer = shapeRenderer,
            handleChrome = handleChrome
        )

        // 본체(ephemeral-active) + 핸들이 owner 원점 translate 안에서 그려진다.
        verifyOrder {
            canvas.save()
            canvas.translate(ownerP2LeftPx, ownerP2TopPx)
            shapeRenderer.render(canvas, shape, mediaContext)
            shapeRenderer.renderHandles(canvas, shape, handleChrome, mediaContext)
            canvas.restore()
        }
        assertCapturedOrigin(canvas)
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
            liveShapeOwnerPageOriginContentPx = null,
            selectedShapeElement = shape,
            shapeEphemeralActive = false,
            ownerPageOriginContentPx = ownerP2OriginPx,
            mediaContext = mediaContext,
            shapeRenderer = shapeRenderer,
            handleChrome = handleChrome
        )

        verifyOrder {
            canvas.save()
            canvas.translate(ownerP2LeftPx, ownerP2TopPx)
            shapeRenderer.renderHandles(canvas, shape, handleChrome, mediaContext)
            canvas.restore()
        }
        // 본체는 그리지 않는다(선택 순간엔 핸들만).
        verify(exactly = 0) { shapeRenderer.render(any(), any(), any()) }
        assertCapturedOrigin(canvas)
    }

    // ==================== ShapeLayer liveShape 프리뷰 (D5-(iii) — 도형 축) ====================

    /**
     * liveShape 프리뷰 블록 — 선택 도형 owner 항([ownerPageOriginContentPx])이 아닌
     * 별도 항([liveShapeOwnerPageOriginContentPx])으로 owner 원점 translate 를 주입한다.
     */
    @Test
    fun shapeLayer_liveShapePreview_appliesOwnerPageTopTranslate() {
        val canvas = mockk<Canvas>(relaxed = true)
        val shapeRenderer = mockk<ShapeRenderer>(relaxed = true)
        val liveState = liveShapeAt(PageId.generate())

        drawShapeLayerContent(
            canvas = canvas,
            liveShapeState = liveState,
            liveShapeOwnerPageOriginContentPx = liveShapeOriginPx,
            selectedShapeElement = null,
            shapeEphemeralActive = false,
            ownerPageOriginContentPx = null,
            mediaContext = mediaContext,
            shapeRenderer = shapeRenderer,
            handleChrome = handleChrome
        )

        verifyOrder {
            canvas.save()
            canvas.translate(liveShapeOriginPx.x, liveShapeOriginPx.y)
            shapeRenderer.renderLiveShape(canvas, liveState.shapeType, liveState.start, liveState.end, liveState.style, mediaContext)
            canvas.restore()
        }
    }

    /**
     * 두 owner 원점 항의 판별 가드 — liveShape 와 선택 도형이 **동시** 비-null 이고 서로
     * **다른** 원점 리터럴을 받을 때, 각 블록이 자기 항의 값으로만 translate 함을 분리
     * 단언한다. 두 인자에 같은 값을 넣는 형태는 liveShape 블록이 실수로 선택-도형 항을
     * 참조해도 GREEN 이 되어 이 가드가 겨냥한 결함(두 인자 혼동)을 판별하지 못한다.
     */
    @Test
    fun shapeLayer_liveShapeAndSelected_useTheirOwnOriginTerms() {
        val canvas = mockk<Canvas>(relaxed = true)
        val shapeRenderer = mockk<ShapeRenderer>(relaxed = true)
        val liveState = liveShapeAt(PageId.generate())
        val selected = shapeAt(0, 0, 1000, 1000)
        // 비-0 리터럴(X·Y 모두) — 퇴화값 `0f` 였다면 "선택 블록이 0f 를 하드코딩" 하는 퇴화 방향이
        //   GREEN 으로 통과한다. liveShape 항([liveShapeOriginPx]) 과도 X·Y 모두 명백히 다른
        //   값이라 두 항 혼동도 함께 판별한다.
        val selectedOriginPx = PointPx(64f, 37.5f)

        drawShapeLayerContent(
            canvas = canvas,
            liveShapeState = liveState,
            liveShapeOwnerPageOriginContentPx = liveShapeOriginPx,
            selectedShapeElement = selected,
            shapeEphemeralActive = false,
            ownerPageOriginContentPx = selectedOriginPx,
            mediaContext = mediaContext,
            shapeRenderer = shapeRenderer,
            handleChrome = handleChrome
        )

        // liveShape 블록은 liveShapeOwnerPageOriginContentPx(liveShapeOriginPx)만 소비.
        verifyOrder {
            canvas.translate(liveShapeOriginPx.x, liveShapeOriginPx.y)
            shapeRenderer.renderLiveShape(canvas, liveState.shapeType, liveState.start, liveState.end, liveState.style, mediaContext)
        }
        // 선택 블록은 ownerPageOriginContentPx(selectedOriginPx)만 소비 — liveShape 항과 값이 달라
        //   블록 혼동 시 이 순서가 성립하지 않는다.
        verifyOrder {
            canvas.translate(selectedOriginPx.x, selectedOriginPx.y)
            shapeRenderer.renderHandles(canvas, selected, handleChrome, mediaContext)
        }
    }

    /**
     * skip 정합 회귀 가드 — liveShapeState 는 non-null 이나 owner 원점이 미해결(null)
     * 이면 liveShape 프리뷰 블록이 그 프레임 그려지지 않는다(fallback 부활 차단).
     */
    @Test
    fun shapeLayer_liveShapeOwnerOriginNull_skipsPreview() {
        val canvas = mockk<Canvas>(relaxed = true)
        val shapeRenderer = mockk<ShapeRenderer>(relaxed = true)
        val liveState = liveShapeAt(PageId.generate())

        drawShapeLayerContent(
            canvas = canvas,
            liveShapeState = liveState,
            liveShapeOwnerPageOriginContentPx = null,
            selectedShapeElement = null,
            shapeEphemeralActive = false,
            ownerPageOriginContentPx = null,
            mediaContext = mediaContext,
            shapeRenderer = shapeRenderer,
            handleChrome = handleChrome
        )

        verify(exactly = 0) { shapeRenderer.renderLiveShape(any(), any(), any(), any(), any(), any()) }
    }

    // ==================== InkPreviewLayer 프리뷰 (D5-(iii) — 손글씨 축) ====================

    /**
     * PEN 계열 draw 본체([drawInkPreviewContent]) — owner 원점 translate + owner page 사각형
     * clip 을 실 draw 경로로 봉인한다. reusablePath/reusablePaint 는
     * [com.starpiece.docunote.presentation.handwriting.rendering.BrushPathBuilder.buildPath] /
     * [com.starpiece.docunote.presentation.handwriting.rendering.BrushPathBuilder.configureLivePaint] 가 in-place 로 채우는
     * 그 인스턴스이므로, `canvas.drawPath` 캡처가 동일 참조로 호출됨을 함께 확인한다.
     *
     * clip rect 리터럴([ownerA4ClipPx]) 은 A4 실효 치수(210·297 mm)를 dpi 160 으로 독립 변환한
     * 값 — `save/translate/clipRect/drawPath/restore` **순서**는 [verifyOrder] 로, `clipRect` 가
     * **정확히 1회**만 호출됐음은 [verify] `exactly = 1` 로, 그 인자 값은 [slot] 캡처 뒤 4 필드를
     * [assertThat] `isWithin(0.001f)` 로 독립 대조한다 — `RectF` 는 `emuToPixel` 의 float 곱셈이라
     * 마지막 ULP 가 리터럴과 어긋날 수 있어 정확 등호(`isEqualTo`)를 쓰지 않는다.
     */
    @Test
    fun inkPreview_penFamily_appliesOwnerOriginTranslate() {
        val canvas = mockk<Canvas>(relaxed = true)
        val liveStroke = liveStrokeAt(PageId.generate())
        val reusablePath = android.graphics.Path()
        val reusablePaint = android.graphics.Paint()
        val strokePathGenerator = StrokePathGenerator(dpi)
        // A4 실효 치수(210·297 mm) 를 dpi 160 으로 독립 변환한 clip 리터럴 — 순변환 재유도 없음.
        val ownerA4ClipPx = RectF(0f, 0f, 1322.8346f, 1870.8661f)

        drawInkPreviewContent(
            canvas = canvas,
            liveStroke = liveStroke,
            ownerPageOriginContentPx = ownerP2OriginPx,
            ownerPageClipPx = ownerA4ClipPx,
            penConfig = PenConfig(penType = PenType.PEN),
            strokePathGenerator = strokePathGenerator,
            reusablePath = reusablePath,
            reusablePaint = reusablePaint,
            dpi = dpi
        )

        verifyOrder {
            canvas.save()
            canvas.translate(ownerP2LeftPx, ownerP2TopPx)
            canvas.clipRect(any<RectF>())
            canvas.drawPath(reusablePath, reusablePaint)
            canvas.restore()
        }
        val clipSlot = slot<RectF>()
        verify(exactly = 1) { canvas.clipRect(capture(clipSlot)) }
        assertThat(clipSlot.captured.left).isWithin(0.001f).of(ownerA4ClipPx.left)
        assertThat(clipSlot.captured.top).isWithin(0.001f).of(ownerA4ClipPx.top)
        assertThat(clipSlot.captured.right).isWithin(0.001f).of(ownerA4ClipPx.right)
        assertThat(clipSlot.captured.bottom).isWithin(0.001f).of(ownerA4ClipPx.bottom)
    }

    /**
     * ERASER 커서 draw 본체([drawEraserCursorContent]) — owner 원점(X·Y) 가산 + 히트 반경 그대로
     * 소비를 한 단언 안에서 동시 검사한다.
     *
     * **기대값 규율**: 중심 · 반경 기대값은 손계산 float32 리터럴이다 — 중심 합성(환산 + owner 원점 가산)이
     * 곧 검사 대상이라 그 산식을 테스트 안에서 다시 세우지 않는다. 손계산(dpi 160, 1 px = 914,400 ÷ 160 EMU):
     * 중심 x = 500,000 EMU → 87.48906 px + [ownerP2LeftPx] 195.27557 = 282.76465, 중심 y = 300,000 EMU →
     * 52.493435 px + [ownerP2TopPx](A4 높이 10,692,000 EMU → 1870.8661 px + 간격 9.448819 = 1880.3150) = 1932.8083, 반경 101,600 EMU →
     * 17.777777 px. 중심 · 원점 · 반경이 한 인자 [dpi] 를 쓰므로 세 값이 같은 dpi 위에서 동시 성립한다.
     */
    @Test
    fun inkPreview_eraserCursor_drawsAtOwnerOriginWithHitRadius() {
        val canvas = mockk<Canvas>(relaxed = true)
        val reusablePaint = android.graphics.Paint()
        val cursor = EraserCursorState(
            ownerPageId = PageId.generate(),
            center = PointEMU(500_000L, 300_000L),
            radiusEmu = 101_600L
        )
        val expectedCenterX = 282.76465f
        val expectedCenterY = 1932.8083f
        val expectedRadiusPx = 17.777777f

        drawEraserCursorContent(
            canvas = canvas,
            eraserCursor = cursor,
            ownerPageOriginContentPx = ownerP2OriginPx,
            dpi = dpi,
            reusablePaint = reusablePaint
        )

        verify {
            canvas.drawCircle(
                expectedCenterX,
                expectedCenterY,
                expectedRadiusPx,
                reusablePaint
            )
        }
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
            ownerPageOriginContentPx = ownerP2OriginPx,
            mediaContext = mediaContext,
            imageRenderer = imageRenderer,
            handleChrome = handleChrome,
            cropChrome = cropChrome,
            cropDim = null,
            cropRotationDrag = null
        )

        verifyOrder {
            canvas.save()
            canvas.translate(ownerP2LeftPx, ownerP2TopPx)
            imageRenderer.render(canvas, image, mediaContext)
            imageRenderer.renderHandles(canvas, image, handleChrome, mediaContext)
            canvas.restore()
        }
        assertCapturedOrigin(canvas)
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
            ownerPageOriginContentPx = ownerP2OriginPx,
            mediaContext = mediaContext,
            imageRenderer = imageRenderer,
            handleChrome = handleChrome,
            cropChrome = cropChrome,
            cropDim = null,
            cropRotationDrag = null
        )

        verifyOrder {
            canvas.save()
            canvas.translate(ownerP2LeftPx, ownerP2TopPx)
            imageRenderer.renderHandles(canvas, image, handleChrome, mediaContext)
            canvas.restore()
        }
        verify(exactly = 0) { imageRenderer.render(any(), any(), any()) }
        assertCapturedOrigin(canvas)
    }

    /**
     * crop 모드 — 레이어가 content px 로 받은 dim 바깥 사각형을 owner 원점을 뺀 page-local px 로 렌더러에 넘긴다(렌더러는 owner
     * 원점으로 평행 이동한 캔버스에 그린다). 원점 (100, 1200) · 바깥 (−500, 300)-(2500, 4000) → (−600, −900)-(2400, 2800)
     * (손계산). 원점을 빼지 않으면 content px 그대로라 RED.
     */
    @Test
    fun imageLayer_cropPreview_passesDimOuterRectInPageLocalPx() {
        val canvas = mockk<Canvas>(relaxed = true)
        val imageRenderer = mockk<ImageRenderer>(relaxed = true)
        val image = imageAt(0, 0, 1000, 1000)
        val origin = PointPx(100f, 1200f)
        val dim = slot<CropDim>()

        drawImageLayerContent(
            canvas = canvas,
            selectedImageElement = image,
            imageEphemeralActive = true,
            ownerPageOriginContentPx = origin,
            mediaContext = mediaContext,
            imageRenderer = imageRenderer,
            cropPreviewActive = true,
            handleChrome = handleChrome,
            cropChrome = cropChrome,
            cropDim = CropDimContent(RectPx(-500f, 300f, 2500f, 4000f), strongArgb = 0x7F000000, lightArgb = 0x33000000),
            cropRotationDrag = null
        )

        verify(exactly = 1) {
            imageRenderer.renderCropPreview(canvas, image, mediaContext, cropChrome, handleChrome, capture(dim), null)
        }
        assertThat(dim.captured.outerPx).isEqualTo(RectPx(-600f, -900f, 2400f, 2800f))
        assertThat(dim.captured.strongArgb).isEqualTo(0x7F000000)
        assertThat(dim.captured.lightArgb).isEqualTo(0x33000000)
    }

    // ==================== committed 正本 reference (독립 리터럴, 상호 대조 없음) ====================

    /**
     * committed 경로([RenderingPipelineImpl.renderViewport])는 owner(=문서 두 번째 page, A5)
     * page 를 문서 최대 폭(A4) 중심축 정렬 원점 X([ownerP2LeftPx] — [A4, A5] fixture 의 A5
     * 원점, 손 산출) + pageTop(Y, [ownerP2TopPx]) 만큼 translate 한다 — ephemeral 과 **같은**
     * Y 독립 리터럴을 각자 대조(상호 비교 금지). [ViewportManagerImpl.getPageViewports] 의 실
     * 산출값을 그대로 [RenderingPipelineImpl.renderViewport] 에 넘겨(수기 구성 아님) 원점 X
     * 판별력을 이 leg 가 진다.
     */
    @Test
    fun committedPipeline_appliesOwnerPageTopTranslate_referenceLiteral() {
        val pageRenderer = mockk<PageRenderer>(relaxed = true)
        val pipeline = RenderingPipelineImpl(pageRenderer)
        val canvas = mockk<Canvas>(relaxed = true)
        val doc = ownerOnPage2Doc()
        val viewportPages = ViewportManagerImpl(PageFlowAxis.VERTICAL).getPageViewports(
            document = doc,
            transformState = TransformState.IDENTITY,
            viewportSize = IntSize(4000, 8000),
            dpi = dpi
        )

        pipeline.renderViewport(canvas, doc, viewportPages, mediaContext)

        verify { canvas.translate(ownerP2LeftPx, ownerP2TopPx) }
    }

    // ==================== 배선(wiring): resolver 산출값 = 독립 리터럴 ====================

    /**
     * EditorCanvas 가 ephemeral 레이어에 하향하는 원점 산출점([ViewportManagerImpl.pageOriginContentPx])
     * 이 owner=두 번째 page 에 대해 독립 리터럴([ownerP2OriginPx])과 일치함을 봉인 — production 이 레이어에 넣는
     * 값이 곧 이 원점임을 배선 차원에서 교차 확인한다(누적 off-by-one/오page 방어).
     */
    @Test
    fun viewportManager_pageOriginContentPx_forOwnerP2_matchesIndependentLiteral() {
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val doc = ownerOnPage2Doc()

        val origin = viewportManager.pageOriginContentPx(doc, doc.pages[1].id, dpi)

        assertThat(origin).isNotNull()
        assertThat(origin!!).isEqualTo(ownerP2OriginPx)
    }

    // ==================== helpers ====================

    /** 단일 translate 캡처값이 owner 원점 독립 리터럴([ownerP2OriginPx])과 일치함을 명시 assert
     *  (RED 시 실측값 노출). */
    private fun assertCapturedOrigin(canvas: Canvas) {
        val xSlot = slot<Float>()
        val ySlot = slot<Float>()
        verify { canvas.translate(capture(xSlot), capture(ySlot)) }
        assertThat(xSlot.captured).isEqualTo(ownerP2OriginPx.x)
        assertThat(ySlot.captured).isEqualTo(ownerP2OriginPx.y)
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

    /** 지정 owner page 로 각인된 [LiveShapeState] fixture (RECTANGLE, 임의 좌표). */
    private fun liveShapeAt(ownerPageId: PageId): LiveShapeState =
        LiveShapeState(
            shapeType = ShapeType.RECTANGLE,
            start = PointEMU(0L, 0L),
            end = PointEMU(1000L, 1000L),
            style = ShapeStyle.DEFAULT,
            ownerPageId = ownerPageId
        )

    /** 지정 owner page 로 각인된 [LiveStrokeState] fixture (>= 2 point). */
    private fun liveStrokeAt(ownerPageId: PageId): LiveStrokeState =
        LiveStrokeState(
            ownerPageId = ownerPageId,
            points = listOf(
                StrokePoint(x = 0L, y = 0L, pressure = 1.0f),
                StrokePoint(x = 1000L, y = 1000L, pressure = 1.0f)
            )
        )

    private fun imageAt(left: Int, top: Int, right: Int, bottom: Int): ImageElement =
        testImage(
            id = ElementId.generate(),
            bounds = RectEMU(left.toLong(), top.toLong(), right.toLong(), bottom.toLong()),
            zOrder = 0,
            media = testMedia("media/img-test.png"),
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
