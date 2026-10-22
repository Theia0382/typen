package com.starpiece.docunote.presentation.compose.screens.layers

import android.graphics.DashPathEffect
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.application.viewmodel.element.BundleMovePreview
import com.starpiece.docunote.application.viewmodel.element.BundleSelection
import com.starpiece.docunote.domain.document.findPage
import com.starpiece.docunote.domain.document.inCompositionOrder
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.document.model.inkBoundsEmu
import com.starpiece.docunote.domain.document.model.unionInkBoundsEmu
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.compose.screens.model.ElementHandleMetrics
import com.starpiece.docunote.presentation.layout.pageLocalRectToContentPx
import com.starpiece.docunote.presentation.layout.pageLocalToContentPx
import com.starpiece.docunote.presentation.layout.screenLengthToContentPx
import com.starpiece.docunote.presentation.layout.toMediaRectF
import com.starpiece.docunote.presentation.rendering.ImageRenderer
import com.starpiece.docunote.presentation.rendering.InputCoordinateResolver
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.ShapeRenderer
import com.starpiece.docunote.presentation.rendering.StrokeRenderer
import com.starpiece.docunote.presentation.rendering.util.ElementChromeColors

/**
 * 올가미 선 · 묶음 경계 점선의 화면 dp 규격 — 화면 배율과 무관하게 같은 굵기 · 간격으로 보인다. 선 두께는 element 선택
 * 테두리([ElementHandleMetrics.BOUNDS_BORDER_STROKE_WIDTH_DP])와 같다.
 */
internal object LassoChromeMetrics {
    /** 점선의 칠한 구간 길이(dp). */
    const val DASH_DP: Float = 6f

    /** 점선의 빈 구간 길이(dp). */
    const val GAP_DP: Float = 4f
}

/** 올가미 선 · 묶음 경계 점선의 색 — element 선택 chrome 색([ElementChromeColors.CHROME_ARGB])을 그대로 쓴다. */
internal const val LASSO_CHROME_ARGB: Int = ElementChromeColors.CHROME_ARGB

/**
 * 표시 시점 배율로 역보정한 점선 규격(content px).
 *
 * @property strokeWidthPx 선 두께.
 * @property dashPx 칠한 구간 길이.
 * @property gapPx 빈 구간 길이.
 */
internal data class LassoDashChrome(val strokeWidthPx: Float, val dashPx: Float, val gapPx: Float)

/** [LassoChromeMetrics] · 선택 테두리 두께를 이 [density] 로 px 화한 뒤 [scale] 로 역보정한다 — 화면에서 dp 크기로 고정된다. */
internal fun lassoDashChrome(density: Density, scale: Float): LassoDashChrome = with(density) {
    LassoDashChrome(
        strokeWidthPx = screenLengthToContentPx(ElementHandleMetrics.BOUNDS_BORDER_STROKE_WIDTH_DP.dp.toPx(), scale),
        dashPx = screenLengthToContentPx(LassoChromeMetrics.DASH_DP.dp.toPx(), scale),
        gapPx = screenLengthToContentPx(LassoChromeMetrics.GAP_DP.dp.toPx(), scale)
    )
}

/**
 * 묶음 선택 표시가 그리는 대상 — 기준 페이지와 element(합성 순서), 이동 중인지.
 *
 * @property pageId element 좌표의 기준 페이지 — 이동 중이면 잡은 element 의 원천 페이지(소유 페이지 · 변위는 레이어 이동이 맡는다),
 *   아니면 묶음 선택의 소유 페이지.
 * @property elements 강조 · 본체 대상 element — 이동 중이면 잡은 시점의 element(이동 내내 같은 인스턴스), 아니면 문서의 그 element.
 * @property moving 이동 미리보기 중인가 — 참이면 element 본체도 이 층이 그린다(문서 합성은 그 id 를 건너뛴다).
 */
internal data class BundleDisplay(val pageId: PageId, val elements: List<PageElement>, val moving: Boolean)

/**
 * 묶음 선택 · 이동 미리보기에서 그릴 대상을 정한다 — 이동 중이면 미리보기의 원천 페이지 · 잡은 element, 아니면 문서에서 선택 id 의
 * element 를 합성 순서로. 이동 중 값은 변위 · 소유 페이지와 무관해 끄는 프레임마다 같다. 선택이 없거나 소유 페이지에 그 element 가
 * 하나도 없으면 null.
 */
