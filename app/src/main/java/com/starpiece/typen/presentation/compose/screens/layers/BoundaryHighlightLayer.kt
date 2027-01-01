package com.starpiece.typen.presentation.compose.screens.layers

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.starpiece.typen.BuildConfig
import com.starpiece.typen.application.viewmodel.element.BoundaryBlock
import com.starpiece.typen.core.rendering.PageViewport
import com.starpiece.typen.platform.logging.android.AndroidLogger
import kotlinx.coroutines.flow.collectLatest
import com.starpiece.typen.viewport.TransformState
import com.starpiece.typen.document.Px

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
 * 막힌 변마다 접촉 구간([contactSpanEmu] — 결과 잉크 경계를 그 변에 투영한 구간)을 빛 선분으로 삼아([boundaryGlowSegment]),
 * 용지 바깥에 선분까지의 거리로 ease-out 감쇠하는 빛을 그린다([EdgeGlowPainter]). 구간 양 끝에서는 빛 반지름의 원으로 둥글게
 * 옅어지고, 두 변이 모서리에서 함께 막히면 빛이 모서리를 사분원으로 돌아 이어지며, 겹친 빛은 더하지 않고 밝은 쪽이 남는다.
 * 이웃 페이지를 마주한 변도 빛은 바깥(페이지 사이 간격 쪽)으로 번지고, 반지름이 화면의 간격보다 크면 이웃 페이지 가장자리까지
 * 닿는다. 반지름은 화면 dp([BoundaryHighlightStyle])를 표시 시점 배율로
 * 역보정한 content px 다. 색은 테마 배경 휘도로 고른다([boundaryGlowArgb] — 테마가 바뀔 때만 다시 읽는다).
 *
 * # 시간
 *
 * 켜짐은 즉시이고, 막힌 변이 빠지거나 상태가 없어지면 그 변은 마지막 구간에 남아 [BoundaryHighlightStyle.FADE_MS] 동안 옅어진다
 * ([BoundaryHighlightTracker] · [boundaryFadeFactor] — 정책 층). 이 Composable 은 구동 층이다: 막힘 상태 목록이 바뀔 때마다 다음
 * 프레임 시각으로 추적기를 갱신하고, 옅어지는 변이 있는 동안만 프레임 클록을 돌린다(유휴 시 프레임 요청 없음).
 *
 * # 읽는 단계
 *
 * [blocks] 는 효과 안 `snapshotFlow` 에서만, 그릴 변 목록 · 배율은 그리기 람다 안에서만 읽는다 — 막힌 동안 접촉 경계가
 * 프레임마다 바뀌어도 이 Composable 과 상위 본문은 다시 구성되지 않는다. 테마 색은 composition 에서 읽지만 테마가 바뀔 때만 바뀐다.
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
            if (BuildConfig.DEBUG) {
                val active = tracker.activeSides
                if (active != loggedSides) {
                    AndroidLogger.debug(TAG, "active=${active.map { (page, side) -> "${page.raw}:$side" }}")
                    loggedSides = active
                }
            }
            while (tracker.isFading(now)) {
                now = withFrameNanos { it }
                edges = tracker.edges(now)
            }
        }
    }

    // 재사용 빛 그리기 · 선분 목록 — 그리기 단계마다 목록을 비우고 채운다.
    val painter = remember { EdgeGlowPainter(BoundaryHighlightStyle.FALLOFF_EASING) }
    val segments = remember { ArrayList<EdgeGlowSegment>() }
    val glowArgb = boundaryGlowArgb(MaterialTheme.colorScheme.background.luminance())

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag(BoundaryHighlightLayerTestTags.CANVAS)
    ) {
        val drawn = edges
        if (drawn.isEmpty()) return@Canvas
        val radiusPx = TransformState.screenLengthToContentPx(Px(BoundaryHighlightStyle.GLOW_RADIUS_DP.dp.toPx()), scaleProvider())
        segments.clear()
        for (edge in drawn) {
            val viewport = pageViewports.firstOrNull { it.page.id == edge.pageId } ?: continue
            val page = viewport.page.pageSettings.pageSize.toRectEMU()
            segments += boundaryGlowSegment(
                pageOriginContentPx = viewport.pageOriginContentPx,
                page = page,
                side = edge.side,
                span = contactSpanEmu(edge.contactBounds, page, edge.side),
                dpi = dpi,
                alpha = edge.alpha
            )
        }
        drawIntoCanvas { canvas ->
            painter.draw(canvas.nativeCanvas, segments, radiusPx, BoundaryHighlightStyle.PEAK_ALPHA, glowArgb)
        }
    }
}
