package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.ViewportManager

/**
 * Editor 의 Compose Canvas — [RenderingPipeline] 단일 entry 결선 + [ViewportManager] 가시
 * 영역 산출 + zoom/pan gesture 흡수 (DOCUNOTE-158 Iteration 2 Stage 2).
 *
 * # 책임 (DOCUNOTE-158 Iteration 2 Stage 2 — UDQ-1 = B + UDQ_ITER2-1 = A + UDQ_ITER2-2 = A)
 *
 * Editor 화면의 메인 렌더링 영역으로서, 다음을 책임진다:
 *
 * 1. **가시 page 산출** ([ViewportManager.getPageViewports]) — UDQ-1 = B 결선. scroll state +
 *    [TransformState] + viewport pixel size 를 인자로 받아 가시 [PageViewport] list 를 산출
 *    하고 [RenderingPipeline.renderViewport] 에 위임한다. page-level culling 정밀도가 도입
 *    된다 (Iteration 1 의 단순 path → 가시 page 만 + page-local clip).
 * 2. **gesture 흡수** ([detectTransformGestures]) — UDQ_ITER2-1 = A. zoom (pinch) / pan (drag)
 *    의 사용자 gesture 를 [TransformState] 로 변환하여 흡수한다. 매 step 직후
 *    [ViewportManager.constrainTransform] 로 invariant (V2-6 = A scale clamp / V2-7 = A pan
 *    boundary clamp) 를 보장한다.
 * 3. **scroll state** ([rememberScrollState]) — UDQ_ITER2-2 = A. scroll state 를 EditorCanvas
 *    내부에 보존한다 ([Modifier.verticalScroll]). 본 v0.x 에서 scroll state 가 viewport
 *    content space top Y 의 SSoT 다.
 *
 * # Stage 1 단순 path → Stage 2 결선 (Sibling 보존 — V2-4 = A)
 *
 * Stage 1 의 단순 path (`document.pages.map { PageViewport(it, null) }`) 는 본 Stage 2 에서
 * [ViewportManager.getPageViewports] 호출로 격상되었다. 이는 page-level culling + page-local
 * clip 으로 [RenderingPipeline.renderViewport] 에 정밀도를 위임한다.
 *
 * v1 호환의 [ViewportManager.getVisibleParagraphs] 는 sibling 으로 보존된다 (V2-4 = A —
 * 폐기 0). 두 path 는 책임 분리 (Page 단위 vs Paragraph 단위) 로 공존한다.
 *
 * # DPI 정합 (UDQ-3 = B 보존)
 *
 * [RenderMediaContext.dpi] 는 [LocalDensity.current] 의 `density * 160f` 로 산출한다 — Compose
 * 의 dp ↔ px 변환 단위와 정합. Stage 5 의 Tier D / E 영역에서 도입된 DPI SSoT (Editor 매체 =
 * LocalDensity 기반) 를 보존한다. 본 dpi 는 [ViewportManager] 의 cumulative content height
 * 산출 (DEFAULT_DPI 160f 기준) 과 별개의 SSoT 임에 주의 — Stage 3 영역에서 통합 검토 예정.
 *
 * # zoom/pan 정책 (V2-5 = A 초기 IDENTITY + V2-6 = A scale 0.25~4.0 + V2-7 = A pan boundary)
 *
 * [TransformState] 의 초기값은 [TransformState.IDENTITY] (V2-5 = A) 로, 사용자가 명시적으로
 * pinch / drag 하지 않는 한 zoom = 1.0 / offset = 0 의 default 가 유지된다. scale 의
 * invariant ([TransformState.MIN_SCALE] = 0.25 ~ [TransformState.MAX_SCALE] = 4.0, V2-6 = A)
 * 는 [TransformState.init] 가 강제하며, [ViewportManager.constrainTransform] 는 추가
 * 안전망 역할 + pan boundary clamp (V2-7 = A) 를 책임진다.
 *
 * # 도메인 명명 — `EditorCanvas`
 *
 * 약식 식별자 (`EC`, `Canvas`) 사용 금지. Renderer spec v0.2 의 도메인 명명 강제.
 *
 * @param document 렌더링 대상 [Document] (EditorViewModel.document StateFlow 로부터 collect 된 값).
 * @param renderingPipeline 매체 무관 단일 진입점 ([com.starpiece.docunote.di.EditorDependencies]
 *   가 캡슐화한 [RenderingPipeline] 인스턴스).
 * @param viewportManager 가시 영역 산출 + transform clamp 책임 ([EditorDependencies.viewportManager]).
 *   stateless overload ([ViewportManager.getPageViewports] / [ViewportManager.constrainTransform])
 *   를 사용하여 Compose unidirectional data flow 와 정합한다.
 * @param modifier Compose [Modifier] (호출자가 [androidx.compose.foundation.layout.RowScope.weight]
 *   / [androidx.compose.foundation.layout.fillMaxHeight] 등으로 layout 결정).
 *
 * @see RenderingPipeline.renderViewport
 * @see ViewportManager.getPageViewports
 * @see ViewportManager.constrainTransform
 * @see PageViewport
 * @see TransformState
 */
