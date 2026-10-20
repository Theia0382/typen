package com.starpiece.docunote.presentation.compose.screens.layers

import android.graphics.RectF
import android.graphics.DashPathEffect
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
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
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.compose.screens.model.ElementHandleMetrics
import com.starpiece.docunote.presentation.layout.pageLocalRectToContentPx
import com.starpiece.docunote.presentation.layout.screenLengthToContentPx
import com.starpiece.docunote.presentation.rendering.ImageRenderer
import com.starpiece.docunote.presentation.rendering.InputCoordinateResolver
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.ShapeRenderer
import com.starpiece.docunote.presentation.rendering.StrokeRenderer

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

/** 올가미 선 · 묶음 경계 점선의 색 — element 선택 테두리와 같은 파란색(`HandleRenderer` 의 테두리 색). */
internal const val LASSO_CHROME_ARGB: Int = android.graphics.Color.BLUE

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
 * 묶음 선택 표시가 그리는 대상 — 소유 페이지와 element(합성 순서), 이동 중인지.
 *
 * @property ownerPageId 표시 기준 페이지 — 이동 중이면 미리보기의 소유 페이지(페이지 전환 반영).
 * @property elements 강조 · 미리보기 대상 element — 이동 중이면 옮긴 사본, 아니면 문서의 그 element.
 * @property moving 이동 미리보기 중인가 — 참이면 element 본체도 이 층이 그린다(문서 합성은 그 id 를 건너뛴다).
 */
internal data class BundleDisplay(val ownerPageId: PageId, val elements: List<PageElement>, val moving: Boolean)

/**
 * 묶음 선택 · 이동 미리보기에서 그릴 대상을 정한다 — 이동 중이면 미리보기, 아니면 문서에서 선택 id 의 element 를 합성 순서로.
 * 선택이 없거나 소유 페이지에 그 element 가 하나도 없으면 null.
 */
internal fun bundleDisplay(document: Document, selection: BundleSelection?, movePreview: BundleMovePreview?): BundleDisplay? {
    if (movePreview != null) return BundleDisplay(movePreview.ownerPageId, movePreview.elements, moving = true)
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
 * 올가미 묶음 선택 층 — 고른 element 마다 되돌림 강조와 같은 형상 · 색(피크 알파 고정 — 페이드 없음)과, 합집합 잉크 경계의
 * 점선 사각형(화면 dp 고정 두께 · 간격). 이동 중이면 옮긴 사본을 기존 획 · 도형 · 이미지 렌더러로 소유 페이지 사각형 안에 잘라
 * 그린다(문서 커밋 렌더가 element 를 페이지 사각형으로 자르는 것과 같은 모양 — 끄는 동안만 밖의 잉크가 보이지 않게).
 *
 * 강조 형상은 [revealBandShapes] · [buildRevealDrawItems] · [drawRevealHighlightContent] 를 그대로 쓰고(형상 · 색 SSoT),
 * 되돌림 강조 층과는 별도 인스턴스다 — 되돌림 강조의 시간축 · 연타 교체에 섞이지 않는다.
 *
 * 선택 · 경계 · 미리보기는 그리기 단계에서 읽는다 — 이동 프레임마다 바뀌는 값이 이 Composable 을 다시 구성하지 않는다.
 *
 * @param selection 묶음 선택.
 * @param boundsEmu 합집합 잉크 경계(소유 page-local EMU — 이동 중이면 옮긴 위치).
 * @param movePreview 이동 미리보기.
 * @param document 현재 문서.
 * @param pageViewports 가시 페이지 — 소유 페이지가 가시 목록에 없으면 강조를 그리지 않는다(되돌림 강조와 같은 컬링).
 * @param inputCoordinateResolver 소유 페이지 원점 해상.
 * @param dpi 화면 dpi.
 * @param strokeRenderer · [shapeRenderer] · [imageRenderer] 이동 미리보기 본체 렌더(편집 화면 렌더 스택과 같은 인스턴스).
 * @param mediaContext 렌더 매체 문맥.
 * @param scaleProvider 표시 시점 배율 — 점선 규격의 dp 고정.
 * @param originalBitmapEpoch 원본 비트맵 준비 신호 — 이동 중 이미지가 원본으로 바뀌면 다시 그린다.
 */
@Composable
internal fun LassoSelectionLayer(
    selection: () -> BundleSelection?,
    boundsEmu: () -> RectEMU?,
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
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val peakArgb = RevealHighlightColors.fill(factor = 1f).toArgb()
    val highlightPaint = remember { Paint() }
    val borderPaint = remember { Paint().apply { isAntiAlias = true; style = Paint.Style.STROKE; color = LASSO_CHROME_ARGB } }
    Canvas(modifier = modifier) {
        originalBitmapEpoch()
        val display = bundleDisplay(document, selection(), movePreview()) ?: return@Canvas
        val origin = inputCoordinateResolver.pageOriginContentPx(document, display.ownerPageId, dpi) ?: return@Canvas
        drawIntoCanvas { composeCanvas ->
            val canvas = composeCanvas.nativeCanvas
            if (display.moving) {
                drawBundleBodies(
                    canvas, display.elements, origin, resolveOwnerPageClipPx(document, display.ownerPageId, dpi),
                    strokeRenderer, shapeRenderer, imageRenderer, mediaContext
                )
            }
            val items = buildRevealDrawItems(
                listOf(RevealHighlightBand(display.ownerPageId, revealBandShapes(display.elements))),
                pageViewports,
                dpi,
                mediaContext.bodies
            )
            drawRevealHighlightContent(canvas, items, factor = 1f, peakArgb, highlightPaint, shapeRenderer, mediaContext)

            val bounds = boundsEmu() ?: return@drawIntoCanvas
            val rect = pageLocalRectToContentPx(bounds, origin, dpi)
            applyDash(borderPaint, lassoDashChrome(density, scaleProvider()))
            canvas.drawRect(rect.left, rect.top, rect.right, rect.bottom, borderPaint)
        }
    }
}

/**
 * 옮긴 묶음 사본을 소유 페이지 원점으로 옮겨 페이지 사각형([ownerPageClipPx] — 문서 커밋 렌더 · 잉크 미리보기와 같은 산출점
 * [resolveOwnerPageClipPx], 없으면 자르지 않는다) 안에 종류별 렌더러로 그린다.
 * 포괄 갈래가 없어 새 [PageElement] 종류는 이 분기에서 렌더러를 정해야 컴파일된다.
 *
 * @see <a href="/Guidelines/element종류추가가이드">element 종류 추가 가이드</a>
 */
internal fun drawBundleBodies(
    canvas: android.graphics.Canvas,
    elements: List<PageElement>,
    origin: PointPx,
    ownerPageClipPx: RectF?,
    strokeRenderer: StrokeRenderer,
    shapeRenderer: ShapeRenderer,
    imageRenderer: ImageRenderer,
    mediaContext: RenderMediaContext
) {
    val saveCount = canvas.save()
    try {
        canvas.translate(origin.x, origin.y)
        if (ownerPageClipPx != null) canvas.clipRect(ownerPageClipPx)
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

/** 점선 규격을 [paint] 에 싣는다 — 두께 · 간격이 배율에 따라 바뀌므로 그릴 때마다 다시 만든다. */
internal fun applyDash(paint: Paint, chrome: LassoDashChrome) {
    paint.strokeWidth = chrome.strokeWidthPx
    paint.pathEffect = DashPathEffect(floatArrayOf(chrome.dashPx, chrome.gapPx), 0f)
}
