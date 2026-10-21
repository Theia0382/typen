package com.starpiece.docunote.presentation.compose.screens.layers

import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.application.viewmodel.element.BoundaryBlock
import com.starpiece.docunote.presentation.layout.screenLengthToContentPx
import com.starpiece.docunote.presentation.logging.AndroidLogger
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.util.ElementChromeColors
import kotlinx.coroutines.flow.collectLatest

/**
 * [BoundaryHighlightLayer] 의 테스트 가시성 태그 — 프로덕션 동작 · 레이아웃에 영향이 없다.
 */
object BoundaryHighlightLayerTestTags {
    /** 경계 막힘 하이라이트 [Canvas] 태그. */
    const val CANVAS: String = "boundary_highlight_layer_canvas"
}

private const val TAG = "BoundaryHighlight"

/**
 * 경계 막힘 하이라이트 Layer — element 조작이 페이지 벽에 막힌 동안 막힌 변의 접촉 구간 주변을 네온으로 밝힌다.
 *
 * 편집 캔버스의 content-anchored sub-Box 안 always-on 형제 레이어다(렌더 파이프라인 밖 — 저장 · PDF · 썸네일에 나오지 않는다).
 * 도형 · 이미지 조작, 올가미 묶음 이동, 도형 그리기의 막힘 상태([BoundaryBlock])를 합친 목록을 [blocks] 로 받는다.
 *
 * # 표시
 *
 * 막힌 변마다 접촉 구간([contactSpanEmu] — 결과 잉크 경계를 그 변에 투영한 구간)을 양쪽으로 퍼짐 길이만큼 넓혀, 페이지 변에서
 * 용지 바깥쪽으로 불투명 코어 선과 그 바깥으로 옅어지는 빛 띠를 element 선택 chrome 색으로 그린다([drawNeonEdge]). 구간 밖
 * 퍼짐은 변을 따라 옅어진다. 이웃 페이지와 맞닿은 변도 빛은 바깥(이웃 페이지 쪽)으로 번진다. 굵기 · 길이는 화면 dp
 * ([BoundaryHighlightStyle])를 표시 시점 배율로 역보정한 content px 다.
 *
 * # 시간
 *
 * 켜짐은 즉시이고, 막힌 변이 빠지거나 상태가 없어지면 그 변은 마지막 구간에 남아 [BoundaryHighlightStyle.FADE_MS] 동안 옅어진다
 * ([BoundaryHighlightTracker] · [boundaryFadeFactor] — 정책 층). 이 Composable 은 구동 층이다: 막힘 상태 목록이 바뀔 때마다 다음
 * 프레임 시각으로 추적기를 갱신하고, 옅어지는 변이 있는 동안만 프레임 클록을 돌린다(유휴 시 프레임 요청 없음).
 *
 * # 읽는 단계
 *
 * [blocks] 는 효과 안 `snapshotFlow` 에서만, 그릴 변 목록 · 배율은 그리기 람다 안에서만 읽는다 — 막힌 동안 접촉
 * 경계가 프레임마다 바뀌어도 이 Composable 과 상위 본문은 다시 구성되지 않는다.
 *
 * @param blocks 지금 막힘 상태 목록 provider — 효과 안에서만 읽는다.
 * @param pageViewports 가시 페이지 목록 — 보이지 않는 페이지의 변은 그리지 않는다.
 * @param dpi 매체 dpi.
 * @param scaleProvider 표시 시점 viewport 배율 provider — 그리기 단계에서 읽는다.
 * @param modifier Compose [Modifier].
 */
