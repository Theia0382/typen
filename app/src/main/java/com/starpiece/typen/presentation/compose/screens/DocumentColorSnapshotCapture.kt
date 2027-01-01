package com.starpiece.typen.presentation.compose.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import com.starpiece.typen.BuildConfig
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.viewport.TransformState
import com.starpiece.typen.core.rendering.InputCoordinateResolver
import com.starpiece.typen.core.rendering.PageViewport
import com.starpiece.typen.core.rendering.RenderMediaContext
import com.starpiece.typen.core.rendering.RenderingPipeline
import com.starpiece.typen.core.rendering.ViewportPivot
import com.starpiece.typen.platform.logging.android.AndroidLogger
import com.starpiece.typen.presentation.compose.toolbar.DocumentColorSnapshot
import kotlin.math.ceil
import kotlin.math.floor
import com.starpiece.typen.document.Px

private const val TAG = "Eyedropper"

/**
 * 스포이드용 효과 없는 문서 그림과 고를 영역을 만든다 — 진입 순간의 편집 캔버스 viewport 기준.
 *
 * # 그림
 *
 * viewport 크기의 ARGB_8888 Bitmap 에 [RenderingPipeline.renderViewport] 를 한 번 부른다. 편집
 * 캔버스는 배율 1 의 content px 로 그리고 graphicsLayer 가 확대 · 이동을 맡으므로, 같은 사상을
 * 캔버스 변환으로 건다 — `screen = content · scale + contentToScreen(0, 0, pivot)`, pivot 은
 * [ViewportPivot.center](편집 캔버스 정변환과 같은 출처). 배율을 [mediaContext] 의 dpi 로 주지
 * 않는다 — 가시 페이지의 content 원점([viewportPages])은 편집 캔버스 dpi 로 산출된 값이라, dpi 만
 * 바꾸면 페이지 안 내용은 배율을 따르고 페이지 원점은 따르지 않아 둘이 어긋난다.
 *
 * 렌더 파이프라인은 문서(용지 · 텍스트 · 손글씨 · 도형 · 이미지)만 그린다 — 선택 하이라이트 ·
 * 핸들 · caret · 되돌림 강조 같은 화면 효과는 편집 캔버스의 형제 레이어라 그림에 들어가지 않는다.
 * `skipElementIds` 는 비운다 — 빈 집합이면 committed 문서를 그리고, 조작 중 본체 · 이미지 crop 편집
 * 프리뷰(팔레트가 열린 동안에도 이어지는 모드)는 형제 레이어의 효과라 그림에 없다. [mediaContext] 는
 * `dirtyRect` 없이 받는다(편집 캔버스의 문맥이 그렇다) — culling 상자는 잉크 경계가 아니라서, 작은
 * 영역을 실으면 보이는 잉크가 빠질 수 있다.
 *
 * # 고를 영역
 *
 * 가시 페이지마다 page-local `(0, 0)` · `(widthEmu, heightEmu)` 를
 * [InputCoordinateResolver.pageLocalEmuToScreenPx] 로 viewport px 로 바꾸고, **안쪽으로 정수화**
 * (left · top 올림, right · bottom 내림)한 뒤 viewport 와 교집합한다. 용지 채우기는 안티에일리어싱이
 * 꺼져 있어 화소 중심이 용지 안인 화소만 칠해지므로, 안쪽 정수화한 사각형의 화소는 모두 불투명이다
 * — 바깥쪽으로 정수화하면 가장자리 투명 화소에서 검정이 고를 수 있게 된다.
 *
 * # 호출 시점
 *
 * main 스레드의 입력 처리(스포이드 항목 탭) 안에서 동기로 부른다. 디버그 빌드는 성공할 때마다
 * 소요 시간 1줄(`capture ms=… size=…`)을, 만들지 못할 때마다 그 원인 1줄(`capture skipped: …` ·
 * `capture failed: …`)을 남긴다 — 진입 지연과 진입 불가를 실기기에서 판독하는 앵커다.
 * 하위 렌더러의 재사용 Paint · Path 는 그리기 호출마다 값을 새로 쓰므로, 같은 스레드에서 draw
 * 단계와 순차로 부르는 한 화면 렌더와 상태가 섞이지 않는다. Paint 풀은 단일 스레드 가정이라
 * main 스레드 밖에서 부르지 않는다.
 *
 * @param document 그릴 문서 (편집 캔버스가 보고 있는 것)
 * @param viewportPages 편집 캔버스의 가시 페이지와 content 원점
 * @param transformState 편집 캔버스의 현재 변환
 * @param viewportSize 편집 캔버스 viewport 크기 (px)
 * @param viewportOriginOnScreen 편집 캔버스 viewport 좌상단의 화면 좌표 — 그대로 스냅샷 원점이 된다
 * @param mediaContext 편집 캔버스의 렌더 매체 문맥 (`dirtyRect` 없음)
 * @param renderingPipeline 편집 캔버스의 렌더 파이프라인 (같은 Paint 풀 · 비트맵 캐시)
 * @param inputCoordinateResolver page-local EMU → viewport px 정변환 권위
 * @return 그림과 고를 영역. viewport 미측정 · 가시 페이지 없음 · 고를 영역 없음 · 렌더 예외면 null
 */