internal fun bundleDisplay(document: Document, selection: BundleSelection?, movePreview: BundleMovePreview?): BundleDisplay? {
    if (movePreview != null) return BundleDisplay(movePreview.sourcePageId, movePreview.grabbed, moving = true)
    selection ?: return null
    val wanted = selection.elementIds.toSet()
    val elements = (document.findPage(selection.ownerPageId) as? PermanentPage)?.overlays
        ?.inCompositionOrder()
        ?.filter { it.id in wanted }
        .orEmpty()
    if (elements.isEmpty()) return null
    return BundleDisplay(selection.ownerPageId, elements, moving = false)
}

/**
 * 이동 미리보기가 본체를 그리는 동안 문서 합성에서 건너뛸 element id — 이동 중이면 묶음 선택 id 전부, 아니면 빈 집합.
 */
internal fun movingBundleIds(selection: BundleSelection?, movePreview: BundleMovePreview?): Set<ElementId> =
    if (movePreview == null) emptySet() else selection?.elementIds?.toSet().orEmpty()

/**
 * 이동 미리보기의 레이어 이동 값(content px) — 원천 page-local 원점이 변위 [offsetEmu] 만큼 옮겨져 소유 페이지([ownerOrigin]) 위에
 * 놓인 content px 위치(위치 합성 함수)에서 원천 페이지 원점([sourceOrigin])을 뺀 것. 같은 페이지면 변위의 px 환산과 같고, 페이지
 * 전환이면 변위에 든 원점 차가 두 원점의 차와 상쇄된다.
 */
internal fun bundleLayerTranslationPx(offsetEmu: PointEMU, ownerOrigin: PointPx, sourceOrigin: PointPx, dpi: Float): PointPx =
    pageLocalToContentPx(offsetEmu, ownerOrigin, dpi) - sourceOrigin

/**
 * 올가미 묶음 선택 층 — 고른 element 마다 되돌림 강조와 같은 형상 · 색(피크 알파 고정 — 페이드 없음)과, 합집합 잉크 경계의
 * 점선 사각형(화면 dp 고정 두께 · 간격). 이동 중이면 잡은 element 본체를, 멈춰 있으면 고른 획의 소유 페이지 밖 몫을 기존 렌더러로
 * 그린다 — 문서 렌더는 element 를 페이지 사각형으로 자르므로, 고른 획이 페이지 밖에 걸친 몫은 이 층이 보여 준다.
 *
 * 강조 형상은 [revealBandShapes] · [buildRevealDrawItems] · [drawRevealHighlightContent] 를 그대로 쓰고(형상 · 색 SSoT),
 * 되돌림 강조 층과는 별도 인스턴스다 — 되돌림 강조의 시간축 · 연타 교체에 섞이지 않는다.
 *
 * # 기하는 한 번, 이동은 레이어로
 *
 * 노드는 셋이다 — 본체, 강조, 점선 사각형. 셋 다 기준 페이지(이동 중이면 원천 페이지) 자리에 element 를 그려 두고,
 * 이동 중의 변위는 각 노드의 레이어 이동 값([bundleLayerTranslationPx])으로만 반영한다. 레이어 이동 값은 레이어 블록에서만 읽으므로
 * 끄는 프레임마다 경로 생성 · 강조 기하 산출 · 표시 목록 재기록이 없다. 그리기 람다가 읽는 것은 표시 대상(이동 시작 · 끝 · 선택
 * 변경 때만 바뀜), 원본 준비 신호 둘, 점선 노드의 배율뿐이다. 점선 사각형은 표시 대상의 합집합 잉크 경계에서 산출한다 — 컨트롤러의
 * 경계 값(끄는 프레임마다 바뀐다)을 읽으면 점선 노드가 프레임마다 다시 기록된다.
 *
 * 본체는 자르지 않는다 — 끄는 동안이면 잡은 element 전부를, 멈춰 있으면 고른 획의 소유 페이지 밖 몫만([drawOffPageStrokeBodies])
 * 그린다. 고른 획은 멈춤 · 끌기 · 놓은 뒤 모두 페이지 밖 몫까지 보인다(놓은 뒤에도 선택이 남아 같은 모양). 강조 · 점선 사각형도
 * 자르지 않는다.
 *
 * 강조 노드가 다시 기록되면(이동 시작 · 끝, 원본 상주 신호, 가시 페이지 목록 변화) 강조 기하를 다시 산출하지만, 획 글로우 면
 * 경로는 이 묶음 표시가 쥔 재사용 저장소([RevealGlowPathCache])에서 꺼낸다 — 위치만 바뀐 획은 다시 펼치지 않는다. 저장소는
 * 묶음 표시가 있는 동안만 composition 에 있다(선택을 풀면 함께 놓는다).
 *
 * @param selection 묶음 선택.
 * @param movePreview 이동 미리보기.
 * @param document 현재 문서.
 * @param pageViewports 가시 페이지 — 기준 페이지가 가시 목록에 없으면 강조를 그리지 않는다(되돌림 강조와 같은 컬링).
 * @param inputCoordinateResolver 페이지 원점 해상.
 * @param dpi 화면 dpi.
 * @param strokeRenderer · [shapeRenderer] · [imageRenderer] 이동 중 본체 렌더(편집 화면 렌더 스택과 같은 인스턴스).
 * @param mediaContext 렌더 매체 문맥.
 * @param scaleProvider 표시 시점 배율 — 점선 규격의 dp 고정.
 * @param originalBitmapEpoch 원본 비트맵 준비 신호 — 이미지가 원본으로 바뀌면 다시 그린다.
 * @param residencyEpoch 원본 상주 신호 — 획 · 이미지 원본이 올라오면 LOD 로 그리던 것을 다시 그린다.
 */