@Composable
internal fun BoundaryHighlightLayer(
    blocks: () -> List<BoundaryBlock>,
    pageViewports: List<PageViewport>,
    dpi: Float,
    scaleProvider: () -> Float,
    modifier: Modifier = Modifier
) {
    val tracker = remember { BoundaryHighlightTracker() }
    // 이 프레임에 그릴 변 — 효과가 쓰고 그리기 람다만 읽는다.
    var edges by remember { mutableStateOf(emptyList<BoundaryEdge>()) }
    val currentBlocks by rememberUpdatedState(blocks)

    LaunchedEffect(tracker) {
        var loggedSides = tracker.activeSides
        snapshotFlow { currentBlocks() }.collectLatest { latest ->
            var now = withFrameNanos { it }
            tracker.update(latest, now)
            edges = tracker.edges(now)
            val active = tracker.activeSides
            if (BuildConfig.DEBUG && active != loggedSides) {
                AndroidLogger.debug(TAG, "active=${active.map { (page, side) -> "${page.raw}:$side" }}")
            }
            loggedSides = active
            while (tracker.isFading(now)) {
                now = withFrameNanos { it }
                edges = tracker.edges(now)
            }
        }
    }

    val density = LocalDensity.current.density
    // 재사용 Paint — 변마다 Shader 만 바꿔 끼운다.
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL } }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag(BoundaryHighlightLayerTestTags.CANVAS)
    ) {
        val drawn = edges
        if (drawn.isEmpty()) return@Canvas
        val scale = scaleProvider()
        val corePx = screenLengthToContentPx(BoundaryHighlightStyle.CORE_WIDTH_DP * density, scale)
        val glowPx = screenLengthToContentPx(BoundaryHighlightStyle.GLOW_WIDTH_DP * density, scale)
        val spreadPx = screenLengthToContentPx(BoundaryHighlightStyle.SPREAD_DP * density, scale)
        drawIntoCanvas { canvas ->
            for (edge in drawn) {
                val viewport = pageViewports.firstOrNull { it.page.id == edge.pageId } ?: continue
                val page = viewport.page.pageSettings.pageSize.toRectEMU()
                val rects = neonEdgeRects(
                    pageOriginContentPx = viewport.pageOriginContentPx,
                    page = page,
                    side = edge.side,
                    span = contactSpanEmu(edge.contactBounds, page, edge.side),
                    dpi = dpi,
                    coreWidthPx = corePx,
                    glowWidthPx = glowPx,
                    spreadPx = spreadPx
                )
                drawNeonEdge(canvas.nativeCanvas, rects, edge.alpha, paint)
            }
        }
    }
}

/**
 * 한 변의 네온 — 코어 선(불투명 × [alpha])과 빛 띠(코어 쪽 [BoundaryHighlightStyle.GLOW_PEAK_ALPHA] × [alpha] 에서 바깥 0)를
 * element 선택 chrome 색으로 그린다. 둘 다 변 방향으로 접촉 구간 밖 퍼짐에서 0 으로 옅어진다 — 빛 띠는 수직 그라데이션에 변
 * 방향 그라데이션의 알파를 곱한다(`ComposeShader` DST_IN).
 */
internal fun drawNeonEdge(canvas: android.graphics.Canvas, rects: NeonEdgeRects, alpha: Float, paint: Paint) {
    if (rects.fadeOutEnd <= rects.fadeInStart) return
    val color = ElementChromeColors.CHROME_ARGB
    paint.shader = alongEdgeGradient(rects, withAlpha(color, BoundaryHighlightStyle.CORE_ALPHA * alpha))
    canvas.drawRect(rects.core.left, rects.core.top, rects.core.right, rects.core.bottom, paint)

    val across = if (rects.alongEdgeIsVertical) {
        LinearGradient(
            rects.glowFrom, 0f, rects.glowTo, 0f,
            withAlpha(color, BoundaryHighlightStyle.GLOW_PEAK_ALPHA * alpha), withAlpha(color, 0f), Shader.TileMode.CLAMP
        )
    } else {
        LinearGradient(
            0f, rects.glowFrom, 0f, rects.glowTo,
            withAlpha(color, BoundaryHighlightStyle.GLOW_PEAK_ALPHA * alpha), withAlpha(color, 0f), Shader.TileMode.CLAMP
        )
    }
    paint.shader = ComposeShader(across, alongEdgeGradient(rects, color), PorterDuff.Mode.DST_IN)
    canvas.drawRect(rects.glow.left, rects.glow.top, rects.glow.right, rects.glow.bottom, paint)
    paint.shader = null
}

/** 변 방향 그라데이션 — 퍼짐 시작 0 → 접촉 구간 [color] → 퍼짐 끝 0. */
private fun alongEdgeGradient(rects: NeonEdgeRects, color: Int): LinearGradient {
    val length = rects.fadeOutEnd - rects.fadeInStart
    val solidFrom = (rects.solidStart - rects.fadeInStart) / length
    val solidTo = (rects.solidEnd - rects.fadeInStart) / length
    val colors = intArrayOf(withAlpha(color, 0f), color, color, withAlpha(color, 0f))
    val stops = floatArrayOf(0f, solidFrom, solidTo, 1f)
    return if (rects.alongEdgeIsVertical) {
        LinearGradient(0f, rects.fadeInStart, 0f, rects.fadeOutEnd, colors, stops, Shader.TileMode.CLAMP)
    } else {
        LinearGradient(rects.fadeInStart, 0f, rects.fadeOutEnd, 0f, colors, stops, Shader.TileMode.CLAMP)
    }
}

/** [color] 의 RGB 에 알파 [alpha](0..1)를 입힌 ARGB. */
private fun withAlpha(color: Int, alpha: Float): Int =
    ((alpha.coerceIn(0f, 1f) * 255f + 0.5f).toInt() shl 24) or (color and 0x00FFFFFF)