@Composable
fun EditorCanvas(
    document: Document,
    renderingPipeline: RenderingPipeline,
    viewportManager: ViewportManager,
    modifier: Modifier = Modifier
) {
    // DPI SSoT — Editor 매체는 Compose LocalDensity 기반 (UDQ-3 = B).
    val density = LocalDensity.current
    val mediaContext = remember(density) {
        RenderMediaContext(
            target = RenderTarget.Screen,
            dpi = density.density * 160f
        )
    }

    // scroll state — EditorCanvas 내부 SSoT (UDQ_ITER2-2 = A).
    //   본 scroll state 의 value (`scrollState.value`) 가 viewport 의 content space top Y 다.
    val scrollState = rememberScrollState()

    // TransformState — zoom/pan 흡수 SSoT (UDQ_ITER2-1 = A + V2-5 = A IDENTITY 초기).
    //   detectTransformGestures 의 매 step 직후 viewportManager.constrainTransform 로
    //   invariant (V2-6 = A scale clamp / V2-7 = A pan boundary clamp) 보장.
    var transformState by remember { mutableStateOf(TransformState.IDENTITY) }

    // viewport pixel size — onSizeChanged 로 갱신 (Compose layout 결정 후).
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    // 가시 [PageViewport] list — viewportManager 결선 (UDQ-1 = B).
    //   document / scrollState.value / transformState / viewportSize 변경 시 재산출.
    val viewportPages = remember(document, scrollState.value, transformState, viewportSize) {
        viewportManager.getPageViewports(
            document = document,
            scrollOffsetY = scrollState.value.toFloat(),
            transformState = transformState,
            viewportSize = viewportSize
        )
    }

    Canvas(
        modifier = modifier
            .verticalScroll(scrollState)
            .onSizeChanged { newSize ->
                viewportSize = newSize
            }
            .pointerInput(Unit) {
                // detectTransformGestures — pinch (zoom) + drag (pan) gesture 흡수
                //   (UDQ_ITER2-1 = A — gesture 흡수). centroid 인자는 본 v0.x 에서 사용
                //   하지 않음 (TransformState.zoom 의 pivot 정책은 도메인 책임).
                detectTransformGestures { centroid, pan, zoom, _ ->
                    val zoomed = transformState.zoom(
                        factor = zoom,
                        pivotX = centroid.x,
                        pivotY = centroid.y
                    )
                    val panned = zoomed.pan(deltaX = pan.x, deltaY = pan.y)
                    transformState = viewportManager.constrainTransform(
                        document = document,
                        transformState = panned,
                        viewportSize = viewportSize
                    )
                }
            }
    ) {
        drawIntoCanvas { canvas ->
            renderingPipeline.renderViewport(
                canvas = canvas.nativeCanvas,
                document = document,
                viewportPages = viewportPages,
                mediaContext = mediaContext
            )
        }
    }
}