@Composable
internal fun LassoSelectionLayer(
    selection: () -> BundleSelection?,
    movePreview: () -> BundleMovePreview?,
    document: Document,
    pageViewports: List<PageViewport>,
    inputCoordinateResolver: InputCoordinateResolver,
    dpi: Float,
    strokeRenderer: StrokeRenderer,
    shapeRenderer: ShapeRenderer,
    imageRenderer: ImageRenderer,
    mediaContext: RenderMediaContext,
    scaleProvider: () -> Float,
    originalBitmapEpoch: () -> Long,
    residencyEpoch: () -> Long,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val peakArgb = RevealHighlightColors.fill(factor = 1f).toArgb()
    val highlightPaint = remember { Paint() }
    val borderPaint = remember { Paint().apply { isAntiAlias = true; style = Paint.Style.STROKE; color = LASSO_CHROME_ARGB } }
    // 표시 대상 — 이동 중 값은 변위와 무관해 끄는 프레임마다 같다(재구성 없음).
    val display by remember(document) { derivedStateOf { bundleDisplay(document, selection(), movePreview()) } }
    // 소유 페이지와 그 원점 — 페이지 전환 때만 바뀐다. 원점 해상(페이지 누적)은 레이어 블록이 아니라 여기서 한다.
    val ownerPageId by remember { derivedStateOf { movePreview()?.ownerPageId } }
    val ownerOrigin by remember(document, dpi, inputCoordinateResolver) {
        derivedStateOf { ownerPageId?.let { inputCoordinateResolver.pageOriginContentPx(document, it, dpi) } }
    }
    Box(modifier) {
        val d = display ?: return@Box
        val glowCache = remember { RevealGlowPathCache() }
        val sourceOrigin = inputCoordinateResolver.pageOriginContentPx(document, d.pageId, dpi) ?: return@Box
        val inkBounds = remember(d) { d.elements.unionInkBoundsEmu() }
        val translation: GraphicsLayerScope.() -> Unit = {
            val preview = movePreview()
            val owner = ownerOrigin
            val t = if (preview == null || owner == null) PointPx(0f, 0f)
            else bundleLayerTranslationPx(preview.offsetEmu, owner, sourceOrigin, dpi)
            translationX = t.x
            translationY = t.y
        }
        // 본체 노드 — 끄는 동안이면 잡은 element 전부(자르지 않음), 멈춰 있으면 고른 획의 소유 페이지 밖 몫만.
        val pageRectEmu = remember(document, d.pageId) { document.findPage(d.pageId)?.pageSettings?.pageSize?.toRectEMU() }
        Canvas(Modifier.fillMaxSize().graphicsLayer(translation)) {
            originalBitmapEpoch()
            residencyEpoch()
            drawIntoCanvas { composeCanvas ->
                if (d.moving) {
                    drawBundleBodies(
                        composeCanvas.nativeCanvas, d.elements, sourceOrigin,
                        strokeRenderer, shapeRenderer, imageRenderer, mediaContext
                    )
                } else if (pageRectEmu != null) {
                    drawOffPageStrokeBodies(
                        composeCanvas.nativeCanvas, d.elements, sourceOrigin, pageRectEmu, dpi, strokeRenderer, mediaContext
                    )
                }
            }
        }
        Canvas(Modifier.fillMaxSize().graphicsLayer(translation)) {
            originalBitmapEpoch()
            residencyEpoch()
            val items = buildRevealDrawItems(
                listOf(RevealHighlightBand(d.pageId, revealBandShapes(d.elements))),
                pageViewports,
                dpi,
                mediaContext.bodies,
                glowCache
            )
            drawIntoCanvas { composeCanvas ->
                drawRevealHighlightContent(
                    composeCanvas.nativeCanvas, items, factor = 1f, peakArgb, highlightPaint, shapeRenderer, mediaContext
                )
            }
        }
        Canvas(Modifier.fillMaxSize().graphicsLayer(translation)) {
            val bounds = inkBounds ?: return@Canvas
            val rect = pageLocalRectToContentPx(bounds, sourceOrigin, dpi)
            applyDash(borderPaint, lassoDashChrome(density, scaleProvider()))
            drawIntoCanvas { composeCanvas ->
                composeCanvas.nativeCanvas.drawRect(rect.left, rect.top, rect.right, rect.bottom, borderPaint)
            }
        }
    }
}