internal fun captureDocumentColorSnapshot(
    document: Document,
    viewportPages: List<PageViewport>,
    transformState: TransformState,
    viewportSize: IntSize,
    viewportOriginOnScreen: IntOffset,
    mediaContext: RenderMediaContext,
    renderingPipeline: RenderingPipeline,
    inputCoordinateResolver: InputCoordinateResolver,
): DocumentColorSnapshot? {
    if (viewportSize.width <= 0 || viewportSize.height <= 0 || viewportPages.isEmpty()) {
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(TAG, "capture skipped: viewport=${viewportSize.width}x${viewportSize.height} pages=${viewportPages.size}")
        }
        return null
    }

    val pivot = ViewportPivot.center(viewportSize)
    val viewportRect = IntRect(0, 0, viewportSize.width, viewportSize.height)
    val pickableRects = viewportPages.mapNotNull { viewport ->
        val pageSize = viewport.page.pageSettings.pageSize
        val pivotX = Px(pivot.x)
        val pivotY = Px(pivot.y)
        val topLeft = toViewportPx(inputCoordinateResolver, document, viewport, PointEMU.ZERO, mediaContext, transformState, pivotX, pivotY)
        val bottomRight = toViewportPx(
            inputCoordinateResolver, document, viewport,
            PointEMU(pageSize.widthEmu, pageSize.heightEmu), mediaContext, transformState, pivotX, pivotY
        )
        if (topLeft == null || bottomRight == null) return@mapNotNull null
        val inner = IntRect(
            left = ceil(topLeft.x.value).toInt(),
            top = ceil(topLeft.y.value).toInt(),
            right = floor(bottomRight.x.value).toInt(),
            bottom = floor(bottomRight.y.value).toInt(),
        )
        inner.intersect(viewportRect).takeIf { it.width > 0 && it.height > 0 }
    }
    if (pickableRects.isEmpty()) {
        if (BuildConfig.DEBUG) AndroidLogger.debug(TAG, "capture skipped: no pickable page area pages=${viewportPages.size}")
        return null
    }

    val startNanos = System.nanoTime()
    val bitmap = Bitmap.createBitmap(viewportSize.width, viewportSize.height, Bitmap.Config.ARGB_8888)
    return try {
        val canvas = Canvas(bitmap)
        val (translateX, translateY) = transformState.contentToScreen(Px(0f), Px(0f), Px(pivot.x), Px(pivot.y))
        canvas.translate(translateX.value, translateY.value)
        canvas.scale(transformState.scale, transformState.scale)
        renderingPipeline.renderViewport(
            canvas = canvas,
            document = document,
            viewportPages = viewportPages,
            mediaContext = mediaContext,
        )
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(TAG, "capture ms=${(System.nanoTime() - startNanos) / 1_000_000} size=${viewportSize.width}x${viewportSize.height}")
        }
        DocumentColorSnapshot(bitmap, viewportOriginOnScreen, pickableRects)
    } catch (e: RuntimeException) {
        bitmap.recycle()
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(TAG, "capture failed: size=${viewportSize.width}x${viewportSize.height} pages=${viewportPages.size}", e)
        }
        null
    }
}

/** page-local EMU 한 점 → viewport px (x, y). 페이지를 찾지 못하면 null. */
private fun toViewportPx(
    resolver: InputCoordinateResolver,
    document: Document,
    viewport: PageViewport,
    anchor: PointEMU,
    mediaContext: RenderMediaContext,
    transformState: TransformState,
    pivotX: Px,
    pivotY: Px,
): PointPx? =
    resolver.pageLocalEmuToScreenPx(
        document = document,
        pageId = viewport.page.id,
        anchor = anchor,
        dpi = mediaContext.dpi,
        transformStateProvider = { transformState },
        transformOriginScreenXProvider = { pivotX },
        transformOriginScreenYProvider = { pivotY },
    )?.let { PointPx(Px(it.x), Px(it.y)) }