/**
 * 묶음 element 본체를 기준 페이지 원점([origin])으로 옮겨 종류별 렌더러로 그린다. 자르지 않는다 — 끄는 동안 고른 획의 페이지 밖
 * 몫도 보인다. 포괄 갈래가 없어 새 [PageElement] 종류는 이 분기에서 렌더러를 정해야 컴파일된다.
 *
 * @see <a href="/Guidelines/element종류추가가이드">element 종류 추가 가이드</a>
 */
internal fun drawBundleBodies(
    canvas: android.graphics.Canvas,
    elements: List<PageElement>,
    origin: PointPx,
    strokeRenderer: StrokeRenderer,
    shapeRenderer: ShapeRenderer,
    imageRenderer: ImageRenderer,
    mediaContext: RenderMediaContext
) {
    val saveCount = canvas.save()
    try {
        canvas.translate(origin.x, origin.y)
        for (element in elements) {
            when (element) {
                is StrokeElement -> strokeRenderer.render(canvas, element, mediaContext)
                is ShapeElement -> shapeRenderer.render(canvas, element, mediaContext)
                is ImageElement -> imageRenderer.render(canvas, element, mediaContext)
            }
        }
    } finally {
        canvas.restoreToCount(saveCount)
    }
}

/**
 * 멈춘 묶음 선택에서 고른 획의 소유 페이지 밖 몫만 그린다 — 페이지 안 몫은 문서 렌더가 이미 그리므로 [pageRectEmu] 를 [dpi] 로
 * 바꾼 page-local 사각형(문서 커밋 렌더와 같은 산출점 [toMediaRectF])의 밖으로만 clip 한다(두 번 그리면 형광펜 같은 반투명 잉크가
 * 진해진다). 잉크 경계([inkBoundsEmu])가 페이지 사각형 안인 획은 그리지 않는다. 도형 · 이미지는 페이지 밖에 걸칠 수 없어 그리지
 * 않는다. 페이지 밖에 걸친 획이 없으면 canvas 를 건드리지 않는다. 포괄 갈래가 없어 새 [PageElement] 종류는 이 분기에서 처분을
 * 정해야 컴파일된다.
 *
 * @param origin 기준 페이지 원점(content px).
 * @param pageRectEmu 기준 페이지 사각형(page-local EMU).
 * @see <a href="/Guidelines/element종류추가가이드">element 종류 추가 가이드</a>
 */
internal fun drawOffPageStrokeBodies(
    canvas: android.graphics.Canvas,
    elements: List<PageElement>,
    origin: PointPx,
    pageRectEmu: RectEMU,
    dpi: Float,
    strokeRenderer: StrokeRenderer,
    mediaContext: RenderMediaContext
) {
    val offPage = elements.mapNotNull { element ->
        when (element) {
            is StrokeElement -> element.takeIf {
                val ink = it.inkBoundsEmu()
                ink.left < pageRectEmu.left || ink.top < pageRectEmu.top || ink.right > pageRectEmu.right || ink.bottom > pageRectEmu.bottom
            }
            is ShapeElement, is ImageElement -> null
        }
    }
    if (offPage.isEmpty()) return
    val saveCount = canvas.save()
    try {
        canvas.translate(origin.x, origin.y)
        canvas.clipOutRect(pageRectEmu.toMediaRectF(dpi))
        for (element in offPage) {
            strokeRenderer.render(canvas, element, mediaContext)
        }
    } finally {
        canvas.restoreToCount(saveCount)
    }
}

/** 점선 규격을 [paint] 에 싣는다 — 두께 · 간격이 배율에 따라 바뀌므로 그릴 때마다 다시 만든다. */
internal fun applyDash(paint: Paint, chrome: LassoDashChrome) {
    paint.strokeWidth = chrome.strokeWidthPx
    paint.pathEffect = DashPathEffect(floatArrayOf(chrome.dashPx, chrome.gapPx), 0f)
}
